// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十七批（2026-12-14）· **续跑只读的源级断言**（判据 R4）。
//
// 为什么要源级断言而不是「跑一遍看文件没变」：文件没变可能只是这次没走到那条分支。
// 本审计逐字扫续跑那个文件的源码，只要出现任何写/删/改名/建目录的调用，
// 就把命中的词原样列出来——**写在源码里就是写在源码里**，不依赖运行路径。
//
// 口径（务实边界，写在明处）：
// * 只扫 [GoalResume.SOURCE_RELATIVE] 这一个文件（续跑层）；目标账的写口在
//   `WritingGoal.kt`，轮驱动写的是目标账、不是正文——那两处不在本审计范围。
// * 词表是**调用形状**（带左括号）而不是裸名字：`outputStream()` 这种取名不算写。
package com.example.zhengdao.baopu.goal

internal object GoalResumeAudit {

    /** 续跑层相对 `app/` 的源码路径（单测按仓库相对位置读它）。 */
    const val SOURCE_RELATIVE: String = "src/main/java/com/example/zhengdao/baopu/goal/GoalResume.kt"

    /**
     * 写/删/改名/建目录的调用形状（命中即违规）。
     *
     * 列在这里的每一个词都带左括号：只认「真的在调」，不认「名字里恰好有」。
     */
    val FORBIDDEN: List<String> = listOf(
        "writeText(",
        "appendText(",
        "writeBytes(",
        "writeLines(",
        "FileOutputStream(",
        "FileWriter(",
        "PrintWriter(",
        "RandomAccessFile(",
        "createNewFile(",
        "mkdirs(",
        "mkdir(",
        "renameTo(",
        "deleteRecursively(",
        "deleteOnExit(",
        "WritingGoalStore.write(",
        "GoalStore.write(",
        "FileOps.write(",
    )

    /** 扫一段源码：返回命中的词（空表 ＝ 干净）。 */
    fun violations(source: String): List<String> = FORBIDDEN.filter { source.contains(it) }

    /** 一行读数（报告贴这句；0 违规才算过）。 */
    fun readout(violations: List<String>): String =
        "ZD1337|R4|resume_writes=${violations.size}|hits=${if (violations.isEmpty()) "-" else violations.joinToString(",")}"
}