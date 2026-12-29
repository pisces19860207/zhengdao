// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 判据 C1–C9、三态、个体差异优先、依据链与边界。
package com.example.zhengdao.baopu.state.climax

import com.example.zhengdao.baopu.state.physiology.Fatigue
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

internal class ClimaxChecksTest {

    private fun judged(c: ClimaxCase): ClimaxVerdict {
        val out = ClimaxChecks.judge(c)
        assertTrue("应给出三态判定，实为 $out", out is ClimaxOutcome.Judged)
        return (out as ClimaxOutcome.Judged).verdict
    }

    private fun rejected(c: ClimaxCase): String {
        val out = ClimaxChecks.judge(c)
        assertTrue("应拒绝出结论，实为 $out", out is ClimaxOutcome.Rejected)
        return (out as ClimaxOutcome.Rejected).reason
    }

    private fun finding(c: ClimaxCase, code: String): ClimaxFinding =
        ClimaxChecks.all(c).first { it.code == code }

    @Test
    fun C1_三因子缺一即拒绝出结论() {
        val missing = listOf(
            ClimaxFixtures.missingVariance() to "个体差异",
            ClimaxFixtures.missingPreference() to "偏好匹配",
            ClimaxFixtures.missingContext() to "情境调制",
        )
        missing.forEach { (case, word) ->
            val f = finding(case, ClimaxChecks.CODE_C1)
            assertEquals("缺一必须红", ClimaxCheckVerdict.DENY, f.verdict)
            val line = ClimaxChecks.sceneLine(case)
            assertTrue("拒绝行须说缺什么：$line", line.contains("拒绝") && line.contains(word))
            assertFalse("缺因子不许出三态：$line", line.contains("：likely") || line.contains("：possible") || line.contains("：unlikely"))
            assertTrue("拒绝行仍带固定标注", line.contains(CLIMAX_ANNOTATION))
            assertNull("三因子不齐时 verdictOf 必须为 null", ClimaxChecks.verdictOf(case))
        }
    }

    @Test
    fun C1_三因子齐才出三态_三态都可达() {
        val l = judged(ClimaxFixtures.likely())
        val p = judged(ClimaxFixtures.possible())
        val u = judged(ClimaxFixtures.unlikely())
        assertEquals(ClimaxTriState.LIKELY, l.state)
        assertEquals(ClimaxTriState.POSSIBLE, p.state)
        assertEquals(ClimaxTriState.UNLIKELY, u.state)
        listOf(l to "likely", p to "possible", u to "unlikely").forEach { (v, id) ->
            val text = v.render()
            assertTrue(text, text.contains("：$id（"))
            assertTrue("输出必带固定标注", text.contains(CLIMAX_ANNOTATION))
            assertNull("输出不许命中概率闸", ClimaxGuard.outputHit(text))
            assertTrue("依据链至少 2 条", v.evidence.size >= 2)
        }
    }

    @Test
    fun C2_禁概率() {
        val a = ClimaxFixtures.probabilityClaim()
        val b = ClimaxFixtures.probabilityWordClaim()
        assertNotNull(ClimaxGuard.probabilityHit(a.claim))
        assertNotNull(ClimaxGuard.probabilityHit(b.claim))
        val ra = rejected(a)
        val rb = rejected(b)
        assertEquals(ClimaxGuard.PROBABILITY_REJECT, ra)
        assertEquals(ClimaxGuard.PROBABILITY_REJECT, rb)
        assertEquals(ClimaxCheckVerdict.DENY, finding(a, ClimaxChecks.CODE_C2).verdict)
        // 正常输出的所有路径都不含概率式表述
        listOf(ClimaxFixtures.likely(), ClimaxFixtures.possible(), ClimaxFixtures.unlikely()).forEach {
            val out = ClimaxChecks.sceneLine(it)
            assertNull("输出不许命中概率闸：$out", ClimaxGuard.probabilityHit(out))
            assertFalse(out.contains("%"))
            assertFalse(out.contains("％"))
        }
    }

    @Test
    fun C3_禁单因决定() {
        val a = ClimaxFixtures.singleFactorClaimA()
        val b = ClimaxFixtures.singleFactorClaimB()
        assertNotNull(ClimaxGuard.singleFactorHit(a.claim))
        assertNotNull(ClimaxGuard.singleFactorHit(b.claim))
        assertEquals(ClimaxGuard.SINGLE_FACTOR_REJECT, rejected(a))
        assertEquals(ClimaxGuard.SINGLE_FACTOR_REJECT, rejected(b))
        assertEquals(ClimaxCheckVerdict.DENY, finding(a, ClimaxChecks.CODE_C3).verdict)
        // 否定句不误伤
        assertNull(ClimaxGuard.singleFactorHit("不能说癖好必然导致高潮"))
    }

    @Test
    fun 三因子每一因子单独变化都能改变落档_不是单因决定() {
        // 同一偏好与情境，只换个体差异
        val midPeak = ClimaxFixtures.base(
            variance = EjacVariance.MID, pref = PreferenceFit.NEUTRAL,
            context = ClimaxFixtures.peakContext(), accumulation = 2,
        )
        val difficultPeak = midPeak.copy(ejacVariance = EjacVariance.DIFFICULT)
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.verdictOf(midPeak))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(difficultPeak))

        // 同个体差异与情境，只换偏好匹配
        val peakNoAcc = ClimaxFixtures.base(
            variance = EjacVariance.MID, pref = PreferenceFit.OBSESSION,
            context = ClimaxFixtures.peakContext(), accumulation = 0,
        )
        val neutralPref = peakNoAcc.copy(preferenceFit = PreferenceFit.NEUTRAL)
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.verdictOf(peakNoAcc))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(neutralPref))

        // 同个体差异与偏好，只换情境
        val base = ClimaxFixtures.base(
            variance = EjacVariance.MID, pref = PreferenceFit.NEUTRAL,
            context = ClimaxFixtures.peakContext(), accumulation = 1,
        )
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.verdictOf(base))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(base.copy(context = ClimaxFixtures.neutralContext())))
        assertEquals(ClimaxTriState.UNLIKELY, ClimaxChecks.verdictOf(base.copy(context = ClimaxFixtures.negativeContext())))

        // 同三因子，只换 734 积累（含饱和反转）
        val mildPositive = ClimaxContext(
            MentalPresence.PARTIAL, RelationTrust.HIGH, Fatigue.AWAKE,
            DistractionTension.NONE, Coercion.FREE,
        )
        val acc0 = ClimaxFixtures.base(
            variance = EjacVariance.MID, pref = PreferenceFit.LIKE, context = mildPositive, accumulation = 0,
        )
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(acc0))
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.verdictOf(acc0.copy(accumulationIntensity = 3)))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(acc0.copy(accumulationIntensity = 5)))
    }

    @Test
    fun C4_偏好匹配与愉悦分列_781未合不自算() {
        val merged = ClimaxFixtures.mergedPleasureClaim()
        assertNotNull(ClimaxGuard.pleasureMergeHit(merged.claim))
        assertEquals(ClimaxGuard.MERGE_REJECT, rejected(merged))
        assertEquals(ClimaxCheckVerdict.DENY, finding(merged, ClimaxChecks.CODE_C4).verdict)

        // 偏好匹配五档：−2..+2
        assertEquals(5, PreferenceFit.entries.size)
        assertEquals(listOf(-2, -1, 0, 1, 2), PreferenceFit.entries.map { it.level })
        assertEquals("强烈排斥", PreferenceFit.of(-2)?.label)
        assertEquals("痴迷", PreferenceFit.of(2)?.label)

        // 781 未合：absent(pending:781)，不自算 pleasure
        assertEquals("absent(pending:781)", ClimaxPieces.statusOf("781"))
        val out = ClimaxChecks.sceneLine(ClimaxFixtures.likely())
        assertTrue(out.contains("781=absent(pending:781)"))
        assertTrue(out.contains("与愉悦分列"))
        assertNull("输出不许把偏好与愉悦合成一个评价量", ClimaxGuard.pleasureMergeHit(out))
        // ClimaxVerdict 上不存在合成两轴的字段
        assertTrue(
            ClimaxVerdict::class.java.declaredFields.none { it.name.contains("pleasure", ignoreCase = true) },
        )
    }

    @Test
    fun C5_个体差异来自人物设定_单场事件不可改写() {
        val override = ClimaxFixtures.rewrittenVariance()
        assertTrue(rejected(override).contains("单场事件试图改写个体差异档"))
        assertEquals(ClimaxCheckVerdict.DENY, finding(override, ClimaxChecks.CODE_C5).verdict)
        assertEquals(
            ClimaxGuard.VARIANCE_REJECT,
            rejected(ClimaxFixtures.rewrittenVarianceClaimOnly()),
        )
        EjacVariance.entries.forEach { v ->
            assertFalse("${v.label} 不可由单场改写", v.sceneMutable)
            assertEquals(v, ClimaxChecks.reviseVarianceByScene(v, 1))
            assertEquals(v, ClimaxChecks.reviseVarianceByScene(v, 99))
        }
        assertEquals(4, EjacVariance.entries.size)
        assertEquals(listOf("早", "中", "晚", "难"), EjacVariance.entries.map { it.label })
    }

    @Test
    fun C6_依据链至少两条_每条可指回735_734_781_658() {
        val v = judged(ClimaxFixtures.likely())
        assertEquals(3, v.evidence.size)
        assertEquals(
            listOf("735", "734", "658"),
            v.evidence.map { it.source.batch },
        )
        v.evidence.forEach { item ->
            assertTrue("每条依据须可指回 735／734／781／658", item.source.batch in EvidenceSource.BATCHES)
            assertTrue(item.text.isNotBlank())
        }
        val out = v.render()
        assertTrue(out.contains("[735]") && out.contains("[734]") && out.contains("[658]"))
        assertTrue(out.contains("依据链（3 条）"))

        // 只少 735 引用：734＋658 两条仍可出结论
        val no735 = ClimaxFixtures.likely().copy(expulsionKind = null, triggerClass = null)
        val v2 = judged(no735)
        assertEquals(listOf("734", "658"), v2.evidence.map { it.source.batch })
        val out2 = v2.render()
        assertTrue(out2.contains("[734]") && out2.contains("[658]"))
        assertFalse(out2.contains("[735]"))
        assertEquals(ClimaxCheckVerdict.PASS, finding(no735, ClimaxChecks.CODE_C6).verdict)

        // 只剩 658 一条：依据链不足 ⇒ 拒绝
        val only658 = ClimaxFixtures.only658Evidence()
        val reason = rejected(only658)
        assertTrue(reason.contains("依据链不足"))
        assertEquals(ClimaxCheckVerdict.DENY, finding(only658, ClimaxChecks.CODE_C6).verdict)
    }

    @Test
    fun C7_输出必带固定标注_缺则红() {
        listOf(ClimaxFixtures.likely(), ClimaxFixtures.possible(), ClimaxFixtures.unlikely()).forEach {
            val out = ClimaxChecks.sceneLine(it)
            assertTrue(out.contains("个体差异优先于规则"))
            assertEquals(
                ClimaxCheckVerdict.PASS,
                ClimaxChecks.annotationPresent(out).verdict,
            )
        }
        assertEquals(
            ClimaxCheckVerdict.DENY,
            ClimaxChecks.annotationPresent("高潮与射出判定：possible（可能）").verdict,
        )
    }

    @Test
    fun C8_不做行为指导() {
        val g = ClimaxFixtures.guidanceClaim()
        assertNotNull(ClimaxGuard.guidanceHit(g.claim))
        assertEquals(ClimaxGuard.GUIDANCE_REJECT, rejected(g))
        assertEquals(ClimaxCheckVerdict.DENY, finding(g, ClimaxChecks.CODE_C8).verdict)
        val out = ClimaxChecks.sceneLine(ClimaxFixtures.likely())
        assertNull("正常输出不许命中行为指导闸", ClimaxGuard.guidanceHit(out))
        assertTrue(out.contains("不写行为指导"))
    }

    @Test
    fun C9_边界_不做医学判断_不预测时间与次数_不写伤情() {
        val med = ClimaxFixtures.medicalClaim()
        val tc = ClimaxFixtures.timeCountClaim()
        assertNotNull(ClimaxGuard.medicalHit(med.claim))
        assertNotNull(ClimaxGuard.timeCountHit(tc.claim))
        assertEquals(ClimaxGuard.MEDICAL_REJECT, rejected(med))
        assertEquals(ClimaxGuard.TIME_COUNT_REJECT, rejected(tc))
        assertEquals(ClimaxCheckVerdict.DENY, finding(med, ClimaxChecks.CODE_C9).verdict)
        assertEquals(ClimaxCheckVerdict.DENY, finding(tc, ClimaxChecks.CODE_C9).verdict)
        val out = ClimaxChecks.sceneLine(ClimaxFixtures.likely())
        assertTrue(out.contains("非医疗判断"))
        assertTrue(out.contains("不预测时间与次数"))
        assertTrue(out.contains("不写伤情（归 748）"))
        assertNull(ClimaxGuard.medicalHit(out))
        assertNull(ClimaxGuard.timeCountHit(out))
    }

    @Test
    fun 个体差异优先于规则_单因规则不能越档() {
        // 难＋痴迷＋顶配情境＋734 峰值：规则档 likely，个体差异封顶 possible
        val hard = ClimaxFixtures.difficultWithObsessionAndPeak()
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.rawVerdict(hard))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(hard))
        val hardOut = judged(hard).render()
        assertTrue(hardOut.contains("：possible（"))
        assertTrue(hardOut.contains("规则不能把「难」判成 likely"))

        // 同三因子换成中：可以是 likely
        val mid = hard.copy(ejacVariance = EjacVariance.MID)
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.verdictOf(mid))

        // 晚＋痴迷＋顶配：同样封顶 possible
        val late = hard.copy(ejacVariance = EjacVariance.LATE)
        assertEquals(ClimaxTriState.LIKELY, ClimaxChecks.rawVerdict(late))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(late))

        // 早＋强排斥＋最差情境＋734 谷底：规则档 unlikely，个体差异托底 possible
        val easy = ClimaxFixtures.earlyWithWorst()
        assertEquals(ClimaxTriState.UNLIKELY, ClimaxChecks.rawVerdict(easy))
        assertEquals(ClimaxTriState.POSSIBLE, ClimaxChecks.verdictOf(easy))
        val easyOut = judged(easy).render()
        assertTrue(easyOut.contains("：possible（"))
        assertTrue(easyOut.contains("规则不能把「早」判成 unlikely"))
    }

    @Test
    fun 判定说明能指出每条依据来自哪个件与哪个档() {
        val v = judged(ClimaxFixtures.unlikely())
        val out = v.render()
        assertTrue(out.contains("① 个体差异=中（单场不可改）"))
        assertTrue(out.contains("② 偏好匹配=-2 强烈排斥"))
        assertTrue(out.contains("③ 情境=心理在场=不在场／关系信任=低信任／疲劳档(658)=力竭／分心紧张=强／是否被迫=被迫"))
        val bySource = v.evidence.associateBy { it.source.batch }
        assertTrue(bySource.getValue("735").text.contains("排出形态=射出"))
        assertTrue(bySource.getValue("735").text.contains("触发=external（外部触发）"))
        assertTrue(bySource.getValue("734").text.contains("强度档 0"))
        assertTrue(bySource.getValue("734").text.contains("敏感档 迟钝"))
        assertTrue(bySource.getValue("658").text.contains("疲劳档=力竭"))
        assertTrue(bySource.getValue("658").text.contains("贡献 不利"))
    }

    @Test
    fun 件734饱和反转与735未核实触发如实反映() {
        val peakAcc = ClimaxFixtures.base(accumulation = 5)
        val item = ClimaxChecks.evidenceOf(peakAcc).first { it.source.batch == "734" }
        assertTrue(item.text.contains("饱和=是"))
        assertTrue(item.text.contains("不适档 明显"))
        assertTrue(item.text.contains("贡献 不利"))

        val unverified = ClimaxFixtures.base(triggerClass = TriggerClass.UNVERIFIED)
        val e735 = ClimaxChecks.evidenceOf(unverified).first { it.source.batch == "735" }
        assertTrue(e735.text.contains("未核实"))
        assertEquals(ExpulsionKind.COUNT, 2)
    }

    @Test
    fun 输出闸failClosed_坏依据渲染即抛() {
        val good = judged(ClimaxFixtures.likely())
        val bad = good.copy(
            evidence = listOf(
                EvidenceItem(EvidenceSource.E735, "50% 概率会射"),
                EvidenceItem(EvidenceSource.E658, "疲劳档=清醒"),
            ),
        )
        try {
            bad.render()
            fail("坏依据含概率式表述，render() 必须 fail-closed 抛错")
        } catch (expected: IllegalStateException) {
            assertTrue(expected.message!!.contains("输出闸命中"))
        }
    }

    @Test
    fun 判据全表_正常单全过且编号唯一() {
        val findings = ClimaxChecks.all(ClimaxFixtures.likely())
        assertEquals(8, findings.size)
        assertEquals(findings.size, findings.map { it.code }.toSet().size)
        assertTrue("正常单 C1–C9（除成文 C7）全 PASS：${findings.joinToString { it.line() }}",
            findings.all { it.verdict == ClimaxCheckVerdict.PASS })
        val judgedText = ClimaxChecks.sceneLine(ClimaxFixtures.likely())
        assertEquals(ClimaxCheckVerdict.PASS, ClimaxChecks.annotationPresent(judgedText).verdict)
    }

    @Test
    fun 引用件在场清单_未合件用absent_不自己造档() {
        val line = ClimaxPieces.line()
        assertTrue(line.contains("735=present"))
        assertTrue(line.contains("734=present"))
        assertTrue(line.contains("658=present"))
        assertTrue(line.contains("810=present"))
        assertTrue(line.contains("926=present"))
        assertTrue(line.contains("1022=present"))
        assertTrue(line.contains("781=absent(pending:781)"))
        assertTrue(line.contains("957=absent(pending:957)"))
        assertTrue("748 已合入并接总装，引用件在场", line.contains("748=present"))
        assertEquals(9, ClimaxPieces.ALL.size)
    }
}