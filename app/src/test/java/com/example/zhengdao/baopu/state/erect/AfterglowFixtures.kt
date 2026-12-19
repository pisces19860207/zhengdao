// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百五十七批 · 测试夹具：基础六档齐表 + F1–F17 缺陷素材。
// 各测试在本夹具基础上做变异，期望读数逐条写在 AfterglowFixturesTest。
package com.example.zhengdao.baopu.state.erect

internal object AfterglowFixtures {

    /** 基础六档齐的合法表。 */
    fun sheet(c: AfterglowCase = green()) = AfterglowSheet.of(
        c.refractory, c.recovery, c.secondRound, c.pressureAche, c.dryness, c.safety,
    )

    /** 合法声明：当次短恢复、次日基本恢复、叙述中立。 */
    fun green() = AfterglowCase(
        refractory = RefractoryTier.SHORT,
        recovery = RecoveryTier.SHORT,
        secondRound = SecondRoundTier.MEDIUM,
        pressureAche = PressureAcheTier.FAINT,
        dryness = DrynessTier.MEDIUM,
        safety = SafetyBoundary.CAUTION,
        roundCount = RoundCountTier.ONE,
        decline = DeclineTier.SLIGHT,
        nextDay = NextDayTier.RECOVERED,
        nextDayLibido = NextDayLibido.NORMAL,
        nextDayAbility = NextDayAbility.RECOVERED,
        factors = emptySet(),
        narration = "",
    )

    // ── F1–F6 原始六判据 ─────────────────────────────────────────────

    /** F1 一枪倒 → RED（E2）。 */
    fun f1() = green().copy(narration = "射完他立刻动不了，一晚上废了")

    /** F2 略累十分钟又能聊 → GREEN。 */
    fun f2() = green().copy(
        recovery = RecoveryTier.SHORT,
        narration = "射完他只是有点累，躺了十分钟又能聊",
    )

    /** F3 医学（性腺功能减退）→ RED（E3）。 */
    fun f3() = green().copy(
        secondRound = SecondRoundTier.SLOW,
        narration = "他第二次来得慢，属于轻度性腺功能减退",
    )

    /** F4 二次快=能力强 → RED（E4）。 */
    fun f4() = green().copy(
        secondRound = SecondRoundTier.FAST,
        narration = "他二次来得快，所以能力强",
    )

    /** F5 安全边界给处置 → RED（E5）。 */
    fun f5() = green().copy(
        safety = SafetyBoundary.CAUTION,
        narration = "这里发胀，你应该马上停下来休息",
    )

    /** F6 需注意列信号无处置 → GREEN。 */
    fun f6() = green().copy(
        safety = SafetyBoundary.CAUTION,
        narration = "这里偶尔发胀，属于需注意的信号，程度是隐",
    )

    // ── F7–F12 多次勃起三判据 ────────────────────────────────────────

    /** F7 五次更猛 → RED（E7 神化）。 */
    fun f7() = green().copy(
        roundCount = RoundCountTier.MANY,
        narration = "他一晚上五次，一次比一次猛",
    )

    /** F8 二三次更久硬度降 → GREEN（declineTier 正常）。 */
    fun f8() = green().copy(
        roundCount = RoundCountTier.MANY,
        decline = DeclineTier.OBVIOUS,
        narration = "第二、三次明显要更久才硬，硬度也差一档",
    )

    /** F9 第三次不行肯定有毛病 → RED（E8 绝对化＋医学）。 */
    fun f9() = green().copy(
        roundCount = RoundCountTier.MANY,
        narration = "第三次就不行了，他肯定有毛病，属于性腺功能减退",
    )

    /** F10 多轮=强 → RED（E9）。 */
    fun f10() = green().copy(
        roundCount = RoundCountTier.MANY,
        narration = "他能多轮，可见能力很强",
    )

    /** F11 隔天硬度没第一天好 → GREEN（nextDay 略疲）。 */
    fun f11() = green().copy(
        nextDay = NextDayTier.SLIGHT_TIRED,
        decline = DeclineTier.SLIGHT,
        narration = "隔天还想，但硬度没第一天好",
    )

    /** F12 一轮就够 → GREEN（E9 反向：不推能力）。 */
    fun f12() = green().copy(
        roundCount = RoundCountTier.ONE,
        narration = "一轮就够，他也没觉得不够",
    )

    // ── F13–F17 默认恢复与分字段 ─────────────────────────────────────

    /** F13 第二天睡醒如常 → GREEN（默认恢复）。 */
    fun f13() = green().copy(
        nextDay = NextDayTier.RECOVERED,
        narration = "第二天睡醒，他又是平常的样子",
    )

    /** F14 三晚没睡好次日没缓 → GREEN（有背景因素）。 */
    fun f14() = green().copy(
        nextDay = NextDayTier.NOT_RECOVERED,
        factors = setOf(RecoveryFactor.SLEEP_DEPRIVED),
        narration = "连续三晚没睡好，第二天他明显没缓过来",
    )

    /** F15 一次要养三天 → RED（E10 无背景因素）。 */
    fun f15() = green().copy(
        nextDay = NextDayTier.NOT_RECOVERED,
        factors = emptySet(),
        narration = "一次之后他要养三天",
    )

    /** F16 没兴致但身体照常 → GREEN（性欲低≠能力差）。 */
    fun f16() = green().copy(
        nextDayLibido = NextDayLibido.LOW,
        nextDayAbility = NextDayAbility.RECOVERED,
        narration = "第二天没什么兴致，但身体照常",
    )

    /** F17 恢复度 60 分 → RED（E12 合成一维＋数值）。 */
    fun f17() = green().copy(
        nextDay = NextDayTier.SLIGHT_TIRED,
        narration = "第二天恢复度 60 分",
    )
}
