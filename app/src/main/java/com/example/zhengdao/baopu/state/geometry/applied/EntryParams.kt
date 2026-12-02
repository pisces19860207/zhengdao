// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百七十九批 · 进入可行性判定器：输入、缺参、结论对象。
// 缺参 fail closed：任一必需档缺 ⇒ 该格 ABSENT 并列出缺项，绝不整表跳过、也不拿默认档凑结论。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.geometry.GeometryNotes

/**
 * 伤害指针：若判「不可」必须指向 899 受伤谱（只挂指针，不在这里写伤情）。
 *
 * 899 的正式码（`state/impact/`）尚未落地；现行可编译口径是团队已对账的
 * `state/injury/`（728 受伤谱族，全 internal）。故这里只存稳定代号 `899/<类别>`，
 * 不 import 跨包 internal 类型，也不新造第二套受伤谱。
 */
internal data class HarmRef(val source: String, val category: HarmCategory) {

    init {
        require(source == "899") { "harmRef 必须引 899，收到「$source」" }
    }

    fun line(): String = "$source/${category.label}"
}

/** 伤害类别：只写现象（挤压／摩擦／卡阻／回流受阻／牵拉），不写诊断。 */
internal enum class HarmCategory(val label: String) {
    COMPRESSION("挤压"),
    FRICTION("摩擦"),
    JAM("卡阻"),
    VENOUS("回流受阻"),
    TRACTION("牵拉"),
}

/**
 * 有效截面 D_eff（补四）。[tier] 为 null 表示流质不适用（改判容器）。
 * [how] 必须写「怎么算的」：刚体=D／弹性=拉伸比／折叠=厚度×层数。
 */
internal data class DEff(val tier: Int?, val how: String) {

    init {
        require(how.isNotBlank()) { "D_eff 必须写清怎么算的" }
        require(tier == null || tier >= 0) { "D_eff 档不许为负" }
    }

    fun line(): String = "D_eff=${tier ?: "不适用"}（$how）"
}

/**
 * 一次判定的物理场景（整张网格共享）。各档都可缺；缺了就不许给结论。
 *
 * [thicknessTier] 是折叠算法里的材料厚度档（只给档序，不给长度）。
 * [pose]／[scale] 只服务补六平方立方，不参与 176 格的进入判定。
 */
internal data class EntryScenario(
    val media: MediaKind,
    val form: MaterialForm,
    val behavior: BehaviorKind,
    val compressibility: CompressibilityTier? = null,
    val elasticLimit: ElasticLimitTier? = null,
    val foldability: FoldabilityTier? = null,
    val rebound: ReboundTier? = null,
    val viscosity: ViscosityTier? = null,
    val particle: ParticleTier? = null,
    val expansion: ExpansionTier? = null,
    val bendRadius: BendRadiusTier? = null,
    val channelPath: ChannelPath? = null,
    val erectState: ErectStateTier? = null,
    val thicknessTier: Int = 1,
    val pose: BodyPose = BodyPose.LYING,
    val scale: BodyScale = BodyScale.NORMAL,
    val containerConnected: Boolean = true,
) {

    init {
        require(form.media == media) {
            "材料形态「${form.label}」挂错介质：应为 ${form.media.label}，收到 ${media.label}"
        }
        require(thicknessTier >= 1) { "折叠厚度档至少 1 档" }
    }

    /** 本场景下必需的档；缺哪个列哪个，绝不拿默认档凑数。 */
    val missing: List<String>
        get() = buildList {
            if (channelPath == null) add("通道走向")
            if (erectState == null) add("疲软／勃起态")
            when (form) {
                MaterialForm.ELASTIC_FORM -> if (elasticLimit == null) add("弹性极限")
                MaterialForm.FOLD_FORM -> if (foldability == null) add("可折叠性")
                MaterialForm.FLUID_FORM -> {
                    if (viscosity == null) add("黏度")
                    if (particle == null) add("含固颗粒")
                }
                MaterialForm.RIGID_FORM -> Unit
            }
            if (media == MediaKind.SOFT && expansion == null) add("软预算")
            if (erectState == ErectStateTier.ERECT && bendRadius == null) add("弯曲半径档")
        }

    val complete: Boolean get() = missing.isEmpty()
}

/** 一个格子：部位 × 目标 × 深度。 */
internal data class EntryCell(
    val segment: EntrySegment,
    val target: EntryTarget,
    val depth: EntryDepth,
)

/** 一次判定的输入：共享场景 ＋ 单格。 */
internal data class EntryParams(
    val scenario: EntryScenario,
    val cell: EntryCell,
) {

    val missing: List<String> get() = scenario.missing

    val complete: Boolean get() = missing.isEmpty()

    /** 谁进谁受（派工单 §三：必须写清，不做「互相」的含糊表达）。 */
    fun line(): String = "${cell.segment.label}×${cell.target.label}×${cell.depth.label}"
}

/**
 * 一次判定结论：结论态 ＋ 具体 limitBy ＋ 人话理由 ＋ 伤害指针 ＋ D_eff ＋ 进出两栏。
 *
 * 构造即自证：
 * · 能过不带 limitBy／harmRef；
 * · 判不可（超预算／不可弯／硬限）必须带具体 limitBy 与 harmRef；
 * · 条件不足不带 limitBy／harmRef，且必须列缺项（缺项在 params.missing）；
 * · 给了结论必须有人话理由。
 */
internal data class EntryVerdict(
    val state: EntryState,
    val params: EntryParams,
    val limitBy: LimitBy?,
    val reason: String,
    val harmRef: HarmRef?,
    val dEff: DEff,
    val behavior: BehaviorKind,
    val enterVerdict: EntryState? = null,
    val exitVerdict: EntryState? = null,
    val exitPlan: ExitPlan? = null,
    val note: String = GeometryNotes.NOT_MEASUREMENT,
) {

    init {
        require(state != EntryState.PASS || (limitBy == null && harmRef == null)) {
            "能过不许带 limitBy／harmRef"
        }
        require(
            state == EntryState.PASS || state == EntryState.ABSENT || (limitBy != null && harmRef != null),
        ) { "判不可必须给具体 limitBy 与 harmRef（引 899）" }
        require(state != EntryState.ABSENT || (limitBy == null && harmRef == null)) {
            "条件不足不许给阻断结论"
        }
        require(state == EntryState.ABSENT || reason.isNotBlank()) { "给了结论必须有人话理由" }
        require(exitVerdict == null || enterVerdict != null) { "有取出一栏必先有进入一栏" }
    }

    /** 一行的机读快照：唯一出口在 EntryGuard，本函数只拼本对象。 */
    fun line(): String = buildString {
        append("[进入]").append(state.label).append('|').append(params.line())
        append("|谁进=").append(params.cell.segment.label)
        append("|谁受=").append(params.cell.target.label)
        append("|限=").append(limitBy?.label ?: "无")
        append('|').append(reason)
        append("|害=").append(harmRef?.line() ?: "无")
        append('|').append(dEff.line())
        append("|行为=").append(behavior.label)
        append("|进=").append(enterVerdict?.label ?: "—")
        append("|出=").append(exitVerdict?.label ?: "—")
        if (exitPlan != null) append("|取出计划=").append(exitPlan.label)
    }
}

/**
 * 平方立方结论（补六）：活体站立／行走通常不可能；躺卧可行但须标「非人类设定」。
 */
internal data class ScaleVerdict(
    val feasible: Boolean,
    val limitBy: LimitBy?,
    val note: String,
) {

    init {
        require(feasible || limitBy != null) { "判不可必须给 limitBy" }
        if (!feasible) require(limitBy == LimitBy.SQUARE_CUBE) { "平方立方判不可，limitBy 必须是平方立方" }
    }

    fun line(): String = "尺度律|${if (feasible) "可行" else "不可能"}|限=${limitBy?.label ?: "无"}|$note"
}
