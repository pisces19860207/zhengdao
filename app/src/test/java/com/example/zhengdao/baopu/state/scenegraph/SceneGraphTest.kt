// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百三十六批 · 判据①②：四层节点齐（每层有 id/类型/尺寸档/可通行性）、三类边齐
// （part-of／in·on·behind／affordance 枚举），以及图的不变量（层位、单父、语境）。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.containment.Grade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneGraphTest {

    private val graph = SceneFixtures.graph()

    @Test
    fun `判据一_四层节点齐备_每节点有尺寸档与可通行性`() {
        assertEquals("四层都要有节点", Layer.entries.toSet(), graph.nodes.map { it.layer }.toSet())
        for (node in graph.nodes) {
            val line = node.line()
            assertTrue("节点 ${node.id} 缺尺寸档：$line", line.contains("尺寸"))
            assertTrue("节点 ${node.id} 缺可通行性：$line", Passability.entries.any { it.label in line })
            assertTrue("节点 ${node.id} 缺类型", line.contains(node.type.label))
            assertTrue("节点 id 不许空", node.id.isNotBlank())
        }
    }

    @Test
    fun `判据一_缺任何一层就构造失败`() {
        val error = runCatching {
            SceneGraph(listOf(SceneNode(SceneFixtures.BUILDING, NodeType.HOUSE, Grade.LARGE, Passability.OPEN)), emptyList())
        }.exceptionOrNull()
        assertTrue("缺三层必须当场拒：$error", error is IllegalArgumentException)
        assertTrue("要说清缺层：${error?.message}", error?.message.orEmpty().contains("四层"))
    }

    @Test
    fun `判据二_三类边齐_affordance是闭集五档`() {
        assertEquals("三类边都要出现", EdgeKind.entries.toSet(), graph.edges.map { it.kind }.toSet())
        assertEquals(
            "可做项必须是这五个枚举",
            listOf("SIT", "CRAWL", "LEAN", "PLACE", "PASS"),
            Affordance.entries.map { it.name },
        )
        assertEquals("方位只有三种", setOf(Placement.IN, Placement.ON, Placement.BEHIND), Placement.entries.toSet())
        assertTrue(
            "可做边必须带枚举值",
            graph.edges.filter { it.kind == EdgeKind.AFFORDANCE }.all { it.affordance != null },
        )
        assertTrue(
            "位置边必须带距离档",
            graph.edges.filter { it.kind == EdgeKind.PLACEMENT }.all { it.distance != null },
        )
    }

    @Test
    fun `part_of只能往上挂一层_部件不许直接挂建筑`() {
        val error = runCatching {
            SceneGraph(SceneFixtures.nodes(), SceneFixtures.edges() + SceneEdge.partOf(SceneFixtures.DRAWER, SceneFixtures.BUILDING))
        }.exceptionOrNull()
        assertTrue("部件挂建筑必须拒：$error", error is IllegalArgumentException)
        assertTrue("要说清层位：${error?.message}", error?.message.orEmpty().contains("层位不合"))
    }

    @Test
    fun `每个节点只能有一个父`() {
        val error = runCatching {
            SceneGraph(SceneFixtures.nodes(), SceneFixtures.edges() + SceneEdge.partOf(SceneFixtures.DRAWER, SceneFixtures.BEDROOM))
        }.exceptionOrNull()
        assertTrue("两个父必须拒：$error", error is IllegalArgumentException)
        assertTrue("要说清单父：${error?.message}", error?.message.orEmpty().contains("只能有一个父"))
    }

    @Test
    fun `位置边的空间端只能是房间或物体`() {
        val error = runCatching {
            SceneGraph(
                SceneFixtures.nodes(),
                SceneFixtures.edges() + SceneEdge.placed(SceneFixtures.BED, SceneFixtures.DRAWER, Placement.IN, Grade.SMALL),
            )
        }.exceptionOrNull()
        assertTrue("床放进抽屉必须拒：$error", error is IllegalArgumentException)
        assertTrue("要说清空间端：${error?.message}", error?.message.orEmpty().contains("空间端"))
    }

    @Test
    fun `可做边的语境必须是本节点的上级空间`() {
        val error = runCatching {
            SceneGraph(
                SceneFixtures.nodes(),
                SceneFixtures.edges() + SceneEdge.affords(SceneFixtures.BED, SceneFixtures.GUEST, Affordance.SIT),
            )
        }.exceptionOrNull()
        assertTrue("床在卧室却把可坐登记到客房，必须拒：$error", error is IllegalArgumentException)
        assertTrue("要说清语境：${error?.message}", error?.message.orEmpty().contains("上级空间"))
    }

    @Test
    fun `判据五_同输入同输出_节点与边次序无关且两跑逐字节相同`() {
        val forward = SceneFixtures.graph().snapshot()
        val backward = SceneGraph(SceneFixtures.nodes().reversed(), SceneFixtures.edges().reversed()).snapshot()
        assertEquals("入参次序不许影响快照", forward, backward)
        assertEquals("同一张图两跑必须逐字节相同", forward, SceneFixtures.graph().snapshot())
        assertEquals("边按固定次序排好", graph.edges, graph.edges.sortedWith(SceneEdge.ORDER))
        assertEquals("节点按 id 排好", graph.nodes.map { it.id }, graph.nodes.map { it.id }.sorted())
    }

    @Test
    fun `查询按节点走_上级链从房间追到建筑`() {
        assertEquals(
            listOf(SceneFixtures.CABINET, SceneFixtures.BEDROOM, SceneFixtures.BUILDING),
            graph.lineageOf(SceneFixtures.DRAWER),
        )
        assertEquals(SceneFixtures.CABINET, graph.parentOf(SceneFixtures.DRAWER)?.id)
        assertEquals(SceneFixtures.BUILDING, graph.parentOf(SceneFixtures.BEDROOM)?.id)
        assertTrue("没登记的节点查不到", graph.node("nope") == null)
    }
}