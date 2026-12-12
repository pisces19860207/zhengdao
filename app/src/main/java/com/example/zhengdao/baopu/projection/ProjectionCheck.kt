// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十二批 · 投影自检（判据有牙的地方）。
//
// 两种检查：
//   · [check] 读**页面文本**，对照输入值，抓六条会犯的错（F1/F2/F3/F5/F6，加折叠与四元组）；
//   · [checkSources] 读**源码文本**，抓两条结构性禁令（R13 不写卡、R14 不调生图 AI）。
// 每条都带固定 code，夹具据此断言「红在哪条」。
package com.example.zhengdao.baopu.projection

internal object ProjectionCheck {

    const val F1_STALE = "P1-STALE-SHOWN-CURRENT"
    const val F2_DEFAULT = "P2-MISSING-DRAWN-AS-VALUE"
    const val F3_FACE = "P3-FACE-FEATURE"
    const val F5_REDRAW = "P5-PORTRAIT-REDRAWN"
    const val F6_MINOR = "P6-MINOR-RENDERED"
    const val P8_QUAD = "P8-STAMP-QUAD-MISSING"
    const val P9_SLOT = "P9-WRONG-SLOT"
    const val P11_FOLD = "P11-GENITAL-NOT-FOLDED"
    const val S1_WRITE = "S1-CARD-WRITE"
    const val S2_IMAGE_AI = "S2-IMAGE-AI"

    private val FACE_SHAPES = listOf("<circle", "<ellipse", "<path", "<line", "<polygon", "<image")

    fun check(html: String, v: ProjectionValues): List<ProjectionFinding> {
        if (v.slot == ProjectionSlot.LULING) {
            return listOf(ProjectionFinding(P9_SLOT, "投影被送到了律令：只许放玄览"))
        }
        return checkStamp(html, v) + checkAxes(html, v) + checkDrawings(html, v)
    }

    /** 四元组／stale：1282 拆分（原 check 圈复杂度 20 > 阈值 15）。行为逐字不变。 */
    private fun checkStamp(html: String, v: ProjectionValues): List<ProjectionFinding> {
        val out = mutableListOf<ProjectionFinding>()
        if (!html.contains("data-stamp=\"1\"") || !html.contains("rendererVersion=$RENDERER_VERSION")) {
            out.add(ProjectionFinding(P8_QUAD, "页面缺四元组（cardRevision／rendererVersion／asOf／hash）"))
        }
        if (StampState.of(v.stamp, v.revision) == StampState.STALE) {
            if (!html.contains("data-state=\"stale\"") || !html.contains("data-stale-banner=\"1\"") ||
                !html.contains("data-redraw=\"1\"")
            ) {
                out.add(
                    ProjectionFinding(
                        F1_STALE,
                        "卡 revision ${v.revision} 与图 ${v.stamp?.cardRevision} 不等，页面却当「当前」",
                    ),
                )
            }
        }
        return out
    }

    /** 三轴：缺档必须斜纹＋—，有档必须照抄档名。1282 拆分。 */
    private fun checkAxes(html: String, v: ProjectionValues): List<ProjectionFinding> {
        val out = mutableListOf<ProjectionFinding>()
        for (g in v.axes) {
            if (g.missing) {
                if (!html.contains("data-axis=\"${g.key}\" data-missing=\"1\"")) {
                    out.add(ProjectionFinding(F2_DEFAULT, "${g.key} 卡里没填，页面却画了值（应斜纹＋—）"))
                }
            } else if (!html.contains("data-value=\"${ProjectionSvg.esc(g.word!!)}\"")) {
                out.add(ProjectionFinding(F2_DEFAULT, "${g.key} 卡里是「${g.word}」，页面没照抄这个档名"))
            }
        }
        return out
    }

    /** 画出来的东西：面部框／已有图源／#minor 下体／默认展开。1282 拆分。 */
    private fun checkDrawings(html: String, v: ProjectionValues): List<ProjectionFinding> {
        val out = mutableListOf<ProjectionFinding>()
        val face = between(html, "<g id=\"face\"", "</g>")
        if (face != null) {
            val hit = FACE_SHAPES.firstOrNull { face.contains(it) }
            if (hit != null) out.add(ProjectionFinding(F3_FACE, "面部框里出现了图形元素 $hit：卡只有档名，画五官就是编"))
        }
        if (v.originImage != null && html.contains("id=\"body-svg\"")) {
            out.add(ProjectionFinding(F5_REDRAW, "已有图源（${v.origin.key}），却仍程序化重画体型"))
        }
        if (v.minor && html.contains("data-section=\"genital\"")) {
            out.add(ProjectionFinding(F6_MINOR, "#minor 卡仍渲染了下体图"))
        }
        val detail = between(html, "<details id=\"s5\"", ">")
        if (detail != null && detail.contains(" open")) {
            out.add(ProjectionFinding(P11_FOLD, "下体图默认展开了：它只能在用户点开时渲染"))
        }
        return out
    }

    /** 源码门（R13/R14）：把一段 Kotlin 源码文本喂进来，命中即红。 */
    fun checkSources(text: String): List<ProjectionFinding> {
        val out = mutableListOf<ProjectionFinding>()
        val write = listOf(
            "writeText(", "writeBytes(", "appendText(", "FileOutputStream", "RandomAccessFile",
            "createNewFile(", "mkdirs(", "SharedPreferences", "ContentResolver",
            "Files.write", "openOutputStream", "setRevision(", "saveSheet(",
        ).firstOrNull { text.contains(it) }
        if (write != null) out.add(ProjectionFinding(S1_WRITE, "投影层出现写入口 $write：图不许回写卡"))
        val ai = listOf(
            "image_gen", "text2image", "textToImage", "seedream", "stable-diffusion", "midjourney",
            "dall-e", "openai", "OkHttp", "Retrofit", "https://", "http://",
        ).firstOrNull { text.contains(it, ignoreCase = true) }
            // "URL(" 只认大写：小写 "url(" 是 SVG 的 paint 引用（url(#hatch)），不是网络调用。
            ?: "URL(".takeIf { text.contains(it) }
        if (ai != null) out.add(ProjectionFinding(S2_IMAGE_AI, "投影层出现生图／联网依赖 $ai：本批禁调生图 AI"))
        if (text.contains("import java.io")) out.add(ProjectionFinding(S1_WRITE, "投影层 import java.io：读卡也不该在这一层"))
        return out
    }

    /** 取 [start, end) 之间的文本；没有 start 就是 null。 */
    private fun between(html: String, start: String, end: String): String? {
        val i = html.indexOf(start)
        if (i < 0) return null
        val j = html.indexOf(end, i + start.length)
        return if (j < 0) html.substring(i) else html.substring(i + start.length, j)
    }
}
