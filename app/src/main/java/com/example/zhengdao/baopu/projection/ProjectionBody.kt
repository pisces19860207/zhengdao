// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 体型（阶段二）：剪影、头身比网格、火柴人。
//
// 口径：几何**全部来自 660 现算的 cm 值**（[ProjectionBodyShape]；660 读的是 995 的
// body-proportions 表：肩峰比、头身比、躯干四截面、四肢半径、软组织与肌肉系数）。
// 本文件只做「cm → px」的线性映射与折线拼接——这是投影，不是量测。
//
// 三条硬口径：① 单色填充、不画细节；② 缺数就不出图（调用方画「缺」框）；③ 火柴人只有站姿。
package com.example.zhengdao.baopu.projection

import kotlin.math.abs
import kotlin.math.max

/** 画布：4px/cm；0cm 在 y=860，190cm 落在 y=100。高矮直接由总高体现。 */
internal object ProjectionCanvas {
    const val PX_PER_CM = 4.0
    const val CX = 210.0
    const val GROUND_Y = 860.0
    const val WIDTH = 420.0
    const val HEIGHT = 900.0
    const val SIDE_WIDTH = 260.0

    fun x(cm: Double): Double = CX + cm * PX_PER_CM

    fun y(cm: Double): Double = GROUND_Y - cm * PX_PER_CM
}

internal object ProjectionBody {

    /** 正视剪影：一个 `<g>`，全是同色 path（单色填充，无描边、无细节）。 */
    fun front(b: ProjectionBodyShape): String =
        "<g id=\"body-front\" data-view=\"front\" fill=\"#4b5563\" stroke=\"none\"><path d=\"${frontPath(b)}\"/></g>"

    /**
     * 侧视剪影：厚度来自 995 四截面的 thickness；脚向前伸。
     * 用「几个同色实心块叠成一个 g」而不是一根大 path——拼一根容易在腰、臀接缝处漏出白缝。
     */
    fun side(b: ProjectionBodyShape): String = buildString {
        append("<g id=\"body-side\" data-view=\"side\" fill=\"#4b5563\" stroke=\"none\">")
        // 头（侧视仍是一个椭圆：卡里没有侧脸形状，不编）
        append(ellipse(0.0, b.headBaseY + b.headCm / 2.0, b.radius("head"), b.headCm / 2.0))
        // 颈
        append(rectCm(-b.radius("neck"), b.neckBaseY, b.radius("neck") * 2, b.headBaseY - b.neckBaseY))
        // 躯干：背侧取 +厚/2，腹侧取 -厚/2
        val secs = b.sections.sortedBy { it.yCm }
        if (secs.isNotEmpty()) {
            val hipT = (secs.firstOrNull { it.id == "pelvis" }?.thicknessCm ?: b.waistWidthCm * 0.6) / 2.0
            val chestT = (secs.lastOrNull { it.id == "chest_upper" }?.thicknessCm ?: hipT * 2) / 2.0
            val torso = StringBuilder()
            torso.append("M ").append(p(ProjectionCanvas.x(hipT))).append(' ')
                .append(p(ProjectionCanvas.y(b.hipY)))
            for (s in secs) {
                torso.append(" L ").append(p(ProjectionCanvas.x(s.thicknessCm / 2.0))).append(' ')
                    .append(p(ProjectionCanvas.y(s.yCm)))
            }
            torso.append(" L ").append(p(ProjectionCanvas.x(chestT))).append(' ')
                .append(p(ProjectionCanvas.y(b.shoulderY)))
            torso.append(" L ").append(p(ProjectionCanvas.x(b.radius("neck")))).append(' ')
                .append(p(ProjectionCanvas.y(b.neckBaseY)))
            torso.append(" L ").append(p(ProjectionCanvas.x(-b.radius("neck")))).append(' ')
                .append(p(ProjectionCanvas.y(b.neckBaseY)))
            torso.append(" L ").append(p(ProjectionCanvas.x(-chestT))).append(' ')
                .append(p(ProjectionCanvas.y(b.shoulderY)))
            for (s in secs.reversed()) {
                torso.append(" L ").append(p(ProjectionCanvas.x(-s.thicknessCm / 2.0))).append(' ')
                    .append(p(ProjectionCanvas.y(s.yCm)))
            }
            torso.append(" L ").append(p(ProjectionCanvas.x(-hipT))).append(' ')
                .append(p(ProjectionCanvas.y(b.hipY))).append(" Z")
            append("<path d=\"").append(torso).append("\"/>")
        }
        // 腿与脚（侧视腿在躯干中线，脚向前伸）
        val thighLen = b.cm("thigh")
        val calfLen = b.cm("calf")
        val tR = b.radius("thigh")
        val cR = b.radius("calf")
        append("<path d=\"").append(limb(0.0, b.hipY, 0.0, b.hipY - thighLen, tR, tR * 0.85)).append("\"/>")
        append("<path d=\"")
            .append(limb(0.0, b.hipY - thighLen, 0.0, b.hipY - thighLen - calfLen, cR, cR * 0.8))
            .append("\"/>")
        val footR = b.radius("foot")
        val footLen = footR * 2.5
        append(rectCm(-footLen * 0.35, 0.0, footLen * 1.35, footR * 1.6))
        append("</g>")
    }

    private fun ellipse(cx: Double, cy: Double, rx: Double, ry: Double): String =
        "<ellipse cx=\"${p(ProjectionCanvas.x(cx))}\" cy=\"${p(ProjectionCanvas.y(cy))}\" " +
            "rx=\"${p(rx * ProjectionCanvas.PX_PER_CM)}\" ry=\"${p(ry * ProjectionCanvas.PX_PER_CM)}\"/>"

    private fun rectCm(x: Double, yBottom: Double, w: Double, h: Double): String =
        "<rect x=\"${p(ProjectionCanvas.x(x))}\" y=\"${p(ProjectionCanvas.y(yBottom + h))}\" " +
            "width=\"${p(w * ProjectionCanvas.PX_PER_CM)}\" height=\"${p(h * ProjectionCanvas.PX_PER_CM)}\"/>"

    fun svgFront(b: ProjectionBodyShape): String =
        "<svg id=\"body-svg\" data-body=\"1\" viewBox=\"0 0 ${ProjectionCanvas.WIDTH.toInt()} ${ProjectionCanvas.HEIGHT.toInt()}\" " +
            "width=\"420\" height=\"900\" style=\"max-width:100%\" role=\"img\" aria-label=\"体型正视剪影\">${front(b)}${grid(b)}${stick(b)}</svg>"

    fun svgSide(b: ProjectionBodyShape): String =
        "<svg id=\"body-side-svg\" data-body=\"1\" viewBox=\"0 0 ${ProjectionCanvas.SIDE_WIDTH.toInt()} ${ProjectionCanvas.HEIGHT.toInt()}\" " +
            "width=\"260\" height=\"900\" style=\"max-width:100%\" role=\"img\" aria-label=\"体型侧视剪影\">" +
            "<g transform=\"translate(${((ProjectionCanvas.SIDE_WIDTH - ProjectionCanvas.WIDTH) / 2).toInt()},0)\">${side(b)}</g></svg>"

    private fun frontPath(b: ProjectionBodyShape): String {
        val path = StringBuilder()
        val pelvis = b.sections.firstOrNull { it.id == "pelvis" }
        val pts = mutableListOf<Pair<Double, Double>>()
        pts.add(b.hipY to (pelvis?.widthCm ?: b.waistWidthCm) / 2.0 * 0.98)
        for (s in b.sections.sortedBy { it.yCm }) pts.add(s.yCm.coerceIn(b.hipY, b.neckBaseY) to s.widthCm / 2.0)
        pts.add(b.shoulderY to b.shoulderWidthCm / 2.0)
        pts.add(b.neckBaseY to b.radius("neck"))
        path.append("M ").append(p(ProjectionCanvas.x(-pts.first().second))).append(' ')
            .append(p(ProjectionCanvas.y(pts.first().first)))
        for (pt in pts) {
            path.append(" L ").append(p(ProjectionCanvas.x(-pt.second))).append(' ').append(p(ProjectionCanvas.y(pt.first)))
        }
        path.append(" L ").append(p(ProjectionCanvas.x(-b.radius("neck")))).append(' ')
            .append(p(ProjectionCanvas.y(b.headBaseY)))
        path.append(" L ").append(p(ProjectionCanvas.x(b.radius("neck")))).append(' ')
            .append(p(ProjectionCanvas.y(b.headBaseY)))
        for (pt in pts.reversed()) {
            path.append(" L ").append(p(ProjectionCanvas.x(pt.second))).append(' ').append(p(ProjectionCanvas.y(pt.first)))
        }
        path.append(" Z")
        head(b, path)
        legs(b, path)
        arms(b, path)
        return path.toString()
    }

    /** 头身比网格（R4）：每头高一条虚线，肩线与髋线一条实线并标 cm。 */
    fun grid(b: ProjectionBodyShape): String {
        val sb = StringBuilder("<g id=\"head-grid\" data-grid=\"1\" stroke=\"#9ca3af\" fill=\"#6b7280\" font-size=\"11\">")
        val headLen = b.headCm
        var k = 1
        var y = b.topY - headLen
        while (y > 0.5 && k < 12) {
            sb.append("<line x1=\"18\" y1=\"").append(p(ProjectionCanvas.y(y))).append("\" x2=\"402\" y2=\"")
                .append(p(ProjectionCanvas.y(y))).append("\" stroke-dasharray=\"4 6\" stroke-width=\"1\"/>")
            sb.append("<text x=\"20\" y=\"").append(p(ProjectionCanvas.y(y) - 3)).append("\">").append(k).append(" 头</text>")
            k++
            y = b.topY - headLen * k
        }
        sb.append(line(18.0, b.shoulderY, 402.0, b.shoulderY))
        sb.append("<text x=\"20\" y=\"").append(p(ProjectionCanvas.y(b.shoulderY) - 3)).append("\">肩 ")
            .append(p(b.shoulderY)).append("cm</text>")
        sb.append(line(18.0, b.hipY, 402.0, b.hipY))
        sb.append("<text x=\"20\" y=\"").append(p(ProjectionCanvas.y(b.hipY) - 3)).append("\">髋 ")
            .append(p(b.hipY)).append("cm</text>")
        sb.append("<text x=\"18\" y=\"14\">头顶 ").append(p(b.topY)).append("cm</text>")
        sb.append("<text x=\"18\" y=\"").append(p(ProjectionCanvas.GROUND_Y + 16)).append("\">0cm（地面）</text>")
        sb.append("</g>")
        return sb.toString()
    }

    /** 火柴人（R5）：只有站姿；关节线＋关节点，无肌肉无衣褶。 */
    fun stick(b: ProjectionBodyShape): String {
        val sb = StringBuilder("<g id=\"stick\" data-pose=\"stand\" stroke=\"#111827\" stroke-width=\"2\" fill=\"#111827\">")
        sb.append(seg(0.0 to b.neckBaseY, 0.0 to b.pelvisTopY))
        sb.append(seg(0.0 to b.headBaseY, 0.0 to b.topY))
        for (s in listOf(-1.0, 1.0)) {
            val sh = s * b.shoulderJointX to b.shoulderY
            val el = s * b.shoulderJointX to b.shoulderY - b.cm("upper_arm")
            val wr = s * b.shoulderJointX to b.shoulderY - b.cm("upper_arm") - b.cm("forearm")
            val hp = s * b.hipJointX to b.hipY
            val kn = s * b.hipJointX to b.hipY - b.cm("thigh")
            val an = s * b.hipJointX to b.hipY - b.cm("thigh") - b.cm("calf")
            sb.append(seg(0.0 to b.shoulderY, sh))
            sb.append(seg(sh, el))
            sb.append(seg(el, wr))
            sb.append(seg(0.0 to b.hipY, hp))
            sb.append(seg(hp, kn))
            sb.append(seg(kn, an))
            for (j in listOf(sh, el, wr, hp, kn, an)) sb.append(dot(j.first, j.second))
        }
        sb.append(dot(0.0, b.headBaseY + b.headCm / 2.0))
        sb.append(dot(0.0, b.neckBaseY))
        sb.append("</g>")
        return sb.toString()
    }

    private fun head(b: ProjectionBodyShape, path: StringBuilder) {
        val cy = b.headBaseY + b.headCm / 2.0
        val rx = b.radius("head")
        val ry = b.headCm / 2.0
        path.append("M ").append(p(ProjectionCanvas.x(-rx))).append(' ').append(p(ProjectionCanvas.y(cy)))
        path.append(" A ").append(p(rx)).append(' ').append(p(ry)).append(" 0 1 0 ")
            .append(p(ProjectionCanvas.x(rx))).append(' ').append(p(ProjectionCanvas.y(cy)))
        path.append(" A ").append(p(rx)).append(' ').append(p(ry)).append(" 0 1 0 ")
            .append(p(ProjectionCanvas.x(-rx))).append(' ').append(p(ProjectionCanvas.y(cy)))
        path.append(" Z")
    }

    private fun legs(b: ProjectionBodyShape, path: StringBuilder) {
        val thighLen = b.cm("thigh")
        val calfLen = b.cm("calf")
        val tR = b.radius("thigh")
        val cR = b.radius("calf")
        val fR = b.radius("foot")
        for (s in listOf(-1.0, 1.0)) {
            val hipX = s * b.hipJointX
            path.append(limb(hipX, b.hipY, hipX, b.hipY - thighLen, tR, tR * 0.86))
            path.append(limb(hipX, b.hipY - thighLen, hipX, b.hipY - thighLen - calfLen, cR, cR * 0.78))
            path.append("M ").append(p(ProjectionCanvas.x(hipX - fR))).append(' ').append(p(ProjectionCanvas.y(0.0)))
            path.append(" L ").append(p(ProjectionCanvas.x(hipX + fR))).append(' ').append(p(ProjectionCanvas.y(0.0)))
            path.append(" L ").append(p(ProjectionCanvas.x(hipX + fR * 0.8))).append(' ')
                .append(p(ProjectionCanvas.y(fR * 0.9)))
            path.append(" L ").append(p(ProjectionCanvas.x(hipX - fR * 0.8))).append(' ')
                .append(p(ProjectionCanvas.y(fR * 0.9)))
            path.append(" Z")
        }
    }

    private fun arms(b: ProjectionBodyShape, path: StringBuilder) {
        val uR = b.radius("upper_arm")
        val fR = b.radius("forearm")
        val hR = b.radius("hand")
        for (s in listOf(-1.0, 1.0)) {
            val x = s * b.shoulderJointX
            val elbowY = b.shoulderY - b.cm("upper_arm")
            val wristY = elbowY - b.cm("forearm")
            path.append(limb(x, b.shoulderY, x, elbowY, uR, uR * 0.86))
            path.append(limb(x, elbowY, x, wristY, fR, fR * 0.8))
            path.append("M ").append(p(ProjectionCanvas.x(x - hR))).append(' ').append(p(ProjectionCanvas.y(wristY)))
            path.append(" L ").append(p(ProjectionCanvas.x(x + hR))).append(' ').append(p(ProjectionCanvas.y(wristY)))
            path.append(" L ").append(p(ProjectionCanvas.x(x + hR))).append(' ')
                .append(p(ProjectionCanvas.y(wristY - b.cm("hand"))))
            path.append(" L ").append(p(ProjectionCanvas.x(x - hR))).append(' ')
                .append(p(ProjectionCanvas.y(wristY - b.cm("hand"))))
            path.append(" Z")
        }
    }

    /** 一段锥形肢体（左右两侧折线围成），上宽 [rTop]、下宽 [rBot]。 */
    private fun limb(x0: Double, y0: Double, x1: Double, y1: Double, rTop: Double, rBot: Double): String =
        "M " + p(ProjectionCanvas.x(x0 - rTop)) + " " + p(ProjectionCanvas.y(y0)) +
            " L " + p(ProjectionCanvas.x(x1 - rBot)) + " " + p(ProjectionCanvas.y(y1)) +
            " L " + p(ProjectionCanvas.x(x1 + rBot)) + " " + p(ProjectionCanvas.y(y1)) +
            " L " + p(ProjectionCanvas.x(x0 + rTop)) + " " + p(ProjectionCanvas.y(y0)) + " Z"

    private fun seg(a: Pair<Double, Double>, b: Pair<Double, Double>): String =
        "<line x1=\"${p(ProjectionCanvas.x(a.first))}\" y1=\"${p(ProjectionCanvas.y(a.second))}\" " +
            "x2=\"${p(ProjectionCanvas.x(b.first))}\" y2=\"${p(ProjectionCanvas.y(b.second))}\"/>"

    private fun dot(x: Double, y: Double): String =
        "<circle cx=\"${p(ProjectionCanvas.x(x))}\" cy=\"${p(ProjectionCanvas.y(y))}\" r=\"3.5\"/>"

    private fun line(x1: Double, y1: Double, x2: Double, y2: Double): String =
        "<line x1=\"${p(x1)}\" y1=\"${p(ProjectionCanvas.y(y1))}\" x2=\"${p(x2)}\" y2=\"${p(ProjectionCanvas.y(y2))}\" " +
            "stroke=\"#6b7280\" stroke-width=\"1\"/>"

    private fun p(v: Double): String = ProjectionSvg.num(v)

    /** 只用来看「高矮胖瘦」有没有差别：腰截面宽（cm）。报告读数用。 */
    fun waistWidthCm(b: ProjectionBodyShape): Double =
        b.sections.firstOrNull { it.id == "waist" }?.widthCm ?: b.waistWidthCm

    fun totalHeightCm(b: ProjectionBodyShape): Double = b.topY

    fun headCount(b: ProjectionBodyShape): Int = abs((b.topY / max(b.headCm, 0.01)).toInt())
}


