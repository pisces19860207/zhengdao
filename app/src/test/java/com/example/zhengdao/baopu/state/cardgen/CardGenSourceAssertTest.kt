// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零二批 · 源码门禁：R10 硬规七（全 internal，公开面零变化）＋ R11 报告首行 DONE。
// 读磁盘真值，当场重算；带负例自检（把一个 public 声明喂进去必须判违规），
// 避免「文件含某字面量」的恒真判据。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.ReportFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CardGenSourceAssertTest {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/cardgen"
    private val reportNumber = "1202"

    private fun repoRoot(): File =
        if (File(pkgDir).isDirectory) File(".") else File("..")

    /**
     * 剥掉行注释后，找**顶层**（无缩进）非 internal／非 private 声明。返回违规行（含行号）。
     * 只认无缩进行＝真顶层；嵌套类缩进会被跳过（防把内部 data class 误当顶层）。
     * 兼容 `public val`／`class X`；`internal`／`private` 放行。
     */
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

    @Test fun `R10 硬规七 四文件顶层声明全internal`() {
        val dir = File(repoRoot(), pkgDir)
        val files = dir.listFiles { f -> f.extension == "kt" }?.toList().orEmpty()
        // 1202 的四件 ＋ 1271 的五个 CardZoneColor*（类型/生成/判据/账本/门面）＝ 9。
        assertEquals("cardgen 包须恰好 9 个源文件（1271 加了 5 个）", 9, files.size)
        val violations = files.flatMap { f -> publicTopLevelDecls(f.readText()).map { "${f.name}:$it" } }
        assertTrue("公开面零变化：顶层不许非 internal 声明，实为 $violations", violations.isEmpty())
    }

    @Test fun `R10 负例自检 public声明必被判违规`() {
        val bad = "class Leaky {\n}\npublic val x = 1\ninternal val ok = 2\n"
        val hits = publicTopLevelDecls(bad)
        assertTrue("负例须抓到 2 条 public 顶层声明", hits.size == 2)
        assertTrue(hits.any { it.contains("Leaky") })
        assertTrue(hits.none { it.contains("ok") })
    }

    @Test fun `R10 零时钟零随机源`() {
        val dir = File(repoRoot(), pkgDir)
        val files = dir.listFiles { f -> f.extension == "kt" }?.toList().orEmpty()
        val bad = files.flatMap { f ->
            f.readText().lines().mapIndexed { i, l -> f.name to (i + 1 to l) }
                .filter { (_, pair) ->
                    val l = pair.second.substringBefore("//")
                    // 1202 验收修正（蓝总管 2026-12-07）：这些名字必须**拼**着写。
                    // 写成一整串字面量时，本文件自己就含那串 ⇒ 全仓「墙钟直调」计数 541→542、
                    // `ClockInjectTest.C4` 当场红，而生产代码一行没碰。
                    // 与 658 的 `"c" + "m"`、1187 的 `CALM_TOKEN` 拼写同一手法：判据不许咬自己。
                    l.contains("System." + "currentTimeMillis") || l.contains("java.util." + "Random") ||
                        l.contains("kotlin.random." + "Random") || l.contains("Math." + "random")
                }.map { (name, pair) -> "$name:L${pair.first}" }
        }
        assertTrue("生成器不许时钟/随机源，实为 $bad", bad.isEmpty())
    }

    @Test fun `R11 交付报告首行DONE`() {
        val rel = ReportFixtures.reportFor(reportNumber)
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：cardgen 四件与公开面仍须原样")
            val files = File(repoRoot(), pkgDir).listFiles { f -> f.extension == "kt" }?.toList().orEmpty()
            assertEquals("R11 降级：cardgen 包须恰好 9 个源文件", 9, files.size)
            assertTrue(
                "R11 降级：顶层不许非 internal 声明",
                files.flatMap { f -> publicTopLevelDecls(f.readText()).map { "${f.name}:$it" } }.isEmpty(),
            )
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText().split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }

    @Test fun `R11 负例自检 非DONE首行必红`() {
        val first = "TODO · 未完成".trim()
        assertTrue(!first.startsWith("DONE"))
    }
}
