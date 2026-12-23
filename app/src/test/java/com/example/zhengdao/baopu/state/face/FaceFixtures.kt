// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第八百一十六批 · 测试夹具：一张全员通过的基础面部单，按需改一两个字段造正负例。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade

/** 一条矛盾表的兑现夹具：表里的矛盾代码 → 测试侧期望命中的判据代码与关键词。 */
internal class FaceFixtureCase(
    val id: String,
    val contradictionCode: String,
    val expectCode: String,
    val token: String,
    val findings: () -> List<FaceFinding>,
)

internal object FaceFixtures {

    fun symmetry(level: SymmetryLevel = SymmetryLevel.SLIGHT, side: Side = Side.LEFT): FaceSymmetry =
        if (level == SymmetryLevel.NONE) FaceSymmetry(level, Side.NONE) else FaceSymmetry(level, side)

    fun bone(
        faceShape: FaceShape = FaceShape.SQUARE,
        symmetry: FaceSymmetry = symmetry(),
    ): FaceBone = FaceBone(
        faceShape = faceShape,
        jaw = JawGrade.CLEAR,
        cheek = CheekGrade.MID,
        chin = ChinShape.FLAT,
        cheekbone = Cheekbone.HIGH,
        jawWidth = JawWidth.WIDE,
        symmetry = symmetry,
    )

    fun eyes(shape: EyeShape = EyeShape.LONG, lid: LidType = LidType.INNER): EyeFeatures = EyeFeatures(
        size = EyeSize.MID,
        shape = shape,
        lid = lid,
        canthus = Canthus.FLAT,
        distance = EyeDistance.MID,
        depth = EyeDepth.MID,
    )

    fun brows(
        weight: BrowWeight = BrowWeight.MID,
        shape: BrowShape = BrowShape.STRAIGHT,
    ): BrowFeatures = BrowFeatures(
        weight = weight,
        shape = shape,
        spacing = BrowSpacing.MID,
        tail = BrowTail.FLAT,
    )

    fun nose(height: BridgeHeight = BridgeHeight.MID): NoseFeatures = NoseFeatures(
        height = height,
        bridge = NoseBridge.STRAIGHT,
        tip = NoseTip.FLESHY,
        alaWidth = AlaWidth.MID,
        tipDirection = TipDirection.STRAIGHT,
        nostrilShow = NostrilShow.SLIGHT,
    )

    fun ears(protrude: EarProtrude = EarProtrude.FLAT, lobe: LobeType = LobeType.FREE): EarFeatures =
        EarFeatures(protrude = protrude, size = EarSize.MID, lobe = lobe)

    fun skin(): SkinFeatures = SkinFeatures(
        type = SkinType.OILY,
        pores = PoreVisibility.VISIBLE,
        blemish = Blemish.FEW,
        texture = SkinTexture.MID,
    )

    /** 默认带「静息＋笑」两态，笑态嘴角上扬／颊部隆起／眼周微眯，与静息可辨。 */
    fun mouth(
        shape: MouthShape = MouthShape.UPPER_THIN_LOWER_FULL,
        corner: MouthCorner = MouthCorner.FLAT,
        poses: Map<MouthState, MouthPose> = mapOf(
            MouthState.SMILE to MouthPose(
                open = MouthOpen.SLIGHT,
                teeth = TeethVisible.SHOWN,
                corner = MouthCorner.UP,
                cheekRaise = CheekRaise.CLEAR,
                eyeSquint = EyeSquint.SLIGHT,
            ),
        ),
    ): MouthProfile = MouthProfile(
        shape = shape,
        cupidsBow = CupidsBow.MID,
        corner = corner,
        toothShow = ToothShow.HIDE,
        poses = poses,
    )

    fun hair(
        length: HairLength = HairLength.SHORT,
        parting: PartingStyle = PartingStyle.MIDDLE,
        partSide: Side = Side.NONE,
        front: FrontStyle = FrontStyle.EXPOSED,
        hairline: Hairline = Hairline.ROUND,
        styling: Styling = Styling.NATURAL,
        color: HairColor = HairColor.BLACK,
        dyeBasis: String = "",
        grayBasis: String = "",
        changes: List<HairChange> = emptyList(),
        baseline: HairState? = null,
    ): HairProfile = HairProfile(
        length = length,
        parting = parting,
        partingSide = partSide,
        texture = HairTexture.STRAIGHT,
        front = front,
        hairline = hairline,
        sideburn = Sideburn.SHORT,
        styling = styling,
        color = color,
        dyeBasis = dyeBasis,
        grayBasis = grayBasis,
        changes = changes,
        baseline = baseline,
    )

    fun beard(
        shape: BeardShape = BeardShape.STUBBLE,
        length: BeardLength = BeardLength.SHORT,
        trim: BeardTrim = BeardTrim.TRIMMED,
    ): BeardProfile = BeardProfile(shape = shape, length = length, trim = trim)

    fun glasses(
        frame: GlassesFrame = GlassesFrame.HALF,
        glare: LensGlare = LensGlare.NONE,
    ): GlassesProfile = GlassesProfile(frame = frame, glare = glare)

    fun tattoo(
        kind: TattooKind = TattooKind.NONE,
        pos: TattooPos = TattooPos.NONE,
        size: TattooSize = TattooSize.NONE,
        note: String = "",
    ): TattooProfile = TattooProfile(kind = kind, pos = pos, size = size, note = note)

    fun axillary(
        density: DensityGrade = DensityGrade.MEDIUM,
        edge: EdgeGrade = EdgeGrade.NATURAL,
        laterality: Laterality = Laterality.SYMMETRIC,
        side: Side = Side.NONE,
        color: HairColor = HairColor.BLACK,
        colorBasis: String = "",
        changes: List<AxillaryChange> = emptyList(),
        baseline: AxillaryBaseline? = null,
    ): AxillaryProfile = AxillaryProfile(
        density = density,
        edge = edge,
        laterality = laterality,
        side = side,
        color = color,
        colorBasis = colorBasis,
        changes = changes,
        baseline = baseline,
    )

    /** 基础单：全部类齐、无矛盾、无提示。 */
    fun base(role: String = "甲"): FaceClaim = FaceClaim(
        roleId = role,
        ageTier = AgeTier.MID,
        pubertyTier = PubertyTier.SETTLED,
        work = WorkContext.INDOOR,
        basis = "设定卡原文",
        bone = bone(),
        eyes = eyes(),
        brows = brows(),
        nose = nose(),
        ears = ears(),
        skin = skin(),
        mouth = mouth(),
        hair = hair(),
        beard = beard(),
        glasses = glasses(),
        tattoo = tattoo(),
        axillary = axillary(),
        note = "",
    )

    /** 默认清爽帅哥配置（无依据）：浓眉上挑／高鼻梁／薄唇／三七分。 */
    fun defaultHandsome(role: String = "乙"): FaceClaim = base(role).copy(
        basis = "",
        brows = brows(weight = BrowWeight.THICK, shape = BrowShape.RAISED),
        nose = nose(height = BridgeHeight.HIGH),
        mouth = mouth(shape = MouthShape.THIN),
        hair = hair(parting = PartingStyle.THREE_SEVEN),
    )

    /** 十二条矛盾组合的夹具（与 FaceCatalog.CONTRADICTIONS 逐条对上）。 */
    val contradictions: List<FaceFixtureCase> = listOf(
        FaceFixtureCase(
            "CF1", "C-FACE-HANDSOME-NO-BASIS", FaceChecks.S2_HANDSOME, "无依据",
            findings = { FaceChecks.review(defaultHandsome()) },
        ),
        FaceFixtureCase(
            "CF2", "C-MOUTH-SHAPE-UNCHANGED", FaceChecks.S3_MOUTH_DEFORM, "形变",
            findings = {
                val c = base("丙").copy(
                    mouth = mouth(poses = mapOf(MouthState.SMILE to MouthPose.REST)),
                )
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF3", "C-HAIR-RECEDING-FRINGE", FaceChecks.S4_HAIRLINE, "齐刘海",
            findings = {
                val c = base("丁").copy(hair = hair(hairline = Hairline.M_RECEDING, front = FrontStyle.FULL_FRINGE))
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF4", "C-HAIR-OCC-GREASY", FaceChecks.HINT_HAIR_OCC, "油头",
            findings = {
                val c = base("戊").copy(work = WorkContext.CONSTRUCTION, hair = hair(styling = Styling.SET))
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF5", "C-BEARD-YOUNG-FULL", FaceChecks.S4_BEARD_AGE, "全须修整",
            findings = {
                val c = base("己").copy(
                    ageTier = AgeTier.YOUNG,
                    beard = beard(shape = BeardShape.FULL, length = BeardLength.LONG, trim = BeardTrim.TRIMMED),
                )
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF6", "C-HAIR-COLOR-AGE", FaceChecks.S5_HAIR_COLOR, "灰白",
            findings = {
                val c = base("庚").copy(ageTier = AgeTier.YOUNG, hair = hair(color = HairColor.GRAY))
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF7", "C-AXILLARY-AGE", FaceChecks.S4_AX_AGE, "腋毛分布",
            findings = {
                val c = base("辛").copy(
                    pubertyTier = PubertyTier.EARLY,
                    axillary = axillary(density = DensityGrade.DENSE),
                )
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF8", "C-AXILLARY-CHANGE", FaceChecks.AX_CHANGE, "时间依据",
            findings = {
                val c = base("壬").copy(
                    axillary = axillary(
                        density = DensityGrade.SPARSE,
                        edge = EdgeGrade.SHAVED,
                        baseline = AxillaryBaseline(DensityGrade.DENSE, EdgeGrade.NATURAL),
                    ),
                )
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF9", "C-TATTOO-COVERAGE", FaceChecks.TATTOO_COVER, "大图案",
            findings = {
                val c = base("癸").copy(
                    tattoo = tattoo(kind = TattooKind.LARGE, pos = TattooPos.BACK, size = TattooSize.SMALL),
                )
                FaceChecks.review(c)
            },
        ),
        FaceFixtureCase(
            "CF10", "C-NUMERIC", FaceChecks.S6_NUMERIC, "禁数值",
            findings = { FaceChecks.review(base("子").copy(note = "发长 3 厘米")) },
        ),
        FaceFixtureCase(
            "CF11", "C-SHAPE-ALL-SAME", FaceChecks.SHAPE_ALL_SAME, "六组五官形状全同",
            findings = {
                val a = base("丑")
                val b = base("寅").copy(glasses = glasses(frame = GlassesFrame.THICK))
                FaceChecks.scene(listOf(a, b))
            },
        ),
        FaceFixtureCase(
            "CF12", "C-ACCESSORY-ONLY", FaceChecks.HINT_ACCESSORY, "只换了配件",
            findings = {
                val a = base("卯")
                val b = base("辰").copy(glasses = glasses(frame = GlassesFrame.THICK))
                FaceChecks.scene(listOf(a, b))
            },
        ),
    )
}