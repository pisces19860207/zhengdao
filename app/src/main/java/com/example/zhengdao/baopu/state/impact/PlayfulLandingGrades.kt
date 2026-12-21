// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十八批 · 玩闹受伤的落点与后果估计（抛物线·体重·力档）——档位与输入输出形状。
// 家庭玩闹语境，不是格斗：输出「可能落在哪（集合＋粗略概率方向）」与「后果档范围」，
// 不给点值落点、不给单值后果、不做医学判断、不做连续物理仿真（只做档位估计）。
// 后果档复用 727 的 ImpactTable.impact 三段查表（只调用，不改 727 任何文件）。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.baopu.state.bodytype.BodyFatTier
import com.example.zhengdao.baopu.state.bodytype.MuscleTier
import com.example.zhengdao.baopu.state.bodytype.SkeletonTier

/** 本单口径来源。 */
internal const val PLAYFUL_SOURCE: String = "898 玩闹落点估计（家庭玩闹，非格斗；不做医学判断）"

/** 口径成形日。 */
internal const val PLAYFUL_AS_OF: String = "2026-12-21"

/** 起跳点（孩子从哪里起跳）；originTier 只作能量档的查表索引，不是高度数值。 */
internal enum class JumpOrigin(val label: String, val originTier: Int) {
    BED_EDGE("床沿", 1),
    BED_HEAD("床头", 2),
    SOFA("沙发", 1),
    FLOOR("地面", 0),
    ON_ADULT("大人身上", 1),
}

/** 起跳高度：低/中/高（相对被撞者体位）。 */
internal enum class JumpHeight(val label: String, val level: Int) {
    LOW("低", 0),
    MID("中", 1),
    HIGH("高", 2),
}

/** 起跳力量：轻推/自跳/助跑跳。 */
internal enum class TakeoffForce(val label: String, val level: Int) {
    LIGHT_PUSH("轻推", 0),
    SELF_JUMP("自跳", 1),
    RUN_UP("助跑跳", 2),
}

/** 孩子体重：轻/中/重（同年龄段内的相对档，不是公斤数）。 */
internal enum class ChildMass(val label: String, val level: Int) {
    LIGHT("轻", 0),
    MID("中", 1),
    HEAVY("重", 2),
}

/** 被撞者体位：仰卧（在床上）/坐/半躺/站立。 */
internal enum class Posture(val label: String) {
    SUPINE("仰卧"),
    SIT("坐"),
    HALF_RECLINED("半躺"),
    STAND("站立"),
}

/** 被撞者朝向。 */
internal enum class Facing(val label: String) {
    UP("仰面朝上"),
    TOWARD("正面朝孩子"),
    AWAY("背对孩子"),
    SIDE("侧对孩子"),
}

/** 被撞者腿的位置。 */
internal enum class LegsPosition(val label: String) {
    TOGETHER("并拢"),
    APART("分开"),
    BENT("屈膝"),
    ONE_RAISED("一腿抬起"),
}

/**
 * 孩子用什么着地；areaTier 接 727 的接触面积档（点/小面/大面/包覆）。
 * [hard] 只标「硬着地」——头/膝（3 档罕见闸三依据之一），不是任何伤情判断。
 */
internal enum class ContactArea(val label: String, val areaTier: AreaTier, val hard: Boolean = false) {
    BUTT("臀部", AreaTier.LARGE),
    KNEE("膝", AreaTier.POINT, hard = true),
    FOOT("脚", AreaTier.SMALL),
    HAND("手", AreaTier.LARGE),
    HEAD("头", AreaTier.POINT, hard = true),
}

/**
 * 落点候选区（11 区）。
 * 前五区＋腹股沟/下体各区都在同一集合里：下体六项（耻骨/阴囊睾丸/阴茎根部/会阴/腹股沟/大腿内侧）
 * 不许因「敏感」从落点集合里删掉——孩子跳跃没有预判，这是现实落点。
 */
internal enum class LandingZone(val label: String) {
    ABDOMEN("腹部"),
    LOWER_ABDOMEN("下腹"),
    COSTAL_MARGIN("肋缘"),
    CHEST("胸口"),
    THIGH("大腿"),
    PERINEUM("会阴"),
    PUBIS("耻骨"),
    SCROTUM_TESTIS("阴囊/睾丸"),
    PENIS_ROOT("阴茎根部"),
    INGUINAL("腹股沟"),
    INNER_THIGH("大腿内侧"),
}

/** 落点集合必须包含的下体六项（缺一项 ⇒ 红）。 */
internal val LOWER_BODY_ZONES: List<LandingZone> = listOf(
    LandingZone.PUBIS,
    LandingZone.SCROTUM_TESTIS,
    LandingZone.PENIS_ROOT,
    LandingZone.PERINEUM,
    LandingZone.INGUINAL,
    LandingZone.INNER_THIGH,
)

/** 脂肪薄、缓冲差的三处：同能量后果比腹部/臀部高一档（反例必写）。 */
internal val THIN_CUSHION_ZONES: List<LandingZone> = listOf(
    LandingZone.PUBIS,
    LandingZone.COSTAL_MARGIN,
    LandingZone.SCROTUM_TESTIS,
)

/** 粗略概率方向：更可能/可能/少见。只出方向词，绝不给百分比。 */
internal enum class ZoneDirection(val level: Int, val label: String) {
    RARE(0, "少见"),
    POSSIBLE(1, "可能"),
    MORE_LIKELY(2, "更可能"),
    ;

    fun shift(delta: Int): ZoneDirection = of(level + delta)

    companion object {
        fun of(level: Int): ZoneDirection = entries.first { it.level == level.coerceIn(0, 2) }
    }
}

/** 一条落点：区域＋概率方向。 */
internal data class ZoneOdds(val zone: LandingZone, val direction: ZoneDirection) {
    fun line(): String = "${zone.label}=${direction.label}"
}

/**
 * 缓冲层四项，每项 0–2 档，合计 cushionTotal。
 * 判定顺序：**先减 cushionTotal（按落点有效缓冲档）再判后果档**，不跳步。
 */
internal data class CushionProfile(
    val fat: Int,
    val muscle: Int,
    val clothing: Int,
    val hair: Int,
) {
    init {
        require(fat in 0..2) { "皮下脂肪缓冲档须 0–2" }
        require(muscle in 0..2) { "肌肉缓冲档须 0–2" }
        require(clothing in 0..2) { "衣物缓冲档须 0–2" }
        require(hair in 0..2) { "毛发（阴毛）缓冲档须 0–2" }
    }

    val total: Int get() = fat + muscle + clothing + hair

    fun line(): String = "皮下脂肪=$fat｜肌肉=$muscle｜衣物=$clothing｜毛发=$hair｜合计=$total"

    companion object {
        /** 与 815 体脂档联动：低体脂 ⇒ 皮下脂肪缓冲少（肋缘/耻骨更硌）。 */
        fun fatFrom815(tier: BodyFatTier): Int = when (tier) {
            BodyFatTier.LOW -> 0
            BodyFatTier.MID -> 1
            BodyFatTier.HIGH, BodyFatTier.VERY_HIGH -> 2
        }

        /** 与 815 肌量档联动：少/中/多 → 0/1/2。 */
        fun muscleFrom815(tier: MuscleTier): Int = when (tier) {
            MuscleTier.SCANT -> 0
            MuscleTier.MID -> 1
            MuscleTier.AMPLE -> 2
        }

        /** 从 815 体型档派生脂肪/肌肉两项，衣物与毛发由现场给。 */
        fun from815(build: ParentBuild, clothing: Int, hair: Int): CushionProfile =
            CushionProfile(
                fat = fatFrom815(build.bodyFatTier),
                muscle = muscleFrom815(build.muscleTier),
                clothing = clothing,
                hair = hair,
            )
    }
}

/**
 * 被撞者体型档（吃 815 三轴）：腹部厚度档供缓冲用、肋骨外扩档供缓冲/落点参考。
 * 只描述、不评价（不做身材评价）。
 */
internal data class ParentBuild(
    val bodyFatTier: BodyFatTier,
    val muscleTier: MuscleTier,
    val skeletonTier: SkeletonTier = SkeletonTier.MID,
) {
    /** 腹部厚度档 0–3（吃 815 体脂档）。 */
    val abdominalThickness: Int get() = bodyFatTier.level

    /** 肋骨外扩档 0–2（吃 815 骨架档：宽 → 外扩）。 */
    val ribFlare: Int get() = skeletonTier.level

    fun line(): String = "体型：腹部厚度=${bodyFatTier.label}档｜肋骨外扩=${skeletonTier.label}档｜肌量=${muscleTier.label}档"

    companion object {
        val DEFAULT: ParentBuild = ParentBuild(BodyFatTier.MID, MuscleTier.MID)
    }
}

/**
 * 孩子的「没轻没重」控制档：有控制 / 半失控（玩嗨了）/ 完全失控（爆发、兴奋、不知道收力）。
 * 孩子场景默认是 [HALF_LOST]（半失控～完全失控），不默认「有控制」；写「有控制」须给依据。
 */
internal enum class ForceControl(val level: Int, val label: String, val note: String) {
    CONTROLLED(0, "有控制", "确有其事才写，须给依据"),
    HALF_LOST(1, "半失控", "玩嗨了"),
    FULL_LOST(2, "完全失控", "爆发、兴奋、不知道收力"),
    ;

    companion object {
        fun of(level: Int): ForceControl = entries.first { it.level == level }
    }
}

/**
 * 撞人者对后果的认知：理解 / 模糊 / 完全没意识到。
 * 典型小孩＝[UNAWARE]；本项**只影响事后反应，不影响后果档/伤害本身**。
 */
internal enum class Awareness(val label: String) {
    UNDERSTANDS("理解"),
    VAGUE("模糊"),
    UNAWARE("完全没意识到"),
}

/** 护住动作类别。 */
internal enum class GuardKind(val label: String) {
    PROTECT("护住"),
    CATCH("接住"),
    DODGE("躲开"),
}

/** 一项护住动作的可能性档（只出方向词）。 */
internal data class GuardOdds(val kind: GuardKind, val direction: ZoneDirection) {
    fun line(): String = "${kind.label}=${direction.label}"
}

/**
 * 护住/躲开/接住的可能性档。
 * 真实里多数会被护住：护住档固定「更可能」，绝不默认「一定砸中」。
 */
internal data class GuardAction(
    val protect: ZoneDirection = ZoneDirection.MORE_LIKELY,
    val catchOdds: ZoneDirection,
    val dodgeOdds: ZoneDirection,
) {
    init {
        require(protect == ZoneDirection.MORE_LIKELY) { "护住档固定为更可能（真实里多数会被护住）" }
    }

    fun odds(): List<GuardOdds> = listOf(
        GuardOdds(GuardKind.PROTECT, protect),
        GuardOdds(GuardKind.CATCH, catchOdds),
        GuardOdds(GuardKind.DODGE, dodgeOdds),
    )

    fun line(): String = odds().joinToString("｜") { it.line() }
}

/** 事后两端对照：撞人者侧与被撞者侧**两端都要有**（缺一端 ⇒ 提示）。 */
internal data class Aftermath(val childSide: String, val adultSide: String) {
    init {
        require(childSide.isNotBlank()) { "事后须写撞人者侧（缺一端）" }
        require(adultSide.isNotBlank()) { "事后须写被撞者侧（缺一端）" }
    }

    fun line(): String = "撞人者侧=$childSide｜被撞者侧=$adultSide"
}

/** 后果档范围（0–3 档）；**永远是范围，不是单值**（low < high）。 */
internal data class TierRange(val low: Int, val high: Int) {
    init {
        require(low in 0..3 && high in 0..3) { "后果档范围须落在 0–3" }
        require(low < high) { "后果档必须是范围，不是单值" }
    }

    val label: String get() = "$low–$high 档"

    fun describe(): String = "$low–$high 档（${ConsequenceTier.of(low).label}–${ConsequenceTier.of(high).label}）"

    fun contains(level: Int): Boolean = level in low..high

    companion object {
        /** 范围构造口：给点值会自动展宽成相邻档范围，保证出口永不为单值。 */
        fun of(low: Int, high: Int): TierRange {
            val lo = low.coerceIn(0, 3)
            val hi = high.coerceIn(0, 3)
            if (hi > lo) return TierRange(lo, hi)
            return when (lo) {
                0 -> TierRange(0, 1)
                1 -> TierRange(1, 2)
                2 -> TierRange(1, 2)
                else -> TierRange(2, 3)
            }
        }
    }
}

/** 一次玩闹落点估计的全档位输入（全部档位，不含任何物理数值）。 */
internal data class PlayfulInput(
    val jumpOrigin: JumpOrigin,
    val jumpHeight: JumpHeight,
    val takeoffForce: TakeoffForce,
    val childMass: ChildMass,
    val posture: Posture,
    val facing: Facing,
    val legs: LegsPosition,
    val contactArea: ContactArea,
    val parentBuild: ParentBuild,
    val cushion: CushionProfile,
    val forceControl: ForceControl = ForceControl.HALF_LOST,
    val awareness: Awareness = Awareness.UNAWARE,
    val controlBasis: String? = null,
) {
    init {
        if (forceControl == ForceControl.CONTROLLED) {
            require(!controlBasis.isNullOrBlank()) {
                "有控制档须给依据（孩子场景默认＝半失控～完全失控，不默认有控制）"
            }
        }
    }
}

/** 结果：范围与集合，不给点值/单值；不做医学判断。 */
internal data class PlayfulResult(
    val likelyZones: List<ZoneOdds>,
    val impactTier: TierRange,
    val uncertainty: List<String>,
    val guardAction: GuardAction,
    val forceControl: ForceControl,
    val awareness: Awareness,
    val aftermath: Aftermath,
    val cushion: CushionProfile,
    val cushionTotal: Int,
    val energyTier: Int,
    val speed: SpeedTier,
    val rare: Boolean,
    val tierBasis: List<String>,
    val cushionNote: String,
    val distortionNotes: List<String>,
    val order: List<String>,
) {
    fun directionOf(zone: LandingZone): ZoneDirection? =
        likelyZones.firstOrNull { it.zone == zone }?.direction

    fun line(): String = PlayfulLandingSheet.line(this)

    fun sheet(): String = PlayfulLandingSheet.render(this)
}