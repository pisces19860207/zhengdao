// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十八批 · G1–G6 判据：纯函数，同一输入两次跑结论逐字一致。
// 只回答「这个服装场景自相矛盾不矛盾」，不下体位/方式评价、不进闸、不落库。
// 唯一出口是 GarmentFinding.line()；每条结论带码、理由、来源、日期。
package com.example.zhengdao.baopu.state.garment

internal const val GARMENT_STATE_SOURCE = "928 服装状态四态 / 881 分工"
internal const val GARMENT_STATE_AS_OF = "2026-11-28"

/** 一条结论。构造即守：有码、有理由。 */
internal data class GarmentFinding(
    val verdict: GarmentVerdict,
    val code: String,
    val why: String,
    val source: String = GARMENT_STATE_SOURCE,
    val asOf: String = GARMENT_STATE_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
    }

    fun line(): String = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

internal object GarmentStateChecks {

    const val G1_MIXED = "G1-MIXED"
    const val G1_SHORTS_ZIPPER = "G1-SHORTS-ZIPPER"
    const val G2_RESTRICTION = "G2-RESTRICTION-NONROOT"
    const val G3_IMPOSSIBLE = "G3-IMPOSSIBLE-EXTRACT"
    const val G3_POSTURE = "G3-POSTURE-BLOCK"
    const val G5_UNDRESS = "G5-MUST-UNDRESS"

    /** G1：四态互斥——不得自相矛盾，也不得四态全不落。 */
    fun exclusivity(scene: GarmentScene): GarmentFinding? {
        if (!GarmentStateSwitch.enforceExclusive) return null
        contradiction(scene)?.let { return it }
        if (scene.detached) return null
        if (GarmentStateCatalog.matched(scene).isEmpty()) {
            return deny(G1_MIXED, "裤腰位置与掏出路径自相矛盾，四态一态都不落")
        }
        return null
    }

    /** G1：短裤不许开拉链掏出（多数无拉链，有拉链也不许开）。 */
    fun shortsZipper(scene: GarmentScene): GarmentFinding? {
        if (!scene.kind.isShorts) return null
        val viaZipper = scene.route == ExtractionRoute.ZIPPER || scene.zipper == ZipperState.OPENED
        if (!viaZipper) return null
        return deny(G1_SHORTS_ZIPPER, "短裤场景写「从拉链掏出」：短裤多数无拉链，有拉链也不许开")
    }

    /** G2：受限点只作用于根部；全身受限一律红。 */
    fun restriction(scene: GarmentScene): GarmentFinding? {
        if (scene.restriction == RestrictionPoint.WHOLE_BODY) {
            return deny(G2_RESTRICTION, "受限点只作用于根部，不许写成全身受限/无法大幅动作")
        }
        val hit = GarmentStateGuard.wholeBodyHit(scene.text) ?: return null
        return deny(G2_RESTRICTION, "叙述出现全身受限措辞（命中「$hit」），只许说根部受限")
    }

    /** G3：禁「绝对掏不出」；可写很费劲，也可改走法（从腰头/裤管口/只开缝）。 */
    fun difficulty(scene: GarmentScene): GarmentFinding? {
        if (!GarmentStateSwitch.enforceDifficulty) return null
        if (scene.difficulty.impossible) {
            return deny(G3_IMPOSSIBLE, "困难档只到「很费劲」，禁「绝对掏不出」；浅袋/无袋可改走法")
        }
        val hit = GarmentStateGuard.impossibleHit(scene.text) ?: return null
        return deny(G3_IMPOSSIBLE, "叙述出现绝对掏不出措辞（命中「$hit」），可改成很费劲或改走法")
    }

    /** G3：无外部约束时，坐姿不构成绝对障碍。 */
    fun posture(scene: GarmentScene): GarmentFinding? {
        if (!GarmentStateSwitch.enforcePosture) return null
        if (!scene.postureBlocksClaimed || scene.externalConstraint) return null
        return deny(G3_POSTURE, "无外部约束时写「坐着所以不行/只能站着」：坐姿不是绝对障碍")
    }

    /** G5：禁隐含「必须先脱」；反向变异时改成强制先脱。 */
    fun undress(scene: GarmentScene): GarmentFinding? {
        if (GarmentStateSwitch.requireUndressFirst) {
            return if (scene.requiresUndressFirst) null
            else deny(G5_UNDRESS, "本模式强制必须先脱，场景未先脱")
        }
        return if (scene.requiresUndressFirst) {
            deny(G5_UNDRESS, "禁止隐含「必须先把裤子脱掉才能做」：四态都在原位可完成")
        } else {
            null
        }
    }

    /** 一张场景的全量结论。 */
    fun all(scene: GarmentScene): List<GarmentFinding> = buildList {
        exclusivity(scene)?.let { add(it) }
        shortsZipper(scene)?.let { add(it) }
        restriction(scene)?.let { add(it) }
        difficulty(scene)?.let { add(it) }
        posture(scene)?.let { add(it) }
        undress(scene)?.let { add(it) }
    }

    fun verdictOf(findings: List<GarmentFinding>): GarmentVerdict = when {
        findings.any { it.verdict == GarmentVerdict.DENY } -> GarmentVerdict.DENY
        findings.any { it.verdict == GarmentVerdict.NEED_CHECK } -> GarmentVerdict.NEED_CHECK
        else -> GarmentVerdict.PASS
    }

    fun verdict(scene: GarmentScene): GarmentVerdict = verdictOf(all(scene))

    private fun contradiction(scene: GarmentScene): GarmentFinding? {
        val reason = when {
            scene.waistbandInPlace && scene.drop != WaistDrop.NONE -> "裤腰原位与下拉到大腿根/膝上同时出现"
            scene.pocketOnlyExposure && scene.drop != WaistDrop.NONE -> "裤兜只在原位却写了下拉"
            scene.fabricOnLeg && scene.drop == WaistDrop.NONE -> "布料卡在腿上却没有下拉"
            scene.detached && scene.waistbandInPlace -> "已脱却写裤腰原位"
            else -> null
        } ?: return null
        return deny(G1_MIXED, reason)
    }

    private fun deny(code: String, why: String): GarmentFinding =
        GarmentFinding(GarmentVerdict.DENY, code, why)
}
