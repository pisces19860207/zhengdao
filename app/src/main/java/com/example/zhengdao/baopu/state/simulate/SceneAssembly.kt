// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十七批 · 真实场景装配：把「真实场景数据 → 五个模型的输入」的生产装配入口逐项落地，
// 并让 1419 的 EjaculationReading 第一次由 SimStep ⑤ 段的真实拍读数生产（真场景消费）。
//
// 由来（ChatGPT 2026-12-20 审计）：911/924/784/957/1419 五件此前只有「固定表 ＋ 只读出口」，
// 输入仍由外部传入——能从门面读到 ≠ 已进推演。本文件只做装配：从场景事实产模型输入，不复制
// 五个模型任何判据、不改它们的表与输出；缺输入一律 null（absent），绝不拿默认档顶。
//
// 本文件五条入口（逐项）：
//   ① 911：SceneActivityHistory（场景事件累积）→ ActivityFreq（SceneActivitySource.freqFrom）
//   ② 924：BodySceneFacts（角色卡体格读数）→ WeightMassInput（SceneWeightMassSource.inputFrom）
//   ③ 784：ClimaxSceneFacts（658 疲劳＋735 排出/触发＋显式情境档）→ ClimaxCase（SceneClimaxSource.caseFrom）
//   ④ 957：AfterglowSceneFacts（场景全量显式十一档）→ AfterglowCase（SceneAfterglowSource.caseFrom）
//   ⑤ 1419：SimBeat（810 硬度＋868 刺激＋731 充血＋735 排出）→ EjaculationReading（EjaculationSource.readingFrom）
// ⑤ 由 SimStep ⑤ 段真调（进 trace note）；①②③④ 是已就绪的装配入口，尚未接入八阶段（清单见交付报告）。
//
// 边界：不改任何既有判据／档表／只读出口（ACTIVITY_READ／WEIGHT_MASS_READ／ClimaxChecks／
// AfterglowChecks／EjaculationChain.spec 原样保留）；全文件 internal（硬规七：公开面零变化）；
// 纯函数，零 IO／零时钟／零随机。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.activity.ActivityFreq
import com.example.zhengdao.baopu.state.bodyparts.DensityTier
import com.example.zhengdao.baopu.state.bodyparts.MassTier
import com.example.zhengdao.baopu.state.bodyparts.PendulousLoad
import com.example.zhengdao.baopu.state.bodyparts.Support
import com.example.zhengdao.baopu.state.bodyparts.VolumeTier
import com.example.zhengdao.baopu.state.bodyparts.WeightMassInput
import com.example.zhengdao.baopu.state.bodyparts.WeightPosture
import com.example.zhengdao.baopu.state.climax.ClimaxCase
import com.example.zhengdao.baopu.state.climax.ClimaxContext
import com.example.zhengdao.baopu.state.climax.Coercion
import com.example.zhengdao.baopu.state.climax.DistractionTension
import com.example.zhengdao.baopu.state.climax.EjacVariance
import com.example.zhengdao.baopu.state.climax.MentalPresence
import com.example.zhengdao.baopu.state.climax.PreferenceFit
import com.example.zhengdao.baopu.state.climax.RelationTrust
import com.example.zhengdao.baopu.state.ejaculation.ArousalGrade
import com.example.zhengdao.baopu.state.ejaculation.EjaculationReading
import com.example.zhengdao.baopu.state.ejaculation.EmissionGrade
import com.example.zhengdao.baopu.state.ejaculation.ErectionScope
import com.example.zhengdao.baopu.state.ejaculation.ExpulsionGrade
import com.example.zhengdao.baopu.state.ejaculation.PlateauGrade
import com.example.zhengdao.baopu.state.ejaculation.RecoveryGrade
import com.example.zhengdao.baopu.state.erect.AfterglowCase
import com.example.zhengdao.baopu.state.erect.DeclineTier
import com.example.zhengdao.baopu.state.erect.DrynessTier
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.NextDayAbility
import com.example.zhengdao.baopu.state.erect.NextDayLibido
import com.example.zhengdao.baopu.state.erect.NextDayTier
import com.example.zhengdao.baopu.state.erect.PressureAcheTier
import com.example.zhengdao.baopu.state.erect.RecoveryFactor
import com.example.zhengdao.baopu.state.erect.RecoveryTier
import com.example.zhengdao.baopu.state.erect.RefractoryTier
import com.example.zhengdao.baopu.state.erect.RoundCountTier
import com.example.zhengdao.baopu.state.erect.SafetyBoundary
import com.example.zhengdao.baopu.state.erect.SecondRoundTier
import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.erect.SheetRow
import com.example.zhengdao.baopu.state.erect.StimulusTier
import com.example.zhengdao.baopu.state.physiology.Fatigue
import com.example.zhengdao.baopu.state.physiology.LightPhysiologySolver
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.OutflowVolume

// ── ① 911 活动频率：场景事件累积 → 五档 ─────────────────────────────────────────

/** 一条场景活动事件：场景刻度（整数，非墙钟）＋该场是否发生活动。 */
internal data class SceneActivityEvent(val at: Int, val active: Boolean)

/**
 * 活动历史：调用方只把观察窗（911 的「近数月」）内的场景事件按场景序交进来。
 * 没有生产者时给 null（absent），与「历史为空」（全无活动）是两回事。
 */
internal data class SceneActivityHistory(val events: List<SceneActivityEvent>) {
    /** 窗内发生活动的场景数：只在装配内部定档，不进任何输出文本。 */
    fun activeCount(): Int = events.count { it.active }
}

/** 911 装配入口：观察窗内的场景活动历史 → 活动频率五档；history 缺 ⇒ null（absent）。 */
internal object SceneActivitySource {

    /**
     * 累积边界（工程假设，只用于内部分档，不对外输出次数）：
     * ≥1 很少／≥3 偶尔／≥6 规律／≥12 频繁；0 场活动 ⇒ 几乎为零。
     */
    private val BOUNDS: IntArray = intArrayOf(1, 3, 6, 12)

    fun freqFrom(history: SceneActivityHistory?): ActivityFreq? {
        if (history == null) return null
        val n = history.activeCount()
        return when {
            n < BOUNDS[0] -> ActivityFreq.ALMOST_ZERO
            n < BOUNDS[1] -> ActivityFreq.RARE
            n < BOUNDS[2] -> ActivityFreq.OCCASIONAL
            n < BOUNDS[3] -> ActivityFreq.REGULAR
            else -> ActivityFreq.FREQUENT
        }
    }

    fun line(history: SceneActivityHistory?): String =
        freqFrom(history)?.let { "活动频率档=" + it.label } ?: "absent(no-activity-history)"
}

// ── ② 924 重量·质量·体积：角色卡体格读数 → WeightMassInput ────────────────────

/**
 * 角色卡／体格读数里与 924 相关的显式档（档序与 867／747 一致）：
 * 长短 0..3、粗细 0..3、体脂 1..3（低／中／高）、肌肉 1..4（无／薄／中／厚）。
 * 质量档与坠感档卡里没有 → 默认 null（留空，不拿体积推，924 判据②）。
 */
internal data class BodySceneFacts(
    val lengthTier: Int? = null,
    val girthTier: Int? = null,
    val fatTier: Int? = null,
    val muscleTier: Int? = null,
    val massTier: MassTier? = null,
    val pendulousLoad: PendulousLoad? = null,
    val posture: WeightPosture = WeightPosture.STAND,
    val support: Support = Support.UNDERWEAR,
)

/** 924 装配入口：角色卡／体格读数 → WeightMassInput（缺项留 null；绝不互推）。 */
internal object SceneWeightMassSource {

    private const val SIZE_MIN = 0
    private const val SIZE_MAX = 3
    private const val FAT_HIGH = 3
    private const val MUSCLE_THICK = 4

    /** 体积占位档：由卡上长短＋粗细两档组合查表（只表占位，不推质量）。 */
    fun volumeOf(lengthTier: Int?, girthTier: Int?): VolumeTier? {
        val length = lengthTier?.takeIf { it in SIZE_MIN..SIZE_MAX } ?: return null
        val girth = girthTier?.takeIf { it in SIZE_MIN..SIZE_MAX } ?: return null
        return when (length + girth) {
            in 0..1 -> VolumeTier.SMALL
            in 2..3 -> VolumeTier.MID
            in 4..5 -> VolumeTier.LARGE
            else -> VolumeTier.VERY_LARGE
        }
    }

    /**
     * 密度档：体脂到高档（3）⇒ 脂肪者；肌肉到厚档（4）⇒ 肌实者；
     * 两者都到／都没到／缺 ⇒ null（不猜）；充血者只从 810/730 读，本入口不产。
     */
    fun densityOf(fatTier: Int?, muscleTier: Int?): DensityTier? {
        val fatty = fatTier == FAT_HIGH
        val muscular = muscleTier == MUSCLE_THICK
        return when {
            fatty && !muscular -> DensityTier.FATTY
            muscular && !fatty -> DensityTier.MUSCULAR
            else -> null
        }
    }

    fun inputFrom(facts: BodySceneFacts?): WeightMassInput? {
        if (facts == null) return null
        return WeightMassInput(
            volumeTier = volumeOf(facts.lengthTier, facts.girthTier),
            massTier = facts.massTier,
            pendulousLoad = facts.pendulousLoad,
            densityTier = densityOf(facts.fatTier, facts.muscleTier),
            posture = facts.posture,
            support = facts.support,
        )
    }
}

// ── ③ 784 高潮与射出判定：场景事实 → ClimaxCase ────────────────────────────────

/**
 * 784 的场景事实：658 六维档（生理读数.json 或本拍 surface.physiology）真解疲劳档；
 * 735 的排出两型与触发三分类取自本拍 surface.prostate；个体差异档／偏好档是人物设定、
 * 情境其余四维是场景显式声明——缺哪维就留 null（784 C1 判据当场拒绝出结论，不补默认）。
 */
internal data class ClimaxSceneFacts(
    val roleId: String,
    val physiology: PhysioInputs? = null,
    val prostate: ProstateTick? = null,
    val ejacVariance: EjacVariance? = null,
    val preferenceFit: PreferenceFit? = null,
    val presence: MentalPresence? = null,
    val trust: RelationTrust? = null,
    val distraction: DistractionTension? = null,
    val coercion: Coercion? = null,
)

/** 784 装配入口：场景事实 → ClimaxCase。三因子不齐仍由 784 自己的判据拒绝，本入口不预判。 */
internal object SceneClimaxSource {

    /** 658 真解：六维档 → 疲劳档；physiology 缺 ⇒ null。 */
    fun fatigueOf(physiology: PhysioInputs?): Fatigue? =
        physiology?.let { LightPhysiologySolver.solve(it).fatigue.grade }

    fun caseFrom(facts: ClimaxSceneFacts): ClimaxCase = ClimaxCase(
        roleId = facts.roleId,
        ejacVariance = facts.ejacVariance,
        preferenceFit = facts.preferenceFit,
        context = contextOf(fatigueOf(facts.physiology), facts),
        expulsionKind = facts.prostate?.kind,
        triggerClass = facts.prostate?.trigger,
        accumulationIntensity = null,
        sceneVarianceOverride = null,
        claim = "",
    )

    /** 情境五维全齐才组 context；缺任维 ⇒ null（不拿中性档顶）。 */
    private fun contextOf(fatigue: Fatigue?, f: ClimaxSceneFacts): ClimaxContext? {
        val presence = f.presence ?: return null
        val trust = f.trust ?: return null
        val distraction = f.distraction ?: return null
        val coercion = f.coercion ?: return null
        if (fatigue == null) return null
        return ClimaxContext(presence, trust, fatigue, distraction, coercion)
    }
}

// ── ④ 957 高潮后状态：场景显式十一档 → AfterglowCase ──────────────────────────

/**
 * 957 的场景声明：十一档＋背景因素＋叙述。每档可空是因为「场景没说」必须与原声明分开——
 * 全量显式档齐才装配，缺任一 ⇒ null（绝不拿 AfterglowCase 的缺省方向档冒充读数）。
 */
internal data class AfterglowSceneFacts(
    val refractory: RefractoryTier? = null,
    val recovery: RecoveryTier? = null,
    val secondRound: SecondRoundTier? = null,
    val pressureAche: PressureAcheTier? = null,
    val dryness: DrynessTier? = null,
    val safety: SafetyBoundary? = null,
    val roundCount: RoundCountTier? = null,
    val decline: DeclineTier? = null,
    val nextDay: NextDayTier? = null,
    val nextDayLibido: NextDayLibido? = null,
    val nextDayAbility: NextDayAbility? = null,
    val factors: Set<RecoveryFactor> = emptySet(),
    val narration: String = "",
)

/** 957 装配入口：全量显式档 → AfterglowCase；缺任一档 ⇒ null（absent）。 */
internal object SceneAfterglowSource {

    fun caseFrom(f: AfterglowSceneFacts?): AfterglowCase? {
        if (f == null) return null
        val refractory = f.refractory ?: return null
        val recovery = f.recovery ?: return null
        val secondRound = f.secondRound ?: return null
        val pressureAche = f.pressureAche ?: return null
        val dryness = f.dryness ?: return null
        val safety = f.safety ?: return null
        val roundCount = f.roundCount ?: return null
        val decline = f.decline ?: return null
        val nextDay = f.nextDay ?: return null
        val nextDayLibido = f.nextDayLibido ?: return null
        val nextDayAbility = f.nextDayAbility ?: return null
        return AfterglowCase(
            refractory = refractory,
            recovery = recovery,
            secondRound = secondRound,
            pressureAche = pressureAche,
            dryness = dryness,
            safety = safety,
            roundCount = roundCount,
            decline = decline,
            nextDay = nextDay,
            nextDayLibido = nextDayLibido,
            nextDayAbility = nextDayAbility,
            factors = f.factors,
            narration = f.narration,
        )
    }
}

// ── ⑤ 1419 射精链：真实场景拍 → EjaculationReading（真场景消费）─────────────────

/**
 * 1419 的生产构造点：本拍真实读数 → [EjaculationReading]；链路关键读数缺 ⇒ null（absent）。
 *
 * 真源（全部来自本拍，不新造刻度、不造默认档）：
 *   · 唤起档 ← 868 性刺激驱动档 [StimulusTier] 四档一一对应；
 *   · 平台档 ← 731 充血半径档 `zone.shape.radius`（0..3 四档一一对应）；
 *   · 泄精档／射出档 ← 735 排出两型 [ExpulsionKind]＋流出量 [OutflowVolume]（流出→渗出/连续流，射出→节律喷射）；
 *   · 消退/不应期 ← 810 当前态（勃起→未消退；疲软→回落；不应期与完全消退需连续拍，本拍不猜）；
 *   · 硬度只作字符串引用（810 EHS，空则写「未给」），与射出互不推导（capability 保持缺省「不定」）。
 */
internal object EjaculationSource {

    const val PREFIX: String = "射精链(1419)｜"

    fun readingFrom(beat: SimBeat): EjaculationReading? {
        val penile = beat.penile ?: return null
        val arousal = arousalOf(beat.sexualDrive) ?: return null
        val plateau = plateauOf(penile) ?: return null
        val prostate = beat.surface?.prostate ?: return null
        return EjaculationReading(
            arousal = arousal,
            plateau = plateau,
            emission = emissionOf(prostate),
            expulsion = expulsionOf(prostate),
            recovery = recoveryOf(penile.state),
            hardnessRef = hardnessRefOf(penile),
            erectionScope = scopeOf(penile),
        )
    }

    /** ⑤ 段 trace note 用的一行；缺任一链路读数 ⇒ null（不入 note）。 */
    fun lineFrom(beat: SimBeat): String? = readingFrom(beat)?.let { PREFIX + it.line() }

    private fun arousalOf(drive: SexualDrive?): ArousalGrade? = when (drive?.tier) {
        null -> null
        StimulusTier.NONE -> ArousalGrade.NONE
        StimulusTier.LIGHT -> ArousalGrade.START
        StimulusTier.CLEAR -> ArousalGrade.RISING
        StimulusTier.SUSTAINED -> ArousalGrade.HIGH
    }

    private fun plateauOf(penile: PenileTick): PlateauGrade? {
        val radius = penile.zone?.shape?.radius ?: return null
        if (radius !in 0..PlateauGrade.MAX) return null
        return PlateauGrade.of(radius)
    }

    private fun emissionOf(tick: ProstateTick): EmissionGrade = when (tick.kind ?: ExpulsionKind.OUTFLOW) {
        ExpulsionKind.EMISSION -> EmissionGrade.COMPLETE
        ExpulsionKind.OUTFLOW ->
            if (tick.outflowVolume == OutflowVolume.SMALL) EmissionGrade.CLEAR else EmissionGrade.START
    }

    private fun expulsionOf(tick: ProstateTick): ExpulsionGrade = when (tick.kind ?: ExpulsionKind.OUTFLOW) {
        ExpulsionKind.EMISSION -> ExpulsionGrade.JET
        ExpulsionKind.OUTFLOW ->
            if (tick.outflowVolume == OutflowVolume.SMALL) ExpulsionGrade.FLOW else ExpulsionGrade.SEEP
    }

    private fun recoveryOf(state: PenileState): RecoveryGrade = when (state) {
        PenileState.ERECT -> RecoveryGrade.NONE
        PenileState.FLACCID -> RecoveryGrade.FADING
    }

    private fun hardnessRow(penile: PenileTick): HardnessState? =
        penile.erect?.row(SheetRow.HARDNESS) as? HardnessState

    private fun hardnessRefOf(penile: PenileTick): String {
        val hardness = hardnessRow(penile) ?: return ""
        return when (penile.state) {
            PenileState.ERECT -> "EHS " + hardness.tier.ehs
            PenileState.FLACCID -> hardness.flaccidness?.let { "EHS " + it.fullness } ?: ""
        }
    }

    private fun scopeOf(penile: PenileTick): ErectionScope = when (penile.state) {
        PenileState.ERECT -> if (penile.erect != null) ErectionScope.FULL else ErectionScope.UNSPECIFIED
        PenileState.FLACCID ->
            if (hardnessRow(penile)?.flaccidness != null) ErectionScope.FLACCID else ErectionScope.UNSPECIFIED
    }
}
