// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
//
// §七用户纠正：坐/蹲显的是阴囊，弯腰才「不一定」。
// 阴茎轮廓（被压不压）与阴囊（沉不沉、挤不挤）两张表分开，不许再合成一个 groinPose。
package com.example.zhengdao.baopu.state.projection

/** 姿态×两对象的档位规则表（○ 设定：来自 875 派工单 §七的定性规律，非实测数值）。 */
internal object GroinPoseTable {

    /**
     * 无显式姿态读数时，按 §七与冷热/余量/内容推出两对象各自结果。
     * 返回 null = 本姿态需要的输入缺位（不猜档）；调用方据此走 Absent＋pending。
     * 弯腰（BEND）一律返回 null：§七④ 必须由 BendReading 落 SHOWN/SUPPRESSED 之一并给依据。
     */
    fun expected(
        target: GroinObject,
        pose: GroinPose,
        thermal: ThermalTightness?,
        slack: ScrotTier?,
        content: ScrotTier? = null,
    ): PoseOutcome? = when (target) {
        GroinObject.PENILE_OUTLINE -> penile(pose)
        GroinObject.SCROTUM -> scrotum(pose, thermal, slack, content)
    }

    private fun penile(pose: GroinPose): PoseOutcome? = when (pose) {
        GroinPose.STAND -> PoseOutcome.STRONG
        GroinPose.SIT -> PoseOutcome.HIDDEN
        GroinPose.SQUAT -> PoseOutcome.HIDDEN
        GroinPose.BEND -> null // 弯腰「不一定」：必须由 BendReading 定结果
    }

    /** 阴囊显隐由 contentTier（内容）与 slackTier（余量）为主，thermal 可即时改变松紧。 */
    private fun scrotum(
        pose: GroinPose,
        thermal: ThermalTightness?,
        slack: ScrotTier?,
        content: ScrotTier?,
    ): PoseOutcome? {
        if (pose == GroinPose.BEND) return null
        if (thermal == null || slack == null || content == null) return null
        if (thermal == ThermalTightness.COLD_TIGHT) return PoseOutcome.HIDDEN
        val mass = slack.level + content.level // 0..6 档序之和，不是尺寸
        return when (pose) {
            GroinPose.STAND -> standingScrotum(mass, thermal)
            GroinPose.SIT -> if (mass <= 1) PoseOutcome.SLIGHT else PoseOutcome.CLEAR
            GroinPose.SQUAT -> if (mass <= 1) PoseOutcome.CLEAR else PoseOutcome.STRONG
            GroinPose.BEND -> null
        }
    }

    private fun standingScrotum(mass: Int, thermal: ThermalTightness): PoseOutcome = when {
        thermal == ThermalTightness.HOT_LOOSE -> if (mass >= 2) PoseOutcome.CLEAR else PoseOutcome.SLIGHT
        mass >= 4 -> PoseOutcome.CLEAR
        mass >= 2 -> PoseOutcome.SLIGHT
        else -> PoseOutcome.HIDDEN
    }

    /** 弯腰必须落到「不一定」的两种结果之一并给依据（裤腰/衣褶/前倾角）。 */
    fun bendReadingOf(e: GroinEvidence, target: GroinObject): BendReading? =
        e.bendReadings.firstOrNull { it.target == target }

    /** §七④ 的两种结果 → 两对象姿态读数档：显 = 明显，不显 = 不显。 */
    fun poseOutcomeOf(outcome: BendOutcome): PoseOutcome = when (outcome) {
        BendOutcome.SHOWN -> PoseOutcome.CLEAR
        BendOutcome.SUPPRESSED -> PoseOutcome.HIDDEN
    }
}
