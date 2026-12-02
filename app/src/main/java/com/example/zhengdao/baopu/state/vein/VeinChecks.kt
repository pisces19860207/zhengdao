// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 判据：S2–S6 的机器落点（S1 在 [VeinClaim.of] 的构造器里）。
//
// · S2 非零档须 ≥2 驱动因（无因 ⇒ 红）；
// · S3 静脉本身不搏动：写「跳」必须标来源（相邻动脉／组织传递／手指脉搏）；
// · S4 敏感度缺驱动不许非零（且驱动必须适用于该区、不得超过该区上限）；
// · S5 三条矛盾：口缘较敏＋完全外翻／环切后口缘仍非零／龟头高敏＋长期外露无脱敏说明；
// · S6 位置断言：包皮口不得写成主干／多选最强一支排最前／环状须标「少见」。
//
// 只回答「红不红、为什么红」：不修断言、不排序、不补驱动。判据替调用方改正，
// 就永远看不见调用方错在哪——这是本包与 995 判据的分工同一条。
// 零 IO、零时钟、零随机：同一份输入跑两遍，结论逐字一致。
package com.example.zhengdao.baopu.state.vein

import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.stimulus.LongTermAdaptation

internal object VeinChecks {

    /** S2 的门槛：非零档至少两条驱动因。 */
    const val REQUIRED_VEIN_DRIVERS: Int = 2

    const val S1_VISIBLE: String = "V-S1-VISIBLE"
    const val S2_DRIVERS: String = "V-S2-DRIVERS"
    const val S3_PULSE: String = "V-S3-PULSE"
    const val S3_MISMATCH: String = "V-S3-MISMATCH"
    const val S3_ORPHAN: String = "V-S3-ORPHAN"
    const val S4_NODRIVER: String = "V-S4-NODRIVER"
    const val S4_WRONGDRIVER: String = "V-S4-WRONGDRIVER"
    const val S4_CEILING: String = "V-S4-CEILING"
    const val S5_EVERT: String = "V-S5-EVERT"
    const val S5_CIRC: String = "V-S5-CIRC"
    const val S5_GLANS: String = "V-S5-GLANS"
    const val S6_TRUNK: String = "V-S6-TRUNK"
    const val S6_ORDER: String = "V-S6-ORDER"
    const val S6_RING: String = "V-S6-RING"

    /**
     * 全量判定。次序固定：S2 → S3 → S1（须核）→ S4（逐区）→ S5 → S6。
     * 空表＝绿（夹具 F4 的判据就是「一条都不出」）。
     */
    fun review(
        claim: VeinClaim,
        sens: List<SensClaim> = emptyList(),
        facts: PrepuceFacts = PrepuceFacts(),
    ): List<VeinFinding> {
        val out = ArrayList<VeinFinding>(8)
        drivers(claim)?.let { out += it }
        out += pulse(claim)
        visibleAgreement(claim)?.let { out += it }
        sens.forEach { out += sensFindings(it) }
        out += contradictions(claim, sens, facts)
        out += posture(claim)
        return out
    }

    /** 三态合成：一红顶万绿，一条须核压过全绿。 */
    fun verdictOf(findings: List<VeinFinding>): Verdict = when {
        findings.any { it.verdict == Verdict.DENY } -> Verdict.DENY
        findings.any { it.verdict == Verdict.NEED_CHECK } -> Verdict.NEED_CHECK
        else -> Verdict.PASS
    }

    fun verdict(claim: VeinClaim, sens: List<SensClaim>, facts: PrepuceFacts): Verdict =
        verdictOf(review(claim, sens, facts))

    // ── S2 驱动 ────────────────────────────────────────────────────────────

    private fun drivers(claim: VeinClaim): VeinFinding? {
        if (!claim.anyNonZero) return null
        val need = REQUIRED_VEIN_DRIVERS
        if (claim.drivers.size >= need) return null
        val actual = if (claim.drivers.isEmpty()) "无因" else claim.driverLabels()
        return VeinFinding(
            Verdict.DENY,
            S2_DRIVERS,
            "非零档须 ≥" + need + " 条驱动因（皮厚／黏膜·角化／暴露时长／充血／个体差异／年龄），" +
                "实际 " + claim.drivers.size + " 条（" + actual + "）：显度「" + claim.prominence.label + "」不是凭空来的",
        )
    }

    // ── S3 搏动 ────────────────────────────────────────────────────────────

    private fun pulse(claim: VeinClaim): List<VeinFinding> {
        val out = ArrayList<VeinFinding>(2)
        val hit = VeinGuard.pulseHit(claim.note)
        val declared = claim.pulse
        if ((hit != null || declared > 0) && claim.pulseSource == null) {
            val said = if (hit != null) "描写命中「" + hit + "」" else "搏动档＝" + claim.wordOf(VeinDimension.PULSE)
            out += VeinFinding(
                Verdict.DENY,
                S3_PULSE,
                "静脉本身不搏动：" + said + "，却没标来源（相邻动脉／组织传递／手指脉搏）——标不出来就不该写",
            )
        }
        if (hit != null && declared == 0 && claim.pulseSource != null) {
            out += VeinFinding(
                Verdict.NEED_CHECK,
                S3_MISMATCH,
                "描写写了「" + hit + "」、来源也标了，但搏动档还是 0：要么档漏记，要么那句该删",
            )
        }
        if (claim.pulseSource != null && declared == 0 && hit == null) {
            out += VeinFinding(
                Verdict.NEED_CHECK,
                S3_ORPHAN,
                "给了搏动来源（" + claim.pulseSource.label + "）却没有搏动：来源悬空，请核",
            )
        }
        return out
    }

    // ── S1 两轴自洽（须核，不判红）─────────────────────────────────────────

    private fun visibleAgreement(claim: VeinClaim): VeinFinding? {
        val visible = claim.levelOf(VeinDimension.VISIBLE)
        val range = VeinCatalog.visibleRangeOf(claim.prominence)
        if (visible in range) return null
        return VeinFinding(
            Verdict.NEED_CHECK,
            S1_VISIBLE,
            "显度「" + claim.prominence.label + "」与可见档「" + claim.wordOf(VeinDimension.VISIBLE) +
                "」不一致：这两轴说的是同一件事，请核",
        )
    }

    // ── S4 分区敏感度 ──────────────────────────────────────────────────────

    private fun sensFindings(claim: SensClaim): List<VeinFinding> {
        if (!claim.nonzero) return emptyList()
        val out = ArrayList<VeinFinding>(2)
        val legal = VeinCatalog.legalDriversOf(claim.zone)
        val head = claim.zone.label + "＝" + claim.grade.label + " 非零"
        when {
            claim.drivers.isEmpty() -> out += VeinFinding(
                Verdict.DENY,
                S4_NODRIVER,
                head + "却一条驱动都没有：敏感度不许凭空给",
            )
            claim.drivers.none { it in legal } -> out += VeinFinding(
                Verdict.DENY,
                S4_WRONGDRIVER,
                head + "用的因（" + claim.driverLabels() + "）不适用于本区：本区可用 " +
                    legal.map { it.label }.sorted().joinToString("／"),
            )
        }
        val ceiling = VeinCatalog.ceilingOf(claim.zone)
        if (claim.grade.level > ceiling) {
            out += VeinFinding(
                Verdict.DENY,
                S4_CEILING,
                head + "超过本区上限「" + SensGrade.entries[ceiling].label + "」：" +
                    VeinCatalog.specOf(claim.zone).anchor,
            )
        }
        return out
    }

    // ── S5 三条矛盾 ────────────────────────────────────────────────────────

    private fun contradictions(
        claim: VeinClaim,
        sens: List<SensClaim>,
        facts: PrepuceFacts,
    ): List<VeinFinding> {
        val out = ArrayList<VeinFinding>(3)
        val rim = sens.firstOrNull { it.zone == SensZone.PREPUCE_ORIFICE }
        val evert = VeinGuard.evertHit(claim.note)
        if (rim != null && evert != null && rim.grade.level >= SensGrade.KEEN.level) {
            out += VeinFinding(
                Verdict.DENY,
                S5_EVERT,
                "口缘写着「" + rim.grade.label + "」又写「" + evert + "」：" + VeinGuard.EVERT_CONFLICT,
            )
        }
        if (facts.circumcised && rim != null && rim.nonzero) {
            out += VeinFinding(
                Verdict.DENY,
                S5_CIRC,
                "环切后包皮口缘已经不在了：" + rim.zone.label + "＝" + rim.grade.label +
                    " 这一笔无处安放（要写敏感，只能写剩下的区）",
            )
        }
        val glans = sens.firstOrNull { it.zone == SensZone.GLANS }
        if (glans != null && !facts.hasDesensitizationNote) {
            val ceiling = LongTermAdaptation.baselineAfter(SensGrade.SHARP.level, facts.exposure)
            if (glans.grade.level > ceiling) {
                out += VeinFinding(
                    Verdict.DENY,
                    S5_GLANS,
                    "龟头写着「" + glans.grade.label + "」、长期外露档＝" + facts.exposure +
                        "，却没有脱敏说明：734 长期适应最多降一档（本档上限「" +
                        SensGrade.entries[ceiling].label + "」），降不下来就得写清为什么",
                )
            }
        }
        return out
    }

    // ── S6 位置断言 ────────────────────────────────────────────────────────

    private fun posture(claim: VeinClaim): List<VeinFinding> {
        val out = ArrayList<VeinFinding>(3)
        if (claim.sites.contains(VeinSite.PREPUCE_ORIFICE) && claim.sites.contains(VeinSite.DORSAL_TRUNK)) {
            out += VeinFinding(
                Verdict.DENY,
                S6_TRUNK,
                "位置断言错：包皮口没有主干——主干止于冠后，口外只有末支与侧支（当前 " +
                    claim.siteLabels() + "）",
            )
        }
        if (!claim.sitesInOrder) {
            val fixed = claim.sites.sortedBy { it.rank }.joinToString(">") { it.label }
            out += VeinFinding(
                Verdict.DENY,
                S6_ORDER,
                "多选时最强一支排最前：当前 " + claim.siteLabels() + "，按从属序应为 " + fixed,
            )
        }
        if (claim.course == VeinCourse.RING && !claim.rareMarked) {
            out += VeinFinding(
                Verdict.DENY,
                S6_RING,
                "环状走向须标「" + VeinGuard.RARE_MARK + "」：环状是少数情形，不标就等于说它常见",
            )
        }
        return out
    }
}
