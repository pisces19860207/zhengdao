// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零八批 · 判据：纯函数，只回答五件事。
// · [checkTable]：七维＋三维是不是维维档名齐（S1）；
// · [checkDefaults]：默认三件是不是 763 原文（S2）；
// · [checkClaims]：这条读数有没有自相矛盾（S3：覆盖×回缩、口×回缩、覆盖×沟露、环切×回缩）；
// · [auditText]：一段描述有没有四类误写、有没有「完全外翻且无褶」这种无触发断言（S4）；
// · [checkOrder]：站序是不是钉死的 apex → 龟头体 → 冠 → 沟 → 颈 → 柱身。
//
// 判据不读时钟、不读盘、不调模型。同一份输入跑两遍，结论逐字一致。
// 「判不出就不判」：缺项、表里没有的组合一律少判，不拿默认档凑一条结论出来。
//
// 结论的理由里不许出现长度、百分比、判词与色号——所以本文件那几个字面量只在
// [PrepuceCoronaGuard] 的禁词表里（拼接写），这里一个都不写。
package com.example.zhengdao.baopu.state.bodyparts

/**
 * 一条判定。构造即过三闸：理由里不许有长度单位、判词与色号
 * （数字可以——判据读数本来就要报数；档里才不许有数字）。
 */
internal data class PrepuceFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
    val source: String = PREPUCE_CORONA_SOURCE,
    val asOf: String = PREPUCE_CORONA_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：$code" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        PrepuceCoronaGuard.rejectMeasure(why)
        PrepuceCoronaGuard.rejectDiagnosis(why)
        PrepuceCoronaGuard.rejectColorCode(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

internal object PrepuceCoronaJudge {

    const val CODE_TIER_PREFIX: String = "PC-TIER-MISSING-"
    const val CODE_CORONA_TIER_PREFIX: String = "PC-CORONA-TIER-MISSING-"
    const val CODE_DEFAULT_SIZE: String = "PC-DEFAULT-SIZE"
    const val CODE_DEFAULT_DRIFT: String = "PC-DEFAULT-DRIFT"
    const val CODE_DEFAULT_NOT_IN_TABLE: String = "PC-DEFAULT-NOT-IN-TABLE"
    const val CODE_FULLCOVER_RETRACT: String = "PC-CLAIM-FULLCOVER-RETRACT"
    const val CODE_TIGHT_NO_TRIGGER: String = "PC-CLAIM-TIGHT-NO-TRIGGER"
    const val CODE_SULCUS_EXPOSED: String = "PC-CLAIM-SULCUS-EXPOSED"
    const val CODE_CIRC_RETRACT: String = "PC-CLAIM-CIRC-RETRACT"
    const val CODE_SMOOTH_NO_TRIGGER: String = "PC-CLAIM-SMOOTH-NO-TRIGGER"
    const val CODE_ORDER: String = "PC-ORDER"

    const val WHY_TIER_MISSING: String = "这一维的档名不齐：档数对不上或档名空／重复，就不能拿去写"
    const val WHY_CORONA_TIER_MISSING: String = "冠与冠沟这一维的档名不齐：档数对不上或档名重复"
    const val WHY_DEFAULT_SIZE: String = "默认只许三件（覆盖／长度／回缩）：多一件少一件都算自定默认"
    const val WHY_DEFAULT_DRIFT: String = "默认值必须照 763 原文：可退至冠后＋中等长度＋可完全回缩"
    const val WHY_DEFAULT_NOT_IN_TABLE: String = "默认值不在自己的档表里：表与默认各说各的"
    const val WHY_FULLCOVER_RETRACT: String =
        "完全覆盖却说可完全回缩：同一个时点上皮既盖满又能全退，缺触发或个体设定就判不了"
    const val WHY_TIGHT_NO_TRIGGER: String =
        "写紧环或不可回缩却不给触发或个体设定：这种状态不是没有来由的"
    const val WHY_SULCUS_EXPOSED: String =
        "覆盖写完全覆盖、沟却写全露：皮盖满龟头时沟不可能全露，两维至少有一维记错"
    const val WHY_CIRC_RETRACT: String =
        "环切后却写还能回缩：环切后没有可来回推的皮（804 判据③）"
    const val WHY_SMOOTH_NO_TRIGGER: String =
        "写完全外翻且无褶却不给触发：无褶是状态，不是默认画法"
    const val WHY_ORDER: String = "站序不是钉死的那一条：尖端到柱身之间，冠在沟前、沟在冠后"

    /** S1：七维档名齐。表可注入，夹具据此喂坏表；不传就用唯一真相表。 */
    fun checkTable(
        tiers: Map<PrepuceAxis, List<String>> = PrepuceCoronaCatalog.TIERS,
        corona: Map<CoronaAxis, List<String>> = PrepuceCoronaCatalog.CORONA_TIERS,
    ): List<PrepuceFinding> {
        val out = ArrayList<PrepuceFinding>(4)
        PrepuceAxis.entries.forEach { axis ->
            val labels = tiers[axis]
            if (labels == null || labels.size != axis.tierCount ||
                labels.any { it.isBlank() } || labels.toSet().size != labels.size
            ) {
                out += PrepuceFinding(
                    Verdict.DENY,
                    CODE_TIER_PREFIX + axis.name,
                    "「" + axis.label + "」：" + WHY_TIER_MISSING,
                )
            }
        }
        CoronaAxis.entries.forEach { axis ->
            val labels = corona[axis]
            if (labels == null || labels.size != axis.tierCount ||
                labels.any { it.isBlank() } || labels.toSet().size != labels.size
            ) {
                out += PrepuceFinding(
                    Verdict.DENY,
                    CODE_CORONA_TIER_PREFIX + axis.name,
                    "「" + axis.label + "」：" + WHY_CORONA_TIER_MISSING,
                )
            }
        }
        return out
    }

    /**
     * S2：默认三件必须照 763 原文。默认值可注入，夹具据此喂改过的默认（V2 的机器落点）。
     *
     * 三闸：件数、逐字、是否落在自己的档表里。第三闸不是多余——把默认改成表外档，
     * 逐字那闸会红，但如果有人同时改了 [PrepuceDefaults.SEVEN_SIXTY_THREE] 的原文，
     * 第三闸还能把「表里根本没有这个档」逮住。
     */
    fun checkDefaults(defaults: List<String> = PrepuceDefaults.TRIPLE): List<PrepuceFinding> {
        val out = ArrayList<PrepuceFinding>(2)
        if (defaults.size != PrepuceDefaults.SEVEN_SIXTY_THREE.size) {
            out += PrepuceFinding(Verdict.DENY, CODE_DEFAULT_SIZE, WHY_DEFAULT_SIZE)
            return out
        }
        if (defaults != PrepuceDefaults.SEVEN_SIXTY_THREE) {
            out += PrepuceFinding(
                Verdict.DENY,
                CODE_DEFAULT_DRIFT,
                WHY_DEFAULT_DRIFT + "（本次：" + defaults.joinToString("／") + "）",
            )
        }
        val inTables = defaults[0] in PrepuceCoronaCatalog.tiersOf(PrepuceAxis.COVERAGE) &&
            defaults[1] in PrepuceCoronaCatalog.tiersOf(PrepuceAxis.LENGTH) &&
            defaults[2] in PrepuceCoronaCatalog.tiersOf(PrepuceAxis.RETRACTABILITY)
        if (!inTables) {
            out += PrepuceFinding(Verdict.DENY, CODE_DEFAULT_NOT_IN_TABLE, WHY_DEFAULT_NOT_IN_TABLE)
        }
        return out
    }

    /**
     * S3：四组矛盾，逐组出红。只在真的撞上时出——合法读数一条不出（少判）。
     *
     * 「无触发」用的是 [PrepuceCoronaReading.trigger] 为 null：给了触发或个体设定，
     * 这四组里的前三组就不判（第四组环切×回缩没有例外口：804 的判据③不认触发）。
     */
    fun checkClaims(read: PrepuceCoronaReading): List<PrepuceFinding> {
        val out = ArrayList<PrepuceFinding>(4)
        val noTrigger = read.trigger == null
        if (noTrigger && read.coverage == CoverageTier.FULL_COVER && read.retract == RetractTier.FULL) {
            out += PrepuceFinding(
                Verdict.DENY,
                CODE_FULLCOVER_RETRACT,
                WHY_FULLCOVER_RETRACT + "（本次：完全覆盖＋可完全回缩）",
            )
        }
        if (noTrigger && (read.orifice == OrificeTier.TIGHT || read.retract == RetractTier.NONE)) {
            out += PrepuceFinding(
                Verdict.DENY,
                CODE_TIGHT_NO_TRIGGER,
                WHY_TIGHT_NO_TRIGGER + "（本次：口紧或不可回缩）",
            )
        }
        if (read.coverage == CoverageTier.FULL_COVER && read.sulcusCoverage == SulcusCoverageTier.EXPOSED) {
            out += PrepuceFinding(
                Verdict.DENY,
                CODE_SULCUS_EXPOSED,
                WHY_SULCUS_EXPOSED + "（本次：完全覆盖＋沟全露）",
            )
        }
        if (read.circ is CircState.Circumcised && read.retract != RetractTier.NONE) {
            out += PrepuceFinding(
                Verdict.DENY,
                CODE_CIRC_RETRACT,
                WHY_CIRC_RETRACT + "（本次：环切后＋" + read.retract.label + "）",
            )
        }
        return out
    }

    /**
     * S4：一段描述里的四类误写，加一条「完全外翻且无褶」的无触发断言。
     *
     * [hasTrigger] 由调用方从读数里取；给了触发，无褶断言不判（763 的「除非」）。
     * 误写四条**不看触发**：冠沟颠倒、第二层龟头、关节、丘疹当结构，给了触发也还是写错。
     */
    fun auditText(text: String, hasTrigger: Boolean = false): List<PrepuceFinding> {
        val out = ArrayList<PrepuceFinding>(4)
        val normalized = MisfitRule.normalize(text)
        PrepuceCoronaCatalog.MISFITS.forEach { rule ->
            if (rule.matches(normalized)) {
                out += PrepuceFinding(Verdict.DENY, rule.kind.code, rule.kind.why)
            }
        }
        if (!hasTrigger && normalized.contains("完全外翻") && normalized.contains("无褶")) {
            out += PrepuceFinding(Verdict.DENY, CODE_SMOOTH_NO_TRIGGER, WHY_SMOOTH_NO_TRIGGER)
        }
        return out
    }

    /** 站序：只认钉死的那一条，多一站、少一站、换次序都红。 */
    fun checkOrder(stations: List<StructStation>): List<PrepuceFinding> {
        if (stations == StructStation.PINNED) return emptyList()
        val first = stations.indices.firstOrNull { stations[it] != StructStation.PINNED.getOrNull(it) }
        val where = if (first == null) "多出一站" else "第 " + (first + 1) + " 站应为「" +
            StructStation.PINNED[first].label + "」"
        return listOf(PrepuceFinding(Verdict.DENY, CODE_ORDER, WHY_ORDER + "（" + where + "）"))
    }

    /** 生成前总判：站序 → 矛盾 → 误写。次序固定，同一份读数两次跑结论逐字一致。 */
    fun check(read: PrepuceCoronaReading): List<PrepuceFinding> =
        checkOrder(read.stations) + checkClaims(read) + auditText(read.note, read.trigger != null)

    /** 一行汇总：过／须核／红 各几条。 */
    fun summary(findings: List<PrepuceFinding>): String {
        val pass = findings.count { it.verdict == Verdict.PASS }
        val check = findings.count { it.verdict == Verdict.NEED_CHECK }
        val deny = findings.count { it.verdict == Verdict.DENY }
        return "汇总：过 " + pass + "／须核 " + check + "／红 " + deny
    }
}
