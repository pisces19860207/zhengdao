// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百三十一批 · Wish 原子移动能力与父目录耐久性（P2）行为测试。
// 真盘 IO（不 mock 核心判据）：注入 AtomicMoveNotSupportedException 模拟不支持原子 rename
// 的平台，验证凭据/正式文件 fail-closed、旧文件与机器账状态一致、可恢复；注入父目录同步
// 预检/提交后失败，验证不伪报耐久；显式核对能力标记与成功语义。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.agent.WishIOWiring
import com.example.zhengdao.baopu.cards.CitationMessages
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

class WishPromoteAtomicDurabilityTest {

    private lateinit var workspace: File
    private lateinit var cacheRoot: File
    private lateinit var personaProj: File
    private lateinit var personaGlob: File
    private val allRoots = mutableListOf<File>()

    private val contentWish = "我想要一个能把想法变成微头条的流程"

    @Before
    fun setUp() {
        workspace = tempDir("zd-w1531-ws")
        cacheRoot = tempDir("zd-w1531-cache")
        personaProj = tempDir("zd-w1531-proj")
        personaGlob = tempDir("zd-w1531-glob")
        File(personaProj, "人设-本项目.md").writeText("## 语气\n- 短句，不铺陈\n", Charsets.UTF_8)
        allRoots.addAll(listOf(workspace, cacheRoot, personaProj, personaGlob))
        WishPromoteTx.testInjection = null
    }

    @After
    fun tearDown() {
        WishPromoteTx.testInjection = null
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
        stamp = { "20261231-010000" },
        citationMessages = CitationMessages(
            prefix = "依据：",
            emptyHint = "先读人设/知识库",
            ledgerHint = "台账只用于查重，不能当依据",
            badRefHint = "依据来源要写文件:行 或 URL+日期",
            danglingHint = "依据指向的条目不存在：%1\$s",
        ),
    )

    private fun pipeline() = WishPipeline(
        workspaceRoot = workspace,
        ports = ports(),
        verifyPromote = { receipt -> WishIOWiring.verifyPromote(workspace, receipt) },
        writeReceipt = { receipt -> WishPromoteTx.write(workspace, receipt) },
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

    private fun isFormalPath(path: Path): Boolean =
        path.parent?.fileName?.toString() == "产物" &&
            path.fileName.toString().contains("_许愿_")

    /** 在真实 Files.move 调用处注入 AtomicMoveNotSupportedException（模拟不支持 ATOMIC_MOVE 的平台）。 */
    private fun noAtomicMove(whenTarget: (Path) -> Boolean) = WishAtomicInjection(
        moveOverride = { src, target, opts ->
            if (whenTarget(target)) {
                throw AtomicMoveNotSupportedException(src.toString(), target.toString(), "测试注入：不支持 ATOMIC_MOVE")
            } else {
                Files.move(src, target, *opts)
            }
        },
    )

    // ── 1. 凭据替换：不支持 ATOMIC_MOVE 时 fail-closed，旧凭据/机器账一致且可恢复 ──

    @Test
    fun `凭据替换不支持原子移动_failClosed保留旧凭据与机器账_解除注入后可恢复`() {
        val key = WishPromoteTx.keyOf("w-cred-noatomic")
        val target = "产物/20261231_许愿_1_凭据原子.md"
        val old = WishPromoteReceipt(
            key, "w-cred-noatomic", "CONTENT", target,
            formalDone = true, createdAtMs = 100L,
        )
        val ok = WishPromoteTx.commit(workspace, old)
        assertTrue("基线提交要成功：$ok", ok is WishAtomicCommit.Ok)
        assertTrue("基线必须真原子移动", (ok as WishAtomicCommit.Ok).capability.atomicMove)
        val rf = WishPromoteTx.fileIn(workspace, key)
        val oldBytes = rf.readBytes()
        val updated = old.copy(ledgerDone = true, machineDone = true)

        WishPromoteTx.testInjection = noAtomicMove { it == rf.toPath() }
        assertFalse("不支持 ATOMIC_MOVE 必须安全失败，不许降级普通 move", WishPromoteTx.write(workspace, updated))
        val failed = WishPromoteTx.lastCommit
        assertTrue("失败结论要显式给出：$failed", failed is WishAtomicCommit.Failed)
        assertEquals("旧凭据逐字节不变", oldBytes.toList(), rf.readBytes().toList())
        assertEquals("旧凭据仍有效", old, WishPromoteTx.read(workspace, key))
        assertTrue("临时件留作证据，不删不伪完成", WishPromoteTx.tempFiles(workspace, key).isNotEmpty())

        WishPromoteTx.testInjection = null
        val recovered = WishPromoteTx.commit(workspace, updated)
        assertTrue("解除注入后重试成功：$recovered", recovered is WishAtomicCommit.Ok)
        assertEquals(updated, WishPromoteTx.read(workspace, key))
        assertTrue("成功写后陈旧临时件清干净", WishPromoteTx.tempFiles(workspace, key).isEmpty())
    }

    @Test
    fun `端到端_凭据提交不支持原子移动_不报Promoted且不落PROMOTED_重试收口`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        val rf = receiptFile(wishId)
        // 首次 INTENT 写入放行；之后针对该凭据的覆盖写全部注入不支持 ATOMIC_MOVE。
        // 用计数而非 readState 判断，避免读凭据在写入窗口内触发临时件恢复重入。
        var credentialMoves = 0
        WishPromoteTx.testInjection = noAtomicMove { path ->
            if (path == rf.toPath()) {
                credentialMoves++
                credentialMoves > 1
            } else {
                false
            }
        }
        val failed = useToThreshold(p, wishId)
        assertTrue("凭据替换失败不得报成功：$failed", failed is WishOutcome.PromoteFailed)
        assertEquals("机器账不得落 PROMOTED", 0, promotedCount(wishId))
        assertEquals("业务账不得记行", 0, ledgerRowCount(businessLedger()))
        assertEquals("正式稿已落但只一份", 1, deliveredFiles().size)
        val intent = receiptOf(wishId)!!
        assertFalse("凭据不得伪标正式交付完成", intent.formalDone)
        assertFalse("凭据不得伪标机器账完成", intent.machineDone)
        assertTrue("失败凭据留有临时件作证据", WishPromoteTx.tempFiles(workspace, WishPromoteTx.keyOf(wishId)).isNotEmpty())

        WishPromoteTx.testInjection = null
        val recovered = p.retryPromote(wishId)
        assertTrue("解除注入后重试要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正式稿仍只一份", 1, deliveredFiles().size)
        assertEquals(intent.target, deliveredFiles().single().relativeTo(workspace).invariantSeparatorsPath)
        assertEquals(1, ledgerRowCount(businessLedger()))
        assertEquals(1, promotedCount(wishId))
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 2. 正式文件落点：不支持 ATOMIC_MOVE 时 fail-closed，旧文件与机器账一致 ──

    @Test
    fun `正式文件不支持原子移动_旧文件逐字节保留_解除注入后可恢复`() {
        val target = "产物/20261231_许愿_1_正式原子.md"
        val old = "旧正式稿正文，必须逐字节保住\n"
        assertTrue(WishPromoteTx.commitTargetText(
            workspace, WishProduct.CONTENT, target, old, overwrite = true,
        ).isOk)
        val formal = WishPromoteTx.safeTargetFile(workspace, WishProduct.CONTENT, target)!!
        val oldBytes = formal.readBytes()

        WishPromoteTx.testInjection = noAtomicMove { it == formal.toPath() }
        val failed = WishPromoteTx.commitTargetText(
            workspace, WishProduct.CONTENT, target, "新正文不能覆盖旧文件\n", overwrite = true,
        )
        assertTrue("正式文件不支持原子移动必须失败：$failed", failed is WishAtomicCommit.Failed)
        assertArrayEquals("旧正式文件逐字节不变", oldBytes, formal.readBytes())
        assertTrue("临时件留作证据", formal.parentFile
            .listFiles { f -> f.isFile && f.name.startsWith(".zd-promote-") }.orEmpty().isNotEmpty())

        WishPromoteTx.testInjection = null
        val next = "新正文现在可以安全覆盖\n"
        assertTrue(WishPromoteTx.commitTargetText(
            workspace, WishProduct.CONTENT, target, next, overwrite = true,
        ).isOk)
        assertEquals(next, formal.readText(Charsets.UTF_8))
    }

    @Test
    fun `端到端_正式文件不支持原子移动_不落正式稿不记PROMOTED_重试只落一份`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        WishPromoteTx.testInjection = noAtomicMove(::isFormalPath)

        val failed = useToThreshold(p, wishId)
        assertTrue("正式文件落点失败不得报成功：$failed", failed is WishOutcome.PromoteFailed)
        assertTrue("目标位置不许出现正式稿", deliveredFiles().isEmpty())
        assertEquals("业务账不得记行", 0, ledgerRowCount(businessLedger()))
        assertEquals("机器账不得记 PROMOTED", 0, promotedCount(wishId))
        val intent = receiptOf(wishId)!!
        assertFalse("凭据不得伪标正式交付完成", intent.formalDone)
        assertTrue("失败临时件留在产物目录作证据", File(workspace, "产物")
            .listFiles { f -> f.isFile && f.name.startsWith(".zd-promote-") }.orEmpty().isNotEmpty())

        WishPromoteTx.testInjection = null
        val recovered = p.retryPromote(wishId)
        assertTrue("解除注入后重试要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正式稿只一份且是冻结落点", intent.target,
            deliveredFiles().single().relativeTo(workspace).invariantSeparatorsPath)
        assertEquals(1, ledgerRowCount(businessLedger()))
        assertEquals(1, promotedCount(wishId))
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 3. 父目录同步失败：预检与 rename 后均安全失败，不伪报耐久 ────────────

    @Test
    fun `父目录同步预检失败_rename前停手_旧凭据不变`() {
        val key = WishPromoteTx.keyOf("w-dirsync-pre")
        val target = "产物/20261231_许愿_1_目录预检.md"
        val old = WishPromoteReceipt(key, "w-dirsync-pre", "CONTENT", target, formalDone = true, createdAtMs = 1L)
        assertTrue(WishPromoteTx.commit(workspace, old).isOk)
        val rf = WishPromoteTx.fileIn(workspace, key)
        val oldBytes = rf.readBytes()

        WishPromoteTx.testInjection = WishAtomicInjection(
            dirSyncStatusWhen = { _, afterRename -> if (!afterRename) WishDirSyncStatus.FAILED else WishDirSyncStatus.SYNCED },
        )
        assertFalse("父目录同步预检失败必须返回 false", WishPromoteTx.write(workspace, old.copy(machineDone = true)))
        assertTrue(WishPromoteTx.lastCommit is WishAtomicCommit.Failed)
        assertArrayEquals("旧凭据未被 rename 覆盖", oldBytes, rf.readBytes())
        assertEquals(old, WishPromoteTx.read(workspace, key))
    }

    @Test
    fun `父目录同步rename后失败_不报成功不落PROMOTED`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, contentWish, WishProduct.CONTENT)
        val credDir = receiptFile(wishId).parentFile!!.name
        WishPromoteTx.testInjection = WishAtomicInjection(
            dirSyncStatusWhen = { path, afterRename ->
                if (afterRename && path.fileName.toString() == credDir) WishDirSyncStatus.FAILED
                else WishDirSyncStatus.SYNCED
            },
        )

        val failed = useToThreshold(p, wishId)
        assertTrue("目录同步失败不得报成功：$failed", failed is WishOutcome.PromoteFailed)
        assertEquals("机器账不得落 PROMOTED", 0, promotedCount(wishId))
        assertEquals("业务账不得记行", 0, ledgerRowCount(businessLedger()))
        assertFalse("凭据不得伪标 machineDone", receiptOf(wishId)!!.machineDone)
        assertTrue("最近提交结论必须是失败而非 Ok", WishPromoteTx.lastCommit is WishAtomicCommit.Failed)

        WishPromoteTx.testInjection = null
        val recovered = p.retryPromote(wishId)
        assertTrue("恢复目录同步能力后可转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals(1, promotedCount(wishId))
        assertTrue(receiptOf(wishId)!!.committed)
    }

    // ── 4. 能力标记与成功语义：SYNCED / UNSUPPORTED / FAILED ─────────────────

    @Test
    fun `能力标记_SYNCED与UNSUPPORTED区分耐久承诺_FAILED不报成功`() {
        val key = WishPromoteTx.keyOf("w-cap")
        val base = WishPromoteReceipt(
            key, "w-cap", "CONTENT", "产物/20261231_许愿_1_能力标记.md", createdAtMs = 1L,
        )
        assertTrue(WishPromoteTx.commit(workspace, base).isOk)
        val real = WishPromoteTx.lastCommit as WishAtomicCommit.Ok
        assertTrue("真实提交必须走原子移动", real.capability.atomicMove)
        assertEquals("只有目录同步成功才宣称耐久",
            real.capability.dirSync == WishDirSyncStatus.SYNCED, real.capability.atomicAndDurable)

        WishPromoteTx.testInjection = WishAtomicInjection(
            dirSyncStatusWhen = { _, _ -> WishDirSyncStatus.SYNCED },
        )
        val synced = WishPromoteTx.commit(workspace, base.copy(formalDone = true))
        assertTrue(synced is WishAtomicCommit.Ok)
        assertTrue("SYNCED 才可宣称原子且耐久", (synced as WishAtomicCommit.Ok).capability.atomicAndDurable)
        assertEquals(WishDirSyncStatus.SYNCED, synced.capability.dirSync)

        WishPromoteTx.testInjection = WishAtomicInjection(
            dirSyncStatusWhen = { _, _ -> WishDirSyncStatus.UNSUPPORTED },
        )
        val unsupported = WishPromoteTx.commit(workspace, base.copy(formalDone = true, ledgerDone = true))
        assertTrue("目录同步不支持时原子 rename 仍可成功：$unsupported", unsupported is WishAtomicCommit.Ok)
        val cap = (unsupported as WishAtomicCommit.Ok).capability
        assertEquals(WishDirSyncStatus.UNSUPPORTED, cap.dirSync)
        assertTrue("能力标记必须显式否认耐久承诺", !cap.atomicAndDurable)

        WishPromoteTx.testInjection = WishAtomicInjection(
            dirSyncStatusWhen = { _, _ -> WishDirSyncStatus.FAILED },
        )
        assertFalse("FAILED 必须安全失败，不报成功", WishPromoteTx.write(workspace, base.copy(machineDone = true)))
        assertTrue(WishPromoteTx.lastCommit is WishAtomicCommit.Failed)
    }

    // ── 5. 完整临时凭据恢复同样不降级 ────────────────────────────────────────

    @Test
    fun `完整临时凭据恢复不支持原子移动_判损坏且临时件保留`() {
        val key = WishPromoteTx.keyOf("w-recover-noatomic")
        val target = WishPromoteTx.fileIn(workspace, key)
        target.parentFile?.mkdirs()
        val full = WishPromoteReceipt(
            key, "w-recover-noatomic", "CONTENT", "产物/20261231_许愿_1_恢复原子.md",
            formalDone = true, createdAtMs = 7L,
        )
        val tmp = File(target.parentFile, target.name + ".full.tmp")
        val json = org.json.JSONObject()
            .put("eventKey", key)
            .put("wishId", "w-recover-noatomic")
            .put("product", "CONTENT")
            .put("target", full.target)
            .put("formalDone", true)
            .put("ledgerDone", false)
            .put("machineDone", false)
            .put("createdAtMs", 7L)
            .put("note", "")
        tmp.writeText(json.toString() + "\n", Charsets.UTF_8)

        WishPromoteTx.testInjection = noAtomicMove { it == target.toPath() }
        val blocked = WishPromoteTx.readState(workspace, key)
        assertTrue("恢复不能静默降级普通 move：$blocked", blocked is WishReceiptRead.Damaged)
        assertFalse("目标凭据不得落位", target.exists())
        assertTrue("完整临时件必须保留作证据", tmp.isFile)

        WishPromoteTx.testInjection = null
        val restored = WishPromoteTx.readState(workspace, key)
        assertTrue("解除注入后可恢复：$restored", restored is WishReceiptRead.Valid)
        assertEquals(full, (restored as WishReceiptRead.Valid).receipt)
        assertFalse("恢复成功后临时件清掉", tmp.exists())
    }
}
