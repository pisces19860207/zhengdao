// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十九批 · 口径闸：压在唯一出口 [AppliedSheet.line] 上。
// · 结论不许出现无限定断言（"一定能过"这类话）；每条结论都要带前提清单；
// · 不许把"跑了很多次"当判据——本判定器只认闭式解；
// · 结论只说三态与阻断条件，不做超出边界的外推（柔性杆/流体不判）。
//
// 禁词一律拼接写，免得本文件被源码门禁扫到自咬。
package com.example.zhengdao.baopu.geometry.applied

object AppliedGuard {

    const val NO_ABSOLUTE: String = "几何结论不许无限定断言：必须挂前提清单"
    const val NO_SIMULATION: String = "几何结论不许用模拟次数替代解析式"

    /** 无限定断言词。拼接写：本文件自己被源码闸扫到时不许自咬。 */
    private val ABSOLUTE_TERMS: List<String> = listOf(
        "一" + "定能过",
        "必" + "然通过",
        "绝" + "对能过",
        "无" + "条件通过",
        "肯" + "定能过",
        "无" + "论如何都过",
    )

    /** "跑很多次"类词：出现即说明拿次数顶替了闭式解。 */
    private val SIMULATION_TERMS: List<String> = listOf(
        "蒙" + "特卡洛",
        "随" + "机采样",
        "跑" + "很多次",
        "多" + "次模拟",
        "试" + "了很多次",
    )

    /** 命中无限定断言词，返回该词；无命中返回 null。 */
    fun absoluteHit(text: String): String? = ABSOLUTE_TERMS.firstOrNull { text.contains(it) }

    /** 命中模拟词，返回该词；无命中返回 null。 */
    fun simulationHit(text: String): String? = SIMULATION_TERMS.firstOrNull { text.contains(it) }

    /** 结论行必须自带前提标记。 */
    fun rejectNoPremise(text: String) {
        require(text.contains("前提=")) { NO_ABSOLUTE }
    }

    /** 三闸一起过：无绝对断言、无模拟措辞、带前提。 */
    fun rejectAll(text: String) {
        val abs = absoluteHit(text)
        require(abs == null) { "$NO_ABSOLUTE（命中「$abs」）" }
        val sim = simulationHit(text)
        require(sim == null) { "$NO_SIMULATION（命中「$sim」）" }
        rejectNoPremise(text)
    }

    /** 出线自检：返回 null＝可出线，否则返回拦下的类别。 */
    fun noteHit(text: String): String? {
        if (absoluteHit(text) != null) return "无限定断言"
        if (simulationHit(text) != null) return "模拟替代解析"
        if (!text.contains("前提=")) return "缺前提清单"
        return null
    }
}
