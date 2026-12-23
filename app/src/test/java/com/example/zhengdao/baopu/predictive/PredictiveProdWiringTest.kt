// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十七批 · 1441 预测编码生产接线（R1–R4/R7 判据）。
// R1 生产调用点（WorldSimRuntime.lines 真调 + BaopuRuntime 装配）；
// R2 真实上一拍/下一拍 + 预测账落盘（id/预测/实际/偏差/时间）；
// R3 缺数据 absent 不造；R4 档位越界/重复维度负例；R7 只报不裁决。
package com.example.zhengdao.baopu.predictive

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.inspect.PredictiveHistoryLedger
import com.example.zhengdao.baopu.inspect.PredictiveWiring
import com.example.zhengdao.baopu.state.environment.EnvironmentSolver
import com.example.zhengdao.baopu.state.environment.EnvironmentState
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimBeat
import com.example.zhengdao.baopu.state.simulate.SimDim
import com.example.zhengdao.baopu.state.simulate.SimLevel
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal class PredictiveProdWiringTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val nowMs = 1_700_000_000_000L

    private fun hotEnv(): EnvironmentState = EnvironmentSolver.solve(
        latitudeDeg = 23.0,
        dayOfYear = 200,
        trueSolarTimeH = 14.0,
        beaufort = 2,
        windDirDeg = 90.0,
        tempC = 34.0,
        rhPct = 80.0,
        activity = 3,
        sandMoistureGrade = 1,
    )

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun assertRejects(block: () -> Unit, hint: String) {
        try {
            block()
            fail("应拒绝坏输入：$hint")
        } catch (e: IllegalArgumentException) {
            assertNotNull(e.message)
        }
    }

    @Before
    fun setUp() {
        PredictiveWiring.resetForTest()
        PredictiveReporter.shared.resetForTest()
        WorldSimRuntime.resetForTest()
    }

    @After
    fun tearDown() {
        PredictiveWiring.resetForTest()
        PredictiveReporter.shared.resetForTest()
        WorldSimRuntime.resetForTest()
    }

    @Test
    fun `R1_生产调用点_WorldSimRuntime真调且BaopuRuntime装配`() {
        val rel = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt"
        val runtime = source(rel)
        val anchor = "PredictiveWiring.onSimRun(input.initial, run)"
        assertTrue("生产推演收口须真调预测环", runtime.contains(anchor))
        val callLine = runtime.lines().indexOfFirst { it.contains(anchor) } + 1
        val simLine = runtime.lines().indexOfFirst { it.contains("WorldModel.simulate(") } + 1
        assertTrue("预测环调用须排在真实推演之后（sim=$simLine，环=$callLine）", callLine > simLine)

        val boot = source("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")
        assertTrue("运行期入口须装配预测环", boot.contains("com.example.zhengdao.baopu.inspect.PredictiveWiring.install("))
        assertTrue("装配须交工作区根", boot.contains("root = { workspaceRoot(appCtx) }"))
        assertTrue("装配须交时钟", boot.contains("now = { System.current" + "TimeMillis() }"))   // token 拆开拼：本断言不许被 ClockInjectTest C4 自吞计数
    }

    @Test
    fun `R1R2_真实上一拍到下一拍_高惊异分级并落预测账`() {
        val sink = ArrayList<String>()
        PredictiveWiring.install(root = { tmp.root }, now = { nowMs }, sink = { sink.add(it) })
        val initial = SceneState(beat = 0, levels = listOf(SimLevel(SimDim.ENV_SWEAT, 0)))
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(initial, listOf(SimBeat(env = hotEnv())), 1) },
            trace = {},
        )

        val line = WorldSimRuntime.lines().single()
        assertTrue("真实推演走完（不是拒绝/缺席）", line.contains("SIM-OK"))

        // 下一拍真实实际档来自 SimRun 落下的档表；这里只核对与预测账同一来源。
        val snapshot = WorldModel.predictiveCoding()
        assertTrue("门面可读预测编码上行行：$snapshot", snapshot.startsWith("[预测编码] "))
        assertFalse("上一拍真实有档，不能是 absent", snapshot.contains("absent"))
        assertTrue("上一拍 0 档→本拍高汗档，须判高惊异：$snapshot", snapshot.contains("高惊异"))
        assertEquals("高惊异一行交到上行链", 1, sink.size)
        assertEquals(snapshot, sink.single())

        val history = WorldModel.predictiveHistory()
        assertTrue("门面可读预测账：$history", history.startsWith("[预测账] id="))
        assertTrue("预测账须带预测", history.contains("预测=ENV_SWEAT=0"))
        assertTrue("预测账须带实际", history.contains("实际=") && history.contains("ENV_SWEAT="))
        assertTrue("预测账须带偏差", history.contains("偏差="))
        assertTrue("预测账须带时间", history.contains("时间=$nowMs"))

        val file = PredictiveHistoryLedger(tmp.root).file()
        assertTrue("预测账真落盘", file.isFile)
        val row = JSONObject(file.readLines(Charsets.UTF_8).single())
        assertTrue("预测 id 在场", row.getString("id").startsWith("pred-1-$nowMs-"))
        assertEquals(1, row.getInt("beat"))
        assertTrue(row.getString("predicted").contains("ENV_SWEAT=0"))
        assertTrue(row.getString("actual").contains("ENV_SWEAT="))
        assertTrue("真实下一拍档与上一拍差 ≥3", row.getInt("delta") >= 3)
        assertEquals("high", row.getString("tier"))
        assertEquals(nowMs, row.getLong("at"))
    }

    @Test
    fun `R2_世界模型门面可读且SimStep可达`() {
        val model = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        assertTrue("门面转发预测编码已接线", model.contains("fun predictiveCoding(): String = SimStep.predictiveCoding()"))
        assertTrue("门面转发预测账", model.contains("fun predictiveHistory(): String = SimStep.predictiveHistory()"))
        val step = source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        assertTrue("SimStep 可达预测账口", step.contains("fun predictiveHistory(): String = PredictiveHistoryReadPort.line()"))
        assertTrue("SimStep 可达预测编码口", step.contains("fun predictiveCoding(): String = PredictiveReporter.shared.snapshotLine()"))
        assertEquals("[预测账] absent", WorldModel.predictiveHistory())
        assertEquals("[预测编码] absent", WorldModel.predictiveCoding())
    }

    @Test
    fun `R2_R3_跨轮真实环_首轮缺上一拍absent次轮真比上一轮`() {
        PredictiveWiring.install(root = { tmp.root }, now = { nowMs })
        val beat = listOf(SimBeat(env = hotEnv()))
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(SceneState.start(), beat, 1) },
            trace = {},
        )

        // 首轮：SceneState.start() 空档表 + 无历史上一拍 ⇒ 缺数据，absent，不造。
        WorldSimRuntime.lines()
        assertEquals("[预测编码] absent", WorldModel.predictiveCoding())
        assertEquals("[预测账] absent", WorldModel.predictiveHistory())
        val ledger = PredictiveHistoryLedger(tmp.root)
        assertFalse("缺上一拍不许写预测账", ledger.file().exists())

        // 次轮：上一拍真实已给档 = 首轮终态真档；同环境再推一拍 ⇒ 真兑现，偏差 0 记 NONE。
        WorldSimRuntime.lines()
        val rows = ledger.all()
        assertEquals("次轮须记 1 条真实预测历史", 1, rows.size)
        assertEquals(SurpriseTier.NONE, rows.single().tier)
        assertEquals(0, rows.single().delta)
        assertTrue("预测=首轮真档", rows.single().predictedLine().contains("ENV_SWEAT="))
        assertEquals(rows.single().predictedLine(), rows.single().actualLine())
        assertTrue(WorldModel.predictiveHistory().startsWith("[预测账] id="))
    }

    @Test
    fun `R3_无实际档的空拍absent不造`() {
        PredictiveWiring.install(root = { tmp.root }, now = { nowMs })
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(SceneState.start(), listOf(SimBeat()), 1) },
            trace = {},
        )
        WorldSimRuntime.lines()
        assertEquals("[预测账] absent", WorldModel.predictiveHistory())
        assertFalse(PredictiveHistoryLedger(tmp.root).file().exists())
    }

    @Test
    fun `R4_档位越界构造期拒绝`() {
        assertRejects({ PredictiveLevel("ENV_SWEAT", 5) }, "ENV_SWEAT 上界 4")
        assertRejects({ PredictiveLevel("ENV_SWEAT", -1) }, "ENV_SWEAT 下界 0")
        assertRejects({ PredictiveLevel("SENSE_FEEL", 4) }, "SENSE_FEEL 上界 3")
        assertRejects({ PredictiveLevel("JOINT_ANGLE", 0) }, "JOINT_ANGLE 下界 1")
        assertRejects({ PredictiveLevel("A", -1) }, "占位维也不收负档")
        assertRejects({ PredictiveLevel("   ", 0) }, "空维名")
        // 合法档仍放行（业主包闭集内）。
        assertEquals(4, PredictiveLevel("ENV_SWEAT", 4).level)
    }

    @Test
    fun `R4_重复维度拒绝不冒充有效预测`() {
        val dup = listOf(PredictiveLevel("ENV_SWEAT", 1), PredictiveLevel("ENV_SWEAT", 2))
        assertRejects({ PredictiveCoding.predict(1, dup) }, "上一拍同维重复")
        assertRejects({ Prediction(1, dup, "dup") }, "预测同维重复")
        assertRejects({ PredictiveCoding.predict(1, listOf(PredictiveLevel("ENV_SWEAT", 1), PredictiveLevel("ENV_SWEAT", 1))) }, "同维同档也重复")
        // 坏输入不冒充有效预测：共享上行器不被写脏。
        assertRejects({ PredictiveReporter.shared.observe(1, dup, listOf(PredictiveLevel("ENV_SWEAT", 3))) }, "observe 坏上一拍")
        assertEquals(0L, PredictiveReporter.shared.reportCount())
        assertEquals(0L, PredictiveReporter.shared.unknownCount())
        assertEquals("[预测编码] absent", PredictiveReporter.shared.snapshotLine())
    }

    @Test
    fun `R4_预测账拒坏行_越界与重复维度不冒充`() {
        val ledger = PredictiveHistoryLedger(tmp.root)
        assertNull(
            "缺预测/缺实际不写账",
            ledger.append(1, emptyList(), listOf(PredictiveLevel("ENV_SWEAT", 1)), 0, SurpriseTier.NONE, nowMs),
        )
        val f = ledger.file()
        f.parentFile?.mkdirs()
        f.writeText(
            listOf(
                """{"id":"pred-1-9-1","beat":1,"predicted":"ENV_SWEAT=9","actual":"ENV_SWEAT=1","delta":8,"tier":"high","at":9}""",
                """{"id":"pred-1-9-2","beat":1,"predicted":"ENV_SWEAT=1,ENV_SWEAT=2","actual":"ENV_SWEAT=1","delta":0,"tier":"none","at":9}""",
                """{"id":"pred-1-9-3","beat":1,"predicted":"ENV_SWEAT=1","actual":"ENV_SWEAT=1","delta":0,"tier":"unknown","at":9}""",
                """not json""",
            ).joinToString("\n") + "\n",
            Charsets.UTF_8,
        )
        assertEquals("坏行一律跳过，不冒充有效预测", 0, ledger.all().size)
    }

    @Test
    fun `R7_只报不裁决_预测账行无裁决词`() {
        PredictiveWiring.install(root = { tmp.root }, now = { nowMs })
        val initial = SceneState(beat = 0, levels = listOf(SimLevel(SimDim.ENV_SWEAT, 0)))
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(initial, listOf(SimBeat(env = hotEnv())), 1) },
            trace = {},
        )
        WorldSimRuntime.lines()
        val history = WorldModel.predictiveHistory()
        val snapshot = WorldModel.predictiveCoding()
        for (bad in listOf("裁决", "判定", "处置", "否决", "VERDICT", "veto")) {
            assertFalse("预测账行不得含裁决词 $bad：$history", history.contains(bad))
            assertFalse("上行行不得含裁决词 $bad：$snapshot", snapshot.contains(bad))
        }
    }
}