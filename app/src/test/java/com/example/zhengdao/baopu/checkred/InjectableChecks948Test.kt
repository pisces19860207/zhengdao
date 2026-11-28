// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百四十八批 · 自查型判定函数「可注入化」的门禁与负例（对应派工单 948）。
// 六个读常量表的判定函数已改默认参数注入：默认值引用原常量对象，生产调用点零改，
// 行为逐位一致（10 例黄金对照），新负例直传坏表，反射改表退役。
// 门禁（I1-I6）全部是**源码断言**：变异（改默认值/改调用方/改文案/退回反射/只改俩）必须红。
package com.example.zhengdao.baopu.checkred

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.micro.Anchor
import com.example.zhengdao.baopu.state.micro.MicroAnchors
import com.example.zhengdao.baopu.state.thermo.ContinuousGuard
import com.example.zhengdao.baopu.state.thermo.CremasterTrigger
import com.example.zhengdao.baopu.state.thermo.MechanismTable
import com.example.zhengdao.baopu.state.thermo.PathologyGuard
import com.example.zhengdao.baopu.state.thermo.ThermoChecks
import com.example.zhengdao.baopu.state.thermo.ThermoClock
import com.example.zhengdao.baopu.state.thermo.ThermoCodes
import com.example.zhengdao.baopu.state.thermo.ThermoSolver
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InjectableChecks948Test {

    private val mainRoot = "src/main/java/com/example/zhengdao/baopu/state"

    private fun mainSrc(rel: String): String = SrcRoots.find("$mainRoot/$rel").readText()

    private val microSrc: String by lazy { mainSrc("micro/MicroAnchors.kt") }
    private val checksSrc: String by lazy { mainSrc("thermo/ThermoChecks.kt") }
    private val clockSrc: String by lazy { mainSrc("thermo/ThermoClock.kt") }
    private val thermoSrc: String by lazy { mainSrc("thermo/Thermo.kt") }
    private val gradesSrc: String by lazy { mainSrc("thermo/ThermoGrades.kt") }
    private val pathoSrc: String by lazy { gradesSrc.substringAfter("internal object PathologyGuard") }
    private val contSrc: String by lazy { gradesSrc.substringAfter("internal object ContinuousGuard") }

    /** 反射 API 的 Java 名按拼接写：本文件的源码里不出现连续字面，门禁才不会咬自己。 */
    private val reflectTokens = listOf(
        "getDeclared" + "Field", "set" + "Accessible",
        "getDeclared" + "Method", "getDeclared" + "Constructor",
    )

    /** 默认表达式里不许出现的"新造表"动作（引用原常量才合规）。 */
    private val buildTokens = listOf(
        "listOf(", "mutableListOf(", "intArrayOf(", "arrayOf(",
        "toList()", "toMutableList()", ".drop(", ".map(", ".copy(", ".filter(",
    )

    /**
     * 取 `fun <fn>(...)` 的参数区文本（到第一个后跟 `:` 的右括号为止）。
     * 默认表达式里的 `)` 后面是 `,` 或换行，不会被当成参数区收口。
     */
    private fun paramsOf(source: String, fn: String): String {
        val decl = source.indexOf("fun $fn(")
        if (decl < 0) return ""
        val open = source.indexOf('(', decl)
        var i = open + 1
        while (i < source.length) {
            if (source[i] == ')') {
                var j = i + 1
                while (j < source.length && source[j] in " \t\r\n") j++
                if (j < source.length && source[j] == ':') return source.substring(open + 1, i)
            }
            i++
        }
        return ""
    }

    /** 从参数区里抠出指定参数的默认表达式文本。 */
    private fun defaultOf(params: String, param: String): String =
        params.substringAfter("$param:", "").substringAfter('=', "").substringBefore(',').trim()

    // ── I1 · 默认值引用原常量对象，不是新造一份表 ─────────────────────────────

    @Test
    fun `I1_默认值引用原常量不是新造表`() {
        val cases = listOf(
            Triple("MicroAnchors.check", paramsOf(microSrc, "check"), "anchors") to "ALL",
            Triple("recoilWorks", paramsOf(checksSrc, "recoilWorks"), "budget")
                to "ThermoClock.recoveryBeats(recoveryLevel)",
            Triple("mechanismsComplete", paramsOf(checksSrc, "mechanismsComplete"), "mechanisms")
                to "MechanismTable.ALL",
            Triple("liftAt", paramsOf(clockSrc, "liftAt"), "budget")
                to "ThermoClock.recoveryBeats(recoveryLevel)",
            Triple("PathologyGuard.hits", paramsOf(pathoSrc, "hits"), "terms") to "TERMS",
            Triple("ContinuousGuard.hits", paramsOf(contSrc, "hits"), "terms") to "TERMS",
        )
        cases.forEach { (triple, expected) ->
            val (name, params, param) = triple
            assertTrue("$name 必须有默认参数 $param（948 改造）", params.contains("$param:"))
            val actual = defaultOf(params, param)
            assertEquals("$name 的默认值必须引用原常量（I1）", expected, actual)
            buildTokens.forEach { token ->
                assertFalse("$name 的默认值不许新造表：$token（I1）", actual.contains(token))
            }
        }
    }

    // ── I2 · 生产调用点零改：既有调用一字不动，新参数不许被显式传 ─────────────────

    @Test
    fun `I2_生产调用点零改全走默认值`() {
        assertTrue(thermoSrc.contains("collect(ThermoChecks.mechanismsComplete())"))
        assertTrue(thermoSrc.contains("collect(ThermoChecks.directionsHold())"))
        assertTrue(thermoSrc.contains("collect(ThermoChecks.noPathological(noteOf(input)))"))
        assertTrue(thermoSrc.contains("collect(ThermoChecks.noContinuousLeak(ThermoRenderer.render(reading)))"))
        assertTrue(checksSrc.contains("out.addAll(mechanismsComplete())"))
        assertTrue(checksSrc.contains("out.addAll(directionsHold())"))
        assertTrue(checksSrc.contains("out.addAll(noPathological(note))"))
        assertTrue(checksSrc.contains("val hits = ContinuousGuard.hits(text)"))
        assertTrue(checksSrc.contains("val hits = PathologyGuard.hits(text)"))
        assertTrue(clockSrc.contains("val lift = liftAt(input.trigger, state.beat + 1, 1)"))
        assertTrue(gradesSrc.contains("val h = hits(text)"))
        // 这两个自查函数在本单之前没有生产调用方：不许悄悄出现调用点（出现即改了装配面）。
        // （budget/anchors/terms 也是别家函数的形参名，不能全树扫名字；调用点以逐行钉死为准。）
        val appMainRoot = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val newCallers = appMainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .mapNotNull { f ->
                val t = f.readText()
                val hit = listOf("ThermoChecks.recoilWorks(", "MicroAnchors.check(").firstOrNull { t.contains(it) }
                if (hit == null) null else "${f.path} → $hit"
            }
            .toList()
        assertTrue("自查函数不许新增生产调用点（I2）：$newCallers", newCallers.isEmpty())
    }

    // ── I3 · 行为逐位一致：默认参数下的输出与改造前（948 基线 dump）逐字相同 ─────────

    @Test
    fun `I3_默认参数输出与改造前逐位一致_10例`() {
        val pathoText = "发" + "热"
        val actual = listOf(
            "c1=" + MicroAnchors.check().toString(),
            "c2=" + ThermoChecks.mechanismsComplete().toString(),
            "c3=" + ThermoChecks.recoilWorks(CremasterTrigger.COLD, 0).toString(),
            "c4=" + ThermoChecks.recoilWorks(CremasterTrigger.COLD, 1).toString(),
            "c5=" + ThermoChecks.recoilWorks(CremasterTrigger.TOUCH, 2).toString(),
            "c6=" + ThermoSolver.liftAt(CremasterTrigger.COLD, 1, 0).toString(),
            "c7=" + ThermoSolver.liftAt(CremasterTrigger.COLD, 3, 1).toString(),
            "c8=" + PathologyGuard.hits(pathoText).toString(),
            "c9=" + PathologyGuard.hits("平稳、停顿、放松").toString(),
            "c10=" + ContinuousGuard.hits("37.5").toString(),
        )
        val golden = listOf(
            "c1=[]", "c2=[]", "c3=[]", "c4=[]", "c5=[]",
            "c6=3000", "c7=1000", "c8=[发热]", "c9=[]", "c10=[小数读数]",
        )
        actual.zip(golden).forEach { (a, g) ->
            assertEquals("输出与 948 改造前基线不一致（I3）", g, a)
        }
    }

    // ── I4 · 反射改表退役：本文件与 905 夹具零反射，全测试树不再反射进这三张表 ───────

    @Test
    fun `I4_新负例不再反射改表`() {
        val self = SrcRoots.find("src/test/java/com/example/zhengdao/baopu/checkred/InjectableChecks948Test.kt").readText()
        val checkred = SrcRoots.find("src/test/java/com/example/zhengdao/baopu/checkred/CheckRed905Test.kt").readText()
        (listOf(self, checkred)).forEach { text ->
            reflectTokens.forEach { token ->
                assertFalse("负例夹具不许用反射改表：$token（I4）", text.contains(token))
            }
        }
        val patched = reflectTokens.map { token ->
            listOf("ALL", "RECOVERY_" + "BEATS", "TE" + "RMS").map { field -> "$token(\"$field\")" }
        }.flatten()
        val offenders = File("src/test/java").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .mapNotNull { f -> if (patched.any { f.readText().contains(it) }) f.path else null }
            .toList()
        assertTrue("测试树不许再反射进 948 的六张表（I4）：$offenders", offenders.isEmpty())
    }

    // ── I5 · 改造清单 ≥5 个函数 ──────────────────────────────────────────────

    @Test
    fun `I5_可注入判定函数不少于5个`() {
        val converted = listOf(
            paramsOf(microSrc, "check").contains("anchors: List<Anchor> = ALL"),
            paramsOf(checksSrc, "recoilWorks").contains("budget: Int"),
            paramsOf(checksSrc, "mechanismsComplete").contains("mechanisms: List<MechanismSpec>"),
            paramsOf(clockSrc, "liftAt").contains("budget: Int"),
            paramsOf(pathoSrc, "hits").contains("terms: List<String> = TERMS"),
            paramsOf(contSrc, "hits").contains("terms: List<String> = TERMS"),
        ).count { it }
        assertTrue("可注入判定函数须 ≥5，实测 $converted（I5）", converted >= 5)
    }

    // ── I6 · 判定文案逐字保留（diff 里 0 变化） ────────────────────────────────

    @Test
    fun `I6_判定文案逐字保留`() {
        val messages = listOf(
            "ThermoCodes.MECHANISM_MISSING + \":七条方向表不齐全\"",
            "ThermoCodes.RECOIL_STUCK + \":触发后第1拍未上提\"",
            "ThermoCodes.RECOIL_STUCK + \":走完恢复预算未回落到松垂\"",
            "ThermoCodes.RECOIL_STUCK + \":提睾超过3档上限\"",
            "ThermoCodes.DIRECTION_WRONG + \":冷未使皱缩升\"",
            "ThermoCodes.DIRECTION_WRONG + \":热未使皱缩降\"",
            "ThermoCodes.DIRECTION_WRONG + \":湿未使湿膜升\"",
            "ThermoCodes.DIRECTION_WRONG + \":风大未使湿膜消退更快\"",
            "ThermoCodes.CONTINUOUS_LEAK + \":命中「\"",
            "ThermoCodes.PATHOLOGICAL + \":命中「\"",
            "\"挂靠声明缺 \$need 块\"",
            "\"挂靠声明存在空 target/mode\"",
            "\"小数读数\"",
            "THERMO_DISCLAIMER + \"：病理词命中「\"",
        )
        val text = listOf(checksSrc, thermoSrc, clockSrc, gradesSrc, microSrc).joinToString("\n")
        messages.forEach { msg ->
            assertTrue("判定文案被改动（I6）：$msg", text.contains(msg))
        }
    }

    // ── F7 · 直传坏表的负例：每个可注入函数都要咬得住 ───────────────────────────

    @Test
    fun `F7a_挂靠缺块坏表直传必须红`() {
        val found = MicroAnchors.check(anchors = listOf(Anchor("速率", "731/810", "只挂一块")))
        assertTrue(
            "缺联动/词表块必须红：$found",
            found.any { it.message == "挂靠声明缺 联动 块" } && found.any { it.message == "挂靠声明缺 词表 块" },
        )
    }

    @Test
    fun `F7b_挂靠空mode坏表直传必须红`() {
        val broken = MicroAnchors.ALL.mapIndexed { idx, a -> if (idx == 2) a.copy(mode = "") else a }
        val found = MicroAnchors.check(broken)
        assertTrue(
            "空 mode 必须红：$found",
            found.any { it.message.startsWith("挂靠声明存在空 target/mode") },
        )
    }

    @Test
    fun `F7c_恢复预算坏值直传必须红`() {
        val issues = ThermoChecks.recoilWorks(CremasterTrigger.COLD, 0, budget = 5000)
        assertTrue(
            "坏预算直传必须红：$issues",
            issues.any { it == ThermoCodes.RECOIL_STUCK + ":走完恢复预算未回落到松垂" },
        )
    }

    @Test
    fun `F7d_liftAt坏预算直传只上不落`() {
        val top = 3 * ThermoClock.PER_GRADE
        assertEquals(
            "坏预算下第 9 拍必须仍悬在峰值（只上不落可复现）",
            top, ThermoSolver.liftAt(CremasterTrigger.COLD, 9, 0, budget = 5000),
        )
    }

    @Test
    fun `F7e_方向表缺条坏表直传必须红`() {
        val issues = ThermoChecks.mechanismsComplete(mechanisms = MechanismTable.ALL.drop(1))
        assertTrue(
            "六条表必须判不齐全：$issues",
            issues.contains(ThermoCodes.MECHANISM_MISSING + ":七条方向表不齐全"),
        )
    }

    @Test
    fun `F7f_病理坏词表直传咬住原表不咬的词`() {
        val text = "呼吸平稳、动作放缓"
        assertEquals(listOf("平稳"), PathologyGuard.hits(text, terms = listOf("平稳")))
        assertTrue("默认原表不咬它", PathologyGuard.hits(text).isEmpty())
    }

    @Test
    fun `F7g_连续量坏词表直传咬住原表不咬的词`() {
        val text = "三拍之后放松"
        assertEquals(listOf("拍"), ContinuousGuard.hits(text, terms = listOf("拍")))
        assertTrue("默认原表不咬它", ContinuousGuard.hits(text).isEmpty())
        // 小数扫描与词表正交：空词表也拦小数读数
        assertEquals(listOf("小数读数"), ContinuousGuard.hits("3.5", terms = emptyList()))
    }

    @Test
    fun `F7h_显式传原表与默认逐位一致`() {
        assertEquals(MicroAnchors.check(), MicroAnchors.check(anchors = MicroAnchors.ALL))
        assertEquals(
            ThermoChecks.mechanismsComplete(),
            ThermoChecks.mechanismsComplete(mechanisms = MechanismTable.ALL),
        )
        assertEquals(
            ThermoChecks.recoilWorks(CremasterTrigger.COLD, 1),
            ThermoChecks.recoilWorks(CremasterTrigger.COLD, 1, budget = ThermoClock.recoveryBeats(1)),
        )
        assertEquals(
            ThermoSolver.liftAt(CremasterTrigger.COLD, 3, 1),
            ThermoSolver.liftAt(CremasterTrigger.COLD, 3, 1, budget = ThermoClock.recoveryBeats(1)),
        )
    }
}
