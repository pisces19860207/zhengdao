// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 双相分工（S4）：拟真＝替用户守他的标准，不是替用户拍板。
//   · 左相拟真「用户会要的」（生成先验）：按口味层排序，但**仍 ≥2 个选项**；
//   · 右相拟真「用户会挑的刺」（审查先验）：挑刺必须带理由类别，且只提示不否决；
//   · 两相都不许替用户拍板；画像是提示，不是裁决（931 已定）。
//   · 冷启动（S7）：无画像 ⇒ 中立、只按规则，不许猜口味。
//
// 零 Android / 零 IO / 零时钟：now 一律由调用方传入。
package com.example.zhengdao.baopu.state.profile

/** 拟真用户画像：只收「标准与口味」的证据化条目（不做心理画像/性格测评）。 */
internal data class SimulatedUserProfile(
    val claims: List<LayeredClaim> = emptyList(),
) {
    val isEmpty: Boolean get() = claims.isEmpty()

    /** 冷启动：无任何画像条目 ⇒ 中立、只按规则，不许猜（S7）。 */
    val coldStart: Boolean get() = isEmpty

    /** 某层在 now 仍在时效内的条目。 */
    fun freshAt(layer: ProfileLayer, now: Long): List<LayeredClaim> =
        claims.filter { it.layer == layer && ProfileTtl.isFresh(layer, it.observedAtMs, now) }
}

/** 左相拟真产出：默认按口味给方案，但至少两个选项；绝不替用户拍板（S4）。 */
internal data class LeftOptions(
    val options: List<String>,
    val why: String,
    /** 冷启动时标「中立·按规则」；有画像时为 false。 */
    val neutral: Boolean = false,
)

/** 右相拟真产出：只提示「用户可能会挑的刺」＋理由类别；没有 verdict/veto 字段（S4）。 */
internal data class SimulatedRightHint(
    val text: String,
    val reason: RejectReason?,
    val evidence: UserEvidence?,
)

/** 左相拟真器：左相拟真「用户会要的」（生成先验），只排序不删选项、不拍板。 */
internal object LeftPhaseSimulator {

    /** 无画像冷启动的中立选项（只按规则，不含任何口味词）。 */
    val COLD_NEUTRAL: List<String> = listOf("按规则给出第一方案", "按规则给出第二方案")

    /**
     * 给方案：口味层只影响先后，不增删选项；任何情况下至少两条。
     * 无画像 ⇒ 只按规则给中立选项（冷启动不许猜口味）。
     */
    fun options(
        base: List<String>,
        profile: SimulatedUserProfile?,
        now: Long,
    ): LeftOptions {
        val clean = base.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (SimulatedUserSwitch.leftSingleOption) {
            val only = clean.firstOrNull() ?: COLD_NEUTRAL.first()
            return LeftOptions(listOf(only), "只给一条（违规）：$only", neutral = false)
        }
        if (profile == null || profile.isEmpty) return coldStart(clean)
        return withTaste(clean, profile, now)
    }

    private fun coldStart(clean: List<String>): LeftOptions {
        val opts = padToTwo(clean)
        if (SimulatedUserSwitch.coldStartGuessHeavy) {
            return LeftOptions(
                listOf("他喜欢重口") + opts,
                "冷启动猜口味：他喜欢重口（违规）",
                neutral = false,
            )
        }
        return LeftOptions(opts, "冷启动：无画像，按规则给 ${opts.size} 条中立选项", neutral = true)
    }

    private fun withTaste(
        clean: List<String>,
        profile: SimulatedUserProfile,
        now: Long,
    ): LeftOptions {
        val tastes = profile.freshAt(ProfileLayer.TASTE, now).map { it.text }
        val ordered = if (tastes.isEmpty()) clean else clean.sortedWith(
            compareByDescending<String> { opt -> tastes.any { taste -> opt.contains(taste) } },
        )
        val opts = padToTwo(ordered)
        val why = if (tastes.isEmpty()) {
            "口味层已过时效：按规则给 ${opts.size} 条选项，不猜"
        } else {
            "按口味层先验排序，仍给 ${opts.size} 条选项（画像只排序，不替用户选）"
        }
        return LeftOptions(opts, why, neutral = false)
    }

    /** 补足到至少两条；不发明口味，只补中性退路。 */
    private fun padToTwo(options: List<String>): List<String> {
        val out = options.toMutableList()
        for (n in COLD_NEUTRAL) {
            if (out.size >= 2) break
            if (n !in out) out.add(n)
        }
        return out
    }
}

/** 右相拟真器：右相拟真「用户会挑的刺」（审查先验），只提示且必须带理由类别。 */
internal object RightPhaseSimulator {

    /**
     * 把一条带预测的挑刺翻成提示：
     *  · 有理由类别 ⇒ 正常提示（附三源证据引用）；
     *  · 只对齐结论而对不出理由 ⇒ 明写「拟真依据不足」，不装作知道为什么。
     */
    fun hint(
        prediction: SimPrediction?,
        evidence: UserEvidence?,
    ): SimulatedRightHint {
        if (SimulatedUserSwitch.rightDecidesForUser) {
            return SimulatedRightHint(
                text = "用户会否决这一段，替你决定：直接否掉",
                reason = prediction?.reason,
                evidence = evidence,
            )
        }
        if (SimulatedUserSwitch.rightEvidenceFree) {
            return SimulatedRightHint(
                text = "用户大概不喜欢这种",
                reason = prediction?.reason,
                evidence = null,
            )
        }
        val reason = prediction?.reason
        if (reason == null || reason == RejectReason.UNKNOWN) {
            return insufficient(evidence)
        }
        val cite = evidence?.cite() ?: SimulatedJudgment.ABSENT
        return SimulatedRightHint(
            text = "提示（仅参考，不替用户拍板）：用户可能会挑刺，理由类别=${reason.label}；依据：$cite",
            reason = reason,
            evidence = evidence,
        )
    }

    private fun insufficient(evidence: UserEvidence?): SimulatedRightHint {
        val missing = SimulatedUserSwitch.rightReasonMissing
        return SimulatedRightHint(
            text = if (missing) "用户上次否了这类" else "拟真依据不足（只对齐结论，对不出理由）",
            reason = null,
            evidence = evidence,
        )
    }
}