// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零七十二批 · 779 补八：嵌顿动态。**全接 779 既有结构，不新造物理**。
// 只新增本包类型，**不改 779 的 Entry*/LimitBy/EntryState**（R5：六补丁与补七一字不动）。
//
// 五条补丁的档位都收在本文件：
// ① 嵌顿：Transition.FLACCID_TO_ERECT ＋ ExitOutcome.INCARCERATED ＋ IncarcLimit.STATE_TRANSITION；
// ② 青筋显度随回流受阻升档：VeinDim 四维（可见/显度/可推移/搏动）＋ VeinProminenceTier（逐字取 1009）；
// ③ 卡压两侧鼓胀：proximal/distal 各一档、可不对称；皮肤张力 → GlossTier（逐字取 1066 五档）；
// ④ 颜色档：常态/潮红/紫红/紫绀；
// ⑤ 时序档：几分钟/十几分钟/更久（与 779 expectedExitMinutes 同口径）。
package com.example.zhengdao.baopu.state.geometry.applied

/** 口径来源：1072（779 补八）＋ 1009 青筋四维/显度 ＋ 1066 光泽五档 ＋ 779 既有结构。 */
internal const val INCARC_SOURCE: String =
    "派工单-2026-12-02-第一千零七十二批（779 补八：嵌顿动态）＋1009 青筋四维/显度＋1066 光泽五档＋779 既有结构"

/** 口径成形日。 */
internal const val INCARC_AS_OF: String = "2026-12-02"

/** 性质说明：档位与方向模型，不是测量，不宣称医学标准。 */
internal const val INCARC_NOTE: String = "档位与方向模型，非测量值；不宣称医学标准"

/** 状态转变：疲软→勃起是嵌顿的触发条件（①）。 */
internal enum class Transition(val label: String) {
    NONE("无转变"),
    FLACCID_TO_ERECT("疲软→勃起"),
}

/** 回流：通畅／受阻（②③ 的驱动）。 */
internal enum class VenousReturn(val label: String) {
    NORMAL("通畅"),
    OBSTRUCTED("回流受阻"),
}

/**
 * 青筋四维：按派工单口径「可见/显度/可推移/搏动」。
 * 1009 的四维是「可见/触感硬/可推移/搏动」，显度是它的 VeinProminence 形数组；
 * 本单按派工单把显度纳入四维，其余三维与 1009 同名，**不新造第二套维度**。
 */
internal enum class VeinDim(val label: String) {
    VISIBLE("可见"),
    PROMINENCE("显度"),
    MOBILE("可推移"),
    PULSE("搏动"),
}

/** 显度四档：逐字取 1009 `VeinProminence`（不显/微鼓/明显/盘曲）。 */
internal enum class VeinProminenceTier(val level: Int, val label: String) {
    HIDDEN(0, "不显"),
    SLIGHT(1, "微鼓"),
    OBVIOUS(2, "明显"),
    TORTUOUS(3, "盘曲"),
    ;

    companion object {
        const val MAX: Int = 3
    }
}

/** 单侧鼓胀四档：无/微/明显/显著。**体内（近端）与体外（远端）各给一档，可不对称**（③）。 */
internal enum class SwellTier(val level: Int, val label: String) {
    NONE(0, "无"),
    SLIGHT(1, "微"),
    OBVIOUS(2, "明显"),
    MARKED(3, "显著"),
    ;

    companion object {
        const val MAX: Int = 3
    }
}

/** 皮肤张力三档：驱动光泽档（③ 的「张力↑ ⇒ 光泽↑」）。 */
internal enum class TensionTier(val label: String, val level: Int) {
    LOW("低", 0),
    MID("中", 1),
    HIGH("高", 2),
}

/** 光泽五档：逐字取 1066（无光泽/哑光/微光/高光/强反光）。 */
internal enum class GlossTier(val level: Int, val label: String) {
    NONE(0, "无光泽"),
    MATTE(1, "哑光"),
    SHEEN(2, "微光"),
    HIGHLIGHT(3, "高光"),
    MIRROR(4, "强反光"),
    ;

    companion object {
        const val MAX: Int = 4
    }
}

/** 颜色档（新增小轴）：肤色变化，不是色板（④）。 */
internal enum class ColorTier(val level: Int, val label: String) {
    NORMAL(0, "常态"),
    FLUSH(1, "潮红"),
    PURPLE_RED(2, "紫红"),
    CYANOTIC(3, "紫绀"),
    ;

    companion object {
        const val MAX: Int = 3
    }
}

/** 时序档：几分钟/十几分钟/更久（与 779 `expectedExitMinutes` 同口径，⑤）。 */
internal enum class TimingTier(val label: String) {
    MINUTES("几分钟"),
    TEENS("十几分钟"),
    LONGER("更久"),
}

/** 补八专用 limitBy：状态转变。**不新增到 779 的 `LimitBy`**，避免改 779（R5）。 */
internal enum class IncarcLimit(val label: String) {
    STATE_TRANSITION("状态转变"),
}

/** 取出结论：可取／不可取（嵌顿）／不可取（用户自行处理）。 */
internal enum class ExitOutcome(val label: String) {
    RECOVERABLE("可取"),
    INCARCERATED("不可取（嵌顿）"),
    USER_HANDLES("不可取（用户自行处理）"),
}

/** 明细严重度：过／提示／红。 */
internal enum class IncarcFindingState(val label: String) {
    PASS("通过"),
    HINT("提示"),
    RED("红"),
}

/** 一条明细：状态 ＋ 稳定代号 ＋ 人话细节。 */
internal data class IncarcFinding(
    val state: IncarcFindingState,
    val code: String,
    val detail: String,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(detail.isNotBlank()) { "结论缺理由：$code" }
    }

    fun line(): String = "${state.label}|$code|$detail"
}

/** 青筋读数：四维档（各 0–2）＋显度档。四维必须齐（引 1009 S1 的全维口径）。 */
internal data class VeinState(
    val dims: Map<VeinDim, Int>,
    val prominence: VeinProminenceTier,
) {
    init {
        require(dims.keys == VeinDim.entries.toSet()) { "青筋四维必须齐：可见／显度／可推移／搏动" }
        require(dims.values.all { it in 0..2 }) { "四维各 0–2（引 1009），越界即红" }
    }

    fun level(dim: VeinDim): Int = dims.getValue(dim)
}

/**
 * 四体征读数（②③④⑤ 的落点）。
 *
 * [balanceBasis] 是「两侧判成对称」的依据；null／空＝无依据——
 * 卡压两侧（体内/体外）本就不同，写成对称又不给依据即红（夹具 F3）。
 */
internal data class IncarcSigns(
    val vein: VeinState,
    val proximalSwell: SwellTier,
    val distalSwell: SwellTier,
    val balanceBasis: String?,
    val skinTension: TensionTier,
    val gloss: GlossTier,
    val color: ColorTier,
    val timing: TimingTier?,
) {
    /** 取两侧较大的鼓胀档（颜色/水肿联动看这一档）。 */
    val maxSwell: SwellTier
        get() = if (proximalSwell.level >= distalSwell.level) proximalSwell else distalSwell

    /** 是否声称两侧对称。 */
    val twoSidesSame: Boolean get() = proximalSwell == distalSwell

    /** 对称是否有依据。 */
    val hasBalanceBasis: Boolean get() = !balanceBasis.isNullOrBlank()
}

/** 一次嵌顿判定：779 的 [EntryParams] ＋ 补八四体征（不新造物理，只接 779 的输入）。 */
internal data class IncarcerationInput(
    val base: EntryParams,
    val insertedWhileFlaccid: Boolean,
    val transition: Transition,
    val venousReturn: VenousReturn,
    val signs: IncarcSigns,
)

/**
 * 嵌顿结论：779 基线 ＋ 翻转后的取出结论 ＋ 具体 limitBy ＋ 四体征联动明细。
 *
 * 构造即自证：
 * · 嵌顿 ⇒ 出必为「不可取（嵌顿）」且 limitBy=状态转变；
 * · 非嵌顿 ⇒ 不挂状态转变 limit；
 * · 判不可必须给具体 limitBy（不写「综合」）。
 */
internal data class IncarcerationVerdict(
    val input: IncarcerationInput,
    val base: EntryVerdict,
    val incarcerated: Boolean,
    val exitOutcome: ExitOutcome,
    val incarcLimit: IncarcLimit?,
    val findings: List<IncarcFinding>,
    val note: String = INCARC_NOTE,
) {
    init {
        require(incarcerated == (exitOutcome == ExitOutcome.INCARCERATED)) {
            "嵌顿与「不可取（嵌顿）」必须同真同假"
        }
        require((incarcLimit == IncarcLimit.STATE_TRANSITION) == incarcerated) {
            "嵌顿才挂状态转变 limit；非嵌顿不许挂"
        }
    }

    /** 所有红灯明细。 */
    fun redFindings(): List<IncarcFinding> = findings.filter { it.state == IncarcFindingState.RED }

    /** 一行的机读快照：唯一出口在 [IncarcerationGuard]，本函数只拼本对象。 */
    fun line(): String = buildString {
        append("[嵌顿]").append(if (incarcerated) "是" else "否")
        append("|基线=").append(base.state.label)
        append("|谁进=").append(input.base.cell.segment.label)
        append("|谁受=").append(input.base.cell.target.label)
        append("|出=").append(exitOutcome.label)
        append("|限=").append(incarcLimit?.label ?: "无")
        append("|青筋=").append(input.signs.vein.prominence.label)
        append("|鼓胀=").append(input.signs.proximalSwell.label).append('/').append(input.signs.distalSwell.label)
        append("|颜色=").append(input.signs.color.label)
        append("|时序=").append(input.signs.timing?.label ?: "—")
        append("|光泽=").append(input.signs.gloss.label)
    }
}

/**
 * 档表自检：四维/显度/鼓胀/颜色/光泽/时序的档数与 1009/1066 对齐。
 * 表坏了单测先红，不在判定里静默降级。
 */
internal object IncarcerationTables {

    init {
        require(VeinDim.entries.size == 4) { "青筋四维必须齐，实得 ${VeinDim.entries.size}" }
        require(VeinProminenceTier.entries.size == 4) { "显度四档（取 1009），实得 ${VeinProminenceTier.entries.size}" }
        require(SwellTier.entries.size == 4) { "鼓胀四档，实得 ${SwellTier.entries.size}" }
        require(ColorTier.entries.size == 4) { "颜色四档，实得 ${ColorTier.entries.size}" }
        require(GlossTier.entries.size == 5) { "光泽五档（取 1066），实得 ${GlossTier.entries.size}" }
        require(TimingTier.entries.size == 3) { "时序三档，实得 ${TimingTier.entries.size}" }
        require(GlossTier.entries.map { it.level } == GlossTier.entries.indices.toList()) {
            "光泽档序必须连续（0–${GlossTier.MAX}），否则「张力↑⇒光泽↑」没法比"
        }
        require(VeinProminenceTier.entries.map { it.level } == VeinProminenceTier.entries.indices.toList()) {
            "显度档序必须连续（0–${VeinProminenceTier.MAX}）"
        }
        require(SwellTier.entries.map { it.level } == SwellTier.entries.indices.toList()) {
            "鼓胀档序必须连续（0–${SwellTier.MAX}）"
        }
        require(ColorTier.entries.map { it.level } == ColorTier.entries.indices.toList()) {
            "颜色档序必须连续（0–${ColorTier.MAX}）"
        }
    }
}
