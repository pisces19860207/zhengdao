// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十九批 · V1–V5 变异：逐个关掉一条规则，断言「指定的那条红」消失。
// 只断言「有红」会漏掉第二道锁顶替，所以每条都核到具体判据码。
package com.example.zhengdao.baopu.state.garment

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentLockMutation929Test {

    @After
    fun clear() {
        GarmentLockRuleSwitch.reset()
    }

    private fun ablate(id: String, fixture: String) {
        val expected = requireNotNull(GarmentLockFixtures.EXPECTED[fixture]) { "期望表缺 $fixture" }
        val before = GarmentLockFixtures.run(fixture)
        assertEquals("变异前 $fixture 判词须对期望", expected.first, before.verdict)
        val code = requireNotNull(expected.second) { "$fixture 的红码不能为空" }
        assertTrue("变异前 $fixture 须命中 $code，实为 ${before.codes}", before.codes.contains(code))

        GarmentLockRuleSwitch.ablate(id)
        val after = GarmentLockFixtures.run(fixture)
        assertNotEquals("变异 $id 后 $fixture 判词必须偏离", expected.first, after.verdict)
        assertFalse("变异 $id 后 $code 必须消失，实为 ${after.codes}", after.codes.contains(code))
        println("MUTATION|$id|$fixture|${before.verdict}:$code -> ${after.verdict}")
    }

    @Test
    fun `V1去无事件检查_F1必须偏离`() = ablate("V1", "F1")

    @Test
    fun `V2允许越级_F2必须偏离`() = ablate("V2", "F2")

    @Test
    fun `V3去继承_F11必须偏离`() = ablate("V3", "F11")

    @Test
    fun `V4去汇总一致_F5必须偏离`() = ablate("V4", "F5")

    @Test
    fun `V5允许评判_F10必须偏离`() = ablate("V5", "F10")

    @Test
    fun `变异后开关全部复位且未知变异被拒`() {
        listOf("V1", "V2", "V3", "V4", "V5").forEach { GarmentLockRuleSwitch.ablate(it) }
        assertEquals(
            "V1=false,V2=false,V3=false,V4=false,V5=false",
            GarmentLockRuleSwitch.snapshot(),
        )
        GarmentLockRuleSwitch.reset()
        assertEquals(
            "V1=true,V2=true,V3=true,V4=true,V5=true",
            GarmentLockRuleSwitch.snapshot(),
        )
        var rejected = false
        try {
            GarmentLockRuleSwitch.ablate("V6")
        } catch (ex: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("未知变异必须被拒", rejected)
        println("MUTATION-RESET|5/5")
    }
}
