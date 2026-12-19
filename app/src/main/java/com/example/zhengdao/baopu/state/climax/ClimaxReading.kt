// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 读数与输出层：三因子输入、依据链、三态判定与固定标注。
//
// 情境里的疲劳档直接引用 658 的 [Fatigue] 枚举，不重造第二套疲劳档；
// 排出形态与触发分类直接引用 735 的 [ExpulsionKind]／[TriggerClass]，不重定义两型与三分类。
// 781 未合：只写 absent(pending:781)，不在本包自算愉悦（pleasure）。
package com.example.zhengdao.baopu.state.climax

import com.example.zhengdao.baopu.state.physiology.Fatigue
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.TriggerClass

/** ③ 情境调制五维：心理在场／关系信任／疲劳档（658）／分心紧张／是否被迫。五维全给才算齐。 */
internal data class ClimaxContext(
    val presence: MentalPresence,
    val trust: RelationTrust,
    val fatigue: Fatigue,
    val distraction: DistractionTension,
    val coercion: Coercion,
) {
    /** 疲劳档直接按 658 枚举取值，不自造疲劳档。 */
    fun fatigueWeight(): Int = when (fatigue) {
        Fatigue.AWAKE -> 0
        Fatigue.LIGHT -> -1
        Fatigue.MID -> -2
        Fatigue.EXHAUSTED -> -3
    }

    /** 五维调制倾向合计（档序权重，不是概率）。 */
    fun modulation(): Int =
        presence.weight + trust.weight + fatigueWeight() + distraction.weight + coercion.weight

    fun line(): String =
        "心理在场=${presence.label}／关系信任=${trust.label}／疲劳档(658)=${fatigue.label}" +
            "／分心紧张=${distraction.label}／是否被迫=${coercion.label}"

    companion object {
        const val DIMENSIONS = 5
    }
}

/**
 * 一张判定单的输入。
 *
 * [ejacVariance]／[preferenceFit]／[context] 三因子缺一即拒绝出结论；
 * [expulsionKind]／[triggerClass] 是 735 的只读引用；[accumulationIntensity] 是 734 的强度档 0..5；
 * [sceneVarianceOverride] 只用于拦截「单场改写个体差异档」的坏输入（非空且与基线不同 ⇒ 红）；
 * [claim] 是作者/上下文文本，只进判据扫描，不进三态计算。
 */
internal data class ClimaxCase(
    val roleId: String,
    val ejacVariance: EjacVariance?,
    val preferenceFit: PreferenceFit?,
    val context: ClimaxContext?,
    val expulsionKind: ExpulsionKind? = null,
    val triggerClass: TriggerClass? = null,
    val accumulationIntensity: Int? = null,
    val sceneVarianceOverride: EjacVariance? = null,
    val claim: String = "",
) {
    fun rawText(): String = listOf(roleId, claim).joinToString(" ").trim()
}

/** 一条依据：来源必在 735／734／781／658 内，文本必须非空。 */
internal data class EvidenceItem(val source: EvidenceSource, val text: String) {
    fun line(index: Int): String = "$index. [${source.batch}] $text"
}

/** 三态判定结果：状态＋三因子＋依据链（≥2 条）。输出只经 [render] 一个口。 */
internal data class ClimaxVerdict(
    val roleId: String,
    val state: ClimaxTriState,
    val variance: EjacVariance,
    val preferenceFit: PreferenceFit,
    val context: ClimaxContext,
    val evidence: List<EvidenceItem>,
) {
    private fun prefText(): String {
        val sign = if (preferenceFit.level > 0) "+${preferenceFit.level}" else "${preferenceFit.level}"
        return "$sign ${preferenceFit.label}"
    }

    private fun priorityNote(): String = when (variance) {
        EjacVariance.EARLY -> "规则不能把「早」判成 unlikely"
        EjacVariance.MID -> "按三因子与 734 积累合看落档"
        EjacVariance.LATE -> "规则不能把「晚」判成 likely"
        EjacVariance.DIFFICULT -> "规则不能把「难」判成 likely"
    }

    fun buildText(): String {
        val sb = StringBuilder()
        sb.append("高潮与射出判定")
        if (roleId.isNotBlank()) sb.append("（").append(roleId).append("）")
        sb.append("：").append(state.id).append("（").append(state.label).append("）｜")
        sb.append(CLIMAX_ANNOTATION)
        sb.append("\n三因子：① 个体差异=").append(variance.label).append("（单场不可改）")
        sb.append("｜② 偏好匹配=").append(prefText())
        sb.append("（长期倾向，与愉悦分列；781=").append(PENDING_781).append("）")
        sb.append("｜③ 情境=").append(context.line())
        sb.append("\n判定口径：三因子＋734 积累合看；个体差异（").append(variance.label).append("）优先于规则（")
        sb.append(priorityNote()).append("）")
        sb.append("\n依据链（").append(evidence.size).append(" 条）：")
        evidence.forEachIndexed { index, item -> sb.append("\n  ").append(item.line(index + 1)) }
        sb.append("\n引用件：").append(ClimaxPieces.line())
        sb.append("\n边界：").append(CLIMAX_DISCLAIMER).append("；不预测时间与次数；不写行为指导；不写伤情（归 748）")
        return sb.toString()
    }

    /** 唯一出口：出口前过本包自有闸；命中即抛（fail-closed，绝不悄悄放行）。 */
    fun render(): String {
        val text = buildText()
        ClimaxGuard.outputHit(text)?.let { throw IllegalStateException("784 输出闸命中：$it") }
        return text
    }
}

/** 判定出口两态：给出三态判定，或带理由拒绝（缺因子／坏输入不悄悄出结论）。 */
internal sealed class ClimaxOutcome {
    data class Judged(val verdict: ClimaxVerdict) : ClimaxOutcome()
    data class Rejected(val reason: String) : ClimaxOutcome()
}

/** 引用件在场清单：present 或 absent(pending:<号>)；未合件不许自算。 */
internal object ClimaxPieces {
    val ALL: List<PieceStatus> = listOf(
        PieceStatus("735", "present", REF_735),
        PieceStatus("734", "present", REF_734),
        PieceStatus("781", PENDING_781, REF_781),
        PieceStatus("658", "present", REF_658),
        PieceStatus("810", "present", REF_810),
        PieceStatus("926", "present", REF_926),
        PieceStatus("957", PENDING_957, REF_957),
        PieceStatus("1022", "present", REF_1022),
        PieceStatus("748", PENDING_748, REF_748),
    )

    fun line(): String = ALL.joinToString("｜") { it.cell() }

    fun statusOf(batch: String): String? = ALL.firstOrNull { it.batch == batch }?.status
}