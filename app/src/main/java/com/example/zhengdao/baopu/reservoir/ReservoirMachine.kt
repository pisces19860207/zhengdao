// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 共享稀疏 reservoir 本体（固定权 · 事件驱动 · 有界 carry）。
//
// 一轮的动作：
//   1. 从上一轮 carry 解压出膜电位/迹（跨轮只留压缩状态）；
//   2. 逐事件：安静事件跳过（零步进）；活跃事件把 8 通道输入投射到固定靶点，跑 4 步；
//   3. 每窗口至多 1200 步；到顶先压缩一半再翻窗，状态永远有界；
//   4. 出口：新的压缩 carry ＋ 16 维低维池化特征（给共享 readout，不按候选重建网）。
// 固定权：拓扑只由 (n, seed) 决定，运行期没有任何权重更新路径。
package com.example.zhengdao.baopu.reservoir

internal class ReservoirRound(
    val carry: ReservoirCarry,
    val features: FloatArray,
    val activeEvents: Int,
    val quietEvents: Int,
    val steps: Int,
    val skipped: Boolean,
    val windowsRolled: Int,
)

internal class ReservoirMachine(
    val n: Int = ReservoirParams.N_DEFAULT,
    val seed: Long = ReservoirParams.SEED,
) {

    init {
        require(ReservoirParams.support(n)) { "不支持的 reservoir 规模：$n" }
    }

    /** 冻结的固定随机拓扑（只读；运行期不改）。 */
    val topology: ReservoirTopology = ReservoirTopology(n, seed)

    private class Working(
        val n: Int,
    ) {
        val v = FloatArray(n)
        val trace = FloatArray(n)
        val refrac = ByteArray(n)
        var prev = BooleanArray(n)
        var cur = BooleanArray(n)
        var windowSteps = 0
        var windows = 0
    }

    private class EventSteps(val steps: Int, val rolled: Int)

    fun topologyDigest(): Long = topology.digest()

    /**
     * 跑一轮事件流。[carryIn] 为 null ⇒ 从空状态起跑（新 session）。
     * 全安静/空事件轮 ⇒ [ReservoirRound.skipped] 为 true，carry 原样返回，步数 0。
     */
    fun runRound(events: List<TemporalEvent>, carryIn: ReservoirCarry? = null): ReservoirRound {
        val base = carryIn ?: ReservoirCarry.zero(n)
        require(base.n == n) { "carry 规模 ${base.n} 与本机 $n 不一致" }
        val work = Working(n)
        decode(base, work)
        val drive = FloatArray(n)
        var active = 0
        var quiet = 0
        var steps = 0
        var rolled = 0
        for (event in events) {
            if (!event.isActive()) {
                quiet++
                continue
            }
            active++
            val result = runActiveEvent(event.channels(), work, drive)
            steps += result.steps
            rolled += result.rolled
        }
        if (active == 0) {
            return ReservoirRound(base, featuresFromTrace(work.trace), 0, quiet, 0, true, 0)
        }
        val carryOut = ReservoirCarry(
            n = n,
            vQ = quantizeV(work.v),
            traceQ = quantizeTrace(work.trace),
            windowSteps = work.windowSteps,
            totalSteps = base.totalSteps + steps,
            windows = work.windows,
            activeEvents = base.activeEvents + active,
            quietEvents = base.quietEvents + quiet,
        )
        return ReservoirRound(carryOut, featuresFromTrace(work.trace), active, quiet, steps, false, rolled)
    }

    /** 结构内存（字节，不含 JVM 对象头）：拓扑 + 工作态 + 一份 carry。 */
    fun memoryBytes(): Int {
        val topo = topology.pre.size * 2 + topology.weight.size * 4 +
            ReservoirParams.CHANNELS * ReservoirParams.INPUT_FAN_IN * 8
        val work = n * (4 + 4 + 1 + 1 + 1 + 4)
        return topo + work + 2 * n + ReservoirParams.CARRY_HEADER_BYTES
    }

    private fun decode(base: ReservoirCarry, work: Working) {
        for (i in 0 until n) {
            work.v[i] = ReservoirCarry.dequantizeSigned(base.vQ[i])
            work.trace[i] = ReservoirCarry.dequantizeUnit(base.traceQ[i])
        }
        work.windowSteps = base.windowSteps
        work.windows = base.windows
    }

    private fun runActiveEvent(channels: FloatArray, work: Working, drive: FloatArray): EventSteps {
        projectInput(channels, drive)
        java.util.Arrays.fill(work.prev, false)
        var rolled = 0
        repeat(ReservoirParams.STEPS_PER_EVENT) {
            if (work.windowSteps >= ReservoirParams.MAX_STEPS_PER_WINDOW) {
                rolloverWindow(work)
                rolled++
            }
            stepOnce(work, drive)
            work.windowSteps++
        }
        return EventSteps(ReservoirParams.STEPS_PER_EVENT, rolled)
    }

    private fun projectInput(channels: FloatArray, drive: FloatArray) {
        java.util.Arrays.fill(drive, 0f)
        for (c in 0 until ReservoirParams.CHANNELS) {
            val value = channels[c]
            if (value == 0f) continue
            val targets = topology.inputTargets[c]
            val weights = topology.inputWeights[c]
            for (k in targets.indices) drive[targets[k]] += weights[k] * value
        }
    }

    private fun rolloverWindow(work: Working) {
        for (i in 0 until n) {
            work.v[i] *= 0.5f
            work.trace[i] *= 0.5f
        }
        work.windowSteps = 0
        work.windows++
    }

    private fun stepOnce(work: Working, drive: FloatArray) {
        val v = work.v
        val trace = work.trace
        val refrac = work.refrac
        val prev = work.prev
        val cur = work.cur
        val pre = topology.pre
        val weight = topology.weight
        for (i in 0 until n) {
            val decayed = trace[i] * ReservoirParams.TRACE_DECAY
            if (refrac[i].toInt() > 0) {
                refrac[i] = (refrac[i] - 1).toByte()
                v[i] = ReservoirParams.V_RESET
                cur[i] = false
                trace[i] = decayed
                continue
            }
            val membrane = v[i] * ReservoirParams.LEAK + drive[i] + synaptic(prev, pre, weight, i)
            if (membrane >= ReservoirParams.THETA) {
                v[i] = ReservoirParams.V_RESET
                refrac[i] = ReservoirParams.REFRAC_STEPS.toByte()
                cur[i] = true
                trace[i] = minOf(ReservoirParams.TRACE_CAP, decayed + 1f)
            } else {
                v[i] = membrane.coerceIn(-ReservoirParams.CARRY_SCALE, ReservoirParams.CARRY_SCALE)
                cur[i] = false
                trace[i] = decayed
            }
        }
        work.prev = cur
        work.cur = prev
    }

    private fun synaptic(prev: BooleanArray, pre: ShortArray, weight: FloatArray, post: Int): Float {
        var sum = 0f
        val base = post * ReservoirParams.FAN_IN
        for (k in 0 until ReservoirParams.FAN_IN) {
            if (prev[pre[base + k].toInt()]) sum += weight[base + k]
        }
        return sum
    }

    private fun quantizeV(v: FloatArray): ByteArray = ByteArray(n) { ReservoirCarry.quantizeSigned(v[it]) }

    private fun quantizeTrace(trace: FloatArray): ByteArray = ByteArray(n) { ReservoirCarry.quantizeUnit(trace[it]) }

    /** 16 维低维池化：全群按块取迹均值（0..1），供共享 readout / 候选只读。 */
    private fun featuresFromTrace(trace: FloatArray): FloatArray {
        val out = FloatArray(ReservoirParams.FEATURE_DIM)
        val block = ReservoirParams.blockSize(n)
        for (b in 0 until ReservoirParams.FEATURE_DIM) {
            var sum = 0f
            val start = b * block
            for (i in start until start + block) sum += trace[i]
            out[b] = (sum / block).coerceIn(0f, 1f)
        }
        return out
    }
}