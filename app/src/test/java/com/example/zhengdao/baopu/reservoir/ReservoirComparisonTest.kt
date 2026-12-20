// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · R5 对照：冻结 64 shadow vs 1024 固定 reservoir + readout，
// 同一批历史账本 replay，按 session/时间 7:3 切分；两个模型用同一套离线读出训练与评估代码。
package com.example.zhengdao.baopu.reservoir

import com.example.zhengdao.baopu.brain.BrainShadow
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.brain.ZoneShadow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class ReservoirComparisonTest {

    private fun legacyRows(): List<ReservoirReplayRow> {
        val candidates = listOf(
            File("app/src/test/resources/reservoir/880-shadow-1000.jsonl"),
            File("src/test/resources/reservoir/880-shadow-1000.jsonl"),
            File("../app/src/test/resources/reservoir/880-shadow-1000.jsonl"),
        )
        val file = candidates.firstOrNull { it.isFile } ?: error("找不到 880 历史账本测试资源")
        return ReservoirLegacyLedger.toReplayRows(ReservoirLegacyLedger.parse(file.readLines()))
    }

    /** 64 baseline：既有冻结 64 shadow（每 zone 一张 ShadowNet，120 步/6 窗）读数 → 16 维特征。 */
    private fun shadow64Features(row: ReservoirReplayRow): FloatArray {
        val z = BrainShadow.runZone(
            ShadowFeed(
                zoneId = row.event.zone,
                proxyTier = row.proxyTier,
                stimulusTier = row.stimulusTier,
                elapsedMs = 600L,
            ),
        )
        return featuresOf(z)
    }

    private fun featuresOf(z: ZoneShadow): FloatArray {
        val f = FloatArray(ReservoirParams.FEATURE_DIM)
        val parts = z.frame.split("|")
        val rates = parts[0].split(",").mapNotNull { it.trim().toDoubleOrNull() }
        for (i in 0 until minOf(6, rates.size)) f[i] = rates[i].coerceIn(0.0, 1.0).toFloat()
        val v = parts.firstOrNull { it.startsWith("v=") }?.removePrefix("v=")?.toDoubleOrNull() ?: 0.0
        val slope = parts.firstOrNull { it.startsWith("slope=") }?.removePrefix("slope=")?.toDoubleOrNull() ?: 0.0
        f[6] = (v / 4.0).coerceIn(0.0, 1.0).toFloat()
        f[7] = (slope * 10.0).coerceIn(-1.0, 1.0).toFloat()
        f[8] = z.spikeRate.coerceIn(0.0, 1.0).toFloat()
        f[9] = z.turgorTier / 3f
        f[10] = z.adaptTier / 3f
        return f
    }

    private fun samples64(rows: List<ReservoirReplayRow>): List<ReplaySample> = rows.map { row ->
        ReplaySample(
            features = shadow64Features(row),
            nextSurprise = row.nextSurprise.toDouble(),
            anomaly = row.anomaly.toDouble(),
            gate = row.gate.coerceIn(0, 3) / 3.0,
            rank = row.rank.toDouble(),
            session = row.session,
            timeMs = row.timeMs,
        )
    }

    private fun compare(name: String, rows: List<ReservoirReplayRow>) {
        val split = ReservoirTrainer.splitBySessionTime(rows)
        val machine = ReservoirMachine(ReservoirParams.N_DEFAULT)
        val train1024 = ReservoirTrainer.extract(split.train, machine)
        val test1024 = ReservoirTrainer.extract(split.test, machine)
        val trained1024 = ReservoirTrainer.trainSamples(train1024, test1024)
        val trained64 = ReservoirTrainer.trainSamples(samples64(split.train), samples64(split.test))
        val surpriseBase = split.test.sumOf { it.nextSurprise }.toDouble() / split.test.size
        val anomalyBase = split.test.sumOf { it.anomaly }.toDouble() / split.test.size
        val gateBase = split.test.sumOf { it.gate }.toDouble() / split.test.size
        println("=== 1444 对照 · $name ===")
        println("rows=${rows.size} train=${split.train.size} test=${split.test.size} sessions=${split.trainSessions.size}:${split.testSessions.size}")
        println("1024 reservoir+readout(local train) test: ${trained1024.test.line()}")
        println("  64 shadow+readout(local train)   test: ${trained64.test.line()}")
        println("  测试集标签均值: nextSurprise=${fmt(surpriseBase)} anomaly=${fmt(anomalyBase)} gate=${fmt(gateBase)}")
        // 64 与 1024 必须看同一批测试行、同一套切分
        assertEquals(split.test.size, trained1024.test.rows)
        assertEquals(split.test.size, trained64.test.rows)
        for (m in listOf(trained1024.train, trained1024.test, trained64.train, trained64.test)) assertFinite(m)
        // 离线预训练权重（在 880 历史账本上训）也在这批测试行上打一次读数
        if (name.startsWith("880")) {
            val frozen = ReservoirEvaluator.evaluate(ReservoirPretrained.weights, test1024)
            println("  1024 冻结预训练权重(离线)     test: ${frozen.line()}")
            assertEquals(287, frozen.rows)
        }
    }

    private fun fmt(x: Double): String = String.format(Locale.ROOT, "%.3f", x)

    private fun assertFinite(m: ReadoutMetrics) {
        val values = listOf(
            m.nextSurpriseAcc, m.nextSurpriseBrier, m.anomalyAcc,
            m.anomalyBrier, m.gateMae, m.rankAcc,
        )
        assertTrue("读数必须全有限：$m", values.all { it.isFinite() && it >= 0.0 })
        assertTrue(m.nextSurpriseAcc <= 1.0 && m.anomalyAcc <= 1.0 && m.rankAcc <= 1.0)
    }

    @Test
    fun R5_同一批历史账本对照_880历史影子账本() {
        compare("880-shadow-1000.jsonl", legacyRows())
    }

    @Test
    fun R5_同一批历史账本对照_合成8通道事件账本() {
        compare("synthetic-12sessions-8ch", ReservoirReplayFixture.syntheticRows())
    }
}