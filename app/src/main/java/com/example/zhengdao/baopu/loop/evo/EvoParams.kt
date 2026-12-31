// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 可自进化的只有参数与阈值（闭集、一档一格）。
// 判据结构与拓扑不在类型系统里出现——想改也表达不出来。
package com.example.zhengdao.baopu.loop.evo

internal enum class EvoParamKey(val cn: String, val affected: String) {
    UNKNOWN_RATIO_LIMIT("UNKNOWN 占比阈值", "上浮门槛与治理中心只读详情"),
    FIVE_APPROVALS_N("连续全批提醒次数", "决策中心人批与放水提醒"),
    CONFLICT_SURFACE_MIN("未消解冲突上浮条数", "决策中心御案冲突组"),
    // 第一千四百零六批 · SNN 排序可塑性参数进官方闭集（本单核心）：档位即
    // PlasticWeights.relevanceW 的合法界（0..3），出厂档 0 与 933 字典序严格等价（1405 证明）。
    // 只承载「相关度维度」一档；其余四维（放电/适应/紧迫/规则）待后续批次给 schema 再扩，
    // 学习结果只作该维度的校正方向（资格迹），候选＝「只动该维度一档」的投影权重并
    // 机械验证投影自身有提升（见 EvoPlasticityCandidate.submitForReview，分阶段方案）。
    // 生效语义＝「授权的相关度排序权重」；v0 生产排序消费点未接（NOT_APPLIED，见 1406 报告）：
    // 人批落的是 776 生效账行，现行排序（933）在该消费点接线前逐字节不变。
    SNN_RANK_REL("SNN相关度排序权重", "933 候选先后顺序（只排序，不改判定）"),
}

internal data class EvoParamSpec(
    val key: EvoParamKey,
    val ladder: List<Double>,
    val currentGrade: Int,
) {
    init {
        require(ladder.isNotEmpty()) { "参数档位不得为空" }
        require(currentGrade in ladder.indices) { "当前档位越界" }
    }

    fun valueAt(grade: Int): Double = ladder[grade]

    fun currentValue(): Double = ladder[currentGrade]
}

internal object EvoParamRegistry {

    private val specs: Map<EvoParamKey, EvoParamSpec> = mapOf(
        EvoParamKey.UNKNOWN_RATIO_LIMIT to EvoParamSpec(
            EvoParamKey.UNKNOWN_RATIO_LIMIT, listOf(0.10, 0.15, 0.20, 0.25, 0.30), 2,
        ),
        EvoParamKey.FIVE_APPROVALS_N to EvoParamSpec(
            EvoParamKey.FIVE_APPROVALS_N, listOf(3.0, 4.0, 5.0, 6.0, 7.0), 2,
        ),
        EvoParamKey.CONFLICT_SURFACE_MIN to EvoParamSpec(
            EvoParamKey.CONFLICT_SURFACE_MIN, listOf(1.0, 2.0, 3.0), 0,
        ),
        EvoParamKey.SNN_RANK_REL to EvoParamSpec(
            EvoParamKey.SNN_RANK_REL, listOf(0.0, 1.0, 2.0, 3.0), 0,
        ),
    )

    fun spec(key: EvoParamKey): EvoParamSpec = specs.getValue(key)

    fun all(): List<EvoParamSpec> = EvoParamKey.entries.map { spec(it) }

    fun byWire(wire: String): EvoParamKey? = EvoParamKey.entries.firstOrNull { it.name == wire }

    fun format(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}

/** 一次只改一件：一条 [ParamChange] 就是一个参数从某档到某档。 */
internal data class ParamChange(val param: EvoParamKey, val fromGrade: Int, val toGrade: Int) {
    init {
        val spec = EvoParamRegistry.spec(param)
        require(fromGrade in spec.ladder.indices && toGrade in spec.ladder.indices) { "参数档位越界" }
    }

    fun steps(): Int = kotlin.math.abs(toGrade - fromGrade)

    fun fromValue(): Double = EvoParamRegistry.spec(param).valueAt(fromGrade)

    fun toValue(): Double = EvoParamRegistry.spec(param).valueAt(toGrade)
}

/** 必带反例：至少一条，带 id/输入/观察。 */
internal data class EvoCounterexample(val id: String, val input: String, val observed: String) {
    init {
        require(id.isNotBlank() && input.isNotBlank() && observed.isNotBlank()) { "反例三键不得为空" }
    }
}

internal enum class EvoProposalStatus(val wire: String, val cn: String) {
    PENDING_HUMAN("pending_human", "待批"),
    APPROVED("approved", "已批"),
    REJECTED("rejected", "人驳"),
    VETOED("vetoed", "双审否决"),
    BLOCKED("blocked", "拦下"),
    UNSAVED("unsaved", "未落盘"),
    /** 1463：同 proposalId 已存在（任何状态）一律拒收，不写任何新行。 */
    DUPLICATE("duplicate", "重复拒收"),
}

/** 候选提案（仅参数/阈值；评估证明只能是 786 判分器读数——叙事或排序，同一禁自评纪律）。 */
internal data class EvoProposal(
    val id: String,
    val changes: List<ParamChange>,
    val counterexamples: List<EvoCounterexample>,
    /** 第一千四百零六批：放宽为统一证据形态（叙事 [EvoEvalProof]／排序 [SnnRankEvalProof]）。 */
    val evaluation: EvoEvalEvidence? = null,
) {
    init {
        require(id.isNotBlank()) { "提案 id 不得为空" }
    }
}

/** 落盘后的提案状态（不回存整份判分报告，只留是否已过 786 判分与判分器身份）。 */
internal data class StoredEvoProposal(
    val id: String,
    val changes: List<ParamChange>,
    val counterexamples: List<EvoCounterexample>,
    val status: EvoProposalStatus,
    val atMs: Long,
    val evalPassed: Boolean,
    val graderWire: String,
)