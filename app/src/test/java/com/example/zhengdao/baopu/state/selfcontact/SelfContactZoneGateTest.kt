// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：与 731 区态的交叉校验（判据 S3 / 夹具 F2）＋与 790 区级可达的互证。
// 两条渠道各自独立：731 给「这个面此刻是什么状态」，790 给「区级方位可达判到没判到」；
// 任何一条说不行，本单就不许给接触。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.bearing.BearingOutcome
import com.example.zhengdao.baopu.state.bearing.BearingReach
import com.example.zhengdao.baopu.state.bearing.BearingReachState
import com.example.zhengdao.baopu.state.bearing.DistanceTier
import com.example.zhengdao.baopu.state.zone.ZoneFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfContactZoneGateTest {

    private fun judge(
        request: SelfContactRequest,
        zoneState: com.example.zhengdao.baopu.state.zone.ZoneState? = null,
        zoneReach: BearingOutcome? = null,
    ): SelfContactOutcome =
        SelfContactJudge.judge(SelfContactFixtures.body, SelfContactFixtures.env, request, zoneState, zoneReach)

    @Test
    fun F2_区态说该面被紧贴占用_结论必须不可达() {
        val out = judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = SelfContactZoneGate.CLING_TIGHT),
        )
        val blockage = SelfContactFixtures.blocked(out)
        assertTrue(
            "731 区态 pose.cling=紧贴 ⇒ 结论必须是不可达且点亮 ZONE_CLUNG_TIGHT，实测：${blockage.blockedBy}",
            blockage.blockedBy.contains(SelfContactBlocked.ZONE_CLUNG_TIGHT),
        )
        assertTrue("阻断说明必须引用 731：${blockage.detail}", blockage.detail.contains("731"))
    }

    @Test
    fun F2反例_区态不紧贴时_不许拿这条闸去卡人() {
        val out = judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = 0),
        )
        val blockedByCling = out is SelfContactOutcome.Blocked &&
            out.blockage.blockedBy.contains(SelfContactBlocked.ZONE_CLUNG_TIGHT)
        assertFalse("区态 cling=0 却被紧贴闸卡住＝闸恒红：${SelfContactFixtures.describe(out)}", blockedByCling)
    }

    @Test
    fun 区态说已被压扁_握住必须阻断_掌面不因压扁阻断() {
        val squeeze = judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans"), mode = ContactMode.SQUEEZE),
            SelfContactFixtures.zoneState("glans", flatten = SelfContactZoneGate.FLATTEN_FLAT),
        )
        assertTrue(
            "压扁(3) 下「握住」必须阻断：${SelfContactFixtures.describe(squeeze)}",
            SelfContactFixtures.blocked(squeeze).blockedBy.contains(SelfContactBlocked.ZONE_FLATTENED),
        )
        val palm = judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans"), mode = ContactMode.PALM),
            SelfContactFixtures.zoneState("glans", flatten = SelfContactZoneGate.FLATTEN_FLAT),
        )
        val palmBlocked = palm is SelfContactOutcome.Blocked && palm.blockage.blockedBy.contains(SelfContactBlocked.ZONE_FLATTENED)
        assertFalse("掌面不因「已压扁」被卡（压扁只挡握住）：${SelfContactFixtures.describe(palm)}", palmBlocked)
    }

    @Test
    fun 与790互证_790判该区不可达时本单必须同判不可达() {
        val reach = BearingReach.judge(
            SelfContactFixtures.body, SelfContactFixtures.env, "glans", null, Bearing6.BACK, DistanceTier.CONTACT,
        )
        assertTrue(
            "交叉样例前提：790 对「龟头·后向·贴体」应判 UNREACHABLE，实测 $reach",
            reach is BearingOutcome.Judged && reach.verdict.state == BearingReachState.UNREACHABLE,
        )
        val out = judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans"), Bearing6.BACK),
            SelfContactFixtures.zoneState("glans", cling = 0),
            reach,
        )
        val blockage = SelfContactFixtures.blocked(out)
        assertTrue("790 不可达 ⇒ 本单必须给阻断，实测：${blockage.blockedBy}", blockage.blockedBy.isNotEmpty())
        assertTrue("阻断说明必须点明 790 这条渠道：${blockage.detail}", blockage.detail.contains("790"))
    }

    @Test
    fun 与790互证_790判可达时不许被这条闸卡住() {
        val reach = BearingReach.judge(
            SelfContactFixtures.body, SelfContactFixtures.env, "glans", null, Bearing6.FRONT, DistanceTier.CONTACT,
        )
        assertTrue(
            "交叉样例前提：790 对「龟头·前向·贴体」应判可达，实测 $reach",
            reach is BearingOutcome.Judged && reach.verdict.state == BearingReachState.REACHABLE,
        )
        val out = judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = 0),
            reach,
        )
        val blockedBy790 = out is SelfContactOutcome.Blocked && out.blockage.detail.contains("790")
        assertFalse("790 判可达却被 790 这条渠道卡住＝互证写反了：${SelfContactFixtures.describe(out)}", blockedBy790)
    }

    @Test
    fun 区态缺一维_闸自己记账不补默认() {
        val waiting = ZoneFixtures.query(impact = null).getZoneState("glans")
        val gate = SelfContactZoneGate.gate(waiting, null, ContactMode.SQUEEZE)
        assertTrue(
            "727 无作用点 ⇒ pose.flatten 应记 pending 缺席：${gate.absences.map { it.what + "/" + it.pending }}",
            gate.absences.any { it.what == "pose.flatten" && it.pending == "727" },
        )
        val palm = SelfContactZoneGate.gate(waiting, null, ContactMode.PALM)
        assertTrue("掌面不需要压扁档，不许因此记缺席：${palm.absences.map { it.what }}", palm.absences.none { it.what == "pose.flatten" })
    }

    @Test
    fun 区态整体缺席_闸记一条缺席且不给结论() {
        val gate = SelfContactZoneGate.gate(null, null, ContactMode.PALM)
        assertEquals(1, gate.absences.size)
        assertEquals("731 区态", gate.absences.first().what)
        assertTrue("未注入区态时不许给出任何阻断结论（没有依据）：${gate.blockedBy}", gate.blockedBy.isEmpty())
    }
}
