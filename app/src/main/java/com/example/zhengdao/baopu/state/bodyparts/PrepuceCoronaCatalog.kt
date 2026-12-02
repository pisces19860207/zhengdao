// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零八批 · 唯一真相表：七维＋三维的档名表、覆盖四档对 804 六档的投影、四类误写规则。
//
// 三张表各自有构造即校验的规模锁（表坏了不该等到判据才发现）：
// · [TIERS] 七维共二十一档、[CORONA_TIERS] 三维共九档，档名与枚举声明逐字对齐，缺一维起不来（S1）；
// · [COVERAGE_VIEW] 是 804／831 [AreaLevel] 六档到覆盖四档的**多对一投影**：
//   六档档档恰好落进一档（不许漏、不许重）——这就是「不自造第二张包皮表」的机器落点（S6）；
// · [MISFITS] 四类误写，一类一条，少一类起不来（S4）。
//
// 依据一律「引上位出处」而不是自己再讲一遍道理：覆盖引 804／831，长度与口引 806，
// 回缩引 804，冠沟引 669 与 804 子区。凡本仓此前确实没有档的（系带形态／内板露出／瘢痕位置），
// 逐行标 ○ 本项目约定，不冒充实测。
//
// 顶层声明一律 internal，公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import com.example.zhengdao.baopu.state.prepuce.RetractState
import com.example.zhengdao.baopu.state.surfaceflow.PrepuceLength
import com.example.zhengdao.baopu.state.surfaceflow.PrepuceTissue

/**
 * 四类误写（763 §三，收编 762 的 669 误写补丁）。
 *
 * [zoneId] 指 669 的区，误写报账要指名区；[why] 是判定理由，只讲结构关系，不下医学结论。
 */
internal enum class MisfitKind(
    val code: String,
    val label: String,
    val zoneId: String,
    val why: String,
) {
    SWAP(
        "PC-MISFIT-SWAP",
        "冠沟颠倒",
        "corona/sulcus",
        "冠在前、沟在后，冠宽而凸、沟窄而凹；把两区的位置或凹凸对调，就是把两个子区换了位",
    ),
    SECOND_GLANS(
        "PC-MISFIT-SECOND-GLANS",
        "冠写成第二层龟头",
        "corona",
        "冠是龟头近端的一圈隆起，本来就长在龟头上，不是另加的一层龟头",
    ),
    JOINT(
        "PC-MISFIT-JOINT",
        "冠沟写成关节",
        "sulcus",
        "冠状沟是环形凹陷，没有骨与关节面，写成关节就是换了结构类别",
    ),
    PAPULE(
        "PC-MISFIT-PAPULE",
        "丘疹当结构",
        "corona",
        "冠旁的丘疹是表面颗粒，可长在冠上，但不是冠或沟本身",
    ),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 一条误写规则。两种形态二选一：
 * · [phrases]：任一说法出现即命中（用于位置／凹凸这类固定搭配）；
 * · [groups]：每组各取一个都出现才算命中（用于「丘疹＋冠／沟＋判断词」这种组合）。
 *
 * [negations] 非空时，文里出现任一否定说法就整条不命中——「沟不是关节」是**正确**说法，
 * 不能被同一条规则咬住（这条不是客气话：没有它，规则会把辟谣句判红）。
 *
 * 匹配前统一做 [normalize]：删空白与「的」，这样「冠状沟在冠的前面」与「沟在冠前」同一条能咬住。
 */
internal data class MisfitRule(
    val kind: MisfitKind,
    val phrases: List<String> = emptyList(),
    val groups: List<List<String>> = emptyList(),
    val negations: List<String> = emptyList(),
) {
    init {
        require(phrases.isNotEmpty() != groups.isNotEmpty()) {
            "误写规则 " + kind.code + " 只能选一种形态：固定说法或组合"
        }
        require(phrases.all { it.isNotBlank() } && groups.flatten().all { it.isNotBlank() }) {
            "误写规则 " + kind.code + " 有空词条"
        }
        require(groups.all { it.isNotEmpty() }) { "误写规则 " + kind.code + " 有空组" }
    }

    /** 命中与否（输入已 [normalize]）。 */
    fun matches(normalized: String): Boolean {
        if (negations.any { normalized.contains(it) }) return false
        if (phrases.isNotEmpty()) return phrases.any { normalized.contains(it) }
        return groups.all { group -> group.any { normalized.contains(it) } }
    }

    companion object {
        /** 删空白与「的」；只做这一种归一，不改字面。 */
        fun normalize(text: String): String =
            text.filterNot { it.isWhitespace() || it == '的' }
    }
}

internal object PrepuceCoronaCatalog {

    const val TIER_TABLE_REJECT: String = "七维必须维维档名齐、档数与声明一致，缺一维或错一档就起不来"
    const val CORONA_TABLE_REJECT: String = "冠与冠沟三维必须维维档名齐，缺一维就起不来"
    const val COVERAGE_VIEW_REJECT: String =
        "覆盖四档必须是 804／831 六档的投影：六档档档恰好落进一档，不许漏也不许重"
    const val ORIFICE_VIEW_REJECT: String = "包皮口三档与 806 的组织三档必须一一对应，改单边就起不来"
    const val RETRACT_VIEW_REJECT: String = "回缩三档与 804 的回缩三档必须一一对应，改单边就起不来"
    const val MISFIT_TABLE_REJECT: String = "四类误写必须一类一条，少一类就是漏了一类"
    const val DEFAULT_REJECT: String = "默认三件必须落在各自的档表里"

    /**
     * 覆盖四档 ← 804／831 六档。**多对一**：
     * · 完全覆盖 ← 完全覆盖；
     * · 半覆盖   ← 几乎全部、过半；
     * · 部分回卷 ← 仅冠（皮已回卷一段，只剩冠还盖着）；
     * · 退至冠后 ← 退至冠后、完全露出（皮已在冠后，露到头就是完全露出）。
     */
    private val COVERAGE_VIEW_SOURCE: Map<CoverageTier, List<AreaLevel>> = mapOf(
        CoverageTier.FULL_COVER to listOf(AreaLevel.FULL_COVER),
        CoverageTier.HALF_COVER to listOf(AreaLevel.ALMOST_ALL, AreaLevel.OVER_HALF),
        CoverageTier.PARTIAL_ROLL to listOf(AreaLevel.CORONA_ONLY),
        CoverageTier.BEHIND_CORONA to listOf(AreaLevel.RETRACTED_BEHIND_CORONA, AreaLevel.FULLY_EXPOSED),
    )

    /**
     * 七维档名表。长度直接取 806 的 [PrepuceLength]（短／中／长），
     * 其余六维取本单枚举；环切两档的档名与 [CircState] 两个分支逐字对齐。
     */
    private val TIER_SOURCE: Map<PrepuceAxis, List<String>> = mapOf(
        PrepuceAxis.COVERAGE to CoverageTier.entries.map { it.label },
        PrepuceAxis.LENGTH to PrepuceLength.entries.map { it.label },
        PrepuceAxis.ORIFICE to OrificeTier.entries.map { it.label },
        PrepuceAxis.RETRACTABILITY to RetractTier.entries.map { it.label },
        PrepuceAxis.FRENULUM to FrenulumTier.entries.map { it.label },
        PrepuceAxis.INNER_SKIN to InnerSkinTier.entries.map { it.label },
        PrepuceAxis.CIRC_STATE to listOf(CircState.Intact.label, CIRCUMCISED_LABEL),
    )

    /** 三维档名表。 */
    private val CORONA_TIER_SOURCE: Map<CoronaAxis, List<String>> = mapOf(
        CoronaAxis.CORONA_SHAPE to CoronaShapeTier.entries.map { it.label },
        CoronaAxis.SULCUS_DEPTH to SulcusDepthTier.entries.map { it.label },
        CoronaAxis.SULCUS_COVERAGE to SulcusCoverageTier.entries.map { it.label },
    )

    /**
     * 四类误写（一类一条）。
     *
     * 冠沟颠倒用固定说法：位置两种（沟在冠前／冠在沟后）＋凹凸两种（冠凹／沟凸）。
     * 都是 669 明写在 `corona`／`sulcus` 的 `common_errors` 里的那几种，不外加解释。
     */
    private val MISFIT_SOURCE: List<MisfitRule> = listOf(
        MisfitRule(
            MisfitKind.SWAP,
            phrases = listOf(
                "沟在冠前", "冠状沟在冠前", "沟位于冠前", "沟比冠靠前",
                "冠在沟后", "冠位于沟后", "冠比沟靠后",
                "冠是凹", "冠呈凹", "冠为凹", "沟是凸", "沟呈凸", "沟为凸",
            ),
        ),
        MisfitRule(
            MisfitKind.SECOND_GLANS,
            phrases = listOf("第二层龟头", "第二龟头", "第二个龟头", "两层龟头"),
        ),
        MisfitRule(
            MisfitKind.JOINT,
            groups = listOf(listOf("关节"), listOf("冠", "沟")),
            negations = listOf("不是", "并非", "不属于", "没有"),
        ),
        MisfitRule(
            MisfitKind.PAPULE,
            groups = listOf(
                listOf("丘疹", "珍珠疹"),
                listOf("冠", "沟"),
                listOf("是", "构成", "属于", "算", "组成", "结构", "长成"),
            ),
            negations = listOf("不是", "并非", "不属于", "不算"),
        ),
    )

    init {
        require(TIER_SOURCE.keys == PrepuceAxis.entries.toSet()) { TIER_TABLE_REJECT }
        PrepuceAxis.entries.forEach { axis ->
            val labels = TIER_SOURCE.getValue(axis)
            require(labels.size == axis.tierCount) {
                TIER_TABLE_REJECT + "（" + axis.label + " 应为 " + axis.tierCount + " 档）"
            }
            require(labels.all { it.isNotBlank() } && labels.toSet().size == labels.size) {
                TIER_TABLE_REJECT + "（" + axis.label + " 档名空或重复）"
            }
        }
        require(TIER_SOURCE.getValue(PrepuceAxis.CIRC_STATE).last() == CIRCUMCISED_LABEL) {
            TIER_TABLE_REJECT
        }
        require(CORONA_TIER_SOURCE.keys == CoronaAxis.entries.toSet()) { CORONA_TABLE_REJECT }
        CoronaAxis.entries.forEach { axis ->
            val labels = CORONA_TIER_SOURCE.getValue(axis)
            require(labels.size == axis.tierCount && labels.toSet().size == labels.size) {
                CORONA_TABLE_REJECT + "（" + axis.label + "）"
            }
        }
        require(COVERAGE_VIEW_SOURCE.keys == CoverageTier.entries.toSet()) { COVERAGE_VIEW_REJECT }
        require(COVERAGE_VIEW_SOURCE.values.all { it.isNotEmpty() }) { COVERAGE_VIEW_REJECT }
        val projected = COVERAGE_VIEW_SOURCE.values.flatten()
        require(projected.size == AreaLevel.entries.size && projected.toSet() == AreaLevel.entries.toSet()) {
            COVERAGE_VIEW_REJECT + "（投影 " + projected.size + " 条 / 六档 " + AreaLevel.entries.size + " 条）"
        }
        require(OrificeTier.entries.map { it.tissue }.toSet() == PrepuceTissue.entries.toSet()) {
            ORIFICE_VIEW_REJECT
        }
        require(OrificeTier.entries.map { it.tissue }.size == PrepuceTissue.entries.size) {
            ORIFICE_VIEW_REJECT
        }
        require(RetractTier.entries.map { it.state }.toSet() == RetractState.entries.toSet()) {
            RETRACT_VIEW_REJECT
        }
        require(RetractTier.entries.map { it.state }.size == RetractState.entries.size) {
            RETRACT_VIEW_REJECT
        }
        require(MISFIT_SOURCE.size == MisfitKind.COUNT) { MISFIT_TABLE_REJECT }
        require(MISFIT_SOURCE.map { it.kind }.toSet().size == MisfitKind.COUNT) { MISFIT_TABLE_REJECT }
        require(TIER_SOURCE.getValue(PrepuceAxis.COVERAGE).contains(PrepuceDefaults.COVERAGE.label)) {
            DEFAULT_REJECT
        }
        require(TIER_SOURCE.getValue(PrepuceAxis.LENGTH).contains(PrepuceDefaults.LENGTH.label)) {
            DEFAULT_REJECT
        }
        require(TIER_SOURCE.getValue(PrepuceAxis.RETRACTABILITY).contains(PrepuceDefaults.RETRACT.label)) {
            DEFAULT_REJECT
        }
    }

    /** 环切后的档名（[CircState.Circumcised] 的 label 与它逐字对齐）。 */
    const val CIRCUMCISED_LABEL: String = "环切后"

    /** 七维档名表（只读）。 */
    val TIERS: Map<PrepuceAxis, List<String>> get() = TIER_SOURCE

    /** 三维档名表（只读）。 */
    val CORONA_TIERS: Map<CoronaAxis, List<String>> get() = CORONA_TIER_SOURCE

    /** 覆盖四档对 804 六档的投影（只读）。 */
    val COVERAGE_VIEW: Map<CoverageTier, List<AreaLevel>> get() = COVERAGE_VIEW_SOURCE

    /** 四类误写（只读）。 */
    val MISFITS: List<MisfitRule> get() = MISFIT_SOURCE

    /** 某维的全部档名；不在表里给空表（查表不抛）。 */
    fun tiersOf(axis: PrepuceAxis): List<String> = TIER_SOURCE[axis] ?: emptyList()

    /** 冠某维的全部档名。 */
    fun coronaTiersOf(axis: CoronaAxis): List<String> = CORONA_TIER_SOURCE[axis] ?: emptyList()

    /** 某档覆盖了 804 的哪几档；不在表里给空表。 */
    fun areasOf(tier: CoverageTier): List<AreaLevel> = COVERAGE_VIEW_SOURCE[tier] ?: emptyList()

    /** 804 的某一档归到哪个覆盖档；六档之外没有（返回 null，不猜）。 */
    fun coverageOf(area: AreaLevel): CoverageTier? =
        COVERAGE_VIEW_SOURCE.entries.firstOrNull { area in it.value }?.key

    /** 档数合计：七维二十一、三维九（报告与计数锁都从这里取）。 */
    fun tierTotal(): Int = TIER_SOURCE.values.sumOf { it.size }

    /** 三维档数合计。 */
    fun coronaTierTotal(): Int = CORONA_TIER_SOURCE.values.sumOf { it.size }
}
