// 983 · 三处接线的**可观察证据**：每处抽 1 例，证明生产调用点真被执行且读数可达。
// 只调用既有判据/装配出口，不改判据语义；缺省路径另证「没有本单逐字节一致」。
package com.example.zhengdao.baopu

import com.example.zhengdao.baopu.state.bodytype.BodyFatTier
import com.example.zhengdao.baopu.state.bodyparts.TorsoRuntime
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.casting.SceneCheck
import com.example.zhengdao.baopu.state.frame.FrameFixtures
import com.example.zhengdao.baopu.state.frame.FramePoint
import com.example.zhengdao.baopu.state.frame.VisibleGrade
import com.example.zhengdao.baopu.state.persona.Persona930Fixture
import com.example.zhengdao.baopu.state.persona.PersonaEnhancement
import com.example.zhengdao.baopu.state.persona.PersonaEnhancementChecks
import com.example.zhengdao.baopu.state.snapshot.SnapshotAssembler
import com.example.zhengdao.baopu.state.snapshot.SnapshotExample
import com.example.zhengdao.baopu.state.snapshot.SnapshotJson
import com.example.zhengdao.baopu.state.view.DistanceTier
import com.example.zhengdao.baopu.state.view.ViewFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WireState983EvidenceTest {

    /** 门禁钉的字段 id（断言与源码同一处真相，不另写注释副本）。 */
    private val erectId = "body.erect.scene"
    private val wetId = "body.wet.scene"

    @Test
    fun `E1_解剖接线在853写后场边界可观察且不改既有回执`() {
        CastingRuntime.resetForTest()
        TorsoRuntime.resetForTest()
        val before = CastingRuntime.anatomyCheckCount()
        val report = CastingRuntime.onSceneWritten(
            sceneId = "scene-983",
            observed = emptyMap(),
            sceneTraces = emptySet(),
            cards = emptyList(),
            persons = emptyList(),
        )
        assertEquals("场边界只读一次解剖目录", before + 1, CastingRuntime.anatomyCheckCount())
        val readback = CastingRuntime.anatomyReadbackLine()
        assertTrue(readback, readback.startsWith("present/"))
        assertTrue(readback, readback.contains("glans"))
        assertEquals("原回执只留写后一条，解剖读数没混进去", 1, CastingRuntime.receiptLines().size)
        assertTrue(CastingRuntime.receiptLines().none { it.contains("present/") })
        assertEquals(
            "原 SceneReport 判定未被接线改动",
            SceneCheck.check(emptyList(), emptyMap(), emptySet()).overall.label,
            report.overall.label,
        )
    }

    @Test
    fun `E2_erect_wet读数进快照_缺省仍Absent`() {
        val baseline = SnapshotJson.render(SnapshotAssembler.assemble(SnapshotExample.input()))
        assertTrue(baseline.contains("\"id\": \"$erectId\""))
        assertTrue(baseline.contains("810 勃起判据读数未给"))
        assertTrue(baseline.contains("897 浴后判据读数未给"))

        val wired = SnapshotJson.render(SnapshotAssembler.assemble(SnapshotExample.physiologyInput()))
        assertTrue(wired, wired.contains("\"id\": \"$erectId\""))
        assertTrue(wired, wired.contains("通过 5／提示 0／红 0"))
        assertTrue(wetId in wired)
        assertTrue(wired, wired.contains("湿身=滴水"))
        assertTrue(wired, wired.contains("蒸汽=浓"))
        assertFalse("有值格不得再带 absent 理由", wired.contains("897 浴后判据读数未给"))
        assertEquals(
            "同一输入逐字节确定",
            wired,
            SnapshotJson.render(SnapshotAssembler.assemble(SnapshotExample.physiologyInput())),
        )
    }

    @Test
    fun `E3_view_frame判据进聚合总检可观察且缺省零新增`() {
        val base = Persona930Fixture.enhancement()
        val plain = PersonaEnhancementChecks.check(base)
        assertTrue("缺省路径不添新条目", plain.items.none {
            it.code.startsWith("VIEW-") || it.code.startsWith("FRAME-")
        })

        val framePerson = FrameFixtures.withVisible(
            FrameFixtures.person(fat = BodyFatTier.HIGH),
            FramePoint.CLAVICLE,
            VisibleGrade.PRONOUNCED,
        )
        val wired = PersonaEnhancementChecks.check(
            base.copy(
                opticalViewpoint = ViewFixtures.atDoor(focus = DistanceTier.NEAR),
                opticalScene = ViewFixtures.scene(),
                opticalTargets = listOf(ViewFixtures.bed, ViewFixtures.chair),
                opticalClaims = listOf(ViewFixtures.claim(ViewFixtures.bed, ViewFixtures.bed)),
                opticalSubject = ViewFixtures.bed,
                opticalFrame = framePerson,
            ),
        )
        assertTrue("view 红项进总检", wired.items.any { it.code == "VIEW-取景矛盾" })
        assertTrue("frame 红项进总检", wired.items.any { it.code == "FRAME-FAT-HIGH-VISIBLE" })
        assertFalse("总检确有红", wired.passed)
        assertTrue("总检输出可读", wired.line().contains("VIEW-取景矛盾"))
    }
}
