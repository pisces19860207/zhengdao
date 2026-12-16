// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十四批 · 把 1282 的投影**挂到玄览**（唯一入口，不另立页面体系）。
//
// 病根（1282 §4-4）：投影包只产 HTML 文本，没人调 ProjectionPage.render 的生产消费点；
// 本文件补的就是那一跳 —— 真卡 → ProjectionBridge.values → ProjectionPage.render →
// 既有的「本地预览」页签（PreviewSink → LocalPreviewHolder → BrowserTabManager.openPreviewTab）。
//
// 一千三百五十批 · 投影刷新闭环（1344 返修）：
//   病根（第 19 轮复核）：① lastStamps 只在「当前」时刷新（原 :175），stale 那次故意不覆盖 ⇒
//   改卡后再打开永远是旧 stamp、永远标过期、没有清掉旧状态的路；② stamp 写在 sink 判空/失败之前 ⇒
//   页面没送出去也留下「上一张」缓存；③ 页面 `zdprojection://redraw/` 是点不动的假链接（预览页签禁导航）。
//   本笔：加 projection_open(refresh=true) 真重画动作；stamp 只在送达成功后写；过期页换成可执行指引。
//   边界：只改刷新闭环与缓存写入时机；投影包纯核（ProjectionPage/Check/Types）一字不动；不调生图 AI。
//
// 三条硬口径（1344 承）：
//   ① 一个入口：只有 projection_open 这一支生成投影；显示走玄览已有的那一个本地预览页签。
//   ② 真卡才算验收：读卡只走 CardSheetPort（1207 R5 的唯一读口），本文件不造卡、不收档名；
//      读不到/卡坏就如实报，绝不拿夹具冒充。
//   ③ 不调生图 AI：只把 1282 的静态 HTML＋内联 SVG 送进只显示页签；本文件零网络、零绘图。
//
// 为什么不把读盘塞进投影包：ProjectionCheck.checkSources 的 R13 门禁逐字禁
// `import java.io`（读卡也不许在那一层）。所以读卡与读口径表都在本工具里，
// 投影包仍然只吃 ProjectionValues。本文件也不出现 `CharacterSheet` 字面量——
// 卡的生产读者表（CardLoop/CardSetup 源码闸）只认三处，投影入口不新增第四处。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.projection.ProjectionBridge
import com.example.zhengdao.baopu.projection.ProjectionDoc
import com.example.zhengdao.baopu.projection.ProjectionPage
import com.example.zhengdao.baopu.projection.ProjectionStamp
import com.example.zhengdao.baopu.projection.ProjectionSvg
import com.example.zhengdao.baopu.projection.ProjectionZone
import com.example.zhengdao.baopu.projection.ProjectionZoneGeom
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.FormTables
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** projection_open：真卡 → 投影 → 玄览「本地预览」页签。 */
internal object ProjectionTool {

    const val NAME = "projection_open"
    const val ARG_WORK = "work"
    const val ARG_ROLE = "roleId"
    const val ARG_NAME = "name"
    /**
     * 1350：显式重画开关。默认 false 保持 1344 语义（带旧 stamp、stale 不覆盖）；
     * true 时按当前卡重出一张「当前」图并覆盖缓存——这是解开「已过期刷不掉」死锁的唯一动作。
     */
    const val ARG_REFRESH = "refresh"

    /** 送进预览页签的显示名（只是栏上的名字，不是落盘路径——本工具不写任何文件）。 */
    private fun relOf(roleId: String): String = "投影/$roleId.html"

    /** 页面上的姓名缺省取 roleId；卡里 identity 若有名字，由调用方传 name 覆盖。 */
    const val DESCRIPTION: String =
        "把一张真实角色卡（工作区 抱朴记忆/作品/<作品>/角色/<角色>/卡.json）渲染成外观投影，" +
            "送进玄览「本地预览」页签只显示。卡里没有的数据一律画「缺」；图不回写卡；" +
            "卡 revision 变了图上标「已过期」；图上不能点击重画，说「重画」并带 refresh=true 即按当前卡重出图并刷新缓存。" +
            "只在送达玄览成功后才记缓存。只送静态 HTML，不调生图 AI、不写任何文件。"

    /**
     * 上一次**成功送达玄览**的图的四元组，按 作品/角色 分桶。
     *
     * 为什么需要它：1282 的 stale 是「传入的旧图 stamp 的 revision ≠ 卡的 revision」。
     * 每次都现画就把 stamp 冲成当前版，永远看不出「卡改了」。这里只记住上一张图的
     * stamp（不是卡的内容），下一轮作为旧图传入 ⇒ 卡一改，页面自然标 stale。
     *
     * 三种写/不写（1350 修）：
     *   · 首画（prior==null）或「当前」⇒ 写：记住刚送出去的那张；
     *   · refresh=true ⇒ 无条件写：用户明确要重画，按当前 revision 冲掉旧图，解开死锁（R1）；
     *   · stale 且非 refresh ⇒ 不覆盖：保留过期状态，让「卡改了」这件事继续可见。
     *   · sink 缺失 / show 失败 ⇒ **一律不写**：图没送出去就不留「上一张」缓存（R2，病根④）。
     */
    private val lastStamps = ConcurrentHashMap<String, ProjectionStamp>()

    private fun keyOf(work: String, roleId: String): String = "$work/$roleId"

    /** 上一次这张卡的图 stamp（首画为 null）。单测可读、可复位。 */
    internal fun lastStamp(work: String, roleId: String): ProjectionStamp? = lastStamps[keyOf(work, roleId)]

    internal fun resetForTests() = lastStamps.clear()

    /** 纯构建结果：成功给 doc；缺卡/坏卡/缺口径表都给可复跑的人话原因。 */
    internal sealed interface BuildResult {
        data class Ok(val doc: ProjectionDoc, val rel: String) : BuildResult
        data class Missing(val rel: String) : BuildResult
        data class Invalid(val rel: String, val why: String) : BuildResult
        data class NoFacts(val why: String) : BuildResult
    }

    /** 一份口径表（逐字现读 docs/facts，不在本工具里复制任何一份表）。 */
    private data class Facts(
        val zones: List<ProjectionZone>,
        val genitalZones: List<ProjectionZoneGeom>,
        val curvatureMaxDeg: Double,
        val proportions: com.example.zhengdao.baopu.state.form.Proportions,
    )

    private fun facts(root: File): Facts {
        val zoneJson = JSONObject(File(root, "docs/facts/body-zones.json").readText())
        val anatomy = JSONObject(File(root, "docs/facts/anatomy-zones.json").readText())
        val names = anatomy.getJSONArray("zones").let { arr ->
            (0 until arr.length()).associate { i ->
                val o = arr.getJSONObject(i)
                o.getString("zone_id") to o.getString("name")
            }
        }
        val arr = zoneJson.getJSONArray("zones")
        val zones = ArrayList<ProjectionZone>(arr.length())
        val geoms = ArrayList<ProjectionZoneGeom>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("zone_id")
            zones.add(ProjectionZone(id, names[id] ?: id))
            val ax = o.getJSONArray("axial")
            geoms.add(
                ProjectionZoneGeom(
                    id = id,
                    radiusFactor = o.getDouble("radius_factor"),
                    axialFrom = ax.getDouble(0),
                    axialTo = ax.getDouble(1),
                    proxy = o.getString("proxy"),
                ),
            )
        }
        return Facts(
            zones = zones,
            genitalZones = geoms,
            curvatureMaxDeg = zoneJson.getJSONObject("domains")
                .getJSONObject("curvature_deg_max").getDouble("value"),
            proportions = FormTables.loadProportions(root),
        )
    }

    /**
     * 构建：真卡 + 口径表 → 一页投影。
     *
     * 这里**只**调用 ProjectionBridge.values / ProjectionPage.render——R2 的生产消费点就在下面两行。
     * 本函数不写盘、不 import CharacterSheet；卡坏按三态如实返回，不编值、不用夹具顶替。
     */
    internal fun build(
        root: File,
        work: String,
        roleId: String,
        name: String,
        priorStamp: ProjectionStamp?,
    ): BuildResult {
        val card = runCatching { CardSheetPort.load(root, work, roleId) }
            .getOrElse { return BuildResult.Invalid("", "读卡出错：${it.message ?: it.javaClass.simpleName}") }
        when (card) {
            is SheetLoadResult.Missing -> return BuildResult.Missing(card.rel)
            is SheetLoadResult.Invalid -> return BuildResult.Invalid(
                card.rel,
                card.reds.joinToString("；") { it.line() }.ifEmpty { "卡有红但未给理由" },
            )
            is SheetLoadResult.Loaded -> Unit
        }
        val sheet = (card as SheetLoadResult.Loaded).sheet
        val f = runCatching { facts(root) }
            .getOrElse { return BuildResult.NoFacts("口径表读不到：${it.message ?: it.javaClass.simpleName}") }
        // ── R2 生产消费点：桥翻译真卡 → 值；页面把值渲染成静态 HTML ──────────────
        val values = ProjectionBridge.values(
            sheet = sheet,
            name = name.ifBlank { sheet.roleId },
            zones = f.zones,
            props = f.proportions,
            genitalZones = f.genitalZones,
            curvatureMaxDeg = f.curvatureMaxDeg,
            stamp = priorStamp,
        )
        val doc = ProjectionPage.render(values)
        return BuildResult.Ok(doc, relOf(sheet.roleId))
    }

    /**
     * 过期页的假链接 → 可执行指引（R3）。
     *
     * 为什么不在投影包里改：1282 的 ProjectionSourceTest.R12 逐字钉了纯核 `zdprojection://redraw/`
     * 假链接存在，1344 的 ProjectionMountTest.R5 钉了 `data-redraw="1"`；纯核是不碰绘制内容的红线。
     * 而预览页签默认禁脚本、禁导航（BrowserTabManager.delegateFor 把所有点击拦成人话提示），
     * 页面里 `<a href>` 点了根本触发不了重画 ⇒ 真动作只能由抱朴再调一次带 refresh 的工具。
     * 所以把假链接换成一句可复制的人话指令（含工具名与四个参数），并把 `data-redraw="1"` 语义保留在
     * `<b>` 上；这一步只改**送出前**的 HTML 文本，投影包产物与自检结论一字不动。
     */
    private val fakeRedraw = Regex("""<a data-redraw="1"[^>]*>点此重画</a>""")

    internal fun actionableStaleHtml(html: String, work: String, roleId: String): String {
        if (!html.contains("data-state=\"stale\"")) return html
        val hint =
            "<b data-redraw=\"1\" data-redraw-action=\"projection_open:refresh\">这张图已过期。" +
                "预览页不能点击重画；请回到抱朴对话说「重画 ${ProjectionSvg.esc(roleId)} 的投影」，" +
                "或让抱朴调用 <code>projection_open</code>（work=" +
                "${ProjectionSvg.esc(work)}、roleId=${ProjectionSvg.esc(roleId)}、refresh=true）" +
                "按当前卡重画并刷新这张图。</b>"
        return html.replace(fakeRedraw, hint)
    }

    /** 过期页是否给出了可执行下一步（纯判据，正例/负例共用）。 */
    internal fun isActionableStale(html: String): Boolean =
        html.contains("data-state=\"stale\"") &&
            html.contains("data-redraw=\"1\"") &&
            html.contains("refresh=true") &&
            html.contains("projection_open") &&
            !html.contains("zdprojection://")

    /**
     * 入口本体：构建 → 先送玄览 → **送达成功才**登记 stamp。
     *
     * [refresh] 默认 false（1344 语义：带旧图 stamp，卡改了标 stale，stale 不覆盖缓存）。
     * true 时按当前卡重出一张「当前」图（build 传 null 旧图）并强制覆盖缓存——这是解开
     * 「已过期刷不掉」死锁的唯一动作（R1）。
     */
    internal fun open(
        root: File,
        work: String,
        roleId: String,
        name: String,
        refresh: Boolean = false,
    ): ToolOutcome {
        if (work.isBlank()) return ToolOutcome.Failed("缺少必填参数「$ARG_WORK」（作品名）")
        if (roleId.isBlank()) return ToolOutcome.Failed("缺少必填参数「$ARG_ROLE」（角色 id）")
        val key = keyOf(work, roleId)
        val prior = lastStamps[key]
        // refresh=true ⇒ 以「首画」口径构建（不带旧图 ⇒ 页面标 current），拿到当前 revision 的新图。
        val effectivePrior = if (refresh) null else prior
        return when (val r = build(root, work, roleId, name, effectivePrior)) {
            is BuildResult.Missing -> ToolOutcome.Failed(
                "没有这张真卡：${r.rel}（投影只画真卡，不拿夹具冒充；先用 card_build 或手填建卡）",
            )
            is BuildResult.Invalid -> ToolOutcome.Failed("卡没过判据：${r.rel}（${r.why}）")
            is BuildResult.NoFacts -> ToolOutcome.Failed(r.why)
            is BuildResult.Ok -> {
                // 顺序是硬要求：先确认 sink 在，再送，最后才写缓存。
                // 1344 把写缓存放在 sink 判空之前 ⇒ 没接线/送达失败也留下「上一张」，病根④。
                val sink = PreviewTool.sink
                    ?: return ToolOutcome.Failed(
                        "玄览预览没接线（先切到「玄览」页打开一次再让我重发）；本次投影没送出去，缓存也没更新。",
                    )
                val html = actionableStaleHtml(r.doc.html, work, roleId)
                val reason = sink.show(r.rel, html)
                if (reason != null) return ToolOutcome.Failed("$reason（投影没送进玄览，缓存没更新）")
                // 到这里才算真送达。三种写/不写见 lastStamps 的 KDoc。
                if (refresh || prior == null || prior.cardRevision == r.doc.stamp.cardRevision) {
                    lastStamps[key] = r.doc.stamp
                }
                val redrawTail = if (refresh) {
                    "这是重画：已按当前卡重出图并刷新缓存，页面恢复「当前」。"
                } else {
                    "卡 revision 一变，这张图就标「已过期」，按页面指引让抱朴带 refresh 重画即可刷新。"
                }
                ToolOutcome.Ok(
                    "已把 $work/$roleId 的真卡投影送进玄览「本地预览」页签：${r.rel}。\n" +
                        "四元组 ${r.doc.stamp.quad()}\n" +
                        "**切到「玄览」就能看到**。$redrawTail" +
                        "图是卡的投影：不回写卡、不改档；卡里缺的数据画「缺」，" +
                        "面部只有档位框（不画五官）。",
                )
            }
        }
    }

    fun spec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = NAME,
        description = DESCRIPTION,
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_WORK to jsonObjectOf("type" to "string", "description" to "作品名（卡路径里的 slug）"),
                ARG_ROLE to jsonObjectOf("type" to "string", "description" to "角色 id"),
                ARG_NAME to jsonObjectOf("type" to "string", "description" to "页头显示名；不填就用角色 id"),
                ARG_REFRESH to jsonObjectOf(
                    "type" to "boolean",
                    "description" to "true=按当前卡重画并刷新缓存（解开「已过期」）；默认 false",
                ),
            ),
            "required" to jsonArrayOf(ARG_WORK, ARG_ROLE),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.FREE,
        timeoutMs = ToolTimeout.FILE_MS,
        riskTier = "R0",
        // 只显示、不写盘，但会切玄览页签 ⇒ 和 preview_local_file 同档：读盘但不许并行。
        readOnly = true,
        parallelSafe = false,
    ) { args ->
        open(
            root = workspaceRoot(),
            work = args.optString(ARG_WORK).trim(),
            roleId = args.optString(ARG_ROLE).trim(),
            name = args.optString(ARG_NAME).trim(),
            refresh = args.optBoolean(ARG_REFRESH, false),
        )
    }
}
