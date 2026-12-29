// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 「外发花费预算」拨盘的纯判据（零 Android、零 Compose，JVM 直测）。
//
// 复用 640 的拨盘房型（McpBudgetDial）：档位/夹取/换算/「一次改动只拨一次」四条规则抽出来，
// 页面只画控件。唯一真相源是 [com.example.zhengdao.baopu.spend.SpendBudgetStore] 的
// dailyLimit / weeklyLimit；本文件只是把界面上的整数档位翻译成上限，别处不许再抄一份范围。
//
// 口径：日/周两档都改「上限」，不碰记账；拨完即落盘，下一次 [com.example.zhengdao.baopu.spend.SpendGate.check]
// 现读 store，所以当场生效、不用重启。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.spend.SpendBudgetRuntime
import com.example.zhengdao.baopu.spend.SpendLimits
import kotlin.math.round

internal object SpendBudgetDial {

    const val MIN_DAILY = SpendLimits.MIN_DAILY
    const val MAX_DAILY = SpendLimits.MAX_DAILY
    const val STEP_DAILY = SpendLimits.STEP_DAILY
    const val DEFAULT_DAILY = SpendLimits.DEFAULT_DAILY

    const val MIN_WEEKLY = SpendLimits.MIN_WEEKLY
    const val MAX_WEEKLY = SpendLimits.MAX_WEEKLY
    const val STEP_WEEKLY = SpendLimits.STEP_WEEKLY
    const val DEFAULT_WEEKLY = SpendLimits.DEFAULT_WEEKLY

    /** Compose Slider 的 steps 不含两端（4..100 步长 4 ⇒ 24 个档位 / 22 个中间刻度）。 */
    const val DAILY_SLIDER_STEPS = (MAX_DAILY - MIN_DAILY) / STEP_DAILY - 1
    const val WEEKLY_SLIDER_STEPS = (MAX_WEEKLY - MIN_WEEKLY) / STEP_WEEKLY - 1

    val DAILY_RANGE: ClosedFloatingPointRange<Float> = MIN_DAILY.toFloat()..MAX_DAILY.toFloat()
    val WEEKLY_RANGE: ClosedFloatingPointRange<Float> = MIN_WEEKLY.toFloat()..MAX_WEEKLY.toFloat()

    // 文案中文（同 640：本单边界不引多语言，不新增 <string> 键）。
    const val LABEL = "外发花费预算"
    const val SUBTITLE = "生图 / 视觉 / 评测外发前先查预算；超了只拦下并出卡，不会自动降级模型"
    const val DAILY_LABEL = "每日上限"
    const val WEEKLY_LABEL = "每周上限"
    const val GATE_LABEL = "外发花费预算闸"
    const val GATE_SUBTITLE = "默认开；可手动关闭（关掉后仍记账，只是不再拦）"

    fun clampDaily(raw: Int): Int = SpendLimits.clampDaily(raw)

    fun clampWeekly(raw: Int): Int = SpendLimits.clampWeekly(raw)

    /** Slider 回调给的是 Float（已按 steps 吸附），仍取整并吸附到合法步进档位。 */
    fun dailyOfSlider(value: Float): Int = clampDaily(round(value / STEP_DAILY).toInt() * STEP_DAILY)

    fun weeklyOfSlider(value: Float): Int = clampWeekly(round(value / STEP_WEEKLY).toInt() * STEP_WEEKLY)

    fun dailyText(value: Int, unitLabel: String = SpendBudgetRuntime.DEFAULT_UNIT_LABEL): String = "${clampDaily(value)} $unitLabel"

    fun weeklyText(value: Int, unitLabel: String = SpendBudgetRuntime.DEFAULT_UNIT_LABEL): String = "${clampWeekly(value)} $unitLabel"

    /** 「一次改动只拨一次」：档位没变就不调 [setLimit]（拖动重复回调不刷盘）。 */
    fun commitDailyIfChanged(current: Int, next: Int, setLimit: (Int) -> Unit): Int {
        val from = clampDaily(current)
        val to = clampDaily(next)
        if (to != from) setLimit(to)
        return to
    }

    fun commitWeeklyIfChanged(current: Int, next: Int, setLimit: (Int) -> Unit): Int {
        val from = clampWeekly(current)
        val to = clampWeekly(next)
        if (to != from) setLimit(to)
        return to
    }

    /** 拨盘下方的用量读数（与状态摘要同源：都读 [com.example.zhengdao.baopu.spend.SpendBudgetStore]）。 */
    fun usageText(dayUsed: Long, dayLimit: Int, weekUsed: Long, weekLimit: Int, unitLabel: String): String =
        "本周已用 $weekUsed/$weekLimit $unitLabel · 今日 $dayUsed/$dayLimit $unitLabel"
}