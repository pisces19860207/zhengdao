// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十七批 · 推演引擎补二：**体表与整体状态推进**（只搬档，不算档）。
//
// 892 的六步里，气味（827）、包皮垢与清洁（883）、伤情观察档（728）、服装状态（929）、
// 轻生理（658）这几件都会随时间和事件变，却没有一拍去调它们——不推就停在上一场。
// 这一步只做三件事：
//   ① **读**：按固定次序调 883 → 827 → 728 → 929 → 658，嵌顿路径触发时才调 1072；
//   ② **搬**：读出来的档原样交给调用方写账（[SurfaceWrite]），一个系数都不乘；
//   ③ **报**：与 727/835 已写同维不同档时由 [SimLedger.write] 报冲突，不静默取一。
//
// 不是什么：
//   · **不是第二套派生**：883 只调一次 `HygieneDeriver.derive`，827 的强度槽直接引用同一次结果；
//     780 的体表液量/黏/温/干涸归第③步，658 的三液分道只进读数不落维；
//   · **不复算 728 的联动**：冲击档 → 观察档只读 728 的 ImpactLink／RecoveryModel／ObservableLine；
//   · **不推进包皮冠沟/体毛轴**：包皮七维/冠沟三维与体毛分布/季节时段/刺激部位轴只作别处读数，
//     本文件不 import 它们的包、不写任何一维（R3）；
//   · **不改任何部件内部**：只调允许清单里的包。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.garment.GarmentLockCatalog
import com.example.zhengdao.baopu.state.garment.GarmentLockChecks
import com.example.zhengdao.baopu.state.garment.GarmentLockSegment
import com.example.zhengdao.baopu.state.garment.LockVerdict
import com.example.zhengdao.baopu.state.geometry.applied.IncarcFindingState
import com.example.zhengdao.baopu.state.geometry.applied.IncarcerationGuard
import com.example.zhengdao.baopu.state.geometry.applied.IncarcerationInput
import com.example.zhengdao.baopu.state.geometry.applied.IncarcerationJudge
import com.example.zhengdao.baopu.state.geometry.applied.TimingTier
import com.example.zhengdao.baopu.state.hygiene.HygieneContext
import com.example.zhengdao.baopu.state.hygiene.HygieneDeriver
import com.example.zhengdao.baopu.state.hygiene.HygieneRenderer
import com.example.zhengdao.baopu.state.hygiene.HygieneState
import com.example.zhengdao.baopu.state.hygiene.SmellSlot
import com.example.zhengdao.baopu.state.injury.ImpactLink
import com.example.zhengdao.baopu.state.injury.InjuryGrade
import com.example.zhengdao.baopu.state.injury.ObservableLine
import com.example.zhengdao.baopu.state.injury.PainGrade
import com.example.zhengdao.baopu.state.injury.RecoveryModel
import com.example.zhengdao.baopu.state.physiology.LightPhysiologySolver
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.physiology.PhysioRenderer
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.OutflowVolume
import com.example.zhengdao.baopu.state.prostate.ProstateChannel
import com.example.zhengdao.baopu.state.prostate.ProstateOutcome
import com.example.zhengdao.baopu.state.prostate.ProstateSensation
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.state.smell.Odor
import com.example.zhengdao.baopu.state.smell.OdorClaim
import com.example.zhengdao.baopu.state.smell.SmellIntensityRef

/** 883 一拍要给的两件：状态与语境，缺一就记 `absent(pending:883)`。 */
internal data class HygieneBeat(
    val state: HygieneState,
    val context: HygieneContext,
)

/**
 * 728 一拍的入参：冲击档 0–4 ＋ 已过轮次。
 *
 * 冲击档由调用方给（来自 727/748 的联动缝），本步只交给 728 自己的
 * `ImpactLink`／`RecoveryModel`／`ObservableLine` 出观察档，不复算映射表。
 */
internal data class InjuryBeat(
    val impactTier: Int,
    val elapsedRounds: Int,
)

/**
 * 735 前列腺通道的只读一拍（R6：进 1357 允许清单，只读、不落任何维）。
 * 参数逐字对应 `ProstateChannel.emit`，本步不补默认触发、不判感觉档。
 */
internal data class ProstateTick(
    val sensation: ProstateSensation,
    val trigger: TriggerClass? = null,
    val kind: ExpulsionKind? = null,
    val outflowVolume: OutflowVolume? = null,
    val emissionCondition: String? = null,
    val allowUnverified: Boolean = false,
)

/**
 * 体表与整体状态这一拍的输入。五件可缺，缺谁记谁的 `absent(pending:<号>)`；
 * [incarceration] 只在这拍走 779 嵌顿路径时给，没走就不调 1072（不是缺件）。
 *
 * [odor] 是 827 的断言（强度槽由本步用同一次 883 派生结果覆写）；
 * [hygiene] 是 883 的状态＋语境；[injury] 是 728 的冲击档＋轮次；
 * [garment] 是 929 的一段服装账（五件＋跨段继承）；[physiology] 是 658 的五类驱动；
 * [prostate] 是 735 前列腺通道的只读输入（给了就记读数，不落维；不给不记缺项）。
 */
internal data class SurfaceTick(
    val odor: OdorClaim? = null,
    val hygiene: HygieneBeat? = null,
    val injury: InjuryBeat? = null,
    val garment: GarmentLockSegment? = null,
    val physiology: PhysioInputs? = null,
    val incarceration: IncarcerationInput? = null,
    val prostate: ProstateTick? = null,
)

/** 一条写：来自哪件（827/883/728/929/658/1072）＋落到哪一维。 */
internal data class SurfaceWrite(val part: String, val level: SimLevel)

/** 部件判红：不落账，整拍收口。 */
internal data class SurfaceBlock(val part: String, val detail: String)

/** 读出来的这一拍：一行读数 ＋ 要落的写 ＋ 附注 ＋ 本拍真调过哪几件 ＋ 是否判红。 */
internal data class SurfaceRead(
    val line: String,
    val writes: List<SurfaceWrite>,
    val notes: List<String>,
    val ranParts: List<String>,
    val blocked: SurfaceBlock? = null,
)

/** 883 派生结果给 827 的只读钩子：同一次派生，强度只此一份。 */
internal data class HygieneHook(val ran: Boolean, val intensity: Int?)

internal object SimSurface {

    /** 728 的已回落态（GONE）在恢复维里的编码：0 档之外，避免旧恢复档卡在终态。 */
    private const val RECOVERY_GONE_LEVEL = 0

    /** 1072 翻转布尔 → 0/1 机读档（编码，不是计算）。 */
    private const val FLIP_OFF = 0
    private const val FLIP_ON = 1

    /** 读一拍。固定次序：883 → 827 → 728 → 929 → 658 →（仅嵌顿路径）1072。 */
    fun read(tick: SurfaceTick): SurfaceRead {
        val writes = ArrayList<SurfaceWrite>()
        val parts = ArrayList<String>()
        val notes = ArrayList<String>()
        val ran = ArrayList<String>()

        val hook = hygieneOf(tick.hygiene, writes, parts, notes, ran)
        val blocks = ArrayList<SurfaceBlock>()
        odorOf(tick.odor, hook, writes, parts, notes, ran)?.let { blocks.add(it) }
        injuryOf(tick.injury, writes, parts, ran)
        garmentOf(tick.garment, writes, parts, notes, ran)?.let { blocks.add(it) }
        physiologyOf(tick.physiology, writes, parts, notes, ran)
        incarcerationOf(tick.incarceration, writes, parts, notes, ran)?.let { blocks.add(it) }
        prostateOf(tick.prostate, parts, notes, ran)

        return SurfaceRead(
            line = parts.joinToString("｜"),
            writes = writes.toList(),
            notes = notes.toList(),
            ranParts = ran.toList(),
            blocked = blocks.firstOrNull(),
        )
    }

    // ── 883：包皮垢与清洁状态档（先派生一次，827 强度引用同一次） ──────────

    private fun hygieneOf(
        beat: HygieneBeat?,
        writes: MutableList<SurfaceWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
        ran: MutableList<String>,
    ): HygieneHook {
        if (beat == null) {
            parts.add("883=absent(pending:883)")
            return HygieneHook(false, null)
        }
        val derivation = HygieneDeriver.derive(beat.state, beat.context)
        val predicted = derivation.smegmaTier.tier
        writes.add(SurfaceWrite("883", SimLevel(SimDim.SMEGMA_TIER, predicted.level)))
        writes.add(SurfaceWrite("883", SimLevel(SimDim.CLEANING_FREQ, beat.state.cleaningFreq.level)))
        val slot = derivation.smellIntensity
        val intensity = when (slot) {
            is SmellSlot.Given -> {
                writes.add(SurfaceWrite("883", SimLevel(SimDim.SMELL_INTENSITY, slot.intensity.level)))
                slot.intensity.level
            }
            else -> {
                notes.add("883：气味槽本拍 absent（不落强度维，理由见读数）")
                null
            }
        }
        ran.add("883")
        parts.add("883=" + oneLine(HygieneRenderer.render(beat.state, derivation)))
        return HygieneHook(true, intensity)
    }

    // ── 827：气味（强度只引用 883 同一次派生，不自算） ────────────────

    private fun odorOf(
        claim: OdorClaim?,
        hook: HygieneHook,
        writes: MutableList<SurfaceWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
        ran: MutableList<String>,
    ): SurfaceBlock? {
        if (claim == null) {
            parts.add("827=absent(pending:827)")
            return null
        }
        val effective = effectiveClaim(claim, hook)
        val verdict = Odor.judge(effective)
        if (!verdict.ok) {
            val why = verdict.reds.joinToString("；") { it.line() }
            parts.add("827=判红(" + why + ")")
            notes.add("827 判红：" + why)
            return SurfaceBlock("827", why)
        }
        val reading = requireNotNull(verdict.value)
        writes.add(SurfaceWrite("827", SimLevel(SimDim.ODOR_PRESENCE, reading.odorPresent.level)))
        if (verdict.prompts.isNotEmpty()) {
            notes.add("827 提示：" + verdict.prompts.joinToString("；") { it.line() })
        }
        ran.add("827")
        parts.add("827=" + oneLine(Odor.render(reading)))
        return null
    }

    /** 883 跑过就只认它的气味槽：Given 注入整档，Absent 清空；883 缺则保留调用方原断言。 */
    private fun effectiveClaim(claim: OdorClaim, hook: HygieneHook): OdorClaim = when {
        !hook.ran -> claim
        hook.intensity != null -> claim.copy(smellIntensity = SmellIntensityRef(hook.intensity))
        else -> claim.copy(smellIntensity = null)
    }

    // ── 728：伤情·疼痛·恢复观察档（只读 728 自己的结果） ──────────────

    private fun injuryOf(
        beat: InjuryBeat?,
        writes: MutableList<SurfaceWrite>,
        parts: MutableList<String>,
        ran: MutableList<String>,
    ) {
        if (beat == null) {
            parts.add("728=absent(pending:728)")
            return
        }
        val line = ObservableLine.render(beat.impactTier, beat.elapsedRounds)
        val injury = InjuryGrade.of(ImpactLink.injuryStart(beat.impactTier))
        val pain = PainGrade.of(ImpactLink.painStart(beat.impactTier))
        val recoveryStart = ImpactLink.recoveryStart(beat.impactTier)
        val recovery = RecoveryModel.at(recoveryStart, beat.elapsedRounds)
        val recoveryLevel = recovery?.level ?: RECOVERY_GONE_LEVEL
        writes.add(SurfaceWrite("728", SimLevel(SimDim.INJURY, injury.level)))
        writes.add(SurfaceWrite("728", SimLevel(SimDim.PAIN, pain.level)))
        writes.add(SurfaceWrite("728", SimLevel(SimDim.INJURY_RECOVERY, recoveryLevel)))
        ran.add("728")
        parts.add("728=" + oneLine(line) + "｜恢复档=" + (recovery?.label ?: "已回落"))
    }

    // ── 929：服装状态锁定与防漂移（五件档位＋跨段继承） ────────────────

    private fun garmentOf(
        beat: GarmentLockSegment?,
        writes: MutableList<SurfaceWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
        ran: MutableList<String>,
    ): SurfaceBlock? {
        if (beat == null) {
            parts.add("929=absent(pending:929)")
            return null
        }
        val findings = GarmentLockChecks.all(beat)
        val verdict = GarmentLockChecks.verdictOf(findings)
        if (verdict == LockVerdict.DENY) {
            val deny = findings.filter { it.verdict == LockVerdict.DENY }
            val why = deny.joinToString("；") { it.line() }
            parts.add("929=判红(" + GarmentLockChecks.summary(findings) + ")")
            notes.add("929 判红：" + why)
            return SurfaceBlock("929", why)
        }
        val closing = beat.closing
        val tier = GarmentLockCatalog.tierOf(closing)
        writes.add(SurfaceWrite("929", SimLevel(SimDim.GARMENT_PANTS, closing.pants.level)))
        writes.add(SurfaceWrite("929", SimLevel(SimDim.GARMENT_TOP, closing.top.level)))
        writes.add(SurfaceWrite("929", SimLevel(SimDim.GARMENT_UNDERWEAR, closing.underwear.level)))
        writes.add(SurfaceWrite("929", SimLevel(SimDim.GARMENT_SOCKS, closing.socks.level)))
        writes.add(SurfaceWrite("929", SimLevel(SimDim.GARMENT_SHOES, closing.shoes.level)))
        writes.add(SurfaceWrite("929", SimLevel(SimDim.GARMENT_TIER, tier.level)))
        val hints = findings.filter { it.verdict == LockVerdict.HINT }
        if (hints.isNotEmpty()) notes.add("929 提示：" + hints.joinToString("；") { it.line() })
        ran.add("929")
        parts.add(
            "929=" + beat.id + "｜" + GarmentLockChecks.summary(findings) +
                "｜" + findings.joinToString("；") { it.line() },
        )
        return null
    }

    // ── 658：轻生理（四整体状态落维；三液分道只进读数，归 780 只算一次） ──

    private fun physiologyOf(
        beat: PhysioInputs?,
        writes: MutableList<SurfaceWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
        ran: MutableList<String>,
    ) {
        if (beat == null) {
            parts.add("658=absent(pending:658)")
            return
        }
        val state = LightPhysiologySolver.solve(beat)
        writes.add(SurfaceWrite("658", SimLevel(SimDim.BODY_TEMP, state.bodyTempShift.grade.level)))
        writes.add(SurfaceWrite("658", SimLevel(SimDim.HEART_RATE, state.heartRateBand.grade.level)))
        writes.add(SurfaceWrite("658", SimLevel(SimDim.SWEAT_LEVEL, state.sweatLevel.grade.level)))
        writes.add(SurfaceWrite("658", SimLevel(SimDim.FATIGUE, state.fatigue.grade.level)))
        notes.add("658：三液分道只进读数不落维（体表液量/黏/温/干涸归 780 第③步，只算一次）")
        ran.add("658")
        parts.add("658=" + oneLine(PhysioRenderer.render(state)))
    }

    // ── 1072：嵌顿动态（只在 779 嵌顿路径触发时读） ────────────────────

    private fun incarcerationOf(
        beat: IncarcerationInput?,
        writes: MutableList<SurfaceWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
        ran: MutableList<String>,
    ): SurfaceBlock? {
        if (beat == null) {
            parts.add("1072=未触发（仅嵌顿路径）")
            return null
        }
        val verdict = IncarcerationJudge.judge(beat)
        val reds = verdict.redFindings()
        if (reds.isNotEmpty()) {
            val why = reds.joinToString("；") { it.line() }
            parts.add("1072=判红(" + why + ")")
            notes.add("1072 判红：" + why)
            return SurfaceBlock("1072", why)
        }
        val signs = beat.signs
        writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_FLIP, flipLevel(verdict.incarcerated))))
        writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_VEIN, signs.vein.prominence.level)))
        writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_SWELL_PROX, signs.proximalSwell.level)))
        writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_SWELL_DISTAL, signs.distalSwell.level)))
        writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_COLOR, signs.color.level)))
        signs.timing?.let { writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_TIMING, timingLevel(it)))) }
        writes.add(SurfaceWrite("1072", SimLevel(SimDim.INCARC_GLOSS, signs.gloss.level)))
        val hints = verdict.findings.filter { it.state == IncarcFindingState.HINT }
        if (hints.isNotEmpty()) notes.add("1072 提示：" + hints.joinToString("；") { it.line() })
        ran.add("1072")
        parts.add("1072=" + oneLine(IncarcerationGuard.line(verdict)))
        return null
    }

    // ── 735：前列腺通道（只读；进 1357 允许清单，不落维） ────────────────

    private fun prostateOf(
        tick: ProstateTick?,
        parts: MutableList<String>,
        notes: MutableList<String>,
        ran: MutableList<String>,
    ) {
        if (tick == null) return
        val outcome = ProstateChannel.emit(
            sensation = tick.sensation,
            trigger = tick.trigger,
            kind = tick.kind,
            outflowVolume = tick.outflowVolume,
            emissionCondition = tick.emissionCondition,
            allowUnverified = tick.allowUnverified,
        )
        ran.add("735")
        when (outcome) {
            is ProstateOutcome.Event -> parts.add("735=" + oneLine(outcome.line))
            is ProstateOutcome.Rejected -> {
                parts.add("735=拒绝(" + outcome.reason + ")")
                notes.add("735 拒绝：" + outcome.reason)
            }
        }
    }

    /** 布尔 → 0/1：显式编码，不拿布尔做算术。 */
    private fun flipLevel(incarcerated: Boolean): Int = if (incarcerated) FLIP_ON else FLIP_OFF

    /** 1072 时序三档 → 0..2：显式列举，不靠枚举序号。 */
    private fun timingLevel(timing: TimingTier): Int = when (timing) {
        TimingTier.MINUTES -> 0
        TimingTier.TEENS -> 1
        TimingTier.LONGER -> 2
    }

    private fun oneLine(text: String): String = text.replace("\n", "；").trim()
}



