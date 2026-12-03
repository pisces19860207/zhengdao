// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百九十五批 · 容量与分配的判定口径（741 补丁）：判定本体。
// 三态：矛盾／支持／未知。硬规则——缺任一要素⇒未知；判矛盾必给「每项带来源锚」的排除清单，
// 清单空或含无锚项⇒降未知；以房间数反推容量⇒红/拒。
// 全是字符串/集合的确定性运算，不读文件、不读时钟、不用随机；同输入必得同结论。
package com.example.zhengdao.baopu.state.capacity

/** 容量口径判定器。纯函数：只吃结构化输入，不碰 IO。 */
object CapacityRule {

    /** 房间数反推容量的拒绝理由：口径钉死，便于报告与测试逐字对齐。 */
    const val ROOM_COUNT_REJECT: String =
        "不得以房间数反推容量：房间数不是容量，须写明人数、分配、范围、时段并逐项排除替代安排"

    /**
     * 主判定：先守房间数红线，再查四要素，最后按证据分三态。
     * @throws IllegalArgumentException 仅当拿房间数反推容量（判据④）。
     */
    fun judge(claim: CapacityClaim): CapacityResult {
        require(claim.countingBasis != CountingBasis.ROOM_COUNT_DERIVED) { ROOM_COUNT_REJECT }
        val missing = missingOf(claim)
        val scope = scopeNoteOf(claim.scope)
        if (missing.isNotEmpty()) return unknown(missing, "四要素缺：${missing.joinToString("、") { it.label }}", scope)
        return judgeComplete(claim, scope)
    }

    /** 四要素齐备后的分支：排除清单优先（矛盾），其次支持证据，都没有则未知。 */
    private fun judgeComplete(claim: CapacityClaim, scope: ScopeNote): CapacityResult {
        val exclusions = claim.alternatives
        if (exclusions.isNotEmpty()) {
            return if (exclusions.all { it.valid }) contradiction(exclusions, scope)
            else unknown(emptyList(), "排除清单含无来源锚的项，整张清单作废", scope)
        }
        val confirmations = claim.confirmations
        if (confirmations.isNotEmpty() && confirmations.all { it.valid }) return support(confirmations, scope)
        return unknown(emptyList(), "四要素齐但无有效证据，判不了", scope)
    }

    /** 判矛盾：所有替代安排都被带锚排除，清单逐字进结论（判据③的证据留存）。 */
    private fun contradiction(exclusions: List<ExcludedAlternative>, scope: ScopeNote): CapacityResult = CapacityResult(
        verdict = CapacityVerdict.CONTRADICTION,
        missing = emptyList(),
        excludedAlternatives = exclusions.map { it.arrangement },
        reason = "已逐项排除 ${exclusions.size} 种替代安排且每项带来源锚",
        scopeCovered = scope.covered,
        scopeDropped = scope.dropped,
        scopeLimitedReason = scope.reason,
    )

    /** 判支持：原文有带锚的正面陈述。 */
    private fun support(confirmations: List<SourceAnchor>, scope: ScopeNote): CapacityResult = CapacityResult(
        verdict = CapacityVerdict.SUPPORT,
        missing = emptyList(),
        excludedAlternatives = emptyList(),
        reason = "有 ${confirmations.size} 条带来源锚的正面陈述",
        scopeCovered = scope.covered,
        scopeDropped = scope.dropped,
        scopeLimitedReason = scope.reason,
    )

    private fun unknown(missing: List<CapacityFactor>, reason: String, scope: ScopeNote): CapacityResult = CapacityResult(
        verdict = CapacityVerdict.UNKNOWN,
        missing = missing,
        excludedAlternatives = emptyList(),
        reason = reason,
        scopeCovered = scope.covered,
        scopeDropped = scope.dropped,
        scopeLimitedReason = scope.reason,
    )

    /** C7 判定结果：覆盖域／掉掉的域／为什么掉。三格要么全空（没缩），要么全填（缩了）。 */
    private class ScopeNote(val covered: List<String>, val dropped: List<String>, val reason: String)

    /**
     * C7 判定：拿断言写明的范围（[CapacityClaim.scope]）比六个去处的全量域。
     *
     * 少写了去处就是「只算房间」这类限缩——不许默默当全量判过，必须把覆盖域、掉掉的域与
     * 原因一起落进结论（[CapacityResult]）。范围本身缺失（null／空集）属四要素缺，不在此标注。
     */
    private fun scopeNoteOf(scope: Set<Place>?): ScopeNote {
        if (scope.isNullOrEmpty()) return ScopeNote(emptyList(), emptyList(), "")
        val covered = Place.entries.filter { it in scope }
        val dropped = Place.entries.filter { it !in scope }
        if (dropped.isEmpty()) return ScopeNote(emptyList(), emptyList(), "")
        return ScopeNote(
            covered = covered.map { it.label },
            dropped = dropped.map { it.label },
            reason = "断言范围只写了${covered.joinToString("、") { it.label }}；" +
                "未覆盖${dropped.joinToString("、") { it.label }}（C7 限缩显式标注）",
        )
    }

    /** 缺哪几个要素：按枚举固定次序返回，空串/空集视同缺。 */
    private fun missingOf(claim: CapacityClaim): List<CapacityFactor> {
        val out = ArrayList<CapacityFactor>(4)
        if (claim.quantity.isNullOrBlank()) out += CapacityFactor.QUANTITY
        if (claim.allocation.isNullOrBlank()) out += CapacityFactor.ALLOCATION
        if (claim.scope.isNullOrEmpty()) out += CapacityFactor.SCOPE
        if (claim.period.isNullOrBlank()) out += CapacityFactor.PERIOD
        return out
    }
}
