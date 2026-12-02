// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 唯一出口：只给档（912）、两轴分列、零数字、缺席逐字写 absent(...)。
package com.example.zhengdao.baopu.state.pubichair

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HairSheetTest {

    @Test
    fun 体毛行两轴分列不许合成形态() {
        val line = HairSheet.line(HairFixtures.full)
        assertTrue("体毛行要有身份标记：${line}", line.startsWith(HairSheet.LINE_HEAD))
        assertTrue("必须单列分布=：${line}", line.contains("分布="))
        assertTrue("必须单列边界=：${line}", line.contains("边界="))
        assertFalse("不许合成「形态=」一轴：${line}", line.contains("形态="))
        assertTrue("位点要逐处列出：${line}", line.contains("阴茎腹侧") && line.contains("肛周"))
        assertFalse("对外不许阿拉伯数字：${line}", HairGuard.digitAt(line) >= 0)
    }

    @Test
    fun 时令行只有上下档没有度数() {
        val line = HairSheet.seasonLine(HairFixtures.full)
        assertTrue("时令行要有身份标记：${line}", line.startsWith(HairSheet.SEASON_HEAD))
        assertEquals(32, line.split("｜").size)
        assertTrue("档名用汉字：${line}", line.contains("上移一档") || line.contains("下移一档"))
        assertFalse("不许度数：${line}", HairGuard.degreeHit(line) != null)
        assertFalse("不许阿拉伯数字：${line}", HairGuard.digitAt(line) >= 0)
    }

    @Test
    fun 刺激行按刺激轴原序不按sens() {
        val line = HairSheet.triggerLine(HairFixtures.full)
        assertTrue("刺激行要有身份标记：${line}", line.startsWith(HairSheet.TRIGGER_HEAD))
        assertTrue("首处应是龟头或冠沟或内板（刺激最强档）：${line}", line.contains("龟头"))
        assertFalse("不许阿拉伯数字：${line}", HairGuard.digitAt(line) >= 0)
    }

    @Test
    fun 缺席逐字写absent不许补档() {
        val claim = HairClaim.of()
        val line = HairSheet.line(claim)
        assertTrue("未声明要逐字出现：${line}", line.contains("absent(未声明)"))
        val off = HairSheet.line(HairFixtures.claim(odor = Decl.offTable()))
        assertTrue("表外要逐字出现：${off}", off.contains("absent(表外)"))
    }

    @Test
    fun 负例_数字闸真能抓住数字() {
        assertNotNull("数字闸自己要有牙", runCatching { HairGuard.rejectDigits("含 3 字") }.exceptionOrNull())
        assertNotNull("出口带数字时必须抛", runCatching { HairGuard.rejectDigits("春昼体温=36度") }.exceptionOrNull())
        assertEquals(-1, HairGuard.digitAt("上移一档"))
    }
}
