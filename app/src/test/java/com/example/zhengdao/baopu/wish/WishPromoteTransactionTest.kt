// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百九十九批 · Wish 转正事务故障注入矩阵（真盘 IO，不 mock 核心）。
// 故障一律用「把目标文件换成同名目录」制造真实 IOException／写失败：
//   M1 技能正文写盘失败（备份路径被占）        ⇒ 失败返回、无 PROMOTED、可恢复
//   M2 技能审计台账写失败（正文已 active）      ⇒ 失败返回、不报成功、重试只补审计
//   M3 内容正式文件写之前失败（产物位被占）      ⇒ 无正式文件/无台账、重试写同一落点
//   M4 业务台账写失败（正式文件已落）           ⇒ 失败返回、重试不产生重复正式文件
//   M5 机器台账写失败（业务台账已落）           ⇒ 失败返回、重试不重复任何落点
//   M6 成功后重复重放                          ⇒ 幂等，文件/台账各只一次
//   M7 小说正式章写盘失败与恢复                 ⇒ 失败返回、重试不产生重复章
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.SkillAudit
import com.example.zhengdao.baopu.SkillPromote
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.agent.WishIOWiring
import com.example.zhengdao.baopu.cards.CitationMessages
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class WishPromoteTransactionTest {

    private lateinit var workspace: File
    private lateinit var cacheRoot: File
    private lateinit var personaProj: File
    private lateinit var personaGlob: File
    private val allRoots = mutableListOf<File>()

    @Before
    fun setUp() {
        workspace = tempDir("zd-w1499-ws")
        cacheRoot = tempDir("zd-w1499-cache")
        personaProj = tempDir("zd-w1499-proj")
        personaGlob = tempDir("zd-w1499-glob")
        // 1501：内容草稿依据行从真实人设来源取；无非空真源时 465 闸会如实拒。
        File(personaProj, "人设-本项目.md").writeText("## 语气\n- 短句，不铺陈\n", Charsets.UTF_8)
        allRoots.addAll(listOf(workspace, cacheRoot, personaProj, personaGlob))
    }

    @After
    fun tearDown() {
        allRoots.forEach { deleteRoot(it) }
        allRoots.clear()
    }

    /** 目录联接/符号链接在目标已删后 deleteRecursively 可能留下重解析点；再按链接本身删一次。 */
    private fun deleteRoot(root: File) {
        runCatching { root.deleteRecursively() }
        runCatching { Files.deleteIfExists(root.toPath()) }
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
        stamp = { "20261228-010000" },
        citationMessages = citationMessages(),
    )

    private fun citationMessages() = CitationMessages(
        prefix = "依据：",
        emptyHint = "先读人设/知识库",
        ledgerHint = "台账只用于查重，不能当依据",
        badRefHint = "依据来源要写文件:行 或 URL+日期",
        danglingHint = "依据指向的条目不存在：%1\$s",
    )

    private fun pipeline() = WishPipeline(workspace, ports()) { 1_000_000L }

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

    /** 首次进灰度 uses=1，再记两次达到 PROMOTE_THRESHOLD=3 触发转正。 */
    /** 真实技能用满 3 次由 SkillTools 记在 SKILL.md 头里；测试等价摆出该状态。 */
    private fun readySkillForPromotion(wishText: String): File {
        val name = requireNotNull(WishWiring.skillName(wishText))
        val file = File(File(SkillRules.projectSkillDir(workspace), name), SkillRules.SKILL_FILE)
        val body = file.readText(Charsets.UTF_8)
        file.writeText(
            SkillStore.draftHeader(status = "draft", uses = SkillStore.PROMOTE_USES) + "\n" + body,
            Charsets.UTF_8,
        )
        return file
    }

    private fun useToThreshold(p: WishPipeline, wishId: String): WishOutcome {
        assertTrue("第二次使用仍在灰度", p.recordUse(wishId) is WishOutcome.InGray)
        return p.recordUse(wishId)
    }

    private fun stagesOf(wishId: String): List<WishStage> =
        WishLedger.readByWish(workspace, wishId).map { it.stage }

    private fun promotedCount(wishId: String): Int =
        stagesOf(wishId).count { it == WishStage.PROMOTED }

    private fun deliveredFiles(): List<File> =
        File(workspace, "产物").listFiles { f -> f.isFile && f.name.contains("_许愿_") }.orEmpty().toList()

    private fun receiptOf(wishId: String): WishPromoteReceipt? =
        WishPromoteTx.read(workspace, WishPromoteTx.keyOf(wishId))

    // ── 1524：路径边界攻击/兼容辅助 ───────────────────────────────────────

    private fun seedRawReceipt(
        wishId: String,
        product: WishProduct,
        target: String,
        formalDone: Boolean = false,
        ledgerDone: Boolean = false,
        machineDone: Boolean = false,
    ): File {
        val f = WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId))
        f.parentFile?.mkdirs()
        val o = JSONObject()
            .put("eventKey", WishPromoteTx.keyOf(wishId))
            .put("wishId", wishId)
            .put("product", product.name)
            .put("target", target)
            .put("formalDone", formalDone)
            .put("ledgerDone", ledgerDone)
            .put("machineDone", machineDone)
            .put("createdAtMs", 0L)
            .put("note", "raw-seed")
        f.writeText(o.toString() + "\n", Charsets.UTF_8)
        return f
    }

    /**
     * 1524：优先建真实符号链接；本机无权限时退回 Windows 目录联接点（junction）。
     * 两者都是文件系统重解析点；真实文件 symlink 本机不可建（报告里区分已执行/未执行）。
     */
    private fun createDirLink(link: File, targetDir: File): Boolean {
        link.parentFile?.mkdirs()
        if (link.exists() || Files.isSymbolicLink(link.toPath())) return false
        val sym = runCatching { Files.createSymbolicLink(link.toPath(), targetDir.toPath()) }.isSuccess
        if (sym) return true
        // platform-gate: allow 理由：Windows 无 symlink 特权时测试夹具需退回 cmd mklink /J 构造真实目录重解析点；只影响测试造盘，不碰生产路径。
        if (System.getProperty("os.name").orEmpty().lowercase().contains("win")) {
            val proc = runCatching {
                ProcessBuilder("cmd", "/c", "mklink", "/J", link.absolutePath, targetDir.absolutePath)
                    .redirectErrorStream(true).start()
            }.getOrNull() ?: return false
            val out = proc.inputStream.bufferedReader().use { it.readText() }
            val code = proc.waitFor()
            if (code != 0) println("createDirLink mklink failed rc=$code: $out")
            return code == 0 && Files.exists(link.toPath())
        }
        return false
    }

    private fun newTemp(tag: String): File = tempDir(tag).also { allRoots += it }

    private fun treeSnapshot(root: File): String =
        root.walkTopDown().filter { it.isFile }
            .sortedBy { it.relativeTo(root).invariantSeparatorsPath }
            .joinToString("|") {
                "${it.relativeTo(root).invariantSeparatorsPath}:${WishIOWiring.sha256(it)}"
            }

    /** 真 IO 故障：把目标文件替换成同名目录（原文本留作恢复）。 */
    private fun blockWithDir(f: File): String? {
        val backup = if (f.isFile) f.readText(Charsets.UTF_8) else null
        if (f.isFile) assertTrue("造故障：移走原文件 ${f.name}", f.delete())
        assertTrue("造故障：建同名目录 ${f.name}", f.mkdirs())
        return backup
    }

    private fun unblock(f: File, backup: String?) {
        assertTrue("清故障：删目录 ${f.name}", f.deleteRecursively())
        if (backup != null) f.writeText(backup, Charsets.UTF_8)
    }

    /** 真 IO 故障：把目录换成同名普通文件（恢复时由测试重建目录与旧账）。 */
    private fun blockWithFile(dir: File) {
        assertTrue("造故障：删目录 ${dir.name}", dir.deleteRecursively())
        assertTrue("造故障：建同名文件 ${dir.name}", dir.writeText("occupied", Charsets.UTF_8).let { true })
    }

    // ── M1：技能写盘失败（备份路径被占）─────────────────────────────────────

    @Test
    fun `M1_技能正文写盘失败_不报成功且恢复后只转正一次`() {
        val p = pipeline()
        val wish = "把工作区里的 .md 合并成一本"
        val wishId = submitToGray(p, wish, WishProduct.SKILL)
        val name = requireNotNull(WishWiring.skillName(wish))
        val skillFile = readySkillForPromotion(wish)
        val backup = File(skillFile.parentFile, "$name${SkillStore.BACKUP_MARK}20261228-010000")
        val saved = blockWithDir(backup)

        val failed = useToThreshold(p, wishId)
        assertTrue("写盘失败必须返回失败态，实际：$failed", failed is WishOutcome.PromoteFailed)
        assertFalse("不许落 PROMOTED", stagesOf(wishId).contains(WishStage.PROMOTED))
        assertEquals("正文仍是草稿", "draft", SkillStore.statusOf(skillFile.readText()))
        assertEquals("事务停在未交付", false, receiptOf(wishId)!!.formalDone)
        assertEquals("失败后仍在灰度可重试", 3, p.usesOf(wishId))

        unblock(backup, saved)
        val recovered = p.retryPromote(wishId)
        assertTrue("恢复后要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正文转 active", "active", SkillStore.statusOf(skillFile.readText()))
        assertEquals("只有一份正式技能文件", 1,
            File(SkillRules.projectSkillDir(workspace), name).listFiles { it.isFile }!!.count {
                it.name == SkillRules.SKILL_FILE
            })
        assertEquals("PROMOTED 只记一行", 1, promotedCount(wishId))
        assertEquals("审计账只记一次 promote", 1,
            SkillPromote.promoteLines(workspace, personaGlob).count {
                it.name == name && it.action == SkillPromote.ACTION_PROMOTE
            })
        assertEquals("事务已提交", true, receiptOf(wishId)!!.committed)
    }

    // ── M2：技能审计台账写失败（正文已转正）────────────────────────────────

    @Test
    fun `M2_技能审计台账写失败_不得对外报成功且重试只补账`() {
        val p = pipeline()
        val wish = "把工作区里的 .md 合并成一本"
        val wishId = submitToGray(p, wish, WishProduct.SKILL)
        val name = requireNotNull(WishWiring.skillName(wish))
        val skillFile = readySkillForPromotion(wish)
        val audit = SkillAudit.fileIn(SkillRules.projectSkillDir(workspace))
        val saved = blockWithDir(audit)

        val failed = useToThreshold(p, wishId)
        assertTrue("审计写失败不许报成功（改前 runCatching.isSuccess 吞了 Boolean），实际：$failed",
            failed is WishOutcome.PromoteFailed)
        assertEquals("正文已 active（半成功）", "active", SkillStore.statusOf(skillFile.readText()))
        assertFalse("不许落 PROMOTED", stagesOf(wishId).contains(WishStage.PROMOTED))
        val pending = receiptOf(wishId)!!
        assertTrue("正文步已记", pending.formalDone)
        assertFalse("审计步未记", pending.ledgerDone)

        unblock(audit, saved)
        val recovered = p.retryPromote(wishId)
        assertTrue("补账后要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("不重写正文（同备份只有一份）", 1,
            skillFile.parentFile!!.listFiles { it.name.contains(SkillStore.BACKUP_MARK) }!!.size)
        assertEquals("审计 promote 只一行", 1,
            SkillPromote.promoteLines(workspace, personaGlob).count {
                it.name == name && it.action == SkillPromote.ACTION_PROMOTE
            })
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
        assertEquals("事务已提交", true, receiptOf(wishId)!!.committed)
    }

    // ── M3：内容正式文件写之前失败 ─────────────────────────────────────────

    @Test
    fun `M3_内容正式文件写之前失败_重试写同一落点且不重复`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wish = "我想要一个能把想法变成微头条的流程"
        val wishId = submitToGray(p, wish, WishProduct.CONTENT)
        // 产物目录被文件占住 ⇒ 正式文件写不进去，业务台账更不会碰
        val productDir = File(workspace, "产物")
        val ledger = File(productDir, "台账.md")
        val oldLedger = ledger.readText()
        blockWithFile(productDir)

        val failed = useToThreshold(p, wishId)
        assertTrue("写盘失败要返回失败态：$failed", failed is WishOutcome.PromoteFailed)
        assertFalse("不许落 PROMOTED", stagesOf(wishId).contains(WishStage.PROMOTED))
        val frozen = receiptOf(wishId)
        assertNotNull("INTENT 凭据要已冻结落点", frozen)
        assertEquals("交付步未完成", false, frozen!!.formalDone)

        assertTrue("清故障：删占位文件", productDir.delete())
        productDir.mkdirs()
        ledger.writeText(oldLedger, Charsets.UTF_8)
        val recovered = p.retryPromote(wishId)
        assertTrue("恢复后要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("冻结落点与实落文件一致", frozen.target, receivedSingleFile())
        assertEquals("正式文件只有一份", 1, deliveredFiles().size)
        assertEquals("台账正文许愿行只一行", 1,
            Regex("- ☐ \\d{8}_许愿_1_.+\\.md（\\d+ 字）").findAll(ledger.readText()).toList().size)
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
    }

    private fun receivedSingleFile(): String =
        deliveredFiles().single().relativeTo(workspace).invariantSeparatorsPath

    // ── M4：业务台账写失败（正式文件已落）——核心缺陷 ─────────────────────

    @Test
    fun `M4_业务台账写失败_重试不产生重复正式文件且只补一次台账`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wish = "我想要一个能把想法变成微头条的流程"
        val wishId = submitToGray(p, wish, WishProduct.CONTENT)
        val ledger = File(workspace, "产物/台账.md")
        val oldLedger = ledger.readText()
        // appendLedger 的原子写临时文件被目录占住 ⇒ writeText 真 IO 失败；主台账保持可读。
        val saved = blockWithDir(File(workspace, "产物/台账.md.tmp"))

        val failed = useToThreshold(p, wishId)
        assertTrue("台账写失败不许报成功，实际：$failed", failed is WishOutcome.PromoteFailed)
        assertEquals("正式文件已落（部分成功）", 1, deliveredFiles().size)
        assertEquals("台账老内容一字未变", oldLedger, ledger.readText())
        assertFalse("不许落 PROMOTED", stagesOf(wishId).contains(WishStage.PROMOTED))
        val frozen = receiptOf(wishId)!!
        assertTrue("交付步已记", frozen.formalDone)
        assertFalse("业务账步未记", frozen.ledgerDone)
        assertEquals("冻结落点就是那份已落正式文件", frozen.target, receivedSingleFile())

        unblock(File(workspace, "产物/台账.md.tmp"), saved)
        val recovered = p.retryPromote(wishId)
        assertTrue("补台账后要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("重试绝不产生第二份正式文件", 1, deliveredFiles().size)
        assertEquals("仍是冻结的那一份", frozen.target, receivedSingleFile())
        val after = ledger.readText()
        assertTrue("老台账逐字保留", after.startsWith(oldLedger))
        assertEquals("许愿台账行只一行", 1,
            Regex("- ☐ \\d{8}_许愿_1_.+\\.md（\\d+ 字）").findAll(after).toList().size)
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
        assertEquals("事务已提交", true, receiptOf(wishId)!!.committed)
    }

    // ── M5：机器台账写失败（业务台账已落）──────────────────────────────────

    @Test
    fun `M5_机器台账写失败_重试不重复正式文件业务账与PROMOTED`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wish = "我想要一个能把想法变成微头条的流程"
        val wishId = submitToGray(p, wish, WishProduct.CONTENT)
        val machineLedger = WishLedger.fileIn(workspace)
        val saved = blockWithDir(machineLedger)

        val failed = useToThreshold(p, wishId)
        assertTrue("机器账写失败不许报成功，实际：$failed", failed is WishOutcome.PromoteFailed)
        assertEquals("正式文件已落", 1, deliveredFiles().size)
        val frozen = receiptOf(wishId)!!
        assertTrue("正式＋业务账已完成", frozen.deliverablesDone)
        assertFalse("机器账未提交", frozen.machineDone)

        unblock(machineLedger, saved)
        val recovered = p.retryPromote(wishId)
        assertTrue("重放后要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("正式文件仍只一份", 1, deliveredFiles().size)
        assertEquals("仍是冻结落点", frozen.target, receivedSingleFile())
        assertEquals("业务台账许愿行只一行", 1,
            Regex("- ☐ \\d{8}_许愿_1_.+\\.md（\\d+ 字）").findAll(
                File(workspace, "产物/台账.md").readText(),
            ).toList().size)
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
        assertEquals("事务已提交", true, receiptOf(wishId)!!.committed)
    }

    // ── M6：成功后的重放幂等 ───────────────────────────────────────────────

    @Test
    fun `M6_转正成功后重放_不重复写文件与账且返回一致`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val first = useToThreshold(p, wishId)
        assertTrue("首次转正：$first", first is WishOutcome.Promoted)
        val frozen = receiptOf(wishId)!!

        val again1 = p.retryPromote(wishId)
        val again2 = p.retryPromote(wishId)
        assertTrue("重放1仍报已转正：$again1", again1 is WishOutcome.Promoted)
        assertTrue("重放2仍报已转正：$again2", again2 is WishOutcome.Promoted)
        assertEquals("正式文件只一份", 1, deliveredFiles().size)
        assertEquals("落点不变", frozen.target, receivedSingleFile())
        assertEquals("台账许愿行只一行", 1,
            Regex("- ☐ \\d{8}_许愿_1_.+\\.md（\\d+ 字）").findAll(
                File(workspace, "产物/台账.md").readText(),
            ).toList().size)
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
    }

    // ── M7：小说转正落盘失败与恢复 ─────────────────────────────────────────

    @Test
    fun `M7_小说正式章写盘失败_不报成功且重试只落一章`() {
        val book = File(workspace, "小说/测试书").apply { mkdirs() }
        File(book, "book.json").writeText(
            "{\"format\":\"zhengdao-novel/1\",\"title\":\"测试书\",\"outline\":\"少年上山学艺\"," +
                "\"chapterTargetWords\":3000,\"characters\":[{\"name\":\"阿岩\",\"desc\":\"樵夫\"}]}",
            Charsets.UTF_8,
        )
        val bodyDir = File(book, "正文").apply { mkdirs() }
        File(bodyDir, "第一章.md").writeText("第一章　上山。\n" + "山道很长，走到天黑才到山门。\n".repeat(30))

        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把大纲变成正文的书", WishProduct.NOVEL)
        // 目标章名由事务冻结：先造一个「正文/第001章-许愿.md」同名目录占位
        val blocked = File(bodyDir, "第002章-许愿.md")
        val saved = blockWithDir(blocked)

        val failed = useToThreshold(p, wishId)
        assertTrue("写盘失败不许报成功：$failed", failed is WishOutcome.PromoteFailed)
        assertFalse("不许落 PROMOTED", stagesOf(wishId).contains(WishStage.PROMOTED))
        assertEquals("冻结落点就是受阻路径", blocked.relativeTo(workspace).invariantSeparatorsPath,
            receiptOf(wishId)!!.target)

        unblock(blocked, saved)
        val recovered = p.retryPromote(wishId)
        assertTrue("恢复后要转正：$recovered", recovered is WishOutcome.Promoted)
        assertEquals("真书正文只有旧章＋一章许愿", 2,
            bodyDir.listFiles { it.isFile }!!.size)
        assertEquals("PROMOTED 只一行", 1, promotedCount(wishId))
        assertEquals("事务已提交", true, receiptOf(wishId)!!.committed)
    }
    // ── 1524：目标路径边界攻击矩阵（真盘行为，不只源码正则） ──────────────

    @Test
    fun `1524_攻击_target语法越界与非法字符_一律failClosed且不写盘`() {
        val p = pipeline()
        val outside = newTemp("zd-w1524-out")
        val targets = listOf(
            "../${outside.name}/逃逸.md",
            "产物/../${outside.name}/逃逸.md",
            File(outside, "绝对路径.md").absolutePath,
            "C:/Windows/Temp/zd1524_逃逸.md",
            "/tmp/zd1524_逃逸.md",
            "产物\\20261228_许愿_1_逃逸.md",
            "产物//20261228_许愿_1_逃逸.md",
            "产物/./20261228_许愿_1_逃逸.md",
            "产物/20261228_许愿_1_逃逸.md/",
            "产物/20261228_许愿_1_逃逸\u0001.md",
            "",
        )
        for (target in targets) {
            val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
            val receipt = seedRawReceipt(wishId, WishProduct.CONTENT, target)
            val before = receipt.readBytes()
            val outcome = useToThreshold(p, wishId)
            assertTrue("攻击 target=[$target] 必须失败，实际：$outcome", outcome is WishOutcome.PromoteFailed)
            assertFalse("失败不得落 PROMOTED：$target", stagesOf(wishId).contains(WishStage.PROMOTED))
            assertTrue("原凭据字节不得变：$target", before.contentEquals(receipt.readBytes()))
            assertEquals("失败不得落正式文件：$target", 0, deliveredFiles().size)
        }
        assertTrue("外部目录不得出现任何文件", outside.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `1524_攻击_target必须按产品规则重新推导_不符failClosed`() {
        assertTrue(WishPromoteTx.isValidTarget(WishProduct.SKILL, "技能/整理书稿/SKILL.md"))
        assertTrue(WishPromoteTx.isValidTarget(WishProduct.CONTENT, "产物/20261228_许愿_1_测试稿.md"))
        assertTrue(WishPromoteTx.isValidTarget(WishProduct.CONTENT, "产物/20261228_许愿_1_测试稿_2.md"))
        assertTrue(WishPromoteTx.isValidTarget(WishProduct.NOVEL, "小说/测试书/正文/第001章-许愿.md"))
        assertFalse(WishPromoteTx.isValidTarget(WishProduct.CONTENT, "产物/随便写的.md"))
        assertFalse(WishPromoteTx.isValidTarget(WishProduct.CONTENT, "技能/整理书稿/SKILL.md"))
        assertFalse(WishPromoteTx.isValidTarget(WishProduct.SKILL, "技能/../SKILL.md"))
        assertFalse(WishPromoteTx.isValidTarget(WishProduct.NOVEL, "小说/测试书/正文/第0章-许愿.md"))
        assertFalse(WishPromoteTx.isValidTarget(WishProduct.NOVEL, "小说/测试书/正文/第001章-许愿.txt"))

        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val receipt = seedRawReceipt(wishId, WishProduct.CONTENT, "产物/随便写的.md")
        val before = receipt.readBytes()
        val outcome = useToThreshold(p, wishId)
        assertTrue("规则不符的目标必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertTrue("原凭据字节不得变", before.contentEquals(receipt.readBytes()))
        assertEquals("不得退回 freshTarget 落正式文件", 0, deliveredFiles().size)

        val p2 = WishPipeline(workspace, ports()) { 2_000_000L }
        val wish = "把工作区里的 .md 合并成一本"
        val skillWish = submitToGray(p2, wish, WishProduct.SKILL)
        readySkillForPromotion(wish)
        val wrong = seedRawReceipt(skillWish, WishProduct.SKILL, "技能/别的技能/SKILL.md")
        val wrongBefore = wrong.readBytes()
        val wrongOutcome = useToThreshold(p2, skillWish)
        assertTrue("技能目标与本次技能名不符必须拒绝：$wrongOutcome", wrongOutcome is WishOutcome.PromoteFailed)
        assertTrue("技能原凭据字节不得变", wrongBefore.contentEquals(wrong.readBytes()))
        assertFalse("不得写别的技能目录", File(workspace, "技能/别的技能").exists())
    }

    @Test
    fun `1524_攻击_内容产物目录链接逃逸_目标不存在也拒绝`() {
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val outside = newTemp("zd-w1524-out")
        assertTrue("要能创建目录链接/联接点", createDirLink(File(workspace, "产物"), outside))
        val outcome = useToThreshold(p, wishId)
        assertTrue("父目录被链接时转正必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertFalse(stagesOf(wishId).contains(WishStage.PROMOTED))
        assertFalse("不得写凭据", WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId)).exists())
        assertTrue("outside 不得出现文件", outside.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `1524_攻击_小说正文目录链接逃逸_目标不存在也拒绝`() {
        val book = File(workspace, "小说/测试书").apply { mkdirs() }
        File(book, "book.json").writeText(
            "{\"format\":\"zhengdao-novel/1\",\"title\":\"测试书\",\"outline\":\"少年上山学艺\"," +
                "\"chapterTargetWords\":3000,\"characters\":[{\"name\":\"阿岩\",\"desc\":\"樵夫\"}]}",
            Charsets.UTF_8,
        )
        val bodyDir = File(book, "正文").apply { mkdirs() }
        File(bodyDir, "第一章.md").writeText("第一章　上山。\n" + "山道很长，走到天黑才到山门。\n".repeat(30))
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把大纲变成正文的书", WishProduct.NOVEL)
        val outside = newTemp("zd-w1524-out")
        val moved = newTemp("zd-w1524-bodyold")
        assertTrue("移走正文旧章", File(bodyDir, "第一章.md").renameTo(File(moved, "第一章.md")))
        assertTrue("清掉正文目录", bodyDir.delete())
        assertTrue("要能创建正文目录链接/联接点", createDirLink(bodyDir, outside))
        val outcome = useToThreshold(p, wishId)
        assertTrue("正文目录被链接时转正必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertFalse(stagesOf(wishId).contains(WishStage.PROMOTED))
        assertFalse("不得写凭据", WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId)).exists())
        assertTrue("outside 不得出现文件", outside.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `1524_攻击_技能目录链接逃逸_拒绝`() {
        val p = pipeline()
        val wish = "把工作区里的 .md 合并成一本"
        val wishId = submitToGray(p, wish, WishProduct.SKILL)
        readySkillForPromotion(wish)
        val outside = newTemp("zd-w1524-out")
        val moved = newTemp("zd-w1524-skillold")
        val skillRoot = File(workspace, "技能")
        assertTrue("移走技能目录", skillRoot.renameTo(File(moved, "技能")))
        assertTrue("要能创建技能目录链接/联接点", createDirLink(skillRoot, outside))
        val outcome = useToThreshold(p, wishId)
        assertTrue("技能目录被链接时转正必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertFalse(stagesOf(wishId).contains(WishStage.PROMOTED))
        assertFalse("不得写凭据", WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId)).exists())
        assertTrue("outside 不得出现文件", outside.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `1524_攻击_目标位置被重解析点替换_拒绝且外部不变`() {
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val outside = newTemp("zd-w1524-out")
        val productDir = File(workspace, "产物").apply { mkdirs() }
        val target = "产物/20261229_许愿_1_目标链.md"
        assertTrue("要能创建目标位置联接点", createDirLink(File(productDir, "20261229_许愿_1_目标链.md"), outside))
        val receipt = seedRawReceipt(wishId, WishProduct.CONTENT, target)
        val before = receipt.readBytes()
        val outcome = useToThreshold(p, wishId)
        assertTrue("目标位置被链接替换必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertFalse(stagesOf(wishId).contains(WishStage.PROMOTED))
        assertTrue("原凭据字节不得变", before.contentEquals(receipt.readBytes()))
        assertTrue("外部目录不得出现文件", outside.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `1524_攻击_凭据文件被重解析点替换_拒绝读写且外部不变`() {
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val outside = newTemp("zd-w1524-cred")
        val sentinel = File(outside, "sentinel.txt").apply { writeText("outside-orig", Charsets.UTF_8) }
        val credFile = WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId))
        assertTrue("要能创建凭据位置联接点", createDirLink(credFile, outside))
        val before = sentinel.readBytes()
        val outcome = useToThreshold(p, wishId)
        assertTrue("凭据被链接替换必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertFalse(stagesOf(wishId).contains(WishStage.PROMOTED))
        assertTrue("外部哨兵字节不得变", before.contentEquals(sentinel.readBytes()))
        assertEquals(listOf("sentinel.txt"), outside.listFiles().orEmpty().map { it.name })
        assertEquals(0, deliveredFiles().size)
        val rec = WishPromoteReceipt(
            WishPromoteTx.keyOf(wishId), wishId, "CONTENT", "产物/20261229_许愿_1_合法.md",
        )
        assertFalse("直接写凭据也必须拒绝", WishPromoteTx.write(workspace, rec))
        assertTrue("读凭据必须识别为非法", WishPromoteTx.readState(workspace, rec.eventKey) is WishReceiptRead.Invalid)
    }

    @Test
    fun `1524_攻击_凭据目录被重解析点替换_不改外部凭据不fresh`() {
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val outside = newTemp("zd-w1524-cred-dir")
        val key = WishPromoteTx.keyOf(wishId)
        val credName = WishPromoteTx.fileIn(workspace, key).name
        val evilReceipt = File(outside, credName)
        evilReceipt.writeText(
            "{\"eventKey\":\"$key\",\"wishId\":\"$wishId\",\"product\":\"CONTENT\"," +
                "\"target\":\"产物/20261229_许愿_1_外部凭据.md\",\"formalDone\":false," +
                "\"ledgerDone\":false,\"machineDone\":false}",
            Charsets.UTF_8,
        )
        val before = evilReceipt.readBytes()
        val transDir = File(workspace, "许愿/_转正事务")
        if (transDir.exists()) assertTrue(transDir.deleteRecursively())
        assertTrue("要能创建凭据目录联接点", createDirLink(transDir, outside))
        val outcome = useToThreshold(p, wishId)
        assertTrue("凭据目录被链接替换必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertTrue("外部凭据字节不得变", before.contentEquals(evilReceipt.readBytes()))
        assertFalse("不得落外部凭据指定的正式文件", File(workspace, "产物/20261229_许愿_1_外部凭据.md").exists())
        assertEquals(0, deliveredFiles().size)
        assertTrue(WishPromoteTx.readState(workspace, key) is WishReceiptRead.Invalid)
    }

    @Test
    fun `1524_攻击_工作区自身被重解析点替换_拒绝并零写盘`() {
        val victim = newTemp("zd-w1524-victim")
        val linkWs = File(workspace.parentFile, "zd-w1524-linkws-${System.nanoTime()}")
        assertTrue("要能创建工作区联接点", createDirLink(linkWs, victim))
        allRoots += linkWs
        val target = "产物/20261229_许愿_1_合法.md"
        assertTrue("工作区为链接时不得解析目标", WishPromoteTx.safeTargetFile(linkWs, WishProduct.CONTENT, target) == null)
        val key = WishPromoteTx.keyOf("w1524-ws")
        assertTrue(WishPromoteTx.readState(linkWs, key) is WishReceiptRead.Invalid)
        val rec = WishPromoteReceipt(key, "w1524-ws", "CONTENT", target)
        assertFalse(WishPromoteTx.write(linkWs, rec))
        assertTrue(victim.listFiles().orEmpty().isEmpty())

        val draft = File(victim, "许愿/w1524-ws/草稿/草稿卡.md")
        draft.parentFile?.mkdirs()
        draft.writeText("标题：许愿草稿\n依据：x\n" + "正文".repeat(60), Charsets.UTF_8)
        val before = treeSnapshot(victim)
        val io = WishIOWiring.ports(
            workspace = linkWs,
            persona = PersonaFiles(projectRoot = personaProj, globalRoot = personaGlob),
            cacheRoot = cacheRoot,
            readSkillAsset = { null },
            stamp = { "20261228-010000" },
            citationMessages = citationMessages(),
        )
        val ctx = WishContext("w1524-ws", "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        assertFalse("工作区为链接时真转正必须拒绝", io.doPromote(ctx))
        assertEquals("外部目录不得被写任何字节", before, treeSnapshot(victim))
    }

    @Test
    fun `1524_旧凭据_内容相对落点按原落点兼容`() {
        seedOldBusinessLedger()
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val legacyTarget = "产物/20261228_许愿_1_旧版落点.md"
        val receiptFile = seedRawReceipt(wishId, WishProduct.CONTENT, legacyTarget)
        val outcome = useToThreshold(p, wishId)
        assertTrue("合法旧相对凭据要兼容：$outcome", outcome is WishOutcome.Promoted)
        val formal = File(workspace, legacyTarget)
        assertTrue("应落原冻结落点", formal.isFile)
        assertEquals(
            "不得另造当日新落点",
            listOf(legacyTarget),
            deliveredFiles().map { it.relativeTo(workspace).invariantSeparatorsPath },
        )
        assertTrue("业务台账记的是旧落点名", File(workspace, "产物/台账.md").readText(Charsets.UTF_8).contains("旧版落点.md"))
        assertEquals(true, receiptOf(wishId)!!.committed)
        assertTrue(receiptFile.isFile)
    }

    @Test
    fun `1524_旧凭据_技能相对落点按原落点兼容`() {
        val p = pipeline()
        val wish = "把工作区里的 .md 合并成一本"
        val wishId = submitToGray(p, wish, WishProduct.SKILL)
        val name = requireNotNull(WishWiring.skillName(wish))
        val file = readySkillForPromotion(wish)
        val target = file.relativeTo(workspace).invariantSeparatorsPath
        assertTrue(target.endsWith("/SKILL.md"))
        seedRawReceipt(wishId, WishProduct.SKILL, target)
        val outcome = useToThreshold(p, wishId)
        assertTrue("合法旧技能相对凭据要兼容：$outcome", outcome is WishOutcome.Promoted)
        assertEquals("active", SkillStore.statusOf(file.readText(Charsets.UTF_8)))
        assertEquals(1, file.parentFile!!.listFiles { it.name.contains(SkillStore.BACKUP_MARK) }!!.size)
        assertEquals(
            1,
            SkillPromote.promoteLines(workspace, personaGlob).count {
                it.name == name && it.action == SkillPromote.ACTION_PROMOTE
            },
        )
        assertEquals(true, receiptOf(wishId)!!.committed)
    }

    @Test
    fun `1524_既有凭据损坏或事件键不符_不freshTarget不改凭据`() {
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val f = WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wishId))
        f.parentFile?.mkdirs()
        f.writeText("{broken-json", Charsets.UTF_8)
        val before = f.readBytes()
        val first = useToThreshold(p, wishId)
        assertTrue("损坏凭据必须拒绝：$first", first is WishOutcome.PromoteFailed)
        assertTrue("损坏凭据字节不得改", before.contentEquals(f.readBytes()))
        assertEquals("不得 freshTarget 落正式文件", 0, deliveredFiles().size)

        val p2 = WishPipeline(workspace, ports()) { 2_000_000L }
        val wish2 = submitToGray(p2, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val f2 = WishPromoteTx.fileIn(workspace, WishPromoteTx.keyOf(wish2))
        f2.parentFile?.mkdirs()
        val wrongKey = JSONObject()
            .put("eventKey", "not-the-key")
            .put("wishId", wish2)
            .put("product", "CONTENT")
            .put("target", "产物/20261229_许愿_1_合法名.md")
            .put("formalDone", false)
            .put("ledgerDone", false)
            .put("machineDone", false)
        f2.writeText(wrongKey.toString() + "\n", Charsets.UTF_8)
        val before2 = f2.readBytes()
        val second = useToThreshold(p2, wish2)
        assertTrue("事件键不符必须拒绝：$second", second is WishOutcome.PromoteFailed)
        assertTrue("事件键不符原文件不得改", before2.contentEquals(f2.readBytes()))
        assertEquals(0, deliveredFiles().size)
    }

    @Test
    fun `1524_既有凭据目标被链接偷换_不写旧目标不fresh`() {
        val p = pipeline()
        val wishId = submitToGray(p, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val outside = newTemp("zd-w1524-oldout")
        val oldName = "20261229_许愿_1_旧目标.md"
        val oldFile = File(outside, oldName).apply { writeText("旧目标原字节", Charsets.UTF_8) }
        assertTrue("要能创建产物目录联接点", createDirLink(File(workspace, "产物"), outside))
        val receipt = seedRawReceipt(wishId, WishProduct.CONTENT, "产物/$oldName")
        val before = receipt.readBytes()
        val outcome = useToThreshold(p, wishId)
        assertTrue("旧凭据目标被链接偷换必须拒绝：$outcome", outcome is WishOutcome.PromoteFailed)
        assertEquals("旧目标原字节不得改", "旧目标原字节", oldFile.readText(Charsets.UTF_8))
        assertEquals("外部目录不得多文件", listOf(oldName), outside.listFiles().orEmpty().map { it.name })
        assertTrue("原凭据字节不得改", before.contentEquals(receipt.readBytes()))
    }

}
