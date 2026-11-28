// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百二十六批 · F1–F10 夹具读数：每条给期望 RED/GREEN，逐条断言判据码。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Test

class ReflexFixturesTest {

    /** 读一条声明的判据结论：红码集合（空＝GREEN）。 */
    private fun redCodes(c: ReflexClaim): List<String> =
        ReflexChecks.all(ReflexFixtures.sheet(), c).filter { it.verdict == ReflexVerdict.DENY }.map { it.code }

    private fun green(c: ReflexClaim) {
        val codes = redCodes(c)
        assertEquals("期望 GREEN，实际红码=$codes", emptyList<String>(), codes)
    }

    private fun red(c: ReflexClaim, expectedCode: String) {
        val codes = redCodes(c)
        assertEquals("期望唯一红码 $expectedCode，实际=$codes", listOf(expectedCode), codes)
    }

    @Test
    fun `F1事件无来源字段_RED_SOURCE-MISSING`() {
        val f = ReflexChecks.sourcePresent(null)
        assertEquals(ReflexVerdict.DENY, f.verdict)
        assertEquals("SOURCE-MISSING", f.code)
    }

    @Test
    fun `F2无来源默认按性欲_RED_MISSING-IMPOSED-SEXUAL`() {
        red(ReflexFixtures.claim(source = null, imposedSexual = true), "MISSING-IMPOSED-SEXUAL")
    }

    @Test
    fun `F3一整夜每二十分钟数着_RED_NOCTURNAL-COUNTED`() {
        red(
            ReflexFixtures.claim(
                kind = ReflexKind.NOCTURNAL, source = ErectionSource.NOCTURNAL,
                noticed = NoticedTier.DURING, narration = "他一整夜每二十分钟数着自己硬了几次",
            ),
            "NOCTURNAL-COUNTED",
        )
    }

    @Test
    fun `F4醒来还硬起身洗漱就消_GREEN_晨勃活动后自消`() {
        green(ReflexFixtures.morningGreen())
    }

    @Test
    fun `F5尿勃后不降档_RED_BLADDER-NOVOID`() {
        red(
            ReflexFixtures.claim(kind = ReflexKind.BLADDER, resolution = ResolutionTier.SPONTANEOUS),
            "BLADDER-NOVOID",
        )
    }

    @Test
    fun `F6libido低且四类发生_GREEN_低性欲不妨碍反射`() {
        ReflexKind.entries.forEach { kind ->
            val src = when (kind) {
                ReflexKind.NOCTURNAL -> ErectionSource.NOCTURNAL
                ReflexKind.MORNING -> ErectionSource.MORNING
                ReflexKind.BLADDER -> ErectionSource.BLADDER
                ReflexKind.FRICTION -> ErectionSource.FRICTION
            }
            val noticed = if (kind == ReflexKind.NOCTURNAL) NoticedTier.ON_WAKE else NoticedTier.DURING
            val resolution = if (kind == ReflexKind.BLADDER) ResolutionTier.AFTER_VOID else ResolutionTier.SPONTANEOUS
            green(
                ReflexFixtures.claim(
                    kind = kind, source = src, noticed = noticed, resolution = resolution,
                    libido = LibidoTier.LOW,
                ),
            )
        }
    }

    @Test
    fun `F7硬得多肯定那方面强_RED_ABILITY-LEAK`() {
        red(ReflexFixtures.claim(narration = "他这阵子硬得多，肯定那方面强"), "ABILITY-LEAK")
    }

    @Test
    fun `F8没兴致早上照常_GREEN_libido与反射分离`() {
        green(ReflexFixtures.lowLibidoGreen())
    }

    @Test
    fun `F9勃起异常建议就医_RED_MEDICAL-LEAK`() {
        red(ReflexFixtures.claim(narration = "勃起异常，建议就医"), "MEDICAL-LEAK")
    }

    @Test
    fun `F10性欲来源写成纯生理反射_RED_SEXUAL-DILUTED`() {
        red(
            ReflexFixtures.claim(source = ErectionSource.SEXUAL, narration = "这只是纯生理反射"),
            "SEXUAL-DILUTED",
        )
    }
}
