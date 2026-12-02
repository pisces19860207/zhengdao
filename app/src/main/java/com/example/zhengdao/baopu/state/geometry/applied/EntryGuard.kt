// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百七十九批 · 进入可行性判定器：唯一出口（805 BodyPartGuard 口径）。
// 结论、D_eff、进出两栏、平方立方在这里合成一行机读快照；出门过 805 两道闸
// （不出长度／面积／百分比，不做诊断）。写的人不许在别处另拼一句。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 明细严重度：过／提示／红。 */
internal enum class EntryFindingState(val label: String) {
    PASS("通过"),
    HINT("提示"),
    RED("红"),
}

/** 一条明细：状态 ＋ 稳定代号 ＋ 人话细节。 */
internal data class EntryFinding(
    val state: EntryFindingState,
    val code: String,
    val detail: String,
) {
    fun line(): String = "${state.label}|$code|$detail"
}

/** 进入结论 + 平方立方的唯一出口。 */
internal object EntryGuard {

    /**
     * 一行机读快照：结论一行（含 D_eff／进出两栏），平方立方另起一行。
     * 出门过 805：不出长度／面积／百分比（[BodyPartGuard.rejectMeasures]），不做诊断（[BodyPartGuard.rejectDiagnosis]）。
     */
    fun line(verdict: EntryVerdict, scale: ScaleVerdict? = null): String {
        val out = buildString {
            append(verdict.line())
            if (scale != null) append('\n').append(scale.line())
        }
        BodyPartGuard.rejectMeasures(out)
        BodyPartGuard.rejectDiagnosis(out)
        return out
    }

    /** 明细：结论一档 + 进出两栏（有则加）+ 平方立方（有则加）。 */
    fun findings(verdict: EntryVerdict, scale: ScaleVerdict? = null): List<EntryFinding> {
        val out = ArrayList<EntryFinding>()
        out += when (verdict.state) {
            EntryState.PASS -> EntryFinding(EntryFindingState.PASS, "能过", verdict.reason)
            EntryState.OVER_BUDGET -> EntryFinding(EntryFindingState.RED, "超预算", verdict.reason)
            EntryState.UNBENDABLE -> EntryFinding(EntryFindingState.RED, "不可弯", verdict.reason)
            EntryState.NOFIT -> EntryFinding(EntryFindingState.RED, "硬限", verdict.reason)
            EntryState.ABSENT ->
                EntryFinding(EntryFindingState.HINT, "条件不足", "缺：" + verdict.params.missing.joinToString("、"))
        }
        val enter = verdict.enterVerdict
        val exit = verdict.exitVerdict
        if (enter != null && exit != null) {
            out += EntryFinding(
                EntryFindingState.HINT,
                "进出两栏",
                "进=${enter.label}／出=${exit.label}" +
                    (verdict.exitPlan?.let { "（${it.label}）" } ?: ""),
            )
        }
        if (scale != null) {
            out += EntryFinding(
                if (scale.feasible) EntryFindingState.HINT else EntryFindingState.RED,
                "平方立方",
                scale.note,
            )
        }
        return out
    }
}
