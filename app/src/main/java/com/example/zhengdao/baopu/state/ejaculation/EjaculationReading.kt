// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链读数：四段链（唤起→平台→泄精→射出）＋消退/不应期尾段，
// 每段只给 0–3 档与依据（file:行）；三态另列，硬度只作字符串引用且与射出分列。
// 输出唯一出口是 [EjaculationReading.line]（过 [EjaculationGuard.safe]）。
package com.example.zhengdao.baopu.state.ejaculation

/** 只看硬度时的读数：硬度本身永远只回三态的不定，不推能/不能。 */
internal data class HardnessOnlyReading(val hardnessRef: String, val state: ThreeState)

/**
 * 一次射精链的结构化读数。
 *
 * 字段分列、互不推导：
 * - 四段链各一档（[arousal]/[plateau]/[emission]/[expulsion]）＋尾段 [recovery]；
 * - [capability] 三态（能/不能/不定）与 [hardnessRef] 是两个字段；
 * - [variant] 变体闭集；[erectionScope]/[contact]/[context] 只供变体约束核对；
 * - [coupling] 表示射精/高潮/不应期默认耦合或解耦；
 * - [triad] 承 1022 三征，只作征象；
 * - [hardnessDrivesCapability] 是缺陷注入点（正常恒 false），用于负例证伪「硬度推射出」。
 */
internal data class EjaculationReading(
    val arousal: ArousalGrade,
    val plateau: PlateauGrade,
    val emission: EmissionGrade,
    val expulsion: ExpulsionGrade,
    val recovery: RecoveryGrade,
    val variant: EjaculationVariant = EjaculationVariant.TYPICAL,
    val capability: ThreeState = ThreeState.DEFAULT,
    val hardnessRef: String = "",
    val erectionScope: ErectionScope = ErectionScope.UNSPECIFIED,
    val contact: ContactMode = ContactMode.UNSPECIFIED,
    val context: ContextMode = ContextMode.UNSPECIFIED,
    val triad: TriadSigns = TriadSigns(),
    val coupling: CouplingState = CouplingState.COUPLED,
    val hardnessDrivesCapability: Boolean = false,
    val note: String = "",
) {
    /** 四段链的段—档配对，顺序固定为唤起→平台→泄精→射出。 */
    fun stageReadings(): List<Pair<ChainStage, StageGradeValue>> = listOf(
        ChainStage.AROUSAL to arousal,
        ChainStage.PLATEAU to plateau,
        ChainStage.EMISSION to emission,
        ChainStage.EXPULSION to expulsion,
    )

    /** 四段各自一行：档（0–3）＋依据（file:行）。 */
    fun stageLines(): List<String> = stageReadings().map { (stage, grade) ->
        stage.label + "=" + grade.label + "（" + grade.level + "）｜依据=" + stage.basis()
    }

    /** 链尾一行：消退/不应期档与依据。 */
    fun recoveryLine(): String =
        "消退/不应期=" + recovery.label + "（" + recovery.level + "）｜依据=" + BASIS_RECOVERY

    /** 唯一出口：过统一文字闸（805 三道＋本包五道）。 */
    fun line(): String {
        val text = buildString {
            append(stageLines().joinToString("｜"))
            append("｜").append(recoveryLine())
            append("｜变体=").append(variant.label)
            append("｜态=").append(capability.label)
            append("｜硬度=").append(hardnessLabel(hardnessRef))
            append("｜耦合规=").append(coupling.label)
            append("｜三征=").append(triad.breath.label)
                .append("/").append(triad.tension.label)
                .append("/").append(triad.seep.label)
            if (note.isNotBlank()) append("｜注=").append(note)
        }
        EjaculationGuard.safe(text)
        return text
    }
}

/** 硬度引用为空时写「未给」，不脑补任何 EHS 级。 */
internal fun hardnessLabel(hardnessRef: String): String =
    if (hardnessRef.isBlank()) "未给" else hardnessRef