// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十批 · 连续场景入口判据（R9/R10）：
//   R9  sceneFrom 有真实生产 caller（TriggerWiring 收工装配 → sceneNext(lastTerminalState)）；
//   R10 两拍接续：首拍空起点 → 终态拍 1 → 下一轮以终态拍 1 为起点 → 终态拍 2；
//       重置（detach）回首拍；Refused 不推进终态；scene() 仍是首拍空起点。
package com.example.zhengdao.baopu.state.worldmodel

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.PhysioCardSource
import com.example.zhengdao.baopu.calibration.SceneInputCardSource
import com.example.zhengdao.baopu.calibration.SceneInputFreshness
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.simulate.SceneState
import com.example.zhengdao.baopu.state.simulate.SimRun
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource
import java.io.File
import java.time.LocalDate
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class SceneContinuity1480Test {

    private val work = "测试作品"
    private val role = "男主甲"
    private val wiringSrc = "app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt"
    private val runtimeSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimRuntime.kt"
    private val sceneSrc = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldSimSceneSource.kt"
    private lateinit var ws: File

    @Before
    fun setUp() {
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 23) }
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        WorldSimRuntime.resetForTest()
        ws = File(System.getProperty("java.io.tmpdir"), "zd1480-${UUID.randomUUID()}")
        ws.mkdirs()
        val ledger = File(ws, "ledger.jsonl")
        CalibrationAssembly.wire({ ws }, { ledger }, { work }, { role })
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME)
            .writeText(CardSheetTemplate.emptyCardJson(work, role), Charsets.UTF_8)
        val facts = File(ws, "docs/facts")
        facts.mkdirs()
        val zones = listOf(File("docs/facts/anatomy-zones.json"), File("../docs/facts/anatomy-zones.json"))
            .firstOrNull { it.isFile } ?: error("找不到 669 词表 docs/facts/anatomy-zones.json")
        zones.copyTo(File(facts, "anatomy-zones.json"))
        File(roleDir(), PhysioCardSource.READING_NAME).writeText(
            """
            {"work":"$work","roleId":"$role",
             "ambientTemp":1,"humidity":1,"activity":2,
             "duration":1,"emotion":3,"individual":1,
             "source":"1480夹具·生理","asOf":"2026-12-23"}
            """.trimIndent(), Charsets.UTF_8,
        )
        File(roleDir(), SceneInputCardSource.READING_NAME).writeText(
            """
            {"work":"$work","roleId":"$role",
             "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
             "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL"},
             "source":"1480夹具·场景输入","asOf":"2026-12-23"}
            """.trimIndent(), Charsets.UTF_8,
        )
    }

    @After
    fun tearDown() {
        SceneInputFreshness.resetClock()
        WorldSimRuntime.detach()
        CalibrationAssembly.resetForTest()
        BaopuRuntime.currentRoleId = null
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    private fun stripText(text: String): String = text
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
        .lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    private fun stripped(rel: String): String = stripText(SrcRoots.find(rel).readText())

    /** 与 TriggerWiring 收工装配同形的场景闭包（生产用同一 sceneNext/lastTerminalState 链）。 */
    private fun installProductionSceneClosure() {
        WorldSimRuntime.install(
            scene = {
                WorldSimSceneSource.sceneNext(WorldSimRuntime.lastTerminalState())
                    ?: WorldSimSceneSource.scene()
            },
            trace = {},
        )
    }

    // ── R9：sceneFrom 生产 caller（源码锚 + 调用链）──────────────────────────

    @Test
    fun `R9_1480_sceneFrom经sceneNext接生产caller_源码锚唯一`() {
        val wiring = stripped(wiringSrc)
        assertTrue("生产装配须调 sceneNext：$wiring", wiring.contains("WorldSimSceneSource.sceneNext("))
        assertTrue("生产装配须把上一拍终态交给 sceneNext", wiring.contains("WorldSimRuntime.lastTerminalState()"))
        assertTrue("首拍/Reset 回落仍走 scene()", wiring.contains("WorldSimSceneSource.scene()"))
        // 负例自检：空文本不许假绿。
        assertFalse("负例自检", stripText("").contains("WorldSimSceneSource.sceneNext("))

        val anchors = listOf(
            sceneSrc to "fun sceneNext(previous: SceneState?)",
            sceneSrc to "if (previous == null) scene() else sceneFrom(previous)",
            runtimeSrc to "fun lastTerminalState(): SceneState?",
            runtimeSrc to "if (run is SimRun.Done) lastTerminal = run.state",
            wiringSrc to "WorldSimSceneSource.sceneNext(",
            wiringSrc to "WorldSimRuntime.lastTerminalState()",
        )
        anchors.forEach { (rel, anchor) ->
            assertEquals("锚 $rel｜$anchor", emptyList<String>(), ContentAnchor.violationsOf(rel, anchor))
        }
        assertTrue("锚负例自检：缺片段须红",
            ContentAnchor.violations("val x = 1", "NO-SUCH-ANCHOR-1480").firstOrNull() != null)
    }

    // ── R10：两拍接续（生产闭包 → WorldSimRuntime.lines 真跑）──────────────────

    @Test
    fun `R10_1480_两拍接续_首拍空起点_次拍接上一终态`() {
        installProductionSceneClosure()
        assertNull("首拍前无上一拍终态", WorldSimRuntime.lastTerminalState())

        val firstLine = WorldSimRuntime.lines().single()
        assertTrue("首拍须真走完：$firstLine", firstLine.contains("SIM-OK"))
        assertTrue("首拍终态拍号 1：$firstLine", firstLine.contains("终态拍1"))
        val firstTerminal = requireNotNull(WorldSimRuntime.lastTerminalState()) { "走完须记下终态" }
        assertEquals(1, firstTerminal.beat)
        assertTrue("终态带走上拍档表（不是空壳）", firstTerminal.levels.isNotEmpty())

        val secondLine = WorldSimRuntime.lines().single()
        assertTrue("次拍须真走完：$secondLine", secondLine.contains("SIM-OK"))
        assertTrue("次拍起点＝上一终态（拍 1 → 终态拍 2）：$secondLine", secondLine.contains("终态拍2"))
        val secondTerminal = requireNotNull(WorldSimRuntime.lastTerminalState())
        assertEquals(2, secondTerminal.beat)
        assertTrue("两拍终态必须不同（不是同一起点重放）", secondTerminal != firstTerminal)
    }

    @Test
    fun `R10_1480_sceneFrom直接用上一拍终态作起点_拍号接续`() {
        val firstInput = requireNotNull(WorldSimSceneSource.scene()) { "真源齐须出首拍" }
        assertEquals("首拍起点拍号 0", 0, firstInput.initial.beat)
        val firstRun = WorldModel.simulate(firstInput.initial, firstInput.beats, firstInput.maxSteps)
        assertTrue("首拍须走完：$firstRun", firstRun is SimRun.Done)
        val firstDone = firstRun as SimRun.Done
        val next = requireNotNull(WorldSimSceneSource.sceneFrom(firstDone.state)) { "上一终态须能作下一拍起点" }
        assertEquals("起点拍号＝上一终态拍号", 1, next.initial.beat)
        assertEquals("接续拍仍是一拍真输入", 1, next.beats.size)
        val second = WorldModel.simulate(next.initial, next.beats, next.maxSteps)
        assertTrue("接续拍须走完：$second", second is SimRun.Done)
        assertEquals("再走一拍到拍 2", 2, (second as SimRun.Done).state.beat)
        // sceneNext 二态：null ⇒ 首拍（拍 0）；有终态 ⇒ sceneFrom（拍 1）。
        assertEquals(0, requireNotNull(WorldSimSceneSource.sceneNext(null)).initial.beat)
        assertEquals(1, requireNotNull(WorldSimSceneSource.sceneNext(firstDone.state)).initial.beat)
    }

    @Test
    fun `R10_1480_reset回首拍_Refused不推进终态`() {
        installProductionSceneClosure()
        val first = WorldSimRuntime.lines().single()
        assertTrue(first.contains("终态拍1"))
        assertNotNull(WorldSimRuntime.lastTerminalState())
        // detach 清连续起点：重装后再跑仍是首拍终态拍 1。
        WorldSimRuntime.detach()
        assertNull("detach 须清连续起点", WorldSimRuntime.lastTerminalState())
        installProductionSceneClosure()
        val restarted = WorldSimRuntime.lines().single()
        assertTrue("重装后回首拍：$restarted", restarted.contains("终态拍1"))
        val before = requireNotNull(WorldSimRuntime.lastTerminalState())

        // Refused（空拍 ⇒ SIM-NO-BEAT）不推进终态：上一终态原样保留。
        WorldSimRuntime.install(
            scene = { WorldSimRuntime.SceneInput(SceneState.start(), emptyList(), maxSteps = 1) },
            trace = {},
        )
        val refused = WorldSimRuntime.lines().single()
        assertTrue("拒绝须如实写码：$refused", refused.contains("SIM-NO-BEAT"))
        assertFalse("拒绝不得冒充走完", refused.contains("SIM-OK"))
        assertEquals("Refused 不推进终态", before, WorldSimRuntime.lastTerminalState())

        // scene() 始终是首拍空起点（一拍，不冒充已连续）。
        val fresh = requireNotNull(WorldSimSceneSource.scene())
        assertEquals(0, fresh.initial.beat)
        assertEquals("首拍只给一拍", 1, fresh.beats.size)
    }
}
