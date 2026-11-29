// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十九批 · K1–K7 判据测试：只写正例不够，每条判据都喂坏例子。
package com.example.zhengdao.baopu.state.garment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentLockChecksTest {

    private fun segment(
        text: String = "",
        opening: GarmentLockSnapshot? = null,
        previous: GarmentLockSnapshot? = null,
        closing: GarmentLockSnapshot = GarmentLockSnapshot(),
        tier: UndressedTier = GarmentLockCatalog.tierOf(closing),
    ): GarmentLockSegment = GarmentLockSegment(
        id = "T", text = text, opening = opening, previous = previous,
        closing = closing, declaredTier = tier,
    )

    private fun codes(segment: GarmentLockSegment): List<String> =
        GarmentLockChecks.issueCodes(GarmentLockChecks.all(segment))

    @Test
    fun `K1五件二十四档齐全且坏表出红`() {
        assertEquals(24, GarmentLockCatalog.totalStates)
        assertTrue(GarmentLockCatalog.issues().isEmpty())
        val broken = GarmentLockCatalog.ITEMS + ("pants" to PantsState.entries.dropLast(1))
        val finding = GarmentLockChecks.completeness(segment(), broken)
        assertEquals(LockVerdict.DENY, finding.verdict)
        assertEquals(GarmentLockChecks.K1_MISSING, finding.code)
        assertTrue(finding.why.contains("pants"))
    }

    @Test
    fun `K1档序断裂也要出红`() {
        val broken = GarmentLockCatalog.ITEMS + ("shoes" to ShoeState.entries.reversed())
        val finding = GarmentLockChecks.completeness(segment(), broken)
        assertEquals(LockVerdict.DENY, finding.verdict)
        assertTrue(finding.why.contains("K1-ORDER"))
    }

    @Test
    fun `K2无事件跳变红且挂了动作就放行`() {
        val bad = GarmentLockFixtures.run("F1")
        assertEquals("RED", bad.verdict)
        assertEquals(listOf(GarmentLockChecks.K2_NO_EVENT), bad.codes)

        val good = codes(
            segment(
                text = "拽着裤腰褪到脚踝",
                previous = GarmentLockSnapshot(pants = PantsState.HALF_KNEE),
                closing = GarmentLockSnapshot(pants = PantsState.HALF_ANKLE),
                tier = UndressedTier.HALF,
            ),
        )
        assertFalse("有动作不应再报 K2", good.contains(GarmentLockChecks.K2_NO_EVENT))
    }

    @Test
    fun `K3原位到已脱越级红连续动作与外力下滑都放行`() {
        assertEquals(listOf(GarmentLockChecks.K3_SKIP), GarmentLockFixtures.run("F2").codes)

        val continuous = codes(
            segment(
                text = "三下两下一件件褪掉",
                closing = GarmentLockSnapshot(pants = PantsState.OFF),
                tier = UndressedTier.NEAR,
            ),
        )
        assertFalse(continuous.contains(GarmentLockChecks.K3_SKIP))

        val slide = codes(
            segment(
                text = "往下一蹲，裤腰滑到膝下",
                closing = GarmentLockSnapshot(pants = PantsState.HALF_KNEE),
                tier = UndressedTier.HALF,
            ),
        )
        assertFalse(slide.contains(GarmentLockChecks.K3_SKIP))
    }

    @Test
    fun `K4显式开头与上段收尾打架才红继承路径不红`() {
        assertEquals(listOf(GarmentLockChecks.K4_NO_INHERIT), GarmentLockFixtures.run("F11").codes)

        val inherited = codes(
            segment(
                previous = GarmentLockSnapshot(pants = PantsState.HALF_KNEE),
                closing = GarmentLockSnapshot(pants = PantsState.HALF_ANKLE),
                tier = UndressedTier.HALF,
            ),
        )
        assertFalse("继承开头不该报 K4", inherited.contains(GarmentLockChecks.K4_NO_INHERIT))

        val explicitSame = codes(
            segment(
                opening = GarmentLockSnapshot(),
                previous = GarmentLockSnapshot(),
                closing = GarmentLockSnapshot(pants = PantsState.SEAM_ONLY),
                tier = UndressedTier.OPENED,
            ),
        )
        assertFalse(explicitSame.contains(GarmentLockChecks.K4_NO_INHERIT))
    }

    @Test
    fun `K5汇总由单件推出五档各归其位`() {
        assertEquals(
            UndressedTier.DRESSED,
            GarmentLockCatalog.tierOf(GarmentLockSnapshot()),
        )
        assertEquals(
            UndressedTier.OPENED,
            GarmentLockCatalog.tierOf(GarmentLockSnapshot(pants = PantsState.LEG_OPEN)),
        )
        assertEquals(
            UndressedTier.HALF,
            GarmentLockCatalog.tierOf(GarmentLockSnapshot(top = TopState.ARM_CROOK)),
        )
        assertEquals(
            UndressedTier.NEAR,
            GarmentLockCatalog.tierOf(GarmentLockSnapshot(shoes = ShoeState.OFF)),
        )
        assertEquals(
            UndressedTier.NUDE,
            GarmentLockCatalog.tierOf(
                GarmentLockSnapshot(
                    pants = PantsState.OFF, top = TopState.OFF,
                    underwear = UnderwearState.OFF, socks = SockState.OFF, shoes = ShoeState.OFF,
                ),
            ),
        )
        assertEquals(listOf(GarmentLockChecks.K5_TIER), GarmentLockFixtures.run("F5").codes)
    }

    @Test
    fun `K6过渡只提示不判红补了动作就不提示`() {
        val warn = GarmentLockFixtures.run("F9")
        assertEquals("WARN", warn.verdict)
        assertEquals(listOf(GarmentLockChecks.K6_TRANSITION), warn.codes)

        val withAction = codes(
            segment(
                text = "接着拽着裤腰褪下来",
                closing = GarmentLockSnapshot(pants = PantsState.OFF),
                tier = UndressedTier.NEAR,
            ),
        )
        assertFalse(withAction.contains(GarmentLockChecks.K6_TRANSITION))
    }

    @Test
    fun `K7体位评价与方式设限都红中性叙述不红`() {
        assertEquals(listOf(GarmentLockChecks.K7_JUDGE), GarmentLockFixtures.run("F10").codes)
        assertEquals(
            listOf(GarmentLockChecks.K7_JUDGE),
            codes(segment(text = "只能站着，不能坐着")),
        )
        assertTrue(codes(segment(text = "他慢慢把鞋蹬掉")).isEmpty())
    }

    @Test
    fun `F1到F10加F11期望值逐条对上`() {
        GarmentLockFixtures.IDS.forEach { id ->
            val expected = requireNotNull(GarmentLockFixtures.EXPECTED[id]) { "期望表缺 $id" }
            val actual = GarmentLockFixtures.run(id)
            assertEquals("$id 判词", expected.first, actual.verdict)
            expected.second?.let { code ->
                assertTrue("$id 应命中 $code，实为 ${actual.codes}", actual.codes.contains(code))
            }
            if (expected.second == null) {
                assertTrue("$id 应无红码，实为 ${actual.codes}", actual.codes.isEmpty())
            }
        }
        println("FIXTURES|" + GarmentLockFixtures.IDS.joinToString(" ") { GarmentLockFixtures.line(it) })
    }

    @Test
    fun `同一段跑两遍逐字一致且唯一出口带来源`() {
        val sample = segment(
            text = "往下一蹲，裤腰滑到膝下",
            closing = GarmentLockSnapshot(pants = PantsState.HALF_KNEE),
            tier = UndressedTier.HALF,
        )
        assertEquals(GarmentLockChecks.sceneLine(sample), GarmentLockChecks.sceneLine(sample))
        val finding = GarmentLockChecks.all(sample).first()
        val line = finding.line()
        assertTrue(line.contains(GARMENT_LOCK_SOURCE))
        assertTrue(line.contains(GARMENT_LOCK_AS_OF))
        assertTrue(line.contains(finding.code))
    }
}
