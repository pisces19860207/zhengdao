// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十二批 · 决策中心负载与效率度量（画像到底省了多少）。
//
// 只做「度量口径 + 三个读数」：decisionRounds / redundantInference / suppressedPops。
// 不改左右相与调解器的任何判定；不新增综合评分；不做用户可见的「效率报告」。
// 口径原文：docs/决策负载度量.md；判据引用：docs/派工单/派工单-第九百三十二批-决策负载度量.md。
//
// 零 Android / 零 IO / 零时钟 / 零浮点：观测与 now 由调用方传入；分数只用整数约分。
package com.example.zhengdao.baopu.state.profile

/** 归因对照两侧：不接画像 / 接画像（同一批请求各跑一遍）。 */
internal enum class ProfileLink(val wire: String) {
    OFF("off"),
    ON("on"),
}

/** 931 CardDecision 输出的读数归类：弹 / 忍 / 不弹（Skip 不进 suppressedPops 分母）。 */
internal enum class PopVerdict(val wire: String) {
    SHOW("show"),
    HOLD("hold"),
    SKIP("skip"),
}

/** 精确分数：分子分母都是整数；自动约分；不四舍五入、不估算。 */
internal data class ExactFraction(val numerator: Long, val denominator: Long) {
    init {
        require(denominator > 0L) { "分母必须为正：$denominator" }
    }

    fun text(): String = "$numerator/$denominator"

    operator fun minus(other: ExactFraction): ExactFraction =
        of(numerator * other.denominator - other.numerator * denominator, denominator * other.denominator)

    companion object {
        fun of(numerator: Long, denominator: Long): ExactFraction {
            require(denominator > 0L) { "分母必须为正：$denominator" }
            val absNum = if (numerator < 0L) -numerator else numerator
            val g = gcd(absNum, denominator)
            return ExactFraction(numerator / g, denominator / g)
        }

        private fun gcd(a: Long, b: Long): Long {
            var x = a
            var y = b
            while (y != 0L) {
                val t = x % y
                x = y
                y = t
            }
            return if (x == 0L) 1L else x
        }
    }
}

/** 一道读数的口径卡：定义 / 口径 / 取数点缺一项即红（判据①）。 */
internal data class MetricSpec(
    val key: String,
    val nameCn: String,
    val definition: String,
    val caliber: String,
    val samplingPoint: String,
    val unit: String,
) {
    fun missingFields(): List<String> {
        val out = mutableListOf<String>()
        if (key.isBlank()) out.add("key")
        if (nameCn.isBlank()) out.add("nameCn")
        if (definition.isBlank()) out.add("definition")
        if (caliber.isBlank()) out.add("caliber")
        if (samplingPoint.isBlank()) out.add("samplingPoint")
        if (unit.isBlank()) out.add("unit")
        return out
    }

    fun line(): String =
        "$key（$nameCn）｜定义：$definition｜口径：$caliber｜取数点：$samplingPoint｜单位：$unit"
}

/** 弹卡抑制率健康带：不是越高越好；太低=打扰，太高=形同没接。 */
internal enum class SuppressedPopBand(val label: String) {
    NO_SAMPLE("无样本"),
    MISWIRED_LOW("接歪了（<10%）"),
    LOW("偏低（10%–<20%）"),
    HEALTHY("健康（20%–60%）"),
    HIGH("偏高（>60%–90%）"),
    MISWIRED_HIGH("接歪了（>90%）"),
    ;

    companion object {
        fun of(holds: Int, eligible: Int): SuppressedPopBand {
            if (eligible <= 0) return NO_SAMPLE
            val scaled = holds.toLong() * 100L
            val total = eligible.toLong()
            return when {
                scaled < total * DecisionLoadMetrics.MISWIRED_LOW_PCT -> MISWIRED_LOW
                scaled > total * DecisionLoadMetrics.MISWIRED_HIGH_PCT -> MISWIRED_HIGH
                scaled < total * DecisionLoadMetrics.HEALTHY_MIN_PCT -> LOW
                scaled > total * DecisionLoadMetrics.HEALTHY_MAX_PCT -> HIGH
                else -> HEALTHY
            }
        }
    }
}

/** 一次决议的观测（同一请求内 roundNo 从 1 连续递增）。 */
internal data class DecisionRoundSample(
    val roundNo: Int,
    val redundantInference: Int,
    val cardOutcomes: List<CardOutcome>,
) {
    init {
        require(roundNo >= 1) { "决议序号从 1 起：$roundNo" }
        require(redundantInference >= 0) { "重复推断次数不许为负：$redundantInference" }
    }
}

/** 同一请求从「进入」到「定案」的观测（每场按 sceneId、每日按 UTC+8 自然日归并）。 */
internal data class DecisionRequestSample(
    val requestId: String,
    val sceneId: String,
    val atMs: Long,
    val profileLink: ProfileLink,
    val rounds: List<DecisionRoundSample>,
) {
    init {
        require(requestId.isNotBlank()) { "requestId 不许为空" }
        require(sceneId.isNotBlank()) { "sceneId 不许为空" }
        require(atMs > 0L) { "atMs 不合法：$atMs" }
        require(rounds.isNotEmpty()) { "一条请求至少要有一轮决议" }
        require(rounds.withIndex().all { (i, r) -> r.roundNo == i + 1 }) { "roundNo 必须从 1 连续递增" }
    }

    /** ① 决策轮次：同一请求从进入到定案的决议次数。 */
    val decisionRounds: Int get() = rounds.size

    /** ② 重复推断次数：各轮「重新推断用户偏好」次数之和。 */
    val redundantInference: Int get() = rounds.sumOf { it.redundantInference }

    val cardOutcomes: List<CardOutcome> get() = rounds.flatMap { it.cardOutcomes }
}

/** 一场/一日读数：全部由样本精确算出（整数与分数，无估算、无综合分）。 */
internal data class DecisionLoadReading(
    val scope: String,
    val requests: Int,
    val decisionRoundsTotal: Int,
    val redundantInferenceTotal: Int,
    val holds: Int,
    val shows: Int,
    val skips: Int,
) {
    val decisionRoundsPerRequest: ExactFraction? get() = ratio(decisionRoundsTotal, requests)
    val redundantInferencePerRequest: ExactFraction? get() = ratio(redundantInferenceTotal, requests)
    val suppressedPops: ExactFraction? get() = ratio(holds, holds + shows)
    val suppressedPopsBand: SuppressedPopBand get() = SuppressedPopBand.of(holds, holds + shows)

    fun line(): String =
        "范围=$scope｜请求=$requests｜decisionRounds=${decisionRoundsTotal}（每请求 ${frac(decisionRoundsPerRequest)}）｜" +
            "redundantInference=${redundantInferenceTotal}（每请求 ${frac(redundantInferencePerRequest)}）｜" +
            "suppressedPops=${frac(suppressedPops)}（忍 $holds / 弹 $shows / 不弹 $skips；${suppressedPopsBand.label}）"

    private fun frac(f: ExactFraction?): String = f?.text() ?: "无样本"

    private fun ratio(numerator: Int, denominator: Int): ExactFraction? =
        if (denominator <= 0) null else ExactFraction.of(numerator.toLong(), denominator.toLong())
}

/** 同一批请求「不接 vs 接」的对照；不同批不给归因（判据②）。 */
internal data class DecisionLoadComparison(
    val baseline: DecisionLoadReading,
    val treatment: DecisionLoadReading,
    val requestIds: List<String>,
    val sameRequestSet: Boolean,
    val modesValid: Boolean,
    val missingIds: List<String>,
    val extraIds: List<String>,
) {
    val attributable: Boolean get() = sameRequestSet && modesValid && requestIds.isNotEmpty()

    val decisionRoundsDelta: Int get() = treatment.decisionRoundsTotal - baseline.decisionRoundsTotal
    val redundantInferenceDelta: Int get() = treatment.redundantInferenceTotal - baseline.redundantInferenceTotal
    val decisionRoundsPerRequestDelta: ExactFraction?
        get() = delta(treatment.decisionRoundsPerRequest, baseline.decisionRoundsPerRequest)
    val redundantInferencePerRequestDelta: ExactFraction?
        get() = delta(treatment.redundantInferencePerRequest, baseline.redundantInferencePerRequest)
    val suppressedPopsDelta: ExactFraction? get() = delta(treatment.suppressedPops, baseline.suppressedPops)

    fun verdict(): String = when {
        !modesValid -> "不可归因：对照两侧须为不接画像(OFF)对 接画像(ON)"
        requestIds.isEmpty() -> "不可归因：同批请求为空"
        !sameRequestSet -> "不可归因：同批请求集不一致（缺 ${missingIds.size}、多 ${extraIds.size}）"
        else -> "可归因：同一批 ${requestIds.size} 条请求（不接画像 vs 接画像）"
    }

    fun evidenceLines(): List<String> = listOf(
        "decisionRounds｜不接画像总轮次=${baseline.decisionRoundsTotal}（每请求 ${frac(baseline.decisionRoundsPerRequest)}）" +
            "｜接画像总轮次=${treatment.decisionRoundsTotal}（每请求 ${frac(treatment.decisionRoundsPerRequest)}）" +
            "｜Δ总=${signed(decisionRoundsDelta)}｜Δ每请求=${frac(decisionRoundsPerRequestDelta)}",
        "redundantInference｜不接画像总次数=${baseline.redundantInferenceTotal}（每请求 ${frac(baseline.redundantInferencePerRequest)}）" +
            "｜接画像总次数=${treatment.redundantInferenceTotal}（每请求 ${frac(treatment.redundantInferencePerRequest)}）" +
            "｜Δ总=${signed(redundantInferenceDelta)}｜Δ每请求=${frac(redundantInferencePerRequestDelta)}",
        "suppressedPops｜不接画像=${frac(baseline.suppressedPops)}（${baseline.suppressedPopsBand.label}；忍 ${baseline.holds}·弹 ${baseline.shows}·不弹 ${baseline.skips}）" +
            "｜接画像=${frac(treatment.suppressedPops)}（${treatment.suppressedPopsBand.label}；忍 ${treatment.holds}·弹 ${treatment.shows}·不弹 ${treatment.skips}）" +
            "｜Δ(接-不接)=${frac(suppressedPopsDelta)}",
        "归因｜${verdict()}",
    )

    private fun frac(f: ExactFraction?): String = f?.text() ?: "无样本"

    private fun signed(v: Int): String = if (v > 0) "+$v" else "$v"

    private fun delta(on: ExactFraction?, off: ExactFraction?): ExactFraction? =
        if (on == null || off == null) null else on - off
}

/** 932 决策负载度量：口径卡 + 三个读数（每场/每日）+ 同批接/不接对照。 */
internal object DecisionLoadMetrics {

    const val KEY_DECISION_ROUNDS = "decisionRounds"
    const val KEY_REDUNDANT_INFERENCE = "redundantInference"
    const val KEY_SUPPRESSED_POPS = "suppressedPops"

    const val HEALTHY_MIN_PCT = 20
    const val HEALTHY_MAX_PCT = 60
    const val MISWIRED_LOW_PCT = 10
    const val MISWIRED_HIGH_PCT = 90

    /** 判据①：任一读数缺定义/口径/取数点 ⇒ 红。 */
    const val R1_SPEC_MISSING = "R1-METRIC-SPEC-MISSING"

    private val REQUIRED_KEYS = listOf(KEY_DECISION_ROUNDS, KEY_REDUNDANT_INFERENCE, KEY_SUPPRESSED_POPS)

    val SPECS: List<MetricSpec> = listOf(
        MetricSpec(
            key = KEY_DECISION_ROUNDS,
            nameCn = "决策轮次",
            definition = "同一请求从「进入」到「定案」经过的决议次数",
            caliber = "每请求＝rounds.size（整数）；每场/每日＝总轮次÷请求数（精确分数；分母 0 ⇒ 无样本）",
            samplingPoint = "DecisionRequestSample.decisionRounds（state/profile/DecisionLoadMetrics.kt；" +
                "决议出口 CardDecision.decide / MediatorDecide.shouldAsk）",
            unit = "每请求整数；每场/每日精确分数",
        ),
        MetricSpec(
            key = KEY_REDUNDANT_INFERENCE,
            nameCn = "重复推断次数",
            definition = "同一次决议里「重新推断用户偏好」的次数",
            caliber = "每请求＝各轮 redundantInference 之和（整数）；每场/每日＝总次数÷请求数（精确分数；分母 0 ⇒ 无样本）；" +
                "接画像后应趋近 0",
            samplingPoint = "DecisionRoundSample.redundantInference（state/profile/DecisionLoadMetrics.kt；" +
                "参考夹具 OFF 路径每轮重推计 1 / ON 路径画像直给计 0（DecisionLoadMetricsTest））",
            unit = "整数次数；每场/每日精确分数",
        ),
        MetricSpec(
            key = KEY_SUPPRESSED_POPS,
            nameCn = "弹卡抑制率",
            definition = "931 CardDecision 输出里「忍」（Hold）占「弹或忍」的比例",
            caliber = "忍÷(弹+忍)，Skip 不进分母另计；健康区间 20%–60%；<10% 或 >90% ⇒ 接歪了；" +
                "分母 0 ⇒ 无样本；精确分数",
            samplingPoint = "CardDecision.kt:128 decide 输出 → DecisionLoadMetrics.popVerdictOf 归类" +
                "（Show/Hold/Skip）→ DecisionLoadReading.suppressedPops",
            unit = "精确分数（忍/弹+忍）",
        ),
    )

    /** 判据①机验：三读数缺定义/口径/取数点（或任一项为空）⇒ 返回红 finding。 */
    fun specFindings(specs: List<MetricSpec> = SPECS): List<ProfileFinding> {
        val out = mutableListOf<ProfileFinding>()
        val keys = specs.map { it.key }.toSet()
        REQUIRED_KEYS.forEach { key ->
            if (key !in keys) out.add(ProfileFinding(R1_SPEC_MISSING, "读数缺定义：$key"))
        }
        specs.forEach { spec ->
            spec.missingFields().forEach { field ->
                out.add(ProfileFinding(R1_SPEC_MISSING, "${spec.key}.$field 缺失"))
            }
        }
        return out
    }

    /** 931 三输出 → 读数归类（只归类，不改判定）。 */
    fun popVerdictOf(outcome: CardOutcome): PopVerdict = when (outcome) {
        is CardOutcome.Show -> PopVerdict.SHOW
        is CardOutcome.Hold -> PopVerdict.HOLD
        is CardOutcome.Skip -> PopVerdict.SKIP
    }

    /** 每场/每日读数：汇总样本（全部整数与精确分数）。 */
    fun aggregate(samples: List<DecisionRequestSample>, scope: String = "全部"): DecisionLoadReading {
        val verdicts = samples.flatMap { it.cardOutcomes }.map { popVerdictOf(it) }
        return DecisionLoadReading(
            scope = scope,
            requests = samples.size,
            decisionRoundsTotal = samples.sumOf { it.decisionRounds },
            redundantInferenceTotal = samples.sumOf { it.redundantInference },
            holds = verdicts.count { it == PopVerdict.HOLD },
            shows = verdicts.count { it == PopVerdict.SHOW },
            skips = verdicts.count { it == PopVerdict.SKIP },
        )
    }

    /** 每场读数：按 sceneId 归并。 */
    fun byScene(samples: List<DecisionRequestSample>, sceneId: String): DecisionLoadReading =
        aggregate(samples.filter { it.sceneId == sceneId }, "场:$sceneId")

    /** 每日读数：按 UTC+8 自然日序号归并（与 950 状态层 TTL 同一把尺）。 */
    fun dayOf(atMs: Long): Long = civilDayIndex(atMs)

    fun byDay(samples: List<DecisionRequestSample>, dayIndex: Long): DecisionLoadReading =
        aggregate(samples.filter { dayOf(it.atMs) == dayIndex }, "日:$dayIndex")

    /** 归因对照：同一批请求的不接/接两份样本；请求集或模式不对 ⇒ attributable=false。 */
    fun compare(
        baseline: List<DecisionRequestSample>,
        treatment: List<DecisionRequestSample>,
    ): DecisionLoadComparison {
        val baseIds = baseline.map { it.requestId }
        val treatIds = treatment.map { it.requestId }
        val baseSet = baseIds.toSet()
        val treatSet = treatIds.toSet()
        val modesValid = baseline.all { it.profileLink == ProfileLink.OFF } &&
            treatment.all { it.profileLink == ProfileLink.ON }
        val sameSet = baseSet == treatSet && baseIds.size == baseSet.size && treatIds.size == treatSet.size
        return DecisionLoadComparison(
            baseline = aggregate(baseline, "不接画像"),
            treatment = aggregate(treatment, "接画像"),
            requestIds = baseIds.sorted(),
            sameRequestSet = sameSet,
            modesValid = modesValid,
            missingIds = (baseSet - treatSet).sorted(),
            extraIds = (treatSet - baseSet).sorted(),
        )
    }

    /** 推演引擎/世界模型经中性只读口可读的一行口径（确定性，不读时钟、不落账）。 */
    fun line(): String =
        "932决策负载｜decisionRounds=决策轮次(总轮次/请求数,整数/分数)｜" +
            "redundantInference=同一次决议重推偏好次数(接画像趋近0)｜" +
            "suppressedPops=忍/(弹+忍)(Skip不进分母,健康区间20%–60%,<10%或>90%接歪了)｜" +
            "归因=同一批请求接/不接各跑一遍对照｜不设综合效率评分"

}
