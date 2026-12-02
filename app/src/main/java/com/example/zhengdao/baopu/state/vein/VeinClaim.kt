// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 断言与结论的形状：
// · [VeinClaim]  一条青筋形数断言：四维＋形数三组＋位置（多选按从属序）＋驱动＋搏动来源；
// · [SensClaim]  一条分区敏感度断言：区＋档＋驱动；
// · [PrepuceFacts] 判定要用到的包皮事实：环切与否（逐字取 804 的 [Circumcision]）、
//   长期外露累积档（口径取 734 的 MAX_EXPOSURE）、脱敏说明（null＝没说明，不是“脱敏了”）；
// · [VeinFinding] 一条结论：三态＋代码＋理由。
//
// S1（四维＋三组齐）落在 [VeinClaim.of] 的构造器里：半成品结构上造不出来，
// 因此 review 拿到的一定是齐的——红在构造这一步，不在判定那一步。
package com.example.zhengdao.baopu.state.vein

import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.prepuce.Circumcision
import com.example.zhengdao.baopu.state.stimulus.LongTermAdaptation

/** 一条结论。三态词表沿用 805 的 [Verdict]（过／须核／红），全包不另立同义词。 */
internal data class VeinFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
    }

    /** 唯一出口：判定＋代码＋理由。 */
    fun line(): String = "[" + verdict.label + "] " + code + "：" + why
}

/**
 * 一条青筋形数断言。
 *
 * [sites] 的顺序就是「哪一支最靠主干」的顺序：多选时最强一支排最前（S6），
 * 所以这里不排序、不纠正——错序由判据咬住，而不是构造时悄悄掰正（掰正了就永远判不出错）。
 *
 * [rareMarked] 只有环状走向用得上：环状必须标「少见」（S6③），标记是断言的一部分，不是渲染参数。
 */
internal data class VeinClaim private constructor(
    val dims: Map<VeinDimension, Int>,
    val pattern: VeinPattern,
    val prominence: VeinProminence,
    val course: VeinCourse,
    val sites: List<VeinSite>,
    val drivers: Set<VeinDriver>,
    val pulseSource: PulseSource?,
    val note: String,
    val rareMarked: Boolean,
) {
    init {
        require(dims.keys == VeinDimension.entries.toSet()) { MISSING_DIMS }
        require(dims.values.all { it in 0..VeinDimension.MAX }) { LEVEL_RANGE }
        require(sites.isNotEmpty()) { NO_SITE }
        require(sites.distinct().size == sites.size) { DUP_SITE }
        // 「环状须标少见」不在这里拦：构造时拦掉，判据就永远咬不到这条（S6 会变成死分支）。
        // 构造放行，red 由 [VeinChecks] 出、出口由 [VeinSheet.line] 拦——两处都活。
    }

    fun levelOf(dim: VeinDimension): Int = dims.getValue(dim)

    fun wordOf(dim: VeinDimension): String = dim.word(levelOf(dim))

    /** 搏动维档序（S3 的两个方向都用它）。 */
    val pulse: Int get() = levelOf(VeinDimension.PULSE)

    /** 有没有任何非零档：S2 只在这种时候要求驱动。 */
    val anyNonZero: Boolean
        get() = prominence != VeinProminence.HIDDEN || dims.values.any { it > 0 }

    /** 最靠主干的那一支（= 表头第一项）。 */
    val strongest: VeinSite get() = sites.first()

    /** 从属序是否已经是从强到弱。 */
    val sitesInOrder: Boolean get() = sites == sites.sortedBy { it.rank }

    fun siteLabels(): String = sites.joinToString(">") { it.label }

    fun driverLabels(): String = drivers.map { it.label }.sorted().joinToString("·")

    companion object {
        const val MISSING_DIMS: String =
            "S1 四维必须齐：可见／触感硬／可推移／搏动，缺一维即红"
        const val MISSING_SHAPE: String =
            "S1 三组必须齐：形数（干数与分支形态）／显度／走向，缺一组即红"
        const val LEVEL_RANGE: String = "S1 四维各 0–2：越界即红"
        const val NO_SITE: String = "S1 位置至少一处：青筋没有位置就没有形数"
        const val DUP_SITE: String = "同一处位置只记一笔：重复即红"
        const val RING_MARK: String = "S6 环状走向必须标「少见」：不标即红"

        /**
         * 唯一构造口。四维用可空表传入：缺维在这里红，不在判定里红（S1 的机器落点）。
         * [pattern]／[prominence]／[course] 用可空参数，同样是为了让「缺一组」可被判出来。
         */
        fun of(
            dims: Map<VeinDimension, Int?>,
            pattern: VeinPattern?,
            prominence: VeinProminence?,
            course: VeinCourse?,
            sites: List<VeinSite>,
            drivers: Set<VeinDriver> = emptySet(),
            pulseSource: PulseSource? = null,
            note: String = "",
            rareMarked: Boolean = false,
        ): VeinClaim {
            val missing = VeinDimension.entries.filter { dims[it] == null }.map { it.label }
            require(missing.isEmpty()) { "$MISSING_DIMS（缺：${missing.joinToString("、")}）" }
            require(pattern != null && prominence != null && course != null) { MISSING_SHAPE }
            val values = dims.mapValues { (_, v) -> v ?: 0 }
            require(values.values.all { it in 0..VeinDimension.MAX }) {
                "$LEVEL_RANGE（${values.entries.joinToString("、") { it.key.label + "=" + it.value }}）"
            }
            return VeinClaim(
                dims = values,
                pattern = pattern,
                prominence = prominence,
                course = course,
                sites = sites,
                drivers = drivers,
                pulseSource = pulseSource,
                note = note,
                rareMarked = rareMarked,
            )
        }
    }
}

/**
 * 一条分区敏感度断言。0 档＝「未标」——没有断言，因此也不需要驱动（S4 只咬非零）。
 * 驱动是**这一区的**因，不是全局的因：别区给过的因不能挪来当本区的因。
 */
internal data class SensClaim(
    val zone: SensZone,
    val grade: SensGrade,
    val drivers: Set<VeinDriver> = emptySet(),
) {
    val nonzero: Boolean get() = grade.level > SensGrade.NONE.level

    fun driverLabels(): String = drivers.map { it.label }.sorted().joinToString("·")

    fun line(): String = zone.label + "=" + grade.label +
        (if (drivers.isEmpty()) "" else "（" + driverLabels() + "）")
}

/**
 * 判定要用的包皮事实。
 *
 * [circumcision] 逐字取 804 的 [Circumcision]（未环切／已环切）——不另立“割没割”第二套词。
 * [exposure] 是长期外露的累积档 0–3，域与 734 的 `LongTermAdaptation.MAX_EXPOSURE` 同域：
 *   本包不复写那张表，只在 S5③ 里读它的降档口径。
 * [desensitizedBy] 是脱敏说明的原文；null／空串＝没说明。留个 true/false 布尔不够——
 *   布尔说不出来“为什么”，而出处恰恰是这批判据要的东西。
 */
internal data class PrepuceFacts(
    val circumcision: Circumcision = Circumcision.KEPT,
    val exposure: Int = 0,
    val desensitizedBy: String? = null,
) {
    init {
        require(exposure in 0..LongTermAdaptation.MAX_EXPOSURE) {
            "长期外露累积档取 734 的 0–${LongTermAdaptation.MAX_EXPOSURE}：越界即红"
        }
    }

    val circumcised: Boolean get() = circumcision == Circumcision.DONE

    val hasDesensitizationNote: Boolean get() = !desensitizedBy.isNullOrBlank()
}
