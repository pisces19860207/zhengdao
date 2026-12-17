// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百七十八批 · 血流动力学 v0 判据测试：
// R1 文件＋测试 ／ R2 一条机制链（压力/流量）／ R3 来源+asOf+适用范围 ／
// R4 对外只给档不出数值 ／ R5 硬规七（新顶声明全 internal）＋科学底座不倒挂。
package com.example.zhengdao.baopu.science.bio.circulation

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

internal class ErectHemodynamicsTest {

    private val pkg = "app/src/main/java/com/example/zhengdao/baopu/science/bio/circulation/"
    private val sourceFiles = listOf(pkg + "CirculationGrades.kt", pkg + "ErectHemodynamics.kt")

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(rel: String): String = source(rel)
        .replace(Regex("//[^\n]*"), "")
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    // ── R1 文件＋测试 ─────────────────────────────────────────────

    @Test
    fun `R1_血流动力学文件在science_bio_circulation下且非空`() {
        for (f in sourceFiles) {
            val text = source(f)
            assertTrue("$f 不能为空", text.isNotBlank())
            assertTrue("$f 必须声明 circulation 包", text.contains("package com.example.zhengdao.baopu.science.bio.circulation"))
        }
    }

    // ── R2 一条机制链（压力/流量）────────────────────────────────

    @Test
    fun `R2_一条机制链_流入增则回流受阻内压硬度逐档递增`() {
        val readings = ArterialInflowTier.entries.map { ErectHemodynamics.evaluate(HemodynamicInput(it)) }
        assertEquals(4, readings.size)
        readings.forEach { assertEquals(4, it.line().split("｜").size) }
        assertEquals(
            listOf(
                "流入=静息｜回流受阻=无受阻｜内压=低｜硬度=疲软",
                "流入=略增｜回流受阻=轻度受阻｜内压=中｜硬度=稍硬",
                "流入=明显增｜回流受阻=中度受阻｜内压=高｜硬度=可插入",
                "流入=显著增｜回流受阻=重度受阻｜内压=充盈｜硬度=坚挺",
            ),
            readings.map { it.line() },
        )
        for (i in 1 until readings.size) {
            val prev = readings[i - 1]
            val next = readings[i]
            assertTrue("回流受阻必须单调升", next.venousObstruction.level >= prev.venousObstruction.level)
            assertTrue("内压必须单调升", next.pressure.level >= prev.pressure.level)
            assertTrue("硬度必须单调升", next.hardness.level >= prev.hardness.level)
        }
        assertEquals(3, readings.last().hardness.level)
    }

    @Test
    fun `R2_源码里真算压力流量_公式字面量钉死`() {
        val code = codeOf(pkg + "ErectHemodynamics.kt")
        assertTrue("平衡方程缺流量项", code.contains("(PA_MMHG - mid) * conductance - (mid - PV_MMHG) / venousResistance(mid)"))
        assertTrue("流量 Q_in 公式缺", code.contains("(PA_MMHG - p) * conductance"))
        assertTrue("静脉受压函数缺", code.contains("1.0 / (1.0 + exp(-(pressureMmHg - P50_MMHG) / WIDTH_MMHG))"))
        assertTrue("静脉阻力函数缺", code.contains("RV_MIN + (RV_MAX - RV_MIN) * compressionOf(pressureMmHg)"))
        assertTrue("二分求平衡压力缺", code.contains("repeat(BISECT_STEPS)"))
        assertTrue("f 单调降所以二分", code.contains("if (net > 0.0) lo = mid else hi = mid"))
    }

    @Test
    fun `R2_同输入两次逐字一致_确定性`() {
        ArterialInflowTier.entries.forEach { tier ->
            val input = HemodynamicInput(tier)
            val a = ErectHemodynamics.evaluate(input)
            val b = ErectHemodynamics.evaluate(input)
            assertEquals(a, b)
            assertEquals(a.line(), b.line())
        }
    }

    @Test
    fun `R2_档序越界直接抛_不静默夹取`() {
        listOf(-1, 4, 99).forEach { bad ->
            expectIae { ArterialInflowTier.of(bad) }
            expectIae { VenousObstructionTier.of(bad) }
            expectIae { IntracavernosalPressureTier.of(bad) }
            expectIae { MechanismHardnessTier.of(bad) }
        }
        assertEquals(ArterialInflowTier.BASAL, ArterialInflowTier.of(0))
        assertEquals(ArterialInflowTier.STRONG, ArterialInflowTier.of(3))
    }

    private fun expectIae(block: () -> Unit) {
        try {
            block()
            fail("越界必须抛 IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotBlank())
        }
    }

    // ── R3 来源 / asOf / 适用范围 ────────────────────────────────

    @Test
    fun `R3_来源_asOf_适用范围齐全且码内有落点`() {
        val p = ErectHemodynamics.PROVENANCE
        assertEquals("2026-12-17", p.asOf)
        assertTrue("至少两条可复核来源", p.sources.size >= 2)
        assertTrue(p.sources.any { it.contains("Lue TF") && it.contains("2000") && it.contains("1802") })
        assertTrue(p.sources.any { it.contains("Andersson KE") && it.contains("2011") && it.contains("811") })
        assertTrue("适用要写清机制链与人群", p.appliesTo.contains("成年男性") && p.appliesTo.contains("白膜下静脉") && p.appliesTo.contains("硬度"))
        assertTrue("不适用要写清不是临床判定", p.notFor.contains("不用于临床诊断") && p.notFor.contains("810"))
        assertTrue("出处行要含 asOf", p.line().contains("asOf=2026-12-17"))
        val code = codeOf(pkg + "ErectHemodynamics.kt")
        assertTrue(code.contains("const val AS_OF = \"2026-12-17\""))
        assertTrue(code.contains("Pharm") || source(pkg + "ErectHemodynamics.kt").contains("Pharmacol Rev"))
    }

    // ── R4 对外只给档，不出数值 ─────────────────────────────────

    @Test
    fun `R4_读数只有档_没有数值字段也没有单位数字`() {
        val fields = HemodynamicReading::class.java.declaredFields
            .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
        assertEquals(4, fields.size)
        fields.forEach { f ->
            assertTrue("读数成员 ${f.name} 必须是枚举档：${f.type}", f.type.isEnum)
        }
        ArterialInflowTier.entries.forEach { tier ->
            val line = ErectHemodynamics.evaluate(HemodynamicInput(tier)).line()
            assertFalse("读数不许出现数字：$line", Regex("\\d").containsMatchIn(line))
            listOf("mmHg", "mL", "ml", "/min", "压力值", "流量值").forEach { unit ->
                assertFalse("读数不许出现数值/单位 $unit：$line", line.contains(unit))
            }
        }
        // 数值计算与常量必须私有，不出这个类。
        val code = codeOf(pkg + "ErectHemodynamics.kt")
        assertTrue("raw 结果必须 private", code.contains("private data class RawState"))
        assertTrue("平衡求解必须 private", code.contains("private fun solve("))
        val readBlock = Regex("internal data class HemodynamicReading\\((.*?)\\)", RegexOption.DOT_MATCHES_ALL)
            .find(code)!!.groupValues[1]
        assertFalse("读数声明里不能有数值字段：$readBlock", Regex("\\b(Double|Float|Int|Long|Short|Byte)\\b").containsMatchIn(readBlock))
    }

    // ── R5 硬规七 + 科学底座边界 ───────────────────────────────

    @Test
    fun `R5_新顶声明全internal或private_不新增公开面`() {
        val forbiddenTop = Regex("^(?:(?:data )?class|enum class|object|fun|val|var|const val)\\s")
        for (f in sourceFiles) {
            for (line in codeOf(f).lines()) {
                assertFalse("$f 出现公开顶层声明：$line", forbiddenTop.containsMatchIn(line))
            }
        }
        for (f in sourceFiles) {
            val code = codeOf(f)
            assertTrue("$f 必须声明 internal 档/对象", code.contains("internal "))
        }
    }

    @Test
    fun `R5_不倒挂_不引state或worldmodel或android`() {
        for (f in sourceFiles) {
            val lines = codeOf(f).lines().filter { it.trim().startsWith("import ") }
            for (line in lines) {
                val t = line.trim()
                assertFalse("$f 违反科学底座依赖方向：$t", t.startsWith("import com.example.zhengdao.baopu.state") ||
                    t.startsWith("import com.example.zhengdao.baopu.worldmodel"))
                assertFalse("$f 不许引 android：$t", t.startsWith("import android.") || t.startsWith("import androidx."))
            }
        }
        assertTrue("只许标准库 exp", codeOf(pkg + "ErectHemodynamics.kt").contains("import kotlin.math.exp"))
        assertNull("读数不应暴露 810 档类型", HemodynamicReading::class.java.declaredFields
            .filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .firstOrNull { it.type.name.contains("HardnessTier") && !it.type.name.contains("MechanismHardnessTier") })
    }
}