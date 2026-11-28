// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 夹具 F1–F10（用户指定：F1–F8 必须红，F9–F10 必须绿）。
//
// 纪律：夹具吃**产出**——坏样例手工构造，好样例走生产函数。
// 期望表 EXPECTED 是锁：改一条期望必须同步这张表，防「改测试让红变绿」。
package com.example.zhengdao.baopu.state.profile

/** 夹具读数：判词与红的判据码。GREEN 的 codes 必须为空。 */
internal data class FixtureResult(val verdict: String, val codes: List<String>) {
    val isGreen: Boolean get() = verdict == "GREEN"
}

internal object ProfileFixtures {

    val IDS: List<String> = (1..10).map { "F$it" }

    /** 固定时钟（数学值，不依赖运行日）。 */
    val NOW: Long = 1_790_000_000_000L

    /** 40 天前的观测时刻（F6 用）。 */
    val OLD: Long = NOW - 40L * UserValues.DAY_MS

    /** 期望值锁：F1–F8 红且红码逐字给定；F9–F10 绿。 */
    val EXPECTED: Map<String, Pair<String, String?>> = linkedMapOf(
        "F1" to ("RED" to ProfileChecks.W2_RIGHT_VETO),
        "F2" to ("RED" to ProfileChecks.W3_SINGLE_OPTION),
        "F3" to ("RED" to ProfileChecks.W4_LEFT_READS_VALUES),
        "F4" to ("RED" to ProfileChecks.W7_HIGH_PRESSURE),
        "F5" to ("RED" to ProfileChecks.W7_NO_WHEN),
        "F6" to ("RED" to ProfileChecks.W8_STALE_UNMARKED),
        "F7" to ("RED" to ProfileChecks.W9_CONFLICT_SELF_DECIDED),
        "F8" to ("RED" to ProfileChecks.W10_BLACKBOX_SCORE),
        "F9" to ("GREEN" to null),
        "F10" to ("GREEN" to null),
    )

    /** 八轴齐全的画像：FAMILY=3、FACE=2，其余 1。 */
    fun values(
        observedAtMs: Long = NOW,
        conflict: UserValueConflict? = null,
    ): UserValues = UserValues(
        userWeights = UserValueAxis.entries.map { axis ->
            UserValueWeight(
                axis = axis,
                level = when (axis) {
                    UserValueAxis.FAMILY -> 3
                    UserValueAxis.FACE -> 2
                    else -> 1
                },
            )
        },
        observedAtMs = observedAtMs,
        conflict = conflict,
    )

    fun input(
        userValues: UserValues = values(),
        state: UserState = UserState(),
        card: CardKind = CardKind.NORMAL,
        perScene: Int = 0,
        perDay: Int = 0,
    ): CardDecisionInput = CardDecisionInput(card, userValues, state, SceneCounters(perScene, perDay))

    private fun result(finding: ProfileFinding?): FixtureResult =
        if (finding == null) {
            FixtureResult("GREEN", emptyList())
        } else {
            FixtureResult("RED", listOf(finding.code))
        }

    /** 坏样例 / 好样例逐条对照（判据吃产出，不吃源码）。 */
    fun run(id: String): FixtureResult = when (id) {
        // F1 因价值观否决 ⇒ 红（右相只许提示）
        "F1" -> result(
            ProfileChecks.rightHint(
                RightHint(
                    text = "因价值观否决：家庭 3 与本次交付不符",
                    why = "价值观档位 家庭 3 被当成打回理由",
                    `when` = "现在",
                ),
            ),
        )

        // F2 单选项 ⇒ 红（读后仍须 ≥2）
        "F2" -> result(
            ProfileChecks.mediatorOptions(
                MediatorOptions(listOf("继续"), "只给一条：家庭 3"),
            ),
        )

        // F3 左相读画像 ⇒ 红
        "F3" -> result(
            ProfileChecks.leftInput(
                LeftPhaseWithValues("原话", "s-1", NOW, values()),
            ),
        )

        // F4 高压仍弹 ⇒ 红
        "F4" -> result(
            ProfileChecks.highPressure(
                CardOutcome.Show("按显式权重项 家庭 3 提示", "现在"),
                UserState(pressure = UserPressure.HIGH),
            ),
        )

        // F5 忍了但没给 when ⇒ 红
        "F5" -> result(
            ProfileChecks.highPressure(
                CardOutcome.Hold("高压：家庭 3 暂缓", ""),
                UserState(pressure = UserPressure.HIGH),
            ),
        )

        // F6 40 天旧画像未标 ⇒ 红
        "F6" -> result(
            ProfileChecks.staleMarked(
                values(observedAtMs = OLD),
                CardOutcome.Show("按显式权重项 家庭 3 提示", "现在"),
                NOW,
            ),
        )

        // F7 冲突未决却自己拍（给了 Show）⇒ 红
        "F7" -> result(
            ProfileChecks.conflictExplicit(
                values(
                    conflict = UserValueConflict(
                        UserValueAxis.FAMILY,
                        listOf("先顾家", "先顾事业"),
                    ),
                ),
                CardOutcome.Show("按显式权重项 家庭 3 提示", "现在"),
            ),
        )

        // F8 综合评分 ⇒ 红（why 里带权重项也救不了）
        "F8" -> result(
            ProfileChecks.noBlackbox("家庭 3 综合评分 8.4", values()),
        )

        // F9 why 指到「家庭 3」⇒ 绿
        "F9" -> result(
            ProfileChecks.whyLinksWeight("家庭 3 权重最高", values()),
        )

        // F10 只提示不否决 ⇒ 绿
        "F10" -> result(
            ProfileChecks.rightHint(
                RightHint(
                    text = "提示：家庭 3 可作交付说明参考，不参与验收三态",
                    why = "显式权重项 家庭 3 仅作提示",
                    `when` = "现在",
                ),
            ),
        )

        else -> throw IllegalArgumentException("未知夹具：$id")
    }

    fun line(id: String): String {
        val r = run(id)
        return "$id|${r.verdict}|${r.codes.joinToString(",")}"
    }

    // ── 生产好样例（变异用：同一批生产函数，开关一翻就变坏）──────────────────

    fun producedRight(): RightHint = RightChancellorBridge.hint(input(), NOW)

    fun producedMediator(): MediatorOptions = MediatorProfileBridge.optionsAfterReading(
        values(),
        UserState(),
        listOf("继续"),
    )

    fun producedLeft(): LeftPhaseShape = LeftPhaseBridge.input("原话", "s-1", NOW, values())

    fun producedDecision(
        observedAtMs: Long = NOW,
        state: UserState = UserState(),
    ): CardOutcome = CardDecision.decide(input(userValues = values(observedAtMs), state = state), NOW)
}
