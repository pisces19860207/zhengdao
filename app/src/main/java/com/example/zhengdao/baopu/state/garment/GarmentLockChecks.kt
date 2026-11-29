// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十九批 · K1–K7 判据：纯函数，同一段跑两遍结论逐字一致。
// K1 六态齐 · K2 无事件跳变红 · K3 禁越级 · K4 跨段继承 ·
// K5 汇总与单件一致 · K6 无过渡提示 · K7 体位与方式不设限不评价。
// 不进闸、不落库、不接渲染；唯一出口是 LockFinding.line()。
package com.example.zhengdao.baopu.state.garment

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 三值判定，severity 只用来取最严，不依赖枚举声明次序。 */
internal enum class LockVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    HINT("提示", 1),
    DENY("红", 2),
    ;

    companion object {
        fun worst(a: LockVerdict, b: LockVerdict): LockVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 一条结论。构造即过 805 的两道文字闸，出口再过一次。 */
internal data class LockFinding(
    val verdict: LockVerdict,
    val code: String,
    val why: String,
    val source: String = GARMENT_LOCK_SOURCE,
    val asOf: String = GARMENT_LOCK_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：无来源" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        BodyPartGuard.rejectMeasures(why)
        BodyPartGuard.rejectDiagnosis(why)
    }

    fun line(): String {
        val text = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        return text
    }
}

internal object GarmentLockChecks {

    const val K1_MISSING = "K1-STATE-MISSING"
    const val K2_NO_EVENT = "K2-NO-EVENT-JUMP"
    const val K3_SKIP = "K3-SKIP-LEVEL"
    const val K4_NO_INHERIT = "K4-NO-INHERIT"
    const val K5_TIER = "K5-TIER-CONFLICT"
    const val K6_TRANSITION = "K6-NO-TRANSITION"
    const val K7_JUDGE = "K7-POSTURE-JUDGEMENT"

    const val K1_OK = "K1-STATES-READY"
    const val K4_OK = "K4-INHERITED"
    const val K5_OK = "K5-TIER-MATCH"

    /** K1：表必须五件齐全、档序连续；喂坏表就出红。 */
    fun completeness(
        segment: GarmentLockSegment,
        table: Map<String, List<GarmentItemState>> = GarmentLockCatalog.ITEMS,
    ): LockFinding {
        val found = GarmentLockCatalog.issues(table)
        return if (found.isEmpty()) {
            LockFinding(
                LockVerdict.PASS,
                K1_OK,
                segment.id + "：五件共 " + GarmentLockCatalog.totalStates + " 档——裤 6／衣 6／内层 6／袜 3／鞋 3",
            )
        } else {
            LockFinding(LockVerdict.DENY, K1_MISSING, segment.id + "：" + found.joinToString("；"))
        }
    }

    /**
     * K4：本段显式开头与上段收尾不一致又没交代，就是漂移。
     * opening 为 null 时走继承，不产生不一致；只有显式改口才需要事件。
     */
    fun inheritance(segment: GarmentLockSegment): LockFinding? {
        if (!GarmentLockRuleSwitch.enforceInheritance) return null
        val previous = segment.previous ?: return null
        val opening = segment.opening ?: return null
        if (opening == previous) return null
        if (GarmentLockGuard.actionHit(segment.text) != null ||
            GarmentLockGuard.transitionOnly(segment.text)
        ) {
            return null
        }
        val detail = inheritanceDiffs(opening, previous)
        return LockFinding(
            LockVerdict.DENY,
            K4_NO_INHERIT,
            segment.id + "：本段开头与上段收尾不一致（" + detail + "），且无事件交代",
        )
    }

    /** K2：任何变档都得挂动作事件；外力＋写出来的下滑也算。 */
    fun noEvent(segment: GarmentLockSegment): LockFinding? {
        if (!GarmentLockRuleSwitch.enforceNoEvent) return null
        if (GarmentLockGuard.transitionOnly(segment.text)) return null
        val changes = GarmentLockCatalog.changes(segment)
        if (changes.isEmpty()) return null
        if (GarmentLockGuard.actionHit(segment.text) != null || GarmentLockGuard.writtenSlide(segment.text)) {
            return null
        }
        return LockFinding(
            LockVerdict.DENY,
            K2_NO_EVENT,
            segment.id + "：" + changes.joinToString("、") { it.item } + " 变档却无拽／褪／蹬／解事件",
        )
    }

    /** K3：一步跨多档要红；写了连续动作，或外力下滑写清楚了才放行。 */
    fun noSkip(segment: GarmentLockSegment): LockFinding? {
        if (!GarmentLockRuleSwitch.enforceNoSkip) return null
        if (GarmentLockGuard.transitionOnly(segment.text)) return null
        val skipped = GarmentLockCatalog.changes(segment).filter { it.distance > 1 }
        if (skipped.isEmpty()) return null
        if (GarmentLockGuard.continuousHit(segment.text) != null || GarmentLockGuard.writtenSlide(segment.text)) {
            return null
        }
        return LockFinding(
            LockVerdict.DENY,
            K3_SKIP,
            segment.id + "：" + skipped.joinToString("、") { it.item + " " + it.from + "→" + it.to } +
                " 一步越级，缺连续动作",
        )
    }

    /** K5：undressedTier 只能从单件推出，不许自报。 */
    fun tier(segment: GarmentLockSegment): LockFinding? {
        if (!GarmentLockRuleSwitch.enforceTier) return null
        val derived = GarmentLockCatalog.tierOf(segment.closing)
        if (derived == segment.declaredTier) return null
        return LockFinding(
            LockVerdict.DENY,
            K5_TIER,
            segment.id + "：自报 undressedTier=" + segment.declaredTier.label +
                "，单件推出的是 " + derived.label,
        )
    }

    /** K6：只有「接着…就脱了」这类过渡腔，给提示而非红。 */
    fun transition(segment: GarmentLockSegment): LockFinding? {
        if (!GarmentLockGuard.transitionOnly(segment.text)) return null
        if (GarmentLockCatalog.changes(segment).isEmpty()) return null
        return LockFinding(
            LockVerdict.HINT,
            K6_TRANSITION,
            segment.id + "：只用过渡词带过变档，建议补一帧看得见的连续动作",
        )
    }

    /** K7：不评价体位、不设限、不评价表演方式。 */
    fun noJudgement(segment: GarmentLockSegment): LockFinding? {
        if (!GarmentLockRuleSwitch.enforceNoJudgement) return null
        val hit = GarmentLockGuard.evaluationHit(segment.text) ?: GarmentLockGuard.postureLimitHit(segment.text)
            ?: return null
        return LockFinding(
            LockVerdict.DENY,
            K7_JUDGE,
            segment.id + "：叙述给体位或方式下了评价／限制（命中「" + hit + "」），本层不设限不评价",
        )
    }

    /** K1–K7 全跑，顺序固定，逐字可回放。 */
    fun all(
        segment: GarmentLockSegment,
        table: Map<String, List<GarmentItemState>> = GarmentLockCatalog.ITEMS,
    ): List<LockFinding> = buildList {
        add(completeness(segment, table))
        inheritance(segment)?.let { add(it) }
        noEvent(segment)?.let { add(it) }
        noSkip(segment)?.let { add(it) }
        tier(segment)?.let { add(it) }
        transition(segment)?.let { add(it) }
        noJudgement(segment)?.let { add(it) }
    }

    fun verdictOf(findings: List<LockFinding>): LockVerdict =
        findings.fold(LockVerdict.PASS) { acc, finding -> LockVerdict.worst(acc, finding.verdict) }

    fun verdict(segment: GarmentLockSegment): LockVerdict = verdictOf(all(segment))

    /** 非通过码：夹具与变异都只看这些，PASS 码不参与判红。 */
    fun issueCodes(findings: List<LockFinding>): List<String> =
        findings.filter { it.verdict != LockVerdict.PASS }.map { it.code }

    /** 一行汇总：通过／提示／红各几条。 */
    fun summary(findings: List<LockFinding>): String {
        val pass = findings.count { it.verdict == LockVerdict.PASS }
        val hint = findings.count { it.verdict == LockVerdict.HINT }
        val deny = findings.count { it.verdict == LockVerdict.DENY }
        return "通过 " + pass + "／提示 " + hint + "／红 " + deny
    }

    /** 一段账的唯一出口：逐条结论都过 805 的文字闸。 */
    fun sceneLine(
        segment: GarmentLockSegment,
        table: Map<String, List<GarmentItemState>> = GarmentLockCatalog.ITEMS,
    ): String {
        val findings = all(segment, table)
        val text = segment.id + "｜" + summary(findings) + "\n" +
            findings.joinToString("\n") { it.line() }
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        return text
    }

    private fun inheritanceDiffs(
        opening: GarmentLockSnapshot,
        previous: GarmentLockSnapshot,
    ): String {
        val parts = mutableListOf<String>()
        if (opening.pants != previous.pants) parts.add("pants " + previous.pants.label + "→" + opening.pants.label)
        if (opening.top != previous.top) parts.add("top " + previous.top.label + "→" + opening.top.label)
        if (opening.underwear != previous.underwear) {
            parts.add("underwear " + previous.underwear.label + "→" + opening.underwear.label)
        }
        if (opening.socks != previous.socks) parts.add("socks " + previous.socks.label + "→" + opening.socks.label)
        if (opening.shoes != previous.shoes) parts.add("shoes " + previous.shoes.label + "→" + opening.shoes.label)
        return parts.joinToString("、")
    }
}
