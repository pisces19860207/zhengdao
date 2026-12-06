// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十八批 · 内容档文本判定的否定 / 多意图 / 保守回退（R1–R6 + F1–F3）：
// 全用真函数真跑；变异体在 tools/check-content-negation-1188.py 里逐条咬住点名判据。
package com.example.zhengdao.baopu.agent.content

import com.example.zhengdao.baopu.agent.ModeVerdict
import com.example.zhengdao.baopu.agent.WorkMode
import com.example.zhengdao.baopu.agent.WorkModeRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContentNegationRulesTest {

    private val absent = ModeVerdict.Absent("会话级设置与卡片声明都没数")

    private fun text(t: String) = ContentModeResolver.resolve(absent, ContentSignals(text = t))

    // ── R1 否定前缀使词失效 ─────────────────────────────────────────────
    @Test
    fun `R1_五种否定前缀都让关键词不计分`() {
        listOf("不写小说", "别写小说", "不用写小说", "先不写小说", "暂不写小说").forEach { t ->
            assertTrue(
                "「$t」里 写小说 应带 negated 标记",
                ContentModeResolver.textHits(t).any { it.word == "写小说" && it.negated },
            )
            assertNotEquals("「$t」不该判创作档（否定词不计分）", ContentMode.CREATE, text(t).mode)
        }
        // 负例：没有否定前缀时照旧命中，仍判创作档
        assertTrue(
            "「写小说」不该被标 negated",
            ContentModeResolver.textHits("写小说").any { it.word == "写小说" && !it.negated },
        )
        assertEquals(ContentMode.CREATE, text("写小说").mode)
    }

    // ── F1 病根原句：不写小说，先列清单 ────────────────────────────────
    @Test
    fun `F1_不写小说先列清单不再判创作`() {
        val d = text("不写小说，先列清单")
        assertNotEquals("F1 病根：否定前缀没生效，仍判创作档", ContentMode.CREATE, d.mode)
        assertEquals("否定掉创作词后只剩工具词", ContentMode.TOOL, d.mode)
    }

    // ── R2 / F2 多意图 ⇒ 回退 WORK ──────────────────────────────────────
    @Test
    fun `R2_F2_创作与工具同句不猜_回退工作档并点名文本多意图`() {
        listOf("写小说并查表", "帮我续写，再列清单", "角色卡和看表格").forEach { t ->
            val d = text(t)
            assertNotEquals("F2 病根：多意图仍先命中先算判创作档（$t）", ContentMode.CREATE, d.mode)
            assertEquals("「$t」应回退工作档", ContentMode.WORK, d.mode)
            assertEquals("「$t」回执必须点名多意图", ContentSource.TEXT_MIXED, d.source)
            assertEquals("[模式] 工作档（来源：文本多意图）", ModeLine.render(d))
        }
        // 单意图不受影响（不许把正常创作/工具一起打回工作档）
        assertEquals(ContentMode.CREATE, text("写小说").mode)
        assertEquals(ContentMode.TOOL, text("查表").mode)
    }

    // ── R3 / F3 显式信号压倒文本 ────────────────────────────────────────
    @Test
    fun `R3_F3_会话卡片命名空间任一存在都以它们为准`() {
        val session = ContentModeResolver.resolve(
            WorkModeRules.resolve(WorkMode.WORK, null),
            ContentSignals(text = "写小说"),
        )
        assertEquals("F3 会话设 WORK 被文本翻成创作", ContentMode.WORK, session.mode)
        assertEquals(ContentSource.SESSION_SETTING, session.source)

        val card = ContentModeResolver.resolve(
            WorkModeRules.resolve(null, WorkMode.CREATE),
            ContentSignals(text = "查表"),
        )
        assertEquals("卡片声明 CREATE 被工具文本翻走", ContentMode.CREATE, card.mode)
        assertEquals(ContentSource.CARD_DECLARATION, card.source)

        val tool = ContentModeResolver.resolve(
            absent,
            ContentSignals(toolNames = listOf("sheet_read"), text = "写小说并查表"),
        )
        assertEquals("工具命名空间被文本多意图翻走", ContentMode.TOOL, tool.mode)
        assertEquals(ContentSource.TOOL_NAMESPACE, tool.source)
    }

    // ── R4 不改 990 判定函数 ────────────────────────────────────────────
    @Test
    fun `R4_990判定本体逐字未改`() {
        val modes = repoFile("app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentModes.kt").readText()
        assertTrue("990 WORK 映射被改", modes.contains("WorkMode.WORK -> ContentMode.WORK"))
        assertTrue("990 CREATE 映射被改", modes.contains("WorkMode.CREATE -> ContentMode.CREATE"))
        val wm = repoFile("app/src/main/java/com/example/zhengdao/baopu/agent/WorkMode.kt").readText()
        assertTrue(
            "990 会话设置分支被改",
            wm.contains("sessionSetting != null -> ModeVerdict.Present(sessionSetting, ModeSource.SESSION_SETTING)"),
        )
        assertTrue(
            "990 卡片声明分支被改",
            wm.contains("cardDeclaration != null -> ModeVerdict.Present(cardDeclaration, ModeSource.CARD_DECLARATION)"),
        )
        assertTrue("990 缺省 WORK 分支被改", wm.contains("else -> ModeVerdict.Absent("))
    }

    // ── R5 回执写清因为哪个证据 ─────────────────────────────────────────
    @Test
    fun `R5_回执来源逐档可区分`() {
        val cases = listOf(
            text("写小说") to ContentSource.TEXT_FEATURE,
            text("查表") to ContentSource.TEXT_FEATURE,
            text("写小说并查表") to ContentSource.TEXT_MIXED,
            ContentModeResolver.resolve(absent, ContentSignals()) to ContentSource.DEFAULT_WORK,
        )
        cases.forEach { (d, src) ->
            assertEquals(src, d.source)
            assertTrue("来源名不能为空", d.source.cn.isNotBlank())
            assertTrue("回执必须带来源", ModeLine.render(d).contains("来源：${d.source.cn}"))
        }
        assertNotEquals(
            "多意图与普通文本必须一眼分得开",
            ModeLine.render(text("写小说")),
            ModeLine.render(text("写小说并查表")),
        )
    }

    // ── R6 硬规七：顶层声明全 internal ──────────────────────────────────
    @Test
    fun `R6_新增顶层声明全internal`() {
        val src = repoFile("app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentModes.kt").readText()
        val public = src.lines().filter { line ->
            line.isNotBlank() && !line.first().isWhitespace() && !line.startsWith("//") && (
                line.startsWith("class ") || line.startsWith("object ") ||
                    line.startsWith("data class ") || line.startsWith("enum class ") ||
                    line.startsWith("interface ") || line.startsWith("fun ") ||
                    line.startsWith("val ") || line.startsWith("const val ")
                )
        }
        assertTrue("ContentModes.kt 有公开顶层声明（硬规七）：$public", public.isEmpty())
    }

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("..", rel) }
}
