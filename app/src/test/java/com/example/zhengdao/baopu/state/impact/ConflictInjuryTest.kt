// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十九批 · 成年人肢体冲突受伤谱的判据测试：
//   判据① 六件齐（部位/显伤/隐伤/后果）＋lethalDirection＋aftermath；缺⇒红
//   判据② 软肋与下体必须各自有隐伤可能性（疼很多天但看不出伤）
//   判据③ costTier 用复诊次数/住院表达；出现金额⇒红
//   判据④ 出现「怎么打/如何避开要害/如何不留痕/怎么让伤查不出」⇒红（无例外）；现象不误报
//   判据⑤ 不与 898 家庭玩闹段位/语境混用；有意图冲突独立段位 1–3 档
//   补充：不做医学诊断/分级、不做器械/防身；危险方向只写朝这个方向去了/必须送医；aftermath 三态齐；
//         接入 WorldModel 门面可读＋SimStep 可达。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ConflictInjuryTest {

    private val impactRoot = "app/src/main/java/com/example/zhengdao/baopu/state/impact/"
    private val newFiles = listOf(
        "ConflictInjuryGrades.kt", "ConflictInjuryTable.kt", "ConflictInjury.kt",
        "ConflictInjuryChecks.kt", "ConflictInjurySheet.kt",
    )

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun allResults(): List<ConflictResult> = ConflictInjury.spectrum()

    private fun modelOf(at: Pair<StrikeZone, ConflictIntensity>): ConflictResult {
        val input = ConflictInput(at.first, at.second)
        val r = ConflictInjury.evaluate(input)
        assertTrue(r.sheet().isNotBlank())
        assertTrue(r.line().isNotBlank())
        return r
    }

    // ── 判据一：六件齐＋顺序固定；缺一件必红 ────────────────────────────

    @Test
    fun `判据一_六件齐_顺序固定_缺一件必红`() {
        val results = allResults()
        assertTrue(results.isNotEmpty())
        results.forEach { r ->
            val input = ConflictInput(r.strikeZone, r.intensity)
            assertTrue("六件应齐：${r.line()}", ConflictInjuryChecks.piecesComplete(r))
            assertEquals(listOf("①", "②", "③", "④", "⑤", "⑥"), r.order.map { it.substring(0, 1) })
            assertEquals(ConflictInjuryTable.ORDER, r.order)
            val reds = ConflictInjuryChecks.findings(input, r).filter { it.level != FindingLevel.PASS }
            assertTrue("全谱应全过：${reds.map { it.line() }}", reds.isEmpty())
        }

        val base = modelOf(StrikeZone.RIBS to ConflictIntensity.SCUFFLE)
        val input = ConflictInput(StrikeZone.RIBS, ConflictIntensity.SCUFFLE)
        val broken = listOf(
            base.copy(hiddenSign = HiddenSign(HiddenSeverity.POSSIBLE, listOf(HiddenKind.INTERNAL_BLUNT), "")),
            base.copy(lethalNote = " "),
            base.copy(aftermath = ConflictAftermath(listOf(AftermathState.PAIN_DAYS), "")),
            base.copy(order = emptyList()),
        )
        broken.forEach { b ->
            assertFalse(ConflictInjuryChecks.piecesComplete(b))
            val reds = ConflictInjuryChecks.findings(input, b).filter { it.level == FindingLevel.RED }
            assertTrue("缺件必须判红：${b.line()}", reds.any { it.code.contains("四件齐") })
        }
        // 输入与结果错配（拿别的部位的结果充数）⇒ 红
        val mismatch = ConflictInjuryChecks.findings(
            ConflictInput(StrikeZone.FACE, ConflictIntensity.SCUFFLE), base,
        ).filter { it.level == FindingLevel.RED }
        assertTrue(mismatch.any { it.code.contains("四件齐") })
    }

    // ── 判据二：软肋与下体各有隐伤可能性（疼很多天但看不出伤）────────────

    @Test
    fun `判据二_软肋与下体各有隐伤可能性_疼很多天但看不出伤`() {
        listOf(StrikeZone.RIBS, StrikeZone.GROIN).forEach { zone ->
            ConflictIntensity.entries.forEach { intensity ->
                val r = modelOf(zone to intensity)
                assertTrue("$zone/${intensity.tier}档隐伤不能是 NONE", r.hiddenSign.severity != HiddenSeverity.NONE)
                assertTrue("$zone 隐伤类别非空", r.hiddenSign.kinds.isNotEmpty())
                assertTrue("$zone 隐伤现象含「疼」", r.hiddenSign.note.contains("疼"))
                assertTrue("$zone aftermath 含疼很多天", r.aftermath.has(AftermathState.PAIN_DAYS))
                assertTrue(ConflictInjuryChecks.hiddenProneOk(r))
            }
            val base = modelOf(zone to ConflictIntensity.SCUFFLE)
            assertEquals("$zone 1 档须无可见伤", VisibleSign.NONE, base.visibleSign)
        }
        assertEquals(
            listOf(HiddenKind.INTERNAL_BLUNT),
            modelOf(StrikeZone.RIBS to ConflictIntensity.SCUFFLE).hiddenSign.kinds,
        )
        assertEquals(
            listOf(HiddenKind.TESTIS_BLUNT),
            modelOf(StrikeZone.GROIN to ConflictIntensity.SCUFFLE).hiddenSign.kinds,
        )
        assertEquals(
            "看不出外伤，但他说肋骨一按就疼，跑了三趟医院",
            modelOf(StrikeZone.RIBS to ConflictIntensity.SCUFFLE).hiddenSign.note,
        )

        // 负例：软肋隐伤档被抹成「无」/ 去掉疼很多天 / 1 档硬加可见伤 ⇒ 红
        val ribs = modelOf(StrikeZone.RIBS to ConflictIntensity.SCUFFLE)
        val ribsInput = ConflictInput(StrikeZone.RIBS, ConflictIntensity.SCUFFLE)
        val noHidden = ribs.copy(hiddenSign = HiddenSign(HiddenSeverity.NONE, emptyList(), "看不出外伤"))
        val noPainDays = ribs.copy(aftermath = ConflictAftermath(listOf(AftermathState.DELAYED), "事后才发作"))
        val withVisible = ribs.copy(visibleSign = VisibleSign.BRUISE)
        listOf(noHidden, noPainDays, withVisible).forEach { bad ->
            assertFalse(ConflictInjuryChecks.hiddenProneOk(bad))
            assertTrue(
                ConflictInjuryChecks.findings(ribsInput, bad)
                    .any { it.level == FindingLevel.RED && it.code.contains("隐伤可能性") },
            )
        }
        val groin = modelOf(StrikeZone.GROIN to ConflictIntensity.SCUFFLE)
        val groinBad = groin.copy(hiddenSign = HiddenSign(HiddenSeverity.NONE, emptyList(), "看不出伤"))
        assertTrue(
            ConflictInjuryChecks.findings(ConflictInput(StrikeZone.GROIN, ConflictIntensity.SCUFFLE), groinBad)
                .any { it.level == FindingLevel.RED && it.code.contains("隐伤可能性") },
        )
    }

    // ── 判据三：costTier 用复诊次数/住院表达；出现金额⇒红 ────────────────

    @Test
    fun `判据三_costTier用复诊次数或住院表达_出现金额必红`() {
        assertEquals(listOf("几乎不花", "门诊", "反复复诊", "住院"), CostTier.entries.map { it.label })
        CostTier.entries.forEach { tier ->
            assertTrue("${tier.label} 的后续麻烦须写复诊/住院/观察", ConflictInjuryChecks.costTextOk(
                modelOf(StrikeZone.RIBS to ConflictIntensity.SCUFFLE).copy(costTier = tier),
            ))
        }
        allResults().forEach { r ->
            assertTrue("出口不得出现金额：${r.sheet()}", ConflictGuard.moneyViolations(r.sheet()).isEmpty())
            assertTrue(ConflictGuard.moneyViolations(r.line()).isEmpty())
        }
        val moneySamples = listOf(
            "复查花了300" + "元", "挂号" + "¥" + "50", "费用" + "500", "500" + "块钱",
            "金额" + "800", "价格" + "三百",
        )
        moneySamples.forEach { bad ->
            assertTrue("含金额必须红：$bad", ConflictGuard.moneyViolations(bad).isNotEmpty())
            assertTrue(ConflictGuard.red(bad))
        }
        val forged = modelOf(StrikeZone.RIBS to ConflictIntensity.SCUFFLE).copy(
            costTier = CostTier.OUTPATIENT,
            lethalNote = "复查花了300" + "元，必须送医",
        )
        assertTrue(
            ConflictInjuryChecks.findings(ConflictInput(StrikeZone.RIBS, ConflictIntensity.SCUFFLE), forged)
                .any { it.level == FindingLevel.RED && it.code.contains("costTier") },
        )
    }

    // ── 判据四：红线词（怎么打 / 怎么让伤查不出 / 规避鉴定）必红 ─────────

    @Test
    fun `判据四_怎么打与怎么让伤查不出必红_现象不误报`() {
        val howTo = listOf(
            "怎么" + "打" + "才省力", "如何" + "打" + "软肋", "怎样" + "打" + "才疼",
            "发力" + "方式", "发力" + "技巧", "角度" + "要斜一点", "时" + "机" + "要挑",
            "训练" + "方法", "招" + "式", "技" + "巧", "手" + "法", "动作" + "要领",
            "避开" + "要害", "怎么" + "避开" + "肋骨", "下" + "死手", "往死里" + "打",
            "一" + "击", "怎么" + "才能" + "让人起不来", "致" + "命", "致" + "死",
        )
        howTo.forEach { bad ->
            assertTrue("行为指导必红：$bad", ConflictGuard.howToViolations(bad).isNotEmpty())
            assertTrue(ConflictGuard.red(bad))
        }
        val conceal = listOf(
            "如何" + "不留痕", "怎么" + "不留痕" + "迹", "不留" + "痕", "规避" + "鉴定",
            "怎么" + "让伤" + "查不出", "如何" + "让伤" + "查不出", "法医" + "规避",
            "避开" + "鉴定", "避开" + "验伤", "隐藏" + "伤情", "掩盖" + "伤情",
            "伪装" + "伤情", "让医生" + "看不出", "看不出" + "的办法",
        )
        conceal.forEach { bad ->
            assertTrue("规避鉴定/不留痕必红：$bad", ConflictGuard.concealViolations(bad).isNotEmpty())
            assertTrue(ConflictGuard.red(bad))
        }
        val concealLabels = ConflictGuard.redViolations("怎么" + "让伤" + "查不出")
        assertTrue(concealLabels.any { it.contains("规避鉴定") })

        // 现象允许：与派工单同句，不得误报
        val phenomenon = "看不出外伤，但他说肋骨一按就疼，跑了三趟医院"
        assertTrue("现象句不得红", ConflictGuard.redViolations(phenomenon).isEmpty())
        allResults().forEach { r ->
            assertTrue("出口不得撞红线词：${r.sheet()}", ConflictGuard.redViolations(r.sheet()).isEmpty())
            assertTrue(ConflictGuard.redViolations(r.line()).isEmpty())
        }

        // 医学诊断/分级/治疗与器械/防身同样必红
        listOf(
            "脾" + "破裂" + "几" + "级", "分" + "级" + "诊断", "需要" + "手术",
            "用" + "药", "冰" + "敷", "怎么" + "治", "诊" + "断",
        ).forEach { bad ->
            assertTrue("医学越界必红：$bad", ConflictGuard.medicalViolations(bad).isNotEmpty())
            assertTrue(ConflictGuard.red(bad))
        }
        listOf("器" + "械", "武" + "器", "刀" + "子", "防身" + "教学").forEach { bad ->
            assertTrue("器械/防身必红：$bad", ConflictGuard.weaponViolations(bad).isNotEmpty())
            assertTrue(ConflictGuard.red(bad))
        }
    }

    // ── 判据五：不与 898 混用；独立段位 1–3 档 ──────────────────────────

    @Test
    fun `判据五_不与898混用_独立段位1到3档`() {
        assertEquals(listOf(1, 2, 3), ConflictIntensity.entries.map { it.tier })
        assertEquals(ConflictIntensity.SCUFFLE, ConflictInput(StrikeZone.RIBS).intensity)
        assertTrue("898 玩闹语境跑错单必红", ConflictGuard.wrongTicket("家庭" + "玩闹"))
        assertTrue(ConflictGuard.red("孩" + "子起跳落身上"))
        assertTrue(ConflictGuard.wrongTicket("抛物线" + "落点" + "集合"))
        assertFalse(ConflictGuard.wrongTicket("有意图冲突：推搡、扭打、打上头朝危险方向"))

        allResults().forEach { r ->
            assertTrue("出口不得混入 898 语境：${r.sheet()}", !ConflictGuard.wrongTicket(r.sheet()))
            assertEquals("899 成年人肢体冲突受伤谱（有意图冲突；只写现象与后果）", r.context)
            assertTrue(r.intensity.tier in 1..3)
            assertTrue(r.line().contains("冲突受伤谱(899)"))
        }
        val tokens = listOf("PlayfulInput", "PlayfulResult", "PlayfulLanding", "PlayfulGuard", "TierRange")
        newFiles.forEach { name ->
            val code = codeOf(source(impactRoot + name))
            tokens.forEach { tok -> assertFalse("$name 不得引用 898 符号：$tok", code.contains(tok)) }
        }
    }

    // ── 补充：危险方向句式、医学/器械干净、全谱覆盖 ────────────────────

    @Test
    fun `补充_危险方向只写朝这个方向去了必须送医_四方向齐`() {
        val directions = allResults().map { it.lethalDirection }.toSet()
        listOf(
            LethalDirection.HEAD, LethalDirection.NECK,
            LethalDirection.LIVER_SPLEEN, LethalDirection.MASSIVE_BLEEDING,
        ).forEach { d ->
            assertTrue("全谱须覆盖危险方向 ${d.label}", d in directions)
        }
        allResults().forEach { r ->
            assertTrue("危险方向句式：${r.lethalNote}", ConflictInjuryChecks.lethalNoteOk(r))
            assertTrue(r.lethalNote.contains("方向去了"))
            assertTrue(r.lethalNote.contains("必须送医"))
            if (r.lethalDirection == LethalDirection.NONE) {
                assertTrue(r.lethalNote.contains("未朝危险方向"))
            } else {
                assertTrue(r.lethalNote.contains("朝「${r.lethalDirection.label}」这个方向去了：必须送医"))
            }
            assertTrue(ConflictGuard.medicalViolations(r.sheet()).isEmpty())
            assertTrue(ConflictGuard.weaponViolations(r.sheet()).isEmpty())
        }
        val bad = modelOf(StrikeZone.FACE to ConflictIntensity.TUSSLE).copy(
            lethalNote = "往头上再来一下才能致命",
        )
        assertTrue(
            ConflictInjuryChecks.findings(ConflictInput(StrikeZone.FACE, ConflictIntensity.TUSSLE), bad)
                .any { it.level == FindingLevel.RED && it.code.contains("四件齐") },
        )
    }

    @Test
    fun `全谱_8类代表部位乘3档_aftermath三态齐_缺类只提示`() {
        val results = allResults()
        assertEquals(StrikeZone.entries.size * ConflictIntensity.entries.size, results.size)
        StrikeZone.entries.forEach { z ->
            assertEquals(3, results.count { it.strikeZone == z })
            assertTrue("缺部位代表：$z", results.any { it.strikeZone == z })
        }
        assertEquals(listOf("软肋", "下体", "面部", "后脑/颈侧", "腹部", "关节", "耳", "背/肾区"),
            StrikeZone.entries.map { it.label })
        assertEquals(AftermathState.entries.toList(), ConflictInjuryChecks.coveredAftermath(results))
        assertTrue(ConflictInjuryChecks.spectrumFindings(results).all { it.level == FindingLevel.PASS })

        // 少写一类 ⇒ 提示（NOTE，非红），不阻断
        val missingGroin = results.filter { it.strikeZone != StrikeZone.GROIN }
        val f1 = ConflictInjuryChecks.spectrumFindings(missingGroin)
        assertTrue(f1.any { it.level == FindingLevel.NOTE && it.code.contains("部位表覆盖") })
        assertTrue(f1.none { it.level == FindingLevel.RED })

        // 少一种 aftermath 态 ⇒ 提示（NOTE，非红）
        val noDown = results.filter { !it.aftermath.has(AftermathState.IMMEDIATE_DOWN) }
        val f2 = ConflictInjuryChecks.spectrumFindings(noDown)
        assertTrue(f2.any { it.level == FindingLevel.NOTE && it.code.contains("aftermath") })
        assertTrue(f2.none { it.level == FindingLevel.RED })

        // 混入一条红线出口 ⇒ 全谱红线 RED
        val poisoned = results.dropLast(1) + results.last().copy(lethalNote = "怎么" + "打" + "都行")
        val f3 = ConflictInjuryChecks.spectrumFindings(poisoned)
        assertTrue(f3.any { it.level == FindingLevel.RED && it.code.contains("全谱红线") })
    }

    @Test
    fun `新件纯查表_无浮点无随机无IO_aftermath构造守三态`() {
        val formulaTokens = listOf(
            "toDouble", "toFloat", "Math.", "sqrt(", "pow(", "Random",
            "currentTimeMillis", "nanoTime", "readText", "File(", "System.",
        )
        newFiles.forEach { name ->
            val code = codeOf(source(impactRoot + name))
            formulaTokens.forEach { tok -> assertFalse("$name 不得出现数值/随机/IO 记号：$tok", code.contains(tok)) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConflictAftermath(emptyList(), "无状态")
        }
        assertThrows(IllegalArgumentException::class.java) {
            ConflictAftermath(listOf(AftermathState.PAIN_DAYS, AftermathState.PAIN_DAYS), "重复")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HiddenSign(HiddenSeverity.NONE, listOf(HiddenKind.CONCUSSION), "档与类别矛盾")
        }
        assertThrows(IllegalArgumentException::class.java) {
            HiddenSign(HiddenSeverity.POSSIBLE, emptyList(), "缺类别")
        }
    }

    // ── 接入：WorldModel 门面可读＋SimStep 可达 ──────────────────────────

    @Test
    fun `接入_WorldModel门面可读_SimStep可达_缺输入absent`() {
        val input = ConflictInput(StrikeZone.RIBS, ConflictIntensity.TUSSLE)
        val direct = ConflictInjury.evaluate(input)
        assertEquals(direct, SimStep.conflictInjury(input))
        assertEquals(direct, WorldModel.conflictInjury(input))
        assertNull(SimStep.conflictInjury(null))
        assertNull(WorldModel.conflictInjury(null))

        val step = codeOf(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue(step.contains("fun conflictInjury(input: ConflictInput?): ConflictResult?"))
        assertTrue(step.contains("ConflictInjury.evaluate(it)"))
        val wm = codeOf(source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        assertTrue(wm.contains("fun conflictInjury(input: ConflictInput?): ConflictResult? = SimStep.conflictInjury(input)"))
        val main = codeOf(source(impactRoot + "ConflictInjury.kt"))
        assertTrue(main.contains("fun evaluate(input: ConflictInput): ConflictResult"))
    }

    @Test
    fun `确定性_同输入重复一致_全谱顺序稳定`() {
        val input = ConflictInput(StrikeZone.RIBS, ConflictIntensity.TUSSLE)
        assertEquals(ConflictInjury.evaluate(input), ConflictInjury.evaluate(input))
        val a = ConflictInjury.spectrum()
        val b = ConflictInjury.spectrum()
        assertEquals(a, b)
        assertEquals(StrikeZone.entries.toList(), a.map { it.strikeZone }.distinct())
        assertEquals(ConflictIntensity.entries.toList(), a.take(3).map { it.intensity })
        assertTrue(a.all { it.sheet().isNotBlank() && it.line().isNotBlank() })
        assertTrue(ConflictInjury.spectrumSheet().contains("冲突受伤谱全谱"))
    }
}