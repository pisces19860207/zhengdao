// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百九十五批 · 判据：纯函数，只回答两件事。
// · 生成前（[checkDeclared]）：八条不变量一条条比区间，四条硬红各自出红，互斥组合判红；
// · 生成后（[checkGenerated]）：拿 597 的图像几何（宽高比／半身全身）做**粗自查**——
//   只判落没落在区间外，不做像素测量（判据五）。
//
// 判据不读时钟、不读盘、不碰像素、不调模型。同一份输入跑两遍，结论逐字一致。
// 「判不出就不判」是硬纪律：缺项、597 说判不出、没绑卡源，一律少判，不拿默认值凑。
package com.example.zhengdao.baopu.state.bodyparts

import java.util.Locale

/**
 * 一条判定。构造即过两闸：理由里不许有长度单位、百分比与判词
 * （数字可以——判据读数本来就要报数；档里才不许有数字）。
 */
data class ProportionFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
    val source: String = PROPORTION_SOURCE,
    val asOf: String = PROPORTION_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：$code" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        ProportionGuard.rejectMeasure(why)
        ProportionGuard.rejectDiagnosis(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/** 597 图像几何的入参形状：宽高两个整数＋两个布尔，不搬 597 的枚举（不造第二份）。 */
data class GeneratedGeometry(
    val width: Int,
    val height: Int,
    /** 597 判为半身取景。 */
    val halfShot: Boolean,
    /** 597 判得出取景（UNKNOWN 时它是 false，本层就不判）。 */
    val judged: Boolean,
) {
    /** 宽高比（宽／高）；尺寸非正 ⇒ 0（调用方不该给这种输入，但不抛）。 */
    val aspect: Double get() = if (width > 0 && height > 0) width.toDouble() / height.toDouble() else 0.0
}

object ProportionJudge {

    /** 区间外一条一个代码：`PROP-RANGE-<轴名>`，理由里写轴与读数。 */
    const val CODE_RANGE_PREFIX: String = "PROP-RANGE-"
    const val CODE_HEAD_OVER: String = "PROP-HEAD-OVER"
    const val CODE_HEAD_SMALL: String = "PROP-HEAD-SMALL"
    const val CODE_HEAD_BIG: String = "PROP-HEAD-BIG"
    const val CODE_ARM_LONG: String = "PROP-ARM-LONG"
    const val CODE_PUBIC_LOW: String = "PROP-PUBIC-LOW"
    const val CODE_SHOT_HALF: String = "PROP-SHOT-HALF"
    const val CODE_SHOT_WIDE: String = "PROP-SHOT-WIDE"

    const val WHY_HEAD_OVER: String = "头身比到了九头身门槛：这不是更大的高个，是画出来头身不成比例的那一档"
    const val WHY_HEAD_SMALL: String = "头高不到二十：这个身高配这么多头，画出来身长头小"
    const val WHY_HEAD_BIG: String = "头高过了二十六：这就是「头大身短」，本单第一个要拦的形状"
    const val WHY_ARM_LONG: String = "臂展比身高长一成以上：画出来两条手臂过长"
    const val WHY_PUBIC_LOW: String = "耻骨高不到身高的一半以下：五五分再往下，下身短过头"
    const val WHY_SHOT_HALF: String = "只给了半身取景：全身比例这次查不了，提示一句不判红"
    const val WHY_SHOT_WIDE: String = "取景框比立绘宽太多：全身比例会被压扁，换竖构图再出图"

    /**
     * 生成前：一块比例块 → 判定表。次序固定（八条轴按 [RatioAxis] 次序，再硬红三条）。
     * 缺项不判、区间内不出条目——只在"出去"的时候说话。
     */
    fun checkDeclared(block: ProportionBlock): List<ProportionFinding> {
        val out = ArrayList<ProportionFinding>(6)
        RatioAxis.entries.forEach { axis ->
            val value = block.ratioBy[axis] ?: return@forEach
            val range = ProportionCatalog.rangeOf(axis)
            if (!range.contains(value)) out += outOfRange(axis, value, range)
        }
        hardRed(block)?.let { out += it }
        return out
    }

    private fun outOfRange(
        axis: RatioAxis,
        value: Double,
        range: ClosedFloatingPointRange<Double>,
    ): ProportionFinding = ProportionFinding(
        Verdict.NEED_CHECK,
        CODE_RANGE_PREFIX + axis.name,
        "「" + axis.cn + "」" + fmt(value) + " 落在约定区间 " + fmt(range.start) +
            "–" + fmt(range.endInclusive) + " 之外",
    )

    /**
     * 硬红三条＋两条互斥。次序固定：九头身门槛 → 头高上下限 → 臂展 → 耻骨高。
     * 只出一条（第一条命中的），不叠着报同一件事。
     */
    fun hardRed(block: ProportionBlock): ProportionFinding? {
        val head = block.headBody
        if (head != null && head >= ProportionCatalog.HEAD_OVER_FLOOR) {
            return ProportionFinding(Verdict.DENY, CODE_HEAD_OVER, WHY_HEAD_OVER)
        }
        block.headHeight?.let { h ->
            if (h < ProportionCatalog.HEAD_HEIGHT_MIN) {
                return ProportionFinding(Verdict.DENY, CODE_HEAD_SMALL, WHY_HEAD_SMALL)
            }
            if (h > ProportionCatalog.HEAD_HEIGHT_MAX) {
                return ProportionFinding(Verdict.DENY, CODE_HEAD_BIG, WHY_HEAD_BIG)
            }
        }
        val arm = block.armSpan
        if (arm != null && arm > ProportionCatalog.ARM_SPAN_RED) {
            return ProportionFinding(Verdict.DENY, CODE_ARM_LONG, WHY_ARM_LONG)
        }
        val pubic = block.ratioBy[RatioAxis.PUBIC]
        if (pubic != null && pubic < ProportionCatalog.PUBIC_RED) {
            return ProportionFinding(Verdict.DENY, CODE_PUBIC_LOW, WHY_PUBIC_LOW)
        }
        return null
    }

    /**
     * 生成后：**粗自查**。只吃 597 已有的几何读数，判两件能判的事：
     * ① 半身取景 ⇒ 全身比例查不了（提示，不红）；
     * ② 全身取景但宽高比过宽 ⇒ 比例会被压扁（提示，不红）。
     *
     * 为什么不拿 597 的头高占比反算头身比：597 的 headFraction 量到**肩线**（含颈），
     * 直接取倒数会系统性少一头，拿去判"头大身短"会把正确的图判红——那是造红，不是判据。
     * 判据五的另一半就在这句注释里：本层不另做像素测量，也不改 597 的尺子。
     */
    fun checkGenerated(block: ProportionBlock?, geometry: GeneratedGeometry): List<ProportionFinding> {
        if (block == null) return emptyList()
        if (!geometry.judged) return emptyList()
        if (geometry.halfShot) {
            return listOf(ProportionFinding(Verdict.NEED_CHECK, CODE_SHOT_HALF, WHY_SHOT_HALF))
        }
        if (geometry.aspect > ProportionCatalog.FULL_SHOT_MAX_ASPECT) {
            return listOf(ProportionFinding(Verdict.NEED_CHECK, CODE_SHOT_WIDE, WHY_SHOT_WIDE))
        }
        return emptyList()
    }

    /** 一行汇总：过／须核／红 各几条。 */
    fun summary(findings: List<ProportionFinding>): String {
        val pass = findings.count { it.verdict == Verdict.PASS }
        val check = findings.count { it.verdict == Verdict.NEED_CHECK }
        val deny = findings.count { it.verdict == Verdict.DENY }
        return "汇总：过 " + pass + "／须核 " + check + "／红 " + deny
    }

    private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.2f", v)
}
