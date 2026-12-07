// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十五批 · R3／R8 的源码门禁（F2 变异夹具在这里）。
// 口径照 788 BrainSourceAssertTest：剥注释后扫代码，注释里说"不依赖"不算证据。
// 每把尺都带负例自检——只喂坏代码必须当场红，不许出现"恒绿"的假门禁。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BrainReadoutSourceAssertTest {

    /** 左相＝几何/档表那一支；右相（brain 包）连 import 都不许有。 */
    private val leftPackages = listOf(
        "com.example.zhengdao.baopu.state.form",
        "com.example.zhengdao.baopu.state.bodyparts",
        "com.example.zhengdao.baopu.state.geometry",
        "com.example.zhengdao.baopu.state.appearance",
        "com.example.zhengdao.baopu.state.cavity",
        "com.example.zhengdao.baopu.state.pubichair",
    )

    private val rightFiles = listOf(
        "BrainShadow.kt",
        "MapToTier.kt",
        "NeuralReadout.kt",
        "BrainReadoutRuntime.kt",
    )

    private fun codeOf(path: String): String = SrcRoots.find(path).readText()
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    private fun dirOf(rel: String): File {
        val candidates = SrcRoots.javaRoots().map { File(it, rel) }
        return candidates.firstOrNull { it.isDirectory }
            ?: error("找不到目录 $rel（试过：${candidates.joinToString { it.path }}）")
    }

    /** 坏代码 ⇒ 返回漏出的左相包名列表；好代码 ⇒ 空表。 */
    fun leftPhaseLeaks(code: String): List<String> {
        val imports = code.lines().filter { it.trimStart().startsWith("import ") }
        return leftPackages.filter { pkg -> imports.any { pkg in it } }
    }

    // ── R3：右相不 import 左相推算 ──────────────────────────────────────────

    @Test
    fun R3_右相四文件零左相import() {
        for (name in rightFiles) {
            val code = codeOf("app/src/main/java/com/example/zhengdao/baopu/brain/$name")
            assertEquals("$name 不许 import 左相推算：${leftPhaseLeaks(code)}", emptyList<String>(), leftPhaseLeaks(code))
            val imports = code.lines().map { it.trim() }.filter { it.startsWith("import ") }
            assertTrue(
                "$name 只许标准库 import，实际 $imports",
                imports.all { it.removePrefix("import ").startsWith("kotlin.") || it.removePrefix("import ").startsWith("java.") },
            )
        }
    }

    @Test
    fun F2_右相调左相必被咬住() {
        val bad = """
            package com.example.zhengdao.baopu.brain
            import com.example.zhengdao.baopu.state.form.BodyState
            import com.example.zhengdao.baopu.state.bodyparts.FormTierTable
        """.trimIndent()
        assertEquals(
            "F2：右相 import 左相当场红",
            listOf("com.example.zhengdao.baopu.state.form", "com.example.zhengdao.baopu.state.bodyparts"),
            leftPhaseLeaks(bad),
        )
        assertEquals("负例自检：好代码不许假红", emptyList<String>(), leftPhaseLeaks("import java.io.File"))
        assertEquals("负例自检：注释不算 import", emptyList<String>(), leftPhaseLeaks("// import com.example.zhengdao.baopu.state.form.BodyState"))
    }

    @Test
    fun R3_主值路径不许调MapToTier() {
        val calcRoots = listOf("com/example/zhengdao/baopu/state/form", "com/example/zhengdao/baopu/state/bodyparts")
        val hits = calcRoots.flatMap { rel ->
            dirOf(rel).walkTopDown().filter { it.isFile && it.extension == "kt" }.map { it.path to codeOf(it.path.replace('\\', '/')) }
        }.filter { (_, code) -> "MapToTier" in code || "com.example.zhengdao.baopu.brain" in code }
            .map { (path, _) -> path }
        assertEquals("几何是尺，不许让 SNN 改主值：$hits", emptyList<String>(), hits)
    }

    // ── R8：硬规七——新文件零顶层 public ────────────────────────────────────

    @Test
    fun R8_新文件顶层声明全internal或private() {
        val exported = Regex("^(?:class|data class|enum class|interface|object|fun|val|const val)\\s")
        val added = listOf("NeuralReadout.kt", "BrainReadoutRuntime.kt")
        for (name in added) {
            val code = codeOf("app/src/main/java/com/example/zhengdao/baopu/brain/$name")
            val public = code.lines().withIndex().filter { (index, line) ->
                val stripped = line.trimEnd()
                index >= 0 && !stripped.startsWith(" ") && !stripped.startsWith("}") &&
                    exported.containsMatchIn(stripped) && !stripped.startsWith("package ") &&
                    !stripped.startsWith("import ")
            }.map { (index, line) -> "${index + 1}:$line" }
            assertEquals("$name 不许新增顶层 public 声明：$public", emptyList<String>(), public)
        }
        // 负例自检：写个真 public 必须被咬住。
        assertTrue("负例自检", exported.containsMatchIn("object Leaky"))
        assertFalse("负例自检", exported.containsMatchIn("internal object Fine"))
    }
}
