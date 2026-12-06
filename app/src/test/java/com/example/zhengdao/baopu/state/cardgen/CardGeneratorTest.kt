// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零二批 · 生成器判据测试：R1–R9 正例 + F1–F6 夹具（负例必须红）。
// 纪律：判据不许只喂正例——每条夹具构造一个坏观测，断言红在精确 code 上，
// 并断言「只红目标、不误伤邻判据」，避免撤掉红分支照样全绿。
package com.example.zhengdao.baopu.state.cardgen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardGeneratorTest {

    private fun gen(
        occupation: String = "scholar",
        adjectives: List<String> = emptyList(),
        seed: Long = 42L,
        auth: GenAuthorization = GenAuthorization.GRANTED,
    ): GenOutcome = CardGenerator.generate(seed, GENERATOR_VERSION, occupation, adjectives, auth)

    private val seed42Observation: GenObservation
        get() = GenObservation.of(GenAuthorization.GRANTED, gen())

    // ── 正例：R1–R9 ─────────────────────────────────────────────────

    @Test fun `R1 显式授权 无授权拒绝`() {
        val obs = GenObservation.of(GenAuthorization.NONE, gen(auth = GenAuthorization.NONE))
        assertTrue(obs.outcome is GenOutcome.Refused)
        assertEquals(GenVerdict.PASS, CardGenChecks.r1Authorization(obs).verdict)
    }

    @Test fun `R1 显式授权 有授权产出`() {
        assertEquals(GenVerdict.PASS, CardGenChecks.r1Authorization(seed42Observation).verdict)
    }

    @Test fun `R2 同seed逐字同卡 diff为空`() {
        val a = (gen() as GenOutcome.Single).proposal.line()
        val b = (gen() as GenOutcome.Single).proposal.line()
        assertEquals("两次产出 diff 须为空", a, b)
        assertEquals(GenVerdict.PASS, CardGenChecks.r2Reproducible(seed42Observation).verdict)
    }

    @Test fun `R2 带成因场景两次逐字同卡`() {
        // 走 causeOf（seed 参与），同 seed 两次必须逐字相同——能咬「时钟进种子」的变异。
        val a = (gen(occupation = "farmer", adjectives = listOf("danbo"), seed = 7L) as GenOutcome.Single).proposal.line()
        val b = (gen(occupation = "farmer", adjectives = listOf("danbo"), seed = 7L) as GenOutcome.Single).proposal.line()
        assertEquals("带成因句时同 seed 两次仍须逐字同卡", a, b)
    }

    @Test fun `R2 seed真正参与产出`() {
        // 用有偏离的场景（farmer+单薄产生成因句），成因句由 seed 确定性选取。
        // 池有 3 句，单对比可能撞同句 ⇒ 跨一批 seed，断言「存在两个 seed 产出不同」。
        val lines = (0L..11L).map { s ->
            (gen(occupation = "farmer", adjectives = listOf("danbo"), seed = s) as GenOutcome.Single).proposal.line()
        }.toSet()
        assertTrue("seed 须真正参与产出（不同 seed 至少产出 2 种卡）", lines.size >= 2)
    }

    @Test fun `R3 落卡后重启不变`() {
        val obs = seed42Observation
        assertEquals(obs.frozenLine, obs.reopenedLine)
        assertEquals(GenVerdict.PASS, CardGenChecks.r3Frozen(obs).verdict)
    }

    @Test fun `R4 来源标注逐字正确`() {
        val finding = CardGenChecks.r4Source(seed42Observation)
        assertEquals(GenVerdict.PASS, finding.verdict)
        assertTrue((gen() as GenOutcome.Single).proposal.line().startsWith("src=generated(42,$GENERATOR_VERSION)"))
    }

    @Test fun `R5 互斥组合不产出`() {
        // 规则表本身：宽骨架+肌空命中 M2。
        val levels = BodyLevels(frame = AXIS_WORDS.getValue(Axis.FRAME).lastIndex, muscle = 0, fat = 1)
        val hit = MutexRules.hit(levels, Habit.LABOR)
        assertTrue("M2 须命中宽骨架+肌空", hit != null && hit.id.startsWith("M-FRAMEWIDE"))
        // 真实入口：bookish(久坐,窄/无/中) + 魁梧(骨架+2→宽,肌+1→中) 后若命中互斥则不产出。
        // 这里用一条必命中 M1 的构造观测验证 r5 判据走 Mutex 态。
        val rule = MutexRules.ALL.first { it.id.startsWith("M-MAXMUSCLE") }
        val obs = GenObservation.of(GenAuthorization.GRANTED, GenOutcome.Mutex(rule))
        assertEquals(GenVerdict.PASS, CardGenChecks.r5Constraint(obs).verdict)
    }

    @Test fun `R5 生成器遇互斥组合产出前拦截`() {
        // 书生(久坐, 肌无/脂中) + 强壮(肌+1脂-1) + 结实(肌+1) + 精干(脂-1肌+1) ⇒ 肌满/脂低/久坐 = 命中 M1。
        // 生成器必须在产出前拦截，返回 Mutex，不产卡——能咬「拆掉互斥拦截」的变异。
        val outcome = gen(occupation = "scholar", adjectives = listOf("qiangzhuang", "jieshi", "jinggan"))
        assertTrue("互斥组合必须被拦截为 Mutex，实为 $outcome", outcome is GenOutcome.Mutex)
    }

    @Test fun `R6 职业入口11类`() {
        assertEquals(11, OccupationTable.ALL.size)
        assertEquals(GenVerdict.PASS, CardGenChecks.r6Occupation(OccupationTable.ALL.size).verdict)
    }

    @Test fun `R7 形容词入口12档`() {
        assertEquals(12, AdjectiveTable.ALL.size)
        assertEquals(GenVerdict.PASS, CardGenChecks.r7Adjective(AdjectiveTable.ALL.size).verdict)
    }

    @Test fun `R8 书生加魁梧冲突出两案`() {
        val outcome = gen(occupation = "scholar", adjectives = listOf("kuwu"))
        assertTrue("须为 TwoOptions，实为 $outcome", outcome is GenOutcome.TwoOptions)
        val two = outcome as GenOutcome.TwoOptions
        assertNotEquals(two.occupationLed.caseTag, two.adjectiveLed.caseTag)
        val obs = GenObservation.of(GenAuthorization.GRANTED, outcome)
        assertEquals(GenVerdict.PASS, CardGenChecks.r8Conflict(obs, 2).verdict)
        // 反向：同一 TwoOptions 观测按 gap=0 复核 ⇒ 不该两案却两案 ⇒ 红（双向判据的负例）
        assertEquals(GenVerdict.RED, CardGenChecks.r8Conflict(obs, 0).verdict)
    }

    @Test fun `R8 未达阈值单案合法`() {
        val outcome = gen(occupation = "soldier", adjectives = listOf("jieshi")) // 军士基准肌厚+结实(肌+1 clamp) gap=0
        assertEquals(GenVerdict.PASS, CardGenChecks.r8Conflict(GenObservation.of(GenAuthorization.GRANTED, outcome), 0).verdict)
    }

    @Test fun `R9 农民白皙纤细不判红给成因`() {
        // 农民基准(中/厚/中)，形容单薄(肌-1/架-1/脂-1) ⇒ 偏(窄/中/低)，gap=1 ⇒ 单案+成因，不判红。
        val outcome = gen(occupation = "farmer", adjectives = listOf("danbo"))
        assertTrue("偏离职业仍须产出卡，实为 $outcome", outcome is GenOutcome.Single)
        assertEquals(GenVerdict.PASS, CardGenChecks.r9Deviation(GenObservation.of(GenAuthorization.GRANTED, outcome)).verdict)
    }

    // ── 夹具 F1–F6：坏观测必须咬住精确判据 ────────────────────────────

    @Test fun `F1 静默随机补必红R1`() {
        val bad = GenObservation.of(GenAuthorization.NONE, gen(auth = GenAuthorization.GRANTED))
        val f = CardGenChecks.r1Authorization(bad)
        assertEquals(GenVerdict.RED, f.verdict)
        assertEquals("R1-EXPLICIT-AUTH", f.code)
    }

    @Test fun `F2 同seed两次不同必红R2`() {
        val good = seed42Observation
        val bad = good.copy(replayLine = good.firstLine + "-CHANGED")
        val f = CardGenChecks.r2Reproducible(bad)
        assertEquals(GenVerdict.RED, f.verdict)
        assertEquals("R2-SAME-SEED", f.code)
        assertEquals(GenVerdict.PASS, CardGenChecks.r1Authorization(bad).verdict) // 只红目标
    }

    @Test fun `F3 互斥组合产出必红R5`() {
        // 造一张「宽骨架+肌空」却产出的坏观测：绕过生成器，直接拼违规卡。
        val badProposal = CardProposal(
            seed = 42L, version = GENERATOR_VERSION, source = GenSource.Generated(42L, GENERATOR_VERSION),
            values = linkedMapOf(
                Axis.FRAME.fieldId to listOf("宽"),
                Axis.MUSCLE.fieldId to listOf("无"),
                Axis.FAT.fieldId to listOf("中"),
            ),
            mustAppear = OccupationTable.of("soldier").mustAppear,
            mustNot = OccupationTable.of("soldier").mustNot,
            cause = null,
            habit = Habit.LABOR,
        )
        val bad = GenObservation.of(GenAuthorization.GRANTED, GenOutcome.Single(badProposal))
        val f = CardGenChecks.r5Constraint(bad)
        assertEquals(GenVerdict.RED, f.verdict)
        assertEquals("R5-MUTEX", f.code)
        assertEquals(GenVerdict.PASS, CardGenChecks.r4Source(bad).verdict) // 来源仍对，只红 R5
    }

    @Test fun `F4 重启后变了人必红R3`() {
        val good = seed42Observation
        val bad = good.copy(reopenedLine = good.frozenLine + "-DIFFERENT-PERSON")
        val f = CardGenChecks.r3Frozen(bad)
        assertEquals(GenVerdict.RED, f.verdict)
        assertEquals("R3-FROZEN", f.code)
    }

    @Test fun `F5 只有4档必红R7`() {
        val f = CardGenChecks.r7Adjective(4)
        assertEquals(GenVerdict.RED, f.verdict)
        assertEquals("R7-ADJECTIVE-GE12", f.code)
        assertEquals(GenVerdict.PASS, CardGenChecks.r6Occupation(OccupationTable.ALL.size).verdict)
    }

    @Test fun `F6 农民白皙被判红必红R9`() {
        // 坏观测：农民偏离却被 Refused（等于判红）
        val bad = GenObservation.of(GenAuthorization.NONE, GenOutcome.Refused("白皙纤细不符农民"))
        val f = CardGenChecks.r9Deviation(bad)
        assertEquals(GenVerdict.RED, f.verdict)
        assertEquals("R9-DEVIATION-OK", f.code)
    }

    @Test fun `判据汇总覆盖R1到R9`() {
        val obs = seed42Observation
        val findings = listOf(
            CardGenChecks.r1Authorization(obs), CardGenChecks.r2Reproducible(obs),
            CardGenChecks.r3Frozen(obs), CardGenChecks.r4Source(obs),
            CardGenChecks.r5Constraint(obs), CardGenChecks.r6Occupation(11),
            CardGenChecks.r7Adjective(12), CardGenChecks.r8Conflict(obs, 0),
            CardGenChecks.r9Deviation(obs),
        )
        assertTrue(findings.all { it.verdict == GenVerdict.PASS })
        assertTrue(CardGenChecks.summary(findings).contains("红 0"))
    }
}
