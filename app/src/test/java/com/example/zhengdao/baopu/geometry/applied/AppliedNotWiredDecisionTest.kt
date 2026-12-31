// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.geometry.applied

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1488 · 「裁定不接」钉子（裁定文件：docs/geometry/applied-wiring-decision-1488.md）。
 *
 * 989 闭式几何应用题判定器经 1488 批裁定为**离线验证基准设施**（M5 第二独立算法路线），
 * 不属拍内生理链、生产侧无参数真源 ⇒ 裁定不接入生产链。本钉子把裁定变成机器可验：
 * `app/src/main/java` 与 `core/src/main/java` 里，除本包自身外，任何生产源码出现
 * Applied* 引用即红——要接线，先按裁定文件 §四 走装配单，并同步更新裁定与本钉子。
 *
 * 判据纪律（241/989 同款）：带负例自检——不是"没某词就过"，注入假命中必须被咬住；
 * 剥注释（注释里的提及不算接线），扫描量下限防"空扫恒绿"。
 */
class AppliedNotWiredDecisionTest {

    /** 本包公开类型＋包路径。其它包出现任何一个＝接线行为＝红。 */
    private val tokens = listOf(
        "AppliedJudge", "AppliedSheet", "AppliedResult", "AppliedGuard",
        "AppliedParams", "AppliedFormulas", "AppliedFinding", "AppliedVerdict",
        "baopu.geometry.applied",
    )

    /** 跳过的目录（本包自身：包内互引不算接线）。 */
    private val selfDirSuffix = "com/example/zhengdao/baopu/geometry/applied"

    /**
     * 剥 // 与 /* */（含 Kotlin 可嵌套块注释），保留字符串字面量。
     * 与 [AppliedSourceAssertTest] 同款：KDoc 里解释"将来若接线"不算真接线。
     */
    private fun strip(src: String): String {
        val out = StringBuilder()
        var i = 0
        var depth = 0
        var inStr = false
        while (i < src.length) {
            val ch = src[i]
            val nxt = if (i + 1 < src.length) src[i + 1] else '\u0000'
            if (inStr) {
                out.append(ch)
                if (ch == '\\' && i + 1 < src.length) {
                    out.append(nxt); i += 2; continue
                }
                if (ch == '"') inStr = false
                i++; continue
            }
            if (depth > 0) {
                if (ch == '/' && nxt == '*') { depth++; i += 2; continue }
                if (ch == '*' && nxt == '/') { depth--; i += 2; continue }
                out.append(if (ch == '\n') '\n' else ' ')
                i++; continue
            }
            if (ch == '"') { inStr = true; out.append(ch); i++; continue }
            if (ch == '/' && nxt == '*') { depth = 1; i += 2; continue }
            if (ch == '/' && nxt == '/') {
                val j = src.indexOf('\n', i)
                i = if (j < 0) src.length else j
                continue
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    /** 生产源码根：存在的都扫（Gradle 单测 cwd=app/，仓根跑时用 app/ 前缀）。 */
    private fun roots(): List<File> = SrcRoots.javaRoots().filter { it.isDirectory }

    private fun scanHits(): Pair<Int, List<String>> {
        val rs = roots()
        assertTrue("至少一个生产源码根必须存在（试过 ${SrcRoots.javaRoots()}）", rs.isNotEmpty())
        var scanned = 0
        val hits = ArrayList<String>()
        rs.forEach { root ->
            root.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.forEach { f ->
                if (f.invariantSeparatorsPath.contains(selfDirSuffix)) return@forEach
                scanned++
                val code = strip(f.readText(Charsets.UTF_8))
                tokens.forEach { tok ->
                    if (code.contains(tok)) hits += "${f.invariantSeparatorsPath} → $tok"
                }
            }
        }
        return scanned to hits
    }

    @Test
    fun `裁定钉子_生产源码零接线`() {
        val (scanned, hits) = scanHits()
        // 扫描量下限：app/main 1993 + core/main 17 － 本包 4 ≈ 2006；低于 1500 说明扫空了（恒绿防线）。
        assertTrue("扫描量异常（疑似空扫，恒绿防线）：scanned=$scanned", scanned > 1500)
        assertTrue(
            "1488 裁定不接：生产源码出现本包引用。要接线先改裁定文件并同步本钉子 →\n" +
                hits.joinToString("\n"),
            hits.isEmpty(),
        )
    }

    @Test
    fun `裁定钉子_本包四件仍在_离线地位未变`() {
        // SrcRoots.find 兼容 cwd=app/ 与仓根两种跑法，直接解析本包任一文件定位目录。
        val dir = SrcRoots.find(
            "app/src/main/java/com/example/zhengdao/baopu/geometry/applied/AppliedParams.kt",
        ).parentFile
        listOf("AppliedParams.kt", "AppliedJudge.kt", "AppliedGuard.kt", "AppliedSheet.kt")
            .forEach { name ->
                val f = File(dir, name)
                assertTrue("裁定对象文件不得被删改位置：$name", f.isFile)
            }
    }

    /** 负例自检：正文注入假命中必咬住；注释里的提及不咬（证明闸不是恒真也不是误伤）。 */
    @Test
    fun `负例自检_注入必咬_注释不咬`() {
        val wired = "package other\n\nval x = 1\n" +
            "private val r = com.example.zhengdao.baopu.geometry.applied.AppliedJudge.check(null, null, null)\n"
        assertTrue("正文注入的接线必须被咬住", tokens.any { strip(wired).contains(it) })

        val commented = "package other\n\n" +
            "// 将来若接线（裁定文件 §四），先改 AppliedNotWiredDecisionTest\n" +
            "/* 注释里提到 AppliedJudge / baopu.geometry.applied 不算引用 */\n" +
            "val y = 2\n"
        assertFalse("注释里的提及不得误咬", tokens.any { strip(commented).contains(it) })
    }
}
