// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 唯一机读出口：青筋一行、敏感一行。
//
// 对外只给档：一行里没有阿拉伯数字（档序、毫米、倍数都不出去），也没有日期与判词。
// 「环状（少见）」是输出的一部分：环状的少见标记不是渲染选项，缺了就在出口当场红（S6③）。
package com.example.zhengdao.baopu.state.vein

internal object VeinSheet {

    /** 青筋行的身份标记（与 `[比例]`／`[外观]` 并列，尾部追加段不冲突）。 */
    const val LINE_HEAD: String = "[青筋]"

    /** 敏感行的身份标记。 */
    const val SENS_HEAD: String = "[敏感]"

    /** 缺项写法：一个词，不带原因（原因进判据理由，不进提示行）。 */
    const val UNKNOWN: String = "未标"

    /** 行尾口径声明：只有 ○，没有数字、没有日期。 */
    const val TAIL: String = "（○本项目约定；非测量）"

    /** 环状的少见标记。 */
    const val RING_SUFFIX: String = "（" + VeinGuard.RARE_MARK + "）"

    /**
     * 青筋一行。出口三道：环状必须标少见（否则抛）、全行不许数字、位置按从属序原样给出
     * （错序由 S6 咬住，出口不替调用方排序——自己掰正就看不到错了）。
     */
    fun line(claim: VeinClaim): String {
        require(claim.course != VeinCourse.RING || claim.rareMarked) { VeinClaim.RING_MARK }
        val text = LINE_HEAD + " " + listOf(
            "位置=" + claim.siteLabels(),
            "形数=" + claim.pattern.label,
            "显度=" + claim.prominence.label,
            "走向=" + claim.course.label + ringSuffix(claim),
            "四维=" + VeinDimension.entries.joinToString("·") { it.label + "=" + claim.wordOf(it) },
            "驱动=" + claim.driverLabels().ifBlank { UNKNOWN },
        ).joinToString("｜") + pulseTail(claim) + TAIL
        VeinGuard.rejectDigits(text)
        return text
    }

    /** 敏感一行：只列非零的区（0＝未标，不占版面）；一个都没有就写「未标」。 */
    fun sensLine(sens: List<SensClaim>): String {
        val shown = sens.filter { it.nonzero }.sortedBy { it.zone.ordinal }
        val body = if (shown.isEmpty()) UNKNOWN else shown.joinToString("；") { it.line() }
        val text = SENS_HEAD + " " + body + TAIL
        VeinGuard.rejectDigits(text)
        return text
    }

    private fun ringSuffix(claim: VeinClaim): String =
        if (claim.course == VeinCourse.RING) RING_SUFFIX else ""

    /** 搏动来源写进行尾括号：来源是这句话的一部分，不许只躺在字段里。 */
    private fun pulseTail(claim: VeinClaim): String =
        claim.pulseSource?.let { "（搏动源自" + it.label + "）" } ?: ""
}
