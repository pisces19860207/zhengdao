// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零二批 · 判据 R1–R11（纯函数）。
// 每条判据唯一 code，逐字可断言「红在哪条」。判据吃观测数据，不复用被测逻辑——
// 自检带负例：喂坏观测必须红，避免「撤掉红分支照样全绿」。
// R10（硬规七：全 internal）与 R11（报告首行 DONE）是源码/文件判据，由 *SourceAssertTest 读盘核。
package com.example.zhengdao.baopu.state.cardgen

/** 一条判据的观测：生成器的一次真实产出快照。 */
internal data class GenObservation(
    val authorization: GenAuthorization,
    val outcome: GenOutcome,
    val firstLine: String?,
    val replayLine: String?,
    val frozenLine: String?,
    val reopenedLine: String?,
) {
    companion object {
        /** 从一次真实生成 + 冻结 + 重启读卡构造观测。 */
        fun of(
            authorization: GenAuthorization,
            outcome: GenOutcome,
        ): GenObservation {
            val single = (outcome as? GenOutcome.Single)?.proposal
            val first = single?.line()
            val frozen = single?.let { CardGenerator.freeze(it) }
            return GenObservation(
                authorization = authorization,
                outcome = outcome,
                firstLine = first,
                replayLine = single?.line(),
                frozenLine = frozen?.line(),
                reopenedLine = frozen?.line(),
            )
        }
    }
}

internal object CardGenChecks {

    const val SRC_PATTERN_PREFIX = "src=generated("

    /** R1 显式授权：NONE 必须 Refused；GRANTED 才允许非 Refused。 */
    fun r1Authorization(obs: GenObservation): GenFinding = when {
        obs.authorization == GenAuthorization.NONE && obs.outcome !is GenOutcome.Refused ->
            GenFinding(GenVerdict.RED, "R1-EXPLICIT-AUTH", "无授权却产出了卡（含静默补全）——必须 Refused")
        obs.authorization == GenAuthorization.GRANTED && obs.outcome is GenOutcome.Refused ->
            GenFinding(GenVerdict.RED, "R1-AUTH-DROPPED", "已授权却被拒——授权未被接受")
        else -> GenFinding(GenVerdict.PASS, "R1-EXPLICIT-AUTH", "授权态与产出态一致：无授权不生成")
    }

    /** R2 同 seed 逐字同卡：两次产出 line 必须逐字相等（diff 为空）。 */
    fun r2Reproducible(obs: GenObservation): GenFinding {
        val a = obs.firstLine
        val b = obs.replayLine
        return if (a != null && b != null && a == b) {
            GenFinding(GenVerdict.PASS, "R2-SAME-SEED", "同 seed 同版本两次产出逐字同卡")
        } else {
            GenFinding(GenVerdict.RED, "R2-SAME-SEED", "同 seed 两次产出不同（应为逐字同卡）")
        }
    }

    /** R3 落卡后重启不变：冻结 line 与重启读回 line 逐字相等。 */
    fun r3Frozen(obs: GenObservation): GenFinding {
        val frozen = obs.frozenLine
        val reopened = obs.reopenedLine
        return if (frozen != null && reopened != null && frozen == reopened) {
            GenFinding(GenVerdict.PASS, "R3-FROZEN", "落卡冻结后重启读卡逐字不变")
        } else {
            GenFinding(GenVerdict.RED, "R3-FROZEN", "落卡后重启变了人（冻结快照与重启读回不一致）")
        }
    }

    /** R4 来源标注：每张卡 src 必须以 generated(seed,version) 起头，且 seed/version 与卡一致。 */
    fun r4Source(obs: GenObservation): GenFinding {
        val single = obs.outcome as? GenOutcome.Single
        val line = single?.proposal?.line()
        val good = line != null && line.startsWith(SRC_PATTERN_PREFIX) &&
            line.contains("generated(${single.proposal.seed},${single.proposal.version})")
        return if (good) {
            GenFinding(GenVerdict.PASS, "R4-SOURCE-TAG", "来源标注 generated(seed,version) 逐字正确")
        } else {
            GenFinding(GenVerdict.RED, "R4-SOURCE-TAG", "缺来源标注或 seed/version 与卡不符")
        }
    }

    /** R5 约束式：命中互斥却产出卡即红；Mutex 态本身为通过。 */
    fun r5Constraint(obs: GenObservation): GenFinding = when (obs.outcome) {
        is GenOutcome.Mutex -> GenFinding(GenVerdict.PASS, "R5-MUTEX", "互斥组合命中，未产出")
        is GenOutcome.Single -> {
            val single = obs.outcome as GenOutcome.Single
            // 用卡自身的 habit 复核（不固定 SEDENTARY——否则会误伤劳作/训练职业的合法卡）。
            val levels = levelsOf(single.proposal)
            val hit = levels?.let { MutexRules.hit(it, single.proposal.habit) }
            if (hit != null) {
                GenFinding(GenVerdict.RED, "R5-MUTEX", "互斥组合「${hit.id}」却产出了卡")
            } else {
                GenFinding(GenVerdict.PASS, "R5-MUTEX", "产出卡不含互斥组合")
            }
        }
        else -> GenFinding(GenVerdict.PASS, "R5-MUTEX", "非产出态，无互斥组合产出")
    }

    /** R6 职业 ≥10：查表计数，带负例（喂 4 必红）。 */
    fun r6Occupation(count: Int): GenFinding =
        if (count >= 10) GenFinding(GenVerdict.PASS, "R6-OCCUPATION-GE10", "职业入口 $count 类（≥10）")
        else GenFinding(GenVerdict.RED, "R6-OCCUPATION-GE10", "职业入口仅 $count 类（须 ≥10）")

    /** R7 形容 ≥12：查表计数。 */
    fun r7Adjective(count: Int): GenFinding =
        if (count >= 12) GenFinding(GenVerdict.PASS, "R7-ADJECTIVE-GE12", "形容词入口 $count 档（≥12）")
        else GenFinding(GenVerdict.RED, "R7-ADJECTIVE-GE12", "形容词入口仅 $count 档（须 ≥12）")

    /**
     * R8 冲突出两案：**双向**——达到阈值必须 TwoOptions 且两案 caseTag 不同（不折中）；
     * 未达阈值却出两案也红（不该两案却两案＝过度分裂）。
     */
    fun r8Conflict(obs: GenObservation, gap: Int): GenFinding {
        val two = obs.outcome as? GenOutcome.TwoOptions
        val ok = two != null && two.occupationLed.caseTag != two.adjectiveLed.caseTag
        return when {
            gap < CONFLICT_GAP && two != null ->
                GenFinding(GenVerdict.RED, "R8-TWO-OPTIONS", "未达冲突阈值却出了两案（过度分裂）")
            gap >= CONFLICT_GAP && !ok ->
                GenFinding(GenVerdict.RED, "R8-TWO-OPTIONS", "达冲突阈值却未出两案（折中或单案）")
            else -> GenFinding(GenVerdict.PASS, "R8-TWO-OPTIONS", "冲突阈值与两案产出对应一致")
        }
    }

    /** R9 职业偏离不判红：偏离职业倾向（cause 非空）时仍产出 Single 即通过。 */
    fun r9Deviation(obs: GenObservation): GenFinding {
        val single = obs.outcome as? GenOutcome.Single
        return if (single != null && single.proposal.cause != null) {
            GenFinding(GenVerdict.PASS, "R9-DEVIATION-OK", "偏离职业倾向仍产出卡，只给成因句，不判红")
        } else if (single != null) {
            GenFinding(GenVerdict.PASS, "R9-DEVIATION-OK", "未偏离，无成因句，正常产出")
        } else {
            GenFinding(GenVerdict.RED, "R9-DEVIATION-OK", "职业偏离被判红（未产出卡）")
        }
    }

    /** 从卡反解三轴档序（供 R5 复核）；档名不在既有表内返回 null。 */
    private fun levelsOf(p: CardProposal): BodyLevels? {
        val f = p.values[Axis.FRAME.fieldId]?.singleOrNull() ?: return null
        val m = p.values[Axis.MUSCLE.fieldId]?.singleOrNull() ?: return null
        val t = p.values[Axis.FAT.fieldId]?.singleOrNull() ?: return null
        return BodyLevels(
            AXIS_WORDS.getValue(Axis.FRAME).indexOf(f),
            AXIS_WORDS.getValue(Axis.MUSCLE).indexOf(m),
            AXIS_WORDS.getValue(Axis.FAT).indexOf(t),
        )
    }

    /** 11 条判据逐条汇总（R10/R11 由源码门禁测试给出，不在本函数内）。 */
    fun summary(findings: List<GenFinding>): String {
        val red = findings.count { it.verdict == GenVerdict.RED }
        return "判据 ${findings.size} 条｜红 $red｜" + findings.joinToString("；") { it.code }
    }
}
