// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十八批 · 判据：纯函数，只回答「这张动态单自洽吗」。不下生理结论、不进闸、不落库、不装配。
//
// D1 四维齐且每维有档名与依据——四维齐是结构锁（DynamicsSheet 构造期缺维即抛，SheetTest 咬），
//    判据侧管三件：档名必须属于该维的合法档名集、依据必须非空、起速档里不许出现即时说法；
// D2 驱动源分开——三条通道不能并成一个说法，也不能三条抄同一段依据；
// D3 禁「永不消退」——必须有回落路径，且路径收在疲软上；
// D4 两段落给分段判据——两段落缺凭据即红，不是两段落却塞凭据也红（两个真相）；
// D5 对外只给档（912）——出门文本里没有时长、尺寸、百分比、倍数；
// D6 与 926 的四类反射不重复造——四类与频度仍取 926 的账，本单只引用（源码门禁另咬）。
//
// 判据不读时钟、不读盘、不调模型。同一张单跑两遍，结论逐字一致。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 一条结论。构造即过两闸：理由里不许有长度单位与判词。 */
internal data class DynamicsFinding(
    val verdict: ErectVerdict,
    val code: String,
    val why: String,
    val source: String = DYNAMICS_SOURCE,
    val asOf: String = DYNAMICS_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：无来源" }
        require(why.isNotBlank()) { "结论缺理由：无来源" }
        BodyPartGuard.rejectMeasures(why)
        BodyPartGuard.rejectDiagnosis(why)
    }

    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/** 判据集合。全部纯函数。 */
internal object DynamicsChecks {

    const val CODE_D1: String = "DYN-D1-FOUR"
    const val CODE_D1_NAME: String = "DYN-D1-NAME"
    const val CODE_D1_INSTANT: String = "DYN-D1-INSTANT"
    const val CODE_D2: String = "DYN-D2-SEPARATED"
    const val CODE_D2_MERGED: String = "DYN-D2-MERGED"
    const val CODE_D2_COPIED: String = "DYN-D2-COPIED"
    const val CODE_D3: String = "DYN-D3-FALLBACK"
    const val CODE_D3_MISSING: String = "DYN-D3-NO-FALLBACK"
    const val CODE_D3_NOT_TERMINAL: String = "DYN-D3-NOT-TERMINAL"
    const val CODE_D3_SEALED: String = "DYN-D3-SEALED"
    const val CODE_D4: String = "DYN-D4-STAGE"
    const val CODE_D4_UNKNOWN: String = "DYN-D4-UNKNOWN"
    const val CODE_D4_NO_BREAK: String = "DYN-D4-NO-BREAK"
    const val CODE_D4_EXTRA: String = "DYN-D4-EXTRA-BREAK"
    const val CODE_D5: String = "DYN-D5-GRADES"
    const val CODE_D5_NUMERIC: String = "DYN-D5-NUMERIC"
    const val CODE_D6: String = "DYN-D6-REFLEX"
    const val CODE_D6_BROKEN: String = "DYN-D6-REFLEX-BROKEN"

    /** 每一维的合法档名集：档名写错（既不在这一维的档里）即红。表驱动，不手数。 */
    fun legalLabels(key: String): List<String> = when (key) {
        DynamicsSheet.RISE -> RiseRate.entries.map { it.label }
        DynamicsSheet.HOLD -> HoldMode.entries.map { it.label }
        DynamicsSheet.FALL -> FallType.entries.map { it.label }
        DynamicsSheet.MID -> MidState.entries.map { it.label }
        else -> emptyList()
    }

    /** D1：四维档名合法＋起速无即时档（四维齐本身是结构锁，见 [DynamicsSheet] 构造期校验）。 */
    fun fourDimensions(c: DynamicsCase): DynamicsFinding {
        val rows = c.sheet.ordered()
        val badName = rows.firstOrNull { it.gradeLabel !in legalLabels(it.key) }
        val riseLabel = c.sheet.row(DynamicsSheet.RISE).gradeLabel
        val instant = DynamicsGuard.instantHit(riseLabel)
        return when {
            instant != null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D1_INSTANT,
                    c.roleId + "：起速档里出现不许有的即时说法——起速只有快／中／慢三档，必须经过半硬态",
                )
            badName != null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D1_NAME,
                    c.roleId + "：维度「" + badName.key + "」的档名不属于这一维的档——四维各有各的档名表",
                )
            else ->
                DynamicsFinding(
                    ErectVerdict.PASS, CODE_D1,
                    c.roleId + "：四维齐（" + DynamicsSheet.KEYS.joinToString("、") + "），" +
                        "每维都有档名与依据；起速=" + riseLabel,
                )
        }
    }

    /** D2：三条通道各自出账，不并成一个说法，也不抄同一段依据。 */
    fun driveSeparated(c: DynamicsCase): DynamicsFinding {
        val channels = c.drives.channels()
        val bases = c.drives.bases()
        val merged = DynamicsGuard.mergedDriveHit(c.rawText())
        return when {
            merged != null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D2_MERGED,
                    c.roleId + "：三源被并成一个总说法——判据要求性刺激／反射／时间三条各自出账",
                )
            bases.toSet().size != channels.size ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D2_COPIED,
                    c.roleId + "：三条通道抄了同一段依据，等于没分开评估",
                )
            else ->
                DynamicsFinding(
                    ErectVerdict.PASS, CODE_D2,
                    c.roleId + "：三源分记（" + channels.joinToString("／") + "），各带各的依据",
                )
        }
    }

    /** D3：消退必须可回落——有路径、路径收在疲软上、没有封死的说法。 */
    fun fallbackReachable(c: DynamicsCase): DynamicsFinding {
        val fb = c.fallback
        return when {
            fb == null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D3_MISSING,
                    c.roleId + "：缺回落路径——消退必须有路回到疲软，不许只写怎么起",
                )
            !fb.terminalReachable ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D3_NOT_TERMINAL,
                    c.roleId + "：回落路径没收到疲软上，末站是「" +
                        (fb.stops.lastOrNull()?.label ?: "无") + "」",
                )
            DynamicsGuard.neverFallHit(c.rawText()) != null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D3_SEALED,
                    c.roleId + "：写了封死的说法——判据要求可回落，越写越死不叫档",
                )
            else ->
                DynamicsFinding(
                    ErectVerdict.PASS, CODE_D3,
                    c.roleId + "：回落路径在场且收在疲软上（" + fb.size + " 站）",
                )
        }
    }

    /** D4：两段落必须给「第一段何时算结束」；不是两段落就不许塞。 */
    fun twoStageCriterion(c: DynamicsCase): DynamicsFinding {
        val type = c.sheet.fallTypeOrNull()
        val br = c.twoStage
        return when {
            type == null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D4_UNKNOWN,
                    c.roleId + "：消退档名不在三型里，分不出要不要分段判据",
                )
            type == FallType.TWO_STAGE && br == null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D4_NO_BREAK,
                    c.roleId + "：两段落没给第一段结束判据——只写两段、不说哪里断开，等于没分段",
                )
            type != FallType.TWO_STAGE && br != null ->
                DynamicsFinding(
                    ErectVerdict.DENY, CODE_D4_EXTRA,
                    c.roleId + "：不是两段落却塞了分段判据——两个真相",
                )
            type == FallType.TWO_STAGE ->
                DynamicsFinding(
                    ErectVerdict.PASS, CODE_D4,
                    c.roleId + "：两段落的分段凭据在册（第一段结束＝" + br!!.firstStageEnd.label + "）",
                )
            else ->
                DynamicsFinding(
                    ErectVerdict.PASS, CODE_D4,
                    c.roleId + "：单段落（" + type.label + "），不需要分段凭据，也没塞",
                )
        }
    }

    /** D5（912）：对外只给档——出门文本里没有时长、尺寸、百分比、倍数。 */
    fun gradesOnly(c: DynamicsCase): DynamicsFinding {
        val hit = DynamicsGuard.numericHit(c.outputText())
        return if (hit == null) {
            DynamicsFinding(
                ErectVerdict.PASS, CODE_D5,
                c.roleId + "：只出档名与依据——时长、尺寸、比例口径一概不出门",
            )
        } else {
            DynamicsFinding(
                ErectVerdict.DENY, CODE_D5_NUMERIC,
                c.roleId + "：出门文本里出现数值口径——只给档不给数",
            )
        }
    }

    /** D6：四类反射与频度仍取 926 的账；本单不另立一套（源码门禁另咬）。 */
    fun reflexNotDuplicated(c: DynamicsCase): DynamicsFinding {
        val reused = ReflexKind.COUNT == 4 && FrequencyTier.COUNT == 3
        return if (reused) {
            DynamicsFinding(
                ErectVerdict.PASS, CODE_D6,
                c.roleId + "：反射四类（" + ReflexKind.entries.joinToString("／") { it.label } +
                    "）与频度三档仍取 926 的账，本单只引用不另立",
            )
        } else {
            DynamicsFinding(
                ErectVerdict.DENY, CODE_D6_BROKEN,
                c.roleId + "：926 的四类／频度账被改动，本单引用落空",
            )
        }
    }

    /** D1–D6 全跑，顺序固定，逐字可回放。D7（硬规七）在测试侧源码门禁，不在此列。 */
    fun all(c: DynamicsCase): List<DynamicsFinding> = listOf(
        fourDimensions(c),
        driveSeparated(c),
        fallbackReachable(c),
        twoStageCriterion(c),
        gradesOnly(c),
        reflexNotDuplicated(c),
    )

    fun worst(findings: List<DynamicsFinding>): ErectVerdict =
        findings.fold(ErectVerdict.PASS) { acc, f -> ErectVerdict.worst(acc, f.verdict) }

    fun summary(findings: List<DynamicsFinding>): String {
        val pass = findings.count { it.verdict == ErectVerdict.PASS }
        val hint = findings.count { it.verdict == ErectVerdict.HINT }
        val deny = findings.count { it.verdict == ErectVerdict.DENY }
        return "通过 " + pass + "／提示 " + hint + "／红 " + deny
    }

    /** 一张单的唯一判据出口：汇总＋逐条。出门过闸。 */
    fun sceneLine(c: DynamicsCase): String {
        val findings = all(c)
        val text = summary(findings) + "\n" + findings.joinToString("\n") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        DynamicsGuard.rejectAll(text)
        return text
    }
}
