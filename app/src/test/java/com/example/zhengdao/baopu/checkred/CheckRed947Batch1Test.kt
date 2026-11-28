// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百四十七批 · 批次 1 · 判定函数负例覆盖扩面。
// 五个函数各补「喂坏值 ⇒ 该红分支必须报红」的夹具：CardCheck(4) · PersonaChecks(1) ·
// GestureChecks(1) · EvolutionPolicy(2) · TeachForm(2)。
// 每条夹具只坏一处，断言精确到红分支的码＋原话（不许 isEmpty 充负例）；
// 每条夹具都做过一次源级变异（把对应红分支关掉 ⇒ 本文件恰好这一条红 ⇒ 还原），
// 逐条读数见 docs/负例覆盖基线.md。生产判定零改，diff 只在 test 源集。
package com.example.zhengdao.baopu.checkred

import com.example.zhengdao.baopu.EffectSnapshot
import com.example.zhengdao.baopu.EffectVerdict
import com.example.zhengdao.baopu.EvolutionDecisionInput
import com.example.zhengdao.baopu.EvolutionEval
import com.example.zhengdao.baopu.EvolutionPolicy
import com.example.zhengdao.baopu.EvolutionReasonCode
import com.example.zhengdao.baopu.EvolutionRecommendation
import com.example.zhengdao.baopu.EvolutionRiskCategory
import com.example.zhengdao.baopu.FormBatch
import com.example.zhengdao.baopu.FormCard
import com.example.zhengdao.baopu.FormFiller
import com.example.zhengdao.baopu.FormFixtures
import com.example.zhengdao.baopu.FakeFormDom
import com.example.zhengdao.baopu.FakeFormEl
import com.example.zhengdao.baopu.PostAdoptionEffect
import com.example.zhengdao.baopu.PostAdoptionVerdict
import com.example.zhengdao.baopu.ProposalKind
import com.example.zhengdao.baopu.SelfCheckEvidence
import com.example.zhengdao.baopu.TeachFormRules
import com.example.zhengdao.baopu.agent.CardFixtures
import com.example.zhengdao.baopu.card.CardAssetParser
import com.example.zhengdao.baopu.card.CardCheck
import com.example.zhengdao.baopu.card.CheckReport
import com.example.zhengdao.baopu.card.Level
import com.example.zhengdao.baopu.state.persona.GestureChecks
import com.example.zhengdao.baopu.state.persona.GestureFixture
import com.example.zhengdao.baopu.state.persona.PersonaChecks
import com.example.zhengdao.baopu.state.persona.PersonaFixture
import com.example.zhengdao.baopu.state.persona.PersonaGestureProfile
import com.example.zhengdao.baopu.state.persona.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckRed947Batch1Test {

    // ── CardCheck（app/src/main/java/com/example/zhengdao/baopu/card/CardCheck.kt）──

    /** 合成卡进体检：与 agent 包 CardCheckTest 同一条路（parse ⇒ check），夹具全部占位词。 */
    private fun cardCheck(json: String): CheckReport =
        CardCheck.check(CardAssetParser.parse(json.toByteArray(Charsets.UTF_8))!!)

    /** C01 · WEB 必备字段缺了 `enable`：字段级缺字段与越界分开报（§4.2）。变异锚 M1。 */
    @Test
    fun `C01_web条目缺enable必须红`() {
        val json = CardFixtures.J1
            .replace("\"key\":\"_or_甲@wb@乙\"", "\"key\":\"_or_甲乙\"")
            .replace(",\"enable\":true", "")
        val report = cardCheck(json)
        val missing = report.errors.filter { it.code == "WEB_MISSING_FIELD" }
        assertTrue(
            "缺 enable 必须报缺字段：${report.errors.map { "${it.code}/${it.field}" }}",
            missing.any {
                it.field == "enable" &&
                    it.message == "第 0 条缺少字段 enable。" &&
                    it.entry?.index == 0
            },
        )
    }

    /** C02 · 两条同 sort：插入先后不确定（§4.3.4）。变异锚 M2。 */
    @Test
    fun `C02_web两条同sort先后不确定必须红`() {
        val json = CardFixtures.webBook(
            CardFixtures.webEntry("_or_甲乙", sort = 7),
            CardFixtures.webEntry("_or_丙丁", sort = 7),
        )
        val report = cardCheck(json)
        val dup = report.findings.filter { it.code == "WEB_SORT_DUPLICATE" }
        assertTrue(
            "同 sort 两条必须报先后不确定：${report.findings.map { it.code }}",
            dup.any {
                it.level == Level.WARN &&
                    it.message.contains("有 2 条的插入顺序都排在第 7 位") &&
                    it.entry?.sort == 7
            },
        )
    }

    /** C03 · 关键词完全相同且触发区域重叠 ⇒ 互相压制（§4.3.3）。变异锚 M3。 */
    @Test
    fun `C03_web同名同区域关键词互相压制必须红`() {
        val json = CardFixtures.webBook(
            CardFixtures.webEntry("_or_甲乙", sort = 1),
            CardFixtures.webEntry("_or_甲乙", sort = 2),
        )
        val report = cardCheck(json)
        val clash = report.findings.filter { it.code == "KEY_COLLISION" }
        assertTrue(
            "同名同区域必须报互相压制：${report.findings.map { it.code }}",
            clash.any {
                it.level == Level.WARN &&
                    it.message.contains("第 0 条与第 1 条的关键词完全相同") &&
                    it.message.contains("触发区域又重叠")
            },
        )
    }

    /** C04 · Tavo 扫描深度是负数：§16.3-1 只要求非负整数（不设上限≠不设下限）。变异锚 M4。 */
    @Test
    fun `C04_tavo扫描深度为负必须红`() {
        val json = CardFixtures.tavoBook(
            CardFixtures.tavoEntry("1", "keyword", """["甲乙"]""").replace("\"scanDepth\":2", "\"scanDepth\":-1"),
        )
        val report = cardCheck(json)
        val odd = report.errors.filter { it.code == "TV_SCAN_DEPTH_ODD" }
        assertTrue(
            "负扫描深度必须报非负整数：${report.errors.map { "${it.code}/${it.field}" }}",
            odd.any { it.field == "scanDepth" && it.message.contains("的扫描深度不是非负整数") },
        )
    }

    // ── PersonaChecks（state/persona/PersonaChecks.kt）────────────────────────

    /** P01 · 表层少一轴：五轴齐且各一次（819 ③）。变异锚 M5。 */
    @Test
    fun `P01_表层少一轴必须红`() {
        val base = PersonaFixture.persona()
        val broken = base.copy(surface = base.surface.copy(levels = base.surface.levels.drop(1)))
        val report = PersonaChecks.check(broken)
        assertTrue(
            "夹具前提：只坏一处（轴数），其余判据全绿：${report.errors}",
            report.errors.map { it.code } == listOf("SURFACE_AXES"),
        )
        val axes = report.errors.filter { it.code == "SURFACE_AXES" }
        assertTrue(
            "少一轴必须被点名：${report.errors.map { it.code }}",
            axes.any { it.message.startsWith("表层须五轴齐且各一次") },
        )
    }

    // ── GestureChecks（state/persona/GestureChecks.kt）────────────────────────

    /** G01 · 动作 id 跨人物复用：事件簿按 id 引用，重 id 会引到别人身上（940 ①）。变异锚 M6。 */
    @Test
    fun `G01_动作id跨人物复用必须红`() {
        val bClash = PersonaGestureProfile(
            "乙",
            listOf(GestureFixture.gB1().copy(id = "gA1"), GestureFixture.gB2()),
        )
        val report = GestureChecks.check(listOf(GestureFixture.profileA(), bClash))
        val dup = report.items.filter { it.code == "GESTURE_ID_DUP" }
        assertTrue(
            "id 跨人物复用必须红：${report.items.map { it.code }}",
            dup.any {
                it.severity == Severity.ERROR &&
                    it.message.contains("动作 id 跨人物复用：gA1") &&
                    it.message.contains("2 次")
            },
        )
    }

    // ── EvolutionPolicy（baopu/EvolutionPolicy.kt）────────────────────────────

    /** E01 · 采纳后判「停用」（RETIRE）也必须先停手：第一百批只钉过 ROLLBACK，RETIRE 同表。变异锚 M7。 */
    @Test
    fun `E01_采纳后判停用必须先停手`() {
        val input = EvolutionDecisionInput(
            candidateId = "candidate-947",
            kind = ProposalKind.SKILL_BODY,
            riskCategory = EvolutionRiskCategory.SKILL_BODY_MINOR,
            evidenceIds = listOf("run_log:947"),
            selfCheck = SelfCheckEvidence(passed = true, rollbackAvailable = true, caseIds = listOf("selfcheck:947")),
            eval = EvolutionEval(score = 0.9, caseIds = listOf("eval:947")),
            effect = EffectSnapshot(successes = 3, signalIds = listOf("skill_event:947")),
            postAdoption = PostAdoptionEffect(
                eventId = "adopt-947",
                verdict = PostAdoptionVerdict.RETIRE,
                failures = 3,
            ),
        )
        val judged = EvolutionPolicy().judge(input)
        assertEquals("采纳后被判停用：建议必须 DEFER", EvolutionRecommendation.DEFER, judged.recommendation)
        val reason = judged.reasons.firstOrNull { it.code == EvolutionReasonCode.POST_ADOPTION_NEGATIVE }
        assertTrue(
            "停用必须点名采纳事件：${judged.reasons.map { it.code }}",
            reason != null && reason.evidenceIds == listOf("adoption:adopt-947"),
        )
    }

    /** E02 · 效果势均力敌（成功=失败/纠正）⇒ INSUFFICIENT 不猜（88 效果判定第三态）。变异锚 M8。 */
    @Test
    fun `E02_效果势均力敌必须不猜`() {
        val tie = EffectSnapshot(
            successes = 3, failures = 2, corrections = 1,
            signalIds = listOf("skill_event:948"),
        )
        assertEquals("3 胜对 3 败：不猜正负", EffectVerdict.INSUFFICIENT, EvolutionPolicy.effectVerdictOf(tie))
        val judged = EvolutionPolicy().judge(
            EvolutionDecisionInput(
                candidateId = "candidate-948",
                kind = ProposalKind.SKILL_BODY,
                riskCategory = EvolutionRiskCategory.SKILL_BODY_MINOR,
                evidenceIds = listOf("run_log:948"),
                selfCheck = SelfCheckEvidence(passed = true, rollbackAvailable = true, caseIds = listOf("selfcheck:948")),
                eval = EvolutionEval(score = 0.9, caseIds = listOf("eval:948")),
                effect = tie,
            ),
        )
        assertEquals("证据势均力敌：建议必须 DEFER", EvolutionRecommendation.DEFER, judged.recommendation)
        assertTrue(
            "必须写效果证据不足：${judged.reasons.map { it.code }}",
            judged.reasons.any { it.code == EvolutionReasonCode.EFFECT_INSUFFICIENT },
        )
    }

    // ── TeachForm（baopu/TeachForm.kt）────────────────────────────────────────

    /** T01 · 定位链命中多个元素：不猜、问人，且一个页面动作都不做（201 顺序铁律）。变异锚 M9。 */
    @Test
    fun `T01_命中多个元素必须不猜`() {
        val els = mutableListOf(
            FakeFormEl(tag = "INPUT", nameAttr = "dup", label = "重复", type = "text", id = "dup-1"),
            FakeFormEl(tag = "INPUT", nameAttr = "dup", label = "重复", type = "text", id = "dup-1"),
        )
        val dom = FakeFormDom(els)
        val scan = TeachFormRules.buildFields(dom.scan().orEmpty())
        val template = TeachFormRules.templateFrom(
            scan = scan,
            name = "重复控件",
            startUrl = FormFixtures.START_URL,
            allowedDomains = listOf("demo.example"),
            nowMs = 1_700_000_000_000L,
        )
        val card = FormCard("撞名卡", values = mapOf("dup" to "甲一", "dup_2" to "甲二"))
        val outcome = FormFiller(dom).fillCard(template, card)
        assertFalse("命中多个不许报填好：$outcome", outcome.ok)
        assertTrue(
            "必须说出『不猜——请人指定』：${outcome.failures.map { it.reason }}",
            outcome.failures.isNotEmpty() &&
                outcome.failures.all { it.reason == "命中 2 个元素，不猜——请人指定" },
        )
        assertEquals("动手前就停，不许碰页面：${dom.fillCalls}", 0, dom.fillCalls.size)
    }

    /** T02 · 上一张没发布 ⇒ 下一张 Blocked（201：一次只填一张，不是流程建议）。变异锚 M10。 */
    @Test
    fun `T02_上一张没发布下一张必须挡住`() {
        val dom = FormFixtures.dom()
        val batch = FormBatch(FormFixtures.template(dom), listOf(FormFixtures.card("小明")), FormFiller(dom))
        val first = batch.next()
        assertTrue("夹具前提：第一张正常出卡：$first", first is FormBatch.Step.Filled)
        val second = batch.next()
        assertTrue(
            "上一张没发布必须挡住：$second",
            second is FormBatch.Step.Blocked &&
                second.reason.contains("还没发布") &&
                second.reason.contains("先在页面上点创建"),
        )
        assertTrue("确认发布（或明确跳过）后才放行", batch.advance())
        assertTrue("放行后没有卡了就该 Done：${batch.next()}", batch.next() is FormBatch.Step.Done)
    }
}
