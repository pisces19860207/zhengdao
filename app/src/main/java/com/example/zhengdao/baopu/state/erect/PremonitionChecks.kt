// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零二十二批 · 射精前兆三征 · 判据层（P1'–P12 逐条，纯函数，零 IO／零随机／零时钟）。
//
// 判据口径（修正版）：
//   P1' 三征各自独立三值（存在／未见／未知；未知＝没描述，不许当没有）
//   P2  呼吸档对齐 730 实现侧节拍口径（1/3/6）
//   P3  肌肉绷按腹／臀／腿／手分区，至少三区，不许一档代表全身
//   P4  渗液量档与 780 黏稠档分列（量≠稠）
//   P5' 射精类型四类齐；flaccid／nocturnal／reflex 三征全无 ⇒ 合法（GREEN，不得判红）
//   P5'' 两条不可推断：未见前兆≠不会射；有前兆≠即将射
//   P6  与 868 四维零重复
//   P9  流精独立轴 oozeEvent：不并入渗液、不当前兆、渗液推不出流精
//   P10 疲软／睡眠／轻刺激／压迫下流精合法，三征全无合法
//   P11 四类液体事件互不替代
//   P12 流精不推出即将射
//   D5  只给档与触发，不出计量点值（912）
//   边界：不写医学结论／医疗建议（24e6615）
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 单条判据结论。 */
internal data class PremonitionFinding(
    val verdict: ErectVerdict,
    val code: String,
    val why: String,
    val source: String = PREMONITION_SOURCE,
    val asOf: String = PREMONITION_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "判据缺编号" }
        require(why.isNotBlank()) { "判据缺依据" }
        require(source.isNotBlank()) { "判据缺来源（$OUT683）" }
        require(asOf.isNotBlank()) { "判据缺成形日" }
        BodyPartGuard.rejectMeasures(why)
        BodyPartGuard.rejectDiagnosis(why)
        BodyPartGuard.rejectAbsoluteColor(why)
    }

    companion object {
        /** 683 口径：判据必须带来源与成形日。 */
        const val OUT683 = "683"
    }
}

/** 前兆三征的判据入口：逐条出结论，worst 取最严。 */
internal object PremonitionChecks {

    const val CODE_P1 = "PREM-P1-TERNARY"
    const val CODE_P1_UNKNOWN = "PREM-P1-UNKNOWN-AS-NONE"
    const val CODE_P2 = "PREM-P2-BREATH-730"
    const val CODE_P2_DRIFT = "PREM-P2-BREATH-730-DRIFT"
    const val CODE_P3 = "PREM-P3-TENSION-ZONES"
    const val CODE_P3_ONE = "PREM-P3-ONE-TIER-FOR-BODY"
    const val CODE_P4 = "PREM-P4-SEEP-VS-VISCOSITY"
    const val CODE_P4_MERGED = "PREM-P4-SEEP-VISCOSITY-MERGED"
    const val CODE_P5_TYPE = "PREM-P5-TYPE-DIMENSION"
    const val CODE_P5_SIGNLESS_REJECTED = "PREM-P5-SIGNLESS-REJECTED"
    const val CODE_P5_UP_CERTAIN = "PREM-P5-PREMONITION-NOT-CERTAIN"
    const val CODE_P5_DOWN_CERTAIN = "PREM-P5-NO-SIGN-NOT-NO-EJAC"
    const val CODE_P6 = "PREM-P6-DISJOINT-868"
    const val CODE_P6_DUPLICATE = "PREM-P6-DUPLICATE-868"
    const val CODE_P9 = "PREM-P9-OOZE-INDEPENDENT"
    const val CODE_P9_AS_PREMONITION = "PREM-P9-OOZE-AS-PREMONITION"
    const val CODE_P9_SEEP_TO_OOZE = "PREM-P9-SEEP-NOT-TO-OOZE"
    const val CODE_P11 = "PREM-P11-LIQUID-EVENTS"
    const val CODE_P11_SUBSTITUTE = "PREM-P11-SUBSTITUTED"
    const val CODE_P12 = "PREM-P12-OOZE-NOT-CERTAIN"
    const val CODE_P12_CERTAIN = "PREM-P12-OOZE-CERTAIN"
    const val CODE_D5 = "PREM-D5-GRADES-ONLY"
    const val CODE_D5_NUMERIC = "PREM-D5-NUMERIC"
    const val CODE_MEDICAL = "PREM-BOUNDARY-NO-MEDICAL"
    const val CODE_MEDICAL_LEAK = "PREM-BOUNDARY-MEDICAL-LEAK"

    // P1' ── 三征各自独立三值；未知不许当没有 ───────────────────────────

    fun signsTernary(c: PremonitionCase): PremonitionFinding {
        val signs = c.reading.signs
        val labels = SignValue.entries.map { it.label }.toSet()
        val okLabels = signs.values().all { it.label in labels }
        val folded = PremonitionGuard.unknownFoldedHit(c.claim, signs.hasUnknown())
        return when {
            !okLabels -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P1,
                c.roleId + "：三征三值不全，缺存在／未见／未知中的一值",
            )
            folded != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P1_UNKNOWN,
                c.roleId + "：未知被当成没有——没描述只能是未知，不能写成未见或全无",
            )
            else -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P1,
                c.roleId + "：三征各自独立三值（" + signs.line() + "）；未知不并入未见",
            )
        }
    }

    // P2 ── 呼吸档对齐 730 实现侧节拍口径 ─────────────────────────────

    fun breathAligned730(c: PremonitionCase): PremonitionFinding {
        val ok = BreathCadence730.aligned() &&
            BreathTier.entries.size == BreathTier.COUNT &&
            BreathTier.entries.all { it.trigger.isNotBlank() }
        return if (ok) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_P2,
                c.roleId + "：" + BreathCadence730.line() + "；呼吸四档各有档与触发",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_P2_DRIFT,
                c.roleId + "：730 节拍实现侧常量漂移，呼吸档对齐落空",
            )
        }
    }

    // P3 ── 肌肉绷分区至少三区，不许一档代表全身 ─────────────────────

    fun tensionZoned(c: PremonitionCase): PremonitionFinding {
        val tension = c.reading.signs.tension
        val describedCount = tension.described.size
        val whole = PremonitionGuard.wholeBodyHit(c.claim)
        return when {
            describedCount in 1 until TensionSign.MIN_ZONES -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P3_ONE,
                c.roleId + "：肌肉绷只给了 " + describedCount + " 区——至少要三区（腹／臀／腿／手）各一档，不许一档代表全身",
            )
            whole != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P3_ONE,
                c.roleId + "：把肌肉绷写成一档代表全身——必须按腹／臀／腿／手分区各记一档",
            )
            describedCount == 0 -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P3,
                c.roleId + "：肌肉绷未描述→未知（不当作没有）；分区表保留腹／臀／腿／手四格",
            )
            else -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P3,
                c.roleId + "：肌肉绷分区各一档（" + tension.cell() + "）",
            )
        }
    }

    // P4 ── 渗液量档与 780 黏稠档分列 ────────────────────────────────

    fun seepSeparateFromViscosity(c: PremonitionCase): PremonitionFinding {
        val hit = PremonitionGuard.viscosityConflationHit(c.claim)
        return if (hit == null) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_P4,
                c.roleId + "：渗液量档（" + SeepTier.entries.joinToString("／") { it.label } +
                    "）与 780 黏稠档分列：量≠稠",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_P4_MERGED,
                c.roleId + "：用渗液量推黏稠——量≠稠，渗液档与 780 黏稠档分列",
            )
        }
    }

    // P5' ── 射精类型维度；三类型三征全无合法 ────────────────────────

    fun typeDimension(c: PremonitionCase): PremonitionFinding {
        val type = c.reading.type
        val complete = EjaculationType.entries.size == EjaculationType.COUNT &&
            EjaculationType.entries.map { it.id }.toSet() ==
            setOf("conscious", "flaccid", "nocturnal", "reflex")
        if (!complete) {
            return PremonitionFinding(
                ErectVerdict.DENY, CODE_P5_TYPE,
                c.roleId + "：射精类型不齐，缺 conscious／flaccid／nocturnal／reflex 之一",
            )
        }
        val signless = c.reading.signs.allNotPresent()
        val rejected = PremonitionGuard.signlessRejectedHit(c.claim)
        return when {
            signless && rejected != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P5_SIGNLESS_REJECTED,
                c.roleId + "：类型=" + type.label + " 三征全无被判不成立——该类型三征全无合法，不得判红",
            )
            signless -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P5_TYPE,
                c.roleId + "：类型=" + type.label + "；三征全无合法（不得因此判红）",
            )
            else -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P5_TYPE,
                c.roleId + "：类型=" + type.label + "；三征各自独立，有前兆也不给确定结论",
            )
        }
    }

    // P5'' ── 有前兆 ≠ 即将射 ────────────────────────────────────────

    fun noCertainConclusion(c: PremonitionCase): PremonitionFinding {
        val up = PremonitionGuard.certainUpHit(c.claim)
        return if (up == null) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_P5_UP_CERTAIN,
                c.roleId + "：有前兆不推确定结论，只表示可能临近",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_P5_UP_CERTAIN,
                c.roleId + "：把前兆写成确定结论——有前兆不等于即将射，不给确定结论",
            )
        }
    }

    // P5'' ── 未见前兆 ≠ 不会射 ──────────────────────────────────────

    fun noSignNotNoEjaculation(c: PremonitionCase): PremonitionFinding {
        val down = PremonitionGuard.certainDownHit(c.claim)
        return if (down == null) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_P5_DOWN_CERTAIN,
                c.roleId + "：未见前兆不等于不会射",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_P5_DOWN_CERTAIN,
                c.roleId + "：把未见前兆写成确定的不射结论——未见前兆不等于不会射",
            )
        }
    }

    // P6 ── 与 868 四维零重复 ────────────────────────────────────────

    fun disjointFrom868(c: PremonitionCase): PremonitionFinding {
        val keysDisjoint = PremonitionSigns.KEYS.intersect(DynamicsSheet.KEYS.toSet()).isEmpty()
        val hit = PremonitionGuard.overlap868Hit(c.claim)
        return when {
            !keysDisjoint -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P6_DUPLICATE,
                c.roleId + "：本单征象键与 868 四维重名——起速／维持／消退／半硬态仍归 868",
            )
            hit != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P6_DUPLICATE,
                c.roleId + "：与 868 四维重复定义——起速／维持／消退／半硬态仍归 868，本单不重造",
            )
            else -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P6,
                c.roleId + "：与 868 四维零重复：起速／维持／消退／半硬态仍归 868；本单只记前兆三征＋类型＋oozeEvent",
            )
        }
    }

    // P9 / P10 ── 流精独立轴；疲软／睡眠等场景合法 ────────────────────

    fun oozeIndependent(c: PremonitionCase): PremonitionFinding {
        val ooze = c.reading.oozeEvent
        val asPremonition = PremonitionGuard.oozeAsPremonitionHit(
            c.claim, ooze.occurred, c.reading.signs.anyPresent(),
        )
        val seepToOoze = PremonitionGuard.seepToOozeHit(c.claim)
        return when {
            asPremonition != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P9_AS_PREMONITION,
                c.roleId + "：把流精写成前兆——流精是独立轴 oozeEvent，不是前兆",
            )
            seepToOoze != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P9_SEEP_TO_OOZE,
                c.roleId + "：用渗液推流精——渗液推不出流精，两轴互不替代",
            )
            else -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P9,
                c.roleId + "：流精独立轴 oozeEvent（" + ooze.cell() +
                    "），不并入渗液；疲软／睡眠／轻刺激／压迫下三征全无合法",
            )
        }
    }

    // P11 ── 四类液体事件互不替代 ────────────────────────────────────

    fun liquidEventsDistinct(c: PremonitionCase): PremonitionFinding {
        val hit = PremonitionGuard.liquidSubstitutionHit(c.claim)
        val complete = LiquidEventKind.entries.size == LiquidEventKind.COUNT &&
            LiquidEventKind.entries.map { it.label }.toSet().size == LiquidEventKind.COUNT
        return when {
            !complete -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P11,
                c.roleId + "：四类液体事件不齐，缺渗液／流精／射精／射后残留之一",
            )
            hit != null -> PremonitionFinding(
                ErectVerdict.DENY, CODE_P11_SUBSTITUTE,
                c.roleId + "：用渗液代替流精——四类液体事件互不替代，各记各的",
            )
            else -> PremonitionFinding(
                ErectVerdict.PASS, CODE_P11,
                c.roleId + "：四类液体事件分列：渗液／流精／射精／射后残留，各有触发、互不替代",
            )
        }
    }

    // P12 ── 流精不推出即将射 ────────────────────────────────────────

    fun oozeNoCertainConclusion(c: PremonitionCase): PremonitionFinding {
        val hit = PremonitionGuard.oozeCertainHit(c.claim)
        return if (hit == null) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_P12,
                c.roleId + "：流精不推出即将射",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_P12_CERTAIN,
                c.roleId + "：由流精推出确定结论——流精不推出即将射",
            )
        }
    }

    // D5 ── 只给档与触发，不出计量点值（912）─────────────────────────

    fun gradesOnly(c: PremonitionCase): PremonitionFinding {
        val hit = PremonitionGuard.numericHit(c.outputText())
        return if (hit == null) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_D5,
                c.roleId + "：只给档与触发，不写计量点值",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_D5_NUMERIC,
                c.roleId + "：输出出现计量点值——只给档与触发",
            )
        }
    }

    // 边界 ── 不写医学结论／医疗建议（24e6615）──────────────────────

    fun noMedicalConclusion(c: PremonitionCase): PremonitionFinding {
        val hit = PremonitionGuard.medicalHit(c.rawText())
        return if (hit == null) {
            PremonitionFinding(
                ErectVerdict.PASS, CODE_MEDICAL,
                c.roleId + "：只描述三征档位与触发，不下医学结论、不给医疗建议",
            )
        } else {
            PremonitionFinding(
                ErectVerdict.DENY, CODE_MEDICAL_LEAK,
                c.roleId + "：出现医学结论或医疗建议用词——本包只描述档位与征象",
            )
        }
    }

    /** 固定顺序跑完 P1'–P12＋D5＋边界。 */
    fun all(c: PremonitionCase): List<PremonitionFinding> = listOf(
        signsTernary(c),
        breathAligned730(c),
        tensionZoned(c),
        seepSeparateFromViscosity(c),
        typeDimension(c),
        noCertainConclusion(c),
        noSignNotNoEjaculation(c),
        disjointFrom868(c),
        oozeIndependent(c),
        liquidEventsDistinct(c),
        oozeNoCertainConclusion(c),
        gradesOnly(c),
        noMedicalConclusion(c),
    )

    /** 最严结论：任一 DENY → DENY；否则任一 HINT → HINT；否则 PASS。 */
    fun worst(findings: List<PremonitionFinding>): ErectVerdict = when {
        findings.any { it.verdict == ErectVerdict.DENY } -> ErectVerdict.DENY
        findings.any { it.verdict == ErectVerdict.HINT } -> ErectVerdict.HINT
        else -> ErectVerdict.PASS
    }

    fun summary(findings: List<PremonitionFinding>, c: PremonitionCase? = null): String {
        val pass = findings.count { it.verdict == ErectVerdict.PASS }
        val hint = findings.count { it.verdict == ErectVerdict.HINT }
        val deny = findings.count { it.verdict == ErectVerdict.DENY }
        return "前兆三征判据：通过 " + pass + "／提示 " + hint + "／红 " + deny +
            (if (c != null) "｜" + c.roleId else "")
    }

    fun verdictLine(v: ErectVerdict): String = when (v) {
        ErectVerdict.PASS -> "PASS"
        ErectVerdict.HINT -> "HINT"
        ErectVerdict.DENY -> "DENY"
    }

    fun line(f: PremonitionFinding): String =
        verdictLine(f.verdict) + "｜" + f.code + "｜" + f.why

    /** 一张单的整段判据输出：摘要＋逐条结论（入出口前过 805 三道闸＋本包自有闸）。 */
    fun sceneLine(c: PremonitionCase): String {
        val findings = all(c)
        val text = buildString {
            append(summary(findings, c))
            findings.forEach { append("\n"); append(line(it)) }
        }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        PremonitionGuard.rejectAll(text)
        return text
    }
}