// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十五批 · 776 真实历史快照回放测试：
// 取值/规则/时机三类差量由「真实落盘的账」触发（不是手工构造 DecisionStep）；
// 无快照 / 真源当时不可见 ⇒ Absent，不记无差量；门面可读 + SimStep 可达；硬规七；无自证路径。
package com.example.zhengdao.baopu.loop.reflect

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.worldproto.ProtoStatus
import com.example.zhengdao.baopu.worldproto.WorldFact
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ReflectHistoryTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("reflect-history-").toFile().also { dirs += it }

    @After
    fun cleanup() {
        dirs.forEach { runCatching { it.deleteRecursively() } }
    }

    private fun src(rel: String): String {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val f = File(dir, rel)
            if (f.isFile) return f.readText()
            dir = dir.parentFile
        }
        error("找不到源码：$rel")
    }

    private fun flat(text: String): String = text.replace(Regex("\\s+"), " ")

    /** 用生产 API 写一份真源 verdict 事实（world_fact 双时间轴），供回放端独立读取。 */
    private fun putVerdictTruth(root: File, value: String, validMs: Long, txMs: Long, id: String = "vfact:$txMs") {
        val store = WorldProtoStore(root)
        store.importFact(
            WorldFact(
                id = id, term = "EVENT", subject = "world-sim", predicate = "verdict", value = value,
                validFromMs = validMs, validToMs = null, recordedAtMs = txMs,
                status = ProtoStatus.UNKNOWN, provenance = "system", origin = "verdict",
            ),
        )
    }

    private fun snapshot(
        root: File,
        decisionId: String = "verdict:1000",
        valueUsed: String = "冲突",
        ruleUsed: RuleVersion = RuleVersionSource.BASELINE,
        decisionValidMs: Long = 1000L,
        decisionTxMs: Long = 1000L,
        recordedAtTxMs: Long = 1000L,
    ) {
        ReflectHistoryService.snapshotAtDecision(
            wsRoot = root, decisionId = decisionId, stepId = "step:sim-verdict@$decisionTxMs",
            ruleUsed = ruleUsed, valueUsed = valueUsed, decisionValidMs = decisionValidMs,
            decisionTxMs = decisionTxMs, recordedAtTxMs = recordedAtTxMs,
            sourceRef = ReflectReplaySource.TRUTH_SOURCE,
        )
    }

    @Test
    fun `R1_三路真源有落盘来源且无自证路径`() {
        val root = ws()
        snapshot(root)
        val snapFile = DecisionSnapshotLedger(root).file()
        assertTrue("决策快照须真落盘", snapFile.isFile)
        assertTrue("决策快照内容含真源定位", snapFile.readText().contains("LoopWorldProto.kt:45"))

        val history = src("app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt")
        val ledger = src("app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectLedger.kt")
        val service = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt")
        assertTrue("快照账落点 file:行", history.contains("const val SNAPSHOT = \"决策快照.jsonl\""))
        assertTrue("规则版本账落点 file:行", history.contains("const val FILE = \"规则版本.jsonl\""))
        assertTrue("真源读取用 world_fact 双时间", history.contains("WorldProtoStore(wsRoot).currentFacts(validMs, txMs)"))
        assertTrue("真源定位常量", history.contains("LoopWorldProto.kt:45"))
        assertTrue("生产入口改走 settleReplay", service.contains("ReflectHistoryService.settleReplay("))
        assertFalse("自证无差量的 simVerdictTrace 须删除", ledger.contains("simVerdictTrace"))
    }

    @Test
    fun `R1_正常快照回放无差量仍落回放账`() {
        val root = ws()
        snapshot(root)
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Reported)
        val report = (outcome as ReplayOutcome.Reported).report
        assertEquals(0, report.diffCount())
        assertTrue(ReflectionGate.violations(report).isEmpty())
        assertEquals(1, ReflectLedger(root).records().size)
    }

    @Test
    fun `R2_取值差量由真源历史触发`() {
        val root = ws()
        snapshot(root, valueUsed = "冲突")
        // 真源在裁决时点可见的是「通过」——与快照用的「冲突」不同 ⇒ 真取值差量
        putVerdictTruth(root, "通过", 1000L, 1000L)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Reported)
        val report = (outcome as ReplayOutcome.Reported).report
        val line = report.lines[0]
        assertEquals(ReflectCategory.VALUE, line.category)
        assertTrue("取值差量须真触发", line.hasDiff)
        assertTrue(line.detail, line.detail.contains("冲突") && line.detail.contains("通过"))
        assertFalse(report.lines[1].hasDiff)
        assertFalse(report.lines[2].hasDiff)
        assertTrue(ReflectionGate.violations(report).isEmpty())
    }

    @Test
    fun `R2_规则差量由真源历史触发`() {
        val root = ws()
        snapshot(root, ruleUsed = RuleVersion("loop.conflict.sim", "v1"))
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        // 规则版本账在裁决时点已生效 v2 ⇒ 真规则差量
        assertTrue(RuleVersionSource.record(root, "loop.conflict.sim", "v2", 1000L))
        assertEquals("v2", RuleVersionSource.effectiveAt(root, "loop.conflict.sim", 1000L)!!.version)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Reported)
        val report = (outcome as ReplayOutcome.Reported).report
        val line = report.lines[1]
        assertEquals(ReflectCategory.RULE, line.category)
        assertTrue("规则差量须真触发", line.hasDiff)
        assertTrue(line.detail, line.detail.contains("loop.conflict.sim@v1") && line.detail.contains("loop.conflict.sim@v2"))
        assertFalse(report.lines[0].hasDiff)
        assertFalse(report.lines[2].hasDiff)
        assertTrue(ReflectionGate.violations(report).isEmpty())
    }

    @Test
    fun `R2_时机差量由真源历史触发`() {
        val root = ws()
        // 登记时点 200 晚于决策时点 100 ⇒ 真时机差量
        snapshot(root, decisionTxMs = 100L, decisionValidMs = 100L, recordedAtTxMs = 200L)
        putVerdictTruth(root, "冲突", 100L, 100L)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 200L)
        assertTrue(outcome is ReplayOutcome.Reported)
        val report = (outcome as ReplayOutcome.Reported).report
        val line = report.lines[2]
        assertEquals(ReflectCategory.TIMING, line.category)
        assertTrue("时机差量须真触发", line.hasDiff)
        assertTrue(line.detail, line.detail.contains("晚于裁决"))
        assertFalse(report.lines[0].hasDiff)
        assertFalse(report.lines[1].hasDiff)
        assertTrue(ReflectionGate.violations(report).isEmpty())
    }

    @Test
    fun `R3_无历史快照返回Absent且不记无差量`() {
        val root = ws()
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:never", 1000L)
        assertTrue(outcome is ReplayOutcome.Absent)
        assertTrue((outcome as ReplayOutcome.Absent).reason.contains("无历史快照"))
        assertTrue("Absent 不许落回放账", ReflectLedger(root).records().isEmpty())
    }

    @Test
    fun `R3_真源当时不可见返回Absent且不记无差量`() {
        val root = ws()
        snapshot(root)
        // 不写任何 verdict 事实 ⇒ 真源当时不可见
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Absent)
        assertTrue((outcome as ReplayOutcome.Absent).reason.contains("真源当时不可见"))
        assertTrue("Absent 不许落回放账", ReflectLedger(root).records().isEmpty())
        assertTrue("Absent 回显不许说无差量", ReflectHistoryService.replayLine(root, "verdict:1000", 1000L).contains("absent"))
    }

    @Test
    fun `接入_WorldModel门面可读且SimStep可达`() {
        val worldModel = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val simStep = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val port = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/ReflectReplayReadPort.kt"))
        assertTrue("门面只转发 SimStep", worldModel.contains("fun reflectReplay(rootPath: String?, decisionId: String, nowMs: Long): String = SimStep.reflectReplayLine(rootPath, decisionId, nowMs)"))
        assertTrue("门面登记 file:行 到 SimStep", worldModel.contains("state/simulate/SimStep.kt:reflectReplayLine"))
        assertTrue("SimStep 只读出口转发中性口", simStep.contains("fun reflectReplayLine(rootPath: String?, decisionId: String, nowMs: Long): String = ReflectReplayReadPort.line(rootPath, decisionId, nowMs)"))
        assertTrue("中性口转发真历史服务", port.contains("ReflectHistoryService.replayLine(File(rootPath), decisionId, nowMs)"))

        // 功能可达：中性口经真源回显一行，带 file:行 来源
        val root = ws()
        snapshot(root)
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        val line = com.example.zhengdao.baopu.state.simulate.ReflectReplayReadPort.line(root.path, "verdict:1000", 1000L)
        assertTrue("[反思回放] 行须可读", line.startsWith("[反思回放]"))
        assertTrue("[反思回放] 行带快照 file:行", line.contains("ReflectHistory.kt"))
    }

    @Test
    fun `R5_硬规七_新增顶层声明全internal`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt",
            "app/src/main/java/com/example/zhengdao/baopu/state/simulate/ReflectReplayReadPort.kt",
        ).forEach { rel ->
            val text = src(rel)
            val bad = text.lines().filter { line ->
                line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                    Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                        .containsMatchIn(line) &&
                    !line.startsWith("internal ") && !line.startsWith("private ")
            }
            assertTrue("$rel 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
        }
    }
}
