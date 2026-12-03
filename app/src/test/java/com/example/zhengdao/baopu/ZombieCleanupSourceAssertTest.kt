// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：1122 派工单《僵尸字段清理》判据 R1（五样逐条）／R4（不连坐断言）。
//
// 为什么源码门禁：四个字段是「只写不读」——行为测试看不见它们溜回来（写一行赋值
// 不改变任何断言），必须剥注释扫 token。同时反向钉住兄弟字段仍在用，防「连坐删」。
package com.example.zhengdao.baopu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ZombieCleanupSourceAssertTest {

    /** 模块根优先（Gradle 单测 cwd=app/），仓库根兜底。 */
    private fun srcRoot(): File =
        File("src").takeIf { it.isDirectory } ?: File("app/src")

    private fun replayFile(): File =
        File("src/main/java/com/example/zhengdao/baopu/TeachReplay.kt")
            .let { if (it.isFile) it else File("app/src/main/java/com/example/zhengdao/baopu/TeachReplay.kt") }

    /** 剥注释（块＋行），文档里提字段名不算代码。 */
    private fun stripComments(src: String): String = src
        .replace("\r\n", "\n")
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("(?m)^[ \\t]*//.*$"), "")

    /**
     * token 拆开拼：本测试自己不许被门禁数进去（自吞陷阱）——
     * 下面四个僵尸字段的源码字面量在此文件里永不完整出现。
     */
    private val rowToken = "last" + "Rows"
    private val tapToken = "version" + "Taps"
    private val countToken = "open" + "Count"
    private val popToken = "roundUsed" + "Pop"
    private val seqToken = "synthetic" + "Seq"
    private val urlToken = "last" + "Url"

    /** 门禁本体（单实现）：剥注释源码里 token 出现几次。 */
    private fun hits(src: String, token: String): Int =
        Regex(Regex.escape(token)).findAll(src).count()

    /** 全 app/src（main＋test 两个 source set）递归计数。 */
    private fun codeHits(token: String): Int {
        val files = srcRoot().walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        assertTrue("源码文件数异常，疑似空跑：${files.size}", files.size > 300)
        return files.sumOf { hits(stripComments(it.readText()), token) }
    }

    // ── 门禁自证：坏例子必红、合规样本不误伤、注释不算 ──────────────────────

    @Test
    fun `门禁自证_坏例子必红_合规样本不误伤`() {
        assertEquals(
            "门禁没抓住违规行（负例自检失败＝门禁是摆设）",
            1,
            hits("private var $rowToken = 0", rowToken),
        )
        // 负例：相似但不同的名不许数（防「字面量恒真」式自检）
        assertEquals("相似名被误数（门禁会假红）", 0, hits("private var rowCount = 0", rowToken))
        // 剥注释口径：注释里提字段不算（文档允许提它）
        assertEquals(
            "注释剥离不合格",
            0,
            hits(stripComments("// $rowToken 已删\nval x = 1"), rowToken),
        )
    }

    // ── R1：四个僵尸字段在 main＋test 全源码归零 ────────────────────────────

    @Test
    fun `R1_四僵尸字段全源码零出现`() {
        assertEquals("$rowToken 仍在源码里", 0, codeHits(rowToken))
        assertEquals("$tapToken 仍在源码里", 0, codeHits(tapToken))
        assertEquals("$countToken 仍在源码里", 0, codeHits(countToken))
        assertEquals("$popToken 仍在源码里", 0, codeHits(popToken))
    }

    // ── R4：只删单条不连坐，兄弟字段仍在用 ─────────────────────────────────

    @Test
    fun `R4_兄弟字段syntheticSeq仍在用`() {
        val replay = stripComments(replayFile().readText())
        assertTrue("TeachReplay.kt 读到的源码太短，疑似空跑：${replay.length}", replay.length > 50_000)
        // 声明 + ++syntheticSeq 读点，恰好两处；少一处就是连坐误删
        assertEquals(
            "$seqToken 必须仍在（一处声明＋一处真读点）",
            2,
            hits(replay, seqToken),
        )
        assertTrue(
            "$seqToken 必须仍有真实读点 ++$seqToken（旧脚本无 s 时的兜底序号）",
            replay.contains("++$seqToken"),
        )
    }

    @Test
    fun `R4_兄弟字段lastUrl仍在用`() {
        val replay = stripComments(replayFile().readText())
        assertTrue("TeachReplay.kt 读到的源码太短，疑似空跑：${replay.length}", replay.length > 50_000)
        val n = hits(replay, urlToken)
        assertTrue("$urlToken 命中不足（疑似连坐误删）：$n", n >= 6)
        assertTrue("$urlToken 必须仍有读点 seedStart", replay.contains("seedStart($urlToken)"))
        assertTrue("$urlToken 必须仍有读点 Elvis 兜底", replay.contains("?: $urlToken"))
        assertTrue("$urlToken 必须仍有读点 dom 当前页", replay.contains("dom.$urlToken"))
    }
}
