// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十三批 · 源码门禁（判据③⑥＋追加边界①②③）。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnnRankSourceAssertTest {

    private val brainDir = "app/src/main/java/com/example/zhengdao/baopu/brain/"
    private val profileDir = "app/src/main/java/com/example/zhengdao/baopu/state/profile/"

    private fun code(path: String): String = stripComments(SrcRoots.find(path).readText())

    // ── 判据③：不触碰任何 pass/deny 判定点 ──────────────────────────────────
    @Test
    fun `排序器不含通过或否决判定字样`() {
        val banned = listOf(
            "verdict", "Verdict", "veto", "Veto", "PASS", "FAIL", "DENY", "pass(", "deny(",
            "通过", "否决", "定案", "打回",
        )
        for (name in listOf("SnnRanker.kt", "PersonaTierMap.kt")) {
            val text = code(brainDir + name)
            banned.forEach { tok ->
                assertFalse("$name 不得出现判定字样 $tok", text.contains(tok))
            }
        }
    }

    @Test
    fun `右相验收链不引用SNN或人格`() {
        val gate = code("app/src/main/java/com/example/zhengdao/baopu/verify/ChancellorGate.kt")
        val tokens = listOf(
            "SnnRanker", "SnnRankSwitch", "PersonaTierMap", "RightChancellorBridge",
            "UserValues", "UserState", "state.profile", "baopu.brain",
        )
        tokens.forEach { tok ->
            assertFalse("右相验收判据不许出现 $tok", gate.contains(tok))
        }
        val enumLine = gate.lines().firstOrNull { it.contains("enum class ChancellorVerdict") }
            ?: error("找不到 ChancellorVerdict")
        val states = Regex("[A-Z_]{2,}").findAll(enumLine.substringAfter("{").substringBefore("}"))
            .map { it.value }.toList()
        assertEquals("右相三态原样", listOf("PASS", "FAIL", "UNVERIFIABLE"), states)
    }

    // ── 判据⑥：不做训练/学习（无训练路径、无可变权重更新） ─────────────────
    @Test
    fun `排序器无训练与权重更新路径`() {
        val banned = listOf(
            "train", "Train", "learn", "Learn", "gradient", "optimizer", "backprop",
            "updateWeight", "adjustWeight", "fit(", "mutableMapOf", "mutableListOf",
        )
        for (name in listOf("SnnRanker.kt", "PersonaTierMap.kt")) {
            val text = code(brainDir + name)
            banned.forEach { tok ->
                assertFalse("$name 不得出现训练/学习路径 $tok", text.contains(tok))
            }
        }
        val ranker = code(brainDir + "SnnRanker.kt")
        assertTrue("排序器必须显式做同集合断言", ranker.contains("requireSameSet("))
        assertTrue("排序器必须显式按原序稳定兜底", ranker.contains("thenBy { it.originalIndex }"))
        assertTrue("默认开必须钉在唯一开关", ranker.contains("ENABLED_DEFAULT"))
    }

    // ── 追加①：人格 values/states 先落档位映射表，不塞连续值 ────────────────
    @Test
    fun `人格进网络前必有档位映射表且无连续值参数`() {
        val table = code(brainDir + "PersonaTierMap.kt")
        listOf("VALUE_LEVEL_TO_TIER", "PRESSURE_TO_TIER", "MOOD_TO_TIER", "BUDGET_TO_TIER", "stateTier(")
            .forEach { tok -> assertTrue("映射表缺少 $tok", table.contains(tok)) }
        for (name in listOf("SnnRanker.kt", "PersonaTierMap.kt")) {
            val text = code(brainDir + name)
            // 对拍用的一致率是 Double 读数（不属于特征输入）；特征只收档位。
            val featureText = text.substringBefore("internal object RankAgreement")
            assertFalse("$name 特征入参不得出现 Double", featureText.contains("Double"))
            assertFalse("$name 特征入参不得出现 Float", featureText.contains("Float"))
        }
        val ranker = code(brainDir + "SnnRanker.kt")
        val candidateBlock = ranker.substringAfter("internal data class RankCandidate").substringBefore("}")
        val sceneBlock = ranker.substringAfter("internal data class RankScene").substringBefore("}")
        assertFalse("候选特征只收 Int 档位", candidateBlock.contains("Double") || candidateBlock.contains("Float"))
        assertFalse("上下文档位只收 Int 档位", sceneBlock.contains("Double") || sceneBlock.contains("Float"))
        assertTrue("候选特征三个 tier 字段都是 Int", Regex(": Int").findAll(candidateBlock).count() >= 3)
        assertFalse("特征入参不许是连续值", Regex("RankCandidate\\([^)]*Double").containsMatchIn(ranker))
        // 四个桥接文件必须经 PersonaTierMap 取值，不许直接把 level/ordinal 塞给 RankScene/RankCandidate。
        val bridges = listOf("CardDecision.kt", "MediatorProfileBridge.kt", "LeftPhaseInput.kt", "RightChancellorBridge.kt")
        for (name in bridges) {
            val text = code(profileDir + name)
            if (name != "LeftPhaseInput.kt") {
                assertTrue("$name 必须经 PersonaTierMap.valueTier", text.contains("PersonaTierMap.valueTier("))
            } else {
                assertFalse("左相不读画像，不许取 values 档", text.contains("PersonaTierMap.valueTier("))
            }
            assertTrue("$name 必须经 PersonaTierMap.stateTier", text.contains("PersonaTierMap.stateTier("))
        }
    }

    // ── 追加②：弹卡三信号在 why 里分列 ──────────────────────────────────────
    @Test
    fun `弹卡why分列values冲突_state高压_SNN优先级`() {
        val card = code(profileDir + "CardDecision.kt")
        assertTrue("必须有 values冲突 标签", card.contains("values冲突：\$valuesConflict"))
        assertTrue("必须有 state高压 标签", card.contains("state高压：\$stateHighPressure"))
        assertTrue("必须有 SNN优先级 标签", card.contains("SNN优先级：\$snnPriority"))
        val sig = card.substringAfter("internal data class CardWhySignals")
            .substringBefore("}")
        listOf("valuesConflict", "stateHighPressure", "snnPriority").forEach { field ->
            assertTrue("三信号必须是独立字段：$field", sig.contains(field))
        }
        assertFalse("不许合并成单一 score 字段", Regex("\\b(score|totalScore|aggregate)\\b").containsMatchIn(sig))
    }

    // ── 追加③：验收侧只许 hint（右相输出 SNN/人格项必须是 hint 类型） ───────
    @Test
    fun `右相SNN与人格项只许RightHint类型`() {
        val bridge = code(profileDir + "RightChancellorBridge.kt")
        assertTrue(
            "rankedHints 必须返回 List<RightHint>",
            Regex("fun\\s+rankedHints\\s*\\([^)]*\\)\\s*:\\s*List<RightHint>").containsMatchIn(bridge),
        )
        assertFalse("右相桥不许出现 ChancellorVerdict", bridge.contains("ChancellorVerdict"))
        assertFalse("右相桥不许出现 verdict/veto 字段", Regex("\\b(verdict|veto)\\b").containsMatchIn(bridge))
        val hint = code(profileDir + "RightChancellorBridge.kt").substringAfter("data class RightHint")
            .substringBefore(")")
        listOf("text", "why", "`when`").forEach { field ->
            assertTrue("RightHint 只留提示字段：$field", hint.contains(field))
        }
        assertFalse("RightHint 不许有否决字段", hint.contains("verdict") || hint.contains("veto"))
    }

    // ── 开关默认开、不接用户设置键 ───────────────────────────────────────────
    @Test
    fun `开关默认开且没有用户设置开关`() {
        val ranker = code(brainDir + "SnnRanker.kt")
        assertTrue("默认开必须为 true", ranker.contains("ENABLED_DEFAULT: Boolean = true"))
        assertFalse("不接 SharedPreferences 用户设置", ranker.contains("SharedPreferences"))
        assertFalse("不接 getBoolean 用户设置", ranker.contains("getBoolean"))
        assertEquals("默认开", true, SnnRankSwitch.ENABLED_DEFAULT)
        val bridgeText = listOf("CardDecision.kt", "MediatorProfileBridge.kt", "LeftPhaseInput.kt", "RightChancellorBridge.kt")
            .joinToString("\n") { code(profileDir + it) }
        assertTrue("桥接默认继承开关默认开", bridgeText.contains("enabled: Boolean = SnnRankSwitch.ENABLED_DEFAULT"))
    }

    @Test
    fun `788的LIF参数未被本批改动`() {
        val lif = code(brainDir + "LifNeuron.kt")
        assertTrue("步长 5 ms 原样", lif.contains("const val DT_MS = 5.0"))
        assertTrue("步数上限 1200 原样", lif.contains("const val MAX_STEPS = 1200"))
        assertTrue("神经元 64 原样", lif.contains("const val N_TOTAL = 64"))
        assertTrue("seed 0x5eed 原样", lif.contains("const val SEED = 0x5eedL"))
        val round = code(brainDir + "SnnRanker.kt")
        assertFalse("排序器不许改写 LIF 参数", round.contains("LifParams.") && round.contains("const val DT_MS"))
    }

    /** 剥 // 与 /* */（不剥字符串）。 */
    private fun stripComments(source: String): String {
        val sb = StringBuilder()
        var i = 0
        var inBlock = false
        while (i < source.length) {
            if (!inBlock && source.startsWith("//", i)) {
                while (i < source.length && source[i] != '\n') {
                    sb.append(' ')
                    i += 1
                }
                continue
            }
            if (!inBlock && source.startsWith("/*", i)) {
                inBlock = true
                sb.append("  ")
                i += 2
                continue
            }
            if (inBlock && source.startsWith("*/", i)) {
                inBlock = false
                sb.append("  ")
                i += 2
                continue
            }
            val c = source[i]
            sb.append(if (inBlock && c != '\n') ' ' else c)
            i += 1
        }
        return sb.toString()
    }
}