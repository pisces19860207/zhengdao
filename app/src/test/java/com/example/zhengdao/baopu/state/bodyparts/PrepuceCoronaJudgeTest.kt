// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八批 · 判据 F1–F4 与 S1–S3：每条只坏一处，断言精确到码与整句理由。
// 不许用 `assertTrue(findings.isEmpty())` 当负例——那是正例，撤掉红分支照样绿（730／905 的教训）。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrepuceCoronaJudgeTest {

    private fun codes(findings: List<PrepuceFinding>): List<String> = findings.map { it.code }

    // ── F3：默认三件齐、无触发 ⇒ GREEN ──────────────────────────────

    @Test
    fun `F3_默认三件无触发一条判定都不出`() {
        val findings = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.defaultTriple())
        println("── 1008 F3 默认 ── " + PrepuceCoronaJudge.summary(findings))
        assertTrue("默认三件不许出红也不许出须核，实得 $findings", findings.isEmpty())
        assertEquals("汇总口径：过 0／须核 0／红 0", "汇总：过 0／须核 0／红 0", PrepuceCoronaJudge.summary(findings))
        assertTrue("表本身也不许缺档", PrepuceCoronaJudge.checkTable().isEmpty())
        assertTrue("默认表本身也必须过 S2", PrepuceCoronaJudge.checkDefaults().isEmpty())
    }

    // ── F1：完全覆盖＋可完全回缩（无触发）⇒ RED（S3）─────────────────

    @Test
    fun `F1_完全覆盖加可完全回缩必须判红`() {
        val findings = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.fullCoverFullRetract())
        println("── 1008 F1 矛盾 ──\n" + findings.joinToString("\n") { it.line() })
        assertEquals("红一条且只红矛盾那条", listOf(PrepuceCoronaJudge.CODE_FULLCOVER_RETRACT), codes(findings))
        assertEquals(Verdict.DENY, findings.single().verdict)
        assertEquals(
            "理由必须逐字整句",
            PrepuceCoronaJudge.WHY_FULLCOVER_RETRACT + "（本次：完全覆盖＋可完全回缩）",
            findings.single().why,
        )
    }

    @Test
    fun `F1b_同一条给了个体设定就不判_证明红判据不是恒真`() {
        val findings = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.fullCoverFullRetractWithProfile())
        assertTrue("给了触发就该转绿，实得 $findings", findings.isEmpty())
    }

    // ── F2：完全外翻且无褶（无触发）⇒ RED（763 第二条）───────────────

    @Test
    fun `F2_完全外翻无褶无触发必须判红`() {
        val findings = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.smoothNoTrigger())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_SMOOTH_NO_TRIGGER), codes(findings))
        assertEquals(
            PrepuceCoronaJudge.WHY_SMOOTH_NO_TRIGGER,
            findings.single().why,
        )
    }

    @Test
    fun `F2b_同一条给了手法触发就不判`() {
        val findings = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.smoothWithTrigger())
        assertTrue("给了触发就不判无褶，实得 $findings", findings.isEmpty())
    }

    // ── F4：四类误写，一类一条；4×4 交叉只对角红 ────────────────────

    @Test
    fun `F4_四类误写各判各的码`() {
        assertEquals(
            listOf(MisfitKind.SWAP.code),
            codes(PrepuceCoronaJudge.check(PrepuceCoronaFixtures.misfitSwap())),
        )
        assertEquals(
            listOf(MisfitKind.SECOND_GLANS.code),
            codes(PrepuceCoronaJudge.check(PrepuceCoronaFixtures.misfitSecondGlans())),
        )
        assertEquals(
            listOf(MisfitKind.JOINT.code),
            codes(PrepuceCoronaJudge.check(PrepuceCoronaFixtures.misfitJoint())),
        )
        assertEquals(
            listOf(MisfitKind.PAPULE.code),
            codes(PrepuceCoronaJudge.check(PrepuceCoronaFixtures.misfitPapule())),
        )
    }

    @Test
    fun `F4b_四条正文对四条规则的交叉_只对角命中`() {
        val texts = mapOf(
            MisfitKind.SWAP to "冠状沟在冠的前面",
            MisfitKind.SECOND_GLANS to "龟头冠是第二层龟头",
            MisfitKind.JOINT to "冠状沟是关节",
            MisfitKind.PAPULE to "龟头冠是丘疹堆成的结构",
        )
        texts.forEach { (expected, text) ->
            val found = PrepuceCoronaJudge.auditText(text).map { it.code }.toSet()
            assertEquals(
                "「" + text + "」只该命中 " + expected.code + "，实得 " + found,
                setOf(expected.code),
                found,
            )
        }
    }

    @Test
    fun `F4c_正确说法与辟谣句都不许红`() {
        assertTrue(
            "669 的正确说法一条都不许红",
            PrepuceCoronaJudge.auditText(PrepuceCoronaFixtures.correctCoronaText()).isEmpty(),
        )
        assertTrue(
            "辟谣句不是误写",
            PrepuceCoronaJudge.auditText(PrepuceCoronaFixtures.denialJointText()).isEmpty(),
        )
        assertTrue(
            "辟谣句不是误写",
            PrepuceCoronaJudge.auditText(PrepuceCoronaFixtures.denialPapuleText()).isEmpty(),
        )
    }

    // ── S3 的另外三组矛盾 ───────────────────────────────────────────

    @Test
    fun `S3b_紧环无触发必须判红_给触发就转绿`() {
        val red = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.tightNoTrigger())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_TIGHT_NO_TRIGGER), codes(red))
        val green = PrepuceCoronaJudge.check(
            PrepuceCoronaFixtures.tightNoTrigger().copy(trigger = PrepuceTrigger.MANUAL),
        )
        assertTrue("给了手法触发就不判紧环，实得 $green", green.isEmpty())
    }

    @Test
    fun `S3c_完全覆盖加沟全露必须判红`() {
        val findings = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.fullCoverSulcusExposed())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_SULCUS_EXPOSED), codes(findings))
    }

    @Test
    fun `S3d_环切后写可回缩必须判红_如实写不可回缩就绿`() {
        val red = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.circumcisedRetractable())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_CIRC_RETRACT), codes(red))
        assertTrue(
            "理由要指名 804 判据③",
            red.single().why.contains("804"),
        )
        val green = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.circumcisedNotRetractable())
        assertTrue("环切后如实写不可回缩必须绿，实得 $green", green.isEmpty())
    }

    // ── 站序 ───────────────────────────────────────────────────────

    @Test
    fun `站序乱一条必须判红_钉死的顺序不判`() {
        val red = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.misorderedStations())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_ORDER), codes(red))
        assertTrue("理由要指出第三站该是冠", red.single().why.contains("第 3 站应为「冠」"))
        assertTrue(
            "钉死的顺序一条不判",
            PrepuceCoronaJudge.checkOrder(StructStation.PINNED).isEmpty(),
        )
    }

    // ── S1：档表可注入，喂坏表必红 ─────────────────────────────────

    @Test
    fun `S1_抽掉一维必须判红`() {
        val findings = PrepuceCoronaJudge.checkTable(tiers = PrepuceCoronaFixtures.missingFrenulumTable())
        assertEquals(listOf("PC-TIER-MISSING-FRENULUM"), codes(findings))
        assertEquals(
            "「系带」：" + PrepuceCoronaJudge.WHY_TIER_MISSING,
            findings.single().why,
        )
    }

    @Test
    fun `S1b_档名空白与重复同罪`() {
        val blank = PrepuceCoronaJudge.checkTable(tiers = PrepuceCoronaFixtures.blankCoverageTable())
        assertEquals(listOf("PC-TIER-MISSING-COVERAGE"), codes(blank))
        val dupe = PrepuceCoronaCatalog.tiersOf(PrepuceAxis.FRENULUM).toMutableList()
        dupe[1] = dupe[0]
        val findings = PrepuceCoronaJudge.checkTable(
            tiers = PrepuceCoronaCatalog.TIERS + (PrepuceAxis.FRENULUM to dupe),
        )
        assertEquals(listOf("PC-TIER-MISSING-FRENULUM"), codes(findings))
    }

    @Test
    fun `S1c_冠三维抽一维必须判红`() {
        val findings = PrepuceCoronaJudge.checkTable(corona = PrepuceCoronaFixtures.missingSulcusDepth())
        assertEquals(listOf("PC-CORONA-TIER-MISSING-SULCUS_DEPTH"), codes(findings))
    }

    // ── S2：默认值可注入，改了就红（V2 的机器落点）────────────────────

    @Test
    fun `S2_默认被改必须判红`() {
        val findings = PrepuceCoronaJudge.checkDefaults(PrepuceCoronaFixtures.driftedDefaults())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_DEFAULT_DRIFT), codes(findings))
        assertEquals(
            "理由要把本次默认念出来",
            PrepuceCoronaJudge.WHY_DEFAULT_DRIFT + "（本次：半覆盖／中／可完全回缩）",
            findings.single().why,
        )
    }

    @Test
    fun `S2b_默认件数被改必须判红`() {
        val findings = PrepuceCoronaJudge.checkDefaults(PrepuceCoronaFixtures.shortDefaults())
        assertEquals(listOf(PrepuceCoronaJudge.CODE_DEFAULT_SIZE), codes(findings))
    }

    @Test
    fun `S2c_默认落到表外必须判红`() {
        val findings = PrepuceCoronaJudge.checkDefaults(PrepuceCoronaFixtures.outOfTableDefaults())
        assertEquals(
            listOf(PrepuceCoronaJudge.CODE_DEFAULT_DRIFT, PrepuceCoronaJudge.CODE_DEFAULT_NOT_IN_TABLE),
            codes(findings),
        )
    }

    // ── 两跑一致 ───────────────────────────────────────────────────

    @Test
    fun `同一份读数跑两遍结论逐字一致`() {
        val a = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.fullCoverFullRetract()).map { it.line() }
        val b = PrepuceCoronaJudge.check(PrepuceCoronaFixtures.fullCoverFullRetract()).map { it.line() }
        assertEquals(a, b)
        assertFalse("至少红一条才有可比的两跑", a.isEmpty())
    }
}
