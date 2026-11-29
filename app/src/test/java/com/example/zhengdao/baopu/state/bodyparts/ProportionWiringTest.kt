// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 判据三/四：生成前（738 尾部注入）与生成后（597 看图工具）两个调用点。
// 口径：真轮——真 722 三行（FormFixtures＋BodyReadback）、真 738 管道，只换块源。
// 「只定不接线」在这里当场红：装缝不绑源 ⇒ 一条 [比例] 都不出；卸缝 ⇒ 与没有本单逐字节一致。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProportionWiringTest {

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        ProportionRuntime.resetForTest()
        CastingRuntime.resetForTest()
        CalibrationWiring.readbackProvider = { BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines }
    }

    @After
    fun tearDown() {
        CastingRuntime.detach()
        ProportionRuntime.detach()
        CalibrationWiring.resetForTest()
    }

    private fun ratioLines(): List<String> =
        CalibrationWiring.notes(TRIGGER).filter { it.startsWith(ProportionBlock.LINE_HEAD) }

    // ── 判据三：生成前有生产调用点 ─────────────────────────────────────────

    @Test
    fun `判据三_装了块源_注入位恰好一条比例行且在教材块之后`() {
        ProportionRuntime.install({ ProportionFixtures.inRange() })
        val notes = CalibrationWiring.notes(TRIGGER)
        println("── 995 判据三 本轮注入口 ──\n" + notes.joinToString("\n"))
        assertEquals("注入位恰好一条", 1, ratioLines().size)
        assertEquals("722 三行仍在最前", 3, notes.take(3).count { it.isNotBlank() })
        assertTrue(
            "比例块排在 722 三行之后",
            notes.indexOfFirst { it.startsWith(ProportionBlock.LINE_HEAD) } >= 3,
        )
        assertTrue("回执里能看见写前那一行", ProportionRuntime.receiptLines().any { it.startsWith("${ProportionRuntime.TRACE_TAG} 写前 ") })
    }

    /**
     * 不动别人的门禁：852 判据三把 `[外观]` 钉在本轮末段，995 的比例块只能排在它**前面**。
     * 这一条同时保护两个方向——比例块在、外观卡仍在末段。
     */
    @Test
    fun `判据三_比例块不抢外观卡的末段位置`() {
        CastingRuntime.install(cards = { listOf(castingCard()) })
        ProportionRuntime.install({ ProportionFixtures.inRange() })
        val notes = CalibrationWiring.notes(TRIGGER)
        val ratioAt = notes.indexOfFirst { it.startsWith(ProportionBlock.LINE_HEAD) }
        val castingAt = notes.indexOfFirst { it.startsWith(CastingRuntime.LINE_HEAD) }
        assertTrue("两块都得在", ratioAt >= 0 && castingAt >= 0)
        assertTrue("比例块排在外观卡之前", ratioAt < castingAt)
        assertEquals("外观卡仍是本轮最后一段（852 的门禁不许被顶掉）", notes.size - 1, castingAt)
    }

    /** 852 夹具同口径的一张最小卡：只填三个有封闭档的字段。 */
    private fun castingCard(): CastingCard = CastingCard(
        roleId = "hero",
        profileId = "profile-hero",
        isMain = true,
        values = mapOf(
            "face.shape" to listOf(AnchorFields.spec("face.shape").words.first()),
            "body.frame" to listOf(AnchorFields.spec("body.frame").words.first()),
        ),
    )

    /** F3：只定不接线——缝挂上了但没绑块源，一条都不许出（与"没有本单"逐字节一致）。 */
    @Test
    fun `F3_装了缝但没绑块源_一条比例行都不出`() {
        val baseline = CalibrationWiring.notes(TRIGGER)
        assertTrue("夹具轮本身要有内容，否则这条断言是空的", baseline.isNotEmpty())
        ProportionRuntime.install()
        assertEquals("只挂缝不绑源 ⇒ 零注入", 0, ratioLines().size)
        assertEquals("与没装本单逐字节一致", baseline, CalibrationWiring.notes(TRIGGER))
        assertTrue("没有块就没有写前回执", ProportionRuntime.receiptLines().isEmpty())
    }

    @Test
    fun `判据三_卸缝即回滚_与没有本单逐字节一致`() {
        val baseline = CalibrationWiring.notes(TRIGGER)
        ProportionRuntime.install({ ProportionFixtures.inRange() })
        assertTrue("装了确有注入", ratioLines().size == 1)
        ProportionRuntime.detach()
        assertEquals("detach 即回滚", baseline, CalibrationWiring.notes(TRIGGER))
    }

    @Test
    fun `判据三_块源抛错当没有_不把异常带进主链`() {
        ProportionRuntime.install({ error("块源炸了") })
        assertEquals("异常不许穿出 738", 0, ratioLines().size)
    }

    /** 注入行逐字来自 ProportionBlock.line()，装配层不改字、不补数。 */
    @Test
    fun `判据三_注入行逐字等于块的唯一出口`() {
        val block = ProportionFixtures.inRange()
        ProportionRuntime.install({ block })
        assertEquals("装配层不许改字", block.line(), ratioLines().single())
    }

    // ── 判据四：生成后有调用点（597 看图工具那一侧的真判定）────────────────

    @Test
    fun `判据四_生成后块与生成前是同一块`() {
        val block = ProportionFixtures.inRange()
        ProportionRuntime.install({ block })
        assertEquals("生成前注入的那一块", block, ProportionRuntime.currentBlock())
        // 生成后拿到的必须是同一块（否则等于拿 A 的档去查 B 的图）。
        val generated = ProportionJudge.checkGenerated(ProportionRuntime.currentBlock(), ProportionFixtures.halfShot())
        assertEquals(listOf(ProportionJudge.CODE_SHOT_HALF), generated.map { it.code })
    }

    @Test
    fun `判据四_没绑块源时生成后不判`() {
        ProportionRuntime.install()
        assertEquals("无块 ⇒ 生成后不判", null, ProportionRuntime.currentBlock())
        assertEquals(
            emptyList<String>(),
            ProportionJudge.checkGenerated(ProportionRuntime.currentBlock(), ProportionFixtures.halfShot()).map { it.code },
        )
    }

    private companion object {
        /** 与 738 既有夹具同口径的 L1 触发句（命中区名 ⇒ 真读索引）。 */
        const val TRIGGER = "写一下龟头的形态"
    }
}
