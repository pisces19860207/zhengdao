// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第八百一十六批 · 唯一机读出口：八类逐段、缺席写 absent(未声明)、无阿拉伯数字、重复确定。
package com.example.zhengdao.baopu.state.face

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceSheetTest {

    @Test
    fun 一行带齐八类逐段且并列不串() {
        val line = FaceSheet.line(FaceFixtures.base("甲"))
        assertTrue(line.startsWith(FaceSheet.HEAD))
        assertTrue(line.endsWith(FaceSheet.TAIL))
        listOf(
            "骨相=方/清晰/适中/平/高/宽/轻·左",
            "眼=中/长/内双/平/中/中",
            "眉=中/平直/中/平",
            "鼻=中/直/肉/中/正/略露",
            "耳=贴/中/分离",
            "皮肤=油/可见/少量/一般",
            "嘴=上唇薄下唇厚/中/平/不露",
            "嘴态=静息、笑",
            "发=短发/中分/直/露出额头/圆/短/自然/黑",
            "须=胡茬/短/修剪",
            "镜=半框/反光无",
            "纹身=无/无/无",
            "腋毛=中/自然/对称/黑",
        ).forEach { part ->
            assertTrue("一行缺段：$part\n$line", line.contains(part))
        }
    }

    @Test
    fun 缺席逐字写未声明出口不替调用方补档() {
        val partial = FaceFixtures.base("甲").copy(hair = null, axillary = null, tattoo = null)
        val line = FaceSheet.line(partial)
        assertTrue(line.contains("发=" + FaceSheet.ABSENT))
        assertTrue(line.contains("腋毛=" + FaceSheet.ABSENT))
        assertTrue(line.contains("纹身=" + FaceSheet.ABSENT))
        assertFalse(line.contains("短发"))
    }

    @Test
    fun 出口一行没有阿拉伯数字且重复确定() {
        val claim = FaceFixtures.base("甲")
        val first = FaceSheet.line(claim)
        val second = FaceSheet.line(claim)
        assertEquals(first, second)
        assertEquals(-1, FaceGuard.digitAt(first))
        assertTrue("档名用汉字不用数字", first.contains("三七") || first.contains("中分"))
        FaceGuard.rejectDigits(first)
    }

    @Test
    fun 不对称腋毛与侧分方向在出口可见() {
        val claim = FaceFixtures.base("甲").copy(
            hair = FaceFixtures.hair(parting = PartingStyle.SIDE, partSide = Side.LEFT),
            axillary = FaceFixtures.axillary(laterality = Laterality.ASYMMETRIC, side = Side.RIGHT),
        )
        val line = FaceSheet.line(claim)
        assertTrue(line.contains("侧分（左）"))
        assertTrue(line.contains("不对称·右"))
    }

    @Test
    fun 数值闸对阿拉伯数字与单位都咬零宽度不放过() {
        try {
            FaceGuard.rejectDigits("发长 3 厘米")
            throw AssertionError("应当抛 IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // 预期
        }
        assertEquals("3", FaceGuard.numericHit("发长 3 厘米"))
        assertEquals("厘米", FaceGuard.numericHit("发长三厘米"))
        assertEquals("3", FaceGuard.numericHit("发长 30 度"))
        assertTrue(FaceGuard.unitHit("发长 30 度")!!.contains("度"))
        assertEquals(null, FaceGuard.numericHit("发长及肩以上"))
    }
}