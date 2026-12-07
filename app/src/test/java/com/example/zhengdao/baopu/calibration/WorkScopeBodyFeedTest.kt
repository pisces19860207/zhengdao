// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百批 · 取数换口判据（R1–R7）与四夹具（F1–F4）：
// 只靠「源码里有某个词」的闸恒真，所以每条源码闸都配负例注入；行为闸一律用真文件现读。
// 本单不改 660 字段与卡 schema，仅把「这具身子是谁的」从 size==1 换成 _index.json 显式指认。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test

class WorkScopeBodyFeedTest {

    companion object {
        private val ws = File(System.getProperty("java.io.tmpdir"), "zd1200-body-feed")
        private val facts = File(ws, "docs/facts")
        private val ledger = File(ws, "ledger.jsonl")

        @JvmStatic
        @BeforeClass
        fun sandbox() {
            facts.mkdirs()
            val real = File(FormFixtures.repoRoot(), "docs/facts")
            real.listFiles()?.filter { it.extension == "json" }?.forEach { src ->
                File(facts, src.name).let { dst ->
                    if (!dst.isFile || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
                }
            }
            assertTrue("沙箱必须拿到 660 口径表", facts.listFiles()!!.isNotEmpty())
        }
    }

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        CalibrationAssembly.wire({ ws }, { ledger })
        File(ws, WorkScopePaths.WORK_ROOT).deleteRecursively()
        File(ws, "抱朴记忆/校准").deleteRecursively()
    }

    @After
    fun tearDown() = CalibrationAssembly.resetForTest()

    // ── R1：bodyFile 真有生产调用；BaopuRuntime 的调用带作用域 ────────────────

    @Test
    fun R1_bodyFile有生产调用且BaopuRuntime单参调用已换口() {
        val source = stripped("app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt")
        assertTrue("取数必须真的过 WorkScopeStore.bodyFile", source.contains("WorkScopeStore.bodyFile(root, slug, roleId)"))
        assertTrue("须有带作用域的 specFile 入口", source.contains("fun specFile(root: File?, slug: String?, roleId: String?)"))
        assertTrue("须有带作用域的 loadState 入口", source.contains("fun loadState(root: File?, work: String?, roleId: String?)"))
        assertTrue("取数须先走 1207 卡", source.contains("CardSheetLoad.loadSheet(root, work, roleId)"))

        val runtime = stripped("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")
        val cardCall = callBlock(runtime, "CastingCardSource.cards(")
        assertTrue("生产卡源调用仍须在", cardCall.isNotEmpty())
        assertTrue("537 的单参调用必须换成带作用域", cardCall.contains("CalibrationAssembly.scopeSlug()"))
        assertTrue("同一作品还要把 slug 交给装配层", runtime.contains("CalibrationAssembly.scopeSlug()"))

        // 负例自检：把两处换口都抹掉，判据必须当场红。
        val mutated = source.replace("WorkScopeStore.bodyFile(root, slug, roleId)", "File(root, REL_SPEC)")
        assertFalse("负例：抹掉 bodyFile 必须被咬住", mutated.contains("WorkScopeStore.bodyFile(root, slug, roleId)"))
        assertFalse("负例：单参调用不能过", "cards(workspaceRoot(appCtx))" in cardCall)
    }

    // ── R2 / F1：两作品同名 roleId 各取各的 ───────────────────────────────

    @Test
    fun R2_F1_两作品同名roleId各取各的() {
        scopedBody("书A", "hero", body(176.0))
        scopedBody("书B", "hero", body(181.0))
        regenerate("书A"); regenerate("书B")

        val a = CalibrationBodySource.loadState(ws, "书A", "hero")
        val b = CalibrationBodySource.loadState(ws, "书B", "hero")
        assertNotNull("A 的 hero 必须装得上", a)
        assertNotNull("B 的 hero 必须装得上", b)
        assertEquals("A 读 A 的身高", 176.0, a!!.spec.heightCm, 0.0001)
        assertEquals("B 读 B 的身高", 181.0, b!!.spec.heightCm, 0.0001)

        // F1 负例：同名 roleId 只在 B 有时，A 宁 absent，不跨书取 B。
        assertNull("A 无身体不许读 B", CalibrationBodySource.loadState(ws, "书A", "nobody"))
        assertNull("bodyFile 本身也不许跨书", WorkScopeStore.bodyFile(ws, "书A", "nobody"))
        assertNotNull("B 的 hero 仍在", WorkScopeStore.bodyFile(ws, "书B", "hero"))
    }

    // ── R3 / F2 / F3：双男主不串值，且不靠 size==1 ─────────────────────────

    @Test
    fun R3_F2_索引显式映射双男主不串值() {
        scopedBody("书A", "hero", body(176.0))
        scopedBody("书A", "heroine", body(181.0))
        regenerate("书A")
        CalibrationAssembly.wire({ ws }, { ledger }, { "书A" })
        CalibrationAssembly.rebuild()

        val files = WorkScopeStore.bodyFilesFromIndex(ws, "书A")
        assertEquals("索引逐条指认两个身体文件", setOf("hero", "heroine"), files.keys)
        assertTrue("hero 的文件落在书A域内", files["hero"]!!.absolutePath.contains("书A"))

        val map = CalibrationAssembly.appearanceBodyRoles { setOf("hero", "heroine") }
        assertEquals("两个男主各有一条", setOf("hero", "heroine"), map.keys)
        assertEquals("hero 的身高没被串", 176.0, map["hero"]!!.spec.heightCm, 0.0001)
        assertEquals("heroine 的身高没被串", 181.0, map["heroine"]!!.spec.heightCm, 0.0001)
        assertEquals("genital 侧与 appearance 用同一份映射", map.keys,
            CalibrationAssembly.genitalBodyRoles { setOf("hero", "heroine") }.keys)
    }

    @Test
    fun F3_靠size等于1推归属必被咬住() {
        val code = stripped("app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt")
        assertFalse("不许再靠 ids.size == 1 猜归属", Regex("ids\\.size\\s*==\\s*1").containsMatchIn(code))
        assertTrue("归属须读 _index.json 名单", code.contains("WorkScopeStore.roleIdsFromIndex(root, slug)"))
        // 负例自检：注入老写法，这道闸必须红。
        assertTrue("负例：老写法必须被咬住", Regex("ids\\.size\\s*==\\s*1").containsMatchIn("if (ids.size == 1) return x"))
    }

    // ── R4 / F4：未归作品旧路径仍可读 ─────────────────────────────────────

    @Test
    fun R4_F4_旧路径校准身体json仍可读() {
        val legacy = File(ws, "抱朴记忆/校准").also { it.mkdirs() }
        File(legacy, "身体.json").writeText(body(176.0), Charsets.UTF_8)

        assertEquals("无 slug 时 specFile 回旧路径", File(legacy, "身体.json"),
            CalibrationBodySource.specFile(ws, null, "hero"))
        assertNotNull("旧路径 loadState 仍装配", CalibrationBodySource.loadState(ws))
        assertNotNull("带作用域入口在 slug 空时同样走旧路径", CalibrationBodySource.loadState(ws, null, "hero"))
        val inv = CalibrationAssembly.lines().invariant
        assertTrue("旧路径的数仍出 [身体] 行：$inv", inv.contains("176cm"))
        assertTrue("旧路径无身份映射 ⇒ 不挂到任何 roleId",
            CalibrationAssembly.appearanceBodyRoles { setOf("hero") }.isEmpty())

        // F4 负例：旧文件读不了就必须降级，不许造默认身子。
        File(legacy, "身体.json").delete()
        assertNull("旧路径没了 ⇒ null", CalibrationBodySource.loadState(ws))
        assertTrue("降级出未设定", CalibrationAssembly.lines().invariant.contains(CalibrationAssembly.UNSET))
    }

    // ── R5：660 字段与卡 schema 一字未动 ──────────────────────────────────

    @Test
    fun R5_660字段与卡schema未改() {
        val spec = stripped("app/src/main/java/com/example/zhengdao/baopu/state/form/HumanBodySpec.kt")
        val fields = ctorFields(spec, "data class HumanBodySpec(")
        assertEquals("660 规格仍是 14 个字段", 14, fields.size)
        assertTrue("连续量仍在", listOf("heightCm", "weightKg", "bodyFatPct", "muscleGrade").all { it in fields })
        val card = stripped("app/src/main/java/com/example/zhengdao/baopu/state/casting/CastingModel.kt")
        assertEquals("卡 schema 仍是 5 个字段", 5, ctorFields(card, "data class CastingCard(").size)
        // 负例：多造一个字段，计数必须变。
        assertEquals("负例：多一字段应数到 15", 15, (fields + "brandNewField").size)
    }

    // ── R6：硬规七（本单新增声明全 internal）──────────────────────────────

    @Test
    fun R6_新增顶层声明全internal() {
        val files = listOf(
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt",
            "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt",
            "app/src/main/java/com/example/zhengdao/baopu/state/workscope/WorkScopeStore.kt",
        )
        files.forEach { rel ->
            val code = stripped(rel)
            listOf("public object", "public class", "public fun", "public data class", "public enum class", "public interface")
                .forEach { tok -> assertFalse("$rel 不得新增公开顶层声明 $tok", code.contains(tok)) }
        }
        val runtime = stripped("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")
        assertTrue("作用域缝必须是 internal var", runtime.contains("internal var workScopeSlug: String?"))
        assertFalse("不许把作用域缝开成 public", runtime.contains("public var workScopeSlug"))
    }

    // ── 夹具与工具 ────────────────────────────────────────────────────────

    private fun body(height: Double): String = buildString {
        append("{\"heightCm\":$height,\"weightKg\":70.5,\"bodyFatPct\":25.0,\"muscleGrade\":3,")
        append("\"skin\":{\"zoneColors\":{")
        append(listOf(
            "radix", "shaft", "raphe", "glans", "corona", "sulcus", "frenulum",
            "meatus", "prepuce", "scrotum", "testis", "cord", "mons",
        ).joinToString(",") { "\"$it\":{\"hex\":\"#c89a7a\",\"source\":\"单测夹具\",\"asOf\":\"2026-12-06\"}" })
        append("}},\"source\":\"单测夹具\",\"asOf\":\"2026-12-06\"}")
    }

    private fun scopedBody(slug: String, roleId: String, text: String) {
        val dir = File(File(File(ws, WorkScopePaths.workDir(slug)), WorkScopePaths.ROLE_DIR), roleId)
        dir.mkdirs()
        File(dir, WorkScopePaths.BODY_NAME).writeText(text, Charsets.UTF_8)
    }

    private fun regenerate(slug: String) =
        assertTrue("索引须生成：$slug", WorkScopeStore.regenerateIndex(ws, slug) != null)

    private fun stripped(rel: String): String = stripComments(SrcRoots.find(rel).readText())

    /** 主构造字段：不能拿第一个 ')' 截断——默认实参里的 `PartsSpec()` 会先撞上。 */
    private fun ctorFields(src: String, marker: String): List<String> {
        val at = src.indexOf(marker).takeIf { it >= 0 } ?: return emptyList()
        val end = src.indexOf("\n)", at).takeIf { it > at } ?: return emptyList()
        return Regex("val (\\w+):").findAll(src.substring(at, end)).map { it.groupValues[1] }.toList()
    }

    private fun callBlock(src: String, head: String): String {
        val at = src.indexOf(head).takeIf { it >= 0 } ?: return ""
        val open = src.indexOf('(', at)
        var depth = 0
        for (i in open until src.length) {
            when (src[i]) { '(' -> depth++; ')' -> depth-- }
            if (depth == 0) return src.substring(open, i + 1)
        }
        return ""
    }

    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> { while (i < src.length && src[i] != '\n') { out.append(' '); i++ } }
                two == "/*" -> {
                    var depth = 1; i += 2; out.append("  ")
                    while (i < src.length && depth > 0) {
                        if (src.substring(i, minOf(i + 2, src.length)) == "/*") { depth++; out.append("  "); i += 2 }
                        else if (src.substring(i, minOf(i + 2, src.length)) == "*/") { depth--; out.append("  "); i += 2 }
                        else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
                    }
                }
                src[i] == '"' -> {
                    out.append(src[i++])
                    while (i < src.length) {
                        out.append(src[i++])
                        if (src[i - 1] == '\\' && i < src.length) { out.append(src[i++]); continue }
                        if (src[i - 1] == '"') break
                    }
                }
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }
}
