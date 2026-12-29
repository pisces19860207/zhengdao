// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单-2026-11-19-第七百四十八批 §一、§二、§三判据①–③。
//
// 机制 7 类 × 部位 13 区 × 强度 3 档 = 273 格，全表逐格钉死、可按三键查表。
// 每格只给观察子档、恢复档、长期痕迹三值与可写现象词；没有病名、没有处置、没有概率。
package com.example.zhengdao.baopu.state.injury

/** 单格向量：色变 0–3／肿起 0–3／形态 0–2／活动受限 0–3／触碰敏感 0–3／恢复档 1–3／痕迹 0–2。 */
internal data class CellVector(
    val color: Int,
    val swell: Int,
    val shape: Int,
    val motionLimit: Int,
    val touchSensitive: Int,
    val recoveryLevel: Int,
    val traceOrder: Int,
)

/** 同一机制×区的三档强度向量（轻／中／重）。 */
internal data class ZoneProfile(val light: CellVector, val medium: CellVector, val heavy: CellVector) {
    fun at(level: Int): CellVector = when (level) {
        0 -> light
        1 -> medium
        else -> heavy
    }
}

/** 表的一格。 */
internal data class InjuryCell(
    val mechanism: InjuryMechanism,
    val zone: InjuryZone,
    val intensity: InjuryIntensity,
    val color: Int,
    val swell: Int,
    val shape: Int,
    val motionLimit: Int,
    val touchSensitive: Int,
    val recovery: RecoveryGrade,
    val trace: LongTermTrace,
    val painNature: PainNature,
    val painIntensity: PainIntensity,
    val words: List<String>,
) {
    /** 去掉强度/机制/部位后的后果向量，用于「睾丸 vs 阴囊」「深浅/能力」比较。 */
    fun consequences(): List<Int> = listOf(
        color, swell, shape, motionLimit, touchSensitive, recovery.level, trace.order,
    )
}

private fun v(
    color: Int,
    swell: Int,
    shape: Int,
    motionLimit: Int,
    touchSensitive: Int,
    recoveryLevel: Int,
    traceOrder: Int,
): CellVector = CellVector(color, swell, shape, motionLimit, touchSensitive, recoveryLevel, traceOrder)

private fun p(light: CellVector, medium: CellVector, heavy: CellVector): ZoneProfile =
    ZoneProfile(light, medium, heavy)

/** 7 机制 × 13 区基线表；区内三档只升不降（判据①单调，测试逐格断言）。 */
private val PROFILES: Map<InjuryMechanism, Map<InjuryZone, ZoneProfile>> = mapOf(
    InjuryMechanism.BLUNT to mapOf(
        InjuryZone.RADIX to p(v(1, 1, 0, 0, 1, 1, 0), v(2, 2, 0, 1, 2, 2, 1), v(3, 3, 1, 2, 3, 3, 1)),
        InjuryZone.SHAFT to p(v(1, 1, 0, 0, 1, 1, 0), v(2, 2, 1, 1, 2, 2, 1), v(3, 3, 1, 2, 3, 3, 2)),
        InjuryZone.RAPHE to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 1, 0), v(2, 2, 0, 1, 2, 2, 1)),
        InjuryZone.GLANS to p(v(2, 1, 0, 1, 2, 1, 0), v(3, 2, 1, 2, 3, 2, 1), v(3, 3, 1, 3, 3, 3, 2)),
        InjuryZone.CORONA to p(v(1, 1, 0, 0, 2, 1, 0), v(2, 2, 0, 1, 3, 2, 1), v(3, 3, 1, 2, 3, 3, 2)),
        InjuryZone.SULCUS to p(v(1, 1, 0, 0, 2, 1, 0), v(2, 2, 0, 1, 3, 2, 1), v(3, 3, 1, 2, 3, 3, 2)),
        InjuryZone.FRENULUM to p(v(2, 1, 0, 1, 2, 1, 0), v(3, 2, 1, 2, 3, 2, 1), v(3, 3, 1, 3, 3, 3, 2)),
        InjuryZone.MEATUS to p(v(1, 1, 0, 1, 2, 1, 0), v(2, 2, 0, 2, 3, 2, 1), v(3, 3, 1, 2, 3, 3, 2)),
        InjuryZone.PREPUCE to p(v(1, 1, 0, 0, 1, 1, 0), v(2, 2, 0, 1, 2, 2, 1), v(3, 3, 1, 2, 3, 3, 1)),
        InjuryZone.SCROTUM to p(v(2, 1, 0, 0, 1, 2, 0), v(3, 2, 1, 1, 2, 2, 1), v(3, 3, 1, 2, 3, 3, 1)),
        InjuryZone.TESTIS to p(v(1, 2, 1, 2, 2, 2, 1), v(2, 3, 2, 3, 3, 3, 2), v(3, 3, 2, 3, 3, 3, 2)),
        InjuryZone.CORD to p(v(1, 1, 0, 1, 2, 2, 1), v(2, 1, 1, 2, 3, 2, 1), v(2, 2, 1, 3, 3, 3, 2)),
        InjuryZone.MONS to p(v(1, 1, 0, 0, 1, 1, 0), v(2, 2, 0, 1, 2, 1, 0), v(2, 3, 0, 1, 2, 2, 0)),
    ),
    InjuryMechanism.COMPRESSION to mapOf(
        InjuryZone.RADIX to p(v(0, 1, 0, 0, 1, 1, 0), v(1, 2, 0, 1, 2, 2, 0), v(2, 3, 1, 2, 2, 2, 1)),
        InjuryZone.SHAFT to p(v(0, 1, 1, 0, 1, 1, 0), v(1, 2, 1, 1, 2, 2, 1), v(2, 3, 2, 2, 3, 2, 1)),
        InjuryZone.RAPHE to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 0, 0, 2, 1, 0), v(1, 2, 0, 1, 2, 2, 0)),
        InjuryZone.GLANS to p(v(1, 1, 0, 1, 2, 1, 0), v(2, 2, 1, 2, 3, 2, 1), v(3, 3, 1, 3, 3, 3, 2)),
        InjuryZone.CORONA to p(v(1, 1, 0, 0, 2, 1, 0), v(2, 2, 0, 1, 3, 2, 1), v(3, 3, 1, 2, 3, 3, 1)),
        InjuryZone.SULCUS to p(v(0, 1, 0, 0, 2, 1, 0), v(1, 2, 0, 1, 3, 2, 1), v(2, 3, 1, 2, 3, 3, 2)),
        InjuryZone.FRENULUM to p(v(1, 1, 0, 1, 2, 1, 0), v(2, 2, 1, 2, 3, 2, 1), v(3, 3, 1, 3, 3, 3, 2)),
        InjuryZone.MEATUS to p(v(0, 1, 0, 0, 2, 1, 0), v(1, 2, 0, 1, 3, 2, 1), v(2, 3, 1, 2, 3, 3, 1)),
        InjuryZone.PREPUCE to p(v(0, 1, 0, 0, 1, 1, 0), v(1, 2, 0, 1, 2, 2, 0), v(2, 3, 1, 2, 2, 2, 1)),
        InjuryZone.SCROTUM to p(v(1, 1, 0, 0, 1, 1, 0), v(2, 2, 1, 1, 2, 2, 0), v(2, 3, 1, 2, 3, 2, 1)),
        InjuryZone.TESTIS to p(v(1, 2, 1, 2, 2, 2, 1), v(2, 3, 2, 3, 3, 3, 2), v(3, 3, 2, 3, 3, 3, 2)),
        InjuryZone.CORD to p(v(0, 1, 0, 1, 2, 2, 1), v(1, 2, 1, 2, 3, 2, 1), v(2, 2, 1, 3, 3, 3, 2)),
        InjuryZone.MONS to p(v(0, 1, 0, 0, 1, 1, 0), v(1, 2, 0, 0, 1, 1, 0), v(1, 3, 0, 1, 2, 2, 0)),
    ),
    InjuryMechanism.TORSION_TRACTION to mapOf(
        InjuryZone.RADIX to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 1, 1, 2, 2, 0), v(2, 2, 1, 2, 3, 3, 1)),
        InjuryZone.SHAFT to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 1, 1, 2, 2, 0), v(2, 2, 2, 2, 3, 3, 1)),
        InjuryZone.RAPHE to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 0, 0, 0, 2, 1, 0), v(1, 1, 0, 1, 2, 2, 0)),
        InjuryZone.GLANS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 1, 2, 3, 3, 1)),
        InjuryZone.CORONA to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 1, 1, 3, 2, 0), v(3, 2, 1, 2, 3, 2, 1)),
        InjuryZone.SULCUS to p(v(0, 0, 0, 0, 2, 1, 0), v(1, 1, 1, 1, 3, 2, 0), v(2, 2, 1, 1, 3, 2, 1)),
        InjuryZone.FRENULUM to p(v(2, 0, 1, 1, 2, 2, 1), v(3, 1, 1, 2, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.MEATUS to p(v(0, 0, 0, 0, 2, 1, 0), v(1, 1, 0, 1, 3, 2, 0), v(2, 1, 1, 1, 3, 2, 1)),
        InjuryZone.PREPUCE to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 1, 1, 2, 2, 0), v(2, 2, 1, 2, 3, 3, 1)),
        InjuryZone.SCROTUM to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 1, 2, 2, 0), v(2, 2, 1, 1, 2, 2, 1)),
        InjuryZone.TESTIS to p(v(1, 1, 1, 2, 2, 2, 1), v(2, 2, 2, 3, 3, 3, 2), v(3, 2, 2, 3, 3, 3, 2)),
        InjuryZone.CORD to p(v(0, 1, 0, 1, 2, 2, 1), v(1, 1, 1, 2, 3, 2, 1), v(2, 2, 1, 3, 3, 3, 2)),
        InjuryZone.MONS to p(v(0, 0, 0, 0, 0, 1, 0), v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 0, 1, 2, 1, 0)),
    ),
    InjuryMechanism.FRICTION_ABRASION to mapOf(
        InjuryZone.RADIX to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 1, 0), v(3, 1, 0, 1, 2, 2, 0)),
        InjuryZone.SHAFT to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 1, 0), v(3, 1, 1, 1, 2, 2, 0)),
        InjuryZone.RAPHE to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 2, 1, 0)),
        InjuryZone.GLANS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 0), v(3, 2, 0, 1, 3, 2, 1)),
        InjuryZone.CORONA to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 0), v(3, 2, 0, 1, 3, 2, 1)),
        InjuryZone.SULCUS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 0, 0, 0, 3, 2, 0), v(2, 1, 0, 1, 3, 2, 1)),
        InjuryZone.FRENULUM to p(v(2, 0, 0, 1, 2, 1, 0), v(3, 1, 1, 1, 3, 2, 1), v(3, 2, 1, 2, 3, 2, 1)),
        InjuryZone.MEATUS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 0), v(2, 1, 0, 1, 3, 2, 1)),
        InjuryZone.PREPUCE to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 1, 0), v(3, 1, 0, 1, 2, 2, 0)),
        InjuryZone.SCROTUM to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 2, 2, 0)),
        InjuryZone.TESTIS to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 0, 1, 2, 2, 0), v(2, 1, 0, 1, 2, 2, 1)),
        InjuryZone.CORD to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 0, 0, 0, 1, 1, 0), v(1, 1, 0, 1, 2, 2, 0)),
        InjuryZone.MONS to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 1, 1, 0)),
    ),
    InjuryMechanism.THERMAL to mapOf(
        InjuryZone.RADIX to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(3, 2, 0, 1, 3, 2, 1)),
        InjuryZone.SHAFT to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(3, 2, 1, 1, 3, 2, 1)),
        InjuryZone.RAPHE to p(v(1, 0, 0, 0, 1, 1, 0), v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 0, 2, 2, 0)),
        InjuryZone.GLANS to p(v(2, 1, 0, 1, 2, 1, 0), v(3, 2, 0, 1, 3, 2, 1), v(3, 3, 1, 2, 3, 3, 2)),
        InjuryZone.CORONA to p(v(1, 1, 0, 0, 2, 1, 0), v(2, 2, 0, 1, 3, 2, 1), v(3, 3, 1, 2, 3, 3, 1)),
        InjuryZone.SULCUS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 0, 3, 2, 0), v(3, 2, 1, 1, 3, 2, 1)),
        InjuryZone.FRENULUM to p(v(2, 0, 0, 1, 2, 1, 0), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 1, 2, 3, 3, 2)),
        InjuryZone.MEATUS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 0), v(3, 2, 0, 1, 3, 2, 1)),
        InjuryZone.PREPUCE to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(3, 2, 0, 1, 3, 2, 1)),
        InjuryZone.SCROTUM to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(3, 2, 1, 1, 3, 2, 1)),
        InjuryZone.TESTIS to p(v(0, 1, 0, 1, 1, 2, 1), v(1, 1, 1, 2, 2, 2, 1), v(2, 2, 1, 2, 2, 3, 2)),
        InjuryZone.CORD to p(v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 0, 1, 2, 2, 0), v(1, 1, 0, 1, 2, 2, 1)),
        InjuryZone.MONS to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0)),
    ),
    InjuryMechanism.CHEMICAL to mapOf(
        InjuryZone.RADIX to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 0, 0, 0, 2, 2, 0), v(2, 1, 0, 0, 2, 2, 0)),
        InjuryZone.SHAFT to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(2, 1, 0, 1, 2, 2, 0)),
        InjuryZone.RAPHE to p(v(1, 0, 0, 0, 1, 1, 0), v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 0, 2, 2, 0)),
        InjuryZone.GLANS to p(v(2, 0, 0, 1, 2, 1, 0), v(3, 1, 0, 1, 3, 2, 1), v(3, 2, 1, 2, 3, 3, 2)),
        InjuryZone.CORONA to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 1), v(3, 2, 1, 1, 3, 3, 2)),
        InjuryZone.SULCUS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 0, 3, 2, 1), v(3, 2, 1, 1, 3, 3, 2)),
        InjuryZone.FRENULUM to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 1), v(3, 2, 1, 1, 3, 3, 2)),
        InjuryZone.MEATUS to p(v(1, 0, 0, 0, 2, 1, 0), v(2, 1, 0, 1, 3, 2, 1), v(3, 2, 0, 1, 3, 3, 2)),
        InjuryZone.PREPUCE to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(2, 1, 0, 1, 2, 2, 1)),
        InjuryZone.SCROTUM to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0), v(2, 1, 0, 1, 2, 2, 0)),
        InjuryZone.TESTIS to p(v(0, 0, 0, 0, 1, 1, 0), v(0, 1, 0, 0, 1, 2, 0), v(1, 1, 0, 1, 2, 2, 1)),
        InjuryZone.CORD to p(v(0, 0, 0, 0, 1, 1, 0), v(0, 0, 0, 0, 1, 1, 0), v(1, 1, 0, 0, 1, 2, 0)),
        InjuryZone.MONS to p(v(1, 0, 0, 0, 1, 1, 0), v(2, 0, 0, 0, 1, 1, 0), v(2, 1, 0, 0, 2, 2, 0)),
    ),
    InjuryMechanism.LACERATION to mapOf(
        InjuryZone.RADIX to p(v(1, 0, 1, 1, 2, 2, 1), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.SHAFT to p(v(1, 0, 1, 1, 2, 2, 1), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.RAPHE to p(v(1, 0, 1, 0, 1, 2, 0), v(1, 1, 1, 1, 2, 2, 1), v(2, 2, 2, 1, 3, 3, 1)),
        InjuryZone.GLANS to p(v(2, 0, 1, 1, 2, 1, 0), v(3, 1, 1, 2, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.CORONA to p(v(1, 0, 1, 1, 2, 1, 0), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.SULCUS to p(v(1, 0, 1, 1, 2, 1, 0), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.FRENULUM to p(v(2, 0, 1, 1, 2, 2, 1), v(3, 1, 2, 2, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.MEATUS to p(v(1, 0, 1, 1, 2, 1, 0), v(2, 1, 1, 1, 3, 2, 1), v(3, 2, 2, 2, 3, 3, 2)),
        InjuryZone.PREPUCE to p(v(1, 0, 1, 0, 1, 1, 0), v(1, 1, 1, 1, 2, 2, 1), v(2, 2, 2, 1, 2, 2, 1)),
        InjuryZone.SCROTUM to p(v(1, 0, 1, 0, 1, 1, 0), v(2, 1, 1, 1, 2, 2, 1), v(2, 2, 2, 1, 2, 2, 1)),
        InjuryZone.TESTIS to p(v(0, 1, 1, 1, 1, 2, 1), v(0, 2, 2, 2, 2, 3, 2), v(1, 3, 2, 3, 3, 3, 2)),
        InjuryZone.CORD to p(v(0, 1, 1, 1, 1, 2, 1), v(0, 2, 1, 2, 2, 3, 2), v(1, 2, 2, 2, 2, 3, 2)),
        InjuryZone.MONS to p(v(1, 0, 1, 0, 1, 1, 0), v(1, 1, 1, 0, 1, 1, 0), v(2, 1, 2, 1, 2, 2, 0)),
    ),
)

/** 机制词库（轻/中/重）：钝击看肿、挤压看压扁、扭转看歪斜、撕裂看连续性中断。 */
private val MECH_WORDS: Map<InjuryMechanism, List<List<String>>> = mapOf(
    InjuryMechanism.BLUNT to listOf(
        listOf("闷响", "一沉"), listOf("闷响", "一沉", "发胀"), listOf("一沉", "发胀", "迅速肿起", "随即疲软", "触碰即痛"),
    ),
    InjuryMechanism.COMPRESSION to listOf(
        listOf("一沉"), listOf("一沉", "发胀", "压扁"), listOf("压扁", "发胀", "不敢碰"),
    ),
    InjuryMechanism.TORSION_TRACTION to listOf(
        listOf("抽一下", "牵拉感"), listOf("抽一下", "歪斜"), listOf("歪斜", "放射", "不敢碰"),
    ),
    InjuryMechanism.FRICTION_ABRASION to listOf(
        listOf("发热"), listOf("发热", "擦痕"), listOf("发热", "擦痕", "发红"),
    ),
    InjuryMechanism.THERMAL to listOf(
        listOf("发热"), listOf("发热", "发烫"), listOf("发烫", "发红", "不敢碰"),
    ),
    InjuryMechanism.CHEMICAL to listOf(
        listOf("发热", "刺痒"), listOf("发热", "刺痒", "发红"), listOf("刺痒", "发红", "不敢碰"),
    ),
    InjuryMechanism.LACERATION to listOf(
        listOf("线状破口", "刺入样疼痛"),
        listOf("线状破口", "边缘不齐", "刺入样疼痛"),
        listOf("边缘不齐", "渗血（少量）", "触碰即退"),
    ),
)

/** 区级词库（轻/中/重）：只描述现象，不提示处置。 */
private val ZONE_WORDS: Map<InjuryZone, List<List<String>>> = mapOf(
    InjuryZone.RADIX to listOf(listOf("一沉"), listOf("发胀"), listOf("不敢碰")),
    InjuryZone.SHAFT to listOf(listOf("一沉"), listOf("发胀"), listOf("不敢碰")),
    InjuryZone.RAPHE to listOf(listOf("发热"), listOf("一沉"), listOf("发胀")),
    InjuryZone.GLANS to listOf(listOf("一沉"), listOf("不敢碰"), listOf("不敢碰")),
    InjuryZone.CORONA to listOf(listOf("一沉"), listOf("不敢碰"), listOf("不敢碰")),
    InjuryZone.SULCUS to listOf(listOf("一沉"), listOf("不敢碰"), listOf("不敢碰")),
    InjuryZone.FRENULUM to listOf(listOf("一沉"), listOf("不敢碰"), listOf("不敢碰")),
    InjuryZone.MEATUS to listOf(listOf("一沉"), listOf("不敢碰"), listOf("不敢碰")),
    InjuryZone.PREPUCE to listOf(listOf("一沉"), listOf("一沉"), listOf("发胀")),
    InjuryZone.SCROTUM to listOf(listOf("一沉"), listOf("发胀"), listOf("不敢碰")),
    InjuryZone.TESTIS to listOf(listOf("发胀"), listOf("不敢碰"), listOf("走姿变了")),
    InjuryZone.CORD to listOf(listOf("一沉"), listOf("发胀"), listOf("走姿变了")),
    InjuryZone.MONS to listOf(listOf("一沉"), listOf("一沉"), listOf("发胀")),
)

private val MUCOSA_ZONES: Set<InjuryZone> = setOf(
    InjuryZone.GLANS, InjuryZone.CORONA, InjuryZone.SULCUS, InjuryZone.FRENULUM, InjuryZone.MEATUS,
)

private val SPREAD_ZONES: Set<InjuryZone> = setOf(InjuryZone.TESTIS, InjuryZone.CORD, InjuryZone.RADIX)

/** 疼痛性质由机制（及少数深在区）定，强度另由表内触碰/活动档推出，二者正交。 */
private fun natureOf(mechanism: InjuryMechanism, zone: InjuryZone): PainNature = when (mechanism) {
    InjuryMechanism.BLUNT -> PainNature.DULL
    InjuryMechanism.COMPRESSION -> PainNature.SWELLING
    InjuryMechanism.TORSION_TRACTION -> if (zone in SPREAD_ZONES) PainNature.RADIATING else PainNature.THROBBING
    InjuryMechanism.FRICTION_ABRASION -> PainNature.BURNING
    InjuryMechanism.THERMAL -> PainNature.BURNING
    InjuryMechanism.CHEMICAL -> if (zone in MUCOSA_ZONES) PainNature.SHARP else PainNature.BURNING
    InjuryMechanism.LACERATION -> PainNature.SHARP
}

private fun wordsOf(mechanism: InjuryMechanism, zone: InjuryZone, level: Int): List<String> {
    val merged = LinkedHashSet<String>()
    merged.addAll(MECH_WORDS.getValue(mechanism)[level])
    merged.addAll(ZONE_WORDS.getValue(zone)[level])
    return merged.toList()
}

private fun inRange(v: CellVector): Boolean =
    v.color in 0..3 && v.swell in 0..3 && v.shape in 0..2 && v.motionLimit in 0..3 &&
        v.touchSensitive in 0..3 && v.recoveryLevel in 1..3 && v.traceOrder in 0..2

private fun buildCell(mechanism: InjuryMechanism, zone: InjuryZone, profile: ZoneProfile, level: Int): InjuryCell {
    val vec = profile.at(level)
    require(inRange(vec)) { "表值越界：$mechanism/$zone/第 $level 档" }
    val intensity = InjuryIntensity.of(level)
    val recovery = RecoveryGrade.values().first { it.level == vec.recoveryLevel }
    val trace = LongTermTrace.of(vec.traceOrder)
    val painIntensity = PainIntensity.of(maxOf(vec.touchSensitive, vec.motionLimit))
    val zeroSigns = vec.color == 0 && vec.swell == 0 && vec.shape == 0 &&
        vec.motionLimit == 0 && vec.touchSensitive == 0
    val words = if (zeroSigns) listOf("未见变化") else wordsOf(mechanism, zone, level)
    return InjuryCell(
        mechanism = mechanism,
        zone = zone,
        intensity = intensity,
        color = vec.color,
        swell = vec.swell,
        shape = vec.shape,
        motionLimit = vec.motionLimit,
        touchSensitive = vec.touchSensitive,
        recovery = recovery,
        trace = trace,
        painNature = natureOf(mechanism, zone),
        painIntensity = painIntensity,
        words = words,
    )
}

/** 唯一查表口：机制 × 13 区 × 3 强度 → 一格后果。 */
internal object InjuryTable {
    const val CELL_COUNT: Int = InjuryMechanism.COUNT * InjuryZone.COUNT * InjuryIntensity.COUNT

    private val GRID: Array<Array<Array<InjuryCell>>> = buildGrid()

    private fun buildGrid(): Array<Array<Array<InjuryCell>>> = Array(InjuryMechanism.COUNT) { mi ->
        val mechanism = InjuryMechanism.entries[mi]
        val zoneMap = PROFILES.getValue(mechanism)
        require(zoneMap.keys == InjuryZone.entries.toSet()) { "机制 $mechanism 必须覆盖全部 13 区" }
        Array(InjuryZone.COUNT) { zi ->
            val zone = InjuryZone.entries[zi]
            val profile = zoneMap.getValue(zone)
            Array(InjuryIntensity.COUNT) { li ->
                buildCell(mechanism, zone, profile, li)
            }
        }
    }

    fun cell(mechanism: InjuryMechanism, zone: InjuryZone, intensity: InjuryIntensity): InjuryCell =
        GRID[mechanism.ordinal][zone.ordinal][intensity.level]

    /** 确定性序：机制序 × 区序 × 强度序，共 273 格。 */
    fun rows(): List<InjuryCell> = InjuryMechanism.entries.flatMap { mechanism ->
        InjuryZone.entries.flatMap { zone ->
            InjuryIntensity.entries.map { intensity -> cell(mechanism, zone, intensity) }
        }
    }

    fun allowedWords(): Set<String> = rows().flatMap { it.words }.toSet() + "未见变化"
}

/** 与 727 的只读换算：冲击档 0–4 → 3 档强度（0 为无事件）。不自己算冲击。 */
internal object InjuryLink {
    const val IMPACT_MAX = 4

    /** 0→无事件(null)；1→轻；2→中；3/4→重（只升不降）。 */
    private val IMPACT_TO_INTENSITY: IntArray = intArrayOf(-1, 0, 1, 2, 2)

    fun fromImpactTier(level: Int): InjuryIntensity? {
        val clamped = level.coerceIn(0, IMPACT_MAX)
        val idx = IMPACT_TO_INTENSITY[clamped]
        return if (idx < 0) null else InjuryIntensity.of(idx)
    }

    /** 727 的 13 个粗行为桶 → 13 区；会阴不在 13 区（731 越界 sentinel）返回 null。 */
    private val SITE_TO_ZONE: Map<String, InjuryZone?> = mapOf(
        "glans" to InjuryZone.GLANS,
        "corona" to InjuryZone.CORONA,
        "frenulum" to InjuryZone.FRENULUM,
        "meatus" to InjuryZone.MEATUS,
        "prepuce.inner" to InjuryZone.PREPUCE,
        "prepuce.outer" to InjuryZone.PREPUCE,
        "shaft" to InjuryZone.SHAFT,
        "radix" to InjuryZone.RADIX,
        "scrotum" to InjuryZone.SCROTUM,
        "testis" to InjuryZone.TESTIS,
        "cord" to InjuryZone.CORD,
        "mons" to InjuryZone.MONS,
        "perineum.x1" to null,
    )

    fun fromImpactSiteId(siteId: String): InjuryZone? {
        require(SITE_TO_ZONE.containsKey(siteId)) { "未知 727 部位 id：$siteId" }
        return SITE_TO_ZONE[siteId]
    }

    fun impactSiteIds(): Set<String> = SITE_TO_ZONE.keys

    /**
     * 1519 · 775 真子区 code → 727 粗桶 → 13 区；与 [fromImpactSiteId] 同口径的**有损**映射。
     *
     * 有损之处照 748 验收注记明示，不假装无损：
     *   · 多子区并入同一粗桶（apex／glansbody→glans、prepuceInner／Outer／Orifice→PREPUCE）；
     *   · 775 的 corona／sulcus 都落 ImpactSite.CORONA → [InjuryZone.CORONA]（「龟头冠」），
     *     粒度与标签相对「冠状沟」有损；
     *   · 775 十五码中没有 raphe／perineum.x1 路径；会阴仍按 731 越界 sentinel 落 null。
     */
    fun fromSubzoneCode(code: String): InjuryZone? {
        val subzone = com.example.zhengdao.baopu.state.subzone.SubzoneId.entries.firstOrNull { it.code == code }
            ?: throw IllegalArgumentException("未知 775 子区 code：$code")
        val site = com.example.zhengdao.baopu.state.impact.ImpactMatrix.siteOf(subzone)
        return SITE_TO_ZONE.getValue(site.zoneId)
    }

    fun subzoneCodes(): Set<String> =
        com.example.zhengdao.baopu.state.subzone.SubzoneId.entries.map { it.code }.toSet()
}
