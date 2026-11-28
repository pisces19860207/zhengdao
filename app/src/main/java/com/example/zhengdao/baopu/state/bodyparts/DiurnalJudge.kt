// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十五批 · 判据：纯函数，只回答三件事。
// · 日内双向：晚间身高档高于晨间、体重档不低于晨间（P2）；
// · 可回落：休息/睡眠/排尿之后各档必须降下来，不许永远肿着（P3）；
// · 文字越界：医学推断、部位超限、回写长期档，逐条出红（P5/P6）。
//
// 判据不读时钟、不写库、不推长期体格。同一份输入跑两遍，结论逐字一致。
package com.example.zhengdao.baopu.state.bodyparts

/**
 * 一条当日浮动记录。三档各自独立，只挂在时点上；[moment] 只用来做双向断言，不挂时间戳。
 * [swelling] 必须三处齐全——缺一处构造即抛，免得「没记」被当成「无」。
 */
data class DiurnalReading(
    val moment: DayMoment,
    val stature: StatureShift,
    val weight: WeightShift,
    val swelling: Map<SwellingSite, SwellingTier>,
) {
    init {
        require(swelling.size == SwellingSite.COUNT && SwellingSite.entries.all { it in swelling }) {
            SWELLING_COMPLETE_REJECT
        }
    }

    companion object {
        const val SWELLING_COMPLETE_REJECT: String = "浮肿三处必须齐全：小腿、踝、手指一个不能少"
    }
}

/** 一条判定。构造即过闸：理由里不许有单位、推断、超限部位或回写长期档。 */
data class DiurnalFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
    val source: String = DIURNAL_SOURCE,
    val asOf: String = DIURNAL_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：$code" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        DiurnalGuard.rejectAll(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

object DiurnalJudge {

    const val CODE_STATURE_SWING: String = "DIURNAL-STATURE-SWING"
    const val CODE_WEIGHT_SWING: String = "DIURNAL-WEIGHT-SWING"
    const val CODE_NO_RECOVER: String = "DIURNAL-NO-RECOVER"
    const val CODE_MEDICAL: String = "DIURNAL-MEDICAL"
    const val CODE_SITE: String = "DIURNAL-SITE"
    const val CODE_MEASURE: String = "DIURNAL-MEASURE"
    const val CODE_FEEDBACK: String = "DIURNAL-FEEDBACK"

    const val WHY_STATURE: String = "晚间身高档未高于晨间：当日内方向反了"
    const val WHY_WEIGHT: String = "晚间体重档低于晨间：当日内只许持平或上抬"
    const val WHY_RECOVER: String = "休息后档位没有回落：本单不许停在原档"
    const val WHY_MEDICAL: String = "当日浮动只写外观档，不写脏器结论"
    const val WHY_SITE: String = "浮肿只记小腿、踝、手指三处"
    const val WHY_MEASURE: String = "只给档，不写长度、重量与比例"
    const val WHY_FEEDBACK: String = "当日浮动不回写长期体格与尺寸档"

    /**
     * 从驱动档落出一条记录。三档各走自己的表，彼此不互推。
     * [events] 是当天累计的事件序列（不是事件次数数值）。
     */
    fun readingOf(
        moment: DayMoment,
        standing: StandingBand,
        load: LoadBand,
        events: List<DiurnalEvent> = emptyList(),
    ): DiurnalReading = DiurnalReading(
        moment = moment,
        stature = DiurnalCatalog.statureOf(standing, load),
        weight = DiurnalCatalog.weightOf(events),
        swelling = SwellingSite.entries.associateWith { DiurnalCatalog.swellingOf(it, standing) },
    )

    /**
     * 把恢复事件作用到一条记录上。休息降身高档与浮肿档，睡眠三档都降，
     * 排尿降体重档与浮肿档。每档最低 0，绝不会因恢复反而升高。
     */
    fun applyRecovery(reading: DiurnalReading, events: List<DiurnalEvent>): DiurnalReading {
        var stature = reading.stature.level
        var weight = reading.weight.level
        val swelling = reading.swelling.toMutableMap()
        events.filter { it in DiurnalEvent.RECOVERY }.forEach { event ->
            when (event) {
                DiurnalEvent.SLEEP -> {
                    stature -= 1
                    weight -= 1
                    lowerAll(swelling)
                }
                DiurnalEvent.REST -> {
                    stature -= 1
                    lowerAll(swelling)
                }
                DiurnalEvent.URINATE -> {
                    weight -= 1
                    lowerAll(swelling)
                }
                else -> Unit
            }
        }
        return DiurnalReading(
            moment = reading.moment,
            stature = StatureShift.of(stature),
            weight = WeightShift.of(weight),
            swelling = SwellingSite.entries.associateWith { SwellingTier.of(swelling.getValue(it).level) },
        )
    }

    private fun lowerAll(swelling: MutableMap<SwellingSite, SwellingTier>) {
        SwellingSite.entries.forEach { site ->
            swelling[site] = SwellingTier.of(swelling.getValue(site).level - 1)
        }
    }

    /**
     * 一份日内跨度的判据。[afterRecovery] 给了才查回落；给了就必须低于按恢复事件算出的期望档，
     * 只持平也算红——「睡一觉还肿着」正是本单要拦的。
     */
    fun checkSpan(
        morning: DiurnalReading,
        evening: DiurnalReading,
        afterRecovery: DiurnalReading? = null,
        recoveryEvents: List<DiurnalEvent> = emptyList(),
    ): List<DiurnalFinding> {
        val out = ArrayList<DiurnalFinding>(3)
        if (evening.stature.level <= morning.stature.level) {
            out += DiurnalFinding(Verdict.DENY, CODE_STATURE_SWING, WHY_STATURE)
        }
        if (evening.weight.level < morning.weight.level) {
            out += DiurnalFinding(Verdict.DENY, CODE_WEIGHT_SWING, WHY_WEIGHT)
        }
        if (afterRecovery != null && recoveryEvents.isNotEmpty()) {
            val expected = applyRecovery(evening, recoveryEvents)
            if (!recoveredEnough(evening, afterRecovery, expected)) {
                out += DiurnalFinding(Verdict.DENY, CODE_NO_RECOVER, WHY_RECOVER)
            }
        }
        return out
    }

    /**
     * 回落判据：观测档必须「降得够」且「确实降了」。
     * · 降得够：各档不得高于按事件算出的期望档——停在原档（睡一觉还肿着）在这里被咬住；
     * · 确实降了：至少一档严格低于恢复前的晚间档——防止期望本身算错还判过。
     * 两半缺一不可：只看前者会把「没降」放过，只看后者会把「降不到位」放过。
     */
    private fun recoveredEnough(
        evening: DiurnalReading,
        actual: DiurnalReading,
        expected: DiurnalReading,
    ): Boolean {
        val withinExpected = actual.stature.level <= expected.stature.level &&
            actual.weight.level <= expected.weight.level &&
            SwellingSite.entries.all { actual.swelling.getValue(it).level <= expected.swelling.getValue(it).level }
        val wentDown = actual.stature.level < evening.stature.level ||
            actual.weight.level < evening.weight.level ||
            SwellingSite.entries.any {
                actual.swelling.getValue(it).level < evening.swelling.getValue(it).level
            }
        return withinExpected && wentDown
    }

    /** 文字臂：每条越界各出各的 code；合规文字出空表。 */
    fun checkText(text: String): List<DiurnalFinding> {
        val out = ArrayList<DiurnalFinding>(4)
        if (DiurnalGuard.medicalHit(text) != null) {
            out += DiurnalFinding(Verdict.DENY, CODE_MEDICAL, WHY_MEDICAL)
        }
        if (DiurnalGuard.siteHit(text) != null) {
            out += DiurnalFinding(Verdict.DENY, CODE_SITE, WHY_SITE)
        }
        if (BodyPartGuard.measureHit(text) != null) {
            out += DiurnalFinding(Verdict.DENY, CODE_MEASURE, WHY_MEASURE)
        }
        if (DiurnalGuard.feedbackHit(text) != null) {
            out += DiurnalFinding(Verdict.DENY, CODE_FEEDBACK, WHY_FEEDBACK)
        }
        return out
    }

    /** 一行汇总：过／须核／红 各几条。 */
    fun summary(findings: List<DiurnalFinding>): String {
        val pass = findings.count { it.verdict == Verdict.PASS }
        val check = findings.count { it.verdict == Verdict.NEED_CHECK }
        val deny = findings.count { it.verdict == Verdict.DENY }
        return "汇总：过 " + pass + "／须核 " + check + "／红 " + deny
    }
}
