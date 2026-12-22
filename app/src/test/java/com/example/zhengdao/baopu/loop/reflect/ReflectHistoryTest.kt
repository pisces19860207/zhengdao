// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十五批 · 776 真实历史快照回放测试（1464 返修）：
// 取值/规则/时机三类差量由「真实落盘的账」触发（不是手工构造 DecisionStep）；
// 真源只认 world_fact 既有独立事实（排除本轮 recordVerdict 的 origin=verdict）；
// 规则版本生产真写、空账不回落基线；无快照 / 缺原始输入 / 缺真源 / 缺规则 ⇒ Absent，不记无差量。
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    /**
     * 独立真源事实：world_fact 既有的 candidate 观测（origin≠verdict），按 decisionValidMs/decisionTxMs 双时间查。
     * 与 recordVerdict 写的同轮判定分属两条来源。
     */
    private fun putVerdictTruth(root: File, value: String, validMs: Long, txMs: Long, id: String = "obs:$txMs") {
        WorldProtoStore(root).importFact(
            WorldFact(
                id = id, term = "EVENT", subject = "world-sim", predicate = "verdict", value = value,
                validFromMs = validMs, validToMs = null, recordedAtMs = txMs,
                status = ProtoStatus.UNKNOWN, provenance = "llm", origin = "candidate",
            ),
        )
    }

    /** 本轮 recordVerdict() 自己写的判定事实：必须被真源排除，不能当独立真源。 */
    private fun putOwnVerdict(root: File, value: String, validMs: Long, txMs: Long, id: String = "vfact:$txMs") {
        WorldProtoStore(root).importFact(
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
        rawInput: String = "verdict=冲突｜reason=892 trace 报 1 条｜conflicts=sim:1:SIM-CONFLICT@SIM-CONFLICT",
    ) {
        ReflectHistoryService.snapshotAtDecision(
            wsRoot = root, decisionId = decisionId, stepId = "step:sim-verdict@$decisionTxMs",
            ruleUsed = ruleUsed, valueUsed = valueUsed, decisionValidMs = decisionValidMs,
            decisionTxMs = decisionTxMs, recordedAtTxMs = recordedAtTxMs,
            sourceRef = ReflectReplaySource.TRUTH_SOURCE,
            rawInput = rawInput,
        )
    }

    @Test
    fun `R1_三路真源有账本落点且无自证路径`() {
        val root = ws()
        snapshot(root)
        val snapFile = DecisionSnapshotLedger(root).file()
        assertTrue("决策快照须真落盘", snapFile.isFile)
        val snapText = snapFile.readText()
        assertTrue("快照留原始输入", snapText.contains("reason=892 trace 报 1 条"))
        assertTrue("快照不只留 verdict", snapText.contains("verdict=冲突"))

        val history = src("app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt")
        val ledger = src("app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectLedger.kt")
        val service = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt")
        assertTrue("快照账落点", history.contains("const val SNAPSHOT = \"决策快照.jsonl\""))
        assertTrue("规则版本账落点", history.contains("const val FILE = \"规则版本.jsonl\""))
        assertTrue("真源读取用 world_fact 双时间", history.contains("WorldProtoStore(wsRoot).factsAsOf(validMs, txMs)"))
        assertTrue("真源排除本轮判定", history.contains("it.origin != OWN_VERDICT_ORIGIN"))
        assertTrue("先过滤再取现行", history.contains("// 先在双时间轴上排除本轮判定，再取现行"))
        assertTrue("规则版本生产真写", history.contains("return record(wsRoot, ruleId, declaredVersion, nowMs)"))
        assertFalse("空账不再静默回落基线", history.contains("?: if (ruleId == DEFAULT_RULE_ID) BASELINE"))
        assertFalse("真源定位不许指源码行", history.contains("const val TRUTH_SOURCE = \"app/src/main/java"))
        assertTrue("生产在规则生效时写账", service.contains("RuleVersionSource.ensureRecorded(wsRoot, nowMs)"))
        assertTrue("生产入口改走 settleReplay", service.contains("ReflectHistoryService.settleReplay("))
        assertFalse("自证无差量的 simVerdictTrace 须删除", ledger.contains("simVerdictTrace"))
    }

    @Test
    fun `R1_正常快照回放无差量仍落回放账`() {
        val root = ws()
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        snapshot(root)
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue("outcome=$outcome", outcome is ReplayOutcome.Reported)
        val report = (outcome as ReplayOutcome.Reported).report
        assertEquals(0, report.diffCount())
        assertTrue(ReflectionGate.violations(report).isEmpty())
        assertEquals(1, ReflectLedger(root).records().size)
    }

    @Test
    fun `R1_真源不是本轮判定_两端同值时仍读独立事实`() {
        val root = ws()
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        snapshot(root, valueUsed = "冲突")
        // 本轮 recordVerdict 写的判定是「冲突」，与快照同值；独立观测事实写「通过」。
        putOwnVerdict(root, "冲突", 1000L, 1000L)
        putVerdictTruth(root, "通过", 1000L, 1000L, "obs:independent:1000")
        val input = ReflectReplaySource.traceOf(root, "verdict:1000", 1000L)
        assertTrue(input is ReplayInput.Ready)
        val ready = input as ReplayInput.Ready
        assertEquals("通过", ready.truth.value)
        assertEquals("obs:independent:1000", ready.truth.factId)
        assertNotEquals("vfact:1000", ready.truth.factId)
        assertEquals("冲突", ready.snapshot.valueUsed)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        val report = (outcome as ReplayOutcome.Reported).report
        assertTrue("真源≠判定必须出取值差量", report.lines[0].hasDiff)
        assertTrue(report.lines[0].detail.contains("通过"))
    }

    @Test
    fun `R2_取值差量由真源历史触发`() {
        val root = ws()
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        snapshot(root, valueUsed = "冲突")
        // 同轮判定写「冲突」，独立真源在裁决时点可见「通过」⇒ 真取值差量
        putOwnVerdict(root, "冲突", 1000L, 1000L)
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
        // 生产写入口：首次生效写基线，声明版本抬到 v2（真实变更）再写一行 ⇒ 真规则差量
        assertTrue(RuleVersionSource.ensureRecorded(root, 1000L, "v1"))
        assertTrue(RuleVersionSource.ensureRecorded(root, 1000L, "v2"))
        assertEquals("v2", RuleVersionSource.effectiveAt(root, "loop.conflict.sim", 1000L)!!.version)
        val ruleFile = java.io.File(com.example.zhengdao.baopu.loop.LedgerFiles.dirOf(root), RuleVersionSource.FILE)
        assertEquals("首次基线＋一次真变更＝两行", 2, ruleFile.readLines().size)
        assertTrue("无变化不重复记", RuleVersionSource.ensureRecorded(root, 1000L, "v2"))
        assertEquals("无变化不许再加行", 2, ruleFile.readLines().size)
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
        RuleVersionSource.ensureRecorded(root, 100L, "v1")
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
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        snapshot(root)
        // 只写本轮判定事实，不写任何独立事实 ⇒ 真源当时不可见（不能拿同轮判定充数）
        putOwnVerdict(root, "冲突", 1000L, 1000L)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Absent)
        assertTrue((outcome as ReplayOutcome.Absent).reason.contains("真源当时不可见"))
        assertTrue("Absent 不许落回放账", ReflectLedger(root).records().isEmpty())
        assertTrue("Absent 回显不许说无差量", ReflectHistoryService.replayLine(root, "verdict:1000", 1000L).contains("absent"))
    }

    @Test
    fun `R4_缺规则版本账返回Absent不伪无差量`() {
        val root = ws()
        snapshot(root)
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        // 完全不写 规则版本.jsonl：空账不许静默回落 BASELINE v1
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Absent)
        assertTrue((outcome as ReplayOutcome.Absent).reason.contains("规则版本不可知"))
        assertTrue("Absent 不许落回放账", ReflectLedger(root).records().isEmpty())
        val absentLine = ReflectHistoryService.replayLine(root, "verdict:1000", 1000L)
        assertTrue("Absent 行须带 absent", absentLine.contains("absent"))
        assertTrue("Absent 行只许说『不记无差量』", absentLine.contains("不记无差量"))
        assertFalse("Absent 行不许报差量 0", absentLine.contains("差量 0"))
        assertNull("空账 effectiveAt 必须 null", RuleVersionSource.effectiveAt(root, RuleVersionSource.DEFAULT_RULE_ID, 1000L))
    }

    @Test
    fun `R4_快照缺原始输入返回Absent不伪无差量`() {
        val root = ws()
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        snapshot(root, rawInput = "")
        putVerdictTruth(root, "冲突", 1000L, 1000L)
        val outcome = ReflectHistoryService.replayFromHistory(root, "verdict:1000", 1000L)
        assertTrue(outcome is ReplayOutcome.Absent)
        assertTrue((outcome as ReplayOutcome.Absent).reason.contains("原始输入"))
        assertTrue("Absent 不许落回放账", ReflectLedger(root).records().isEmpty())
    }

    @Test
    fun `R2_决策当口快照留原始输入不只verdict`() {
        val root = ws()
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        val check = com.example.zhengdao.baopu.loop.ConflictCheck(
            verdict = com.example.zhengdao.baopu.loop.ConflictVerdict.CONFLICT,
            conflicts = emptyList(),
            reason = "sim:trace/beat=7 报 1 条同维冲突",
        )
        // 本轮判定事实与快照同值，且没有独立事实 ⇒ 必须 Absent，不能自证无差量
        putOwnVerdict(root, "冲突", 1000L, 1000L)
        val outcome = ReflectHistoryService.settleReplay(
            root, 1000L, check, com.example.zhengdao.baopu.loop.BItemp(1000L, 1000L),
        )
        assertTrue(outcome is ReplayOutcome.Absent)
        val snapText = DecisionSnapshotLedger(root).file().readText()
        assertTrue("快照留 reason", snapText.contains("sim:trace/beat=7 报 1 条同维冲突"))
        assertTrue("快照留 verdict", snapText.contains("verdict=冲突"))
        assertTrue("快照有 raw 字段", snapText.contains("\"raw\""))
        val snap = DecisionSnapshotLedger(root).read("verdict:1000")!!
        assertTrue("回读原始输入不丢", snap.rawInput.contains("sim:trace/beat=7") && snap.rawInput.contains("conflicts="))
    }

    @Test
    fun `接入_WorldModel门面可读且SimStep可达`() {
        val worldModel = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val simStep = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val port = flat(src("app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectReplayReadPort.kt"))
        assertTrue("门面只转发 SimStep", worldModel.contains("fun reflectReplay(rootPath: String?, decisionId: String, nowMs: Long): String = SimStep.reflectReplayLine(rootPath, decisionId, nowMs)"))
        assertTrue("门面登记 file:行 到 SimStep", worldModel.contains("state/simulate/SimStep.kt:reflectReplayLine"))
        assertTrue("SimStep 只读出口转发中性口", simStep.contains("fun reflectReplayLine(rootPath: String?, decisionId: String, nowMs: Long): String = ReflectReplayReadPort.line(rootPath, decisionId, nowMs)"))
        assertTrue("中性口转发真历史服务", port.contains("ReflectHistoryService.replayLine(File(rootPath), decisionId, nowMs)"))

        // 功能可达：中性口回显一行，真源必须指到具体 fact ID，不指源码文件位置
        val root = ws()
        RuleVersionSource.ensureRecorded(root, 1000L, "v1")
        snapshot(root)
        putVerdictTruth(root, "通过", 1000L, 1000L, "obs:facade:1000")
        val line = com.example.zhengdao.baopu.loop.reflect.ReflectReplayReadPort.line(root.path, "verdict:1000", 1000L)
        assertTrue("[反思回放] 行须可读", line.startsWith("[反思回放]"))
        assertTrue("真源指 fact ID", line.contains("world-sim/verdict#obs:facade:1000=通过"))
        assertTrue("真源带 origin 分账", line.contains("candidate"))
        assertFalse("真源不许指源码行", line.contains("LoopWorldProto.kt:"))
        assertFalse("规则定位不许指源码行", line.contains("ReflectHistory.kt:"))
        assertTrue("规则账回显", line.contains("规则版本.jsonl#loop.conflict.sim@v1"))
    }

    @Test
    fun `R5_硬规七_新增顶层声明全internal`() {
        listOf(
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectHistory.kt",
            "app/src/main/java/com/example/zhengdao/baopu/loop/reflect/ReflectReplayReadPort.kt",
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
