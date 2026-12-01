// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：受限只减不增（判据 S4 / 夹具 F3）。
// 三层各自有牙：① 输入侧系数结构上不许 >1；② 求解侧受限前后逐条对照（用 core 绕开合成层，免得被掩盖）；
// ③ 出口侧取较差者，并用反例夹具证明探测器真的会叫。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.Bearing6
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SelfContactRestrictionTest {

    private val body get() = SelfContactFixtures.body

    private fun core(request: SelfContactRequest, restriction: SelfContactRestriction): SelfContactOutcome =
        SelfContactJudge.core(
            SelfContactFixtures.body, SelfContactFixtures.env, request,
            SelfContactFixtures.zoneState("glans", cling = 0), null, restriction,
        )

    @Test
    fun F3_受限前后逐条对照_可达性一律不许提高() {
        val requests = listOf(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans"), Bearing6.FRONT),
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.seg("chest"), Bearing6.BACK),
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.seg("ankle_r"), Bearing6.FRONT),
        )
        val restrictions = SelfContactRestrictions.ALL.filter { it.active }
        for (request in requests) {
            val base = core(request, SelfContactRestrictions.NONE)
            for (restriction in restrictions) {
                val restricted = core(request, restriction)
                val bad = SelfContactMonotonic.violations(base, restricted)
                assertTrue("受限「${restriction.label}」把 ${request.ref} 弄好了：$bad", bad.isEmpty())
                val composed = SelfContactFixtures.judge(request, SelfContactFixtures.zoneState("glans", cling = 0), restriction)
                assertEquals(
                    "受限「${restriction.label}」的出口必须是两者中较差的：${request.ref}",
                    minOf(SelfContactMonotonic.rank(base), SelfContactMonotonic.rank(restricted)),
                    SelfContactMonotonic.rank(composed),
                )
            }
        }
    }

    @Test
    fun 绑手_该手直接退出可达集合且写明原因() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_L, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = 0),
            SelfContactRestrictions.LEFT_ARM_BOUND,
        )
        val blockage = SelfContactFixtures.blocked(out)
        assertTrue(
            "绑左手后左手不许还能碰：${blockage.blockedBy}",
            blockage.blockedBy.contains(SelfContactBlocked.RESTRICTION_BOUND),
        )
        assertTrue("阻断说明必须写明「只减不增」：${blockage.detail}", blockage.detail.contains("只减不增"))
    }

    @Test
    fun 绑另一只手不影响这只手() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = 0),
            SelfContactRestrictions.LEFT_ARM_BOUND,
        )
        val blockedByBound = out is SelfContactOutcome.Blocked &&
            out.blockage.blockedBy.contains(SelfContactBlocked.RESTRICTION_BOUND)
        assertTrue("绑的是左手，右手不该被绑手闸卡住：${SelfContactFixtures.describe(out)}", !blockedByBound)
    }

    @Test
    fun 受限系数结构上不许放开() {
        try {
            SelfContactRestriction("BAD", "越界系数", emptySet(), 1.2, "夹具")
            fail("系数 >1 必须当场拒收：否则「因为更灵活而变好」就从输入侧溜进来了")
        } catch (e: IllegalArgumentException) {
            assertTrue("拒收理由须点明只许收窄：${e.message}", e.message.orEmpty().contains("只许收窄"))
        }
        try {
            SelfContactRestriction("BAD", "零系数", emptySet(), 0.0, "夹具")
            fail("系数 =0 必须拒收")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("只许收窄"))
        }
        assertTrue("出厂受限档必须全在 (0,1] 内", SelfContactRestrictions.ALL.all { it.limitFactor > 0.0 && it.limitFactor <= 1.0 })
    }

    @Test
    fun 反例夹具_受限后变好必须被探测器咬住() {
        val target = SelfContactFixtures.zone("glans")
        val blocked = SelfContactOutcome.Blocked(
            SelfContactBlockage(ContactPart.HAND_R, target, Bearing6.FRONT, listOf(SelfContactBlocked.REACH_SPAN), "夹具：未受限就不行"),
        )
        val forged = SelfContactOutcome.Reached(
            SelfContactReading(
                part = ContactPart.HAND_R,
                target = target,
                targetInstance = "glans.l",
                bearing = Bearing6.FRONT,
                mode = ContactMode.PALM,
                area = AreaTier.SURFACE,
                pressure = PressureTier.LIGHT,
                jointUtilPermille = 500,
                samplesTried = 1,
                evidenceNote = "夹具伪造：受限后反而可达",
            ),
        )
        val bad = SelfContactMonotonic.violations(blocked, forged)
        assertTrue("受限后从不可达变可达，探测器必须叫：$bad", bad.isNotEmpty())
        assertTrue("理由必须点明「反而提高」：$bad", bad.first().contains("反而提高"))
        assertEquals("出口取较差者：伪造的可达不许顶替不可达", blocked, SelfContactMonotonic.worseOf(blocked, forged))
        assertEquals("顺序必须是 可达 > 条件不足 > 不可达", 2, SelfContactMonotonic.rank(forged))
        assertEquals(0, SelfContactMonotonic.rank(blocked))
        assertEquals(
            1,
            SelfContactMonotonic.rank(
                SelfContactOutcome.Insufficient(
                    listOf(SelfContactAbsence("夹具", null, "缺席")),
                    "夹具",
                ),
            ),
        )
    }
}
