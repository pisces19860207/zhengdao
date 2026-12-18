// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链行为判据：R1 四段档＋依据 · R2 与既有档分列 ·
// R3 三态/无概率/三征不推确定结论 · R4 硬度与射出互不推导 · v1 四变体＋耦合可分离。
package com.example.zhengdao.baopu.state.ejaculation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class EjaculationChainTest {

    private fun red(code: String, finding: CheckFinding) {
        assertEquals("必须红在 $code 这条判据上", CheckVerdict.DENY, finding.verdict)
        assertEquals(code, finding.code)
    }

    // ── R1 四段链：每段 0–3 档＋依据（file:行） ─────────────────────────

    @Test
    fun `R1_四段链每段有档与file行依据`() {
        assertEquals(listOf("唤起", "平台", "泄精", "射出"), ChainStage.entries.map { it.label })
        assertEquals(4, ChainStage.COUNT)
        assertEquals(SRC_SEPARATION, BASIS_AROUSAL.substringAfter("依据："))
        assertTrue("平台依据须带素材 file:行", BASIS_PLATEAU.contains(SRC_PREMATURE))
        assertTrue("泄精依据须带总纲与流精素材", BASIS_EMISSION.contains(SRC_SEPARATION) && BASIS_EMISSION.contains(SRC_SOFT_FLOW))
        assertTrue("射出依据须带总纲与流精素材", BASIS_EXPULSION.contains(SRC_SEPARATION) && BASIS_EXPULSION.contains(SRC_SOFT_FLOW))
        assertTrue("消退/不应期依据须带总纲 file:行", BASIS_RECOVERY.contains(SRC_SEPARATION))

        val reading = EjaculationFixtures.reading()
        assertEquals(4, reading.stageReadings().size)
        reading.stageReadings().forEach { (stage, grade) ->
            assertTrue("${stage.label} 档须 0..3", grade.level in 0..3)
            assertTrue("${stage.label} 依据须带 .txt: 行号", stage.basis().contains(".txt:"))
        }
        val line = reading.line()
        ChainStage.entries.forEach { stage ->
            assertTrue("输出须含 ${stage.label} 段与依据", line.contains(stage.label + "=") && line.contains(stage.basis()))
        }
        assertTrue("输出须含消退/不应期尾段", line.contains("消退/不应期=") && line.contains(BASIS_RECOVERY))
        assertTrue("链尾依据须带 .txt:", BASIS_RECOVERY.contains(".txt:"))
    }

    @Test
    fun `R1_每段档位枚举0到3连续且档名不空`() {
        val gradeSets: List<List<StageGradeValue>> = listOf(
            ArousalGrade.entries, PlateauGrade.entries, EmissionGrade.entries,
            ExpulsionGrade.entries, RecoveryGrade.entries,
        )
        gradeSets.forEach { grades ->
            assertEquals(4, grades.size)
            assertEquals(listOf(0, 1, 2, 3), grades.map { it.level })
            assertTrue("档名不得为空", grades.all { it.label.isNotBlank() })
            assertEquals("同段档名不得重复", grades.size, grades.map { it.label }.toSet().size)
        }
        assertEquals(listOf(0, 1, 2, 3), (0..3).map { ChainStage.of(it).order })
    }

    // ── R2 与 810/868/730/780/1379 分列、零重复 ───────────────────────

    @Test
    fun `R2_规格列明五条既有档边界且零本地重复档`() {
        val spec = EjaculationChain.spec()
        val joined = spec.boundaries.joinToString("\n")
        listOf(REF_810_EHS, REF_868_DYNAMICS, REF_730_RHYTHM, REF_780_VISCOSITY, REF_1379_FLUID)
            .forEach { ref -> assertTrue("边界须写明 $ref", joined.contains(ref)) }
        assertEquals("四段", 4, spec.stages.size)
        assertEquals("变体五", 5, spec.variants.size)
        assertEquals("三态三", 3, spec.states.size)
        assertEquals("recovery", spec.recovery.id)
        assertTrue(spec.separation.contains(SRC_SEPARATION))
        // 本包自有档名与既有档不重名（零重复的结构面）。
        val own = listOf(ChainStage.entries, ArousalGrade.entries, PlateauGrade.entries,
            EmissionGrade.entries, ExpulsionGrade.entries, RecoveryGrade.entries, ThreeState.entries,
            EjaculationVariant.entries).flatMap { it.map { e -> e.name } }.toSet()
        val foreignNames = setOf(
            "EHS1", "EHS2", "EHS3", "EHS4", "HARDNESS_EHS", "FullnessTier",
            "RiseSpeed", "HoldMode", "FallType", "MidState", "ViscosityGrade", "VolumeGrade",
        )
        assertTrue("不得与既有档枚举同符号", own.intersect(foreignNames).isEmpty())
    }

    // ── R3 三态、无概率、三征不推确定结论 ─────────────────────────────

    @Test
    fun `R3_三态恰三个且缺省不定`() {
        assertEquals(listOf("能", "不能", "不定"), ThreeState.entries.map { it.label })
        assertEquals(3, ThreeState.COUNT)
        assertEquals(ThreeState.UNCERTAIN, ThreeState.DEFAULT)
        assertEquals(ThreeState.CANNOT, ThreeState.of(1))
        assertEquals(ThreeState.UNCERTAIN, ThreeState.of(2))
    }

    @Test
    fun `R3_三征只表示临近_永不推出确定结论或能与不能`() {
        val allPresent = TriadSigns(SignState.PRESENT, SignState.PRESENT, SignState.PRESENT)
        val inferred = EjaculationTriad.infer(allPresent)
        assertEquals("三征齐也只能回不定", ThreeState.UNCERTAIN, inferred.state)
        assertFalse("三征不得带确定射精主张", inferred.imminentClaim)
        assertTrue(inferred.note.contains("不构成确定结论"))
        val allAbsent = EjaculationTriad.infer(TriadSigns(SignState.ABSENT, SignState.ABSENT, SignState.ABSENT))
        assertEquals(ThreeState.UNCERTAIN, allAbsent.state)
        assertTrue("三征全无不等于不会射精", allAbsent.note.contains("不等于不会射精"))
        val unknown = EjaculationTriad.infer(TriadSigns())
        assertTrue("未知不当未见", unknown.note.contains("未知不当未见"))
        assertFalse(unknown.imminentClaim)
    }

    @Test
    fun `R3负例_从三征推出能或确定结论必须红`() {
        val badCan = TriadInference(
            TriadSigns(SignState.PRESENT, SignState.PRESENT, SignState.PRESENT),
            ThreeState.CAN, "确定结论",
        )
        red("EJAC-TRIAD-DETERMINED", EjaculationChecks.triadInferenceRule(badCan))
        val badQuick = TriadInference(TriadSigns(), ThreeState.UNCERTAIN, "临近").copy()
        assertFalse("正常只读模型不带确定主张", badQuick.imminentClaim)
    }

    @Test
    fun `R3_文字闸拒绝概率与数值与确定射精主张`() {
        listOf("概率很高", "大概七成把握", "百分之八十", "80%").forEach { bad ->
            assertTrue("概率词必须被咬住：$bad", EjaculationGuard.probabilityHit(bad) != null)
        }
        listOf("持续三十秒", "约五毫升", "5ml", "几分钟").forEach { bad ->
            assertTrue("时间/容量词必须被咬住：$bad", EjaculationGuard.unitHit(bad) != null)
        }
        listOf("即将射精", "必定射精", "马上射精").forEach { bad ->
            assertTrue("确定射精主张必须被咬住：$bad", EjaculationGuard.imminentHit(bad) != null)
        }
        assertTrue("干净文本不得误伤", EjaculationGuard.firstHit("三征存在：只表示临近，不定") == null)
    }

    // ── R4 硬度与射出互不推导（夹具：EHS1–2 仍可射精） ────────────────

    @Test
    fun `R4_只看硬度只回不定_不推能或不能`() {
        listOf("", "EHS 0", "EHS 1", "EHS 2", "EHS 3", "EHS 4").forEach { ref ->
            val only = EjaculationChecks.fromHardnessOnly(ref)
            assertEquals("硬度 $ref 不得推出确定态", ThreeState.UNCERTAIN, only.state)
        }
        assertEquals("未给", EjaculationChecks.fromHardnessOnly("").hardnessRef)
        assertEquals("EHS 2", EjaculationChecks.fromHardnessOnly("EHS 2").hardnessRef)
    }

    @Test
    fun `R4夹具_EHS1到2仍可射精且读数合法`() {
        listOf("EHS 1", "EHS 2").forEach { ehs ->
            val lowHardCan = EjaculationFixtures.reading(
                hardnessRef = ehs, capability = ThreeState.CAN,
                expulsion = ExpulsionGrade.SEEP, emission = EmissionGrade.CLEAR,
            )
            assertEquals("硬度低不得改三态", ThreeState.CAN, lowHardCan.capability)
            assertEquals(ehs, lowHardCan.hardnessRef)
            assertEquals(CheckVerdict.PASS, EjaculationChecks.hardnessDoesNotDecide(lowHardCan).verdict)
            assertTrue("EHS 低＋能射精必须全绿", EjaculationChecks.green(lowHardCan))
        }
        // 反向也互不推导：硬度高＋不能 同样合法。
        val hardCannot = EjaculationFixtures.reading(hardnessRef = "EHS 4", capability = ThreeState.CANNOT)
        assertTrue("硬度高＋不能也必须合法", EjaculationChecks.green(hardCannot))
        // 两个字段各自独立：只改硬度不改三态，只改三态不改硬度。
        val base = EjaculationFixtures.reading(hardnessRef = "EHS 1", capability = ThreeState.CAN)
        assertNotEquals(base, base.copy(hardnessRef = "EHS 4"))
        assertNotEquals(base, base.copy(capability = ThreeState.CANNOT))
    }

    @Test
    fun `R4负例_硬度被拿来推三态必须红`() {
        val poisoned = EjaculationFixtures.reading(hardnessRef = "EHS 1", capability = ThreeState.CANNOT)
            .copy(hardnessDrivesCapability = true)
        red("EJAC-HARDNESS-DERIVED", EjaculationChecks.hardnessDoesNotDecide(poisoned))
        assertFalse(EjaculationChecks.green(poisoned))
        assertTrue("硬度低就不能射精的说法被文字闸咬住", EjaculationGuard.hardnessHit("硬度低就不能射精") != null)
    }

    // ── v1 早泄 ────────────────────────────────────────────────────────

    @Test
    fun `v1早泄_阈值极低_弱渗出拉丝_不写成猛烈喷射`() {
        val traits = VariantRules.of(EjaculationVariant.PREMATURE)
        assertEquals(ThresholdTier.LOWEST, traits.threshold)
        assertEquals(ExpulsionGrade.FLOW, traits.expulsionCeiling)
        assertTrue(traits.weakOozing)
        assertEquals(SRC_PREMATURE, traits.sourceRef)
        assertEquals("早泄", traits.variant.label)
        assertTrue(EjaculationChecks.green(EjaculationFixtures.premature(ExpulsionGrade.SEEP)))
        assertTrue(EjaculationChecks.green(EjaculationFixtures.premature(ExpulsionGrade.FLOW)))
        red("EJAC-PREMATURE-JET", EjaculationChecks.prematureNotJet(EjaculationFixtures.premature(ExpulsionGrade.JET)))
        assertFalse(EjaculationChecks.green(EjaculationFixtures.premature(ExpulsionGrade.JET)))
        assertNotEquals("早泄与流精软着射是两种变体", EjaculationVariant.PREMATURE, EjaculationVariant.SOFT_FLOW)
    }

    // ── v1 无手射 ──────────────────────────────────────────────────────

    @Test
    fun `v1无手射_全程不碰阴茎_渗出滴落_不一定全勃`() {
        val traits = VariantRules.of(EjaculationVariant.HANDS_FREE)
        assertTrue(traits.noTouchRequired)
        assertEquals(ExpulsionGrade.SEEP, traits.expulsionCeiling)
        assertTrue(traits.weakOozing)
        assertEquals(SRC_HANDS_FREE, traits.sourceRef)
        assertTrue(traits.note.contains("不碰阴茎"))
        assertTrue("不必强制全勃", traits.note.contains("不一定全勃"))
        // 疲软未触碰＋渗出拉丝＝合法。
        assertTrue(EjaculationChecks.green(EjaculationFixtures.handsFree(erectionScope = ErectionScope.FLACCID)))
        red(
            "EJAC-HANDSFREE-TOUCH",
            EjaculationChecks.handsFreeRules(EjaculationFixtures.handsFree(contact = ContactMode.TOUCH)),
        )
        red(
            "EJAC-HANDSFREE-STRONG",
            EjaculationChecks.handsFreeRules(EjaculationFixtures.handsFree(expulsion = ExpulsionGrade.FLOW)),
        )
    }

    // ── v1 流精／软着射 ────────────────────────────────────────────────

    @Test
    fun `v1流精软着射_软或半勃连续流_不是早泄不是喷射`() {
        val traits = VariantRules.of(EjaculationVariant.SOFT_FLOW)
        assertEquals(setOf(ErectionScope.FLACCID, ErectionScope.SEMI, ErectionScope.UNSPECIFIED), traits.allowedScopes)
        assertEquals(ExpulsionGrade.FLOW, traits.expulsionCeiling)
        assertEquals(SRC_SOFT_FLOW, traits.sourceRef)
        assertTrue("流精不等于早泄（来源分开）", traits.sourceRef != VariantRules.of(EjaculationVariant.PREMATURE).sourceRef)
        assertTrue(EjaculationChecks.green(EjaculationFixtures.softFlow(ExpulsionGrade.FLOW, ErectionScope.FLACCID)))
        assertTrue(EjaculationChecks.green(EjaculationFixtures.softFlow(ExpulsionGrade.SEEP, ErectionScope.SEMI)))
        red(
            "EJAC-SOFTFLOW-HARD",
            EjaculationChecks.softFlowRules(EjaculationFixtures.softFlow(erectionScope = ErectionScope.FULL)),
        )
        red(
            "EJAC-SOFTFLOW-JET",
            EjaculationChecks.softFlowRules(EjaculationFixtures.softFlow(expulsion = ExpulsionGrade.JET)),
        )
        assertEquals(
            "流精不吃早泄判据",
            "EJAC-PREMATURE-NA",
            EjaculationChecks.prematureNotJet(EjaculationFixtures.softFlow()).code,
        )
    }

    // ── v1 梦遗 ────────────────────────────────────────────────────────

    @Test
    fun `v1梦遗_睡眠中自发射精_醒来才发现`() {
        val traits = VariantRules.of(EjaculationVariant.NOCTURNAL)
        assertEquals(SRC_NOCTURNAL, traits.sourceRef)
        assertTrue(traits.allowedContexts.contains(ContextMode.SLEEP))
        assertTrue(EjaculationChecks.green(EjaculationFixtures.nocturnal()))
        red(
            "EJAC-NOCTURNAL-AWAKE",
            EjaculationChecks.nocturnalRules(EjaculationFixtures.nocturnal(ContextMode.AWAKE)),
        )
    }

    // ── 1022：三征全无合法（软着射/梦遗）＋ 三维可分离 ────────────────

    @Test
    fun `v1三征全无合法_软着射与梦遗与常态都不判红`() {
        val allAbsent = TriadSigns(SignState.ABSENT, SignState.ABSENT, SignState.ABSENT)
        assertTrue(EjaculationFixtures.softFlow(triad = allAbsent).triad.allAbsent())
        assertTrue(EjaculationChecks.green(EjaculationFixtures.softFlow(triad = allAbsent)))
        assertTrue(EjaculationChecks.green(EjaculationFixtures.nocturnal(triad = allAbsent)))
        assertTrue(EjaculationChecks.green(EjaculationFixtures.reading(triad = allAbsent)))
        assertEquals(ThreeState.UNCERTAIN, EjaculationTriad.infer(allAbsent).state)
    }

    @Test
    fun `v1射精高潮不应期可分离_四耦合态都合法`() {
        assertEquals(4, CouplingState.COUNT)
        assertTrue(CouplingState.COUPLED.orgasmCoupled && CouplingState.COUPLED.refractoryCoupled)
        assertFalse(CouplingState.ORGASM_SEPARATE.orgasmCoupled)
        assertTrue(CouplingState.ORGASM_SEPARATE.refractoryCoupled)
        assertTrue(CouplingState.REFRACTORY_SEPARATE.orgasmCoupled)
        assertFalse(CouplingState.REFRACTORY_SEPARATE.refractoryCoupled)
        assertFalse(CouplingState.BOTH_SEPARATE.orgasmCoupled || CouplingState.BOTH_SEPARATE.refractoryCoupled)
        CouplingState.entries.forEach { c ->
            val reading = EjaculationFixtures.reading(
                expulsion = ExpulsionGrade.FLOW, emission = EmissionGrade.COMPLETE, coupling = c,
            )
            assertTrue("耦合态 ${c.label} 必须合法", EjaculationChecks.green(reading))
            assertTrue("输出须显示耦合态", reading.line().contains("耦合规=" + c.label))
        }
    }

    // ── 出口文字闸 ─────────────────────────────────────────────────────

    @Test
    fun `出口_合法读数过闸_注中毒词必抛`() {
        val good = EjaculationFixtures.reading(note = "常态链")
        assertTrue(good.line().contains("注=常态链"))
        listOf("持续三十秒", "约五毫升", "概率很高", "即将射精", "功能障碍", "硬度低就不能").forEach { bad ->
            var thrown: IllegalArgumentException? = null
            try {
                EjaculationFixtures.reading(note = bad).line()
            } catch (e: IllegalArgumentException) {
                thrown = e
            }
            assertTrue("注含「$bad」必须被出口闸拦下", thrown != null)
        }
        red(
            "EJAC-TEXT-FORBIDDEN",
            EjaculationChecks.textRules(EjaculationFixtures.reading(note = "概率很高")),
        )
        assertEquals(CheckVerdict.PASS, EjaculationChecks.textRules(good).verdict)
    }

    @Test
    fun `规格出口_身份行与四段一致`() {
        val line = EjaculationChain.identityLine()
        assertTrue(line.startsWith("1419射精链"))
        assertTrue(line.contains("四段"))
        assertTrue(line.contains("变体5"))
        assertTrue(line.contains("三态3"))
        assertTrue("规格四段都有档名清单", EjaculationChain.spec().stages.all { it.grades.size == 4 })
        assertTrue("链尾也有档名清单", EjaculationChain.spec().recovery.grades.size == 4)
    }
}