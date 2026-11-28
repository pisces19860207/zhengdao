// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十六批 · 本包局部词闸：只管「病因语气」与「重算宣告」两类词。
// 长度、百分比、诊断词归 805 的 BodyPartGuard，本文件不重造那一套口径。
// 词条全部拼接写，免得源码门禁扫到闸自己的字典。
package com.example.zhengdao.baopu.state.physics

internal object PhysicsGuard {

    private val CAUSE_TERMS: List<String> = listOf(
        "伤" + "过",
        "旧" + "伤",
        "受" + "伤",
        "扭" + "伤",
        "估" + "计",
        "可" + "能是",
        "因" + "为",
        "导" + "致",
    )

    private val RECOMPUTE_TERMS: List<String> = listOf(
        "重" + "算",
        "自" + "己算",
        "按" + "质量算",
        "算" + "重力",
        "推" + "算",
    )

    fun causeHits(text: String): List<String> = CAUSE_TERMS.filter { text.contains(it) }

    fun recomputeHits(text: String): List<String> = RECOMPUTE_TERMS.filter { text.contains(it) }

    /** 裸数字也算数值：本包只给档，说明里不许带测量读数。 */
    fun hasDigit(text: String): Boolean = text.any { it.isDigit() }
}
