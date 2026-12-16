// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十六批 · 跨场矛盾自动检测（类型层）。
//
// 输入只有两件：上一场余量（825 [CarryoverLedger]）＋本场状态/正文（[SceneInput]）。
// 输出是一条条「哪项、上一场是什么、本场是什么、差多远」的矛盾清单。
// 只报不改：本包不改卡值、不改 825 余量结构、不接正文改写；矛盾只交既有待核通道。
package com.example.zhengdao.baopu.state.crossscene

import com.example.zhengdao.baopu.state.carryover.ResidueItem

/** 三类典型矛盾。三类都必须能检出，缺一类判据就红。 */
internal enum class ConflictClass(val label: String) {
    INJURY_VANISH("伤/痕凭空消失"),
    LEVEL_JUMP("体力/汗/清洁跳变"),
    UNFINISHED_DROPPED("未完成动作被当没发生"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 一条矛盾：哪项、上一场是什么、本场是什么、差多远。 */
internal data class Conflict(
    val item: ResidueItem,
    val kind: ConflictClass,
    val before: String,
    val now: String,
    val gap: String,
    val code: String,
) {
    init {
        require(before.isNotBlank() && now.isNotBlank() && gap.isNotBlank()) { "矛盾四件缺一不可" }
        require(code.isNotBlank()) { "矛盾缺判据码" }
    }

    fun line(): String =
        "[" + kind.label + "] " + item.label + "｜上一场：" + before + "｜本场：" + now + "｜差多远：" + gap
}

/** 本场显式标记的种类：仍见／不见／当作没发生／明写了结。 */
internal enum class MarkKind(val label: String) {
    SEEN("本场仍见"),
    GONE("本场已不见"),
    DROPPED("当没发生"),
    CLOSED("明写了结"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 本场状态里的一条显式标记（给结构化状态源用）。 */
internal data class SceneMark(
    val item: ResidueItem,
    val kind: MarkKind,
    val text: String,
) {
    init {
        require(text.isNotBlank()) { "状态标记必须写清依据" }
    }
}

/**
 * 本场输入：正文（自由文本）＋可选的显式状态标记。
 * 两件都可以空：空＝这一场没给数据，检测器不猜（R5）。
 */
internal data class SceneInput(
    val text: String = "",
    val marks: List<SceneMark> = emptyList(),
)