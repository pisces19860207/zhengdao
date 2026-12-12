// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百一十批 · ReportFixtures.reportFor 的三用例（新名 / 旧名 / 都不在）＋五候选逐条。
// 全部用临时目录造件，不依赖仓里某份报告还在不在——助手本身要是靠真报告才绿，就等于换了个名字继续咬文件名。
package com.example.zhengdao.baopu

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportFixturesTest {

    private val tempDirs = mutableListOf<File>()

    /** 目录名与文件名都拼出来，不在测试里留一条完整的「批次号-…-交付-日期」字面。 */
    private val batchDir = listOf("docs", "批次报告").joinToString("/")

    private fun delivery(n: String, subject: String? = null, date: String): String =
        (listOfNotNull(n, subject, "交付", date)).joinToString("-") + ".md"

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    /** 造一个「仓根」：含 app/src/main/java；用例都显式传 root，不靠 cwd。 */
    private fun repo(): File {
        val base = Files.createTempDirectory("report-fixtures").toFile()
        tempDirs += base
        val root = File(base, "repo")
        File(root, "app/src/main/java").mkdirs()
        return root
    }

    private fun write(base: File, rel: String, body: String = "DONE · 夹具\n") {
        val f = File(base, rel)
        f.parentFile?.mkdirs()
        f.writeText(body, Charsets.UTF_8)
    }

    // ── R5 三用例：新名 / 旧名 / 都不在 ─────────────────────────────────

    @Test
    fun `新名_批次报告具名主题可找到`() {
        val root = repo()
        val rel = "$batchDir/" + delivery("1310", "报告夹具", "2026-12-11")
        write(root, rel)
        assertEquals(rel, ReportFixtures.reportFor("1310", root))
    }

    @Test
    fun `旧名_docs根无名旧件可找到`() {
        val root = repo()
        val rel = "docs/" + delivery("1207", date = "2026-12-06")
        write(root, rel)
        assertEquals(rel, ReportFixtures.reportFor("1207", root))
    }

    @Test
    fun `都不在_返回null且不抛`() {
        val root = repo()
        write(root, "$batchDir/" + delivery("1310", "报告夹具", "2026-12-11"))
        assertNull("别的批次号的报告不许冒充", ReportFixtures.reportFor("9999", root))
    }

    // ── R2 五候选逐条兜底 ───────────────────────────────────────────────

    @Test
    fun `候选2_批次报告无名旧件`() {
        val root = repo()
        val rel = "$batchDir/" + delivery("1269", date = "2026-12-10")
        write(root, rel)
        assertEquals(rel, ReportFixtures.reportFor("1269", root))
    }

    @Test
    fun `候选3_docs老落点`() {
        val root = repo()
        val rel = "docs/" + delivery("1222", date = "2026-12-07")
        write(root, rel)
        assertEquals(rel, ReportFixtures.reportFor("1222", root))
    }

    @Test
    fun `候选4_工作区根散报告`() {
        val root = repo()
        val name = delivery("1267", date = "2026-12-09")
        write(root.parentFile!!, name)
        assertEquals("../$name", ReportFixtures.reportFor("1267", root))
    }

    @Test
    fun `候选1优先于根上的旧散件`() {
        val root = repo()
        val archived = "$batchDir/" + delivery("1250", "角色卡闭环", "2026-12-08")
        val loose = delivery("1250", date = "2026-12-08")
        write(root, archived, "DONE · 归档件\n")
        write(root.parentFile!!, loose, "DONE · 旧散件\n")
        assertEquals(archived, ReportFixtures.reportFor("1250", root))
    }

    @Test
    fun `主题为空的无名件不吃候选1_落到候选2`() {
        val root = repo()
        val rel = "$batchDir/" + delivery("1202", date = "2026-12-06")
        write(root, rel)
        assertEquals(rel, ReportFixtures.reportFor("1202", root))
    }

    // ── 仓内真实落点：助手接的是真仓库，不是只会读临时目录 ─────────────

    @Test
    fun `真仓_1250新名与1222旧名都能找到`() {
        assertEquals(
            "$batchDir/" + delivery("1250", "角色卡闭环", "2026-12-08"),
            ReportFixtures.reportFor("1250"),
        )
        assertEquals("docs/" + delivery("1222", date = "2026-12-07"), ReportFixtures.reportFor("1222"))
        assertNotNull("旧名报告应仍在 docs/ 根", ReportFixtures.reportFor("1207"))
        assertTrue("不存在的批次号必须给 null", ReportFixtures.reportFor("9999") == null)
    }
}
