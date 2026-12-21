// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百六十八批 · 批次 2 · 判定函数负例覆盖扩面（947 的剩余）。
// 三个函数各补「喂坏值 ⇒ 该红分支必须报红」的夹具：
//   SkillApplicability.assess(1) · Containment.judge(2) · SpecGuard.check(1)。
// 每条夹具只坏一处，断言精确到红分支的原话（不许 isEmpty 充负例）；
// 每条夹具都做过一次源级变异（把对应红分支关掉 ⇒ 本文件恰好这一条红 ⇒ 还原），
// 逐条读数见 docs/负例覆盖基线.md。生产判定零改，diff 只在 test 源集。
package com.example.zhengdao.baopu.checkred

import com.example.zhengdao.baopu.SkillApplicability
import com.example.zhengdao.baopu.SkillContext
import com.example.zhengdao.baopu.SkillFit
import com.example.zhengdao.baopu.state.containment.AuditItem
import com.example.zhengdao.baopu.state.containment.AuditState
import com.example.zhengdao.baopu.state.containment.Containment
import com.example.zhengdao.baopu.state.containment.ContainmentFixtures
import com.example.zhengdao.baopu.state.containment.ContainmentState
import com.example.zhengdao.baopu.state.containment.Facing
import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.LimitReason
import com.example.zhengdao.baopu.state.containment.Opening
import com.example.zhengdao.baopu.state.containment.SpaceProfile
import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.form.PartsSpec
import com.example.zhengdao.baopu.state.form.SpecGuard
import com.example.zhengdao.baopu.state.form.FormFixtures as SpecFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckRed968Batch2Test {

    // ── SkillApplicability.assess（SkillContract.kt）────────────────────────

    private fun applies(vararg lines: String): String =
        (listOf("# 装车核对") + lines.toList() + listOf("", "## 步骤", "1. 打开装车单列表")).joinToString("\n")

    /** 三段齐、域名与现场相符：对照态 assess 必 MATCHED。 */
    private val matchingBody = applies(
        "<!-- contract appliesWhen url_domain=example.com -->",
        "<!-- contract success element_appears=文案「装车状态」 -->",
        "<!-- contract protected 不点提交按钮 -->",
    )

    /** S01 · 验收未过的闸（第二百五十五批）：契约全满足也不许入选自动。变异锚 M1。 */
    @Test
    fun `S01_验收未过即使契约全满足也不得入选自动`() {
        val ctx = SkillContext(url = "https://example.com/orders")
        val ok = SkillApplicability.assess("装车核对", matchingBody, 3, ctx)
        assertEquals("对照：契约全满足应 MATCHED", SkillFit.MATCHED, ok.fit)
        assertTrue("对照：满足全前提才可自动选中", ok.autoSelectable)

        val demoted = SkillApplicability.assess("装车核对", matchingBody, 3, ctx, acceptanceOk = false)
        assertEquals("验收未过必须判 UNMATCHED，不许照常 MATCHED", SkillFit.UNMATCHED, demoted.fit)
        assertFalse("验收未过不许被自动选中", demoted.autoSelectable)
        assertEquals("验收未过不许带条件读数为它背书", 0, demoted.checks.size)
        assertEquals("验收未过：不自动选中，可手动点名跑", demoted.note)
        assertEquals(
            "已读成的契约仍须回带（供人手动点名时看见前提）",
            listOf("url_domain=example.com"),
            demoted.contract!!.appliesWhen.map { "${it.kind.wire}=${it.value}" },
        )

        val custom = SkillApplicability.assess(
            "装车核对", matchingBody, 3, ctx,
            acceptanceOk = false,
            acceptanceNote = "连续 2 败已降级",
        )
        assertEquals("调用方给了原因就原样说给人听", "连续 2 败已降级", custom.note)
        assertFalse(custom.autoSelectable)
        assertEquals(SkillFit.UNMATCHED, custom.fit)
    }

    // ── Containment.judge（state/containment/Containment.kt）────────────────

    private val roomy = SpaceProfile(Grade.LARGE, Grade.LARGE, Grade.LARGE, Opening.FRONT)

    /** C01 · 开口位置与站位需求不相容 ⇒ 硬原因，必判进不去。变异锚 M2。 */
    @Test
    fun `C01_开口位置不合必须判进不去`() {
        val passing = ContainmentFixtures.audit(Stance.PRONE)
        val good = Containment.judge(roomy, Stance.PRONE, Facing.TOWARD, passing)
        assertEquals("对照：前开口伏姿进得去", ContainmentState.FIT, good.state)
        assertEquals("对照：进得去不带原因", 0, good.reasons.size)

        val badSpace = roomy.copy(opening = Opening.SIDE)
        val verdict = Containment.judge(badSpace, Stance.PRONE, Facing.TOWARD, passing)
        assertEquals("侧开口不在伏姿容许开口里 ⇒ 进不去", ContainmentState.NOFIT, verdict.state)
        assertEquals("只该点名开口位置不合", listOf(LimitReason.OPENING_POSITION_CONFLICT), verdict.reasons)
        assertEquals("进不去：受限原因＝开口位置不合", verdict.text)
    }

    /** C02 · 姿态合法性未证明 ⇒ 软原因，最多勉强（永远不到进得去）。变异锚 M3。 */
    @Test
    fun `C02_姿态合法性未证明不得说进得去`() {
        val unproven = ContainmentFixtures.audit(Stance.KNEEL, mapOf(AuditItem.LIMIT to AuditState.UNPROVEN))
        val verdict = Containment.judge(roomy, Stance.KNEEL, Facing.TOWARD, unproven)
        assertEquals("未证明不是过，绝不许判进得去", ContainmentState.MARGINAL, verdict.state)
        assertEquals("只该点名姿态合法性未证明", listOf(LimitReason.LEGALITY_UNPROVEN), verdict.reasons)
        assertEquals("勉强：受限原因＝姿态合法性未证明（限位）", verdict.text)
        assertFalse("没证明过四项就不算四项全过", verdict.audit.allPass)
    }

    // ── SpecGuard.check（state/form/SpecGuard.kt）──────────────────────────

    /** G01 · 部件覆盖值超口径表域（胸肌止点 pec_insertion）⇒ 拒收。变异锚 M4。 */
    @Test
    fun `G01_胸肌止点超域必须拒`() {
        val props = SpecFixtures.props
        val table = SpecFixtures.zones
        SpecGuard.check(SpecFixtures.spec(), props, table) // 对照：默认 spec 不抛

        val bad = SpecFixtures.spec(parts = PartsSpec(pecInsertion = 99.0))
        val ex = assertThrows(IllegalArgumentException::class.java) {
            SpecGuard.check(bad, props, table)
        }
        assertEquals("pec_insertion 超域 0.0..1.0，得 99.0", ex.message)
    }
}