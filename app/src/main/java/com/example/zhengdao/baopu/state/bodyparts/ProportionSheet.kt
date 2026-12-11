// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百九十五批 · 唯一机读出口：一块"这个人按什么比例画"的档位块，一行读完。
//
// 出口只有 [ProportionBlock.line]：一行四档，构造时与出线时都过 [ProportionGuard]。
// **数值留在这里，一行里一个都不出去**——判据要算（头高＝身高／头身比），
// prompt 只要档。这就是「对外只给档」的机器落点：要数字判据，不要数字进提示词。
//
// 出处写在字段上（[source]／[asOf]），不写进 line()：line() 是给模型看的提示行，
// 带上日期就会带数字，与判据六直接冲突；结论（[ProportionFinding]）另行带出处。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.injection.InjectionLine
import com.example.zhengdao.baopu.injection.InjectionLineIds
import com.example.zhengdao.baopu.injection.InjectionLines

/**
 * 一块比例块。八条不变量的读数放 [ratioBy]、身高放 [stature]，这几个只服务判据；
 * 对外只有四个档（身高／头身比／肩宽／体型）。缺项一律 null＝"未定"，不填默认值。
 *
 * [build] 逐字取 817 卡字段 body.frame；卡源未绑（853 未落地）⇒ null ⇒ 对外写"未定"。
 *
 * 为什么八条读数是张表而不是八个字段：660 今天只出三条（头身比／肩宽／臂展），
 * 另五条的口径在表里、判据也能咬（夹具证明），但**生产端还没有第二个来源给值**。
 * 写成表 ⇒ 来一条填一条，不用改块的结构；写成八个字段 ⇒ 五个永远 null 的字段，
 * 读的人会以为"漏接线"。
 */
data class ProportionBlock(
    val ratioBy: Map<RatioAxis, Double> = emptyMap(),
    val stature: Double? = null,
    val build: BuildBand? = null,
    val source: String = PROPORTION_SOURCE,
    val asOf: String = PROPORTION_AS_OF,
) {
    val headBody: Double? get() = ratioBy[RatioAxis.HEAD_BODY]
    val shoulder: Double? get() = ratioBy[RatioAxis.SHOULDER]
    val armSpan: Double? get() = ratioBy[RatioAxis.ARM_SPAN]

    /** 身高档：由身高数值落档，不读单位。 */
    val statureBand: StatureBand? get() = stature?.let(ProportionCatalog::statureBandOf)

    /** 头身比档：由头身比落档。 */
    val headUnit: HeadUnitTier? get() = headBody?.let(ProportionCatalog::headTierOf)

    /** 肩宽档：肩峰宽比相对人群区间的位置。 */
    val shoulderBand: ShoulderBand? get() = shoulder?.let(ProportionCatalog::shoulderBandOf)

    /**
     * 头高（身高／头身比）：判"头大身短"与"头小身长"的唯一算式。
     * 缺一项就 null，不估算、不拿默认身材补。
     */
    val headHeight: Double?
        get() {
            val h = headBody ?: return null
            if (h <= 0.0) return null
            val s = stature ?: return null
            return s / h
        }

    /** 唯一出口：一行四档，全行过三闸（不许数字、不许单位、不许判词）。 */
    fun line(): String {
        val content = listOf(
            "身高档=" + (statureBand?.label ?: UNKNOWN),
            "头身比档=" + (headUnit?.label ?: UNKNOWN),
            "肩宽档=" + (shoulderBand?.label ?: UNKNOWN),
            "体型档=" + (build?.label ?: UNKNOWN),
        ).joinToString("；") + TAIL
        val text = InjectionLines.render(
            listOf(
                InjectionLine(
                    id = InjectionLineIds.PROPORTION,
                    title = LINE_HEAD,
                    content = content,
                    source = "995",
                ),
            ),
        ).single()
        ProportionGuard.rejectAll(text)
        return text
    }

    companion object {
        /** 注入行头（738 尾部追加段的身份标记，与 `[外观]` 并列不冲突）。 */
        const val LINE_HEAD: String = "[比例]"

        /** 缺项的写法：一个词，不带括号里的原因（原因进判据理由，不进提示行）。 */
        const val UNKNOWN: String = "未定"

        /** 行尾口径声明：只有 ○，没有数字、没有日期。 */
        const val TAIL: String = "（○本项目约定）"

        /** 空块：全部未定。装配层拿不到 660 设定时给的就是它，不是"默认身材"。 */
        val EMPTY: ProportionBlock = ProportionBlock()
    }
}
