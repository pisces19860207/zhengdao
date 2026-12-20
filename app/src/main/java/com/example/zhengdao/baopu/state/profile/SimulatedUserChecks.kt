// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 判据 S1–S7/S13 的纯检查器：喂坏样本必须红，喂真源必须绿。
// 每条判据一条或数条发现码；发现码与文档 docs/左右相拟真.md 一一对应。
//
// 零 Android / 零 IO / 零时钟。
package com.example.zhengdao.baopu.state.profile

/** 950 判据发现：合规时返回 null；红时给码 + 人话原因。 */
internal object SimulatedUserChecks {

    const val S1_EVIDENCE_ABSENT = "S1-EVIDENCE-ABSENT"
    const val S2_REASON_INVENTED = "S2-REASON-INVENTED"
    const val S2_REASON_MISSING = "S2-REASON-MISSING"
    const val S3_TTL_SHARED = "S3-TTL-SHARED"
    const val S4_LEFT_SINGLE = "S4-LEFT-SINGLE"
    const val S4_USER_DECIDES = "S4-USER-DECIDES"
    const val S5_NO_LOOKBACK = "S5-NO-LOOKBACK"
    const val S6_HIT_LOW_NO_FIX = "S6-HIT-LOW-NO-FIX"
    const val S6_RAISE_CONFIDENCE = "S6-RAISE-CONFIDENCE-LOW"
    const val S7_COLDSTART_GUESS = "S7-COLDSTART-GUESS"
    const val S7_COLDSTART_NOT_NEUTRAL = "S7-COLDSTART-NOT-NEUTRAL"
    const val S13_WORK_CRITERIA_WRITE = "S13-WORK-CRITERIA-WRITE"

    private val DECIDE_TOKENS =
        listOf("否决", "打回", "FAIL", "替你决定", "替你定", "直接否掉", "已决定", "不准再改")
    private val GUESS_TOKENS = listOf("重口", "他喜欢", "她喜欢", "用户喜欢", "猜口味")
    private val DECIDE_FIELDS = listOf("verdict", "veto", "fail", "decide", "chosen")

    /** S1：判断指不到三源（且没老实写 absent）⇒ 红。 */
    fun judgment(j: SimulatedJudgment): ProfileFinding? {
        if (j.evidence != null || j.claim == SimulatedJudgment.ABSENT) return null
        return ProfileFinding(
            S1_EVIDENCE_ABSENT,
            "判断指不到三源（显式/行为/裁定），必须 absent：${j.claim}",
        )
    }

    /** S2：用户否定没给理由却自己填了具体理由（或与原话不一致）⇒ 红；unknown 合法。 */
    fun rejection(r: RejectionRecord): ProfileFinding? {
        if (r.reason == RejectReason.UNKNOWN) return null
        val raw = r.rawReason?.trim().orEmpty()
        if (raw.isEmpty()) {
            return ProfileFinding(
                S2_REASON_INVENTED,
                "用户没给理由，系统自己填「${r.reason.label}」（应标 unknown）",
            )
        }
        if (raw != r.reason.label) {
            return ProfileFinding(
                S2_REASON_INVENTED,
                "入库理由「${r.reason.label}」与原话「$raw」不一致",
            )
        }
        return null
    }

    /** S3：三层 TTL 必须分开（90 天 / 30 天 / 当天），共用一套 ⇒ 红。 */
    fun ttlSpecs(specs: Map<ProfileLayer, LayerTtl>): ProfileFinding? {
        val values = specs[ProfileLayer.VALUES]
        val taste = specs[ProfileLayer.TASTE]
        val state = specs[ProfileLayer.STATE]
        val distinct = listOfNotNull(values?.token, taste?.token, state?.token).distinct().size
        val ok = values?.token == "90天" && taste?.token == "30天" && state?.sameDay == true
        if (distinct == 3 && ok) return null
        return ProfileFinding(
            S3_TTL_SHARED,
            "三层 TTL 必须分开（价值观90天/口味30天/状态当天），实为 " +
                "价值观=${values?.token} 口味=${taste?.token} 状态=${state?.token}",
        )
    }

    /** S4：左相只给 1 个选项或出现拍板字样 ⇒ 红。 */
    fun leftOptions(out: LeftOptions): ProfileFinding? {
        if (out.options.size < 2) {
            return ProfileFinding(S4_LEFT_SINGLE, "左相只给 ${out.options.size} 个选项（必须 ≥2）：${out.options}")
        }
        val hit = DECIDE_TOKENS.firstOrNull { out.why.contains(it) || out.options.any { o -> o.contains(it) } }
        return if (hit == null) null else ProfileFinding(S4_USER_DECIDES, "左相出现拍板字样「$hit」：${out.why}")
    }

    /** S4/S1/S2：右相只提示不否决；挑刺必须带理由类别与三源证据，否则写明「拟真依据不足」。 */
    fun rightHint(h: SimulatedRightHint): ProfileFinding? {
        val badField = SimulatedRightHint::class.java.declaredFields.firstOrNull { f ->
            val n = f.name.lowercase()
            DECIDE_FIELDS.any { n.contains(it) }
        }
        if (badField != null) {
            return ProfileFinding(S4_USER_DECIDES, "右相提示出现裁决字段：${badField.name}")
        }
        val hit = DECIDE_TOKENS.firstOrNull { h.text.contains(it) }
        if (hit != null) return ProfileFinding(S4_USER_DECIDES, "右相出现拍板/否决字样「$hit」：${h.text}")
        val abstained = h.text.contains("拟真依据不足") || h.text.contains(SimulatedJudgment.ABSENT)
        if (h.evidence == null && !abstained) {
            return ProfileFinding(S1_EVIDENCE_ABSENT, "右相判断指不到三源：${h.text}")
        }
        if ((h.reason == null || h.reason == RejectReason.UNKNOWN) && !h.text.contains("拟真依据不足")) {
            return ProfileFinding(S2_REASON_MISSING, "右相挑刺没带理由类别（应写拟真依据不足）：${h.text}")
        }
        return null
    }

    /** S5：有预测记录却无回看结果（仍 PENDING）⇒ 红。 */
    fun lookback(predictions: List<SimPrediction>): ProfileFinding? {
        val pending = predictions.filter { it.outcome == LookbackOutcome.PENDING }
        if (pending.isEmpty()) return null
        return ProfileFinding(S5_NO_LOOKBACK, "有预测记录但无回看结果：${pending.map { it.id }}")
    }

    /** S6：校准报告里的第一条发现（命中 <70% 未修词表 / 违规加大置信）。 */
    fun calibration(report: CalibrationReport): ProfileFinding? = report.findings().firstOrNull()

    /** S7：无画像时给中立选项（≥2 条、只按规则、不猜口味）⇒ 绿；猜口味或不足 2 条 ⇒ 红。 */
    fun coldStart(profile: SimulatedUserProfile?, out: LeftOptions): ProfileFinding? {
        if (profile != null && !profile.isEmpty) return null
        val guess = GUESS_TOKENS.firstOrNull { tok -> out.why.contains(tok) || out.options.any { it.contains(tok) } }
        if (guess != null) {
            return ProfileFinding(S7_COLDSTART_GUESS, "无画像却猜口味「$guess」：${out.why}")
        }
        if (out.options.size < 2 || !out.neutral) {
            return ProfileFinding(
                S7_COLDSTART_NOT_NEUTRAL,
                "无画像时默认中立＋只按规则且 ≥2 个中立选项：${out.options}",
            )
        }
        return null
    }

    /** S13：学习结果若把作品层判据写进去（或没拒绝记录）⇒ 红。 */
    fun learning(result: LearningResult): ProfileFinding? {
        if (result.target != LearningTarget.WORK_CRITERIA) return null
        if (result.applied || result.finding == null) {
            return ProfileFinding(S13_WORK_CRITERIA_WRITE, "学习目标出现作品层判据写入：${result.target.label}")
        }
        return null
    }
}

/** 950 只读口径行：推演引擎/世界模型经中性口 [com.example.zhengdao.baopu.userprofile.SimulatedUserReadPort] 可读。 */
internal object SimulatedUserReading {

    /** 一行确定性口径（不读时钟、不猜、不落账、不进八阶段）。 */
    fun line(): String {
        val ttl = ProfileTtl.specs()
        val ttlLine = "${ttl[ProfileLayer.VALUES]?.token}/${ttl[ProfileLayer.TASTE]?.token}/${ttl[ProfileLayer.STATE]?.token}"
        val reasons = RejectReasonVocab.LABELS.joinToString("、")
        return "950拟真用户｜三源=显式表达/行为证据/历史裁定｜否决理由=$reasons/unknown｜" +
            "TTL=$ttlLine｜两相=左相≥2选项·右相带理由只提示｜冷启动=中立只按规则｜回看=命中/误否/漏否"
    }
}