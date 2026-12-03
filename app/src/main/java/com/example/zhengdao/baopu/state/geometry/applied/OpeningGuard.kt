// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百四十二批 · 孔位约束：唯一出口（805 BodyPartGuard 口径）。
// 三态结论、穿帮清单、可见范围在这里合成一行机读快照；写的人不许在别处另拼一句。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.view.Visibility

/** 明细严重度：过／提示／红（借 860 的写法，不新造可见三态）。 */
internal enum class OpeningFindingState(val label: String) {
    PASS("通过"),
    HINT("提示"),
    RED("红"),
}

/** 一条明细：状态 ＋ 稳定代号 ＋ 人话细节。 */
internal data class OpeningFinding(
    val state: OpeningFindingState,
    val code: String,
    val detail: String,
) {
    fun line(): String = "${state.label}|$code|$detail"
}

/** 三态结论 + 穿帮 + 可见范围的唯一出口。 */
internal object OpeningGuard {

    /** 一行机读快照：结论一行（限缩时带出范围＋原因）、每个站位一行可见范围，供两跑逐字比对。 */
    fun line(
        verdict: OpeningVerdict,
        tells: List<Tell>,
        visibilities: List<OpeningVisibility>,
    ): String = buildString {
        append(verdict.line())
        if (verdict.scopeNarrowed) {
            append("|限缩=覆盖").append(verdict.scopeCovered.joinToString("、"))
            append("／未判").append(verdict.scopeDropped.joinToString("、"))
            append("|原因=").append(verdict.scopeLimitedReason)
        }
        append("|穿帮=").append(if (tells.isEmpty()) "无" else tells.joinToString("、") { it.code.label })
        visibilities.forEach { append('\n').append(it.line()) }
    }

    /** 明细：三态本体 + 每条穿帮提提示 + 每个视野外提提示。 */
    fun findings(
        verdict: OpeningVerdict,
        tells: List<Tell>,
        visibilities: List<OpeningVisibility>,
    ): List<OpeningFinding> {
        val out = ArrayList<OpeningFinding>()
        out += when (verdict.state) {
            OpeningState.PASS -> OpeningFinding(OpeningFindingState.PASS, "能过", verdict.params.line())
            OpeningState.BLOCKED ->
                OpeningFinding(OpeningFindingState.RED, "不能过", verdict.blockers.joinToString("、") { it.label })
            OpeningState.ABSENT ->
                OpeningFinding(OpeningFindingState.HINT, "条件不足", "缺：" + verdict.missing.joinToString("、"))
        }
        tells.forEach { out += OpeningFinding(OpeningFindingState.HINT, it.code.label, it.detail) }
        visibilities.filter { it.band == Visibility.OUTSIDE }.forEach {
            out += OpeningFinding(OpeningFindingState.HINT, "视野外", "${it.stance.label} 从${it.fov.label}视锥看不到孔")
        }
        return out
    }
}
