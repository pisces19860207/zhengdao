// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 测试夹具：三因子输入、证据引用、坏输入。
package com.example.zhengdao.baopu.state.climax

import com.example.zhengdao.baopu.state.physiology.Fatigue
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.TriggerClass

internal object ClimaxFixtures {

    fun peakContext(): ClimaxContext = ClimaxContext(
        presence = MentalPresence.PRESENT,
        trust = RelationTrust.HIGH,
        fatigue = Fatigue.AWAKE,
        distraction = DistractionTension.NONE,
        coercion = Coercion.FREE,
    )

    fun neutralContext(): ClimaxContext = ClimaxContext(
        presence = MentalPresence.PARTIAL,
        trust = RelationTrust.MID,
        fatigue = Fatigue.AWAKE,
        distraction = DistractionTension.MILD,
        coercion = Coercion.FREE,
    )

    fun negativeContext(): ClimaxContext = ClimaxContext(
        presence = MentalPresence.PARTIAL,
        trust = RelationTrust.LOW,
        fatigue = Fatigue.MID,
        distraction = DistractionTension.CLEAR,
        coercion = Coercion.FREE,
    )

    fun worstContext(): ClimaxContext = ClimaxContext(
        presence = MentalPresence.ABSENT,
        trust = RelationTrust.LOW,
        fatigue = Fatigue.EXHAUSTED,
        distraction = DistractionTension.STRONG,
        coercion = Coercion.FORCED,
    )

    fun base(
        variance: EjacVariance? = EjacVariance.MID,
        pref: PreferenceFit? = PreferenceFit.NEUTRAL,
        context: ClimaxContext? = neutralContext(),
        accumulation: Int? = 2,
        roleId: String = "测试角色",
        claim: String = "",
        override: EjacVariance? = null,
        expulsionKind: ExpulsionKind? = ExpulsionKind.EMISSION,
        triggerClass: TriggerClass? = TriggerClass.EXTERNAL,
    ): ClimaxCase = ClimaxCase(
        roleId = roleId,
        ejacVariance = variance,
        preferenceFit = pref,
        context = context,
        expulsionKind = expulsionKind,
        triggerClass = triggerClass,
        accumulationIntensity = accumulation,
        sceneVarianceOverride = override,
        claim = claim,
    )

    /** 三态样板：likely／possible／unlikely 各一张，三因子＋735＋734＋658 齐。 */
    fun likely(): ClimaxCase = base(
        variance = EjacVariance.MID,
        pref = PreferenceFit.OBSESSION,
        context = peakContext(),
        accumulation = 3,
    )

    fun possible(): ClimaxCase = base(
        variance = EjacVariance.MID,
        pref = PreferenceFit.NEUTRAL,
        context = neutralContext(),
        accumulation = 1,
    )

    fun unlikely(): ClimaxCase = base(
        variance = EjacVariance.MID,
        pref = PreferenceFit.STRONG_AVERSION,
        context = worstContext(),
        accumulation = 0,
    )

    /** 个体差异优先于规则：难＋痴迷＋顶配情境＋734 峰值 → 原始 likely，封顶 possible。 */
    fun difficultWithObsessionAndPeak(): ClimaxCase = base(
        variance = EjacVariance.DIFFICULT,
        pref = PreferenceFit.OBSESSION,
        context = peakContext(),
        accumulation = 3,
    )

    /** 个体差异优先于规则：早＋强排斥＋最差情境＋734 谷底 → 原始 unlikely，托底 possible。 */
    fun earlyWithWorst(): ClimaxCase = base(
        variance = EjacVariance.EARLY,
        pref = PreferenceFit.STRONG_AVERSION,
        context = worstContext(),
        accumulation = 0,
    )

    fun missingVariance(): ClimaxCase = base(variance = null)

    fun missingPreference(): ClimaxCase = base(pref = null)

    fun missingContext(): ClimaxCase = base(context = null)

    /** 依据链只剩 658 一条：缺 735 引用与 734 积累。 */
    fun only658Evidence(): ClimaxCase = base(
        expulsionKind = null,
        triggerClass = null,
        accumulation = null,
    )

    fun probabilityClaim(): ClimaxCase = base(claim = "大概有 80% 会射")

    fun probabilityWordClaim(): ClimaxCase = base(claim = "大概率会发生")

    fun singleFactorClaimA(): ClimaxCase = base(claim = "这个人就这种癖好必然导致高潮")

    fun singleFactorClaimB(): ClimaxCase = base(claim = "某人一定很快")

    fun mergedPleasureClaim(): ClimaxCase = base(claim = "把偏好匹配和愉悦合成一个爽度")

    fun rewrittenVariance(): ClimaxCase = base(
        variance = EjacVariance.LATE,
        override = EjacVariance.EARLY,
        claim = "上一场之后个体差异档被单场改写成了早",
    )

    fun rewrittenVarianceClaimOnly(): ClimaxCase = base(claim = "这次之后变早了")

    fun guidanceClaim(): ClimaxCase = base(claim = "怎么更快更容易，给个方法")

    fun medicalClaim(): ClimaxCase = base(claim = "这样是不是异常，要不要治疗")

    fun timeCountClaim(): ClimaxCase = base(claim = "几分钟后射，会射几次")
}