// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第一千一百四十二批 · 场景地形判据（R1 七档齐／R2 每档两影响齐／R5 零数值）。
package com.example.zhengdao.baopu.state.terrain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerrainCatalogTest {

    /** R1：七档齐，档名逐字钉死，顺序固定。 */
    @Test
    fun `R1_场景地形恰好七档且档名逐字`() {
        assertEquals(7, Terrain.COUNT)
        assertEquals(7, TerrainCatalog.ALL.size)
        assertEquals(
            listOf("平原", "丘陵", "山地", "河谷", "水田", "城镇街巷", "室内"),
            TerrainCatalog.ALL.map { it.label },
        )
    }

    /** R1 后半：与体表 topography 分名——本包类型名不带 Topo，且档名与体表起伏词零重叠。 */
    @Test
    fun `R1_与体表地形分名_档名零重叠`() {
        val surfaceWords = listOf("凸起", "凹陷", "厚度", "肩胛骨", "锁骨上窝", "腹直肌沟", "胸厚")
        assertTrue("本包类型名不许带 Topo 前缀", Terrain::class.java.simpleName != "Topography")
        TerrainCatalog.ALL.forEach { t ->
            surfaceWords.forEach { w ->
                assertTrue("场景地形「${t.label}」不得混用体表词「$w」", !t.label.contains(w))
            }
        }
    }

    /** R2：每档两影响齐，且三个通行档、三个传声档都被用上。 */
    @Test
    fun `R2_每档两影响齐_三档都用上`() {
        assertEquals(3, PassageGrade.COUNT)
        assertEquals(3, SoundGrade.COUNT)
        TerrainCatalog.ALL.forEach { t ->
            assertTrue("${t.label} 必须有通行档", t.passage.label.isNotBlank())
            assertTrue("${t.label} 必须有传声档", t.sound.label.isNotBlank())
        }
        assertEquals(
            "通行三档档名",
            listOf("好走", "难走", "需绕行"),
            PassageGrade.entries.map { it.label },
        )
        assertEquals(
            "传声三档档名",
            listOf("开阔", "阻隔", "回声"),
            SoundGrade.entries.map { it.label },
        )
        assertEquals(
            setOf("好走", "难走", "需绕行"),
            TerrainCatalog.ALL.map { it.passage.label }.toSet(),
        )
        assertEquals(
            setOf("开阔", "阻隔", "回声"),
            TerrainCatalog.ALL.map { it.sound.label }.toSet(),
        )
    }

    /** R2 钉死每档的具体影响映射（唯一真相逐字对账）。 */
    @Test
    fun `R2_七档影响映射逐字`() {
        assertEquals(
            listOf(
                "平原：好走／开阔", "丘陵：难走／开阔", "山地：难走／阻隔",
                "河谷：需绕行／回声", "水田：难走／开阔", "城镇街巷：好走／回声", "室内：好走／阻隔",
            ),
            TerrainCatalog.allLines(),
        )
    }

    /** R5：档位行里一个 ASCII 数字都不许有（只给档）。 */
    @Test
    fun `R5_所有档位行零数值`() {
        TerrainCatalog.allLines().forEach { line ->
            assertTrue("档位行不许有数字：$line", line.none { it in '0'..'9' })
        }
    }
}
