// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimEngine
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1519 · 816：角色档案 → 世界模型 → 推演步的总装行为测试（正例/负例/缺省）。 */
class FaceAssemblyTest {

    @After
    fun tearDown() = FaceAssembly.resetForTest()

    private fun surfaceNote(beat: SimBeat): String {
        val done = SimEngine.advance(SceneState.start(), listOf(beat)) as SimRun.Done
        return done.trace.steps.single().stages.first { it.part == SURFACE_STAGE }.note
    }

    @Test
    fun 正例_角色档案挂FaceClaim_门面与推演同读一行() {
        val claim = FaceFixtures.base("甲")
        FaceAssembly.install { mapOf("甲" to claim) }
        assertEquals(claim, FaceAssembly.claimOf("甲"))
        assertEquals(FaceSheet.line(claim), FaceAssembly.line(claim))
        assertEquals(FaceSheet.line(claim), WorldModel.faceLine(listOf(claim)))
        assertEquals(FaceAssembly.sceneLine(listOf(claim)), WorldModel.faceSceneLine(listOf(claim)))

        val pose = FaceAssembly.poseOf(claim, MouthState.SMILE)
        assertNotNull("笑态须可辨", pose)
        assertTrue("笑态与静息形变不同", pose!!.smileChanged(claim.mouth!!.restPose))
        assertNull("未给的说话态不拿静息冒充", FaceAssembly.poseOf(claim, MouthState.SPEAK))

        val note = surfaceNote(SimBeat())
        assertTrue("角色档案索引须进推演 ⑥ 段：${note}", note.contains(FaceSheet.HEAD))
        assertTrue("同场须真调 FaceChecks.scene：${note}", note.contains("同场=过"))
        assertTrue("嘴态须真调 MouthProfile.poseOf：${note}", note.contains("嘴态可读=二"))
    }

    @Test
    fun 正例_本拍faceClaims优先于档案索引_并真进八阶段() {
        FaceAssembly.install { mapOf("甲" to FaceFixtures.base("甲")) }
        val beatClaim = FaceFixtures.base("乙")
        val note = surfaceNote(SimBeat(faceClaims = listOf(beatClaim)))
        assertTrue("本拍显式断言进注：${note}", note.contains(FaceSheet.line(beatClaim)))
        assertFalse("不串用档案里的甲", note.contains("甲"))
    }

    @Test
    fun 负例_默认帅哥无依据与同场五官全同_推演真判红() {
        val bad = FaceFixtures.defaultHandsome("乙")
        val sceneLine = WorldModel.faceSceneLine(listOf(bad))
        assertTrue("须命中 F-S2-DEFAULT-HANDSOME", sceneLine.contains(FaceChecks.S2_HANDSOME))
        val badNote = surfaceNote(SimBeat(faceClaims = listOf(bad)))
        assertTrue("推演须看到单角色红：${badNote}", badNote.contains("同场=红"))

        val a = FaceFixtures.base("甲")
        val b = FaceFixtures.base("乙")
        val same = FaceAssembly.scene(listOf(a, b))
        assertTrue("两主要角色六组全同须红", same.any { it.code == FaceChecks.SHAPE_ALL_SAME })
        assertEquals(Verdict.DENY, FaceChecks.verdictOf(same))
        val sameNote = surfaceNote(SimBeat(faceClaims = listOf(a, b)))
        assertTrue("推演须看到同场差异红：${sameNote}", sameNote.contains("同场=红"))
    }

    @Test
    fun 缺省_无角色档案不出假结论_且旧trace逐字等价() {
        assertEquals("", FaceAssembly.note())
        assertTrue(FaceAssembly.line(null).contains(FaceSheet.ABSENT))
        assertTrue(WorldModel.faceLine(null).contains(FaceSheet.ABSENT))
        assertTrue(WorldModel.faceSceneLine(emptyList()).contains(FaceSheet.ABSENT))
        assertNull(FaceAssembly.poseOf(null, MouthState.SMILE))
        assertEquals("", surfaceNote(SimBeat()))
    }

    private companion object {
        const val SURFACE_STAGE = "827/883/728/929/658/1072 体表与整体状态推进"
    }
}
