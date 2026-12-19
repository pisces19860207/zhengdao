// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零二十二批 · 射精前兆三征 · 读数层。
//
// 三征各自独立三值（存在／未见／未知）：
//   · 呼吸：BreathSign（存在带略促／乱／断续档；未见带匀档；未知不带档）；
//   · 肌肉绷：TensionSign 按腹／臀／腿／手四区各记一档（不许一档代表全身）；
//   · 渗液：SeepSign（存在带微／明显／多档；未见带无档；未知不带档）。
// 未知＝没描述：fromRaw(null) 只能得到未知，绝不落成「未见」。
//
// 流精 oozeEvent 是独立轴，不在 signs 三征里：流精发生不等于有前兆。
// 呼吸档与 730 节拍口径对齐（BreathCadence730）。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 呼吸征读数：三值＋呼吸档（未见对应匀档；未知不带档）。 */
internal data class BreathSign(val value: SignValue, val tier: BreathTier?) {
    init {
        when (value) {
            SignValue.PRESENT -> require(tier != null && tier != BreathTier.EVEN) {
                "呼吸=存在必须带略促／乱／断续档"
            }
            SignValue.NOT_SEEN -> require(tier == BreathTier.EVEN) {
                "呼吸=未见对应匀档"
            }
            SignValue.UNKNOWN -> require(tier == null) {
                "呼吸=未知不带档：没描述不许编档"
            }
        }
    }

    fun cell(): String = when (value) {
        SignValue.UNKNOWN -> value.label
        else -> value.label + "（" + tier!!.label + "）"
    }

    companion object {
        /** null（没描述）→未知；匀→未见；略促／乱／断续→存在。 */
        fun fromRaw(tier: BreathTier?): BreathSign = when (tier) {
            null -> BreathSign(SignValue.UNKNOWN, null)
            BreathTier.EVEN -> BreathSign(SignValue.NOT_SEEN, BreathTier.EVEN)
            else -> BreathSign(SignValue.PRESENT, tier)
        }
    }
}

/**
 * 肌肉绷读数：按腹／臀／腿／手四区各记一档。
 * 类型上没有「全身一档」的字段；每区缺描述＝该区未知。
 */
internal data class TensionSign(private val byZone: Map<TensionZone, TensionTier?>) {
    /** 已给档的分区（保持腹→臀→腿→手顺序）。 */
    val described: Map<TensionZone, TensionTier> =
        TensionZone.entries.mapNotNull { zone -> byZone[zone]?.let { zone to it } }.toMap()

    /**
     * 三值由分区推出（三值语义修复 1422）：
     *   有任一已描述区不是松 → 存在；
     *   四个区全部明确为松 → 未见；
     *   否则（含任一区缺描述／全缺描述）→ 未知，绝不把局部未知压成未见。
     */
    val value: SignValue = when {
        described.values.any { it != TensionTier.LOOSE } -> SignValue.PRESENT
        described.size == TensionZone.COUNT && described.values.all { it == TensionTier.LOOSE } ->
            SignValue.NOT_SEEN
        else -> SignValue.UNKNOWN
    }

    fun tierOf(zone: TensionZone): TensionTier? = byZone[zone]

    /** 四区逐格（缺描述的区显式写未知，不借别区顶）。 */
    fun cells(): List<String> = TensionZone.entries.map { zone ->
        zone.label + "=" + (byZone[zone]?.label ?: SignValue.UNKNOWN.label)
    }

    fun cell(): String =
        if (value == SignValue.UNKNOWN) value.label
        else value.label + "（" + cells().joinToString("／") + "）"

    companion object {
        const val MIN_ZONES: Int = TensionZone.MIN_ZONES

        /** 生产入口：空集→未知；有描述时至少三区各一档，否则拒绝（不许一档代表全身）。 */
        fun fromRaw(zones: Map<TensionZone, TensionTier?>): TensionSign {
            val describedCount = zones.count { it.value != null }
            require(describedCount == 0 || describedCount >= MIN_ZONES) {
                "肌肉绷必须分区（腹／臀／腿／手）至少三区各一档：不许一档代表全身"
            }
            return TensionSign(zones)
        }

        fun of(
            abdomen: TensionTier?,
            glutes: TensionTier?,
            leg: TensionTier?,
            hand: TensionTier?,
        ): TensionSign = fromRaw(
            mapOf(
                TensionZone.ABDOMEN to abdomen,
                TensionZone.GLUTES to glutes,
                TensionZone.LEG to leg,
                TensionZone.HAND to hand,
            ),
        )
    }
}

/** 渗液征读数：三值＋渗液量档（未见对应无档；未知不带档）。 */
internal data class SeepSign(val value: SignValue, val tier: SeepTier?) {
    init {
        when (value) {
            SignValue.PRESENT -> require(tier != null && tier != SeepTier.NONE) {
                "渗液=存在必须带微／明显／多档"
            }
            SignValue.NOT_SEEN -> require(tier == SeepTier.NONE) {
                "渗液=未见对应无档"
            }
            SignValue.UNKNOWN -> require(tier == null) {
                "渗液=未知不带档：没描述不许编档"
            }
        }
    }

    fun cell(): String = when (value) {
        SignValue.UNKNOWN -> value.label
        else -> value.label + "（" + tier!!.label + "）"
    }

    companion object {
        /** null（没描述）→未知；无→未见；微／明显／多→存在。 */
        fun fromRaw(tier: SeepTier?): SeepSign = when (tier) {
            null -> SeepSign(SignValue.UNKNOWN, null)
            SeepTier.NONE -> SeepSign(SignValue.NOT_SEEN, SeepTier.NONE)
            else -> SeepSign(SignValue.PRESENT, tier)
        }
    }
}

/** signs 栏：三征各自独立成字段，绝不合并成一个「前兆」值。 */
internal data class PremonitionSigns(
    val breath: BreathSign,
    val tension: TensionSign,
    val seep: SeepSign,
) {
    fun values(): List<SignValue> = listOf(breath.value, tension.value, seep.value)

    fun anyPresent(): Boolean = values().any { it == SignValue.PRESENT }

    fun hasUnknown(): Boolean = values().any { it == SignValue.UNKNOWN }

    /**
     * 三值语义修复 1422：只有三征全部明确为「未见」才叫 allNotPresent。
     * 旧写法 `!anyPresent()` 会把全未知／部分未知误判成「全无」，违反 1022 的 P1'。
     */
    fun allNotPresent(): Boolean = values().all { it == SignValue.NOT_SEEN }

    /** 内部标签（用于与 868 四维对表，不出门）。 */
    fun keys(): List<String> = KEYS

    fun line(): String =
        "呼吸=" + breath.cell() + "｜肌肉绷=" + tension.cell() + "｜渗液=" + seep.cell()

    companion object {
        const val KEY_BREATH = "呼吸"
        const val KEY_TENSION = "肌肉绷"
        const val KEY_SEEP = "渗液"
        val KEYS: List<String> = listOf(KEY_BREATH, KEY_TENSION, KEY_SEEP)
    }
}

/**
 * 流精事件：独立轴 oozeEvent。
 * 发生必须给场景（疲软／睡眠／轻刺激／压迫）；不发生不得挂场景。
 */
internal data class OozeEvent(val occurred: Boolean, val scene: OozeScene? = null) {
    init {
        require(!occurred || scene != null) {
            "流精发生必须给场景（疲软／睡眠／轻刺激／压迫）"
        }
        require(occurred || scene == null) { "未发生流精不得挂场景" }
    }

    fun cell(): String = if (occurred) "流精=有（" + scene!!.label + "）" else "流精=无"

    companion object {
        val ABSENT: OozeEvent = OozeEvent(false, null)

        fun occurred(scene: OozeScene): OozeEvent = OozeEvent(true, scene)
    }
}

/**
 * 前兆读数：类型＋signs（三征三值）＋oozeEvent（独立轴）。
 * 「未知」原样保留，不并进「未见」。
 */
internal data class PremonitionReading(
    val type: EjaculationType,
    val signs: PremonitionSigns,
    val oozeEvent: OozeEvent = OozeEvent.ABSENT,
) {
    /** 第一栏 signs：类型＋三征各自三值＋流精独立轴。 */
    fun signsColumn(): String =
        PremonitionSheet.SIGNS + "｜类型=" + type.label + "｜" + signs.line() + "｜" + oozeEvent.cell()

    /** 第二栏 inference：能推什么／不能推什么，人话一句。两条不可推断写死。 */
    fun inference(): String {
        val parts = mutableListOf<String>()
        // 三值语义修复 1422：只有三征全部明确「未见」且无未知时，才写「可射但无前兆」。
        // 有未知项时绝不写这类把未知当没有的话（R3）。
        val nonePresent = signs.allNotPresent() && !signs.hasUnknown()
        if (nonePresent) {
            when (type) {
                EjaculationType.CONSCIOUS -> parts += "清醒渐近也可以三征全无（个体差异）"
                else -> parts += "可射但无前兆（" + type.label + "）"
            }
        }
        if (oozeEvent.occurred) {
            parts += "流精是独立溢出，不等于前兆也不推出即将射"
        }
        parts += "有前兆只表示可能临近，不等于即将射"
        parts += "未见前兆也不等于不会射"
        if (signs.hasUnknown()) {
            parts += "未知项仍是未知，不当作没有"
        }
        return parts.joinToString("；")
    }

    fun inferenceColumn(): String = PremonitionSheet.INFERENCE + "｜" + inference()

    /** 两栏输出（signs 一行＋inference 一行）。 */
    fun line(): String = signsColumn() + "\n" + inferenceColumn()

    /** 唯一出口：先过 805 三道闸与本包自有闸，再出门。 */
    fun render(): String {
        val text = line()
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        PremonitionGuard.rejectAll(text)
        return text
    }

    companion object {
        /**
         * 生产入口：三征描述可为 null／空集（没描述）→ 对应征象落「未知」，绝不落「未见」。
         */
        fun fromRaw(
            type: EjaculationType,
            breathTier: BreathTier?,
            tensionZones: Map<TensionZone, TensionTier?> = emptyMap(),
            seepTier: SeepTier?,
            oozeEvent: OozeEvent = OozeEvent.ABSENT,
        ): PremonitionReading = PremonitionReading(
            type = type,
            signs = PremonitionSigns(
                breath = BreathSign.fromRaw(breathTier),
                tension = TensionSign.fromRaw(tensionZones),
                seep = SeepSign.fromRaw(seepTier),
            ),
            oozeEvent = oozeEvent,
        )
    }
}