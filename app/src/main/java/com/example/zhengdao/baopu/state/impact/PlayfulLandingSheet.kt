// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十八批 · 玩闹落点估计出口：把结果渲染成可读文本（一行版＋全表版）。
// 出口文本不出现百分比、不出现点值落点、不出现单值后果、不出现医学判断词。
package com.example.zhengdao.baopu.state.impact

internal object PlayfulLandingSheet {

    /** 一行出口：落点集合（概率方向）｜后果档范围｜护住档｜失控/认知档。 */
    fun line(r: PlayfulResult): String = buildString {
        append("玩闹落点估计(898)｜")
        append(zonesByDirection(r))
        append("｜后果档范围=").append(r.impactTier.describe())
        append("｜").append(r.guardAction.line())
        append("｜失控档=").append(r.forceControl.label)
        append("｜认知=").append(r.awareness.label)
        if (r.rare) append("｜罕见")
    }

    /** 全表出口：集合＋范围＋依据＋判定顺序＋不确定性＋护住＋失控/认知/事后＋缓冲。 */
    fun render(r: PlayfulResult): String = buildString {
        appendLine("玩闹落点估计（898 · 家庭玩闹语境；不做医学判断）")
        appendLine("落点集合（集合＋概率方向，不给百分比/不给点值）：")
        appendLine("  " + zonesByDirection(r))
        appendLine("后果档范围：${r.impactTier.describe()}" + if (r.rare) "｜罕见" else "")
        r.tierBasis.forEach { appendLine("  依据：$it") }
        appendLine("判定顺序：" + r.order.joinToString(" → "))
        appendLine("不确定性（落点无法精确预判）：" + r.uncertainty.joinToString("；"))
        appendLine("护住动作：${r.guardAction.line()}｜真实里多数会被护住")
        appendLine("失控档：${r.forceControl.label}（${r.forceControl.note}）")
        appendLine("认知：${r.awareness.label}（只影响事后反应，不影响后果档）")
        appendLine("事后：${r.aftermath.line()}")
        appendLine("缓冲层（先减档后判后果）：${r.cushionNote}")
        if (r.distortionNotes.isNotEmpty()) appendLine("提示：${r.distortionNotes.joinToString("；")}")
    }

    private fun zonesByDirection(r: PlayfulResult): String =
        ZoneDirection.entries.reversed().mapNotNull { dir ->
            val names = r.likelyZones.filter { it.direction == dir }.map { it.zone.label }
            if (names.isEmpty()) null else "${dir.label}=${names.joinToString("、")}"
        }.joinToString("｜")
}