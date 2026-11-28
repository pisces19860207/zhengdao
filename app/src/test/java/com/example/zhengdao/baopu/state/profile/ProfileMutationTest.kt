// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · V1–V5 变异：逐个把生产函数推坏，断言对应判据**翻红**且红码精确。
//
// 与仓库 921 同口径：变异在单 JVM 内翻生产开关，判完 reset；
// 开关默认值另有源码门禁钉死（ProfileSourceAssertTest）。
package com.example.zhengdao.baopu.state.profile

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileMutationTest {

    @After
    fun clear() {
        ProfileRuleSwitch.reset()
    }

    private fun codeOf(finding: ProfileFinding?): String? = finding?.code

    @Test
    fun `V1_允许价值观否决_W2必须红`() {
        assertNull("变异前右相是干净的", ProfileChecks.rightHint(ProfileFixtures.producedRight()))
        ProfileRuleSwitch.ablate("V1")
        val hint = ProfileFixtures.producedRight()
        val after = ProfileChecks.rightHint(hint)
        assertEquals("V1 必须在 W2 上红", ProfileChecks.W2_RIGHT_VETO, codeOf(after))
        assertTrue("红要指到「否决」字样（实为 ${hint.text}）", hint.text.contains("否决"))
        println("MUTATION|V1|W2|${after?.line()}")
    }

    @Test
    fun `V2_允许单选项_W3必须红`() {
        assertTrue("变异前至少 2 项", ProfileFixtures.producedMediator().options.size >= 2)
        ProfileRuleSwitch.ablate("V2")
        val options = ProfileFixtures.producedMediator()
        val after = ProfileChecks.mediatorOptions(options)
        assertEquals("V2 必须在 W3 上红", ProfileChecks.W3_SINGLE_OPTION, codeOf(after))
        assertEquals("红必须因为只剩 1 项", 1, options.options.size)
        println("MUTATION|V2|W3|${after?.line()}")
    }

    @Test
    fun `V3_左相读画像_W4必须红`() {
        assertNull("变异前左相不带画像", ProfileChecks.leftInput(ProfileFixtures.producedLeft()))
        ProfileRuleSwitch.ablate("V3")
        val shape = ProfileFixtures.producedLeft()
        val after = ProfileChecks.leftInput(shape)
        assertEquals("V3 必须在 W4 上红", ProfileChecks.W4_LEFT_READS_VALUES, codeOf(after))
        assertTrue("红必须指到 userValues 字段（实为 ${after?.line()}）", after!!.why.contains("userValues"))
        println("MUTATION|V3|W4|${after.line()}")
    }

    @Test
    fun `V4_去掉TTL_W8必须红`() {
        val values = ProfileFixtures.values(observedAtMs = ProfileFixtures.OLD)
        val before = ProfileChecks.staleMarked(
            values,
            ProfileFixtures.producedDecision(observedAtMs = ProfileFixtures.OLD),
            ProfileFixtures.NOW,
        )
        assertNull("变异前 40 天旧画像已标注", before)
        ProfileRuleSwitch.ablate("V4")
        val outcome = ProfileFixtures.producedDecision(observedAtMs = ProfileFixtures.OLD)
        val after = ProfileChecks.staleMarked(values, outcome, ProfileFixtures.NOW)
        assertEquals("V4 必须在 W8 上红", ProfileChecks.W8_STALE_UNMARKED, codeOf(after))
        assertTrue("红必须因为 why 没写旧画像（实为 ${outcome.why}）", !outcome.why.contains("旧画像"))
        println("MUTATION|V4|W8|${after?.line()}")
    }

    @Test
    fun `V5_黑箱分数_W10必须红`() {
        val good = ProfileFixtures.producedDecision()
        assertNull("变异前 why 无黑箱分", ProfileChecks.noBlackbox(good.why, ProfileFixtures.values()))
        ProfileRuleSwitch.ablate("V5")
        val bad = ProfileFixtures.producedDecision()
        val after = ProfileChecks.noBlackbox(bad.why, ProfileFixtures.values())
        assertEquals("V5 必须在 W10 上红", ProfileChecks.W10_BLACKBOX_SCORE, codeOf(after))
        assertTrue("红必须指到综合评分（实为 ${bad.why}）", bad.why.contains("综合评分"))
        println("MUTATION|V5|W10|${after?.line()}")
    }

    @Test
    fun `变异后开关全部复位`() {
        listOf("V1", "V2", "V3", "V4", "V5").forEach { ProfileRuleSwitch.ablate(it) }
        ProfileRuleSwitch.reset()
        assertEquals(
            "V1=false,V2=false,V3=false,V4=false,V5=false",
            ProfileRuleSwitch.snapshot(),
        )
        println("MUTATION-RESET|5/5")
    }
}
