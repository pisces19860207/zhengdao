// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百八十批 · 场景输入卡 asOf 解析与有效期规则（1452《空间姿态.json》与
// 1468《场景输入.json》共用同一口径；下游 usable / 读数行同用本件，不另写第二套）。
//
// 规则写死在这里，四处（两卡 + 两读数的 usable + 读数行）只调本件：
//   ① 格式：ISO 本地日期 `yyyy-MM-dd`（java.time.LocalDate.parse 严格解析）；
//      空串/空白 ⇒ Blank；带时刻、时区、斜杠、少位、非法日期（如 02-30）⇒ BadFormat。
//   ② 时间源：可注入时钟 [installClock]（默认 `LocalDate.now()`，设备本地时区）；
//      测试 pin 固定日期，避免墙钟漂移。
//   ③ 最大有效期：30 天（含边界）。asOf 早于「今天 − 30 天」⇒ Expired；
//      恰好 30 天前仍算 Fresh。过期读数不进推演、不当当前。
//   ④ 未来容忍：1 天（含边界）。asOf 晚于「今天 + 1 天」⇒ Future；
//      恰好 +1 天仍算 Fresh（容忍跨时区日期差），+2 天起拒绝。
//   缺失/坏格式/未来/过期一律拒绝：不补默认档、不静默当当前。
//
// 全 internal（硬规七：公开面零变化）。
package com.example.zhengdao.baopu.calibration

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 场景输入 asOf 解析与有效期的唯一规则源（1452/1468 两卡共用）。
 * 只做纯判定，不写盘、不缓存、不读其他状态。
 */
internal object SceneInputFreshness {

    /** 最大有效期：asOf 至今最多 30 天（含边界）。 */
    const val MAX_AGE_DAYS: Long = 30L

    /** 未来容忍：asOf 最多超前今天 1 天（含边界，跨时区日期差）。 */
    const val FUTURE_TOLERANCE_DAYS: Long = 1L

    /** 可注入时钟（默认系统本地日期）；测试 pin 固定日期，生产不传即走真实日期。 */
    @Volatile
    private var clock: () -> LocalDate = { LocalDate.now() }

    /** 当前判定基准日（时钟缝的唯一读取口）。 */
    fun today(): LocalDate = clock()

    /** 测试/装配注入时钟；之后 [today] 按注入的日期走。 */
    fun installClock(provider: () -> LocalDate) {
        clock = provider
    }

    /** 回到默认系统时钟（测试收尾成对调用）。 */
    fun resetClock() {
        clock = { LocalDate.now() }
    }

    /** asOf 判定结论。 */
    sealed interface Verdict {
        /** 合法且在有效期内（含 30 天前与未来 +1 天两个边界）。 */
        data class Fresh(val date: LocalDate) : Verdict

        /** 缺失或空白。 */
        data object Blank : Verdict

        /** 不是严格 ISO 本地日期。 */
        data object BadFormat : Verdict

        /** 超前今天 [daysAhead] 天（> 容忍度）。 */
        data class Future(val daysAhead: Long) : Verdict

        /** 落后今天 [daysOld] 天（> 最大有效期）。 */
        data class Expired(val daysOld: Long) : Verdict
    }

    /**
     * 判定一条 asOf：先空串、再格式、最后相对 [today] 的有效期/未来容忍。
     * 两个边界都取闭区间（30 天、+1 天均算 Fresh）。
     */
    fun verdict(asOf: String, today: LocalDate = today()): Verdict {
        val text = asOf.trim()
        if (text.isEmpty()) return Verdict.Blank
        val date = try {
            LocalDate.parse(text)
        } catch (_: Exception) {
            return Verdict.BadFormat
        }
        val ageDays = ChronoUnit.DAYS.between(date, today)
        return when {
            ageDays < -FUTURE_TOLERANCE_DAYS -> Verdict.Future(-ageDays)
            ageDays > MAX_AGE_DAYS -> Verdict.Expired(ageDays)
            else -> Verdict.Fresh(date)
        }
    }

    /** 布尔口：仅 Fresh 为 true（下游 usable 用）。 */
    fun fresh(asOf: String, today: LocalDate = today()): Boolean = verdict(asOf, today) is Verdict.Fresh

    /**
     * 放行/拒收码：Fresh ⇒ null（放行）；其余按调用方前缀（"SIC-"/"SPS-"）折成该卡诊断码。
     * 码表只留这一份，两张卡的 parseDetailed 不各写一套 when（1480）。
     */
    fun rejectCode(asOf: String, prefix: String, today: LocalDate = today()): String? =
        when (verdict(asOf, today)) {
            is Verdict.Fresh -> null
            Verdict.Blank -> prefix + "NO-PROVENANCE"
            Verdict.BadFormat -> prefix + "BAD-ASOF"
            is Verdict.Future -> prefix + "FUTURE-ASOF"
            is Verdict.Expired -> prefix + "EXPIRED-ASOF"
        }

    /** 读数行用短词：fresh / missing / bad-format / future / expired。 */
    fun tag(asOf: String, today: LocalDate = today()): String = when (verdict(asOf, today)) {
        is Verdict.Fresh -> "fresh"
        Verdict.Blank -> "missing"
        Verdict.BadFormat -> "bad-format"
        is Verdict.Future -> "future"
        is Verdict.Expired -> "expired"
    }
}
