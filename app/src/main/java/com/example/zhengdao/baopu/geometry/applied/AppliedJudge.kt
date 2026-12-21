// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十九批 · 几何应用题判定器 · 闭式解核心。
//
// 本单最重要的一步：先定义"能不能通过"。
// 理想细杆（D=0）沿穿行方向推进时，杆的横截面是一个点；直线通道里长度本身不构成限制
// ——10 m 细杆能过 4 m 门。真正的限制只有三条：①门洞内净空（高/宽要容得下杆的横截面）；
// ②门外空间与转角（杆要在门外摆平才能对准通道）；③杆的刚性（弯杆不按本模型）。
//
// 判据全部是解析式，零采样、零随机、零迭代逼近。"跑很多次都行"不是判据，是没判据。
// 判不出就不判：任何必需参数缺失或被污染，一律 INSUFFICIENT，不拿默认值凑结论。
package com.example.zhengdao.baopu.geometry.applied

import kotlin.math.hypot
import kotlin.math.sqrt

/** 公式出处：每条判据都挂得到一条可手算的解析式，G3 的机器落点。 */
object AppliedFormulas {
    const val F1: String = "F1 通道投影：细杆沿穿行方向推进，横截面为点；矩形通道内可用包络＝min(H,W)（短边）"
    const val F2: String = "F2 截面包含：直径 D 的圆盘能过矩形洞 ⇔ D ≤ min(H,W)（圆盘直径不超过短边）"
    const val F3: String = "F3 摆杆条件：杆需在门外完成对中，所需净空 ≥ 杆长 L；无净空则不能对中"
    const val F4: String = "F4 平面斜放上界：门平面内可容纳中心线长＝门洞对角线 sqrt(H²+W²)；最小倾角下平面投影 L·sinθ_min 超过它则无法斜放"
    const val F5: String = "F5 带粗杆的平面斜放上界：直径 D 的杆在门平面内可容纳中心线长 ≤ sqrt((H−D)²+(W−D)²)；平面投影须不超过它"
    const val F6: String = "F6 墙厚约束（斜放）：最小倾角 θ_min=arccos(clear/L)，需 L·sinθ_min ≤ √((H−D)²+(W−D)²) 且 T·tanθ_min ≤ max(H−D,W−D)"
    const val F7: String = "F7 转向可行性：刚体杆在门外转到对准通道所需转向半径 ≥ L/2（圆形可转区直径须容下杆长）"

    val ALL: List<String> = listOf(F1, F2, F3, F4, F5, F6, F7)
}

/**
 * 从模型参数推出三态判定。纯函数：同输入同输出，不读时钟、不读盘、不调模型。
 *
 * 判定顺序固定（先缺参 → 再几何非法 → 再解析判定），保证 G5：缺参时不给任何结论。
 */
object AppliedJudge {

    /** 前提清单：结论成立所依赖的全部假设，G2 的机器落点。 */
    val BASE_PREMISES: List<String> = listOf(
        "杆为刚体（rigid=true）",
        "门洞为矩形通孔，H/W 为正有限数",
        "杆沿穿行方向推进，可按需要旋转对中",
        "门外净空按 Space 给定，未给则不脑补",
    )

    fun check(gate: Gate, pole: Pole, space: Space): AppliedFinding {
        val missing = collectMissing(gate, pole, space)
        if (missing.isNotEmpty()) return insufficient(missing)

        val h = gate.h!!; val w = gate.w!!; val t = gate.t!!
        val l = pole.l!!; val d = pole.d!!; val rigid = pole.rigid!!
        val clear = space.outsideClearance!!; val turn = space.turnRadius!!

        if (!validLength(h) || !validLength(w) || !validLength(l) || !validDiameter(d)) {
            return malformed(h, w, l, d)
        }
        if (!validThickness(t)) return malformedWall(t)
        if (!validClearance(clear) || !validClearance(turn)) return malformedSpace(clear, turn)
        if (!rigid) return outOfScope()

        return solve(h, w, t, l, d, clear, turn)
    }

    /**
     * 闭式解 [solve]：
     * ① 截面先过 [F2]：D > min(H,W) ⇒ 通道本身放不下 ⇒ 不能过（与门外空间无关）。
     * ② 净空 ≥ L：先过 [F7] 转向可行性闸（turnRadius ≥ L/2，不足判 TURN_RADIUS_TOO_SMALL），
     *    再按 [F1]/[F3] 轴向直推判 AXIAL_CLEAR（理想细杆沿轴直推，墙厚 T 不构成约束）。
     * ③ 净空 < L 时杆无法在门外摆平，只能斜着穿门（[solveInPlaneDiagonal]）：
     *    最小倾角 θ_min=arccos(clear/L)，平面投影 proj=L·sinθ_min 须放得进门洞对角线 [F4]/[F5]
     *    （细杆 sqrt(H²+W²)，粗杆 sqrt((H−D)²+(W−D)²)），且墙厚偏移 T·tanθ_min 须放得进
     *    max(H−D,W−D)（[F6]）；任一条不满足即不能过，阻断条件逐条写明。
     * 注：斜放分支不验证门外摆角（turnRadius 不参与，模型边界见 AppliedSheet §模型边界）。
     */
    private fun solve(
        h: Double, w: Double, t: Double, l: Double, d: Double,
        clear: Double, turn: Double,
    ): AppliedFinding {
        val short = minOf(h, w)
        val premises = BASE_PREMISES + listOf(
            "门洞 H=" + fmt(h) + " W=" + fmt(w) + " 墙厚 T=" + fmt(t),
            "杆 L=" + fmt(l) + " D=" + fmt(d),
            "门外净空=" + fmt(clear) + " 转向半径=" + fmt(turn),
        )

        if (d > short) {
            return cannot(
                code = "SECTION_TOO_THICK",
                why = "杆直径 D=" + fmt(d) + " 超过门洞短边 min(H,W)=" + fmt(short) +
                    "：通道横截面放不下，与杆长、门外空间无关",
                premises = premises,
                blockers = listOf(
                    "F2 未满足：D ≤ min(H,W)",
                    "实测 D=" + fmt(d) + " > " + fmt(short),
                ),
                formula = AppliedFormulas.F2,
            )
        }

        if (clear >= l) {
            if (turn < l / 2.0) {
                val need = l / 2.0
                return cannot(
                    code = "TURN_RADIUS_TOO_SMALL",
                    why = "门外净空 " + fmt(clear) + " ≥ 杆长 " + fmt(l) +
                        "，但转向半径 " + fmt(turn) + " < L/2=" + fmt(need) +
                        "：门外摆不出对准通道所需角度，直推前提不成立",
                    premises = premises,
                    blockers = listOf(
                        "F7 未满足：转向半径 " + fmt(turn) + " < L/2=" + fmt(need),
                    ),
                    formula = AppliedFormulas.F7,
                )
            }
            return can(
                code = "AXIAL_CLEAR",
                why = "理想细杆沿穿行方向直推，横截面为一个点；门外净空 " + fmt(clear) +
                    " ≥ 杆长 " + fmt(l) + "，杆可先摆平对准通道。长度 L 本身不构成限制" +
                    if (d == 0.0) "（D=0，纯细杆）" else "（D=" + fmt(d) + " ≤ 短边 " + fmt(short) + "）",
                premises = premises,
                formula = AppliedFormulas.F1 + "；" + AppliedFormulas.F3,
            )
        }

        return solveInPlaneDiagonal(h, w, t, l, d, clear, premises)
    }

    /**
     * 净空 < L：杆无法在门外轴向对中；退到门平面内斜放并计入墙厚 T（F6）。
     * 杆以最小倾角 θ_min=arccos(clear/L) 穿墙（cosθ_min=clear/L），此时
     * 平面投影 proj=L·sinθ_min=sqrt(L²−clear²)，进出口在门平面错开 T·tanθ_min=T·proj/clear。
     * 两项同时满足才可斜放：proj ≤ 可用对角线，且 T·proj/clear ≤ max(H−D,W−D)。
     */
    private fun solveInPlaneDiagonal(
        h: Double, w: Double, t: Double, l: Double, d: Double,
        clear: Double, premises: List<String>,
    ): AppliedFinding {
        val sideH = h - d
        val sideW = w - d
        val diag = if (d == 0.0) apertureDiagonal(h, w) else hypot(sideH, sideW)
        val span = maxOf(sideH, sideW)
        val proj = if (clear == 0.0) l else sqrt(maxOf(0.0, l * l - clear * clear))
        val fitsPlane = proj <= diag
        val offsetOk = wallOffsetFits(t, clear, proj, span)
        val offsetText = wallOffsetText(t, clear, proj)
        val channel = if (d == 0.0) AppliedFormulas.F4 else AppliedFormulas.F5
        val baseWhy = "门外净空 " + fmt(clear) + " < 杆长 " + fmt(l) +
            "，最小倾角下平面投影 " + fmt(proj) + "，门平面可容纳中心线长 " + fmt(diag) +
            "；墙厚 T=" + fmt(t) + " 需门平面偏移 " + offsetText + " ≤ 可用偏移 " + fmt(span)
        if (fitsPlane && offsetOk) {
            return can(
                code = "IN_PLANE_DIAGONAL",
                why = baseWhy + "，可斜放通过",
                premises = premises,
                formula = channel + "；" + AppliedFormulas.F6,
            )
        }
        if (fitsPlane) {
            return cannot(
                code = "WALL_BLOCKED_DIAGONAL",
                why = baseWhy + "：厚墙下进出口错位超出截面",
                premises = premises,
                blockers = listOf(
                    "F6 未满足：墙厚 T=" + fmt(t) + " 时 T·tanθ_min 偏移 " + offsetText +
                        " > 可用偏移 " + fmt(span),
                ),
                formula = channel + "；" + AppliedFormulas.F6,
            )
        }
        val blockers = ArrayList<String>(2)
        blockers += channel + " 未满足：平面投影 " + fmt(proj) + " > 可容纳长 " + fmt(diag) +
            "（F3 亦未满足：门外净空 " + fmt(clear) + " < L=" + fmt(l) + "）"
        if (!offsetOk) {
            blockers += "F6 未满足：墙厚 T=" + fmt(t) + " 时门平面偏移 " + offsetText +
                " > 可用偏移 " + fmt(span)
        }
        return cannot(
            code = "NO_ROOM_AND_TOO_LONG",
            why = baseWhy + "，两条路都不成立",
            premises = premises,
            blockers = blockers,
            formula = channel + "；" + AppliedFormulas.F6,
        )
    }

    private fun wallOffsetFits(t: Double, clear: Double, proj: Double, span: Double): Boolean = when {
        t == 0.0 -> true
        clear == 0.0 -> false
        else -> t * proj / clear <= span
    }

    private fun wallOffsetText(t: Double, clear: Double, proj: Double): String = when {
        t == 0.0 -> "0（薄门 T=0）"
        clear == 0.0 -> "∞（T=" + fmt(t) + "、净空=0 ⇒ θ_min=90°）"
        else -> fmt(t * proj / clear)
    }

    /** 墙厚允许 0：0 表示薄门极限（F4/F6 的 T=0 边界），不允许负、Inf、NaN。 */
    private fun validThickness(v: Double?): Boolean = v != null && v.isFinite() && v >= 0.0

    private fun collectMissing(gate: Gate, pole: Pole, space: Space): List<String> {
        val out = ArrayList<String>(8)
        if (!validLength(gate.h)) out += "门高 H"
        if (!validLength(gate.w)) out += "门宽 W"
        if (!validThickness(gate.t)) out += "墙厚 T"
        if (!validLength(pole.l)) out += "杆长 L"
        if (pole.d == null) out += "杆直径 D"
        if (pole.rigid == null) out += "杆是否刚体"
        if (space.outsideClearance == null) out += "门外净空 outsideClearance"
        if (space.turnRadius == null) out += "门外转向半径 turnRadius"
        return out
    }

    private fun insufficient(missing: List<String>): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.INSUFFICIENT,
        code = "ABSENT_PARAMETERS",
        why = "条件不足：" + missing.joinToString("、") + " 未给或非法；不补默认值、不给结论",
        missing = missing,
        formula = "G5：缺参不判",
    )

    private fun malformed(h: Double?, w: Double?, l: Double?, d: Double?): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.INSUFFICIENT,
        code = "ABSENT_GEOMETRY",
        why = "门洞或杆长不是正有限数（H=" + fmtN(h) + " W=" + fmtN(w) + " L=" + fmtN(l) +
            " D=" + fmtN(d) + "），几何不成立，不判",
        missing = listOf("合法的 H/W/L/D"),
        formula = "G5：非法输入不判",
    )

    private fun malformedWall(t: Double): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.INSUFFICIENT,
        code = "ABSENT_WALL",
        why = "墙厚 T=" + fmt(t) + " 不是非负有限数，通道不成立，不判",
        missing = listOf("合法的墙厚 T"),
        formula = "G5：非法输入不判",
    )

    private fun malformedSpace(clear: Double?, turn: Double?): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.INSUFFICIENT,
        code = "ABSENT_SPACE",
        why = "门外净空或转向半径非法（净空=" + fmtN(clear) + " 转向=" + fmtN(turn) + "），不判",
        missing = listOf("合法的门外净空与转向半径"),
        formula = "G5：非法输入不判",
    )

    private fun outOfScope(): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.INSUFFICIENT,
        code = "ABSENT_NON_RIGID",
        why = "杆为非刚体：柔性杆/流体的通过判定不在本判定器边界内，不判断、不外推",
        missing = listOf("刚体杆（rigid=true）"),
        formula = "边界：只做刚体细杆穿矩形洞",
    )

    private fun can(
        code: String, why: String, premises: List<String>, formula: String,
    ): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.CAN_PASS,
        code = code,
        why = why,
        premises = premises,
        formula = formula,
    )

    private fun cannot(
        code: String, why: String, premises: List<String>, blockers: List<String>, formula: String,
    ): AppliedFinding = AppliedFinding(
        verdict = AppliedVerdict.CANNOT_PASS,
        code = code,
        why = why,
        premises = premises,
        blockers = blockers,
        formula = formula,
    )

    private fun fmtN(v: Double?): String = v?.let(::fmt) ?: "null"
}
