// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：判定入口（三态出口）。
// 本文件零浮点声明：所有几何读数留在 SelfContactGeometry 与 790 的采样器里，出口只带档与整数。
// 管线固定五步：部位对 → 受限绑手 → 731 区态交叉 → 655 跨距闭式 → 790 采样＋四项诊断 → 出口。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.ArmAttempt
import com.example.zhengdao.baopu.state.bearing.BearingOutcome
import com.example.zhengdao.baopu.state.bearing.BearingReachState
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.geometry.SegmentProxy
import com.example.zhengdao.baopu.state.geometry.Violation
import com.example.zhengdao.baopu.state.geometry.ViolationKind
import com.example.zhengdao.baopu.state.geometry.ViolationUnit
import com.example.zhengdao.baopu.state.zone.ZoneState
import java.util.Locale

/** 与 731 区态的交叉校验：区态说这个面不能碰，就不许给接触（判据 S3）。 */
internal object SelfContactZoneGate {

    const val CLING_TIGHT: Int = 3
    const val FLATTEN_FLAT: Int = 3

    const val SOURCE_CLING: String =
        "工程假设○：731 pose.cling=3（730 ClingGrade「紧贴」）＝该面已被他物紧贴占满，主动手插不进这一面；非事实底盘"
    const val SOURCE_FLATTEN: String =
        "工程假设○：727 pose.flatten=3（完全压扁）＝无体积可握，故「握住」这一模式被判阻断；非事实底盘"

    /** 一次区态校验的读数：阻断与缺席分开记，谁也不许被另一方吞掉。 */
    data class ZoneGate(
        val blockedBy: List<String>,
        val absences: List<SelfContactAbsence>,
        val detail: String,
    ) {
        val passed: Boolean get() = blockedBy.isEmpty() && absences.isEmpty()
    }

    fun gate(zoneState: ZoneState?, zoneReach: BearingOutcome?, mode: ContactMode): ZoneGate {
        val blocked = ArrayList<String>()
        val missing = ArrayList<SelfContactAbsence>()
        val why = ArrayList<String>()
        if (zoneState == null) {
            missing.add(
                SelfContactAbsence("731 区态", "731", "目标为区但未注入 731 区态：不猜区态、不补默认"),
            )
        } else {
            val cling = zoneState.pose.cling
            if (cling == null) {
                missing.add(
                    SelfContactAbsence("pose.cling", "686/730", "贴合档缺席（686 腔隙与 730 贴合均无读数）：不补默认零"),
                )
            } else if (cling >= CLING_TIGHT) {
                blocked.add(SelfContactBlocked.ZONE_CLUNG_TIGHT)
                why.add("731 pose.cling=紧贴(3)：该面已被紧贴占用（$SOURCE_CLING）")
            }
            if (mode == ContactMode.SQUEEZE) {
                val flatten = zoneState.pose.flatten
                if (flatten == null) {
                    missing.add(
                        SelfContactAbsence("pose.flatten", "727", "压扁档缺席（727 无作用点）：握住的资格无法判"),
                    )
                } else if (flatten >= FLATTEN_FLAT) {
                    blocked.add(SelfContactBlocked.ZONE_FLATTENED)
                    why.add("731 pose.flatten=完全压扁(3)：无体积可握（$SOURCE_FLATTEN）")
                }
            }
        }
        if (zoneReach is BearingOutcome.Judged) {
            val verdict = zoneReach.verdict
            if (verdict.state == BearingReachState.UNREACHABLE) {
                val kinds = verdict.path.blockedBy.ifEmpty { listOf(SelfContactBlocked.ZONE_UNREACHABLE) }
                blocked.addAll(kinds)
                why.add("790 区级方位可达判 UNREACHABLE：${verdict.path.detail}")
            }
        }
        return ZoneGate(blocked.distinct(), missing, why.joinToString("；"))
    }
}

/** 受限只减不增：受限结果与未受限结果取「不优于」的那个，结构上不可能变好（判据 S4）。 */
internal object SelfContactMonotonic {

    fun rank(outcome: SelfContactOutcome): Int = when (outcome) {
        is SelfContactOutcome.Reached -> 2
        is SelfContactOutcome.Insufficient -> 1
        is SelfContactOutcome.Blocked -> 0
    }

    /** 取较差者：受限结果比未受限结果更差 ⇒ 用受限结果；严格更好 ⇒ 保留未受限结果（不许凭空变好）。 */
    fun worseOf(base: SelfContactOutcome, restricted: SelfContactOutcome): SelfContactOutcome =
        if (rank(restricted) > rank(base)) base else restricted

    /** 反例探测器（夹具用）：受限后反而更好 ⇒ 非空。 */
    fun violations(base: SelfContactOutcome, restricted: SelfContactOutcome): List<String> =
        if (rank(restricted) > rank(base)) {
            listOf("受限后可达性反而提高（${rank(base)}→${rank(restricted)}）：${describe(base)} → ${describe(restricted)}")
        } else {
            emptyList()
        }

    fun describe(outcome: SelfContactOutcome): String = when (outcome) {
        is SelfContactOutcome.Reached -> "可达(${outcome.reading.area.label}/${outcome.reading.pressure.label})"
        is SelfContactOutcome.Blocked -> "不可达(${outcome.blockage.blockedBy.joinToString()})"
        is SelfContactOutcome.Insufficient -> "条件不足(${outcome.absences.size} 项缺席)"
    }
}

/** 自接触判定入口。纯函数：同输入同结论，零随机、零时钟、零 IO。 */
internal object SelfContactJudge {

    /** 阻断类的固定优先序（与 790 的 KIND_ORDER 同序，越限最前）。 */
    private val KIND_ORDER = listOf(
        ViolationKind.LIMIT_EXCEEDED.name,
        ViolationKind.SELF_COLLISION.name,
        ViolationKind.GROUND_PENETRATION.name,
        ViolationKind.SAND_PENETRATION.name,
    )

    /**
     * 对外唯一入口。受限与未受限各算一遍再取较差者——「只减不增」不靠调用方自觉。
     */
    fun judge(
        body: BodyState,
        env: Environment,
        request: SelfContactRequest,
        zoneState: ZoneState? = null,
        zoneReach: BearingOutcome? = null,
        restriction: SelfContactRestriction = SelfContactRestrictions.NONE,
    ): SelfContactOutcome {
        val base = core(body, env, request, zoneState, zoneReach, SelfContactRestrictions.NONE)
        if (restriction.id == SelfContactRestrictions.NONE.id) return base
        val restricted = core(body, env, request, zoneState, zoneReach, restriction)
        return SelfContactMonotonic.worseOf(base, restricted)
    }

    /** 单次求解（不套单调合成）。夹具直接用它做「受限前后逐条对照」，免得被合成层掩盖。 */
    fun core(
        body: BodyState,
        env: Environment,
        request: SelfContactRequest,
        zoneState: ZoneState?,
        zoneReach: BearingOutcome?,
        restriction: SelfContactRestriction,
    ): SelfContactOutcome {
        val given = request.ref
        when (val status = SelfContactPairs.statusOf(request.part, request.target, body)) {
            is PairStatus.Supported -> Unit
            is PairStatus.NotInOrder -> return insufficient(given, "部位对", null, status.reason)
            is PairStatus.UnknownTarget -> return insufficient(given, "目标", null, status.reason)
        }
        if (request.part in restriction.boundParts) {
            return SelfContactOutcome.Blocked(
                blockage(
                    request,
                    listOf(SelfContactBlocked.RESTRICTION_BOUND),
                    "受限「${restriction.label}」：${request.part.label}退出可达集合（受限只减不增）",
                ),
            )
        }
        if (request.target.kind == TargetKind.ZONE) {
            val gate = SelfContactZoneGate.gate(zoneState, zoneReach, request.mode)
            if (gate.blockedBy.isNotEmpty()) {
                return SelfContactOutcome.Blocked(blockage(request, gate.blockedBy, gate.detail))
            }
            if (gate.absences.isNotEmpty()) return SelfContactOutcome.Insufficient(gate.absences, given)
        }
        val side = request.part.side
            ?: return insufficient(given, "主动方侧别", null, "${request.part.label}没有侧别，无法建链")
        val instances = SelfContactGeometry.instancesOf(body, request.target)
        if (instances.isEmpty()) {
            return insufficient(given, "目标实例", "660", "660 代理体里没有『${request.target.ref}』的实例")
        }
        val candidates = instances.map { instance ->
            val point = SelfContactGeometry.contactPoint(instance.shape, request.bearing)
            val attempt = SelfContactGeometry.attempt(
                body, env, side, request.target, instance.name, point, restriction.limitFactor,
            )
            Cand(instance, attempt)
        }
        return verdictOf(request, pick(candidates).let { it to candidates.size })
    }

    // ── 候选与出口 ─────────────────────────────────────────────────────────

    private class Cand(val instance: SegmentProxy, val attempt: ArmAttempt) {
        val stateRank: Int
            get() = when {
                attempt.hasEvidence -> 2
                attempt.bestViolations.isNotEmpty() -> 0
                else -> 1
            }
    }

    /** 态高者优先，同态取最近构型误差小者，再按实例名（stable sort ⇒ 逐字节确定）。 */
    private fun pick(candidates: List<Cand>): Cand = candidates.sortedWith(
        compareBy({ -it.stateRank }, { it.attempt.bestErrorCm }, { it.instance.name }),
    ).first()

    private fun verdictOf(request: SelfContactRequest, picked: Pair<Cand, Int>): SelfContactOutcome {
        val (cand, instanceCount) = picked
        val attempt = cand.attempt
        return when {
            attempt.spanBlocked -> SelfContactOutcome.Blocked(
                blockage(
                    request,
                    listOf(SelfContactBlocked.REACH_SPAN),
                    "655 链长三角界闭式：目标距离超出可达带（跨距卡死，未进采样）",
                ),
            )
            attempt.hasEvidence -> SelfContactOutcome.Reached(readingOf(request, cand, instanceCount))
            attempt.bestViolations.isNotEmpty() -> SelfContactOutcome.Blocked(
                blockage(
                    request,
                    kindsOf(attempt.bestViolations),
                    "最近构型被 655 四项卡住：${violationDetail(attempt.bestViolations)}",
                ),
            )
            else -> SelfContactOutcome.Insufficient(
                listOf(
                    SelfContactAbsence(
                        "可达证据", null,
                        "采样${attempt.samplesTried}次＋细化未找到带宽内干净构型，且最近构型无违规——" +
                            "655 采样语义下这不代表不可达，按条件不足记，不冒充不可达",
                    ),
                ),
                request.ref,
            )
        }
    }

    private fun readingOf(request: SelfContactRequest, cand: Cand, instanceCount: Int): SelfContactReading {
        val extentTier = SelfContactGeometry.extentTier(cand.instance.shape)
        val area = SelfContactGrades.areaOf(request.mode, extentTier)
        val pressure = SelfContactGrades.pressureOf(request.force, area)
        val utilPermille = Math.round(cand.attempt.qualifyingUtil * 1000.0).toInt()
        return SelfContactReading(
            part = request.part,
            target = request.target,
            targetInstance = cand.instance.name,
            bearing = request.bearing,
            mode = request.mode,
            area = area,
            pressure = pressure,
            jointUtilPermille = utilPermille,
            samplesTried = cand.attempt.samplesTried,
            evidenceNote = fmt(
                "复用 655 链长三角界＋790 采样：合格构型利用率 %.3f（采样 %d 次，候选实例 %d 个）；" +
                    "面积档＝目标包围 %.1fcm 的档位与『%s』上限取小＝%s；压强档＝%s×%s＝%s",
                cand.attempt.qualifyingUtil,
                cand.attempt.samplesTried,
                instanceCount,
                SelfContactGeometry.extentCm(cand.instance.shape),
                request.mode.label,
                area.label,
                request.force.label,
                area.label,
                pressure.label,
            ),
        )
    }

    private fun kindsOf(violations: List<Violation>): List<String> {
        val seen = violations.map { it.kind.name }.toSet()
        return KIND_ORDER.filter { it in seen }
    }

    private fun violationDetail(violations: List<Violation>): String =
        violations.joinToString("；") { v ->
            val unit = if (v.unit == ViolationUnit.MILLIMETRE) "mm" else "mrad"
            "${v.segment}×${v.other ?: "-"} ${v.kind.name} ${v.amountMilli}$unit"
        }

    private fun blockage(request: SelfContactRequest, blockedBy: List<String>, detail: String): SelfContactBlockage =
        SelfContactBlockage(request.part, request.target, request.bearing, blockedBy, detail)

    private fun insufficient(given: String, what: String, pending: String?, reason: String): SelfContactOutcome =
        SelfContactOutcome.Insufficient(listOf(SelfContactAbsence(what, pending, reason)), given)

    /** 定点数格式化（Locale.ROOT：小数点恒为点，跨机器逐字节一致）。 */
    private fun fmt(pattern: String, vararg args: Any?): String = String.format(Locale.ROOT, pattern, *args)
}
