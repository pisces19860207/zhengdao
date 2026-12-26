// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P1 · 确定性状态演化内核（ThermoEvolver）。
// 公式：α = 1 - exp(-Δt / τ)；x' = clamp(x + α·(Target(E)-x) + coupling, 0, 100)。
// 长时跳跃拆等长子步（maxSubStep ≤ min(τ)/4）；无随机、无系统时钟、无 IO。
// 不接七条真实机制：默认机制注册表 = FixtureMechanisms.ALL（仅 fixture）。
// 对外只出 0–3 档与方向；内部 0–100 定点/结果不出快照与渲染。
package com.example.zhengdao.baopu.state.thermo

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToLong

/** 确定性演化内核唯一入口。所有方法纯函数、同输入同输出。 */
internal object ThermoEvolver {

    private const val EPS = 1e-9
    private const val MIN_SUBSTEPS = 1
    private const val MIN_WINDOW = 1

    /**
     * 推进暴露态：环境三态 → 机制目标 → 等长子步 → 夹紧/越界留痕。
     * dtTicks 为内部 Tick 刻度（不是秒）；默认只接 fixture 机制。
     */
    fun advance(
        state: EvolverState,
        environment: EnvironmentSnapshot,
        dtTicks: Double,
        mechanisms: List<ThermoMechanism> = FixtureMechanisms.ALL,
        config: ThermoEvolveConfig = ThermoEvolveConfig(),
    ): EvolverStep = runStep(
        state = state,
        environment = environment,
        dtTicks = dtTicks,
        operation = EvolverOperation.ADVANCE,
        mechanisms = mechanisms,
        config = config,
    )

    /**
     * 脱离暴露后的回落：所有维朝基线 0 走，使用 τ_recover（不是 τ_load）。
     * 本操作不请求、不产生新环境观测：置信度（观测完整度语义）沿用 [state.confidence]，
     * 不因 [recoverEvaluation] 的缺失列表为空而回升。
     */
    fun recover(
        state: EvolverState,
        dtTicks: Double,
        mechanisms: List<ThermoMechanism> = FixtureMechanisms.ALL,
        config: ThermoEvolveConfig = ThermoEvolveConfig(),
    ): EvolverStep = runStep(
        state = state,
        environment = null,
        dtTicks = dtTicks,
        operation = EvolverOperation.RECOVER,
        mechanisms = mechanisms,
        config = config,
    )

    /**
     * 趋势：看最近 window 步的状态变化（window 默认取配置窗口）。
     * 净变化超过稳定带 → rising/falling，否则 stable；默认看湿膜维（fixture 主通道）。
     */
    fun trend(
        state: EvolverState,
        window: Int = state.trendWindow,
        dim: OutDim = OutDim.WET_FILM,
    ): Trend {
        require(window in MIN_WINDOW..state.trendWindow) { "趋势窗口越界: $window" }
        val history = state.history
        val last = history.last().values.getValue(dim).raw
        val startIndex = (history.size - 1 - window).coerceAtLeast(0)
        val first = history[startIndex].values.getValue(dim).raw
        val delta = last - first
        val band = ThermoModelConfig.EVOLVE_TREND_STABLE_UNITS * EvolverFixed.RAW_ONE_UNIT
        return when {
            delta > band -> Trend.RISING
            delta < -band -> Trend.FALLING
            else -> Trend.STABLE
        }
    }

    /** 各维趋势（同一窗口）；用于多通道同时看方向。 */
    fun trends(
        state: EvolverState,
        window: Int = state.trendWindow,
    ): Map<OutDim, Trend> = OutDim.entries.associateWith { trend(state, window, it) }

    /** 边界纯函数：越界返回夹紧值与原请求值（记录由推进步写入 trace）。 */
    fun boundary(raw: Int): BoundaryClamp =
        BoundaryClamp(raw, raw.coerceIn(0, EvolverFixed.RAW_MAX))

    /**
     * 回放：按 trace 逐步重算（不信任缓存终态），并核对每步重算结果与原 after 相同。
     * 空 trace 返回配置对应的初态；同输入同序 ⇒ 同终态。
     */
    fun replay(
        trace: List<EvolverStep>,
        mechanisms: List<ThermoMechanism> = FixtureMechanisms.ALL,
    ): EvolverState {
        if (trace.isEmpty()) return EvolverState.initial()
        var state = trace.first().before
        trace.forEach { step ->
            val recomputed = recompute(step, state, mechanisms)
            require(recomputed.after == step.after) { "replay 终态不一致: step=${step.index}" }
            state = recomputed.after
        }
        return state
    }

    /** 对外快照：只出 0–3 档、方向、置信度与依据，不含内部定点。 */
    fun snapshot(step: EvolverStep): StateSnapshot {
        val state = step.after
        val states = OutDim.entries.associateWith { dim ->
            val grade = gradeOf(state.values.getValue(dim).raw)
            val safeGrade = if (dim == OutDim.VESSEL_VISIBLE) {
                grade.coerceAtMost(ThermoModelConfig.SURFACE_VESSEL_MAX)
            } else {
                grade
            }
            StateDelta(safeGrade, directionOf(state, dim))
        }
        val publicContributions = step.contributions
            .filter { it.amountRaw != 0 }
            .map { it.toPublic(mechanismLabel(it.mechanismId)) }
        return StateSnapshot(
            stepIndex = state.step.coerceAtLeast(ThermoModelConfig.STEP_INDEX_MIN),
            trendWindow = state.trendWindow.coerceIn(
                ThermoModelConfig.INDEX_MIN,
                ThermoModelConfig.SUBSTEP_LIMIT,
            ),
            states = states,
            contributions = publicContributions,
            missingInputs = step.missingInputs,
            modelVersion = ThermoModelConfig.EVOLVE_MODEL_VERSION,
            confidence = state.confidence,
        )
    }

    /** 唯一对外文本出口：沿用 P0 的 SnapshotRenderer（只出档位/方向/版本）。 */
    fun render(step: EvolverStep): String = SnapshotRenderer.render(snapshot(step))

    private fun mechanismLabel(id: String): String =
        FixtureMechanisms.ALL.firstOrNull { it.id == id }?.label
            ?: if (id == RECOVER_ID) "回落" else "机制"

    private const val RECOVER_ID = "recover"

    private fun recompute(
        step: EvolverStep,
        state: EvolverState,
        mechanisms: List<ThermoMechanism>,
    ): EvolverStep = when (step.operation) {
        EvolverOperation.ADVANCE -> advance(
            state = state,
            environment = requireNotNull(step.environment) { "advance trace 缺环境快照" },
            dtTicks = step.dtTicks,
            mechanisms = mechanisms,
            config = step.config,
        )
        EvolverOperation.RECOVER -> recover(
            state = state,
            dtTicks = step.dtTicks,
            mechanisms = mechanisms,
            config = step.config,
        )
    }

    private fun runStep(
        state: EvolverState,
        environment: EnvironmentSnapshot?,
        dtTicks: Double,
        operation: EvolverOperation,
        mechanisms: List<ThermoMechanism>,
        config: ThermoEvolveConfig,
    ): EvolverStep {
        require(dtTicks.isFinite() && dtTicks >= 0.0) { "dt 必须为非负有限值" }
        // 1512：单次推进 dtTicks 硬上限，先于任何子步分配拒绝外部超大合法有限值。
        require(dtTicks <= ThermoModelConfig.EVOLVE_MAX_ADVANCE_TICKS) {
            "dt 超过单次推进上限: $dtTicks > ${ThermoModelConfig.EVOLVE_MAX_ADVANCE_TICKS}"
        }
        val evaluation = evaluationFor(environment, operation, mechanisms)
        val substeps = splitSubsteps(dtTicks, config.maxSubStepTicks)
        if (substeps.isEmpty()) {
            return EvolverStep(
                index = state.step,
                operation = operation,
                dtTicks = dtTicks,
                before = state,
                after = state,
                environment = environment,
                contributions = emptyList(),
                boundaries = emptyList(),
                missingInputs = evaluation.missing,
                trend = trend(state),
                config = config,
            )
        }
        val nextIndex = state.step + 1
        val accumulator = Accumulator()
        // 1507：整次推进的单状态总变化预算（按 dtTicks 缩放），跨全部子步共享；
        // 松弛与耦合共用同一预算，耦合不得绕过 maxStepChangeUnits 上限。
        val tickBudget = (config.maxStepChangeUnits.toLong() * EvolverFixed.RAW_ONE_UNIT * dtTicks)
            .roundToLong()
            .coerceAtLeast(0L)
        val remaining = OutDim.entries.associateWith { tickBudget }.toMutableMap()
        var values = state.values
        substeps.forEach { subDt ->
            values = advanceValues(values, evaluation.offers, subDt, config, nextIndex, accumulator, remaining)
        }
        val after = state.copy(
            step = nextIndex,
            values = values,
            confidence = confidenceAfter(operation, state.confidence, evaluation.missing.size),
            history = appendHistory(state.history, values, config.trendWindowTicks),
            trendWindow = config.trendWindowTicks,
        )
        return EvolverStep(
            index = nextIndex,
            operation = operation,
            dtTicks = dtTicks,
            before = state,
            after = after,
            environment = environment,
            contributions = accumulator.toContributions(),
            boundaries = accumulator.boundaries.toList(),
            missingInputs = evaluation.missing,
            trend = trend(after),
            config = config,
        )
    }

    private fun appendHistory(
        history: List<EvolverSample>,
        values: Map<OutDim, EvolverFixed>,
        window: Int,
    ): List<EvolverSample> = (history + EvolverSample(values)).takeLast(window + 1)

    /**
     * 观测完整度置信度：只有 ADVANCE 拿到新环境观测并通过评估后，才按缺失项数重算
     * （完整观测可提升至 HIGH，Unknown 缺失仍按个数下降）。
     * RECOVER 无新观测，保持推进前的 Confidence，绝不把空缺失列表当作观测完整。
     */
    private fun confidenceAfter(
        operation: EvolverOperation,
        previous: Confidence,
        missingCount: Int,
    ): Confidence = when (operation) {
        EvolverOperation.RECOVER -> previous
        EvolverOperation.ADVANCE -> {
            val start = Confidence.entries.lastIndex
            val level = (start - missingCount * ThermoModelConfig.EVOLVE_CONFIDENCE_DROP_PER_MISSING)
                .coerceAtLeast(0)
            Confidence.entries[level]
        }
    }

    private fun evaluationFor(
        environment: EnvironmentSnapshot?,
        operation: EvolverOperation,
        mechanisms: List<ThermoMechanism>,
    ): Evaluation = when (operation) {
        EvolverOperation.ADVANCE ->
            evaluateAdvance(requireNotNull(environment) { "advance 必须带环境快照" }, mechanisms)
        EvolverOperation.RECOVER -> recoverEvaluation()
    }

    private fun recoverEvaluation(): Evaluation {
        val baseline = MechanismTarget(
            EvolverFixed.ofUnits(ThermoModelConfig.EVOLVE_BASELINE_UNITS),
        )
        val offers = OutDim.entries.associateWith { dim ->
            listOf(MechanismOffer(RECOVER_ID, dim, baseline))
        }
        // RECOVER 未请求环境观测：空 missing 仅表示没有待观测输入，不代表观测完整。
        // confidenceAfter 按 operation 分支保持原置信度，不据此回升。
        return Evaluation(offers, emptyList())
    }

    private fun evaluateAdvance(
        environment: EnvironmentSnapshot,
        mechanisms: List<ThermoMechanism>,
    ): Evaluation {
        val offers = OutDim.entries.associateWith { mutableListOf<MechanismOffer>() }
        val missing = environment.missingInputs().toMutableList()
        mechanisms.forEach { mechanism ->
            val evaluation = mechanism.evaluate(environment)
            OutDim.entries.forEach { dim ->
                collectOffer(mechanism.id, dim, evaluation.targets[dim], offers, missing)
            }
        }
        return Evaluation(
            offers = offers.mapValues { it.value.toList() },
            missing = missing.distinct(),
        )
    }

    private fun collectOffer(
        mechanismId: String,
        dim: OutDim,
        presence: Presence<MechanismTarget>?,
        offers: Map<OutDim, MutableList<MechanismOffer>>,
        missing: MutableList<String>,
    ) {
        when (presence) {
            is Present -> offers.getValue(dim).add(
                MechanismOffer(mechanismId, dim, presence.value),
            )
            is Unknown -> missing.add("mechanism:$mechanismId:${dim.name}")
            is NotApplicable -> Unit
            null -> Unit
        }
    }

    private fun splitSubsteps(dtTicks: Double, maxSubStep: Double): List<Double> {
        if (dtTicks == 0.0) return emptyList()
        // 1512：先在 Double 域核对子步数再 toInt，不依赖 Double→Int 溢出（极大商会截成 Int.MAX_VALUE）。
        val rawCount = ceil(dtTicks / maxSubStep - EPS)
        require(rawCount <= ThermoModelConfig.EVOLVE_MAX_SUBSTEPS.toDouble()) {
            "子步数超过单次上限: $rawCount > ${ThermoModelConfig.EVOLVE_MAX_SUBSTEPS}"
        }
        val count = rawCount.toInt().coerceAtLeast(MIN_SUBSTEPS)
        val each = dtTicks / count
        require(each <= maxSubStep + EPS) { "子步超过上限" }
        return List(count) { each }
    }

    private fun advanceValues(
        values: Map<OutDim, EvolverFixed>,
        offers: Map<OutDim, List<MechanismOffer>>,
        subDt: Double,
        config: ThermoEvolveConfig,
        stepIndex: Int,
        accumulator: Accumulator,
        remaining: MutableMap<OutDim, Long>,
    ): Map<OutDim, EvolverFixed> {
        val alphaLoad = alphaOf(subDt, config.tauLoadTicks)
        val alphaRecover = alphaOf(subDt, config.tauRecoverTicks)
        val next = LinkedHashMap<OutDim, EvolverFixed>()
        OutDim.entries.forEach { dim ->
            val current = values.getValue(dim)
            val dimOffers = offers[dim].orEmpty()
            val budget = remaining.getValue(dim)
            val updated = if (dimOffers.isEmpty()) {
                current
            } else {
                stepDimension(
                    dim, current, dimOffers, alphaLoad, alphaRecover, subDt, config, stepIndex,
                    accumulator, budget,
                )
            }
            remaining[dim] = (budget - abs(updated.raw - current.raw).toLong()).coerceAtLeast(0L)
            next[dim] = updated
        }
        return next
    }

    private fun stepDimension(
        dim: OutDim,
        current: EvolverFixed,
        offers: List<MechanismOffer>,
        alphaLoad: Double,
        alphaRecover: Double,
        subDt: Double,
        config: ThermoEvolveConfig,
        stepIndex: Int,
        accumulator: Accumulator,
        remaining: Long,
    ): EvolverFixed {
        val aggregate = averageTarget(offers)
        val alpha = if (aggregate >= current.raw) alphaLoad else alphaRecover
        val subCap = (config.maxStepChangeUnits.toLong() * EvolverFixed.RAW_ONE_UNIT * subDt)
            .roundToLong()
            .coerceAtLeast(0L)
        val maxDelta = minOf(subCap, remaining)
        val shareCap = maxDelta / offers.size
        var requested = current.raw.toLong()
        offers.forEach { offer ->
            val relax = (alpha * (offer.target.target.raw - current.raw) / offers.size)
                .roundToLong()
                .coerceIn(-shareCap, shareCap)
            // 1507：relax 与 couplingRaw 合计受同一份额上限；Long 中间累加避免极端耦合 Int 溢出。
            val amount = (relax + offer.target.couplingRaw.toLong())
                .coerceIn(-shareCap, shareCap)
            requested += amount
            accumulator.add(offer.mechanismId, dim, amount)
        }
        // 最终回 EvolverFixed 前显式限幅：先收进 Int 域，再由 boundary 夹到 0..RAW_MAX 并留痕。
        val requestedInt = requested.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        val clamped = boundary(requestedInt)
        if (clamped.clamped) {
            accumulator.boundaries.add(BoundaryEvent(dim, requestedInt, clamped.clampedRaw, stepIndex))
        }
        return EvolverFixed.clamped(clamped.clampedRaw)
    }

    private fun averageTarget(offers: List<MechanismOffer>): Int {
        val sum = offers.sumOf { it.target.target.raw.toLong() }
        return ((sum + offers.size / 2) / offers.size).toInt()
    }

    private fun alphaOf(dtTicks: Double, tauTicks: Double): Double =
        1.0 - exp(-dtTicks / tauTicks)

    private fun gradeOf(raw: Int): Int {
        val max = EvolverFixed.RAW_MAX
        return ((raw * ThermoModelConfig.GRADE_MAX + max / 2) / max)
            .coerceIn(ThermoModelConfig.GRADE_MIN, ThermoModelConfig.GRADE_MAX)
    }

    private fun directionOf(state: EvolverState, dim: OutDim): Direction {
        val history = state.history
        if (history.size < 2) return Direction.FLAT
        val latest = history.last().values.getValue(dim).raw
        val previous = history[history.size - 2].values.getValue(dim).raw
        return when {
            latest > previous -> Direction.UP
            latest < previous -> Direction.DOWN
            else -> Direction.FLAT
        }
    }

    private data class MechanismOffer(
        val mechanismId: String,
        val dim: OutDim,
        val target: MechanismTarget,
    )

    private data class Evaluation(
        val offers: Map<OutDim, List<MechanismOffer>>,
        val missing: List<String>,
    )

    private data class ContributionKey(val mechanismId: String, val dim: OutDim)

    private class Accumulator {
        val contributions: MutableMap<ContributionKey, Long> = LinkedHashMap()
        val boundaries: MutableList<BoundaryEvent> = ArrayList()

        fun add(mechanismId: String, dim: OutDim, amountRaw: Long) {
            val key = ContributionKey(mechanismId, dim)
            contributions[key] = (contributions[key] ?: 0L) + amountRaw
        }

        fun toContributions(): List<StepContribution> = contributions.entries
            .filter { it.value != 0L }
            .sortedWith(compareBy({ it.key.dim.ordinal }, { it.key.mechanismId }))
            .map {
                StepContribution(
                    it.key.mechanismId,
                    it.key.dim,
                    it.value.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt(),
                )
            }
    }
}
