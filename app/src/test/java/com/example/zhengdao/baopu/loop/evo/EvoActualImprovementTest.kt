// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零九批 · 自进化评测「实际改善」三态＋显式最小改善幅度门槛测试：
// R1 三态与阈值（整数分子、边界、非法配置明确拒绝）；
// R2 只「预测字节不同」无收益不过关（真 grade.py 等价写法 + 消费端 SHA 链完整仍拒）；
// R3 1508 收据 v2 SHA 校验链、原 Evo 双审/人批路径不回归。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.baopu.agent.OpinionWiring
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopRecord
import com.example.zhengdao.baopu.loop.LoopService
import com.example.zhengdao.baopu.loop.LoopStatus
import com.example.zhengdao.baopu.loop.SchemaTerm
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test

internal class EvoActualImprovementTest {

    private val dirs = mutableListOf<File>()

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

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

    private fun runPy(script: File, vararg args: String): Pair<Int, String> {
        val py = python()
        assumeTrue("本机无 python3/python，跳过真跑 786", py != null)
        val p = ProcessBuilder(listOf(py!!, script.absolutePath) + args)
            .directory(repoRoot()).redirectErrorStream(true).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        return p.waitFor() to out
    }

    private fun items(): List<JSONObject> =
        File(repoRoot(), "docs/evals/narrative/items.jsonl").readLines()
            .filter { it.isNotBlank() }.map { JSONObject(it) }

    /**
     * 造真实预测：
     * · base      = 把一条「支持」答成「矛盾」⇒ accuracy 99/100、hall 0/18；
     * · cand      = 全对 ⇒ 100/100、hall 0/18（较 base 达到 +1 条最小改善幅度）；
     * · equiv     = 与 base 完全同判、但用 accept 等价写法＋不同 JSON 键序 ⇒ 字节不同、分数完全等价；
     * · degraded  = 把「未知」全答成「支持」⇒ 幻觉 18/18、准确率 40/100（退步）。
     */
    private fun writePred(file: File, variant: String) {
        var flipped = false
        val text = items().joinToString("\n") { item ->
            val truth = item.getString("verdict")
            val verdict = when {
                variant == "degraded" && truth == "未知" -> "支持"
                variant == "base" || variant == "equiv" -> {
                    if (truth == "支持" && !flipped) {
                        flipped = true
                        "矛盾"
                    } else {
                        truth
                    }
                }
                else -> truth
            }
            val outVerdict = if (variant == "equiv") {
                // 按**实际判定**取该档的等价写法（不能用真值条目的 accept，否则翻错的那条会被改回正确）
                when (verdict) {
                    "支持" -> "一致"
                    "矛盾" -> "冲突"
                    else -> "UNKNOWN"
                }
            } else {
                verdict
            }
            if (variant == "equiv") {
                "{\"verdict\": \"$outVerdict\", \"id\": \"${item.getString("id")}\"}   "
            } else {
                JSONObject().put("id", item.getString("id")).put("verdict", verdict).toString()
            }
        }
        file.writeText(text + "\n", Charsets.UTF_8)
    }

    private fun sha256(file: File): String =
        MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    /** 真生产者 tools/evo-eval-report.py：返回退出码与输出（不吞失败）。 */
    private fun produce786(root: File, baseVariant: String = "base", candVariant: String = "cand"): Pair<Int, String> {
        val tmp = Files.createTempDirectory("evo-1509-pred-").toFile()
        try {
            val base = File(tmp, "base.jsonl").also { writePred(it, baseVariant) }
            val cand = File(tmp, "cand.jsonl").also { writePred(it, candVariant) }
            return runPy(
                File(repoRoot(), "tools/evo-eval-report.py"),
                "--ws", root.absolutePath,
                "--base-pred", base.absolutePath, "--cand-pred", cand.absolutePath,
                "--from-value", "0.20", "--now-ms", NOW.toString(),
            )
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** 直接真跑 786 grade.py 产出一份报告原件（用于消费端独立复核）。 */
    private fun grade786(pred: File, outDir: File) {
        val (rc, out) = runPy(File(repoRoot(), "docs/evals/narrative/grader/grade.py"),
            "--pred", pred.absolutePath, "--out-dir", outDir.absolutePath)
        assertEquals("grade.py 真跑失败：$out", 0, rc)
    }

    private fun fresh(): File {
        val ws = Files.createTempDirectory("evo-1509-ws-").toFile().also { dirs += it }
        val tpl = template ?: throw AssertionError("模板未生成")
        File(tpl, "记忆").copyRecursively(File(ws, "记忆"), overwrite = true)
        return ws
    }

    private fun dir(root: File): File = EvoLedger(root).dir

    private fun verify(root: File, nowMs: Long = NOW): EvoVerifyResult =
        EvoEvalContract.verifyDetailed(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, nowMs)

    private fun seedRealUnknown(root: File, count: Int = 5) {
        for (i in 1..count) {
            val rec = LoopRecord(
                id = "cand-$i",
                term = SchemaTerm.ATTRIBUTE,
                subject = "场景",
                predicate = "属性$i",
                value = "待审$i",
                time = BItemp(NOW + i, NOW + i),
                status = LoopStatus.UNKNOWN,
            )
            assertTrue(LoopService.propose(root, rec) is com.example.zhengdao.baopu.loop.RecordWrite.Admitted)
        }
    }

    private fun productsOf(root: File) {
        MemoryLayout.productsDir(root).also { it.mkdirs() }.also { OpinionWiring.installConflictProducts { it } }
    }

    private fun scoreJson(accNum: Int, hallNum: Int, accRate: String = "", hallRate: String = ""): String =
        "{" +
            "\"schema\":\"narrative-eval-report/1\"," +
            "\"input\":{\"valid\":100}," +
            "\"truth\":{\"total\":100,\"sha256\":\"${EvoFixtures.SHA}\",\"counts\":{\"支持\":40,\"矛盾\":42,\"未知\":18}}," +
            "\"metrics\":{" +
            "\"overall_accuracy\":{\"numerator\":$accNum,\"denominator\":100,\"rate\":${accRate.ifEmpty { (accNum / 100.0).toString() }}}," +
            "\"hallucination_rate\":{\"numerator\":$hallNum,\"denominator\":18,\"rate\":${hallRate.ifEmpty { (hallNum / 18.0).toString() }}}" +
            "}}"

    private fun score(accNum: Int, hallNum: Int, accRate: String = "", hallRate: String = ""): Narrative786Score =
        Narrative786Score.parseReport(scoreJson(accNum, hallNum, accRate, hallRate))!!

    // ── R1：三态与显式最小改善幅度（整数分子、边界、非法门槛） ───────────────

    @Test
    fun `R1_三态按整数分子判定_分数相等与轻微浮动都是无改善`() {
        val t = EvoImprovementThreshold.DEFAULT
        assertEquals(0.01, t.minAccuracyGain, 1e-12)
        assertEquals(1.0 / 18.0, t.minHallucinationReduction, 1e-12)
        assertEquals(1, t.accuracySteps())
        assertEquals(1, t.hallucinationSteps())

        val equal = EvoEvalProof(score(99, 0), score(99, 0))
        assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, EvoEvalGate.verdict(equal, t))
        assertTrue(EvoEvalGate.failures(equal, t).contains(EvoEvalFail.NO_ACTUAL_IMPROVEMENT))
        assertFalse(EvoEvalGate.passed(equal, t))

        // 轻微不确定浮动：rate 只漂 1e-6（786 报告舍入到 6 位），分子一格未动 ⇒ 无改善
        val drift = EvoEvalProof(score(99, 0, accRate = "0.99"), score(99, 0, accRate = "0.990001"))
        assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, EvoEvalGate.verdict(drift, t))
        assertTrue(EvoEvalGate.failures(drift, t).contains(EvoEvalFail.NO_ACTUAL_IMPROVEMENT))
        assertFalse(EvoEvalGate.passed(drift, t))

        // 恰好达到最小改善：accuracy +1/100 或 hallucination -1/18
        val accOne = EvoEvalProof(score(99, 0), score(100, 0))
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, EvoEvalGate.verdict(accOne, t))
        assertTrue(EvoEvalGate.passed(accOne, t))
        val hallOne = EvoEvalProof(score(99, 1), score(99, 0))
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, EvoEvalGate.verdict(hallOne, t))
        assertTrue(EvoEvalGate.passed(hallOne, t))

        // 退步：准确率降、幻觉升、或「准确率升但幻觉升」（红线优先）
        val accDown = EvoEvalProof(score(100, 0), score(99, 0))
        assertEquals(EvoEvalVerdict.REGRESSION, EvoEvalGate.verdict(accDown, t))
        assertTrue(EvoEvalGate.failures(accDown, t).contains(EvoEvalFail.ACCURACY_REGRESSION))
        val hallUp = EvoEvalProof(score(99, 0), score(100, 1))
        assertEquals(EvoEvalVerdict.REGRESSION, EvoEvalGate.verdict(hallUp, t))
        assertTrue(EvoEvalGate.failures(hallUp, t).contains(EvoEvalFail.HALLUCINATION_REGRESSION))
        assertEquals(EvoEvalVerdict.REGRESSION, EvoEvalGate.verdict(null, t))
    }

    @Test
    fun `R1_阈值边界与非法配置明确拒绝_不用浮点噪声当门槛`() {
        assertNull("默认门槛合法", EvoImprovementThreshold.validate(EvoImprovementThreshold.DEFAULT))
        assertNotNull("门槛缺失非法", EvoImprovementThreshold.validate(null))
        assertNotNull("1e-9 浮点噪声非法", EvoImprovementThreshold.validate(EvoImprovementThreshold(1e-9, 1e-9)))
        assertNotNull("未对齐 1/100 步进非法", EvoImprovementThreshold.validate(EvoImprovementThreshold(0.015, 1.0 / 18.0)))
        assertNotNull("非有限数非法", EvoImprovementThreshold.validate(EvoImprovementThreshold(Double.NaN, 1.0 / 18.0)))
        assertNotNull("0 门槛非法", EvoImprovementThreshold.validate(EvoImprovementThreshold(0.0, 1.0 / 18.0)))
        assertNotNull("超过 1 非法", EvoImprovementThreshold.validate(EvoImprovementThreshold(1.5, 1.0 / 18.0)))

        val stricter = EvoImprovementThreshold(0.02, 2.0 / 18.0)
        assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, EvoEvalGate.verdict(EvoEvalProof(score(99, 0), score(100, 0)), stricter))
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, EvoEvalGate.verdict(EvoEvalProof(score(98, 0), score(100, 0)), stricter))
        assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, EvoEvalGate.verdict(EvoEvalProof(score(99, 1), score(99, 0)), stricter))
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, EvoEvalGate.verdict(EvoEvalProof(score(99, 2), score(99, 0)), stricter))

        val bad = EvoImprovementThreshold(1e-9, 1.0 / 18.0)
        val proof = EvoEvalProof(score(99, 0), score(100, 0))
        assertEquals("门槛非法时达标分数也必须拒绝", EvoEvalVerdict.REGRESSION, EvoEvalGate.verdict(proof, bad))
        assertTrue(EvoEvalGate.failures(proof, bad).contains(EvoEvalFail.THRESHOLD_INVALID))
        assertFalse(EvoEvalGate.passed(proof, bad))
        assertTrue(EvoGuard.violations(EvoFixtures.proposal(evaluation = proof), threshold = bad)
            .contains(EvoViolation.EVAL_THRESHOLD_INVALID))
        assertTrue(EvoGuard.violations(EvoFixtures.proposal(evaluation = EvoEvalProof(score(99, 0), score(99, 0))))
            .contains(EvoViolation.EVAL_NO_IMPROVEMENT))
    }

    // ── R2：只「不同」无收益不会过关（真 786 判分链） ────────────────────────

    @Test
    fun `R2_预测字节不同但评分等价_真生产者拒绝且不落任何文件`() {
        val root = Files.createTempDirectory("evo-1509-flat-").toFile().also { dirs += it }
        // base 与 equiv 判分完全等价（99/100、幻觉 0/18），但 accept 等价写法＋键序＋空格使字节 SHA 不同
        val tmp = Files.createTempDirectory("evo-1509-equiv-pred-").toFile()
        try {
            val base = File(tmp, "base.jsonl").also { writePred(it, "base") }
            val equiv = File(tmp, "equiv.jsonl").also { writePred(it, "equiv") }
            assertFalse("两臂预测字节必须不同", base.readBytes().contentEquals(equiv.readBytes()))
            assertFalse("两臂预测 SHA 必须不同", sha256(base) == sha256(equiv))
        } finally {
            tmp.deleteRecursively()
        }
        // 用 produce786 再真跑一次同口径（内部另造 base/equiv 两份预测）
        val (rc, out) = produce786(root, "base", "equiv")
        assertEquals("评分等价必须退出 1：$out", 1, rc)
        assertTrue("错误信息须点明无实际改善：$out", out.contains("无实际改善"))
        val d = EvoLedger(root).dir
        assertFalse("不得落改前报告", File(d, EvoEvalContract.BASELINE_REPORT).exists())
        assertFalse("不得落改后报告", File(d, EvoEvalContract.CANDIDATE_REPORT).exists())
        assertFalse("不得落收据", File(d, EvoEvalContract.RECEIPT).exists())
        assertFalse("不得落门槛", File(d, EvoEvalContract.THRESHOLD).exists())
        productsOf(root)
        seedRealUnknown(root)
        LoopService.settle(root, NOW, 42L)
        assertTrue("无改善零提案", EvoLedger(root).proposals().isEmpty())
    }

    @Test
    fun `R2_消费端SHA链完整但评分等价_判无改善零提案`() {
        val root = fresh()
        val tmp = Files.createTempDirectory("evo-1509-consume-flat-").toFile()
        try {
            val base = File(tmp, "base.jsonl").also { writePred(it, "base") }
            val equiv = File(tmp, "equiv.jsonl").also { writePred(it, "equiv") }
            val outBase = File(tmp, "out-base")
            val outEquiv = File(tmp, "out-equiv")
            grade786(base, outBase)
            grade786(equiv, outEquiv)
            val baseReport = File(outBase, "eval-report.json")
            val equivReport = File(outEquiv, "eval-report.json")
            assertFalse("两臂报告字节不同", baseReport.readBytes().contentEquals(equivReport.readBytes()))
            val baseScore = Narrative786Score.parseReportFile(baseReport, EvoTruth786.PINNED_SHA256)!!
            val equivScore = Narrative786Score.parseReportFile(equivReport, EvoTruth786.PINNED_SHA256)!!
            assertEquals(baseScore.accuracyNumerator, equivScore.accuracyNumerator)
            assertEquals(baseScore.hallucinationNumerator, equivScore.hallucinationNumerator)

            val d = dir(root)
            baseReport.copyTo(File(d, EvoEvalContract.BASELINE_REPORT), overwrite = true)
            equivReport.copyTo(File(d, EvoEvalContract.CANDIDATE_REPORT), overwrite = true)
            val receiptFile = File(d, EvoEvalContract.RECEIPT)
            val receipt = JSONObject(receiptFile.readText(Charsets.UTF_8))
                .put("baselineInputSha256", sha256(base))
                .put("candidateInputSha256", sha256(equiv))
                .put("baselineReportSha256", sha256(File(d, EvoEvalContract.BASELINE_REPORT)))
                .put("candidateReportSha256", sha256(File(d, EvoEvalContract.CANDIDATE_REPORT)))
            receiptFile.writeText(receipt.toString(2) + "\n", Charsets.UTF_8)

            // 1508 v2 字节 SHA 链确实通过，但 1509 三态必须拦下
            val res = verify(root)
            assertFalse("SHA 链应完整通过（${res.fail}）", res.fail in setOf(
                EvoVerifyFail.REPORT_SHA_MISMATCH, EvoVerifyFail.INPUT_SHA_MISMATCH, EvoVerifyFail.SAME_INPUT,
            ))
            assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, res.verdict)
            assertEquals(EvoVerifyFail.NO_ACTUAL_IMPROVEMENT, res.fail)
            assertFalse(res.ok)
            assertNull(EvoEvalContract.verify(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
            productsOf(root)
            seedRealUnknown(root)
            LoopService.settle(root, NOW, 42L)
            assertTrue("消费端判无改善 ⇒ 零提案", EvoLedger(root).proposals().isEmpty())
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun `R2_达到门槛进双审_退步VETO不进人批_配置抬高则无改善`() {
        val improved = fresh()
        assertEquals(EvoImprovementThreshold.DEFAULT.minAccuracyGain,
            JSONObject(File(dir(improved), EvoEvalContract.THRESHOLD).readText(Charsets.UTF_8))
                .getDouble("minAccuracyGain"), 1e-12)
        val ok = verify(improved)
        assertTrue("达到最小改善幅度应过闸：${ok.fail} ${ok.detail}", ok.ok)
        assertEquals(EvoEvalVerdict.ACTUAL_IMPROVEMENT, ok.verdict)
        productsOf(improved)
        seedRealUnknown(improved)
        LoopService.settle(improved, NOW, 42L)
        assertEquals(1, EvoLedger(improved).proposals().filter { it.status == EvoProposalStatus.PENDING_HUMAN }.size)
        assertTrue("人工批准前置不变", EvoLedger(improved).approvals().isEmpty())

        // 退步：真生产者落盘供审计，消费端判 REGRESSION，左相 VETO（不进人批、不生效）
        val reg = Files.createTempDirectory("evo-1509-reg-").toFile().also { dirs += it }
        val (regRc, regOut) = produce786(reg, "base", "degraded")
        assertEquals("退步仍落报告供审计：$regOut", 0, regRc)
        assertTrue("明确打印退步结论：$regOut", regOut.contains("REGRESSION"))
        val regRes = verify(reg)
        assertEquals(EvoEvalVerdict.REGRESSION, regRes.verdict)
        assertEquals(EvoVerifyFail.EVAL_REGRESSION, regRes.fail)
        assertNull(EvoEvalContract.verify(EvoLedger(reg), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
        productsOf(reg)
        seedRealUnknown(reg)
        LoopService.settle(reg, NOW, 42L)
        val proposals = EvoLedger(reg).proposals()
        assertTrue("退步须被拒绝（留 VETO 审计）", proposals.isNotEmpty())
        assertFalse("退步不得进人批", proposals.any { it.status == EvoProposalStatus.PENDING_HUMAN })
        assertEquals("退步被 EvoGuard 硬闸拒为 BLOCKED（不进人批、不生效）",
            EvoProposalStatus.BLOCKED, proposals.last().status)
        assertEquals(0.20, EvoService.effectiveValue(reg, EvoParamKey.UNKNOWN_RATIO_LIMIT), 1e-9)

        // 配置抬高到 0.02：同一份 +0.01 的改善变成无改善，零提案
        val stricter = fresh()
        val thr = File(dir(stricter), EvoEvalContract.THRESHOLD)
        thr.writeText(JSONObject(thr.readText(Charsets.UTF_8)).put("minAccuracyGain", 0.02).toString(2), Charsets.UTF_8)
        assertEquals(EvoEvalVerdict.NO_IMPROVEMENT, verify(stricter).verdict)
        productsOf(stricter)
        seedRealUnknown(stricter)
        LoopService.settle(stricter, NOW, 42L)
        assertTrue("门槛抬高后未达改善 ⇒ 零提案", EvoLedger(stricter).proposals().isEmpty())
    }

    @Test
    fun `R2_门槛配置缺失或非法明确拒绝且零提案`() {
        val cases = listOf(
            "MISSING" to EvoVerifyFail.THRESHOLD_MISSING,
            "NOISE" to EvoVerifyFail.THRESHOLD_INVALID,
            "UNALIGNED" to EvoVerifyFail.THRESHOLD_INVALID,
            "BAD_VERSION" to EvoVerifyFail.THRESHOLD_INVALID,
        )
        cases.forEach { (kind, expected) ->
            val root = fresh()
            val thr = File(dir(root), EvoEvalContract.THRESHOLD)
            when (kind) {
                "MISSING" -> assertTrue(thr.delete())
                "NOISE" -> thr.writeText(JSONObject(thr.readText(Charsets.UTF_8))
                    .put("minAccuracyGain", 1e-9).toString(2), Charsets.UTF_8)
                "UNALIGNED" -> thr.writeText(JSONObject(thr.readText(Charsets.UTF_8))
                    .put("minAccuracyGain", 0.015).toString(2), Charsets.UTF_8)
                "BAD_VERSION" -> thr.writeText(JSONObject(thr.readText(Charsets.UTF_8))
                    .put("v", 99).toString(2), Charsets.UTF_8)
            }
            assertEquals("$kind 门槛失败口径", expected, verify(root).fail)
            assertNull("$kind 不得过 verify", EvoEvalContract.verify(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
            productsOf(root)
            seedRealUnknown(root)
            LoopService.settle(root, NOW, 42L)
            assertTrue("$kind ⇒ 零提案", EvoLedger(root).proposals().isEmpty())
        }
    }

    // ── R3：1508 收据 v2 字节 SHA 校验链先于三态、不回归 ──────────────────────

    @Test
    fun `R3_报告字节被改仍先报SHA不符_不降级成三态通过`() {
        val root = fresh()
        val file = File(dir(root), EvoEvalContract.CANDIDATE_REPORT)
        file.appendBytes(byteArrayOf(0x20))
        val res = verify(root)
        assertEquals(EvoVerifyFail.REPORT_SHA_MISMATCH, res.fail)
        assertNull("SHA 链失败无三态结论", res.verdict)
        assertNull(res.proof)
        assertNull(EvoEvalContract.verify(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
        productsOf(root)
        seedRealUnknown(root)
        LoopService.settle(root, NOW, 42L)
        assertTrue("SHA 不符零提案", EvoLedger(root).proposals().isEmpty())
    }

    companion object {
        const val NOW = 1_700_000_000_000L
        private var template: File? = null

        @JvmStatic
        @BeforeClass
        fun produceTemplate() {
            val tpl = Files.createTempDirectory("evo-1509-template-").toFile()
            val inst = EvoActualImprovementTest()
            try {
                val (rc, out) = inst.produce786(tpl)
                assertEquals("模板生产者失败：$out", 0, rc)
                assertTrue("模板应落门槛配置", File(EvoLedger(tpl).dir, EvoEvalContract.THRESHOLD).isFile)
                template = tpl
            } catch (e: Throwable) {
                tpl.deleteRecursively()
                throw e
            }
        }

        @JvmStatic
        @AfterClass
        fun dropTemplate() {
            template?.deleteRecursively()
            template = null
        }
    }
}
