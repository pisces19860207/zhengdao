// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单-2026-11-19-第七百四十八批《受伤事件分类与后果映射》§一、§二、
// 2026-11-19 追加（术语层/输出层分开、撕裂裂伤与疼痛性质、观察档口径）、
// 2026-11-23 追加（日常动作豁免）、2026-11-24 追加（玩闹不豁免、耐受与恢复档）。
//
// 这里只放机制、部位、强度、观察与疼痛的枚举口径：只描述看得见的现象与机制档，
// 不写病名、不写处置建议，也不做任何概率预测。
package com.example.zhengdao.baopu.state.injury

/** 748 口径来源。术语层可查医学词，但本文件与输出层只出现机制名与现象词。 */
internal const val INJURY_EVENT_SOURCE =
    "派工单-2026-11-19-第七百四十八批 §一–§四＋2026-11-19/23/24 追加"
internal const val INJURY_EVENT_AS_OF = "2026-11-24"

/** 机制闭集：原六类＋2026-11-19 追加第七类（撕裂/裂伤）。 */
internal enum class InjuryMechanism(val label: String, val signature: String) {
    BLUNT("钝击", "肿"),
    COMPRESSION("挤压", "压扁"),
    TORSION_TRACTION("扭转·牵拉", "歪斜"),
    FRICTION_ABRASION("摩擦·擦伤", "发热"),
    THERMAL("热（烫/冻）", "发烫"),
    CHEMICAL("化学刺激", "刺痒"),
    LACERATION("撕裂/裂伤", "线状破口"),
    ;

    val source: String get() = INJURY_EVENT_SOURCE
    val asOf: String get() = INJURY_EVENT_AS_OF

    companion object {
        const val COUNT = 7
    }
}

/** 13 区：逐字对齐 docs/facts/anatomy-zones.json（731/669 共用单一真源）。 */
internal enum class InjuryZone(val zoneId: String, val label: String) {
    RADIX("radix", "根部"),
    SHAFT("shaft", "柱身"),
    RAPHE("raphe", "阴茎缝"),
    GLANS("glans", "龟头"),
    CORONA("corona", "龟头冠"),
    SULCUS("sulcus", "冠状沟"),
    FRENULUM("frenulum", "系带"),
    MEATUS("meatus", "尿道口"),
    PREPUCE("prepuce", "包皮"),
    SCROTUM("scrotum", "阴囊"),
    TESTIS("testis", "睾丸"),
    CORD("cord", "精索"),
    MONS("mons", "耻骨区"),
    ;

    val source: String get() = INJURY_EVENT_SOURCE
    val asOf: String get() = INJURY_EVENT_AS_OF

    companion object {
        const val COUNT = 13

        fun ofId(id: String): InjuryZone = entries.first { it.zoneId == id }
    }
}

/** 远近：浅／深。表基线按浅层取值；深在结构只把长期痕迹升一档。 */
internal enum class DepthTier(val label: String) {
    SHALLOW("浅"),
    DEEP("深"),
}

/** 映射表强度轴 3 档：轻／中／重（与 727 冲击档 0–4 的换算见 [InjuryLink]）。 */
internal enum class InjuryIntensity(val level: Int, val label: String) {
    LIGHT(0, "轻"),
    MEDIUM(1, "中"),
    HEAVY(2, "重"),
    ;

    companion object {
        const val COUNT = 3

        fun of(level: Int): InjuryIntensity = entries.first { it.level == level }
    }
}

/** 观察档 4 档（不用任何「度」式分级词）：无／可见痕迹／明显肿起或破口／活动受限。 */
internal enum class ObservationTier(val level: Int, val label: String) {
    NONE(0, "无"),
    VISIBLE_TRACE(1, "可见痕迹"),
    MARKED(2, "明显肿起或破口"),
    MOTION_LIMITED(3, "活动受限"),
    ;

    companion object {
        const val COUNT = 4

        /** 由五项观察子档推出唯一观察档；只查现象，不判严重程度。 */
        fun derive(
            color: Int,
            swell: Int,
            shape: Int,
            motionLimit: Int,
            touchSensitive: Int,
            openWound: Boolean,
        ): ObservationTier = when {
            motionLimit >= 3 -> MOTION_LIMITED
            swell >= 2 || shape >= 2 || openWound -> MARKED
            color >= 1 || swell >= 1 || shape >= 1 || motionLimit >= 1 || touchSensitive >= 1 -> VISIBLE_TRACE
            else -> NONE
        }
    }
}

/** 长期痕迹只允许三值：无／未知／有（序 0<1<2，便于单调断言）；不给概率。 */
internal enum class LongTermTrace(val order: Int, val label: String) {
    NO(0, "无"),
    UNKNOWN(1, "未知"),
    YES(2, "有"),
    ;

    /** 深一档：无→未知→有（封顶在有）。 */
    fun deeper(): LongTermTrace = entries.first { it.order == (order + 1).coerceAtMost(YES.order) }

    companion object {
        const val COUNT = 3

        fun of(order: Int): LongTermTrace = entries.first { it.order == order }
    }
}

/** 疼痛性质 6 类（与强度正交）：刺痛／钝痛／灼痛／胀痛／放射／抽痛。 */
internal enum class PainNature(val label: String) {
    SHARP("刺痛"),
    DULL("钝痛"),
    BURNING("灼痛"),
    SWELLING("胀痛"),
    RADIATING("放射"),
    THROBBING("抽痛"),
    ;

    companion object {
        const val COUNT = 6
    }
}

/** 疼痛强度 4 档（与性质分开记）：无／提示／持续／影响动作。 */
internal enum class PainIntensity(val level: Int, val label: String) {
    NONE(0, "无"),
    HINT(1, "提示"),
    STEADY(2, "持续"),
    AFFECT_MOTION(3, "影响动作"),
    ;

    companion object {
        const val COUNT = 4

        fun of(level: Int): PainIntensity = entries.first { it.level == level.coerceIn(0, AFFECT_MOTION.level) }
    }
}

/** 强度 × 性质 → 写法；六种性质与四档强度两两组合都有确定说法。 */
internal object PainWording {
    fun phrase(nature: PainNature, intensity: PainIntensity): String = when (intensity) {
        PainIntensity.NONE -> "没听他说不舒服"
        PainIntensity.HINT -> "一碰才说${nature.label}"
        PainIntensity.STEADY -> "不动也说${nature.label}"
        PainIntensity.AFFECT_MOTION -> "${nature.label}，动作慢下来"
    }
}
