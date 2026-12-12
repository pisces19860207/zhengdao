// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 生成结果映射（补的是 1202 与 1207 之间那一段空白）。
//
// 原来的缺口：1202 的 CardProposal 用 747 的字段 id（body.frame／body.muscle／body.fat），
// 1207 的卡用十类别名（frame／muscle／fat），中间既没有映射表也没有转写函数——
// 生成器的产出根本进不了卡。本文件只做这一件事：一张**显式**的 id 映射表 ＋ 一次转写。
//
// 两条纪律：
//   ① 只搬值，不造值：卡上出现的每一格都逐字来自 CardProposal 或用户输入，没有默认档；
//   ② 搬不了的格子必须**显式**列进 absent（不是「忘了」），
//      这是 R4 的正面——absent = 全部字段 − mapped，由映射表算出来，不由人手写。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.state.cardgen.CardProposal
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SHEET_SCHEMA
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetMeta

/**
 * 生成器字段 id → 卡字段 id 的唯一映射表。
 *
 * 左边是 1202／747 的 `Axis.fieldId`，右边是 1207 的卡字段 id。
 * 只放 `CardProposal` 真能产出的三轴——多放一格就等于替生成器许愿。
 */
internal val GEN_TO_SHEET_FIELD: Map<String, String> = linkedMapOf(
    "body.frame" to "frame",
    "body.muscle" to "muscle",
    "body.fat" to "fat",
)

/**
 * 第一千三百二十二批 · 录入落点（R2 的源码靶心）：三数值（含**体重**）＋ **13 区色值**。
 *
 * 生成器（1202）只产三轴与活动习惯，不产体重、也不产分区色值——这两类只能由用户在向导里填。
 * [BODY_INPUT_FIELD_IDS] 点名体重落在 `body` 数值类；[ZONE_COLOR_FIELD_ID] 点名 13 区走
 * `skinSurface.zoneColors` 结构化格（不是 values 里的一条单串）。缺格仍由 [draftOf] 算进 absent，
 * **不补默认**：源表里没有这几个值时，草稿里它们就不在 mapped，装配层据此走「卡无身材数值／无肤色数据」。
 */
internal val BODY_INPUT_FIELD_IDS: List<String> = listOf("heightCm", "weightKg", "bodyFatPct")
internal const val ZONE_COLOR_FIELD_ID: String = "zoneColors"

internal object CardSheetBridge {

    /**
     * 一张提议卡 → 一张草稿。
     *
     * 落点只有两处：
     *   · `bodyClosure` ← 三轴（`CardProposal.values`，档名逐字来自 747，本包不认档名只搬字符串）；
     *   · `habits.activity` ← `CardProposal.habit.label`（1202 的 Habit 三档，与卡闭集同源）。
     * 其余八类一字不写，全部进 absent。
     *
     * [asOf] 只进卡头（`meta.asOf`），不进任何格——日期是「这份卡什么时候写的」，不是设定值。
     */
    fun fromProposal(
        proposal: CardProposal,
        work: String,
        roleId: String,
        asOf: String,
    ): CardDraft {
        val values = linkedMapOf<String, List<String>>()
        proposal.values.forEach { (genId, words) ->
            val sheetId = GEN_TO_SHEET_FIELD[genId]
                ?: throw IllegalArgumentException("生成器字段 $genId 不在映射表里（不许悄悄丢掉一轴）")
            require(words.size == 1) { "生成器字段 $genId 须单值，实为 $words" }
            values[sheetId] = words
        }
        require(values.size == GEN_TO_SHEET_FIELD.size) {
            "三轴须齐：实为 ${values.keys}（缺轴即不许落卡，免得存半具身子）"
        }

        val sheet = CharacterSheet(
            schema = SHEET_SCHEMA,
            work = work,
            roleId = roleId,
            meta = SheetMeta(asOf = asOf, revision = 0),
            identity = SheetClass.absent(SheetGroup.IDENTITY),
            faceHead = SheetClass.absent(SheetGroup.FACE_HEAD),
            skinSurface = SheetClass.absent(SheetGroup.SKIN_SURFACE),
            body = SheetClass.absent(SheetGroup.BODY),
            bodyClosure = SheetClass.set(SheetGroup.BODY_CLOSURE, values),
            genital = SheetClass.absent(SheetGroup.GENITAL),
            bodyHair = SheetClass.absent(SheetGroup.BODY_HAIR),
            clothing = SheetClass.absent(SheetGroup.CLOTHING),
            voice = SheetClass.absent(SheetGroup.VOICE),
            habits = SheetClass.set(SheetGroup.HABITS, linkedMapOf("activity" to listOf(proposal.habit.label))),
        )
        return draftOf(sheet, proposal.seed, proposal.version)
    }

    /**
     * 由卡本体反算两份集合：mapped＝真带值的格；absent＝全部 − mapped。
     *
     * 为什么不让人手写 absent：手写就能漏。这里 absent 是**算**出来的，
     * 「漏标」在结构上不可能；能出错的只剩「映射表把某格说成没人读」，
     * 那一半由 [CardLoopChecks.r1Evidence] 用源码证据咬。
     */
    fun draftOf(
        sheet: CharacterSheet,
        seed: Long? = null,
        version: String = "",
        deleted: Set<String> = emptySet(),
    ): CardDraft {
        // 1260：分区色值也是「填了的格」——它在结构化槽里，不在 values 里，漏算就会把
        // 明明带值的 zoneColors 标成 absent（分流判据会红）。
        val mapped = sheet.groups.values.flatMap { cls ->
            cls.values.keys + if (cls.zoneColors.isNotEmpty()) listOf("zoneColors") else emptyList()
        }
        val all = SheetFields.ALL.map { it.id }
        val unknown = mapped - all.toSet()
        require(unknown.isEmpty()) { "卡上出现十类表外的字段：$unknown" }
        // 1302：显式删掉的格不在 values 里，按缺席算；删除意图单独随 [deleted] 带出去。
        return CardDraft(
            sheet = sheet,
            mapped = mapped.toSet(),
            absent = all.toSet() - mapped.toSet(),
            seed = seed,
            version = version,
            deleted = deleted,
        )
    }
}
