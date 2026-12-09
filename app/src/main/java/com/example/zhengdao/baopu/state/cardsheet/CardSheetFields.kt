// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 十类字段表：一格一个出处。
//
// 这张表只做两件事：把 1201 §2.2 的十类逐行搬成机器可读的字段声明；给每个档字段挂一个
// **取词函数**（不是词表）。取词函数指向既有表——本包一个新档都不立（F4 的正面）：
//   1202 cardgen：三轴（窄中宽／无薄中厚／低中高）＋活动习惯（劳作训练久坐）
//   747 AnchorFields：face.*／body.*／g.pubicHairSpread
//   805 BodyPartGrades.Posture：放松／收紧／屈曲用力
//   867 GenitalShapeGrades：七轴（长粗弯头型皮量发育时相）
//   1010 pubichair：分布／形状／边界／位点／体味
//   1066 GlossTier：光泽五档；881 InnerStyle：内裤形制；882 FabricClass：面料档
//   939 PubertyTier／920 LengthTier·Girth／804 FlaccidSize：下体档源
//
// 三种字段：
//   CLOSED＝档字段，取值必须在取词函数返回的闭集里；取词为空（仓内无闭集）⇒ 只许 absent；
//   NUMBER＝连续量（身高体重这类），只验「有限且为正」，数值不进词表；
//   TEXT＝用户原文（身份三项），只验规则，不是档。
//
// 唯一例外说明：1201 表里 `body.muscleGrade`（1–5 数值）与 `bodyClosure` 的三轴档名
// 是同一事实的两套口径（1197 M1 的病根）。本包只留卡档名（引用 1202 三轴），不留 1–5
// 数值——同一事实两个载体，结构上就造不出来。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.bodyparts.CurveTier
import com.example.zhengdao.baopu.state.bodyparts.Girth
import com.example.zhengdao.baopu.state.bodyparts.GlansShapeTier
import com.example.zhengdao.baopu.state.bodyparts.LengthTier
import com.example.zhengdao.baopu.state.bodyparts.PhaseTier
import com.example.zhengdao.baopu.state.bodyparts.Posture
import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.SkinTier
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardgen.Habit
import com.example.zhengdao.baopu.state.garment.InnerStyle
import com.example.zhengdao.baopu.state.geometry.applied.GlossTier
import com.example.zhengdao.baopu.state.occupation.FabricClass
import com.example.zhengdao.baopu.state.prepuce.FlaccidSize
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade
import com.example.zhengdao.baopu.state.pubichair.HairShape
import com.example.zhengdao.baopu.state.pubichair.HairSite
import com.example.zhengdao.baopu.state.pubichair.OdorGrade

/** 747 既有词表的整表取词（ANCHOR 源）。 */
private fun anchorWords(id: String): () -> List<String> = { AnchorFields.spec(id).words }

/** 747 既有词表的子集取词：字面仍来自既有档，这里只给筛选键。 */
private fun anchorSubset(id: String, vararg keep: String): () -> List<String> =
    { AnchorFields.spec(id).words.filter { it in keep } }

/** 1202 三轴的整轴取词（Axis 只作键；1222 起 AXIS_WORDS 本身取自 747，档名全程不抄字面）。 */
private fun axisWords(axis: Axis): () -> List<String> = { AXIS_WORDS.getValue(axis) }

/**
 * 十类字段的唯一读入口（装配自本文件的表）。
 * 未知字段 id 一律拒（与 747 AnchorFields／817 CastingRefs 同一口径）。
 */
internal object SheetFields {

    private val fields: LinkedHashMap<String, SheetField> = linkedMapOf()

    private fun add(field: SheetField) {
        require(field.id !in fields) { "卡字段 id 重复：${field.id}" }
        fields[field.id] = field
    }

    /** 档字段：挂取词函数；取词为空＝仓内无既有闭集，只许 absent。 */
    private fun closed(
        group: SheetGroup,
        id: String,
        cn: String,
        caliber: String,
        multi: Boolean = false,
        words: () -> List<String> = { emptyList() },
    ) = SheetField(
        id = id, group = group, cn = cn, kind = SheetFieldKind.CLOSED,
        multi = multi, maxItems = if (multi) 8 else 1, caliber = caliber, wordsOf = words,
    )

    /** 连续量：只验有限且为正，不塞进词表（1201 §2.2④）。 */
    private fun number(group: SheetGroup, id: String, cn: String, unit: String, caliber: String) =
        SheetField(
            id = id, group = group, cn = cn, kind = SheetFieldKind.NUMBER,
            unit = unit, maxItems = 1, caliber = caliber,
        )

    /** 用户原文：只验规则（非空、长度、不许控制字符），不是档。 */
    private fun text(
        group: SheetGroup,
        id: String,
        cn: String,
        caliber: String,
        multi: Boolean = false,
        required: Boolean = false,
        maxItems: Int = 8,
    ) = SheetField(
        id = id, group = group, cn = cn, kind = SheetFieldKind.TEXT,
        multi = multi, required = required, maxItems = maxItems, caliber = caliber,
    )

    init {
        // ① 身份——roleId/name/aliases 是用户原文；ageBand 引 939 之前的 AgeTier；originBand 无闭集
        add(text(SheetGroup.IDENTITY, "roleId", "角色 id", "1201 §2.2①；规则取 WorkScopePaths.validRoleId", required = true, maxItems = 1))
        add(text(SheetGroup.IDENTITY, "name", "姓名", "1201 §2.2①：用户原文", required = true, maxItems = 1))
        add(text(SheetGroup.IDENTITY, "aliases", "别名", "1201 §2.2①：≤8 项、不重复", multi = true, maxItems = 8))
        add(closed(SheetGroup.IDENTITY, "ageBand", "年龄档", "BuildGrades.kt:70-79（青年／中年／老年）") { AgeTier.entries.map { it.label } })
        add(closed(SheetGroup.IDENTITY, "originBand", "地区档", "1201 §2.2①：作品级用户表，仓内无既有闭集 ⇒ 只许 absent"))

        // ② 面部——全部引 747 FACE 词表；头发三项仓内无闭集（816 RefSource.NONE）
        add(closed(SheetGroup.FACE_HEAD, "faceShape", "脸型", "AnchorSpecTable.kt:55", words = anchorWords("face.shape")))
        add(closed(SheetGroup.FACE_HEAD, "eyes", "眼", "AnchorSpecTable.kt:56", multi = true, words = anchorWords("face.eyes")))
        add(closed(SheetGroup.FACE_HEAD, "nose", "鼻", "AnchorSpecTable.kt:60", words = anchorWords("face.nose")))
        add(closed(SheetGroup.FACE_HEAD, "lips", "唇", "AnchorSpecTable.kt:61", multi = true, words = anchorWords("face.lips")))
        add(closed(SheetGroup.FACE_HEAD, "brows", "眉", "AnchorSpecTable.kt:63", multi = true, words = anchorWords("face.brows")))
        add(closed(SheetGroup.FACE_HEAD, "pupil", "瞳色", "AnchorSpecTable.kt:59", words = anchorWords("face.pupil")))
        add(closed(SheetGroup.FACE_HEAD, "hairStyle", "发型", "1201 §2.2②：816 无既有闭集（CastingRefs.kt:140）⇒ 只许 absent"))
        add(closed(SheetGroup.FACE_HEAD, "hairColorBand", "发色档", "1201 §2.2②：色名用户表；hex 是观测，不进卡"))
        add(closed(SheetGroup.FACE_HEAD, "facialHair", "胡须", "1201 §2.2②：用户表 ⇒ 本批只许 absent"))

        // ③ 基础肤色与体表——基础肤色取 face.skin 的色调子集；疤痣斑取同一行的标记子集
        add(closed(SheetGroup.SKIN_SURFACE, "baseSkinTone", "基础肤色", "AnchorSpecTable.kt:66（只放色调，不放质感/标记）",
            words = anchorSubset("face.skin", "白", "黄", "麦色", "深")))
        add(closed(SheetGroup.SKIN_SURFACE, "surfaceMarks", "疤痣斑", "AnchorSpecTable.kt:66（同一行的标记子集）",
            multi = true, words = anchorSubset("face.skin", "痣", "疤", "斑")))
        add(closed(SheetGroup.SKIN_SURFACE, "tattoo", "纹身", "1201 §2.2③：CastingRefs.kt:146 标 NONE ⇒ 只许 absent"))
        add(closed(SheetGroup.SKIN_SURFACE, "baseGloss", "基础光泽", "IncarcerationTypes.kt:83-89（1066 五档）") { GlossTier.entries.map { it.label } })
        // 1260：660 的最小形状是「13 个 zoneId 各一个 ZoneColor（hex＋source＋asOf）」。
        // 卡层**不抄 13 区清单**（唯一真源 body-zones.json）；这一格只声明「有一张区→色值的表」，
        // 缺区可 absent、键对不对由 660 SpecGuard 判（缺区／悬空键都 fail-closed，不补默认色）。
        add(
            SheetField(
                id = "zoneColors", group = SheetGroup.SKIN_SURFACE, cn = "分区色值",
                kind = SheetFieldKind.ZONE_COLORS, multi = true, maxItems = 13,
                caliber = "1201 §2.2③＋HumanBodySpec.kt:57 ZoneColor：669 词表 13 区各一（hex／source／asOf）",
            ),
        )

        // ④ 体型——连续量；卡不存推算值（头身比/臂展由 660 现算）
        add(number(SheetGroup.BODY, "heightCm", "身高", "cm", "1201 §2.2④；660 可行域，>0 且有限"))
        add(number(SheetGroup.BODY, "weightKg", "体重", "kg", "1201 §2.2④；>0 且有限"))
        add(number(SheetGroup.BODY, "bodyFatPct", "体脂率", "%", "1201 §2.2④；>0 且有限"))
        add(number(SheetGroup.BODY, "shoulderRatio", "肩宽比", "ratio", "1201 §2.2④；>0，自带 asOf"))
        add(number(SheetGroup.BODY, "girthChest", "胸围", "cm", "1201 §2.2④；>0 且有限"))
        add(number(SheetGroup.BODY, "girthWaist", "腰围", "cm", "1201 §2.2④；>0 且有限"))
        add(number(SheetGroup.BODY, "girthHip", "臀围", "cm", "1201 §2.2④；>0 且有限"))
        add(number(SheetGroup.BODY, "girthThigh", "大腿围", "cm", "1201 §2.2④；>0 且有限"))
        add(number(SheetGroup.BODY, "girthArm", "臂围", "cm", "1201 §2.2④；>0 且有限"))

        // ⑤ 封闭档——三轴经 1202 AXIS_WORDS 取 747 真源（本单不立第二套）；腹型无闭集；姿态引 805
        add(closed(SheetGroup.BODY_CLOSURE, "frame", "骨架", "1202 AXIS_WORDS←747 AnchorFields.body.frame", words = axisWords(Axis.FRAME)))
        add(closed(SheetGroup.BODY_CLOSURE, "muscle", "肌肉", "1202 AXIS_WORDS←747 AnchorFields.body.muscle", words = axisWords(Axis.MUSCLE)))
        add(closed(SheetGroup.BODY_CLOSURE, "fat", "体脂", "1202 AXIS_WORDS←747 AnchorFields.body.fat", words = axisWords(Axis.FAT)))
        add(closed(SheetGroup.BODY_CLOSURE, "abdomen", "腹型", "1201 §2.2⑤：747 无此字段，先 absent，不新造档"))
        add(closed(SheetGroup.BODY_CLOSURE, "posture", "姿态", "BodyPartGrades.kt:36-40（805 三档）") { Posture.entries.map { it.label } })

        // ⑥ 下体七轴——逐轴取 867 的档枚举；七项同有或全无（R3 的一臂）
        add(closed(SheetGroup.GENITAL, "length", "长", "SizeGrades.kt:46-51（920 LengthTier，867 轴序 0）") { LengthTier.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "girth", "粗", "BodyPartGrades.kt:342-347（920 Girth，867 轴序 1）") { Girth.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "curve", "弯", "GenitalShapeGrades.kt:70-80（867 CurveTier，轴序 2）") { CurveTier.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "glans", "头型", "GenitalShapeGrades.kt:83-95（867 GlansShapeTier，轴序 3）") { GlansShapeTier.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "skin", "皮量", "GenitalShapeGrades.kt:104-115（867 SkinTier，轴序 4）") { SkinTier.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "puberty", "发育档", "PubertyCatalog.kt:48-53（939 四档，轴序 5）") { PubertyTier.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "phase", "时相", "GenitalShapeGrades.kt:124-139（867 PhaseTier，轴序 6）") { PhaseTier.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "flaccidBand", "疲软档", "PrepuceExposure.kt:84-88（804 FlaccidSize）") { FlaccidSize.entries.map { it.label } })
        add(closed(SheetGroup.GENITAL, "baselinePhase", "常态时相", "1201 §2.2⑥：同 phase 闭集；动态时相不进卡", words = { PhaseTier.entries.map { it.label } }))

        // ⑦ 体毛——1010 五件＋747 阴毛分布（老接法互校）
        add(closed(SheetGroup.BODY_HAIR, "distribution", "分布", "HairGrades.kt:37-48（1010 四档）") { DensityGrade.entries.map { it.label } })
        add(closed(SheetGroup.BODY_HAIR, "shape", "形状", "HairShapeAxis.kt:23-29（1120 五档）") { HairShape.entries.map { it.label } })
        add(closed(SheetGroup.BODY_HAIR, "edge", "边界", "HairGrades.kt:54-64（1010 四档）") { EdgeGrade.entries.map { it.label } })
        add(closed(SheetGroup.BODY_HAIR, "sites", "位点", "HairGrades.kt:70-84（1010 八处）", multi = true) { HairSite.entries.map { it.label } })
        add(closed(SheetGroup.BODY_HAIR, "odor", "体味", "HairGrades.kt:90-99（1010 三档，无「无味」档）") { OdorGrade.entries.map { it.label } })
        add(closed(SheetGroup.BODY_HAIR, "spreadGrade", "阴毛分布档", "AnchorSpecTable.kt:137（747；老接法互校）", words = anchorWords("g.pubicHairSpread")))

        // ⑧ 衣物与尺码——面料引 882，内裤形制引 881；常穿类型与尺码仓内无闭集
        add(closed(SheetGroup.CLOTHING, "usualType", "常穿类型", "1201 §2.2⑧：作品级用户表，仓内无闭集 ⇒ 只许 absent"))
        add(closed(SheetGroup.CLOTHING, "size", "尺码", "1201 §2.2⑧：作品级尺码表；1141 无尺码闭集 ⇒ 只许 absent"))
        add(closed(SheetGroup.CLOTHING, "fabricPreference", "面料偏好", "OccIndustry.kt:72-80（882 FabricClass）", multi = true) { FabricClass.entries.map { it.label } })
        add(closed(SheetGroup.CLOTHING, "innerStyle", "内裤形制", "GarmentTypes.kt:12-16（881 InnerStyle）") { InnerStyle.entries.map { it.label } })

        // ⑨ 声音与说话——声线引 747 face.voice；820/819 规格未落码 ⇒ 五键只许 absent
        add(closed(SheetGroup.VOICE, "voiceLine", "声线", "AnchorSpecTable.kt:69（747 face.voice）", multi = true, words = anchorWords("face.voice")))
        add(closed(SheetGroup.VOICE, "pitch", "音高", "1201 §2.2⑨：820 §一①规格未落码 ⇒ 只许 absent"))
        add(closed(SheetGroup.VOICE, "timbre", "音色", "1201 §2.2⑨：820 §一②规格未落码 ⇒ 只许 absent"))
        add(closed(SheetGroup.VOICE, "speechRate", "语速", "1201 §2.2⑨：820 §一⑥规格未落码 ⇒ 只许 absent"))
        add(closed(SheetGroup.VOICE, "accentBand", "口音档", "1201 §2.2⑨：820 §一⑦规格未落码 ⇒ 只许 absent"))
        add(closed(SheetGroup.VOICE, "catchphrase", "口头禅", "1201 §2.2⑨：819 规格未落码 ⇒ 只许 absent"))

        // ⑩ 习惯与动作——活动习惯逐字取 1202 Habit；姿态只在 bodyClosure 存一处，不做副本
        add(closed(SheetGroup.HABITS, "gestures", "习惯动作库", "1201 §2.2⑩：940 该人物自己的习惯库，禁通用模板 ⇒ 只许 absent"))
        add(closed(SheetGroup.HABITS, "activity", "活动习惯", "1202 CardGenTypes.kt:19-21（Habit 三档）") { Habit.entries.map { it.label } })
        add(closed(SheetGroup.HABITS, "smoking", "吸烟", "1201 §2.2⑩：作品级用户表 ⇒ 只许 absent"))
        add(closed(SheetGroup.HABITS, "drinking", "饮酒", "1201 §2.2⑩：作品级用户表 ⇒ 只许 absent"))
        add(closed(SheetGroup.HABITS, "schedule", "作息档", "1201 §2.2⑩：作品级用户表 ⇒ 只许 absent"))
    }

    /** 全部字段（声明序）。 */
    val ALL: List<SheetField> = fields.values.toList()

    val BY_ID: Map<String, SheetField> = fields.toMap()

    fun field(id: String): SheetField = fields[id]
        ?: throw IllegalArgumentException("卡字段不在十类表里，不许新增：$id")

    fun known(id: String): Boolean = id in fields

    fun ofGroup(group: SheetGroup): List<SheetField> = ALL.filter { it.group == group }

    /** 仓内无既有闭集的字段（只许 absent）。 */
    val PENDING: List<SheetField> = ALL.filter { it.kind == SheetFieldKind.CLOSED && !it.hasClosedSet }

    /** 下体七轴的字段 id，序＝867 轴序（长／粗／弯／头型／皮量／发育／时相）。 */
    val SEVEN_AXES: List<String> = listOf("length", "girth", "curve", "glans", "skin", "puberty", "phase")

    init {
        require(fields.size == ALL.size) { "字段表装配不自洽" }
        // 十类每类至少一字段：类在、字段全空也算「这一类没有落点」，等价缺类
        val emptyGroups = SheetGroup.entries.filter { ofGroup(it).isEmpty() }
        require(emptyGroups.isEmpty()) { "十类中这些类没有任何字段：${emptyGroups.map { it.cn }}" }
        require(SEVEN_AXES.all { known(it) }) { "下体七轴字段不全" }
        require(SEVEN_AXES.map { field(it).group }.toSet() == setOf(SheetGroup.GENITAL)) { "七轴须全在 genital 类" }
        // 1202 三轴必须逐个在册（不是「有 frame 就行」）
        require(listOf("frame", "muscle", "fat").all { known(it) }) { "1202 三轴字段不全" }
        require(PENDING.distinctBy { it.id }.size == PENDING.size) { "无闭集字段不许重复" }
        // 必填只许在身份类：别的类的缺值一律走 absent（1201「允许整类 absent」）
        val requiredElsewhere = ALL.filter { it.required && it.group != SheetGroup.IDENTITY }
        require(requiredElsewhere.isEmpty()) { "必填字段只许在身份类：${requiredElsewhere.map { it.id }}" }
    }
}
