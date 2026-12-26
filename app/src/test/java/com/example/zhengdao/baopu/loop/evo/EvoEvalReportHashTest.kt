// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零八批 · 自进化评测报告文件 SHA-256 绑定测试（真生产者 → 真报告 → 真消费端）：
// 真跑 tools/evo-eval-report.py 产出 786改前/改后.json＋v2 收据（两份报告原始字节 SHA-256）；
// 消费端 EvoEvalContract.verifyDetailed 按实际文件 bytes 重算复核：
// · 原样通过；改准确率/幻觉率字段（保留 input/truth SHA 不变）必须失败；
// · 只改一个字节必须失败；baseline／candidate 任一份被改都抓；
// · 报告缺失／读失败明确失败；旧 v1 收据缺报告 SHA 一律拒收且不产新提案。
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

internal class EvoEvalReportHashTest {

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

    private fun items(): List<JSONObject> =
        File(repoRoot(), "docs/evals/narrative/items.jsonl").readLines()
            .filter { it.isNotBlank() }.map { JSONObject(it) }

    /** 改前：一条「支持」答成「矛盾」（准确率 99%）；改后：全对（100%、幻觉 0）⇒ 可过闸的两臂。 */
    private fun writePred(file: File, variant: String) {
        var flipped = false
        val text = items().joinToString("\n") { item ->
            val truth = item.getString("verdict")
            val verdict = when {
                variant == "base" && truth == "支持" && !flipped -> {
                    flipped = true
                    "矛盾"
                }
                else -> truth
            }
            JSONObject().put("id", item.getString("id")).put("verdict", verdict).toString()
        }
        file.writeText(text + "\n", Charsets.UTF_8)
    }

    /** 走真生产者（真跑 786 grade.py 两次）落盘三件套到 ws/记忆/智能闭环。 */
    private fun produce786(root: File) {
        val py = python()
        assumeTrue("本机无 python3/python，跳过真跑 786 判分器", py != null)
        val tmp = Files.createTempDirectory("evo-1508-pred-").toFile()
        try {
            val base = File(tmp, "base.jsonl").also { writePred(it, "base") }
            val cand = File(tmp, "cand.jsonl").also { writePred(it, "cand") }
            val proc = ProcessBuilder(
                py!!, File(repoRoot(), "tools/evo-eval-report.py").absolutePath,
                "--ws", root.absolutePath,
                "--base-pred", base.absolutePath, "--cand-pred", cand.absolutePath,
                "--from-value", "0.20", "--now-ms", NOW.toString(),
            ).directory(repoRoot()).redirectErrorStream(true).start()
            val out = proc.inputStream.readBytes().toString(Charsets.UTF_8)
            assertEquals("786 生产者失败：$out", 0, proc.waitFor())
        } finally {
            tmp.deleteRecursively()
        }
        assertTrue("收据应落盘", File(EvoLedger(root).dir, EvoEvalContract.RECEIPT).isFile)
    }

    private fun fresh(): File {
        val ws = Files.createTempDirectory("evo-1508-ws-").toFile().also { dirs += it }
        val tpl = template ?: throw AssertionError("模板未生成")
        File(tpl, "记忆").copyRecursively(File(ws, "记忆"), overwrite = true)
        return ws
    }

    private fun dir(root: File): File = EvoLedger(root).dir

    private fun verify(root: File, nowMs: Long = NOW): EvoVerifyResult =
        EvoEvalContract.verifyDetailed(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, nowMs)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** 只改指标块里的 numerator/rate（保持 JSON 其余字节、input.sha256、truth.sha256 原样）。 */
    private fun tamperMetric(file: File, metric: String, newNumerator: Int, newRate: String) {
        val text = file.readText(Charsets.UTF_8)
        val pattern = Regex(
            "(\"" + Regex.escape(metric) +
                "\": \\{\\s*\"numerator\": )\\d+(,\\s*\"denominator\": \\d+,\\s*\"rate\": )[0-9.]+",
        )
        assertEquals("$metric 指标块应唯一", 1, pattern.findAll(text).count())
        val out = pattern.replace(text) { m -> m.groupValues[1] + newNumerator + m.groupValues[2] + newRate }
        assertTrue("篡改必须改变报告字节", out != text)
        file.writeText(out, Charsets.UTF_8)
        assertNotNull(
            "篡改后报告必须仍是合法 narrative-eval-report/1（证明只靠解析抓不住）",
            Narrative786Score.parseReport(out, EvoTruth786.PINNED_SHA256),
        )
    }

    private fun assertInputAndTruthUnchanged(file: File, root: File) {
        val received = JSONObject(File(dir(root), EvoEvalContract.RECEIPT).readText(Charsets.UTF_8))
        val tampered = JSONObject(file.readText(Charsets.UTF_8))
        val which = if (file.name == EvoEvalContract.BASELINE_REPORT) "baseline" else "candidate"
        assertEquals(received.getString("${which}InputSha256"), tampered.getJSONObject("input").getString("sha256"))
        assertTrue(
            "真值 SHA 必须原样保留",
            EvoTruth786.matches(tampered.getJSONObject("truth").getString("sha256"), EvoTruth786.PINNED_SHA256),
        )
    }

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

    private fun productsOf(root: File): File =
        MemoryLayout.productsDir(root).also { it.mkdirs() }.also { OpinionWiring.installConflictProducts { it } }

    // ── R1：报告 SHA 进收据；消费端按实际报告 bytes 复核；原样通过 ──────────

    @Test
    fun `R1_收据记录两份报告文件SHA_消费端按字节复核原样通过且真链可走`() {
        val root = fresh()
        val d = dir(root)
        val baseFile = File(d, EvoEvalContract.BASELINE_REPORT)
        val candFile = File(d, EvoEvalContract.CANDIDATE_REPORT)
        val baseSha = sha256(baseFile.readBytes())
        val candSha = sha256(candFile.readBytes())
        val r = JSONObject(File(d, EvoEvalContract.RECEIPT).readText(Charsets.UTF_8))
        assertEquals("收据版本应为 v2", 2, r.getInt("v"))
        assertEquals("改前报告文件 SHA 必须进收据", baseSha, r.getString("baselineReportSha256"))
        assertEquals("改后报告文件 SHA 必须进收据", candSha, r.getString("candidateReportSha256"))
        assertTrue("两臂报告字节不能相同", baseSha != candSha)

        val receipt = EvoEvalReceipt.read(File(d, EvoEvalContract.RECEIPT))
        assertNotNull("v2 收据应可读", receipt)
        assertEquals(baseSha, receipt!!.baselineReportSha256)
        assertEquals(candSha, receipt.candidateReportSha256)

        val res = verify(root)
        assertTrue("原样报告应通过：${res.fail} ${res.detail}", res.ok)
        assertNotNull(EvoEvalContract.verify(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
        assertEquals(0.99, res.verified!!.proof.baseline.accuracy, 1e-9)
        assertEquals(1.0, res.verified!!.proof.candidate.accuracy, 1e-9)

        // 真生产链正例：同一份 v2 收据仍能走通 settle → 自动提案（只进人批，不自动批准）
        productsOf(root)
        seedRealUnknown(root)
        LoopService.settle(root, NOW, 42L)
        val pending = EvoLedger(root).proposals().filter { it.status == EvoProposalStatus.PENDING_HUMAN }
        assertEquals("有效 v2 收据应产出 1 件待批提案", 1, pending.size)
        assertTrue("人批账仍空", EvoLedger(root).approvals().isEmpty())
    }

    // ── R2：篡改报告指标/字节必须失败 ───────────────────────────────────────

    @Test
    fun `R2_改准确率字段_保留输入SHA与真值SHA不变_必须失败`() {
        val root = fresh()
        val file = File(dir(root), EvoEvalContract.BASELINE_REPORT)
        tamperMetric(file, "overall_accuracy", 100, "1.0") // 99% → 100%，分母/rate 自洽
        assertInputAndTruthUnchanged(file, root)
        val res = verify(root)
        assertFalse("改准确率必须失败", res.ok)
        assertEquals(EvoVerifyFail.REPORT_SHA_MISMATCH, res.fail)
        assertNull(EvoEvalContract.verify(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
    }

    @Test
    fun `R2_改幻觉率字段_candidate被改也抓`() {
        val root = fresh()
        val file = File(dir(root), EvoEvalContract.CANDIDATE_REPORT)
        tamperMetric(file, "hallucination_rate", 1, "0.0556") // 幻觉 0 → 1/18，自洽可解析
        assertInputAndTruthUnchanged(file, root)
        val res = verify(root)
        assertFalse("改后报告被改必须失败", res.ok)
        assertEquals(EvoVerifyFail.REPORT_SHA_MISMATCH, res.fail)
        assertNull(EvoEvalContract.verify(EvoLedger(root), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
    }

    @Test
    fun `R2_只改一个字节_baseline与candidate任一份都失败`() {
        val baseRoot = fresh()
        val baseFile = File(dir(baseRoot), EvoEvalContract.BASELINE_REPORT)
        baseFile.appendBytes(byteArrayOf(0x20)) // 末尾多一个空格：JSON 语义不变、字节变了
        assertNotNull(Narrative786Score.parseReport(baseFile.readText(Charsets.UTF_8), EvoTruth786.PINNED_SHA256))
        val baseRes = verify(baseRoot)
        assertEquals("改前只改 1 字节也必须抓到", EvoVerifyFail.REPORT_SHA_MISMATCH, baseRes.fail)

        val candRoot = fresh()
        val candFile = File(dir(candRoot), EvoEvalContract.CANDIDATE_REPORT)
        val bytes = candFile.readBytes()
        bytes[0] = (bytes[0].toInt() xor 0x01).toByte() // 首字节翻一位
        candFile.writeBytes(bytes)
        val candRes = verify(candRoot)
        assertEquals("改后只改 1 字节也必须抓到", EvoVerifyFail.REPORT_SHA_MISMATCH, candRes.fail)
    }

    // ── 缺失／读失败／旧格式：明确失败，不降级通过 ──────────────────────────

    @Test
    fun `R2_报告缺失或读失败_明确失败不降级`() {
        val missingBase = fresh()
        assertTrue(File(dir(missingBase), EvoEvalContract.BASELINE_REPORT).delete())
        val r1 = verify(missingBase)
        assertFalse(r1.ok)
        assertEquals(EvoVerifyFail.REPORT_MISSING, r1.fail)
        assertTrue(r1.detail, r1.detail.contains("改前"))

        val missingCand = fresh()
        assertTrue(File(dir(missingCand), EvoEvalContract.CANDIDATE_REPORT).delete())
        val r2 = verify(missingCand)
        assertFalse(r2.ok)
        assertEquals(EvoVerifyFail.REPORT_MISSING, r2.fail)
        assertTrue(r2.detail, r2.detail.contains("改后"))

        val unreadable = fresh()
        val cand = File(dir(unreadable), EvoEvalContract.CANDIDATE_REPORT)
        assertTrue(cand.delete())
        assertTrue("用同名目录模拟读失败（读取文件字节必抛 IOException）", cand.mkdir())
        val r3 = verify(unreadable)
        assertFalse("读失败不得降级通过", r3.ok)
        assertEquals(EvoVerifyFail.REPORT_UNREADABLE, r3.fail)
        assertNull(EvoEvalContract.verify(EvoLedger(unreadable), EvoParamKey.UNKNOWN_RATIO_LIMIT, 0.20, NOW))
    }

    @Test
    fun `R3_旧v1收据缺报告SHA一律拒收_且不产生新提案`() {
        val legacy = fresh()
        val receiptFile = File(dir(legacy), EvoEvalContract.RECEIPT)
        val v1 = JSONObject(receiptFile.readText(Charsets.UTF_8))
            .put("v", 1)
            .apply {
                remove("baselineReportSha256")
                remove("candidateReportSha256")
            }
        receiptFile.writeText(v1.toString(2) + "\n", Charsets.UTF_8)
        assertNull("旧 v1 收据（缺报告 SHA）read 必须返回 null", EvoEvalReceipt.read(receiptFile))
        assertEquals(EvoVerifyFail.NO_RECEIPT, verify(legacy).fail)

        val missingField = fresh()
        val v2Missing = File(dir(missingField), EvoEvalContract.RECEIPT)
        val obj = JSONObject(v2Missing.readText(Charsets.UTF_8)).apply { remove("candidateReportSha256") }
        v2Missing.writeText(obj.toString(2) + "\n", Charsets.UTF_8)
        assertNull("v2 缺任一报告 SHA 字段也必须拒收", EvoEvalReceipt.read(v2Missing))

        // 端到端：旧格式收据 + 真 UNKNOWN 越阈 + 收工结算 ⇒ 不得产生任何提案
        productsOf(legacy)
        seedRealUnknown(legacy)
        LoopService.settle(legacy, NOW, 42L)
        assertTrue("旧 v1 收据不得产生新提案", EvoLedger(legacy).proposals().isEmpty())

        // 端到端：v2 收据 + 报告指标被单方面改（输入/真值 SHA 不变）⇒ 同样不得产生新提案
        val tampered = fresh()
        val report = File(dir(tampered), EvoEvalContract.BASELINE_REPORT)
        tamperMetric(report, "overall_accuracy", 100, "1.0")
        productsOf(tampered)
        seedRealUnknown(tampered)
        LoopService.settle(tampered, NOW, 42L)
        assertTrue("报告被改写后不得产生新提案", EvoLedger(tampered).proposals().isEmpty())
    }

    companion object {
        const val NOW = 1_700_000_000_000L
        private var template: File? = null

        @JvmStatic
        @BeforeClass
        fun produceTemplate() {
            val tpl = Files.createTempDirectory("evo-1508-template-").toFile()
            val inst = EvoEvalReportHashTest()
            try {
                inst.produce786(tpl)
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