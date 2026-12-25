// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 源码门禁（每条带负例自检）。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.ReportFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GroinSourceAssertTest {

    private val pkg = "app/src/main/java/com/example/zhengdao/baopu/state/projection/"
    private val files = listOf("GroinTypes.kt", "GroinMatrix.kt", "GroinPoseTable.kt", "GroinGradeTable.kt", "GroinTextGuard.kt", "GroinChecks.kt")

    private fun sources(): List<File> = files.map { SrcRoots.find(pkg + it) }

    private fun code(): String = sources().joinToString("\n") { file ->
        file.readText(Charsets.UTF_8)
            .replace(Regex("(?s)/\\*.*?\\*/"), "")
            .replace(Regex("//.*"), "")
    }

    /** 剥离注释后的顶层声明行：必须全 internal，公开面零新增。 */
    private fun publicTopLevelHits(text: String): List<String> = text.lines()
        .filter { line -> line.isNotEmpty() && !line.first().isWhitespace() }
        .filter { line ->
            Regex("^(public |private |open |abstract |final )?(enum class|data class|sealed interface|class|object|interface|const val|val|fun)").containsMatchIn(line) &&
                !line.startsWith("internal ")
        }

    private fun bannedRenderHits(text: String): List<String> = listOf(
        "Mesh", "Render", "Solver", "Verlet", "FEM", "Canvas", "OpenGL",
        "glDraw", "drapeSolve", "simulateCloth", "Bitmap",
    ).filter { it.lowercase() in text.lowercase() }

    private fun bannedReverseHits(text: String): List<String> = listOf(
        "fun .*GroinVerdict.*:.*BodyShapeRef",
        "fun .*GroinVerdict.*:.*VisibilityRef",
        "fun .*GroinVerdict.*:.*GroinEvidence",
    ).filter { Regex(it).containsMatchIn(text) }

    private fun bannedNumericHits(text: String): List<String> =
        if (Regex("""\d+(?:\.\d+)?\s*(?:cm|mm|厘米|毫米|公分|度|°)""").containsMatchIn(text)) listOf("数值尺寸") else emptyList()

    @Test
    fun `R1_全部顶层声明internal_公开面零新增`() {
        assertTrue(publicTopLevelHits(code()).isEmpty())
        assertTrue("负例须被咬", publicTopLevelHits(code() + "\npublic class Injected").isNotEmpty())
    }

    @Test
    fun `R2_零渲染零布料仿真`() {
        assertTrue(bannedRenderHits(code()).isEmpty())
        assertTrue("负例须被咬", bannedRenderHits(code() + "\nfun renderMesh() {}").isNotEmpty())
    }

    @Test
    fun `R3_不许从外观反推本体或687可见度`() {
        assertTrue(bannedReverseHits(code()).isEmpty())
        assertTrue("负例须被咬", bannedReverseHits(code() + "\nfun reverse(v: GroinVerdict): BodyShapeRef = TODO()").isNotEmpty())
    }

    @Test
    fun `R4_生产侧无cm角度数值字面`() {
        assertTrue(bannedNumericHits(code()).isEmpty())
        assertTrue("负例须被咬", bannedNumericHits(code() + "\nval x = \"3cm\"").isNotEmpty())
    }

    @Test
    fun `R5_计数锁十四变量四侧五字段`() {
        assertEquals(14, MatrixVariable.COUNT)
        assertEquals(4, MatrixSide.entries.size)
        assertEquals(3, GroinMode.entries.size)
        assertEquals(4, GroinBulge.entries.size)
        assertTrue(GroinMatrixContract.violations().isEmpty())
    }

    @Test
    fun `R6_不并830投影总表不重做687与881`() {
        val text = code()
        assertFalse("ProjectionKind" in text)
        assertFalse("PROJECTION_PROMINENCE" in text)
        assertFalse("class FabricVisibility" in text)
        assertFalse("class GarmentState" in text)
        assertFalse("state.layering" in text)
    }

    @Test
    fun `R7_报告首行DONE`() {
        val rel = ReportFixtures.reportFor("875")
            ?: throw AssertionError("未找到 875 交付报告")
        val first = ReportFixtures.assertDoneFirstLine(File(ReportFixtures.repoRoot(), rel))
        assertTrue(first == "DONE" || first.startsWith("DONE "))
    }
}
