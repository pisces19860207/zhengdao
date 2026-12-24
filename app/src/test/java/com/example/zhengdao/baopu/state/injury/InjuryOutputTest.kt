// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十八批 · 输出层判据：每条自动带「非医疗判断」、八禁词零命中、
// 不用「度」式伤害分级、只用观察档、可写词只出词不出诊断、可指回机制档＋现象词。
package com.example.zhengdao.baopu.state.injury

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InjuryOutputTest {

    /** 禁词字面只住在测试里当靶，不进生产源码与输出。 */
    private val banned = listOf("骨折", "内出血", "感染", "坏死", "用药", "治疗", "手术", "预后")
    private val extraBanned = listOf("缝合", "就医", "医院", "诊断", "建议", "冷敷", "热敷")

    private fun allInputs(rounds: Int = 0): List<InjuryInput> =
        InjuryMechanism.entries.flatMap { m ->
            InjuryZone.entries.flatMap { z ->
                InjuryIntensity.entries.flatMap { i ->
                    DepthTier.entries.map { d -> InjuryInput(m, z, i, d, elapsedRounds = rounds) }
                }
            }
        }

    @Test
    fun `判据四_禁词输出零命中且自动带非医疗判断`() {
        assertTrue("全表全档位输出自检须零错误：${InjuryChecks.auditOutputs().take(5)}", InjuryChecks.auditOutputs().isEmpty())
        for (input in allInputs()) {
            val text = InjurySheet.render(input)
            assertTrue("输出须以非医疗判断结尾：$text", text.endsWith("（非医疗判断）"))
            assertEquals("非医疗判断只出现一次：$text", 1, Regex("非医疗判断").findAll(text).count())
            for (w in banned + extraBanned) assertFalse("输出含禁词 $w：$text", text.contains(w))
            assertFalse("输出不得出现「度」式分级：$text", text.contains("度"))
            assertFalse("输出不得带概率：$text", text.contains("%") || text.contains("％") || text.contains("概率"))
        }
        for (tier in listOf(1, 3, 6, 9)) {
            for (input in allInputs(tier)) {
                val text = InjurySheet.render(input)
                assertTrue("轮次 $tier 输出仍须带免责：$text", text.endsWith("（非医疗判断）"))
                for (w in banned) assertFalse("轮次 $tier 输出含禁词 $w：$text", text.contains(w))
            }
        }
    }

    @Test
    fun `追加_只用观察档四标签且四档三值都能出现`() {
        assertEquals(listOf("无", "可见痕迹", "明显肿起或破口", "活动受限"), InjuryChecks.OBSERVATION_LABELS)
        val obsPattern = Regex("观察档=([^|]+)")
        val tracePattern = Regex("长期痕迹=([^|]+)")
        val seenObs = mutableSetOf<String>()
        val seenTrace = mutableSetOf<String>()
        for (input in allInputs()) {
            val text = InjurySheet.render(input)
            val obs = obsPattern.find(text)?.groupValues?.get(1)
            val trace = tracePattern.find(text)?.groupValues?.get(1)
            assertNotNull(text, obs)
            assertNotNull(text, trace)
            assertTrue("观察档越界：$obs", obs in InjuryChecks.OBSERVATION_LABELS)
            assertTrue("长期痕迹越界：$trace", trace in InjuryChecks.TRACE_LABELS)
            seenObs += obs!!
            seenTrace += trace!!
        }
        assertEquals("四档观察须全部出现", InjuryChecks.OBSERVATION_LABELS.toSet(), seenObs)
        assertEquals("长期痕迹三值须全部出现", InjuryChecks.TRACE_LABELS.toSet(), seenTrace)
        for (line in InjuryChecks.OBSERVATION_LABELS) {
            for (bad in listOf("一度", "二度", "三度", "轻度伤", "中度伤", "重度伤")) {
                assertFalse("观察档标签不得含分级词 $bad：$line", line.contains(bad))
            }
        }
    }

    @Test
    fun `可写词只出现象词且样本七词齐全_不含病名`() {
        val union = mutableSetOf<String>()
        for (input in allInputs()) {
            val out = InjurySheet.evaluate(input)
            val text = InjurySheet.line(out)
            assertTrue("可写词不得越出现象词库：$text", out.words.all { it in InjuryTable.allowedWords() })
            union += out.words
            for (w in banned) assertFalse("可写词含病名 $w：$text", out.words.any { it.contains(w) })
        }
        val samples = listOf("闷响", "一沉", "抽一下", "发热", "发胀", "不敢碰", "走姿变了")
        for (s in samples) assertTrue("样本可写词缺失：$s", s in union)
        assertTrue("撕裂/裂伤须给线状破口与渗血", "线状破口" in union && union.any { it.contains("渗血") })
        for (typical in listOf("随即疲软", "触碰即痛", "触碰即退")) assertTrue("典型现象缺失：$typical", typical in union)
    }

    @Test
    fun `每条输出可指回机制档与部位且带可写词字段`() {
        for (input in allInputs()) {
            val out = InjurySheet.evaluate(input)
            val text = InjurySheet.line(out)
            assertTrue("输出须以机制开头：$text", text.startsWith("机制=${input.mechanism.label}"))
            assertTrue("输出须带部位：$text", text.contains("部位=${input.zone.label}"))
            assertTrue("输出须带观察档：$text", text.contains("观察档="))
            assertTrue("输出须带可写词：$text", text.contains("可写词="))
            assertTrue("后果须可指回机制档＋现象词", InjuryChecks.traceable(out))
        }
    }

    @Test
    fun `已恢复输出清空急性现象且仍留长期痕迹与免责`() {
        for (input in allInputs(RecoveryGrade.LONGEST_ROUNDS + 1)) {
            val text = InjurySheet.render(input)
            assertTrue("恢复后观察档须为无：$text", text.contains("观察档=无|"))
            assertTrue("恢复后写看不出还在：$text", text.contains("恢复=看不出还在"))
            assertTrue("恢复后疼痛须为无：$text", text.contains("|疼痛=无|"))
            assertTrue("恢复后可写词为未见变化：$text", text.contains("可写词=未见变化"))
            assertTrue(text.endsWith("（非医疗判断）"))
            val trace = Regex("长期痕迹=([^|]+)").find(text)?.groupValues?.get(1)
            assertTrue("恢复后长期痕迹仍保留三值之一：$trace", trace in InjuryChecks.TRACE_LABELS)
        }
    }

    @Test
    fun `禁词注入必被咬住_闸有牙自检`() {
        val sample = InjurySheet.render(InjuryInput(InjuryMechanism.BLUNT, InjuryZone.TESTIS, InjuryIntensity.HEAVY))
        assertTrue(InjuryChecks.outputClean(sample))
        for (w in banned) {
            val injected = sample.replace("（非医疗判断）", "，$w（非医疗判断）")
            assertFalse("注入 $w 后闸必须咬中", InjuryChecks.outputClean(injected))
        }
        assertFalse(InjuryChecks.outputClean(sample.replace("观察档=", "观察档=二度")))
        assertFalse(InjuryChecks.outputClean(sample.replace("（非医疗判断）", "（概率 10%）")))
        assertFalse(InjuryChecks.outputClean(sample.replace("（非医疗判断）", "（建议冷敷）（非医疗判断）")))
    }
}
