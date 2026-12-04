// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一百一十九批 §0 / §1（第九十四批的续）。
// 94 批只锁了四个核心文件工具（read_file / write_file / edit_file / list_dir）的契约，
// 本批把**所有已注册工具**（[BaopuToolCatalog.ENTRIES] 27 条 ＋ 运行时注册 4 条 + 622 两件 = 33 个）
// 拉进同一份判据，并回答一个问题：**「这个工具的 schema 到底算不算完整」由谁说了算？**
//
// 三条边界（写完再回头看，一个字都别松）：
// 1. **本文件只管 schema 自身完不完整，不参与参数校验**。参数校验永远只有一条链：
//    [ToolRegistry.validateCall] → [SchemaCheck]（§1「校验统一走 registry.validateCall，
//    不另写解析」）。这里再判一次参数合不合法，就是 §4 打回第四条「另起第二条链」。
// 2. **规则只描述「已经在发的东西」**。判据的门槛必须与 [SchemaCheck] 真正执行的语义对齐：
//    SchemaCheck 只看顶层（type / required / additionalProperties / properties 逐类型 /
//    enum / minimum / maximum），所以这里也只强制顶层——**不要求**声明 SchemaCheck 不执行的
//    嵌套约束（那样会出现「schema 上写着、校验时不管」的第二套真相，正是 94 批要灭的东西）。
//    嵌套约束的现状与处置写进交付报告 §未覆盖项，不在这里硬套。
// 3. **白名单必须带原因，且必须能被门禁查过期**。允许「没有必填参数」「放开发挥未知参数」
//    这两件事都要有人签字（[REQUIRED_EMPTY_OK] / [ADDITIONAL_OPEN_OK]），
//    键集还必须真注册得上——写着一个已删工具的名字就是过期条目
//    （[ToolSchemaGateTest] 会红，形制照 [ToolGroupTable.checkCoverage] 的双向相等）。
package com.example.zhengdao.baopu.agent

import org.json.JSONArray
import org.json.JSONObject

/**
 * 工具 JSON Schema 的**完整度判据**（纯函数，零 Android / 零 IO ⇒ JVM 直测）。
 *
 * 谁能用：
 * - [ToolRegistry.register]：每次注册记账一份（[ToolRegistry.schemaIssues]）；
 * - `ToolSchemaGateTest` / `ToolSchemaAllTest`：全量 33 个工具一条一条过，
 *   以及「源码里新写的 ToolSpec( 必须带 inputSchema」的源码门禁。
 *
 * 为什么注册表**不**直接抛异常（派工单 §0 写的是「缺 schema 的工具不允许注册（源码门禁）」，
 * 后半句才是落点）：抱朴的注册表在引擎装配期建好，装配期抛异常 ⇒ 用户拿到的是「抱朴打不开」，
 * 而不是「这个工具用不了」；而这批 33 个工具的 schema 已被门禁测试钉死，
 * 真出错该在 CI/单测里红，不该让用户当第一个发现者。所以这里是**记账 + 门禁**，
 * 不是运行期崩溃。若要改硬抛，只动 [ToolRegistry.register] 一行，理由写进报告。
 */
internal object ToolSchemaRules {

    /**
     * 一条不合规。
     *
     * @param rule 规则代号（门禁报错、交付报告、ERRATA 三处共用；改号要同步报告）
     * @param detail 人话：哪个参数、错在哪、怎么改
     */
    data class Violation(val rule: String, val detail: String) {
        override fun toString(): String = "「$rule」$detail"
    }

    // ── 规则代号（S = Schema） ──────────────────────────────────────────

    /** S1：根本没有 inputSchema（空 JSONObject 也归这条）。 */
    const val S1_NO_SCHEMA = "S1 没有可用的 inputSchema"

    /** S2：顶层 type 不是 object（SchemaCheck 第一行就会拒，属注册表配置错）。 */
    const val S2_TOP_TYPE = "S2 顶层 type 不是 object"

    /** S3：缺 properties 段。 */
    const val S3_NO_PROPS = "S3 缺 properties 段"

    /** S4：缺 required 段（**必须有这一段**，全可选就写空数组并登记原因）。 */
    const val S4_NO_REQUIRED = "S4 缺 required 段"

    /** S5：required 为空，但没在白名单里登记原因（多半是忘了写必填）。 */
    const val S5_REQUIRED_EMPTY = "S5 required 为空且未登记原因"

    /** S6：required 里的键在 properties 里不存在（模型永远填不出来 ⇒ 这个工具死锁）。 */
    const val S6_REQUIRED_UNKNOWN = "S6 required 指向不存在的属性"

    /** S7：additionalProperties 不是 false（幻觉参数被静默接受），且没登记放行原因。 */
    const val S7_ADDITIONAL_OPEN = "S7 additionalProperties 没关且未登记原因"

    /** S8：属性缺 type（SchemaCheck 对该属性等于不校验）。 */
    const val S8_PROP_NO_TYPE = "S8 属性缺 type"

    /** S9：属性缺 description（模型看不见怎么填，等于让它在猜）。 */
    const val S9_PROP_NO_DESC = "S9 属性缺 description"

    /** S10：enum 空数组 / 类型不支持 / 元素与声明的 type 不符。 */
    const val S10_ENUM = "S10 enum 不合规"

    /** S11：minimum > maximum（自相矛盾的区间，谁都填不进去）。 */
    const val S11_RANGE = "S11 minimum 大于 maximum"

    /** S12：工具 description 为空或超长（描述是注入面，长度上限见 [ToolSpec.MAX_DESC]）。 */
    const val S12_DESC = "S12 description 为空或超长"

    /**
     * 「这个工具确实没有必填参数」的**签字表**。
     *
     * 为什么允许空 required：有四个工具的参数天生全可选（清空回收站不需要 path、
     * 整页截图不需要参数……）。写空数组而不写必填，是**如实描述**；但「忘了写必填」
     * 长得一模一样，所以必须有人签字说清理由——签字的地方就是这张表。
     *
     * 新增空 required 的工具 ⇒ 必须在这里加一行，否则 [S5_REQUIRED_EMPTY] 直接红。
     */
    val REQUIRED_EMPTY_OK: Map<String, String> = mapOf(
        // 第三百二十二批：读小黑板无参数——读的就是那一件便签，没有可填的东西（BoardReadTool）
        "board_read" to "无参数：整篇读 `产物/.board.md`，没有可填的东西（BoardReadTool，322 批）",
        // 第四百九十一批：备份/还原两件全可选——
        "export_data" to "唯一参数 include_chat 可选：默认 false＝不带聊天原文（BackupTools.exportSpec）",
        "import_data" to "三个参数全可选：path 省略＝用导入目录里最近那个；overwrite 空＝一条都不覆盖；" +
            "apply_settings 默认 false＝不动设置（BackupTools.importSpec）",
        "browser_snapshot" to "唯一参数 selector 可选：省略即整页快照（BrowserTools.snapshotSpec）",
        "browser_evidence" to "无参数：证据作用于当前页整体，没有可填的东西（BrowserTools.evidenceSpec，262 批）",
        "browser_screenshot" to "唯一参数 full_page 可选：默认当前视口（BrowserTools.screenshotSpec）",
        "browser_wait" to "两个参数都可选：ms 默认 2000、selector 省略即纯等（BrowserTools.waitSpec）",
        "card_build" to "spec 默认「母档.json」、out_dir 默认「成品/<name>/」，两个都有默认值（CardTools.buildSpec）",
        "delete_path" to "path 与 empty_trash 二选一：清空整个回收站时不需要 path（DeletePathTool.kt 的注释原文）",
        "capabilities" to "只带一个可选参数 enable：不带就是「把名册念给我听」（CapabilitiesTool）",
        "library_list" to "dir 默认 deliver、pattern 可选（不筛就全列），列清单本身不需要必填（LibraryTools.listSpec）",
        "kb_index" to "path 缺省＝投递、rebuild 缺省＝增量：两个参数都有默认值，建索引本身不需要必填（KbTools.indexSpec，第一百二十八批；157 收口后投递在工作区根）",
        "novel_project" to "path 可省略：只有一个小说项目时自动用它，多个才要求显式指定（2026-10-23 真机 Gemini 漏传必填 path 后连续熔断）",
        "novel_continue" to "path 可省略：同 novel_project 的唯一项目自动回退（2026-10-23 同一口径）",
        // 第一千一百零八批：claim 残留清理的三个参数都有缺省（全作品／全章／10 分钟）。
        "novel_claim_gc" to "book 省略＝扫全部作品、no 省略＝全部章、max_age_ms 默认 600000ms（10 分钟）；" +
            "清理范围由执行体按这三个可选参数收窄（NovelChapterWriteTool.claimGcSpec，1108 批）",
        // 第一千一百零九批：镜像批量补投影两件的参数全可选。
        // audit 只有 book 且可省（唯一项目自动回退，同 novel_project 口径）——它不改盘，空 required 无风险
        // （NovelMirrorTool.auditSpec，1109 批）。
        "novel_mirror_audit" to "book 可省略：只有一个小说项目时自动用它（只读体检，不改盘）",
        // sync 的 chapters 省略＝全量补是**本单要的语义**（不是漏写必填）：清单来自真源正文目录，
        // 由执行体逐章核对后再投影（NovelMirrorTool.syncSpec，1109 批）。
        "novel_mirror_sync" to "book 省略＝唯一项目、chapters 省略＝真源有的章全量补、batch 默认 50；" +
            "给了 chapters 就只补清单里的章（执行体逐章核对，已一致零改动）",
        "list_dir" to "path 可省略＝列工作区根（2026-10-23：模型说 list the workspace root 时经常不传 path，Gemini 连拒两次就熔断）",
        "index_browse" to "path 可省略＝浏览工作区根、limit 有默认：索引浏览的两个参数都有缺省（IndexTools.browseSpec，492）",
        "ask_user" to "两套形状二选一（第二百零三批）：问一个用 question+options，问一组用 questions——必填在哪套里由执行体点名报错（AskUserTool.executeLegacy/executeGroup）",
        "browser_back" to "无参数：后退作用于当前页历史栈，没有可填的东西（BrowserTools.backSpec，228 批 B-2）",
        "browser_forward" to "无参数：前进同 back（BrowserTools.forwardSpec，228 批 B-2）",
        "browser_reload" to "无参数：重载当前页，没有可填的东西（BrowserTools.reloadSpec，228 批 B-2）",
        "browser_tabs_list" to "无参数：列全部标签本身不需要输入（BrowserTools.tabsListSpec，228 批 B-4）",
        "form_fill" to "fields 与 batch 二选一（第二百零一批 ①）：单发点名字段给 fields，批量逐张给 " +
            "batch——schema 表达不了「至少给一个」，由执行体点名报错（FormFillTool.FIELDS_OR_BATCH）；" +
            "形状同 ask_user（203 批）",
        "teach_record_start" to "无参数：开始录制作用于玄览当前页，没有可填的东西（TeachTools.recordStartSpec，228 批 C）",
        "teach_record_stop" to "无参数：结束当前那段录制，没有可填的东西（TeachTools.recordStopSpec，228 批 C）",
        "teach_skill_save" to "name 可省略：省略即用示教时自动起的名字（TeachTools.skillSaveSpec，228 批 C）",
        "table_query" to "两条入口二选一：question（一句话）或 op（结构化运算）；两个都不给就是" +
            "「念一遍能问什么」的名册——必填在哪条路上由执行体点名报错（TableQueryTool.run，232 批）",
        "mcp_list" to "无参数：列清单本身不需要输入（McpSelfService.listSpec，502 批）",
        "governance_state" to "无参数：八段治理读数一把出（527 立六段，482 加 goal，558 加 lease），没有可填的东西（GovernanceStateTool）",
        // 第五百四十一批：看待办不吃参数——读的就是那一本手账（TodoListTool）
        "todo_list" to "无参数：整本手账一起读（摘要＋状态＋右相结论），没有可填的东西（TodoListTool，541 批）",
        // 第五百四十四批：看账只带一个可选参数（includeArchived 默认 false ＝ 只看账面）
        "ledger_list" to "唯一参数 includeArchived 可选：默认 false＝只看还露面的条目，归档的要用 true 才一起给" +
            "（LedgerListTool，544 批）",
        // 第六百零九批：小说资产读四件——path 省略＝约定位置全收（同 novel_project 的免必填口径）
        "novel_roster" to "path 可省略：省略＝各小说项目与资料库的 角色/ 全收（NovelRosterTool，609 批）",
        "novel_relations" to "path 可省略：省略＝各小说项目与资料库的 关系/ 全收（NovelRelationsTool，609 批）",
        "novel_timeline" to "path/from/to 全可选：path 省略＝约定位置全收，from/to 省略＝不过滤（NovelTimelineTool，609 批）",
        "novel_annotations" to "path 可省略：省略＝各小说项目与资料库的 批注/ 全收（NovelAnnotationsTool，609 批）",
        // 第六百五十四批：看最近一次教学轨迹的摘要，没有可填的东西（LearnTools.traceSummarySpec）
        "learn_trace_summary" to "无参数：摘要作用于最近一次收口的教学会话，没有可填的东西" +
            "（LearnTools.traceSummarySpec，654 批）",
    )

    /**
     * 「这个工具的 additionalProperties 就该放开」的签字表。
     *
     * 目前只有 `bash`：它不是真工具，是免费通道要求的**占位条目**（② 台账：tools 数组里
     * 没有 `bash` 会被服务端 403 FreeTierError）。它必须存在的意义只有一句人话：
     * 「本 App 不提供 shell 执行（不跨 rootfs 是硬边界）」。
     *
     * 为什么不关：关了之后模型传 `{"command":"ls"}` 拿到的是
     * 「未知参数 command（本工具不接受这个参数；可用参数：）」——它只会去猜参数名，
     * 而真正该看见的是那句边界说明。**拒绝要明说原因**这条口径比「未知参数一律拒」更优先。
     */
    // 第二百四十八批（第四刀）：原本这里给 `bash` 留了一条"接受任意参数"的豁免
    // （为了让模型看见「不提供 shell 执行」这句人话）。COMPAT 组退役后这条工具不存在了，
    // 豁免一并删掉——留着就是给一个不存在的工具开口子。
    val ADDITIONAL_OPEN_OK: Map<String, String> = emptyMap()

    /**
     * 逐条判一遍。
     *
     * @param name 工具名（白名单按名字查；空串＝还没有名字，白名单一律不生效）
     * @param schema 该工具的 inputSchema（`null` 只在源码门禁的「忘了写」分支出现）
     * @param description 写进系统提示的工具描述（长度与空值一起判，见 [S12_DESC]）
     * @return 空列表＝合规；否则每条都是人话（门禁直接拼进报错）
     */
    fun audit(name: String, schema: JSONObject?, description: String): List<Violation> {
        val out = mutableListOf<Violation>()
        if (schema == null || schema.length() == 0) {
            out += Violation(S1_NO_SCHEMA, "「$name」没有 inputSchema（或是个空对象）——模型看不见参数就只能瞎猜")
            return out
        }
        // S2 顶层 type
        if (!schema.optString("type").equals("object", ignoreCase = true)) {
            out += Violation(S2_TOP_TYPE, "「$name」的顶层 type 是「${schema.optString("type")}」，必须是 object")
        }
        // S3 properties
        val props = schema.optJSONObject("properties")
        if (props == null) {
            out += Violation(S3_NO_PROPS, "「$name」没有 properties 段（哪怕全可选也要写成空对象）")
        }
        out += requiredIssues(name, schema, props)
        // S7 additionalProperties
        if (schema.optBoolean("additionalProperties", true) && name !in ADDITIONAL_OPEN_OK) {
            out += Violation(
                S7_ADDITIONAL_OPEN,
                "「$name」没关 additionalProperties —— 模型幻觉出的参数会被静默接受，" +
                    "它会以为参数生效了（94 批负例演练①的靶子）",
            )
        }
        out += propertyIssues(name, props)
        out += descriptionIssues(name, description)
        return out
    }

    /** S4/S5/S6 required（判据与话术逐字照搬，只把结果交回 audit 的顺序位）。 */
    private fun requiredIssues(name: String, schema: JSONObject, props: JSONObject?): List<Violation> {
        val out = mutableListOf<Violation>()
        val required = schema.optJSONArray("required")
        when {
            required == null -> out += Violation(
                S4_NO_REQUIRED,
                "「$name」没有 required 段——全可选就写 required: [] 并在 ToolSchemaRules.REQUIRED_EMPTY_OK 登记原因",
            )
            required.length() == 0 && name !in REQUIRED_EMPTY_OK -> out += Violation(
                S5_REQUIRED_EMPTY,
                "「$name」的 required 是空的，但没在 REQUIRED_EMPTY_OK 里登记原因（是漏写必填，还是真全可选？）",
            )
            required.length() > 0 -> {
                // org.json 的 keys() 是 Iterator（不是 Iterable），走 names() 拿 JSONArray 再成集
                val keys = props?.names()?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }?.toSet()
                    ?: emptySet()
                for (i in 0 until required.length()) {
                    val key = required.optString(i)
                    if (key.isNotEmpty() && key !in keys) {
                        out += Violation(
                            S6_REQUIRED_UNKNOWN,
                            "「$name」的 required 里有「$key」，但 properties 里没有它 —— 模型永远填不出这个必填项",
                        )
                    }
                }
            }
        }
        return out
    }

    /** S8/S9/S10/S11 逐个属性（定义／type／description／enum／上下界）。 */
    private fun propertyIssues(name: String, props: JSONObject?): List<Violation> {
        val out = mutableListOf<Violation>()
        props?.let { p ->
            for (key in p.keys()) {
                val def = p.optJSONObject(key)
                if (def == null) {
                    out += Violation(S8_PROP_NO_TYPE, "「$name.$key」的定义不是对象（应当是 {\"type\": …}）")
                    continue
                }
                val type = def.optString("type").trim()
                if (type.isEmpty()) {
                    out += Violation(S8_PROP_NO_TYPE, "「$name.$key」缺 type —— 校验层对它等于不校验")
                }
                if (def.optString("description").trim().isEmpty()) {
                    out += Violation(S9_PROP_NO_DESC, "「$name.$key」缺 description —— 模型看不见怎么填，只能在猜")
                }
                def.optJSONArray("enum")?.let { en -> enumIssue(name, key, type, en)?.let { out += it } }
                val min = def.optDouble("minimum", Double.NaN)
                val max = def.optDouble("maximum", Double.NaN)
                if (!min.isNaN() && !max.isNaN() && min > max) {
                    out += Violation(S11_RANGE, "「$name.$key」minimum($min) 大于 maximum($max) —— 谁都填不进去")
                }
            }
        }
        return out
    }

    /** S12 工具描述：空与超长一起判。 */
    private fun descriptionIssues(name: String, description: String): List<Violation> {
        val out = mutableListOf<Violation>()
        when {
            description.isBlank() ->
                out += Violation(S12_DESC, "「$name」的 description 是空的（模型看不见用途就不会调它）")
            description.length > ToolSpec.MAX_DESC ->
                out += Violation(S12_DESC, "「$name」的 description 有 ${description.length} 字，超过上限 ${ToolSpec.MAX_DESC}")
        }
        return out
    }

    /** enum 三件套：非空、类型受支持、元素与声明的 type 一致。 */
    private fun enumIssue(name: String, key: String, type: String, en: JSONArray): Violation? {
        if (en.length() == 0) {
            return Violation(S10_ENUM, "「$name.$key」的 enum 是空数组 —— 没有任何合法取值")
        }
        if (type != "string" && type != "integer") {
            return Violation(S10_ENUM, "「$name.$key」声明了 enum 但 type 是「$type」；只支持 string / integer 的枚举")
        }
        for (i in 0 until en.length()) {
            val v = en.opt(i)
            val ok = when (type) {
                "string" -> v is String
                else -> v is Int || v is Long
            }
            if (!ok) {
                return Violation(
                    S10_ENUM,
                    "「$name.$key」的 enum 第 ${i + 1} 项是 ${v?.javaClass?.simpleName}，与声明的 type「$type」不符",
                )
            }
        }
        return null
    }
}
