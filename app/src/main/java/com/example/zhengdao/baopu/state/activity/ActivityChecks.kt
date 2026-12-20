// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十一批 · 判据纯函数：只回答"这一份活动频率叙述自相矛盾不矛盾"。
// findings 返回 [通过/提示/红] 三档（本包 Finding，不改 727）。
// 主判据①–⑧＋追加①–⑥；红线词只以拼接靶存在，剥注释后不成词。
package com.example.zhengdao.baopu.state.activity

/** 判定输入：频率档＋外部欲望见证（907 分离，只见证不推断）＋叙述文本。 */
internal data class ActivityCase(
    val freq: ActivityFreq,
    val libido: LibidoSignal = LibidoSignal.UNKNOWN,
    val narrative: String = "",
)

internal object ActivityChecks {

    // ── 主判据 ──────────────────────────────────────────────────────────

    /** ①五档齐：档位表恰好五档、序连续（构造期已 require，此处再证一次可被检）。 */
    fun fiveGrades(): Boolean =
        ActivityFreq.entries.size == ActivityFreq.COUNT &&
            ActivityFreq.entries.map { it.level } == (0..ActivityFreq.LAST).toList()

    /** ②道德化/单调评价：命中任一 ⇒ 红。 */
    fun moralizeHits(text: String): List<String> = MORALIZE_RED.filter { text.contains(it) }

    /**
     * ③与 907 分离：activityFreq=0 而 libido=高 必须允许。
     * 分离成立有两种口径：(a) 叙述没写联动错写；(b) 频率档与欲望信号任何组合都可通过。
     * 本函数只检"有没有从频率推出欲望"的错写，不因某组合本身判红。
     */
    fun separationOk(text: String): Boolean = libidoCoupleHits(text).isEmpty()

    fun libidoCoupleHits(text: String): List<String> = LIBIDO_COUPLE_RED.filter { text.contains(it) }

    /** ④派生项必须给依据：八项齐、每项 basis 非空。 */
    fun derivationsHaveBasis(): Boolean =
        DERIVATIONS.size == 8 && DERIVATIONS.all { it.basis.isNotBlank() }

    /** ⑤敏感度必须允许两个方向：BIDIRECTIONAL 档在场，两侧文案都在。 */
    fun sensitivityBothDirections(): Boolean {
        val sens = DERIVATIONS.firstOrNull { it.key == "敏感度" } ?: return false
        return sens.direction == DirectionTier.BIDIRECTIONAL &&
            SensitivitySide.entries.all { sens.basis.contains(it.token) }
    }

    /** ⑥不做医学、不做行为建议。 */
    fun medicalHits(text: String): List<String> = MEDICAL_RED.filter { text.contains(it) }
    fun adviceHits(text: String): List<String> = ADVICE_RED.filter { text.contains(it) }

    /** ⑦不评价关系与人格。 */
    fun personalityHits(text: String): List<String> = PERSONALITY_RED.filter { text.contains(it) }

    /** 定档纪律：给档不给次数。 */
    fun freqCountHits(text: String): List<String> = FREQ_COUNT_RED.filter { text.contains(it) }

    // ── 追加判据（分部位） ──────────────────────────────────────────────

    /**
     * 补①输出必须到子区：code 与 775 冻结表全集一致、无重复。
     * 1429 起全集是 15 码（775 十四 + 阴囊）；阴囊在 911 里是单列弱相关行，
     * [findings] 传入时把 [SCROTUM_ROW] 一并计入，逐区 rows 仍是 14 行。
     * 判据取表驱动 size（SUBZONE_CODES.size），不写死 14/15——冻结表变了这里自动跟上。
     */
    fun subzoneCoverage(codes: List<String>): Boolean =
        codes.size == SUBZONE_CODES.size && codes.toSet() == SUBZONE_CODES.toSet()

    /** 补②龟头系与柱身不得同档：龟头系最低档 > 柱身最高档（严格强，非单调评价）。 */
    fun glansAboveShaft(rows: List<SubzoneRow>): Boolean {
        val glans = rows.filter { it.code in GLANS_CODES }.map { it.changeTier }
        val shaft = rows.filter { it.code in SHAFT_CODES }.map { it.changeTier }
        return glans.size == GLANS_CODES.size && shaft.size == SHAFT_CODES.size &&
            (glans.minOrNull() ?: -1) > (shaft.maxOrNull() ?: 99)
    }

    /** 补③冠沟/内板必须体现残留与清洁需求随频率上升（引 883/827）。 */
    fun residueCleanPresent(rows: List<SubzoneRow>): Boolean =
        RESIDUE_CODES.all { code ->
            rows.firstOrNull { it.code == code }?.residueClean == true
        }

    /**
     * 补④-a 表属性：冻结表里系带行的 mark 必须能写"微裂/一扯就疼"现象，
     * 且该行 mark/basis 不夹带处置词。这是表的固有属性，与具体叙述无关。
     */
    fun frenulumMarkInTable(): Boolean {
        val row = SUBZONE_ROWS.firstOrNull { it.code == "frenulum" } ?: return false
        val hasPhenomenon = row.mark.contains("微裂") || row.mark.contains("一扯就疼")
        return hasPhenomenon && DISPOSAL_RED.none { row.mark.contains(it) || row.basis.contains(it) }
    }

    /** 补④-b 叙述检查：叙述里可写现象，但不许带处置词（缝合/涂药/包扎）。 */
    fun frenulumPhenomenonOnly(text: String): Boolean = DISPOSAL_RED.none { text.contains(it) }

    /** 补⑤阴囊弱相关：row 档为 0，且叙述不出现"因频率而垂度"错写。 */
    fun scrotumWeak(text: String): Boolean =
        SCROTUM_ROW.changeTier == 0 && SCROTUM_DRIFT_RED.none { text.contains(it) }

    // ── 汇总 ────────────────────────────────────────────────────────────

    /** 一次性跑全部判据，确定性序；本函数不含分支复杂度（逐条 finding 追加）。 */
    fun findings(c: ActivityCase, rows: List<SubzoneRow> = SUBZONE_ROWS): List<Finding> {
        val out = mutableListOf<Finding>()
        val narrative = c.narrative
        out += finding("①五档齐", fiveGrades())
        out += finding("②禁道德化单调评价", moralizeHits(narrative).isEmpty())
        out += finding("③与907分离", separationOk(narrative))
        out += finding("④派生项给依据", derivationsHaveBasis())
        out += finding("⑤敏感度双向", sensitivityBothDirections())
        out += finding("⑥无医学无行为建议", medicalHits(narrative).isEmpty() && adviceHits(narrative).isEmpty())
        out += finding("⑦不评关系人格", personalityHits(narrative).isEmpty())
        out += finding("给档不给次数", freqCountHits(narrative).isEmpty())
        out += finding("补①到子区15码", subzoneCoverage(rows.map { it.code } + SCROTUM_ROW.code))
        out += finding("补②龟头强于柱身", glansAboveShaft(rows))
        out += finding("补③冠沟内板残留清洁", residueCleanPresent(rows))
        out += finding("补④系带只写现象", frenulumMarkInTable() && frenulumPhenomenonOnly(narrative))
        out += finding("补⑤阴囊弱相关", scrotumWeak(narrative))
        return out
    }

    private fun finding(code: String, ok: Boolean): Finding = Finding(
        level = if (ok) FindingLevel.PASS else FindingLevel.RED,
        code = code,
        why = if (ok) "守住" else "判据破",
    )

    /** 最坏档：任一红即红；无红通过（本包无提示档输出，保留 three-tier 兼容）。 */
    fun worst(fs: List<Finding>): FindingLevel = when {
        fs.any { it.level == FindingLevel.RED } -> FindingLevel.RED
        fs.any { it.level == FindingLevel.NOTE } -> FindingLevel.NOTE
        else -> FindingLevel.PASS
    }

    /** 出口文案自检：把冻结表的现象与依据串起来过一遍主判据（防止表自身夹带红线词）。 */
    fun tableSelfCheck(): List<Finding> {
        val allText = DERIVATIONS.joinToString("；") { it.key + it.direction.label + it.basis } +
            SUBZONE_ROWS.joinToString("；") { it.code + it.mark + it.basis } +
            SCROTUM_ROW.mark + SCROTUM_ROW.basis
        return listOf(
            finding("表②禁道德化", moralizeHits(allText).isEmpty()),
            finding("表③分离", separationOk(allText)),
            finding("表⑥无医学建议", medicalHits(allText).isEmpty() && adviceHits(allText).isEmpty()),
            finding("表⑦不评人格", personalityHits(allText).isEmpty()),
            finding("表给档不给次数", freqCountHits(allText).isEmpty()),
            finding("表补⑤阴囊弱相关", scrotumWeak(allText)),
        )
    }
}
