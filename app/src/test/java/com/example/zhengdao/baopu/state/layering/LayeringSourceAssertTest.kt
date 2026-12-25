// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 源码门禁：分层单向（禁反推）· 零求解器 import · 无渲染 · 提供方白名单 ·
// 硬规七全 internal · 未交付不假称接线 · 报告首行 DONE。
//
// 每道闸都带负例注入自检：不是「文件里含某个词就过」，注入的坏样本必须被咬住。
package com.example.zhengdao.baopu.state.layering

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.ReportFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LayeringSourceAssertTest {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/layering/"
    private val files = listOf(
        "LayerTypes.kt",
        "LayerContract.kt",
        "ProjectionLayer.kt",
        "TextLayer.kt",
        "ProviderBridge.kt",
    ).map { pkgDir + it }
    private val reportRel = "docs/批次报告/859-3D真值-2D呈现分层-交付-2026-12-25.md"

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(rel: String): String = stripComments(source(rel))

    private fun allCode(): String = files.joinToString("\n") { code(it) }

    // ── R1 硬规七：顶层声明全 internal（公开面零变化）──────────────────

    @Test
    fun `R1_五文件顶层声明全internal`() {
        files.forEach { rel ->
            val violations = publicTopLevelDecls(source(rel))
            assertTrue("$rel 有非 internal 顶层声明：$violations", violations.isEmpty())
        }
    }

    @Test
    fun `R1_负例_public声明必被判违规`() {
        val bad = "class Leaky {\n}\npublic val x = 1\ninternal val ok = 2\n"
        val hits = publicTopLevelDecls(bad)
        assertEquals("负例须抓到 2 条 public 顶层声明", 2, hits.size)
        assertTrue(hits.any { it.contains("Leaky") })
        assertTrue(hits.none { it.contains("ok") })
    }

    // ── R2 反推闸：整包零求解器 import、无 2D/文本→3D 签名 ────────────

    private val solverImportTokens = listOf(
        "baopu.state.geometry",
        "baopu.state.cavity",
        "baopu.state.containment",
        "baopu.state.bearing",
        "baopu.state.capacity",
        "baopu.state.occlusion",
    )

    private val solverTokens = listOf(
        "Gjk", "Epa", "Vec3", "ConvexShape", "Capsule", "Transform3", "Pose3",
        "DistanceQuery", "OverlapQuery", "ContainmentQuery", "SpatialQuery", "Reachability",
    )

    private fun solverHits(text: String): List<String> =
        solverImportTokens.filter { text.contains(it) } + solverTokens.filter { text.contains(it) }

    /** 2D/文本读数当输入、3D 真值当返回 ⇒ 反推签名（正向是 Truth 进、Projection 出）。 */
    private fun backInferHits(text: String): List<String> {
        val twoDInputs = listOf("ProjectionReading", "TextReading", "TracePair", "ProjectionKind", "TextKind")
        val truthOutputs = listOf("TruthReading", "TruthBundle", "TruthRef", "TruthEntry", "TruthQuantity", "TruthProvider")
        val fn = Regex("""fun\s+\w+\s*\(([^)]*)\)\s*:\s*([\w.<>?]+)""")
        return fn.findAll(text).mapNotNull { m ->
            val params = m.groupValues[1]
            val ret = m.groupValues[2]
            val takes2d = twoDInputs.any { params.contains(it) }
            val returnsTruth = truthOutputs.any { ret.startsWith(it) }
            if (takes2d && returnsTruth) m.value else null
        }.toList()
    }

    @Test
    fun `R2_整包零求解器import与求解器token`() {
        val hits = solverHits(allCode())
        assertTrue("2D/文本/桥任何一层都不许 import 求解器或出现求解器符号：$hits", hits.isEmpty())
        assertTrue("不得出现反推签名（2D/文本 → 3D）", backInferHits(allCode()).isEmpty())
    }

    @Test
    fun `R2_负例_注入求解器import或反推函数必被咬`() {
        val importPoison = "import com.example.zhengdao.baopu.state.geometry.Gjk\n"
        assertTrue("注入几何 import 必须被咬", solverHits(importPoison).isNotEmpty())
        val backPoison = "private fun backInfer(r: ProjectionReading): TruthReading = TruthReading.Absent(\"编\")\n"
        assertTrue("2D 读数反推 3D 真值的签名必须被咬", backInferHits(backPoison).isNotEmpty())
        val textBackPoison = "private fun textToTruth(t: TextReading): TruthBundle = TruthBundle.EMPTY\n"
        assertTrue("文本读数反推 3D 真值也必须被咬", backInferHits(textBackPoison).isNotEmpty())
        // 正向不算反推：Truth 进、Projection 出
        val forward = "internal fun f(truth: TruthBundle): ProjectionReading = ProjectionReading.NotReady(SIGHT_DIRECTION, \"x\")\n"
        assertTrue("正向签名不许误伤", backInferHits(forward).isEmpty())
    }

    // ── R3 无渲染断言：不建 mesh / 材质 / 光照 / 像素 ─────────────────

    private val renderWordRegex = Regex(
        """(?i)(mesh|material|lighting|shader|bitmap|canvas|render|draw|pixel|opengl|glsurfaceview|rgb)"""
    )
    private val renderZh = listOf("材质", "光照", "像素", "渲染")

    private fun renderHits(text: String): List<String> {
        val words = renderWordRegex.findAll(text).map { it.value }.toList()
        val zh = renderZh.filter { text.contains(it) }
        return words + zh
    }

    @Test
    fun `R3_无渲染词与无图形API`() {
        val hits = renderHits(allCode())
        assertTrue("2D/文本层不许出现渲染/材质/光照/图形 token：$hits", hits.isEmpty())
        files.forEach { rel ->
            assertFalse("$rel 不许 import android.graphics", source(rel).contains("android.graphics"))
        }
    }

    @Test
    fun `R3_负例_注入渲染函数或Bitmap必被咬`() {
        assertTrue("renderMesh 必须被咬", renderHits("private fun renderMesh() {}").isNotEmpty())
        assertTrue("材质 必须被咬", renderHits("val x = \"材质\"\n").isNotEmpty())
        assertTrue("Bitmap import 必须被咬", renderHits("import android.graphics.Bitmap\n").isNotEmpty())
    }

    // ── R4 3D 提供方白名单：只认已交付票号 ───────────────────────────

    private fun providerTicketsInSource(text: String): List<String> =
        Regex("""\w+\("(\d{3})",\s*"""").findAll(text).map { it.groupValues[1] }.toList()

    @Test
    fun `R4_3D提供方票号全在白名单内`() {
        val tickets = providerTicketsInSource(code(files[0]))
        assertTrue("至少要列出 859 点名的六家 ＋ 已交付 660/860/861：$tickets", tickets.size >= 8)
        val illegal = tickets.filter { !LayerContract.providerTicketAllowed(it) }
        assertTrue("白名单外票号：$illegal", illegal.isEmpty())
        val missing = setOf("655", "686", "741", "742", "790", "795", "860", "861").filter { it !in tickets }
        assertTrue("缺已交付提供方票号：$missing", missing.isEmpty())
    }

    @Test
    fun `R4_负例_白名单外票号999必被咬`() {
        val poison = providerTicketsInSource("""FOREIGN_999("999", "外来提供方"),""")
        assertEquals(listOf("999"), poison)
        assertTrue(poison.any { !LayerContract.providerTicketAllowed(it) })
    }

    // ── R5 目录与方向：七量／五判据／两通道／两态／三层，契约自检绿 ─────

    @Test
    fun `R5_计数锁与契约自检全绿`() {
        assertEquals("3D 真值七量", 7, TruthQuantity.entries.size)
        assertEquals("2D 判据五项", 5, ProjectionKind.entries.size)
        assertEquals("文本通道两通道（817/821）", 2, TextKind.entries.size)
        assertEquals("分层三层", 3, Layer.entries.size)
        assertEquals("审计两态", 2, AuditState.entries.size)
        assertTrue("契约自检须全绿：${LayerContract.violations()}", LayerContract.violations().isEmpty())
        assertEquals(1, LayerContract.audit().size)
        assertEquals(AuditState.PASS, LayerContract.audit().first().state)
    }

    @Test
    fun `R6_未交付项_NOT_READY且不挂判据出处_桥里不出现它们的实现`() {
        listOf(ProjectionKind.CROSS_SECTION, ProjectionKind.PROJECTION_PROMINENCE).forEach { kind ->
            assertEquals("${kind.label} 须 NOT_READY", Readiness.NOT_READY, kind.readiness)
            assertEquals("${kind.label} 不许挂判据出处", null, kind.providerRef)
            assertTrue("${kind.label} 未交付项不许有档位词表", kind.allowedWords.isEmpty())
        }
        val bridge = code(files[4])
        listOf("CROSS_SECTION", "PROJECTION_PROMINENCE").forEach { name ->
            assertFalse("未交付项 $name 不许在桥里出现（防假称接线）", bridge.contains(name))
        }
    }

    @Test
    fun `R6_负例_未交付项挂出处必判违规`() {
        assertTrue(LayerContract.readinessProblem(Readiness.NOT_READY, "baopu.fake.CrossSection") != null)
        assertTrue(LayerContract.pairProblem(TruthQuantity.GEOMETRY, TruthQuantity.GEOMETRY) != null)
    }

    // ── R7 报告首行 DONE（走 1340 同一条断言）────────────────────────

    @Test
    fun `R7_交付报告首行DONE`() {
        val report = File(repoRoot(), reportRel)
        assertTrue("缺交付报告：$reportRel", report.isFile)
        ReportFixtures.assertDoneFirstLine(report)
    }

    @Test
    fun `R7_负例自检_非DONE首行必红`() {
        val tmp = File.createTempFile("layering-r7-bad", ".md")
        try {
            tmp.writeText("DONE? · 这不是交付\n\n## 正文\n", Charsets.UTF_8)
            assertThrows(AssertionError::class.java) { ReportFixtures.assertDoneFirstLine(tmp) }
        } finally {
            tmp.delete()
        }
    }

    // ── 工具：public 顶层声明扫描 / 剥注释 / 仓根 ──────────────────────

    private fun publicTopLevelDecls(text: String): List<String> {
        val decl = Regex(
            """^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b"""
        )
        return text.lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }

    private fun repoRoot(): File {
        var dir = File(".").absoluteFile
        repeat(8) {
            if (File(dir, "app/src/main/java/com/example/zhengdao/baopu").isDirectory) return dir
            if (dir.name == "app" && File(dir, "src/main/java/com/example/zhengdao/baopu").isDirectory) {
                return dir.parentFile
            }
            dir = dir.parentFile ?: return dir
        }
        return dir
    }

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> {
                    out.append(src[i]); i++
                }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') {
            out.append(' '); i++
        }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") {
                depth++; out.append("  "); i += 2
            } else if (two == "*/") {
                depth--; out.append("  "); i += 2
            } else {
                if (src[i] != '\n') out.append(' '); else out.append('\n')
                i++
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) {
                out.append(src[i + 1]); i += 2; continue
            }
            if (src[i] == '"') {
                i++; break
            }
            i++
        }
        return i
    }
}
