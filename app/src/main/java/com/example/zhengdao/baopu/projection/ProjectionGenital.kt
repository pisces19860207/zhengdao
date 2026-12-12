// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 下体结构图（阶段三）：四层叠起来。
//
//   ① 侧视轮廓：由七轴的档序（长度／粗细／弯曲）与 body-zones 的 13 区轴向／半径系数算，
//      单色线稿，不填色——它只是「形」，不是「色」。
//   ② 13 区着色＋编号：按 body-zones 的区顺序划段，每段填卡里的 zoneColors；缺色画斜纹。
//   ③ 七轴标尺：七根短条，各标「轴名＋当前档」＋档序/档数。
//   ④ 体毛示意：斜纹角度＝形状档、线距＝疏密档、虚线＝边界档；**不画一根根的毛**。
//
// 口径：档名→档序由桥（[ProjectionBridge]）按既有枚举搬进来；本文件只做
// 「档序 → 面板里占多少」的线性映射（示意，不是实测尺寸）。七轴不齐 ⇒ 整张不画。
package com.example.zhengdao.baopu.projection

import kotlin.math.max

internal object ProjectionGenital {

    private const val W = 900.0
    private const val H = 560.0
    private const val ROOT_X = 150.0
    private const val ROOT_Y = 360.0
    private const val BASE_LEN = 230.0
    private const val BASE_R = 26.0

    /** 四层整图（只在「有卡、七轴齐、非 #minor、用户点开」时进页面）。 */
    fun svg(v: ProjectionValues, ax: List<ProjectionGrade>): String = buildString {
        append("<svg id=\"genital-svg\" data-genital=\"1\" data-layers=\"4\" viewBox=\"0 0 ${W.toInt()} ${H.toInt()}\" ")
        append("width=\"100%\" role=\"img\" aria-label=\"下体结构图：轮廓／分区／七轴／体毛四层\">")
        // pattern 由页面顶部的共用 defs 提供，本图不再重复定义（同 id 两份会让浏览器取错）。
        append(layerProfile(v, ax))
        append(layerZones(v, ax))
        append(layerAxes(ax))
        append(layerHair(v))
        append("</svg>")
    }

    // ── 几何 ────────────────────────────────────────────────────────────
    private fun lenPx(ax: List<ProjectionGrade>): Double = BASE_LEN * (0.60 + 0.40 * norm(ax.first { it.key == "length" }))

    private fun rBase(ax: List<ProjectionGrade>): Double = BASE_R * (0.65 + 0.45 * norm(ax.first { it.key == "girth" }))

    private fun curvePx(v: ProjectionValues, ax: List<ProjectionGrade>): Double {
        val deg = v.curvatureMaxDeg * norm(ax.first { it.key == "curve" })
        return BASE_LEN * kotlin.math.sin(Math.toRadians(deg)) * 0.55
    }

    private fun norm(g: ProjectionGrade): Double =
        if (g.missing || g.steps <= 1) 0.0 else (g.level ?: 0).toDouble() / (g.steps - 1)

    private fun xOf(a: Double, len: Double) = ROOT_X + a * len

    private fun yOf(a: Double, bend: Double) = ROOT_Y - bend * a * a

    private fun shaftFactor(v: ProjectionValues): Double =
        v.genitalZones.firstOrNull { it.id == "shaft" }?.radiusFactor ?: 0.70

    private fun radiusOf(v: ProjectionValues, zoneId: String, r0: Double): Double {
        val z = v.genitalZones.firstOrNull { it.id == zoneId } ?: return r0
        return r0 * z.radiusFactor / shaftFactor(v)
    }

    // ── ① 侧视轮廓 ──────────────────────────────────────────────────────
    private fun layerProfile(v: ProjectionValues, ax: List<ProjectionGrade>): String {
        if (v.genitalZones.isEmpty()) return ""
        val len = lenPx(ax)
        val r0 = rBase(ax)
        val bend = curvePx(v, ax)
        val top = StringBuilder()
        val bottom = StringBuilder()
        val samples = (0..40).map { i -> -0.34 + 1.34 * i / 40.0 }
        for ((i, a) in samples.withIndex()) {
            val r = profileRadius(v, a, r0)
            val x = xOf(a, len)
            val y = yOf(a, bend)
            top.append(if (i == 0) "M " else " L ").append(p(x)).append(' ').append(p(y - r))
            bottom.append(if (i == 0) "M " else " L ").append(p(x)).append(' ').append(p(y + r))
        }
        val tipTop = profileRadius(v, 1.0, r0)
        return "<g id=\"gen-profile\" data-layer=\"1\" fill=\"none\" stroke=\"#111827\" stroke-width=\"1.6\">" +
            "<path d=\"$top\"/><path d=\"$bottom\"/>" +
            "<path d=\"M ${p(xOf(1.0, len))} ${p(yOf(1.0, bend) - tipTop)} L ${p(xOf(1.0, len))} ${p(yOf(1.0, bend) + tipTop)}\"/>" +
            "</g>"
    }

    /** 轮廓半径：该轴位上「覆盖它的区」里最大半径（区可重叠，取包络）。
     *  只取轴上 0..1 的各区：阴囊／睾丸／精索在根部之后（负轴向），耻骨区在根部之前，
     *  它们不是柱身的包络，混进来会把根部吹成一个球。 */
    private val PROFILE_ZONES = setOf("radix", "shaft", "glans", "corona", "sulcus", "prepuce")

    private fun profileRadius(v: ProjectionValues, a: Double, r0: Double): Double {
        var r = 0.0
        for (z in v.genitalZones) {
            if (z.id !in PROFILE_ZONES) continue
            if (a + 1e-9 < z.axialFrom || a - 1e-9 > z.axialTo) continue
            r = max(r, r0 * z.radiusFactor / shaftFactor(v))
        }
        return if (r <= 0.0) r0 * 0.6 else r
    }

    // ── ② 13 区着色＋编号 ───────────────────────────────────────────────
    private fun layerZones(v: ProjectionValues, ax: List<ProjectionGrade>): String {
        val len = lenPx(ax)
        val r0 = rBase(ax)
        val bend = curvePx(v, ax)
        val sb = StringBuilder("<g id=\"gen-zones\" data-layer=\"2\">")
        for ((n0, z) in v.genitalZones.withIndex()) {
            val n = n0 + 1
            val hex = v.hexOf(z.id)
            val a0 = z.axialFrom
            val a1 = z.axialTo
            val r = radiusOf(v, z.id, r0)
            val fill = if (hex != null && ProjectionSvg.validHex(hex)) hex else "url(#hatch)"
            if (z.id == "scrotum" || z.id == "testis" || z.id == "cord") {
                // 这三区在根部之后（负轴向）：画在轴下方，才读得出「挂在下面」而不是「根部一个球」。
                val cx = xOf((a0 + a1) / 2.0, len)
                val cy = yOf((a0 + a1) / 2.0, bend) + r * 1.9
                sb.append("<ellipse data-zone=\"${z.id}\" cx=\"${p(cx)}\" cy=\"${p(cy)}\" rx=\"${p(r)}\" ry=\"${p(r * 0.92)}\" ")
                    .append("fill=\"$fill\" fill-opacity=\"0.85\" stroke=\"#374151\" stroke-width=\"0.8\"/>")
            } else {
                val x0 = xOf(a0, len)
                val x1 = xOf(a1, len)
                val y0 = yOf(a0, bend)
                val y1 = yOf(a1, bend)
                sb.append("<path data-zone=\"${z.id}\" d=\"M ${p(x0)} ${p(y0 - r)} L ${p(x1)} ${p(y1 - r)} ")
                    .append("L ${p(x1)} ${p(y1 + r)} L ${p(x0)} ${p(y0 + r)} Z\" fill=\"$fill\" ")
                    .append("fill-opacity=\"0.9\" stroke=\"#374151\" stroke-width=\"0.8\"/>")
            }
            val mx = xOf((a0 + a1) / 2.0, len)
            // 编号错开三档：区在轴端很密（8–13 号挤在 0.8–1），不错开就糊成一团。
            val my = yOf((a0 + a1) / 2.0, bend) - r - 12 - (n % 3) * 16
            sb.append("<circle cx=\"${p(mx)}\" cy=\"${p(my)}\" r=\"9\" fill=\"#ffffff\" stroke=\"#111827\" stroke-width=\"0.8\"/>")
            sb.append("<text x=\"${p(mx)}\" y=\"${p(my + 3.5)}\" text-anchor=\"middle\" font-size=\"10\" fill=\"#111827\">$n</text>")
        }
        sb.append("</g>")
        return sb.toString()
    }

    // ── ③ 七轴标尺 ──────────────────────────────────────────────────────
    private fun layerAxes(ax: List<ProjectionGrade>): String {
        val sb = StringBuilder("<g id=\"gen-axes\" data-layer=\"3\" data-axis-count=\"7\">")
        var y = 60.0
        for (a in ax) {
            val w = 250.0
            val filled = w * ((a.level ?: 0) + 1).toDouble() / a.steps.toDouble()
            sb.append("<g class=\"gaxis\" data-axis=\"${a.key}\" data-value=\"${ProjectionSvg.esc(a.word ?: "—")}\">")
            sb.append("<text x=\"470\" y=\"${p(y)}\" font-size=\"12\" fill=\"#111827\">${a.cn}</text>")
            sb.append("<rect x=\"510\" y=\"${p(y - 10)}\" width=\"${p(w)}\" height=\"14\" fill=\"#f3f4f6\" stroke=\"#d1d5db\"/>")
            sb.append("<rect x=\"510\" y=\"${p(y - 10)}\" width=\"${p(filled)}\" height=\"14\" fill=\"#9ca3af\"/>")
            sb.append("<text x=\"${p(510 + w + 10)}\" y=\"${p(y)}\" font-size=\"12\" fill=\"#111827\">")
                .append(ProjectionSvg.esc(a.word ?: "—")).append("（${(a.level ?: 0) + 1}/${a.steps} 档）</text></g>")
            y += 46
        }
        sb.append("</g>")
        return sb.toString()
    }

    // ── ④ 体毛示意 ──────────────────────────────────────────────────────
    private fun layerHair(v: ProjectionValues): String {
        val x0 = ROOT_X - 60
        val y0 = ROOT_Y + 150
        val w = 200.0
        val h = 80.0
        val hair = v.hair
        if (hair.missing) {
            return "<g id=\"gen-hair\" data-layer=\"4\" data-missing=\"1\">" +
                ProjectionSvg.dashedRect(x0, y0, w, h, "缺：体毛三档不全") + "</g>"
        }
        val stroke = if (hair.dashedBoundary) {
            "stroke=\"#6b7280\" stroke-dasharray=\"6 4\" fill=\"none\""
        } else {
            "stroke=\"#6b7280\" fill=\"none\""
        }
        return "<g id=\"gen-hair\" data-layer=\"4\" data-missing=\"0\" data-shape=\"${ProjectionSvg.esc(hair.shape!!)}\" " +
            "data-density=\"${ProjectionSvg.esc(hair.density!!)}\" data-edge=\"${ProjectionSvg.esc(hair.edge!!)}\" " +
            "data-angle=\"${hair.angleDeg}\" data-gap=\"${hair.gapPx}\" data-item-count=\"0\">" +
            "<rect x=\"${p(x0)}\" y=\"${p(y0)}\" width=\"${p(w)}\" height=\"${p(h)}\" " +
            "fill=\"url(#hair-${hair.angleDeg}-${hair.gapPx})\"/> " +
            "<rect x=\"${p(x0)}\" y=\"${p(y0)}\" width=\"${p(w)}\" height=\"${p(h)}\" $stroke/>" +
            "<text x=\"${p(x0)}\" y=\"${p(y0 + h + 14)}\" font-size=\"10\" fill=\"#6b7280\">体毛示意：角度＝形状、线距＝疏密、虚线＝边界；不画单根</text>" +
            "</g>"
    }

    private fun p(v: Double) = ProjectionSvg.num(v)
}
