// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十八批 · 四维表与整张单。
//
// 判据 D1 的落点：四维（起速／维持／消退／半硬态）冻结成 KEYS，表驱动校验，不手数。
// 缺一维、同一维记两次、表外维度混进来，构造期就抛——不是等判据去猜。
//
// 档序（level）**不进这张表**：表里只有档名与依据，出门也只有这两样（912）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 一维一格：维名＋档名＋依据。没有档序字段——档序不出门。 */
internal data class DimensionRow(val key: String, val gradeLabel: String, val basis: String) {

    init {
        require(gradeLabel.isNotBlank()) { "档缺档名：判据 D1 要求每维有档名" }
        require(basis.isNotBlank()) { "档缺依据：判据 D1 要求每维有依据" }
    }

    fun line(): String = key + "｜" + gradeLabel + "｜依据：" + basis
}

/**
 * 四维表。构造时按冻结表校验：
 * · 缺任意一维 ⇒ 红，错误点名缺哪一维；
 * · 同一维记两次 ⇒ 红（两个真相）；
 * · 表外维度进不来。
 */
internal class DynamicsSheet private constructor(private val rows: List<DimensionRow>) {

    init {
        val keys = rows.map { it.key }
        require(keys.size == keys.toSet().size) { DUPLICATE_REJECT + "（" + dupName(keys) + "）" }
        val missing = KEYS.filterNot { it in keys }
        require(missing.isEmpty()) { MISSING_PREFIX + missing.joinToString("、") }
        val extra = keys.filterNot { it in KEYS }
        require(extra.isEmpty()) { UNKNOWN_PREFIX + extra.joinToString("、") }
    }

    val size: Int get() = rows.size

    /** 按冻结顺序取四格（起速／维持／消退／半硬态），逐字可回放。 */
    fun ordered(): List<DimensionRow> = KEYS.map { k -> rows.first { it.key == k } }

    fun row(key: String): DimensionRow = rows.first { it.key == key }

    fun lines(): List<String> = ordered().map { it.line() }

    /** 这一维的档名反查回枚举：档名不在三型里就返回 null（判据据此出红）。 */
    fun fallTypeOrNull(): FallType? =
        FallType.entries.firstOrNull { it.label == row(FALL).gradeLabel }

    /** 唯一出口：四格逐行出，汇总文本一次过闸。 */
    fun line(): String {
        val text = lines().joinToString("\n")
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        DynamicsGuard.rejectAll(text)
        return text
    }

    companion object {
        const val RISE: String = "起速"
        const val HOLD: String = "维持"
        const val FALL: String = "消退"
        const val MID: String = "半硬态"

        /** 四维冻结表。表驱动校验，不手数。 */
        val KEYS: List<String> = listOf(RISE, HOLD, FALL, MID)

        const val MISSING_PREFIX: String = "四维表缺维："
        const val DUPLICATE_REJECT: String = "同一维记了两次：两个真相"
        const val UNKNOWN_PREFIX: String = "四维表不收表外维度："

        val EXPECTED_SIZE: Int get() = KEYS.size

        /** 完整构造：四维齐才成表。 */
        fun of(rise: RiseRate, hold: HoldMode, fall: FallType, mid: MidState): DynamicsSheet =
            DynamicsSheet(
                listOf(
                    DimensionRow(RISE, rise.label, rise.basis),
                    DimensionRow(HOLD, hold.label, hold.basis),
                    DimensionRow(FALL, fall.label, fall.basis),
                    DimensionRow(MID, mid.label, mid.basis),
                ),
            )

        /** 行列表构造——给测试注「缺维／表外维」用；生产走 [of]。 */
        internal fun fromRows(rows: List<DimensionRow>): DynamicsSheet = DynamicsSheet(rows)

        private fun dupName(keys: List<String>): String =
            keys.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.joinToString("、")
    }
}

/**
 * 一整张动态单：四维表＋三源驱动＋回落路径＋（可选）两段落分段凭据＋半硬时的包皮位。
 *
 * 半硬态的包皮位取 804/831 六档（与 810 同一张表，逐字比对 [PrepuceState.PREPUCE_LEVELS]），
 * 形状细节标 [DYN_PENDING_SHAPE]——867 未落，本单不自造形状名。
 */
internal data class DynamicsCase(
    val roleId: String,
    val sheet: DynamicsSheet,
    val drives: DriveSet,
    val fallback: FallbackPath?,
    val twoStage: TwoStageBreak?,
    val midPrepuce: String,
    val note: String = "",
) {

    init {
        require(roleId.isNotBlank()) { "角色缺标识：结论点名不了" }
        require(midPrepuce in PrepuceState.PREPUCE_LEVELS) {
            "半硬态包皮位档不在 804/831 六档内：$midPrepuce"
        }
    }

    /** 对外那几行（**不含备注**）：眼睛能看到的只有档名与依据，没有档序、没有时长。 */
    fun outputText(): String {
        val parts = ArrayList<String>()
        parts.add(roleId)
        parts.addAll(sheet.lines())
        parts.addAll(drives.lines())
        parts.add(MID_PREPUCE_KEY + "｜" + midPrepuce + "｜形状 " + DYN_PENDING_SHAPE)
        fallback?.let { parts.add(it.line()) }
        twoStage?.let { parts.add(it.line()) }
        return parts.joinToString("｜")
    }

    /** 判据读的全文：对外那几行＋备注。备注只进判据，不出门（自由文本不进渲染）。 */
    fun rawText(): String =
        if (note.isBlank()) outputText() else outputText() + "｜" + NOTE_KEY + "：" + note

    /** 唯一出口：805 三道闸＋本包五道闸，一次过完。 */
    fun render(): String {
        val text = outputText()
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        DynamicsGuard.rejectAll(text)
        return text
    }

    companion object {
        const val MID_PREPUCE_KEY: String = "半硬包皮位"
        const val NOTE_KEY: String = "备注"

        /** 生产构造：四维用枚举给，表由 [DynamicsSheet.of] 现搭——单一真相。 */
        fun of(
            roleId: String,
            rise: RiseRate,
            hold: HoldMode,
            fall: FallType,
            mid: MidState,
            drives: DriveSet,
            fallback: FallbackPath?,
            twoStage: TwoStageBreak?,
            midPrepuce: String,
            note: String = "",
        ): DynamicsCase = DynamicsCase(
            roleId = roleId,
            sheet = DynamicsSheet.of(rise, hold, fall, mid),
            drives = drives,
            fallback = fallback,
            twoStage = twoStage,
            midPrepuce = midPrepuce,
            note = note,
        )
    }
}
