// 独立开发声明：本文件为本项目原创，不含对第三方源码的读数拷贝。
//
// 第八百二十八批 · 追加①：兴奋度膜电位路下线的现状守卫。
// 第一千四百批 · 补全：全生产代码禁用 MapToTier.arousal（不再只查 BrainShadow）＋负例；
// SnnRanker 同步移除已作废的 arousalTier 特征/排序键/理由。
// 独立成类是因为它需要生产编译集（BrainShadow/ShadowNet/SnnRanker），与纯标定的 ScaleCalibrationTest 分开。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArousalRouteDownTest {

    @Test
    fun `膜电位不再接生产且标deprecated`() {
        val shadow = src("BrainShadow.kt")
        val tier = src("MapToTier.kt")
        // 正向锚点：生产 runZone 里兴奋度恒为哨兵，不再由膜电位映射
        assertTrue("runZone 必须把兴奋度落到无实现哨兵", "arousalTier = AROUSAL_NOT_IMPLEMENTED" in shadow)
        assertTrue("哨兵定义必须存在", "AROUSAL_NOT_IMPLEMENTED = 0" in shadow)
        // 反向锚点：BrainShadow 不得再调用 MapToTier.arousal（重新接回去 ⇒ 红）
        assertFalse("BrainShadow 不许再接膜电位路", "MapToTier.arousal(" in shadow)
        // 映射表标记：arousal 函数带 deprecated，reason 字面量在
        assertTrue("arousal 必须标 @Deprecated", "@Deprecated" in tier)
        assertTrue("deprecated 必须写明 reason=nonmonotonic_under_LIF", "nonmonotonic_under_LIF" in tier)
    }

    @Test
    fun `全生产代码禁止调用MapToTier_arousal`() {
        val root = repoRoot()
        val files = productionSourceFiles(root)
        assertTrue("必须扫到全生产源文件（>=300），实为 ${files.size}", files.size >= 300)
        val names = files.map { it.name }.toSet()
        assertTrue("必须扫到 SnnRanker.kt（本批修复点）", "SnnRanker.kt" in names)
        assertTrue("必须扫到 BrainShadow.kt（828 下线点）", "BrainShadow.kt" in names)
        val hits = files.flatMap { file ->
            scanArousalHits(file.relativeTo(root).invariantSeparatorsPath, file.readText())
        }
        assertTrue("全生产代码禁止调用已作废的 MapToTier.arousal，命中：$hits", hits.isEmpty())
    }

    @Test
    fun `检测器负例_注入调用必须命中且注释与字符串不误报`() {
        val rel = "app/src/main/java/com/example/zhengdao/baopu/brain/Fake.kt"
        val injected = listOf(
            "val x = MapToTier.arousal(round.meanPotential)",
            "val f = MapToTier::arousal",
            "with(MapToTier) { arousal(0.5) }",
        )
        injected.forEach { line ->
            val hits = scanArousalHits(rel, line)
            assertTrue("注入调用必须被检测器咬住：$line", hits.isNotEmpty())
        }
        val benign = listOf(
            "// MapToTier.arousal(0.5)",
            "/* MapToTier.arousal(0.5) */",
            "val s = \"MapToTier.arousal(0.5)\"",
            "val raw = \"\"\"MapToTier.arousal(0.5)\"\"\"",
        )
        benign.forEach { text ->
            assertTrue("注释/字符串不得误报：$text -> ${scanArousalHits(rel, text)}", scanArousalHits(rel, text).isEmpty())
        }
        // 映射表自己的函数声明仍允许保留（历史复现与既有测试），但别处同名声明/调用会咬住
        val decl = "fun arousal(meanPotential: Double): Int = cut(meanPotential, AROUSAL_CUTS)"
        val mapRel = "app/src/main/java/com/example/zhengdao/baopu/brain/MapToTier.kt"
        assertTrue("MapToTier.kt 内的 fun arousal 声明应放行", scanArousalHits(mapRel, decl).isEmpty())
        assertTrue("MapToTier.kt 内调用 arousal(...) 仍必须咬住", scanArousalHits(mapRel, "val t = arousal(0.5)").isNotEmpty())
    }

    @Test
    fun `SnnRanker停用兴奋度档_只保留放电档与适应档`() {
        val ranker = stripCommentsAndStrings(
            SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/brain/SnnRanker.kt").readText(),
        )
        val firingBlock = ranker.substringAfter("internal data class RankFiring").substringBefore(")")
        assertFalse("RankFiring 不得再有 arousalTier 字段：$firingBlock", firingBlock.contains("arousal"))
        assertEquals("RankFiring 只保留 turgorTier/adaptTier 两档", 2, Regex(": Int").findAll(firingBlock).count())
        assertFalse("SnnRanker 不得再出现 arousalTier", ranker.contains("arousalTier"))
        assertFalse("SnnRanker 理由不得再出现已作废的兴奋档", ranker.contains("兴奋档"))
        assertTrue("排序键必须含放电档", ranker.contains("it.firing.turgorTier"))
        assertTrue("排序键必须含适应档", ranker.contains("it.firing.adaptTier"))
        assertTrue("同档必须按原序稳定兜底", ranker.contains("thenBy { it.originalIndex }"))
        val card = stripCommentsAndStrings(
            SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/profile/CardDecision.kt").readText(),
        )
        assertFalse("弹卡 why 不得再报已作废的兴奋档", card.contains("兴奋档"))
        assertFalse("弹卡 why 不得引用 arousalTier", card.contains("arousalTier"))
    }

    @Test
    fun `兴奋度档恒为零_反向锚点`() {
        // 不同刺激档驱动出不同膜电位，但生产兴奋度档恒 0（无实现，不是一次测量）
        val tiers = (0..Encode.MAX_TIER).map {
            BrainShadow.runZone(ShadowFeed("glans", proxyTier = it, stimulusTier = it)).arousalTier
        }
        assertEquals("兴奋度档当前无实现，必须恒为 0 档", listOf(0, 0, 0, 0), tiers)
    }

    private fun src(name: String): String {
        val roots = listOf(
            "app/src/main/java/com/example/zhengdao/baopu/brain/$name",
            "../app/src/main/java/com/example/zhengdao/baopu/brain/$name",
            "src/main/java/com/example/zhengdao/baopu/brain/$name",
        )
        val f = roots.map { File(it) }.firstOrNull { it.exists() }
            ?: error("找不到 $name（试过 $roots）")
        return f.readText().replace("\r\n", "\n")
    }

    private fun repoRoot(): File {
        var cur: File? = File(".").absoluteFile.normalize()
        while (cur != null) {
            if (File(cur, "settings.gradle.kts").isFile) return cur
            cur = cur.parentFile
        }
        error("找不到含 settings.gradle.kts 的仓根（起点 ${File(".").absolutePath}）")
    }

    private fun productionSourceFiles(root: File): List<File> {
        val modules = root.listFiles().orEmpty()
            .filter { it.isDirectory && File(it, "src/main").isDirectory }
        return modules.flatMap { module ->
            File(module, "src/main").walkTopDown()
                .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
                .toList()
        }.sortedBy { it.invariantSeparatorsPath }
    }

    /** 扫描单文件：剥注释与字符串后，命中 `MapToTier.arousal` / `MapToTier::arousal` / 裸 `arousal(` 调用。 */
    private fun scanArousalHits(relPath: String, source: String): List<String> {
        val normalized = relPath.replace('\\', '/')
        val code = stripCommentsAndStrings(source)
        val hits = mutableListOf<String>()
        code.lines().forEachIndexed { idx, line ->
            val allowedDecl = normalized.endsWith("brain/MapToTier.kt") && AROUSAL_DECL.containsMatchIn(line)
            val hit = DOTTED_AROUSAL.containsMatchIn(line) ||
                REF_AROUSAL.containsMatchIn(line) ||
                (!allowedDecl && BARE_AROUSAL_CALL.containsMatchIn(line))
            if (hit) hits += "$normalized:${idx + 1}: ${line.trim()}"
        }
        return hits
    }

    /** 剥 `//`、块注释、普通/原始字符串与字符字面量，保留换行与行号。 */
    private fun stripCommentsAndStrings(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        var state = 0 // 0=code 1=line 2=block 3=string 4=raw 5=char
        while (i < source.length) {
            val c = source[i]
            when (state) {
                0 -> when {
                    c == '/' && i + 1 < source.length && source[i + 1] == '/' -> {
                        out.append("  "); i += 2; state = 1
                    }
                    c == '/' && i + 1 < source.length && source[i + 1] == '*' -> {
                        out.append("  "); i += 2; state = 2
                    }
                    c == '"' && source.startsWith("\"\"\"", i) -> {
                        out.append("   "); i += 3; state = 4
                    }
                    c == '"' -> {
                        out.append(' '); i += 1; state = 3
                    }
                    c == '\'' -> {
                        out.append(' '); i += 1; state = 5
                    }
                    else -> {
                        out.append(c); i += 1
                    }
                }
                1 -> {
                    if (c == '\n') { out.append('\n'); state = 0 } else out.append(' ')
                    i += 1
                }
                2 -> when {
                    c == '*' && i + 1 < source.length && source[i + 1] == '/' -> {
                        out.append("  "); i += 2; state = 0
                    }
                    c == '\n' -> { out.append('\n'); i += 1 }
                    else -> { out.append(' '); i += 1 }
                }
                3 -> when {
                    c == '\\' && i + 1 < source.length -> { out.append("  "); i += 2 }
                    c == '"' -> { out.append(' '); i += 1; state = 0 }
                    c == '\n' -> { out.append('\n'); i += 1 }
                    else -> { out.append(' '); i += 1 }
                }
                4 -> when {
                    source.startsWith("\"\"\"", i) -> { out.append("   "); i += 3; state = 0 }
                    c == '\n' -> { out.append('\n'); i += 1 }
                    else -> { out.append(' '); i += 1 }
                }
                5 -> when {
                    c == '\\' && i + 1 < source.length -> { out.append("  "); i += 2 }
                    c == '\'' -> { out.append(' '); i += 1; state = 0 }
                    c == '\n' -> { out.append('\n'); i += 1; state = 0 }
                    else -> { out.append(' '); i += 1 }
                }
                else -> i += 1
            }
        }
        return out.toString()
    }

    private companion object {
        val DOTTED_AROUSAL = Regex("""\bMapToTier\s*\.\s*arousal\b""")
        val REF_AROUSAL = Regex("""\bMapToTier\s*::\s*arousal\b""")
        val BARE_AROUSAL_CALL = Regex("""(?<![A-Za-z0-9_])arousal\s*\(""")
        val AROUSAL_DECL = Regex("""\bfun\s+arousal\s*\(""")
    }
}