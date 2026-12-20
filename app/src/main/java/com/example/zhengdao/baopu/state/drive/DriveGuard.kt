// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 本包自有闸（805 三道闸之外）＋命中函数：
//   · 判据① 性欲档不是次数（禁止把 libidoTier 当 ejaculation 次数）；
//   · 判据② 想做/能做两侧都不是能力判定（性欲 ≠ 能力）；
//   · 判据③ 只给档、不作判定（术语层仅 CSBD）；
//   · 判据④ 禁欲与梦遗不写因果；无触发依据的「又遗了」只提示；
//   · 判据⑤ 刚排出后短期窗内不写大剂量梦遗；
//   · 判据⑥ 不做医学；禁每小时这类数值写法；不做提高/降低性欲的指导。
//   · 四型分开：不许混成一个说法；渗漏不夸大、不写因果；逆行只写可观察事实。
//
// 词表全部在 DriveTable 拼接写，免得源码门禁扫到自己（沿用 805/957 做法）。
package com.example.zhengdao.baopu.state.drive

/** 本包自有闸。纯字符串判断，无 IO、无正则回溯风险。 */
internal object DriveGuard {

    const val LIBIDO_COUNT_REJECT: String = "性欲档不是次数：性欲档与实际次数分字段，互不换算"
    const val DESIRE_ABILITY_REJECT: String = "性欲与能力分列：想做做不了／能做不想都是合法态"
    const val LABEL_REJECT: String = "只给档、不作判定：术语层仅 CSBD 对照"
    const val ABSTINENCE_REJECT: String = ABSTINENCE_NO_CAUSE
    const val OVERSTATE_REJECT: String = "量档只 0–1（点状/微量）或按排量档，不夸大"
    const val SEEP_CAUSAL_REJECT: String = "渗漏不写因果，只并列触发"
    const val LEAK_MERGE_REJECT: String = "非自愿排出四型必须分开记，不许混成一个说法"
    const val HOURLY_REJECT: String = "禁数值：只给档，不写按钟点的量"
    const val ADVICE_REJECT: String = "不做性欲升降的指导，不做激素检查或药物方面的指导"
    const val MEDICAL_REJECT: String = "本包只给档与可观察事实，不做医学判定"

    fun libidoCountHit(text: String): String? = LIBIDO_COUNT_RED.firstOrNull { text.contains(it) }

    fun desireAbilityHit(text: String): String? = DESIRE_ABILITY_RED.firstOrNull { text.contains(it) }

    fun labelJudgementHit(text: String): String? = LABEL_JUDGEMENT_RED.firstOrNull { text.contains(it) }

    fun abstinenceCauseHit(text: String): String? = ABSTINENCE_CAUSE_RED.firstOrNull { text.contains(it) }

    fun overstateHit(text: String): String? = OVERSTATE_RED.firstOrNull { text.contains(it) }

    fun seepCausalHit(text: String): String? = SEEP_CAUSAL_RED.firstOrNull { text.contains(it) }

    fun leakMergeHit(text: String): String? = LEAK_MERGE_RED.firstOrNull { text.contains(it) }

    fun hourlyHit(text: String): String? = HOURLY_RED.firstOrNull { text.contains(it) }

    fun adviceHit(text: String): String? = ADVICE_RED.firstOrNull { text.contains(it) }

    fun medicalHit(text: String): String? = MEDICAL_RED.firstOrNull { text.contains(it) }

    fun retrogradeJudgeHit(text: String): String? = RETROGRADE_JUDGE_RED.firstOrNull { text.contains(it) }

    fun recurrenceHit(text: String): String? = RECURRENCE_TOKENS.firstOrNull { text.contains(it) }

    /**
     * 通用出口闸：红线词命中即 require 失败。
     * 注意：夸大词（OVERSTATE）与渗漏因果词只按案例类型局部查，不在这里全局查——
     * 静态表里有「不写大量」「不写因果」这类说明，不能被自己的说明咬住。
     */
    fun rejectCommon(text: String) {
        require(libidoCountHit(text) == null) { LIBIDO_COUNT_REJECT }
        require(desireAbilityHit(text) == null) { DESIRE_ABILITY_REJECT }
        require(labelJudgementHit(text) == null) { LABEL_REJECT }
        require(abstinenceCauseHit(text) == null) { ABSTINENCE_REJECT }
        require(leakMergeHit(text) == null) { LEAK_MERGE_REJECT }
        require(hourlyHit(text) == null) { HOURLY_REJECT }
        require(adviceHit(text) == null) { ADVICE_REJECT }
        require(medicalHit(text) == null) { MEDICAL_REJECT }
    }
}