// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十六批 · 物理档位层：只给档，不建模、不积分、不解释病因。
// 四类维度：惯性（重力惯性）／形变（硬质介质形变）／支撑（力学支撑）／形态（弯曲扭转）。
// 质量档只读 727 的 MassTier；体积档只读 924 的 volumeTier 投影端口，本包一个都不重算。
package com.example.zhengdao.baopu.state.physics

internal const val PHYSICS_SOURCE: String = "956"
internal const val PHYSICS_AS_OF: String = "2026-11-28"

/** 四类档位族。族是账本口径：一族一张表，跨族不混档。 */
internal enum class PhysicsFamily(val label: String) {
    INERTIA("惯性"),
    DEFORM("形变"),
    LOAD("支撑"),
    FORM("形态"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 维度的身份：属于哪一族、对外叫什么。 */
internal interface PhysicsDim {
    val family: PhysicsFamily
    val label: String
}

/** 档位的身份：档序、档名、所属族。表驱动只认这三件。 */
internal interface PhysicsGrade {
    val level: Int
    val label: String
    val family: PhysicsFamily
}

/** 五个维度，归四个族（弯曲与扭转同属形态族）。 */
internal enum class PhysicsDimId(
    override val family: PhysicsFamily,
    override val label: String,
) : PhysicsDim {
    INERTIA_TIER(PhysicsFamily.INERTIA, "重力惯性"),
    DEFORM_TIER(PhysicsFamily.DEFORM, "接触形变"),
    LOAD_PATH(PhysicsFamily.LOAD, "力学支撑"),
    CURVATURE(PhysicsFamily.FORM, "弯曲"),
    TORSION(PhysicsFamily.FORM, "扭转"),
    ;
}

/** 惯性档 0–2：低／中／高。由既有质量档与体积档查表得到，本包不做任何求值。 */
internal enum class InertiaTier(
    override val level: Int,
    override val label: String,
) : PhysicsGrade {
    LOW(0, "低"), MEDIUM(1, "中"), HIGH(2, "高"),
    ;

    override val family: PhysicsFamily get() = PhysicsFamily.INERTIA

    companion object {
        const val COUNT: Int = 3

        fun of(level: Int): InertiaTier = entries.first { it.level == level }
    }
}

/** 形变档 0–3：不形变／轻压／明显压扁／延展。只写看得到的形态，不写成伤。 */
internal enum class DeformTier(
    override val level: Int,
    override val label: String,
) : PhysicsGrade {
    NONE(0, "不形变"), LIGHT(1, "轻压"), CLEAR(2, "明显压扁"), STRETCH(3, "延展"),
    ;

    override val family: PhysicsFamily get() = PhysicsFamily.DEFORM

    companion object {
        const val COUNT: Int = 4

        fun of(level: Int): DeformTier = entries.first { it.level == level }
    }
}

/** 支撑档 0–2：无支撑／单点／面支撑。依据体位，由装配层给档，本包不推姿态。 */
internal enum class LoadPath(
    override val level: Int,
    override val label: String,
) : PhysicsGrade {
    NONE(0, "无支撑"), POINT(1, "单点"), AREA(2, "面支撑"),
    ;

    override val family: PhysicsFamily get() = PhysicsFamily.LOAD

    companion object {
        const val COUNT: Int = 3

        fun of(level: Int): LoadPath = entries.first { it.level == level }
    }
}

/** 弯曲档 0–3：只记形态，不记来由。 */
internal enum class CurvatureTier(
    override val level: Int,
    override val label: String,
) : PhysicsGrade {
    STRAIGHT(0, "直"), SLIGHT(1, "轻弯"), CLEAR(2, "明显弯"), FOLD(3, "折回"),
    ;

    override val family: PhysicsFamily get() = PhysicsFamily.FORM

    companion object {
        const val COUNT: Int = 4

        fun of(level: Int): CurvatureTier = entries.first { it.level == level }
    }
}

/** 扭转档 0–3：只记形态，不记来由。 */
internal enum class TorsionTier(
    override val level: Int,
    override val label: String,
) : PhysicsGrade {
    NONE(0, "不扭"), SLIGHT(1, "轻扭"), CLEAR(2, "明显扭"), TWIST(3, "拧转"),
    ;

    override val family: PhysicsFamily get() = PhysicsFamily.FORM

    companion object {
        const val COUNT: Int = 4

        fun of(level: Int): TorsionTier = entries.first { it.level == level }
    }
}

/**
 * 924 volumeTier 的只读投影：只有档序与档名。
 *
 * 本包不造体积档、不求体积值。924 落地后由装配层把它的档位映进来；
 * 未落地时由测试夹具给一个固定档，绝不在这里推算。
 */
internal interface VolumePort {
    val level: Int
    val label: String
}
