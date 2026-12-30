// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百二十五批 · Wish 转正凭据原子写与机器账/凭据对账收口（P2）行为测试。
// 真盘 IO（不 mock 核心判据）：凭据三态读（缺失/损坏/半写）、原子替换、崩溃注入矩阵、
// 机器账已有 PROMOTED 而凭据 machineDone=false 的幂等对账与受阻不提交。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.SkillAudit
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.agent.WishIOWiring
import com.example.zhengdao.baopu.cards.CitationMessages
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class WishPromoteCredentialDurabilityTest {

    private lateinit var workspace: File
    private lateinit var cacheRoot: File
    private lateinit var personaProj: File
    private lateinit var personaGlob: File
    private val allRoots = mutableListOf<File>()
    private var faultAt: ((String) -> Unit)? = null

    private val contentWish = "我想要一个能把想法变成微头条的流程"

    @Before
    fun setUp() {
        workspace = tempDir("zd-w1525-ws")
        cacheRoot = tempDir("zd-w1525-cache")
        personaProj = tempDir("zd-w1525-proj")
        personaGlob = tempDir("zd-w1525-glob")
        File(personaProj, "人设-本项目.md").writeText("## 语气\n- 短句，不铺陈\n", Charsets.UTF_8)
        allRoots.addAll(listOf(workspace, cacheRoot, personaProj, personaGlob))
        faultAt = null
    }

    @After
    fun tearDown() {
        allRoots.forEach { runCatching { it.deleteRecursively() } }
        allRoots.clear()
    }

    private fun tempDir(tag: String) = File.createTempFile(tag, "").let { it.delete(); it.mkdirs(); it }

    private fun ports() = WishIOWiring.ports(
        workspace = workspace,
        persona = PersonaFiles(projectRoot = personaProj, globalRoot = personaGlob),
        cacheRoot = cacheRoot,
        readSkillAsset = { name ->
            val rel = "src/main/assets/baopu/skills/$name/SKILL.md"
            val f = File(rel).let { if (it.isFile) it else File("app/$rel") }
            if (f.isFile) f.readText(Charsets.UTF_8) else null
        },
        stamp = { "20261229-010000" },
        citationMessages = CitationMessages(
            prefix = "依据：",
            emptyHint = "先读人设/知识库",
            ledgerHint = "台账只用于查重，不能当依据",
            badRefHint = "依据来源要写文件:行 或 URL+日期",
            danglingHint = "依据指向的条目不存在：%1\$s",
        ),
        faultAt = { stage -> faultAt?.invoke(stage) },
    )

    private fun pipeline(writeReceipt: ((WishPromoteReceipt) -> Boolean)? = null): WishPipeline =
        WishPipeline(
            workspaceRoot = workspace,
            ports = ports(),
            verifyPromote = { receipt -> WishIOWiring.verifyPromote(workspace, receipt) },
            writeReceipt = writeReceipt ?: { receipt -> WishPromoteTx.write(workspace, receipt) },
            clock = { 1_000_000L },
        )

    private fun seedOldBusinessLedger() {
        val dir = File(workspace, "产物").apply { mkdirs() }
        File(dir, "台账.md").writeText(
            "# 产物台账\n\n## 总览\n\n只追加不改旧行；打勾＝把 ☐ 改 ✔ 并补日期。\n\n" +
                "## 2026-11-06 批次（10:00 落盘）\n\n- ☐ 20261106_微头条_1_旧稿.md（300 字）\n",
            Charsets.UTF_8,
        )
    }

    private fun submitToGray(p: WishPipeline, text: String, product: WishProduct): String {
        val out = p.submit(text, product)
        assertTrue("许愿要出规格：$out", out is WishOutcome.AwaitingConfirmation)
        val wishId = (out as WishOutcome.AwaitingConfirmation).wishId
        val gray = p.confirm(wishId, out.spec.candidates.map { it.id })
        assertTrue("自检过要进灰度：$gray", gray is WishOutcome.InGray)
        return wishId
    }

    private fun useToThreshold(p: WishPipeline, wishId: String): WishOutcome {
        assertTrue("第二次使用仍在灰度", p.recordUse(wishId) is WishOutcome.InGray)
        return p.recordUse(wishId)
    }

    private fun receiptFile(wishId: String): File =
        WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId))

    private fun receiptOf(wishId: String): WishPromoteReceipt? =
        WishPromoteTx.read(workspace, WishPromoteTx.keyOf(wishId))

    private fun deliveredFiles(): List<File> =
        File(workspace, "产物").listFiles { f -> f.isFile && f.name.contains("_许愿_") }.orEmpty().toList()

    private fun businessLedger(): File = File(workspace, "产物/台账.md")

    private fun ledgerRowCount(file: File): Int {
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return 0
        return Regex("- ☐ \\d{8}_许愿_1_.+\\.md（\\d+ 字）").findAll(text).count()
    }

    private fun promotedCount(wishId: String): Int =
        WishLedger.readByWish(workspace, wishId).count { it.stage == WishStage.PROMOTED }

    private fun freezeMtime(f: File): Long {
        val ts = 1_300_000_000_000L
        assertTrue("能设置 mtime：${f.name}", f.setLastModified(ts))
        return f.lastModified()
    }

    // ── 1. 凭据原子写：写入中崩溃不截断旧凭据 ──────────────────────────────

    @Test
    fun `原子写_凭据写入中崩溃不截断旧凭据_成功写后清理陈旧临时文件`() {
        val key = WishPromoteTx.keyOf("w-atomic")
        val old = WishPromoteReceipt(
            key, "w-atomic", "CONTENT", "产物/20261229_许愿_1_原子写.md",
            formalDone = true, createdAtMs = 100L,
        )
        assertTrue(WishPromoteTx.write(workspace, old))
        val updated = old.copy(formalDone = false, ledgerDone = true, machineDone = true, note = "新")

        val halfOk = WishPromoteTx.write(workspace, updated, faultAt = { stage ->
            if (stage == "half-written") throw IllegalStateException("crash")
        })
        assertFalse("写到一半注入崩溃要返回 false", halfOk)
        assertTrue("旧凭据仍是完整有效：${WishPromoteTx.readState(workspace, key)}",
            WishPromoteTx.readState(workspace, key) is WishReceiptRead.Valid)
        assertEquals("旧凭据内容一字不变", old, WishPromoteTx.read(workspace, key))
        assertTrue("半写临时件留在同目录", WishPromoteTx.tempFiles(workspace, key).isNotEmpty())

        val tempOk = WishPromoteTx.write(workspace, updated, faultAt = { stage ->
            if (stage == "temp-written") throw IllegalStateException("crash")
        })
        assertFalse("临时件写完未 rename 前崩溃要返回 false", tempOk)
        assertEquals("旧凭据仍完整可读", old, WishPromoteTx.read(workspace, key))

        assertTrue(WishPromoteTx.write(workspace, updated))
        assertEquals(updated, WishPromoteTx.read(workspace, key))
        assertTrue("成功写后陈旧临时件清干净", WishPromoteTx.tempFiles(workspace, key).isEmpty())
    }

    // ── 2. 仅剩半写临时凭据：判损坏，拒绝 begin，不静默重算落点 ──────────

    @Test
    fun `凭据仅剩半写临时文件_判损坏_拒绝begin且不静默重算`() {
        val key = WishPromoteTx.keyOf("w-half")
        val target = WishPromoteTx.fileIn(workspace, key)
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".crash.tmp")
        tmp.writeText("{\"eventKey\":\"$key\",\"wishId\":\"w-half\",\"product\":\"CONTENT\"", Charsets.UTF_8)

        val state = WishPromoteTx.readState(workspace, key)
        assertTrue("只剩半写临时凭据必须判损坏：$state", state is WishReceiptRead.Damaged)
        assertEquals(WishReceiptDamage.HALF_WRITTEN, (state as WishReceiptRead.Damaged).damage)
        assertTrue(state.reason.contains("临时"))
        assertNull("损坏/半写绝不当缺失重算落点",
            WishPromoteTx.begin(
                workspace, key, "w-half", WishProduct.CONTENT,
                "产物/20261229_许愿_1_半写.md", 1_000L,
            ))
        assertFalse("拒绝时不许写目标凭据", target.exists())

        assertEquals(1, WishPromoteTx.cleanupStaleTemps(workspace, key))
        assertTrue(WishPromoteTx.readState(workspace, key) is WishReceiptRead.Missing)
        val begun = WishPromoteTx.begin(
            workspace, key, "w-half", WishProduct.CONTENT,
            "产物/20261229_许愿_1_半写.md", 1_000L,
        )
        assertNotNull("显式清掉坏临时件后才允许重新 begin", begun)
        assertEquals("产物/20261229_许愿_1_半写.md", begun!!.target)
    }

    // ── 3. 完整临时凭据 + 目标缺失：自动恢复 ───────────────────────────────

    @Test
    fun `凭据完整临时文件_目标缺失时自动恢复`() {
        val key = WishPromoteTx.keyOf("w-recover")
        val target = WishPromoteTx.fileIn(workspace, key)
        target.parentFile?.mkdirs()
        val json = JSONObject()
            .put("eventKey", key)
            .put("wishId", "w-recover")
            .put("product", "CONTENT")
            .put("target", "产物/20261229_许愿_1_恢复.md")
            .put("formalDone", true)
            .put("ledgerDone", false)
            .put("machineDone", false)
            .put("createdAtMs", 123L)
            .put("note", "")
        val tmp = File(target.parentFile, target.name + ".full.tmp")
        tmp.writeText(json.toString() + "\n", Charsets.UTF_8)

        val state = WishPromoteTx.readState(workspace, key)
        assertTrue("完整临时件要能恢复：$state", state is WishReceiptRead.Valid)
        val receipt = (state as WishReceiptRead.Valid).receipt
        assertEquals("产物/20261229_许愿_1_恢复.md", receipt.target)
        assertTrue("恢复后目标凭据落位", target.isFile)
        assertTrue("恢复后临时件清掉", WishPromoteTx.tempFiles(workspace, key).isEmpty())
    }

    // ── 4. 目标凭据被截断：坏凭据不得当不存在重算落点（不产生重复正式文件）─

    @Test
    fun `凭据目标截断_不当作缺失重算_不产生重复正式文件`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        val rf = receiptFile(wishId)
        rf.parentFile?.mkdirs()
        val truncated = "{\"eventKey\":\"${WishPromoteTx.keyOf(wishId)}\",\"wi"
        rf.writeText(truncated, Charsets.UTF_8)

        val failed = useToThreshold(p, wishId)
        assertTrue("凭据坏掉必须失败，不许静默重算目标：$failed", failed is WishOutcome.PromoteFailed)
        assertTrue("不许写正式文件", deliveredFiles().isEmpty())
        assertEquals("不许写业务账", 0, ledgerRowCount(businessLedger()))
        assertEquals(0, promotedCount(wishId))
        assertEquals("坏凭据原样留作证据", truncated, rf.readText())

        assertTrue("再重试仍失败关闭", p.retryPromote(wishId) is WishOutcome.PromoteFailed)
        assertTrue(deliveredFiles().isEmpty())

        assertTrue("人工审计后清掉坏凭据", rf.delete())
        val recovered = p.retryPromote(wishId)
        assertTrue("清掉坏凭据后可恢复：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正式文件只一份", 1, deliveredFiles().size)
        assertEquals("业务账只一行", 1, ledgerRowCount(businessLedger()))
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 5. 正式文件写入中崩溃（半写临时件）：不落半截目标，重试只一份 ──────

    @Test
    fun `正式文件写入中崩溃_不落半截目标_重试只落一份`() {
        seedOldBusinessLedger()
        var crashFormal = true
        faultAt = { stage -> if (crashFormal && stage == "formal-half-written") throw IllegalStateException("crash") }
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)

        val failed = useToThreshold(p, wishId)
        assertTrue("正式文件半写崩溃要失败：$failed", failed is WishOutcome.PromoteFailed)
        assertTrue("目标位置不许出现半截正式稿", deliveredFiles().isEmpty())
        val productDir = File(workspace, "产物")
        assertTrue("半写临时件留在同目录（点号开头）",
            productDir.listFiles { f -> f.isFile && f.name.startsWith(".zd-promote-") }.orEmpty().isNotEmpty())
        assertEquals(0, ledgerRowCount(businessLedger()))
        assertEquals(0, promotedCount(wishId))
        val frozen = receiptOf(wishId)!!
        assertFalse("交付步未记完成", frozen.formalDone)

        crashFormal = false
        val recovered = p.retryPromote(wishId)
        assertTrue("重试要成功：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正式文件只有一份", 1, deliveredFiles().size)
        assertEquals("落点就是冻结那一份", frozen.target,
            deliveredFiles().single().relativeTo(workspace).invariantSeparatorsPath)
        assertEquals("业务账许愿行只一行", 1, ledgerRowCount(businessLedger()))
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
        assertTrue("成功重试后陈旧临时件清干净",
            productDir.listFiles { f -> f.isFile && f.name.startsWith(".zd-promote-") }.orEmpty().isEmpty())
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 6. 业务账写入失败 + 半写临时台账：重试不重复正式文件且只补一行 ─────

    @Test
    fun `业务台账写入失败与半写临时件_重试不重复正式文件且只补一行`() {
        seedOldBusinessLedger()
        val ledger = businessLedger()
        val oldLedger = ledger.readText()
        val tmp = File(workspace, "产物/台账.md.tmp")
        assertTrue("占住业务账临时文件路径", tmp.mkdirs())
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)

        val failed = useToThreshold(p, wishId)
        assertTrue("业务账写失败不许报成功：$failed", failed is WishOutcome.PromoteFailed)
        assertEquals(1, deliveredFiles().size)
        assertEquals("老台账一字未变", oldLedger, ledger.readText())
        assertEquals(0, promotedCount(wishId))
        val frozen = receiptOf(wishId)!!
        assertTrue(frozen.formalDone)
        assertFalse(frozen.ledgerDone)

        assertTrue(tmp.deleteRecursively())
        tmp.writeText("半截台账", Charsets.UTF_8)
        val recovered = p.retryPromote(wishId)
        assertTrue("补账后要成功：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正式文件仍只一份", 1, deliveredFiles().size)
        assertEquals(frozen.target, deliveredFiles().single().relativeTo(workspace).invariantSeparatorsPath)
        val after = ledger.readText()
        assertTrue("老台账逐字保留", after.startsWith(oldLedger))
        assertEquals("许愿台账行只一行", 1, ledgerRowCount(ledger))
        assertFalse("半写临时台账被替换消费", tmp.exists())
        assertEquals(1, promotedCount(wishId))
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 7. 机器账半写行：新行另起一行，PROMOTED 不重复 ─────────────────────

    @Test
    fun `机器账半写行_新账另起一行_不重复PROMOTED`() {
        seedOldBusinessLedger()
        assertTrue(WishLedger.record(
            workspace,
            WishLedgerEntry("old-wish", WishStage.SPEC_PENDING, WishProduct.SKILL, "旧账", "旧证据", 1L),
        ))
        val machine = WishLedger.fileIn(workspace)
        machine.appendText("{\"wishId\":\"half", Charsets.UTF_8)
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)

        val res = useToThreshold(p, wishId)
        assertTrue("半写机器账后仍能转正：$res", res is WishOutcome.Promoted)
        val all = WishLedger.readAll(workspace)
        assertTrue("旧账仍可读", all.any { it.wishId == "old-wish" })
        assertEquals("PROMOTED 只一行", 1, all.count { it.wishId == wishId && it.stage == WishStage.PROMOTED })
        assertTrue("半行保留作证据，新行另起一行", machine.readText(Charsets.UTF_8).contains("{\"wishId\":\"half\n"))
        assertEquals(1, deliveredFiles().size)
        assertEquals(1, ledgerRowCount(businessLedger()))
    }

    // ── 8. 凭据提交写失败：不伪报成功；机器账已 PROMOTED 时对账补提交且幂等 ─

    @Test
    fun `凭据提交写失败_不报成功_PROMOTED已落由对账幂等收口`() {
        seedOldBusinessLedger()
        var failCommit = true
        val p = pipeline(writeReceipt = { receipt ->
            if (receipt.machineDone && failCommit) false else WishPromoteTx.write(workspace, receipt)
        })
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)

        val failed = useToThreshold(p, wishId)
        assertTrue("凭据未提交不得报成功：$failed", failed is WishOutcome.PromoteFailed)
        assertEquals("机器账 PROMOTED 已落一行", 1, promotedCount(wishId))
        assertFalse("凭据未提交", receiptOf(wishId)!!.machineDone)
        assertEquals(1, deliveredFiles().size)
        assertEquals(1, ledgerRowCount(businessLedger()))
        assertFalse("阶段不得算已转正", p.contextOf(wishId)!!.stage == WishStage.PROMOTED)

        failCommit = false
        val fixed = p.retryPromote(wishId)
        assertTrue("对账后要转正：$fixed", fixed is WishOutcome.Promoted)
        assertTrue(receiptOf(wishId)!!.committed)

        val rf = receiptFile(wishId)
        val formal = deliveredFiles().single()
        val bLedger = businessLedger()
        val mLedger = WishLedger.fileIn(workspace)
        val watched = listOf(rf, formal, bLedger, mLedger)
        val marks = watched.map { it to freezeMtime(it) }
        val bytes = watched.map { it.readBytes().toList() }
        assertEquals(1, deliveredFiles().size)
        assertEquals(1, ledgerRowCount(bLedger))
        assertEquals(1, promotedCount(wishId))

        val again1 = p.reconcilePromote(wishId)
        val again2 = p.reconcilePromote(wishId)
        assertTrue("重复对账仍报已转正：$again1", again1 is WishOutcome.Promoted)
        assertTrue("重复对账仍报已转正：$again2", again2 is WishOutcome.Promoted)
        marks.forEach { (file, mark) ->
            assertEquals("重复对账不再写文件：${file.name}", mark, file.lastModified())
        }
        assertEquals("重复对账不改任何字节", bytes, watched.map { it.readBytes().toList() })
        assertEquals(1, deliveredFiles().size)
        assertEquals(1, ledgerRowCount(bLedger))
        assertEquals(1, promotedCount(wishId))
    }

    // ── 9. 无法确认完整：不补 machineDone ───────────────────────────────────

    @Test
    fun `对账_正式文件缺失或截断_不补machineDone_恢复后才补`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        assertTrue(useToThreshold(p, wishId) is WishOutcome.Promoted)
        val formal = deliveredFiles().single()
        val fullText = formal.readText(Charsets.UTF_8)
        assertTrue(WishPromoteTx.write(workspace, receiptOf(wishId)!!.copy(machineDone = false)))

        formal.writeText(fullText.take(fullText.length / 2), Charsets.UTF_8)
        assertTrue("正式文件截断不得补 machineDone", p.reconcilePromote(wishId) is WishOutcome.PromoteFailed)
        assertFalse(receiptOf(wishId)!!.machineDone)
        assertEquals(1, promotedCount(wishId))

        assertTrue(formal.delete())
        assertTrue("正式文件缺失不得补 machineDone", p.reconcilePromote(wishId) is WishOutcome.PromoteFailed)
        assertFalse(receiptOf(wishId)!!.machineDone)

        formal.writeText(fullText, Charsets.UTF_8)
        val fixed = p.reconcilePromote(wishId)
        assertTrue("恢复完整后对账补提交：$fixed", fixed is WishOutcome.Promoted)
        assertTrue(receiptOf(wishId)!!.committed)
        assertEquals(1, deliveredFiles().size)
        assertEquals(1, promotedCount(wishId))
    }

    @Test
    fun `对账_业务账缺行_不补machineDone_恢复后才补`() {
        seedOldBusinessLedger()
        val ledger = businessLedger()
        val oldLedger = ledger.readText(Charsets.UTF_8)
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        assertTrue(useToThreshold(p, wishId) is WishOutcome.Promoted)
        val fullLedger = ledger.readText(Charsets.UTF_8)
        assertTrue(WishPromoteTx.write(workspace, receiptOf(wishId)!!.copy(machineDone = false)))

        ledger.writeText(oldLedger, Charsets.UTF_8)
        assertTrue("业务账缺行不得补 machineDone", p.reconcilePromote(wishId) is WishOutcome.PromoteFailed)
        assertFalse(receiptOf(wishId)!!.machineDone)
        assertEquals(1, promotedCount(wishId))

        ledger.writeText(fullLedger, Charsets.UTF_8)
        val fixed = p.reconcilePromote(wishId)
        assertTrue("恢复业务账行后对账补提交：$fixed", fixed is WishOutcome.Promoted)
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 10. 技能凭据对账：正文 active＋审计行齐才补 machineDone ─────────────

    @Test
    fun `对账_技能审计缺失_不补machineDone_恢复后补`() {
        val p = pipeline()
        val wish = "把工作区里的 .md 合并成一本"
        val wishId = submitToGray(p, wish, WishProduct.SKILL)
        val name = requireNotNull(WishWiring.skillName(wish))
        val skillFile = File(File(SkillRules.projectSkillDir(workspace), name), SkillRules.SKILL_FILE)
        val body = skillFile.readText(Charsets.UTF_8)
        skillFile.writeText(
            SkillStore.draftHeader(status = "draft", uses = SkillStore.PROMOTE_USES) + "\n" + body,
            Charsets.UTF_8,
        )
        val promoted = useToThreshold(p, wishId)
        assertTrue("技能转正要成功：$promoted", promoted is WishOutcome.Promoted)
        val audit = SkillAudit.fileIn(SkillRules.projectSkillDir(workspace))
        val auditText = audit.readText(Charsets.UTF_8)
        assertTrue(WishPromoteTx.write(workspace, receiptOf(wishId)!!.copy(machineDone = false)))

        assertTrue("删审计文件要移走", audit.delete())
        assertTrue("技能审计缺失不得补 machineDone", p.reconcilePromote(wishId) is WishOutcome.PromoteFailed)
        assertFalse(receiptOf(wishId)!!.machineDone)

        audit.writeText(auditText, Charsets.UTF_8)
        val fixed = p.reconcilePromote(wishId)
        assertTrue("恢复审计后对账补提交：$fixed", fixed is WishOutcome.Promoted)
        assertTrue(receiptOf(wishId)!!.committed)
        assertEquals(1, promotedCount(wishId))
    }

    // ── 11. 工作区级对账入口（不依赖 contexts/grays）：修复、幂等、受阻 ────

    @Test
    fun `工作区对账入口_跨进程入口修复未提交凭据且幂等_受阻不提交`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        assertTrue(useToThreshold(p, wishId) is WishOutcome.Promoted)
        assertTrue(WishPromoteTx.write(workspace, receiptOf(wishId)!!.copy(machineDone = false)))

        val first = WishIOWiring.reconcilePendingPromotions(workspace)
        assertEquals(1, first.fixed)
        assertEquals(0, first.blocked)
        assertTrue(receiptOf(wishId)!!.committed)

        val rf = receiptFile(wishId)
        val mark = freezeMtime(rf)
        val second = WishIOWiring.reconcilePendingPromotions(workspace)
        assertEquals(0, second.fixed)
        assertTrue(second.already >= 1)
        assertEquals("已提交凭据不再重写", mark, rf.lastModified())
        assertEquals(1, deliveredFiles().size)
        assertEquals(1, ledgerRowCount(businessLedger()))
        assertEquals(1, promotedCount(wishId))

        val formal = deliveredFiles().single()
        val fullText = formal.readText(Charsets.UTF_8)
        assertTrue(WishPromoteTx.write(workspace, receiptOf(wishId)!!.copy(machineDone = false)))
        formal.writeText(fullText.take(8), Charsets.UTF_8)
        val blocked = WishIOWiring.reconcilePendingPromotions(workspace)
        assertTrue(blocked.blocked >= 1)
        assertEquals(0, blocked.fixed)
        assertFalse(receiptOf(wishId)!!.machineDone)

        formal.writeText(fullText, Charsets.UTF_8)
        val fixed = WishIOWiring.reconcilePendingPromotions(workspace)
        assertEquals(1, fixed.fixed)
        assertTrue(receiptOf(wishId)!!.committed)
    }

    @Test
    fun `工作区对账入口_空工作区无凭据目录不误报损坏`() {
        val report = WishIOWiring.reconcilePendingPromotions(workspace)
        assertEquals(0, report.blocked)
        assertEquals(0, report.failed)
        assertTrue("没有凭据目录不应被当成损坏凭据：${report.damagedFiles}", report.damagedFiles.isEmpty())
    }
}
