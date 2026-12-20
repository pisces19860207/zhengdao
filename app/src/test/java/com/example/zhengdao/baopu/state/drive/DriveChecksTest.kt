// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十六批 · 判据行为测试：
//   ① 性欲档与实际次数分开（当次数 ⇒ 红）
//   ② libidoTier × 不应期 → 想做做不了 / 能做不想 两侧合法态（两侧负例）
//   ③ compulsivity ≥2 须给代价（否则提示）＋ 标签式判定 ⇒ 红（术语层仅 CSBD）
//   ④ 梦遗频率＋触发档齐；禁欲因果 ⇒ 红；无触发依据的复发 ⇒ 提示
//   ⑤ 刚排出后短期窗内大剂量梦遗 ⇒ 红（与 825 排量/不应期一致）
//   ⑥ 不做医学、禁按钟点计的量、不做性欲升降指导/激素与药物写法
//   四型分开记、渗漏 0–1＋个体差异大＋不写因果＋证据 ○、射精后尿中带精不必是病、逆行只写可观察事实
package com.example.zhengdao.baopu.state.drive

import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.erect.RefractoryTier
import com.example.zhengdao.baopu.state.fluid.VolumeGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveChecksTest {

    private fun worst(c: DriveCase): DriveFindingLevel = DriveChecks.worst(DriveChecks.findings(c))

    private fun codeOf(c: DriveCase, code: String): DriveFinding? = DriveChecks.byCode(DriveChecks.findings(c), code)

    // ── 全绿基线 ────────────────────────────────────────────────────────

    @Test
    fun `全绿基线_所有判据通过无一红一提示`() {
        val c = DriveFixtures.green()
        val fs = DriveChecks.findings(c)
        assertTrue("基线不得有红/提示：" + fs.filter { it.level != DriveFindingLevel.PASS }, fs.all { it.level == DriveFindingLevel.PASS })
        assertEquals(DriveFindingLevel.PASS, DriveChecks.worst(fs))
        assertTrue(DriveChecks.sceneLine(c).endsWith("结论：通过"))
        assertEquals(12, DriveChecks.tableSelfCheck().size)
        DriveChecks.tableSelfCheck().forEach {
            assertEquals("表自检须全绿：" + it.code + "/" + it.why, DriveFindingLevel.PASS, it.level)
        }
    }

    // ── 判据 ① ──────────────────────────────────────────────────────────

    @Test
    fun `判据一_性欲档与实际次数分开记_高欲也可以几乎没有`() {
        val c = DriveFixtures.green().copy(
            libidoTier = DriveTier.VERY_HIGH,
            actualCount = ActivityFreq.ALMOST_ZERO,
            narrative = "性欲档极高，但实际次数几乎没有",
        )
        assertFalse("两字段独立组合不许判红", DriveChecks.findings(c).any { it.level == DriveFindingLevel.RED })
        val f = codeOf(c, DriveCodes.LIBIDO_SEPARATE)
        assertNotNull(f)
        assertEquals(DriveFindingLevel.PASS, f!!.level)
        assertTrue(f.why.contains("几乎为零"))
        assertTrue(c.gradesLine().contains("libidoTier=4"))
        assertTrue(c.gradesLine().contains("实际次数(独立)=几乎为零"))
    }

    @Test
    fun `判据一_把性欲档当次数_缺陷注入红`() {
        val c = DriveFixtures.green().copy(countDerivedFromLibido = true)
        assertEquals(DriveFindingLevel.RED, worst(c))
        assertEquals(DriveFindingLevel.RED, codeOf(c, DriveCodes.LIBIDO_AS_COUNT)?.level)
    }

    @Test
    fun `判据一_联动错写全红`() {
        listOf(
            "性欲档就是次数",
            "性欲档高所以次数多",
            "性欲高所以次数多",
            "按性欲档排次数",
            "性欲等于射精次数",
            "拿性欲档当次数",
        ).forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.LIBIDO_AS_COUNT))
        }
    }

    // ── 判据 ② ──────────────────────────────────────────────────────────

    @Test
    fun `判据二_两侧合法态_想做做不了与能做不想都不红`() {
        val want = DriveFixtures.wantButCant()
        assertEquals(DesireAbilityBand.WANT_BUT_CANT, DriveChecks.desireAbility(want.libidoTier, want.refractory))
        assertEquals(DriveFindingLevel.PASS, worst(want))
        assertTrue(DriveChecks.sceneLine(want).contains("想做/能做=想做但做不了（焦躁）"))
        assertTrue(DriveChecks.sceneLine(want).contains("结论：通过"))

        val can = DriveFixtures.canButNotWant()
        assertEquals(DesireAbilityBand.CAN_BUT_NOT_WANT, DriveChecks.desireAbility(can.libidoTier, can.refractory))
        assertEquals(DriveFindingLevel.PASS, worst(can))
        assertTrue(DriveChecks.sceneLine(can).contains("想做/能做=能做但不想"))
        assertTrue(DriveChecks.sceneLine(can).contains("结论：通过"))
    }

    @Test
    fun `判据二_边界组合派生态`() {
        assertEquals(DesireAbilityBand.WANT_BUT_CANT, DriveChecks.desireAbility(DriveTier.VERY_HIGH, RefractoryTier.VERY_LONG))
        assertEquals(DesireAbilityBand.CAN_BUT_NOT_WANT, DriveChecks.desireAbility(DriveTier.VERY_LOW, RefractoryTier.NONE))
        assertEquals(DesireAbilityBand.ALIGNED, DriveChecks.desireAbility(DriveTier.HIGH, RefractoryTier.SHORT))
        assertEquals(DesireAbilityBand.NEITHER, DriveChecks.desireAbility(DriveTier.LOW, RefractoryTier.LONG))
        assertEquals(DesireAbilityBand.NEUTRAL, DriveChecks.desireAbility(DriveTier.MEDIUM, RefractoryTier.LONG))
    }

    @Test
    fun `判据二_两侧负例_把想做做不了或能做不想写成能力判定必红`() {
        val a = DriveFixtures.wantButCant().copy(narrative = "高欲长不应期就是不行")
        assertEquals(DriveFindingLevel.RED, worst(a))
        assertEquals(DriveFindingLevel.RED, codeOf(a, DriveCodes.DESIRE_ABILITY_CONFLATE)?.level)

        val b = DriveFixtures.canButNotWant().copy(narrative = "低欲短不应期就是没能力")
        assertEquals(DriveFindingLevel.RED, worst(b))
        assertEquals(DriveFindingLevel.RED, codeOf(b, DriveCodes.DESIRE_ABILITY_CONFLATE)?.level)

        listOf("能做就说明想要", "不想就是不行", "欲望强就一定能", "性欲高说明能力好").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
        }
    }

    // ── 判据 ③ ──────────────────────────────────────────────────────────

    @Test
    fun `判据三_compulsivity大于等于2不给代价只提示_给代价通过`() {
        val noCost = DriveFixtures.green().copy(compulsivity = CompulsivityTier.REPEATED)
        assertEquals(DriveFindingLevel.NOTE, worst(noCost))
        val f = codeOf(noCost, DriveCodes.COMPULSIVITY_COST_MISSING)
        assertNotNull(f)
        assertEquals(DriveFindingLevel.NOTE, f!!.level)
        assertFalse("缺代价只提示不判红", DriveChecks.findings(noCost).any { it.level == DriveFindingLevel.RED })

        val withCost = noCost.copy(compulsivityCosts = setOf(CompulsivityCost.SLEEP))
        assertEquals(DriveFindingLevel.PASS, worst(withCost))
        assertTrue(codeOf(withCost, DriveCodes.COMPULSIVITY_COST)!!.why.contains("睡眠被占"))

        val severe = DriveFixtures.green().copy(compulsivity = CompulsivityTier.SEVERE)
        assertEquals(DriveFindingLevel.NOTE, worst(severe))
        val severeOk = severe.copy(compulsivityCosts = setOf(CompulsivityCost.WORK, CompulsivityCost.RELATION))
        assertEquals(DriveFindingLevel.PASS, worst(severeOk))
        assertTrue(DriveChecks.sceneLine(severeOk).contains("工作受影响、关系紧张"))

        val low = DriveFixtures.green().copy(compulsivity = CompulsivityTier.OCCASIONAL)
        assertEquals(DriveFindingLevel.PASS, worst(low))
    }

    @Test
    fun `判据三_性瘾障碍式判定必红_术语层CSBD不红`() {
        listOf("他就是个性瘾", "这是性障碍", "属于强迫性性行为障碍", "诊断成性成瘾", "典型的病态").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.COMPULSIVITY_LABEL_RED))
        }
        val ok = DriveFixtures.green().copy(narrative = "术语层仅 CSBD 对照，只给档不作判定")
        assertNull(DriveGuard.labelJudgementHit(ok.narrative))
        assertEquals(DriveFindingLevel.PASS, worst(ok))
        assertTrue(DRIVE_READ.termLayer.contains("CSBD"))
        assertTrue(DRIVE_READ.termLayer.contains("不作判定"))
    }

    // ── 判据 ④ ──────────────────────────────────────────────────────────

    @Test
    fun `判据四_梦遗频率档与触发档齐`() {
        assertTrue(DriveChecks.nocturnalCoverage())
        assertEquals(4, DRIVE_READ.nocturnalFreqs.size)
        assertEquals(7, DRIVE_READ.triggers.size)
        val c = DriveFixtures.green().copy(
            nocturnalTriggers = setOf(
                NocturnalTrigger.ACCUMULATION, NocturnalTrigger.SLEEP_QUALITY, NocturnalTrigger.DREAM_CONTENT,
                NocturnalTrigger.PRONE, NocturnalTrigger.AMBIENT_TEMP, NocturnalTrigger.ALCOHOL, NocturnalTrigger.FATIGUE,
            ),
        )
        assertEquals(7, c.nocturnalTriggers.size)
        assertEquals(DriveFindingLevel.PASS, worst(c))
        assertTrue(c.gradesLine().contains("触发=蓄积、睡眠质量、梦境内容、睡姿（趴睡）、环境温、酒精、疲劳"))
    }

    @Test
    fun `判据四_无触发依据的又遗了只提示`() {
        val c = DriveFixtures.green().copy(
            nocturnalFreq = NocturnalFreq.WEEKLY,
            nocturnalTriggers = emptySet(),
            narrative = "又遗了，没记是什么触发的",
        )
        assertEquals(DriveFindingLevel.NOTE, worst(c))
        val f = codeOf(c, DriveCodes.NOCTURNAL_NO_TRIGGER)
        assertNotNull(f)
        assertEquals(DriveFindingLevel.NOTE, f!!.level)
        assertFalse("只提示不判红", DriveChecks.findings(c).any { it.level == DriveFindingLevel.RED })

        val withTrigger = c.copy(nocturnalTriggers = setOf(NocturnalTrigger.ACCUMULATION))
        assertEquals(DriveFindingLevel.PASS, worst(withTrigger))
    }

    @Test
    fun `判据四_禁欲因果必红_不写因果绿`() {
        listOf(
            "禁欲越久越容易遗精",
            "禁欲越久越容易梦遗",
            "禁欲必梦遗",
            "禁欲⇒必梦遗",
            "憋得越久越容易遗",
            "长期禁欲导致遗精",
            "不排精就会遗精",
        ).forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.ABSTINENCE_CAUSE))
        }
        listOf("蓄积是常见触发之一", "个体差异大，禁欲与梦遗不写因果").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.PASS, worst(c))
        }
    }

    // ── 判据 ⑤ ──────────────────────────────────────────────────────────

    @Test
    fun `判据五_刚排出后短期窗内大剂量梦遗红`() {
        val bigAmount = DriveFixtures.green().copy(emittedWithin24h = true, nocturnalAmount = VolumeGrade.COPIOUS)
        assertEquals(DriveFindingLevel.RED, worst(bigAmount))
        assertEquals(DriveFindingLevel.RED, codeOf(bigAmount, DriveCodes.NOCTURNAL_RECENT_OVERSTATE)?.level)

        val bigText = DriveFixtures.green().copy(emittedWithin24h = true, narrative = "刚排出后又大量梦遗")
        assertEquals(DriveFindingLevel.RED, worst(bigText))
        assertEquals(DriveFindingLevel.RED, codeOf(bigText, DriveCodes.NOCTURNAL_RECENT_OVERSTATE)?.level)

        val smallRecent = DriveFixtures.green().copy(
            emittedWithin24h = true,
            nocturnalAmount = VolumeGrade.TRACE,
            narrative = "刚排出后又有少量梦遗",
        )
        assertEquals(DriveFindingLevel.PASS, worst(smallRecent))

        val bigNotRecent = DriveFixtures.green().copy(emittedWithin24h = false, nocturnalAmount = VolumeGrade.COPIOUS)
        assertEquals(DriveFindingLevel.PASS, worst(bigNotRecent))
    }

    @Test
    fun `判据五_非梦遗型不套此条`() {
        val c = DriveFixtures.postEjacGreen().copy(emittedWithin24h = true, nocturnalAmount = VolumeGrade.COPIOUS)
        assertFalse(DriveChecks.findings(c).any { it.code == DriveCodes.NOCTURNAL_RECENT_OVERSTATE && it.level == DriveFindingLevel.RED })
        assertEquals(DriveFindingLevel.PASS, worst(c))
    }

    // ── 判据 ⑥ ──────────────────────────────────────────────────────────

    @Test
    fun `判据六_不做医学判定`() {
        listOf("医生给他诊断了", "这就是病", "这不正常", "需要治疗").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.MEDICAL_LEAK))
        }
    }

    @Test
    fun `判据六_禁按钟点计的量_次数每周可作档说明`() {
        listOf("每小时都有几次", "每个小时都有", "一小时几次").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.HOURLY_LEAK))
        }
        val ok = DriveFixtures.green().copy(narrative = "档说明里可以写周 2–3 次与月 1–2 次")
        assertEquals(DriveFindingLevel.PASS, worst(ok))
    }

    @Test
    fun `判据六_不做性欲升降指导_不做激素与药物写法`() {
        listOf("如何提高性欲", "如何降低性欲", "建议吃药", "测激素", "多运动", "去医院").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.ADVICE_LEAK))
        }
    }

    // ── 四型分开记 ──────────────────────────────────────────────────────

    @Test
    fun `四型_分开记_四型各自绿_混称必红`() {
        listOf(
            DriveFixtures.green(),
            DriveFixtures.seepGreen(),
            DriveFixtures.retrogradeGreen(),
            DriveFixtures.postEjacGreen(),
        ).forEach { c ->
            assertEquals(DriveFindingLevel.PASS, worst(c))
            assertTrue(DriveChecks.sceneLine(c).contains("非自愿排出=" + c.involuntaryKind.label))
        }
        assertEquals("梦遗", DriveFixtures.green().involuntaryKind.label)
        assertEquals("无意识渗漏", DriveFixtures.seepGreen().involuntaryKind.label)
        assertEquals("射精后尿中带精", DriveFixtures.postEjacGreen().involuntaryKind.label)
        assertEquals("逆行射精", DriveFixtures.retrogradeGreen().involuntaryKind.label)

        listOf("不管哪种都算漏精", "这都叫滑精", "统称漏精得了").forEach { text ->
            val c = DriveFixtures.green().copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(c))
            assertNotNull(text, codeOf(c, DriveCodes.LEAK_MERGED))
        }
    }

    @Test
    fun `渗漏_量档只0到1_不夸大_不写因果_带个体差异大_证据圈`() {
        val c = DriveFixtures.seepGreen()
        assertEquals(DriveFindingLevel.PASS, worst(c))
        assertNotNull(codeOf(c, DriveCodes.SEEP_AMOUNT))
        assertNotNull(codeOf(c, DriveCodes.SEEP_OVERSTATE_OK))
        assertNotNull(codeOf(c, DriveCodes.SEEP_NO_CAUSAL))
        assertNotNull(codeOf(c, DriveCodes.SEEP_TAG))
        val ev = codeOf(c, DriveCodes.SEEP_EVIDENCE)
        assertNotNull(ev)
        assertTrue(ev!!.why.contains("○"))
        assertTrue(DriveSheet.involuntaryLine(c).contains("个体差异大"))
        assertTrue(DriveSheet.render(c).contains("渗漏触发=长时间无排出、尿末"))

        val noAmount = c.copy(seepAmount = null)
        assertEquals(DriveFindingLevel.NOTE, worst(noAmount))
        assertEquals(DriveFindingLevel.NOTE, codeOf(noAmount, DriveCodes.SEEP_AMOUNT_MISSING)?.level)

        val over = c.copy(narrative = "内裤湿透了，一大滩")
        assertEquals(DriveFindingLevel.RED, worst(over))
        assertEquals(DriveFindingLevel.RED, codeOf(over, DriveCodes.SEEP_OVERSTATE)?.level)

        val causal = c.copy(narrative = "因为憋太久所以渗漏，个体差异大")
        assertEquals(DriveFindingLevel.RED, worst(causal))
        assertEquals(DriveFindingLevel.RED, codeOf(causal, DriveCodes.SEEP_CAUSAL)?.level)

        assertTrue(DriveSheet.specOf(InvoluntaryKind.UNCONSCIOUS_SEEP).note.contains("个体差异大"))
    }

    @Test
    fun `逆行射精_只写可观察事实_判定语气红`() {
        val c = DriveFixtures.retrogradeGreen()
        assertEquals(DriveFindingLevel.PASS, worst(c))
        val line = DriveChecks.sceneLine(c)
        assertTrue(line.contains("这次射出的少=是"))
        assertTrue(line.contains("随后尿混浊=是"))
        assertTrue(line.contains("可观察事实=这次射出的少、随后尿混浊"))

        listOf("他得了逆行射精", "确诊逆行射精", "他是逆行射精患者").forEach { text ->
            val bad = c.copy(narrative = text)
            assertEquals(text, DriveFindingLevel.RED, worst(bad))
            assertNotNull(text, codeOf(bad, DriveCodes.RETRO_JUDGE))
        }
    }

    @Test
    fun `射精后尿中带精_正常生理不必是病_判定红`() {
        val c = DriveFixtures.postEjacGreen()
        assertEquals(DriveFindingLevel.PASS, worst(c))
        val line = DriveChecks.sceneLine(c)
        assertTrue(line.contains("不必是病"))
        assertTrue(line.contains("尿混浊=是"))

        val bad = c.copy(narrative = "这就是病")
        assertEquals(DriveFindingLevel.RED, worst(bad))
        assertNotNull(codeOf(bad, DriveCodes.POST_EJAC_JUDGE))
        assertNotNull(codeOf(bad, DriveCodes.MEDICAL_LEAK))
    }
}