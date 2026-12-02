// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零七十二批 · 779 补八：嵌顿动态判定（纯函数，无 IO／无时钟／无落库）。
// **接 779 的 EntryJudge 与 EntryVerdict，不改其语义**（R5）。
// 嵌顿翻转、青筋随回流升档、两侧鼓胀可不对称、颜色随时序联动，都在这一个判定里合成。
package com.example.zhengdao.baopu.state.geometry.applied

/** 嵌顿动态判定。 */
internal object IncarcerationJudge {

    /**
     * 单次判定。先跑 779 的基线判定，再叠补八四体征。
     *
     * 嵌顿条件（①）：疲软时插入 ＋ 状态转变「疲软→勃起」 ＋ 779 基线能过 ＋ 属刚性小口族
     * （779 的 `passEnter` 才给 `enterVerdict`）。满足即把「可取」翻成「不可取（嵌顿）」。
     */
    fun judge(input: IncarcerationInput): IncarcerationVerdict {
        val base = EntryJudge.judge(input.base)
        val incarcerated = input.insertedWhileFlaccid &&
            input.transition == Transition.FLACCID_TO_ERECT &&
            base.state == EntryState.PASS &&
            base.enterVerdict != null
        val exit = when {
            incarcerated -> ExitOutcome.INCARCERATED
            base.exitVerdict == EntryState.NOFIT -> ExitOutcome.USER_HANDLES
            else -> ExitOutcome.RECOVERABLE
        }
        val limit = if (incarcerated) IncarcLimit.STATE_TRANSITION else null
        return IncarcerationVerdict(
            input = input,
            base = base,
            incarcerated = incarcerated,
            exitOutcome = exit,
            incarcLimit = limit,
            findings = findings(input, incarcerated),
        )
    }

    /** 回流受阻时显度至少「明显」；通畅时不显（②）。 */
    fun expectedProminence(venous: VenousReturn): VeinProminenceTier =
        if (venous == VenousReturn.OBSTRUCTED) VeinProminenceTier.OBVIOUS else VeinProminenceTier.HIDDEN

    /** 鼓胀 → 颜色：越肿越偏紫（④，R3 联动的期望档）。 */
    fun expectedColor(swell: SwellTier): ColorTier = when (swell) {
        SwellTier.NONE -> ColorTier.NORMAL
        SwellTier.SLIGHT -> ColorTier.FLUSH
        SwellTier.OBVIOUS -> ColorTier.PURPLE_RED
        SwellTier.MARKED -> ColorTier.CYANOTIC
    }

    /** 皮肤张力 → 光泽：张力越高越亮（③，引 1066 五档）。 */
    fun expectedGloss(tension: TensionTier): GlossTier = when (tension) {
        TensionTier.LOW -> GlossTier.NONE
        TensionTier.MID -> GlossTier.MATTE
        TensionTier.HIGH -> GlossTier.SHEEN
    }

    /** 四体征与状态是否联动；不联动逐条记红（R3）。拆成小判据，避免单函数复杂度顶到硬墙。 */
    private fun findings(input: IncarcerationInput, incarcerated: Boolean): List<IncarcFinding> {
        val reds = listOfNotNull(
            runoffNotBlocked(input, incarcerated),
            veinNotShown(input),
            balanceNoBasis(input, incarcerated),
            glossNotRaised(input),
            colorAbnormal(input),
            colorNotRaised(input),
            noTiming(input, incarcerated),
        )
        return reds.ifEmpty {
            listOf(IncarcFinding(IncarcFindingState.PASS, "四体征联动", "青筋/鼓胀/颜色/时序与状态一致"))
        }
    }

    private fun runoffNotBlocked(input: IncarcerationInput, incarcerated: Boolean): IncarcFinding? =
        if (incarcerated && input.venousReturn == VenousReturn.NORMAL) {
            red("回流未阻", "嵌顿却判回流通畅（嵌顿必致回流受阻）")
        } else {
            null
        }

    private fun veinNotShown(input: IncarcerationInput): IncarcFinding? {
        val expected = expectedProminence(input.venousReturn)
        val shown = input.signs.vein.prominence
        return if (input.venousReturn == VenousReturn.OBSTRUCTED && shown.level < expected.level) {
            red("青筋不显", "回流受阻却青筋仅「${shown.label}」（应≥${expected.label}）")
        } else {
            null
        }
    }

    private fun balanceNoBasis(input: IncarcerationInput, incarcerated: Boolean): IncarcFinding? =
        if (incarcerated && input.signs.twoSidesSame && !input.signs.hasBalanceBasis) {
            red("鼓胀对称无依据", "卡压两侧（体内/体外）判成对称却无依据")
        } else {
            null
        }

    private fun glossNotRaised(input: IncarcerationInput): IncarcFinding? {
        val signs = input.signs
        return if (signs.gloss.level < expectedGloss(signs.skinTension).level) {
            red("光泽未升", "张力「${signs.skinTension.label}」却光泽仅「${signs.gloss.label}」")
        } else {
            null
        }
    }

    private fun colorAbnormal(input: IncarcerationInput): IncarcFinding? =
        if (input.signs.maxSwell == SwellTier.MARKED && input.signs.color == ColorTier.NORMAL) {
            red("颜色如常", "显著水肿却颜色如常")
        } else {
            null
        }

    private fun colorNotRaised(input: IncarcerationInput): IncarcFinding? {
        val signs = input.signs
        return if (signs.color.level < expectedColor(signs.maxSwell).level) {
            red("颜色未升", "鼓胀「${signs.maxSwell.label}」却颜色「${signs.color.label}」")
        } else {
            null
        }
    }

    private fun noTiming(input: IncarcerationInput, incarcerated: Boolean): IncarcFinding? =
        if (incarcerated && input.signs.timing == null) {
            red("无时序", "嵌顿场景不许无时间流逝")
        } else {
            null
        }

    private fun red(code: String, detail: String): IncarcFinding =
        IncarcFinding(IncarcFindingState.RED, code, detail)
}
