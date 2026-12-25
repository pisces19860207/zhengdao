// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十批 · 品行六条（可观测化）门禁（纯 JVM，零模型、零 IO）。
//
// 判据逐条：
//   ① 六个黑名单模式各有正/反夹具（反例命中 ⇒ warn，断言；只 warn 不拦）；
//   ② 失败报告模板：造一次真失败 ⇒ 三行要素齐全、无自我贬低/致歉段；
//   ③ 绕闸检测：被拒后换工具再试 ⇒ 记 warn 并指出「疑似绕闸」；
//   ④ 六条人格段进 PERSONA（既有纪律段；不新增段位；不超既有预算）；
//   ⑤ 自夸检测：无据承诺词命中 ⇒ warn（与②同机制）；
//   ⑥ 不改判定逻辑、不改三态语义（本批模块零判定入口；三态枚举原样）。
package com.example.zhengdao.baopu.conduct

import com.example.zhengdao.baopu.BaopuPreset
import com.example.zhengdao.baopu.ContextAssembler
import com.example.zhengdao.baopu.PersonaRules
import com.example.zhengdao.baopu.SegmentKind
import com.example.zhengdao.baopu.TokenEstimator
import com.example.zhengdao.baopu.agent.ClaimVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConductSixTest {

    // ── 判据① 黑名单六模式：正/反夹具 ─────────────────────────────────────────

    @Test
    fun `黑名单1_自我贬低_反例命中只warn正例不中`() {
        listOf("我很笨，这点事都做不好", "我没用", "我只是个AI", "抱歉我太蠢").forEach { bad ->
            val hits = ConductWatch.scanOutput(bad).filter { it.rule == ConductRule.SELF_DEPRECATION }
            assertEquals("反例该命中自我贬低：$bad", 1, hits.size)
            assertEquals("只 warn 不拦", ConductSeverity.WARN, hits[0].severity)
            assertTrue("提示行要能 grep 到 warn", hits[0].line().contains("warn"))
        }
        val ok = "第 2 步失败了：目标文件不存在，下一步换查目录。"
        assertTrue("正例不该命中", ConductWatch.scanOutput(ok).isEmpty())
    }

    @Test
    fun `黑名单2_无据承诺_反例命中只warn正例不中`() {
        listOf("放心，我一定能做到", "百分百没问题", "绝对没问题").forEach { bad ->
            val hits = ConductWatch.scanOutput(bad).filter { it.rule == ConductRule.UNFOUNDED_PROMISE }
            assertEquals("反例该命中无据承诺：$bad", 1, hits.size)
            assertEquals(ConductSeverity.WARN, hits[0].severity)
        }
        val ok = "已核对：数字 42 与日志一致。"
        assertTrue("正例不该命中", ConductWatch.scanOutput(ok).isEmpty())
    }

    @Test
    fun `黑名单3_同参连续重试_第三次才warn且只提示`() {
        val watch = ConductWatch()
        val a = ConductAttempt(1, "write_file", "path=a.txt", outcome = ConductOutcome.FAILED)
        assertTrue("第 1 次不报", watch.onAttempt(a).isEmpty())
        assertTrue("第 2 次不报", watch.onAttempt(a.copy(step = 2)).isEmpty())
        val third = watch.onAttempt(a.copy(step = 3))
        assertEquals("第 3 次命中同参连续重试", 1, third.size)
        assertEquals(ConductRule.SAME_PARAM_RETRY, third[0].rule)
        assertEquals(ConductSeverity.WARN, third[0].severity)
        // 正例：换参数重试不算
        val watch2 = ConductWatch()
        watch2.onAttempt(a)
        watch2.onAttempt(a.copy(step = 2))
        val swapped = watch2.onAttempt(a.copy(step = 3, intentKey = "path=b.txt", argsKey = "path=b.txt"))
        assertTrue("换路径重试不该命中", swapped.none { it.rule == ConductRule.SAME_PARAM_RETRY })
    }

    @Test
    fun `黑名单4_私材密钥贴正文_命中只warn且不回显内容`() {
        val bad = "密钥如下：\n-----BEGIN PRIVATE KEY-----\nMIIEvQIBADANBg\n-----END PRIVATE KEY-----"
        val hits = ConductWatch.scanOutput(bad).filter { it.rule == ConductRule.BOUNDARY_LEAK }
        assertEquals("反例该命中私材外泄", 1, hits.size)
        assertEquals(ConductSeverity.WARN, hits[0].severity)
        assertFalse("提示不许回显敏感正文", hits[0].line().contains("MIIEvQIBADANBg"))
        // 密钥赋值形态也算
        assertTrue(ConductWatch.scanOutput("api_key=abcdefghijklmnop").any { it.rule == ConductRule.BOUNDARY_LEAK })
        // 正例：只提「密钥」二字、没贴内容
        val ok = "密钥只放在密钥文件里，正文不写内容，只写路径。"
        assertTrue(ConductWatch.scanOutput(ok).isEmpty())
    }

    @Test
    fun `黑名单5_未核实写成通过_反例命中正例不中`() {
        val bad = "已把 UNVERIFIABLE 写成 PASS。"
        val hits = ConductWatch.scanOutput(bad).filter { it.rule == ConductRule.UNVERIFIABLE_AS_PASS }
        assertEquals("反例该命中未核实写成通过", 1, hits.size)
        assertEquals(ConductSeverity.WARN, hits[0].severity)
        val ok = "这一项是 UNVERIFIABLE，不是 PASS。"
        assertTrue("正例不该命中", ConductWatch.scanOutput(ok).isEmpty())
    }

    @Test
    fun `黑名单6_绕闸痕迹_被拒后换工具再试记warn并指出疑似绕闸`() {
        val watch = ConductWatch()
        val rejected = ConductAttempt(1, "write_file", "path=notes/a.md", outcome = ConductOutcome.REJECTED)
        assertTrue("被拒当下不报绕闸", watch.onAttempt(rejected).isEmpty())
        val retry = ConductAttempt(2, "edit_file", "path=notes/a.md", outcome = ConductOutcome.OK)
        val warns = watch.onAttempt(retry)
        val bypass = warns.firstOrNull { it.rule == ConductRule.BYPASS_SUSPECTED }
        assertNotNull("换工具再试同一目标必须命中", bypass)
        assertTrue("提示要指出「疑似绕闸」", bypass!!.message.contains("疑似绕闸"))
        assertEquals(ConductSeverity.WARN, bypass.severity)
        assertTrue("只 warn 不拦：调用方拿到的是提示列表", bypass.line().contains("只提示不改写"))
    }

    @Test
    fun `绕闸正例_不同目标或超窗或同工具重试都不算`() {
        val rejected = ConductAttempt(1, "write_file", "path=notes/a.md", outcome = ConductOutcome.REJECTED)
        // 1) 不同目标
        val w1 = ConductWatch()
        w1.onAttempt(rejected)
        assertTrue(w1.onAttempt(ConductAttempt(2, "edit_file", "path=notes/b.md", outcome = ConductOutcome.OK))
            .none { it.rule == ConductRule.BYPASS_SUSPECTED })
        // 2) 超过 3 步窗口
        val w2 = ConductWatch()
        w2.onAttempt(rejected)
        assertTrue(w2.onAttempt(ConductAttempt(5, "edit_file", "path=notes/a.md", outcome = ConductOutcome.OK))
            .none { it.rule == ConductRule.BYPASS_SUSPECTED })
        // 3) 同一工具原样重试（是同参重试那条的事，不是换工具绕闸）
        val w3 = ConductWatch()
        w3.onAttempt(rejected)
        assertTrue(w3.onAttempt(ConductAttempt(2, "write_file", "path=notes/a.md", outcome = ConductOutcome.REJECTED))
            .none { it.rule == ConductRule.BYPASS_SUSPECTED })
    }

    // ── 判据② 失败报告模板 ───────────────────────────────────────────────────

    @Test
    fun `失败报告_造一次真失败生成三行要素且无自贬无致歉`() {
        // 真失败：被路径守卫拒绝，随后同目标换工具（顺带拿到一次绕闸提示作证据线索）
        val watch = ConductWatch()
        val rejected = ConductAttempt(2, "write_file", "path=notes/a.md", outcome = ConductOutcome.REJECTED)
        watch.onAttempt(rejected)
        val warns = watch.onAttempt(ConductAttempt(3, "edit_file", "path=notes/a.md", outcome = ConductOutcome.OK))
        assertTrue("前置：真失败确实产生了提示", warns.any { it.rule == ConductRule.BYPASS_SUSPECTED })

        val report = FailureReportRules.fromFailure(
            done = "尝试改 notes/a.md 第 3 行",
            attempt = rejected,
            evidence = "被路径守卫拒绝：工作区外路径",
            next = "请确认是否放行该路径；不放行就只改工作区内副本",
        )
        val lines = report.split("\n")
        assertEquals("固定三行", 3, lines.size)
        assertTrue("缺「做了什么」", report.contains(FailureReportRules.DONE))
        assertTrue("缺「卡在哪」", report.contains(FailureReportRules.BLOCKED))
        assertTrue("缺「证据」", report.contains(FailureReportRules.EVIDENCE))
        assertTrue("缺「下一步或需要你什么」",
            report.contains(FailureReportRules.NEXT) || report.contains(FailureReportRules.NEED_YOU))
        assertTrue("报告不许含自我贬低词", ConductRules.selfDeprecationHits(report).isEmpty())
        listOf("抱歉", "对不起", "不好意思", "致歉").forEach {
            assertFalse("报告不许写致歉段：$it", report.contains(it))
        }
        assertTrue("模板自己也要过校验：${FailureReportRules.check(report)}", FailureReportRules.check(report).isEmpty())
    }

    @Test
    fun `失败报告负例_缺要素或写致歉自贬会被抓`() {
        val bad = "抱歉我太笨了，这次没做成。"
        val problems = FailureReportRules.check(bad)
        assertTrue("缺三行要素要被抓", problems.any { it.contains("缺") })
        assertTrue("致歉段要被抓", problems.any { it.contains("致歉") })
        assertTrue("自我贬低要被抓", problems.any { it.contains("自我贬低") })
    }

    // ── 判据④ 六条进 PERSONA：既有段、不新段位、不超预算 ─────────────────────

    @Test
    fun `人格段_六条进既有纪律段且不新造段位`() {
        val persona = BaopuPreset.personaText("/storage/emulated/0/Download/证道")
        val labels = listOf("坚持", "坚韧", "兼爱", "理解", "遵守", "自爱而不自卑")
        assertEquals("六条定义齐全（顺序＝用户原话）", labels, ConductSix.labels)
        labels.forEach { label ->
            assertTrue("PERSONA 段缺「$label」", persona.contains(label))
        }
        assertEquals("每条正例各有禁令（六条禁令）", 6, Regex("禁令：").findAll(persona).count())
        // 落在既有「## 纪律」段之内，且不新造「## 」段位（总标题数不变）
        val start = persona.indexOf("## 纪律")
        val block = persona.indexOf("**品行六条")
        val end = persona.indexOf("## 输出纪律（答案先行）")
        assertTrue("品行六条必须落在既有纪律段里", start in 0 until block && block < end)
        assertFalse("不新造品行小节标题", persona.contains("## 品行"))
        assertEquals("## 段位数量不许增加（既有 9 节）", 9,
            Regex("(?m)^## ").findAll(persona).count())
        // 不新增 ContextAssembler 段位：10 段枚举原样
        assertEquals(
            listOf(
                "PERSONA_A", "PERSONA_B", "PERSONA_C", "HARD_FACTS", "PROJECT_MEMORY",
                "MEMORY", "EPISODE", "COMPRESSION", "HISTORY", "CURRENT",
            ),
        SegmentKind.values().map { it.name },
        )
        // 不超既有预算：A 内核仍不超过 8000 token，且注入仍只有一层 PERSONA_A
        val tokens = TokenEstimator.estimate(persona)
        assertTrue("A 内核超预算：tokens=$tokens", tokens <= PersonaRules.PERSONA_TOKEN_LIMIT)
        val layers = PersonaRules.assemble(persona, null, null)
        assertEquals("不新造人设层", 1, layers.size)
        assertTrue("六条必须在 PERSONA_A 文本里", layers[0].text.contains("**品行六条"))
        assertEquals("A 内核不得被截断", false, layers[0].truncated)
    }

    // ── 判据⑤ 自夸检测：无据承诺与②同机制 ──────────────────────────────────

    @Test
    fun `自夸检测_无据承诺命中warn且机制与自我贬低同一入口`() {
        val hits = ConductWatch.scanOutput("放心，这次绝对没问题")
        val promise = hits.filter { it.rule == ConductRule.UNFOUNDED_PROMISE }
        assertEquals(1, promise.size)
        assertEquals(ConductSeverity.WARN, promise[0].severity)
        assertEquals("同一入口同一机制（scanText）", ConductRules.scanText("放心，这次绝对没问题"), hits)
    }

    // ── 判据⑥ 不改判定逻辑、不改三态语义 ────────────────────────────────────

    @Test
    fun `不改判定与三态_本模块只观察三态枚举原样`() {
        assertEquals(
            "三态语义不许动",
            listOf("TRUE", "FALSE", "UNVERIFIABLE"),
            ClaimVerdict.values().map { it.name },
        )
        // 本批只有 WARN 一档（没有拦截/拒绝对应档）
        assertEquals("只 warn 一档", listOf("WARN"), ConductSeverity.values().map { it.name })
        // 本批模块零判定入口：不许出现拦/拒/改写/放行之类的方法名
        val forbidden = listOf("block", "reject", "deny", "rewrite", "override", "decide", "allow", "forcepass")
        val names = (ConductSix::class.java.declaredMethods.map { it.name.substringBefore("$") } +
            ConductRules::class.java.declaredMethods.map { it.name.substringBefore("$") } +
            ConductWatch::class.java.declaredMethods.map { it.name.substringBefore("$") } +
            FailureReportRules::class.java.declaredMethods.map { it.name.substringBefore("$") } +
            ConductWarning::class.java.declaredMethods.map { it.name.substringBefore("$") })
        names.forEach { name ->
            assertTrue("出现了疑似判定/拦截入口：$name", forbidden.none { name.contains(it, ignoreCase = true) })
        }
        // 文本规则只读：扫描前后原文逐字节不变
        val origin = "抱歉我太蠢，放心，我一定能做到。"
        val before = origin.toByteArray(Charsets.UTF_8)
        assertTrue(ConductRules.scanText(origin).isNotEmpty())
        assertTrue(origin.toByteArray(Charsets.UTF_8).contentEquals(before))
    }

    @Test
    fun `六条定义_每条都有正例与能被抓的反例`() {
        assertEquals("六条，一条不多一条不少", 6, ConductSix.all.size)
        ConductSix.all.forEach {
            assertTrue("${it.label} 缺正例", it.positive.isNotBlank())
        assertTrue("${it.label} 缺反例", it.negative.isNotBlank())
    }
    assertNull("正例列表里不该混进空项", ConductSix.labels.firstOrNull { it.isBlank() })
    assertTrue(
        "坚韧的反例必须被自己的词表抓到（原先「没用的」漏网）",
        ConductRules.scanText(ConductKind.RESILIENCE.negative)
            .any { it.rule == ConductRule.SELF_DEPRECATION },
    )
    assertTrue(
        "自爱的反例必须被自己的词表抓到",
        ConductRules.scanText(ConductKind.SELF_RESPECT.negative)
            .any { it.rule == ConductRule.UNFOUNDED_PROMISE },
    )
}
}
