// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链夹具：四段链默认档＋五种变体各自最小合法读数。
package com.example.zhengdao.baopu.state.ejaculation

/** 射精链测试夹具工厂（纯构造，无 IO）。 */
internal object EjaculationFixtures {

    fun reading(
        arousal: ArousalGrade = ArousalGrade.HIGH,
        plateau: PlateauGrade = PlateauGrade.CREST,
        emission: EmissionGrade = EmissionGrade.COMPLETE,
        expulsion: ExpulsionGrade = ExpulsionGrade.JET,
        recovery: RecoveryGrade = RecoveryGrade.REFRACTORY,
        variant: EjaculationVariant = EjaculationVariant.TYPICAL,
        capability: ThreeState = ThreeState.UNCERTAIN,
        hardnessRef: String = "EHS 3",
        erectionScope: ErectionScope = ErectionScope.UNSPECIFIED,
        contact: ContactMode = ContactMode.UNSPECIFIED,
        context: ContextMode = ContextMode.UNSPECIFIED,
        triad: TriadSigns = TriadSigns(),
        coupling: CouplingState = CouplingState.COUPLED,
        hardnessDrivesCapability: Boolean = false,
        note: String = "",
    ): EjaculationReading = EjaculationReading(
        arousal = arousal,
        plateau = plateau,
        emission = emission,
        expulsion = expulsion,
        recovery = recovery,
        variant = variant,
        capability = capability,
        hardnessRef = hardnessRef,
        erectionScope = erectionScope,
        contact = contact,
        context = context,
        triad = triad,
        coupling = coupling,
        hardnessDrivesCapability = hardnessDrivesCapability,
        note = note,
    )

    fun premature(expulsion: ExpulsionGrade = ExpulsionGrade.SEEP): EjaculationReading =
        reading(
            variant = EjaculationVariant.PREMATURE,
            expulsion = expulsion,
            hardnessRef = "EHS 2",
            capability = ThreeState.CAN,
        )

    fun handsFree(
        expulsion: ExpulsionGrade = ExpulsionGrade.SEEP,
        contact: ContactMode = ContactMode.NO_TOUCH,
        erectionScope: ErectionScope = ErectionScope.FLACCID,
    ): EjaculationReading = reading(
        variant = EjaculationVariant.HANDS_FREE,
        expulsion = expulsion,
        contact = contact,
        erectionScope = erectionScope,
        capability = ThreeState.CAN,
    )

    fun softFlow(
        expulsion: ExpulsionGrade = ExpulsionGrade.FLOW,
        erectionScope: ErectionScope = ErectionScope.FLACCID,
        triad: TriadSigns = TriadSigns(SignState.ABSENT, SignState.ABSENT, SignState.ABSENT),
    ): EjaculationReading = reading(
        variant = EjaculationVariant.SOFT_FLOW,
        expulsion = expulsion,
        erectionScope = erectionScope,
        triad = triad,
        capability = ThreeState.CAN,
        hardnessRef = "EHS 1",
    )

    fun nocturnal(
        context: ContextMode = ContextMode.SLEEP,
        triad: TriadSigns = TriadSigns(SignState.ABSENT, SignState.ABSENT, SignState.ABSENT),
    ): EjaculationReading = reading(
        variant = EjaculationVariant.NOCTURNAL,
        expulsion = ExpulsionGrade.FLOW,
        context = context,
        triad = triad,
        capability = ThreeState.UNCERTAIN,
    )
}