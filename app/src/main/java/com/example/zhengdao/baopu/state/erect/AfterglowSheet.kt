// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十七批 · 基础六档冻结表（判据 E1 的落点）：
// 不应期／当次恢复／二次／胀痛／干涸／安全边界——缺一档即红，点名缺什么。
// 追加五档不进这张表（它们单独成档，见 AfterglowCase）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 一行＝一个基础档的读数。 */
internal interface AfterglowRow {
    val key: String
    val label: String
    fun line(): String = key + "=" + label
}

/** 六档的键（冻结表，表驱动，不手数）。 */
internal object BaseTier {
    const val REFRACTORY: String = "不应期"
    const val RECOVERY: String = "当次恢复"
    const val SECOND_ROUND: String = "二次"
    const val PRESSURE_ACHE: String = "胀痛"
    const val DRYNESS: String = "干涸"
    const val SAFETY: String = "安全"

    val KEYS: List<String> = listOf(REFRACTORY, RECOVERY, SECOND_ROUND, PRESSURE_ACHE, DRYNESS, SAFETY)
    const val COUNT: Int = 6
}

/** 基础六档表。构造时按键校验：缺档、重复、表外键都拒绝。 */
internal class AfterglowSheet private constructor(private val rows: List<AfterglowRow>) {

    init {
        val keys = rows.map { it.key }
        require(keys.size == keys.toSet().size) { "基础六档重复：同一档记了两次" }
        val missing = BaseTier.KEYS.filterNot { it in keys }
        require(missing.isEmpty()) { "基础六档缺档：" + missing.joinToString("、") }
        require(keys.all { it in BaseTier.KEYS }) { "基础六档表不收表外档" }
    }

    val size: Int get() = rows.size

    fun ordered(): List<AfterglowRow> = BaseTier.KEYS.map { k -> rows.first { it.key == k } }

    /** 唯一出口：六档逐行出，出门过 805 三道闸。 */
    fun line(): String {
        val text = ordered().joinToString("｜") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        return text
    }

    companion object {
        const val EXPECTED_SIZE: Int = BaseTier.COUNT

        fun of(
            refractory: RefractoryTier,
            recovery: RecoveryTier,
            secondRound: SecondRoundTier,
            pressureAche: PressureAcheTier,
            dryness: DrynessTier,
            safety: SafetyBoundary,
        ): AfterglowSheet = AfterglowSheet(
            listOf(
                row(BaseTier.REFRACTORY, refractory.label),
                row(BaseTier.RECOVERY, recovery.label),
                row(BaseTier.SECOND_ROUND, secondRound.label),
                row(BaseTier.PRESSURE_ACHE, pressureAche.label),
                row(BaseTier.DRYNESS, dryness.label),
                row(BaseTier.SAFETY, safety.label),
            ),
        )

        /** 给测试注入「缺档／重复」用；生产走 [of]。 */
        internal fun fromRows(rows: List<AfterglowRow>): AfterglowSheet = AfterglowSheet(rows)

        private fun row(key: String, label: String): AfterglowRow = object : AfterglowRow {
            override val key: String = key
            override val label: String = label
        }
    }
}
