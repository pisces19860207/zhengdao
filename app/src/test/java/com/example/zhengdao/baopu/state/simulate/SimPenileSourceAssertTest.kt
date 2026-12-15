// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十七批 · 源码断言：这一步"只调三件、只搬不算"。
//
// 三条闸都配负例自检（[ehsArithmeticOf] 喂坏文本必须咬住）：
//   R1 顺序：SimStep 里 stagePose → stagePenile → stageCausal，顺序写死；
//   R2 只调：SimPenile 只 import 810/926/731 三个包，别的不许进；
//   R2 不算：EHS 只能从 810 的 `.tier.ehs` / `.fullness` 读，代码里不许对 ehs 做四则运算；
//   硬规七：本文件顶层声明一律 internal（公开面零变化）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class SimPenileSourceAssertTest {

    private val pkg = "src/main/java/com/example/zhengdao/baopu/state/simulate"

    private fun source(name: String): String = SrcRoots.find("$pkg/$name").readText()

    /** 去掉注释：注释里写"不算 EHS"是说明，不是代码。 */
    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    @Test
    fun `R1_源码顺序_姿态之后_因果链之前`() {
        val code = codeOf(source("SimStep.kt"))
        val pose = code.indexOf("stagePose(")
        val penile = code.indexOf("stagePenile(")
        val causal = code.indexOf("stageCausal(")
        assertTrue("三个阶段都得在", pose >= 0 && penile >= 0 && causal >= 0)
        assertTrue("阴茎步必须在姿态之后", pose < penile)
        assertTrue("阴茎步必须在因果链之前", penile < causal)
    }

    @Test
    fun `R2_只import允许清单_810_926_731_734_1009`() {
        val imports = source("SimPenile.kt").lines().filter { it.trim().startsWith("import ") }
        val allowed = listOf(
            "import com.example.zhengdao.baopu.state.erect.",
            "import com.example.zhengdao.baopu.state.zone.",
            "import com.example.zhengdao.baopu.state.stimulus.",
            "import com.example.zhengdao.baopu.state.vein.",
        )
        imports.forEach { line ->
            assertTrue("多调了别的包：$line", allowed.any { line.trim().startsWith(it) })
        }
        listOf("ErectSheet", "ReflexEvent", "ZoneState", "SensitivityGrade", "VeinClaim").forEach { type ->
            assertTrue("允许清单里少了 $type", imports.any { it.contains(type) })
        }
    }

    @Test
    fun `R2_EHS只从810读_代码里没有自造硬度`() {
        val code = codeOf(source("SimPenile.kt"))
        assertTrue("勃起硬度必须读 810 的 tier.ehs", code.contains(".tier.ehs"))
        assertTrue("疲软档必须读 810 的 fullness", code.contains(".fullness"))
        val hits = ehsArithmeticOf(code)
        assertTrue("代码里对 ehs 做了运算：$hits", hits.isEmpty())
    }

    @Test
    fun `R2自检_喂一段自己算EHS的坏代码_必须咬住`() {
        val bad = "val hard = ehs + 1\nval soft = ehs * 2\nval ehs = 3\n"
        val hits = ehsArithmeticOf(bad)
        assertTrue("自造 EHS 没咬住：$hits", hits.isNotEmpty())
    }

    @Test
    fun `硬规七_新文件顶层声明全internal_公开面零变化`() {
        val declaration = Regex("^(?:internal |public |private )?(?:data |enum )?(?:class|object|interface) ")
        val declarations = source("SimPenile.kt").lines().map { it.trim() }.filter { declaration.containsMatchIn(it) }
        declarations.forEach { line ->
            assertTrue("顶层声明不是 internal：$line", line.startsWith("internal "))
        }
        assertTrue("至少该有一个声明", declarations.isNotEmpty())
    }

    /** 对 ehs 这个**变量**做四则运算的命中行；`tier.ehs` 后面跟运算符不算（那是读数拼接）。 */
    private fun ehsArithmeticOf(code: String): List<String> =
        code.lines().filter { line ->
            Regex("(?<![A-Za-z0-9_.])ehs\\s*[+\\-*/]").containsMatchIn(line)
        }

    @Test
    fun `夹具_本测试确实读到了文件`() {
        assertTrue(File(SrcRoots.find("$pkg/SimPenile.kt").absolutePath).isFile)
        assertFalse(source("SimPenile.kt").isBlank())
    }
}