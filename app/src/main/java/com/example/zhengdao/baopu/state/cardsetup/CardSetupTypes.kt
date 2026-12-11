// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 角色卡 UI 链的**逻辑层类型**（不是 UI 本身）。
//
// 病根（已核）：1250 的 CardSheetSave／CardSheetBridge／CardSheetEdit 调用点全在
// CardLoopFlowTest 等测试里，用户在 App 里生成／编辑／保存不了角色卡。本包把那三条
// 既有纯函数串成一条可被 UI 调用的链，并补上 1260 的 state=null 降级说明。
//
// 三条硬口径的类型落点：
//   ① AI 不直接写卡 —— [Grant] 只有 CONFIRMED 一种能走到 save；UI 未确认时传 NONE，
//      save 前置会被 CardSheetSave 的 SAVE-NO-GRANT 挡住（源码断言另判）。
//   ② UI 不自己算 —— 档位清单只从 SheetFields／AXIS_WORDS 取（本包只做转发，不写档名字面）；
//      身子状态只从 CalibrationBodySource.feed 取。
//   ③ 无读者字段显式 —— [EditItem.effective] 由 SheetConsumerTable.cell(...).route == READ 决定，
//      UI 据它标「暂不生效」，不是 UI 自己判谁生效。
//
// 结构纪律：本包所有顶层声明 internal ⇒ 公开面零变化（硬规七）；不出现卡对象
// 字面（1250 的 R1 读表面只许 CalibrationBodySource 一处）；不出现 loadSheet（读卡单门面）；
// 不出现写盘 API（写卡只许 CardSheetSave）。
package com.example.zhengdao.baopu.state.cardsetup

/** 本单口径来源标识（与邻单同格式）。 */
internal const val SETUP_SOURCE: String = "派工单-第一千二百六十八批-角色卡UI链"

/** 口径成形日。 */
internal const val SETUP_AS_OF: String = "2026-12-09"

/**
 * 八步链的当前位置。UI 每一步都有对应页面／对话框（R1 的落点在 CardSetupScreen）。
 * [id] 稳定，判据按 id 数步骤，不按显示文案。
 */
internal enum class SetupStep(val id: String, val cn: String) {
    PICK_WORK("01", "选作品"),
    PICK_ROLE("02", "新建或选中男主"),
    GENERATE("03", "生成提案预览"),
    EDIT("04", "逐字段编辑"),
    CONFIRM("05", "用户确认"),
    SAVE("06", "保存"),
    FREEZE("07", "标记已冻结"),
    RELOAD("08", "重开后一致"),
    ;

    companion object {
        val ALL: List<SetupStep> = entries.toList()
    }
}

/** 保存授权：UI 只有点了「确认写入」才给 CONFIRMED，否则永远是 NONE。 */
internal enum class Grant { NONE, CONFIRMED }

/**
 * 一个可编辑字段项。[effective] 由世界模型的字段路由给出：false＝这一格没人读，
 * UI 必须标「暂不生效」；[options] 是闭集档名（来自 SheetFields.field(id).words()），
 * 数值格为空（由用户填数，UI 不编默认值）。
 */
internal data class EditItem(
    val fieldId: String,
    val cn: String,
    /** 这一格当前有没有真正进 660：route==READ 才算生效；UNWIRED/ABSENT 标「暂不生效」。 */
    val effective: Boolean,
    val options: List<String>,
    val current: String?,
    /** 可编辑＝本单开放的三项；提案三轴只读展示（不可改，但 1269 起已有读者 ⇒ 生效）。 */
    val editable: Boolean = true,
) {
    init {
        require(fieldId.isNotBlank() && cn.isNotBlank()) { "编辑项缺 id 或中文名" }
    }
}

/** 一条流程回执：每一步都留下可贴进报告的读数行。 */
internal data class SetupTrace(val step: SetupStep, val line: String)

/**
 * 1320 · 卡值摘要的一行。
 *
 * [cn] 是 SheetFields 的字段中文名（世界模型给的，UI 不写死）；[value] 是卡里原样的值，
 * **缺值一律 [VALUE_MISSING]**——不许「正常／默认」这种拿话术补空缺；
 * [effective] 是字段路由的投影：false＝660 读不到，UI 必须标「暂不生效」；
 * null＝卡头项（rev／seed／谁写的／哪天），不适用「生效」这一说法。
 */
internal data class CardValueRow(
    val fieldId: String?,
    val cn: String,
    val value: String,
    val effective: Boolean?,
) {
    init {
        require(cn.isNotBlank()) { "摘要行缺中文名" }
        require(value.isNotBlank()) { "摘要行的值不许空——缺值写 $VALUE_MISSING" }
    }

    /** 这一行给 UI 的显示文案（值原样，不换算）。 */
    fun line(): String = "$cn：$value"
}

/**
 * 1320 · 卡值摘要。**全部值来自一次磁盘读回**：[source] 逐字标来源，R5／F2 咬它
 * （把来源改成草稿即红——摘要不是拿内存 draft 拼出来的）。
 * [rows] 是卡值（≥5 项才判过），[frozen] 是卡头冻结标记（rev／seed／谁写的／哪天）。
 */
internal data class CardValueSummary(
    val rel: String,
    val rows: List<CardValueRow>,
    val frozen: List<CardValueRow>,
    val source: String,
) {
    /** 一行读数：报告与测试共用（「暂不生效」在行内显式标出）。 */
    fun line(): String = buildString {
        append("卡值 ").append(rel).append("｜来源=").append(source).append("｜")
        append(rows.joinToString("｜") { it.line() + if (it.effective == false) "（$VALUE_NO_EFFECT）" else "" })
        append("｜")
        append(frozen.joinToString("｜") { it.line() })
    }
}

/** 缺值的唯一写法（R3／F3：不许「正常／默认」）。 */
internal const val VALUE_MISSING: String = "—"

/** 无读者格的唯一标签（R4：与 UI 字符串逐字同源）。 */
internal const val VALUE_NO_EFFECT: String = "暂不生效"

/** 摘要来源：从磁盘读回。只有这个值能过 R5（草稿即红）。 */
internal const val VALUE_SOURCE_DISK: String = "card:disk"

/** state=null 的降级说明：三件必须同时有（R6／F4）。 */
internal data class NullStateExplain(
    /** 卡上已经填了色值的 zoneId。 */
    val presentZones: List<String>,
    /** 缺色值的 zoneId（来自 13 区真源 − 卡上已填，按真源序）。 */
    val missingZoneIds: List<String>,
    /** 点名中文名后的缺失区，如「龟头冠/系带」。 */
    val missingCn: List<String>,
    /** 「卡＝设定，身子＝660，两道门」这一句。 */
    val twoGates: String,
    /** 下一步：补齐色值，或不填按「无肤色数据」走。 */
    val nextStep: String,
) {
    /** 一行读数：R6 与 F4 都咬这行的形态。 */
    fun line(): String = buildString {
        append("state=null 缺区=").append(missingCn.joinToString("/"))
        append("｜").append(twoGates)
        append("｜").append(nextStep)
    }

    init {
        require(missingZoneIds.size == missingCn.size) { "缺失区 id 与中文名须一一对应" }
    }
}
