// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 离线读出训练（固定 reservoir 只做特征抽取，只训线性/逻辑头）。
//
// 流程：历史账本行 → 按 session/时间切分（不随机打乱）→ 冻结 reservoir 走一遍取 16 维特征
//      → 离线梯度下降训四个线性/逻辑头 → 冻结权重写死（见 ReservoirPretrained）。
// 边界：训练只在离线入口；reservoir 权重全程固定；readout 只出四类影子读数，不裁决不改档。
package com.example.zhengdao.baopu.reservoir

/** 历史账本 replay 的一行：输入事件 ＋ 下一状态/惊异/异常/门控/排序的离线标签。 */
internal data class ReservoirReplayRow(
    val session: String,
    val timeMs: Long,
    val event: TemporalEvent,
    /** 1 = 下一状态有惊异/异常跳变。 */
    val nextSurprise: Int,
    /** 1 = 下一状态异常。 */
    val anomaly: Int,
    /** 下一状态建议门控档 0..3（离线标签，非裁决）。 */
    val gate: Int,
    /** 1 = 下一状态排序偏好为正。 */
    val rank: Int,
    /** 既有 64 影子对照用的代理档。 */
    val proxyTier: Int = 0,
    /** 既有 64 影子对照用的刺激档。 */
    val stimulusTier: Int = 0,
)

internal object ReservoirTrainer {

    const val TRAIN_FRACTION = 0.7
    const val EPOCHS = 150
    const val LEARNING_RATE = 0.25f
    const val L2_DECAY = 0.999f

    /**
     * 按 session/时间切分：session 按最早时间排序，前 70% 做训练，后 30% 做测试。
     * 两个集合 session 不相交；训练集整体时间不晚于测试集（不打乱、不泄漏）。
     */
    fun splitBySessionTime(
        rows: List<ReservoirReplayRow>,
        fraction: Double = TRAIN_FRACTION,
    ): ReplaySplit {
        val sessions = rows.groupBy { it.session }.mapValues { entry -> entry.value.minOf { it.timeMs } }
        val ordered = sessions.entries.sortedWith(compareBy({ it.value }, { it.key })).map { it.key }
        require(ordered.size >= 2) { "按 session/时间切分至少需要 2 个 session，收到 ${ordered.size}" }
        val cut = (ordered.size * fraction).toInt().coerceIn(1, ordered.size - 1)
        val order = ordered.withIndex().associate { it.value to it.index }
        val trainSet = ordered.take(cut).toSet()
        val byTime = compareBy<ReservoirReplayRow>({ order.getValue(it.session) }, { it.timeMs })
        return ReplaySplit(
            train = rows.filter { it.session in trainSet }.sortedWith(byTime),
            test = rows.filter { it.session !in trainSet }.sortedWith(byTime),
            trainSessions = ordered.take(cut),
            testSessions = ordered.drop(cut),
        )
    }

    /** 冻结 reservoir 抽取特征：同 session 继承有界 carry，换 session 从空状态重来。 */
    fun extract(rows: List<ReservoirReplayRow>, machine: ReservoirMachine): List<ReplaySample> {
        val out = ArrayList<ReplaySample>(rows.size)
        var carry: ReservoirCarry? = null
        var session = ""
        for (row in rows) {
            if (row.session != session) {
                session = row.session
                carry = null
            }
            val round = machine.runRound(listOf(row.event), carry)
            carry = round.carry
            out.add(sampleOf(row, round))
        }
        return out
    }

    private fun sampleOf(row: ReservoirReplayRow, round: ReservoirRound): ReplaySample = ReplaySample(
        features = round.features,
        nextSurprise = row.nextSurprise.toDouble(),
        anomaly = row.anomaly.toDouble(),
        gate = (row.gate.coerceIn(0, 3) / 3.0),
        rank = row.rank.toDouble(),
        session = row.session,
        timeMs = row.timeMs,
    )

    /** 离线训练入口：切分 → 抽特征 → 训四头 → 返回冻结权重与训练/测试读数。 */
    fun trainAndEval(
        rows: List<ReservoirReplayRow>,
        machine: ReservoirMachine = ReservoirMachine(),
        fraction: Double = TRAIN_FRACTION,
    ): TrainedReadout {
        val split = splitBySessionTime(rows, fraction)
        val trainSamples = extract(split.train, machine)
        val testSamples = extract(split.test, machine)
        return trainSamples(trainSamples, testSamples)
    }

    /** 离线训练核心：逻辑头（惊异/异常/排序）＋线性头（门控回归）。 */
    fun trainSamples(train: List<ReplaySample>, test: List<ReplaySample>): TrainedReadout {
        require(train.isNotEmpty()) { "训练集不能为空" }
        val len = ReservoirReadout.WEIGHT_LEN
        val wRank = FloatArray(len)
        val wNext = FloatArray(len)
        val wAnom = FloatArray(len)
        val wGate = FloatArray(len)
        repeat(EPOCHS) {
            for (s in train) {
                logisticStep(wNext, s.features, s.nextSurprise)
                logisticStep(wAnom, s.features, s.anomaly)
                linearStep(wRank, s.features, s.rank)
                linearStep(wGate, s.features, s.gate)
            }
            decay(wRank)
            decay(wNext)
            decay(wAnom)
            decay(wGate)
        }
        val weights = ReservoirReadoutWeights(
            rank = wRank,
            nextSurprise = wNext,
            anomaly = wAnom,
            gate = wGate,
            trainedRows = train.size,
            trainSessions = train.map { it.session }.toSet().size,
            testNote = "held-out rows=${test.size}",
        )
        return TrainedReadout(weights, ReservoirEvaluator.evaluate(weights, train), ReservoirEvaluator.evaluate(weights, test))
    }

    private fun logisticStep(w: FloatArray, x: FloatArray, y: Double) {
        val p = ReservoirReadout.sigmoid(ReservoirReadout.linear(w, x))
        val delta = ((y - p) * LEARNING_RATE / norm(x)).toFloat()
        for (i in x.indices) w[i] += delta * x[i]
        w[ReservoirReadout.FEATURE_DIM] += delta
    }

    private fun linearStep(w: FloatArray, x: FloatArray, y: Double) {
        val pred = ReservoirReadout.linear(w, x)
        val delta = ((y - pred) * LEARNING_RATE / norm(x)).toFloat()
        for (i in x.indices) w[i] += delta * x[i]
        w[ReservoirReadout.FEATURE_DIM] += delta
    }

    /** 逐样本归一化步长：特征尺度再大也不发散（线性头/逻辑头共用）。 */
    private fun norm(x: FloatArray): Double {
        var sum = 1.0
        for (v in x) sum += v * v
        return sum
    }

    private fun decay(w: FloatArray) {
        for (i in 0 until ReservoirReadout.FEATURE_DIM) w[i] *= L2_DECAY
    }
}