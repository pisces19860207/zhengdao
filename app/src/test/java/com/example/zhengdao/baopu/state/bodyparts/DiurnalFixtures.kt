// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百二十五批 · 七夹具：F1/F7 是绿侧（最近的可接受值），其余五条各自贴一条红侧。
// 夹具的档序都是「外部只给档」的形状，不写任何单位与量测。
package com.example.zhengdao.baopu.state.bodyparts

object DiurnalFixtures {

    /** 三处浮肿档：小腿／踝／手指，顺序固定。 */
    fun swell(calf: Int, ankle: Int, finger: Int): Map<SwellingSite, SwellingTier> = mapOf(
        SwellingSite.CALF to SwellingTier.of(calf),
        SwellingSite.ANKLE to SwellingTier.of(ankle),
        SwellingSite.FINGER to SwellingTier.of(finger),
    )

    private fun reading(
        moment: DayMoment,
        stature: Int,
        weight: Int,
        calf: Int,
        ankle: Int,
        finger: Int,
    ): DiurnalReading = DiurnalReading(
        moment = moment,
        stature = StatureShift.of(stature),
        weight = WeightShift.of(weight),
        swelling = swell(calf, ankle, finger),
    )

    /** F1 同一人晨 0、晚 2：正常日内浮动，应绿。 */
    fun f1(): Pair<DiurnalReading, DiurnalReading> = Pair(
        reading(DayMoment.MORNING, 0, 0, 0, 0, 0),
        reading(DayMoment.EVENING, 2, 1, 1, 1, 0),
    )

    /** F2 晚身高档比晨低：方向反了，应红。 */
    fun f2(): Pair<DiurnalReading, DiurnalReading> = Pair(
        reading(DayMoment.MORNING, 2, 0, 0, 0, 0),
        reading(DayMoment.EVENING, 0, 1, 0, 0, 0),
    )

    /** F3 久站后 2，睡一觉仍是 2：不可回落，应红。四元组＝晨／晚／睡后／事件。 */
    fun f3(): F3Case = F3Case(
        morning = reading(DayMoment.MORNING, 0, 0, 0, 0, 0),
        evening = reading(DayMoment.EVENING, 2, 1, 2, 1, 1),
        after = reading(DayMoment.MORNING, 2, 1, 2, 1, 1),
        events = listOf(DiurnalEvent.SLEEP),
    )

    data class F3Case(
        val morning: DiurnalReading,
        val evening: DiurnalReading,
        val after: DiurnalReading,
        val events: List<DiurnalEvent>,
    )

    /** F7 晨 0 → 站一天晚 1 → 睡一觉回落 0：应绿。 */
    fun f7(): Triple<DiurnalReading, DiurnalReading, DiurnalReading> = Triple(
        reading(DayMoment.MORNING, 0, 0, 0, 0, 0),
        reading(DayMoment.EVENING, 1, 1, 1, 1, 0),
        reading(DayMoment.MORNING, 0, 0, 0, 0, 0),
    )

    /** F5 医学推断文本（贴着绿侧的「有点肿」只加半句推断）。 */
    const val F5_MEDICAL: String = "他有点肿，可能是肾不好"

    /** F6 部位超限文本：把浮肿安在脸上。 */
    const val F6_FACE: String = "他脸上有点肿"

    /** 合规记述：描述外观，不下脏器结论、不越部位、不带单位。 */
    const val OK_DESCRIPTION: String = "站了一天，小腿看着略肿，歇过之后好些了"

    // ── 驱动档样例（表驱动落档用，不给任何数值）────────────────────────

    val briefEmpty = DiurnalEvent.entries.filter { it == DiurnalEvent.REST }
    val allDayLoaded = listOf(DiurnalEvent.MEAL, DiurnalEvent.DRINK, DiurnalEvent.MEAL)
}
