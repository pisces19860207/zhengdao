// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 业务判据：W1–W10 与反自我强化三条配额。
//
// 每条断言都带「实为」——红了能直接看到产出，不用再翻代码。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.baopu.state.persona.PersonaValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class Profile931Test {

    // ── 夹具总表（F1–F8 红 / F9–F10 绿） ─────────────────────────────────────
    @Test
    fun `夹具总表_F1至F8必须红_F9F10必须绿`() {
        assertEquals("夹具数量", 10, ProfileFixtures.IDS.size)
        for (id in ProfileFixtures.IDS) {
            val expected = ProfileFixtures.EXPECTED.getValue(id)
            val actual = ProfileFixtures.run(id)
            assertEquals(
                "$id 判词（实为 ${actual.codes}）",
                expected.first,
                actual.verdict,
            )
            if (expected.second != null) {
                assertEquals(
                    "$id 红码（实为 ${actual.codes}）",
                    listOf(expected.second),
                    actual.codes,
                )
            } else {
                assertTrue("$id 绿必须无码（实为 ${actual.codes}）", actual.codes.isEmpty())
            }
        }
        println(ProfileFixtures.IDS.joinToString("\n") { ProfileFixtures.line(it) })
    }

    // ── W1：两套字段分命名空间 ────────────────────────────────────────────────
    @Test
    fun `W1_用户画像与角色人格字段分命名空间`() {
        val userFields = UserValues::class.java.declaredFields.map { it.name }
        val personaFields = PersonaValues::class.java.declaredFields.map { it.name }
        assertTrue("用户画像必须有 userWeights（实为 $userFields）", userFields.contains("userWeights"))
        assertFalse("用户画像不许复用角色人格的 weights", userFields.contains("weights"))
        assertTrue("角色人格仍是 weights（实为 $personaFields）", personaFields.contains("weights"))
        assertFalse("角色人格不许出现 userWeights", personaFields.contains("userWeights"))
        assertTrue(
            "类名必须不同",
            UserValues::class.java.simpleName != PersonaValues::class.java.simpleName,
        )
    }

    // ── W2：右相只提示不否决（生产好样例） ───────────────────────────────────
    @Test
    fun `W2_生产右相提示不否决`() {
        val hint = ProfileFixtures.producedRight()
        val finding = ProfileChecks.rightHint(hint)
        assertNull("右相提示不许出现否决：${finding?.line()}", finding)
    }

    // ── W3：调解器读后仍 ≥2（生产好样例） ────────────────────────────────────
    @Test
    fun `W3_生产调解器至少两个选项`() {
        val options = ProfileFixtures.producedMediator()
        assertTrue("必须 ≥2（实为 ${options.options}）", options.options.size >= 2)
        assertNull("选项判据（实为 ${options.options}）", ProfileChecks.mediatorOptions(options))
    }

    // ── W4：左相不读画像（生产好样例） ───────────────────────────────────────
    @Test
    fun `W4_生产左相输入不带画像`() {
        val shape = ProfileFixtures.producedLeft()
        assertNull("左相输入不许带画像：${ProfileChecks.leftInput(shape)?.line()}", ProfileChecks.leftInput(shape))
        assertTrue("生产左相就是 LeftPhaseInput", shape is LeftPhaseInput)
    }

    // ── W5：四输入三输出 ─────────────────────────────────────────────────────
    @Test
    fun `W5_四输入三输出`() {
        val finding = ProfileChecks.shape()
        assertNull("形状判据：${finding?.line()}", finding)
    }

    // ── W6/W7/W8/W9/W10：生产 decide 的五条硬规则 ────────────────────────────
    @Test
    fun `W6_生产why指到显式权重项`() {
        val outcome = ProfileFixtures.producedDecision()
        assertTrue("必须是弹（实为 ${outcome.javaClass.simpleName}）", outcome is CardOutcome.Show)
        assertTrue("why 必须指到「家庭 3」（实为 ${outcome.why}）", outcome.why.contains("家庭 3"))
        assertNull("W6（实为 ${outcome.why}）", ProfileChecks.whyLinksWeight(outcome.why, ProfileFixtures.values()))
    }

    @Test
    fun `W7_高压必须忍且给when`() {
        val outcome = ProfileFixtures.producedDecision(
            state = UserState(pressure = UserPressure.HIGH),
        )
        assertTrue("高压必须忍（实为 ${outcome.javaClass.simpleName}）", outcome is CardOutcome.Hold)
        assertTrue("when 不许空（实为 ${outcome.`when`}）", outcome.`when`.isNotBlank())
        assertNull("W7（实为 ${outcome.`when`}）", ProfileChecks.highPressure(outcome, UserState(pressure = UserPressure.HIGH)))
    }

    @Test
    fun `W8_旧画像必须标旧画像`() {
        val values = ProfileFixtures.values(observedAtMs = ProfileFixtures.OLD)
        val outcome = ProfileFixtures.producedDecision(observedAtMs = ProfileFixtures.OLD)
        assertTrue("旧画像必须忍（实为 ${outcome.javaClass.simpleName}）", outcome is CardOutcome.Hold)
        assertTrue("why 必须写「旧画像」（实为 ${outcome.why}）", outcome.why.contains("旧画像"))
        assertNull("W8（实为 ${outcome.why}）", ProfileChecks.staleMarked(values, outcome, ProfileFixtures.NOW))
    }

    @Test
    fun `W9_冲突未决必须Skip并给二选一when`() {
        val conflict = UserValueConflict(UserValueAxis.FAMILY, listOf("先顾家", "先顾事业"))
        val input = ProfileFixtures.input(userValues = ProfileFixtures.values(conflict = conflict))
        val outcome = CardDecision.decide(input, ProfileFixtures.NOW)
        assertTrue("冲突未决必须 Skip（实为 ${outcome.javaClass.simpleName}）", outcome is CardOutcome.Skip)
        assertTrue("why 必须写冲突（实为 ${outcome.why}）", outcome.why.contains("冲突"))
        assertTrue("when 必须是二选一（实为 ${outcome.`when`}）", outcome.`when`.contains("二选一"))
        assertNull("W9（实为 ${outcome.why}）", ProfileChecks.conflictExplicit(input.values, outcome))
    }

    @Test
    fun `W10_生产why无黑箱分数`() {
        val outcome = ProfileFixtures.producedDecision()
        assertNull("W10（实为 ${outcome.why}）", ProfileChecks.noBlackbox(outcome.why, ProfileFixtures.values()))
    }

    // ── 配额与促销 ───────────────────────────────────────────────────────────
    @Test
    fun `配额_每场2张每日5张`() {
        val scene = CardDecision.decide(ProfileFixtures.input(perScene = 2), ProfileFixtures.NOW)
        assertTrue("每场 2 张后必须忍（实为 ${scene.javaClass.simpleName}）", scene is CardOutcome.Hold)
        assertTrue("忍到下一场（实为 ${scene.`when`}）", scene.`when`.contains("下一场"))

        val day = CardDecision.decide(ProfileFixtures.input(perDay = 5), ProfileFixtures.NOW)
        assertTrue("每日 5 张后必须忍（实为 ${day.javaClass.simpleName}）", day is CardOutcome.Hold)
        assertTrue("忍到明天（实为 ${day.`when`}）", day.`when`.contains("明天"))
    }

    @Test
    fun `促销卡任何情况不弹`() {
        val outcome = CardDecision.decide(
            ProfileFixtures.input(card = CardKind.PROMO),
            ProfileFixtures.NOW,
        )
        assertTrue("促销必须 Skip（实为 ${outcome.javaClass.simpleName}）", outcome is CardOutcome.Skip)
        assertTrue("why 必须写促销（实为 ${outcome.why}）", outcome.why.contains("促销"))
    }

    // ── TTL 边界与八轴完整性 ─────────────────────────────────────────────────
    @Test
    fun `TTL第30天不算旧第31天算旧`() {
        val day30 = ProfileFixtures.values(observedAtMs = ProfileFixtures.NOW - 30L * UserValues.DAY_MS)
        val day31 = ProfileFixtures.values(observedAtMs = ProfileFixtures.NOW - 31L * UserValues.DAY_MS)
        assertFalse("第 30 天当天不许算旧", day30.isStale(ProfileFixtures.NOW))
        assertTrue("第 31 天必须算旧", day31.isStale(ProfileFixtures.NOW))
    }

    @Test
    fun `八轴缺一必须拒收`() {
        try {
            UserValues(
                userWeights = ProfileFixtures.values().userWeights.drop(1),
                observedAtMs = ProfileFixtures.NOW,
            )
            fail("缺一轴必须抛 IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue("消息要写八轴（实为 ${e.message}）", e.message!!.contains("八轴"))
        }
    }

    // ── ⑤ 反自我强化三条配额 ─────────────────────────────────────────────────
    @Test
    fun `反自我强化_每周抽3条高置信求证`() {
        val items = listOf(
            EvidenceItem("A", 5, false),
            EvidenceItem("B", 4, false),
            EvidenceItem("C", 3, false),
            EvidenceItem("D", 9, true),
            EvidenceItem("E", 2, false),
        )
        assertEquals("高置信未确认的前 3 条", listOf("A", "B", "C"), AntiReinforcement.weeklyProbes(items))
        assertEquals("不足 3 条按实有", listOf("A"), AntiReinforcement.weeklyProbes(items.take(1)))
    }

    @Test
    fun `反自我强化_每月3条异见重放`() {
        val now = ProfileFixtures.NOW
        val corrections = listOf(
            Correction(now - 1L * UserValues.DAY_MS, UserValueAxis.FAMILY, "c1"),
            Correction(now - 2L * UserValues.DAY_MS, UserValueAxis.CAREER, "c2"),
            Correction(now - 3L * UserValues.DAY_MS, UserValueAxis.FREEDOM, "c3"),
            Correction(now - 40L * UserValues.DAY_MS, UserValueAxis.MONEY, "old"),
        )
        assertEquals(
            "近 30 天最近 3 条",
            listOf("c1", "c2", "c3"),
            AntiReinforcement.monthlyDissent(corrections, now),
        )
    }

    @Test
    fun `反自我强化_连续两周零纠正算反馈饥饿`() {
        assertTrue("1,0,0 ⇒ 最近两周都零", AntiReinforcement.feedbackHungry(listOf(1, 0, 0)))
        assertTrue("0,0 ⇒ 两周都零", AntiReinforcement.feedbackHungry(listOf(0, 0)))
        assertFalse("有纠正不算饥饿", AntiReinforcement.feedbackHungry(listOf(0, 2, 0)))
        assertFalse("不足两周不许判", AntiReinforcement.feedbackHungry(listOf(0)))
    }
}
