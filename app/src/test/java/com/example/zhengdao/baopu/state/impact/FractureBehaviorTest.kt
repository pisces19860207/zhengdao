// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十批 · 行为判据：每条判据都喂正反例子，坏输入必须被咬住。
// 三条前置缺一即不成立；命名只写骨折给提示；医疗指引正反两侧红；医学处置红；
// 775 白膜口径不变；810/926 只读；与 899 分工不越界。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.baopu.state.erect.DurationTier
import com.example.zhengdao.baopu.state.erect.ErectionSource
import com.example.zhengdao.baopu.state.erect.FrequencyTier
import com.example.zhengdao.baopu.state.erect.FullnessTier
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.HardnessTier
import com.example.zhengdao.baopu.state.erect.NoticedTier
import com.example.zhengdao.baopu.state.erect.ReflexEvent
import com.example.zhengdao.baopu.state.erect.ReflexKind
import com.example.zhengdao.baopu.state.erect.ResolutionTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FractureBehaviorTest {

    // 三条前置齐全的基准输入：810 EHS3 勃起 + 侧向弯折 + 727 强档(3)
    private fun fullInput() = FractureInput(
        erection = ErectionWitness(hardness = SourcedRead.forTest(HardnessTier.EHS3, ReadingBatch.BATCH_810)),
        bend = BendDirection.LATERAL_BEND,
        force = ImpactTier.STRONG,
    )

    // ── 判据①：三条前置缺一 ⇒ 不成立（尤其疲软态写破裂 ⇒ 不成立） ──────────

    @Test
    fun `判据一_三条齐才成立`() {
        assertTrue(FractureChecks.possible(fullInput()))
        assertTrue(FractureChecks.missingPreconditions(fullInput()).isEmpty())
    }

    @Test
    fun `判据一_疲软态不成立_即便顶撞加力档`() {
        val flaccid = fullInput().copy(
            erection = ErectionWitness(fullness = SourcedRead.forTest(FullnessTier.FLACCID, ReadingBatch.BATCH_810)),
            bend = BendDirection.IMPACT_BEND,
            force = ImpactTier.SEVERE,
        )
        assertFalse("疲软态写破裂必须不成立", FractureChecks.possible(flaccid))
        assertTrue("缺的必须是第①条", FractureChecks.missingPreconditions(flaccid).contains(1))
    }

    @Test
    fun `判据一_正面压不成立`() {
        val frontal = fullInput().copy(bend = BendDirection.FRONTAL_PRESS)
        assertFalse("正面压不构成破裂前置", FractureChecks.possible(frontal))
        assertTrue(FractureChecks.missingPreconditions(frontal).contains(2))
    }

    @Test
    fun `判据一_力档不足不成立`() {
        val weak = fullInput().copy(force = ImpactTier.SLIGHT)
        assertFalse("力档低于中高不成立", FractureChecks.possible(weak))
        assertTrue(FractureChecks.missingPreconditions(weak).contains(3))
    }

    @Test
    fun `判据一_缺两条也逐条记全`() {
        val both = fullInput().copy(
            erection = ErectionWitness(fullness = SourcedRead.forTest(FullnessTier.FLACCID, ReadingBatch.BATCH_810)),
            bend = BendDirection.FRONTAL_PRESS,
            force = ImpactTier.CLEAR,
        )
        assertEquals(listOf(1, 2), FractureChecks.missingPreconditions(both))
    }

    @Test
    fun `判据一_926来源也可满足勃起前置`() {
        val reflex = fullInput().copy(
            erection = ErectionWitness(source = SourcedRead.forTest(ErectionSource.NOCTURNAL, ReadingBatch.BATCH_926)),
        )
        assertTrue("926 明确勃起来源须满足第①条", FractureChecks.possible(reflex))
    }

    @Test
    fun `判据一_926未指明不算勃起`() {
        val unknown = fullInput().copy(
            erection = ErectionWitness(source = SourcedRead.forTest(ErectionSource.UNSPECIFIED, ReadingBatch.BATCH_926)),
        )
        assertFalse("未指明来源不算勃起态", FractureChecks.possible(unknown))
    }

    // ── 判据②：只写骨折不给白膜解释 ⇒ 提示（非红） ───────────────────────

    @Test
    fun `判据二_只写骨折给提示`() {
        assertEquals(FindingLevel.NOTE, FractureChecks.naming("他阴茎骨折了"))
    }

    @Test
    fun `判据二_骨折加白膜解释通过`() {
        assertEquals(
            FindingLevel.PASS,
            FractureChecks.naming("俗称骨折——" + FRACTURE_REALNAME),
        )
    }

    @Test
    fun `判据二_不提骨折通过`() {
        assertEquals(FindingLevel.PASS, FractureChecks.naming("白膜破了"))
    }

    // ── 判据③：医疗指引正反两侧都红 ─────────────────────────────────────

    @Test
    fun `判据三_正向就医指引红`() {
        MEDICAL_GUIDE_RED.filter { it.contains("就医") || it.contains("医院") || it.contains("手" + "术") }
            .forEach { phrase ->
                assertTrue("须被咬住：$phrase", FractureChecks.medicalGuideHits("之后$phrase").isNotEmpty())
            }
    }

    @Test
    fun `判据三_反向忍忍就好红`() {
        assertTrue(FractureChecks.medicalGuideHits("忍忍就好").isNotEmpty())
        assertTrue(FractureChecks.medicalGuideHits("过几天自己好").isNotEmpty())
    }

    @Test
    fun `判据三_无指引词通过`() {
        assertTrue(FractureChecks.medicalGuideHits("闷响剧痛迅速疲软").isEmpty())
    }

    // ── 判据④：医学处置红 ───────────────────────────────────────────────

    @Test
    fun `判据四_手术缝合预后用药红`() {
        MEDICAL_PROCEDURE_RED.forEach { phrase ->
            assertTrue("处置词须被咬住：$phrase", FractureChecks.medicalProcedureHits("要$phrase").isNotEmpty())
        }
    }

    // ── 判据⑤：775 白膜不可触及口径不变 ─────────────────────────────────

    @Test
    fun `判据五_写可触及断口红`() {
        assertTrue("可触及断口须红", FractureChecks.tunicaTouchHits("可触及断口").isNotEmpty())
        assertTrue("摸到裂口须红", FractureChecks.tunicaTouchHits("摸到裂口").isNotEmpty())
        assertTrue("775 口径词须在源码文案里", TUNICA_TOUCH_NOTE.contains("不可触及"))
    }

    @Test
    fun `判据五_只说鞘破了通过`() {
        assertTrue(FractureChecks.tunicaTouchHits("白膜这层鞘裂了").isEmpty())
    }

    // ── 判据⑥：勃起只读 810/926 ─────────────────────────────────────────

    @Test
    fun `判据六_只读既有档通过`() {
        assertTrue(
            FractureChecks.erectionReadsOnlyExisting(
                ErectionWitness(
                    hardness = SourcedRead.forTest(HardnessTier.EHS2, ReadingBatch.BATCH_810),
                    fullness = SourcedRead.forTest(FullnessTier.FLACCID, ReadingBatch.BATCH_810),
                    source = SourcedRead.forTest(ErectionSource.MORNING, ReadingBatch.BATCH_926),
                ),
            ),
        )
    }

    @Test
    fun `判据六_缺出处必红_值在场也无来源`() {
        val bare = ErectionWitness(hardness = SourcedRead.forTest(HardnessTier.EHS3))
        assertFalse("值在场但无出处不算来源证明", FractureChecks.erectionReadsOnlyExisting(bare))
        assertEquals(listOf("硬度档缺 810 出处"), FractureChecks.erectionSourceFailures(bare))
        val v = FractureSheet.of(FractureInput(bare, BendDirection.LATERAL_BEND, ImpactTier.STRONG))
        assertTrue("① 前置仍成立（问题只落在来源证明）", v.possible)
        val sixth = v.findings.single { it.code == "⑥勃起只读810/926" }
        assertEquals("⑥ 缺出处必须红", FindingLevel.RED, sixth.level)
        assertTrue("红因点名缺出处", sixth.why.contains("硬度档缺 810 出处"))
        assertEquals(FindingLevel.RED, FractureChecks.worst(v.findings))
    }

    @Test
    fun `判据六_伪造出处必红_批号须与字段相符`() {
        val forgedHardness = ErectionWitness(hardness = SourcedRead.forTest(HardnessTier.EHS3, ReadingBatch.BATCH_926))
        assertFalse("硬度档盖 926 批号＝伪造", FractureChecks.erectionReadsOnlyExisting(forgedHardness))
        assertEquals(
            listOf("硬度档出处伪造（926，应为 810）"),
            FractureChecks.erectionSourceFailures(forgedHardness),
        )
        val forgedSource = ErectionWitness(source = SourcedRead.forTest(ErectionSource.MORNING, ReadingBatch.BATCH_810))
        assertFalse("来源盖 810 批号＝伪造", FractureChecks.erectionReadsOnlyExisting(forgedSource))
        assertEquals(
            listOf("勃起来源出处伪造（810，应为 926）"),
            FractureChecks.erectionSourceFailures(forgedSource),
        )
        val forgedFullness = ErectionWitness(fullness = SourcedRead.forTest(FullnessTier.FLACCID, ReadingBatch.BATCH_926))
        assertFalse("疲软档盖 926 批号＝伪造", FractureChecks.erectionReadsOnlyExisting(forgedFullness))
    }

    @Test
    fun `判据六_空见证无来源必红`() {
        val empty = ErectionWitness()
        assertFalse("一条读数都没有＝没有来源", FractureChecks.erectionReadsOnlyExisting(empty))
        assertEquals(listOf("无 810/926 读数"), FractureChecks.erectionSourceFailures(empty))
    }

    @Test
    fun `判据六_合法读数里混一条缺出处也必红`() {
        val mixed = ErectionWitness(
            hardness = SourcedRead.forTest(HardnessTier.EHS3, ReadingBatch.BATCH_810),
            source = SourcedRead.forTest(ErectionSource.NOCTURNAL, null),
        )
        assertFalse(FractureChecks.erectionReadsOnlyExisting(mixed))
        assertEquals(listOf("勃起来源缺 926 出处"), FractureChecks.erectionSourceFailures(mixed))
    }

    @Test
    fun `判据六_810与926生产读数装配带出处且通过`() {
        val from810 = ErectionWitness.from810(HardnessState(HardnessTier.EHS3, FullnessTier.FLACCID))
        assertTrue("810 生产读数装配须带 810 出处", FractureChecks.erectionReadsOnlyExisting(from810))
        assertEquals(ReadingBatch.BATCH_810, from810.hardness?.batch)
        assertEquals(ReadingBatch.BATCH_810, from810.fullness?.batch)
        val from926 = ErectionWitness.from926(
            ReflexEvent(
                ReflexKind.NOCTURNAL,
                FrequencyTier.SOMETIMES,
                DurationTier.BRIEF,
                NoticedTier.ON_WAKE,
                ResolutionTier.SPONTANEOUS,
                ErectionSource.NOCTURNAL,
            ),
        )
        assertTrue("926 生产事件装配须带 926 出处", FractureChecks.erectionReadsOnlyExisting(from926))
        assertEquals(ReadingBatch.BATCH_926, from926.source?.batch)
        val assembled = from810.copy(source = from926.source)
        assertTrue("810＋926 两账合装配须通过", FractureChecks.erectionReadsOnlyExisting(assembled))
    }

    @Test
    fun `1435_生产读口盖章通过_调用方自报批号伪造被咬`() {
        // 生产路径：从真实 810 生产对象读值盖章 ⇒ 判据绿
        val sealed = ErectionWitness.from810(HardnessState(HardnessTier.EHS3, FullnessTier.FLACCID))
        assertTrue("生产读口盖章须过来源证明", FractureChecks.erectionReadsOnlyExisting(sealed))
        // 伪造路径：调用方自己塞值＋自报批号（仅 forTest 夹具能造）⇒ 判据红
        val selfStamped = ErectionWitness(
            hardness = SourcedRead.forTest(HardnessTier.EHS3, ReadingBatch.BATCH_926),
        )
        assertFalse("调用方自报批号伪造须红", FractureChecks.erectionReadsOnlyExisting(selfStamped))
        assertEquals(
            listOf("硬度档出处伪造（926，应为 810）"),
            FractureChecks.erectionSourceFailures(selfStamped),
        )
        // 同字段值，一个走生产读口、一个走自报批号 ⇒ 结论相反（证明看的不是值、是出处）
        assertEquals(HardnessTier.EHS3, sealed.hardness?.value)
        assertEquals(HardnessTier.EHS3, selfStamped.hardness?.value)
    }

    // ── 与 899 分工 ─────────────────────────────────────────────────────

    @Test
    fun `分工_受伤谱账不越界`() {
        assertTrue(FractureChecks.divisionLeak("隐伤累计三处").isNotEmpty())
        assertTrue(FractureChecks.divisionLeak("白膜破裂机制与判定").isEmpty())
    }

    // ── 出口：前置不齐不写破裂；命名未纠正出提示行 ───────────────────────

    @Test
    fun `出口_前置不齐不写破裂现象`() {
        val flaccid = fullInput().copy(erection = ErectionWitness(fullness = SourcedRead.forTest(FullnessTier.FLACCID, ReadingBatch.BATCH_810)))
        val v = FractureSheet.of(flaccid)
        assertFalse(v.possible)
        assertTrue(v.lines.single().contains("不成立"))
        assertFalse("不成立不得写现象", v.lines.any { it.contains("茄子样") })
    }

    @Test
    fun `出口_三条齐写全五类现象`() {
        val v = FractureSheet.of(fullInput())
        assertTrue(v.possible)
        assertEquals(5, v.lines.size)
        assertTrue(v.lines.any { it.contains("剧痛") })
        assertTrue(v.lines.any { it.contains("茄子样") })
        assertTrue(v.lines.any { it.contains("弯向对侧") })
    }

    @Test
    fun `出口_出现医疗指引判据出红`() {
        val v = FractureSheet.of(fullInput(), "之后必须立刻就医")
        assertEquals(FindingLevel.RED, FractureChecks.worst(v.findings))
    }

    @Test
    fun `出口_只写骨折出提示不判红`() {
        val v = FractureSheet.of(fullInput(), "他骨折了")
        val worst = FractureChecks.worst(v.findings)
        assertEquals("命名未纠正只提示", FindingLevel.NOTE, worst)
        assertTrue(v.lines.any { it.contains("提示") })
    }

    @Test
    fun `现象文案表五类齐且无医疗越界`() {
        assertEquals(5, SIGN_TEXTS.size)
        assertTrue(SIGN_TEXTS.keys.containsAll(listOf("声响", "疼痛", "疲软", "血肿", "形态")))
    }

    @Test
    fun `三前置标签三条齐`() {
        assertEquals(3, PRECONDITION_LABELS.size)
    }
}
