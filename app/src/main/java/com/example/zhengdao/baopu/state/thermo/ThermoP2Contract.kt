// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百一十八批 P2 · 真实七机制契约入口：
// ThermoContract.runRealSeven 把 834/场景真源交进 [ThermoEvolver]（沿用 1507/1512/1513 上限与置信语义），
// 只出 0–3 档与方向；不回 fixture、不填 0、不宣称实测。默认开关在 [LegacySwitch]，关时本入口不被生产调用。
package com.example.zhengdao.baopu.state.thermo

/**
 * P2 新路径：七条真实机制 → 演化内核 → StateSnapshot/ExposureResult/ThermoReading。
 *
 * 调用方必须先过 [LegacySwitch.pathForRealSeven]（默认 LEGACY）；本函数只在 P2 打开时执行。
 * [enabledMechanisms] 供逐机制消融：缺省七条全启；缺源机制由 [RealSevenMechanisms] 如实给 Unknown。
 */
internal fun ThermoContract.runRealSeven(
    real: RealThermoInputs,
    enabledMechanisms: Set<String> = MechanismIds.ALL.toSet(),
    dtTicks: Double = ThermoModelConfig.DELTA_TIME_TICKS.toDouble(),
    state: EvolverState = EvolverState.initial(),
): ThermoRun {
    val env = real.environment()
    val mechanisms = RealSevenMechanisms.of(real, enabledMechanisms)
    val step = ThermoEvolver.advance(
        state = state,
        environment = env,
        dtTicks = dtTicks,
        mechanisms = mechanisms,
    )
    val missing = (step.missingInputs + real.missingInputs()).distinct()
    val confidence = lowerConfidence(
        step.after.confidence,
        if (real.sweatGrade == null) ThermoModelConfig.EVOLVE_CONFIDENCE_DROP_PER_MISSING else 0,
    )
    val built = ThermoEvolver.snapshot(step).copy(
        modelVersion = ThermoModelConfig.P2_MODEL_VERSION,
        missingInputs = missing,
        confidence = confidence,
        contributions = ThermoEvolver.snapshot(step).contributions.map { c ->
            c.copy(reason = MechanismTable.ALL.firstOrNull { it.id == c.mechanismId }?.label ?: c.reason)
        },
    )
    val baseline = real.sweatGrade?.coerceIn(
        ThermoModelConfig.GRADE_MIN,
        ThermoModelConfig.GRADE_MAX,
    )
    val magnitudeIssues = if (baseline == null) {
        emptyList()
    } else {
        MagnitudeGuard.check(
            listOf(GradeChange(OutDim.WET_FILM, baseline, built.wetFilm.grade)),
            real.significantEvents,
        )
    }
    val issues = magnitudeIssues + NumericalBan.issues(SnapshotRenderer.render(built))
    if (issues.isNotEmpty()) {
        val codes = issues.map { it.substringBefore(":").trim() }.distinct()
        return ThermoRun(
            ThermoPath.REAL_SEVEN, ThermoVerdict.bad(codes, issues), null, null, emptyList(), null,
            evolverState = step.after,
        )
    }
    val exposure = ExposureResult(
        target = built.states,
        confidence = built.confidence,
        missingInputs = built.missingInputs,
        contributions = built.contributions,
    )
    return ThermoRun(
        path = ThermoPath.REAL_SEVEN,
        verdict = ThermoVerdict.ok(readingFrom(built)),
        snapshot = built,
        exposure = exposure,
        mechanisms = emptyList(),
        context = null,
        evolverState = step.after,
    )
}

/** P2 快照 → 旧 730 读数形状（供 SimParts.thermoWrites 真落档），只含档位与依据。 */
internal fun readingFrom(snapshot: StateSnapshot): ThermoReading = ThermoReading(
    volume = snapshot.volume.grade,
    hang = snapshot.hang.grade,
    rugosity = snapshot.rugosity.grade,
    cling = snapshot.cling.grade,
    cremasteric = snapshot.cremasteric.grade,
    surface = SurfaceReading(
        wetFilm = snapshot.wetFilm.grade,
        colorShift = snapshot.colorShift.grade,
        vesselVisible = snapshot.vesselVisible.grade,
        drivers = snapshot.contributions.map { it.mechanismId + ":" + it.dim.label + it.direction.label },
    ),
    note = ThermoModelConfig.P2_MODEL_VERSION,
    evidence = snapshot.contributions.map { Evidence(it.dim, it.mechanismId, it.reason) },
)

private fun lowerConfidence(current: Confidence, drop: Int): Confidence {
    val idx = (current.level - drop.coerceAtLeast(0)).coerceIn(
        Confidence.UNKNOWN.level,
        Confidence.HIGH.level,
    )
    return Confidence.entries[idx]
}
