// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 图元与「缺」的画法。
//
// 一条纪律：缺数据只许三种画法——斜纹（有面积的东西）、虚线（有边界的东西）、`—`（文字位）。
// 本文件提供这三件，以及数字／文本的安全拼装；任何图元都不接受「默认值」参数。
package com.example.zhengdao.baopu.projection

import java.util.Locale

internal object ProjectionSvg {

    /** 斜纹填充的 defs：缺档、缺色、缺数一律用它，别画一个假装有的色块。 */
    fun defs(): String = buildString {
        append("<defs>")
        append("<pattern id=\"hatch\" width=\"8\" height=\"8\" patternUnits=\"userSpaceOnUse\" patternTransform=\"rotate(45)\">")
        append("<rect width=\"8\" height=\"8\" fill=\"#f3f4f6\"/>")
        append("<line x1=\"0\" y1=\"0\" x2=\"0\" y2=\"8\" stroke=\"#9ca3af\" stroke-width=\"2\"/>")
        append("</pattern>")
        // 体毛示意：角度＝形状、间距＝疏密；一层只有 6 根斜线，不画「一根根的毛」。
        for (deg in listOf(0, 20, 40, 60, 80)) {
            for (gap in listOf(4, 7, 11)) {
                append("<pattern id=\"hair-$deg-$gap\" width=\"$gap\" height=\"24\" patternUnits=\"userSpaceOnUse\" ")
                append("patternTransform=\"rotate($deg)\">")
                append("<line x1=\"0\" y1=\"0\" x2=\"0\" y2=\"24\" stroke=\"#6b7280\" stroke-width=\"1\" stroke-dasharray=\"3 5\"/>")
                append("</pattern>")
            }
        }
        append("</defs>")
    }

    /** 缺：斜纹块＋`—`。用于「这一格卡里没填」。 */
    fun missingRect(x: Double, y: Double, w: Double, h: Double, label: String): String =
        "<g data-missing=\"1\">" +
            "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(w)}\" height=\"${num(h)}\" fill=\"url(#hatch)\" " +
            "stroke=\"#d1d5db\"/>" +
            "<text x=\"${num(x + w / 2)}\" y=\"${num(y + h / 2 + 4)}\" text-anchor=\"middle\" font-size=\"11\" " +
            "fill=\"#6b7280\">${esc(label)}</text></g>"

    /** 缺：虚线边界。用于「这一段没有数据，只有范围」。 */
    fun dashedRect(x: Double, y: Double, w: Double, h: Double, label: String): String =
        "<g data-missing=\"1\">" +
            "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(w)}\" height=\"${num(h)}\" fill=\"none\" " +
            "stroke=\"#9ca3af\" stroke-dasharray=\"5 5\"/>" +
            "<text x=\"${num(x + w / 2)}\" y=\"${num(y + h / 2 + 4)}\" text-anchor=\"middle\" font-size=\"11\" " +
            "fill=\"#6b7280\">${esc(label)}</text></g>"

    fun esc(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** 定点两位、去掉多余 0：同一输入逐字节一致（不随默认 Locale 变）。 */
    fun num(v: Double): String {
        if (!v.isFinite()) return "0"
        val s = String.format(Locale.ROOT, "%.2f", v)
        return if (s.contains('.')) s.trimEnd('0').trimEnd('.') else s
    }

    /** 色块（R1）：有 hex 就填真色，没有就斜纹＋`—`。 */
    fun swatch(x: Double, y: Double, w: Double, h: Double, zone: ProjectionZone, hex: String?): String {
        val body = if (hex == null || !validHex(hex)) {
            "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(w)}\" height=\"${num(h)}\" fill=\"url(#hatch)\" " +
                "stroke=\"#d1d5db\"/>"
        } else {
            "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(w)}\" height=\"${num(h)}\" fill=\"${esc(hex)}\" " +
                "stroke=\"#d1d5db\"/>"
        }
        val hexText = if (hex == null || !validHex(hex)) "—" else hex.lowercase(Locale.ROOT)
        return "<g class=\"swatch\" data-zone=\"${esc(zone.id)}\" data-hex=\"${if (hexText == "—") "" else hexText}\">" +
            body +
            "<text x=\"${num(x)}\" y=\"${num(y + h + 13)}\" font-size=\"11\" fill=\"#111827\">${esc(zone.name)}</text>" +
            "<text x=\"${num(x)}\" y=\"${num(y + h + 26)}\" font-size=\"10\" fill=\"#6b7280\" " +
            "font-family=\"ui-monospace,monospace\">${esc(hexText)}</text></g>"
    }

    /**
     * 三轴标尺的一根（R2）：有档名就按「档序/档数」画填充（档序是词表里的位置，不是新数），
     * 缺档就整条斜纹＋`—`，条上不落任何默认位置。
     */
    fun gauge(
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        axisKey: String,
        axisCn: String,
        word: String?,
        level: Int?,
        steps: Int,
    ): String {
        val head = "<g class=\"axis\" data-axis=\"${esc(axisKey)}\" data-missing=\"${if (word == null) 1 else 0}\"" +
            (if (word == null) "" else " data-value=\"${esc(word)}\"") + ">" +
            "<text x=\"${num(x)}\" y=\"${num(y - 4)}\" font-size=\"12\" fill=\"#111827\">${esc(axisCn)}</text>"
        return if (word == null || level == null || steps <= 0) {
            head + "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(w)}\" height=\"${num(h)}\" " +
                "fill=\"url(#hatch)\" stroke=\"#d1d5db\"/>" +
                "<text x=\"${num(x + w + 10)}\" y=\"${num(y + h - 1)}\" font-size=\"12\" fill=\"#6b7280\">—（卡里没填）</text></g>"
        } else {
            val filled = w * (level + 1).toDouble() / steps.toDouble()
            head + "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(w)}\" height=\"${num(h)}\" " +
                "fill=\"#f3f4f6\" stroke=\"#d1d5db\"/>" +
                "<rect x=\"${num(x)}\" y=\"${num(y)}\" width=\"${num(filled)}\" height=\"${num(h)}\" fill=\"#9ca3af\"/>" +
                "<text x=\"${num(x + w + 10)}\" y=\"${num(y + h - 1)}\" font-size=\"12\" fill=\"#111827\">" +
                "${esc(word)}（${level + 1}/$steps 档）</text></g>"
        }
    }

    fun validHex(hex: String): Boolean =
        hex.length == 7 && hex[0] == '#' && hex.drop(1).all { it in "0123456789abcdefABCDEF" }
}
