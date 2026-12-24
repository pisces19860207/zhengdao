// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百一十六批 · 唯一机读出口：面部一行，十二类逐段给出。
// 对外只给档（912 口径）：一行里没有阿拉伯数字、没有长度／角度单位、没有评价词；
// 缺席逐字写 absent(未声明)，出口不替调用方补档、不纠正（错由 FaceChecks 咬）。
package com.example.zhengdao.baopu.state.face

internal object FaceSheet {

    const val HEAD: String = "[面部]"
    const val TAIL: String = "（○本项目约定；非测量）"
    const val ABSENT: String = "absent(未声明)"

    /** 面部一行：十二类逐段分列，不合并成一坨。 */
    fun line(claim: FaceClaim): String {
        val parts = listOf(
            bonePart(claim.bone),
            eyesPart(claim.eyes),
            browsPart(claim.brows),
            nosePart(claim.nose),
            earsPart(claim.ears),
            skinPart(claim.skin),
            mouthPart(claim.mouth),
            hairPart(claim.hair),
            beardPart(claim.beard),
            glassesPart(claim.glasses),
            tattooPart(claim.tattoo),
            axillaryPart(claim.axillary),
        )
        val text = HEAD + " " + parts.joinToString("｜") + TAIL
        FaceGuard.rejectDigits(text)
        return text
    }

    private fun bonePart(bone: FaceBone?): String {
        if (bone == null) return "骨相=" + ABSENT
        return "骨相=" + listOf(
            bone.faceShape.label, bone.jaw.label, bone.cheek.label, bone.chin.label,
            bone.cheekbone.label, bone.jawWidth.label, bone.symmetry.label,
        ).joinToString("/")
    }

    private fun eyesPart(eyes: EyeFeatures?): String {
        if (eyes == null) return "眼=" + ABSENT
        return "眼=" + listOf(
            eyes.size.label, eyes.shape.label, eyes.lid.label,
            eyes.canthus.label, eyes.distance.label, eyes.depth.label,
        ).joinToString("/")
    }

    private fun browsPart(brows: BrowFeatures?): String {
        if (brows == null) return "眉=" + ABSENT
        return "眉=" + listOf(brows.weight.label, brows.shape.label, brows.spacing.label, brows.tail.label)
            .joinToString("/")
    }

    private fun nosePart(nose: NoseFeatures?): String {
        if (nose == null) return "鼻=" + ABSENT
        return "鼻=" + listOf(
            nose.height.label, nose.bridge.label, nose.tip.label,
            nose.alaWidth.label, nose.tipDirection.label, nose.nostrilShow.label,
        ).joinToString("/")
    }

    private fun earsPart(ears: EarFeatures?): String {
        if (ears == null) return "耳=" + ABSENT
        return "耳=" + listOf(ears.protrude.label, ears.size.label, ears.lobe.label).joinToString("/")
    }

    private fun skinPart(skin: SkinFeatures?): String {
        if (skin == null) return "皮肤=" + ABSENT
        return "皮肤=" + listOf(skin.type.label, skin.pores.label, skin.blemish.label, skin.texture.label)
            .joinToString("/")
    }

    private fun mouthPart(mouth: MouthProfile?): String {
        if (mouth == null) return "嘴=" + ABSENT
        val static = listOf(mouth.shape.label, mouth.cupidsBow.label, mouth.corner.label, mouth.toothShow.label)
            .joinToString("/")
        val states = mouth.states.joinToString("、") { it.label }
        return "嘴=" + static + "｜嘴态=" + states
    }

    private fun hairPart(hair: HairProfile?): String {
        if (hair == null) return "发=" + ABSENT
        val parting = hair.parting.label + if (hair.partingSide == Side.NONE) "" else "（" + hair.partingSide.label + "）"
        return "发=" + listOf(
            hair.length.label, parting, hair.texture.label, hair.front.label,
            hair.hairline.label, hair.sideburn.label, hair.styling.label, hair.color.label,
        ).joinToString("/")
    }

    private fun beardPart(beard: BeardProfile?): String {
        if (beard == null) return "须=" + ABSENT
        return "须=" + listOf(beard.shape.label, beard.length.label, beard.trim.label).joinToString("/")
    }

    private fun glassesPart(glasses: GlassesProfile?): String {
        if (glasses == null) return "镜=" + ABSENT
        return "镜=" + glasses.frame.label + "/反光" + glasses.glare.label
    }

    private fun tattooPart(tattoo: TattooProfile?): String {
        if (tattoo == null) return "纹身=" + ABSENT
        return "纹身=" + listOf(tattoo.kind.label, tattoo.pos.label, tattoo.size.label).joinToString("/")
    }

    private fun axillaryPart(ax: AxillaryProfile?): String {
        if (ax == null) return "腋毛=" + ABSENT
        val side = if (ax.side == Side.NONE) "" else "·" + ax.side.label
        return "腋毛=" + listOf(
            ax.density.label, ax.edge.label, ax.laterality.label + side, ax.color.label,
        ).joinToString("/")
    }
}
