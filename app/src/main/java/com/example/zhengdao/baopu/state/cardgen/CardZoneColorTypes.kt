// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十一批 · 角色卡「13 区色值」生成与弱签落卡：类型层。
//
// 病根（1260 已核）：卡 schema 有 zoneColors，能表达 13 区色值；但 1202 的生成器
// 只产三轴档名，不产色值 ⇒ 用户只能手填 13 个 hex，或整组 absent ⇒ 660 的 SpecGuard
// 判「缺色值」拒收 ⇒ 回到「卡能存、身子装不上」。本包只补生成器与落卡那一段。
//
// 三条硬口径：
//   ① 只提议不直写：生成是纯函数；写卡必经一次性授权（[ZoneGrantRow]），且只走 1250 的唯一写路；
//   ② 色值必须自洽：13 区相对基础肤色锚点，亮度差 ≤1 个色阶（差到 2 档即红）、色相差 ≤8°、饱和度差 ≤10 点，
//      任一条越界即红（[ZoneChecks.r3Coherent]），不落地；
//   ③ 不编医学含义：色值只表达「外观色阶」，不写充血/淤滞/病名；缺基础肤色不猜、不补默认。
//
// 输入只取卡里真有的格：baseSkinTone／ageBand／bodyFatPct／habits.activity ＋ 作品年代。
// 1201 十类里没有「职业」「健康史」格——本包不为它们伪造字段：职业不推，健康史恒 absent，
// 活动习惯只作生活史代理；体脂只校验范围，不用来推肤色（不编生理因果）。
//
// 顶层声明全 internal ⇒ 公开面零变化（硬规七，1202／1260 同款）。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.state.form.ZoneColor

/** 本生成器版本。写进每区 source；改算法须升版本，否则同 seed 的旧卡无法区分。 */
internal const val ZONE_COLOR_VERSION: String = "1.0.0"

/** 13 区：唯一真源是 docs/facts/body-zones.json；本包只校验传入的区表是不是 13 个。 */
internal const val ZONE_COUNT: Int = 13

/** 一个色阶＝亮度（HSL 的 L）5 个百分点。 */
internal const val ZONE_STEP_L: Double = 5.0

/**
 * 任一分区相对底色最多 1 个色阶。
 *
 * 派工单 R3 的反例口径是「差 ≥2 档 ⇒ 红」——即 2 档本身就不许出现；所以这里取 1，
 * 不是 2。生成侧只做 0／-1 档偏移，结构上就到不了 2 档。判定另给 0.05 档取整容差，
 * 只吸收 8bit hex 的舍入，不放宽到 2 档。
 */
internal const val ZONE_MAX_STEPS: Int = 1

/** 色相允许偏离基础锚点的度数。 */
internal const val ZONE_MAX_HUE: Double = 8.0

/** 饱和度允许偏离基础锚点的百分点。 */
internal const val ZONE_MAX_SAT: Double = 10.0

/** 左右相（两套独立读数）相差达到这个档数 ⇒ 待核，不落值。 */
internal const val ZONE_CROSS_GAP: Int = 2

/** 本包唯一来源口径（与邻单同格式）。 */
internal const val ZONE_COLOR_SOURCE: String = "派工单-第一千二百七十一批-卡分区色值生成"

/** 落卡后每区 source 的逐字形状：generated(seed,version)。 */
internal fun zoneSourceTag(seed: Long, version: String): String = "generated($seed,$version)"

/**
 * 生成输入：只取卡里真有的格＋作品年代。
 *
 * [baseSkinTone] null／空 ⇒ 整组 absent（R5：不补默认色）。
 * [bodyFatPct] 只校验范围，本版**不**据它推肤色——体脂与肤色没有可写的因果，不编。
 * [healthHistory] 不在 1201 十类里：本包不设这个字段，恒 absent。
 */
internal data class ZoneGenInputs(
    val baseSkinTone: String?,
    val ageBand: String?,
    val bodyFatPct: Double?,
    val activity: String?,
    val era: WorkEra,
) {
    init {
        if (bodyFatPct != null) {
            require(bodyFatPct.isFinite() && bodyFatPct in 0.0..70.0) { "体脂率超出可接受范围：$bodyFatPct" }
        }
    }
}

/** 作品年代：只做画面调色（旧影像偏黄、低饱和），不是生理推断；未填＝零偏移（中性，不是默认年代）。 */
internal enum class WorkEra(val label: String, val hueShift: Double, val satShift: Double) {
    EARLY("早期", -4.0, -6.0),
    MID("中期", -2.0, -3.0),
    RECENT("当代", 0.0, 0.0),
}

/** 一张 13 区色值提议。每区 source 必须是 generated(seed,version)，不许张冠李戴。 */
internal data class ZonePalette(
    val seed: Long,
    val version: String,
    val baseTone: String,
    /** 左相给的全局色阶（年龄维），已作用到每区。 */
    val globalStep: Int,
    val asOf: String,
    val colors: Map<String, ZoneColor>,
) {
    init {
        require(version.isNotBlank() && asOf.isNotBlank() && baseTone.isNotBlank()) { "色值提议缺版本／日期／底色" }
        require(colors.isNotEmpty()) { "色值提议不许空" }
        require(colors.values.all { it.source == zoneSourceTag(seed, version) }) {
            "每区 source 须逐字 ${zoneSourceTag(seed, version)}"
        }
    }

    /** 稳定快照：键按字典序，逐字可复现（R2 贴两次输出用它）。 */
    fun line(): String = buildString {
        append("src=").append(zoneSourceTag(seed, version))
        append("|tone=").append(baseTone)
        append("|step=").append(globalStep)
        colors.toSortedMap().forEach { (zone, c) -> append('|').append(zone).append('=').append(c.hex) }
    }
}

/** 生成四态：整组 absent／产出／待核（左右相不一致）／拒绝。 */
internal sealed interface ZoneOutcome {
    /** 卡没有基础肤色：整组 absent，一个默认色都不编（R5）。 */
    data class Absent(val why: String) : ZoneOutcome

    data class Generated(val palette: ZonePalette) : ZoneOutcome

    /** 左右相不一致：只落「待核」，不落值（F4）。 */
    data class NeedsReview(val code: String, val why: String) : ZoneOutcome

    /** 触碰红线字段（年龄档等强签）：只留待确认，绝不自动落。 */
    data class StrongSign(val fields: List<String>, val why: String) : ZoneOutcome

    data class Refused(val code: String, val why: String) : ZoneOutcome
}

/** 三态判定，与 1202／1207 同口径：severity 越大越严。 */
internal enum class ZoneVerdict(val cn: String, val severity: Int) {
    PASS("过", 0), RED("红", 2);

    companion object {
        fun worst(a: ZoneVerdict, b: ZoneVerdict): ZoneVerdict = if (a.severity >= b.severity) a else b
    }
}

/** 一条判据结论；code 逐字固定，供夹具断言「红在哪条」。 */
internal data class ZoneFinding(val verdict: ZoneVerdict, val code: String, val why: String) {
    init {
        require(code.isNotBlank() && why.isNotBlank()) { "判据结论须带 code 与理由" }
    }

    fun line(): String = "[${verdict.cn}] $code：$why"
}

/** 落卡观察：只给判据用，不是生产对象。 */
internal data class ZoneLandObs(
    val wrote: Boolean,
    val granted: Boolean,
    val crossOk: Boolean,
    val beforeZones: Int = 0,
    val afterUndoZones: Int = 0,
    val undoRevoked: Boolean = false,
)

/** 生成授权的账本状态。一次授权只允许一次落地。 */
internal enum class ZoneGrantStatus(val wire: String) {
    GRANTED("granted"), CONSUMED("consumed"), REVOKED("revoked");

    companion object {
        fun ofWire(raw: String): ZoneGrantStatus? = entries.firstOrNull { it.wire == raw }
    }
}

/** 一条色值补丁的状态。planned 写在卡之前，保证卡里出现的值先有出处。 */
internal enum class ZonePatchStatus(val wire: String) {
    PLANNED("planned"), APPLIED("applied"), PENDING("pending"), UNDONE("undone");

    companion object {
        fun ofWire(raw: String): ZonePatchStatus? = entries.firstOrNull { it.wire == raw }
    }
}

/** 一次性授权记录。 */
internal data class ZoneGrantRow(
    val batchId: String,
    val seed: Long,
    val version: String,
    val asOf: String,
    val scope: String,
    val status: ZoneGrantStatus,
)

/** 一区补丁：before 三件原样存，撤回才还原得出「原来的 source／asOf」。 */
internal data class ZonePatchRow(
    val batchId: String,
    val zoneId: String,
    val beforeHex: String? = null,
    val beforeSource: String? = null,
    val beforeAsOf: String? = null,
    val afterHex: String? = null,
    val source: String = "",
    val status: ZonePatchStatus = ZonePatchStatus.PLANNED,
    val code: String = "",
    val note: String = "",
)

/** 一个角色的分区色值账本（与 卡.json 同目录，不进卡 schema）。 */
internal data class ZoneLedger(
    val work: String,
    val roleId: String,
    val grants: List<ZoneGrantRow> = emptyList(),
    val patches: List<ZonePatchRow> = emptyList(),
) {
    fun grant(batchId: String): ZoneGrantRow? = grants.firstOrNull { it.batchId == batchId }

    fun applied(batchId: String): List<ZonePatchRow> =
        patches.filter { it.batchId == batchId && it.status == ZonePatchStatus.APPLIED }

    fun live(batchId: String): List<ZonePatchRow> =
        patches.filter { it.batchId == batchId && it.status != ZonePatchStatus.UNDONE }
}

/** 授权结果。 */
internal sealed interface ZoneAuthResult {
    data class Granted(val token: String, val again: Boolean) : ZoneAuthResult

    data class Refused(val code: String, val why: String) : ZoneAuthResult
}

/** 落卡结果。 */
internal sealed interface ZoneLandResult {
    val code: String

    data class Absent(val why: String) : ZoneLandResult {
        override val code: String get() = "ZONE-ABSENT"
    }

    data class Written(
        val batchId: String,
        val rel: String,
        val revision: Int,
        val palette: ZonePalette,
        /** 空串＝账本回执也写成了；非空＝卡已落但回执没写成（计划条仍在，可撤回）。 */
        val note: String = "",
    ) : ZoneLandResult {
        override val code: String get() = "ZONE-WRITTEN"
    }

    data class NeedsReview(override val code: String, val why: String) : ZoneLandResult

    data class StrongSign(val fields: List<String>, val why: String) : ZoneLandResult {
        override val code: String get() = "ZONE-STRONG-SIGN"
    }

    data class Refused(override val code: String, val why: String) : ZoneLandResult
}

/** 一键撤回结果。 */
internal sealed interface ZoneUndoResult {
    data class Done(val hint: String, val cleared: List<String>, val revoked: Int) : ZoneUndoResult

    data class Refused(val code: String, val why: String) : ZoneUndoResult
}
