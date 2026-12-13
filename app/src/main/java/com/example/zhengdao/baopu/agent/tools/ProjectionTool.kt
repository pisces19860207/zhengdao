// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十四批 · 把 1282 的投影**挂到玄览**（唯一入口，不另立页面体系）。
//
// 病根（1282 §4-4）：投影包只产 HTML 文本，没人调 ProjectionPage.render 的生产消费点；
// 本文件补的就是那一跳 —— 真卡 → ProjectionBridge.values → ProjectionPage.render →
// 既有的「本地预览」页签（PreviewSink → LocalPreviewHolder → BrowserTabManager.openPreviewTab）。
//
// 三条硬口径：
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

    /** 送进预览页签的显示名（只是栏上的名字，不是落盘路径——本工具不写任何文件）。 */
    private fun relOf(roleId: String): String = "投影/$roleId.html"

    /** 页面上的姓名缺省取 roleId；卡里 identity 若有名字，由调用方传 name 覆盖。 */
    const val DESCRIPTION: String =
        "把一张真实角色卡（工作区 抱朴记忆/作品/<作品>/角色/<角色>/卡.json）渲染成外观投影，" +
            "送进玄览「本地预览」页签只显示。卡里没有的数据一律画「缺」；图不回写卡；" +
            "卡 revision 变了图上标「已过期」。只送静态 HTML，不调生图 AI、不写任何文件。"

    /**
     * 上一次成功渲染的四元组，按 作品/角色 分桶。
     *
     * 为什么需要它：1282 的 stale 是「传入的旧图 stamp 的 revision ≠ 卡的 revision」。
     * 每次都现画就把 stamp 冲成当前版，永远看不出「卡改了」。这里只记住上一张图的
     * stamp（不是卡的内容），下一轮作为旧图传入 ⇒ 卡一改，页面自然标 stale。
     * 只在「当前」时更新；stale 那次不覆盖，免得过期状态被自己抹掉。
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

    /** 入口本体：构建 → 登记上一张 stamp → 交给玄览既有的本地预览页签。 */
    internal fun open(root: File, work: String, roleId: String, name: String): ToolOutcome {
        if (work.isBlank()) return ToolOutcome.Failed("缺少必填参数「$ARG_WORK」（作品名）")
        if (roleId.isBlank()) return ToolOutcome.Failed("缺少必填参数「$ARG_ROLE」（角色 id）")
        val key = keyOf(work, roleId)
        val prior = lastStamps[key]
        return when (val r = build(root, work, roleId, name, prior)) {
            is BuildResult.Missing -> ToolOutcome.Failed(
                "没有这张真卡：${r.rel}（投影只画真卡，不拿夹具冒充；先用 card_build 或手填建卡）",
            )
            is BuildResult.Invalid -> ToolOutcome.Failed("卡没过判据：${r.rel}（${r.why}）")
            is BuildResult.NoFacts -> ToolOutcome.Failed(r.why)
            is BuildResult.Ok -> {
                // 只有「当前」才刷新缓存：stale 那次不覆盖，否则过期提示会被自己抹掉。
                if (prior == null || prior.cardRevision == r.doc.stamp.cardRevision) {
                    lastStamps[key] = r.doc.stamp
                }
                val sink = PreviewTool.sink
                    ?: return ToolOutcome.Failed(
                        "玄览预览没接线（先切到「玄览」页打开一次再让我重发）；本次投影没送出去。",
                    )
                val reason = sink.show(r.rel, r.doc.html)
                if (reason != null) return ToolOutcome.Failed("$reason（投影已生成，但没送进玄览）")
                ToolOutcome.Ok(
                    "已把 $work/$roleId 的真卡投影送进玄览「本地预览」页签：${r.rel}。\n" +
                        "四元组 ${r.doc.stamp.quad()}\n" +
                        "**切到「玄览」就能看到**。图是卡的投影：不回写卡、不改档；卡里缺的数据画「缺」，" +
                        "面部只有档位框（不画五官）；卡 revision 一变，这张图就标「已过期」。",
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
        )
    }
}
