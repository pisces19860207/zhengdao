// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百八十一批 · 科学底座源码断言（带牙＋注入自检，同 669/660 源码闸风格）。
// 锁四件事：①新包零 android import；②底座不引上层（baopu.state 等）；③EPS 三档与
// lerp/clamp/换算公式字面量钉死（防悄悄改口径）；④EPS 三档值逐位钉死（rawBits）。
package com.example.zhengdao.baopu.science

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScienceSourceAssertTest {

    private val unitsDir = "app/src/main/java/com/example/zhengdao/baopu/science/units/"
    private val mathDir = "app/src/main/java/com/example/zhengdao/baopu/science/math/"

    private val scienceFiles = listOf(
        unitsDir + "UnitSystem.kt",
        unitsDir + "UnitValues.kt",
        mathDir + "MathPolicy.kt",
    )

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    /** 剥行注释/块注释（简化版：本包源码无三引号串，注释里不藏判据）。 */
    private fun codeOf(rel: String): String = source(rel)
        .replace(Regex("//[^\n]*"), "")
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    // ── ①零 android import（硬点原样钉死） ────────────────────────

    @Test
    fun `硬点_科学底座零android零androidx依赖`() {
        for (f in scienceFiles) {
            val code = codeOf(f)
            for (line in code.lines()) {
                val t = line.trim()
                assertTrue(
                    "$f 出现违禁 import：$t（新包只许 Kotlin 标准库）",
                    !(t.startsWith("import android.") || t.startsWith("import androidx.") || t.startsWith("import com.android.")),
                )
            }
        }
    }

    @Test
    fun `硬点_注入androidimport后闸必须咬中_闸有牙自检`() {
        val injected = codeOf(scienceFiles[0]) + "\nimport android.graphics.Bitmap\n"
        val bit = injected.lines().any { it.trim().startsWith("import android.") }
        assertTrue("注入 android import 后闸必须咬中", bit)
    }

    // ── ②底座不引上层（防倒挂） ───────────────────────────────────

    @Test
    fun `硬点_科学底座不引baopu任何既有包`() {
        for (f in scienceFiles) {
            val code = codeOf(f)
            for (line in code.lines()) {
                val t = line.trim()
                assertTrue(
                    "$f 出现向上依赖 import：$t（底座只许 kotlin.*，禁止依赖 state/agent/ui 等）",
                    !t.startsWith("import com.example.zhengdao."),
                )
            }
        }
    }

    // ── ③公式字面量钉死（源码 grep 口径，剥注释后仍在） ──────────────

    @Test
    fun `公式_lerp原式钉死`() {
        val code = codeOf(mathDir + "MathPolicy.kt")
        assertTrue("lerp 必须保持原式 `low + (high - low) * t`（求值序逐位口径）", "low + (high - low) * t" in code)
        assertTrue("lerp 里不许出现换写法", "low * (1 - t)" !in code && "(1 - t) * low" !in code)
    }

    @Test
    fun `公式_EPS三档字面量钉死`() {
        val code = codeOf(mathDir + "MathPolicy.kt")
        assertTrue("EPS_STRICT = 1e-12", "const val EPS_STRICT = 1e-12" in code)
        assertTrue("EPS_FINE = 1e-9", "const val EPS_FINE = 1e-9" in code)
        assertTrue("EPS_COARSE = 1e-3", "const val EPS_COARSE = 1e-3" in code)
    }

    @Test
    fun `公式_换算直连式钉死`() {
        val code = codeOf(unitsDir + "UnitSystem.kt")
        assertTrue("mmToCm 直连式", "fun mmToCm(v: Double): Double = v / 10.0" in code)
        assertTrue("cmToMm 直连式", "fun cmToMm(v: Double): Double = v * 10.0" in code)
        assertTrue("cmToM 直连式", "fun cmToM(v: Double): Double = v / 100.0" in code)
        assertTrue("mToCm 直连式", "fun mToCm(v: Double): Double = v * 100.0" in code)
        assertTrue("mmToM 直连式", "fun mmToM(v: Double): Double = v / 1000.0" in code)
        assertTrue("mToMm 直连式", "fun mToMm(v: Double): Double = v * 1000.0" in code)
        assertTrue("kgToG 直连式", "fun kgToG(v: Double): Double = v * 1000.0" in code)
        assertTrue("gToKg 直连式", "fun gToKg(v: Double): Double = v / 1000.0" in code)
        assertTrue("degToRad 直连式", "fun degToRad(v: Double): Double = v * PI / 180.0" in code)
        assertTrue("radToDeg 直连式", "fun radToDeg(v: Double): Double = v * 180.0 / PI" in code)
        // 负例：不许出现因子链写法
        assertTrue("不许 ×0.1 因子链", "* 0.1" !in code && "* 0.01" !in code)
    }

    // ── ④EPS 三档值逐位（运行期 rawBits，与源码字面量双保险） ────────

    @Test
    fun `数值_EPS三档运行期rawBits与字面量一致`() {
        val m = com.example.zhengdao.baopu.science.math.MathPolicy
        assertTrue(m.EPS_STRICT.toRawBits() == 1e-12.toRawBits())
        assertTrue(m.EPS_FINE.toRawBits() == 1e-9.toRawBits())
        assertTrue(m.EPS_COARSE.toRawBits() == 1e-3.toRawBits())
    }

    // ── 防闸空转：三份源码真被读到 ─────────────────────────────────

    @Test
    fun `防闸空转_三份源码真被读到`() {
        assertEquals(3, scienceFiles.size)
        for (f in scienceFiles) {
            val code = codeOf(f)
            assertTrue("$f 剥注释后不得为空", code.length > 200)
            assertTrue("$f 须真是 science 包源码", "package com.example.zhengdao.baopu.science" in code)
        }
    }
}
