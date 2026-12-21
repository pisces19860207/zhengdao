// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十一批 · 高惊异上行口：世界模型先押一步，兑现后**只把高 surprise 的一行**
// 交给反思/回看链（注入 sink，默认 no-op）。只报不裁决——sink 收到的是一行可读文本，
// 不含任何 verdict/veto/apply/裁决/处置；不改判定、不打断主流程、不落盘、不读时钟。
package com.example.zhengdao.baopu.predictive

/** 反思/回看链的接收口：一行文本。默认 no-op = 没装配链时静默，不影响主流程。 */
internal typealias SurpriseSink = (String) -> Unit

/**
 * 预测编码上行器（进程内、纯内存、零 IO、零时钟）。
 *
 * 一次 [observe] = 先押 [PredictiveCoding.predict]、再兑现 [PredictiveCoding.surprise]：
 *   · 高惊异 ⇒ 生成一行经 [sink] 上行，并留在 [snapshotLine] 供门面只读回显；
 *   · 低惊异 / UNKNOWN ⇒ 不调 sink（不刷屏），计数在 [suppressed] / [unknowns]。
 * 计数与快照可用 [resetForTest] 清零；本类无 threading 保证，单线程调用。
 */
internal class PredictiveReporter {

    private var lastReportLine: String? = null
    private var reports = 0L
    private var suppressed = 0L
    private var unknowns = 0L

    /**
     * 押一步并兑现。返回本次惊异读数（含 tier/delta，供调用方只读查看）。
     *
     * @param beat 场景拍号（调用方给，本类不读时钟）
     * @param previous 上一拍已给档位（缺的维不在此列）
     * @param actual 本拍实际档位
     * @param sink 反思/回看链接收口；仅高惊异时被调用一次
     */
    fun observe(
        beat: Int,
        previous: List<PredictiveLevel>,
        actual: List<PredictiveLevel>,
        sink: SurpriseSink = {},
    ): SurpriseReading {
        val prediction = PredictiveCoding.predict(beat, previous)
        val reading = PredictiveCoding.surprise(prediction, actual)
        when {
            reading.tier == SurpriseTier.UNKNOWN -> unknowns++
            reading.report -> {
                val line = PredictiveCoding.reportLine(reading)
                if (line != null) {
                    lastReportLine = line
                    reports++
                    sink(line)
                }
            }
            else -> suppressed++
        }
        return reading
    }

    /** 只读回显：最近一次上行的一行；从未上行 ⇒ `[预测编码] absent`。 */
    fun snapshotLine(): String = lastReportLine ?: PredictivePolicy.ABSENT_LINE

    fun reportCount(): Long = reports
    fun suppressedCount(): Long = suppressed
    fun unknownCount(): Long = unknowns

    /** 测试专用：清计数与快照（谁用谁还；与 283/950 的 resetForTest 同一条链路）。 */
    fun resetForTest() {
        lastReportLine = null
        reports = 0L
        suppressed = 0L
        unknowns = 0L
    }

    companion object {
        /** 进程内唯一实例：世界模型/SimStep 只读出口取这同一份行（与 1444 影子同构）。 */
        val shared = PredictiveReporter()
    }
}
