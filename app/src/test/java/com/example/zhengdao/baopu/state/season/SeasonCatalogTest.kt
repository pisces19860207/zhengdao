// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第一千一百四十二批 · 通用季节维判据（R3 四季齐／R4 物候锚四条／R5 零数值）。
package com.example.zhengdao.baopu.state.season

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeasonCatalogTest {

    /** R3：四季四档，档名逐字。 */
    @Test
    fun `R3_四季四档逐字`() {
        assertEquals(4, Season.COUNT)
        assertEquals(listOf("春", "夏", "秋", "冬"), Season.entries.map { it.label })
    }

    /** R4：物候锚四条，一季一条，档名逐字。 */
    @Test
    fun `R4_物候锚恰好四条逐字`() {
        assertEquals(4, PhenologyAnchor.COUNT)
        assertEquals(4, PhenologyCatalog.BY_SEASON.size)
        assertEquals(
            listOf("春耕", "双抢", "秋收", "冬闲"),
            PhenologyAnchor.entries.map { it.label },
        )
    }

    /** R4：一季一锚，映射正确，四季不重不漏。 */
    @Test
    fun `R4_一季一锚映射正确`() {
        assertEquals("春耕", PhenologyCatalog.anchorOf(Season.SPRING).label)
        assertEquals("双抢", PhenologyCatalog.anchorOf(Season.SUMMER).label)
        assertEquals("秋收", PhenologyCatalog.anchorOf(Season.AUTUMN).label)
        assertEquals("冬闲", PhenologyCatalog.anchorOf(Season.WINTER).label)
        assertEquals(
            listOf("春→春耕", "夏→双抢", "秋→秋收", "冬→冬闲"),
            PhenologyCatalog.allLines(),
        )
    }

    /** R5：物候锚只给档不给日期——档位行一个 ASCII 数字都不许有。 */
    @Test
    fun `R5_物候档位行零数值`() {
        PhenologyCatalog.allLines().forEach { line ->
            assertTrue("物候锚只给档不给日期：$line", line.none { it in '0'..'9' })
        }
    }
}
