// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十四批 · 模式分档到内容侧的判据测试（R1–R8 + F1–F6）：
// 全用真函数真跑；变异体在 tools/check-mode-content-1164.py 里逐条咬住点名判据。
package com.example.zhengdao.baopu.agent.content

import com.example.zhengdao.baopu.agent.CardModeRules
import com.example.zhengdao.baopu.agent.ModeSource
import com.example.zhengdao.baopu.agent.ModeVerdict
import com.example.zhengdao.baopu.agent.WorkMode
import com.example.zhengdao.baopu.agent.WorkModeRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContentModeRulesTest {

    private val absent = ModeVerdict.Absent("会话级设置与卡片声明都没数")
    private val rawTail = "\n\n## 规矩与坑账（运行时包 v1）\n1. 硬判据一\n2. 硬判据二\n"

    // ── R1 三档齐 ───────────────────────────────────────────────────────
    @Test
    fun `R1_三档齐且档名固定`() {
        assertEquals(3, ContentMode.entries.size)
        assertEquals(listOf("create", "work", "tool"), ContentMode.entries.map { it.wire })
        assertEquals(listOf("创作档", "工作档", "工具档"), ContentMode.entries.map { it.cn })
        assertEquals(ContentMode.TOOL, ContentMode.ofWire("tool"))
        assertEquals(null, ContentMode.ofWire("writing"))
    }

    // ── R2 每档三样映射表 ───────────────────────────────────────────────
    @Test
    fun `R2_三行表每行注入判据示范三样齐`() {
        assertEquals(3, ContentProfileTable.ALL.size)
        assertEquals(ContentMode.entries, ContentProfileTable.ALL.map { it.mode })
        val policies = ContentProfileTable.ALL.map { "${it.injection}/${it.criteria}" }
        assertEquals(3, policies.toSet().size)
        ContentProfileTable.ALL.forEach {
            assertTrue("${it.mode} 缺示范", it.example.startsWith("【"))
            assertTrue("${it.mode} 示范不是空话", it.example.length > 10)
        }
        assertEquals(InjectionPolicy.ON_DEMAND, ContentProfileTable.of(ContentMode.CREATE).injection)
        assertEquals(InjectionPolicy.FULL, ContentProfileTable.of(ContentMode.WORK).injection)
        assertEquals(InjectionPolicy.SCHEMA_ONLY, ContentProfileTable.of(ContentMode.TOOL).injection)
    }

    // ── R3 / F1 创作档按需注入 ──────────────────────────────────────────
    @Test
    fun `R3_F1_创作档没明说就不注入_明说才给`() {
        val notes = listOf("[校准] 身体三行", "[事实] 命中片段")
        assertFalse(ContentModeResolver.wantsInjection("帮我写一段小说开头"))
        assertTrue(ContentModeResolver.wantsInjection("按设定写这一段"))
        assertEquals(
            "创作档默认注入全量就是病根（F1）",
            emptyList<String>(),
            ContentPresentation.injection(ContentMode.CREATE, notes, onDemand = false),
        )
        assertEquals(notes, ContentPresentation.injection(ContentMode.CREATE, notes, onDemand = true))
        assertEquals(notes, ContentPresentation.injection(ContentMode.WORK, notes, onDemand = false))
        assertEquals(emptyList<String>(), ContentPresentation.injection(ContentMode.TOOL, notes, onDemand = true))
    }

    // ── R4 / F2 创作档红线 3–5 条 ───────────────────────────────────────
    @Test
    fun `R4_F2_创作档只留三到五条硬红线_坑账判据整包不进`() {
        val profile = ContentProfileTable.of(ContentMode.CREATE)
        assertTrue("红线减到 0 就是撤掉硬约束（F2）", profile.criteriaLines.size in 3..5)
        val tail = ContentPresentation.systemTail(
            ContentDecision(ContentMode.CREATE, ContentSource.CARD_DECLARATION),
            rawTail,
        )
        assertTrue("创作档不许再吃整包判据语言", !tail.contains("规矩与坑账"))
        assertTrue("创作档要给正例片段", tail.contains("【正例】"))
        profile.criteriaLines.forEach { assertTrue(tail.contains(it)) }
    }

    // ── R5 / F3 工具档只读优先 ──────────────────────────────────────────
    @Test
    fun `R5_F3_工具档只读优先且只判格式与引用`() {
        val profile = ContentProfileTable.of(ContentMode.TOOL)
        assertTrue("工具档默认可写就是 F3", profile.readOnlyFirst)
        assertEquals(CriteriaPolicy.FORMAT_AND_CITATION, profile.criteria)
        val tail = ContentPresentation.systemTail(
            ContentDecision(ContentMode.TOOL, ContentSource.TOOL_NAMESPACE),
            rawTail,
        )
        assertTrue(tail.contains("只读优先"))
        assertTrue(tail.contains("来源"))
        assertTrue(tail.contains("【格式样例】"))
        assertTrue(!tail.contains("规矩与坑账"))
    }

    // ── R6 / F4 每轮 [模式] 行 ──────────────────────────────────────────
    @Test
    fun `R6_F4_三档都有模式行且来源逐字对`() {
        val decisions = listOf(
            ContentDecision(ContentMode.CREATE, ContentSource.CARD_DECLARATION),
            ContentDecision(ContentMode.WORK, ContentSource.SESSION_SETTING),
            ContentDecision(ContentMode.TOOL, ContentSource.TOOL_NAMESPACE),
        )
        decisions.forEach { d ->
            val line = ModeLine.render(d)
            assertEquals("[模式] ${d.mode.cn}（来源：${d.source.cn}）", line)
            assertTrue(
                "system 尾段首行必须有 [模式]，没有＝没判（F4）",
                ContentPresentation.systemTail(d, rawTail).startsWith(line),
            )
        }
        assertEquals("[模式] 创作档（来源：卡片声明）", ModeLine.render(decisions[0]))
    }

    // ── R7 / F5 不改 990 判定 ───────────────────────────────────────────
    @Test
    fun `R7_F5_会话设置WORK压过创作信号_990判定本体照旧`() {
        val settingWork = WorkModeRules.resolve(WorkMode.WORK, WorkMode.CREATE)
        val d = ContentModeResolver.resolve(
            settingWork,
            ContentSignals(
                toolNames = listOf("novel_create", "novel_continue"),
                text = "写小说，帮我续写",
                workspacePath = "C:/novel/稿子",
            ),
        )
        assertEquals(ContentMode.WORK, d.mode)
        assertEquals(ContentSource.SESSION_SETTING, d.source)

        // 990 本体的两条老判据逐字照旧（本单只喂输入，不换判据）
        assertEquals(WorkMode.WORK, (settingWork as ModeVerdict.Present).mode)
        assertEquals(ModeSource.SESSION_SETTING, settingWork.source)
        val cardOnly = WorkModeRules.resolve(null, WorkMode.CREATE) as ModeVerdict.Present
        assertEquals(WorkMode.CREATE, cardOnly.mode)
        assertEquals(ModeSource.CARD_DECLARATION, cardOnly.source)
        assertEquals(WorkMode.CREATE, CardModeRules.declared("小说"))
        assertEquals(null, CardModeRules.declared("写代码"))
    }

    // ── F6 判不出不许给 CREATE ──────────────────────────────────────────
    @Test
    fun `F6_判不出给WORK`() {
        val d = ContentModeResolver.resolve(absent, ContentSignals())
        assertEquals(ContentMode.WORK, d.mode)
        assertEquals(ContentSource.DEFAULT_WORK, d.source)
        assertEquals("[模式] 工作档（来源：默认 WORK）", ModeLine.render(d))
    }

    // ── 补充信号优先级（工具命名空间 > 文本 > 工作区路径）──────────────
    @Test
    fun `补充信号_只读命名空间压过创作文本_文本压过路径`() {
        val tool = ContentModeResolver.resolve(
            absent,
            ContentSignals(listOf("sheet_read", "novel_create"), "写小说", "C:/novel"),
        )
        assertEquals(ContentMode.TOOL, tool.mode)
        assertEquals(ContentSource.TOOL_NAMESPACE, tool.source)

        val text = ContentModeResolver.resolve(absent, ContentSignals(emptyList(), "写小说", "C:/sheet"))
        assertEquals(ContentMode.CREATE, text.mode)
        assertEquals(ContentSource.TEXT_FEATURE, text.source)

        val path = ContentModeResolver.resolve(absent, ContentSignals(emptyList(), null, "C:/表格/账"))
        assertEquals(ContentMode.TOOL, path.mode)
        assertEquals(ContentSource.WORKSPACE_PATH, path.source)
    }

    // ── R8 硬规七 + 生产接线 ────────────────────────────────────────────
    @Test
    fun `R8_新增顶层声明全internal且生产两处已接线`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentModes.kt",
            "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentProfiles.kt",
        ).forEach { rel ->
            val src = repoFile(rel).readText()
            val public = src.lines().filter {
                it.isNotBlank() && !it.first().isWhitespace() && (
                    it.startsWith("class ") || it.startsWith("object ") ||
                        it.startsWith("data class ") || it.startsWith("enum class ") ||
                        it.startsWith("interface ") || it.startsWith("fun ")
                    )
            }
            assertTrue("$rel 有公开顶层声明（硬规七）", public.isEmpty())
        }
        val engine = repoFile("app/src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt").readText()
        assertTrue("system 尾段没接内容档", engine.contains("ContentPresentation.systemTail("))
        assertTrue("注入没接内容档", engine.contains("ContentPresentation.injection("))
        assertTrue("内容档没读 990 判定", engine.contains("verdict = RoundWorkMode.get()"))
    }

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("..", rel) }
}
