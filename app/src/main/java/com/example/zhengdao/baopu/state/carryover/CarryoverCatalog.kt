// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十五批 · 四档跳跃的唯一真相表：十项 × 四档 = 四十格，每格「恢复 + 留存」两列。
//
// 为什么是两张列而不是一句「会恢复」：恢复说的是**值**往基线走多少，
// 留存说的是**这段余量**往后还能不能清掉。两件事必须分开——
// 体力睡一夜可以「恢复 + 可归零」，伤口睡一夜只能「不恢复 + 留存」；
// 合并成一列，「伤口也恢复了」就写得出去了。
//
// 「不变」的那三列钉在 init 里（不是注释）：刻度只前进、挂起不许自动了结、痕迹不许归零。
// 表是判据的尺子，尺子不许悄悄改——改一格，构造就起不来。
package com.example.zhengdao.baopu.state.carryover

internal object CarryoverCatalog {

    /** 一格：恢复列 + 留存列 + 一句为什么这样写。 */
    internal data class JumpRule(
        val item: ResidueItem,
        val tier: JumpTier,
        val recovery: Recovery,
        val retention: Retention,
        val note: String,
    ) {
        init {
            require(note.isNotBlank()) { "每一格都要写清为什么这样判" }
        }

        fun line(): String =
            item.label + "@" + tier.label + "=" + recovery.label + "／" + retention.label + "（" + note + "）"
    }

    const val CELL_COUNT: Int = ResidueItem.COUNT * JumpTier.COUNT

    private fun cell(
        item: ResidueItem,
        tier: JumpTier,
        recovery: Recovery,
        retention: Retention,
        note: String,
    ): JumpRule = JumpRule(item, tier, recovery, retention, note)

    private val rows: List<JumpRule> = listOf(
        cell(ResidueItem.STAMINA, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内不恢复：歇一口气不等于恢复"),
        cell(ResidueItem.STAMINA, JumpTier.HOURS, Recovery.PARTIAL, Retention.KEEP, "数小时只回一截，疲劳还挂着"),
        cell(ResidueItem.STAMINA, JumpTier.OVERNIGHT, Recovery.FULL, Retention.DROP, "睡一夜体力回来，这一段余量结清"),
        cell(ResidueItem.STAMINA, JumpTier.MULTI_DAY, Recovery.FULL, Retention.DROP, "多日足够回到基线"),

        cell(ResidueItem.SWEAT, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内汗不会自己没"),
        cell(ResidueItem.SWEAT, JumpTier.HOURS, Recovery.PARTIAL, Retention.FADE, "数小时开始收干，皮肤还留黏腻"),
        cell(ResidueItem.SWEAT, JumpTier.OVERNIGHT, Recovery.FULL, Retention.DROP, "一夜汗干：擦过或自己干"),
        cell(ResidueItem.SWEAT, JumpTier.MULTI_DAY, Recovery.FULL, Retention.DROP, "多日早已干"),

        cell(ResidueItem.CLOTHING, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内这身衣服不会自己变"),
        cell(ResidueItem.CLOTHING, JumpTier.HOURS, Recovery.NONE, Retention.KEEP, "数小时可能更皱，仍是同一身"),
        cell(ResidueItem.CLOTHING, JumpTier.OVERNIGHT, Recovery.FULL, Retention.DROP, "一夜可能换过：换过就不是同一件"),
        cell(ResidueItem.CLOTHING, JumpTier.MULTI_DAY, Recovery.FULL, Retention.DROP, "多日必然换过"),

        cell(ResidueItem.CLEANLINESS, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内不会自己变干净"),
        cell(ResidueItem.CLEANLINESS, JumpTier.HOURS, Recovery.NONE, Retention.KEEP, "数小时照旧"),
        cell(ResidueItem.CLEANLINESS, JumpTier.OVERNIGHT, Recovery.PARTIAL, Retention.KEEP, "看有没有洗：洗过才变，没洗照旧"),
        cell(ResidueItem.CLEANLINESS, JumpTier.MULTI_DAY, Recovery.FULL, Retention.KEEP, "多日总会洗过，但这一项永远有值"),

        cell(ResidueItem.INJURY, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内伤口不会长好"),
        cell(ResidueItem.INJURY, JumpTier.HOURS, Recovery.NONE, Retention.KEEP, "数小时不够愈合"),
        cell(
            ResidueItem.INJURY, JumpTier.OVERNIGHT, Recovery.NONE, Retention.KEEP,
            "一夜不够愈合：伤口与吻痕按愈合时长留存，睡醒不许没有",
        ),
        cell(
            ResidueItem.INJURY, JumpTier.MULTI_DAY, Recovery.PARTIAL, Retention.FADE,
            "多日才可能淡下去，且要按 748 的愈合时长给出依据，不许直接清",
        ),

        cell(ResidueItem.TURGOR, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内不回基线"),
        cell(ResidueItem.TURGOR, JumpTier.HOURS, Recovery.PARTIAL, Retention.FADE, "数小时往基线回一点"),
        cell(ResidueItem.TURGOR, JumpTier.OVERNIGHT, Recovery.FULL, Retention.FADE, "一夜回基线，但这一场的现值仍要记"),
        cell(ResidueItem.TURGOR, JumpTier.MULTI_DAY, Recovery.FULL, Retention.DROP, "多日已回基线，不再有余量"),

        cell(ResidueItem.WARMTH, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内余温不散"),
        cell(ResidueItem.WARMTH, JumpTier.HOURS, Recovery.PARTIAL, Retention.FADE, "数小时开始冷"),
        cell(ResidueItem.WARMTH, JumpTier.OVERNIGHT, Recovery.PARTIAL, Retention.FADE, "一夜冷一截，关系还在"),
        cell(ResidueItem.WARMTH, JumpTier.MULTI_DAY, Recovery.FULL, Retention.DROP, "多日平复"),

        cell(ResidueItem.POSTURE, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内位置姿态不变"),
        cell(ResidueItem.POSTURE, JumpTier.HOURS, Recovery.NONE, Retention.FADE, "数小时可能换了姿势"),
        cell(ResidueItem.POSTURE, JumpTier.OVERNIGHT, Recovery.NONE, Retention.DROP, "一夜位置与姿态必然变过"),
        cell(ResidueItem.POSTURE, JumpTier.MULTI_DAY, Recovery.NONE, Retention.DROP, "多日早已不同"),

        cell(ResidueItem.STAMP, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "时间只前进：永远有值"),
        cell(ResidueItem.STAMP, JumpTier.HOURS, Recovery.NONE, Retention.KEEP, "时间只前进：永远有值"),
        cell(ResidueItem.STAMP, JumpTier.OVERNIGHT, Recovery.NONE, Retention.KEEP, "时间只前进：睡一夜也照样有值"),
        cell(ResidueItem.STAMP, JumpTier.MULTI_DAY, Recovery.NONE, Retention.KEEP, "时间只前进：永远不许清"),

        cell(ResidueItem.UNFINISHED, JumpTier.SAME_SCENE, Recovery.NONE, Retention.KEEP, "同场内没做完还是没做完"),
        cell(ResidueItem.UNFINISHED, JumpTier.HOURS, Recovery.NONE, Retention.KEEP, "数小时只能挂起，不能说没发生"),
        cell(ResidueItem.UNFINISHED, JumpTier.OVERNIGHT, Recovery.NONE, Retention.KEEP, "睡醒不等于做完：仍挂着"),
        cell(
            ResidueItem.UNFINISHED, JumpTier.MULTI_DAY, Recovery.NONE, Retention.KEEP,
            "多日仍挂着，除非明写已完成或已放弃",
        ),
    )

    private val index: Map<String, JumpRule> = rows.associateBy { key(it.item, it.tier) }

    init {
        require(rows.size == CELL_COUNT) { "四档跳跃表必须十项乘四档共四十格" }
        require(index.size == CELL_COUNT) { "四档跳跃表有重复格" }
        require(ResidueItem.entries.all { item -> JumpTier.entries.all { tier -> key(item, tier) in index } }) {
            "四档跳跃表缺格：十项乘四档必须一格不落"
        }
        // 「不变」的三列，写死在构造期，不靠注释提醒。
        require(rows.filter { it.item.durability == Durability.MARKER }.all { it.retention == Retention.KEEP }) {
            "刻度型只前进：时间戳四档一律留存，不许归零"
        }
        require(rows.filter { it.item == ResidueItem.UNFINISHED }.all { it.retention == Retention.KEEP }) {
            "挂起型不许自动了结：未完成动作四档一律留存"
        }
        require(rows.filter { it.item.durability == Durability.PENDING }.all { it.recovery == Recovery.NONE }) {
            "挂起型不会因为时间过去就自己恢复"
        }
        require(rows.filter { it.item.durability == Durability.TRACE }.none { it.retention == Retention.DROP }) {
            "痕迹型按愈合留存：可以在多日渐退，但不许归零"
        }
        require(rule(ResidueItem.INJURY, JumpTier.OVERNIGHT).retention == Retention.KEEP) {
            "睡一夜伤口不许消失：这一格是本单的主判据，冻结"
        }
        require(rule(ResidueItem.STAMINA, JumpTier.OVERNIGHT).recovery == Recovery.FULL) {
            "睡一夜体力要回来：与伤口那格形成对照"
        }
        require(rule(ResidueItem.SWEAT, JumpTier.OVERNIGHT).retention == Retention.DROP) {
            "睡一夜汗要干：与伤口那格形成对照"
        }
    }

    private fun key(item: ResidueItem, tier: JumpTier): String = item.name + "@" + tier.name

    /** 取一格。十项乘四档已由 init 钉满，这里不会缺席。 */
    fun rule(item: ResidueItem, tier: JumpTier): JumpRule = index.getValue(key(item, tier))

    /** 痕迹型的渐退要先给依据，其余类型不需要。 */
    fun requiresBasis(item: ResidueItem): Boolean = item.durability.basisRequired

    fun rules(): List<JumpRule> = rows

    /** 逐格一行，供报告与出口回放。 */
    fun referenceLine(): String = rows.joinToString("；") { it.line() }

    /** 十项的耐久类型投影，「变/不变」的派生依据。 */
    fun durabilityOf(item: ResidueItem): Durability = item.durability
}
