// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百八十八批 · 接线门禁：K5 生产调用点（真注册表、真执行体）+ K6 运行时系统提示文本。
package com.example.zhengdao.baopu.calc

import com.example.zhengdao.baopu.BaopuPreset
import com.example.zhengdao.baopu.RiskClass
import com.example.zhengdao.baopu.RiskMatrix
import com.example.zhengdao.baopu.RiskTable
import com.example.zhengdao.baopu.agent.BaopuToolCatalog
import com.example.zhengdao.baopu.agent.InMemoryToolPrefs
import com.example.zhengdao.baopu.agent.ToolOutcome
import com.example.zhengdao.baopu.agent.ToolRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CalcWiringTest {

    private fun registry(): ToolRegistry {
        val reg = ToolRegistry(InMemoryToolPrefs())
        BaopuToolCatalog.loadInto(reg) { File(".") }
        return reg
    }

    @Test
    fun `K5_真注册表里有calc_冷启可见可执行`() {
        val reg = registry()
        assertTrue("注册表缺 calc", "calc" in reg.names())
        val spec = reg.find("calc") ?: error("冷启 find(\"calc\") 拿到空（不是 stub 就是没注册）")
        assertEquals("R0", spec.riskTier)
        assertTrue("纯计算必须只读", spec.readOnly)
        // 真执行体，不是「注册了却被组锁换成拒绝桩」
        val out = spec.executor(JSONObject().put("expression", "7*8"))
        assertTrue("执行结果：$out", out is ToolOutcome.Ok)
        val json = JSONObject((out as ToolOutcome.Ok).text)
        assertEquals("56", json.getString("exact"))
        assertEquals("56", json.getString("approx"))
    }

    @Test
    fun `K5_表首即calc_默认启用且免解锁`() {
        assertEquals("calc", BaopuToolCatalog.ENTRIES.first().name)
        assertTrue("DEFAULT_ENABLED 缺 calc", "calc" in BaopuToolCatalog.DEFAULT_ENABLED)
        assertEquals(RiskClass.R0, RiskMatrix.baseOf("calc"))
        assertEquals("calc" in RiskTable.DEFAULT.tools, true)
    }

    @Test
    fun `K6_运行时A内核含算数必须调calc那句`() {
        val persona = BaopuPreset.personaText("工作区")
        assertTrue("A 内核缺「需要算数必须调 calc，不许自己估」",
            persona.contains("需要算数必须调 calc，不许自己估"))
        assertTrue("版本要跟着文案升", BaopuPreset.VERSION >= 18)
    }

    @Test
    fun `K6_工具描述也写明不许心算`() {
        val spec = registry().all().first { it.name == "calc" }
        assertTrue("描述不许超长", spec.description.length <= 500)
        assertTrue("描述里要有不自己算的口径", spec.description.contains("不要自己心算或估"))
        assertTrue("描述里要提两栏", spec.description.contains("exact | approx"))
    }

    @Test
    fun `K8_风险表版本号跟表走`() {
        assertEquals(12, RiskTable.DEFAULT_VERSION)
    }
}
