// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一百一十九批 §2「测试」——
// - 每个工具至少：合法参数通过、缺必填拒绝、类型错拒绝、未知字段拒绝；
// - schema 单一来源逐字节比对（同 94 批，但这次覆盖**全部** 33 个工具、**两个**协议）；
// - 负例：摘掉 required ⇒ 缺必填被放行；造第二套 schema ⇒ 单一来源会红；
// - 也不许把「合法参数照常执行」改坏（golden：本轮动过的六个工具逐值比对）。
//
// 与 94 批 [ToolSchemaContractTest] 的分工（两处都留着，别合并）：
// - 94 批钉的是**四个核心文件工具**的「不执行 + 原文回灌」全链路（走 GuardPipeline，
//   真执行、真落盘、taps 计数）；它证明「非法参数一次都不执行」；
// - 本文件钉的是**全部工具的 schema 本身**：每个工具都说得出「哪个参数、错在哪」，
//   且发出去的那一份与校验用的那一份是同一个对象。执行闸只有一条链
//   （GuardPipeline 先 [ToolRegistry.validateCall]），所以「不执行」不在本文件重复验。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.PersonaFiles
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ToolSchemaAllTest {

    private val roots = mutableListOf<File>()

    /** 全局可变接线点（ask_user / update_plan 的 sink）用完必须还原，别污染同 JVM 的别的用例。 */
    @After
    fun cleanup() {
        roots.forEach { it.deleteRecursively() }
        AskUserTool.sink = null
        PlanTool.sink = null
        // 第四百九十九批：ask_user 现在过进门闸（先自查/去重/日预算）——单例状态谁用谁还
        AskIntakeGate.resetForTest()
        AskGovLedger.resetForTest()
    }

    // ── ① 全量：33 个工具一条不漏，S1–S12 全过 ─────────────────────────────

    @Test
    fun `全部工具_schema_契约齐全_一个不漏`() {
        val reg = registryOf(newRoot())
        // 名册三方相等：分组表（唯一一张）＝ 注册表实到 ＝ 本文件的样本表。
        // 新增工具忘了同步样本表 ⇒ 这里先红，不必等某条用例莫名少跑一个工具。
        assertEquals(
            "注册表里的工具与 ToolGroupTable 不一致（新工具要先登记分组）",
            ToolGroupTable.GROUP_OF.keys,
            reg.names().toSet(),
        )
        assertEquals(
            "本文件的样本表与真实注册表不一致：新增/删除工具要同步 REQUIRED_ONLY",
            reg.names().toSet(),
            REQUIRED_ONLY.keys,
        )
        val bad = reg.schemaIssues()
        assertTrue(
            "这些工具的 schema 不合规（规则代号见 ToolSchemaRules）：\n" +
                bad.entries.joinToString("\n") { (name, list) -> "  $name → $list" },
            bad.isEmpty(),
        )
    }

    @Test
    fun `白名单不许过期_也不许漏登记`() {
        val reg = registryOf(newRoot())
        val names = reg.names().toSet()
        assertTrue(
            "REQUIRED_EMPTY_OK 里有根本没注册的工具（过期条目）：${ToolSchemaRules.REQUIRED_EMPTY_OK.keys - names}",
            names.containsAll(ToolSchemaRules.REQUIRED_EMPTY_OK.keys),
        )
        assertTrue(
            "ADDITIONAL_OPEN_OK 里有根本没注册的工具（过期条目）：${ToolSchemaRules.ADDITIONAL_OPEN_OK.keys - names}",
            names.containsAll(ToolSchemaRules.ADDITIONAL_OPEN_OK.keys),
        )
        // 反向：真正空 required 的工具必须都在白名单里（漏登记由 audit 的 S5 报，
        // 这里再从注册表侧核一遍，两处都红才算真漏）
        val emptyRequired = reg.all().filter { it.inputSchema.optJSONArray("required")?.length() == 0 }
            .map { it.name }.toSet()
        assertEquals(
            "空 required 的实到集合与白名单不一致",
            emptyRequired,
            ToolSchemaRules.REQUIRED_EMPTY_OK.keys.filter { it in names }.toSet(),
        )
    }

    // ── ② 每个工具 × 四类用例 ─────────────────────────────────────────────

    @Test
    fun `合法参数_全部工具都放行_含全部可选字段`() {
        val reg = registryOf(newRoot())
        for (name in reg.names()) {
            val schema = reg.all().first { it.name == name }.inputSchema
            // (a) 只填必填
            assertNull(
                "$name 的最小合法参数被拒了：${reg.validateCall(name, REQUIRED_ONLY.getValue(name))}",
                reg.validateCall(name, REQUIRED_ONLY.getValue(name)),
            )
            // (b) 把 schema 里**列出来的每个可选字段**都填上（模型全填时不许被自己的 schema 拒）
            val full = fullArgs(name, schema)
            assertNull(
                "$name 把 properties 全填上反而被拒了（schema 承认的参数必须能收）：${reg.validateCall(name, full)}",
                reg.validateCall(name, full),
            )
        }
    }

    @Test
    fun `缺必填_每个工具都指名道姓`() {
        val reg = registryOf(newRoot())
        var checked = 0
        for (spec in reg.all()) {
            val required = spec.inputSchema.optJSONArray("required") ?: continue
            if (required.length() == 0) continue
            val key = required.optString(0)
            val args = copyOf(REQUIRED_ONLY.getValue(spec.name)).also { it.remove(key) }
            val err = reg.validateCall(spec.name, args)
            assertNotNull("${spec.name} 少了必填「$key」却放行了", err)
            assertTrue("${spec.name} 的错误原文没点名「$key」：$err", err!!.contains(key))
            checked++
        }
        // 33 个工具里 26 个有必填（其余 7 个是白名单里的全可选）
        assertTrue("这条用例一个工具都没验到（判据空了）", checked >= 20)
    }

    @Test
    fun `类型错_每个工具都指出期望与实到`() {
        val reg = registryOf(newRoot())
        for (spec in reg.all()) {
            val props = spec.inputSchema.optJSONObject("properties") ?: continue
            val key = props.names()?.optString(0) ?: continue
            val def = props.optJSONObject(key) ?: continue
            val args = fullArgs(spec.name, spec.inputSchema).put(key, wrongValue(def.optString("type")))
            val err = reg.validateCall(spec.name, args)
            assertNotNull("${spec.name}.$key 类型错（${def.optString("type")}）却放行了", err)
            assertTrue("${spec.name} 的错误原文没点名「$key」：$err", err!!.contains(key))
        }
    }

    @Test
    fun `未知字段_除白名单外一律拒绝并列出可用参数`() {
        val reg = registryOf(newRoot())
        var checked = 0
        for (spec in reg.all()) {
            if (spec.name in ToolSchemaRules.ADDITIONAL_OPEN_OK) continue
            val args = copyOf(REQUIRED_ONLY.getValue(spec.name)).put("zd_probe_unknown", 1)
            val err = reg.validateCall(spec.name, args)
            assertNotNull("${spec.name} 收到未知字段却放行了（幻觉参数会被静默接受）", err)
            assertTrue("${spec.name} 的错误原文没点名未知字段：$err", err!!.contains("zd_probe_unknown"))
            assertTrue("${spec.name} 的错误原文没列可用参数：$err", err!!.contains("可用参数"))
            checked++
        }
        assertTrue("未知字段这条一个工具都没验到", checked >= 25)
    }

    /**
     * 353 扫描门禁（兄弟位键的一次性扫完＋永久盯防）。
     *
     * `inputSchema` 顶层只许有标准四件（type/properties/required/additionalProperties）：
     * 多出来的键不在 `properties` 里，模型看得见、SchemaCheck 却按「未知参数」拒收——
     * 参数写了也进不了工具（353 的教训：contract 在兄弟位躺着，242 的契约在真实路径
     * 上断了六天，直调 controller 的测试全绿也照断）。谁再写出一个兄弟位键，这里当场红。
     */
    @Test
    fun `schema顶层只有标准四件_兄弟位键当场红_353扫描`() {
        val reg = registryOf(newRoot())
        val standard = setOf("type", "properties", "required", "additionalProperties")
        val offenders = reg.all().mapNotNull { spec ->
            val odd = spec.inputSchema.keys().asSequence().toList() - standard
            if (odd.isEmpty()) null else "${spec.name}：$odd"
        }
        assertTrue(
            "这些工具的 inputSchema 有 properties 兄弟位的键（模型看得见、注册表拒收）：\n" +
                offenders.joinToString("\n") { "  $it" },
            offenders.isEmpty(),
        )
    }

    // ── ③ 单一来源：两个协议、全部工具、逐字节 ────────────────────────────

    @Test
    fun `两个协议发出去的schema_与注册表校验用的是同一份`() {
        val reg = registryOf(newRoot())
        val openAi = HashMap<String, String>()
        val sent = reg.toolsJsonOpenAi(SESSION)
        for (i in 0 until sent.length()) {
            val fn = sent.getJSONObject(i).getJSONObject("function")
            openAi[fn.getString("name")] = fn.getJSONObject("parameters").toString()
        }
        val anthropic = HashMap<String, String>()
        val sentA = reg.toolsJsonAnthropic(SESSION)
        for (i in 0 until sentA.length()) {
            val obj = sentA.getJSONObject(i)
            anthropic[obj.getString("name")] = obj.getJSONObject("input_schema").toString()
        }
        // 609：发出去的 tools 数组 ＝ **启用的**工具（DEFAULT_DISABLED 里的默认关件不发是设计，
        // 不是漏发）；所以期望集取 enabledNames()，逐工具对拍也只对发出去的那些。
        val visible = reg.enabledNames().toSet()
        assertEquals("tools 数组没发全（有工具看不见）", visible, openAi.keys)
        assertEquals("anthropic 的 tools 数组没发全", visible, anthropic.keys)
        for (spec in reg.all().filter { it.name in visible }) {
            val local = spec.inputSchema.toString()
            assertEquals("${spec.name}（openai）发出去的不是校验用的那一份 ⇒ 模型按 A 写、校验按 B 判", local, openAi[spec.name])
            assertEquals("${spec.name}（anthropic）发出去的不是校验用的那一份", local, anthropic[spec.name])
        }
    }

    // ── ④ golden：本轮动过 schema 的工具，合法参数照旧执行 ────────────────

    @Test
    fun `golden_update_plan_合法参数原样进落点`() {
        val root = newRoot()
        val reg = registryOf(root)
        var seen: JSONObject? = null
        PlanTool.sink = object : PlanSink {
            override fun submit(args: JSONObject): ToolOutcome {
                seen = JSONObject(args.toString())
                return ToolOutcome.Ok("计划已更新：1 条")
            }
        }
        val args = JSONObject()
            .put("items", JSONArray().put(JSONObject().put("text", "写第十节").put("status", "doing")))
        val out = reg.find("update_plan")!!.executor(args)
        assertEquals("合法参数必须照旧执行成功", "计划已更新：1 条", (out as ToolOutcome.Ok).text)
        assertEquals(
            "参数被改过（schema 的改动不许动合法参数的行为）",
            args.toString(),
            seen!!.toString(),
        )
    }

    @Test
    fun `golden_ask_user_合法参数原样变成一张卡`() {
        val root = newRoot()
        val reg = registryOf(root)
        var card: AskUserRequest? = null
        AskUserTool.sink = { req ->
            card = req
            req.options.first()
        }
        val args = JSONObject()
            .put("question", "这两条要删吗？")
            .put(
                "options",
                JSONArray()
                    .put(JSONObject().put("id", "keep").put("label", "都留着"))
                    .put(JSONObject().put("id", "big").put("label", "删大的").put("recommended", true)),
            )
        val out = reg.find("ask_user")!!.executor(args)
        assertTrue("合法参数必须照旧弹卡并回灌答案：$out", out is ToolOutcome.Ok)
        assertEquals("问题要原样传下去", "这两条要删吗？", card!!.question)
        assertEquals("推荐项必须排第一（用户 2026-10-19 口径）", "big", card!!.options.first().id)
        assertEquals("用户点了哪个就回哪个", "用户选了：删大的", (out as ToolOutcome.Ok).text)
    }

    @Test
    fun `golden_capabilities_不带参数就念名册`() {
        val root = newRoot()
        val reg = registryOf(root)
        val out = reg.find("capabilities")!!.executor(JSONObject())
        val text = (out as ToolOutcome.Ok).text
        assertTrue("名册必须列出当前可见工具：$text", text.contains("当前可见工具"))
        assertTrue("名册必须列组：$text", text.contains("core"))
    }

    @Test
    fun `golden_library_list_合法参数照旧列清单`() {
        val root = newRoot()
        File(root, "投递/武侠").mkdirs()
        File(root, "投递/武侠/书.txt").writeText("内容", Charsets.UTF_8)
        val reg = registryOf(root)
        val out = reg.find("library_list")!!.executor(JSONObject().put("dir", "deliver"))
        val text = (out as ToolOutcome.Ok).text
        assertTrue("清单里要有那个文件：$text", text.contains("书.txt"))
    }

    @Test
    fun `golden_write_skill_合法参数照旧写盘`() {
        val root = newRoot()
        val reg = registryOf(root)
        val out = reg.find("write_skill")!!.executor(
            JSONObject().put("name", "试样").put("scope", "project").put("body", "# 试样\n<!-- contract success element_appears=结果 -->\n"),
        )
        assertTrue("合法参数必须照旧写成功：$out", out is ToolOutcome.Ok)
        assertTrue("SKILL.md 没落盘", File(root, "技能/试样/SKILL.md").exists())
    }

    @Test
    fun `负例_写技能没有契约_success只能靠看起来成了_拒收且不落盘`() {
        val root = newRoot()
        val reg = registryOf(root)
        val out = reg.find("write_skill")!!.executor(
            JSONObject().put("name", "试样").put("scope", "project").put("body", "# 试样\n"),
        )
        assertTrue("没契约必须拒收：$out", out is ToolOutcome.Rejected)
        assertTrue("拒绝要说到 G2：$out", (out as ToolOutcome.Rejected).reason.contains("G2"))
        assertFalse("拒收就一个字节都不许写", File(root, "技能/试样/SKILL.md").exists())
    }

    // ── ⑤ 负例：证明上面那批断言不是空转 ───────────────────────────────────

    @Test
    fun `负例_摘掉required_缺必填就会被放行`() {
        val reg = registryOf(newRoot(), stripRequired = true)
        val err = reg.validateCall("write_file", JSONObject().put("path", "x.md"))
        assertNull(
            "摘掉 required 之后缺 content 仍被拒 ⇒ 拦住它的不是 required 本身，" +
                "本文件「缺必填_指名道姓」那条是假绿",
            err,
        )
    }

    @Test
    fun `负例_放开additionalProperties_未知字段就会被放行`() {
        val reg = registryOf(newRoot(), allowAdditional = true)
        val err = reg.validateCall("read_file", JSONObject().put("path", "a.md").put("zd_probe_unknown", 1))
        assertNull("放开 additionalProperties 之后未知字段仍被拒 ⇒ 两条断言的靶心不是同一个开关", err)
    }

    @Test
    fun `负例_造第二套schema_单一来源比对会红`() {
        val root = newRoot()
        val reg = registryOf(root)
        val shipped = reg.find("read_file")!!.inputSchema
        // 注册表里换一份（等于「发出去的」与「工厂里的」变成两套）
        val second = JSONObject(shipped.toString()).put("zd_second_source", true)
        reg.register(reg.find("read_file")!!.let { it.copy(inputSchema = second) })
        val fromFactory = BaopuToolCatalog.ENTRIES.first { it.name == "read_file" }.factory { root }.inputSchema
        assertNotEquals(
            "注册表被换成第二套 schema 之后仍然相等 ⇒ 单一来源比对根本没在比两个来源",
            fromFactory.toString(),
            reg.find("read_file")!!.inputSchema.toString(),
        )
    }

    @Test
    fun `负例_缺schema的工具_体检账里必须留下名字`() {
        val reg = registryOf(newRoot())
        reg.register(
            ToolSpec(
                name = "zd_no_schema",
                description = "故意不合规：没有 properties/required/additionalProperties",
                inputSchema = jsonObjectOf("type" to "object"),
            ) { ToolOutcome.Ok("x") },
        )
        val issues = reg.schemaIssues()["zd_no_schema"]
        assertNotNull("缺 schema 的工具没被记账 ⇒ 门禁是空转", issues)
        assertTrue("记账里要点出 required：$issues", issues!!.any { it.contains(ToolSchemaRules.S4_NO_REQUIRED) })
        assertTrue("记账里要点出 additionalProperties：$issues", issues.any { it.contains(ToolSchemaRules.S7_ADDITIONAL_OPEN) })
    }

    // ── 夹具 ─────────────────────────────────────────────────────────────

    /**
     * 真注册表（不是手搓假件）：[BaopuToolCatalog] 27 条 + 运行时那 4 条，一个不少。
     *
     * 与 94 批的 `registryOf` 做两处同样的**测试专用**改动：解锁全部组（否则 `find` 回的是
     * 「组未解锁」拒绝桩）；CONFIRM 降级为 FREE（确认卡是线上交互，JVM 里没人点）。
     */
    private fun registryOf(
        root: File,
        stripRequired: Boolean = false,
        allowAdditional: Boolean = false,
    ): ToolRegistry {
        val reg = ToolRegistry(InMemoryToolPrefs())
        BaopuToolCatalog.loadInto(reg) { root }
        reg.register(SkillTools.spec(workspaceRoot = { root }, personaFiles = { PersonaFiles(File(root, "global"), root) }))
        reg.register(AppendPersonaTool.spec(personaFiles = { PersonaFiles(File(root, "global"), root) }))
        reg.currentSessionId = SESSION
        reg.unlockStore().unlock(SESSION, ToolGroup.values().toList())
        // 契约测试只看 schema，不看确认流程 ⇒ 统一降成 FREE，省掉「没人点卡」的噪声
        for (name in reg.names().toList()) {
            val spec = reg.find(name) ?: continue
            val schema = if (stripRequired || allowAdditional) mutate(spec.inputSchema, stripRequired, allowAdditional) else spec.inputSchema
            reg.register(spec.copy(inputSchema = schema, permission = ToolPermission.FREE))
        }
        return reg
    }

    private fun mutate(schema: JSONObject, stripRequired: Boolean, allowAdditional: Boolean): JSONObject {
        val out = JSONObject()
        val names = schema.names() ?: return out
        for (i in 0 until names.length()) {
            val key = names.optString(i)
            if (stripRequired && key == "required") continue
            if (allowAdditional && key == "additionalProperties") continue
            out.put(key, schema.get(key))
        }
        if (allowAdditional) out.put("additionalProperties", true)
        return out
    }

    /** 按 schema 自己列的 properties 造一份「全填」的合法参数（值按 type/enum/minimum 造）。 */
    private fun fullArgs(name: String, schema: JSONObject): JSONObject {
        val props = schema.optJSONObject("properties") ?: return JSONObject()
        val out = JSONObject()
        val keys = props.names() ?: return out
        for (i in 0 until keys.length()) {
            val key = keys.optString(i)
            val def = props.optJSONObject(key) ?: continue
            out.put(key, sampleValue(name, key, def))
        }
        return out
    }

    private fun sampleValue(name: String, key: String, def: JSONObject): Any {
        ARRAY_OF_OBJECTS["$name.$key"]?.let { return it() }
        return when (def.optString("type")) {
            "string" -> def.optJSONArray("enum")?.let { en -> en.optString(0) } ?: "示例"
            "integer" -> {
                val min = if (def.has("minimum")) def.optDouble("minimum") else 1.0
                val max = if (def.has("maximum")) def.optDouble("maximum") else 1_000.0
                min.coerceAtMost(max).toLong().coerceAtLeast(0L).toInt()
            }
            "number" -> 1.0
            "boolean" -> true
            "array" -> def.optJSONObject("items")?.optJSONArray("enum")?.let { en ->
                JSONArray().put(en.optString(0))
            } ?: JSONArray()
            "object" -> JSONObject()
            else -> "示例"
        }
    }

    /** 与声明类型不符的一个值（类型错用例用）。 */
    private fun wrongValue(type: String): Any = when (type) {
        "string" -> 12345
        "integer", "number" -> "不是数字"
        "boolean" -> "true"
        "array" -> "不是数组"
        "object" -> "不是对象"
        else -> 12345
    }

    private fun copyOf(src: JSONObject): JSONObject = JSONObject(src.toString())

    private fun newRoot(): File =
        kotlin.io.path.createTempDirectory("zd-schema119-").toFile().also { roots += it }

    private companion object {
        /** 评测会话号（与真会话分格，不碰线上状态）。 */
        const val SESSION = 11_919L

        /**
         * 每个工具的**最小合法参数**（只填必填）。
         *
         * 这张表是「工具名册」的第二份显式清单：新增工具必须在这里加一行，否则
         * [全部工具_schema_契约齐全_一个不漏] 会先红（比「少跑一个工具」更容易发现）。
         * 值本身不求真（契约只看类型/必填/枚举），求的是**每个工具都被点到**。
         */
        val REQUIRED_ONLY: Map<String, JSONObject> = mapOf(
            // 988：精确计算
            "calc" to JSONObject().put("expression", "7*8"),
            // 第二百一十八批：工具补齐 v1（六件）
            "sheet_read" to JSONObject().put("path", "biao.xlsx"),
            // 第六百三十二批：轻办公两件（最小合法参数 = 一个段落 / 一个空 sheet）
            "docx_write" to JSONObject().put(
                "blocks",
                JSONArray().put(JSONObject().put("type", "paragraph").put("text", "示例")),
            ),
            "xlsx_write" to JSONObject().put(
                "sheets",
                JSONArray().put(
                    JSONObject().put("name", "Sheet1")
                        .put("rows", JSONArray().put(JSONArray().put("示例"))),
                ),
            ),
            // 642：套模板（最小合法参数 = 一份模板 + 一个字段）
            "docx_template" to JSONObject().put("template", "模板.docx")
                .put("fields", JSONObject().put("姓名", "张三")),
            // 621：剧本五件（最小合法参数：outline 一场戏核 / approve+export+trace 只给片名 /
            // write 一场最小戏：地点+时间+一拍动作）
            "script_outline" to JSONObject().put("project", "片名").put("mode", "original")
                .put(
                    "scenes",
                    JSONArray().put(JSONObject().put("summary", "开场：雨夜等人")),
                ),
            "script_approve" to JSONObject().put("project", "片名"),
            "script_write" to JSONObject().put("project", "片名").put(
                "scene",
                JSONObject().put("id", "S01").put("location", "咖啡馆").put("time", "夜")
                    .put(
                        "beats",
                        JSONArray().put(JSONObject().put("kind", "action").put("text", "她推门进来。")),
                    ),
            ),
            "script_export" to JSONObject().put("project", "片名"),
            "script_trace" to JSONObject().put("project", "片名"),
            // 654：模型提交口（最小合法草案＝一句话目标 + 一步点击，证据指回会话；摘要无参数）
            "learn_draft_submit" to JSONObject().put(
                "draft",
                JSONObject().put("goal", "查装车").put(
                    "skeleton",
                    JSONArray().put(
                        JSONObject().put("i", 1).put("intent", "查询").put("a", "click")
                            .put("url", "https://example.test/list")
                            .put(
                                "el",
                                JSONObject().put("tag", "BUTTON").put("name", "查询")
                                    .put("xp", "/html/body/button[1]"),
                            )
                            .put("ev", JSONArray().put("观察/会话-abc.jsonl#seq1")),
                    ),
                ),
            ),
            "learn_trace_summary" to JSONObject(),
            // 第二百三十二批：通用表格问答（两条入口二选一，样本给一句话那条）
            "table_query" to JSONObject().put("question", "一共几个人"),
            "search_web" to JSONObject().put("query", "word"),
            "schedule_task" to JSONObject().put("action", "list"),
            // 第三百九十九批：事件触发（最小合法参数 = list；create 的完整校验在 TriggerToolTest）
            "event_trigger" to JSONObject().put("action", "list"),
            "clipboard_write" to JSONObject().put("text", "text"),
            "notify" to JSONObject().put("title", "t").put("body", "b"),
            "phone_dial" to JSONObject().put("number", "13800138000"),
            "read_file" to JSONObject().put("path", "a.md"),
            "list_dir" to JSONObject().put("path", "资料库"),
            "search_in_files" to JSONObject().put("path", "资料库").put("query", "词"),
            "find_files" to JSONObject().put("pattern", "斗罗"),
            // 492 B②：index_browse 全可选（REQUIRED_EMPTY_OK 有签字）；index_search 必填 query
            "index_browse" to JSONObject(),
            "index_search" to JSONObject().put("query", "灵潮"),
            "book_outline" to JSONObject().put("path", "书.txt"),
            "file_info" to JSONObject().put("path", "a.md"),
            "write_file" to JSONObject().put("path", "o.md").put("content", "甲乙\n丙"),
            "edit_file" to JSONObject().put("path", "a.md").put("op", "append").put("content", "新行"),
            "move_path" to JSONObject().put("from", "a.md").put("to", "b.md"),
            "convert_encoding" to JSONObject().put("path", "a.md"),
            // 第二百六十九批：打包/解包（sources 是字符串数组，最小合法给一个文件）
            // 第四百九十一批：备份/还原（参数全可选 ⇒ 最小合法就是空对象）
            "export_data" to JSONObject(),
            "import_data" to JSONObject(),
            "archive_pack" to JSONObject().put("dest", "包.zip").put("sources", JSONArray().put("a.md")),
            "archive_extract" to JSONObject().put("archive", "包.zip"),
            // 288：复制/批量/整理五件（copy 必填 from/to；bulk 必填 dir/dest；
            // organize 必填 dir，undo_receipt 分支带 dir 也合法；preview 必填 dir）
            "copy_path" to JSONObject().put("from", "投递/a.txt").put("to", "产物/a.txt"),
            "bulk_move" to JSONObject().put("dir", "投递").put("dest", "产物/归档"),
            "bulk_copy" to JSONObject().put("dir", "投递").put("dest", "产物/副本"),
            "organize" to JSONObject().put("dir", "收料"),
            "organize_preview" to JSONObject().put("dir", "收料"),
            // 小说工程三件（第一百五十五批）：create 必填书名；project/continue 必填项目路径
            "novel_create" to JSONObject().put("title", "书名"),
            "novel_project" to JSONObject().put("path", "小说/书名"),
            "novel_continue" to JSONObject().put("path", "小说/书名"),
            // 1076：正文写入口（必填 章号＋正文；book 可省略＝唯一项目）
            "novel_chapter_write" to JSONObject().put("no", 1).put("body", "正文"),
            // 1094：单章补投影（必填只有章号）
            "novel_chapter_reproject" to JSONObject().put("no", 1),
            // 1108：claim 残留清理（三个参数全可选，样例给空对象）
            "novel_claim_gc" to JSONObject(),
            // 1109：镜像批量补投影两件（参数全可选；sync 样例给点名两章＋批大小，验数组参数形状）
            "novel_mirror_audit" to JSONObject(),
            "novel_mirror_sync" to JSONObject().put("chapters", JSONArray().put(1).put(7)).put("batch", 2),
            // 610：通读两件（必填只有 path；mode/query 等全可选）
            "novel_readthrough" to JSONObject().put("path", "投递/书.txt"),
            "novel_readthrough_run" to JSONObject().put("path", "投递/书.txt"),
            "browser_open" to JSONObject().put("url", "https://m.bing.com"),
            "browser_snapshot" to JSONObject(),
            "browser_evidence" to JSONObject(),
            "browser_click" to JSONObject().put("target", "#a"),
            "browser_type" to JSONObject().put("target", "#a").put("text", "字"),
            "browser_scroll" to JSONObject().put("direction", "down"),
            "browser_screenshot" to JSONObject(),
            // 第一百七十七批：坐标四件＋等待（tap/swipe/press 必填坐标；key 必填键名；wait 全可选）
            "browser_tap" to JSONObject().put("x", 10).put("y", 20),
            "browser_swipe" to JSONObject().put("x1", 0).put("y1", 0).put("x2", 30).put("y2", 40),
            "browser_long_press" to JSONObject().put("x", 10).put("y", 20),
            "browser_key" to JSONObject().put("key", "enter"),
            "browser_wait" to JSONObject(),
            // 228 批 B 片九件（导航三件与 tabs_list 全可选；select/hover/滚进视口/切/关必填目标）
            "browser_back" to JSONObject(),
            "browser_forward" to JSONObject(),
            "browser_reload" to JSONObject(),
            "browser_select" to JSONObject().put("target", "@e1").put("value", "选项"),
            "browser_hover" to JSONObject().put("target", "@e1"),
            "browser_scroll_into_view" to JSONObject().put("target", "@e1"),
            "browser_tabs_list" to JSONObject(),
            "browser_tabs_switch" to JSONObject().put("tab_id", 2),
            "browser_tabs_close" to JSONObject().put("tab_id", 2),
            "update_plan" to JSONObject().put(
                "items",
                JSONArray().put(JSONObject().put("text", "写第十节").put("status", "doing")),
            ),
            "library_list" to JSONObject(),
            "library_organize" to JSONObject().put("action", "index"),
            "kb_index" to JSONObject(),
            "kb_search" to JSONObject().put("query", "第一章"),
            // 649 批一：资料包检索（q 必填，k 1..3）
            "pack_search" to JSONObject().put("q", "勃起温度"),
            "delete_path" to JSONObject(),
            "image_ops" to JSONObject().put("action", "palette").put("path", "a.png"),
            // 第一百五十八批：文生图（只给最小合法形状：一句提示词）
            "generate_image" to JSONObject().put("prompt", "画一只橘猫"),
            // 第一百八十六批：画板/图表/表格（契约只看类型，值不求真）
            "render_artifact" to JSONObject().put("content", "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"10\" height=\"10\"/></svg>"),
            "draw_chart" to JSONObject().put("kind", "bar").put(
                "data",
                JSONObject()
                    .put("categories", JSONArray().put("一月"))
                    .put(
                        "series",
                        JSONArray().put(
                            JSONObject().put("name", "销量").put("values", JSONArray().put(3)),
                        ),
                    ),
            ),
            "draw_table" to JSONObject().put("source", "| 甲 |\n|---|\n| 一 |"),
            "ask_user" to JSONObject().put("question", "选哪个？").put(
                "options",
                JSONArray()
                    .put(JSONObject().put("label", "留着"))
                    .put(JSONObject().put("label", "删掉")),
            ),
            "card_inspect" to JSONObject().put("path", "c.json"),
            "card_export" to JSONObject().put("path", "c.json").put("out", "c.png"),
            "card_build" to JSONObject(),
            // 597：立绘外貌两件（最小合法形状；文件存在性不归 schema 管）
            "portrait_look" to JSONObject().put(
                "paths",
                JSONArray().put("立绘/a.png"),
            ),
            "portrait_appearance" to JSONObject().put("action", "draft"),
            "capabilities" to JSONObject(),
            "preview_local_file" to JSONObject().put("path", "产物/首页.html"),
            // 1344：真卡投影的最小合法参数（作品名＋角色 id）
            "projection_open" to JSONObject().put("work", "走查样例").put("roleId", "hero"),
            // 第一百二十七批：多 Agent 协作（只给最小合法形状：一条带 goal 的子任务）
            "run_subtasks" to JSONObject().put(
                "subtasks",
                JSONArray().put(JSONObject().put("goal", "读 a.md 写摘要")),
            ),
            // 第六百一十四批：外部 A2A 委派（必填 endpoint＋task；writes/task_id 都可省）
            "delegate_peer_task" to JSONObject()
                .put("endpoint", "https://peer.example/a2a")
                .put("task", "把这份清单里缺货的 SKU 列出来"),
            // 第六百四十八批 ②：准入考试独立入口（唯一必填就是 endpoint——不派活，所以没有 task）
            "exam_peer_agent" to JSONObject().put("endpoint", "https://peer.example/a2a"),
            "write_skill" to JSONObject().put("name", "试样").put("body", "# 试样\n"),
            "append_persona" to JSONObject().put("text", "先列计划再动手"),
            // 第一百九十五批：查询（唯一必填是 ask，三档之一；其余四个条件都可省）
            "logistics_query" to JSONObject().put("ask", "loaded"),
            // 第二百二十四批：表单填写（唯一必填是 fields；形状是「字段名 → 要填的值」）
            "form_fill" to JSONObject().put("fields", JSONObject().put("标题", "A")),
            // 228 批 C 片：示教/回放五件（start/stop/save 全可选；replay 必填 name；trust 必填 action）
            "teach_record_start" to JSONObject(),
            "teach_record_stop" to JSONObject(),
            "teach_skill_save" to JSONObject(),
            "browser_replay_skill" to JSONObject().put("name", "查货"),
            "teach_site_trust" to JSONObject().put("action", "list"),
            // 622：动作脚本导出/导入（唯一必填是 name——导出哪个/导入哪个）
            "teach_skill_export" to JSONObject().put("name", "查货"),
            "teach_skill_import" to JSONObject().put("name", "查货"),
            // 624C：纠正两件（apply 唯一必填 name/step/op/reason；resume 是 name/step）
            "teach_correct_apply" to JSONObject()
                .put("name", "查货").put("step", 2).put("op", "setValue").put("value", "WB999").put("reason", "单号要填新运单"),
            "teach_correct_resume" to JSONObject().put("name", "查货").put("step", 2),
            // 502：MCP 自配五件（list 全可选且有 REQUIRED_EMPTY_OK 签字；其余各有必填）
            "mcp_list" to JSONObject(),
            // 527：治理出口无参数（REQUIRED_EMPTY_OK 已签字）
            "governance_state" to JSONObject(),
            // 322：小黑板读无参数（REQUIRED_EMPTY_OK 已签字）；写唯一必填是整篇 text
            "board_read" to JSONObject(),
            "board_write" to JSONObject().put("text", "下一步：查 527 出口的第四段"),
            // 541：待办中心三件（list 无参数——REQUIRED_EMPTY_OK 已签字；add 必填 text；
            // mark_done 必填 id，样本值只求"填对了键"，不求那条待办真存在）
            "todo_list" to JSONObject(),
            "todo_add" to JSONObject().put("text", "把交付报告写完"),
            "todo_mark_done" to JSONObject().put("id", "t1"),
            // 544：项目账本三件（list 只带可选 includeArchived——REQUIRED_EMPTY_OK 已签字；
            // add 必填 title，sourceMsgId 574 起可选；status 必填 id＋status，样本值只求"填对了键"）
            "ledger_list" to JSONObject(),
            "ledger_add" to JSONObject().put("title", "把这道门禁接到账上")
                .put("sourceMsgId", "msg-2026-11-09-001"),
            "ledger_status" to JSONObject().put("id", "L1").put("status", "flying"),
            "mcp_add_server" to JSONObject().put("url", "https://m.example.com/mcp"),
            "mcp_connect" to JSONObject().put("id", "s0a1b2c"),
            "mcp_disconnect" to JSONObject().put("id", "s0a1b2c"),
            "mcp_set_token" to JSONObject().put("id", "s0a1b2c").put("token", "sample"),
            // 609：小说资产六件（读四件 path 全可选——REQUIRED_EMPTY_OK 已签字；
            // 写两件必填：append = path+name+at，reply = path+thread+text）
            "novel_roster" to JSONObject(),
            "novel_relations" to JSONObject(),
            "novel_timeline" to JSONObject(),
            "novel_annotations" to JSONObject(),
            "novel_timeline_append" to JSONObject()
                .put("path", "小说/书名/时间线/主线.tjson5").put("name", "灵潮爆发").put("at", "2026-11-12"),
            "novel_annotation_reply" to JSONObject()
                .put("path", "小说/书名/批注/第一卷.ajson5").put("thread", "t1").put("text", "收到，第十节补"),
        )

        /** 数组成员的参数（按「工具名.参数名」索引）：自动造不出有意义的元素，手写。 */
        val ARRAY_OF_OBJECTS: Map<String, () -> JSONArray> = mapOf(
            "ask_user.options" to {
                JSONArray()
                    .put(JSONObject().put("id", "keep").put("label", "留着"))
                    .put(JSONObject().put("id", "drop").put("label", "删掉").put("recommended", true))
            },
            "update_plan.items" to {
                JSONArray().put(JSONObject().put("text", "写第十节").put("status", "doing"))
            },
        )
    }
}
