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
 *
 * ## 模型边界（998 · 989 参数复查后的诚实口径）
 *
 * 当前模型 = 刚体直杆 × 矩形直通孔 × 标量门外净空/转向半径；闭式解析，零采样、零迭代。
 * 989 旧口径有两条「简化前提被当成结论」：薄门（T 不参与）+ 可任意摆角（turnRadius 不参与）。
 * 这两条在下面两种场景会失真，998 起分别收紧：
 *
 * - **薄门假设（T 不参与）**：只在 AXIAL_CLEAR 分支保留——理想细杆沿通道轴直推，墙厚不构成约束。
 *   **厚墙会失真**：IN_PLANE_DIAGONAL 分支旧式用薄门对角线 sqrt(H²+W²)（F4/F5），忽略杆在通道内
 *   倾斜时进出口两点在门平面错开 T·tanθ；墙越厚 / 净空越小，门洞截面越容不下这段错位。
 *   998 起该分支计入 F6：最小倾角 θ_min=arccos(clear/L)，要求平面投影 L·sinθ_min 不超过可用对角线
 *   且 T·tanθ_min ≤ max(H−D, W−D)（沿宽或沿高取较优方向；粗杆先减 D）。
 *
 * - **可任意摆角（turnRadius 不参与）**：只在 IN_PLANE_DIAGONAL 分支保留——该分支不验证门外摆角。
 *   **窄外场会失真**：门外净空 ≥ L 只说明杆放得下，不说明杆转得动；从持握方向转到对准通道
 *   轴向需要空间，转向半径不足时根本摆不出那个角度。998 起 AXIAL_CLEAR 前加 F7 闸：
 *   turnRadius ≥ L/2（刚体杆在圆形可转区内的最小转向半径），不足判 TURN_RADIUS_TOO_SMALL。
 *
 * 仍不建模：完整三维扫掠 / 连续路径规划、柔性杆与流体、净空/转向区的非圆非矩形一般形状、
 * 摩擦重力支撑点、多杆协同；这些都不在当前闭式解边界内。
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
