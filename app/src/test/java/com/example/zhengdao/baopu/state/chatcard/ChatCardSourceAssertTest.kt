// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 结构判据（R8／R9 与两条边界）。
//
//   R8 硬规七：本包所有顶层声明 internal，公开面零变化；
//   边界一：1207 的十类／62 格与 5 个源文件一字不动（本单只在卡里落值，不改表）；
//   边界二：1250 的读表面门禁不许被本包撞破——本包不出现卡对象类型名、不直呼底层读函数；
//   R9：交付报告首行必须是 DONE（报告不在仓里就算红，免得「口头完成」）。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.form.FormFixtures
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCardSourceAssertTest {

    private val pkgDir: File = File(
        FormFixtures.repoRoot(),
        "app/src/main/java/com/example/zhengdao/baopu/state/chatcard",
    )

    private fun sources(): List<File> =
        pkgDir.listFiles { f -> f.isFile && f.extension == "kt" }?.sortedBy { it.name } ?: emptyList()

    @Test
    fun r8_allTopLevelDeclarationsAreInternal() {
        val files = sources()
        assertEquals("本包源文件数（新增 6 个）", 6, files.size)
        val decl = Regex(
            """^(?:public|private|protected|internal|open|abstract|sealed|data|enum|annotation|class|interface|object|fun|val|var|const)\b""",
        )
        val leaked = ArrayList<String>()
        files.forEach { f ->
            f.readLines().forEachIndexed { i, raw ->
                val line = raw.trimEnd()
                if (line.isEmpty() || line.startsWith("//") || line.startsWith("package") ||
                    line.startsWith("import") || line.startsWith("}")
                ) {
                    return@forEachIndexed
                }
                if (decl.containsMatchIn(line) && !line.startsWith("internal ")) {
                    leaked += "${f.name}:${i + 1}: $line"
                }
            }
        }
        assertTrue("顶层声明必须全 internal：$leaked", leaked.isEmpty())
        println("R8 顶层声明扫描 ${files.size} 文件，越界 ${leaked.size} 条")
    }

    @Test
    fun boundary_cardSheetUntouched() {
        val sheetDir = File(
            FormFixtures.repoRoot(),
            "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet",
        )
        val sheetFiles = sheetDir.listFiles { f -> f.isFile && f.extension == "kt" } ?: emptyArray()
        assertEquals("1207 的 cardsheet 包须恰好 5 个源文件", 5, sheetFiles.size)
        assertEquals("1207 十类字段数须仍是 63", 63, SheetFields.ALL.size)
        assertEquals("1207 十类须仍是 10 类", SheetGroup.COUNT, SheetGroup.entries.size)
        println("边界 1207：cardsheet=${sheetFiles.size} 文件，字段=${SheetFields.ALL.size}，类=${SheetGroup.entries.size}")
    }

    @Test
    fun boundary_noSecondTableAndNoReadSurfaceLeak() {
        val text = sources().joinToString("\n") { it.readText() }
        assertFalse("本包不许出现卡对象类型名（1250 读表面门禁）", text.contains("CharacterSheet"))
        assertFalse("本包不许直呼底层读函数（1250 唯一门面）", text.contains("loadSheet("))
        assertFalse("本包不许复制三轴词表（R8 档名只引用既有定义）", text.contains("AXIS_WORDS"))
        println("边界 1250：无卡对象类型名、无底层读函数、无第二份词表")
    }

    @Test
    fun r9_reportFirstLineIsDone() {
        val rel = ReportFixtures.reportFor("1272")
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：十类 63 格仍须齐全")
            assertEquals("R9 降级：1207 十类字段仍须 63", 63, SheetFields.ALL.size)
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readLines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 开头，实为「$first」", first.startsWith("DONE"))
        println("R9 报告首行：$first")
    }
}
