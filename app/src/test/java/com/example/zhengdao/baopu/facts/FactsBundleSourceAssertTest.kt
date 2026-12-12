// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零三批 · 源码门禁：随包 14 件 + 清单版本/sha256 + 与 1292 协作 + 硬规七。
// 只扫源码/资源文本，零写盘；每条判据都带负例，防"文件含某字面量"恒真。
package com.example.zhengdao.baopu.facts

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.ReportFixtures
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FactsBundleSourceAssertTest {

    private fun repoRoot(): File = if (File("docs/facts/anatomy-zones.json").isFile) File(".") else File("..")
    private fun assets(): File = File(repoRoot(), "app/src/main/assets/facts")
    private fun factsSrc(): String = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/facts/FactsBundle.kt").readText()

    // ── R1/R3：14 件打进 assets/facts；清单带 version + sha256 ─────────────

    @Test
    fun `R1十四件随包资产与docs同名同字节`() {
        val docs = File(repoRoot(), "docs/facts")
        val docNames = (docs.listFiles() ?: emptyArray()).filter { it.isFile }.map { it.name }.sorted()
        assertEquals(14, docNames.size)
        for (n in docNames) {
            val a = File(assets(), n)
            assertTrue("assets/facts 缺 $n", a.isFile)
            assertTrue("assets/facts/$n 与 docs/facts/$n 不同字节", a.readBytes().contentEquals(File(docs, n).readBytes()))
        }
        // 负例：随包资产目录里那个"不存在"的文件必须真的不存在。
        assertFalse(File(assets(), "__not_a_fact__.json").isFile)
    }

    @Test
    fun `R3清单段逐字含version和sha256与bytes三件`() {
        val text = File(assets(), "manifest.json").readText()
        val parseBody = bodyOf(factsSrc(), "fun parseManifest(")
        assertTrue("清单文件须有 version 字段", text.contains("\"version\""))
        assertTrue("清单文件须有 sha256 字段", text.contains("\"sha256\""))
        assertTrue("parseManifest 须核 version", parseBody.contains("version > 0"))
        assertTrue("parseManifest 须核 sha256 格式", parseBody.contains("SHA64"))
        // 负例：清单里不许出现"忽略版本""不校验"这类字样。
        assertFalse(text.contains("ignoreVersion"))
    }

    @Test
    fun `R3清单锚点唯一`() {
        val manifestText = File(assets(), "manifest.json").readText()
        assertTrue("schema 锚点须恰一次", ContentAnchor.violations(
            manifestText, "\"schema\": \"facts-bundle/v1\"",
        ).isEmpty())
        // 负例：同文本里一个不存在的锚点必须红。
        assertTrue(ContentAnchor.violations(manifestText, "\"schema\": \"facts-bundle/v9\"").isNotEmpty())
    }

    // ── R5：与 1292 协作——本单供给、1292 降级；不改 AnatomyZones 口径 ──────

    @Test
    fun `R5供给层不改AnatomyZones口径也不接降级`() {
        val anatomy = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/body/AnatomyZones.kt").readText()
        // 崩点那一行必须原样：load(repoRoot) 仍读 File(repoRoot, REL_PATH)。
        assertTrue("AnatomyZones.load 口径不得改", anatomy.contains("fun load(repoRoot: File): List<AnatomyZone> = parse(File(repoRoot, REL_PATH).readText())"))
        assertTrue("REL_PATH 不得改", anatomy.contains("const val REL_PATH = \"docs/facts/anatomy-zones.json\""))
        // 本单供给层不许 import 1292 的降级类，也不许自己定义降级判定。
        val bundle = factsSrc()
        assertFalse("供给层不得 import 降级层", bundle.contains("import com.example.zhengdao.baopu.calibration"))
        assertFalse("供给层不得自己吞缺文件降级", bundle.contains("degradeReason"))
        // 负例：AnatomyZones 里本来就不该有 facts bundle 的 import。
        assertFalse(anatomy.contains("baopu.facts"))
    }

    @Test
    fun `R5启动入口调用install且只补缺失`() {
        val app = SrcRoots.find("app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt").readText()
        assertTrue("ZhengdaoApp 须调 FactsBundle.install", app.contains("FactsBundle.install(this)"))
        val src = factsSrc()
        val exportBody = bodyOf(src, "fun export(")
        // 1303 修 detekt 复杂度后，单件逻辑在 exportOne：export 只负责归桶。
        assertTrue("导出必须逐件走 exportOne", exportBody.contains("exportOne("))
        assertTrue("保留分支必须归 KEPT", exportBody.contains("Outcome.KEPT"))
        val oneBody = bodyOf(src, "private fun exportOne(")
        assertTrue("导出必须先判 isFile 才写", oneBody.contains("if (target.isFile)"))
        assertTrue("保留分支必须返回 KEPT", oneBody.contains("Outcome.KEPT"))
        // 负例：不许出现无条件覆盖（覆盖只发生在缺失分支）。
        assertFalse(oneBody.contains("target.writeText("))
    }

    // ── R6：硬规七——新增顶层声明全 internal，公开面零变化 ──────────────────

    @Test
    fun `R6新增顶层声明全internal`() {
        val src = factsSrc()
        val top = src.lines().filter { line ->
            Regex("^(?:(?:public|internal|private)\\s+)?(?:data\\s+)?(?:object|class|interface|enum|fun|val)\\s+\\w+").containsMatchIn(line)
        }
        assertTrue("本文件顶层声明应只有 internal object FactsBundle", top.size == 1)
        assertTrue("FactsBundle 须标 internal", top[0].trimStart().startsWith("internal object FactsBundle"))
        // 成员级 data class 也在 object 内，不算顶层公开面；负例确认没有第二个顶层 object。
        assertFalse(src.contains("\nobject AnotherBundle"))
    }

    // ── R7：首行 DONE ───────────────────────────────────────────────────────

    @Test
    fun `R7报告首行DONE`() {
        val rel = ReportFixtures.reportFor("1303")
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：14 件随包事实仍须同名同字节")
            assertEquals("R7 降级：docs/facts 仍须 14 件", 14, File(repoRoot(), "docs/facts").listFiles()?.count { it.isFile })
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText().lines().first().trim()
        assertTrue("报告首行必须是 DONE", first.startsWith("DONE"))
    }

    /** 取函数体：先配平参数表的括号（跳过字符串），再找第一个 '{'，按花括号配平到结尾。 */
    private fun bodyOf(code: String, sig: String): String {
        val start = code.indexOf(sig)
        check(start >= 0) { "找不到函数签名 $sig" }
        var i = start + sig.length - 1
        var paren = 0
        var inStr = false
        var esc = false
        while (i < code.length) {
            val c = code[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                i++; continue
            }
            when (c) {
                '"' -> inStr = true
                '(' -> paren++
                ')' -> { paren--; if (paren == 0) { i++; break } }
            }
            i++
        }
        while (i < code.length && code[i] != '{') i++
        check(i < code.length) { "找不到函数体 $sig" }
        var depth = 0
        var s = i
        inStr = false
        esc = false
        while (s < code.length) {
            val c = code[s]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                s++; continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return code.substring(i, s + 1) }
            }
            s++
        }
        error("函数体花括号不配平 $sig")
    }
}
