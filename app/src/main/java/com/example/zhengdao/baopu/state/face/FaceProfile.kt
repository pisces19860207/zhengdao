// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百一十六批 · 档案形状：骨相／五官方位／嘴型四态／发型／胡须／眼镜／纹身／腋毛。
//
// 缺项**构造得出来**（字段可空），交给 FaceChecks 红；提前拦掉就看不到「缺 ⇒ 红」。
// 结构性约束只放一条硬规则：左右方向与程度必须配对（轻／明显带方向，无带「无方向」）。
//
// 跨包只读引用三处：815 的 AgeTier（年龄档）、939 的 PubertyTier（青春期档）、
// 1010 的 DensityGrade／EdgeGrade（腋毛分布／边界照同一套枚举，不另抄）。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade

/** 左右对称性：程度＋方向。不对称必须带左或右，程度「无」必须不带方向。 */
internal data class FaceSymmetry(
    val level: SymmetryLevel,
    val side: Side = Side.NONE,
) {
    init {
        require((level == SymmetryLevel.NONE) == (side == Side.NONE)) {
            "对称性：无不对称不带方向，轻／明显必须带左或右"
        }
    }

    val label: String get() = level.label + if (side == Side.NONE) "" else "·" + side.label
}

/** 眼：大小／形状／眼皮／眼角／眼距／眼窝（原单档位＋追加形状库合并）。 */
internal data class EyeFeatures(
    val size: EyeSize,
    val shape: EyeShape,
    val lid: LidType,
    val canthus: Canthus,
    val distance: EyeDistance,
    val depth: EyeDepth,
)

/** 眉：浓淡／形状／眉距／眉尾。 */
internal data class BrowFeatures(
    val weight: BrowWeight,
    val shape: BrowShape,
    val spacing: BrowSpacing,
    val tail: BrowTail,
)

/** 鼻：鼻梁高低／鼻梁形状／鼻头／鼻翼／鼻尖朝向／鼻孔外露。 */
internal data class NoseFeatures(
    val height: BridgeHeight,
    val bridge: NoseBridge,
    val tip: NoseTip,
    val alaWidth: AlaWidth,
    val tipDirection: TipDirection,
    val nostrilShow: NostrilShow,
)

/** 耳：耳廓／大小／耳垂。 */
internal data class EarFeatures(
    val protrude: EarProtrude,
    val size: EarSize,
    val lobe: LobeType,
)

/** 皮肤：油干中性／毛孔／瑕疵／质感。 */
internal data class SkinFeatures(
    val type: SkinType,
    val pores: PoreVisibility,
    val blemish: Blemish,
    val texture: SkinTexture = SkinTexture.MID,
)

/** 脸型骨相：六档脸型＋下颌线／颊部／下巴＋三组骨相形状＋左右对称。 */
internal data class FaceBone(
    val faceShape: FaceShape,
    val jaw: JawGrade,
    val cheek: CheekGrade,
    val chin: ChinShape,
    val cheekbone: Cheekbone,
    val jawWidth: JawWidth,
    val symmetry: FaceSymmetry,
) {
    /** 追加形状库的点名 `chinShape`：与 `chin` 同值，避免两处真源。 */
    val chinShape: ChinShape get() = chin
}

/** 嘴型单态形变。静息默认全「合／不露／平／无／无／常态／松」。 */
internal data class MouthPose(
    val open: MouthOpen = MouthOpen.CLOSED,
    val teeth: TeethVisible = TeethVisible.NONE,
    val corner: MouthCorner = MouthCorner.FLAT,
    val cheekRaise: CheekRaise = CheekRaise.NONE,
    val eyeSquint: EyeSquint = EyeSquint.NONE,
    val lipLine: LipLine = LipLine.NORMAL,
    val chinTension: ChinTension = ChinTension.RELAXED,
) {
    /** 说话必须有张口或齿显变化（相对静息）；只换形容词不算。 */
    fun speakChanged(rest: MouthPose): Boolean =
        open != rest.open || teeth != rest.teeth

    /** 笑必须有嘴角／颊部／眼周之一的变化；只写「他笑了」不算。 */
    fun smileChanged(rest: MouthPose): Boolean =
        corner != rest.corner || cheekRaise != rest.cheekRaise || eyeSquint != rest.eyeSquint

    /** 紧抿必须有唇线压薄或下巴紧之一的变化。 */
    fun pressChanged(rest: MouthPose): Boolean =
        lipLine != rest.lipLine || chinTension != rest.chinTension

    companion object {
        val REST: MouthPose = MouthPose()
    }
}

/** 嘴型：静态五档＋唇峰／嘴角／笑时齿显＋动态各态形变。 */
internal data class MouthProfile(
    val shape: MouthShape,
    val cupidsBow: CupidsBow,
    val corner: MouthCorner,
    val toothShow: ToothShow,
    val poses: Map<MouthState, MouthPose> = emptyMap(),
) {
    /** 静息态：显式给了就用给的，没给按静态嘴角补一个默认静息。 */
    val restPose: MouthPose
        get() = poses[MouthState.REST] ?: MouthPose.REST.copy(corner = corner)

    /** 已有的状态：静息默认在；其余按 poses 里显式给的算，按四态固定顺序排。 */
    val states: Set<MouthState>
        get() = MouthState.entries.filter { it == MouthState.REST || it in poses.keys }.toSet()

    fun poseOf(state: MouthState): MouthPose? =
        if (state == MouthState.REST) restPose else poses[state]
}

/** 头发基线：只记参与「变没变」判定的六项；无基线就是新出场，不算变化。 */
internal data class HairState(
    val length: HairLength,
    val parting: PartingStyle,
    val texture: HairTexture,
    val front: FrontStyle,
    val styling: Styling,
    val color: HairColor,
)

/** 一次头发变化及其时间依据（剪了／长了／淋湿了…）。依据空白由判据红。 */
internal data class HairChange(
    val kind: HairChangeKind,
    val basis: String = "",
)

/** 发型：八项＋染／灰白依据＋变化与基线。 */
internal data class HairProfile(
    val length: HairLength,
    val parting: PartingStyle,
    val partingSide: Side = Side.NONE,
    val texture: HairTexture,
    val front: FrontStyle,
    val hairline: Hairline,
    val sideburn: Sideburn,
    val styling: Styling,
    val color: HairColor,
    val dyeBasis: String = "",
    val grayBasis: String = "",
    val changes: List<HairChange> = emptyList(),
    val baseline: HairState? = null,
) {
    val state: HairState get() = HairState(length, parting, texture, front, styling, color)
}

/** 胡须：形态＋长度档＋修剪度。 */
internal data class BeardProfile(
    val shape: BeardShape,
    val length: BeardLength,
    val trim: BeardTrim,
)

/** 眼镜：镜框＋镜片反光。 */
internal data class GlassesProfile(
    val frame: GlassesFrame,
    val glare: LensGlare = LensGlare.NONE,
)

/** 纹身：类型＋位置＋覆盖面积档；note 只用于「整背都是」那类文字断言。 */
internal data class TattooProfile(
    val kind: TattooKind,
    val pos: TattooPos = TattooPos.NONE,
    val size: TattooSize = TattooSize.NONE,
    val note: String = "",
)

/** 腋毛基线：只记分布与边界两轴。 */
internal data class AxillaryBaseline(
    val density: DensityGrade,
    val edge: EdgeGrade,
)

/** 一次腋毛变化及其时间依据（剃了／长了）。 */
internal data class AxillaryChange(
    val kind: AxillaryChangeKind,
    val basis: String = "",
)

/**
 * 腋毛：分布（1010 DensityGrade）＋边界（1010 EdgeGrade）＋左右＋颜色（同发色档）＋变化依据。
 * 分布与边界是两条轴：剃过不等于无毛（1010 S2 口径，原样沿用）。
 */
internal data class AxillaryProfile(
    val density: DensityGrade,
    val edge: EdgeGrade,
    val laterality: Laterality,
    val side: Side = Side.NONE,
    val color: HairColor,
    val colorBasis: String = "",
    val changes: List<AxillaryChange> = emptyList(),
    val baseline: AxillaryBaseline? = null,
)

/**
 * 一个角色的整张面部断言。字段可空＝缺口构造得出来，由判据红。
 * [main] 为 false 的角色不进同场差异下限（群演／路人）。
 */
internal data class FaceClaim(
    val roleId: String,
    val ageTier: AgeTier? = null,
    val pubertyTier: PubertyTier? = null,
    val work: WorkContext = WorkContext.NONE,
    val basis: String = "",
    val main: Boolean = true,
    val bone: FaceBone? = null,
    val eyes: EyeFeatures? = null,
    val brows: BrowFeatures? = null,
    val nose: NoseFeatures? = null,
    val ears: EarFeatures? = null,
    val skin: SkinFeatures? = null,
    val mouth: MouthProfile? = null,
    val hair: HairProfile? = null,
    val beard: BeardProfile? = null,
    val glasses: GlassesProfile? = null,
    val tattoo: TattooProfile? = null,
    val axillary: AxillaryProfile? = null,
    val note: String = "",
    val duplicateNote: String = "",
) {
    init {
        require(roleId.isNotBlank()) { "角色缺标识：结论点名不了" }
    }
}

/** 一条结论：三态＋代码＋理由。理由带角色名与档名，可回放。 */
internal data class FaceFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
    }

    fun line(): String = "[" + verdict.label + "] " + code + "：" + why
}