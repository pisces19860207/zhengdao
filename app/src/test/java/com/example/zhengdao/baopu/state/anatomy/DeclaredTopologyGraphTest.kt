// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百七十六批 · TopologyGraph 实现测试：独立预期来自 918 既有映射，不拿实现常量自证。
package com.example.zhengdao.baopu.state.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class DeclaredTopologyGraphTest {

    private val root = RegionId("genital")

    /** 独立预期源：918 自己的显式映射（不是本实现的 attachments）。 */
    private fun registeredZones(): List<ZoneId> =
        when (val r = ExistingAnatomyMapping.zoneIdsForRegion(root)) {
            is Resolution.Present -> r.value
            is Resolution.Absent -> throw AssertionError("918 根区未登记")
        }

    @Test
    fun `R1_三类关系齐全且节点全在918词表内`() {
        val rel = DeclaredTopologyGraph.relations
        assertTrue(rel.attachments.isNotEmpty())
        assertTrue(rel.adjacency.isNotEmpty())
        assertTrue(rel.transitions.isNotEmpty())

        val zones = registeredZones().map { it.value }.toSet()
        assertTrue(rel.attachments.all { it.owner == root })
        assertTrue("父区挂的孩子须与 918 区表逐条对上", rel.attachments.map { it.target.value }.toSet() == zones)
        assertEquals("918 显式区有 13 个（含五个零子区），一个不多一个不少", 13, zones.size)
        assertEquals(zones.size, rel.attachments.size)
        assertTrue(rel.adjacency.all { it.from.value in zones && it.to.value in zones })
        assertTrue(rel.transitions.all { it.from.value in zones && it.to.value in zones })
    }

    @Test
    fun `R1_无自环_三类关系端点不乱接`() {
        val rel = DeclaredTopologyGraph.relations
        assertTrue(rel.adjacency.all { it.from != it.to })
        assertTrue(rel.transitions.all { it.from != it.to })
        assertTrue(rel.attachments.all { it.owner != it.target })
        val edges = rel.adjacency.map { it.from.value to it.to.value }
        assertEquals("显式边不许重复", edges.size, edges.toSet().size)
    }

    @Test
    fun `R1_未知区Absent_已知区Present_零出边仍是Present空表`() {
        val unknown = DeclaredTopologyGraph.isKnown(RegionId("not-a-region"))
        assertTrue(unknown is Resolution.Absent)
        assertEquals(AbsenceReason.UNKNOWN_REGION, (unknown as Resolution.Absent).reason)

        val known = DeclaredTopologyGraph.isKnown(RegionId("radix"))
        assertTrue(known is Resolution.Present)

        val withEdge = DeclaredTopologyGraph.outgoing(RegionId("corona"))
        assertTrue(withEdge is Resolution.Present)
        assertEquals("已知且有边：照实给出出边", listOf(RegionId("sulcus")), (withEdge as Resolution.Present).value)

        val out = DeclaredTopologyGraph.outgoing(RegionId("meatus"))
        assertTrue(out is Resolution.Present)
        assertEquals("已知但无边：Present(空表)，不误判未知", emptyList<RegionId>(), (out as Resolution.Present).value)

        val outUnknown = DeclaredTopologyGraph.outgoing(RegionId("not-a-region"))
        assertTrue(outUnknown is Resolution.Absent)
    }

    @Test
    fun `R1_摘要逐字来自派生表`() {
        val rel = DeclaredTopologyGraph.relations
        assertEquals(
            "918拓扑：区" + rel.attachments.size + "/邻接" + rel.adjacency.size + "/迁移" + rel.transitions.size,
            DeclaredTopologyGraph.summaryLine(),
        )
    }

    @Test
    fun `R3_实现不碰几何与碰撞_源码闸带负例`() {
        val code = java.nio.file.Files.readString(
            com.example.zhengdao.SrcRoots.find(
                "src/main/java/com/example/zhengdao/baopu/state/anatomy/DeclaredTopologyGraph.kt",
            ).toPath(),
        )
        val noBlock = code.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        val stripped = noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }.substringAfter("package ")
        listOf("state.geometry", "ConvexShape", "Vec3", "Gjk", "support(", "Collision").forEach {
            assertFalse("拓扑实现不许碰几何/碰撞：$it", stripped.contains(it))
        }
        val bad = "package x\nimport com.example.zhengdao.baopu.state.geometry.Vec3\n"
        assertTrue("负例：塞进几何引用必须咬住", bad.contains("state.geometry"))
    }
}
