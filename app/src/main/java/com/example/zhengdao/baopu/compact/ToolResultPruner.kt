// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · ③ 工具结果剪枝（R5）。
//
// 病根：读一次小说稿/一次目录扫描，工具回执动辄几百行；原样留在历史里，两三步就把
// 上下文顶满，而模型真正要的往往只是「头几行（是什么）」与「尾几行（成没成）」。
//
// 口径（三条，缺一条就是另一种病）：
//   1. **只留头尾各 K 行**，中段用一行省略号替换，并写明省了多少行；
//   2. **必须能回溯**：省略行里带 `zd://msg/<id>` 指针，原文仍在会话记录里（不删）；
//   3. **剪完必须更短**：不短就不剪（否则等于给上下文加了一层壳）。
//
// 本文件是纯函数：不读库、不写日志、不改消息对象——剪枝只产出**渲染用**的文本，
// 存进 SQLite 的原文一个字节都不动（回溯判据的前提）。
package com.example.zhengdao.baopu.compact

internal object ToolResultPruner {

    /** 头留几行。 */
    const val HEAD_LINES = 6

    /** 尾留几行。 */
    const val TAIL_LINES = 6

    /** 少于这么多行不值得剪（剪了省不下多少，还多一行省略号）。 */
    const val MIN_LINES = 18

    /** 少于这么多字符不值得剪。 */
    const val MIN_CHARS = 800

    /** 单行超长（无换行的 JSON/base64）按字符剪：头留多少字符。 */
    const val HEAD_CHARS = 600

    /** 同上：尾留多少字符。 */
    const val TAIL_CHARS = 400

    /** 回溯指针前缀（`zd://msg/<消息 id>`；id 就是会话记录里的那一行）。 */
    const val POINTER_PREFIX = "zd://msg/"

    /** 一行剪枝结果。 */
    data class Pruned(
        val text: String,
        val changed: Boolean,
        /** 省掉的行数（字符模式 = 0，用 [omittedChars] 计）。 */
        val omittedLines: Int,
        val omittedChars: Int,
        val pointer: String,
    )

    fun pointerOf(msgId: String): String = POINTER_PREFIX + msgId

    /**
     * 剪一段工具输出。
     *
     * @param msgId 这条消息在会话记录里的 id（指针的锚；原文按它回看）
     */
    fun prune(
        text: String,
        msgId: String,
        head: Int = HEAD_LINES,
        tail: Int = TAIL_LINES,
    ): Pruned {
        val pointer = pointerOf(msgId)
        val lines = text.split("\n")
        val byLines = lines.size >= MIN_LINES && lines.size > head + tail + 2 && text.length >= MIN_CHARS
        val pruned = when {
            byLines -> byLines(text, lines, head, tail, pointer)
            text.length >= MIN_CHARS * 2 -> byChars(text, pointer)
            else -> null
        } ?: return Pruned(text, changed = false, omittedLines = 0, omittedChars = 0, pointer)

        // 剪完必须更短；否则原样返回（不许「为了剪而变胖」）。
        if (pruned.length >= text.length) {
            return Pruned(text, changed = false, omittedLines = 0, omittedChars = 0, pointer)
        }
        val omittedLines = if (byLines) lines.size - head - tail else 0
        val omittedChars = if (byLines) 0 else text.length - HEAD_CHARS - TAIL_CHARS
        return Pruned(pruned, changed = true, omittedLines = omittedLines, omittedChars = omittedChars, pointer)
    }

    private fun byLines(text: String, lines: List<String>, head: Int, tail: Int, pointer: String): String {
        val omitted = lines.size - head - tail
        val mark = "…〔中段省略 $omitted 行；原文可回看：$pointer〕"
        return buildList {
            addAll(lines.take(head))
            add(mark)
            addAll(lines.takeLast(tail))
        }.joinToString("\n")
    }

    private fun byChars(text: String, pointer: String): String {
        val omitted = text.length - HEAD_CHARS - TAIL_CHARS
        val mark = "…〔中段省略 $omitted 字符；原文可回看：$pointer〕"
        return text.take(HEAD_CHARS) + "\n" + mark + "\n" + text.takeLast(TAIL_CHARS)
    }

    /** 这段文本是不是「已经剪过」（避免二次剪枝把省略号再包一层）。 */
    fun isPruned(text: String): Boolean = text.contains("原文可回看：" + POINTER_PREFIX)
}