package com.example.zhengdao.baopu.state.persona

internal data class PersonaEnhancement(
    val base: Persona,
    val values: PersonaValues,
    val state: PersonaMoodState,
    val contradictions: List<TraitContradiction>,
    // 983 接线③：view/frame 的**输入**缝，缺省 null ⇒ 总检与没有本单逐字节一致。
    // 人格包零 import 门禁不松，故这里一律写全限定名；判据本体不改。
    val opticalViewpoint: com.example.zhengdao.baopu.state.view.Viewpoint? = null,
    val opticalScene: com.example.zhengdao.baopu.state.view.SceneNodes? = null,
    val opticalTargets: List<com.example.zhengdao.baopu.state.view.NodeRef> = emptyList(),
    val opticalClaims: List<com.example.zhengdao.baopu.state.view.OcclusionClaim> = emptyList(),
    val opticalSubject: com.example.zhengdao.baopu.state.view.NodeRef? = null,
    val opticalFrame: com.example.zhengdao.baopu.state.frame.FramePerson? = null,
    val opticalSection: com.example.zhengdao.baopu.state.bodytype.SectionSpec? = null,
)

internal object PersonaEnhancementChecks {
    fun check(enhancement: PersonaEnhancement): CheckReport {
        val items = PersonaChecks.check(enhancement.base).items.toMutableList()
        items += PersonaValueChecks.check(enhancement.values, enhancement.base.core)
        items += PersonaStateChecks.check(enhancement.state)
        items += TraitContradictionChecks.check(enhancement.base.trait, enhancement.contradictions)
        enhancement.state.note?.let { note ->
            items += PersonaLanguage.clinical(note)
            items += PersonaLanguage.stigma(note)
            items += PersonaLanguage.determinism(note)
            items += PersonaLanguage.offSurfaceTags(listOf(note))
        }
        // 983 唯一生产调用点③：view/frame 判据进既有聚合总检；只把非通过项译成 CheckItem。
        // 通过项不进 CheckReport（人格总检既有口径只列问题），判据的 findings 本体一字未改。
        val viewpoint = enhancement.opticalViewpoint
        val scene = enhancement.opticalScene
        if (viewpoint != null && scene != null) {
            val viewReport = com.example.zhengdao.baopu.state.view.ViewChecks.report(
                viewpoint,
                scene,
                enhancement.opticalTargets,
                enhancement.opticalClaims,
                enhancement.opticalSubject,
            )
            items += viewReport.findings.mapNotNull { finding ->
                val severity = when (finding.state) {
                    com.example.zhengdao.baopu.state.view.ViewState.PASS -> null
                    com.example.zhengdao.baopu.state.view.ViewState.HINT -> Severity.WARNING
                    com.example.zhengdao.baopu.state.view.ViewState.RED -> Severity.ERROR
                }
                severity?.let { CheckItem(it, "VIEW-${finding.code}", finding.detail) }
            }
        }
        val frame = enhancement.opticalFrame
        if (frame != null) {
            val frameFindings = com.example.zhengdao.baopu.state.frame.FramePointChecks.all(
                frame,
                enhancement.opticalSection,
            )
            items += frameFindings.mapNotNull { finding ->
                val severity = when (finding.verdict) {
                    com.example.zhengdao.baopu.state.frame.FrameVerdict.PASS -> null
                    com.example.zhengdao.baopu.state.frame.FrameVerdict.HINT -> Severity.WARNING
                    com.example.zhengdao.baopu.state.frame.FrameVerdict.DENY -> Severity.ERROR
                }
                severity?.let { CheckItem(it, "FRAME-${finding.code}", finding.why) }
            }
        }
        return CheckReport(items)
    }
}
