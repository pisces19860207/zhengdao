// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十批 · 白膜破裂（俗称"阴茎骨折"）判定与后果档：档位与输入形状。
// 事实层：人类阴茎没有骨；"骨折"是民间叫法，实指勃起态白膜（tunica albuginea）破裂。
// 只判"会不会破／破了有哪些现象"——不做处置、不做就医指引、不做医学分级。
// 勃起态只读 810/926 既有档（不自算硬度），力档只读 727 观察档，白膜口径对齐 775。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.baopu.state.erect.ErectionSource
import com.example.zhengdao.baopu.state.erect.FullnessTier
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.HardnessTier
import com.example.zhengdao.baopu.state.erect.ReflexEvent

/** 来源口径（进源码：判据要求"只读既有件"可被机器查到）。 */
internal const val FRACTURE_SOURCE_IDS: String = "810/926/727/775"
internal const val FRACTURE_AS_OF: String = "2026-11-25"

/**
 * 力档下限（工程假设）："中高"＝727 冲击档 level ≥ 2（明显）。
 * 引用 727 的 [ImpactTier] 观察档，不自造力的数值。
 */
internal const val MIN_FORCE_LEVEL: Int = 2

/** 侧向弯折／顶撞方向：正面压不构成破裂前置。 */
internal enum class BendDirection(val label: String, val qualifying: Boolean) {
    LATERAL_BEND("侧向弯折", true),
    IMPACT_BEND("顶撞", true),
    FRONTAL_PRESS("正面压", false),
}

/**
 * 读数出处批号：只认 810（硬度/疲软档）与 926（勃起来源）两条既有账。
 * 判据⑥ 拿「出处＝该字段对应批号」做来源证明——不再是「非空即属于 enum entries」的类型恒真。
 */
internal enum class ReadingBatch(val id: String) {
    BATCH_810("810"),
    BATCH_926("926"),
}

/**
 * 带出处的单一读数：值在封装内，[batch] 是读出它的既有账批号。
 *
 * 第一千四百三十五批收紧：主构造 **private**——调用方不能自己 new 一个 SourcedRead 冒称来源，
 * 批号不再由调用方填。生产唯一盖章路径是 [readHardness]／[readFullness]／[readReflex]：
 * 只接受 810 的 [HardnessState] / 926 的 [ReflexEvent] 生产类型，从字段读值并写死批号，
 * 调用方选不了章。[batch] 可为 null＝「只有值、没有出处」，判据⑥ 判红；
 * [forTest] 仅供判据负例夹具（friend module 可见），生产源码门禁禁止调用。
 */
internal data class SourcedRead<T : Any> private constructor(
    val value: T,
    val batch: ReadingBatch?,
) {
    companion object {
        /** 810 生产读口：从 HardnessState.tier 读硬度档并盖章。 */
        internal fun readHardness(state: HardnessState): SourcedRead<HardnessTier> =
            SourcedRead(state.tier, ReadingBatch.BATCH_810)

        /** 810 生产读口：从 HardnessState.flaccidness 读疲软档并盖章；无档则不装配。 */
        internal fun readFullness(state: HardnessState): SourcedRead<FullnessTier>? =
            state.flaccidness?.let { SourcedRead(it, ReadingBatch.BATCH_810) }

        /** 926 生产读口：从 ReflexEvent.source 读来源并盖章。 */
        internal fun readReflex(event: ReflexEvent): SourcedRead<ErectionSource> =
            SourcedRead(event.source, ReadingBatch.BATCH_926)

        /**
         * 判据负例夹具（friend module 可见）：造缺出处／伪造批号的坏样本。
         * 生产源码不得调用（源码门禁咬）；生产盖章一律走上面三个读口。
         */
        internal fun <T : Any> forTest(value: T, batch: ReadingBatch? = null): SourcedRead<T> =
            SourcedRead(value, batch)
    }
}

/**
 * 勃起见证：直接吃 810 的硬度档／疲软档与 926 的勃起来源，**自己不造硬度刻度**。
 * 每个读数都必须带出处（[SourcedRead.batch]）：810 的 [HardnessTier]/[FullnessTier]、926 的 [ErectionSource]。
 * 值在场而出处缺失/伪造 ⇒ 判据⑥ 红；整份见证一条读数都没有 ⇒ 也红（没有来源可证）。
 */
internal data class ErectionWitness(
    val hardness: SourcedRead<HardnessTier>? = null,
    val fullness: SourcedRead<FullnessTier>? = null,
    val source: SourcedRead<ErectionSource>? = null,
) {
    /** 勃起态：810 硬度档在场，或 926 给出明确勃起来源。 */
    fun isErect(): Boolean =
        hardness != null || (source != null && source.value != ErectionSource.UNSPECIFIED)

    /** 疲软态：810 记 FLACCID，且无硬度档、无勃起来源。 */
    fun isFlaccid(): Boolean =
        fullness?.value == FullnessTier.FLACCID && hardness == null && source == null

    companion object {
        /** 从 810 的 [HardnessState] 生产读数装配：走生产读口，硬度档＋疲软档的出处都盖 810。 */
        fun from810(state: HardnessState): ErectionWitness = ErectionWitness(
            hardness = SourcedRead.readHardness(state),
            fullness = SourcedRead.readFullness(state),
        )

        /** 从 926 的 [ReflexEvent] 生产事件装配：走生产读口，来源的出处盖 926。 */
        fun from926(event: ReflexEvent): ErectionWitness =
            ErectionWitness(source = SourcedRead.readReflex(event))
    }
}

/** 声响档：闷响／清脆"啪"，都不是"骨头断"那种脆。 */
internal enum class SoundMark(val label: String) {
    DULL("闷响"),
    POP("清脆「啪」"),
}

/** 疼痛观察档：只有"剧痛"一档观察词，不是伤情／疼痛等级。 */
internal enum class PainMark(val label: String) {
    SEVERE("剧痛"),
}

/** 疲软速度：数十秒内迅速疲软。 */
internal enum class DetumescenceMark(val label: String) {
    RAPID("迅速疲软（数十秒内）"),
}

/** 血肿外观：局部青紫肿胀，"茄子样"。 */
internal enum class HematomaMark(val label: String) {
    EGGPLANT("青紫肿胀（茄子样）"),
}

/** 形态：弯向对侧。 */
internal enum class CurveMark(val label: String) {
    CONTRA("弯向对侧"),
}

/** 破裂后的可写现象（全档位；只描述现象，不写处置）。 */
internal data class FractureSigns(
    val sound: SoundMark = SoundMark.POP,
    val pain: PainMark = PainMark.SEVERE,
    val detumescence: DetumescenceMark = DetumescenceMark.RAPID,
    val hematoma: HematomaMark = HematomaMark.EGGPLANT,
    val curve: CurveMark = CurveMark.CONTRA,
)

/** 判定输入：勃起见证（810/926）＋侧弯方向＋力档（727）。 */
internal data class FractureInput(
    val erection: ErectionWitness,
    val bend: BendDirection,
    val force: ImpactTier,
)

/** 判定输出：三前置结论 + 命名是否实 + 现象 + 判据 + 出口文案。 */
internal data class FractureVerdict(
    val possible: Boolean,
    val flaccid: Boolean,
    val named: Boolean,
    val signs: FractureSigns,
    val findings: List<Finding>,
    val lines: List<String>,
    val why: String,
)
