// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十八批 · 文本闸门：全身受限词（G2）、绝对掏不出词（G3）。
// 词表一律拼接写，免得源码门禁扫到自己的黑名单就自咬（沿用 805/926 做法）。
// 只认字面命中，不做语义扩展；不评价体位与方式。
package com.example.zhengdao.baopu.state.garment

internal object GarmentStateGuard {

    /** G2：把受限点写成「全身/动不了」的措辞。 */
    private val WHOLE_BODY_TERMS: List<String> = listOf(
        "整" + "个人被卡",
        "整" + "个人动不了",
        "全" + "身受限",
        "全" + "身都僵",
        "全" + "身僵住",
        "无" + "法大幅度",
        "动" + "不了",
    )

    /** G3：把「很费劲」写成「绝对掏不出」的措辞。 */
    private val IMPOSSIBLE_TERMS: List<String> = listOf(
        "绝" + "对掏不",
        "根" + "本掏不",
        "怎" + "么都掏不",
        "无" + "论如何都",
        "绝" + "无可能",
        "不" + "可能掏",
    )

    fun wholeBodyHit(text: String): String? = WHOLE_BODY_TERMS.firstOrNull { text.contains(it) }

    fun impossibleHit(text: String): String? = IMPOSSIBLE_TERMS.firstOrNull { text.contains(it) }
}
