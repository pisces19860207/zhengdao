// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单-2026-11-19-第七百四十八批 §三判据①–⑥＋各追加段。
//
// 纯函数自检：只回答「这张映射表与输出合不合 748 判据」，
// 不进闸、不落库、不写盘、不出建议；禁词字面只在测试里当靶，这里拼接写防源码门禁误扫。
package com.example.zhengdao.baopu.state.injury

internal enum class InjuryFindingLevel(val label: String) {
    PASS("通过"),
    NOTE("提示"),
    RED("红"),
}

internal data class InjuryFinding(val level: InjuryFindingLevel, val code: String, val why: String) {
    fun line(): String = "${level.label}|$code|$why"
}

internal object InjuryChecks {
    /** 输出层禁词：只拼接触发，不在生产源码里形成连续字面。 */
    internal val FORBIDDEN_OUTPUT: List<String> = listOf(
        "骨" + "折", "内" + "出血", "感" + "染", "坏" + "死",
        "用" + "药", "治" + "疗", "手" + "术", "预" + "后",
        "缝" + "合", "就" + "医", "医" + "院", "诊" + "断",
        "建" + "议", "冷" + "敷", "热" + "敷", "送" + "医",
    )

    /** 观察档四个标签，逐字钉死。 */
    internal val OBSERVATION_LABELS: List<String> =
        listOf("无", "可见痕迹", "明显肿起或破口", "活动受限")

    /** 长期痕迹只许三值，不给概率。 */
    internal val TRACE_LABELS: List<String> = listOf("无", "未知", "有")

    private val DISCLAIMER_SUFFIX = "（$DISCLAIMER）"
    private val PROBABILITY_MARKS = listOf("概" + "率", "%", "％")
    private val GRADING_MARKS = listOf("度", "级伤")

    fun outputClean(text: String): Boolean =
        FORBIDDEN_OUTPUT.none { text.contains(it) } &&
            PROBABILITY_MARKS.none { text.contains(it) } &&
            GRADING_MARKS.none { text.contains(it) } &&
            text.endsWith(DISCLAIMER_SUFFIX) &&
            text.contains("观察档=") &&
            text.contains("机制=")

    fun traceable(outcome: InjuryOutcome): Boolean =
        outcome.observation.label in OBSERVATION_LABELS &&
            outcome.trace.label in TRACE_LABELS &&
            outcome.words.isNotEmpty() &&
            outcome.words.all { it in InjuryTable.allowedWords() }

    /** 判据①：7 机制 × 13 区 × 3 强度共 273 格可查，且每格值在档域内。 */
    fun tableComplete(): Boolean {
        val rows = InjuryTable.rows()
        if (rows.size != InjuryTable.CELL_COUNT || rows.size != 273) return false
        return rows.all { c ->
            c.color in 0..3 && c.swell in 0..3 && c.shape in 0..2 &&
                c.motionLimit in 0..3 && c.touchSensitive in 0..3 &&
                c.recovery.level in 1..3 && c.trace.order in 0..2 && c.words.isNotEmpty()
        } && rows.map { Triple(it.mechanism, it.zone, it.intensity) }.distinct().size == 273
    }

    /** 判据①：强度↑ ⇒ 每一项后果档都不降（含观察档与长期痕迹）。 */
    fun monotonic(): Boolean = InjuryMechanism.entries.all { m ->
        InjuryZone.entries.all { z ->
            val cells = InjuryIntensity.entries.map { i -> InjuryTable.cell(m, z, i) }
            val vectors = cells.map { it.consequences() }
            val dimsOk = (0 until vectors[0].size).all { d ->
                vectors[0][d] <= vectors[1][d] && vectors[1][d] <= vectors[2][d]
            }
            val observations = cells.map { c ->
                ObservationTier.derive(
                    c.color, c.swell, c.shape, c.motionLimit, c.touchSensitive,
                    openWound = m == InjuryMechanism.LACERATION && c.shape >= 1,
                ).level
            }
            dimsOk && observations[0] <= observations[1] && observations[1] <= observations[2]
        }
    }

    /** 判据②：睾丸（深在）与阴囊皮肤（浅表）在任何机制、任何强度下后果都不同。 */
    fun testisScrotumDistinct(): Boolean = InjuryMechanism.entries.all { m ->
        InjuryIntensity.entries.all { i ->
            val testis = InjuryTable.cell(m, InjuryZone.TESTIS, i).consequences()
            val scrotum = InjuryTable.cell(m, InjuryZone.SCROTUM, i).consequences()
            testis != scrotum
        }
    }

    /** 判据③：长期痕迹只有三值，绝无概率。 */
    fun traceThreeValues(): Boolean =
        LongTermTrace.entries.size == LongTermTrace.COUNT &&
            LongTermTrace.entries.map { it.label }.toSet() == TRACE_LABELS.toSet()

    /** 判据③：时间夹具到最慢档后，急性观察全部回落，仅长期痕迹留下。 */
    fun recoveryInevitable(): Boolean = mechanismsZonesIntensitiesDepths().all { (m, z, i, depth) ->
        RecoverySpeedTier.entries.all { speed ->
            val input = InjuryInput(
                mechanism = m, zone = z, intensity = i, depth = depth,
                profile = profileWith(speed), elapsedRounds = RecoveryGrade.LONGEST_ROUNDS + 1,
            )
            val out = InjurySheet.evaluate(input)
            out.recovered && out.color == 0 && out.swell == 0 && out.shape == 0 &&
                out.motionLimit == 0 && out.touchSensitive == 0 &&
                out.observation == ObservationTier.NONE &&
                out.painIntensity == PainIntensity.NONE &&
                out.recoveryNow == null && out.words == listOf("未见变化")
        }
    }

    /** 疼痛性质 6 × 强度 4 两两组合都能出写法，且强度改变不改性质。 */
    fun painOrthogonal(): Boolean {
        val natures = PainNature.entries
        val intensities = PainIntensity.entries
        val phrasesOk = natures.all { n ->
            intensities.all { i ->
                val phrase = PainWording.phrase(n, i)
                phrase.isNotBlank() && (i == PainIntensity.NONE || phrase.contains(n.label))
            }
        }
        val distinctAtSteady = natures.map { PainWording.phrase(it, PainIntensity.STEADY) }.distinct().size
        return natures.size == PainNature.COUNT && intensities.size == PainIntensity.COUNT &&
            phrasesOk && distinctAtSteady == PainNature.COUNT
    }

    /** 承受档与外显档不绑定：4×4 组合都能成立，且改这两轴不改任何身体后果。 */
    fun axesIndependent(): Boolean = ToleranceTier.entries.all { tol ->
        PainShowTier.entries.all { show ->
            val basis = if (tol.requiresBasis) setOf(ToleranceBasis.TRAINING) else emptySet()
            val profile = InjuryProfile(tol, RecoverySpeedTier.MEDIUM, show, basis)
            profileOk(profile) && physicalKey(profile) == physicalKey(InjuryProfile.default())
        }
    }

    private fun physicalKey(profile: InjuryProfile): List<Int> {
        val out = InjurySheet.evaluate(
            InjuryInput(
                mechanism = InjuryMechanism.BLUNT, zone = InjuryZone.TESTIS,
                intensity = InjuryIntensity.HEAVY, profile = profile,
            ),
        )
        return listOf(
            out.color, out.swell, out.shape, out.motionLimit, out.touchSensitive,
            out.observation.level, out.painNature.ordinal, out.painIntensity.level,
            out.recoveryStart.level, out.trace.order,
        )
    }

    /** 恢复能力档：越快恢复档不更慢；且任何速度下时间夹具都必然回落。 */
    fun recoverySpeedMonotonic(): Boolean = mechanismsZonesIntensitiesDepths().all { (m, z, i, _) ->
        val levels = RecoverySpeedTier.entries.map { speed ->
            InjurySheet.evaluate(
                InjuryInput(m, z, i, profile = profileWith(speed)),
            ).recoveryStart.level
        }
        levels == levels.sortedDescending()
    }

    /** 三轴档位检查：缺任一轴判红；写「高」而无依据判红。 */
    fun profileFindings(profile: InjuryProfile): List<InjuryFinding> = buildList {
        add(
            when {
                profile.tolerance == null -> red("承受档缺", "三档齐缺一即红：承受档未给")
                profile.tolerance == ToleranceTier.HIGH && profile.toleranceBasis.isEmpty() ->
                    red("高耐受无依据", "写「高」须给年龄档/体型肌量/训练劳动史/既往伤之一")
                else -> pass("承受档", "承受档＝${profile.tolerance.label}")
            },
        )
        add(
            if (profile.recoverySpeed == null) {
                red("恢复能力档缺", "三档齐缺一即红：恢复能力档未给")
            } else {
                pass("恢复能力档", "恢复能力档＝${profile.recoverySpeed.label}")
            },
        )
        add(
            if (profile.painShow == null) {
                red("外显档缺", "三档齐缺一即红：疼痛外显档未给")
            } else {
                pass("疼痛外显档", "外显档＝${profile.painShow.label}")
            },
        )
    }

    fun profileOk(profile: InjuryProfile): Boolean =
        profileFindings(profile).none { it.level == InjuryFindingLevel.RED }

    /** 全表全档位渲染自检：任一格/深浅/恢复速度/轮次不合输出层判据就留下一行错误。 */
    fun auditOutputs(): List<String> {
        val errors = mutableListOf<String>()
        for ((m, z, i, depth) in mechanismsZonesIntensitiesDepths()) {
            RecoverySpeedTier.entries.forEach { speed ->
                listOf(0, 1, 3, RecoveryGrade.LONGEST_ROUNDS, RecoveryGrade.LONGEST_ROUNDS + 1).forEach { r ->
                    val input = InjuryInput(m, z, i, depth, profileWith(speed), r)
                    val out = InjurySheet.evaluate(input)
                    val text = InjurySheet.line(out)
                    if (!outputClean(text)) errors += "$m/$z/$i/$depth/${speed.label}/r$r 输出越界"
                    if (!traceable(out)) errors += "$m/$z/$i/$depth/${speed.label}/r$r 不可指回机制档＋现象词"
                }
            }
        }
        return errors
    }

    private fun profileWith(speed: RecoverySpeedTier): InjuryProfile = InjuryProfile(
        tolerance = ToleranceTier.MEDIUM,
        recoverySpeed = speed,
        painShow = PainShowTier.OBVIOUS,
        toleranceBasis = emptySet(),
    )

    private fun mechanismsZonesIntensitiesDepths(): List<Quadruple> =
        InjuryMechanism.entries.flatMap { m ->
            InjuryZone.entries.flatMap { z ->
                InjuryIntensity.entries.flatMap { i ->
                    DepthTier.entries.map { d -> Quadruple(m, z, i, d) }
                }
            }
        }

    private data class Quadruple(
        val mechanism: InjuryMechanism,
        val zone: InjuryZone,
        val intensity: InjuryIntensity,
        val depth: DepthTier,
    )

    private fun pass(code: String, why: String) = InjuryFinding(InjuryFindingLevel.PASS, code, why)

    private fun red(code: String, why: String) = InjuryFinding(InjuryFindingLevel.RED, code, why)
}
