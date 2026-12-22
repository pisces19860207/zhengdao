// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十六批 · 1466 LoopService replaysAdded 统计口径修正：
// 只有 settleReplay 真返回 ReplayOutcome.Reported 才计 1；Absent 与异常都不计。
// 不改回放本体与账本；既有 776 段 A 语义与 WorldModel/SimStep 门面链不回归。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.loop.reflect.DecisionSnapshotLedger
import com.example.zhengdao.baopu.loop.reflect.ReflectLedger
import com.example.zhengdao.baopu.loop.reflect.ReflectHistoryService
import com.example.zhengdao.baopu.loop.reflect.ReplayOutcome
import com.example.zhengdao.baopu.worldproto.ProtoStatus
import com.example.zhengdao.baopu.worldproto.WorldFact
import com.example.zhengdao.baopu.worldproto.WorldProtoStore
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ReplaysAddedCountTest {

    private val dirs = mutableListOf<File>()

    private fun ws(): File = Files.createTempDirectory("loop-replays-added-").toFile().also { dirs += it }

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

    private val noSurface: (List<OpinionConflict>, Long) -> Int = { _, _ -> 0 }

    private fun worldRead(sim: WorldSimRuntime.SimReading? = null): WorldStateRead = WorldStateRead(
        activityGrades = listOf("中", "低"), activityWindow = "近三日", activitySource = "活动读数",
        weightMassSource = "重量读数", weightVolume = listOf("积液", "适中"), rankDirection = "常态", sim = sim,
    )

    private fun checkOf(time: BItemp): ConflictCheck = LoopConflictGate.fromSimTrace(null, time)

    /**
     * 1464 后的独立真源：world_fact 既有的 candidate 观测（origin≠verdict），可被 truthAt 双时间读到。
     * 1464 的 truthAt 排除本轮 recordVerdict 写的 origin=verdict 事实；不补这行，settleReplay 只会 Absent。
     */
    private fun seedIndependentTruth(root: File, value: String = "通过", txMs: Long = 1_000L, id: String = "obs:$txMs") {
        WorldProtoStore(root).importFact(
            WorldFact(
                id = id, term = "EVENT", subject = "world-sim", predicate = "verdict", value = value,
                validFromMs = txMs, validToMs = null, recordedAtMs = txMs,
                status = ProtoStatus.UNKNOWN, provenance = "llm", origin = "candidate",
            ),
        )
    }

    @Test
    fun `R1_统计口径按Reported计且旧写法不得复活`() {
        val rel = "app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt"
        val anchor = "}.getOrNull() is ReplayOutcome.Reported"
        assertTrue("生产统计口径锚点须唯一：${ContentAnchor.violationsOf(rel, anchor)}",
            ContentAnchor.violationsOf(rel, anchor).isEmpty())
        // 负例：把旧写法喂给同一判据必须红（不许恒真）
        val old = "val replay = runCatching { ReflectHistoryService.settleReplay(wsRoot, nowMs, sim.check, time) is ReplayOutcome.Reported }.isSuccess"
        assertTrue("负例必须被判据拒绝", ContentAnchor.violations(old, anchor).isNotEmpty())
        assertTrue("生产源码不得残留旧 .isSuccess 统计口径",
            !src(rel).contains("settleReplay(wsRoot, nowMs, sim.check, time) is ReplayOutcome.Reported"))
    }

    @Test
    fun `R2_默认路径Reported计1且回放账落一行`() {
        val root = ws()
        seedIndependentTruth(root)   // 1464 后：真源只认独立事实（origin≠verdict）
        val out = LoopService.settle(root, 1_000L, 7L, world = { worldRead() }, surface = noSurface)
        assertEquals(ConflictVerdict.UNKNOWN, out.verdict)
        assertEquals(1, out.replaysAdded)
        assertEquals(1, ReflectLedger(root).records().size)
        assertEquals("verdict:1000", ReflectLedger(root).records().single().decisionId)
    }

    @Test
    fun `R2_默认路径真Absent不加计数且不落回放账`() {
        val root = ws()
        // 真源侧触发 Absent：把决策快照账路径建成目录，DecisionSnapshotLedger.record 返回 false，
        // settleReplay 读不到快照 ⇒ ReplayOutcome.Absent（非异常，旧 .isSuccess 写法会错加 1）。
        val realSnap = DecisionSnapshotLedger(root).file()
        assertTrue("生产快照账路径须落在工作区内", realSnap.absolutePath.startsWith(root.absolutePath))
        realSnap.parentFile.mkdirs()
        assertTrue("快照账目录占位须成功", realSnap.mkdirs())
        val time = BItemp(1_000L, 1_000L)
        val outcome = ReflectHistoryService.settleReplay(root, 1_000L, checkOf(time), time)
        assertTrue("前置条件：真回放返回 Absent", outcome is ReplayOutcome.Absent)
        assertTrue("前置条件：Absent 不落回放账", ReflectLedger(root).records().isEmpty())

        val out = LoopService.settle(root, 2_000L, 7L, world = { worldRead() }, surface = noSurface)
        assertEquals(0, out.replaysAdded)
        assertTrue("Absent 后回放账仍为空", ReflectLedger(root).records().isEmpty())
    }

    @Test
    fun `R2_注入Absent不加且注入Reported加1`() {
        val absentRoot = ws()
        val absent = LoopService.settle(
            absentRoot, 1_000L, 7L, world = { worldRead() }, surface = noSurface,
            settleReplay = { _, _, _, _ -> ReplayOutcome.Absent("注入 Absent") },
        )
        assertEquals(0, absent.replaysAdded)
        assertTrue("Absent 不落回放账", ReflectLedger(absentRoot).records().isEmpty())

        val reportedRoot = ws()
        seedIndependentTruth(reportedRoot)   // 1464 后：真源只认独立事实（origin≠verdict）
        val reported = LoopService.settle(
            reportedRoot, 1_000L, 7L, world = { worldRead() }, surface = noSurface,
            settleReplay = { root, at, check, bt -> ReflectHistoryService.settleReplay(root, at, check, bt) },
        )
        assertEquals(1, reported.replaysAdded)
        assertEquals(1, ReflectLedger(reportedRoot).records().size)
    }

    @Test
    fun `R2_回放抛异常不算成功且收工其余入账不受影响`() {
        val root = ws()
        val out = LoopService.settle(
            root, 1_000L, 7L, world = { worldRead() }, surface = noSurface,
            settleReplay = { _, _, _, _ -> throw IllegalStateException("回放异常注入") },
        )
        assertEquals(0, out.replaysAdded)
        assertTrue("回放异常不影响段A 事件入账", LoopLedger(root).events().isNotEmpty())
        assertTrue("回放异常不落回放账", ReflectLedger(root).records().isEmpty())
    }

    @Test
    fun `R3_既有776段A语义不回归且治理快照回放计数一致`() {
        val root = ws()
        seedIndependentTruth(root)   // 1464 后：真源只认独立事实（origin≠verdict）
        val out = LoopService.settle(root, 1_000L, 7L, world = { worldRead() }, surface = noSurface)
        assertEquals(1, out.replaysAdded)
        assertTrue("收工事件含 ROUND_SETTLED 与 WORLD_STATE",
            LoopLedger(root).events().any { it.kind == LoopEventKind.ROUND_SETTLED } &&
                LoopLedger(root).events().any { it.kind == LoopEventKind.WORLD_STATE })
        val snap = LoopGovernance.snapshot(root)
        assertTrue("治理快照回放计数应与 replaysAdded 一致", snap.contains("｜回放 1｜"))
    }

    @Test
    fun `接入_WorldModel门面可读且SimStep可达链不回归`() {
        val worldModel = flat(src("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"))
        val simStep = flat(src("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        assertTrue("WorldModel 门面转发 SimStep（file:行）",
            worldModel.contains("fun reflectReplay(rootPath: String?, decisionId: String, nowMs: Long): String = SimStep.reflectReplayLine(rootPath, decisionId, nowMs)"))
        assertTrue("SimStep 可达回放只读口（file:行）",
            simStep.contains("fun reflectReplayLine(rootPath: String?, decisionId: String, nowMs: Long): String = ReflectReplayReadPort.line(rootPath, decisionId, nowMs)"))
    }

    @Test
    fun `R5_硬规七_生产顶层声明零新增`() {
        val text = src("app/src/main/java/com/example/zhengdao/baopu/loop/LoopService.kt")
        val bad = text.lines().filter { line ->
            line.isNotEmpty() && !line.startsWith(" ") && !line.startsWith("\t") &&
                Regex("^(?:public\\s+|protected\\s+)?(?:(?:sealed|abstract|open|data|enum|value|annotation|inline|suspend|const|external|operator|infix|tailrec|lateinit)\\s+)*(?:class|object|interface|fun|val|var|typealias)\\b")
                    .containsMatchIn(line) &&
                !line.startsWith("internal ") && !line.startsWith("private ")
        }
        assertTrue("LoopService.kt 出现公开顶层声明（硬规七）：$bad", bad.isEmpty())
    }
}
