// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零七十二批 · 779 补八：唯一出口（805 BodyPartGuard 口径）。
// 结论与四体征明细在这里合成，出门过 805 两道闸（不出长度／面积／百分比，不做诊断）。
// 写的人不许在别处另拼一句——尤其不许拼出医疗建议（R4）。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 嵌顿结论的唯一出口。 */
internal object IncarcerationGuard {

    /**
     * 一行机读快照：结论一行 + 每条明细一行；出门过 805。
     * 口径与 779 的 `EntryGuard` 一致：不出长度／面积／百分比，不做诊断。
     */
    fun line(verdict: IncarcerationVerdict): String {
        val out = buildString {
            append(verdict.line())
            verdict.findings.forEach { append('\n').append(it.line()) }
        }
        BodyPartGuard.rejectMeasures(out)
        BodyPartGuard.rejectDiagnosis(out)
        return out
    }

    /** 明细原样转出（供上层筛红）。 */
    fun findings(verdict: IncarcerationVerdict): List<IncarcFinding> = verdict.findings
}
