// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链判据：
//   R1 四段链每段 0–3 档＋file:行 依据；
//   R3 三态齐、无概率、三征不推确定结论；
//   R4 硬度与射出互不推导（缺陷注入点 + 只看硬度只回不定）；
//   v1 变体四条各自约束（早泄/无手射/流精软着射/梦遗）＋耦合可分离。
package com.example.zhengdao.baopu.state.ejaculation

/** 判据结论：通过／驳回。 */
internal enum class CheckVerdict { PASS, DENY }

/** 单条判据结论（带判据码，测试断言红在具体码上）。 */
internal data class CheckFinding(val code: String, val verdict: CheckVerdict, val detail: String) {
    val red: Boolean get() = verdict == CheckVerdict.DENY
}

/** 射精链判据集合。纯函数、零 IO、零时钟、零随机。 */
internal object EjaculationChecks {

    private fun ok(code: String, detail: String): CheckFinding =
        CheckFinding(code, CheckVerdict.PASS, detail)

    private fun deny(code: String, detail: String): CheckFinding =
        CheckFinding(code, CheckVerdict.DENY, detail)

    /** R1：四段链每段 0–3 档且依据带 file:行。 */
    fun chainBasis(reading: EjaculationReading): CheckFinding {
        val pairs = reading.stageReadings()
        if (pairs.size != ChainStage.COUNT) {
            return deny("EJAC-CHAIN-COUNT", "四段链段数不是 " + ChainStage.COUNT)
        }
        val bad = pairs.filter { (stage, grade) ->
            stage.basis().isBlank() || !stage.basis().contains(".txt:") || grade.level !in 0..3
        }
        return if (bad.isEmpty()) {
            ok("EJAC-CHAIN-BASIS", "四段各带 0–3 档与来源依据")
        } else {
            deny("EJAC-CHAIN-BASIS", "缺依据或档越界：" + bad.joinToString("、") { it.first.label })
        }
    }

    /** R4：只看硬度只回不定，绝不把硬度映射成能/不能。 */
    fun fromHardnessOnly(hardnessRef: String): HardnessOnlyReading =
        HardnessOnlyReading(hardnessLabel(hardnessRef), ThreeState.UNCERTAIN)

    /** R4：硬度字段与三态字段分列；缺陷注入开启即驳回。 */
    fun hardnessDoesNotDecide(reading: EjaculationReading): CheckFinding {
        if (reading.hardnessDrivesCapability) {
            return deny("EJAC-HARDNESS-DERIVED", "硬度被拿来推能/不能：两字段必须互不推导")
        }
        return ok(
            "EJAC-HARDNESS-INDEPENDENT",
            "硬度=" + hardnessLabel(reading.hardnessRef) + "｜三态=" + reading.capability.label + "｜分列",
        )
    }

    /** v1 早泄：阈值极低；射出弱、渗出拉丝；不写成节律喷射。 */
    fun prematureNotJet(reading: EjaculationReading): CheckFinding {
        if (reading.variant != EjaculationVariant.PREMATURE) {
            return ok("EJAC-PREMATURE-NA", "非早泄变体")
        }
        val ceiling = VariantRules.of(EjaculationVariant.PREMATURE).expulsionCeiling
        return if (reading.expulsion.level > ceiling.level) {
            deny("EJAC-PREMATURE-JET", "早泄变体射出弱、持续渗出拉丝，不写成节律喷射")
        } else {
            ok("EJAC-PREMATURE-WEAK", "早泄变体：阈值极低、射出弱不写成喷射")
        }
    }

    /** v1 无手射：全程不碰阴茎；以渗出拉丝滴落为主。 */
    fun handsFreeRules(reading: EjaculationReading): CheckFinding {
        if (reading.variant != EjaculationVariant.HANDS_FREE) {
            return ok("EJAC-HANDSFREE-NA", "非无手射变体")
        }
        val traits = VariantRules.of(EjaculationVariant.HANDS_FREE)
        if (traits.noTouchRequired && reading.contact == ContactMode.TOUCH) {
            return deny("EJAC-HANDSFREE-TOUCH", "无手射全程不碰阴茎")
        }
        if (reading.expulsion.level > traits.expulsionCeiling.level) {
            return deny("EJAC-HANDSFREE-STRONG", "无手射以渗出拉丝滴落为主")
        }
        return ok("EJAC-HANDSFREE-OK", "无手射：不碰阴茎、核心绷紧渗出")
    }

    /** v1 流精／软着射：疲软或半勃连续流；不是节律喷射。 */
    fun softFlowRules(reading: EjaculationReading): CheckFinding {
        if (reading.variant != EjaculationVariant.SOFT_FLOW) {
            return ok("EJAC-SOFTFLOW-NA", "非流精/软着射变体")
        }
        val traits = VariantRules.of(EjaculationVariant.SOFT_FLOW)
        if (!traits.allowedScopes.contains(reading.erectionScope)) {
            return deny("EJAC-SOFTFLOW-HARD", "流精/软着射保持疲软或半勃，不写成全勃喷射")
        }
        if (reading.expulsion.level > traits.expulsionCeiling.level) {
            return deny("EJAC-SOFTFLOW-JET", "流精/软着射为连续流，不是节律喷射")
        }
        return ok("EJAC-SOFTFLOW-OK", "流精/软着射：软态连续流，与早泄、硬度分列")
    }

    /** v1 梦遗：睡眠中自发射精，醒来才发现。 */
    fun nocturnalRules(reading: EjaculationReading): CheckFinding {
        if (reading.variant != EjaculationVariant.NOCTURNAL) {
            return ok("EJAC-NOCTURNAL-NA", "非梦遗变体")
        }
        val traits = VariantRules.of(EjaculationVariant.NOCTURNAL)
        if (!traits.allowedContexts.contains(reading.context)) {
            return deny("EJAC-NOCTURNAL-AWAKE", "梦遗是睡眠中自发射精")
        }
        return ok("EJAC-NOCTURNAL-OK", "梦遗：睡眠中自发，醒来才发现")
    }

    /** 耦合可分离：默认耦合，解耦为特例；四态都合法。 */
    fun couplingRule(reading: EjaculationReading): CheckFinding {
        val c = reading.coupling
        val detail = "耦合规=" + c.label +
            "｜高潮耦合=" + (if (c.orgasmCoupled) "是" else "否") +
            "｜不应期耦合=" + (if (c.refractoryCoupled) "是" else "否")
        return ok("EJAC-COUPLING-SEPARABLE", detail)
    }

    /** 三征推断只许停在不定，且永不带确定射精主张。 */
    fun triadInferenceRule(inference: TriadInference): CheckFinding {
        if (inference.imminentClaim || inference.state != ThreeState.UNCERTAIN) {
            return deny("EJAC-TRIAD-DETERMINED", "三征不得推出确定结论或能/不能")
        }
        return ok("EJAC-TRIAD-BOUNDED", "三征只表示临近，结论保持不定")
    }

    /** 读数的三征推断过闸。 */
    fun triadRules(reading: EjaculationReading): CheckFinding =
        triadInferenceRule(EjaculationTriad.infer(reading.triad))

    /** 自由文本（注）不带概率/数值/医学/确定结论/硬度推导。 */
    fun textRules(reading: EjaculationReading): CheckFinding {
        val hit = EjaculationGuard.firstHit(reading.note)
        return if (hit == null) ok("EJAC-TEXT-CLEAN", "文本未触禁词") else deny("EJAC-TEXT-FORBIDDEN", "命中毒词：$hit")
    }

    /** 全部判据一次过。 */
    fun judge(reading: EjaculationReading): List<CheckFinding> = listOf(
        chainBasis(reading),
        hardnessDoesNotDecide(reading),
        prematureNotJet(reading),
        handsFreeRules(reading),
        softFlowRules(reading),
        nocturnalRules(reading),
        couplingRule(reading),
        triadRules(reading),
        textRules(reading),
    )

    /** 全部通过才为绿。 */
    fun green(reading: EjaculationReading): Boolean = judge(reading).none { it.red }
}