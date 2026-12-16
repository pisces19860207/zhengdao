// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十七批 · 源码断言：这一步"只调允许清单、只搬不算、1008/1010 不进推进"。
//
// 四条闸都配负例自检（喂坏文本必须咬住）：
//   R1 顺序：SimStep 里 stagePose → stagePenile → stageSurface → stageCausal → stageCarry；
//   R2 只调：SimSurface 只 import 827/883/728/929/658（1072 仅 geometry.applied 嵌顿路径）六个包前缀；
//   R2 不算：组件产出只以 .level 搬走，代码里没有对气味/伤情/恢复/整体档做四则运算；
//   R2 不重算：883 只 derive 一次，827 的强度引用同一次派生（SmellIntensityRef 只出现一处）；
//   R3 不推进 1008/1010：不 import bodyparts/pubichair/prepuce，维度表无 1008/1010 业主；
//   硬规七：本文件顶层声明一律 internal（公开面零变化）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class SimSurfaceSourceAssertTest {

    private val pkg = "src/main/java/com/example/zhengdao/baopu/state/simulate"

    private fun source(name: String): String = SrcRoots.find("$pkg/$name").readText()

    /** 去掉注释：注释里写"不算档"是说明，不是代码。 */
    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    /** 再去掉字符串字面量：只看真正的表达式。 */
    private fun exprOf(code: String): String =
        code.replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")

    @Test
    fun `R1_源码顺序_阴茎之后_因果链之前_结转之前`() {
        val code = codeOf(source("SimStep.kt"))
        val pose = code.indexOf("stagePose(")
        val penile = code.indexOf("stagePenile(")
        val surface = code.indexOf("stageSurface(")
        val causal = code.indexOf("stageCausal(")
        val carry = code.indexOf("stageCarry(")
        assertTrue("五个阶段都得在", pose >= 0 && penile >= 0 && surface >= 0 && causal >= 0 && carry >= 0)
        assertTrue("体表步必须在阴茎之后", penile < surface)
        assertTrue("体表步必须在因果链之前", surface < causal)
        assertTrue("体表步必须在跨场结转之前", causal < carry)
        assertTrue("阶段名必须是「体表与整体状态推进」", source("SimStep.kt").contains("体表与整体状态推进"))
    }

    @Test
    fun `R2_只import允许清单_827_883_728_929_658_1072_735只读`() {
        val imports = source("SimSurface.kt").lines().filter { it.trim().startsWith("import ") }
        val allowed = listOf(
            "import com.example.zhengdao.baopu.state.garment.",
            "import com.example.zhengdao.baopu.state.geometry.applied.",
            "import com.example.zhengdao.baopu.state.hygiene.",
            "import com.example.zhengdao.baopu.state.injury.",
            "import com.example.zhengdao.baopu.state.physiology.",
            "import com.example.zhengdao.baopu.state.prostate.",
            "import com.example.zhengdao.baopu.state.smell.",
        )
        imports.forEach { line ->
            assertTrue("多调了别的包：$line", allowed.any { line.trim().startsWith(it) })
        }
        listOf(
            "OdorClaim", "HygieneState", "GarmentLockSegment",
            "PhysioInputs", "IncarcerationInput", "ProstateSensation",
        ).forEach { type ->
            assertTrue("允许清单里少了 $type", imports.any { it.contains(type) })
        }
        assertTrue("同包 728 入参 InjuryBeat 也须真用上", source("SimSurface.kt").contains("InjuryBeat"))
        assertTrue("735 前列腺只读入口须真用上", source("SimSurface.kt").contains("ProstateChannel.emit("))
    }

    @Test
    fun `R2_六件组件门面都真被调用_不是自己算`() {
        val code = codeOf(source("SimSurface.kt"))
        listOf(
            "HygieneDeriver.derive(",
            "Odor.judge(",
            "ObservableLine.render(",
            "GarmentLockChecks.all(",
            "LightPhysiologySolver.solve(",
            "IncarcerationJudge.judge(",
            "ProstateChannel.emit(",
        ).forEach { call -> assertTrue("必须真调组件：$call", code.contains(call)) }
        listOf("SmegmaTable", "SmellTable", "LightPhysiology(", "InjuryGrade.entries").forEach { forbidden ->
            assertFalse("不许重算组件内部：$forbidden", code.contains(forbidden))
        }
    }

    @Test
    fun `R2_883只derive一次_827强度只引用同一次派生`() {
        val code = codeOf(source("SimSurface.kt"))
        assertEquals("883 派生只许调一次", 1, Regex.escape("HygieneDeriver.derive(").toRegex().findAll(code).count())
        assertEquals("827 判定只许调一次", 1, Regex.escape("Odor.judge(").toRegex().findAll(code).count())
        assertEquals("827 强度引用只许一处", 1, Regex.escape("SmellIntensityRef(").toRegex().findAll(code).count())
        assertEquals("658 求解只许调一次", 1, Regex.escape("LightPhysiologySolver.solve(").toRegex().findAll(code).count())
        assertEquals("728 渲染只许调一次", 1, Regex.escape("ObservableLine.render(").toRegex().findAll(code).count())
    }

    @Test
    fun `R2_不对组件产出的档做四则运算`() {
        val code = exprOf(codeOf(source("SimSurface.kt")))
        val hits = selfCalcOf(code)
        assertTrue("代码里对组件产出做了自算：$hits", hits.isEmpty())
    }

    @Test
    fun `R2自检_喂一段自己算气味伤情的坏代码_必须咬住`() {
        val bad = "val injury = impactTier - 1\nval odor = odorPresent.level + 1\nval smell = smellIntensity * 2\n"
        val hits = selfCalcOf(bad)
        assertTrue("自造气味/伤情没咬住：$hits", hits.size >= 2)
    }

    @Test
    fun `R3_不import_1008_1010_的包_源码里没有它们的名字`() {
        val imports = source("SimSurface.kt").lines().filter { it.trim().startsWith("import ") }
        listOf("state.bodyparts.", "state.pubichair.", "state.prepuce.").forEach { bad ->
            assertTrue("1008/1010 只作读数，不许 import：$bad", imports.none { it.contains(bad) })
        }
        val code = codeOf(source("SimSurface.kt"))
        listOf("PrepuceCorona", "HairSheet", "HairClaim", "PrepuceCoronaJudge").forEach { banned ->
            assertFalse("把 1008/1010 当推进用了：$banned", code.contains(banned))
        }
    }

    @Test
    fun `R3自检_喂一段import_1008的坏代码_必须咬住`() {
        val bad = "import com.example.zhengdao.baopu.state.bodyparts.PrepuceCoronaJudge\nval x = PrepuceCoronaJudge.judge(c)\n"
        val hits = readOnlyViolationsOf(bad)
        assertTrue("1008 混进推进没咬住：$hits", hits.isNotEmpty())
    }

    @Test
    fun `R3_维度表无1008_1010业主或标签`() {
        val code = codeOf(source("SimDim.kt"))
        assertTrue("维度表不许出现 1008/1010 业主", !code.contains("\"1008\"") && !code.contains("\"1010\""))
        assertTrue("维度表不许出现 1008/1010 标签", !code.contains("（1008）") && !code.contains("（1010）"))
        assertTrue(SimDim.entries.none { it.owner == "1008" || it.owner == "1010" })
    }

    @Test
    fun `R8_拍数上限仍是6_与730同读数_阶段名写死`() {
        val clock = codeOf(source("SimClock.kt"))
        assertTrue("MAX_STEPS 仍须写死 6", clock.contains("const val MAX_STEPS = 6"))
        assertTrue(SimClock.MAX_STEPS == 6)
    }

    @Test
    fun `硬规七_新文件顶层声明全internal_公开面零变化`() {
        val declaration = Regex("^(?:internal |public |private )?(?:data |enum )?(?:class|object|interface) ")
        val declarations = source("SimSurface.kt").lines().map { it.trim() }.filter { declaration.containsMatchIn(it) }
        declarations.forEach { line ->
            assertTrue("顶层声明不是 internal：$line", line.startsWith("internal "))
        }
        assertTrue("至少该有一个声明", declarations.isNotEmpty())
    }

    @Test
    fun `夹具_本测试确实读到了文件`() {
        assertTrue(File(SrcRoots.find("$pkg/SimSurface.kt").absolutePath).isFile)
        assertFalse(source("SimSurface.kt").isBlank())
    }

    /** 对组件产出的域词做四则运算的命中行（排除字符串字面量）。 */
    private fun selfCalcOf(code: String): List<String> {
        val words = listOf(
            "smegma", "smell", "odor", "injury", "pain", "recovery", "fatigue",
            "heartRate", "sweatLevel", "bodyTemp", "incarcerated", "impactTier",
        )
        return code.lines().filter { line ->
            words.any { line.contains(it) } &&
                Regex("[A-Za-z0-9_.\\)]\\s*[+\\-*/]\\s*[A-Za-z0-9_.\\(]").containsMatchIn(line)
        }
    }

    /** 1008/1010 混进推进的命中行。 */
    private fun readOnlyViolationsOf(code: String): List<String> = code.lines().filter { line ->
        line.contains("state.bodyparts.") || line.contains("state.pubichair.") ||
            line.contains("PrepuceCorona") || line.contains("HairSheet") || line.contains("HairClaim")
    }
}

