// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 行为判据：真临时目录、真卡.json、真账本。
//
// 不用「源码里有没有某个词」代替行为：每一条都从磁盘读回来看值，冲突时逐字节比卡。
// 判据与夹具的对应：
//   R1 无上下文不落（F2）／R2 卡空弱签落且标出处（F3）／R3 一致零写入
//   R4 冲突待核不覆盖（F1）／R5 轻提示不打断并给读数／R6 一键撤回
//   R7 跨章节不漂／R10 红线强签
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ChatCardFlowTest {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val ctx = ChatContext(work, roleId)
    private val asOf = "2026-12-10"
    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanup() {
        tempDirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun newRoot(): File =
        Files.createTempDirectory("chatcard-1272-").toFile().also { tempDirs += it }

    private fun cardFile(root: File): File = CardSheetTemplate.cardFile(root, work, roleId)

    private fun cardBytes(root: File): ByteArray? = cardFile(root).takeIf { it.isFile }?.readBytes()

    private fun ledgerFile(root: File): File = File(root, ChatCardLedger.rel(work, roleId))

    private fun ledgerBytes(root: File): ByteArray? = ledgerFile(root).takeIf { it.isFile }?.readBytes()

    private fun ledger(root: File): ChatLedger =
        (ChatCardLedger.load(root, work, roleId) as LedgerLoad.Ok).ledger

    private fun turn(root: File, text: String, tid: String): ChatTurn =
        ChatCardFlow.onUtterance(root, ctx, text, asOf, tid)

    private fun values(root: File): Map<String, String> = ChatCardFlow.currentValues(root, ctx)

    // ── R1 / F2 ────────────────────────────────────────────────────────

    @Test
    fun r1_noContext_refuses_andTouchesNothing() {
        val root = newRoot()
        val noWork = ChatCardFlow.onUtterance(root, ChatContext(null, roleId), "他 178", asOf, "t1")
        assertTrue(noWork is ChatTurn.Refused)
        assertEquals(ChatCardGate.CODE_NO_WORK, (noWork as ChatTurn.Refused).code)
        assertTrue(noWork.hint!!.contains("先选作品"))

        val noRole = ChatCardFlow.onUtterance(root, ChatContext(work, ""), "他 178", asOf, "t2")
        assertTrue(noRole is ChatTurn.Refused)
        assertEquals(ChatCardGate.CODE_NO_ROLE, (noRole as ChatTurn.Refused).code)
        assertTrue(noRole.hint!!.contains("先选角色"))

        // 一个字节都没落：角色目录都没建
        assertFalse(File(root, WorkScopePaths.roleDir(work, roleId)).exists())
        assertNull(cardBytes(root))
        assertNull(ledgerBytes(root))

        val red = ChatCardChecks.r1Context(ChatContext(null, roleId))
        assertEquals(SheetVerdict.RED, red.verdict)
        assertEquals(ChatCardChecks.CODE_NO_CONTEXT, red.code)
        println("R1/F2 无上下文 ⇒ 拒=${(noWork as ChatTurn.Refused).code}，卡=无，账本=无；判据=${red.code}")
    }

    // ── R2 / F3 ────────────────────────────────────────────────────────

    @Test
    fun r2_emptyCard_weakSignLands_withSource() {
        val root = newRoot()
        val out = turn(root, "他 178、肩宽、左脚有旧疤、抽烟", "t1")
        assertTrue("第一句应落卡：$out", out is ChatTurn.Done)
        val done = out as ChatTurn.Done

        val v = values(root)
        assertEquals("178", v["heightCm"])
        assertEquals("宽", v["frame"])
        // 疤／抽烟：1207 明标没有读者／没有闭集 ⇒ 只进账本，不伪造卡字段
        assertNull(v["surfaceMarks"])
        assertNull(v["smoking"])

        val live = ledger(root).live()
        assertEquals(4, live.size)
        assertTrue(live.all { it.source.startsWith("chat(") && it.quote.length <= 20 })
        assertTrue(live.filter { it.tier == FactTier.LEDGER }.map { it.label }.containsAll(listOf("疤痣斑", "抽烟")))
        assertTrue(ChatCardChecks.f3Source(live).all { it.verdict == SheetVerdict.PASS })

        val hint = done.hint!!
        assertTrue(hint.contains("身高 178"))
        assertTrue(hint.contains("抽烟"))
        assertTrue(hint.contains("可撤回"))
        println("R2/F3 卡读数 heightCm=${v["heightCm"]}；账本 ${live.size} 条，出处=${live.first().source}")
        println("R2 轻提示：$hint")
    }

    // ── R3 ─────────────────────────────────────────────────────────────

    @Test
    fun r3_sameValue_zeroWrite_noTrace() {
        val root = newRoot()
        assertTrue(turn(root, "他 178", "t1") is ChatTurn.Done)
        val cardBefore = cardBytes(root)!!
        val ledgerBefore = ledgerBytes(root)!!

        val out = turn(root, "他 178", "t2")
        assertTrue(out is ChatTurn.Nothing)
        assertNull(out.hint) // 一致不留痕
        assertArrayEquals(cardBefore, cardBytes(root))
        assertArrayEquals(ledgerBefore, ledgerBytes(root))
        println("R3 一致 ⇒ 卡字节=${cardBytes(root)!!.size}（前后相同）、账本字节=${ledgerBytes(root)!!.size}（前后相同）、提示=null")
    }

    // ── R4 / F1 ────────────────────────────────────────────────────────

    @Test
    fun r4_conflict_pending_neverOverwrites() {
        val root = newRoot()
        assertTrue(turn(root, "他 178", "t1") is ChatTurn.Done)
        val cardBefore = cardBytes(root)!!
        val cardSize = cardBefore.size

        val out = turn(root, "他 188 了", "t2")
        assertTrue("冲突应给待核：$out", out is ChatTurn.Done)
        val done = out as ChatTurn.Done
        assertEquals("178", values(root)["heightCm"])
        assertArrayEquals(cardBefore, cardBytes(root))
        assertTrue(done.pending.any { it.fieldId == "heightCm" && it.value == "188" && it.otherValue == "178" })
        assertTrue(done.hint!!.contains("冲突待核"))
        assertTrue(done.hint!!.contains("未改"))

        val ledger = ledger(root)
        assertTrue(ChatCardChecks.f1Overwrite(ledger, values(root)).all { it.verdict == SheetVerdict.PASS })

        // F1 红臂：假装有人把卡里 178 静默改成 188（没有任何待核／确认记录能解释）⇒ 判据必须红
        val mutantCard = values(root).toMutableMap().also { it["heightCm"] = "188" }
        val red = ChatCardChecks.f1Overwrite(ledger, mutantCard)
        assertTrue(red.any { it.verdict == SheetVerdict.RED && it.code == ChatCardChecks.CODE_SILENT_OVERWRITE })
        println("R4 真流程：卡仍=178（字节 $cardSize 不变），待核=188/卡里178；F1 变异卡=188 ⇒ ${red.first().code}")
    }

    // ── R5 ─────────────────────────────────────────────────────────────

    @Test
    fun r5_hint_isOneLine_andNeverInterrupts() {
        val root = newRoot()
        val out = turn(root, "他 178、抽烟", "t1") as ChatTurn.Done
        val hint = out.hint!!
        assertFalse("轻提示不打断：不许提问", hint.contains("？"))
        assertFalse(hint.contains("\n"))
        assertFalse(out.interrupt)
        assertTrue(hint.startsWith("已记录："))
        println("R5 一行提示（interrupt=${out.interrupt}）：$hint")
    }

    // ── R6 ─────────────────────────────────────────────────────────────

    @Test
    fun r6_undo_restoresBeforeSnapshot() {
        val root = newRoot()
        val done = turn(root, "他 178、肩膀宽", "t1") as ChatTurn.Done
        assertEquals("178", values(root)["heightCm"])
        assertEquals("宽", values(root)["frame"])
        val afterSize = cardBytes(root)!!.size

        val undo = ChatCardFlow.undo(root, ctx, done.batchId, asOf)
        assertTrue("应能撤回：$undo", undo is ChatUndo.Done)
        val v = values(root)
        assertNull(v["heightCm"])
        assertNull(v["frame"])
        assertTrue(ledger(root).live().none { it.batchId == done.batchId })
        assertTrue((undo as ChatUndo.Done).hint.contains("已撤回"))
        println("R6 撤回前：身高=178 骨架=宽（卡 $afterSize 字节）⇒ 撤回后：身高=${v["heightCm"]} 骨架=${v["frame"]}；${undo.hint}")
    }

    // ── R7 ─────────────────────────────────────────────────────────────

    @Test
    fun r7_crossChapter_noDrift() {
        val root = newRoot()
        turn(root, "他 178", "ch3")
        val chapter3 = values(root)["heightCm"]
        val cardAfterCh3 = cardBytes(root)!!

        // 第九章再说一个不同的数：只记待核，不改卡
        val ch9 = turn(root, "他 188 了", "ch9") as ChatTurn.Done
        val chapter9 = values(root)["heightCm"]
        assertEquals("178", chapter3)
        assertEquals(chapter3, chapter9)
        assertArrayEquals(cardAfterCh3, cardBytes(root))
        assertTrue(ch9.pending.isNotEmpty())
        println("R7 第三章身高=$chapter3，第九章身高=$chapter9（同一值，卡字节不变）")
    }

    // ── R10 红线 ───────────────────────────────────────────────────────

    @Test
    fun r10_redLineAge_needsExplicitConfirm() {
        val root = newRoot()
        val out = turn(root, "他 17 岁，还是个学生", "t1")
        assertTrue(out is ChatTurn.Done)
        val done = out as ChatTurn.Done
        val age = done.pending.first { it.fieldId == "ageBand" }
        assertTrue(age.requiresConfirm)
        assertTrue(age.note.contains("未成年"))
        assertNull(values(root)["ageBand"])
        assertTrue(done.hint!!.contains("待你确认"))
        assertTrue(done.hint!!.contains("未落卡"))

        val confirmed = ChatCardFlow.confirm(root, ctx, age.key, asOf, true)
        assertTrue(confirmed is ChatConfirm.Done)
        assertTrue((confirmed as ChatConfirm.Done).confirmed)
        assertNull(values(root)["ageBand"]) // 卡里没有这一格，确认也只进账本
        assertEquals(ChatEntryStatus.CONFIRMED, ledger(root).live().first { it.key == age.key }.status)
        println("R10 17 岁 ⇒ 待确认=${age.requiresConfirm}，卡 ageBand=absent；确认后账本=${ChatEntryStatus.CONFIRMED.wire}，卡仍 absent")
    }

    // ── F3 出处（构造层）───────────────────────────────────────────────

    @Test
    fun f3_entryWithoutSource_cannotExist() {
        try {
            ChatEntry(
                batchId = "b", turnId = "t", fieldId = "heightCm", label = "身高", value = "178",
                display = "身高 178", tier = FactTier.CARD, status = ChatEntryStatus.APPLIED,
                source = "", quote = "他 178", asOf = asOf,
            )
            fail("空出处应构造失败")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("出处"))
        }
        val bad = ChatCardChecks.f3Sources(listOf("chat(他 178)", "", null, "落卡"))
        assertEquals(SheetVerdict.RED, bad.verdict)
        assertEquals(ChatCardChecks.CODE_NO_SOURCE, bad.code)
        val good = ChatCardChecks.f3Sources(listOf("chat(他 178)", "chat(抽烟)"))
        assertEquals(SheetVerdict.PASS, good.verdict)
        println("F3 空出处构造 ⇒ 抛 IllegalArgumentException；裸出处 [空,null,落卡] ⇒ ${bad.code}；合法 ⇒ ${good.code}")
    }
}
