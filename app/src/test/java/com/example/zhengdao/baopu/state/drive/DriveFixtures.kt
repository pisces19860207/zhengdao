// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百二十六批 · 夹具：绿例、两侧合法态、四型各自绿例。
package com.example.zhengdao.baopu.state.drive

import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.erect.RefractoryTier
import com.example.zhengdao.baopu.state.fluid.VolumeGrade

internal object DriveFixtures {

    /** 全绿：性欲中档、实际次数独立、梦遗月 1–2 次带触发、不在刚排出短期窗。 */
    fun green(): DriveCase = DriveCase(
        libidoTier = DriveTier.MEDIUM,
        libidoVar = DriveVar.STABLE,
        drivers = setOf(DriveFactor.AGE, DriveFactor.FATIGUE),
        actualCount = ActivityFreq.REGULAR,
        compulsivity = CompulsivityTier.OCCASIONAL,
        nocturnalFreq = NocturnalFreq.MONTHLY,
        nocturnalTriggers = setOf(NocturnalTrigger.DREAM_CONTENT, NocturnalTrigger.PRONE),
        nocturnalAmount = VolumeGrade.MODERATE,
        involuntaryKind = InvoluntaryKind.NOCTURNAL,
        refractory = RefractoryTier.SHORT,
        narrative = "档位描述，触发为梦境内容与趴睡，个体差异大",
    )

    /** ② 想做做不了：高欲＋长不应期（合法态，不判红）。 */
    fun wantButCant(): DriveCase = green().copy(
        libidoTier = DriveTier.HIGH,
        refractory = RefractoryTier.LONG,
        narrative = "想做但做不了，心里焦躁",
    )

    /** ② 能做不想：低欲＋短不应期（合法态，不判红）。 */
    fun canButNotWant(): DriveCase = green().copy(
        libidoTier = DriveTier.LOW,
        refractory = RefractoryTier.SHORT,
        narrative = "能做但不想",
    )

    /** ② 渗漏绿例：量档 0–1、带硬标签、无因果、证据 ○。 */
    fun seepGreen(): DriveCase = green().copy(
        involuntaryKind = InvoluntaryKind.UNCONSCIOUS_SEEP,
        seepAmount = SeepageAmount.TRACE,
        seepTriggers = setOf(SeepageTrigger.LONG_NO_EMISSION, SeepageTrigger.URINE_END),
        narrative = "清醒、无性刺激，点状到微量，个体差异大",
    )

    /** ② 逆行绿例：只写可观察事实。 */
    fun retrogradeGreen(): DriveCase = green().copy(
        involuntaryKind = InvoluntaryKind.RETROGRADE,
        reducedEmission = true,
        turbidUrine = true,
        narrative = "这次射出的少、随后尿混浊",
    )

    /** ③ 射精后尿中带精绿例：不必是病。 */
    fun postEjacGreen(): DriveCase = green().copy(
        involuntaryKind = InvoluntaryKind.POST_EJAC_URINE,
        turbidUrine = true,
        narrative = "射精后短期排尿混浊，不必是病",
    )
}