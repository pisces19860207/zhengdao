// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 判据三/四 的源码侧：两个调用点**在文件里真的存在**。
// 单测能证明"判据咬得住"，证明不了"生产链上有人调"——那两条只能读源码。
// 每条都配负例：同一个词在别的文件里查不到，说明断言不是恒真。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProportionCallSiteTest {

    private val assembly = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val wiring = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationWiring.kt"
    private val portraitTool = "app/src/main/java/com/example/zhengdao/baopu/agent/tools/PortraitAppearanceTool.kt"

    private fun text(rel: String): String = SrcRoots.find(rel).readText()

    // ── 判据三：生成前有生产调用点 ─────────────────────────────────────────

    @Test
    fun `判据三_装配层真的装了块源`() {
        val src = text(assembly)
        assertTrue("774 装配层必须调 ProportionRuntime.install", src.contains("ProportionRuntime.install"))
        assertTrue("块源要取 660 的身高", src.contains("spec.heightCm"))
        assertTrue("块源要取 660 的头身比", src.contains("ratios.headBody.value"))
        assertTrue("块源要取 660 的肩峰宽", src.contains("ratios.shoulder.value"))
        assertTrue("块源要取 660 的臂展", src.contains("ratios.armSpan.value"))
        assertTrue("回滚位要跟着复位", src.contains("ProportionRuntime.resetForTest"))
    }

    @Test
    fun `判据三_738尾部真的留了比例块这道缝`() {
        val src = text(wiring)
        assertTrue("738 必须有 ratioProvider 缝", src.contains("var ratioProvider"))
        assertTrue("notes() 里必须真的取它一次", src.contains("ratioProvider?.invoke()"))
        assertTrue("复位要把这道缝也清掉", src.contains("ratioProvider = null"))
        assertTrue(
            "比例块追加在外观卡之前（外观卡的末段位置是 852 判据三钉死的）",
            src.indexOf("notes += ratio") < src.indexOf("notes += casting"),
        )
    }

    // ── 判据四：生成后有调用点 ─────────────────────────────────────────────

    @Test
    fun `判据四_597看图工具真的调了生成后自查`() {
        val src = text(portraitTool)
        assertTrue("必须取当前块", src.contains("ProportionRuntime.currentBlock()"))
        assertTrue("必须调生成后判据", src.contains("ProportionJudge.checkGenerated"))
        assertTrue("必须把 597 的取景喂进去", src.contains("read.extent == Extent.HALF"))
        assertTrue("没有块要明说不判", src.contains("PROPORTION_NO_BLOCK"))
    }

    /** 负例：这两组词不该出现在别处，否则"存在性"断言就是恒真。 */
    @Test
    fun `负例_调用点符号不散在无关文件里`() {
        // cwd 是模块目录 app/：先试仓根，再试上一级（两种都有人跑）。
        val rel = "app/src/test/java/com/example/zhengdao/baopu/state/bodyparts/ProportionSourceAssertTest.kt"
        val sourceAssert = listOf(File(rel), File("../$rel")).first { it.isFile }.readText()
        assertFalse("生成后判据不该被门禁测试自己调用", sourceAssert.contains("ProportionJudge.checkGenerated("))
        assertFalse("装配层不该出现生成后判据", text(assembly).contains("ProportionJudge.checkGenerated"))
        assertFalse("看图工具不该自己装配块源", text(portraitTool).contains("ProportionRuntime.install"))
    }
}
