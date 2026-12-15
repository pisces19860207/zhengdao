// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百三十六批 · 判据③④⑤：三态判定、阻塞原因指到节点/边、必须调用既有件（不重算几何）、
// 同输入同输出。每个用例都先看状态，再看「依据」里有没有真的调到那个既有件。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.containment.Facing
import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneJudgeTest {

    private val graph = SceneFixtures.graph()

    private fun judge(request: ActionRequest): SceneVerdict = SceneJudge.judge(graph, request)

    private fun box(x: Double, y: Double, z: Double, half: Double): Box =
        Box(Vec3(x, y, z), Vec3(half, half, half))

    @Test
    fun `判据三_坐下合适_依据里必须有655姿态`() {
        val verdict = judge(SceneFixtures.action(ActionKind.SIT_ON, SceneFixtures.BED))
        assertEquals("合法姿态坐床应当是合适：${verdict.line()}", SceneState.FIT, verdict.state)
        assertTrue("合适不许带阻塞：${verdict.line()}", verdict.blockers.isEmpty())
        assertTrue("必须真调 655 判姿态：${verdict.basis}", verdict.basis.any { it.startsWith("655:姿态=") })
    }

    @Test
    fun `判据五_距离档大只压到勉强_原因指到那条位置边`() {
        val verdict = judge(SceneFixtures.action(ActionKind.PLACE_ON, SceneFixtures.TABLE))
        assertEquals("桌子在房间另一头，放置只能勉强：${verdict.line()}", SceneState.MARGINAL, verdict.state)
        val blocker = verdict.blockers.single()
        assertNotNull("原因必须指到具体那条位置边：${verdict.line()}", blocker.edge)
        assertEquals(SceneFixtures.TABLE, blocker.nodeId)
        assertTrue("要说清是距离档：${blocker.reason}", blocker.reason.contains("距离档大"))
        assertFalse("这是软原因，不许判死", blocker.hard)
    }

    @Test
    fun `判据三_姿态穿地判不合适_硬原因指到节点并带违规类`() {
        val request = SceneFixtures.action(
            ActionKind.SIT_ON,
            SceneFixtures.BED,
            posture = SceneFixtures.posture(segments = SceneFixtures.sunkBody()),
        )
        val verdict = judge(request)
        assertEquals("穿地还坐得下就是假绿：${verdict.line()}", SceneState.NOFIT, verdict.state)
        val hard = verdict.blockers.first { it.hard }
        assertEquals(SceneFixtures.BED, hard.nodeId)
        assertTrue("必须写明 655 判的姿态问题：${hard.reason}", hard.reason.contains("655:姿态不合法"))
        assertTrue("要说清是哪一类违规：${hard.reason}", hard.reason.contains("GROUND_PENETRATION"))
    }

    @Test
    fun `判据二_缺可坐边判不合适_缺的是哪一项要说清`() {
        val verdict = judge(SceneFixtures.action(ActionKind.SIT_ON, SceneFixtures.TABLE))
        assertEquals("桌子上没登记可坐，必须判死：${verdict.line()}", SceneState.NOFIT, verdict.state)
        assertTrue(
            "要说清缺的是 SIT：${verdict.blockers}",
            verdict.blockers.any { it.reason.contains("缺SIT边") },
        )
    }

    @Test
    fun `判据四_节点不在图里必须说清`() {
        val verdict = judge(SceneFixtures.action(ActionKind.SIT_ON, "nope"))
        assertEquals(SceneState.NOFIT, verdict.state)
        assertTrue("缺边原因指不到节点时也要给出事实", verdict.blockers.single().reason.contains("场景图里没有这个节点"))
        assertEquals("nope", verdict.blockers.single().nodeId)
    }

    @Test
    fun `判据三_进房间调741_空间够且容量支持就是合适`() {
        val request = SceneFixtures.action(
            ActionKind.ENTER_ROOM,
            SceneFixtures.BEDROOM,
            posture = SceneFixtures.posture(chain = SceneFixtures.reachChain()),
            spanCm = 30.0,
        )
        val verdict = judge(request)
        assertEquals("主卧中/中/小、站姿正对，应当进得去：${verdict.line()}", SceneState.FIT, verdict.state)
        assertTrue("依据里必须有 741 的结论：${verdict.basis}", verdict.basis.contains("741:空间=进得去"))
        assertTrue("依据里必须有 795 的结论：${verdict.basis}", verdict.basis.contains("795:容量=支持"))
    }

    @Test
    fun `判据四_进房间朝向不合由741判死_原因带朝向`() {
        val request = SceneFixtures.action(
            ActionKind.ENTER_ROOM,
            SceneFixtures.CORRIDOR,
            facing = Facing.AWAY,
        )
        val verdict = judge(request)
        assertEquals("背对着开不了口，站姿不成立：${verdict.line()}", SceneState.NOFIT, verdict.state)
        val hard = verdict.blockers.filter { it.hard }
        assertTrue("必须带 741 的朝向原因：$hard", hard.any { it.reason.contains("741:朝向不合") })
        assertEquals(SceneFixtures.CORRIDOR, hard.first().nodeId)
    }

    @Test
    fun `判据三_进房间调795_容量矛盾判不合适`() {
        val request = SceneFixtures.action(
            ActionKind.ENTER_ROOM,
            SceneFixtures.GUEST,
            posture = SceneFixtures.posture(chain = SceneFixtures.reachChain()),
            spanCm = 30.0,
        )
        val verdict = judge(request)
        assertEquals("容量口径自相矛盾，不许据此安排进人：${verdict.line()}", SceneState.NOFIT, verdict.state)
        assertTrue("依据里必须有 795：${verdict.basis}", verdict.basis.contains("795:容量=矛盾"))
        assertTrue(
            "原因要指到 795：${verdict.blockers}",
            verdict.blockers.any { it.reason.contains("795") && it.hard },
        )
    }

    @Test
    fun `判据三_够不着由655可达传给741_硬原因写够不着`() {
        val request = SceneFixtures.action(
            ActionKind.ENTER_ROOM,
            SceneFixtures.BEDROOM,
            posture = SceneFixtures.posture(chain = SceneFixtures.reachChain()),
            spanCm = 300.0,
        )
        val verdict = judge(request)
        assertEquals("30 厘米的臂够不到 3 米：${verdict.line()}", SceneState.NOFIT, verdict.state)
        assertTrue("依据里要有 655 的可达读数：${verdict.basis}", verdict.basis.contains("655:可达=不过"))
        assertTrue(
            "741 的够不着必须原样带出：${verdict.blockers}",
            verdict.blockers.any { it.hard && it.reason.contains("741:够不着") },
        )
    }

    @Test
    fun `判据三_钻入调741_差一档判勉强`() {
        val request = SceneFixtures.action(
            ActionKind.CRAWL_INTO,
            SceneFixtures.CABINET,
            stance = Stance.KNEEL,
            posture = SceneFixtures.posture(chain = SceneFixtures.reachChain()),
            spanCm = 30.0,
        )
        val verdict = judge(request)
        assertEquals("柜内宽只有小档、跪姿要中档，只能勉强：${verdict.line()}", SceneState.MARGINAL, verdict.state)
        assertTrue("依据里要有 741：${verdict.basis}", verdict.basis.contains("741:空间=勉强"))
        assertTrue(
            "原因要带 741 的档差：${verdict.blockers}",
            verdict.blockers.any { it.reason.contains("741:开口太窄") },
        )
    }

    @Test
    fun `判据三_穿过调742_孔小壁厚判不合适`() {
        val verdict = judge(SceneFixtures.action(ActionKind.PASS_THROUGH, SceneFixtures.HOLE))
        assertEquals("低孔、小径、厚壁，站姿过不去：${verdict.line()}", SceneState.NOFIT, verdict.state)
        assertTrue("依据里要有 742：${verdict.basis}", verdict.basis.contains("742:孔位=不能过"))
        assertTrue(
            "原因要指到 742 的阻断项：${verdict.blockers}",
            verdict.blockers.any { it.hard && it.reason.startsWith("742:") },
        )
    }

    @Test
    fun `判据三_穿过能过的门判合适`() {
        val verdict = judge(SceneFixtures.action(ActionKind.PASS_THROUGH, SceneFixtures.DOOR))
        assertEquals("高孔、大径、薄壁，站姿过得去：${verdict.line()}", SceneState.FIT, verdict.state)
        assertTrue("依据里要有 742：${verdict.basis}", verdict.basis.contains("742:孔位=能过"))
    }

    @Test
    fun `可通行性不可通行直接判死`() {
        val request = SceneFixtures.action(
            ActionKind.CRAWL_INTO,
            SceneFixtures.WARDROBE,
            stance = Stance.KNEEL,
            posture = SceneFixtures.posture(chain = SceneFixtures.reachChain()),
            spanCm = 30.0,
        )
        val verdict = judge(request)
        assertEquals("登记为不可通行就不许钻：${verdict.line()}", SceneState.NOFIT, verdict.state)
        assertTrue(
            "原因要写明可通行性：${verdict.blockers}",
            verdict.blockers.any { it.hard && it.reason.contains("不可通行") },
        )
    }

    @Test
    fun `可通行性勉强只压到勉强`() {
        val verdict = judge(SceneFixtures.action(ActionKind.PASS_THROUGH, SceneFixtures.SIDE_DOOR))
        assertEquals("侧门勉强可通行，穿过只能勉强：${verdict.line()}", SceneState.MARGINAL, verdict.state)
        assertTrue(
            "原因要写明可通行性：${verdict.blockers}",
            verdict.blockers.any { it.reason.contains("勉强可通行") },
        )
    }

    @Test
    fun `判据三_互穿由655判_原因指到位置边`() {
        val shapes = mapOf<String, ConvexShape>(
            SceneFixtures.BED to box(0.0, 100.0, 0.0, 30.0),
            SceneFixtures.BEDROOM to box(0.0, 101.0, 0.0, 30.0),
        )
        val request = SceneFixtures.action(
            ActionKind.SIT_ON,
            SceneFixtures.BED,
            posture = SceneFixtures.posture(shapes = shapes),
        )
        val verdict = judge(request)
        assertEquals("床陷进墙里还坐得下就是假绿：${verdict.line()}", SceneState.NOFIT, verdict.state)
        val hard = verdict.blockers.first { it.hard }
        assertNotNull("原因要指到床与卧室那条位置边：${verdict.line()}", hard.edge)
        assertTrue("必须写明是 655 判的互穿：${hard.reason}", hard.reason.contains("655:与"))
        assertTrue("要说清互穿：${hard.reason}", hard.reason.contains("互穿"))
    }

    @Test
    fun `缺741空间档只记未证明_不许替它判`() {
        val request = SceneFixtures.action(
            ActionKind.CRAWL_INTO,
            SceneFixtures.BOX,
            stance = Stance.KNEEL,
            posture = SceneFixtures.posture(chain = SceneFixtures.reachChain()),
            spanCm = 30.0,
        )
        val verdict = judge(request)
        assertEquals("没登记空间档就钻不进去，只能说未证明：${verdict.line()}", SceneState.MARGINAL, verdict.state)
        assertTrue(
            "原因要写明缺 741：${verdict.blockers}",
            verdict.blockers.any { it.reason.contains("缺 741 空间档") },
        )
    }

    @Test
    fun `判据五_同输入同输出_两次判定逐字节相同`() {
        val request = SceneFixtures.action(ActionKind.CRAWL_INTO, SceneFixtures.CABINET, stance = Stance.KNEEL)
        val first = judge(request).line()
        val second = SceneJudge.judge(SceneFixtures.graph(), request).line()
        assertEquals("同输入必须逐字节相同", first, second)
    }

    @Test
    fun `判据四_三态自洽_不合适必有硬原因_合适不带原因`() {
        val requests = listOf(
            SceneFixtures.action(ActionKind.SIT_ON, SceneFixtures.BED),
            SceneFixtures.action(ActionKind.PLACE_ON, SceneFixtures.TABLE),
            SceneFixtures.action(ActionKind.PASS_THROUGH, SceneFixtures.HOLE),
            SceneFixtures.action(ActionKind.PASS_THROUGH, SceneFixtures.SIDE_DOOR),
        )
        for (request in requests) {
            val verdict = judge(request)
            when (verdict.state) {
                SceneState.FIT -> assertTrue("合适不许带原因：${verdict.line()}", verdict.blockers.isEmpty())
                SceneState.MARGINAL -> assertTrue("勉强必给原因：${verdict.line()}", verdict.blockers.isNotEmpty())
                SceneState.NOFIT -> assertTrue("不合适必有硬原因：${verdict.line()}", verdict.blockers.any { it.hard })
            }
            assertTrue("依据不许空：${verdict.line()}", verdict.basis.isNotEmpty())
        }
    }

    @Test
    fun `尺寸档取741的三档_不另造新档`() {
        assertEquals(listOf("SMALL", "MEDIUM", "LARGE"), Grade.entries.map { it.name })
        assertTrue(
            "位置边的距离档只用这三档",
            graph.edges.filter { it.kind == EdgeKind.PLACEMENT }.all { it.distance in Grade.entries },
        )
    }
}