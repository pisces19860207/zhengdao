// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 源码门禁（自检版）：950 八件生产源码 + 变异开关默认 + 接线 + 计数锁。
// 每道闸配负例注入自检：闸不会咬人的时候，它看起来和全绿一模一样。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class SimulatedUserSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/profile/"
    private val files = listOf(
        "SimulatedUserEvidence.kt",
        "RejectReasonVocab.kt",
        "ProfileLayers.kt",
        "SimulatedUserProfile.kt",
        "PredictionLedger.kt",
        "SimulatedUserLoop.kt",
        "SimulatedUserChecks.kt",
        "SimulatedUserSwitch.kt",
    )

    private val ioAndroidClock = listOf(
        "java.io", "InputStream", "readText", "File(", "ContentResolver", "android.",
        "System.currentTimeMillis", "System.nanoTime", "Instant.now", "Clock.system", "java.util.Random",
    )
    private val floatTokens = listOf("Double", "Float", "BigDecimal")
    private val wiringTokens = listOf("RunEngine", "ContextAssembler", "persistContract", "StateSummary", "RiskMatrix")
    private val bannedUpstream = listOf("state.persona", "state.relation", "baopu.profile", "portrait.", "PersonaValues")
    private val r8Tokens = listOf("baopu.state.profile.", "UserValues", "UserState", "LeftPhaseInput", "RightChancellorBridge")

    private fun raw(name: String): String = SrcRoots.find(dir + name).readText()

    private fun src(name: String): String = stripComments(raw(name))

    private fun stripped(text: String): String = stripComments(text)

    private fun repoSource(path: String): String = SrcRoots.find(path).readText()

    private fun ktCount(path: String): Int =
        (SrcRoots.find(path).listFiles() ?: emptyArray()).count { it.isFile && it.name.endsWith(".kt") }

    private fun testKtCount(): Int {
        val d = listOf(
            File("src/test/java/com/example/zhengdao/baopu/state/profile/"),
            File("app/src/test/java/com/example/zhengdao/baopu/state/profile/"),
        ).firstOrNull { it.isDirectory } ?: error("找不到 profile 测试目录")
        return (d.listFiles() ?: emptyArray()).count { it.isFile && it.name.endsWith(".kt") }
    }

    @Test
    fun `950生产八件_零IO零Android零时钟零浮点零装配`() {
        assertEquals("950 生产 8 件", 8, files.size)
        for (name in files) {
            val code = src(name)
            ioAndroidClock.forEach { tok -> assertFalse("$name 不得出现 $tok", code.contains(tok)) }
            floatTokens.forEach { tok -> assertFalse("$name 不得出现 $tok", code.contains(tok)) }
            wiringTokens.forEach { tok -> assertFalse("$name 不得装配 $tok", code.contains(tok)) }
            bannedUpstream.forEach { tok -> assertFalse("$name 不得读 $tok", code.contains(tok)) }
        }
    }

    @Test
    fun `计数锁_生产18件测试9件与950判据码12个`() {
        assertEquals("整个 profile 生产 18 件（实有 ${ktCount(dir)}）", 18, ktCount(dir))
        assertEquals("profile 测试 9 件（实有 ${testKtCount()}）", 9, testKtCount())
        assertEquals("950 判据码 12 个", 12, countOccurrences(src("SimulatedUserChecks.kt"), "const val S"))
    }

    @Test
    fun `开关默认全false且950生产零ablate`() {
        val source = raw("SimulatedUserSwitch.kt")
        val expected = mapOf(
            "rightEvidenceFree" to "var rightEvidenceFree: Boolean = false",
            "fabricateRejectReason" to "var fabricateRejectReason: Boolean = false",
            "sharedTtl30Days" to "var sharedTtl30Days: Boolean = false",
            "leftSingleOption" to "var leftSingleOption: Boolean = false",
            "rightDecidesForUser" to "var rightDecidesForUser: Boolean = false",
            "skipLookback" to "var skipLookback: Boolean = false",
            "coldStartGuessHeavy" to "var coldStartGuessHeavy: Boolean = false",
            "rightReasonMissing" to "var rightReasonMissing: Boolean = false",
            "allowRaiseConfidenceOnLowHit" to "var allowRaiseConfidenceOnLowHit: Boolean = false",
            "writeWorkCriteria" to "var writeWorkCriteria: Boolean = false",
        )
        expected.forEach { (name, line) -> assertTrue("开关默认被改：$name", source.contains(line)) }
        files.filter { it != "SimulatedUserSwitch.kt" }.forEach { name ->
            assertFalse("生产路径不许调用 ablate：$name", src(name).contains("ablate("))
        }
        SimulatedUserSwitch.reset()
        assertEquals(
            "默认快照",
            "V1=false,V2=false,V3=false,V4=false,V5=false,V6=false,V7=false,V8=false,V9=false,V10=false",
            SimulatedUserSwitch.snapshot(),
        )
    }

    @Test
    fun `950常量与词表_三套TTL与理由词表钉死`() {
        val layers = src("ProfileLayers.kt")
        assertTrue("价值观 90 天", layers.contains("VALUES_DAYS = 90L"))
        assertTrue("口味 30 天", layers.contains("TASTE_DAYS = 30L"))
        assertTrue("状态当天", layers.contains("LayerTtl(layer, null, true)"))
        val vocab = src("RejectReasonVocab.kt")
        listOf("太假", "太套路", "太黄", "太慢", "太啰嗦", "太浅", "不像他", "不对味", "unknown")
            .forEach { assertTrue("词表缺：$it", vocab.contains(it)) }
        assertEquals(9, RejectReason.entries.size)
        assertEquals("unknown", RejectReason.UNKNOWN.label)
        val checks = src("SimulatedUserChecks.kt")
        listOf("S1-EVIDENCE-ABSENT", "S2-REASON-INVENTED", "S3-TTL-SHARED", "S4-USER-DECIDES",
            "S5-NO-LOOKBACK", "S6-HIT-LOW-NO-FIX", "S7-COLDSTART-GUESS", "S13-WORK-CRITERIA-WRITE")
            .forEach { assertTrue("判据码缺：$it", checks.contains(it)) }
        assertFalse("左相选项无裁决字段", src("SimulatedUserProfile.kt").contains("chosen"))
    }

    @Test
    fun `950接线_WorldModel门面可读且SimStep可达_守R8`() {
        val world = repoSource("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val step = repoSource("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt")
        val port = repoSource("app/src/main/java/com/example/zhengdao/baopu/userprofile/SimulatedUserReadPort.kt")
        assertTrue("门面须有 simulatedUser 口", stripped(world).contains("fun simulatedUser(): String = SimStep.simulatedUserReading()"))
        assertTrue("门面登记 file:行", world.contains("state/simulate/SimStep.kt:simulatedUserReading"))
        assertTrue("SimStep 只读出口", stripped(step).contains("fun simulatedUserReading(): String = SimulatedUserReadPort.line()"))
        assertTrue("SimStep 注明不进八阶段", step.contains("不进八阶段"))
        assertTrue("SimStep 注明不写任何 SimLevel", step.contains("不写任何 SimLevel"))
        assertTrue("中性口转发真源", stripped(port).contains("SimulatedUserReading.line()"))
        r8Tokens.forEach { tok ->
            assertFalse("R8 门面/推演代码不得出现 $tok", stripped(world).contains(tok) || stripped(step).contains(tok))
        }
        assertFalse("世界模型不自造口径", stripped(world).contains("SimulatedUserReading"))
    }

    @Test
    fun `闸自检_注入六类坏样本全被咬住`() {
        val io = stripComments("val f = File(\"a\").readText()")
        assertTrue("IO 注入必须被咬住", ioAndroidClock.any { io.contains(it) })
        val clock = stripComments("val t = System.currentTimeMillis()")
        assertTrue("时钟注入必须被咬住", ioAndroidClock.any { clock.contains(it) })
        val flt = stripComments("val x: Double = 0.5")
        assertTrue("浮点注入必须被咬住", floatTokens.any { flt.contains(it) })
        val wire = stripComments("val r = RunEngine.run()")
        assertTrue("装配注入必须被咬住", wiringTokens.any { wire.contains(it) })
        val r8 = stripComments("import com.example.zhengdao.baopu.state.profile.UserValues")
        assertTrue("R8 注入必须被咬住", r8Tokens.any { r8.contains(it) })
        val ablate = stripComments("internal object Bad { fun x() = SimulatedUserSwitch.ablate(\"V1\") }")
        assertTrue("生产 ablate 注入必须被咬住", ablate.contains("ablate("))
        println("SOURCE-READING 950 negative injections 6/6 caught")
    }

    private fun countOccurrences(text: String, needle: String): Int {
        var n = 0
        var i = 0
        while (true) {
            i = text.indexOf(needle, i)
            if (i < 0) return n
            n += 1
            i += needle.length
        }
    }

    /** 剥 // 与 /* */（不剥字符串）。 */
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
}