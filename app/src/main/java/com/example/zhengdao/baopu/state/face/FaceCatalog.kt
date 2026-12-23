// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百一十六批 · 唯一真相表：六组五官形状、四条档案倾向、十二条矛盾组合、默认帅哥组合。
// 表驱动＋构造即校验：档数不对、标签带阿拉伯数字、腋毛分布档借了里程碑词、矛盾表少一条，
// 类加载时直接起不来——尺子坏了不该等夹具跑起来才发现。
//
// 腋毛不另抄枚举：分布／边界直接引用 1010 的 DensityGrade／EdgeGrade（同一套枚举）。
// 939 的 PubertyMilestone.BODY_HAIR（「体毛腋毛」）只是里程碑词，不是分布档——类加载锁死两边不等。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.PubertyMilestone
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade

/** 五官形状六组（差异下限按这六组数）。 */
internal enum class ShapeGroup(val label: String) {
    EYE("眼"),
    NOSE("鼻"),
    LIP("唇"),
    EAR("耳"),
    BROW("眉"),
    BONE("骨相"),
    ;

    companion object {
        const val COUNT: Int = 6
    }
}

/** 一条档案倾向：只给方向，不做硬判（防脸谱化）。 */
internal data class TendencySpec(val archive: String, val direction: String) {
    init {
        require(archive.isNotBlank() && direction.isNotBlank()) { "档案倾向不许空字段" }
    }
}

/** 一条矛盾组合：代码＋说法＋夹具编号＋为什么矛盾。夹具编号在测试侧逐条兑现。 */
internal data class ContradictionSpec(
    val code: String,
    val title: String,
    val fixtureId: String,
    val rule: String,
) {
    init {
        require(code.isNotBlank() && title.isNotBlank() && fixtureId.isNotBlank() && rule.isNotBlank()) {
            "矛盾表一行不许有空字段：$fixtureId"
        }
    }
}

internal object FaceCatalog {

    const val SHAPE_REJECT: String = "五官形状必须六组齐（眼／鼻／唇／耳／眉／骨相），缺一组即红"
    const val LABEL_DIGIT_REJECT: String = "档名一律汉字：枚举标签里不许出现阿拉伯数字"
    const val CONTRADICTION_REJECT: String = "矛盾组合表至少十二条，每条必须有夹具编号：少一条即红"
    const val MILESTONE_NOT_GRADE: String =
        "939 的「体毛腋毛」只是里程碑词，不是腋毛分布档；分布档只认 1010 的无／稀／中／密"
    const val FACT_LAYER_NOTE: String = "骨相与五官属事实层（结构守恒、取值自由）；修辞属表达层"

    /** 六组形状，按派工单顺序：眼→鼻→唇→耳→眉→骨相。 */
    val SHAPE_GROUPS: List<ShapeGroup> = ShapeGroup.entries.toList()

    /** 同场多角色雷同判定的三项组合：脸型 × 发长 × 前额。 */
    val COMBO_FIELDS: List<String> = listOf("脸型", "发长", "前额")

    /** 档案倾向（防脸谱化，只给方向，不硬判）。 */
    val TENDENCIES: List<TendencySpec> = listOf(
        TendencySpec("老年", "眼角下垂／眼袋／唇薄／耳长"),
        TendencySpec("体力劳动", "鼻粗／皮肤粗糙／眉浓"),
        TendencySpec("久坐", "眼窝深／唇色淡"),
        TendencySpec("少年", "下颌窄／唇略厚"),
    )

    /** 十二条矛盾组合。fixtureId 与测试侧夹具逐条对上。 */
    val CONTRADICTIONS: List<ContradictionSpec> = listOf(
        ContradictionSpec(
            "C-FACE-HANDSOME-NO-BASIS", "无依据默认帅哥", "CF1",
            "无依据写剑眉星目／高鼻薄唇／三七分，或整套默认清爽配置而无依据，即红",
        ),
        ContradictionSpec(
            "C-MOUTH-SHAPE-UNCHANGED", "只换形容词", "CF2",
            "说话／笑／紧抿必须给出与静息态的形变；形变全同即红",
        ),
        ContradictionSpec(
            "C-HAIR-RECEDING-FRINGE", "M型退＋齐刘海", "CF3",
            "M型退的发际线配齐刘海互相矛盾",
        ),
        ContradictionSpec(
            "C-HAIR-OCC-GREASY", "工地油头", "CF4",
            "工地场景写定型油头一丝不乱，与职业场景不一致（提示）",
        ),
        ContradictionSpec(
            "C-BEARD-YOUNG-FULL", "少年全须修整", "CF5",
            "少年档写全须修整，与年龄档矛盾",
        ),
        ContradictionSpec(
            "C-HAIR-COLOR-AGE", "颜色与年龄／依据不符", "CF6",
            "青年写灰白无依据、老年写黑无染发依据、染发无依据，均与年龄／依据不一致",
        ),
        ContradictionSpec(
            "C-AXILLARY-AGE", "腋毛与年龄／青春期矛盾", "CF7",
            "青春期未起写有毛、青春期初起写密、青年密无青春期档依据，与年龄档矛盾",
        ),
        ContradictionSpec(
            "C-AXILLARY-CHANGE", "腋毛无依据变化", "CF8",
            "分布或边界变了却没有剃了／长了的依据",
        ),
        ContradictionSpec(
            "C-TATTOO-COVERAGE", "纹身覆盖与大小不符", "CF9",
            "写整背都是却标小，或大图案标小，覆盖面积与档矛盾",
        ),
        ContradictionSpec(
            "C-NUMERIC", "写数值", "CF10",
            "长度／比例／百分比等数值口径一律不进本表（禁数值；只给档）",
        ),
        ContradictionSpec(
            "C-SHAPE-ALL-SAME", "六组形状全同", "CF11",
            "同场主要角色六组五官形状全同，等于同一张脸",
        ),
        ContradictionSpec(
            "C-ACCESSORY-ONLY", "只靠配件差异化", "CF12",
            "五官形状全同或差异不足，只换发型／眼镜／胡子不算换脸（提示）",
        ),
    )

    private val DIGIT_RE: Regex = Regex("[0-9０-９]")

    init {
        require(SHAPE_GROUPS.size == ShapeGroup.COUNT) { SHAPE_REJECT }
        require(FaceShape.entries.size == FaceShape.COUNT && FaceShape.MAX == FaceShape.COUNT - 1) {
            "脸型必须六档 0–5"
        }
        require(JawGrade.entries.size == JawGrade.COUNT && CheekGrade.entries.size == CheekGrade.COUNT) {
            "下颌线与颊部必须四档 0–3"
        }
        require(ChinShape.entries.size == ChinShape.COUNT) { "下巴必须四档 0–3" }
        require(MouthShape.entries.size == MouthShape.COUNT && LipShape.entries.size == LipShape.COUNT) {
            "静态嘴型五档，唇形三档"
        }
        require(MouthState.entries.size == MouthState.COUNT) { "嘴型动态四态：静息／说话／笑／紧抿" }
        require(HairLength.entries.size == HairLength.COUNT) { "发长五档" }
        require(GlassesFrame.entries.size == GlassesFrame.COUNT && TattooKind.entries.size == TattooKind.COUNT) {
            "眼镜五档、纹身四类"
        }
        require(DensityGrade.entries.size == DensityGrade.COUNT && DensityGrade.COUNT == 4) {
            "腋毛分布沿用 1010 四档：无／稀／中／密"
        }
        require(EdgeGrade.entries.size == EdgeGrade.COUNT && EdgeGrade.COUNT == 4) {
            "腋毛边界沿用 1010 四档：自然／整齐／剃过／留茬"
        }
        require(DensityGrade.entries.none { it.label == PubertyMilestone.BODY_HAIR.label }) {
            MILESTONE_NOT_GRADE
        }
        require(EdgeGrade.entries.none { it.label == PubertyMilestone.BODY_HAIR.label }) {
            MILESTONE_NOT_GRADE
        }
        require(TENDENCIES.size == 4 && TENDENCIES.map { it.archive }.distinct().size == 4) {
            "档案倾向四条各一档：老年／体力劳动／久坐／少年"
        }
        require(CONTRADICTIONS.size >= 12) { CONTRADICTION_REJECT }
        require(CONTRADICTIONS.map { it.code }.toSet().size == CONTRADICTIONS.size) { CONTRADICTION_REJECT }
        require(CONTRADICTIONS.map { it.fixtureId }.toSet().size == CONTRADICTIONS.size) { CONTRADICTION_REJECT }
        require(allLabels().none { DIGIT_RE.containsMatchIn(it) }) { LABEL_DIGIT_REJECT }
    }

    /** 默认「标准清爽帅哥」的结构组合：浓眉上扬／高鼻梁／薄唇／三七分。 */
    fun isDefaultHandsome(claim: FaceClaim): Boolean {
        val brows = claim.brows ?: return false
        val nose = claim.nose ?: return false
        val mouth = claim.mouth ?: return false
        val hair = claim.hair ?: return false
        return brows.weight == BrowWeight.THICK &&
            (brows.shape == BrowShape.STRAIGHT || brows.shape == BrowShape.RAISED) &&
            nose.height == BridgeHeight.HIGH &&
            mouth.shape == MouthShape.THIN &&
            hair.parting == PartingStyle.THREE_SEVEN
    }

    /** 全部枚举标签（供「标签不带阿拉伯数字」与报告对账）。 */
    fun allLabels(): List<String> = faceShapeLabels() + eyeBrowLabels() + noseEarSkinLabels() +
        mouthLabels() + hairBeardLabels() + accessoryLabels()

    private fun faceShapeLabels(): List<String> = listOf(
        FaceShape.entries.map { it.label }, JawGrade.entries.map { it.label },
        CheekGrade.entries.map { it.label }, ChinShape.entries.map { it.label },
        Cheekbone.entries.map { it.label }, JawWidth.entries.map { it.label },
        SymmetryLevel.entries.map { it.label }, Side.entries.map { it.label },
    ).flatten()

    private fun eyeBrowLabels(): List<String> = listOf(
        EyeShape.entries.map { it.label }, EyeSize.entries.map { it.label },
        LidType.entries.map { it.label }, Canthus.entries.map { it.label },
        EyeDistance.entries.map { it.label }, EyeDepth.entries.map { it.label },
        BrowShape.entries.map { it.label }, BrowWeight.entries.map { it.label },
        BrowSpacing.entries.map { it.label }, BrowTail.entries.map { it.label },
    ).flatten()

    private fun noseEarSkinLabels(): List<String> = listOf(
        NoseBridge.entries.map { it.label }, BridgeHeight.entries.map { it.label },
        NoseTip.entries.map { it.label }, AlaWidth.entries.map { it.label },
        TipDirection.entries.map { it.label }, NostrilShow.entries.map { it.label },
        EarProtrude.entries.map { it.label }, EarSize.entries.map { it.label },
        LobeType.entries.map { it.label }, SkinType.entries.map { it.label },
        PoreVisibility.entries.map { it.label }, Blemish.entries.map { it.label },
        SkinTexture.entries.map { it.label },
    ).flatten()

    private fun mouthLabels(): List<String> = listOf(
        MouthShape.entries.map { it.label }, LipShape.entries.map { it.label },
        CupidsBow.entries.map { it.label }, MouthCorner.entries.map { it.label },
        ToothShow.entries.map { it.label }, MouthState.entries.map { it.label },
        MouthOpen.entries.map { it.label }, TeethVisible.entries.map { it.label },
        CheekRaise.entries.map { it.label }, EyeSquint.entries.map { it.label },
        LipLine.entries.map { it.label }, ChinTension.entries.map { it.label },
    ).flatten()

    private fun hairBeardLabels(): List<String> = listOf(
        HairLength.entries.map { it.label }, PartingStyle.entries.map { it.label },
        HairTexture.entries.map { it.label }, FrontStyle.entries.map { it.label },
        Hairline.entries.map { it.label }, Sideburn.entries.map { it.label },
        Styling.entries.map { it.label }, HairColor.entries.map { it.label },
        HairChangeKind.entries.map { it.label }, WorkContext.entries.map { it.label },
        BeardShape.entries.map { it.label }, BeardLength.entries.map { it.label },
        BeardTrim.entries.map { it.label },
    ).flatten()

    private fun accessoryLabels(): List<String> = listOf(
        GlassesFrame.entries.map { it.label }, LensGlare.entries.map { it.label },
        TattooKind.entries.map { it.label }, TattooPos.entries.map { it.label },
        TattooSize.entries.map { it.label }, Laterality.entries.map { it.label },
        AxillaryChangeKind.entries.map { it.label },
    ).flatten()

    /** 表自检摘要，供报告与测试逐字对账。 */
    fun digest(): String = listOf(
        "形状组=" + SHAPE_GROUPS.size,
        "倾向=" + TENDENCIES.size,
        "矛盾=" + CONTRADICTIONS.size,
        "腋毛分布=" + DensityGrade.entries.joinToString("／") { it.label },
        "腋毛边界=" + EdgeGrade.entries.joinToString("／") { it.label },
    ).joinToString("｜")
}