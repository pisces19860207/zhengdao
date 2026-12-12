// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百一十批 · 交付报告定位助手（测试侧公共件）。
//
// 病根（同族第十一次）：报告归档时「改名＋换目录」，判据按文件名找报告就必红。
// 1250 / 1267 / 1287 三轮都踩过：报告从 docs/ 收进 docs/批次报告/，或加了主题词，
// 代码一行没动，门禁先红。判据该咬事实（首行 DONE、正文与源码对得上），不该咬文件名。
//
// 口径：只按「批次号」找，文件名里的主题/日期一律当可变部分；找不到返回 null，
// 由调用方降级为内容断言并在读数里写明——报告可以搬家，判据不许因此直接红。
package com.example.zhengdao.baopu

import java.io.File

internal object ReportFixtures {

    /** 报告缺位时统一的读数前缀，调用方照抄，便于 grep 出降级路径。 */
    const val MISSING_NOTE = "报告未找到，已按内容断言"

    private val digits = Regex("^[0-9]+$")

    /** 仓根：单测 cwd 可能是仓根，也可能是模块目录 app/，向上找到含 app/src/main/java 的那层。 */
    fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "app/src/main/java").isDirectory) return dir
            dir = dir.parentFile
        }
        return File("..").absoluteFile
    }

    /**
     * 按批次号找交付报告，五候选依次兜底：
     *   1) docs/批次报告/<n>-<主题>-交付-<日期>.md（归档具名，主题/日期任意）
     *   2) docs/批次报告/<n>-交付-<日期>.md
     *   3) docs/<n>-交付-<日期>.md（老落点）
     *   4) ../<n>-交付-<日期>.md（工作区根上的散报告）
     *   5) 都没有 ⇒ null（调用方降级为内容断言，不许直接红）
     *
     * 返回相对仓根的路径（候选 4 带 `../`）；[root] 仅供用例注入临时目录。
     */
    fun reportFor(n: String, root: File = repoRoot()): String? {
        require(digits.matches(n)) { "批次号只收数字：$n" }

        // 1) 归档具名：批次号后必须先有一段主题，再到「-交付-」，最后是日期。
        pick(File(root, "docs/批次报告"), Regex("^$n-.+-交付-.+\\.md$"))?.let { return rel(root, it) }
        // 2) 归档目录里的无名旧件。
        pick(File(root, "docs/批次报告"), Regex("^$n-交付-.+\\.md$"))?.let { return rel(root, it) }
        // 3) docs/ 根上的老落点。
        pick(File(root, "docs"), Regex("^$n-交付-.+\\.md$"))?.let { return rel(root, it) }
        // 4) 工作区根（仓根上一级）。
        root.parentFile?.let { parent ->
            pick(parent, Regex("^$n-交付-.+\\.md$"))?.let { return rel(root, it) }
        }
        // 5) 五处都没有。
        return null
    }

    private fun pick(dir: File, pattern: Regex): File? =
        dir.listFiles { f -> f.isFile && pattern.matches(f.name) }
            ?.sortedBy { it.name }
            ?.firstOrNull()

    private fun rel(root: File, file: File): String =
        file.relativeTo(root).invariantSeparatorsPath
}
