// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十六批 · 行为判据：检测器输入、三类典型、只报不改、入既有待核、无余量不报。
package com.example.zhengdao.baopu.state.crossscene

import com.example.zhengdao.baopu.state.carryover.ClearCause
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.carryover.Slot
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.chatcard.ChatCardFlow
import com.example.zhengdao.baopu.state.chatcard.ChatCardLedger
import com.example.zhengdao.baopu.state.chatcard.ChatConfirm
import com.example.zhengdao.baopu.state.chatcard.ChatContext
import com.example.zhengdao.baopu.state.chatcard.ChatEntryStatus
import com.example.zhengdao.baopu.state.chatcard.FactTier
import com.example.zhengdao.baopu.state.chatcard.LedgerLoad
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossSceneDetectTest {

    private val work = "跨场测试作品"
    private val roleId = "hero"
    private val ctx = ChatContext(work, roleId)
    private val asOf = "2026-12-16"
    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanup() {
        tempDirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun newRoot(): File =
        Files.createTempDirectory("crossscene-1346-").toFile().also { tempDirs += it }

    private fun ledger(root: File) =
        (ChatCardLedger.load(root, work, roleId) as LedgerLoad.Ok).ledger

    // ── R1 输入只有「余量＋本场」 ─────────────────────────────────────

    @Test
    fun R1_检测器输入是余量加本场() {
        val scene = SceneInput("下一场他站到镜前，肩头皮肤光洁，伤痕全无。")
        val hit = CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene)
        assertEquals(1, hit.size)
        assertEquals(ResidueItem.INJURY, hit[0].item)
        assertTrue("没有上一场余量就不该有矛盾", CrossSceneDetector.detect(null, scene).isEmpty())
        assertTrue("余量全缺记就不该有矛盾", CrossSceneDetector.detect(CrossSceneFixtures.unrecorded(), scene).isEmpty())
        assertTrue("本场空白就不该有矛盾", CrossSceneDetector.detect(CrossSceneFixtures.ledger(), SceneInput()).isEmpty())
    }

    // ── R2 三类典型各一条用例，能检出并贴读数 ─────────────────────────

    @Test
    fun R2_典型一_伤痕凭空消失() {
        val scene = SceneInput("下一场他站到镜前，肩头皮肤光洁，伤痕全无。")
        val hit = CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene)
        assertEquals(1, hit.size)
        val c = hit[0]
        assertEquals(ResidueItem.INJURY, c.item)
        assertEquals(ConflictClass.INJURY_VANISH, c.kind)
        assertEquals(CrossSceneDetector.XS_INJURY_VANISH, c.code)
        assertEquals("左肩三道抓痕，还在渗血", c.before)
        assertEquals("伤痕全无", c.now)
        assertTrue(c.gap.contains("有→无"))
        println("R2-1 伤痕凭空消失 ⇒ " + c.line())
        println("R2-1 差多远=" + c.gap)
        println("R2-1 读数 size=" + hit.size + " code=" + c.code + " gap=" + c.gap)
    }

    @Test
    fun R2_典型二_体力汗清洁跳变() {
        val scene = SceneInput("下一场他神清气爽，身上干爽无汗，洗得干干净净，一尘不染。")
        val hit = CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene)
        assertEquals(3, hit.size)
        assertEquals(
            listOf(ResidueItem.STAMINA, ResidueItem.SWEAT, ResidueItem.CLEANLINESS),
            hit.map { it.item },
        )
        hit.forEach { c ->
            assertEquals(ConflictClass.LEVEL_JUMP, c.kind)
            assertEquals(CrossSceneDetector.XS_LEVEL_JUMP, c.code)
            assertTrue("差多远要带档差：" + c.gap, c.gap.contains("差 2 档"))
            println("R2-2 跳变 ⇒ " + c.line())
            println("R2-2 读数 " + c.item.name + " before=" + c.before + " now=" + c.now + " gap=" + c.gap)
        }
        assertEquals(
            listOf("汗还没落，腿发沉", "衬衫前襟湿了一片", "一整天没洗"),
            hit.map { it.before },
        )
    }

    @Test
    fun R2_典型三_未完成动作被当没发生() {
        val scene = SceneInput("下一场他像什么都没发生过，忘了那半句没说完的话，径直坐下。")
        val hit = CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene)
        assertEquals(1, hit.size)
        val c = hit[0]
        assertEquals(ResidueItem.UNFINISHED, c.item)
        assertEquals(ConflictClass.UNFINISHED_DROPPED, c.kind)
        assertEquals(CrossSceneDetector.XS_UNFINISHED_DROPPED, c.code)
        assertEquals("那句话没说完，被门铃打断", c.before)
        assertEquals("像什么都没发生", c.now)
        assertTrue(c.gap.contains("未写完成/放弃依据"))
        println("R2-3 未完成动作被当没发生 ⇒ " + c.line())
        println("R2-3 差多远=" + c.gap)
    }

    // ── 边界：不该报的别报 ────────────────────────────────────────────

    @Test
    fun 边界_伤痕还在不报() {
        val scene = SceneInput("他抬起胳膊，左肩三道抓痕还在渗血。")
        assertTrue(CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene).isEmpty())
    }

    @Test
    fun 边界_轻度恢复不报() {
        val scene = SceneInput("他略累，气息稍乱。")
        assertTrue(CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene).isEmpty())
    }

    @Test
    fun 边界_明写了结不报() {
        val scene = SceneInput("他终于把那句话把话说完，长出一口气。")
        assertTrue(CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene).isEmpty())
    }

    @Test
    fun 边界_显式状态标记也走同一检测() {
        val scene = SceneInput(
            marks = listOf(
                SceneMark(ResidueItem.INJURY, MarkKind.GONE, "状态机标为无伤"),
                SceneMark(ResidueItem.UNFINISHED, MarkKind.DROPPED, "状态机标为已翻篇"),
            ),
        )
        val hit = CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene)
        assertEquals(2, hit.size)
        assertEquals(
            listOf(ConflictClass.INJURY_VANISH, ConflictClass.UNFINISHED_DROPPED),
            hit.map { it.kind },
        )
    }

    // ── R5 无余量时不报，不许猜 ──────────────────────────────────────

    @Test
    fun R5_无余量全缺记不报() {
        val scene = SceneInput(
            "他神清气爽，身上干爽无汗，洗得干干净净，肩头伤痕全无，像什么都没发生过。",
        )
        val hit = CrossSceneDetector.detect(CrossSceneFixtures.unrecorded(), scene)
        assertTrue("上一场全缺记，一条都不许报：$hit", hit.isEmpty())
        println("R5 无余量读数：conflicts=" + hit.size)
    }

    @Test
    fun R5_余量已清项不报() {
        val prev = CrossSceneFixtures.ledger(
            Slot.Cleared(ResidueItem.INJURY, ClearCause.HEALED, "下游已确认愈合并给足时长"),
        )
        val scene = SceneInput("肩头皮肤光洁，伤痕全无。")
        assertTrue(CrossSceneDetector.detect(prev, scene).isEmpty())
    }

    @Test
    fun R5_上一场值读不出档不猜() {
        val prev = CrossSceneFixtures.ledger(
            CrossSceneFixtures.present(ResidueItem.STAMINA, "状态说不上来"),
        )
        val scene = SceneInput("他神清气爽。")
        assertTrue(CrossSceneDetector.detect(prev, scene).isEmpty())
    }

    @Test
    fun R5_本场没有数据不报() {
        assertTrue(CrossSceneDetector.detect(CrossSceneFixtures.ledger(), SceneInput()).isEmpty())
        assertTrue(
            CrossSceneDetector.detect(CrossSceneFixtures.ledger(), SceneInput("   ")).isEmpty(),
        )
    }

    // ── R4 矛盾入既有待核通道，不另立账 ───────────────────────────────

    @Test
    fun R4_矛盾入既有待核通道_不另立账() {
        val root = newRoot()
        val card = CardSheetTemplate.cardFile(root, work, roleId)
        card.parentFile.mkdirs()
        card.writeText("CARD-SENTINEL-1346", Charsets.UTF_8)
        val cardBefore = card.readBytes()

        val scene = SceneInput(
            "他神清气爽，身上干爽无汗，洗得干干净净，一尘不染，肩头皮肤光洁，伤痕全无，像什么都没发生过。",
        )
        val conflicts = CrossSceneDetector.detect(CrossSceneFixtures.ledger(), scene)
        assertEquals(5, conflicts.size)

        val res = CrossScenePending.record(root, ctx, "第13场", asOf, conflicts)
        assertTrue("应记入待核：$res", res is PendingResult.Recorded)
        val done = res as PendingResult.Recorded
        assertEquals(conflicts.size, done.recorded.size)
        val ledgerRel = ChatCardLedger.rel(work, roleId)
        assertEquals(ledgerRel, done.ledgerRel)
        assertTrue("走既有对话补卡账本", ledgerRel.endsWith("对话补卡.json"))

        val loaded = ledger(root)
        val pending = loaded.pending()
        assertEquals(conflicts.size, pending.size)
        pending.forEachIndexed { i, entry ->
            assertEquals(ChatEntryStatus.PENDING, entry.status)
            assertEquals(FactTier.LEDGER, entry.tier)
            assertEquals(null, entry.fieldId)
            assertTrue(entry.source.startsWith("chat("))
            assertTrue(entry.quote.isNotBlank())
            assertEquals(conflicts[i].before, entry.otherValue)
            assertEquals(conflicts[i].now, entry.value)
            assertTrue(entry.note.contains(conflicts[i].gap))
            assertTrue(entry.note.contains(conflicts[i].code))
        }
        assertArrayEquals("检测+记待核不许改卡一字节", cardBefore, card.readBytes())

        val roleDir = card.parentFile
        val names = roleDir.list()!!.sorted()
        assertEquals("不许另立账：目录里只有既有卡与既有对话补卡账本", listOf("卡.json", "对话补卡.json"), names)

        val first = pending.first()
        val confirmed = ChatCardFlow.confirm(root, ctx, first.key, asOf, accept = true)
        assertTrue("既有 confirm 通道能处理这条待核：$confirmed", confirmed is ChatConfirm.Done && confirmed.confirmed)
        assertEquals(conflicts.size - 1, ledger(root).pending().size)
        assertArrayEquals("确认账本层待核也不该写卡", cardBefore, card.readBytes())

        val again = CrossScenePending.record(root, ctx, "第13场", asOf, conflicts)
        assertTrue(again is PendingResult.Recorded && again.recorded.isEmpty())
        assertEquals(conflicts.size - 1, ledger(root).pending().size)
        println("R4 待核读数：conflicts=" + conflicts.size + " pending=" + pending.size +
            " ledger=" + ledgerRel + " 文件=" + names)
    }

    @Test
    fun R4_无矛盾一个字节都不写() {
        val root = newRoot()
        val res = CrossScenePending.record(root, ctx, "第13场", asOf, emptyList())
        assertTrue(res is PendingResult.Recorded && res.recorded.isEmpty())
        assertFalse("无矛盾不该创建账本文件", File(root, ChatCardLedger.rel(work, roleId)).exists())
    }

    @Test
    fun R4_无上下文不写账本() {
        val root = newRoot()
        val conflicts = CrossSceneDetector.detect(
            CrossSceneFixtures.ledger(),
            SceneInput("肩头皮肤光洁，伤痕全无。"),
        )
        val res = CrossScenePending.record(root, ChatContext(null, null), "第13场", asOf, conflicts)
        assertTrue(res is PendingResult.Refused)
        assertFalse("# context 缺时目录不许创建", File(root, "抱朴记忆").exists())
    }
}