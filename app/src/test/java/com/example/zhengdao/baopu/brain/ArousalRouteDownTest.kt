// 独立开发声明：本文件为本项目原创，不含对第三方源码的读数拷贝。
//
// 第八百二十八批 · 追加①：兴奋度膜电位路下线的现状守卫。
// 口径＝断言过时类返修纪律：改到现状（恒 0 哨兵）＋反向一条（不许重新接回去）。
// 独立成类是因为它需要生产编译集（BrainShadow/ShadowFeed），与纯标定的 ScaleCalibrationTest 分开。
package com.example.zhengdao.baopu.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArousalRouteDownTest {

    private fun src(name: String): String {
        val roots = listOf(
            "app/src/main/java/com/example/zhengdao/baopu/brain/$name",
            "../app/src/main/java/com/example/zhengdao/baopu/brain/$name",
        )
        val f = roots.map { File(it) }.firstOrNull { it.exists() }
            ?: error("找不到 $name（试过 $roots）")
        return f.readText().replace("\r\n", "\n")
    }

    @Test
    fun `膜电位不再接生产且标deprecated`() {
        val shadow = src("BrainShadow.kt")
        val tier = src("MapToTier.kt")
        // 正向锚点：生产 runZone 里兴奋度恒为哨兵，不再由膜电位映射
        assertTrue("runZone 必须把兴奋度落到无实现哨兵", "arousalTier = AROUSAL_NOT_IMPLEMENTED" in shadow)
        assertTrue("哨兵定义必须存在", "AROUSAL_NOT_IMPLEMENTED = 0" in shadow)
        // 反向锚点：BrainShadow 不得再调用 MapToTier.arousal（重新接回去 ⇒ 红）
        assertFalse("BrainShadow 不许再接膜电位路", "MapToTier.arousal(" in shadow)
        // 映射表标记：arousal 函数带 deprecated，reason 字面量在
        assertTrue("arousal 必须标 @Deprecated", "@Deprecated" in tier)
        assertTrue("deprecated 必须写明 reason=nonmonotonic_under_LIF", "nonmonotonic_under_LIF" in tier)
    }

    @Test
    fun `兴奋度档恒为零_反向锚点`() {
        // 不同刺激档驱动出不同膜电位，但生产兴奋度档恒 0（无实现，不是一次测量）
        val tiers = (0..Encode.MAX_TIER).map {
            BrainShadow.runZone(ShadowFeed("glans", proxyTier = it, stimulusTier = it)).arousalTier
        }
        assertEquals("兴奋度档当前无实现，必须恒为 0 档", listOf(0, 0, 0, 0), tiers)
    }
}
