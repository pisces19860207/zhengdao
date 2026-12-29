// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P0 · 包装门面：旧路径默认直通旧 [Thermo]（逐字节一致）；
// 新契约路径并行产出 EnvironmentSnapshot/ExposureContext/MechanismState/
// ExposureResult/StateSnapshot，并过数值禁用与量级守卫。七机制算法一行不改。
package com.example.zhengdao.baopu.state.thermo

/** 包装层一次运行的结果；旧路径只填 verdict，新契约路径另带快照与内部态。 */
internal data class ThermoRun(
    val path: ThermoPath,
    val verdict: ThermoVerdict,
    val snapshot: StateSnapshot?,
    val exposure: ExposureResult?,
    val mechanisms: List<MechanismState>,
    val context: ExposureContext?,
    /** 1518 P2 跨拍演化状态；旧/新契约未接演化时为 null，消费方下一拍原样传回。 */
    val evolverState: EvolverState? = null,
)

internal object ThermoContract {

    val modelVersion: String get() = ThermoModelConfig.MODEL_VERSION

    /** 只取判据结论：默认旧路径，与旧 [Thermo.judge] 相等。 */
    fun judge(input: ThermoInput, path: ThermoPath = LegacySwitch.path()): ThermoVerdict =
        run(input, path).verdict

    /**
     * 默认路径＝LEGACY：直接返回旧 [Thermo.judge] 的结论，不读新契约、不改旧输出。
     * 传 CONTRACT 才并行生成新契约；量级跳变无显著事件或数值禁用命中时红且不出快照。
     */
    fun run(
        input: ThermoInput,
        path: ThermoPath = LegacySwitch.path(),
        events: Set<SignificantEvent> = emptySet(),
        environment: EnvironmentSnapshot? = null,
        context: ExposureContext? = null,
    ): ThermoRun {
        val verdict = Thermo.judge(input)
        if (path == ThermoPath.LEGACY) {
            return ThermoRun(ThermoPath.LEGACY, verdict, null, null, emptyList(), null)
        }
        val ctx = context ?: ExposureContext.from(input)
        val reading = verdict.reading ?: return ThermoRun(path, verdict, null, null, emptyList(), ctx)
        val env = environment ?: EnvironmentSnapshot.from(input)
        val snapshot = ThermoSnapshotBuilder.build(input, reading, env)
        val issues = MagnitudeGuard.checkSnapshot(input, snapshot, events) +
            NumericalBan.issues(render(snapshot))
        if (issues.isNotEmpty()) {
            val codes = issues.map { it.substringBefore(":").trim() }
            return ThermoRun(path, ThermoVerdict.bad(codes, issues), null, null, emptyList(), ctx)
        }
        val exposure = ExposureResult(
            target = snapshot.states,
            confidence = snapshot.confidence,
            missingInputs = snapshot.missingInputs,
            contributions = snapshot.contributions,
        )
        return ThermoRun(
            path = path,
            verdict = verdict,
            snapshot = snapshot,
            exposure = exposure,
            mechanisms = MechanismStateAdapter.from(input),
            context = ctx,
        )
    }

    /** 对外渲染：只出档位与方向；数值禁用由 [NumericalBan] 复核。 */
    fun render(snapshot: StateSnapshot): String = SnapshotRenderer.render(snapshot)
}

/** 快照构造：把旧读数折成只含档位/方向的新契约，不重算机制。 */
internal object ThermoSnapshotBuilder {

    fun build(input: ThermoInput, reading: ThermoReading, environment: EnvironmentSnapshot): StateSnapshot {
        val effects = MechanismTable.effectsFor(input).values.flatten()
        val states = OutDim.entries.associateWith { dim ->
            val grade = gradeFrom(reading, dim)
            StateDelta(grade, directionOf(dim, grade, effects))
        }
        val missing = environment.missingInputs()
        return StateSnapshot(
            stepIndex = input.steps.coerceIn(
                ThermoModelConfig.STEP_INDEX_MIN,
                ThermoModelConfig.SUBSTEP_LIMIT,
            ),
            trendWindow = ThermoModelConfig.TREND_WINDOW_TICKS,
            states = states,
            contributions = contributionsOf(input),
            missingInputs = missing,
            modelVersion = ThermoModelConfig.MODEL_VERSION,
            confidence = confidenceOf(missing.size),
        )
    }

    private fun gradeFrom(reading: ThermoReading, dim: OutDim): Int = when (dim) {
        OutDim.VOLUME -> reading.volume
        OutDim.HANG -> reading.hang
        OutDim.RUGOSITY -> reading.rugosity
        OutDim.CLING -> reading.cling
        OutDim.CREMASTERIC -> reading.cremasteric
        OutDim.WET_FILM -> reading.surface.wetFilm
        OutDim.COLOR_SHIFT -> reading.surface.colorShift
        OutDim.VESSEL_VISIBLE -> reading.surface.vesselVisible
    }

    private fun directionOf(dim: OutDim, grade: Int, effects: List<Effect>): Direction = when (dim) {
        OutDim.COLOR_SHIFT, OutDim.VESSEL_VISIBLE -> directionFromGrade(grade)
        else -> directionFromEffects(effects.filter { it.dim == dim })
    }

    private fun directionFromGrade(grade: Int): Direction = when {
        grade > ThermoModelConfig.EVAL_BASE_LEVEL -> Direction.UP
        grade < ThermoModelConfig.EVAL_BASE_LEVEL -> Direction.DOWN
        else -> Direction.FLAT
    }

    private fun directionFromEffects(effects: List<Effect>): Direction {
        var sum = ThermoModelConfig.DIRECTION_STEP_FLAT
        effects.forEach { sum += dirStep(it.dir) }
        return when {
            sum > ThermoModelConfig.DIRECTION_STEP_FLAT -> Direction.UP
            sum < ThermoModelConfig.DIRECTION_STEP_FLAT -> Direction.DOWN
            else -> Direction.FLAT
        }
    }

    private fun dirStep(direction: Direction): Int = when (direction) {
        Direction.UP -> ThermoModelConfig.DIRECTION_STEP_UP
        Direction.DOWN -> ThermoModelConfig.DIRECTION_STEP_DOWN
        Direction.FLAT -> ThermoModelConfig.DIRECTION_STEP_FLAT
    }

    private fun contributionsOf(input: ThermoInput): List<Contribution> =
        MechanismTable.effectsFor(input).flatMap { (id, effects) ->
            val label = MechanismTable.byId(id).label
            effects.map { Contribution(id, it.dim, it.dir, label + "方向") }
        }

    private fun confidenceOf(missingCount: Int): Confidence = when {
        missingCount == ThermoModelConfig.INDEX_MIN -> Confidence.HIGH
        missingCount <= ThermoModelConfig.CONFIDENCE_MEDIUM_MAX_MISSING -> Confidence.MEDIUM
        missingCount <= ThermoModelConfig.CONFIDENCE_LOW_MAX_MISSING -> Confidence.LOW
        else -> Confidence.UNKNOWN
    }
}

/** 内层态适配：只把旧求解末态折成 0–100 定点，旧算法本身不动。 */
internal object MechanismStateAdapter {

    fun from(input: ThermoInput): List<MechanismState> {
        val start = ThermoInit.of(input.sweatGrade, input.thermal)
        val end = ThermoSolver.advance(start, input, input.steps)
        val tick = end.beat.toLong()
        return listOf(
            MechanismState(
                "film",
                toFixed(end.film, ThermoModelConfig.FIXED_MIN, ThermoModelConfig.FILM_MAX_MILLI),
                tick,
            ),
            MechanismState(
                "tempOffset",
                toFixed(
                    end.tempOffset,
                    -ThermoModelConfig.TEMP_MAX_MILLI,
                    ThermoModelConfig.TEMP_MAX_MILLI,
                ),
                tick,
            ),
            MechanismState(
                "lift",
                toFixed(end.lift, ThermoModelConfig.FIXED_MIN, ThermoModelConfig.LIFT_TOP_MILLI),
                tick,
            ),
        )
    }

    private fun toFixed(value: Int, min: Int, max: Int): Fixed100 {
        val span = max - min
        require(span > ThermoModelConfig.INDEX_MIN) { "定点映射跨度必须为正" }
        val clamped = value.coerceIn(min, max)
        val numerator = (clamped - min).toLong() * ThermoModelConfig.FIXED_MAX
        val scaled = (numerator + span / 2) / span
        return Fixed100.of(scaled.toInt().coerceIn(ThermoModelConfig.FIXED_MIN, ThermoModelConfig.FIXED_MAX))
    }
}

/** 唯一对外渲染器：只拼档位、方向与版本号。 */
internal object SnapshotRenderer {

    fun render(s: StateSnapshot): String = listOf(
        "体积=${s.volume.grade}档(${s.volume.direction.label})",
        "垂度=${s.hang.grade}档(${s.hang.direction.label})",
        "皱缩=${s.rugosity.grade}档(${s.rugosity.direction.label})",
        "贴合=${s.cling.grade}档(${s.cling.direction.label})",
        "提睾=${s.cremasteric.grade}档(${s.cremasteric.direction.label})",
        "surface[湿膜档=${s.wetFilm.grade}档(${s.wetFilm.direction.label})" +
            "/色变档=${s.colorShift.grade}档(${s.colorShift.direction.label})" +
            "/血管可见档=${s.vesselVisible.grade}档(${s.vesselVisible.direction.label})]",
        "置信=${s.confidence.label}",
        "modelVersion=${s.modelVersion}",
    ).joinToString(" · ")
}
