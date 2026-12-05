// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：字段表（判据 R1 的「三源各供哪些字段」）。
//
// 表只有 19 行（三源真正"同字段"的只有 3 处，见 §共供），另有 817 卡字段的**动态命名空间**：
// 卡上每个已设定字段供一项，统一 id 是 `cast.<卡字段 id>`——**不抄白名单**，
// 卡字段永远由 CastingRefs 那一张表说了算（抄一份就多一处会漂的真相）。
//
// 三条自检写在 init 里（装配时自曝，不靠人记）：
//   ① 每个源至少供一项（三源都在表里，没有"某源其实没接"）；
//   ② 至少有 1 个「两源可比」的字段——否则 R2 的判红无处可落；
//   ③ 至少有 1 个「口径不同」的字段——否则 R2 的另一半（不选边）无处可落。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.state.casting.CastingRefs
import com.example.zhengdao.baopu.state.casting.RefSource

internal object AppearanceCatalog {

    /** 817/850 卡字段在本表里的前缀（卡上每个已设定字段各占一行）。 */
    const val CAST_PREFIX: String = "cast."

    /** 卡字段归并进共供字段的两处（其余一律 `cast.<id>`）。 */
    private val ROUTED: Map<String, String> = linkedMapOf(
        "face.pupil" to "eye_color",
        "prepuce.size" to "genital.flaccid",
    )

    // ── 形态独占（815）：12 项 ───────────────────────────────────────────────

    private val formOnly: List<AppearanceFieldSpec> = listOf(
        num("height_cm", "身高", listOf(AppearanceSource.FORM), "cm",
            "815 的 HumanBodySpec.heightCm：人填的输入值，不是推算值（推算值在 BodyFrame.lengths）"),
        num("weight_kg", "体重", listOf(AppearanceSource.FORM), "kg",
            "815 的 HumanBodySpec.weightKg；BMI 由它和身高现算，本表不存 BMI（派生量不落表）"),
        num("body_fat_pct", "体脂率", listOf(AppearanceSource.FORM), "%",
            "815 的 HumanBodySpec.bodyFatPct，可行域由 815 的 body_fat_range_pct 表校验"),
        num("shoulder_ratio", "肩峰宽／身高", listOf(AppearanceSource.FORM), "ratio",
            "815 的 ratios.shoulder（口径是 biacromial，不是衣服肩宽），带实测/推算出身"),
        num("arm_span_ratio", "臂展／身高", listOf(AppearanceSource.FORM), "ratio",
            "815 的 ratios.armSpan，带实测/推算出身"),
        num("head_body_ratio", "头身比", listOf(AppearanceSource.FORM), "ratio",
            "815 的 ratios.headBody＝身高／头高；头高占比见 head_fraction（两者互为倒数，本表各存一行）"),
        num("muscle_grade", "肌肉档", listOf(AppearanceSource.FORM), "档",
            "815 的 factors.muscleGrade（整数档，口径表 muscle_grade_range）"),
        num("skin.elasticity", "皮肤弹性档", listOf(AppearanceSource.FORM), "档",
            "815 的 SkinReading.elasticity（Sourced，出身与口径表来源一并带出）"),
        num("skin.hair", "体毛档", listOf(AppearanceSource.FORM), "档",
            "815 的 SkinReading.hair（分区梯度在 skin.hair_by_zone，本表不摊开逐区）"),
        num("parts.pec_mass", "胸肌量", listOf(AppearanceSource.FORM), "系数",
            "815 的 parts.pecMass（0–1 相对量）；卡上对应档是 part.pec.volume，口径不同故不共供"),
        num("parts.abs_blocks", "腹肌块数", listOf(AppearanceSource.FORM), "块",
            "815 的 parts.absBlocks（块数）；卡上 part.abs.block 是可见度四档（不见分块/上腹/上中腹/分块分明），"
                + "不是块数，口径不同故不共供"),
        num("genital.length_erect_mm", "勃起长度", listOf(AppearanceSource.FORM), "mm",
            "815 的 GenitalModel.lengthErectMm（经 FactSource 分位表抽样，不由身高推）"),
    )

    // ── 立绘独占（597）：4 项 ────────────────────────────────────────────────

    private val portraitOnly: List<AppearanceFieldSpec> = listOf(
        text("portrait.aspect", "立绘宽高比", "597 的 PortraitRead.aspect（约分后的 w:h；纯背景图判不出则整源缺席）"),
        word("portrait.extent", "立绘取景", "597 的 PortraitRead.extent：半身／全身／判不出；判不出就是判不出（不硬猜）"),
        color("portrait.hair_hex", "发色（图上）", "597 的 PortraitRead.hairColor：发区主色 hex（4bit 量化桶内均值，同一张图两跑一致）"),
        color("portrait.clothing_hex", "服饰色（图上）", "597 的 PortraitRead.clothingColor：上胸带主色 hex"),
    )

    // ── 三源共供：3 项（R2 的全部落点）────────────────────────────────────────

    private val shared: List<AppearanceFieldSpec> = listOf(
        AppearanceFieldSpec(
            id = "head_fraction",
            cn = "头高占比",
            suppliers = listOf(AppearanceSource.FORM, AppearanceSource.PORTRAIT),
            rule = CompareRule.Number(
                tolerance = 0.02,
                basis = "头高／整体高：形态侧＝1/头身比（带 source＋asOf）；立绘侧＝头高／内容盒高（脖颈线判据）。"
                    + "只有立绘判为全身（extent=FULL）时才可比；容差 0.02 在 0.14 上约 14%——"
                    + "够容像素量化，不够容半身/全身错判（0.13 对 0.33 必红）",
            ),
            basis = "同一物理量的两条路：规格/实测（815）与图上量（597）。两边都有就必须碰一次——"
                + "碰不上说明要么卡错了、要么立绘取景判错了，这正是要人看的地方",
        ),
        AppearanceFieldSpec(
            id = "eye_color",
            cn = "瞳色",
            suppliers = listOf(AppearanceSource.CASTING, AppearanceSource.PORTRAIT),
            rule = CompareRule.Different(
                basis = "外观卡存 747 词表档名（黑／深棕／浅棕／灰／异色）；立绘存瞳区主色 hex。"
                    + "档→色的对照表仓内不存在，本包不许新造 ⇒ 两值并列留痕、不选边",
            ),
            basis = "同一个属性、两种记法：卡上是人给定的档，图上是像素量出来的色。"
                + "能并列就能被人一眼看出「卡写浅棕、图是深棕」",
        ),
        AppearanceFieldSpec(
            id = "genital.flaccid",
            cn = "疲软尺寸",
            suppliers = listOf(AppearanceSource.FORM, AppearanceSource.CASTING),
            rule = CompareRule.Different(
                basis = "外观卡存 804 疲软三档（疲软偏短／中等／偏长）；形态侧存毫米数值（FactSource 分位表，带 source＋asOf）。"
                    + "档与毫米之间仓内无换算表 ⇒ 并列留痕、不选边",
            ),
            basis = "同一属性的两种粒度；档与毫米的对应关系属 804/facts 口径，聚合层不许自行发明",
        ),
    )

    /** 表内全部静态行（顺序即 line() 与报告里的输出次序）。 */
    val ALL: List<AppearanceFieldSpec> = formOnly + portraitOnly + shared

    private val byId: Map<String, AppearanceFieldSpec> = ALL.associateBy { it.id }

    /**
     * 卡字段统一 id：共供的两处改名，其余加 `cast.` 前缀。
     *
     * 第一千一百五十五批：卡字段 id 与外观字段 id **不是同一套字符集**——817 白名单里有
     * `g.pubicHairSpread` 这种驼峰，直接拼成 `cast.g.pubicHairSpread` 会被
     * [AppearanceFieldSpec] 的 `^[a-z][a-z0-9_.]*$` 拒掉，一处写错就把整批外观读数归零
     * （1155 真机实测：这条异常一抛，`[外观读数]` 一行都不出）。所以这里把卡字段名
     * **归一成合法小写**（驼峰→下划线），反查仍回到 817 的原名：一份映射、两向同源。
     */
    fun castUnifiedId(cardFieldId: String): String =
        ROUTED[cardFieldId] ?: (CAST_PREFIX + legalSuffix(cardFieldId))

    /** 反向：动态字段 id 回到卡字段 id（共供字段返回 null——它们不属于某一个卡字段）。 */
    fun cardFieldOf(fieldId: String): String? =
        ROUTED.entries.firstOrNull { it.value == fieldId }?.key
            ?: fieldId.removePrefix(CAST_PREFIX)
                .takeIf { fieldId.startsWith(CAST_PREFIX) }
                ?.let { suffix -> CastingRefs.CARD_FIELDS.firstOrNull { legalSuffix(it.id) == suffix }?.id }

    /** 归一口径：大写前补下划线再整体小写（`g.pubicHairSpread` → `g.pubic_hair_spread`）。 */
    private fun legalSuffix(cardId: String): String = buildString {
        cardId.forEach { c ->
            if (c.isUpperCase()) append('_').append(c.lowercaseChar()) else append(c)
        }
    }

    /**
     * 取一行的定义：静态表里有就有；`cast.*` 按 817 白名单现合成；其余一律抛。
     * **不许静默丢字段**——聚合层遇到表外字段就当场炸，别让它悄悄消失。
     */
    fun spec(id: String): AppearanceFieldSpec = byId[id] ?: dynamicOrThrow(id)

    fun known(id: String): Boolean = byId.containsKey(id) || dynamicIdOk(id)

    /** 静态行里「该源参与」的那些（R1 的逐源清单）。 */
    fun forSource(source: AppearanceSource): List<AppearanceFieldSpec> =
        ALL.filter { source in it.suppliers }

    /** 卡上可填字段总数（817 白名单里 RefSource≠NONE 的；动态行上限）。 */
    fun castFillableCount(): Int = CastingRefs.CARD_FIELDS.count { it.source != RefSource.NONE }

    /** 动态行个数＝可填字段数 − 已并进共供字段的两处。 */
    fun castDynamicCount(): Int = castFillableCount() - ROUTED.size

    /** 报告/测试用的逐行清单（确定性：同表逐字一致）。 */
    fun table(): List<String> = ALL.map { spec ->
        val who = spec.suppliers.joinToString("+") { it.name }
        // 单源行没有"互校"这回事：表里如实写"单源"，不把规则里的容差摆出来冒充尺子。
        val how = if (spec.suppliers.size == 1) {
            "单源（不互校）"
        } else {
            when (val r = spec.rule) {
                is CompareRule.Number -> "数值容差 ${AppearanceValue.fmt(r.tolerance)}"
                is CompareRule.Word -> "档名逐字"
                is CompareRule.Different -> "口径不同（不选边）"
            }
        }
        "${spec.id}\t${spec.cn}\t$who\t$how"
    }

    // ── 合成 ────────────────────────────────────────────────────────────────

    private fun num(id: String, cn: String, who: List<AppearanceSource>, unit: String, basis: String) =
        AppearanceFieldSpec(id, cn, who, CompareRule.Number(1e-9, "单源字段不互校（$unit 同量纲）"), basis)

    private fun text(id: String, cn: String, basis: String) =
        AppearanceFieldSpec(id, cn, listOf(AppearanceSource.PORTRAIT),
            CompareRule.Word("单源字段不互校（文本逐字留痕）"), basis)

    private fun color(id: String, cn: String, basis: String) =
        AppearanceFieldSpec(id, cn, listOf(AppearanceSource.PORTRAIT),
            CompareRule.Word("单源字段不互校（色值逐字留痕）"), basis)

    private fun word(id: String, cn: String, basis: String) =
        AppearanceFieldSpec(id, cn, listOf(AppearanceSource.PORTRAIT),
            CompareRule.Word("单源字段不互校（档名逐字留痕）"), basis)

    /** `cast.*` 现合成：只认 817 白名单里真实存在且可填的卡字段。 */
    private fun dynamicOrThrow(id: String): AppearanceFieldSpec {
        val cardId = cardFieldOf(id)
            ?: throw IllegalArgumentException("字段不在外观字段表里，也不在卡字段命名空间：$id")
        require(CastingRefs.known(cardId)) { "字段 $id 指向的卡字段 $cardId 不在 817 白名单" }
        val ref = CastingRefs.field(cardId)
        require(ref.source != RefSource.NONE) { "卡字段 $cardId 无既有封闭档（RefSource.NONE），不该出现在卡上：$id" }
        return AppearanceFieldSpec(
            id = id,
            cn = ref.cn,
            suppliers = listOf(AppearanceSource.CASTING),
            rule = CompareRule.Word("单源字段不互校（档名逐字留痕）"),
            basis = "817/850 卡字段 $cardId 的档名，来源 ${ref.source}（逐字取既有封闭档，卡上不许新造档）",
        )
    }

    /** `cast.*` 形态是否成立（不抛版，给 known 用）。 */
    private fun dynamicIdOk(id: String): Boolean {
        val cardId = cardFieldOf(id) ?: return false
        if (!CastingRefs.known(cardId)) return false
        return CastingRefs.field(cardId).source != RefSource.NONE
    }

    // ── 装配自检（缺一项都不许起）────────────────────────────────────────────

    init {
        require(ALL.map { it.id }.toSet().size == ALL.size) { "外观字段表 id 重复" }
        require(ALL.none { it.id.startsWith(CAST_PREFIX) }) {
            "静态行不许占用 ${CAST_PREFIX}*（那是卡字段的命名空间，会和动态行撞）"
        }
        for (s in AppearanceSource.entries) {
            require(ALL.any { s in it.suppliers }) { "字段表里没有任何一行由「${s.cn}」供稿" }
        }
        require(ALL.count { it.comparable } >= 1) { "没有「两源可比」的字段，R2 的判红无处可落" }
        require(ALL.count { it.rule is CompareRule.Different } >= 1) { "没有「口径不同」的字段，不选边那一支无处可落" }
        for ((cardId, unified) in ROUTED) {
            require(CastingRefs.known(cardId)) { "共供路由指向的卡字段 $cardId 不在 817 白名单" }
            require(CastingRefs.field(cardId).source != RefSource.NONE) { "共供路由指向的卡字段 $cardId 不可填（RefSource.NONE）" }
            val target = byId[unified]
            require(target != null) { "共供路由的目标字段 $unified 不在表里" }
            require(AppearanceSource.CASTING in target.suppliers) { "共供路由的目标字段 $unified 没把外观卡列为供给源" }
        }
    }
}
