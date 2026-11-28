// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十六批 · 四类三档冻结表（判据① 的落点）：
// 四类各一行，每类带频度／时长／察觉三档；缺一类或档即红，点名缺什么。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 一行＝一类反射性勃起的三档读数。 */
interface ReflexRow {
    val kind: ReflexKind
    val frequency: FrequencyTier
    val duration: DurationTier
    val noticed: NoticedTier
    fun line(): String

    companion object {
        /** 四类冻结表（表驱动，不手数）。 */
        val ALL_KINDS: List<ReflexKind> = ReflexKind.entries.toList()
    }
}

/** 四类之一的三档读数；构造非空由类型保证。 */
data class KindTriad(
    override val kind: ReflexKind,
    override val frequency: FrequencyTier,
    override val duration: DurationTier,
    override val noticed: NoticedTier,
) : ReflexRow {
    override fun line(): String =
        kind.label + "｜频度=" + frequency.label + "｜时长=" + duration.label + "｜察觉=" + noticed.label
}

/**
 * 四类三档表。构造时按四类冻结表校验：
 * · 缺任意一类 ⇒ 红，错误点名缺哪类；
 * · 同一类记两次 ⇒ 红；
 * · 表外类进不来。
 */
class ReflexSheet private constructor(private val rows: List<ReflexRow>) {

    init {
        val kinds = rows.map { it.kind }
        require(kinds.size == kinds.toSet().size) { DUPLICATE_REJECT + "（${dupName(kinds)}）" }
        val missing = ReflexRow.ALL_KINDS.filterNot { it in kinds }
        require(missing.isEmpty()) { MISSING_PREFIX + missing.joinToString("、") { it.label } }
        require(kinds.all { it in ReflexRow.ALL_KINDS }) { UNKNOWN_PREFIX }
    }

    val size: Int get() = rows.size

    fun ordered(): List<ReflexRow> = ReflexRow.ALL_KINDS.map { k -> rows.first { it.kind == k } }

    /** 唯一出口：四类逐行出，出门过 805 三道闸。 */
    fun line(): String {
        val text = ordered().joinToString("\n") { it.kind.label + "｜" + it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        return text
    }

    companion object {
        const val MISSING_PREFIX: String = "四类三档表缺类："
        const val DUPLICATE_REJECT: String = "同一类记了两次：两个真相"
        const val UNKNOWN_PREFIX: String = "四类三档表不收表外类："

        val EXPECTED_SIZE: Int get() = ReflexRow.ALL_KINDS.size

        fun of(vararg rows: KindTriad): ReflexSheet = ReflexSheet(rows.toList())

        /** 给测试注入「缺类／重复」用；生产走 [of]。 */
        internal fun fromRows(rows: List<ReflexRow>): ReflexSheet = ReflexSheet(rows)

        private fun dupName(kinds: List<ReflexKind>): String =
            kinds.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.joinToString("、") { it.label }
    }
}
