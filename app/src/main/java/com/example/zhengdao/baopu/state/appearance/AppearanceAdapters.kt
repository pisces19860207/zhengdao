// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：三源供稿适配（判据 R1 的落点）。
//
// 三个适配器**只读不算**：每个都从自己那一源已经算好的对象里取值，不重算任何一源的算法
// （不自己求头身比倒数、不自己判半身/全身、不自己量像素）。判据 R3 的机器钉法在
// AppearanceSourceAssertTest：聚合层出现 815/597 的算法特征词即红。
//
// 「该给没给」也要留痕：源在、但某个字段没设定或判不出，写进 [Contribution.Ready.omissions]，
// 绝不用 0／空串／上一档去补（判据 R4 的另一半：不许返回空默认）。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.portrait.Extent
import com.example.zhengdao.baopu.portrait.PortraitRead
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.Sourced

/** 形态（815）：人填的输入＋推算骨架＋生殖器＋皮肤。14 项里 12 项独占、2 项与别源共供。 */
internal object FormAdapter {

    fun gather(roleId: String, state: BodyState): Contribution {
        val spec = state.spec
        val frame = state.frame
        val omissions = ArrayList<String>()

        val entries = ArrayList<Entry>()
        fun put(fieldId: String, value: AppearanceValue, ref: SourceRef) {
            entries.add(Entry(fieldId, AppearanceSource.FORM, value, ref))
        }

        put("height_cm", AppearanceValue.Num(spec.heightCm, "cm"), AppearanceProvenance.heightCm)
        put("weight_kg", AppearanceValue.Num(spec.weightKg, "kg"), AppearanceProvenance.weightKg)
        put("body_fat_pct", AppearanceValue.Num(spec.bodyFatPct, "%"), AppearanceProvenance.bodyFatPct)

        put("shoulder_ratio", sourced(frame.ratios.shoulder), AppearanceProvenance.shoulderRatio)
        put("arm_span_ratio", sourced(frame.ratios.armSpan), AppearanceProvenance.armSpanRatio)
        put("head_body_ratio", sourced(frame.ratios.headBody), AppearanceProvenance.headBodyRatio)

        // 头高占比＝头身比的倒数——815 的 BodyFrame 已经算好了（headHeightFrac），本包取它，不重算。
        put("head_fraction", AppearanceValue.Num(frame.ratios.headHeightFrac, ""), AppearanceProvenance.headFraction)

        put(
            "muscle_grade",
            AppearanceValue.Num(frame.factors.muscleGrade.toDouble(), "档"),
            AppearanceProvenance.muscleGrade,
        )
        put("skin.elasticity", sourced(state.skin.elasticity), AppearanceProvenance.skinElasticity)
        put("skin.hair", sourced(state.skin.hair), AppearanceProvenance.skinHair)

        val pecMass = spec.parts.pecMass
        if (pecMass == null) {
            omissions.add("parts.pec_mass 未设定：815 的 parts.pecMass=null（取口径表默认），本包不替它填默认值")
        } else {
            put("parts.pec_mass", AppearanceValue.Num(pecMass, "系数"), AppearanceProvenance.pecMass)
        }

        val absBlocks = spec.parts.absBlocks
        if (absBlocks == null) {
            omissions.add("parts.abs_blocks 未设定：815 的 parts.absBlocks=null（取口径表默认），本包不替它填默认值")
        } else {
            put("parts.abs_blocks", AppearanceValue.Num(absBlocks.toDouble(), "块"), AppearanceProvenance.absBlocks)
        }

        put("genital.length_erect_mm", sourced(state.genital.lengthErectMm), AppearanceProvenance.lengthErectMm)
        put("genital.flaccid", sourced(state.genital.lengthFlaccidMm), AppearanceProvenance.lengthFlaccidMm)

        if (roleId.isBlank()) omissions.add("roleId 为空：形态读数无法归属到角色")
        return Contribution.Ready(AppearanceSource.FORM, entries.toList(), omissions.toList())
    }

    /** 815 的 Sourced 自带 unit／source／asOf，原样搬（不换算、不改名）。 */
    private fun sourced(s: Sourced): AppearanceValue = AppearanceValue.Num(s.value, s.unit)
}

/** 外观卡（850 基于 817）：卡上每个已设定字段供一项；瞳色与疲软尺寸并进共供字段。 */
internal object CastingAdapter {

    fun gather(roleId: String, card: CastingCard): Contribution {
        if (card.roleId != roleId) {
            return Contribution.Missing(
                AppearanceSource.CASTING,
                "外观卡归属不符：要 $roleId，拿到 ${card.roleId}（拿错角色的卡比没有卡更危险，直接算缺源）",
            )
        }
        val omissions = ArrayList<String>()
        val entries = ArrayList<Entry>()
        for ((cardId, words) in card.values.toSortedMap()) {
            val fieldId = AppearanceCatalog.castUnifiedId(cardId)
            val value = AppearanceValue.Word(words.joinToString("+"))
            entries.add(Entry(fieldId, AppearanceSource.CASTING, value, AppearanceProvenance.cardValues))
        }
        if (entries.isEmpty()) {
            omissions.add("卡上一条可填字段都没设定（revision=${card.revision}）：空卡不等于「没有这个角色」")
        }
        return Contribution.Ready(AppearanceSource.CASTING, entries.toList(), omissions.toList())
    }
}

/** 立绘（597）：单图读数。判不出的（extent=UNKNOWN／主色 null）不供值，只留痕。 */
internal object PortraitAdapter {

    fun gather(read: PortraitRead): Contribution {
        val omissions = ArrayList<String>()
        val entries = ArrayList<Entry>()
        fun put(fieldId: String, value: AppearanceValue, ref: SourceRef) {
            entries.add(Entry(fieldId, AppearanceSource.PORTRAIT, value, ref))
        }

        put("portrait.aspect", AppearanceValue.Text(read.aspect), AppearanceProvenance.portraitAspect)
        put("portrait.extent", AppearanceValue.Word(read.extent.label), AppearanceProvenance.portraitExtent)

        // 头高占比只在"全身取景"时才与 815 的 1/头身比同口径；半身图的分母是图不是身高。
        if (read.extent == Extent.FULL) {
            put("head_fraction", AppearanceValue.Num(read.headFraction, ""), AppearanceProvenance.portraitHeadFraction)
        } else {
            omissions.add(
                "head_fraction 不供：立绘判为「${read.extent.label}」，头高占比的分母是内容盒不是身高，"
                    + "与 815 的 1/头身比不同口径；597 在判不出时给的是哨兵值，本包不拿哨兵当读数",
            )
        }

        val eye = read.eyeColor
        if (eye == null) {
            omissions.add("eye_color 不供：瞳区没有可用主色（597 返回 null＝判不出，不猜）")
        } else {
            put("eye_color", AppearanceValue.Color(eye.hex), AppearanceProvenance.portraitEye)
        }

        val hair = read.hairColor
        if (hair == null) {
            omissions.add("portrait.hair_hex 不供：发区没有可用主色（597 返回 null＝判不出）")
        } else {
            put("portrait.hair_hex", AppearanceValue.Color(hair.hex), AppearanceProvenance.portraitHair)
        }

        val clothing = read.clothingColor
        if (clothing == null) {
            omissions.add("portrait.clothing_hex 不供：服饰区没有可用主色（597 返回 null＝判不出）")
        } else {
            put("portrait.clothing_hex", AppearanceValue.Color(clothing.hex), AppearanceProvenance.portraitClothing)
        }

        if (read.extent == Extent.UNKNOWN) {
            omissions.add("portrait.extent＝判不出：597 的头身比落在两档之间，本包照抄「判不出」，不硬归半身/全身")
        }
        return Contribution.Ready(AppearanceSource.PORTRAIT, entries.toList(), omissions.toList())
    }
}
