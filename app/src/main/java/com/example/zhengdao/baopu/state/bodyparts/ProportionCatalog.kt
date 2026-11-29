// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百九十五批 · 唯一真相表：八条不变量各自一条区间、四条硬红门槛、两张分档表，全在这。
//
// 三条区间**逐字取 660**（`docs/facts/body-proportions.json` 的 ratios）：头身比、肩宽比、臂展比。
// 派工单另给了 0.23–0.27（肩宽）与 0.98–1.02（臂展），与 660 不符；取 660 的理由写在
// [origenOf] 的字符串里，交付报告也单列一节：660 的 caliber 明写"不是衣服肩宽（bideltoid，
// 约大两三厘米），两者不许混用"，派工单那个宽区间正好是衣服肩宽的量级。同一个数在两处
// 给出两个区间＝两套真相，本包不做第二套。
//
// 头身比的**判据区间**是 6.0–8.2（三档画风的并集），不是 660 的 7.5–8.0：
// 660 那条是人群实测区间，画风档是"这个角色按哪种比例画"，两个问题互不替换。
// 两条都记着，判据只用前者；后者进 [populationOf] 供对照，标 ○。
//
// 表驱动＋构造即校验：加一条不变量不改表就起不来（规模锁写在 [RatioAxis.COUNT]）。
package com.example.zhengdao.baopu.state.bodyparts

object ProportionCatalog {

    const val RANGE_TABLE_REJECT: String = "八条不变量必须条条有区间，缺一条就起不来"
    const val RANGE_ORDER_REJECT: String = "区间下端必须小于上端：反过来就是空区间"
    const val ORIGIN_REJECT: String = "八条不变量必须条条有出处，缺一条就起不来"
    const val HEAD_TIER_REJECT: String = "头身比三档必须首尾相接且顶到九头身门槛，缺档就起不来"
    const val STATURE_TABLE_REJECT: String = "身高档必须三刀四档且严格升序，缺一刀就起不来"
    const val POPULATION_REJECT: String = "人群区间只许那三条有 660 出处，多一条就是新造"

    /** 三条取 660 的区间（逐字对齐 json；测试用 json 反向钉住）。 */
    private val POPULATION: Map<RatioAxis, ClosedFloatingPointRange<Double>> = mapOf(
        RatioAxis.HEAD_BODY to 7.5..8.0,
        RatioAxis.SHOULDER to 0.220..0.235,
        RatioAxis.ARM_SPAN to 0.98..1.05,
    )

    /**
     * 八条判据区间。头身比用画风并集（6.0–8.2）；肩宽与臂展取 660 人群区间；
     * 剩下五条派工单给了区间但仓内没有别的出处，标 ○ 约定。
     */
    private val RANGES: Map<RatioAxis, ClosedFloatingPointRange<Double>> = mapOf(
        RatioAxis.HEAD_BODY to 6.0..8.2,
        RatioAxis.SHOULDER to POPULATION.getValue(RatioAxis.SHOULDER),
        RatioAxis.PUBIC to 0.50..0.54,
        RatioAxis.ARM_SPAN to POPULATION.getValue(RatioAxis.ARM_SPAN),
        RatioAxis.HAND to 0.10..0.12,
        RatioAxis.FOOT to 0.14..0.16,
        RatioAxis.NECK to 0.25..0.40,
        RatioAxis.SHIN_THIGH to 0.90..1.05,
    )

    /** 出处：三条 660＋五条 ○。字符串进交付报告，也进判据理由。 */
    private val ORIGINS: Map<RatioAxis, String> = mapOf(
        RatioAxis.HEAD_BODY to "660 body-proportions.json head_body_ratio（人群 7.5–8.0）叠加派工单三档画风并集 6.0–8.2",
        RatioAxis.SHOULDER to "660 body-proportions.json shoulder_biacromial（肩峰宽口径；派工单的 0.23–0.27 是衣服肩宽量级，两者不许混用）",
        RatioAxis.PUBIC to "派工单-2026-11-29-995 ○本项目约定（仓内无第二出处）",
        RatioAxis.ARM_SPAN to "660 body-proportions.json arm_span（派工单 0.98–1.02 窄于实测，取 660）",
        RatioAxis.HAND to "派工单-2026-11-29-995 ○本项目约定（仓内无第二出处）",
        RatioAxis.FOOT to "派工单-2026-11-29-995 ○本项目约定（仓内无第二出处）",
        RatioAxis.NECK to "派工单-2026-11-29-995 ○本项目约定（仓内无第二出处）",
        RatioAxis.SHIN_THIGH to "派工单-2026-11-29-995 ○本项目约定（仓内无第二出处）",
    )

    /** 头身比三档：少年／成年／高个；上端顶到九头身门槛（[HEAD_OVER_FLOOR]）。 */
    private val HEAD_TIERS: Map<HeadUnitTier, ClosedFloatingPointRange<Double>> = mapOf(
        HeadUnitTier.SHORT to 6.0..7.0,
        HeadUnitTier.ADULT to 7.0..7.8,
        HeadUnitTier.TALL to 7.8..9.0,
    )

    /** 九头身门槛：到这个数就是硬红，不再是"更大的高个"。 */
    const val HEAD_OVER_FLOOR: Double = 9.0

    /** 身高三刀（○ 约定）。四档之间只有这三个分界点。 */
    private val STATURE_SPLITS: List<Double> = listOf(160.0, 172.0, 180.0)

    /**
     * 头高上下限（○ 约定，不是人群常数）：头高＝身高／头身比。
     * 这一条落地的是用户那句「头大身短」：头高过二十六就是头大，低于二十就是身长头小——
     * 两种都不是"画风"，是把头身比和身高各写各的写出来的自相矛盾。
     */
    const val HEAD_HEIGHT_MIN: Double = 20.0
    const val HEAD_HEIGHT_MAX: Double = 26.0

    /** 臂展超过身高一成 ⇒ 硬红（「臂展 1.15×身高」那一类画出来手臂过长）。 */
    const val ARM_SPAN_RED: Double = 1.10

    /** 耻骨高不到身高的 0.48 ⇒ 硬红：那已经越过五五分往下身短那头去了。 */
    const val PUBIC_RED: Double = 0.48

    /** 全身立绘的宽高比上限（○ 约定）：宽过它，取景框已经不是立绘是横图，全身比例会被压扁。 */
    const val FULL_SHOT_MAX_ASPECT: Double = 0.75

    init {
        require(RANGES.size == RatioAxis.COUNT && RatioAxis.entries.all { it in RANGES }) {
            RANGE_TABLE_REJECT
        }
        require(RANGES.values.all { it.start < it.endInclusive }) { RANGE_ORDER_REJECT }
        require(ORIGINS.size == RatioAxis.COUNT && RatioAxis.entries.all { it in ORIGINS }) {
            ORIGIN_REJECT
        }
        require(POPULATION.keys.all { it in RANGES } && POPULATION.size == 3) { POPULATION_REJECT }
        require(headTiersContiguous()) { HEAD_TIER_REJECT }
        require(STATURE_SPLITS.size + 1 == StatureBand.COUNT &&
            STATURE_SPLITS.zipWithNext().all { (a, b) -> a < b }) { STATURE_TABLE_REJECT }
        require(HEAD_TIERS.getValue(HeadUnitTier.TALL).endInclusive == HEAD_OVER_FLOOR) {
            HEAD_TIER_REJECT
        }
    }

    /** 三档首尾相接：少年上端＝成年下端、成年上端＝高个下端，且从 6.0 起步。 */
    private fun headTiersContiguous(): Boolean =
        HEAD_TIERS.size == HeadUnitTier.COUNT - 1 &&
            HEAD_TIERS.getValue(HeadUnitTier.SHORT).start == 6.0 &&
            HEAD_TIERS.getValue(HeadUnitTier.SHORT).endInclusive ==
            HEAD_TIERS.getValue(HeadUnitTier.ADULT).start &&
            HEAD_TIERS.getValue(HeadUnitTier.ADULT).endInclusive ==
            HEAD_TIERS.getValue(HeadUnitTier.TALL).start

    /** 判据区间（八条都有）。 */
    fun rangeOf(axis: RatioAxis): ClosedFloatingPointRange<Double> = RANGES.getValue(axis)

    /** 660 人群区间（只有三条有；其余 null，不许现编）。 */
    fun populationOf(axis: RatioAxis): ClosedFloatingPointRange<Double>? = POPULATION[axis]

    /** 出处（八条都有）。 */
    fun origenOf(axis: RatioAxis): String = ORIGINS.getValue(axis)

    /** 头身比档的区间（超九头档没有区间，返回 null）。 */
    fun headTierRange(tier: HeadUnitTier): ClosedFloatingPointRange<Double>? = HEAD_TIERS[tier]

    /** 头身比 → 档。落在门槛之上是 [HeadUnitTier.OVER]；6.0 以下仍按少年档夹取（判据另有区间一条在咬）。 */
    fun headTierOf(value: Double): HeadUnitTier = when {
        value >= HEAD_OVER_FLOOR -> HeadUnitTier.OVER
        value < HEAD_TIERS.getValue(HeadUnitTier.ADULT).start -> HeadUnitTier.SHORT
        value < HEAD_TIERS.getValue(HeadUnitTier.TALL).start -> HeadUnitTier.ADULT
        else -> HeadUnitTier.TALL
    }

    /** 身高 → 档（三刀四档，超界按最近档夹取）。 */
    fun statureBandOf(value: Double): StatureBand =
        StatureBand.entries[STATURE_SPLITS.count { value >= it }.coerceIn(0, StatureBand.COUNT - 1)]

    /** 肩峰宽比 → 档：低于人群下限＝窄，区间内＝中，高于上限＝宽。 */
    fun shoulderBandOf(value: Double): ShoulderBand {
        val range = rangeOf(RatioAxis.SHOULDER)
        return when {
            value < range.start -> ShoulderBand.NARROW
            value > range.endInclusive -> ShoulderBand.WIDE
            else -> ShoulderBand.MID
        }
    }

    /**
     * 从 660 的四个读数造一块比例块（装配层调用；本函数不读盘、不认单位）。
     * 缺项一律 null ⇒ 块里写"未定"，不填默认身材。
     * [extra] 给另五条不变量留的入口：660 今天只出三条，另五条来一条填一条。
     */
    fun blockOf(
        stature: Double? = null,
        headBody: Double? = null,
        shoulder: Double? = null,
        armSpan: Double? = null,
        buildWord: String? = null,
        extra: Map<RatioAxis, Double> = emptyMap(),
    ): ProportionBlock = ProportionBlock(
        ratioBy = buildMap {
            putAll(extra)
            headBody?.let { put(RatioAxis.HEAD_BODY, it) }
            shoulder?.let { put(RatioAxis.SHOULDER, it) }
            armSpan?.let { put(RatioAxis.ARM_SPAN, it) }
        },
        stature = stature,
        build = buildWord?.let(BuildBand::ofWord),
    )
}
