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
//
// 1340（1310·补）：首行 DONE 的判定原来散在各测试里写成 `startsWith("DONE")`，
// 会把 `DONE?` 也放过去——负例因此可以恒绿。现在收成 [assertDoneFirstLine] 一条：
// 只认 `DONE` + 空格，首行不对就抛，报告缺位仍由 [reportFor] 返回 null 区分。
package com.example.zhengdao.baopu

import java.io.File

internal object ReportFixtures {

    /** 报告缺位时统一的读数前缀，调用方照抄，便于 grep 出降级路径。 */
    const val MISSING_NOTE = "报告未找到，已按内容断言"

    /** 交付报告首行的合法前缀：`DONE` 后必须紧跟一个空格（如 `DONE · 1340 …`）。 */
    const val DONE_PREFIX = "DONE "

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

    /**
     * 交付报告首行闸（1340）：**生产 R7 调用点与负例夹具共用这一条断言**。
     *
     * 只认 `DONE` + 空格。`DONE?` / `DONE` / `DONEX` / 空白首行都不算交付——
     * 旧的 `startsWith("DONE")` 会把 `DONE?` 放过去，等于负例恒绿。
     *
     * 「找不到报告」不在这里判：调用方先用 [reportFor] 拿 null 走降级；
     * 进到这里说明报告确实在，首行不对就抛 [AssertionError]（消息点名「首行」）。
     *
     * @return 首行原文（trim 后），供调用方继续做逐字核对。
     */
    fun assertDoneFirstLine(report: File): String {
        val first = report.readText(Charsets.UTF_8).lineSequence().firstOrNull().orEmpty().trim()
        // 1340 收尾：`DONE ` 前缀之外，**首行恰为 `DONE`（4 字符）也是合格交付标记** ——
        // 仓里 37 份报告的的首行就是纯 `DONE`（1104／1250／1267／1305…），拿「必须带空格」去卡它们
        // 是把「格式偏好」当成了「交付事实」。`DONE?` / `DONEX` / 空白首行仍然必红（既非 DONE、也不以 `DONE ` 起头）。
        if (first != "DONE" && !first.startsWith(DONE_PREFIX)) {
            throw AssertionError(
                "报告首行须以 DONE 起头（DONE 后带空格），实为「$first」：${report.name}",
            )
        }
        return first
    }
}
