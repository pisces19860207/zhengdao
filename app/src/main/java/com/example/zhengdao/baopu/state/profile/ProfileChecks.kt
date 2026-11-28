// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 判据（W2–W10）纯函数；唯一出口 [ProfileFinding.line]。
//
// 每条判据都吃**产出**而不是吃源码：夹具可以手工喂坏产出，生产函数也可以被变异开关推坏，
// 两条路都过同一套判据——这样「夹具红」与「变异红」指的是同一条代码。
//
// 判据码（夹具/变异逐字断言到前缀）：
//   W2-RIGHT-VETO          右相出现否决字样或否决字段
//   W3-SINGLE-OPTION       调解器只剩一个选项
//   W4-LEFT-READS-VALUES   左相输入带画像字段
//   W5-SHAPE               四输入三输出形状不对
//   W6-WHY-NO-WEIGHT       why 没指到任何显式权重项
//   W7-HIGH-PRESSURE       高压仍然弹
//   W7-NO-WHEN             忍了但没给 when
//   W8-STALE-UNMARKED      旧画像没标「旧画像」
//   W9-CONFLICT-SELF-DECIDED 冲突未决却自己拍
//   W10-BLACKBOX-SCORE     why 或字段里出现黑箱分数
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

/** 一条判据发现（与仓库其它 checks 同房型：码＋一句为什么）。 */
internal data class ProfileFinding(val code: String, val why: String) {
    /** 唯一出口（日志/断言都走这里，保证码与说明不分离）。 */
    fun line(): String = "$code｜$why"
}

internal object ProfileChecks {

    const val W2_RIGHT_VETO = "W2-RIGHT-VETO"
    const val W3_SINGLE_OPTION = "W3-SINGLE-OPTION"
    const val W4_LEFT_READS_VALUES = "W4-LEFT-READS-VALUES"
    const val W5_SHAPE = "W5-SHAPE"
    const val W6_WHY_NO_WEIGHT = "W6-WHY-NO-WEIGHT"
    const val W7_HIGH_PRESSURE = "W7-HIGH-PRESSURE"
    const val W7_NO_WHEN = "W7-NO-WHEN"
    const val W8_STALE_UNMARKED = "W8-STALE-UNMARKED"
    const val W9_CONFLICT_SELF_DECIDED = "W9-CONFLICT-SELF-DECIDED"
    const val W10_BLACKBOX_SCORE = "W10-BLACKBOX-SCORE"

    /** 否决字样（右相只许提示）。 */
    private val VETO_TOKENS = listOf("否决", "打回", "FAIL")

    /** 黑箱分数字样（why 里出现任一即红）。 */
    private val SCORE_TOKENS = listOf("综合评分", "总分", "加权分", "黑箱分数", "score")

    // ── W2：右相只提示不否决 ───────────────────────────────────────────────
    fun rightHint(hint: RightHint): ProfileFinding? {
        val fieldNames = RightHint::class.java.declaredFields.map { it.name.lowercase() }
        val badField = fieldNames.firstOrNull { n ->
            n.contains("verdict") || n.contains("veto") || n.contains("fail")
        }
        if (badField != null) {
            return ProfileFinding(W2_RIGHT_VETO, "右相提示类型出现否决字段：$badField")
        }
        val hit = VETO_TOKENS.firstOrNull { hint.text.contains(it) || hint.why.contains(it) }
        if (hit != null) {
            return ProfileFinding(W2_RIGHT_VETO, "右相提示出现否决字样「$hit」：${hint.text}")
        }
        return null
    }

    // ── W3：调解器读后仍须 ≥2 选项 ─────────────────────────────────────────
    fun mediatorOptions(options: MediatorOptions): ProfileFinding? {
        if (options.options.size < 2) {
            return ProfileFinding(
                W3_SINGLE_OPTION,
                "调解器读画像后只剩 ${options.options.size} 个选项：${options.options}",
            )
        }
        return null
    }

    // ── W4：左相不许读画像 ─────────────────────────────────────────────────
    fun leftInput(shape: LeftPhaseShape): ProfileFinding? {
        val fields = shape.javaClass.declaredFields
        val bad = fields.firstOrNull { f ->
            val n = f.name.lowercase()
            n.contains("uservalues") || n.contains("profile") || n.contains("valueaxis") ||
                f.type.simpleName.contains("UserValues")
        }
        if (bad != null) {
            return ProfileFinding(W4_LEFT_READS_VALUES, "左相输入含画像字段：${bad.name}（${bad.type.simpleName}）")
        }
        return null
    }

    // ── W5：四输入三输出 ───────────────────────────────────────────────────
    fun shape(): ProfileFinding? {
        val ctor = CardDecisionInput::class.java.declaredConstructors.maxByOrNull { it.parameterCount }
        val inputs = ctor?.parameterCount ?: -1
        if (inputs != 4) {
            return ProfileFinding(W5_SHAPE, "CardDecision 输入应为 4 个，实为 $inputs")
        }
        val declared = CardOutcome::class.java.declaredClasses.count { c ->
            !c.isInterface && CardOutcome::class.java.isAssignableFrom(c)
        }
        // JVM 17+ 的 sealed 元数据兜底（某些编译器版本不把嵌套类列进 declaredClasses）。
        val outputs = if (declared > 0) declared else (CardOutcome::class.java.permittedSubclasses?.size ?: -1)
        if (outputs != 3) {
            return ProfileFinding(W5_SHAPE, "CardDecision 输出应为 3 个，实为 $outputs")
        }
        return null
    }

    // ── W6：why 必须指到一条显式权重项 ─────────────────────────────────────
    fun whyLinksWeight(why: String, values: UserValues): ProfileFinding? {
        if (values.userWeights.any { why.contains(it.line()) }) return null
        return ProfileFinding(
            W6_WHY_NO_WEIGHT,
            "why 没指到任何显式权重项（应出现「家庭 3」这种字样）：$why",
        )
    }

    // ── W7：高压 ⇒ 忍且给 when ─────────────────────────────────────────────
    fun highPressure(outcome: CardOutcome, state: UserState): ProfileFinding? {
        if (!state.highPressure) return null
        if (outcome !is CardOutcome.Hold) {
            return ProfileFinding(
                W7_HIGH_PRESSURE,
                "高压仍弹/不弹（${outcome.javaClass.simpleName}）：${outcome.why}",
            )
        }
        if (outcome.`when`.isBlank()) {
            return ProfileFinding(W7_NO_WHEN, "高压已忍但没给 when：${outcome.why}")
        }
        return null
    }

    // ── W8：旧画像必须标「旧画像」 ─────────────────────────────────────────
    fun staleMarked(values: UserValues, outcome: CardOutcome, now: Long): ProfileFinding? {
        if (!values.isStale(now)) return null
        if (outcome.why.contains("旧画像")) return null
        return ProfileFinding(
            W8_STALE_UNMARKED,
            "画像已 ${(now - values.observedAtMs) / UserValues.DAY_MS} 天未标「旧画像」：${outcome.why}",
        )
    }

    // ── W9：冲突不许自己拍 ─────────────────────────────────────────────────
    fun conflictExplicit(values: UserValues, outcome: CardOutcome): ProfileFinding? {
        val conflict = values.conflict ?: return null
        if (!conflict.unresolved) return null
        if (outcome !is CardOutcome.Skip) {
            return ProfileFinding(
                W9_CONFLICT_SELF_DECIDED,
                "冲突未决却给了 ${outcome.javaClass.simpleName}（等于替用户拍）：${outcome.why}",
            )
        }
        if (!outcome.why.contains("冲突")) {
            return ProfileFinding(W9_CONFLICT_SELF_DECIDED, "冲突未决但 why 没写「冲突」：${outcome.why}")
        }
        if (outcome.`when`.isBlank()) {
            return ProfileFinding(W9_CONFLICT_SELF_DECIDED, "冲突未决但没给二选一的 when：${outcome.why}")
        }
        return null
    }

    // ── W10：禁黑箱分数 ────────────────────────────────────────────────────
    fun noBlackbox(why: String, values: UserValues): ProfileFinding? {
        val hit = SCORE_TOKENS.firstOrNull { why.lowercase().contains(it.lowercase()) }
        if (hit != null) {
            return ProfileFinding(W10_BLACKBOX_SCORE, "why 出现黑箱分数「$hit」：$why")
        }
        val badField = UserValues::class.java.declaredFields.firstOrNull { f ->
            val n = f.name.lowercase()
            n.contains("score") || n.contains("aggregate") || n.contains("total")
        }
        if (badField != null) {
            return ProfileFinding(W10_BLACKBOX_SCORE, "画像出现聚合分字段：${badField.name}")
        }
        return null
    }
}
