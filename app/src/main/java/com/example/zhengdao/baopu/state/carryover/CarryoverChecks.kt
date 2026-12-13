// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十五批 · 判据（纯函数）。同一输入两次跑，结论逐字一致。
//
// 四条判据与四条夹具一一对应，不许互相顶替：
//   R1 十项齐且缺项 absent  ←→ F1 缺项补默认值
//   R2 四档两列齐            ←→ 表缺一格就起不来
//   R3 跨场不许凭空消失      ←→ F2 睡一夜伤口消失／F3 未完成动作当没发生
//   R4 不覆盖已定值          ←→ F4 冲突直接覆盖
//
// 「凭空消失」不靠语义判断：靠表里的留存列 + 清掉时声明的 ClearCause。
// 痕迹型只认 HEALED（愈合，须给时长依据），写成 SETTLED 一律红。
package com.example.zhengdao.baopu.state.carryover

internal object CarryoverChecks {

    /** 一条结论：类型 + 三态 + 码 + 理由。构造即守。 */
    internal data class Finding(
        val kind: FindingKind,
        val verdict: CarryVerdict,
        val code: String,
        val why: String,
    ) {
        init {
            require(code.isNotBlank() && why.isNotBlank()) { "结论缺代码或缺理由" }
            CarryoverGuard.requireStated(why)
        }

        fun line(): String = "[" + verdict.label + "/" + kind.label + "] " + code + "：" + why
    }

    const val C1_ITEM_COUNT: String = "C1-ITEM-COUNT"
    const val C1_ITEM_DUPLICATE: String = "C1-ITEM-DUPLICATE"
    const val C2_TABLE_GAP: String = "C2-TABLE-GAP"
    const val C3_FABRICATED: String = "C3-FABRICATED"
    const val C3_VANISH: String = "C3-VANISH"
    const val C3_NO_BASIS: String = "C3-NO-HEALING-BASIS"
    const val C3_UNFINISHED: String = "C3-UNFINISHED-DROPPED"
    const val C4_ESTABLISHED: String = "C4-ESTABLISHED-KEPT"
    const val CARRY_OK: String = "CARRY-OK"

    // ── R1 十项齐、缺项 absentee 写明 ─────────────────────────────────

    /** 结构检查：十项一格不落、不重复。缺的项必须是一条「缺记」，不能是「没这一格」。 */
    fun structural(slots: List<Slot>): List<Finding> {
        val out = mutableListOf<Finding>()
        val items = slots.map { it.item }
        val missing = ResidueItem.ordered().filter { it !in items }
        val extra = items.size - items.distinct().size
        if (missing.isNotEmpty()) {
            out += Finding(
                FindingKind.MISSING, CarryVerdict.DENY, C1_ITEM_COUNT,
                "十项余量缺 " + missing.size + " 项：" + missing.joinToString("、") { it.label } +
                    "（缺项要写成缺记并给理由，不许留空、不许顶替）",
            )
        }
        if (extra > 0) {
            out += Finding(
                FindingKind.MISSING, CarryVerdict.DENY, C1_ITEM_DUPLICATE,
                "同一项被记了不止一格：多记 " + extra + " 格",
            )
        }
        if (out.isEmpty()) {
            out += Finding(FindingKind.INFO, CarryVerdict.PASS, CARRY_OK, "十项齐，每格都写清了有值/已清/缺记")
        }
        return out
    }

    // ── R2 四档两列齐 ────────────────────────────────────────────────

    /** 表缺：对一份格清单逐格核「十项乘四档」是否齐全。真表恒空，夹具喂半张就非空。 */
    fun gapsOf(rules: List<CarryoverCatalog.JumpRule>): List<Finding> {
        val keys = rules.map { it.item to it.tier }.toSet()
        val missing = mutableListOf<String>()
        ResidueItem.ordered().forEach { item ->
            JumpTier.entries.forEach { tier ->
                if ((item to tier) !in keys) missing += item.label + "@" + tier.label
            }
        }
        if (rules.size != CarryoverCatalog.CELL_COUNT) {
            missing += "格数 " + rules.size + " 不等于 " + CarryoverCatalog.CELL_COUNT
        }
        if (missing.isEmpty()) return emptyList()
        return listOf(
            Finding(
                FindingKind.TABLE, CarryVerdict.DENY, C2_TABLE_GAP,
                "四档跳跃表不全：" + missing.joinToString("、"),
            ),
        )
    }

    fun tableGaps(): List<Finding> = gapsOf(CarryoverCatalog.rules())

    // ── R3 / F1 跨场不许凭空消失、不许补默认 ─────────────────────────

    /** F1：上一场缺记的项，这一场不能以「承上一场」凭空长出值来。 */
    fun noFabrication(prev: CarryoverLedger, next: CarryoverLedger): List<Finding> {
        val out = mutableListOf<Finding>()
        ResidueItem.ordered().forEach { item ->
            val before = prev.slot(item)
            val after = next.slot(item)
            if (before is Slot.Absent && after is Slot.Present && after.origin == SlotOrigin.CARRIED) {
                out += Finding(
                    FindingKind.MISSING, CarryVerdict.DENY, C3_FABRICATED,
                    item.label + "：上一场缺记，这一场却以「承上一场」给了值——缺项不许顶替",
                )
            }
        }
        return out
    }

    /**
     * R3 / F2 / F3：按目标档的留存列核每一格。
     * KEEP＝必须还在；FADE＝可以淡但要按类型交代；DROP＝可以结清。
     * 未完成动作另有专门码，便于断言「当没发生」这条夹具咬在哪。
     */
    fun noSpontaneousLoss(prev: CarryoverLedger, next: CarryoverLedger, tier: JumpTier): List<Finding> {
        val out = mutableListOf<Finding>()
        ResidueItem.ordered().forEach { item ->
            val before = prev.slot(item)
            if (before !is Slot.Present) return@forEach
            val rule = CarryoverCatalog.rule(item, tier)
            val after = next.slot(item)
            // 「还在」只问这一格有没有值：值可以变（部分恢复就是变了），余量在不在才是本单的事。
            // 值本身实不实，是跨场矛盾检测那一单，不在本包判。
            val kept = after is Slot.Present
            when (rule.retention) {
                Retention.KEEP -> if (!kept && !closedByStatement(item, after)) {
                    out += lossFinding(item, after, tier, rule)
                }
                Retention.FADE -> if (!kept && !fadedWithBasis(item, after)) {
                    out += lossFinding(item, after, tier, rule)
                }
                Retention.DROP -> Unit
            }
        }
        return out
    }

    /**
     * 挂起型可以被「明写了结」关掉，但不能被时间关掉。
     * 差别就是 ClearCause：HEALED 归痕迹型，CLOSED 归未完成动作，其余一律算没交代。
     */
    private fun closedByStatement(item: ResidueItem, after: Slot): Boolean =
        item.durability == Durability.PENDING && after is Slot.Cleared && after.cause == ClearCause.CLOSED

    /** 淡下去是否交代清楚：痕迹型只认 HEALED，其余类型只要明写原因即可。 */
    private fun fadedWithBasis(item: ResidueItem, after: Slot): Boolean {
        if (after !is Slot.Cleared) return false
        return if (CarryoverCatalog.requiresBasis(item)) after.cause == ClearCause.HEALED else true
    }

    private fun lossFinding(
        item: ResidueItem,
        after: Slot,
        tier: JumpTier,
        rule: CarryoverCatalog.JumpRule,
    ): Finding {
        val how = when (after) {
            is Slot.Absent -> "这一场直接缺记"
            is Slot.Cleared -> "这一场被清成「" + after.cause.label + "」"
            is Slot.Present -> "这一场的值换了：原「" + after.value + "」"
        }
        val code = if (item == ResidueItem.UNFINISHED) C3_UNFINISHED else {
            if (CarryoverCatalog.requiresBasis(item)) C3_NO_BASIS else C3_VANISH
        }
        val why = when (code) {
            C3_UNFINISHED ->
                item.label + "：" + tier.label + "之后不能当没发生——只能挂起，要了结得明写已完成或已放弃（" + how + "）"
            C3_NO_BASIS ->
                item.label + "：" + tier.label + "只能按愈合时长留存，按「" + rule.note + "」办；" + how
            else ->
                item.label + "：" + tier.label + "的留存列是「" + rule.retention.label + "」，" + how
        }
        return Finding(FindingKind.VANISH, CarryVerdict.DENY, code, why)
    }

    // ── R4 / F4 不覆盖已定值 ─────────────────────────────────────────

    /** 一格推进：缺记仍是缺记；已清仍是已清；有值按留存列走；下游已定值一律优先。 */
    fun advance(
        prev: CarryoverLedger,
        tier: JumpTier,
        item: ResidueItem,
        established: String?,
        sink: MutableList<Finding>,
    ): Slot {
        val rule = CarryoverCatalog.rule(item, tier)
        return when (val before = prev.slot(item)) {
            is Slot.Present ->
                if (established == null) {
                    carry(item, rule, before)
                } else {
                    if (established != before.value) {
                        sink += Finding(
                            FindingKind.OVERWRITE, CarryVerdict.HINT, C4_ESTABLISHED,
                            item.label + "：下游已定「" + established + "」，承上来的「" + before.value +
                                "」不覆盖它，只记这一条",
                        )
                    }
                    Slot.Present(item, established, SlotOrigin.ESTABLISHED)
                }
            else ->
                if (established == null) before else Slot.Present(item, established, SlotOrigin.ESTABLISHED)
        }
    }

    /** 按留存列决定这一格往后长什么样。KEEP 原样带过去；FADE 无依据就按 KEEP；DROP 结清。 */
    private fun carry(item: ResidueItem, rule: CarryoverCatalog.JumpRule, before: Slot.Present): Slot =
        when (rule.retention) {
            Retention.KEEP -> before.copy(origin = SlotOrigin.CARRIED)
            Retention.FADE ->
                if (CarryoverCatalog.requiresBasis(item)) {
                    before.copy(origin = SlotOrigin.CARRIED)
                } else {
                    Slot.Cleared(item, ClearCause.SETTLED, rule.tier.label + "渐退：" + rule.note)
                }
            Retention.DROP -> Slot.Cleared(item, causeFor(item), rule.tier.label + "结清：" + rule.note)
        }

    private fun causeFor(item: ResidueItem): ClearCause = when (item.durability) {
        Durability.PROPERTY -> ClearCause.REPLACED
        Durability.PENDING -> ClearCause.CLOSED
        else -> ClearCause.SETTLED
    }

    // ── 合成 ────────────────────────────────────────────────────────

    /** 一路跳跃的结果：新清单 + 这一跳里冒出来的结论。 */
    internal data class JumpResult(
        val ledger: CarryoverLedger,
        val findings: List<Finding>,
    ) {
        fun line(): String = ledger.line() + "\n" + findings.joinToString("\n") { it.line() }
    }

    /**
     * 执行一跳：十项逐格推进。缺记不补、已清不动、已定值优先。
     * 这里不重算任何余量的数值——只决定「这段余量往后还在不在」。
     */
    fun applyJump(
        prev: CarryoverLedger,
        tier: JumpTier,
        established: Map<ResidueItem, String> = emptyMap(),
    ): JumpResult {
        val sink = mutableListOf<Finding>()
        val next = ResidueItem.ordered().map { item ->
            advance(prev, tier, item, established[item], sink)
        }
        return JumpResult(CarryoverLedger.of(next), sink)
    }

    /** 对一份「别处给的」下一场清单做全套复核：结构 + 表 + 补默认 + 凭空消失。 */
    fun review(prev: CarryoverLedger, next: CarryoverLedger, tier: JumpTier): List<Finding> {
        val out = mutableListOf<Finding>()
        out += structural(next.slots)
        out += tableGaps()
        out += noFabrication(prev, next)
        out += noSpontaneousLoss(prev, next, tier)
        return out
    }

    fun issues(prev: CarryoverLedger, next: CarryoverLedger, tier: JumpTier): List<Finding> =
        review(prev, next, tier).filter { it.verdict != CarryVerdict.PASS }

    fun worst(findings: List<Finding>): CarryVerdict =
        findings.fold(CarryVerdict.PASS) { acc, f -> CarryVerdict.worst(acc, f.verdict) }

    fun summary(findings: List<Finding>): String {
        val pass = findings.count { it.verdict == CarryVerdict.PASS }
        val hint = findings.count { it.verdict == CarryVerdict.HINT }
        val deny = findings.count { it.verdict == CarryVerdict.DENY }
        return "通过 " + pass + "／提示 " + hint + "／红 " + deny
    }
}
