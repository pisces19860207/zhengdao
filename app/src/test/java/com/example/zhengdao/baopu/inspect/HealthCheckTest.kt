// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第二百九十一批 · 御医体检的门禁。四条红线，每条都对应派工单 291 §负例里的一句：
// ①没调用点仍报"健康" ⇒ 红；②零产出不写原因 ⇒ 红；③把"没人派活"记成"它坏了" ⇒ 红；
// ④体检自己弹卡打扰用户 ⇒ 红。另加两条自查：普查数字不许过期、四态/信号/卡点都是闭集。
//
// 还有一条最容易写成假绿的：**"没发现信号"不许写成"没有 bug"**——
// 所以这里钉的不是"有结论"，而是三种结果各自的话术（命中／未发现信号／未取样）不许互相冒充。
//
// 第五百五十七批去脆化（普查那一格）：小非零不再钉「恰 N 次」——新接口重名／新增合法
// 调用点都会假红（onSettled 实测踩过）。闸只问三件事：未接线保持 0、已接线 ≥1 处
// 生产调用点、高频口 ≥ 登记下限。裸名只数**调用形态**（`fun onSettled(` 定义不算接线，
// 否则删光调用点还剩定义假绿）；过滤换 CodeText（字符串里的同名字面不算数）。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.CodeText
import com.example.zhengdao.baopu.agent.ToolGroup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.example.zhengdao.testkit.TempSandboxPool
import org.junit.After

class HealthCheckTest {
    // 573：临时目录统一走 testkit/TempSandbox（经 TempSandboxPool 登记，@After 收口）；断言零改动。
    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()


    private val srcRoot = File("src/main/java/com/example/zhengdao/baopu/inspect")

    private fun code(f: File): String = f.readText(Charsets.UTF_8)
        .replace(Regex("""/\*[\s\S]*?\*/"""), " ")
        .replace(Regex("(?m)//.*$"), " ")

    private fun probe(
        name: String = "试件",
        callSites: Int = 1,
        present: Boolean = true,
        sink: String? = "账本",
        outputs: Int? = 1,
        lastOutputMs: Long? = 1L,
        previous: OrganState? = null,
        orphan: Boolean = false,
        byDesign: String? = null,
    ) = OrganProbe(
        name = name,
        entry = "X.y",
        declaredIn = "app/src/main/java/x/X.kt",
        callSites = callSites,
        present = present,
        sink = sink,
        outputs = outputs,
        lastOutputMs = lastOutputMs,
        previous = previous,
        orphan = orphan,
        byDesign = byDesign,
        evidence = listOf("X.kt:1 证据"),
    )

    // ── ① 没调用点仍报"健康" ────────────────────────────────────────────────

    @Test
    fun `负例①_零调用点在任何组合下都不会判成在干活`() {
        val states = OrganState.entries + listOf(null)
        states.forEach { prev ->
            listOf(true, false).forEach { present ->
                listOf<Int?>(0, null, 5).forEach { out ->
                    val v = HealthCheck.organ(probe(callSites = 0, present = present, outputs = out, previous = prev))
                    assertFalse("零调用点被判成 ${v.state}", v.state == OrganState.ACTIVE)
                }
            }
        }
    }

    @Test
    fun `负例①_零调用点默认进缺陷台账`() {
        val v = HealthCheck.organ(probe(callSites = 0))
        assertEquals(OrganState.NOT_WIRED, v.state)
        assertEquals(Disposition.DEFECT, v.disposition)
        assertEquals(NoOutputCause.NEVER_DISPATCHED, v.cause)
    }

    @Test
    fun `裁定关着的不进缺陷台账`() {
        val v = HealthCheck.organ(probe(callSites = 0, byDesign = "按 §10③ 关着"))
        assertEquals(OrganState.NOT_WIRED, v.state)
        assertEquals(Disposition.BY_DESIGN, v.disposition)
    }

    @Test
    fun `没实现的不算死代码`() {
        val v = HealthCheck.organ(probe(callSites = 0, present = false, byDesign = "290 在飞"))
        assertEquals(OrganState.NOT_WIRED, v.state)
        assertEquals(Disposition.BY_DESIGN, v.disposition)
    }

    @Test
    fun `孤儿件判该撤掉`() {
        val v = HealthCheck.organ(probe(callSites = 0, orphan = true))
        assertEquals(OrganState.UNUSED_OR_DEAD, v.state)
        assertEquals(Disposition.DEFECT, v.disposition)
    }

    // ── ② 零产出必须写原因 ─────────────────────────────────────────────────

    @Test
    fun `负例②_零产出必带原因`() {
        val v = HealthCheck.organ(probe(outputs = 0))
        assertEquals(OrganState.WIRED_NO_OUTPUT, v.state)
        assertNotNull(v.cause)
        assertTrue("原因不许为空", v.reason.isNotBlank())
    }

    @Test
    fun `负例②_有调用点没落点算接线半截`() {
        val v = HealthCheck.organ(probe(sink = null, outputs = 0))
        assertEquals(OrganState.WIRED_NO_OUTPUT, v.state)
        assertEquals(NoOutputCause.NO_SINK, v.cause)
        assertEquals(Disposition.DEFECT, v.disposition)
    }

    // ── ③ 没人派活 ≠ 它坏了 ────────────────────────────────────────────────

    @Test
    fun `负例③_从没产出过记没人派活`() {
        val v = HealthCheck.organ(probe(outputs = 0, lastOutputMs = null))
        assertEquals(NoOutputCause.NEVER_DISPATCHED, v.cause)
        assertTrue(v.reason.contains("没人派活"))
        assertFalse("不许把没人派活记成坏了", v.reason.contains("坏"))
    }

    @Test
    fun `负例③_以前有过产出这窗没有才算派了没效果`() {
        val v = HealthCheck.organ(probe(outputs = 0, lastOutputMs = 1_000L))
        assertEquals(NoOutputCause.DISPATCHED_NO_EFFECT, v.cause)
    }

    @Test
    fun `连续两次零产出判该撤掉`() {
        val v = HealthCheck.organ(probe(outputs = 0, previous = OrganState.WIRED_NO_OUTPUT))
        assertEquals(OrganState.UNUSED_OR_DEAD, v.state)
        assertEquals(Disposition.DEFECT, v.disposition)
    }

    // ── 未取样不许冒充四态 ─────────────────────────────────────────────────

    @Test
    fun `取不到产出数时四态留空_不许当成零产出`() {
        val v = HealthCheck.organ(probe(outputs = null))
        assertNull("未取样不是第五态，state 必须为空", v.state)
        assertEquals(NoOutputCause.UNMEASURABLE, v.cause)
        assertNotNull("要写清补什么才测得出", v.missingToMeasure)
        assertFalse("未取样不许写成零产出", v.reason.contains("零产出"))
    }

    @Test
    fun `有产出才判在干活`() {
        val v = HealthCheck.organ(probe(outputs = 7))
        assertEquals(OrganState.ACTIVE, v.state)
        assertNull(v.cause)
    }

    @Test
    fun `没有证据行连构造都不许`() {
        val bad = probe().copy(evidence = emptyList())
        val e = runCatching { HealthCheck.organ(bad) }.exceptionOrNull()
        assertNotNull("L14：无证据的结论必须抛", e)
        assertTrue(e!!.message!!.contains("L14"))
    }

    // ── 四态是闭集 ─────────────────────────────────────────────────────────

    @Test
    fun `四态只有四个且线值可往返`() {
        assertEquals(4, OrganState.entries.size)
        OrganState.entries.forEach { assertEquals(it, OrganState.ofWire(it.wire)) }
        assertNull(OrganState.ofWire("healthy"))
    }

    @Test
    fun `六类信号与七类卡点都是闭集`() {
        assertEquals(6, DefectSignal.entries.size)
        assertEquals(7, Blocker.entries.size)
        assertEquals(3, ScanOutcome.entries.size)
    }

    // ── 机能画像 ───────────────────────────────────────────────────────────

    @Test
    fun `理解卡_可见但零选择才判_不可见不算`() {
        val visible = HealthCheck.tool(ToolProbe("read_file", "CORE", visibleByDefault = true, calls = 0))
        assertTrue(visible.blockers.contains(Blocker.UNDERSTANDING))
        assertTrue("要写改描述不是删", visible.note.contains("改描述"))
        val hidden = HealthCheck.tool(ToolProbe("generate_image", "IMAGE", visibleByDefault = false, calls = 0))
        assertFalse(hidden.blockers.contains(Blocker.UNDERSTANDING))
        assertTrue(hidden.note.contains("不是描述问题"))
    }

    @Test
    fun `失败率低于六成才报_样本不够不报`() {
        val low = HealthCheck.tool(ToolProbe("a", "CORE", true, calls = 10, ok = 5))
        assertEquals(50, low.successRatePct)
        assertEquals(DefectSignal.LOW_SUCCESS, low.signal)
        val few = HealthCheck.tool(ToolProbe("b", "CORE", true, calls = 9, ok = 4))
        assertNull("样本 <10 不许报失败率异常", few.signal)
    }

    @Test
    fun `性能卡按P90判`() {
        val slow = HealthCheck.tool(ToolProbe("c", "CORE", true, calls = 3, ok = 3, p90Ms = 9_000L))
        assertTrue(slow.blockers.contains(Blocker.PERFORMANCE))
        val fast = HealthCheck.tool(ToolProbe("d", "CORE", true, calls = 3, ok = 3, p90Ms = 1_000L))
        assertFalse(fast.blockers.contains(Blocker.PERFORMANCE))
    }

    // ── 六类信号：三种结果不许互相冒充 ──────────────────────────────────────

    @Test
    fun `没取到数的四类一律未取样_不许说没问题`() {
        val s = HealthCheck.signals(SignalInput())
        listOf(DefectSignal.CRASH_ANR, DefectSignal.LEDGER_MISMATCH, DefectSignal.TEST_RED, DefectSignal.REPEAT_ASK)
            .forEach { assertEquals("$it 缺数却给了结论", ScanOutcome.NO_DATA, s.first { v -> v.signal == it }.outcome) }
        assertEquals(6, s.size)
    }

    @Test
    fun `空catch没写理由才算吞_写了理由算未发现`() {
        val silent = HealthCheck.signals(
            SignalInput(swallowSampled = true, swallowNotes = listOf(SwallowNote("A.kt:1", hasReason = false))),
        ).first { it.signal == DefectSignal.SWALLOWED }
        assertEquals(ScanOutcome.HIT, silent.outcome)

        val explained = HealthCheck.signals(
            SignalInput(swallowSampled = true, swallowNotes = listOf(SwallowNote("A.kt:1", hasReason = true))),
        ).first { it.signal == DefectSignal.SWALLOWED }
        assertEquals(ScanOutcome.NO_SIGNAL, explained.outcome)
        assertTrue(explained.note.contains("理由"))
    }

    @Test
    fun `测试绿只算未发现信号_不写成健康`() {
        val v = HealthCheck.signals(SignalInput(gatesRan = true)).first { it.signal == DefectSignal.TEST_RED }
        assertEquals(ScanOutcome.NO_SIGNAL, v.outcome)
        assertFalse(v.note.contains("健康"))
    }

    // ── 七类卡点 ───────────────────────────────────────────────────────────

    @Test
    fun `权限读数全缺时判未取样_不许报没有权限卡`() {
        val rows = listOf(HealthCheck.tool(ToolProbe("a", "CORE", true, calls = 5, ok = 5)))
        val b = HealthCheck.blockers(emptyList(), rows, SignalInput()).first { it.blocker == Blocker.PERMISSION }
        assertEquals(ScanOutcome.NO_DATA, b.outcome)
    }

    @Test
    fun `权限被拒三次算权限卡`() {
        val rows = listOf(HealthCheck.tool(ToolProbe("a", "CORE", true, calls = 5, ok = 2, permissionDenied = 3)))
        val b = HealthCheck.blockers(emptyList(), rows, SignalInput()).first { it.blocker == Blocker.PERMISSION }
        assertEquals(ScanOutcome.HIT, b.outcome)
        assertTrue(b.evidence.isNotEmpty())
    }

    @Test
    fun `接线卡只数进缺陷台账的那些_裁定关着的不算`() {
        val defect = HealthCheck.organ(probe(name = "金吾卫", callSites = 0))
        val byDesign = HealthCheck.organ(probe(name = "不良人", callSites = 0, byDesign = "按裁定关着"))
        val b = HealthCheck.blockers(listOf(defect, byDesign), emptyList(), SignalInput())
            .first { it.blocker == Blocker.WIRING }
        assertEquals(ScanOutcome.HIT, b.outcome)
        assertTrue(b.where.contains("金吾卫"))
        assertFalse("裁定关着的不许算接线卡", b.where.contains("不良人"))
    }

    @Test
    fun `七类卡点每类都有一行`() {
        val b = HealthCheck.blockers(emptyList(), emptyList(), SignalInput())
        assertEquals(7, b.size)
        assertEquals(Blocker.entries.toList(), b.map { it.blocker })
    }

    // ── 体检单：≤1 页、不弹卡、尾注不许省 ───────────────────────────────────

    @Test
    fun `体检单不超过一页且带尾注`() {
        val organs = (1..30).map { HealthCheck.organ(probe(name = "部位$it", callSites = 0)) }
        val sheet = HealthCheck.sheet(0L, organs, emptyList(), HealthCheck.signals(SignalInput()), emptyList())
        assertTrue("体检单超了一页：${sheet.lines.size}", sheet.lines.size <= HealthLimits.SHEET_MAX_LINES)
        assertTrue(sheet.lines.last().contains("未发现信号"))
        assertTrue(sheet.lines.any { it.contains("还有") })
    }

    @Test
    fun `体检单里没有健康二字`() {
        val sheet = HealthCheck.sheet(
            0L,
            listOf(HealthCheck.organ(probe(outputs = 3))),
            emptyList(),
            HealthCheck.signals(SignalInput(gatesRan = true)),
            emptyList(),
        )
        assertFalse("体检单不许出现『健康』这种结论级字样", sheet.lines.joinToString("\n").contains("健康"))
    }

    // ── 只读 / 不弹卡：源码门禁 ────────────────────────────────────────────

    @Test
    fun `体检层没有写口_也没有弹卡出口`() {
        val banned = listOf(
            "writeText", "appendText", "writeBytes", "mkdirs", "mkdir(", "execSQL",
            "DecisionLedger.record(", "AlertDialog", "Toast", "Snackbar", "OpinionWiring",
            "Budget(", "Dialog(",
        )
        listOf("HealthCheck.kt", "HealthSources.kt").forEach { name ->
            val text = code(File(srcRoot, name))
            banned.forEach { word -> assertFalse("$name 里出现了 $word（体检只读、不弹卡）", text.contains(word)) }
        }
    }

    @Test
    fun `体检层的SQL都带上界`() {
        val text = code(File(srcRoot, "HealthSources.kt"))
        val marks = Regex("""rawQuery\(""").findAll(text).map { it.range.first }.toList()
        assertTrue("取数层一条查询都没有？", marks.isNotEmpty())
        marks.forEachIndexed { i, start ->
            val end = if (i + 1 < marks.size) marks[i + 1] else text.length
            assertTrue("第 ${i + 1} 条查询没有 LIMIT", text.substring(start, end).contains("LIMIT"))
        }
    }

    // ── 普查数字不许过期（体检自己也要账实相符）──────────────────────────────

    @Test
    fun `普查表与源码一致`() {
        // 第三百二十六批：这里原来钉着 `size >= 14`。条目数不是判据（加第 15 个部位要能只改表），
        // 只留"表不能空"——空表会让下面这个 forEach 空转成假绿。
        assertTrue("普查表空了？", OrganCensus.HEALTH_PARTS.isNotEmpty())
        OrganCensus.HEALTH_PARTS.forEach { p ->
            if (!p.present) return@forEach
            val actual = countCalls(p.entry, p.declaredIn)
            when {
                p.callSites >= OrganCensus.CALL_SITES_FLOOR_ONLY ->
                    assertTrue("${p.name}（${p.entry}）实际 $actual 处，普查记 ${p.callSites}：接线被删了？", actual >= p.callSites)
                p.callSites == 0 ->
                    assertEquals("${p.name}（${p.entry}）按裁定未接线，不许冒出调用点", 0, actual)
                // 557：小非零只问「接没接」（≥1），不钉恰 N 次——重名/新增合法调用点不该红。
                else ->
                    assertTrue("${p.name}（${p.entry}）普查记已接线（${p.callSites}），实际一处调用都没有：接线被删了？", actual >= 1)
            }
        }
    }

    @Test
    fun `普查覆盖派工单点名的部位`() {
        val names = OrganCensus.HEALTH_PARTS.map { it.name }.toSet()
        listOf(
            "分类器", "勘验", "计簿", "影子", "宰相", "学习器", "反思器", "斥候",
            "起居注", "不良人", "金吾卫", "中书舍人", "调度·夜巡",
        ).forEach { assertTrue("普查缺部位：$it", it in names) }
    }

    /** 与普查同一口径：CodeText 剥注释/字符串后数 `entry` 在 `app/src/main` 里、不在定义文件里的调用。 */
    private fun countCalls(entry: String, declaredIn: String): Int {
        val pat = if (entry.contains('.')) {
            val (base, member) = entry.split('.')
            Regex("""\b${Regex.escape(base)}\s*\.\s*${Regex.escape(member)}\b""")
        } else {
            // 裸名只数调用形态：定义（fun onSettled(）不算接线——否则删光调用点还剩定义，假绿。
            Regex("""(?<!fun )\b${Regex.escape(entry)}\s*\(""")
        }
        val skip = declaredIn.substringAfter("src/main/java/", "")
        // 普查表自己的字符串（entry/证据行）不是调用点：把它排除，否则每加一条证据就自己给自己 +1。
        val census = "com/example/zhengdao/baopu/inspect/HealthSources.kt"
        var total = 0
        File("src/main/java").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.forEach { f ->
            val rel = f.path.replace('\\', '/').substringAfter("src/main/java/", "")
            if (rel == census) return@forEach
            if (skip.isNotEmpty() && rel == skip) return@forEach
            total += pat.findAll(CodeText.codeOnly(f.readText(Charsets.UTF_8))).count()
        }
        return total
    }

    // ── 取数层的纯函数（聚合与百分位）──────────────────────────────────────

    @Test
    fun `轨迹聚合成每个工具一行`() {
        val rows = listOf(
            TraceRaw("read_file", "OK", 100, 10),
            TraceRaw("read_file", "OK", 300, 20),
            TraceRaw("read_file", "REJECTED", 0, 30),
            TraceRaw("read_file", "SKIPPED", 0, 40),
            TraceRaw("write_file", "FAILED", 50, 50),
        )
        val stats = HealthSources.aggregate(rows)
        val read = stats.first { it.tool == "read_file" }
        assertEquals(4, read.calls)
        assertEquals(2, read.ok)
        assertEquals(1, read.rejected)
        assertEquals(1, read.skipped)
        assertEquals(40L, read.lastAtMs)
        assertEquals(300L, read.p90Ms)
    }

    @Test
    fun `百分位空表回零`() {
        assertEquals(0L, HealthSources.percentile(emptyList(), 90))
        assertEquals(1L, HealthSources.percentile(listOf(1L), 90))
        assertEquals(9L, HealthSources.percentile((1L..10L).toList(), 90))
    }

    @Test
    fun `产出数三态_没有是零_读不动是空`() {
        val dir = TempSandboxPool.create("health291")
        assertEquals(0, HealthSources.outputLines(dir, "不存在.jsonl"))
        val f = File(dir, "有.jsonl").apply { writeText("{\"a\":1}\n{\"a\":2}\n") }
        assertEquals(2, HealthSources.outputLines(dir, f.name))
    }

    // ── 首次体检单（可复现：普查表 + 无运行时数据；转写落 build/reports）────────

    @Test
    fun `首次体检单可复现`() {
        val tools = toolCensus()
        assertEquals(
            "工具表条数与派工单对不上（ENTRIES 段真值：614 基线 116；"
                + "654 模型提交口两件 learn_draft_submit／learn_trace_summary ⇒ 118；"
                + "648 准入考试独立入口一件 exam_peer_agent ⇒ 119；988 精确计算 calc ⇒ 120；"
                + "1076 正文写入口 novel_chapter_write ⇒ 121；"
                + "1094 单章补投影 novel_chapter_reproject ⇒ 122；"
                + "1108 claim 残留清理 novel_claim_gc ⇒ 123；"
                + "1109 镜像体检/批量补投影 novel_mirror_audit、novel_mirror_sync ⇒ 125；"
                + "1344 真卡投影入口 projection_open ⇒ 126；"
                + "2026-12-24 S10-B 制卡三工具 card_build／card_inspect／card_export 下线 ⇒ 123）",
            123, tools.size,
        )
        val organs = OrganCensus.HEALTH_PARTS.map { HealthCheck.organ(it) }
        val rows = tools.map { HealthCheck.tool(it) }
        val signals = HealthCheck.signals(
            SignalInput(
                swallowSampled = true,
                swallowNotes = listOf(
                    SwallowNote("MainActivity.kt:381", hasReason = true),
                    SwallowNote("agent/ToolScheduling.kt:264", hasReason = true),
                ),
                toolRows = rows,
                gatesRan = true,
                // 2026-10-30 实测：detektWall 334 条 / 上限 334 ⇒ 绿。
                // 同日上午上限还是 326、这一条是红的（本单三文件 0 条）；同日 `a7856aed`
                // 带理由把上限上调到 334 ⇒ 转绿。体检单是**快照**，不是实时读数：
                // 下一趟重跑要改这里（红了就把那一行填进 redGates）。
                redGates = emptyList(),
            ),
        )
        // 读数层有没有人调是**源码事实**（普查里查得到），所以"账在、没人算"这趟就能判，不必等数据。
        val readerWired = OrganCensus.of("读数层")?.let { it.callSites > 0 }
        // 348：读数那行照实印——这趟一台新机、一条记录都没有 ⇒ 走"现算"那一态，一个 % 都不许有。
        val reading = MetricsWiring.of(
            FIRST_SHEET_AT_MS,
            Metrics.compute(Metrics.Inputs(nowMs = FIRST_SHEET_AT_MS)),
        )
        val sheet = HealthCheck.sheet(
            FIRST_SHEET_AT_MS,
            organs,
            rows,
            signals,
            HealthCheck.blockers(organs, rows, SignalInput(ledgerReaderWired = readerWired)),
            readings = reading.sheetLines,
        )

        // 首次体检（无设备数据）的读数：能静态判的只有 NOT_WIRED，其余一律未取样。
        // 第二百九十六批 §2/§3：影子有了生产调用点 ⇒ 从 NOT_WIRED 挪进"未取样"（6/8，原来是 7/7）。
        // 第三百四十八批：读数层接上了（0 ⇒ 1）⇒ 再挪一个进"未取样"（5/9）。
        // 第四百零九批：金吾卫接上「金吾卫巡检」按钮（0 ⇒ 1）⇒ 再挪一个进"未取样"（4/10）；
        // 抽检读数（上次抽检时间＋假 PASS 数）由编排层附运行记录事实，首次体检没得读 ⇒ 照旧未取样。
        // 第四百三十二批：暗卫自动档接上周位（不良人 gate 与调度·夜巡各 0 ⇒ 1）⇒ 再挪两个
        // 进"未取样"（2/12）——这两个部位档的 sink 都在，只是首次体检没有运行记录可读。
        assertEquals(2, sheet.count(OrganState.NOT_WIRED))
        assertEquals(0, sheet.count(OrganState.ACTIVE))
        assertEquals(12, sheet.unmeasured())
        assertEquals(ScanOutcome.HIT, sheet.outcomeOf(Blocker.WIRING))
        // 348 起"账在、没人算"不再是事实（读数层有生产调用点了）⇒ 账卡退回未取样
        // （这一趟没做账实对拍），不许因此报"未发现信号"。
        assertEquals(ScanOutcome.NO_DATA, sheet.outcomeOf(Blocker.LEDGER))
        assertEquals(ScanOutcome.NO_SIGNAL, sheet.outcomeOf(DefectSignal.TEST_RED))
        assertEquals(ScanOutcome.NO_DATA, sheet.outcomeOf(DefectSignal.CRASH_ANR))
        // 348 负例③：没有样本 ⇒ 单子上是「样本不足」，不是 0%（0% 会被读成"一次都没错"）。
        val readingLine = sheet.lines.firstOrNull { it.contains(MetricsWiring.FOUR_RATE_HEAD) }
        assertNotNull("读数那行没印出来", readingLine)
        assertTrue("空样本要写样本不足：$readingLine", readingLine!!.contains("样本不足"))
        assertFalse("空样本印了百分号：$readingLine", readingLine.contains("%"))

        val out = File("build/reports").apply { mkdirs() }
        File(out, "health291-sheet.md").writeText(sheet.lines.joinToString("\n"), Charsets.UTF_8)
    }

    // ── 542：体检单的「默认可见」口径要认免解锁那条通路 ────────────────────────

    @Test
    fun `体检单默认可见口径_免解锁三件算可见_同组写类不算`() {
        val byName = toolCensus().associateBy { it.name }
        listOf("board_read", "board_write", "governance_state").forEach { name ->
            val probe = byName[name] ?: throw AssertionError("普查里没有 $name（分组表/工具表脱节？）")
            assertTrue(
                "$name 免解锁 ⇒ 体检单必须按「默认可见」计；" +
                    "否则窗内零选择会被写成「默认不可见（要 capabilities 解锁）」，那是假话",
                probe.visibleByDefault,
            )
        }
        // 负例：同一个 FILES 组里没进免解锁名单的工具，组没解锁就仍不是默认可见
        // （否则这条判据退化成「整组可见」，红了也看不出是哪一边）
        val other = byName["delete_path"] ?: throw AssertionError("普查里没有 delete_path")
        assertFalse(
            "delete_path 组未解锁 ⇒ 不许跟着算成默认可见",
            other.visibleByDefault,
        )
    }

    /** 首次体检单的日期（写死：单子要能逐字复现，不许随跑的时间漂）。 */
    private val FIRST_SHEET_AT_MS = 1_793_289_600_000L // 2026-10-30 00:00 +08:00

    /**
     * 从注册表源码里数工具（86 条）＋分组＋默认可见。
     *
     * 「默认可见」的口径有三条来源，少一条体检单就会说假话：
     * 1. 组默认可见（CORE / EDIT，策略表钉着——下面那条断言就是钉它）；
     * 2. 工具级默认可见名单（157：`library_list` / `kb_search`，只读件）；
     * 3. **542：免解锁名单**（`ToolGroup.UNLOCK_FREE_SILENT`：`board_read` / `board_write` /
     *    `governance_state`）——它们组仍锁着却**一直在 tools 数组里**。漏了这一条，体检单会把
     *    「窗内零选择」写成"默认不可见（要 capabilities 解锁）⇒ 不是描述问题"，
     *    而它其实一直可见 ⇒ 那正该按"可改描述"查（`HealthCheck.toolNote` 的两个分支之差）。
     */
    private fun toolCensus(): List<ToolProbe> {
        val registry = File("src/main/java/com/example/zhengdao/baopu/agent/ToolRegistry.kt")
        val text = code(registry)
        assertTrue(
            "默认可见组变了？先改这条断言，再改体检的『默认可见』口径",
            code(File("src/main/java/com/example/zhengdao/baopu/policy/Policy.kt"))
                .contains("defaultVisible = setOf(ToolGroup.CORE, ToolGroup.EDIT, ToolGroup.COMPAT)"),
        )
        val group = Regex(""""([a-z0-9_]+)"\s+to\s+ToolGroup\.([A-Z]+)""")
            .findAll(text.substringAfter("val GROUP_OF"))
            .associate { it.groupValues[1] to it.groupValues[2] }
        val names = Regex("""Entry\(\s*"([a-z0-9_]+)"""")
            .findAll(text.substringAfter("val ENTRIES"))
            .map { it.groupValues[1] }
            .toList()
        val visible = setOf("CORE", "EDIT")
        return names.map { n ->
            val g = group[n] ?: "?"
            ToolProbe(
                name = n,
                group = g,
                // 542：免解锁那三件组仍锁、却一直在 tools 数组里 ⇒ 体检单要按"可见"算
                visibleByDefault = g in visible || n in ToolGroup.UNLOCK_FREE_SILENT,
                calls = null,
            )
        }
    }
}
