// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 硬闸测试：
// 只许参数与阈值、一次只改一件、幅度≤一档、必带反例、带 786 证明；
// 判据结构/拓扑改不动（配置负例＋源码扫描双断言）；新包顶层全 internal（硬规七）。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.SrcRoots
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoGuardTest {

    private fun stripped(dir: File): String {
        val raw = dir.listFiles()!!.filter { it.extension == "kt" }.joinToString("\n") { it.readText() }
        return raw.replace(Regex("(?s)/\\*.*?\\*/"), "")
            .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
    }

    @Test
    fun `仅参数与一次一件一档必带反例必带786证明`() {
        assertTrue(EvoGuard.violations(EvoFixtures.proposal()).isEmpty())
        val two = EvoFixtures.proposal(
            changes = listOf(
                ParamChange(EvoParamKey.UNKNOWN_RATIO_LIMIT, 2, 3),
                ParamChange(EvoParamKey.FIVE_APPROVALS_N, 2, 3),
            ),
        )
        assertTrue(EvoGuard.violations(two).contains(EvoViolation.TOO_MANY_CHANGES))
        val twoStep = EvoFixtures.proposal(changes = listOf(ParamChange(EvoParamKey.UNKNOWN_RATIO_LIMIT, 2, 4)))
        assertTrue(EvoGuard.violations(twoStep).contains(EvoViolation.STEP_TOO_LARGE))
        val noStep = EvoFixtures.proposal(changes = listOf(ParamChange(EvoParamKey.UNKNOWN_RATIO_LIMIT, 2, 2)))
        assertTrue(EvoGuard.violations(noStep).contains(EvoViolation.NO_CHANGE))
        val noChange = EvoFixtures.proposal(changes = emptyList())
        assertTrue(EvoGuard.violations(noChange).contains(EvoViolation.NO_CHANGE))
        val noCe = EvoFixtures.proposal(counterexamples = emptyList())
        assertTrue(EvoGuard.violations(noCe).contains(EvoViolation.NO_COUNTEREXAMPLE))
        val noProof = EvoFixtures.proposal(evaluation = null)
        assertTrue(EvoGuard.violations(noProof).contains(EvoViolation.NO_EVAL_PROOF))
        val worse = EvoFixtures.proposal(evaluation = EvoFixtures.proof(candHall = 1))
        assertTrue(EvoGuard.violations(worse).contains(EvoViolation.EVAL_REGRESSION))
        val regressAcc = EvoFixtures.proposal(evaluation = EvoFixtures.proof(candAcc = 99))
        assertTrue(EvoGuard.violations(regressAcc).contains(EvoViolation.EVAL_REGRESSION))
    }

    @Test
    fun `判据结构与拓扑改不动配置负例即红`() {
        assertTrue(EvoGuard.patchViolations(mapOf("UNKNOWN_RATIO_LIMIT" to "0.25")).isEmpty())
        assertTrue(EvoGuard.patchViolations(mapOf("topology" to "1")).contains(EvoViolation.STRUCTURE_OR_TOPOLOGY_CHANGE))
        assertTrue(EvoGuard.patchViolations(mapOf("criteria.structure" to "x")).contains(EvoViolation.STRUCTURE_OR_TOPOLOGY_CHANGE))
        assertTrue(EvoGuard.patchViolations(mapOf("RULE_SPEC" to "v9")).contains(EvoViolation.STRUCTURE_OR_TOPOLOGY_CHANGE))
        assertTrue(EvoGuard.patchViolations(mapOf("UNKNOWN_RATIO_LIMIT" to "0.21")).contains(EvoViolation.INVALID_VALUE))
        assertTrue(EvoGuard.patchViolations(emptyMap()).contains(EvoViolation.NO_CHANGE))
        assertTrue(
            "一次只改一件（配置补丁同样）",
            EvoGuard.patchViolations(mapOf("UNKNOWN_RATIO_LIMIT" to "0.25", "FIVE_APPROVALS_N" to "6"))
                .contains(EvoViolation.TOO_MANY_CHANGES),
        )
        // 第一千四百零六批：闭集由三项扩为四项（SNN_RANK_REL）；旧三项及其行为保持。
        assertEquals(
            listOf("UNKNOWN_RATIO_LIMIT", "FIVE_APPROVALS_N", "CONFLICT_SURFACE_MIN", "SNN_RANK_REL"),
            EvoParamKey.entries.map { it.name },
        )
        val code = stripped(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/loop/evo"))
        listOf("SimStep", "SimEngine", "WorldModel", "CrossSceneDetector", "LoopConflictGate", "RuleSpec").forEach { token ->
            assertFalse("段C 不得引用判据/拓扑/推演实现：$token", code.contains(token))
        }
    }

    @Test
    fun `新包顶层声明全部internal硬规七`() {
        val dirs = listOf(
            "app/src/main/java/com/example/zhengdao/baopu/worldproto",
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo",
        )
        val topLevel = Regex("^(enum class|data class|class|object|fun|val|const val|@Composable)\\b")
        dirs.forEach { path ->
            val dir = SrcRoots.find(path)
            assertTrue("目录应存在：$path", dir.isDirectory)
            val files = dir.listFiles()!!.filter { it.extension == "kt" }
            assertTrue(files.isNotEmpty())
            files.forEach { f ->
                f.readLines().forEachIndexed { idx, line ->
                    if (topLevel.containsMatchIn(line)) {
                        assertTrue("硬规七：${f.name}:${idx + 1} 顶层声明必须 internal/private：$line", line.startsWith("internal ") || line.startsWith("private "))
                    }
                }
            }
        }
        val view = SrcRoots.find("app/src/main/java/com/example/zhengdao/ui/baopu/EvoApprovalCardView.kt")
        assertTrue(view.isFile)
        val viewCode = view.readText().replace(Regex("(?s)/\\*.*?\\*/"), "")
            .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n")
        assertTrue(viewCode.contains("internal fun EvoApprovalCardView"))
        listOf("建议批准", "建议采纳", "推荐批准", "综上").forEach { banned ->
            assertFalse("人批卡面不得出现整段结论字样：$banned", viewCode.contains(banned))
        }
    }
}