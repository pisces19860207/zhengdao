// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第八百一十六批 · 判据正负例：R1–R6、追加形状库、眼镜／纹身外观档、腋毛并入。
// 每条判据都有正例（不该红不红）与反例（该红必红），只写正例等于没门。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceChecksTest {

    private fun review(claim: FaceClaim): List<FaceFinding> = FaceChecks.review(claim)

    private fun hasDeny(claim: FaceClaim, code: String): Boolean =
        review(claim).any { it.code == code && it.verdict == Verdict.DENY }

    private fun hasHint(claim: FaceClaim, code: String): Boolean =
        review(claim).any { it.code == code && it.verdict == Verdict.NEED_CHECK }

    private fun hasAny(claim: FaceClaim, code: String): Boolean = review(claim).any { it.code == code }

    // ── R1 五类齐 ────────────────────────────────────────────────────────

    @Test
    fun 缺任何一类都红且点名缺哪类() {
        val base = FaceFixtures.base()
        val holes = listOf(
            "脸型" to base.copy(bone = null),
            "眼" to base.copy(eyes = null),
            "眉" to base.copy(brows = null),
            "鼻" to base.copy(nose = null),
            "耳" to base.copy(ears = null),
            "皮肤" to base.copy(skin = null),
            "嘴型" to base.copy(mouth = null),
            "发型" to base.copy(hair = null),
            "胡须" to base.copy(beard = null),
            "眼镜" to base.copy(glasses = null),
            "纹身" to base.copy(tattoo = null),
            "腋毛" to base.copy(axillary = null),
        )
        holes.forEach { (label, claim) ->
            val finding = review(claim).firstOrNull { it.code == FaceChecks.S1_COMPLETE }
            assertTrue("缺$label 必须红", finding != null && finding.verdict == Verdict.DENY)
            assertTrue("缺$label 要点名缺项", finding!!.why.contains(label))
        }
        assertFalse("齐了不该红", hasAny(base, FaceChecks.S1_COMPLETE))
    }

    @Test
    fun 六组五官形状缺一即红() {
        val base = FaceFixtures.base()
        assertFalse(hasAny(base, FaceChecks.S1_SHAPE))
        assertTrue(hasDeny(base.copy(nose = null), FaceChecks.S1_SHAPE))
        assertTrue(hasDeny(base.copy(bone = null), FaceChecks.S1_SHAPE))
    }

    // ── R2 默认帅哥无依据 ─────────────────────────────────────────────────

    @Test
    fun 默认清爽帅哥无依据即红有依据放行() {
        val standard = FaceFixtures.defaultHandsome()
        assertTrue(hasDeny(standard, FaceChecks.S2_HANDSOME))
        assertFalse(hasAny(standard.copy(basis = "设定摘录：浓眉高鼻薄唇三七分"), FaceChecks.S2_HANDSOME))
        val tokenOnly = FaceFixtures.base().copy(basis = "", note = "他生得剑眉星目")
        assertTrue("描写写剑眉星目无依据也红", hasDeny(tokenOnly, FaceChecks.S2_HANDSOME))
        assertFalse(hasAny(tokenOnly.copy(basis = "原书描写"), FaceChecks.S2_HANDSOME))
    }

    // ── R3 嘴型四态 ──────────────────────────────────────────────────────

    @Test
    fun 嘴型至少两态只有静息即红() {
        val onlyRest = FaceFixtures.base().copy(mouth = FaceFixtures.mouth(poses = emptyMap()))
        assertTrue(hasDeny(onlyRest, FaceChecks.S3_MOUTH_STATES))
        val twoStates = FaceFixtures.base()
        assertFalse(hasAny(twoStates, FaceChecks.S3_MOUTH_STATES))
    }

    @Test
    fun 笑说话紧抿必须给与静息可辨的形变() {
        val smileSame = FaceFixtures.base().copy(
            mouth = FaceFixtures.mouth(poses = mapOf(MouthState.SMILE to MouthPose.REST)),
        )
        assertTrue("只换形容词（笑态与静息全同）必红", hasDeny(smileSame, FaceChecks.S3_MOUTH_DEFORM))

        val speakOpen = FaceFixtures.base().copy(
            mouth = FaceFixtures.mouth(
                poses = mapOf(MouthState.SPEAK to MouthPose(open = MouthOpen.HALF, teeth = TeethVisible.SLIGHT)),
            ),
        )
        assertFalse("说话张口／齿显可辨不红", hasAny(speakOpen, FaceChecks.S3_MOUTH_DEFORM))

        val speakFlat = FaceFixtures.base().copy(
            mouth = FaceFixtures.mouth(poses = mapOf(MouthState.SPEAK to MouthPose(corner = MouthCorner.UP))),
        )
        assertTrue("说话只改嘴角不改张口或齿显，不算说话形变", hasDeny(speakFlat, FaceChecks.S3_MOUTH_DEFORM))

        val pressOk = FaceFixtures.base().copy(
            mouth = FaceFixtures.mouth(poses = mapOf(MouthState.PRESS to MouthPose(lipLine = LipLine.PRESSED))),
        )
        assertFalse("紧抿压薄唇线可辨不红", hasAny(pressOk, FaceChecks.S3_MOUTH_DEFORM))

        val pressBad = FaceFixtures.base().copy(
            mouth = FaceFixtures.mouth(poses = mapOf(MouthState.PRESS to MouthPose(open = MouthOpen.WIDE))),
        )
        assertTrue("紧抿只改张口、唇线与下巴不变必红", hasDeny(pressBad, FaceChecks.S3_MOUTH_DEFORM))
    }

    @Test
    fun 只写他笑了却不给笑态形变是提示() {
        val spokeOnly = FaceFixtures.mouth(poses = mapOf(MouthState.SPEAK to MouthPose(open = MouthOpen.WIDE)))
        val mentioned = FaceFixtures.base().copy(mouth = spokeOnly, note = "他笑了")
        assertTrue(hasHint(mentioned, FaceChecks.HINT_MOUTH_MENTION))
        val given = FaceFixtures.base().copy(note = "他笑了")
        assertFalse("给了笑态形变就不提示", hasAny(given, FaceChecks.HINT_MOUTH_MENTION))
    }

    // ── R4 发型／胡须与年龄职业 ───────────────────────────────────────────

    @Test
    fun 发际线与刘海和年龄矛盾的红面() {
        val conflict = FaceFixtures.base().copy(
            hair = FaceFixtures.hair(hairline = Hairline.M_RECEDING, front = FrontStyle.FULL_FRINGE),
        )
        assertTrue(hasDeny(conflict, FaceChecks.S4_HAIRLINE))

        val youngReceding = FaceFixtures.base().copy(
            ageTier = AgeTier.YOUNG,
            basis = "",
            hair = FaceFixtures.hair(hairline = Hairline.M_RECEDING),
        )
        assertTrue("M型退与青年档联动须依据", hasHint(youngReceding, FaceChecks.HINT_HAIRLINE_YOUNG))
        assertFalse(
            "给了依据就不提示",
            hasAny(youngReceding.copy(basis = "遗传早秃"), FaceChecks.HINT_HAIRLINE_YOUNG),
        )
    }

    @Test
    fun 工地油头与侧分无方向() {
        val greasy = FaceFixtures.base().copy(work = WorkContext.CONSTRUCTION, hair = FaceFixtures.hair(styling = Styling.SET))
        assertTrue(hasHint(greasy, FaceChecks.HINT_HAIR_OCC))
        val textGreasy = FaceFixtures.base().copy(work = WorkContext.CONSTRUCTION, note = "工地油头一丝不乱")
        assertTrue(hasHint(textGreasy, FaceChecks.HINT_HAIR_OCC))

        val sideNoDir = FaceFixtures.base().copy(hair = FaceFixtures.hair(parting = PartingStyle.SIDE, partSide = Side.NONE))
        assertTrue(hasDeny(sideNoDir, FaceChecks.HAIR_PARTING))
        assertFalse(hasAny(sideNoDir.copy(hair = FaceFixtures.hair(parting = PartingStyle.SIDE, partSide = Side.LEFT)), FaceChecks.HAIR_PARTING))
    }

    @Test
    fun 头发变化必须有时间依据() {
        val down = HairState(HairLength.SHORT, PartingStyle.MIDDLE, HairTexture.STRAIGHT, FrontStyle.EXPOSED, Styling.NATURAL, HairColor.BLACK)
        val cutNoBasis = FaceFixtures.base().copy(
            hair = FaceFixtures.hair(length = HairLength.BUZZ, baseline = down),
        )
        assertTrue("剪短没依据必红", hasDeny(cutNoBasis, FaceChecks.HAIR_CHANGE))
        val cutOk = cutNoBasis.copy(hair = cutNoBasis.hair!!.copy(changes = listOf(HairChange(HairChangeKind.CUT, "昨晚剪了"))))
        assertFalse(hasAny(cutOk, FaceChecks.HAIR_CHANGE))

        val grewNoBasis = FaceFixtures.base().copy(
            hair = FaceFixtures.hair(length = HairLength.MEDIUM, baseline = down),
        )
        assertTrue("变长没依据必红", hasDeny(grewNoBasis, FaceChecks.HAIR_CHANGE))

        val wet = FaceFixtures.base().copy(hair = FaceFixtures.hair(styling = Styling.WET))
        assertTrue("造型湿没淋湿依据必红", hasDeny(wet, FaceChecks.HAIR_CHANGE))
        val wetOk = wet.copy(hair = wet.hair!!.copy(changes = listOf(HairChange(HairChangeKind.WET, "淋了雨"))))
        assertFalse(hasAny(wetOk, FaceChecks.HAIR_CHANGE))

        val blank = FaceFixtures.base().copy(
            hair = FaceFixtures.hair(changes = listOf(HairChange(HairChangeKind.CUT, " "))),
        )
        assertTrue("依据空白必红", hasDeny(blank, FaceChecks.HAIR_CHANGE))
    }

    @Test
    fun 胡须与年龄职业一致() {
        val youngFullNeat = FaceFixtures.base().copy(
            ageTier = AgeTier.YOUNG,
            beard = FaceFixtures.beard(BeardShape.FULL, BeardLength.LONG, BeardTrim.NEAT),
        )
        assertTrue("少年写全须修整必红", hasDeny(youngFullNeat, FaceChecks.S4_BEARD_AGE))
        val youngFullNatural = youngFullNeat.copy(
            beard = FaceFixtures.beard(BeardShape.FULL, BeardLength.LONG, BeardTrim.NATURAL),
        )
        assertFalse(hasDeny(youngFullNatural, FaceChecks.S4_BEARD_AGE))
        assertTrue(hasHint(youngFullNatural, FaceChecks.HINT_BEARD_YOUNG))

        val shapeMismatch = FaceFixtures.base().copy(beard = FaceFixtures.beard(BeardShape.NONE, BeardLength.SHORT))
        assertTrue(hasDeny(shapeMismatch, FaceChecks.BEARD_LENGTH))

        val workNeat = FaceFixtures.base().copy(
            work = WorkContext.CONSTRUCTION,
            beard = FaceFixtures.beard(BeardShape.FULL, BeardLength.MID, BeardTrim.NEAT),
        )
        assertTrue(hasHint(workNeat, FaceChecks.HINT_BEARD_OCC))
    }

    // ── R5 颜色与年龄／染发依据 ───────────────────────────────────────────

    @Test
    fun 发色与年龄和依据必须一致() {
        val youngGray = FaceFixtures.base().copy(ageTier = AgeTier.YOUNG, hair = FaceFixtures.hair(color = HairColor.GRAY))
        assertTrue("青年灰白无依据必红", hasDeny(youngGray, FaceChecks.S5_HAIR_COLOR))
        assertFalse(
            "青年灰白有依据放行",
            hasAny(youngGray.copy(hair = FaceFixtures.hair(color = HairColor.GRAY, grayBasis = "少白头")), FaceChecks.S5_HAIR_COLOR),
        )
        val midGray = FaceFixtures.base().copy(ageTier = AgeTier.MID, hair = FaceFixtures.hair(color = HairColor.GRAY))
        assertTrue("中年灰白无依据是提示", hasHint(midGray, FaceChecks.S5_HAIR_COLOR))

        val elderBlack = FaceFixtures.base().copy(ageTier = AgeTier.ELDER, hair = FaceFixtures.hair(color = HairColor.BLACK))
        assertTrue("老年黑发无染发依据必红", hasDeny(elderBlack, FaceChecks.S5_HAIR_COLOR))
        assertFalse(
            "老年黑发给了染发依据放行",
            hasAny(elderBlack.copy(hair = FaceFixtures.hair(color = HairColor.BLACK, dyeBasis = "定期染黑")), FaceChecks.S5_HAIR_COLOR),
        )
        val dyedNoBasis = FaceFixtures.base().copy(hair = FaceFixtures.hair(color = HairColor.DYED))
        assertTrue("染发没依据必红", hasDeny(dyedNoBasis, FaceChecks.S5_HAIR_COLOR))
        assertFalse(
            "染发有依据放行",
            hasAny(dyedNoBasis.copy(hair = FaceFixtures.hair(color = HairColor.DYED, dyeBasis = "设定卡写染发")), FaceChecks.S5_HAIR_COLOR),
        )
    }

    // ── R6 禁数值／评价／归因 ─────────────────────────────────────────────

    @Test
    fun 数值评价归因三类文字闸() {
        assertFalse(
            "纯汉字数字不带单位不触发数值闸（只禁阿拉伯数字与长度角度单位）",
            hasDeny(FaceFixtures.base().copy(note = "身高写着一米七八"), FaceChecks.S6_NUMERIC),
        )
        assertTrue(hasDeny(FaceFixtures.base().copy(note = "发长 3 厘米"), FaceChecks.S6_NUMERIC))
        assertTrue(hasDeny(FaceFixtures.base().copy(note = "鼻梁高三十厘米"), FaceChecks.S6_NUMERIC))
        assertTrue(hasDeny(FaceFixtures.base().copy(note = "长得真帅气"), FaceChecks.GUARD_EVAL))
        assertTrue(hasDeny(FaceFixtures.base().copy(note = "北方人都这样"), FaceChecks.GUARD_ATTRIBUTION))
        assertTrue(hasDeny(FaceFixtures.base().copy(note = "他是个好看的人"), FaceChecks.GUARD_EVAL))
    }

    @Test
    fun 文字闸不误伤正常词_无纹身不扫纹身措辞() {
        assertFalse("美食不是颜值评价", hasDeny(FaceFixtures.base().copy(note = "他爱吃美食"), FaceChecks.GUARD_EVAL))
        assertFalse("美人尖不是颜值评价", hasDeny(FaceFixtures.base().copy(note = "额前留美人尖"), FaceChecks.GUARD_EVAL))
        assertFalse("Tommy 里的 mm 不是长度单位", hasDeny(FaceFixtures.base().copy(note = "Tommy 来了"), FaceChecks.S6_NUMERIC))
        assertFalse("summer 里的 mm 不是长度单位", hasDeny(FaceFixtures.base().copy(note = "summer"), FaceChecks.S6_NUMERIC))
        assertFalse(
            "无纹身写整个背不是纹身覆盖",
            hasDeny(FaceFixtures.base().copy(note = "整个背都湿了"), FaceChecks.TATTOO_COVER),
        )
        assertFalse("无纹身写经文不是纹身指向", hasDeny(FaceFixtures.base().copy(note = "他念经文"), FaceChecks.TATTOO_TABOO))
        assertTrue("帅气仍要咬", hasDeny(FaceFixtures.base().copy(note = "他真帅气"), FaceChecks.GUARD_EVAL))
    }

    // ── 追加：眼镜与纹身 ──────────────────────────────────────────────────

    @Test
    fun 眼镜反光与镜框一致() {
        val noFrame = FaceFixtures.base().copy(glasses = FaceFixtures.glasses(GlassesFrame.NONE, LensGlare.STRONG))
        assertTrue(hasDeny(noFrame, FaceChecks.GLASSES_GLARE))
        val contact = FaceFixtures.base().copy(glasses = FaceFixtures.glasses(GlassesFrame.CONTACT, LensGlare.WEAK))
        assertTrue(hasDeny(contact, FaceChecks.GLASSES_GLARE))
        val thick = FaceFixtures.base().copy(glasses = FaceFixtures.glasses(GlassesFrame.THICK, LensGlare.STRONG))
        assertFalse(hasAny(thick, FaceChecks.GLASSES_GLARE))
    }

    @Test
    fun 纹身必须给位置大小且覆盖不矛盾() {
        val noPos = FaceFixtures.base().copy(tattoo = FaceFixtures.tattoo(kind = TattooKind.SMALL))
        assertTrue("写纹身缺位置大小是提示", hasHint(noPos, FaceChecks.HINT_TATTOO_POS))
        val okSmall = FaceFixtures.base().copy(
            tattoo = FaceFixtures.tattoo(kind = TattooKind.SMALL, pos = TattooPos.FOREARM, size = TattooSize.SMALL),
        )
        assertFalse(hasAny(okSmall, FaceChecks.HINT_TATTOO_POS))
        val largeSmall = FaceFixtures.base().copy(
            tattoo = FaceFixtures.tattoo(kind = TattooKind.LARGE, pos = TattooPos.BACK, size = TattooSize.SMALL),
        )
        assertTrue("大图案标小必红", hasDeny(largeSmall, FaceChecks.TATTOO_COVER))
        val entireBack = FaceFixtures.base().copy(
            note = "整背都是",
            tattoo = FaceFixtures.tattoo(kind = TattooKind.LARGE, pos = TattooPos.BACK, size = TattooSize.SMALL),
        )
        assertTrue("整背却标小必红", hasDeny(entireBack, FaceChecks.TATTOO_COVER))
        val entireBackOk = entireBack.copy(
            tattoo = FaceFixtures.tattoo(kind = TattooKind.LARGE, pos = TattooPos.BACK, size = TattooSize.LARGE),
        )
        assertFalse(hasAny(entireBackOk, FaceChecks.TATTOO_COVER))
        val taboo = FaceFixtures.base().copy(
            tattoo = FaceFixtures.tattoo(kind = TattooKind.SMALL, pos = TattooPos.CHEST, size = TattooSize.SMALL, note = "胸口纹着十字架"),
        )
        assertTrue("纹身政治／宗教指向必红", hasDeny(taboo, FaceChecks.TATTOO_TABOO))
    }

    // ── 追加：腋毛并入 ────────────────────────────────────────────────────

    @Test
    fun 腋毛左右与年龄青春期一致() {
        val symLeft = FaceFixtures.base().copy(
            axillary = FaceFixtures.axillary(laterality = Laterality.SYMMETRIC, side = Side.LEFT),
        )
        assertTrue(hasDeny(symLeft, FaceChecks.AX_SIDE))
        val asymNoSide = FaceFixtures.base().copy(
            axillary = FaceFixtures.axillary(laterality = Laterality.ASYMMETRIC, side = Side.NONE),
        )
        assertTrue(hasDeny(asymNoSide, FaceChecks.AX_SIDE))
        val asymRight = asymNoSide.copy(
            axillary = FaceFixtures.axillary(laterality = Laterality.ASYMMETRIC, side = Side.RIGHT),
        )
        assertFalse(hasAny(asymRight, FaceChecks.AX_SIDE))

        val notStarted = FaceFixtures.base().copy(
            pubertyTier = PubertyTier.NOT_STARTED,
            axillary = FaceFixtures.axillary(density = DensityGrade.SPARSE),
        )
        assertTrue("青春期未起写有毛必红", hasDeny(notStarted, FaceChecks.S4_AX_AGE))
        assertFalse(
            "青春期未起写无毛放行",
            hasAny(notStarted.copy(axillary = FaceFixtures.axillary(density = DensityGrade.NONE)), FaceChecks.S4_AX_AGE),
        )
        val earlyDense = FaceFixtures.base().copy(
            pubertyTier = PubertyTier.EARLY,
            axillary = FaceFixtures.axillary(density = DensityGrade.DENSE),
        )
        assertTrue("青春期初起写密必红", hasDeny(earlyDense, FaceChecks.S4_AX_AGE))

        val youngDenseNoTier = FaceFixtures.base().copy(
            ageTier = AgeTier.YOUNG,
            pubertyTier = null,
            axillary = FaceFixtures.axillary(density = DensityGrade.DENSE),
        )
        assertTrue("青年密缺青春期档是提示", hasHint(youngDenseNoTier, FaceChecks.HINT_AX_AGE))
    }

    @Test
    fun 腋毛变化要有剃了长了的依据() {
        val base = AxillaryBaseline(DensityGrade.DENSE, EdgeGrade.NATURAL)
        val shavedNoBasis = FaceFixtures.base().copy(
            axillary = FaceFixtures.axillary(
                density = DensityGrade.SPARSE,
                edge = EdgeGrade.SHAVED,
                baseline = base,
            ),
        )
        assertTrue("变稀变剃过没依据必红", hasDeny(shavedNoBasis, FaceChecks.AX_CHANGE))
        val shavedOk = shavedNoBasis.copy(
            axillary = shavedNoBasis.axillary!!.copy(changes = listOf(AxillaryChange(AxillaryChangeKind.SHAVED, "今早剃了"))),
        )
        assertFalse(hasAny(shavedOk, FaceChecks.AX_CHANGE))
        val grownOk = FaceFixtures.base().copy(
            axillary = FaceFixtures.axillary(
                density = DensityGrade.DENSE,
                edge = EdgeGrade.NATURAL,
                baseline = AxillaryBaseline(DensityGrade.SPARSE, EdgeGrade.NATURAL),
                changes = listOf(AxillaryChange(AxillaryChangeKind.GROWN, "两个月没剃")),
            ),
        )
        assertFalse(hasAny(grownOk, FaceChecks.AX_CHANGE))
        val blank = FaceFixtures.base().copy(
            axillary = FaceFixtures.axillary(changes = listOf(AxillaryChange(AxillaryChangeKind.SHAVED, " "))),
        )
        assertTrue("腋毛变化依据空白必红", hasDeny(blank, FaceChecks.AX_CHANGE))
    }

    @Test
    fun 腋毛颜色与发色同口径() {
        val youngGray = FaceFixtures.base().copy(
            ageTier = AgeTier.YOUNG,
            axillary = FaceFixtures.axillary(color = HairColor.GRAY),
        )
        assertTrue(hasDeny(youngGray, FaceChecks.S5_AXILLARY_COLOR))
        assertFalse(
            "给了颜色依据放行",
            hasAny(
                youngGray.copy(axillary = FaceFixtures.axillary(color = HairColor.GRAY, colorBasis = "少白头")),
                FaceChecks.S5_AXILLARY_COLOR,
            ),
        )
    }

@Test
fun 腋毛分布与边界照1010两级矛盾() {
    val noneStubble = FaceFixtures.base().copy(
        axillary = FaceFixtures.axillary(density = DensityGrade.NONE, edge = EdgeGrade.STUBBLE),
    )
    assertTrue("无毛＋留茬必红", hasDeny(noneStubble, FaceChecks.AX_NO_STUBBLE))
    val denseShaved = FaceFixtures.base().copy(
        axillary = FaceFixtures.axillary(density = DensityGrade.DENSE, edge = EdgeGrade.SHAVED),
    )
    assertTrue("密＋剃过必红", hasDeny(denseShaved, FaceChecks.AX_SHAVED_DENSE))
}

// ── 对称性／年龄档／三态合成 ──────────────────────────────────────────

    @Test
    fun 对称性写无要有依据年龄档缺失给提示() {
        val noneSym = FaceFixtures.base().copy(
            basis = "",
            bone = FaceFixtures.bone(symmetry = FaceFixtures.symmetry(SymmetryLevel.NONE)),
        )
        assertTrue(hasHint(noneSym, FaceChecks.HINT_SYMMETRY))
        assertFalse(
            "给了依据就不提示",
            hasAny(noneSym.copy(basis = "设定写明全对称"), FaceChecks.HINT_SYMMETRY),
        )
        assertTrue(hasHint(FaceFixtures.base().copy(ageTier = null), FaceChecks.HINT_AGE))
    }

    @Test
    fun 三态合成红压须核须核压过且摘要计数正确() {
        val denyFinding = FaceFinding(Verdict.DENY, "X", "红")
        val hintFinding = FaceFinding(Verdict.NEED_CHECK, "Y", "须核")
        val pass = FaceFinding(Verdict.PASS, "Z", "过")
        assertEquals(Verdict.DENY, FaceChecks.verdictOf(listOf(pass, hintFinding, denyFinding)))
        assertEquals(Verdict.NEED_CHECK, FaceChecks.verdictOf(listOf(pass, hintFinding)))
        assertEquals(Verdict.PASS, FaceChecks.verdictOf(listOf(pass)))
        assertEquals(Verdict.PASS, FaceChecks.verdictOf(emptyList()))
        assertEquals("过 一／须核 一／红 一", FaceChecks.summary(listOf(pass, hintFinding, denyFinding)))
    }
}
