// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十一批 · 源码门禁：R1 三函数齐 ＋ R4 复用 655 唯独一门 ＋ R6 硬规七 ＋ R7 报告首行 DONE。
//
// 每道闸都配负例注入自检——不是「文件里含某个词就过」，注入的坏样本必须被咬住。
// F1 夹具「重写相交算法⇒红」以源码注入形态常驻：把 Gjk.distance 换成自写求交，闸必须红。
package com.example.zhengdao.baopu.state.occlusion

import com.example.zhengdao.baopu.ReportFixtures

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OcclusionSourceAssertTest {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/occlusion/"
    private val files = listOf("OcclusionTypes.kt", "OcclusionChecks.kt").map { pkgDir + it }
    private val reportRel = "docs/批次报告/861-遮挡三判定-交付-2026-12-13.md"

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun code(): String = files.joinToString("\n") { stripComments(source(it)) }

    // ── R1 三个函数都在（且是 internal 顶层）──────────────────────────

    private val requiredFuns = listOf("fun occluderOf(", "fun visibilityTier(", "fun silhouetteEdge(")

    @Test
    fun `R1_三函数齐备`() {
        val text = code()
        requiredFuns.forEach { sig ->
            assertTrue("缺必需函数 $sig", text.contains(sig))
        }
    }

    @Test
    fun `R1_负例自检_抹掉occluderOf必被咬`() {
        val poisoned = code().replace("fun occluderOf(", "fun hiddenOccluder(")
        assertTrue("occluderOf 被改名必须判缺", requiredFuns.any { !poisoned.contains(it) })
    }

    // ── R4 复用 655 射线：唯一相交入口是 Gjk.distance，无第二套算法 ──

    /** 自写求交的典型落点：解析式/遍历式/包围盒式。本包一个都不许出现。 */
    private val secondAlgorithmTokens = listOf(
        "raycast", "rayCast", "intersectRay", "rayTriangle", "raySphere", "rayBox",
        "slab", "Moller", "Trumbore", "barycentric", "triangleMesh", "AABB", "BoundingBox",
        "segmentIntersect", "lineHits", "pointInShape",
    )

    @Test
    fun `R4_相交判定只有Gjk_distance这一处`() {
        val checks = stripComments(source(files[1]))
        val gjkCalls = Regex("Gjk\\.\\w+").findAll(checks).map { it.value }.toList()
        assertTrue("必须真的调用 655 的 Gjk.distance", gjkCalls.isNotEmpty())
        assertTrue("相交只能走 Gjk.distance：$gjkCalls", gjkCalls.all { it == "Gjk.distance" })
        assertTrue("本包不许碰 EPA", !checks.contains("Epa."))
    }

    @Test
    fun `R4_无第二套相交算法`() {
        val text = code()
        secondAlgorithmTokens.forEach { tok ->
            assertFalse("不许自写第二套相交算法：$tok（R4 复用 655）", text.contains(tok))
        }
    }

    @Test
    fun `R4_视线必须是655的Capsule且交给Gjk`() {
        val checks = stripComments(source(files[1]))
        assertTrue("视线要用 655 的 Capsule 构造", checks.contains("Capsule("))
        assertTrue("Capsule 必须交给 Gjk.distance 求交", checks.contains("Gjk.distance(sight"))
    }

    /** F1 夹具：把 Gjk.distance 重写成自写求交 ⇒ 必须红（至少命中一条 R4 断言）。 */
    @Test
    fun `F1_重写相交算法必被咬`() {
        val original = stripComments(source(files[1]))
        // 注入 1：把求交换成自写实体
        val rewrite = original.replace("Gjk.distance(sight, occluder.shape).intersecting", "raySphereHits(sight, occluder.shape)")
        // 注入 2：加一段自写遍历
        val added = original + "\nprivate fun raycastSecond(a: Capsule, b: ConvexShape): Boolean = true\n"
        for (poisoned in listOf(rewrite, added)) {
            val gjkCalls = Regex("Gjk\\.\\w+").findAll(poisoned).map { it.value }.toList()
            val r4a = gjkCalls.isNotEmpty() && gjkCalls.all { it == "Gjk.distance" }
            val r4b = secondAlgorithmTokens.none { poisoned.contains(it) }
            assertFalse("F1：重写相交后必须红（R4_a 或 R4_b 至少一条不成立）", r4a && r4b)
        }
    }

    // ── R6 硬规七：顶层声明全 internal（公开面零变化）──────────────────

    @Test
    fun `R6_四文件顶层声明全internal`() {
        files.forEach { rel ->
            val violations = publicTopLevelDecls(source(rel))
            assertTrue("$rel 有非 internal 顶层声明：$violations", violations.isEmpty())
        }
    }

    @Test
    fun `R6_负例自检_public声明必被判违规`() {
        val bad = "class Leaky {\n}\npublic val x = 1\ninternal val ok = 2\n"
        val hits = publicTopLevelDecls(bad)
        assertEquals("负例须抓到 2 条 public 顶层声明", 2, hits.size)
        assertTrue(hits.any { it.contains("Leaky") })
        assertTrue(hits.none { it.contains("ok") })
    }

    // ── R7 交付报告首行 DONE ────────────────────────────────────────

    @Test
    fun `R7_交付报告首行DONE`() {
        val report = File(repoRoot(), reportRel)
        assertTrue("缺交付报告：$reportRel", report.isFile)
        // 1340 收口：首行判定走同一条生产断言（只认 DONE 或 DONE 起头；DONE? 必红）。
        ReportFixtures.assertDoneFirstLine(report)
    }

    @Test
    fun `R7_负例自检_非DONE首行必红`() {
        // 1340 收口：负例不再自检 Kotlin 的 startsWith，而是**真造一份首行非 DONE 的临时报告**、
        // 让生产断言去跑它 —— 必须抛。
        val tmp = File.createTempFile("occlusion-r7-bad", ".md")
        try {
            tmp.writeText("DONE? · 这不是交付\n\n## 正文\n", Charsets.UTF_8)
            assertThrows(AssertionError::class.java) { ReportFixtures.assertDoneFirstLine(tmp) }
        } finally {
            tmp.delete()
        }
    }

    // ── 结构锁：三档＋四侧 ─────────────────────────────────────────

    @Test
    fun `计数锁_三档四侧`() {
        assertEquals("可见三档", 3, VisibilityTier.entries.size)
        assertEquals("露侧四向", 4, ExposedSide.entries.size)
    }

    // ── 工具：public 顶层声明扫描 / 剥注释 / 仓根 ──────────────────

    /** 剥掉行注释后，找**顶层**（无缩进）非 internal／非 private 声明，返回违规行（含行号）。 */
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
                if (src[i] != '\n') out.append(' ') else out.append('\n')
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
