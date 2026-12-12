// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1315（2026-12-11 · 真机走查三期①）：治理中心「点了没反应的块」两道门禁。
//
// 判据（走查原文对着写）：
//   R1 每个可点块都"能展开或明确只读"：本屏**要么是 SectionCard 且带右上标**，
//      要么是「待办」「账本」那种自带「展开／收回」的可点头；
//   R2 说清治理中心 vs 决策中心：屏上那行说明里的五个页签名必须与真页签文案逐字一致
//      （页签改名而说明没改 ⇒ 这里红，不靠人记）。
package com.example.zhengdao.ui.baopu

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GovernanceBlockLabelsTest {

    private fun dirOf(candidates: List<String>, what: String): File =
        candidates.map(::File).firstOrNull { it.isDirectory }
            ?: throw AssertionError("找不到 $what（工作目录 ${File(".").absolutePath}）")

    private fun repoFile(rel: String): File =
        listOf(File(rel), File("../app/$rel"), File("app/$rel"))
            .firstOrNull { it.isFile }
            ?: throw AssertionError("找不到 $rel（工作目录 ${File(".").absolutePath}）")

    private fun read(rel: String): String = repoFile(rel).readText(Charsets.UTF_8).replace("\r\n", "\n")

    /** 去注释：注释里写「tag」不算带标。 */
    internal fun codeOnly(src: String): String =
        src.replace("\r\n", "\n")
            .split("\n")
            .joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", setOf(RegexOption.DOT_MATCHES_ALL)), "")

    /**
     * 每个 `SectionCard(` 调用后面 300 字以内必须出现 `tag =`（本屏的标就写在标题下面）。
     * 返回**没带标**的调用片段（空列表＝全带标）。
     */
    internal fun untaggedSectionCards(src: String): List<String> {
        val code = codeOnly(src)
        val out = mutableListOf<String>()
        var from = 0
        while (true) {
            val at = code.indexOf("SectionCard(", from)
            if (at < 0) break
            val window = code.substring(at, minOf(code.length, at + 300))
            if (!window.contains("tag = stringResource(")) out += window.lineSequence().first()
            from = at + 1
        }
        return out
    }

    /** 从 strings*.xml 里取某个 key 的值（只认本仓的两空格缩进 string 行）。 */
    internal fun stringValue(xml: String, key: String): String? {
        val m = Regex("""<string name="$key">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL).find(xml)
        return m?.groupValues?.get(1)?.replace("\\n", "\n")
    }

    private fun allStrings(dirRel: String): String =
        dirOf(listOf(dirRel, "../app/$dirRel", "app/$dirRel"), dirRel)
            .listFiles { f -> f.isFile && f.name.startsWith("strings") && f.name.endsWith(".xml") }
            ?.sortedBy { it.name }
            ?.joinToString("\n") { it.readText(Charsets.UTF_8) }
            ?: throw AssertionError("$dirRel 下没有 strings*.xml")

    // ── 判据 R1：可点块要么能展开，要么明确标只读 ──────────────────────────────

    @Test
    fun `治理中心每个卡片都带右上标_没有一个裸SectionCard`() {
        val files = listOf(
            "src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterScreen.kt",
            "src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterAudit.kt",
            "src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterCalibration.kt",
            "src/main/java/com/example/zhengdao/ui/baopu/LearnBoardSection.kt",
        )
        files.forEach { rel ->
            val src = read(rel)
            if (!src.contains("SectionCard(")) return@forEach
            val untagged = untaggedSectionCards(src)
            assertEquals("$rel 有 ${untagged.size} 个 SectionCard 没带右上标（看着能点、点了没反应）", 0, untagged.size)
        }
    }

    @Test
    fun `负例_裸SectionCard_同一把尺必须判红`() {
        val fake = """
            SectionCard(title = stringResource(R.string.gc_section_executor)) {
                Text("...")
            }
        """.trimIndent()
        assertEquals("负例（不带 tag 的卡）必须被这把尺判红", 1, untaggedSectionCards(fake).size)
    }

    @Test
    fun `待办与账本仍是能展开的两块`() {
        val screen = read("src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterScreen.kt")
        val code = codeOnly(screen)
        // 两块共用一个「展开／收回」文案（gc_todo_expand / gc_todo_collapse），三处头可点（待办、账本、账本分组）。
        val clickableHeads = Regex("""clickable\(onClick = onToggle\)""").findAll(code).count()
        assertTrue("可展开的头必须真挂 clickable（实际 $clickableHeads 处）", clickableHeads >= 2)
        assertTrue("收起态要写着『展开』", code.contains("R.string.gc_todo_expand"))
        assertTrue("展开态要写着『收回』", code.contains("R.string.gc_todo_collapse"))
    }

    // ── 判据 R2：说明里的五个页签名 = 真页签 ──────────────────────────────────

    @Test
    fun `屏上说明的五个页签名与真页签逐字一致_中英各一份`() {
        listOf("values", "values-en").forEach { dirRel ->
            val xml = allStrings("src/main/res/$dirRel")
            val hint = stringValue(xml, "gc_legend_decisions")
                ?: throw AssertionError("$dirRel 缺 gc_legend_decisions")
            val tabs = Regex("""<string name="(decision_tab_[a-z]+)">(.*?)</string>""")
                .findAll(xml)
                .map { it.groupValues[2] }
                .toList()
            assertEquals("$dirRel 里应有五个页签文案（御案/待授权/建议/提案/记录）", 5, tabs.size)
            tabs.forEach { tab ->
                assertTrue("$dirRel：说明里漏了页签「$tab」⇒ 人照着说明找不到那一页", hint.contains(tab))
            }
            assertTrue(
                "$dirRel：说明里必须指出入口是抱朴页顶栏盾牌（走查里没人找得到那五个页签）",
                hint.contains("shield") || hint.contains("盾牌"),
            )
        }
    }

    @Test
    fun `两个标在中英资源里都在`() {
        listOf("values", "values-en").forEach { dirRel ->
            val xml = allStrings("src/main/res/$dirRel")
            assertTrue("$dirRel 缺 gc_tag_readonly", stringValue(xml, "gc_tag_readonly") != null)
            assertTrue("$dirRel 缺 gc_tag_adjustable", stringValue(xml, "gc_tag_adjustable") != null)
            assertTrue("$dirRel 缺 gc_legend_tags", stringValue(xml, "gc_legend_tags") != null)
        }
    }

    @Test
    fun `屏上没有拿『%』自己拼读数_也没有批驳字样`() {
        val screen = read("src/main/java/com/example/zhengdao/ui/baopu/GovernanceCenterScreen.kt")
        val code = codeOnly(screen)
        assertFalse("不许自己拼 %（读数走治理出口）", code.contains("%"))
        listOf("批", "驳", "搁置", "回滚").forEach { w ->
            assertFalse("这一屏不许出现「$w」（那是决策中心的事）", code.contains(w))
        }
    }
}
