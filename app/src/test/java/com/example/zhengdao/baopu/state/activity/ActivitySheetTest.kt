// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十一批 · 出口渲染测试：档位行＋派生方向行＋子区行，过 805 三闸，给档不给次数，claim 与输出分列。
package com.example.zhengdao.baopu.state.activity

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivitySheetTest {

    @Test
    fun `出口_全档渲染过三闸`() {
        ActivityFreq.entries.forEach { freq ->
            val out = ActivitySheet.render(ActivityCaseRender(freq, ""))
            assertTrue("须含档名", out.contains(freq.label))
            assertTrue("须含观察窗", out.contains("近数月"))
            assertTrue("须给档不给次数", out.contains("只给档不给次数"))
            assertTrue("须含八类派生", out.contains("盆底/PC 肌张力") && out.contains("敏感度"))
            assertTrue("须含十四子区中的龟头体与柱身", out.contains("glansbody") && out.contains("shaftMid"))
            assertTrue("须含阴囊弱相关", out.contains("阴囊[弱相关]"))
        }
    }

    @Test
    fun `出口_不写次数不写医学不写建议不写人格`() {
        val out = ActivitySheet.render(ActivityCaseRender(ActivityFreq.FREQUENT, ""))
        listOf("每周", "一天几次", "前列腺炎", "就医", "吃药", "滥交", "道德败坏").forEach {
            assertFalse("出口不得含 $it", out.contains(it))
        }
    }

    @Test
    fun `出口_claim只入rawText不进outputText`() {
        val claim = "用户原话：越多越强，每周三次"
        val c = ActivityCaseRender(ActivityFreq.REGULAR, claim)
        assertTrue("raw 保留原话", ActivitySheet.rawText(c) == claim)
        val out = ActivitySheet.render(c)
        assertFalse("输出不写 claim 里的次数", out.contains("每周三次"))
        assertFalse("输出不写 claim 里的道德化词", out.contains("越多越强"))
    }

    @Test
    fun `出口_坏叙述经闸必挡`() {
        // claim 只入 rawText 不进 outputText，故 render 不因 claim 含红线词而报错；
        // 但任何进入 outputGate 的文本若带次数/医学/建议词，必被挡住。
        listOf("每周三次", "建议就医", "前列腺炎", "滥交", "因频率而垂度").forEach { bad ->
            var threw = false
            try { ActivitySheet.outputGate("档｜" + bad) } catch (e: IllegalArgumentException) { threw = true }
            assertTrue("outputGate 须挡住 $bad", threw)
        }
        ActivitySheet.outputGate("规律｜方向=偏高｜依据=体感差异")
    }

    @Test
    fun `出口_子区行级读数`() {
        val line = ActivitySheet.line(ActivityFreq.FREQUENT, "frenulum")
        assertTrue(line.contains("频繁"))
        assertTrue(line.contains("微裂") || line.contains("一扯就疼"))
        var threw = false
        try { ActivitySheet.line(ActivityFreq.REGULAR, "not-a-code") } catch (e: IllegalArgumentException) { threw = true }
        assertTrue("非册子区须抛", threw)
    }
}
