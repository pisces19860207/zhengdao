// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：出处表（判据 R2 的「给 file:行」在这里落地）。
//
// 为什么单开一张表：冲突的红要指到"哪一行说的"，而且行号会随三源改动漂移——
// 漂了就等于出处说谎。所以每条 [SourceRef] 都带一个锚点片段，
// AppearanceSourceAssertTest 会打开磁盘逐条核「第 line 行确实包含 anchor」，
// 漂一行就红，逼着改这一批的人同步改表（出处不许口说）。
//
// 本文件只放常量，不含任何逻辑；三源的文件路径与行号**只在这里出现一次**。
package com.example.zhengdao.baopu.state.appearance

internal object AppearanceProvenance {

    private const val FORM_DIR = "app/src/main/java/com/example/zhengdao/baopu/state/form/"
    private const val CASTING_DIR = "app/src/main/java/com/example/zhengdao/baopu/state/casting/"
    private const val PORTRAIT_DIR = "app/src/main/java/com/example/zhengdao/baopu/portrait/"

    // ── 形态（815，baopu/state/form）──────────────────────────────────────────

    /** 身高：HumanBodySpec 的入参本尊（不是 815 推算出来的任何派生量）。 */
    val heightCm = SourceRef(FORM_DIR + "HumanBodySpec.kt", 130, "val heightCm: Double,")
    val weightKg = SourceRef(FORM_DIR + "HumanBodySpec.kt", 131, "val weightKg: Double,")
    val bodyFatPct = SourceRef(FORM_DIR + "HumanBodySpec.kt", 132, "val bodyFatPct: Double,")
    val pecMass = SourceRef(FORM_DIR + "HumanBodySpec.kt", 76, "val pecMass: Double? = null,")
    val absBlocks = SourceRef(FORM_DIR + "HumanBodySpec.kt", 78, "val absBlocks: Int? = null,")

    /** 三条比例：带出身（实测/推算）＋source＋asOf 的 Sourced（815 的读数类型）。 */
    val shoulderRatio = SourceRef(FORM_DIR + "BodyFrame.kt", 13, "val shoulder: Sourced,")
    val armSpanRatio = SourceRef(FORM_DIR + "BodyFrame.kt", 14, "val armSpan: Sourced,")
    val headBodyRatio = SourceRef(FORM_DIR + "BodyFrame.kt", 15, "val headBody: Sourced,")

    /** 头高占比＝头身比的倒数（815 已有的换算，本包不再算一遍）。 */
    val headFraction = SourceRef(FORM_DIR + "BodyFrame.kt", 19, "val headHeightFrac: Double")
    val muscleGrade = SourceRef(FORM_DIR + "BodyFrame.kt", 32, "val muscleGrade: Int,")

    val skinElasticity = SourceRef(FORM_DIR + "BodyState.kt", 74, "val elasticity: Sourced,")
    val skinHair = SourceRef(FORM_DIR + "BodyState.kt", 75, "val hair: Sourced,")

    val lengthErectMm = SourceRef(FORM_DIR + "GenitalModel.kt", 141, "val lengthErectMm: Sourced =")
    val lengthFlaccidMm = SourceRef(FORM_DIR + "GenitalModel.kt", 154, "val lengthFlaccidMm: Sourced =")

    // ── 外观卡（850 基于 817，baopu/state/casting）────────────────────────────

    /** 卡上全部已设定字段就存在这一张表里（逐字段的档名列表）。 */
    val cardValues =
        SourceRef(CASTING_DIR + "CastingModel.kt", 40, "val values: Map<String, List<String>> = emptyMap(),")

    // ── 立绘（597，baopu/portrait）────────────────────────────────────────────

    val portraitAspect = SourceRef(PORTRAIT_DIR + "PortraitFeatures.kt", 50, "val aspect: String,")
    val portraitExtent = SourceRef(PORTRAIT_DIR + "PortraitFeatures.kt", 51, "val extent: Extent,")
    val portraitHeadFraction = SourceRef(PORTRAIT_DIR + "PortraitFeatures.kt", 53, "val headFraction: Double,")
    val portraitHair =
        SourceRef(PORTRAIT_DIR + "PortraitFeatures.kt", 60, "val hairColor: PaletteColor? get() = hair.firstOrNull()")
    val portraitEye =
        SourceRef(PORTRAIT_DIR + "PortraitFeatures.kt", 61, "val eyeColor: PaletteColor? get() = eyes.firstOrNull()")
    val portraitClothing =
        SourceRef(
            PORTRAIT_DIR + "PortraitFeatures.kt",
            62,
            "val clothingColor: PaletteColor? get() = clothing.firstOrNull()",
        )

    /** 全套出处（门禁逐条核行号用；顺序固定）。 */
    val ALL: List<SourceRef> = listOf(
        heightCm, weightKg, bodyFatPct, pecMass, absBlocks,
        shoulderRatio, armSpanRatio, headBodyRatio, headFraction, muscleGrade,
        skinElasticity, skinHair, lengthErectMm, lengthFlaccidMm,
        cardValues,
        portraitAspect, portraitExtent, portraitHeadFraction, portraitHair, portraitEye, portraitClothing,
    )
}
