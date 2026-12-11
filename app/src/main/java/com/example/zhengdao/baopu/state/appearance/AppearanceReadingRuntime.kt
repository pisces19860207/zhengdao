// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十五批 · 外观读数接生产消费（1042 判定结果的第一个生产读者）。
//
// 1095 把三源索引装满了，1042 判得出 `Present/Absent` 与 `GREEN/HUMAN/RED`，可**没有一处生产代码读它**：
// `git grep '\.reading(' -- app/src/main` 除定义与注释外零命中，只有 `AppearanceWiringTest` 自己在调。
// 本文件就是那一刀，只做三件事：
//   · 挂缝：`install(readings)` 把「每个已索引角色一行」的贡献者注册进 738 尾部
//     （[CalibrationWiring.addBodyLine]，852／995／1103／1106 同一条通路，**不另开缝**）；
//   · 取读数：`readings()` 现取一次批量快照——角色集合与三源状态由 1095 的 `AppearanceAssembly.readings()`
//     一次给全（三个 provider 各只调一次，见那边的注释：597 的 readIndex 会逐图真解码）；
//   · 出行：`lines()` 是唯一出口，逐字用 1042 自己的 `line()`——本层不重算、不改判、不换档名。
//
// 为什么只出 `line()` 而不自己拼一句话：`line()` 是 1042 写死的稳定快照（只出 id 与计数、不出值，
// 隐私面），冲突时它自己就带 `conflict=n|verdict=RED`。装配层再拼一遍＝第二处渲染同一件事，
// 迟早两处说法不一。**判红照旧判红**：本层一个字都不放宽，也不替人裁（needsHuman 仍归人）。
//
// 房型照 995 [com.example.zhengdao.baopu.state.bodyparts.ProportionRuntime]／1103 GenitalShapeRuntime：
// install 挂缝、detach 即回滚、resetForTest 与 detach 同效；未装配 ⇒ 738 那条 provider 返回空表
// ⇒ 主链输出与「没有本单」逐字节一致。本文件不读盘、不读时钟、不调模型（读源在装配层）。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.authz.ActionStepClock
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.injection.InjectionLine
import com.example.zhengdao.baopu.injection.InjectionLineIds
import com.example.zhengdao.baopu.injection.InjectionLines
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * 1042 的外观读数在写作链上的唯一接口。
 *
 * 三档行为，一条一条写清：
 * · 未装配／三源都没索引到人 ⇒ 空表，不注空行、不注「未设定」这种话；
 * · 读源整体抛错 ⇒ 当这一轮没有（只在回执里记下失败类型），不把异常带进主链；
 * · 有读数 ⇒ 每个角色恰好一行 `[外观读数] <1042 的 line()>`，冲突的那一行里 verdict=RED 照旧在。
 */
internal object AppearanceReadingRuntime {

    /** 注入行头。与 852 的 `[外观]` 不同族（那是卡摘要），本行是**互校结论**。 */
    const val LINE_HEAD = "[外观读数]"

    /** 回执行标签——判据 R1 要在回执里 grep 到的就是它。 */
    const val TRACE_TAG = "[appearance-read]"

    /** 回执只留最近这些条（与 852／995／1103 同口径；本层不写盘，落盘归装配方给的 traceSink）。 */
    private const val TRACE_KEEP = 64

    /** 读数缝：一次给全所有已索引角色的读数。null／未装配 ⇒ 空表（与没有本单逐字节一致）。 */
    @Volatile
    private var readingsSource: (() -> List<AppearanceReading>)? = null

    /** 回执出口：装配方可接到日志；null ⇒ 只留内存回执。 */
    @Volatile
    var traceSink: ((String) -> Unit)? = null

    /**
     * 738 尾部要的那个 0..n 行贡献者。
     * **存成字段而不是每次现取函数引用**：`detach()` 要按同一性把它从缝里摘掉，
     * 而 bound callable reference 每次求值都是新对象。
     */
    val provider: () -> List<String> = { lines() }

    private val receipts = ConcurrentLinkedDeque<String>()

    /**
     * 一千一百五十八批：同轮同因只报一次的占号位。
     *
     * 轮号取 [ActionStepClock]（全仓唯一的轮钟，`RunEngine` 每轮入口 `beginRound`）；
     * 这里只 `peek` 只读不领号——外观读数层绝不碰授权链的号。
     * 键是 `(轮号, 原因)`：同轮同一原因再炸只当没看见；换轮自动放行，
     * 不靠时间戳、不靠连续计数猜「轮」。
     */
    private val failureLock = Any()
    private var reportedFailure: Pair<Int, String>? = null

    /**
     * 一次装配：把 1042 的判定结果挂进 738 尾部（纯追加，不动 722 三行与 L1/L2 预算）。
     * 读数缝不给 ⇒ 只挂空提供者 ⇒ 与「没有本单」逐字节一致。
     */
    fun install(
        readings: (() -> List<AppearanceReading>)? = null,
        trace: ((String) -> Unit)? = null,
    ) {
        readingsSource = readings
        traceSink = trace
        synchronized(failureLock) { reportedFailure = null }
        CalibrationWiring.addBodyLine(provider)
    }

    /** 回滚位：与没有本单逐字节一致。 */
    fun detach() {
        CalibrationWiring.removeBodyLine(provider)
        readingsSource = null
        traceSink = null
        synchronized(failureLock) { reportedFailure = null }
        receipts.clear()
    }

    /** 测试复位：与 detach 同效。 */
    fun resetForTest() = detach()

    /**
     * 现取一轮读数（顺序由装配层的角色排序决定，两跑逐字一致）。
     * 读源抛错 ⇒ 当这一轮没有，只在回执里留一条失败类型——**不把异常带进主链**。
     */
    fun readings(): List<AppearanceReading> {
        val source = readingsSource ?: return emptyList()
        return runCatching { source() }.getOrElse { t ->
            reportFailureOnce(t.javaClass.simpleName)
            emptyList()
        }
    }

    /**
     * 1158 的失败回执：`[外观读数] 读取失败：<原因>（本轮无外观读数）`。
     *
     * 去重与发送分开：锁内只占 `(轮号, 原因)` 这个号，`traceSink` 在锁外调——
     * 接收者（工具审计账）可能重入本层，锁内调用会自己咬自己。
     * **不抛、不返回失败、不改读数**：调用方照旧拿空表走完本轮（R3 不阻断）。
     */
    private fun reportFailureOnce(reason: String) {
        val key = ActionStepClock.peek("").roundId to reason
        val fresh = synchronized(failureLock) {
            if (reportedFailure == key) false else {
                reportedFailure = key
                true
            }
        }
        if (fresh) trace("$LINE_HEAD 读取失败：$reason（本轮无外观读数）")
    }

    /** 738 尾部的一行（每个已索引角色恰好一行）。 */
    fun lines(): List<String> {
        val readings = readings()
        if (readings.isEmpty()) return emptyList()
        val out = InjectionLines.render(readings.map { reading ->
            InjectionLine(
                id = InjectionLineIds.APPEARANCE_READ,
                title = LINE_HEAD,
                content = reading.line(),
                source = "1042",
                // 1042 的 Absent 自带理由：显式进 absentReason，不改既有输出字节。
                absentReason = (reading as? AppearanceReading.Absent)?.reason ?: "",
            )
        })
        out.forEach { trace(it) }
        return out
    }

    /** 内存回执（最近的一条都不丢，只截尾 [TRACE_KEEP] 条）。 */
    fun receiptLines(): List<String> = receipts.toList()

    private fun trace(line: String) {
        receipts.addLast(line)
        while (receipts.size > TRACE_KEEP) receipts.pollFirst()
        runCatching { traceSink?.invoke(line) }
    }
}
