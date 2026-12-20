// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 离线读出训练 / 切分 / 历史账本解析 / 冻结预训练权重 测试。
package com.example.zhengdao.baopu.reservoir

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReservoirTrainerTest {

    private fun resourceLines(): List<String> {
        val candidates = listOf(
            File("app/src/test/resources/reservoir/880-shadow-1000.jsonl"),
            File("src/test/resources/reservoir/880-shadow-1000.jsonl"),
            File("../app/src/test/resources/reservoir/880-shadow-1000.jsonl"),
        )
        val file = candidates.firstOrNull { it.isFile } ?: error("找不到测试资源：${candidates.joinToString { it.path }}")
        return file.readLines().filter { it.isNotBlank() }
    }

    @Test
    fun 脑影历史账本解析_1000行_映射为replay行并丢每组最后一条() {
        val lines = resourceLines()
        assertEquals(1000, lines.size)
        val legacy = ReservoirLegacyLedger.parse(lines)
        assertEquals(1000, legacy.size)
        val first = legacy.first()
        assertEquals(1L, first.round)
        assertEquals("radix", first.zone)
        assertEquals(0, first.proxyTier)
        assertEquals(0, first.snnTier)
        assertTrue(first.agree)
        assertEquals(24301L, first.seed)
        // 原样回写仍能被同解析器读回（格式自洽）
        val roundTrip = ReservoirLegacyLedger.parseLine(first.line())
        assertEquals(first, roundTrip)
        val rows = ReservoirLegacyLedger.toReplayRows(legacy)
        assertEquals("13 个 zone 各丢最后一条", 1000 - 13, rows.size)
        assertEquals(10, rows.map { it.session }.toSet().size)
        assertTrue(rows.all { it.event.zone.isNotEmpty() && it.timeMs > 0 })
        // 延迟字段账本没记 ⇒ 恒 0（不编造）
        assertTrue(rows.all { it.event.latencyBucket == 0 })
        // 世界模型事件来自 snnTier，工具成败来自 agree
        assertTrue(rows.any { it.event.toolOutcome == 1 } && rows.any { it.event.toolOutcome == 2 })
    }

    @Test
    fun 按session时间切分_7比3_两集session不相交且时间有序() {
        val rows = ReservoirLegacyLedger.toReplayRows(ReservoirLegacyLedger.parse(resourceLines()))
        val split = ReservoirTrainer.splitBySessionTime(rows)
        assertEquals(10, split.trainSessions.size + split.testSessions.size)
        assertEquals(7, split.trainSessions.size)
        assertEquals(3, split.testSessions.size)
        assertTrue(split.trainSessions.intersect(split.testSessions.toSet()).isEmpty())
        assertEquals(700, split.train.size)
        assertEquals(287, split.test.size)
        assertTrue("训练集时间不晚于测试集", split.train.maxOf { it.timeMs } < split.test.minOf { it.timeMs })
        assertTrue(split.test.all { it.session in split.testSessions })
        // 少于 2 个 session 必须当场红，不静默切空集
        var rejected = false
        try {
            ReservoirTrainer.splitBySessionTime(rows.filter { it.session == "legacy-S00" })
        } catch (e: IllegalArgumentException) {
            rejected = true
        }
        assertTrue("单 session 必须拒绝切分", rejected)
    }

    @Test
    fun 换session从空carry起跑_同特征可与新机复现() {
        val rows = ReservoirReplayFixture.syntheticRows().take(96)
        val machine = ReservoirMachine()
        val samples = ReservoirTrainer.extract(rows, machine)
        assertEquals(96, samples.size)
        // 第二个 session 的首条与全新机器单独跑该条一致（session 边界清空 carry）
        val secondSession = rows.first { it.session == "syn-S01" }
        val idx = rows.indexOf(secondSession)
        val fresh = ReservoirMachine().runRound(listOf(secondSession.event), null)
        assertArrayEquals(fresh.features, samples[idx].features, 0.0f)
    }

    @Test
    fun 离线训练_冻结权重可复现_测试读数有效() {
        val rows = ReservoirReplayFixture.syntheticRows()
        val split = ReservoirTrainer.splitBySessionTime(rows)
        assertEquals(8, split.trainSessions.size)
        assertEquals(4, split.testSessions.size)
        assertEquals(384, split.train.size)
        assertEquals(192, split.test.size)
        val first = ReservoirTrainer.trainAndEval(rows)
        val second = ReservoirTrainer.trainAndEval(rows)
        assertArrayEquals("离线训练必须确定性可复现", first.weights.nextSurprise, second.weights.nextSurprise, 0.0f)
        assertArrayEquals(first.weights.anomaly, second.weights.anomaly, 0.0f)
        assertArrayEquals(first.weights.rank, second.weights.rank, 0.0f)
        assertArrayEquals(first.weights.gate, second.weights.gate, 0.0f)
        assertEquals(384, first.weights.trainedRows)
        assertEquals(8, first.weights.trainSessions)
        assertEquals(192, first.test.rows)
        assertMetricsValid(first.train)
        assertMetricsValid(first.test)
        assertTrue(
            "合成账本上 1024 下一惊异应优于半数基线，实测 ${first.test.nextSurpriseAcc}",
            first.test.nextSurpriseAcc > 0.70,
        )
    }

    @Test
    fun 预训练冻结权重_留出读数与离线训练一致() {
        val rows = ReservoirLegacyLedger.toReplayRows(ReservoirLegacyLedger.parse(resourceLines()))
        val split = ReservoirTrainer.splitBySessionTime(rows)
        val machine = ReservoirMachine()
        val testSamples = ReservoirTrainer.extract(split.test, machine)
        val metrics = ReservoirEvaluator.evaluate(ReservoirPretrained.weights, testSamples)
        assertEquals(287, metrics.rows)
        assertEquals("下一惊异 acc", 0.742, metrics.nextSurpriseAcc, 0.012)
        assertEquals("下一惊异 brier", 0.177, metrics.nextSurpriseBrier, 0.012)
        assertEquals("异常 acc", 0.606, metrics.anomalyAcc, 0.012)
        assertEquals("异常 brier", 0.249, metrics.anomalyBrier, 0.012)
        assertEquals("门控 MAE", 0.690, metrics.gateMae, 0.02)
        assertEquals("排序 acc", 0.718, metrics.rankAcc, 0.012)
        assertNotNull(ReservoirPretrained.SOURCE)
        assertTrue(ReservoirPretrained.TEST_NOTE.contains("287"))
        // 权重长度锁死 17
        assertEquals(17, ReservoirPretrained.weights.gate.size)
        assertFalse(ReservoirPretrained.weights.rank.all { it == 0f })
    }

    private fun assertMetricsValid(m: ReadoutMetrics) {
        assertTrue(m.rows > 0)
        assertTrue(m.nextSurpriseAcc in 0.0..1.0)
        assertTrue(m.anomalyAcc in 0.0..1.0)
        assertTrue(m.rankAcc in 0.0..1.0)
        assertTrue(m.nextSurpriseBrier in 0.0..1.0)
        assertTrue(m.anomalyBrier in 0.0..1.0)
        assertTrue(m.gateMae in 0.0..3.0)
        assertTrue(m.line().isNotEmpty())
    }
}