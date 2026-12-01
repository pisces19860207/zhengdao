// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百六十七批 · 夹具：五组齐＋合法组合＋互斥＋过渡态＋越级。
// 每个夹具只坏一处，坏在哪写在函数名上；判据测试对着名字断言，不靠"差不多红一条"。
package com.example.zhengdao.baopu.state.bodyparts

internal object GenitalShapeFixtures {

    /** 成年常规一条：撞不上任何互斥（对应 C01）。 */
    fun legal(): GenitalShapeBlock = GenitalShapeBlock(
        length = LengthTier.MID,
        girth = Girth.MEDIUM,
        curve = CurveTier.STRAIGHT,
        glansShape = GlansShapeTier.DOME,
        skin = SkinTier.ENOUGH,
        puberty = PubertyTier.SETTLED,
        phase = PhaseTier.ERECT,
    )

    /** 极短极粗＋发育未起（X01）。皮量适中，省得同时撞 X03。 */
    fun shortThickUndeveloped(): GenitalShapeBlock = GenitalShapeBlock(
        length = LengthTier.SHORT,
        girth = Girth.THICK,
        curve = CurveTier.SLIGHT,
        glansShape = GlansShapeTier.ROUND,
        skin = SkinTier.ENOUGH,
        puberty = PubertyTier.NOT_STARTED,
        phase = PhaseTier.FLACCID,
    )

    /** 与 X01 只差发育一档：渐显。这一组必须绿。 */
    fun shortThickDeveloping(): GenitalShapeBlock = shortThickUndeveloped().copy(
        puberty = PubertyTier.DEVELOPING,
    )

    /** 疲软态已顶长与粗两档（X04）。 */
    fun flaccidTop(): GenitalShapeBlock = legal().copy(
        length = LengthTier.LONG,
        girth = Girth.THICK,
        phase = PhaseTier.FLACCID,
    )

    /** 越到三级几何（S5）。 */
    fun overL2(): GenitalShapeBlock = legal().copy(level = AssemblyLevel.L3_SURFACE)

    /** 跳着走：疲软直接到勃起。 */
    fun jumpFrames(): List<PhaseTier> = listOf(PhaseTier.FLACCID, PhaseTier.ERECT)

    /** 正常过渡：疲软 → 半勃 → 勃起。 */
    fun smoothFrames(): List<PhaseTier> = listOf(
        PhaseTier.FLACCID, PhaseTier.SEMI, PhaseTier.ERECT,
    )

    /** 走个不停：四帧（上限三帧）。 */
    fun endlessFrames(): List<PhaseTier> = listOf(
        PhaseTier.FLACCID, PhaseTier.SEMI, PhaseTier.ERECT, PhaseTier.ERECT,
    )

    /** 来回走：疲软 → 半勃 → 疲软。 */
    fun backFrames(): List<PhaseTier> = listOf(
        PhaseTier.FLACCID, PhaseTier.SEMI, PhaseTier.FLACCID,
    )

    /** 疲软比勃起还长（S3 的那条例）。 */
    fun flaccidLongerThanErect(): Pair<GenitalShapeBlock, GenitalShapeBlock> =
        legal().copy(length = LengthTier.LONG, girth = Girth.THICK, phase = PhaseTier.FLACCID) to
            legal().copy(length = LengthTier.MID, girth = Girth.MEDIUM, phase = PhaseTier.ERECT)

    /** 正常的疲软／勃起一对：勃起更长更粗。 */
    fun flaccidShorterThanErect(): Pair<GenitalShapeBlock, GenitalShapeBlock> =
        legal().copy(length = LengthTier.BELOW, girth = Girth.SLIM, phase = PhaseTier.FLACCID) to
            legal().copy(length = LengthTier.MID, girth = Girth.MEDIUM, phase = PhaseTier.ERECT)
}
