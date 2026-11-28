// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十八批 · V1–V4 变异：逐个关掉/翻转一条规则，断言对应夹具偏离期望（红被吃掉），
// 且偏离前红码精确可指。变异在单个 JVM 里做，生产开关默认恒正确（另有源码门禁钉死）。
package com.example.zhengdao.baopu.state.garment

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentStateMutation928Test {

    @After
    fun clear() {
        GarmentStateSwitch.reset()
    }

    private fun ablate(id: String, fixture: String) {
        val expected = GarmentStates928Fixtures.EXPECTED.getValue(fixture)
        val baseline = GarmentStates928Fixtures.run(fixture)
        assertEquals("变异前 $fixture 判词须对期望", expected.first, baseline.verdict)
        val code = requireNotNull(expected.second) { "$fixture 期望码为空" }
        assertTrue("变异前 $fixture 须命中 $code，实为 ${baseline.codes}", baseline.codes.contains(code))
        GarmentStateSwitch.ablate(id)
        val after = GarmentStates928Fixtures.run(fixture)
        assertNotEquals("变异 $id 后 $fixture 必须偏离期望（红被吃掉）", expected.first, after.verdict)
        assertFalse("变异 $id 后 $code 必须消失，实为 ${after.codes}", after.codes.contains(code))
        println("MUTATION|$id|$fixture|${baseline.verdict}:$code -> ${after.verdict}")
    }

    @Test
    fun `V1允许两态混写_F2必须偏离`() = ablate("V1", "F2")

    @Test
    fun `V2允许绝对掏不出_F4必须偏离`() = ablate("V2", "F4")

    @Test
    fun `V3强制必须先脱_F8必须偏离`() = ablate("V3", "F8")

    @Test
    fun `V4允许坐着不行_F10必须偏离`() = ablate("V4", "F10")

    @Test
    fun `变异后开关全部复位`() {
        listOf("V1", "V2", "V3", "V4").forEach { GarmentStateSwitch.ablate(it) }
        GarmentStateSwitch.reset()
        assertEquals("默认快照", "V1=true,V2=true,V3=false,V4=true", GarmentStateSwitch.snapshot())
        println("MUTATION-RESET|4/4")
    }
}
