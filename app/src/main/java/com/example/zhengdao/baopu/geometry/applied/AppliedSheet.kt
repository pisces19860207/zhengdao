// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十九批 · 唯一机读出口：一行结论。
// 出口只有 [AppliedResult.line]：三态 + 代码 + 理由 + 前提清单 + 公式出处 + 阻断/缺参，
// 构造时与出线时都过 [AppliedGuard]。判定要说清"在什么前提下"，不许裸给"能/不能"。
package com.example.zhengdao.baopu.geometry.applied

/**
 * 一行判定。数值留在 [AppliedFinding] 里给判据与 984 基准读，line() 是给人看的可读行。
 * 出处（公式）写进 line()：本单要的就是"结论必带公式与前提"。
 */
data class AppliedResult(val finding: AppliedFinding) {

    /** 唯一出口：构造与出线各过一次口径闸。 */
    fun line(): String {
        val f = finding
        val text = LINE_HEAD + " " + listOfNotNull(
            "结论=" + f.verdict.label,
            "代码=" + f.code,
            "理由=" + f.why,
            "前提=[" + f.premises.joinToString("；") + "]",
            "公式=" + f.formula,
            if (f.blockers.isNotEmpty()) "阻断=[" + f.blockers.joinToString("；") + "]" else null,
            if (f.missing.isNotEmpty()) "缺参=[" + f.missing.joinToString("；") + "]" else null,
        ).joinToString("｜")
        AppliedGuard.rejectAll(text)
        return text
    }

    companion object {
        const val LINE_HEAD: String = "[几何应用]"

        /** 便捷入口：判定 + 包壳一次完成。 */
        fun of(gate: Gate, pole: Pole, space: Space): AppliedResult =
            AppliedResult(AppliedJudge.check(gate, pole, space))
    }
}
