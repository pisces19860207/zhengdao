// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 源码门禁：只读本包生产源码（931 九件＋950 八件）＋接线/边界，钉住 B1/B2/B3 与计数锁。
//
// 每道闸配负例注入自检——不是「文件里含某个词」就过（注释里出现不算数）。
package com.example.zhengdao.baopu.state.profile

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProfileSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/profile/"
    private val files = listOf(
        "UserValues.kt",
        "UserState.kt",
        "ProfileRuleSwitch.kt",
        "CardDecision.kt",
        "RightChancellorBridge.kt",
        "MediatorProfileBridge.kt",
        "LeftPhaseInput.kt",
        "AntiReinforcement.kt",
        "ProfileChecks.kt",
        "SimulatedUserEvidence.kt",
        "RejectReasonVocab.kt",
        "ProfileLayers.kt",
        "SimulatedUserProfile.kt",
        "PredictionLedger.kt",
        "SimulatedUserLoop.kt",
        "SimulatedUserChecks.kt",
        "SimulatedUserSwitch.kt",
        "DecisionLoadMetrics.kt",
    )



    private fun src(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    private fun code(): String = files.joinToString("\n") { src(it) }

    /** 目录里实际有几个 .kt（防「新增文件没登记，计数锁仍是 9」）。 */
    private fun ktCount(path: String): Int =
        (SrcRoots.find(path).listFiles() ?: emptyArray()).count { it.isFile && it.name.endsWith(".kt") }

    /** 测试目录不在 SrcRoots 的 java 根里（它只认 main），自己按两种 cwd 找。 */
    private fun testKtCount(): Int {
        val cs = listOf(
            File("src/test/java/com/example/zhengdao/baopu/state/profile/"),
            File("app/src/test/java/com/example/zhengdao/baopu/state/profile/"),
        )
        val d = cs.firstOrNull { it.isDirectory }
            ?: error("找不到测试目录（试过：${cs.joinToString { it.path }}）")
        return (d.listFiles() ?: emptyArray()).count { it.isFile && it.name.endsWith(".kt") }
    }

    private fun repoFile(path: String): File {
        val cs = listOf(File(path), File("../$path"))
        return cs.firstOrNull { it.isFile } ?: error("找不到 $path（试过：${cs.joinToString { it.path }}）")
    }

    private fun stripped(path: String): String = stripComments(repoFile(path).readText())

    /** B2：画像包不读角色人格/人际/旧画像实现。 */
    private val bannedUpstream = listOf(
        "state.persona", "state.relation", "baopu.profile", "portrait.",
        "PersonaValues", "RelationDims",
    )

    private val ioTokens = listOf("java.io", "InputStream", "readText", "File(", "ContentResolver")
    private val wiringTokens = listOf("RunEngine", "ContextAssembler", "persistContract", "StateSummary", "RiskMatrix")

    /** W2：右相否决枚举行不许出现价值观。 */
    private val verdictEnumTokens = listOf("VALUES", "价值观", "userValues")

    /** W4：左相/接线层不许出现画像读口。 */
    private val leftLeakTokens = listOf("userValues", "UserValues", "state.profile")

    @Test
    fun `边界一_零IO零装配`() {
        val text = code()
        ioTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
        wiringTokens.forEach { tok -> assertFalse("不得装配 $tok", text.contains(tok)) }
    }

    @Test
    fun `边界二_B2画像不读persona与relation`() {
        val text = code()
        bannedUpstream.forEach { tok -> assertFalse("画像包不得读 $tok", text.contains(tok)) }
        // B1 反向：任何创作包都不许 import 本包（目录里除 profile 外零命中）。
        val stateDir = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/state/")
        val offenders = (stateDir.listFiles() ?: emptyArray())
            .filter { it.isDirectory && it.name != "profile" }
            .flatMap { d -> (d.listFiles() ?: emptyArray()).filter { it.name.endsWith(".kt") } }
            .filter { stripComments(it.readText()).contains("state.profile") }
            .map { it.name }
        assertTrue("创作包不许 import profile（命中：$offenders）", offenders.isEmpty())
    }

    @Test
    fun `边界三_W2右相否决枚举无价值观`() {
        val gate = stripped("app/src/main/java/com/example/zhengdao/baopu/verify/ChancellorGate.kt")
        val enumLine = gate.lines().firstOrNull { it.contains("enum class ChancellorVerdict") }
            ?: error("找不到 ChancellorVerdict 枚举行")
        verdictEnumTokens.forEach { tok ->
            assertFalse("右相否决枚举不许出现 $tok（实为：$enumLine）", enumLine.contains(tok))
        }
        assertTrue("三态必须原样（实为：$enumLine）", enumLine.contains("PASS") &&
            enumLine.contains("FAIL") && enumLine.contains("UNVERIFIABLE"))
        assertFalse("右相源码不得读画像", gate.contains("state.profile"))
    }

    @Test
    fun `边界四_W4左相与调解器接线不读画像`() {
        val targets = listOf(
            "policy/src/main/java/com/example/zhengdao/baopu/MediatorWiring.kt",
            "app/src/main/java/com/example/zhengdao/baopu/agent/AskGovernance.kt",
        )
        for (path in targets) {
            val text = stripped(path)
            leftLeakTokens.forEach { tok ->
                assertFalse("$path 不许出现 $tok", text.contains(tok))
            }
        }
    }

    @Test
    fun `计数锁_生产18件测试9件与判据10码`() {
        assertEquals("生产 18 件（931 九件＋950 八件＋932 一件；目录实有 ${ktCount(dir)}）", 18, ktCount(dir))
        assertEquals("测试 9 件（目录实有 ${testKtCount()}）", 9, testKtCount())
        assertEquals(
            "判据码 10 个（W7 两码）",
            10,
            countOccurrences(src("ProfileChecks.kt"), "const val W"),
        )
        assertEquals("夹具 10 条", 10, ProfileFixtures.IDS.size)
        assertEquals("变异分支 5 条", 5, countOccurrences(src("ProfileRuleSwitch.kt"), " = true"))
        assertEquals("四输入 1 处", 1, countOccurrences(src("CardDecision.kt"), "data class CardDecisionInput"))
        assertEquals("三输出 1 处", 1, countOccurrences(src("CardDecision.kt"), "sealed interface CardOutcome"))
    }

    @Test
    fun `开关默认恒正确且生产零ablate`() {
        val switch = src("ProfileRuleSwitch.kt")
        val defaults = listOf(
            "var allowValueVeto: Boolean = false",
            "var allowSingleOption: Boolean = false",
            "var leftReadsValues: Boolean = false",
            "var dropTtl: Boolean = false",
            "var blackboxScore: Boolean = false",
        )
        defaults.forEach { assertFalse("开关默认值被改：$it", defaultBroken(switch, it)) }
        files.filter { it != "ProfileRuleSwitch.kt" && it != "SimulatedUserSwitch.kt" }.forEach { name ->
            assertFalse("生产路径不许调用 ablate：$name", src(name).contains("ablate("))
        }
        assertEquals("默认快照", "V1=false,V2=false,V3=false,V4=false,V5=false", ProfileRuleSwitch.snapshot())
    }

    @Test
    fun `闸自检_负例注入六条全被咬住`() {
        val upstream = stripComments("import com.example.zhengdao.baopu.state.persona.PersonaValues")
        assertTrue("读 persona 必须被咬住", bannedUpstream.any { upstream.contains(it) })

        val io = stripComments("val bad = File(\"x\").readText()")
        assertTrue("IO 注入必须被咬住", ioTokens.any { io.contains(it) })

        val wiring = stripComments("val bad = RunEngine.run()")
        assertTrue("装配注入必须被咬住", wiringTokens.any { wiring.contains(it) })

        val verdict = stripComments("enum class ChancellorVerdict { PASS, FAIL, VALUES }")
        assertTrue("价值观入否决枚举必须被咬住", verdictEnumTokens.any { verdict.contains(it) })

        val leftLeak = stripComments("data class Bad(val userValues: UserValues)")
        assertTrue("左相读画像必须被咬住", leftLeakTokens.any { leftLeak.contains(it) })

        val switchBad = stripComments("var allowValueVeto: Boolean = true" + "\nprivate set")
        assertTrue("开关改默认必须被咬住", defaultBroken(switchBad, "var allowValueVeto: Boolean = false"))

        println("SOURCE-READING negative injections 6/6 caught")
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val onlyComment = stripComments("// 这里提到 state.persona 与 File( 只是说明\nval ok = 1")
        assertFalse("注释里的上游引用不算", bannedUpstream.any { onlyComment.contains(it) })
        assertFalse("注释里的 IO 不算", ioTokens.any { onlyComment.contains(it) })
    }

    private fun defaultBroken(src: String, correct: String): Boolean {
        val name = correct.substringBefore(" =")
        val line = src.lines().firstOrNull { it.trim().startsWith(name) } ?: return false
        return line.trim() != correct.trim()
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
