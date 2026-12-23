// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十五批 · 1445 回放落盘门禁：append 返回值必须检查；
// 计算成功但落盘失败单列 PersistFailed，不混成 Reported；成功路径不回归；门面可读 + SimStep 可达。
package com.example.zhengdao.baopu.loop.reflect

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.ConflictCheck
import com.example.zhengdao.baopu.loop.ConflictVerdict
import com.example.zhengdao.baopu.worldproto.ProtoStatus
import com.example.zhengdao.baopu.worldproto.WorldFact
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ReflectPersistGateTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("reflect-gate-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun flat(text: String): String = text.replace(Regex("\\s+"), " ")

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    private fun putVerdictTruth(root: File, value: String, validMs: Long, txMs: Long, id: String = "vfact:$txMs") {
        WorldProtoStore(root).importFact(
            WorldFact(
                id = id, term = "EVENT", subject = "world-sim", predicate = "verdict", value = value,
                validFromMs = validMs, validToMs = null, recordedAtMs = txMs,
                // 1464 后 truthAt 排除 origin=="verdict"（本轮判定自证）；夹具须用独立来源的事实。
                status = ProtoStatus.UNKNOWN, provenance = "system", origin = "candidate",
            ),
        )
    }

    private fun snapshot(root: File, decisionId: String = "verdict:1000", valueUsed: String = "冲突") {
        ReflectHistoryService.snapshotAtDecision(
            wsRoot = root, decisionId = decisionId, stepId = "step:sim-verdict@1000",
            ruleUsed = RuleVersionSource.BASELINE, valueUsed = valueUsed,
            decisionValidMs = 1000L, decisionTxMs = 1000L, recordedAtTxMs = 1000L,
            sourceRef = ReflectReplaySource.TRUTH_SOURCE,
            rawInput = "verdict=$valueUsed｜reason=测试夹具｜conflicts=",
        )
        // 1464 后 traceOf 还要规则版本在账（不再静默回落基线）——夹具一并把规则版本落上。
        assertTrue("前提：规则版本须已落账", RuleVersionSource.ensureRecorded(root, 1000L))
    }

    private fun trace() = DecisionTrace(
        "decision-1", "CONFLICT",
        listOf(
            DecisionStep(
                "step:value", RuleVersion("sim.judge", "v1"), RuleVersion("sim.judge", "v1"),
                "180", "180", 100L, null, 100L, 150L, 100L,
            ),
        ),
    )

    /** 把回放账文件路径变成目录——appendText 必抛，append() 捕获后返回 false（真写盘失败，非测试开关）。 */
    private fun blockLedger(root: File) {
        assertTrue("夹具前提：回放账文件路径须可建为目录", ReflectLedger(root).file().mkdirs())
    }

    @Test
    fun `R1_append返回值被检查且判据带负例`() {
        val rel = "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectLedger.kt"
        val source = src(rel)
        val anchor = "val persisted = ReflectLedger(wsRoot).append("
        assertTrue("append 返回值须被赋给 persisted：$rel：$anchor",
            ContentAnchor.violations(source, anchor).isEmpty())
        val branch = "return if (persisted)"
        assertTrue("false 分支须由 persisted 决定", ContentAnchor.violations(source, branch).isEmpty())
        // 负例：把「检查 append 的那一行」删掉，判据必须红（不许恒真）
        assertFalse("删掉检查行后判据必须红",
            ContentAnchor.violations(ContentAnchor.removeLine(source, anchor), anchor).isEmpty())

        val histRel = "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt"
        val hist = src(histRel)
        assertTrue("失败结局不得包成 Reported",
            ContentAnchor.violations(hist,
                "is ReplayRecordOutcome.PersistFailed -> ReplayOutcome.PersistFailed(recorded.report, recorded.reason)").isEmpty())
        assertFalse("旧的无条件 Reported 包装须消失",
            hist.contains("ReplayOutcome.Reported(ReflectionService.replayAndRecord("))
    }

    @Test
    fun `R2_直接落盘失败显式失败不静默成功`() {
        val root = ws()
        blockLedger(root)
        val outcome = ReflectionService.replayAndRecord(root, trace(), 1_000L)
        assertTrue("append=false 不得返回成功", outcome is ReplayRecordOutcome.PersistFailed)
        val failed = outcome as ReplayRecordOutcome.PersistFailed
        assertTrue(failed.reason.contains("append"))
        assertEquals(3, failed.report.lines.size)
        assertTrue("计算成功不许落脏行", ReflectLedger(root).records().isEmpty())
    }

    @Test
    fun `R3_正常落盘成功路径行为不变`() {
        val root = ws()
        val outcome = ReflectionService.replayAndRecord(root, trace(), 1_000L)
        assertTrue("正常路径须成功", outcome is ReplayRecordOutcome.Recorded)
        val report = (outcome as ReplayRecordOutcome.Recorded).report
        assertEquals(3, report.lines.size)
        assertEquals(0, report.diffCount())
        assertEquals(1, ReflectLedger(root).records().size)
        assertEquals(report.lines, ReflectLedger(root).records().first().lines)
    }

    @Test
    fun `R2_经ReflectHistoryService落盘失败不混成Reported`() {
        val root = ws()
        snapshot(root)
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        blockLedger(root)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue("落盘失败必须显式失败", outcome is ReplayOutcome.PersistFailed)
        assertFalse("落盘失败绝不许混成 Reported", outcome is ReplayOutcome.Reported)
        val failed = outcome as ReplayOutcome.PersistFailed
        assertTrue(failed.reason.contains("append"))
        assertEquals(3, failed.report.lines.size)
        assertTrue(ReflectLedger(root).records().isEmpty())
    }

    @Test
    fun `R2_settleReplay给上层的结局也不混成Reported`() {
        val root = ws()
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        // 1464 后规则版本账不再静默回落基线：先让生产入口把规则版本落上，否则 settleReplay 直接 Absent。
        assertTrue("前提：规则版本须已落账", RuleVersionSource.ensureRecorded(root, 1000L))
        blockLedger(root)
        val outcome = ReflectHistoryService.settleReplay(
            root, 1000L, ConflictCheck(ConflictVerdict.CONFLICT), BItemp(1000L, 1000L),
        )
        assertTrue("上层经 settleReplay 拿到的也是失败", outcome is ReplayOutcome.PersistFailed)
        assertFalse(outcome is ReplayOutcome.Reported)
    }

    @Test
    fun `接入_WorldModel门面可读且SimStep可达`() {
        val worldRel = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
        val stepRel = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
        val portRel = "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectReplayReadPort.kt"
        val worldFlat = flat(src(worldRel))
        val stepFlat = flat(src(stepRel))
        assertTrue("门面只转发 SimStep", ContentAnchor.violations(worldFlat,
            "fun reflectReplayGate(rootPath: String?, decisionId: String, nowMs: Long): String = SimStep.reflectReplayGateLine(rootPath, decisionId, nowMs)").isEmpty())
        assertTrue("门面登记 file:行", worldFlat.contains("state/simulate/SimStep.kt:reflectReplayGateLine"))
        assertTrue("SimStep 只读出口转发中性口", ContentAnchor.violations(stepFlat,
            "fun reflectReplayGateLine(rootPath: String?, decisionId: String, nowMs: Long): String = ReflectReplayReadPort.persistGateLine(rootPath, decisionId, nowMs)").isEmpty())
        assertTrue("中性口转发真历史服务", ContentAnchor.violationsOf(portRel,
            "ReflectHistoryService.persistGateLine(File(rootPath), decisionId, nowMs)").isEmpty())

        val ok = ws()
        snapshot(ok)
        putVerdictTruth(ok, "冲突", 1000L, 1000L)
        assertTrue("前置：正常回放须 Reported",
            ReflectHistoryService.replayFromHistory(ok, "verdict:1000", 1000L) is ReplayOutcome.Reported)
        assertTrue("门面链路上读到已落盘",
            ReflectReplayReadPort.persistGateLine(ok.path, "verdict:1000", 1000L).contains("已落盘"))

        val bad = ws()
        snapshot(bad)
        putVerdictTruth(bad, "冲突", 1000L, 1000L)
        blockLedger(bad)
        ReflectHistoryService.replayFromHistory(bad, "verdict:1000", 1000L)
        assertTrue("门面链路上读到落盘失败",
            ReflectReplayReadPort.persistGateLine(bad.path, "verdict:1000", 1000L).contains("落盘失败"))
    }

    @Test
    fun `R5_硬规七_新增顶层声明全internal`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectLedger.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectReplayReadPort.kt",
        ).forEach { rel ->
            val bad = src(rel).lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                        .containsMatchIn(line) &&
                    !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$rel 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        }
    }
}
