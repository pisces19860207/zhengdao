// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十一批 · 唯一出口：只读视图（给门面/推演引擎）＋叙述渲染（过 805 三闸）。
// 出口逐字取用冻结表，不自己拼结论、不算次数、不写医学/建议/人格评价。
package com.example.zhengdao.baopu.state.activity

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 只读视图：门面与推演引擎取判定表用，字段全是不可变表快照，不重算、不造次数。 */
internal data class ActivityView(
    val grades: List<String>,
    val window: String,
    val derivations: List<Derivation>,
    val subzones: List<SubzoneRow>,
    val scrotum: SubzoneRow,
    val source: String,
)

/**
 * 唯一只读出口背后的表快照：单例，三处（表／SimStep／门面）取同一份引用。
 * 真读本包冻结表，不自己拼方向、不写任何次数或建议。
 */
internal val ACTIVITY_READ: ActivityView = ActivityView(
    grades = ActivityFreq.entries.map { it.label },
    window = ACTIVITY_WINDOW,
    derivations = DERIVATIONS,
    subzones = SUBZONE_ROWS,
    scrotum = SCROTUM_ROW,
    source = ACTIVITY_SOURCE_DOC,
)

/** 一例输出：claim（用户原话叙述）只入 rawText，不进 outputText。 */
internal data class ActivityCaseRender(
    val freq: ActivityFreq,
    val claim: String,
)

internal object ActivitySheet {

    /** 渲染：档位行＋派生方向行＋子区行，逐行过 805 三闸。 */
    fun render(c: ActivityCaseRender): String {
        val lines = mutableListOf<String>()
        lines += "活动频率档=" + c.freq.label + "（观察窗" + ACTIVITY_WINDOW + "；只给档不给次数）"
        DERIVATIONS.forEach { d ->
            lines += d.key + "｜方向=" + d.direction.label + "｜依据=" + d.basis
        }
        SUBZONE_ROWS.forEach { r ->
            lines += r.code + "[" + r.family.label + "]｜变化档=" + r.changeTier + "｜" + r.mark + "｜依据=" + r.basis
        }
        lines += "阴囊[弱相关]｜" + SCROTUM_ROW.mark + "｜依据=" + SCROTUM_ROW.basis
        val text = lines.joinToString("\n")
        outputGate(text)
        return text
    }

    /** claim 原样回显（可能含用户叙述），与经闸的输出分列。 */
    fun rawText(c: ActivityCaseRender): String = c.claim

    /** 出口侧三闸＋本包纪律：过 805 计量/诊断/色号，再挡次数/医学/建议/人格/联动错写。 */
    fun outputGate(text: String) {
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        require(ActivityChecks.freqCountHits(text).isEmpty()) { "给档不给次数" }
        require(ActivityChecks.moralizeHits(text).isEmpty()) { "禁刻板单调评价" }
        require(ActivityChecks.medicalHits(text).isEmpty()) { "不做医学" }
        require(ActivityChecks.adviceHits(text).isEmpty()) { "不给行为建议" }
        require(ActivityChecks.personalityHits(text).isEmpty()) { "不评关系人格" }
        require(ActivityChecks.libidoCoupleHits(text).isEmpty()) { "与907分离" }
        require(ActivityChecks.scrotumWeak(text)) { "阴囊弱相关" }
    }

    /** 一条行级结论（供 wire 只读出口使用）：档名＋分区现象，仅供 show，不推断。 */
    fun line(freq: ActivityFreq, code: String): String {
        val r = SUBZONE_ROWS.firstOrNull { it.code == code }
            ?: throw IllegalArgumentException("子区 code 不在册：$code")
        return freq.label + "｜" + r.code + "｜" + r.mark
    }
}
