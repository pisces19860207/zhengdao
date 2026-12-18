// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链 v0 规格出口：把四段链、变体表、三态与边界收成只读规格，
// 供 WorldModel 门面与 SimStep 只读出口转发（不进推演八阶段、不落账、不改既有档）。
package com.example.zhengdao.baopu.state.ejaculation

/** 一段（或链尾）的规格：档名清单＋依据＋来源口径。 */
internal data class GradeSpec(
    val id: String,
    val label: String,
    val basis: String,
    val grades: List<String>,
)

/** 射精链只读规格。 */
internal data class EjaculationChainSpec(
    val stages: List<GradeSpec>,
    val recovery: GradeSpec,
    val variants: List<VariantTraits>,
    val states: List<ThreeState>,
    val boundaries: List<String>,
    val separation: String,
)

/** 射精链唯一规格对象；全 internal（硬规七：公开面零变化）。 */
internal object EjaculationChain {

    const val ID: String = "1419"

    private val RECOVERY_SPEC: GradeSpec = GradeSpec(
        id = "recovery",
        label = "消退/不应期",
        basis = BASIS_RECOVERY,
        grades = RecoveryGrade.entries.map { it.label },
    )

    private val STAGE_SPECS: List<GradeSpec> = listOf(
        GradeSpec(
            id = ChainStage.AROUSAL.id,
            label = ChainStage.AROUSAL.label,
            basis = BASIS_AROUSAL,
            grades = ArousalGrade.entries.map { it.label },
        ),
        GradeSpec(
            id = ChainStage.PLATEAU.id,
            label = ChainStage.PLATEAU.label,
            basis = BASIS_PLATEAU,
            grades = PlateauGrade.entries.map { it.label },
        ),
        GradeSpec(
            id = ChainStage.EMISSION.id,
            label = ChainStage.EMISSION.label,
            basis = BASIS_EMISSION,
            grades = EmissionGrade.entries.map { it.label },
        ),
        GradeSpec(
            id = ChainStage.EXPULSION.id,
            label = ChainStage.EXPULSION.label,
            basis = BASIS_EXPULSION,
            grades = ExpulsionGrade.entries.map { it.label },
        ),
    )

    private val BOUNDARIES: List<String> = listOf(
        REF_810_EHS + "：本包不重立硬度档，硬度只作字符串引用，与射出互不推导",
        REF_868_DYNAMICS + "：本包消退/不应期是射精链尾段，与 868 勃起消退型分列",
        REF_730_RHYTHM + "：本包不重立节拍档",
        REF_780_VISCOSITY + "：本包不写黏稠，只给射出形态档",
        REF_1379_FLUID + "：本包不写液体量/色/味/液化",
    )

    private val SPEC: EjaculationChainSpec = EjaculationChainSpec(
        stages = STAGE_SPECS,
        recovery = RECOVERY_SPEC,
        variants = VariantRules.ALL,
        states = ThreeState.entries,
        boundaries = BOUNDARIES,
        separation = "射精/高潮/不应期默认耦合，可分离（" + SRC_SEPARATION + "）",
    )

    init {
        require(STAGE_SPECS.size == ChainStage.COUNT) { "射精链规格必须恰好四段" }
        require(STAGE_SPECS.all { it.basis.contains(".txt:") }) { "每一段依据必须带 file:行" }
        require(RECOVERY_SPEC.basis.contains(".txt:")) { "消退/不应期依据必须带 file:行" }
    }

    /** 只读规格（门面与推演只读出口转发这一个对象，不重算）。 */
    fun spec(): EjaculationChainSpec = SPEC

    /** 一行摘要，供只读出口回显。 */
    fun identityLine(): String =
        "1419射精链：四段(唤起/平台/泄精/射出)＋消退/不应期｜变体" + EjaculationVariant.COUNT +
            "｜三态" + ThreeState.COUNT + "｜硬度与射出分列"
}