// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 出口测试：一行给档、不带数字、环状带「少见」、搏动带来源。
package com.example.zhengdao.baopu.state.vein

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VeinSheetTest {

    @Test
    fun 青筋一行逐字对() {
        val line = VeinSheet.line(VeinFixtures.fullClaim)
        assertEquals(
            "[青筋] 位置=背侧主干>侧支>柱身末支｜形数=双干｜显度=明显｜走向=分叉｜" +
                "四维=可见=可见·触感硬=略韧·可推移=略动·搏动=微弱｜驱动=充血·皮厚" +
                "（搏动源自相邻动脉）（○本项目约定；非测量）",
            line,
        )
        assertTrue("对外一行不许有阿拉伯数字：$line", VeinGuard.digitAt(line) < 0)
    }

    @Test
    fun 零档位时驱动写未标() {
        val line = VeinSheet.line(
            VeinFixtures.claim(
                visible = 0,
                prominence = VeinProminence.HIDDEN,
                drivers = emptySet(),
            ),
        )
        assertTrue("没有驱动就写未标：$line", line.contains("驱动=未标"))
        assertTrue("搏动没来源就不加尾注：$line", !line.contains("搏动源自"))
    }

    @Test
    fun 环状必须带少见_不标则出口当场红() {
        val marked = VeinSheet.line(
            VeinFixtures.claim(visible = 2, course = VeinCourse.RING, rareMarked = true),
        )
        assertTrue("环状要带（少见）：$marked", marked.contains("走向=环状（少见）"))

        val unmarked = runCatching {
            VeinSheet.line(VeinFixtures.claim(visible = 2, course = VeinCourse.RING))
        }.exceptionOrNull()
        assertTrue("不标少见就该在出口抛：$unmarked", unmarked is IllegalArgumentException)
        assertTrue("抛的是 S6 那条口径：${unmarked?.message}", unmarked?.message.orEmpty().contains("环状走向必须标"))
    }

    @Test
    fun 敏感一行只列非零区且按区序() {
        val line = VeinSheet.sensLine(VeinFixtures.fullSens)
        assertEquals(
            "[敏感] 包皮口缘=一般（黏膜/角化）；系带=较敏（个体差异·年龄）；" +
                "冠状沟=较敏（黏膜/角化）；龟头=较敏（暴露时长）；柱身=一般（皮厚）" +
                "（○本项目约定；非测量）",
            line,
        )
        assertTrue("敏感行同样不带数字：$line", VeinGuard.digitAt(line) < 0)
    }

    @Test
    fun 敏感全零档写未标() {
        val line = VeinSheet.sensLine(listOf(SensClaim(SensZone.GLANS, SensGrade.NONE)))
        assertEquals("[敏感] 未标（○本项目约定；非测量）", line)
    }
}
