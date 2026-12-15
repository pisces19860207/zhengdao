// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百三十六批 · 源码断言（判据③⑤⑦）：判定必须调既有件、不许在场景图里重算几何、
// 不新造档、新增顶层声明全 internal、报告首行 DONE。每条断言都带负例自检——
// 判据本身也要能被证伪，否则就是一句自觉。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.ReportFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SceneSourceAssertTest {

    private val dir = File(
        ReportFixtures.repoRoot(),
        "app/src/main/java/com/example/zhengdao/baopu/state/scenegraph",
    )

    private fun sources(): List<File> =
        dir.listFiles { file -> file.isFile && file.name.endsWith(".kt") }
            ?.sortedBy { it.name }
            .orEmpty()

    private fun text(name: String): String = File(dir, name).readText(Charsets.UTF_8)

    /** 一行是不是「顶层的类型/函数/属性声明」（缩进行不算，注释不算）。 */
    private fun isTopLevelDeclaration(line: String): Boolean {
        if (line.isEmpty() || line.first().isWhitespace()) return false
        if (line.startsWith("//") || line.startsWith("*") || line.startsWith("/*")) return false
        return DECLARATION.containsMatchIn(line)
    }

    /** 几何自造计数：这些记号一旦出现，就说明本包在自己算距离/穿透。 */
    private fun mathHits(line: String): List<String> = FORBIDDEN_MATH.filter { line.contains(it) }

    @Test
    fun `判据三_场景图里没有自造距离与穿透算法`() {
        val hits = sources().flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> mathHits(line).isNotEmpty() }
                .map { (index, line) -> "${file.name}:${index + 1} ${line.trim()}" }
        }
        assertTrue("自造几何必须为零：$hits", hits.isEmpty())
        assertTrue("负例：一行开方必须被同一条判据抓到", mathHits("val d = sqrt(x * x)").isNotEmpty())
        assertTrue("负例：构造坐标点也要被抓到", mathHits("val p = Vec3(1.0, 2.0, 3.0)").isNotEmpty())
    }

    @Test
    fun `判据三_几何内核只在GeometryBridge里调`() {
        val kernelCallers = sources()
            .filter { file ->
                val body = file.readText(Charsets.UTF_8)
                KERNEL_CALLS.any { body.contains(it) }
            }
            .map { it.name }
        assertEquals("只允许 GeometryBridge 碰几何内核：$kernelCallers", listOf("GeometryBridge.kt"), kernelCallers)
    }

    @Test
    fun `判据三_判定必须调用既有件_741_742_795_655`() {
        val judge = text("SceneJudge.kt")
        assertTrue("必须调 741 的容纳判定", judge.contains("Containment.judge("))
        assertTrue("必须调 742 的孔位判定", judge.contains("OpeningJudge.judge("))
        assertTrue("必须调 795 的容量口径", judge.contains("CapacityRule.judge("))
        val bridge = text("GeometryBridge.kt")
        assertTrue("必须走 901 的出口闸（不直调 655）", bridge.contains("PoseOutputGate.emit("))
        assertTrue("必须调 655 的距离", bridge.contains("Gjk.distance("))
        assertTrue("必须调 655 的穿透", bridge.contains("Epa.penetration("))
        assertTrue("必须调 655 的可达性", bridge.contains("Reachability.ofChain("))
    }

    @Test
    fun `判据五_不新造档_尺寸档借741的Grade且结论不带浮点`() {
        assertTrue("尺寸档必须复用 741 的 Grade", text("SceneNode.kt").contains("val size: Grade"))
        assertTrue("距离档必须复用 741 的 Grade", text("SceneEdge.kt").contains("val distance: Grade?"))
        val verdict = text("SceneVerdict.kt")
        assertTrue("判据结论类型里不许出现 Double 字段", !FLOAT_FIELD.containsMatchIn(verdict))
        assertTrue("负例：val size: Double 必须被同一条判据抓到", FLOAT_FIELD.containsMatchIn("data class X(val size: Double)"))
    }

    @Test
    fun `硬规七_场景图新增顶层声明全internal`() {
        val offenders = sources().flatMap { file ->
            file.readLines().withIndex()
                .filter { (_, line) -> isTopLevelDeclaration(line) }
                .filter { (_, line) -> !line.startsWith("internal ") && !line.startsWith("private ") }
                .map { (index, line) -> "${file.name}:${index + 1} ${line.trim()}" }
        }
        assertTrue("顶层声明必须 internal：$offenders", offenders.isEmpty())
        assertTrue("负例：默认 public 的 data class 必须被抓到", isTopLevelDeclaration("data class Leak(val x: Int)"))
        assertTrue("负例：internal 声明不算漏", !isTopLevelDeclaration("internal data class Fine(val x: Int)"))
    }

    @Test
    fun `判据七_交付报告首行DONE`() {
        val rel = ReportFixtures.reportFor("836")
        assertNotNull(ReportFixtures.MISSING_NOTE, rel)
        val first = ReportFixtures.assertDoneFirstLine(File(ReportFixtures.repoRoot(), rel!!))
        assertTrue("首行要带单号与结论：$first", first.contains("836"))
    }

    private companion object {
        val DECLARATION = Regex(
            "^(?:(?:data|enum|sealed|abstract|open|value|annotation|fun) )*(?:class|object|interface|fun|val|var) ",
        )

        val FLOAT_FIELD = Regex("val \\w+: Double")

        val FORBIDDEN_MATH = listOf(
            "kotlin.math",
            "sqrt(",
            "hypot(",
            "Vec3(",
            ".dot(",
            ".cross(",
            ".norm(",
            "atan2(",
            "acos(",
        )

        val KERNEL_CALLS = listOf("Gjk.distance(", "Epa.penetration(", "PoseOutputGate.emit(", "Reachability.ofChain(")
    }
}