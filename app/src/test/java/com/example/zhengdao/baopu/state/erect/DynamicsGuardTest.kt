// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百六十八批 · 出口闸逐条喂坏例子。只跑正例的闸等于没闸（905 专题）。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicsGuardTest {

    @Test
    fun `D2闸_合并成一条即抛_分开写放行`() {
        assertEquals("兴" + "奋" + "度", DynamicsGuard.mergedDriveHit("合成一个" + "兴" + "奋" + "度"))
        assertThrows(IllegalArgumentException::class.java) {
            DynamicsGuard.rejectMergedDrive("三条通道并成" + "兴" + "奋" + "度")
        }
        assertThrows(IllegalArgumentException::class.java) {
            DynamicsGuard.rejectMergedDrive("arousalTotal 拉满")
        }
        assertNull(DynamicsGuard.mergedDriveHit("性" + "刺激／反" + "射／时" + "间三条各自出账"))
        DynamicsGuard.rejectMergedDrive("三条通道各自出账，各带各的依据")
    }

    @Test
    fun `D3闸_封死说法即抛_可回落放行`() {
        listOf("永不" + "消退", "不会" + "消退", "一直" + "硬", "越久越" + "硬").forEach {
            assertThrows("应当拦住：$it", IllegalArgumentException::class.java) {
                DynamicsGuard.rejectNeverFall(it)
            }
        }
        DynamicsGuard.rejectNeverFall("档位一档一档退，最后回到疲软")
    }

    @Test
    fun `即时闸_即时说法即抛_渐进放行`() {
        listOf("瞬" + "间切换", "立刻" + "勃起", "一下子" + "硬").forEach {
            assertThrows("应当拦住：$it", IllegalArgumentException::class.java) {
                DynamicsGuard.rejectInstant(it)
            }
        }
        DynamicsGuard.rejectInstant("档位一档一档往上走，中间经过半硬态")
    }

    @Test
    fun `D5闸_时长尺寸比例即抛_档名放行`() {
        listOf("三" + "秒", "五" + "分钟", "两" + "倍", "三" + "c" + "m", "五" + "十" + "%").forEach {
            assertThrows("应当拦住：$it", IllegalArgumentException::class.java) {
                DynamicsGuard.rejectNumeric(it)
            }
        }
        DynamicsGuard.rejectNumeric("快｜中｜慢，两段落、缓落、回到疲软")
    }

    @Test
    fun `占位闸_只收867_自造形状名即抛`() {
        DynamicsGuard.rejectPending(DYN_PENDING_SHAPE)
        assertEquals(setOf("pending:867"), DynamicsGuard.ALLOWED_PENDING)
        assertThrows(IllegalArgumentException::class.java) { DynamicsGuard.rejectPending("pending:875") }
        assertThrows(IllegalArgumentException::class.java) { DynamicsGuard.rejectPending("横" + "截面") }
    }

    @Test
    fun `五道闸一次过完_干净文本放行`() {
        DynamicsGuard.rejectAll(DynamicsFixtures.green().render())
        assertTrue(DynamicsFixtures.green().render().contains("依据："))
    }
}
