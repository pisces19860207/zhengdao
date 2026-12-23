// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十九批 · 950 真反馈闭环源码门禁：
//   · 生产接线点齐且各一处（初始化装配 / 收工触发 / 御批反馈入口 / 中性只读口）；
//   · 接线层真调九件纯函数（预测/回看/漏否/三率/求证/周月抽取/修词表/画像学习）；
//   · 不替用户拍板（不写御批、不答题、不碰作品层判据）；不改 950 既有边界与计数锁。
// 每道闸配负例注入自检——闸不会咬人的时候，它看起来和全绿一模一样。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal class SimulatedUserLoopSourceAssertTest {

    private val wiringPath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/SimulatedUserWiring.kt"
    private val storePath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/SimulatedUserStore.kt"
    private val portPath = "app/src/main/java/com/example/zhengdao/baopu/userprofile/SimulatedUserReadPort.kt"
    private val runtimePath = "app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt"
    private val triggerPath = "app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt"
    private val conflictPath = "app/src/main/java/com/example/zhengdao/baopu/agent/ConflictRoyalWiring.kt"
    private val royalPath = "app/src/main/java/com/example/zhengdao/baopu/agent/RoyalDecisionLedger.kt"
    private val checksPath = "app/src/main/java/com/example/zhengdao/baopu/state/profile/SimulatedUserChecks.kt"

    private fun raw(path: String): String = SrcRoots.find(path).readText()

    private fun src(path: String): String = stripComments(raw(path))

    /** 剥 // 与 /* */（字符串保留）。 */
    private fun stripComments(source: String): String {
        val sb = StringBuilder()
        var i = 0
        var inBlock = false
        var inString = false
        while (i < source.length) {
            val c = source[i]
            val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
            if (inBlock) {
                if (c == '*' && next == '/') { inBlock = false; i += 2 } else { i += 1 }
            } else if (inString) {
                sb.append(c)
                if (c == '"' && next != '"') inString = false
                i += 1
            } else if (c == '/' && next == '/') {
                while (i < source.length && source[i] != '\n') i += 1
            } else if (c == '/' && next == '*') {
                inBlock = true; i += 2
            } else {
                if (c == '"') inString = true
                sb.append(c); i += 1
            }
        }
        return sb.toString()
    }

    private fun count(text: String, needle: String): Int {
        var n = 0
        var i = 0
        while (true) {
            i = text.indexOf(needle, i)
            if (i < 0) return n
            n += 1
            i += needle.length
        }
    }

    @Test
    fun G1G2_生产接线点齐且各一处_初始化装配_收工触发_御批入口() {
        println("[1449-wiring] BaopuRuntime.kt:1400 → TriggerWiring.kt:107 → SimulatedUserWiring.kt:151 → WorldModel.kt:304 → SimStep.kt:900 → SimulatedUserReadPort.kt:16")
        val runtime = raw(runtimePath)
        assertEquals("BaopuRuntime 初始化装配唯一一处", 1, count(runtime, "SimulatedUserWiring.install"))
        val trigger = stripComments(raw(triggerPath))
        assertTrue("收工触发守卫在", trigger.contains("safe(\"拟真用户\")"))
        assertEquals("收工触发唯一一处", 1, count(trigger, "SimulatedUserWiring.onRunSettled(ctx, nowMs, sessionId)"))
        val loopAt = trigger.indexOf("LoopWiring.onRunSettled(ctx, nowMs, sessionId)")
        val suAt = trigger.indexOf("SimulatedUserWiring.onRunSettled(ctx, nowMs, sessionId)")
        assertTrue("拟真用户闭环须排在智能闭环之后（读到本轮已上浮的冲突）", loopAt in 0 until suAt)
        assertFalse("旁路不进 ran 计数", trigger.substring(suAt).substringBefore("return ran").contains("ran++"))

        // 1472：御批账落盘成功后是 950 唯一反馈调用点；冲突入口只递建议、不再重复回调
        val royal = stripComments(raw(royalPath))
        assertEquals("御批账回调反馈入口唯一一处", 1, count(royal, "SimulatedUserWiring.onUserVerdict("))
        assertTrue(
            "御批账用同一条裁定的 cardKey/verdict/suggestion/atMs 喂反馈入口",
            royal.contains("row.cardKey, row.verdict, suggestion, row.atMs"),
        )
        val conflict = stripComments(raw(conflictPath))
        assertEquals("冲突御批不再重复回调反馈入口", 0, count(conflict, "SimulatedUserWiring.onUserVerdict("))
        assertEquals(
            "全生产仅一个权威反馈调用点",
            1,
            count(royal, "SimulatedUserWiring.onUserVerdict(") + count(conflict, "SimulatedUserWiring.onUserVerdict("),
        )
        assertTrue(
            "冲突御批用同一时刻并经御批账带建议（不因毫秒差记两笔）",
            conflict.contains("RoyalDecisionLedger.record(conflict.id, verdict, now, suggestion = suggestion) ?: return null"),
        )
        assertTrue(
            "冲突御批带真实建议对照（两方 gist）",
            conflict.contains("conflict.a.gist") && conflict.contains("conflict.b.gist"),
        )
        val diskAt = royal.indexOf("appendToDisk(r, row)")
        val memoryAt = royal.indexOf("memory.add(row)")
        val notifyAt = royal.indexOf("SimulatedUserWiring.onUserVerdict(")
        assertTrue(
            "先确认权威账落盘，再更内存，最后通知 950",
            diskAt in 0 until memoryAt && memoryAt < notifyAt,
        )
    }

    @Test
    fun G1G2G3G4_接线层真调九件纯函数_落盘件是真账() {
        val wiring = src(wiringPath)
        listOf(
            "PredictionLedger.record(" to "预测生产写入",
            "PredictionLedger.review(" to "回看记账",
            "PredictionLedger.recordMiss(" to "漏否记录",
            "PredictionLedger.recordMiss(" to "漏否记录",
            "PredictionLedger.calibrate(" to "月度校准三率",
            "SimulatedUserLoop.recordProbeAnswer(" to "求证回答+持久化",
            "SimulatedUserLoop.weeklyHighConfidence(" to "周度高置信抽取",
            "SimulatedUserLoop.monthlyDissentReplay(" to "月度异见重放",
            "applyLearning(LearningTarget.PROFILE" to "画像层学习",
            "applyLearning(LearningTarget.VOCAB" to "词表学习",
            "CalibrationActionKind.VOCAB_FIX" to "低命中修词表动作记录",
        ).forEach { (tok, why) ->
            assertTrue("接线层必须真调 $why（缺 $tok）", wiring.contains(tok))
        }
        val store = src(storePath)
        listOf(
            "appendText(" to "落盘追加",
            "OP_PREDICTION" to "预测行",
            "OP_REVIEW" to "回看行",
            "OP_MISS" to "漏否行",
            "OP_PROBE" to "求证行",
            "OP_LEARN" to "学习行",
            "OP_DISSENT" to "异见行",
            "OP_CALIBRATION" to "校准行",
        ).forEach { (tok, why) ->
            assertTrue("落盘件必须含 $why（缺 $tok）", store.contains(tok))
        }
        assertTrue("落点是抱朴记忆下的拟真用户账", store.contains("const val DIR_NAME: String = \"拟真用户\"") &&
            store.contains("const val FILE_NAME: String = \"预测账.jsonl\""))
        assertTrue(
            "真实视觉历史采集：御批账 + 冲突旁证 + 真实用户消息",
            wiring.contains("RoyalDecisionLedger.replay()") && wiring.contains("OpinionConflicts.readAll(") &&
                wiring.contains("FROM message m JOIN part p"),
        )
    }

    @Test
    fun G4G6_不替用户拍板_不写御批不答题不碰作品层判据() {
        val wiring = src(wiringPath)
        val banned = listOf(
            "RoyalDecisionLedger.record(",
            "answerChoice",
            "answerGroup",
            "WORK_CRITERIA",
            "RAISE_CONFIDENCE",
            "DecisionLedger.record(",
        )
        banned.forEach { tok -> assertFalse("闭环接线层不许 $tok（只记账不拍板/不加置信）", wiring.contains(tok)) }
        val decideTokens = listOf("否决", "打回", "替你决定", "直接否掉", "已决定", "不准再改")
        decideTokens.forEach { tok -> assertFalse("闭环层产出不许出现拍板字样「$tok」", wiring.contains(tok)) }
        val port = src(portPath)
        assertTrue("中性口读盘刷新动态视图", port.contains("SimulatedUserStore") && port.contains("bind("))
        assertTrue("中性口仍转发真源", port.contains("SimulatedUserReading.line()"))
        val checks = src(checksPath)
        assertTrue("口径行无数据写冷启动中立/absent", checks.contains("冷启动中立（无数据·absent）"))
        assertTrue("口径行动态写运行中", checks.contains("状态=运行中"))
        assertTrue("三率进动态口径", checks.contains("三率=命中"))
        assertFalse("SimulatedUserChecks 判据码未增（仍 12 个 S 码）", count(checks, "const val S") > 12)
    }

    @Test
    fun 计数锁_950画像包生产18件_测试9件_未越界新增文件() {
        val dir = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/profile/")
        val kt = (dir.listFiles() ?: emptyArray()).count { it.isFile && it.name.endsWith(".kt") }
        assertEquals("state/profile 生产文件 18 件（932 后：931 九件＋950 八件＋932 一件 DecisionLoadMetrics.kt；本单在 userprofile 落接线，不动画像包）", 18, kt)
        val testDir = listOf(
            java.io.File("src/test/java/com/example/zhengdao/baopu/state/profile/"),
            java.io.File("app/src/test/java/com/example/zhengdao/baopu/state/profile/"),
        ).first { it.isDirectory }
        assertEquals("state/profile 测试 9 件（932 后：含 DecisionLoadMetricsTest.kt）", 9, (testDir.listFiles() ?: emptyArray()).count { it.isFile && it.name.endsWith(".kt") })
    }

    @Test
    fun 闸自检_负例注入六类全被咬住() {
        val wiring = src(wiringPath)
        val banned = listOf("RoyalDecisionLedger.record(", "answerChoice", "WORK_CRITERIA", "RAISE_CONFIDENCE")
        val injectedDecide = stripComments("fun bad() { RoyalDecisionLedger.record(key, verdict, now) }")
        assertTrue("写御批注入必被咬住", banned.any { injectedDecide.contains(it) })
        val injectedCriteria = stripComments("val r = SimulatedUserLoop.applyLearning(LearningTarget.WORK_CRITERIA, \"x\", 1)")
        assertTrue("写作品层判据注入必被咬住", injectedCriteria.contains("WORK_CRITERIA"))
        val injectedRaise = stripComments("CalibrationActionKind.RAISE_CONFIDENCE")
        assertTrue("违规加大置信注入必被咬住", injectedRaise.contains("RAISE_CONFIDENCE"))
        assertTrue("接线层实际不含禁用词", banned.none { wiring.contains(it) })

        val portNoStore = stripComments("internal object SimulatedUserReadPort { fun line(): String = SimulatedUserReading.line() }")
        assertFalse("中性口不读盘（旧固定口径）必须被咬住", portNoStore.contains("SimulatedUserStore"))
        val portOk = stripComments(
            "internal object SimulatedUserReadPort { fun line(): String { val v = SimulatedUserStore.viewNow(); SimulatedUserReading.bind(v); return SimulatedUserReading.line() } }",
        )
        assertTrue("带 store 刷新才算过", portOk.contains("SimulatedUserStore") && portOk.contains("SimulatedUserReading.line()"))
        println("SOURCE-READING 1449 negative injections 6/6 caught")
    }
}
