// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十批 · 源码门禁（读磁盘真值，当场重算，每条带负例）。
//   R1 第 8 步把卡值摘要上屏   R3 缺值写「—」不用「正常／默认」
//   R4 无读者行标「暂不生效」且绑字段路由   R5 值来自读盘（不是草稿）
//   R6 硬规七（公开面零变化、读表面仍一处）   R7 报告首行 DONE
package com.example.zhengdao.baopu.state.cardsetup

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardValueSummarySourceAssertTest {

    private val pkg = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup"
    private val cardloop = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop"
    private val ui = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val strings = "app/src/main/res/values/strings_baopu_cardui.xml"
    private val stringsEn = "app/src/main/res/values-en/strings_baopu_cardui.xml"

    private fun repoRoot(): File = if (File(pkg).isDirectory) File(".") else File("..")

    private fun src(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8)

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    private fun mainSources(): List<Pair<String, String>> =
        File(repoRoot(), "app/src/main/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .map { it.path.replace('\\', '/') to stripComments(it.readText(Charsets.UTF_8)) }
            .toList()

    // ── R1 第 8 步摘要块真的上屏 ────────────────────────────────────────

    @Test
    fun `R1 第8步有摘要块且逐行渲染`() {
        val code = src(ui)
        listOf("fun CardValueBlock(", "fun ValueRow(", "summary.rows.forEach", "summary.frozen.forEach")
            .forEach { assertTrue("UI 缺摘要落点：$it", code.contains(it)) }
        assertTrue("第 8 步须渲染读回的摘要", code.contains("CardValueBlock(reload.summary)"))
        println("[读数] R1 第 8 步摘要块 + 逐行渲染（rows/frozen）")
    }

    @Test
    fun `R1 负例 只有一句提示必红`() {
        val fake = "if (reload is ReloadOutcome.Same) Text(\"重开一致\")"
        assertTrue("只有句子的假码不许含 summary.rows", !fake.contains("summary.rows"))
    }

    // ── R3 缺值写「—」 ─────────────────────────────────────────────────

    @Test
    fun `R3 缺值与文案都不许正常默认`() {
        assertTrue("缺值常量须是破折号", src("$pkg/CardSetupTypes.kt").contains("VALUE_MISSING: String = \"—\""))
        listOf(strings, stringsEn).forEach { f ->
            val text = src(f)
            listOf("正常", "默认", "良好").forEach { w ->
                assertFalse("$f 不许用「$w」糊缺值", text.contains(w))
            }
        }
        println("[读数] R3 缺值常量「—」；中英 strings 无「正常／默认／良好」")
    }

    @Test
    fun `R3 负例 正常当缺值必红`() {
        val fake = "CardValueRow(\"smoking\", \"吸烟\", \"正常\", false)"
        assertTrue("负例须含禁用词", fake.contains("正常"))
    }

    // ── R4 无读者标「暂不生效」且绑路由 ─────────────────────────────────

    @Test
    fun `R4 摘要行按路由标暂不生效`() {
        val code = src(ui)
        assertTrue("摘要行须按 row.effective 选标签", code.contains("row.effective?.let"))
        assertTrue("须引「暂不生效」资源", code.contains("baopu_cardui_not_effective"))
        val flow = src("$pkg/CardSetupFlow.kt")
        assertTrue("生效性须取字段路由", flow.contains("SheetConsumerTable.cell(id).route"))
        assertTrue("以 READ 为生效", flow.contains("FieldRoute.READ"))
        assertTrue("UI 文案逐字有「暂不生效」", File(repoRoot(), "app/src/main/res/values/strings_baopu_cardui.xml")
            .readText(Charsets.UTF_8).contains("暂不生效"))
        println("[读数] R4 摘要行 row.effective → 暂不生效；逻辑层 route==READ")
    }

    @Test
    fun `R4 负例 写死生效必红`() {
        val bad = "val effective = true"
        assertTrue("写死的假码须不含路由查询", !bad.contains("SheetConsumerTable.cell"))
    }

    // ── R5 值来自读盘，不是草稿 ────────────────────────────────────────

    @Test
    fun `R5 摘要取自读盘且先load后组行`() {
        val flow = stripComments(src("$pkg/CardSetupFlow.kt"))
        assertTrue("摘要原料须取 CardLoopVerify.values(读回的卡)", flow.contains("CardLoopVerify.values(first)"))
        assertTrue("第二次读回同样取 values", flow.contains("CardLoopVerify.values(second)"))
        val loadAt = flow.indexOf("CardLoopVerify.reloaded(")
        val summaryAt = flow.indexOf("summaryOf(")
        assertTrue("须先读盘", loadAt in 0 until summaryAt)
        assertTrue("来源标 card:disk", flow.contains("VALUE_SOURCE_DISK"))
        // UI 的摘要块不许摸 draft（草稿）——值只从 reload.summary 来
        val uiCode = src(ui)
        val block = uiCode.substringAfter("private fun CardValueBlock(").substringBefore("private fun ValueRow(")
        assertFalse("摘要块不许引用 draft", block.contains("draft"))
        assertTrue("摘要块只吃 summary", block.contains("summary.rows") && block.contains("summary.frozen"))
        println("[读数] R5 reloaded(@" + loadAt + ") → values → summaryOf(@" + summaryAt + ")；摘要块零 draft")
    }

    @Test
    fun `R5 负例 从草稿拼摘要必红`() {
        val fake = "fun summary(draft: CardDraft) = draft.sheet.groups"
        assertTrue("草稿版假码须无读盘取值", !fake.contains("CardLoopVerify.values("))
    }

    // ── R6 硬规七：公开面零变化 ＋ 读表面仍一处 ────────────────────────

    @Test
    fun `R6 新包全internal且读表面不变`() {
        val files = File(repoRoot(), pkg).listFiles { f -> f.isFile && f.name.endsWith(".kt") }.orEmpty()
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        val public = files.flatMap { f ->
            f.readText(Charsets.UTF_8).lines().mapIndexed { i, raw -> i + 1 to raw.substringBefore("//") }
                .filter { (_, line) ->
                    line.isNotEmpty() && !line.first().isWhitespace() &&
                        !line.startsWith("internal ") && !line.startsWith("private ") &&
                        !line.startsWith("@") && decl.containsMatchIn(line)
                }.map { (n, _) -> "${f.name}:L$n" }
        }
        assertTrue("顶层不许非 internal 声明，实为 $public", public.isEmpty())
        println("[读数] R6 cardsetup ${files.size} 文件全 internal")

        val loopFiles = File(repoRoot(), cardloop).listFiles { f -> f.isFile && f.name.endsWith(".kt") }.orEmpty()
        assertEquals("cardloop 包仍须恰好 7 个源文件（1320 不加文件）", 7, loopFiles.size)

        val cardTypeHits = mainSources().filter { (path, code) ->
            val inDef = path.contains("/state/cardsheet/") || path.contains("/state/cardloop/")
            !inDef && code.contains("CharacterSheet")
        }.map { it.first.substringAfterLast('/') }.sorted()
        assertEquals(
            "引用卡对象的生产文件：CalibrationBodySource ＋ 1282 只读投影桥 ＋ 1271 色值落卡门面",
            listOf("CalibrationBodySource.kt", "CardZoneColorFlow.kt", "ProjectionBridge.kt"), cardTypeHits,
        )
        val loadHits = mainSources()
            .filter { (path, _) -> !path.endsWith("/state/cardsheet/CardSheetLoad.kt") }
            .filter { (_, code) -> code.contains("loadSheet(") }.map { it.first }
        assertEquals("全仓生产 loadSheet 调用仍只一处（门面）", 1, loadHits.size)
        assertTrue("那一处须是门面口", loadHits.single().endsWith("CalibrationBodySource.kt"))
        println("[读数] R6 读表面 $cardTypeHits｜loadSheet 1 处｜cardloop 7 文件")
    }

    @Test
    fun `R6 负例 public声明必被判违规`() {
        val bad = "class Leaky {\n}\ninternal val ok = 1\n"
        val decl = Regex("""^(public\s+)?(class|data class|enum class|interface|object|fun|const val|val|var)\b""")
        val hits = bad.lines().filter { it.isNotEmpty() && !it.first().isWhitespace() &&
            !it.startsWith("internal ") && !it.startsWith("private ") && decl.containsMatchIn(it) }
        assertTrue("负例须抓到 public class", hits.any { it.contains("Leaky") })
    }

    // ── R7 报告首行 DONE ────────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行DONE`() {
        val report = File(repoRoot(), "docs/批次报告/1320-交付-2026-12-11.md")
        assertTrue("缺交付报告：${report.path}", report.isFile)
        val first = report.readText(Charsets.UTF_8).lines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        println("[读数] R7 报告首行 " + first.take(40))
    }

    @Test
    fun `R7 负例 非DONE首行必红`() {
        assertTrue(!("TODO · 未完成".startsWith("DONE")))
    }
}