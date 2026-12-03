// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零三批 · 判据 R1／R2 的真跑轮：867 的结论**真从 738 尾部出得去**。
// 口径照 995（`ProportionWiringTest`）：真 722 三行（FormFixtures＋BodyReadback）、真 738 管道，
// 只换块源。三件事必须当场判得出来：
//   · 装了块源 ⇒ 恰好一行（或几条结论），位置在比例块之后、外观卡之前；
//   · 只挂缝不绑源 ⇒ 一条都不出，与"没有本单"逐字节一致（不许编一具默认身子）；
//   · 判据出红 ⇒ 只出结论，不出形状行（形状行是"照着写"的输入，红行是"不许写"的拦截）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GenitalShapeWiringTest {

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        GenitalShapeRuntime.resetForTest()
        ProportionRuntime.resetForTest()
        CastingRuntime.resetForTest()
        CalibrationWiring.readbackProvider = { BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines }
    }

    @After
    fun tearDown() {
        CastingRuntime.detach()
        ProportionRuntime.detach()
        GenitalShapeRuntime.detach()
        CalibrationWiring.resetForTest()
    }

    private fun shapeLines(): List<String> =
        CalibrationWiring.notes(TRIGGER).filter { it.startsWith(GenitalShapeBlock.LINE_HEAD) }

    // ── R1：生产调用点真的能出行 ─────────────────────────────────────────────

    @Test
    fun `W1_装了块源_注入位恰好一条形状行`() {
        val block = GenitalShapeFixtures.legal()
        GenitalShapeRuntime.install({ block })
        val notes = CalibrationWiring.notes(TRIGGER)
        println("── 1103 W1 本轮注入口 ──\n" + notes.joinToString("\n"))
        assertEquals("恰好一条形状行", 1, shapeLines().size)
        assertEquals("722 三行仍在最前", 3, notes.take(3).count { it.isNotBlank() })
        assertTrue("形状行排在 722 三行之后", notes.indexOfFirst { it.startsWith(GenitalShapeBlock.LINE_HEAD) } >= 3)
        assertTrue(
            "回执里能看见写前那一行",
            GenitalShapeRuntime.receiptLines().any { it.startsWith("${GenitalShapeRuntime.TRACE_TAG} 写前 ") },
        )
    }

    /** 注入行逐字来自 867 的唯一机读出口：装配层不改字、不补数、不换档名。 */
    @Test
    fun `W2_注入行逐字等于块的唯一出口`() {
        val block = GenitalShapeFixtures.legal()
        GenitalShapeRuntime.install({ block })
        assertEquals("装配层不许改字", block.line(), shapeLines().single())
    }

    /**
     * 不动别人的门禁：852 判据三把 `[外观]` 钉在末段、995 把比例块排在它前面；
     * 1103 的身体读数段只能夹在两者**之间**——这一条同时保护三个方向。
     */
    @Test
    fun `W3_形状段不抢外观卡的末段_排在比例块之后`() {
        CastingRuntime.install(cards = { listOf(castingCard()) })
        ProportionRuntime.install({ ProportionFixtures.inRange() })
        GenitalShapeRuntime.install({ GenitalShapeFixtures.legal() })
        val notes = CalibrationWiring.notes(TRIGGER)
        val ratioAt = notes.indexOfFirst { it.startsWith(ProportionBlock.LINE_HEAD) }
        val shapeAt = notes.indexOfFirst { it.startsWith(GenitalShapeBlock.LINE_HEAD) }
        val castingAt = notes.indexOfFirst { it.startsWith(CastingRuntime.LINE_HEAD) }
        assertTrue("三块都得在", ratioAt >= 0 && shapeAt >= 0 && castingAt >= 0)
        assertTrue("形状段排在比例块之后", ratioAt < shapeAt)
        assertTrue("形状段排在外观卡之前", shapeAt < castingAt)
        assertEquals("外观卡仍是本轮最后一段（852 的门禁不许被顶掉）", notes.size - 1, castingAt)
    }

    // ── 未绑块源：一声不出（不许编默认身子）────────────────────────────────

    @Test
    fun `F1_只挂缝不绑块源_一条形状行都不出_逐字节一致`() {
        val baseline = CalibrationWiring.notes(TRIGGER)
        assertTrue("夹具轮本身要有内容，否则这条断言是空的", baseline.isNotEmpty())
        GenitalShapeRuntime.install()
        assertEquals("只挂缝不绑源 ⇒ 零注入", 0, shapeLines().size)
        assertEquals("与没装本单逐字节一致", baseline, CalibrationWiring.notes(TRIGGER))
        assertTrue("没有块就没有写前回执", GenitalShapeRuntime.receiptLines().isEmpty())
    }

    @Test
    fun `F2_块源抛错当没有_不把异常带进主链`() {
        val baseline = CalibrationWiring.notes(TRIGGER)
        GenitalShapeRuntime.install({ error("块源炸了") })
        assertEquals("异常不许穿出 738", 0, shapeLines().size)
        assertEquals("抛错也当没有", baseline, CalibrationWiring.notes(TRIGGER))
    }

    @Test
    fun `F3_卸缝即回滚_与没有本单逐字节一致`() {
        val baseline = CalibrationWiring.notes(TRIGGER)
        GenitalShapeRuntime.install({ GenitalShapeFixtures.legal() })
        assertEquals("装了确有注入", 1, shapeLines().size)
        GenitalShapeRuntime.detach()
        assertEquals("detach 即回滚", baseline, CalibrationWiring.notes(TRIGGER))
    }

    // ── 判定语义照 867 原样：有红只出结论 ───────────────────────────────────

    @Test
    fun `R3_判据出红_只出结论行_不出形状行`() {
        GenitalShapeRuntime.install({ GenitalShapeFixtures.shortThickUndeveloped() })
        val notes = CalibrationWiring.notes(TRIGGER)
        println("── 1103 R3 本轮注入口 ──\n" + notes.joinToString("\n"))
        assertEquals("红的时候不出形状行", 0, shapeLines().size)
        val red = notes.filter { it.startsWith("[红] " + GenitalShapeJudge.CODE_COMBO_PREFIX) }
        assertEquals("恰好一条互斥结论", 1, red.size)
        assertTrue("结论码是 867 的 X01", red.single().contains(GenitalShapeJudge.CODE_COMBO_PREFIX + "X01"))
    }

    @Test
    fun `R3_越到三级几何_出的是 867 的越级结论`() {
        GenitalShapeRuntime.install({ GenitalShapeFixtures.overL2() })
        val notes = CalibrationWiring.notes(TRIGGER)
        val over = notes.filter { it.contains(GenitalShapeJudge.CODE_OVER_L2) }
        assertEquals("越级结论一条", 1, over.size)
        assertTrue("理由逐字来自 867", over.single().contains(GenitalShapeJudge.WHY_OVER_L2))
    }

    // ── 与 1106 共用一条装配线：多贡献者按注册序，谁也不丢 ────────────────────

    @Test
    fun `W4_两个贡献者并存_按注册序各出一行`() {
        val other: () -> List<String> = { listOf("[体毛] 测试用占位行") }
        GenitalShapeRuntime.install({ GenitalShapeFixtures.legal() })
        CalibrationWiring.addBodyLine(other)
        val tail = CalibrationWiring.notes(TRIGGER).filter { it.startsWith("[") }
        val shapeAt = tail.indexOfFirst { it.startsWith(GenitalShapeBlock.LINE_HEAD) }
        val otherAt = tail.indexOfFirst { it.startsWith("[体毛]") }
        assertTrue("两个贡献者都得在", shapeAt >= 0 && otherAt >= 0)
        assertTrue("按注册序：先注册的在前", shapeAt < otherAt)
        CalibrationWiring.removeBodyLine(other)
        assertEquals("摘掉一个，另一个照出", 1, shapeLines().size)
    }

    // ── R1 源码侧：三处生产调用点真的在文件里 ────────────────────────────────

    @Test
    fun `R1_装配层真的装了 867 的结论`() {
        val src = text(ASSEMBLY)
        assertTrue("774 装配层必须调 GenitalShapeRuntime.install", src.contains("GenitalShapeRuntime.install"))
        assertTrue("回滚位要跟着复位", src.contains("GenitalShapeRuntime.resetForTest"))
    }

    @Test
    fun `R1_738尾部真的留了身体读数这道缝`() {
        val src = text(WIRING)
        assertTrue("738 必须有 bodyLineProviders 缝", src.contains("var bodyLineProviders"))
        assertTrue("notes() 里必须真的取它一次", src.contains("bodyLineProviders.flatMap"))
        assertTrue("复位要把这道缝也清掉", src.contains("bodyLineProviders = emptyList()"))
        assertTrue(
            "夹在比例块与外观卡之间（两头都是别人的门禁）",
            src.indexOf("notes += ratio") < src.indexOf("notes += bodyLineProviders") &&
                src.indexOf("notes += bodyLineProviders") < src.indexOf("notes += casting"),
        )
    }

    @Test
    fun `R1_运行时只在生产源码里_测试不算接线`() {
        val runtime = text(RUNTIME)
        assertTrue("唯一出口是 lines()", runtime.contains("fun lines(): List<String>"))
        assertTrue("点源抛错当没有", runtime.contains("runCatching { blockSource?.invoke() }"))
        assertTrue("块源默认未绑（不许编默认身子）", runtime.contains("var blockSource: (() -> GenitalShapeBlock?)? = null"))
        assertTrue(
            "判据只调 867 的 check，不自己再判一遍",
            runtime.contains("GenitalShapeJudge.check(block)") && !runtime.contains("verdict ="),
        )
    }

    /** 负例：这几个符号不该散到无关文件里，否则上面几条"存在性"断言就是恒真。 */
    @Test
    fun `负例_接线符号不散在无关文件里`() {
        assertFalse("跑引擎不该知道 867 的存在", text(RUN_ENGINE).contains("GenitalShapeRuntime"))
        assertFalse("看图工具不该自己装形状块源", text(PORTRAIT_TOOL).contains("GenitalShapeRuntime.install"))
        assertFalse("装配层不该自己拼形状行", text(ASSEMBLY).contains("GenitalShapeBlock.LINE_HEAD"))
    }

    private fun text(rel: String): String = SrcRoots.find(rel).readText()

    private companion object {
        /** 与 738 既有夹具同口径的 L1 触发句（命中区名 ⇒ 真读索引）。 */
        const val TRIGGER = "写一下龟头的形态"

        const val ASSEMBLY = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
        const val WIRING = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationWiring.kt"
        const val RUNTIME = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/GenitalShapeRuntime.kt"
        const val RUN_ENGINE = "app/src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt"
        const val PORTRAIT_TOOL = "app/src/main/java/com/example/zhengdao/baopu/agent/tools/PortraitAppearanceTool.kt"
    }

    /** 852 夹具同口径的一张最小卡：只填两个有封闭档的字段。 */
    private fun castingCard(): CastingCard = CastingCard(
        roleId = "hero",
        profileId = "profile-hero",
        isMain = true,
        values = mapOf(
            "face.shape" to listOf(AnchorFields.spec("face.shape").words.first()),
            "body.frame" to listOf(AnchorFields.spec("body.frame").words.first()),
        ),
    )
}
