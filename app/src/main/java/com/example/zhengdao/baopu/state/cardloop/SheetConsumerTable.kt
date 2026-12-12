// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 字段映射表：十类 × 六消费者的唯一真相。
//
// 这张表是派工单 A 的机器版：63 个字段一个一个点名「谁读／怎么用／不读为什么」。
// 它不新立一个档、不抄一个档名——档名仍只有 [SheetFields] 那一处（1207 的口径）。
//
// init 里三条 require 是 R1 的结构落点：
//   ① 盖住 SheetFields.ALL 的每一个 id（缺一格、多一格都装不上）；
//   ② 每个 id 只出现一次；
//   ③ 每一列各有读者或明确写着「这一列现在不碰卡」——见 COLUMN_NOTE（1271 起六列变七列）。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup

internal object SheetConsumerTable {

    /** 读者名册：每一列现在到底碰不碰卡（碰＝列里有 ≥1 个 READ 格）；1271 起新增 COLOR_GEN 列。 */
    val COLUMN_NOTE: Map<LoopConsumer, String> = linkedMapOf(
        LoopConsumer.BODY_STATE to "碰卡：CalibrationBodySource.settingFromCard 取 15 格（4 数值＋三轴档＋下体七轴＋分区色值）",
        LoopConsumer.APPEARANCE to "间接碰卡：只经 BodyState.spec／frame 取 4 数值，卡上的档它一个都不认",
        LoopConsumer.GENITAL_BLOCK to "碰卡：经 BodyState.genital*Tier 取七轴，档名由 867 还原",
        LoopConsumer.BODY_HAIR to "不碰卡：HairClaim 全仓无构造点，[体毛] 行没有数据源",
        LoopConsumer.VOICE to "不碰卡：1015 声线卡未接线，[声线] 查恒 ABSENT",
        LoopConsumer.HABIT to "不碰卡：habit 包是自进化建议账（HabitCardStore），不是角色卡习惯",
        LoopConsumer.COLOR_GEN to "碰卡：CardZoneColorFlow 取 baseSkinTone／ageBand／bodyFatPct／habits.activity 生成 13 区色值（1271）",
    )

    // ── 三种格的构造器（把「怎么用」写成必填，避免空格混进来）────────────────

    private fun read(
        file: String,
        token: String,
        id: String,
        how: String,
        vararg consumers: LoopConsumer,
    ) = FieldCell(id, FieldRoute.READ, consumers.toList(), how, "", file, token)

    private fun unwired(
        id: String,
        consumer: LoopConsumer,
        how: String,
        why: String,
        token: String,
    ) = FieldCell(id, FieldRoute.UNWIRED, listOf(consumer), how, why, consumer.anchor, token)

    private fun absent(id: String, how: String, why: String) =
        FieldCell(id, FieldRoute.ABSENT, emptyList(), how, why)

    private val bodyFile = LoopConsumer.BODY_STATE.anchor
    private val genitalFile = LoopConsumer.GENITAL_BLOCK.anchor

    /** 63 格，按 1207 的十类声明序排。 */
    val ALL: List<FieldCell> = listOf(
        // ① 身份——卡头 roleId 才是机器的身份锚；类里这三项没人读（checkIdentity 只校 roleId 对齐）
        absent(
            "roleId",
            "不读：卡身份由卡头 roleId＋路径共同钉死，类里这份只是用户抄写",
            "全仓无 roleId 的读点：checkIdentity 只比对卡头，不取它去用",
        ),
        absent("name", "不读：姓名不进任何注入行与读数", "仓内无姓名的消费方；角色按 roleId 认"),
        absent("aliases", "不读：别名不进任何注入行", "仓内无别名的消费方"),
        // 1271：分区色值生成读它（年龄档取左相色阶）；660/815 仍不读。
        read(
            "app/src/main/java/com/example/zhengdao/baopu/state/cardgen/CardZoneColorFlow.kt",
            "of(\"ageBand\")",
            "ageBand",
            "→1271 分区色值生成：年龄档只影响外观色阶（左相每档 5 点 L）",
            LoopConsumer.COLOR_GEN,
        ),
        absent(
            "originBand",
            "不读：地区档只影响词表方言，而方言表按作品取，不按角色",
            "仓内无闭集，也无消费者（1207 该格本就只许 absent）",
        ),

        // ② 面部——一个消费者都没有：外观读数的 form 源只出数值，面部件走 852 外观卡（另一张卡）
        absent("faceShape", "不读：面部走 852 外观卡，不走角色卡", "外观读数三源中 FORM 只出数值行"),
        absent("eyes", "不读：同上（852 外观卡）", "同上：角色卡的面部件没有读者"),
        absent("nose", "不读：同上（852 外观卡）", "同上"),
        absent("lips", "不读：同上（852 外观卡）", "同上"),
        absent("brows", "不读：同上（852 外观卡）", "同上"),
        absent("pupil", "不读：同上（852 外观卡）", "同上"),
        absent("hairStyle", "不读：816 无闭集，852 外观卡另有发型位", "无闭集且无读者"),
        absent("hairColorBand", "不读：色名只供人看，机器不取", "色名无消费方；hex 是观测，本来就不进卡"),
        absent("facialHair", "不读：用户表，无闭集无读者", "无闭集且无读者"),

        // ③ 基础肤色与体表——660 要的是「13 区色值」，卡上基础色调够不上，区色另存 zoneColors（1260）
        // 1271：分区色值生成以它为锚点色（660 仍不要它，进 660 的是 zoneColors）。
        read(
            "app/src/main/java/com/example/zhengdao/baopu/state/cardgen/CardZoneColorFlow.kt",
            "of(\"baseSkinTone\")",
            "baseSkinTone",
            "→1271 分区色值生成：作锚点色（HSL）；区色仍走 zoneColors 进 660",
            LoopConsumer.COLOR_GEN,
        ),
        absent("surfaceMarks", "不读：疤痣斑不进几何也不进读数", "无消费方"),
        absent("tattoo", "不读：1207 标 NONE", "无闭集且无读者"),
        absent(
            "baseGloss",
            "不读：1066 光泽档的消费者是注入行，读的是 660／场景口径，不是这张卡",
            "角色卡的光泽格未被任何 1066 消费点读取",
        ),
        read(
            bodyFile, "zoneColors", "zoneColors",
            "→SkinSpec(zoneColors)→660 SpecGuard→BodyState.skin；缺区／悬空键由 SpecGuard 判（不补默认色）",
            LoopConsumer.BODY_STATE,
        ),

        // ④ 体型——四个数值是这张卡唯一真正打通的一跳（660 → BodyState → 外观读数）
        read(
            bodyFile, "of(\"heightCm\")", "heightCm",
            "settingFromCard→HumanBodySpec.heightCm→660 BodyModel→BodyState.spec.heightCm→外观读数 height_cm",
            LoopConsumer.BODY_STATE, LoopConsumer.APPEARANCE,
        ),
        read(
            bodyFile, "of(\"weightKg\")", "weightKg",
            "同上→BodyState.spec.weightKg→外观读数 weight_kg",
            LoopConsumer.BODY_STATE, LoopConsumer.APPEARANCE,
        ),
        read(
            bodyFile, "of(\"bodyFatPct\")", "bodyFatPct",
            "同上→BodyState.spec.bodyFatPct→外观读数 body_fat_pct",
            LoopConsumer.BODY_STATE, LoopConsumer.APPEARANCE,
        ),
        read(
            bodyFile, "of(\"shoulderRatio\")", "shoulderRatio",
            "→Override(值,source,asOf)→660 肩峰比；缺 source/asOf 即不覆盖（不补默认）",
            LoopConsumer.BODY_STATE, LoopConsumer.APPEARANCE,
        ),
        absent("girthChest", "不读：660 围度由身高体重推算，不收实测围", "HumanBodySpec 无围度入参"),
        absent("girthWaist", "不读：同上", "HumanBodySpec 无围度入参"),
        absent("girthHip", "不读：同上", "HumanBodySpec 无围度入参"),
        absent("girthThigh", "不读：同上", "HumanBodySpec 无围度入参"),
        absent("girthArm", "不读：同上", "HumanBodySpec 无围度入参"),

        // ⑤ 封闭档——生成器产出的三轴落在这里；1269 起三轴经唯一映射口 AxisTier 有读者。
        //    肌肉是唯一有 660 数字口径的轴（1–5）⇒ 直送 HumanBodySpec.muscleGrade；
        //    骨架（660 无口径）与体脂（660 收连续量 bodyFatPct）只作卡侧投影，不反填 660。
        read(
            bodyFile, "of(\"frame\")", "frame",
            "→AxisTier.toLevel(FRAME)→BodySetting.axis（只读投影，1 起档序）→治理读数「轴=骨架X(n)」；" +
                "660 无骨架口径，本格不反填 660（1261 R-6）",
            LoopConsumer.BODY_STATE,
        ),
        read(
            bodyFile, "of(\"muscle\")", "muscle",
            "→AxisTier.toLevel(MUSCLE)→HumanBodySpec.muscleGrade→660 factors.muscleGrade→外观读数 muscle_grade",
            LoopConsumer.BODY_STATE,
        ),
        read(
            bodyFile, "of(\"fat\")", "fat",
            "→AxisTier.toLevel(FAT)（档名侧，只投影）→BodySetting.axis→治理读数「轴=体脂X(n)」；" +
                "660 仍只收连续量 bodyFatPct，体脂率不换算成档（1261 R-6）",
            LoopConsumer.BODY_STATE,
        ),
        absent("abdomen", "不读：747 无此字段，1207 先 absent", "无闭集且无读者"),
        absent(
            "posture",
            "不读：805 姿态档的消费者是姿态读数，读的是场景状态，不是角色设定",
            "角色卡 posture 格未被 805 消费点读取",
        ),

        // ⑥ 下体七轴——第二跳真正打通的一处（卡→档序→BodyState→[下体形状]）
        read(genitalFile, "genitalLengthTier", "length", "→GenitalTierSetting.length→BodyState.genitalLengthTier→867 LENGTH 轴", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        read(genitalFile, "genitalGirthTier", "girth", "→档序→BodyState.genitalGirthTier→867 GIRTH 轴", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        read(genitalFile, "genitalCurveTier", "curve", "→档序→BodyState.genitalCurveTier→867 CURVE 轴", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        read(genitalFile, "genitalGlansShapeTier", "glans", "→档序→BodyState.genitalGlansShapeTier→867 GLANS 轴", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        read(genitalFile, "genitalSkinTier", "skin", "→档序→BodyState.genitalSkinTier→867 SKIN 轴（皮量，不是肤色）", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        read(genitalFile, "genitalPubertyTier", "puberty", "→档序→BodyState.genitalPubertyTier→939 发育档", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        read(genitalFile, "genitalPhaseTier", "phase", "→档序→BodyState.genitalPhaseTier→867 PHASE 轴", LoopConsumer.BODY_STATE, LoopConsumer.GENITAL_BLOCK),
        absent(
            "flaccidBand",
            "不读：804 疲软档的消费者是 660 推算链，疲软尺寸由 660 算，不收卡档",
            "settingFromCard 只取七轴，flaccidBand 不在 genitalFromCard 的名单里",
        ),
        absent(
            "baselinePhase",
            "不读：动态时相不进卡；常态时相已由 phase 承载，本格是副本位",
            "卡上两格同义，机器只取 phase 一处",
        ),

        // ⑦ 体毛——1010 六件齐全，但 [体毛] 行以 HairClaim 为入参，其构造点全仓为零
        absent("distribution", "不读：HairClaim 无构造点 ⇒ [体毛] 行起不来", "1010 的入口没有数据源接上"),
        absent("shape", "不读：同上（HairShape 轴）", "同上"),
        absent("edge", "不读：同上（边界轴）", "同上"),
        absent("sites", "不读：同上（位点逐处）", "同上"),
        absent("odor", "不读：同上（体味三档）", "同上"),
        absent(
            "spreadGrade",
            "不读：747 阴毛分布的老接法也没接在这张卡上",
            "老接法读的是 747 设定行，不读角色卡",
        ),

        // ⑧ 衣物尺码——881/882 的消费者是服装四态（928），读的是着装状态
        absent("usualType", "不读：无闭集；928 读的是当次着装状态", "无闭集且无读者"),
        absent("size", "不读：1141 无尺码闭集", "无闭集且无读者"),
        absent("fabricPreference", "不读：882 面料档按当次衣物取，不按角色偏好", "角色卡的偏好格没有读者"),
        absent("innerStyle", "不读：881 内裤形制按当次衣物取", "同上"),

        // ⑨ 声音——1015 声线卡未接线（NovelPostWriteCheck「VOICE」固定 ABSENT 就是证据）
        absent("voiceLine", "不读：747 声线档在此，但 [声线] 查恒 ABSENT（1015 未接线）", "声线消费点未落码"),
        absent("pitch", "不读：820 §一①规格未落码", "规格未落码"),
        absent("timbre", "不读：820 §一②规格未落码", "规格未落码"),
        absent("speechRate", "不读：820 §一⑥规格未落码", "规格未落码"),
        absent("accentBand", "不读：820 §一⑦规格未落码", "规格未落码"),
        absent("catchphrase", "不读：819 规格未落码", "规格未落码"),

        // ⑩ 习惯——生成器产出的活动习惯落在这里；习惯列是自进化建议账，不是这张卡
        absent("gestures", "不读：940 每个人物自己的动作库，禁通用模板，无落码", "规格未落码"),
        // 1271：分区色值生成读它（劳作／训练／久坐只影响外观色阶）；habit 包仍不碰这张卡。
        read(
            "app/src/main/java/com/example/zhengdao/baopu/state/cardgen/CardZoneColorFlow.kt",
            "of(\"activity\")",
            "activity",
            "→1271 分区色值生成：活动习惯只影响外观色阶；habit 包仍是自进化建议账",
            LoopConsumer.COLOR_GEN,
        ),
        absent("smoking", "不读：作品级用户表", "无闭集且无读者"),
        absent("drinking", "不读：作品级用户表", "无闭集且无读者"),
        absent("schedule", "不读：作息档影响的是需要读数（1218），且那张表按作品取", "无闭集且无读者"),
    )

    private val byId: Map<String, FieldCell> = ALL.associateBy { it.fieldId }

    fun cell(fieldId: String): FieldCell = byId[fieldId]
        ?: throw IllegalArgumentException("字段 $fieldId 不在映射表里（映射表必须盖住十类全部字段）")

    fun known(fieldId: String): Boolean = fieldId in byId

    /** 一张卡「应该没人读」的字段：ABSENT 全量。 */
    val ABSENT_ONLY: List<String> = ALL.filter { it.route == FieldRoute.ABSENT }.map { it.fieldId }

    /** 这一列现在真正读到的字段（READ 且列在 consumers 里）。 */
    fun readBy(consumer: LoopConsumer): List<String> =
        ALL.filter { it.read && consumer in it.consumers }.map { it.fieldId }

    init {
        val all = SheetFields.ALL.map { it.id }
        val got = ALL.map { it.fieldId }
        require(got.size == got.toSet().size) { "映射表 id 重复：${got.groupingBy { it }.eachCount().filter { it.value > 1 }.keys}" }
        val missing = all - got.toSet()
        val extra = got.toSet() - all.toSet()
        require(missing.isEmpty() && extra.isEmpty()) {
            "映射表必须与十类字段表逐个对上：缺 $missing／多 $extra"
        }
        // 每类至少一格被点名（免得整类漏看）
        val emptyGroups = SheetGroup.entries.filter { g ->
            SheetFields.ofGroup(g).none { known(it.id) }
        }
        require(emptyGroups.isEmpty()) { "这些类一格都没在映射表里：${emptyGroups.map { it.cn }}" }
        // 六列每一列都要有说法（碰卡的列至少一格 READ，不碰卡的列也要有说明）
        val muteColumns = LoopConsumer.entries.filter { COLUMN_NOTE[it].isNullOrBlank() }
        require(muteColumns.isEmpty()) { "这些列没有说明：${muteColumns.map { it.cn }}" }
    }
}
