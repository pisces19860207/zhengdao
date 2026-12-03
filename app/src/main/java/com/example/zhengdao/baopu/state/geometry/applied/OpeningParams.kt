// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百四十二批 · 孔位约束：输入、缺参、三态与结论对象。
// 三个参数都可缺；缺了就只报「条件不足」并列出缺哪几项，绝不拿默认档凑一个结论。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.geometry.GeometryNotes

/** 一次孔位判定的输入。三个参数都可缺——缺了就不许给结论（R6）。 */
internal data class OpeningParams(
    val centerHeight: CenterHeightTier?,
    val innerDiameter: ApertureTier?,
    val wallThickness: WallTier?,
) {
    /** 缺参名，按固定次序；缺哪个列哪个，绝不拿默认档凑数。 */
    val missing: List<String>
        get() = buildList {
            if (centerHeight == null) add("孔心高度")
            if (innerDiameter == null) add("内径")
            if (wallThickness == null) add("壁厚")
        }

    /** 三参数齐备才允许进入通过判定。 */
    val complete: Boolean get() = missing.isEmpty()

    /** 稳定写法：三档各一格，缺的写「缺」。 */
    fun line(): String = "孔心${centerHeight?.label ?: "缺"}／内径${innerDiameter?.label ?: "缺"}／" +
        "壁厚${wallThickness?.label ?: "缺"}"
}

/** 三态：能过 / 不能过（带阻断条件）/ 条件不足（带缺参清单）。 */
internal enum class OpeningState(val label: String) {
    PASS("能过"),
    BLOCKED("不能过"),
    ABSENT("条件不足"),
}

/** 阻断条件（只在 BLOCKED 出现，逐条可判）。 */
internal enum class BlockReason(val label: String) {
    HEIGHT_UNREACHABLE("孔心高于这档站位可达高度"),
    APERTURE_TOO_NARROW("壁厚侵蚀后有效内径小于这档站位的宽度需求"),
}

/**
 * 一次判定结论：三态 + 阻断条件/缺参 + 参与判定的输入快照。
 *
 * 构造即自证三态自洽：能过不带阻断、不能必给阻断、条件不足必列缺参且不给阻断。
 * 给了结论就必须算出过有效内径——壁厚不许在结论里「收了不用」。
 *
 * C7（第一千零九十七批）·范围限缩四问，结论对象自己答得出来：
 * ① 覆盖哪些目标域＝[scopeCovered]；② 是否缩小了范围＝[scopeNarrowed]；
 * ③ 缩小后停在哪＝[scopeCovered]，掉了哪些＝[scopeDropped]；④ 为什么缩＝[scopeLimitedReason]。
 */
internal data class OpeningVerdict(
    val state: OpeningState,
    val params: OpeningParams,
    val stance: Stance,
    val blockers: List<BlockReason>,
    val missing: List<String>,
    val effectiveDiameter: Int?,
    val note: String = GeometryNotes.NOT_MEASUREMENT,
    val scopeCovered: List<String> = emptyList(),
    val scopeDropped: List<String> = emptyList(),
    val scopeLimitedReason: String = "",
) {
    /** ② 是否缩小了范围：掉过域就算缩；没掉就是全量判完。 */
    val scopeNarrowed: Boolean get() = scopeDropped.isNotEmpty()

    init {
        require(blockers == blockers.distinct().sortedBy { it.ordinal }) { "阻断条件须去重且按固定次序" }
        require(state != OpeningState.PASS || blockers.isEmpty()) { "能过不许带阻断条件" }
        require(state != OpeningState.BLOCKED || blockers.isNotEmpty()) { "不能过必须给阻断条件" }
        require(state != OpeningState.ABSENT || (missing.isNotEmpty() && blockers.isEmpty())) {
            "条件不足必须列缺参，且不许给阻断结论"
        }
        require(state == OpeningState.ABSENT || missing.isEmpty()) { "参数齐了不许报缺参" }
        require(state == OpeningState.ABSENT || effectiveDiameter != null) {
            "给了结论就必须算过有效内径（壁厚参与），不许静默忽略"
        }
        require(scopeDropped.none { it in scopeCovered }) { "限缩掉的域不许同时算覆盖：$scopeDropped" }
        require(scopeNarrowed == scopeLimitedReason.isNotBlank()) { "限缩必须给原因；没限缩不许写原因（C7）" }
    }

    /** 一行的机读快照（只含档名、三态与文案，用于两跑逐字比对）。 */
    fun line(): String = buildString {
        append("[孔位]").append(state.label).append('|').append(params.line())
        append('|').append(stance.label)
        if (blockers.isNotEmpty()) append("|阻断=").append(blockers.joinToString("、") { it.label })
        if (missing.isNotEmpty()) append("|缺=").append(missing.joinToString("、"))
    }
}
