// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百二十四批 · 行为判据：每条判据都喂正反例子，坏输入必须被咬住。
// 四件齐才出档；三件互不推导（体积≠质量≠坠感）；合法组合全开；
// 分工/医学/计量/充血越界红；出口逐字回显输入档、确定性一致。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.impact.FindingLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightMassBehaviorTest {

    private fun full(
        volume: VolumeTier = VolumeTier.MID,
        mass: MassTier = MassTier.MID,
        load: PendulousLoad = PendulousLoad.SLIGHT,
        density: DensityTier = DensityTier.MUSCULAR,
        posture: WeightPosture = WeightPosture.STAND,
        support: Support = Support.UNDERWEAR,
    ) = WeightMassInput(volume, mass, load, density, posture, support)

    // ── 判据①：三档＋密度齐，缺一即红 ────────────────────────────────

    @Test
    fun `判据一_四件齐通过`() {
        val v = WeightMassSheet.of(full())
        assertTrue(v.complete)
        assertTrue(v.missing.isEmpty())
        assertEquals(FindingLevel.PASS, v.worst)
    }

    @Test
    fun `判据一_缺体积红且缺项点名`() {
        val v = WeightMassSheet.of(full().copy(volumeTier = null))
        assertFalse(v.complete)
        assertEquals(listOf(1), v.missing)
        assertEquals(FindingLevel.RED, v.findings.first().level)
        assertTrue(v.findings.first().why.contains("体积档"))
    }

    @Test
    fun `判据一_缺质量红`() {
        val v = WeightMassSheet.of(full().copy(massTier = null))
        assertEquals(listOf(2), v.missing)
        assertEquals(FindingLevel.RED, v.worst)
    }

    @Test
    fun `判据一_缺坠感红`() {
        val v = WeightMassSheet.of(full().copy(pendulousLoad = null))
        assertEquals(listOf(3), v.missing)
        assertEquals(FindingLevel.RED, v.worst)
    }

    @Test
    fun `判据一_缺密度红`() {
        val v = WeightMassSheet.of(full().copy(densityTier = null))
        assertEquals(listOf(4), v.missing)
        assertEquals(FindingLevel.RED, v.worst)
    }

    @Test
    fun `判据一_全缺四件逐条记全`() {
        assertEquals(listOf(1, 2, 3, 4), WeightMassChecks.missing(WeightMassInput()))
    }

    // ── 判据②③：三件互不推导，合法组合全开 ─────────────────────────

    @Test
    fun `组合_小体积乘沉肌实_合法且逐字回显`() {
        val v = WeightMassSheet.of(
            full(volume = VolumeTier.SMALL, mass = MassTier.HEAVY, density = DensityTier.MUSCULAR),
        )
        assertEquals(FindingLevel.PASS, v.worst)
        assertTrue(v.lines.any { it.contains("体积档=小") })
        assertTrue(v.lines.any { it.contains("质量档=沉") })
        assertTrue(v.lines.any { it.contains("密度=肌实者") })
        assertTrue(v.combination.contains("体位=立位"))
    }

    @Test
    fun `组合_大体积乘轻脂肪_合法且逐字回显`() {
        val v = WeightMassSheet.of(
            full(volume = VolumeTier.VERY_LARGE, mass = MassTier.LIGHT, density = DensityTier.FATTY),
        )
        assertEquals(FindingLevel.PASS, v.worst)
        assertTrue(v.lines.any { it.contains("体积档=很大") })
        assertTrue(v.lines.any { it.contains("质量档=轻") })
        assertTrue(v.lines.any { it.contains("密度=脂肪者") })
    }

    @Test
    fun `组合_同质量立位坠感高与卧位无坠_同时合法`() {
        val stand = WeightMassSheet.of(
            full(mass = MassTier.HEAVY, load = PendulousLoad.SEVERE, posture = WeightPosture.STAND),
        )
        val lie = WeightMassSheet.of(
            full(mass = MassTier.HEAVY, load = PendulousLoad.NONE, posture = WeightPosture.LIE),
        )
        assertEquals(FindingLevel.PASS, stand.worst)
        assertEquals(FindingLevel.PASS, lie.worst)
        assertTrue(stand.lines.any { it.contains("重量感档=坠得难受") })
        assertTrue(lie.lines.any { it.contains("重量感档=无坠感") })
        assertTrue("同质量不同体位应给不同坠感", stand.combination != lie.combination)
    }

    @Test
    fun `判据二R1_同体积不同质量构成反例`() {
        val smallHeavy = full(volume = VolumeTier.SMALL, mass = MassTier.HEAVY)
        val smallLight = smallHeavy.copy(massTier = MassTier.LIGHT)
        assertTrue(
            "同体积(V=小)不同质量(沉/轻) ⇒ 证伪质量是体积的确定函数，反例成立",
            WeightMassChecks.massNotFromVolume(smallHeavy, smallLight),
        )
    }

    @Test
    fun `判据二R2_不同体积不同质量不构成反例`() {
        val smallHeavy = full(volume = VolumeTier.SMALL, mass = MassTier.HEAVY)
        val largeLight = full(volume = VolumeTier.VERY_LARGE, mass = MassTier.LIGHT)
        assertFalse(
            "体积不同且质量不同只是函数在不同输入处取不同值，不能证伪，故不构成反例",
            WeightMassChecks.massNotFromVolume(smallHeavy, largeLight),
        )
    }

    @Test
    fun `判据二R3_反例对照组`() {
        val smallHeavy = full(volume = VolumeTier.SMALL, mass = MassTier.HEAVY)
        val sameVolumeLight = smallHeavy.copy(massTier = MassTier.LIGHT)
        // 同体积同质量
        assertFalse("同体积同质量 ⇒ 不构成反例", WeightMassChecks.massNotFromVolume(smallHeavy, smallHeavy.copy()))
        // 不同体积同质量
        val largeHeavy = full(volume = VolumeTier.VERY_LARGE, mass = MassTier.HEAVY)
        assertFalse("不同体积同质量 ⇒ 不构成反例", WeightMassChecks.massNotFromVolume(smallHeavy, largeHeavy))
        // 缺数（null）：本应成立的"同体积不同质量"只要有一件缺数就不算证据
        assertFalse(
            "缺密度 ⇒ 不构成反例",
            WeightMassChecks.massNotFromVolume(
                smallHeavy.copy(densityTier = null),
                sameVolumeLight.copy(densityTier = null),
            ),
        )
        assertFalse(
            "缺体积 ⇒ 不构成反例",
            WeightMassChecks.massNotFromVolume(
                smallHeavy.copy(volumeTier = null),
                sameVolumeLight.copy(volumeTier = null),
            ),
        )
        assertFalse(
            "缺质量 ⇒ 不构成反例",
            WeightMassChecks.massNotFromVolume(smallHeavy, sameVolumeLight.copy(massTier = null)),
        )
    }

    @Test
    fun `判据二_坠感不随质量推导的正反证据`() {
        val standHigh = full(mass = MassTier.HEAVY, load = PendulousLoad.SEVERE, posture = WeightPosture.STAND)
        val lieNone = full(mass = MassTier.HEAVY, load = PendulousLoad.NONE, posture = WeightPosture.LIE)
        assertTrue("同质量不同体位不同坠感 ⇒ 反例成立", WeightMassChecks.loadNotFromMass(standHigh, lieNone))
        assertFalse(
            "同体位 ⇒ 不构成反例",
            WeightMassChecks.loadNotFromMass(standHigh, standHigh.copy(pendulousLoad = PendulousLoad.NONE)),
        )
        assertFalse(
            "不同质量 ⇒ 不构成反例",
            WeightMassChecks.loadNotFromMass(standHigh, lieNone.copy(massTier = MassTier.LIGHT)),
        )
    }

    @Test
    fun `判据二_把三件说成函数关系红`() {
        assertTrue(WeightMassChecks.derivationLeak("这里由体积推质量").isNotEmpty())
        assertTrue(WeightMassChecks.derivationLeak("坠感由质量决定").isNotEmpty())
        assertTrue(WeightMassChecks.derivationLeak("三件各管各的").isEmpty())
    }

    // ── 判据⑤⑥：分工、医学、计量、充血越界 ──────────────────────────

    @Test
    fun `判据五_邻单档名越界红`() {
        assertTrue(WeightMassChecks.divisionLeak("本单厚度档=3").isNotEmpty())
        assertTrue(WeightMassChecks.divisionLeak("本单三轴档=2").isNotEmpty())
        assertTrue(WeightMassChecks.divisionLeak("体积档=大，质量档=沉").isEmpty())
        assertTrue("分工口径须在源码文案里", WM_DIVISION_NOTE.contains("866") && WM_DIVISION_NOTE.contains("815"))
    }

    @Test
    fun `判据六_医学判断红`() {
        assertTrue(WeightMassChecks.medicalLeak("写睾丸重量异常").isNotEmpty())
        assertTrue(WeightMassChecks.medicalLeak("法医式结论").isNotEmpty())
        assertTrue(WeightMassChecks.medicalLeak("只描述主观坠感").isEmpty())
    }

    @Test
    fun `判据六_计量单位红`() {
        assertTrue(WeightMassChecks.measureLeak("大概三十克").isNotEmpty())
        assertTrue(WeightMassChecks.measureLeak("二十毫升").isNotEmpty())
        assertTrue(WeightMassChecks.measureLeak("约五牛顿").isNotEmpty())
        assertTrue(WeightMassChecks.measureLeak("g/ml 换算").isNotEmpty())
        assertTrue(WeightMassChecks.measureLeak("四档闭集").isEmpty())
    }

    @Test
    fun `判据四_自算充血后质量红`() {
        assertTrue(WeightMassChecks.congestionLeak("充血后重多少").isNotEmpty())
        assertTrue(WeightMassChecks.congestionLeak("只经 810/730 读").isEmpty())
    }

    @Test
    fun `出口_叙述越界由判据出账`() {
        val v = WeightMassSheet.of(full(), "这里由体积推质量，写睾丸重量异常")
        assertEquals(FindingLevel.RED, v.worst)
        assertTrue(v.findings.filter { it.level == FindingLevel.RED }.size >= 2)
    }

    // ── 出口与确定性 ──────────────────────────────────────────────────

    @Test
    fun `出口_缺件不写任何档`() {
        val v = WeightMassSheet.of(full().copy(massTier = null))
        assertEquals(1, v.lines.size)
        assertTrue(v.lines.single().contains("不成立"))
        assertFalse("缺件不得写体积档", v.lines.any { it.contains("体积档=") })
        assertFalse("缺件不得写坠感档", v.lines.any { it.contains("坠感=") })
    }

    @Test
    fun `出口_四件齐写四行`() {
        val v = WeightMassSheet.of(full())
        assertEquals(4, v.lines.size)
    }

    @Test
    fun `出口_同输入逐字一致`() {
        val input = full(volume = VolumeTier.LARGE, mass = MassTier.HEAVY, load = PendulousLoad.OBVIOUS)
        val a = WeightMassSheet.of(input)
        val b = WeightMassSheet.of(input)
        assertEquals(a.lines, b.lines)
        assertEquals(a.combination, b.combination)
        assertEquals(a.findings.map { it.line() }, b.findings.map { it.line() })
    }

    @Test
    fun `档位闭集_四档三档两档齐`() {
        assertEquals(4, VolumeTier.entries.size)
        assertEquals(4, MassTier.entries.size)
        assertEquals(4, PendulousLoad.entries.size)
        assertEquals(3, DensityTier.entries.size)
        assertEquals(3, WeightPosture.entries.size)
        assertEquals(2, Support.entries.size)
        assertEquals(VolumeTier.SMALL, VolumeTier.of(0))
        assertEquals(MassTier.VERY_HEAVY, MassTier.of(3))
        assertEquals(PendulousLoad.SEVERE, PendulousLoad.of(9))
    }
}
