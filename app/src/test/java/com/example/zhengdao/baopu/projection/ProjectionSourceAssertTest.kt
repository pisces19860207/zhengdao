// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 结构门（读盘核，不是自述）：R13 不写卡、R14 不调生图 AI、R15 顶层 internal。
// 扫的是**真源码**（src/main/.../projection/*.kt），不是页面文本。
package com.example.zhengdao.baopu.projection

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionSourceAssertTest {

    private val dir: File by lazy {
        File(
            ProjectionFixtures.repoRoot(),
            "app/src/main/java/com/example/zhengdao/baopu/projection",
        )
    }

    private fun sources(): List<File> {
        val all = dir.listFiles { f -> f.isFile && f.name.endsWith(".kt") }?.sortedBy { it.name } ?: emptyList()
        assertTrue("找不到投影包源码：${dir.absolutePath}", all.size >= 6)
        return all
    }

    /**
     * 被扫的源码：排除扫描器自己。
     * ProjectionCheck.kt 的字面量就是黑名单本体（"writeText("、URL( 等），扫它必然自命中；
     * 它自己不 import 任何东西（下面 R13 有一条专门断言），所以排除它不等于放过真调用。
     * 其余文件仍然**只扫代码**：去掉注释与字符串字面量，因为「注释里提到」不是「用了」。
     */
    private fun scannable(): List<File> = sources().filterNot { it.name == "ProjectionCheck.kt" }

    private fun codeOnly(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .replace(Regex("//[^\\n]*"), "")
            .replace(Regex("\"(?:\\\\.|[^\"\\\\])*\""), "\"\"")

    @Test
    fun R13_扫描器自己不import任何东西() {
        val t = sources().first { it.name == "ProjectionCheck.kt" }.readText()
        assertFalse("扫描器不该有 import（有 import 就可能藏着写入或联网）", t.lineSequence().any { it.trimStart().startsWith("import ") })
    }

    @Test
    fun R13_整个投影包没有写入口() {
        for (f in scannable()) {
            val found = ProjectionCheck.checkSources(codeOnly(f.readText())).filter { it.code == ProjectionCheck.S1_WRITE }
            assertEquals("${f.name} 出现写入口：${found.map { it.why }}", emptyList<ProjectionFinding>(), found)
        }
    }

    @Test
    fun R14_整个投影包没有生图或联网依赖() {
        for (f in scannable()) {
            val found = ProjectionCheck.checkSources(codeOnly(f.readText())).filter { it.code == ProjectionCheck.S2_IMAGE_AI }
            assertEquals("${f.name} 出现生图／联网依赖：${found.map { it.why }}", emptyList<ProjectionFinding>(), found)
        }
    }

    @Test
    fun R13_只有桥认识卡_纯核不import卡与骨架() {
        val bridge = sources().first { it.name == "ProjectionBridge.kt" }
        assertTrue(bridge.readText().contains("CharacterSheet"))
        for (f in scannable()) {
            if (f.name == "ProjectionBridge.kt") continue
            val t = codeOnly(f.readText())
            assertFalse("${f.name} 不该认识 CharacterSheet", t.contains("CharacterSheet"))
            assertFalse("${f.name} 不该认识 BodyFrame", t.contains("BodyFrame"))
        }
    }

    @Test
    fun R15_顶层声明一律internal() {
        for (f in sources()) {
            for (line in f.readLines()) {
                if (line.isEmpty() || line[0] == ' ' || line[0] == '\t') continue // 只看列 0 的顶层行
                val t = line.trim()
                val decl = listOf("class ", "data class ", "object ", "enum class ", "fun ", "val ", "const val ")
                    .any { t.startsWith(it) }
                if (!decl) continue
                assertEquals("${f.name} 出现公开顶层声明：$t", "internal", t.substringBefore(' '))
            }
        }
    }

    @Test
    fun R14_没有图片解码与绘图依赖_只拼字符串() {
        for (f in sources()) {
            val t = f.readText()
            for (banned in listOf("android.graphics", "Bitmap", "Canvas(", "Paint(", "drawPath")) {
                assertFalse("${f.name} 出现 $banned：投影只拼 SVG 文本", t.contains(banned))
            }
        }
    }
}
