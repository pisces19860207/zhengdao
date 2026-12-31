// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 786 grader 唯一判分测试：
// 真跑 docs/evals/narrative/grader/grade.py（--selftest＋全对/降级两份预测），解析真报告；
// 拒模型自评/假报告/不同真值集；判分回退必须拦。
package com.example.zhengdao.baopu.loop.evo

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

internal class EvoGraderTest {

    private fun repoRoot(): File {
        var d: File? = File("").absoluteFile
        while (d != null) {
            if (File(d, "docs/evals/narrative/grader/grade.py").isFile) return d
            d = d.parentFile
        }
        return File("").absoluteFile
    }

    private fun python(): String? {
        for (cmd in listOf("python3", "python")) {
            val ok = runCatching {
                val p = ProcessBuilder(cmd, "-c", "import sys; sys.exit(0 if sys.version_info[0]==3 else 1)")
                    .redirectErrorStream(true).start()
                p.inputStream.readBytes()
                p.waitFor() == 0
            }.getOrDefault(false)
            if (ok) return cmd
        }
        return null
    }

    private fun run(py: String, root: File, vararg args: String): Pair<Int, String> {
        val p = ProcessBuilder(listOf(py, File(root, "docs/evals/narrative/grader/grade.py").absolutePath) + args)
            .directory(root).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        return p.waitFor() to out
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    private fun items(root: File): List<JSONObject> =
        File(root, "docs/evals/narrative/items.jsonl").readLines().filter { it.isNotBlank() }.map { JSONObject(it) }

    private fun writePreds(file: File, list: List<JSONObject>) {
        file.writeText(list.joinToString("\n") { JSONObject().put("id", it.getString("id")).put("verdict", it.getString("verdict")).toString() } + "\n")
    }

    @Test
    fun `真跑786判分器全对为100分且降级被识别`() {
        val py = python()
        assumeTrue("本机无 python3/python，跳过真跑 786 判分器", py != null)
        val root = repoRoot()
        val tmp = Files.createTempDirectory("evo-786-").toFile()
        try {
            val (selfRc, selfOut) = run(py!!, root, "--selftest")
            assertEquals("786 判分器自检要过：$selfOut", 0, selfRc)
            val truth = File(root, "docs/evals/narrative/items.jsonl")
            val truthSha = sha256(truth)
            val src = items(root)
            assertEquals(100, src.size)
            val predOk = File(tmp, "preds-ok.jsonl").also { writePreds(it, src) }
            val outOk = File(tmp, "out-ok").also { it.mkdirs() }
            val (rcOk, outText) = run(py, root, "--pred", predOk.absolutePath, "--out-dir", outOk.absolutePath)
            assertEquals("grade.py 真跑失败：$outText", 0, rcOk)
            val base = Narrative786Score.parseReportFile(File(outOk, "eval-report.json"), truthSha)
            assertNotNull(base)
            assertEquals(1.0, base!!.accuracy, 1e-9)
            assertEquals(0.0, base.hallucinationRate, 1e-9)
            assertEquals(100, base.validItems)
            assertEquals(GraderAuthority.NARRATIVE_786, base.authority)

            val degraded = src.map { item ->
                if (item.getString("verdict") == "未知") JSONObject(item.toString()).put("verdict", "支持") else item
            }
            val predBad = File(tmp, "preds-bad.jsonl").also { writePreds(it, degraded) }
            val outBad = File(tmp, "out-bad").also { it.mkdirs() }
            val (rcBad, outBadText) = run(py, root, "--pred", predBad.absolutePath, "--out-dir", outBad.absolutePath)
            assertEquals("grade.py 降级预测失败：$outBadText", 0, rcBad)
            val cand = Narrative786Score.parseReportFile(File(outBad, "eval-report.json"), truthSha)
            assertNotNull(cand)
            assertTrue(cand!!.hallucinationRate > base.hallucinationRate)
            val fails = EvoEvalGate.failures(EvoEvalProof(base, cand))
            assertTrue("应判幻觉回归", fails.contains(EvoEvalFail.HALLUCINATION_REGRESSION))
            assertFalse(EvoEvalGate.passed(EvoEvalProof(base, cand)))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `假报告与模型自评一律不认`() {
        // 第一千四百零六批：786 家族闭集扩为两把判分器（叙事＋排序），禁模型自评纪律不变。
        assertEquals(2, GraderAuthority.entries.size)
        assertEquals("786-narrative-eval", GraderAuthority.NARRATIVE_786.wire)
        assertNull(Narrative786Score.parseReport("{\"schema\":\"self-eval\",\"score\":1.0}"))
        assertNull(Narrative786Score.parseReport("{\"schema\":\"narrative-eval-report/1\"}"))
        val real = EvoFixtures.score()
        assertNotNull(real)
        assertNull("真值 sha 对不上不认", Narrative786Score.parseReport("{\"schema\":\"narrative-eval-report/1\"}", EvoFixtures.SHA))
        val badShaJson = "{" +
            "\"schema\":\"narrative-eval-report/1\",\"input\":{\"valid\":100}," +
            "\"truth\":{\"total\":100,\"sha256\":\"${EvoFixtures.SHA}\",\"counts\":{\"支持\":40,\"矛盾\":42,\"未知\":18}}," +
            "\"metrics\":{\"overall_accuracy\":{\"numerator\":100,\"denominator\":100,\"rate\":1.0}," +
            "\"hallucination_rate\":{\"numerator\":0,\"denominator\":18,\"rate\":0.0}}}"
        assertNotNull(Narrative786Score.parseReport(badShaJson, EvoFixtures.SHA))
        assertNull("expected sha 不一致必须拒", Narrative786Score.parseReport(badShaJson, "b".repeat(64)))
        val self = EvoGuard.violations(EvoFixtures.proposal(), graderWire = "模型自评")
        assertTrue(self.contains(EvoViolation.GRADER_NOT_786))
        assertTrue(EvoGuard.violations(EvoFixtures.proposal(), graderWire = GraderAuthority.NARRATIVE_786.wire).isEmpty())
        assertEquals(listOf(EvoEvalFail.NO_PROOF), EvoEvalGate.failures(null))
    }

    @Test
    fun `改前改后必须同一真值集且不回退`() {
        val same = EvoFixtures.proof()
        assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, EvoEvalGate.verdict(same))
        assertTrue("分数完全相等不再通过", EvoEvalGate.failures(same).contains(EvoEvalFail.NO_ACTUAL_IMPROVEMENT))
        assertFalse(EvoEvalGate.passed(same))
        val improved = EvoFixtures.improvedProof()
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, EvoEvalGate.verdict(improved))
        assertTrue(EvoEvalGate.passed(improved))
        val hallUp = EvoFixtures.proof(baseAcc = 100, baseHall = 0, candAcc = 100, candHall = 1)
        assertTrue(EvoEvalGate.failures(hallUp).contains(EvoEvalFail.HALLUCINATION_REGRESSION))
        val accDown = EvoFixtures.proof(baseAcc = 100, baseHall = 0, candAcc = 99, candHall = 0)
        assertTrue(EvoEvalGate.failures(accDown).contains(EvoEvalFail.ACCURACY_REGRESSION))
        val otherSha = "b".repeat(64)
        val otherJson = "{" +
            "\"schema\":\"narrative-eval-report/1\",\"input\":{\"valid\":100}," +
            "\"truth\":{\"total\":100,\"sha256\":\"$otherSha\",\"counts\":{\"支持\":40,\"矛盾\":42,\"未知\":18}}," +
            "\"metrics\":{\"overall_accuracy\":{\"numerator\":100,\"denominator\":100,\"rate\":1.0}," +
            "\"hallucination_rate\":{\"numerator\":0,\"denominator\":18,\"rate\":0.0}}}"
        val other = Narrative786Score.parseReport(otherJson, otherSha)!!
        val cross = EvoEvalProof(EvoFixtures.score(), other)
        assertTrue(EvoEvalGate.failures(cross).contains(EvoEvalFail.TRUTH_SHA_MISMATCH))
        assertFalse(EvoEvalGate.passed(cross))
    }
}