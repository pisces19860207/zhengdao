// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// §七用户纠正：坐/蹲显的是阴囊，弯腰才「不一定」。
// 阴茎轮廓（被压不压）与阴囊（沉不沉、挤不挤）两张表分开，不许再合成一个 groinPose。
package com.example.zhengdao.baopu.state.projection

/** 姿态×两对象的档位规则表（○ 设定：来自 875 派工单 §七的定性规律，非实测数值）。 */
internal object GroinPoseTable {

    /** 无显式姿态读数时，按 §七与冷热/余量推出两对象各自结果。 */
    fun expected(
        target: GroinObject,
        pose: GroinPose,
        thermal: ThermalTightness?,
        slack: ScrotTier?,
    ): PoseOutcome = when (target) {
        GroinObject.PENILE_OUTLINE -> penile(pose)
        GroinObject.SCROTUM -> scrotum(pose, thermal, slack)
    }

    private fun penile(pose: GroinPose): PoseOutcome = when (pose) {
        GroinPose.STAND -> PoseOutcome.STRONG
        GroinPose.SIT -> PoseOutcome.HIDDEN
        GroinPose.SQUAT -> PoseOutcome.HIDDEN
        GroinPose.BEND -> PoseOutcome.SLIGHT // 弯腰「不一定」：无显式读数时只记中性，须由 BendReading 定结果
    }

    private fun scrotum(pose: GroinPose, thermal: ThermalTightness?, slack: ScrotTier?): PoseOutcome =
        when (pose) {
            GroinPose.STAND -> when (thermal) {
                ThermalTightness.HOT_LOOSE -> PoseOutcome.CLEAR
                ThermalTightness.COLD_TIGHT -> PoseOutcome.HIDDEN
                else -> PoseOutcome.SLIGHT
            }
            GroinPose.SIT -> if (slack == ScrotTier.T0) PoseOutcome.SLIGHT else PoseOutcome.CLEAR
            GroinPose.SQUAT -> if (slack == ScrotTier.T0) PoseOutcome.CLEAR else PoseOutcome.STRONG
            GroinPose.BEND -> PoseOutcome.SLIGHT
        }

    /** 弯腰必须落到「不一定」的两种结果之一并给依据（裤腰/衣褶/前倾角）。 */
    fun bendReadingOf(e: GroinEvidence, target: GroinObject): BendReading? =
        e.bendReadings.firstOrNull { it.target == target }
}
