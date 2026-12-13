// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百二十五批 · R3／R4 与四条夹具：跨场不许凭空消失、不许补默认、不许覆盖已定值。
package com.example.zhengdao.baopu.state.carryover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarryoverJumpTest {

    private val prev: CarryoverLedger = CarryoverFixtures.ledger()

    private fun codes(findings: List<CarryoverChecks.Finding>): Set<String> = findings.map { it.code }.toSet()

    private fun anyRed(findings: List<CarryoverChecks.Finding>): Boolean =
        findings.any { it.verdict == CarryVerdict.DENY }

    // ── F2 睡一夜伤口消失 ──────────────────────────────────────────

    @Test
    fun F2_睡一夜伤口消失必红() {
        val next = CarryoverFixtures.ledger(
            Slot.Cleared(ResidueItem.INJURY, ClearCause.SETTLED, "睡了一觉，抓痕没了"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.OVERNIGHT)
        assertTrue(findings.toString(), anyRed(findings))
        assertTrue(findings.toString(), CarryoverChecks.C3_NO_BASIS in codes(findings))
    }

    @Test
    fun F2_边界_睡一夜就算写了愈合也不许清() {
        val next = CarryoverFixtures.ledger(
            Slot.Cleared(ResidueItem.INJURY, ClearCause.HEALED, "当作一夜就长好了"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.OVERNIGHT)
        assertTrue("一夜不够愈合，写了愈合也还是红", CarryoverChecks.C3_NO_BASIS in codes(findings))
    }

    @Test
    fun F2_边界_多日按愈合时长渐退不红() {
        val next = CarryoverFixtures.ledger(
            Slot.Cleared(ResidueItem.INJURY, ClearCause.HEALED, "三周后只剩一道淡痕，按 748 的愈合时长"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.MULTI_DAY)
        assertFalse(findings.toString(), anyRed(findings))
    }

    @Test
    fun F2_边界_伤口还在只是变了说法也不算消失() {
        val next = CarryoverFixtures.ledger(
            CarryoverFixtures.present(ResidueItem.INJURY, "抓痕结了薄痂，还在"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.MULTI_DAY)
        assertFalse(findings.toString(), anyRed(findings))
    }

    // ── F3 未完成动作当没发生 ──────────────────────────────────────

    @Test
    fun F3_未完成动作当没发生必红() {
        val next = CarryoverFixtures.ledger(
            Slot.Absent(ResidueItem.UNFINISHED, "睡过去就忘了"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.OVERNIGHT)
        assertTrue(findings.toString(), CarryoverChecks.C3_UNFINISHED in codes(findings))
    }

    @Test
    fun F3_边界_明写了结不算当没发生() {
        val next = CarryoverFixtures.ledger(
            Slot.Cleared(ResidueItem.UNFINISHED, ClearCause.CLOSED, "第二天把这句话补说完了"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.OVERNIGHT)
        assertFalse(findings.toString(), anyRed(findings))
    }

    @Test
    fun F3_边界_挂起不算了结() {
        val next = CarryoverFixtures.ledger(
            Slot.Cleared(ResidueItem.UNFINISHED, ClearCause.SETTLED, "先放一放"),
        )
        val findings = CarryoverChecks.review(prev, next, JumpTier.HOURS)
        assertTrue("「放一放」不是了结，仍是红", CarryoverChecks.C3_UNFINISHED in codes(findings))
    }

    // ── F1 缺项补默认值 ────────────────────────────────────────────

    @Test
    fun F1_上一场缺记这一场却承上来必红() {
        val gapPrev = CarryoverFixtures.ledger(Slot.Absent(ResidueItem.STAMINA, "这一段没写体力"))
        val next = CarryoverFixtures.ledger(
            Slot.Present(ResidueItem.STAMINA, "照常态", SlotOrigin.CARRIED),
        )
        val findings = CarryoverChecks.review(gapPrev, next, JumpTier.OVERNIGHT)
        assertTrue(findings.toString(), CarryoverChecks.C3_FABRICATED in codes(findings))
    }

    @Test
    fun F1_边界_这一场自己记的不算补默认() {
        val gapPrev = CarryoverFixtures.ledger(Slot.Absent(ResidueItem.STAMINA, "这一段没写体力"))
        val next = CarryoverFixtures.ledger(
            Slot.Present(ResidueItem.STAMINA, "刚进门，还能站着", SlotOrigin.OBSERVED),
        )
        val findings = CarryoverChecks.review(gapPrev, next, JumpTier.OVERNIGHT)
        assertFalse(findings.toString(), anyRed(findings))
    }

    @Test
    fun F1_缺记项在跳跃里仍然是缺记() {
        val gapPrev = CarryoverFixtures.ledger(Slot.Absent(ResidueItem.STAMINA, "这一段没写体力"))
        val result = CarryoverChecks.applyJump(gapPrev, JumpTier.OVERNIGHT)
        assertTrue(result.ledger.slot(ResidueItem.STAMINA) is Slot.Absent)
        assertEquals(0, result.findings.size)
    }

    // ── F4 冲突直接覆盖 ────────────────────────────────────────────

    @Test
    fun F4_与已定值冲突时保留已定值并记账() {
        val result = CarryoverChecks.applyJump(
            prev, JumpTier.OVERNIGHT, mapOf(ResidueItem.INJURY to "只剩一道淡痕"),
        )
        val slot = result.ledger.slot(ResidueItem.INJURY)
        assertTrue(slot is Slot.Present)
        assertEquals("只剩一道淡痕", (slot as Slot.Present).value)
        assertEquals(SlotOrigin.ESTABLISHED, slot.origin)
        assertTrue(result.findings.toString(), CarryoverChecks.C4_ESTABLISHED in codes(result.findings))
        assertEquals(CarryVerdict.HINT, CarryoverChecks.worst(result.findings))
    }

    @Test
    fun F4_已定值与承上来一致时不报冲突() {
        val result = CarryoverChecks.applyJump(
            prev, JumpTier.OVERNIGHT, mapOf(ResidueItem.INJURY to CarryoverFixtures.injuryValue),
        )
        assertTrue(result.findings.isEmpty())
        assertEquals(CarryoverFixtures.injuryValue, (result.ledger.slot(ResidueItem.INJURY) as Slot.Present).value)
    }

    @Test
    fun F4_已定值压过留存列() {
        val result = CarryoverChecks.applyJump(
            prev, JumpTier.OVERNIGHT, mapOf(ResidueItem.CLOTHING to "换了一身干净衬衫"),
        )
        val slot = result.ledger.slot(ResidueItem.CLOTHING)
        assertTrue("已定值在，就不该按「换过」清成已清", slot is Slot.Present)
        assertEquals("换了一身干净衬衫", (slot as Slot.Present).value)
    }

    // ── 正向：一跳走完该是什么样 ────────────────────────────────────

    @Test
    fun 正_睡一夜_体力结清_汗干_伤口仍在() {
        val applied = CarryoverChecks.applyJump(prev, JumpTier.OVERNIGHT)
        assertEquals(4, applied.ledger.slots.count { it is Slot.Present })
        assertTrue(applied.ledger.slot(ResidueItem.INJURY) is Slot.Present)
        assertEquals(CarryoverFixtures.injuryValue, (applied.ledger.slot(ResidueItem.INJURY) as Slot.Present).value)
        assertEquals(ClearCause.SETTLED, (applied.ledger.slot(ResidueItem.SWEAT) as Slot.Cleared).cause)
        assertEquals(ClearCause.SETTLED, (applied.ledger.slot(ResidueItem.STAMINA) as Slot.Cleared).cause)
        assertEquals(ClearCause.REPLACED, (applied.ledger.slot(ResidueItem.CLOTHING) as Slot.Cleared).cause)
        assertTrue(applied.ledger.slot(ResidueItem.STAMP) is Slot.Present)
    }

    @Test
    fun 正_自己走出来的下一场复核全绿() {
        val applied = CarryoverChecks.applyJump(prev, JumpTier.OVERNIGHT)
        val findings = CarryoverChecks.review(prev, applied.ledger, JumpTier.OVERNIGHT)
        assertFalse(findings.toString(), anyRed(findings))
        assertTrue(findings.all { it.verdict == CarryVerdict.PASS })
    }

    @Test
    fun 正_未完成动作跨场还在且单列() {
        val applied = CarryoverChecks.applyJump(prev, JumpTier.OVERNIGHT)
        assertEquals(listOf(CarryoverFixtures.unfinishedValue), applied.ledger.openActions())
        assertTrue(CarryoverSheet.jumpLine(applied).contains("未完成动作：" + CarryoverFixtures.unfinishedValue))
    }

    @Test
    fun 正_同一场内十项一格都不动() {
        val applied = CarryoverChecks.applyJump(prev, JumpTier.SAME_SCENE)
        assertEquals(ResidueItem.COUNT, applied.ledger.slots.count { it is Slot.Present })
        ResidueItem.ordered().forEach { item ->
            val before = prev.slot(item) as Slot.Present
            val after = applied.ledger.slot(item) as Slot.Present
            assertEquals(item.label, before.value, after.value)
            assertEquals(item.label, SlotOrigin.CARRIED, after.origin)
        }
    }

    @Test
    fun 正_一场没记也能往后走_十项仍是十项() {
        val empty = CarryoverLedger.unrecorded("没写这一场")
        val applied = CarryoverChecks.applyJump(empty, JumpTier.MULTI_DAY)
        assertEquals(ResidueItem.COUNT, applied.ledger.slots.size)
        assertTrue(applied.ledger.slots.all { it is Slot.Absent })
        assertFalse(anyRed(CarryoverChecks.review(empty, applied.ledger, JumpTier.MULTI_DAY)))
    }

    @Test
    fun 出口_一次跳跃的回执带汇总() {
        val text = CarryoverSheet.jumpLine(CarryoverChecks.applyJump(prev, JumpTier.OVERNIGHT))
        assertTrue(text.contains("通过 "))
        assertTrue(text.contains("提示 0"))
        assertTrue(text.contains("红 0"))
    }
}
