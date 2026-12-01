// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十八批 · 读数：三条驱动通道各自成一格、回落路径、两段落分段凭据。
//
// 关键结构约束（判据 D2「驱动源分开」的落点）：
// · [SexualDrive]／[ReflexDrive]／[TimeDrive] 是**三个互不通兑的类型**，各自只有一个通道名；
// · [DriveSet] 只收这三个，构造时逐字比对 [DriveChannel.ALL]——想写成"一个兴奋度"，
//   在类型上就没有位置可写；想把三条通道的数合起来，也没有任何字段可合。
//
// 判据 D3「可回落」的落点：[FallbackPath] 只有一串落点，终点站必须是 [FallStop.TERMINAL]；
// 结构上不封死（好让判据出账），但终点不落在疲软上就由 D3 判红，并写明缺的是终点。
//
// 926 的四类反射与频度：只**引用** ReflexKind／FrequencyTier 两个已有枚举（同包，零 import），
// 本文件不定义任何新的反射类别——D6 就是这么咬住的。
package com.example.zhengdao.baopu.state.erect

/** 驱动源之一：性刺激。只有刺激档与依据，没有"折算成多少兴奋"的位置。 */
internal data class SexualDrive(val tier: StimulusTier, val basis: String) {

    val channel: String get() = DriveChannel.STIMULUS

    init {
        require(basis.isNotBlank()) { "性刺激通道缺依据：三条通道每条都要有档有据" }
    }

    fun line(): String = channel + "｜" + tier.label + "｜依据：" + basis
}

/**
 * 驱动源之二：反射。四类与频度**都取 926 的**，本单只补"这一次的档"。
 *
 * [kind]／[frequency] 为 null 表示这一条通道这次没在起作用——此时必须给 [absentReason]，
 * 写成 `absent(理由)`，不许用默认档凑（缺读数要留痕，不许编）。
 */
internal data class ReflexDrive(
    val kind: ReflexKind?,
    val frequency: FrequencyTier?,
    val basis: String,
    val absentReason: String = "",
) {

    val channel: String get() = DriveChannel.REFLEX

    /** 这一次反射通道是否在起作用：两件都齐才算。 */
    val present: Boolean get() = kind != null && frequency != null

    init {
        require(basis.isNotBlank()) { "反射通道缺依据：三条通道每条都要有档有据" }
        require(present || absentReason.isNotBlank()) {
            "反射通道没有档时必须写理由（absent(reason)）：不许留空，也不许拿默认档凑"
        }
        require(!(present && absentReason.isNotBlank())) {
            "反射通道既有档又写缺档理由：两个真相"
        }
    }

    fun line(): String {
        val k = kind
        val f = frequency
        val body = if (k != null && f != null) {
            k.label + "／频度 " + f.label + "｜依据：" + basis
        } else {
            DYN_ABSENT_PREFIX + absentReason + DYN_ABSENT_SUFFIX + "｜依据：" + basis
        }
        return channel + "｜" + body
    }
}

/**
 * 驱动源之三：时间（时相）。与 926 的夜勃/晨勃指向同一现象、但记的不是同一个轴：
 * 926 记归因（哪一类反射），本单记时相通道到哪一档。归因闭集不因本单变宽。
 */
internal data class TimeDrive(
    val phase: TimePhase?,
    val basis: String,
    val absentReason: String = "",
) {

    val channel: String get() = DriveChannel.TIME

    val present: Boolean get() = phase != null

    init {
        require(basis.isNotBlank()) { "时间通道缺依据：三条通道每条都要有档有据" }
        require(present || absentReason.isNotBlank()) {
            "时间通道没有档时必须写理由（absent(reason)）：不许留空，也不许拿默认档凑"
        }
        require(!(present && absentReason.isNotBlank())) {
            "时间通道既有档又写缺档理由：两个真相"
        }
    }

    fun line(): String {
        val p = phase
        val body = if (p != null) {
            p.label + "｜依据：" + basis
        } else {
            DYN_ABSENT_PREFIX + absentReason + DYN_ABSENT_SUFFIX + "｜依据：" + basis
        }
        return channel + "｜" + body
    }
}

/**
 * 三条驱动通道的合集。**只有三个字段，且三样类型不同**——
 * 没有 `arousal`／`total`／`overall` 这类可以往里揉的格子（硬规七＋D2 的结构锁）。
 *
 * 条数与顺序**不需要运行期断言**：三个字段的类型各不相同，通道名是各类型上的常量，
 * 想在反射那一格塞性刺激，编译期就过不去。这里少一道恒真判据，多一条结构事实。
 */
internal data class DriveSet(
    val sexual: SexualDrive,
    val reflex: ReflexDrive,
    val time: TimeDrive,
) {

    fun channels(): List<String> = listOf(sexual.channel, reflex.channel, time.channel)

    fun lines(): List<String> = listOf(sexual.line(), reflex.line(), time.line())

    /** 三份依据。三条通道若抄同一段依据，等于没分开评估（D2 咬这条）。 */
    fun bases(): List<String> = listOf(sexual.basis, reflex.basis, time.basis)
}

/**
 * 回落路径：消退要走过的站，末站必须是 [FallStop.TERMINAL]（回到疲软）。
 *
 * 这里**不**在构造期把终点钉死：钉死了，判据 D3 的"终点缺失"分支就永远是死分支。
 * 结构放开一格，判据负责出账——谁写了没有终点的路径，D3 点名。
 */
internal data class FallbackPath(val stops: List<FallStop>) {

    init {
        require(stops.isNotEmpty()) { "回落路径不能是空的：消退必须有路可走（否则就是没有回落）" }
    }

    /** 能不能回到疲软：末站是终点站才算。 */
    val terminalReachable: Boolean get() = stops.lastOrNull() == FallStop.TERMINAL

    val size: Int get() = stops.size

    fun line(): String = "回落｜" + stops.joinToString("→") { it.label }
}

/**
 * 两段落的分段凭据：**第一段何时算结束**。
 * 凭据只能取 [StageEndEvidence] 三档之一（退一档／停住／驱动撤除不回升）——
 * 都是看得见的事件，不是时长，也不是"凭感觉"。
 */
internal data class TwoStageBreak(val firstStageEnd: StageEndEvidence) {

    fun line(): String = "分段｜第一段结束＝" + firstStageEnd.label + "｜依据：" + firstStageEnd.basis
}
