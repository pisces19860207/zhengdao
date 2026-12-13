// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百二十五批 · R1：十项齐、缺项写成缺记、坏清单造不出来。
package com.example.zhengdao.baopu.state.carryover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarryoverLedgerTest {

    /** 抛错的断言：返回错误消息，没抛就判红。 */
    private fun fails(block: () -> Unit): String {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return e.message ?: ""
        }
        throw AssertionError("这一步本该抛错，却顺利通过")
    }

    @Test
    fun R1_十项齐_合格清单十格都在() {
        val ledger = CarryoverFixtures.ledger()
        assertEquals(ResidueItem.COUNT, ledger.slots.size)
        assertEquals(ResidueItem.ordered(), ledger.slots.map { it.item })
        assertTrue(CarryoverChecks.structural(ledger.slots).all { it.verdict == CarryVerdict.PASS })
    }

    @Test
    fun R1_缺一项构造就起不来() {
        val message = fails { CarryoverLedger.of(CarryoverFixtures.slotsMissing(ResidueItem.INJURY)) }
        assertTrue(message, message.contains("缺 1 项"))
        assertTrue("缺项要点名到项上", message.contains(ResidueItem.INJURY.label))
    }

    @Test
    fun R1_同一项记两格构造就起不来() {
        val extra = CarryoverFixtures.slots() + CarryoverFixtures.present(ResidueItem.STAMINA, "又记了一遍")
        val message = fails { CarryoverLedger.of(extra) }
        assertTrue(message, message.contains("多记 1 格"))
    }

    @Test
    fun R1_一场没记是十项缺记而不是空表() {
        val ledger = CarryoverLedger.unrecorded("这一场没写余量")
        assertEquals(ResidueItem.COUNT, ledger.slots.size)
        assertTrue(ledger.slots.all { it is Slot.Absent })
        assertTrue(ledger.slots.all { (it as Slot.Absent).reason == "这一场没写余量" })
    }

    @Test
    fun R1_缺记必须写理由_空白理由造不出来() {
        val message = fails { Slot.Absent(ResidueItem.INJURY, "   ") }
        assertTrue(message, message.isNotBlank())
    }

    @Test
    fun R1_已清必须写依据_空白依据造不出来() {
        val message = fails { Slot.Cleared(ResidueItem.INJURY, ClearCause.HEALED, "") }
        assertTrue(message, message.contains("依据"))
    }

    @Test
    fun R1_已清的依据不许写机制词() {
        val message = fails { Slot.Cleared(ResidueItem.SWEAT, ClearCause.SETTLED, "按" + "默认处理") }
        assertTrue(message, message.contains("机制"))
    }

    @Test
    fun R3_未完成动作单列出来() {
        val ledger = CarryoverFixtures.ledger()
        assertEquals(listOf(CarryoverFixtures.unfinishedValue), ledger.openActions())
        val onlyOne = CarryoverFixtures.ledger(
            Slot.Cleared(ResidueItem.UNFINISHED, ClearCause.CLOSED, "第二天把话补完了"),
        )
        assertTrue(onlyOne.openActions().isEmpty())
    }

    @Test
    fun 出口_清单十行_四档四行() {
        val ledger = CarryoverFixtures.ledger()
        val block = CarryoverSheet.block(ledger)
        ResidueItem.ordered().forEach { item ->
            assertTrue("出口漏了 " + item.label, block.contains(item.label))
        }
        assertEquals("清单必须正好十行", 10, CarryoverSheet.ledgerLine(ledger).lines().size)
        assertEquals("四档必须正好四行", 4, CarryoverSheet.tableLine().lines().size)
        assertTrue(block.startsWith(CarryoverSheet.ledgerLine(ledger)))
        assertFalse("四档表不许写成一整行", CarryoverSheet.tableLine().contains("\n\n"))
    }
}
