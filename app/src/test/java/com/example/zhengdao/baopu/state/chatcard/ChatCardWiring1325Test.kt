// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十五批 · 接线／幂等／未完成批次的判据与夹具。
//
// R1 生产调用点按 file:行 钉住（只测调用不算）／R2 真实对话出处读数／R3 同句只一条／
// R4 未完成可识别＋二选一／R5 不覆盖已定值（承 1272）／R6 公开面零变化／R7 报告首行 DONE。
// 每条判据都喂坏例子：F1 删生产调用、F2 同句两条、F3 计划态当成功，判据必须红。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict
import com.example.zhengdao.baopu.state.form.FormFixtures
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCardWiring1325Test {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val asOf = "2026-12-12"
    private val ctx = ChatContext(work, roleId)
    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanup() {
        tempDirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun newRoot(): File =
        Files.createTempDirectory("chatcard-1325-").toFile().also { tempDirs += it }

    private fun cardBytes(root: File): ByteArray? =
        CardSheetTemplate.cardFile(root, work, roleId).takeIf { it.isFile }?.readBytes()

    private fun ledgerFile(root: File): File = File(root, ChatCardLedger.rel(work, roleId))

    private fun ledger(root: File): ChatLedger =
        (ChatCardLedger.load(root, work, roleId) as LedgerLoad.Ok).ledger

    private fun capture(root: File, text: String, tid: String): ChatTurn =
        ChatCardWiring.capture(root, ctx, text, asOf, tid)

    // ── R1 / F1：生产调用点 ────────────────────────────────────────────

    /**
     * 判据只认真实源码：send 的函数范围内出现 chatCardTurn(text)，且私有函数里确实调了
     * ChatCardWiring.capture。范围用相邻函数签名夹住，不去猜大括号（参数表里的默认值
     * 会把「第一个 {」骗成函数体）。
     */
    private data class WiringProbe(
        val found: Boolean,
        val line: Int,
        val captureInWiring: Boolean,
        val contextGuard: Boolean,
    )

    private fun probeWiring(code: String): WiringProbe {
        val sendAt = code.indexOf("fun send(text: String")
        val nextAt = code.indexOf("fun recordTopicRound(", sendAt + 1)
        val callAt = code.indexOf("chatCardTurn(text)", sendAt + 1)
        val inSend = sendAt >= 0 && nextAt > sendAt && callAt > sendAt && callAt < nextAt
        val turnAt = code.indexOf("private fun chatCardTurn(text: String)")
        val turnEnd = code.indexOf("private fun chatCardScanUnfinished()", turnAt + 1)
        val capAt = code.indexOf("ChatCardWiring.capture(", turnAt + 1)
        val ctxAt = code.indexOf("ChatCardWiring.contextOf(", turnAt + 1)
        val guardAt = code.indexOf("?: return", turnAt + 1)
        val inTurn = turnAt >= 0 && turnEnd > turnAt &&
            capAt > turnAt && capAt < turnEnd && ctxAt > turnAt && ctxAt < turnEnd && guardAt > turnAt && guardAt < turnEnd
        return WiringProbe(
            found = inSend && inTurn,
            line = if (callAt >= 0) code.substring(0, callAt).count { it == '\n' } + 1 else -1,
            captureInWiring = inTurn,
            contextGuard = inTurn,
        )
    }

    @Test
    fun r1_productionCallPoint_exists_notOnlyInTests() {
        val source = File(
            FormFixtures.repoRoot(),
            "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuChatController.kt",
        )
        assertTrue("生产文件须存在：${source.path}", source.isFile)
        val code = source.readText()
        val probe = probeWiring(code)
        assertTrue("send 里必须有真实调用（file:行=${probe.line}）", probe.found)
        assertTrue("chatCardTurn 里必须调 ChatCardWiring.capture", probe.captureInWiring)
        assertTrue("拿不到上下文必须 ?: return（不传空）", probe.contextGuard)
        println("R1 生产调用点：${source.name}:${probe.line} chatCardTurn(text)；capture/contextGuard 均在生产函数体内")

        // F1 红臂：把生产那一行抹掉（等价于「只有测试调用」）⇒ 判据必须红。
        val noProduction = code.replace(Regex("""        chatCardTurn\(text\)\r?\n"""), "")
        assertFalse("F1 只留测试调用 ⇒ 必须红", probeWiring(noProduction).found)
        println("F1 变异：删掉生产调用 ⇒ found=${probeWiring(noProduction).found}（红在 send 范围）")
    }

    // ── R2：真实对话出处读数 ───────────────────────────────────────────

    @Test
    fun r2_oneRealTurn_captures_withChatSource() {
        val root = newRoot()
        val out = capture(root, "他 178、抽烟", "t1")
        assertTrue("一条真实对话应被接线捕获：$out", out is ChatTurn.Done)
        val live = ledger(root).live()
        assertTrue("账本须有 chat(...) 出处", live.all { it.source.startsWith("chat(") && it.source.endsWith(")") })
        assertTrue(live.any { it.display.contains("身高 178") })
        assertTrue(live.any { it.label == "抽烟" })
        assertTrue(ChatCardChecks.f3Source(live).all { it.verdict == SheetVerdict.PASS })
        println("R2 接线捕获：账本 ${live.size} 条，source=${live.first().source}，卡 heightCm=${ChatCardFlow.currentValues(root, ctx)["heightCm"]}")
    }

    // ── R3 / F2：幂等 ──────────────────────────────────────────────────

    @Test
    fun r3_sameUtteranceTwice_ledgerOnlyOneEntry() {
        val root = newRoot()
        // 17 岁是强签：1272 的 pending 分支本来不查账本，最容易重复落，拿它当幂等硬例。
        val first = capture(root, "他 17 岁", "t1")
        assertTrue(first is ChatTurn.Done)
        val before = ledgerFile(root).readBytes()

        val second = capture(root, "他 17 岁", "t2")
        assertTrue("同句重发应整轮短路：$second", second is ChatTurn.Nothing)
        assertNull(second.hint)
        assertEquals(1, ledger(root).entries.size)
        assertArrayEquals("同句重发一个字节都不改", before, ledgerFile(root).readBytes())

        val keys = ledger(root).entries.map { it.dedupeKey }
        assertEquals(1, keys.size)
        assertTrue("幂等指纹不许是空串", keys.first().isNotBlank())
        // 负例在 r3b：换个句子指纹必须不同（否则是常量指纹的假幂等）。
        println("R3 同句两次：账本仍 1 条，指纹=${keys.first()}，字节 ${before.size} 前后相同")
    }

    @Test
    fun r3b_differentUtterances_getDifferentFingerprints() {
        val root = newRoot()
        capture(root, "他 17 岁", "t1")
        capture(root, "他 18 岁", "t2")
        val keys = ledger(root).entries.map { it.dedupeKey }
        assertEquals(2, keys.size)
        assertFalse("两句不同话 ⇒ 指纹必须不同", keys[0] == keys[1])
        println("R3b 异句指纹：$keys")
    }

    // ── R4 / F3：未完成批次与二选一 ────────────────────────────────────

    /** 模拟「写完卡、进程被杀」的磁盘形态：卡在、账本回执退回 planned。 */
    private fun killAfterCard(root: File): String {
        val done = capture(root, "他 178、抽烟", "t1") as ChatTurn.Done
        val l = ledger(root)
        val planned = ChatLedger(l.work, l.roleId, l.entries.map { it.copy(status = ChatEntryStatus.PLANNED) })
        assertTrue(ChatCardLedger.save(root, planned))
        assertEquals("卡必须已经写好", "178", ChatCardFlow.currentValues(root, ctx)["heightCm"])
        return done.batchId
    }

    @Test
    fun r4_unfinishedBatch_recognized_andRecoverable_bothWays() {
        val rootA = newRoot()
        val batch = killAfterCard(rootA)
        val found = ChatCardFlow.unfinished(rootA, ctx)
        assertEquals(1, found.size)
        assertEquals(batch, found.first().batchId)
        assertEquals(2, found.first().planned)
        println("R4 重启识别：批 $batch 未完成，字段=${found.first().fields}，卡 heightCm=178（没静默当成功）")

        // 选项一：按卡为准 ⇒ 追认账本，卡不动。
        val adopt = ChatCardFlow.recover(rootA, ctx, batch, asOf, RecoveryChoice.ADOPT_CARD)
        assertTrue("按卡为准应成功：$adopt", adopt is ChatRecovery.Done)
        assertTrue(ChatCardFlow.unfinished(rootA, ctx).isEmpty())
        assertEquals("178", ChatCardFlow.currentValues(rootA, ctx)["heightCm"])
        assertTrue(ledger(rootA).entries.all { it.status != ChatEntryStatus.PLANNED })
        println("R4 按卡为准：${(adopt as ChatRecovery.Done).hint}")

        // 选项二：按账本回滚 ⇒ 卡上计划值清回去，账本标 undone。
        val rootB = newRoot()
        val batchB = killAfterCard(rootB)
        val rollback = ChatCardFlow.recover(rootB, ctx, batchB, asOf, RecoveryChoice.ROLLBACK_LEDGER)
        assertTrue("按账本回滚应成功：$rollback", rollback is ChatRecovery.Done)
        assertTrue(ChatCardFlow.unfinished(rootB, ctx).isEmpty())
        assertNull("回滚后卡上身高应回到 absent", ChatCardFlow.currentValues(rootB, ctx)["heightCm"])
        assertTrue(ledger(rootB).entries.all { it.status == ChatEntryStatus.UNDONE })
        println("R4 按账本回滚：${(rollback as ChatRecovery.Done).hint}")

        // 负例：没有 planned 的账本不许报「未完成」（判据不能恒真）。
        assertFalse("已收口的批次不该再报未完成", ChatCardFlow.unfinished(rootB, ctx).isNotEmpty())
        assertTrue("已收口再恢复应拒", ChatCardFlow.recover(rootB, ctx, batchB, asOf, RecoveryChoice.ADOPT_CARD) is ChatRecovery.Refused)
    }

    // ── R5：不覆盖已定值（承 1272） ───────────────────────────────────

    @Test
    fun r5_conflict_staysPending_cardUntouched_afterWiring() {
        val root = newRoot()
        capture(root, "他 178", "t1")
        val before = cardBytes(root)!!
        val conflict = capture(root, "他 188 了", "t2") as ChatTurn.Done
        assertArrayEquals("接线不许覆盖已定值", before, cardBytes(root))
        assertEquals("178", ChatCardFlow.currentValues(root, ctx)["heightCm"])
        assertTrue(conflict.pending.any { it.fieldId == "heightCm" && it.value == "188" && it.otherValue == "178" })
        assertTrue(ChatCardChecks.f1Overwrite(ledger(root), ChatCardFlow.currentValues(root, ctx))
            .all { it.verdict == SheetVerdict.PASS })
        println("R5 接线后冲突：卡仍 178（字节 ${before.size} 不变），188 只落待核")
    }

    // ── R6 / R7：硬规七与报告首行 ─────────────────────────────────────

    @Test
    fun r6_chatcardPackage_stillInternal_andSixFiles() {
        val pkg = File(
            FormFixtures.repoRoot(),
            "app/src/main/java/com/example/zhengdao/baopu/state/chatcard",
        )
        val files: List<File> = pkg.listFiles { f -> f.isFile && f.extension == "kt" }
            ?.sortedBy { it.name } ?: emptyList()
        assertEquals("本包仍须 6 个源文件（新类型写在既有文件里）", 6, files.size)
        val decl = Regex("""^(?:public|private|protected|internal|open|abstract|sealed|data|enum|annotation|class|interface|object|fun|val|var|const)\b""")
        val leaked = ArrayList<String>()
        files.forEach { f ->
            f.readLines().forEachIndexed { i, raw ->
                val line = raw.trimEnd()
                if (line.isEmpty() || line.startsWith("//") || line.startsWith("package") ||
                    line.startsWith("import") || line.startsWith("}")
                ) return@forEachIndexed
                if (decl.containsMatchIn(line) && !line.startsWith("internal ")) leaked += "${f.name}:${i + 1}"
            }
        }
        assertTrue("公开面零变化：顶层声明越界 $leaked", leaked.isEmpty())
        println("R6 本包 ${files.size} 文件，顶层声明越界 ${leaked.size} 条")
    }

    @Test
    fun r7_reportFirstLineIsDone() {
        val report = File(FormFixtures.repoRoot(), "docs/批次报告/1325-交付-2026-12-12.md")
        assertTrue("交付报告须在 ${report.path}", report.isFile)
        val first = report.readLines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 开头，实为「$first」", first.startsWith("DONE"))
        println("R7 报告首行：$first")
    }
}
