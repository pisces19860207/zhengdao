// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十四批 · 776 提案 ID 唯一性返修（EvoLedger 查重 fail-closed）：
// 三态「确认存在／确认不存在／无法确认」；读盘失败与坏行一律无法确认，submit 明确拒收不写盘；
// 1463 正常去重、新 ID 可走、1511 读三态不回归；旧 Boolean 只读口 fail-closed 兼容。
package com.example.zhengdao.baopu.loop.evo

import com.example.zhengdao.baopu.state.simulate.EvoProposalReadPort
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EvoDedupeFailClosedTest {

    private val dirs = mutableListOf<File>()
    private val now = 1_700_000_000_000L

    private fun ws(): File = Files.createTempDirectory("evo-1484-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun src(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText(Charsets.UTF_8)
            dir = dir.parentFile
        }
        error("找不到源码：$rel")
    }

    private fun flat(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun rows(root: File, name: String): List<String> {
        val f = EvoLedger(root).file(name)
        return if (f.isFile) f.readLines(Charsets.UTF_8).filter { it.isNotBlank() } else emptyList()
    }

    private fun snapshot(root: File): Map<String, List<String>> = mapOf(
        EvoFiles.PROPOSALS to rows(root, EvoFiles.PROPOSALS),
        EvoFiles.REVIEWS to rows(root, EvoFiles.REVIEWS),
        EvoFiles.APPROVALS to rows(root, EvoFiles.APPROVALS),
        EvoFiles.EFFECTIVE to rows(root, EvoFiles.EFFECTIVE),
    )

    private fun submitWith(root: File, id: String, ledger: EvoLedger = EvoLedger(root)): EvoSubmitResult =
        EvoService.submit(
            root, EvoFixtures.proposal(id = id), ChancellorVote.APPROVE, ChancellorVote.APPROVE,
            listOf("ce1"), now, ledger,
        )

    private fun assertUnreadableRejected(result: EvoSubmitResult, detailKeyword: String) {
        assertEquals("无法确认必须拒绝提交，不得报已落盘/待批", EvoProposalStatus.UNSAVED, result.status)
        assertEquals(EvoSubmitFail.LEDGER_UNREADABLE, result.fail)
        assertTrue("失败码须有可重试说明", result.fail!!.cn.contains("无法确认"))
        assertTrue("须透出读失败定位：$detailKeyword", result.failDetail!!.contains(detailKeyword))
        assertNull("双审前即拒收，没有双审结论", result.review)
        assertTrue(result.violations.isEmpty() && result.escalations.isEmpty())
        assertEquals(0, result.surfaced)
    }

    /** 真 I/O 故障注入：用同名目录顶替提案账，读字节必失败（跨平台稳定，仿 1511）。 */
    private fun breakProposals(root: File): File {
        val p = EvoLedger(root).file(EvoFiles.PROPOSALS)
        assertTrue("提案账应存在", p.isFile)
        assertTrue(p.delete())
        assertTrue(p.mkdir())
        return p
    }

    @Test
    fun `R1_三态判定_source_与账实三态一致`() {
        assertEquals(
            listOf("EXISTS", "ABSENT", "UNKNOWN"),
            EvoProposalIdVerdict.entries.map { it.name },
        )
        val root = ws()
        val path = root.absolutePath
        // 提案账文件不存在：确认不存在（不是读失败）
        assertEquals(EvoProposalIdCheck(EvoProposalIdVerdict.ABSENT), EvoLedger(root).proposalIdCheck("p-new"))
        assertEquals(EvoProposalIdVerdict.ABSENT, EvoGovernance.proposalIdCheck(path, "p-new").verdict)
        assertFalse(EvoGovernance.proposalIdTaken(path, "p-new"))
        assertFalse(EvoProposalReadPort.taken(path, "p-new"))

        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-new").status)
        assertEquals(EvoProposalIdCheck(EvoProposalIdVerdict.EXISTS), EvoLedger(root).proposalIdCheck("p-new"))
        assertEquals(EvoProposalIdVerdict.EXISTS, EvoGovernance.proposalIdCheck(path, "p-new").verdict)
        assertTrue(EvoGovernance.proposalIdTaken(path, "p-new"))
        assertEquals(EvoProposalIdVerdict.UNKNOWN, EvoGovernance.proposalIdCheck(null, "p-new").verdict)
        assertEquals(EvoProposalIdVerdict.UNKNOWN, EvoGovernance.proposalIdCheck(path, " ").verdict)
        assertFalse("1463 兼容哨兵：无路径/空 ID 不造默认占用", EvoGovernance.proposalIdTaken(null, "p-new"))

        val service = flat(
            src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt")
                .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n"),
        )
        assertTrue(
            "兼容口不得以 getOrDefault(false) 吞读失败",
            !service.contains("EvoGovernance.proposalIdTaken") || !service.contains("getOrDefault(false)"),
        )
        assertTrue(
            "兼容口只在确认不存在时返回 false",
            service.contains("return proposalIdCheck(rootPath, proposalId).verdict != EvoProposalIdVerdict.ABSENT"),
        )
    }

    @Test
    fun `R2_读盘闸false_归类无法确认且submit明确拒收不写盘`() {
        val root = ws()
        val broken = AtomicBoolean(true)
        val ledger = EvoLedger(root, readGate = { name -> name != EvoFiles.PROPOSALS || !broken.get() })

        val check = ledger.proposalIdCheck("p-gate")
        assertEquals(EvoProposalIdVerdict.UNKNOWN, check.verdict)
        assertTrue("须带可定位原因：${check.reason}", check.reason!!.contains("读盘闸模拟失败"))

        val before = snapshot(root)
        val r = submitWith(root, "p-gate", ledger)
        assertUnreadableRejected(r, "读盘闸模拟失败")
        assertEquals("一行都不许写", before, snapshot(root))
        assertFalse("不许新建提案账", EvoLedger(root).file(EvoFiles.PROPOSALS).exists())

        broken.set(false)
        assertEquals(EvoProposalIdVerdict.ABSENT, ledger.proposalIdCheck("p-gate").verdict)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-gate", ledger).status)
        assertEquals(1, rows(root, EvoFiles.PROPOSALS).size)
    }

    @Test
    fun `R2_文件存在但不可读_真IO失败submit与中性口均fail_closed`() {
        val root = ws()
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-io").status)
        val goodLine = rows(root, EvoFiles.PROPOSALS).single()
        val otherBefore = snapshot(root).filterKeys { it != EvoFiles.PROPOSALS }
        val blocked = breakProposals(root)

        val check = EvoLedger(root).proposalIdCheck("p-new")
        assertEquals(EvoProposalIdVerdict.UNKNOWN, check.verdict)
        assertTrue("须指出不是普通文件：${check.reason}", check.reason!!.contains("不是普通文件"))
        assertEquals(EvoProposalIdVerdict.UNKNOWN, EvoGovernance.proposalIdCheck(root.path, "p-new").verdict)
        assertTrue("旧 Boolean 口 fail-closed，不得把读失败报成未占用", EvoGovernance.proposalIdTaken(root.path, "p-new"))
        assertTrue(EvoProposalReadPort.taken(root.path, "p-new"))
        assertTrue(WorldModel.evoProposalIdTaken(root.path, "p-new"))
        assertTrue(SimStep.evoProposalIdTaken(root.path, "p-new"))
        assertEquals(EvoProposalIdVerdict.UNKNOWN, EvoProposalReadPort.check(root.path, "p-new").verdict)

        val r = submitWith(root, "p-new")
        assertUnreadableRejected(r, "不是普通文件")
        assertEquals("其余三本账不许新增行", otherBefore, snapshot(root).filterKeys { it != EvoFiles.PROPOSALS })

        assertTrue("解除故障", blocked.delete())
        EvoLedger(root).file(EvoFiles.PROPOSALS).writeText(goodLine + "\n", Charsets.UTF_8)
        assertEquals("提案账不许被拒收路径追加任何行", listOf(goodLine), rows(root, EvoFiles.PROPOSALS))
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-new").status)
    }

    @Test
    fun `R2_坏行_归类无法确认且submit不写盘不吞错`() {
        val root = ws()
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-good").status)
        val f = EvoLedger(root).file(EvoFiles.PROPOSALS)
        val good = f.readLines(Charsets.UTF_8).single()
        val brokenLines = listOf(good, "{\"id\":\"broken\"", "{\"id\":\"cut\",")
        f.writeText(brokenLines.joinToString("\n") + "\n", Charsets.UTF_8)
        val before = snapshot(root)

        val proposals = EvoLedger(root).proposalsResult()
        assertTrue("1511 坏行仍 Malformed", proposals is EvoReadResult.Malformed)
        assertEquals(2, (proposals as EvoReadResult.Malformed).badLines)
        val check = EvoLedger(root).proposalIdCheck("p-new")
        assertEquals(EvoProposalIdVerdict.UNKNOWN, check.verdict)
        assertTrue("坏行原因须含坏行计数：${check.reason}", check.reason!!.contains("2 行"))
        assertEquals(EvoProposalIdVerdict.UNKNOWN, EvoGovernance.proposalIdCheck(root.path, "p-new").verdict)
        assertTrue("旧 Boolean 口 fail-closed", EvoGovernance.proposalIdTaken(root.path, "p-new"))
        assertTrue(WorldModel.evoProposalIdTaken(root.path, "p-new"))

        val r = submitWith(root, "p-new")
        assertUnreadableRejected(r, "2 行")
        assertEquals("拒收不写盘，坏行原样保留", before, snapshot(root))

        f.writeText(good + "\n", Charsets.UTF_8)
        assertEquals(EvoProposalIdVerdict.ABSENT, EvoLedger(root).proposalIdCheck("p-new").verdict)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-new").status)
        val dup = submitWith(root, "p-good")
        assertEquals("1463 正常去重不回归", EvoSubmitFail.DUPLICATE_ID, dup.fail)
        assertEquals(EvoProposalStatus.DUPLICATE, dup.status)
        assertNull(dup.failDetail)
    }

    @Test
    fun `R3_不存在含提案账不存在_可正常提交且正常去重`() {
        val root = ws()
        assertFalse(EvoLedger(root).file(EvoFiles.PROPOSALS).exists())
        assertEquals(EvoProposalIdVerdict.ABSENT, EvoLedger(root).proposalIdCheck("p-first").verdict)
        assertFalse(EvoGovernance.proposalIdTaken(root.absolutePath, "p-first"))

        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-first").status)
        assertEquals(1, rows(root, EvoFiles.PROPOSALS).size)
        assertEquals(1, rows(root, EvoFiles.REVIEWS).size)
        val dup = submitWith(root, "p-first")
        assertEquals(EvoProposalStatus.DUPLICATE, dup.status)
        assertEquals(EvoSubmitFail.DUPLICATE_ID, dup.fail)
        assertEquals(1, rows(root, EvoFiles.PROPOSALS).size)
        assertEquals(EvoProposalStatus.PENDING_HUMAN, submitWith(root, "p-second").status)
    }

    @Test
    fun `R5_硬规七_三态新增顶层声明全internal`() {
        assertTrue("EvoSubmitFail 可解释失败原因", EvoSubmitFail.LEDGER_UNREADABLE.cn.isNotBlank())
        val service = flat(
            src("app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt")
                .lines().filterNot { it.trim().startsWith("//") }.joinToString("\n"),
        )
        assertTrue("failDetail 带默认值，旧构造调用兼容", service.contains("val failDetail: String? = null"))
        val declRe = Regex(
            "^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b",
        )
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoLedger.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/evo/EvoService.kt",
            "app/src/main/java/com/example/zhengdao/baopu/state/simulate/EvoProposalReadPort.kt",
        ).forEach { rel ->
            val text = src(rel)
            val bad = text.lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    declRe.containsMatchIn(line) && !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$rel 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        }
        assertNotNull(EvoProposalIdCheck(EvoProposalIdVerdict.UNKNOWN, "原因").reason)
    }
}
