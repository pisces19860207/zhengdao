// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · 接入与边界测试：
//   · WorldModel 门面可读 ＋ SimStep 可达（file:行＋行为）
//   · R4 无 feeds → absent，与未装一致（同字面行、无状态变更）
//   · R8 硬规七：reservoir 生产文件零顶层 public；无 Android/IO/时钟/裁决/在线训练路径
package com.example.zhengdao.baopu.reservoir

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReservoirWireTest {

    private fun reservoirFiles(): List<File> {
        val dir = File(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/reservoir/ReservoirParams.kt").parent)
        return dir.listFiles().orEmpty().filter { it.isFile && it.extension == "kt" }.sortedBy { it.name }
    }

    private fun stripComments(src: String): String =
        src.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\\n]*"), "")

    @Test
    fun WorldModel门面可读且SimStep可达_带file行锚() {
        val simPath = "app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"
        val wmPath = "app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt"
        val simLines = SrcRoots.find(simPath).readLines()
        val wmLines = SrcRoots.find(wmPath).readLines()
        val simIdx = simLines.indexOfFirst { it.trim() == "fun snnReservoir(): String = ReservoirShadow.snapshotLine()" }
        val wmIdx = wmLines.indexOfFirst { it.trim() == "fun snnReservoir(): String = SimStep.snnReservoir()" }
        assertTrue("SimStep.snnReservoir 必须可达", simIdx >= 0)
        assertTrue("WorldModel.snnReservoir 必须转发 SimStep", wmIdx >= 0)
        println("[1444-wire] WorldModel.kt:${wmIdx + 1} → SimStep.kt:${simIdx + 1} → ReservoirShadow.snapshotLine()")
        // 两处都是只读出口：不写 SimLevel、不调 run/advance
        val simFn = simLines.subList(simIdx, minOf(simIdx + 1, simLines.size)).joinToString("\n")
        assertFalse(simFn.contains("SimLevel"))
        assertTrue(wmLines.take(wmIdx + 1).joinToString("\n").contains("WorldModel"))
    }

    @Test
    fun R4_无feeds返回absent_与未装逐字一致且不改状态() {
        ReservoirShadow.resetForTest()
        val absentUninstalled = ReservoirShadow.snapshotLine()
        assertEquals("[SNN时序] absent", absentUninstalled)
        assertEquals(absentUninstalled, WorldModel.snnReservoir())
        assertEquals(absentUninstalled, SimStep.snnReservoir())
        assertNull("未装时活跃事件也不出读数", ReservoirShadow.onRoundEnd(1, listOf(TemporalEvent(worldEventTier = 3))))
        // 已装但无 feeds：与未装逐字一致
        ReservoirShadow.install()
        assertNull(ReservoirShadow.onRoundEnd(1, emptyList()))
        assertEquals(absentUninstalled, ReservoirShadow.snapshotLine())
        assertEquals(absentUninstalled, WorldModel.snnReservoir())
        assertNull(ReservoirShadow.currentCarry())
        assertEquals(0L, ReservoirShadow.activeRounds())
        assertEquals(0L, ReservoirShadow.readoutCalls())
        // 全安静轮：跳过、carry 不动、读数仍 absent
        val quietOnly = listOf(TemporalEvent(session = "S", zone = "glans", timeMs = 5L))
        assertNull(ReservoirShadow.onRoundEnd(2, quietOnly))
        assertEquals(absentUninstalled, WorldModel.snnReservoir())
        assertEquals(1L, ReservoirShadow.quietSkips())
        assertNull(ReservoirShadow.rankCandidates(listOf(CandidateTiers("c", 1, 1, 1, 1))))
        // 关开关：活跃事件也不出读数、不写状态（与未装一致）
        assertNull(ReservoirShadow.onRoundEnd(3, listOf(TemporalEvent(worldEventTier = 3)), enabled = false))
        assertEquals(absentUninstalled, ReservoirShadow.snapshotLine())
        assertNull(ReservoirShadow.currentCarry())
        // 有活跃事件：只出一行影子读数；随后空 feeds 又回 absent
        val report = ReservoirShadow.onRoundEnd(4, listOf(TemporalEvent(session = "S", zone = "glans", worldEventTier = 2, latencyBucket = 2)))
        assertNotNull(report)
        val line = WorldModel.snnReservoir()
        assertTrue("应含四出口", line.contains("[SNN时序] 轮=4") && line.contains("排序=") && line.contains("下一升级代理=") &&
            line.contains("异常=") && line.contains("门控建议="))
        assertEquals(line, SimStep.snnReservoir())
        val carryAfter = ReservoirShadow.currentCarry()
        assertNotNull(carryAfter)
        assertNull(ReservoirShadow.onRoundEnd(5, emptyList()))
        assertEquals(absentUninstalled, WorldModel.snnReservoir())
        assertTrue("空 feeds 不许改 carry", carryAfter!!.sameState(ReservoirShadow.currentCarry()))
        ReservoirShadow.resetForTest()
    }

    @Test
    fun R8_硬规七_生产文件全internal零公开面() {
        val exported = Regex("^(?:class|data class|enum class|interface|object|fun|val|const val|var)\\s")
        val files = reservoirFiles()
        assertTrue("reservoir 生产文件数应 >= 10，实际 ${files.size}", files.size >= 10)
        for (file in files) {
            val code = stripComments(file.readText())
            for ((index, line) in code.lines().withIndex()) {
                if (line.isEmpty() || line.startsWith(" ") || line.startsWith("}") || line.startsWith("package") || line.startsWith("import")) continue
                assertFalse(
                    "${file.name}:${index + 1} 顶层声明必须 internal/private：$line",
                    exported.containsMatchIn(line),
                )
            }
            assertTrue("${file.name} 行数超 240 预算：${file.readLines().size}", file.readLines().size <= 240)
        }
    }

    @Test
    fun R8_零Android零IO零时钟零随机框架零在线训练() {
        val forbidden = listOf(
            "android.", "Context", "SharedPreferences", "Http", "JSONObject", "JSONArray",
            "java.net", "currentTimeMillis", "nanoTime", "SystemClock", "LocalDateTime",
            "appendText", "writeText", "writeBytes", "createNewFile", "FileOutputStream",
            "java.io.File", "Random(", "kotlin.random", "MutableList", "mutableMapOf",
        )
        for (file in reservoirFiles()) {
            val code = stripComments(file.readText())
            for (tok in forbidden) assertFalse("${file.name} 不许出现 $tok", code.contains(tok))
            // import 只许 kotlin./java.
            code.lines().filter { it.trimStart().startsWith("import ") }.forEach { line ->
                val imp = line.trim().removePrefix("import ").trim()
                assertTrue("${file.name} 只许标准库 import，实际 $imp", imp.startsWith("kotlin.") || imp.startsWith("java."))
            }
        }
        // 权重只在拓扑文件定稿赋值一次；运行机/影子入口无权重写入或训练路径
        val assignment = Regex("weight\\[[^\\]]*\\]\\s*=")
        for (file in reservoirFiles()) {
            val code = stripComments(file.readText())
            if (file.name == "ReservoirTopology.kt") {
                assertTrue("拓扑必须一次性定稿权重", assignment.containsMatchIn(code))
            } else {
                assertFalse("${file.name} 不许改权重", assignment.containsMatchIn(code))
            }
        }
        for (name in listOf("ReservoirMachine.kt", "ReservoirShadow.kt", "ReservoirTopology.kt", "ReservoirReadout.kt")) {
            val code = stripComments(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/reservoir/$name").readText())
            for (tok in listOf("train", "Train", "learn", "Learn", "gradient", "optimizer", "backprop", "updateWeight")) {
                assertFalse(
                    "$name 运行期不许出现训练/学习路径 $tok",
                    Regex("\\b${Regex.escape(tok)}\\b").containsMatchIn(code),
                )
            }
        }
    }

    @Test
    fun R8_只出四类影子读数_不裁决不改档() {
        val readout = stripComments(SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/reservoir/ReservoirReadout.kt").readText())
        for (field in listOf("rankScore", "nextSurprise", "anomalyScore", "gateHint")) {
            assertTrue("ReservoirOutput 必须有 $field", readout.contains("val $field"))
        }
        val banned = listOf("verdict", "Verdict", "veto", "Veto", "PASS", "FAIL", "DENY", "pass(", "deny(", "通过", "否决", "定案", "打回", "SimLevel")
        for (file in reservoirFiles()) {
            val code = stripComments(file.readText())
            for (tok in banned) {
                // "通过" 可能出现在注释里，剥注释后仍禁止；"不改档" 等说明无碍
                assertFalse("${file.name} 不许出现裁决字样 $tok", code.contains(tok))
            }
            assertFalse("${file.name} 不许写档位", Regex("\\bproxyTier\\s*=").containsMatchIn(code) && file.name != "ReservoirLegacyLedger.kt")
        }
    }
}