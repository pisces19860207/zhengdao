// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 用户编辑（补的第三段）：改一格，改不动就明说为什么。
//
// 唯一的硬规矩：**没人读的字段不许填**（[FieldRoute.ABSENT] 一律拒）。
// 那条规矩不是洁癖——填进一个没人读的格，等于在卡里留一块读者永远看不到的墨迹，
// 正是派工单 F1 要咬的形态（「字段没人读也没标 absent」的反面：这里连填都填不进去）。
//
// 编辑只校「被改的那一格」，整卡判据留给保存那一步（[CardSheetSave] 写完要自己读回来）。
// 这样把「改到一半七轴不齐」这种过程中的形态挡在门外，不会因为顺序问题误伤用户。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetClassState
import com.example.zhengdao.baopu.state.cardsheet.SheetField
import com.example.zhengdao.baopu.state.cardsheet.SheetFieldKind
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.form.ZoneColor

internal object CardSheetEdit {

    const val CODE_UNKNOWN_FIELD = "EDIT-UNKNOWN-FIELD"
    const val CODE_NO_READER = "EDIT-NO-READER"
    const val CODE_BAD_VALUE = "EDIT-BAD-VALUE"

    /** 文本格上限，与 1207 的 R3 同一把尺（这里只用于单格前置校验）。 */
    private const val TEXT_MAX = 64

    /**
     * 改一格。[value] 是用户输入的原文（数值格也要给字符串，和卡里存的一样）。
     *
     * 「改一项」是本单 B 段要求的最小动作：调用方只需一次 [set]，不需要先把整卡填满。
     */
    fun set(draft: CardDraft, fieldId: String, value: String): EditResult {
        if (!SheetFields.known(fieldId)) {
            return EditResult.Refused(CODE_UNKNOWN_FIELD, "字段 $fieldId 不在十类表里（越界即拒）")
        }
        val cell = SheetConsumerTable.cell(fieldId)
        if (!cell.fillable) {
            return EditResult.Refused(
                CODE_NO_READER,
                "字段 $fieldId（${SheetFields.field(fieldId).cn}）没人读，填了也没人看：${cell.absentWhy}",
            )
        }
        val field = SheetFields.field(fieldId)
        val v = value.trim()
        badValue(field, v)?.let { return EditResult.Refused(CODE_BAD_VALUE, it) }

        val old = draft.sheet.of(field.group)
        val values = LinkedHashMap(old.values)
        values[fieldId] = listOf(v)
        // 1260：改别的格不许把同类的分区色值抹掉（结构化的那一份原样带过去）。
        val next = SheetClass(field.group, SheetClassState.SET, values, old.reason, old.zoneColors)
        val sheet = withClass(draft.sheet, field.group, next)
        // 1302：又给了值＝撤销之前的删除意图（同一个 id 不许既删又填）。
        return EditResult.Applied(
            CardSheetBridge.draftOf(sheet, draft.seed, draft.version, deleted = draft.deleted - fieldId),
        )
    }

    /**
     * 1322 · 一次性写入 13 区色值（逐行填／生成器建议值经用户确认后都走这里）。
     *
     * 为什么单独开口而不复用 [set]：色值是结构化的「zoneId → ZoneColor(hex／source／asOf)」，
     * [set] 的单串通道明确拒它（见 [badValue] 的 ZONE_COLORS 臂）——强塞会把结构压平、逼下游二次解析。
     * 这里只做两件事：① 逐区过 [ZoneColor] 校验（hex 以 # 开头且十六进制、source／asOf 非空）；
     * ② 整组替换 skinSurface.zoneColors 后交 [CardSheetBridge.draftOf] 重算 mapped／absent。
     * **缺区不补**：传进来的 map 只有几区就只写几区，绝不替用户生成缺的那几区（R4）。
     */
    fun setZoneColors(
        draft: CardDraft,
        colors: Map<String, ZoneColor>,
        source: String,
        asOf: String,
    ): EditResult {
        if (colors.isEmpty()) {
            return EditResult.Refused(CODE_BAD_VALUE, "分区色值给了空表：要么逐区填，要么别动（不补默认色）")
        }
        if (source.isBlank() || asOf.isBlank()) {
            return EditResult.Refused(CODE_BAD_VALUE, "分区色值须带来源与日期（写进每个区的 source／asOf）")
        }
        // 逐区构造：ZoneColor 的 init 会校 hex 与 source／asOf；任一条不合法即整组拒，不写半组。
        val checked = linkedMapOf<String, ZoneColor>()
        for ((zoneId, c) in colors) {
            if (zoneId.isBlank()) {
                return EditResult.Refused(CODE_BAD_VALUE, "分区色值出现空 zoneId")
            }
            checked[zoneId] = runCatching { ZoneColor(c.hex.trim(), source, asOf) }
                .getOrElse { return EditResult.Refused(CODE_BAD_VALUE, "区 $zoneId 色值不合法：${it.message}") }
        }
        return applyZones(draft, checked)
    }

    /**
     * 1342 · 同一结构写入口，但**保留每区自己的 source／asOf**（来源由调用方按事实逐区标好）。
     *
     * 与 [setZoneColors] 的唯一差别：不把整组盖成同一个 source。1322 的病根就在「整组一个 source」：
     * 生成器给的 13 个值经 UI 一点「写入色值」，全被盖成 `card:user`。
     * 校验口径与 [setZoneColors] 逐字一致：空表拒、空 zoneId 拒、任一区不合法即整组拒（不写半组），
     * 缺区不补（传几区写几区）。
     */
    fun setZoneColorsTagged(draft: CardDraft, colors: Map<String, ZoneColor>): EditResult {
        if (colors.isEmpty()) {
            return EditResult.Refused(CODE_BAD_VALUE, "分区色值给了空表：要么逐区填，要么别动（不补默认色）")
        }
        val checked = linkedMapOf<String, ZoneColor>()
        for ((zoneId, c) in colors) {
            if (zoneId.isBlank()) {
                return EditResult.Refused(CODE_BAD_VALUE, "分区色值出现空 zoneId")
            }
            checked[zoneId] = runCatching { ZoneColor(c.hex.trim(), c.source.trim(), c.asOf.trim()) }
                .getOrElse { return EditResult.Refused(CODE_BAD_VALUE, "区 $zoneId 色值不合法：${it.message}") }
        }
        return applyZones(draft, checked)
    }

    /** 两个分区色值写入口共用的收口：整组替换 skinSurface.zoneColors 后重算 mapped／absent。 */
    private fun applyZones(draft: CardDraft, checked: Map<String, ZoneColor>): EditResult {
        val old = draft.sheet.skinSurface
        val next = SheetClass(old.group, SheetClassState.SET, old.values, old.reason, checked)
        val sheet = withClass(draft.sheet, SheetGroup.SKIN_SURFACE, next)
        return EditResult.Applied(CardSheetBridge.draftOf(sheet, draft.seed, draft.version, draft.deleted))
    }

    /**
     * 清一格（1272 撤回的最小动作）：把这一格从卡里拿掉；一类拿空且没有分区色值 ⇒ 回到 absent。
     *
     * 与 [set] 同一条纪律：字段必须在十类表里。这里**不查路由**——清的是已经落下的值，
     * 即便路由后来改成 ABSENT，也要允许把历史值撤掉；但只动**已存在**的键，不无中生有。
     *
     * 1302：这是**显式删格动作**。草稿里「没有这张键」既可能是「显式删」也可能是「本次没碰」，
     * 保存合并分不开这两种（R4／F2 的分界正在这里）⇒ 删除意图记进 [CardDraft.deleted] 随身带走，
     * 由 [CardSheetSave] 合并时真删。空值／缺席本身永远不算删除。
     */
    fun clear(draft: CardDraft, fieldId: String): EditResult {
        if (!SheetFields.known(fieldId)) {
            return EditResult.Refused(CODE_UNKNOWN_FIELD, "字段 $fieldId 不在十类表里（越界即拒）")
        }
        val field = SheetFields.field(fieldId)
        val old = draft.sheet.of(field.group)
        val deleted = draft.deleted + fieldId
        if (fieldId !in old.values) {
            // 草稿里本来就没这格：仍把删除意图记下（旧卡上若还留着，保存时要撤掉）。
            return EditResult.Applied(
                CardSheetBridge.draftOf(draft.sheet, draft.seed, draft.version, deleted = deleted),
            )
        }
        val values = LinkedHashMap(old.values)
        values.remove(fieldId)
        val next = if (values.isEmpty() && old.zoneColors.isEmpty()) {
            SheetClass.absent(field.group)
        } else {
            SheetClass(field.group, SheetClassState.SET, values, old.reason, old.zoneColors)
        }
        val sheet = withClass(draft.sheet, field.group, next)
        return EditResult.Applied(CardSheetBridge.draftOf(sheet, draft.seed, draft.version, deleted = deleted))
    }

    /** 单格值校验：不合格返回理由，合格返回 null。三档各走一臂，避免单函数圈复杂度顶墙。 */
    private fun badValue(field: SheetField, value: String): String? {        if (value.isEmpty()) return "字段 ${field.id} 给了空串（要么给值，要么 absent）"
        return when (field.kind) {
            SheetFieldKind.CLOSED -> badClosed(field, value)
            SheetFieldKind.NUMBER -> badNumber(field, value)
            SheetFieldKind.TEXT -> badText(field, value)
            // 分区色值须按区给对象（hex／source／asOf），单串改一格表达不了；结构化写入口不在这一层。
            SheetFieldKind.ZONE_COLORS ->
                "字段 ${field.id}（${field.cn}）须按区给色值（hex／source／asOf），不给单串「$value」"
        }
    }

    private fun badClosed(field: SheetField, value: String): String? = when {
        !field.hasClosedSet ->
            "字段 ${field.id}（${field.cn}）仓内无既有闭集，只许 absent"
        !field.accepts(value) ->
            "字段 ${field.id}（${field.cn}）不收表外值「$value」：闭集 ${field.words().joinToString("／")}"
        else -> null
    }

    private fun badNumber(field: SheetField, value: String): String? {
        val d = value.toDoubleOrNull()
        if (d != null && d.isFinite() && d > 0.0) return null
        return "字段 ${field.id}（${field.cn}）须为正的有限数值，实为「$value」"
    }

    private fun badText(field: SheetField, value: String): String? = when {
        value.length > TEXT_MAX -> "字段 ${field.id} 文本超长（>$TEXT_MAX）"
        value.any { it.isISOControl() } -> "字段 ${field.id} 文本含控制字符"
        else -> null
    }

    /** 换掉一类，其余九类原样——十类具名属性，只能一槽一槽换。 */
    private fun withClass(sheet: CharacterSheet, group: SheetGroup, cls: SheetClass): CharacterSheet =
        when (group) {
            SheetGroup.IDENTITY -> sheet.copy(identity = cls)
            SheetGroup.FACE_HEAD -> sheet.copy(faceHead = cls)
            SheetGroup.SKIN_SURFACE -> sheet.copy(skinSurface = cls)
            SheetGroup.BODY -> sheet.copy(body = cls)
            SheetGroup.BODY_CLOSURE -> sheet.copy(bodyClosure = cls)
            SheetGroup.GENITAL -> sheet.copy(genital = cls)
            SheetGroup.BODY_HAIR -> sheet.copy(bodyHair = cls)
            SheetGroup.CLOTHING -> sheet.copy(clothing = cls)
            SheetGroup.VOICE -> sheet.copy(voice = cls)
            SheetGroup.HABITS -> sheet.copy(habits = cls)
        }
}
