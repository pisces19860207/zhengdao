// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.startup

import com.example.zhengdao.baopu.SafeModeSwitchGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1259 · 失败页三句文案的行为判据（R1 三态文案齐）。
 *
 * 病根：1245 的 [SafeModeSwitchGuard.reason] 只写「换通道未生效」，而配置其实已落盘 ⇒
 * 用户以为没保存。本单不碰 reason（R3 零改动），在消费端把它包装成三句。
 *
 * 三态（两档都中／只安全模式／只未配置）都必须三句齐；正常态兜底也不许缺句。
 * 夹具 F1：传回「只写未生效」的坏文案 ⇒ 三句判据必须红。
 */
class ChannelSwitchCopyTest {

    /** 三句判据本体：三个锚点各出现一次且顺序 ①→②→③。 */
    private fun threeLinesComplete(msg: String): Boolean {
        val saved = msg.indexOf(ChannelSwitchCopy.ANCHOR_SAVED)
        val reason = msg.indexOf(ChannelSwitchCopy.ANCHOR_REASON)
        val next = msg.indexOf(ChannelSwitchCopy.ANCHOR_NEXT)
        return saved >= 0 && reason > saved && next > reason
    }

    private val threeReasons = listOf(
        SafeModeSwitchGuard.reason(true, true),
        SafeModeSwitchGuard.reason(true, false),
        SafeModeSwitchGuard.reason(false, true),
    )

    // ── R1：三态文案齐 ──────────────────────────────────────────────────

    @Test
    fun `三档异常态_三句都齐且顺序正确`() {
        assertEquals("异常档位必须是三档", 3, threeReasons.size)
        threeReasons.forEach { reason ->
            val msg = ChannelSwitchCopy.message(reason)
            assertTrue(
                "档位「$reason」的失败页必须三句齐（配置已保存／尚未装配／重试或重启生效），实际：$msg",
                threeLinesComplete(msg),
            )
        }
    }

    @Test
    fun `第一句写明保存到了哪_带SP文件名`() {
        threeReasons.forEach { reason ->
            val msg = ChannelSwitchCopy.message(reason)
            val line1 = msg.lineSequence().first()
            assertTrue("第一句要含「配置已保存」", line1.contains(ChannelSwitchCopy.ANCHOR_SAVED))
            assertTrue(
                "第一句要写明保存到哪（SP 文件名），实际：$line1",
                line1.contains(ChannelSwitchCopy.SAVED_TO),
            )
        }
    }

    @Test
    fun `第二句说明为什么_带档位原因`() {
        val both = ChannelSwitchCopy.message(SafeModeSwitchGuard.reason(true, true))
        assertTrue("两档都中要说「安全模式且通道未配置」", both.contains("安全模式且通道未配置"))

        val safeOnly = ChannelSwitchCopy.message(SafeModeSwitchGuard.reason(true, false))
        assertTrue("只安全模式要说「当前处于安全模式」", safeOnly.contains("当前处于安全模式"))

        val unconfOnly = ChannelSwitchCopy.message(SafeModeSwitchGuard.reason(false, true))
        assertTrue("只未配置要说「通道还没配置好」", unconfOnly.contains("通道还没配置好"))
    }

    @Test
    fun `第三句给下一步_用户主动重试或重启`() {
        threeReasons.forEach { reason ->
            val line3 = ChannelSwitchCopy.message(reason).lineSequence().last()
            assertTrue("第三句要含「重试或重启后生效」", line3.contains(ChannelSwitchCopy.ANCHOR_NEXT))
            assertTrue("第三句要给「点重试」的下一步", line3.contains("重试"))
        }
    }

    @Test
    fun `病根那句换通道未生效_不进展示文本`() {
        // reason 原文仍留在 SafeModeSwitchGuard（R3），但绝不能出现在给用户的三句里。
        threeReasons.forEach { reason ->
            val msg = ChannelSwitchCopy.message(reason)
            assertFalse(
                "「换通道未生效」是病根措辞——留在日志可以，进失败页就是没治，实际：$msg",
                msg.contains("换通道未生效"),
            )
        }
    }

    @Test
    fun `正常态兜底也产完整三句_不许缺句`() {
        assertTrue("空 reason 也必须有完整三句", threeLinesComplete(ChannelSwitchCopy.message("")))
    }

    // ── 夹具与负例自检：坏文案必须当场红（防恒真判据） ────────────────────

    @Test
    fun `F1夹具_失败页仍只写未生效_三句判据必红`() {
        val bad = "换通道未生效" // 1245 的老文案
        assertFalse("F1：只写「未生效」的坏文案必须被判红", threeLinesComplete(bad))
        assertTrue("好实现必须过三句判据", threeLinesComplete(ChannelSwitchCopy.message(threeReasons.first())))
    }

    @Test
    fun `负例_缺任一句都判红`() {
        val good = ChannelSwitchCopy.message(threeReasons.first())
        val lines = good.lines()
        assertEquals("好文案正好三行", 3, lines.size)
        listOf(0, 1, 2).forEach { drop ->
            val bad = lines.filterIndexed { i, _ -> i != drop }.joinToString("\n")
            assertFalse("缺第 ${drop + 1} 句必须判红", threeLinesComplete(bad))
        }
        assertTrue("三句齐必须过", threeLinesComplete(good))
    }

    @Test
    fun `负例_顺序颠倒也判红`() {
        val good = ChannelSwitchCopy.message(threeReasons.first())
        val reversed = good.lines().reversed().joinToString("\n")
        assertFalse("①→②→③ 顺序颠倒必须判红", threeLinesComplete(reversed))
    }
}
