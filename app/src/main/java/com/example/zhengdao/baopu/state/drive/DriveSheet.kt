// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 唯一出口：DriveView 只读快照＋DriveCase 渲染行。
// 所有出门文本都过 805 三道闸（量/诊断/绝色）＋本包自有闸（DriveGuard.rejectCommon）。
// 真源：DRIVE_READ（WorldModel.drive() 与 SimStep.driveView() 读的都是这一份）。
package com.example.zhengdao.baopu.state.drive

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 性欲档一行（0–4）：档序号＋档名＋档说明（次数/周只作档说明）。 */
internal data class DriveTierRow(val level: Int, val label: String, val hint: String)

/** compulsivity 一行（0–3）：档序号＋档名＋是否必须给代价。 */
internal data class CompulsivityViewRow(val level: Int, val label: String, val requiresCost: Boolean)

/** 性欲与梦遗的只读门面快照（不可变、无状态、可安全共享引用）。 */
internal data class DriveView(
    val tiers: List<DriveTierRow>,
    val vars: List<String>,
    val drivers: List<DriveDriver>,
    val compulsivity: List<CompulsivityViewRow>,
    val costs: List<String>,
    val nocturnalFreqs: List<String>,
    val triggers: List<TriggerSpec>,
    val seepTriggers: List<SeepTriggerSpec>,
    val involuntary: List<InvoluntarySpec>,
    val termLayer: String,
    val source: String,
)

/** 唯一只读快照（门面与推演读同一份引用）。 */
internal val DRIVE_READ: DriveView = DriveView(
    tiers = DriveTier.entries.map { DriveTierRow(it.level, it.label, it.hint) },
    vars = DriveVar.entries.map { it.label },
    drivers = DRIVERS,
    compulsivity = CompulsivityTier.entries.map { CompulsivityViewRow(it.level, it.label, it.requiresCost) },
    costs = CompulsivityCost.entries.map { it.label },
    nocturnalFreqs = NocturnalFreq.entries.map { it.label },
    triggers = NOCTURNAL_TRIGGER_SPECS,
    seepTriggers = SEEP_TRIGGER_SPECS,
    involuntary = INVOLUNTARY_SPECS,
    termLayer = TERM_LAYER_CSBD,
    source = DRIVE_SOURCE,
)

/** 出口行渲染器。纯函数，无 IO、无随机、无时钟。 */
internal object DriveSheet {

    /** 出门过闸：805 三道＋本包通用红线。 */
    fun outputGate(text: String) {
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        DriveGuard.rejectCommon(text)
    }

    /** 取某型的规格（四型单一真相）。 */
    fun specOf(kind: InvoluntaryKind): InvoluntarySpec =
        INVOLUNTARY_SPECS.firstOrNull { it.kind == kind }
            ?: throw IllegalStateException("非自愿排出规格缺型：$kind")

    /** 非自愿排出行：四型按型出各自字段（梦遗／渗漏／射精后尿／逆行），不混。 */
    fun involuntaryLine(c: DriveCase): String {
        val spec = specOf(c.involuntaryKind)
        val base = "非自愿排出=" + spec.kind.label + "｜" + spec.setting + "｜" + spec.mechanism +
            "｜量档规则=" + spec.amountRule + "｜证据=" + spec.evidence.symbol + "｜" + spec.note
        val extra = when (c.involuntaryKind) {
            InvoluntaryKind.NOCTURNAL ->
                "｜梦遗量档=" + c.nocturnalAmount.label + "｜刚排出后短期窗=" + yesNo(c.emittedWithin24h)
            InvoluntaryKind.UNCONSCIOUS_SEEP ->
                "｜渗漏量档=" + (c.seepAmount?.label ?: "未记") + "｜渗漏触发=" + c.seepTriggerLabels()
            InvoluntaryKind.POST_EJAC_URINE ->
                "｜尿混浊=" + yesNo(c.turbidUrine)
            InvoluntaryKind.RETROGRADE ->
                "｜这次射出的少=" + yesNo(c.reducedEmission) + "｜随后尿混浊=" + yesNo(c.turbidUrine) +
                    "｜可观察事实=" + spec.observable
        }
        return base + extra
    }

    /** 完整渲染：读数行＋想做/能做＋非自愿排出行＋术语层＋逐条判据＋结论。 */
    fun render(c: DriveCase): String {
        val findings = DriveChecks.findings(c)
        val band = DriveChecks.desireAbility(c.libidoTier, c.refractory)
        val head = buildList {
            add("性欲档：" + c.gradesLine())
            add("想做/能做=" + band.label + "（libidoTier=" + c.libidoTier.label + " × 不应期=" + c.refractory.label + "）")
            add(involuntaryLine(c))
            add("术语层：" + TERM_LAYER_CSBD)
            if (c.narrative.isNotBlank()) add("叙述：" + c.narrative)
        }
        val lines = head + findings.map { it.line() } + ("结论：" + DriveChecks.worst(findings).label)
        val text = lines.joinToString("\n")
        outputGate(text)
        return text
    }

    private fun yesNo(value: Boolean): String = if (value) "是" else "否"
}