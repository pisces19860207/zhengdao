// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 判据：S1–S11 ＋ A1–A4 ＋ C1–C5 的机器落点。
// 只回答「红不红、为什么红」：不修断言、不排序、不补档。判据替调用方改正，
// 就永远看不见调用方错在哪——与 995/1009 的分工同一条。
// 零 IO、零时钟、零随机：同一份输入跑两遍，结论逐字一致。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.bodyparts.Verdict

internal object HairChecks {

    const val S1_COMPLETE: String = "H-S1-COMPLETE"
    const val S2_AXES: String = "H-S2-AXES"
    const val S3_NUMERIC: String = "H-S3-NUMERIC"
    const val S4_CROSS: String = "H-S4-CROSS"
    const val S5_GRADE_ONLY: String = "H-S5-GRADE-ONLY"
    const val S8_FORM_LIMIT: String = "H-S8-FORM-LIMIT"
    const val S9_TABLE: String = "H-S9-TABLE"
    const val S10_ABSENT: String = "H-S10-ABSENT"
    const val S11_OFF_TABLE: String = "H-S11-OFF-TABLE"
    const val A1_CLAIM: String = "H-A1-CLAIM"
    const val A2_VAGUE: String = "H-A2-VAGUE"
    const val A3_TIDY_ONLY: String = "H-A3-TIDY-ONLY"
    const val A4_ODOR: String = "H-A4-ODOR"
    const val C1_NO_STUBBLE: String = "C-HAIR-NO-STUBBLE"
    const val C2_SHAVED_DENSE: String = "C-HAIR-SHAVED-DENSE"
    const val C3_NATURAL_TIDY: String = "C-HAIR-NATURAL-TIDY"
    const val C4_SEASON_DEGREE: String = "C-HAIR-SEASON-DEGREE"
    const val C5_SENS_COPY: String = "C-TRIGGER-SENS-COPY"

    /** 全量判定，次序固定，便于夹具逐条对号。 */
    fun review(claim: HairClaim): List<HairFinding> {
        val out = ArrayList<HairFinding>(16)
        completeness(claim)?.let { out += it }
        out += axisSeparation(claim)
        out += seasonNumeric(claim)
        out += triggerCross(claim)
        gradeOnly(claim)?.let { out += it }
        formLimit(claim)?.let { out += it }
        out += absences(claim)
        out += inertia(claim)
        out += contradictions(claim)
        tableLock(out.map { it.code })?.let { out += it }
        return out
    }

    /** 三态合成：一红顶万绿。 */
    fun verdictOf(findings: List<HairFinding>): Verdict = when {
        findings.any { it.verdict == Verdict.DENY } -> Verdict.DENY
        findings.any { it.verdict == Verdict.NEED_CHECK } -> Verdict.NEED_CHECK
        else -> Verdict.PASS
    }

    private fun deny(code: String, why: String): HairFinding = HairFinding(Verdict.DENY, code, why)

    // ── S1 三件齐 ─────────────────────────────────────────────────────────

    private fun completeness(claim: HairClaim): HairFinding? {
        val groups = listOf(
            "体毛" to listOf(claim.density, claim.shape, claim.edge, claim.sites, claim.odor),
            "季节时段" to listOf(claim.seasonTime),
            "刺激部位" to listOf(claim.trigger),
        )
        val missing = groups.filter { (_, fields) -> fields.any { it.isAbsent } }.map { it.first }
        if (missing.isEmpty()) return null
        return deny(
            S1_COMPLETE,
            "S1 三件齐：体毛（分布／形状／边界／位点／体味）＋季节时段＋刺激部位，缺 " +
                missing.joinToString("、") + "——不许拿默认档凑",
        )
    }

    // ── S2 两轴分开（V1 摘掉这一句即红）──────────────────────────────────

    private fun axisSeparation(claim: HairClaim): List<HairFinding> {
        if (!claim.density.isAbsent && !claim.edge.isAbsent) return emptyList()
        val half = if (claim.density.isAbsent && claim.edge.isAbsent) "两轴都没给" else
            if (claim.density.isAbsent) "缺分布形态（无／稀／中／密）" else "缺边界形状（自然／整齐／剃过／留茬）"
        return listOf(
            deny(
                S2_AXES,
                "S2 分布与边界是两轴：浓密说的是毛，剃过／留茬说的是人。" + half + "——合成一轴就写不出「剃过」",
            ),
        )
    }

    // ── S3 季节时段零数值（V2 把 degreeHit 放行即红）──────────────────────

    private fun seasonNumeric(claim: HairClaim): List<HairFinding> {
        val st = claim.seasonTime.value ?: return emptyList()
        val hit = HairGuard.degreeHit(st.note) ?: return emptyList()
        return listOf(
            deny(S3_NUMERIC, "S3 季节时段只写相对常态 ±1 档，描写里出现度数「" + hit + "」"),
            deny(C4_SEASON_DEGREE, HairCatalog.CONTRADICTIONS.first { it.code == C4_SEASON_DEGREE }.rule),
        )
    }

    // ── S4 与 sens 交叉不等同（V3 把 isSensCopy 放行即红）─────────────────

    private fun triggerCross(claim: HairClaim): List<HairFinding> {
        val tr = claim.trigger.value ?: return emptyList()
        if (!HairCatalog.isSensCopy(tr.sites)) return emptyList()
        return listOf(
            deny(
                S4_CROSS,
                "S4 triggerSite 照抄了 sens 排序（" + tr.labels() + "）：高敏区不等于高刺激区，两条轴不许合成一条",
            ),
            deny(C5_SENS_COPY, HairCatalog.CONTRADICTIONS.first { it.code == C5_SENS_COPY }.rule),
        )
    }

    /** S5 只给档：描写句里不许带数字（档名一律汉字）。 */
    private fun gradeOnly(claim: HairClaim): HairFinding? {
        val at = HairGuard.digitAt(claim.note)
        if (at < 0) return null
        return deny(S5_GRADE_ONLY, "S5（912）对外只给档：" + HairGuard.DIGIT_REJECT + "（描写第 " + (at + 1) + " 字）")
    }

    /** S8 形态档不多于 4＋4：闭集之外的说法一律表外。 */
    private fun formLimit(claim: HairClaim): HairFinding? {
        val hit = HairGuard.offTableHit(claim.note) ?: return null
        return deny(
            S8_FORM_LIMIT,
            HairGuard.S8_REJECT + "（命中「" + hit + "」；分布只许无／稀／中／密，边界只许自然／整齐／剃过／留茬）",
        )
    }

    // ── S10/S11 缺席 ──────────────────────────────────────────────────────

    private fun absences(claim: HairClaim): List<HairFinding> {
        val all = listOf(
            "分布形态" to claim.density,
            "形状轮廓" to claim.shape,
            "边界形状" to claim.edge,
            "分布位点" to claim.sites,
            "体味" to claim.odor,
            "季节时段" to claim.seasonTime,
            "刺激部位" to claim.trigger,
        )
        return all.filter { it.second.isAbsent }.map { (name, field) ->
            val kind = field.absence!!
            if (kind == Absence.UNDECLARED) {
                deny(S10_ABSENT, name + "＝absent(未声明)：缺口就报缺，不许 AI 补一个看起来合理的档")
            } else {
                deny(S11_OFF_TABLE, name + "＝absent(表外)：闭集之外的说法不进档表")
            }
        }
    }

    // ── A1–A4 反惯性 ──────────────────────────────────────────────────────

    private fun inertia(claim: HairClaim): List<HairFinding> =
        a1Claims(claim) + a2Vague(claim) + a3TidyOnly(claim) + a4Odor(claim)

    /** A1 三条宣称各自要有对应声明。 */
    private fun a1Claims(claim: HairClaim): List<HairFinding> {
        val out = ArrayList<HairFinding>(3)
        HairGuard.trimHit(claim.note)?.let { hit ->
            if (claim.edge.value != EdgeGrade.TIDY) {
                out += deny(A1_CLAIM, HairGuard.A1_REJECT + "：写了「" + hit + "」却没声明边界＝整齐")
            }
        }
        HairGuard.smoothHit(claim.note)?.let { hit ->
            if (claim.edge.value != EdgeGrade.SHAVED) {
                out += deny(A1_CLAIM, HairGuard.A1_REJECT + "：写了「" + hit + "」却没声明边界＝剃过")
            }
        }
        HairGuard.cleanHit(claim.note)?.let { hit ->
            if (claim.odor.isAbsent || claim.hygieneNote.isNullOrBlank()) {
                out += deny(A1_CLAIM, HairGuard.A1_REJECT + "：写了「" + hit + "」却没有体味档与维护说明")
            }
        }
        return out
    }

    /** A2 含糊方位。 */
    private fun a2Vague(claim: HairClaim): List<HairFinding> {
        val hit = HairGuard.vagueHit(claim.note) ?: return emptyList()
        val sites = claim.sites.value
        if (sites != null && sites.any { it in HairCatalog.NON_TYPICAL_SITES }) return emptyList()
        return listOf(deny(A2_VAGUE, HairGuard.A2_REJECT + "（只写了「" + hit + "」）"))
    }

    /** A3 笼统形态。 */
    private fun a3TidyOnly(claim: HairClaim): List<HairFinding> {
        val hit = HairGuard.tidyOnlyHit(claim.note) ?: return emptyList()
        if (HairGuard.directionHit(claim.note) != null && HairGuard.unevenHit(claim.note) != null) return emptyList()
        return listOf(deny(A3_TIDY_ONLY, HairGuard.A3_REJECT + "（只有「" + hit + "」）"))
    }

    /** A4 体味缺档或默认无味。 */
    private fun a4Odor(claim: HairClaim): List<HairFinding> =
        if (claim.odor.isAbsent || HairGuard.noOdorHit(claim.note) != null) {
            listOf(deny(A4_ODOR, HairGuard.A4_REJECT))
        } else emptyList()

    // ── C1–C5 矛盾组合 ────────────────────────────────────────────────────

    private fun contradictions(claim: HairClaim): List<HairFinding> {
        val out = ArrayList<HairFinding>(3)
        val density = claim.density.value
        val edge = claim.edge.value
        if (density == DensityGrade.NONE && edge == EdgeGrade.STUBBLE) {
            out += deny(C1_NO_STUBBLE, HairCatalog.CONTRADICTIONS.first { it.code == C1_NO_STUBBLE }.rule)
        }
        if (density == DensityGrade.DENSE && edge == EdgeGrade.SHAVED) {
            out += deny(C2_SHAVED_DENSE, HairCatalog.CONTRADICTIONS.first { it.code == C2_SHAVED_DENSE }.rule)
        }
        if (HairGuard.naturalHit(claim.note) != null && HairGuard.neatHit(claim.note) != null) {
            out += deny(C3_NATURAL_TIDY, HairCatalog.CONTRADICTIONS.first { it.code == C3_NATURAL_TIDY }.rule)
        }
        return out
    }

    /**
     * S9 的机读侧：判据里冒出表外 C- 代码＝表与代码脱节。
     * 「≥5 条且各有夹具」那一半在测试侧的 HairCatalogTest 里逐条核对（夹具是测试侧的东西）。
     */
    internal fun tableLock(codes: List<String>): HairFinding? {
        val known = HairCatalog.CONTRADICTIONS.map { it.code }.toSet()
        val stray = codes.filter { it.startsWith("C-") && it !in known }
        if (stray.isEmpty()) return null
        return deny(S9_TABLE, "矛盾组合表里没有这条代码：" + stray.joinToString("、"))
    }
}
