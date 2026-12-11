// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 角色卡 UI 链的唯一逻辑门面。
//
// 病根：1250 的 CardSheetSave.save／CardSheetBridge.fromProposal／CardSheetEdit.set
// 调用点全在 CardLoopFlowTest 等测试里——能力在，用户在 App 里够不着。
// 本文件把这三件既有的纯函数串成八步链供 UI 调用，**不重写任何一环**：
//   ① 选作品（1249，UI 已给 work）→ ② 男主 roleId（UI 给）
//   ③ 生成提案（1202 CardGenerator，显式 GRANTED）＋ seed 预览（CardProposal.line）
//   ④ 逐字段编辑（1250 CardSheetEdit.set；字段/档位由 SheetFields 现取）
//   ⑤ 用户确认（Grant.CONFIRMED，UI 点过才给）
//   ⑥ 保存（1250 CardSheetSave.save，本仓唯一写卡口）
//   ⑦ 冻结（回执 writer=user/mode=manual/seed/asOf → 卡头逐字）
//   ⑧ 重开一致（1250 CardLoopVerify.reloaded＋snapshot，两次新 File 实例）
//
// 三条硬口径：
//   ① AI 不直接写卡 —— [save] 的第一件事就是核 [Grant]；NONE 直接返回 refused，
//      **根本不调用 CardSheetSave.save**（源码门禁另咬「save 前置确认态」）。
//   ② UI 不自己算 —— 档位/形态只来自世界模型：[editItems] 的档名取 SheetFields.field().words()，
//      生效与否取 SheetConsumerTable.cell().route == READ；本文件不写死任何档名字面。
//   ③ 无读者字段显式 —— [editItems] 给每个可编辑格标注 effective，UI 据此标「暂不生效」。
//
// 结构纪律：全 internal；不出现卡对象字面（1250 R1 读表面只许一处）、
// 不出现 loadSheet（读卡单门面）、不出现任何写盘 API（写卡只许 CardSheetSave）。
// 读卡走 CardSheetPort（经 CardLoopVerify.reloaded），写卡走 CardSheetSave.save。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.state.cardgen.CardGenerator
import com.example.zhengdao.baopu.state.cardgen.CardProposal
import com.example.zhengdao.baopu.state.cardgen.GenAuthorization
import com.example.zhengdao.baopu.state.cardgen.GenOutcome
import com.example.zhengdao.baopu.state.cardgen.GENERATOR_VERSION
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.CardLoopVerify
import com.example.zhengdao.baopu.state.cardloop.CardSheetBridge
import com.example.zhengdao.baopu.state.cardloop.CardSheetEdit
import com.example.zhengdao.baopu.state.cardloop.CardSheetSave
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.cardloop.SaveGrant
import com.example.zhengdao.baopu.state.cardloop.SaveReceipt
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardloop.SheetConsumerTable
import java.io.File

internal object CardSetupFlow {

    const val CODE_NO_CONFIRM = "SETUP-NO-CONFIRM"
    const val CODE_GEN_REFUSED = "SETUP-GEN-REFUSED"
    const val CODE_EDIT_REFUSED = "SETUP-EDIT-REFUSED"
    const val CODE_SAVE_REFUSED = "SETUP-SAVE-REFUSED"
    const val CODE_RELOAD_MISSING = "SETUP-RELOAD-MISSING"
    const val CODE_RELOAD_DIFF = "SETUP-RELOAD-DIFF"

    /** UI 可编辑的三格：身高（数值）／体脂率（数值）／活动习惯（闭集）——先只做这三项（边界）。 */
    val EDIT_FIELD_IDS: List<String> = listOf("heightCm", "bodyFatPct", "activity")

    /**
     * 1320 · 第 8 步摘要显示哪几格：三数值＋四习惯格。
     * 吸烟／饮酒／作息档是 1266 判「暂不读」的格（无闭集、无读者），摘要照样列出、缺值显示
     * [VALUE_MISSING]，并标「暂不生效」——显示它们不是让用户去填（编辑闸照旧拒 ABSENT 格）。
     */
    val SUMMARY_FIELD_IDS: List<String> =
        listOf("heightCm", "weightKg", "bodyFatPct", "activity", "smoking", "drinking", "schedule")

    /** 1320 · 卡头四件的显示名（rev／seed／谁写的／哪天）；值由 1250 从卡头取，不补默认。 */
    private val META_ROWS: List<Pair<String, String>> = listOf(
        "revision" to "第几版",
        "seed" to "seed",
        "writer" to "谁写的",
        "asOf" to "哪天",
    )

    /**
     * ③ 生成提案预览。seed 逐字进 proposal.line()（1202 的既有快照），UI 显示这一行即可，
     * 不另造 seed 显示逻辑。生成同样要显式授权（1202 的第一道闸）。
     */
    fun propose(seed: Long, work: String, roleId: String, asOf: String): ProposalView {
        val outcome = CardGenerator.generate(seed, GENERATOR_VERSION, "farmer", listOf("jieshi"), GenAuthorization.GRANTED)
        val proposal = when (outcome) {
            is GenOutcome.Single -> outcome.proposal
            is GenOutcome.TwoOptions -> outcome.occupationLed // 冲突两案取职业案；人可在 UI 换（本单最小）
            else -> return ProposalView.Refused(CODE_GEN_REFUSED, "生成器未产出单卡：$outcome")
        }
        val draft = CardSheetBridge.fromProposal(proposal, work, roleId, asOf)
        return ProposalView.Ready(proposal, draft, proposal.line())
    }

    /**
     * ④ 编辑项清单：档位与生效性都现取世界模型，UI 不写死。
     * 数值格 options 为空（UI 给输入框），闭集格 options 为词表（UI 给下拉/单选）。
     *
     * 三格可编辑；另把生成器产出的三轴（frame/muscle/fat）列为**只读**项。
     * 注意两件事各取各的真源，别混：**editable**（能不能改）由本文件按 [EDIT_FIELD_IDS] 决定；
     * **effective**（有没有读者）由 [SheetConsumerTable.cell] 的 route 现取。
     * 1269 起三轴在映射表里已从 UNWIRED 改 READ ⇒ effective=true（生效），只读≠不生效；
     * 现在仍标「暂不生效」的只剩 activity（HABIT 列未接）。
     */
    fun editItems(draft: CardDraft): List<EditItem> {
        val editable = EDIT_FIELD_IDS.map { id -> itemOf(draft, id, editable = true) }
        val readOnly = GEN_AXIS_IDS
            .filter { id -> id in draft.mapped }
            .map { id -> itemOf(draft, id, editable = false) }
        return editable + readOnly
    }

    /** 生成器产出的三轴：UI 里只读展示（不可编辑）。1269 起它们已有读者（route=READ）。 */
    val GEN_AXIS_IDS: List<String> = listOf("frame", "muscle", "fat")

    private fun itemOf(draft: CardDraft, id: String, editable: Boolean): EditItem {
        val f = SheetFields.field(id)
        return EditItem(
            fieldId = id,
            cn = f.cn,
            // 生效与否取路由 READ，而不是 fillable：UNWIRED 能存卡但 660 不读 ⇒ 暂不生效。
            effective = SheetConsumerTable.cell(id).route == com.example.zhengdao.baopu.state.cardloop.FieldRoute.READ,
            options = f.words(),
            current = draft.sheet.of(f.group).of(id).firstOrNull(),
            editable = editable,
        )
    }

    /** ④ 改一格：转调 1250 的 CardSheetEdit.set，不自己改卡。 */
    fun edit(draft: CardDraft, fieldId: String, value: String): EditResult =
        CardSheetEdit.set(draft, fieldId, value)

    /**
     * ⑥＋⑦ 保存并冻结。第一道闸就是确认态：未确认 ⇒ 不调 save，卡一个字节都不写。
     * 确认后回执固定 user/manual（1201 白名单第一条），seed/asOf 进卡头，冻结可见。
     */
    fun save(root: File, draft: CardDraft, grant: Grant, asOf: String, seed: Long?): SaveOutcome {
        if (grant != Grant.CONFIRMED) {
            return SaveOutcome.Refused(CODE_NO_CONFIRM, "用户未点「确认写入」——AI 对角色卡零写权，不落盘")
        }
        val receipt = SaveReceipt("user", "manual", asOf, seed)
        return when (val w = CardSheetSave.save(root, draft, SaveGrant.USER_CONFIRMED, receipt)) {
            is SaveResult.Written -> SaveOutcome.Written(w.rel, w.revision, w.source)
            is SaveResult.Refused -> SaveOutcome.Refused(CODE_SAVE_REFUSED, "${w.code}: ${w.why}")
        }
    }

    /**
     * ⑧ 重开后一致：两次各自 new File（不复用对象），各取快照，逐字比。
     * 1320：两次读回后再各算一张**卡值摘要**（值来自磁盘），摘要也逐项比——
     * 「同 seed、同 rev」不是看内存草稿，是看两次从卡文件读回来的同一份值。
     * 返回两次读数与摘要供 UI 显示、报告贴。
     */
    fun reloadTwice(rootPath: String, work: String, roleId: String): ReloadOutcome {
        val rel = com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate.cardRelPath(work, roleId)
        val first = CardLoopVerify.reloaded(File(rootPath), work, roleId)
            ?: return ReloadOutcome.Refused(CODE_RELOAD_MISSING, "第一次重开读不回卡")
        val snap1 = CardLoopVerify.snapshot(first)
        val second = CardLoopVerify.reloaded(File(rootPath), work, roleId)
            ?: return ReloadOutcome.Refused(CODE_RELOAD_MISSING, "第二次重开读不回卡")
        val snap2 = CardLoopVerify.snapshot(second)
        if (snap1 != snap2) {
            return ReloadOutcome.Refused(CODE_RELOAD_DIFF, "两次重开快照不同：$snap1 ≠ $snap2")
        }
        val summary1 = summaryOf(rel, CardLoopVerify.values(first), CardLoopVerify.metaParts(first))
        val summary2 = summaryOf(rel, CardLoopVerify.values(second), CardLoopVerify.metaParts(second))
        if (summary1.rows != summary2.rows || summary1.frozen != summary2.frozen) {
            return ReloadOutcome.Refused(
                CODE_RELOAD_DIFF,
                "两次读回的卡值不同：${summary1.line()} ≠ ${summary2.line()}",
            )
        }
        return ReloadOutcome.Same(snap1, snap2, CardLoopVerify.frozenLine(second), summary2)
    }

    /**
     * 1320 · 卡值摘要：**只吃读盘取回的原料**（[values]／[meta] 来自
     * [CardLoopVerify.values]／[CardLoopVerify.metaParts]，即 [CardLoopVerify.reloaded] 的卡），
     * 中文名取 SheetFields、生效性取字段路由（READ 才算生效）。UI 一个值都不自己算，
     * 缺值一律 [VALUE_MISSING]、不补「正常／默认」。
     */
    fun summaryOf(rel: String, values: Map<String, String>, meta: Map<String, String?>): CardValueSummary {
        val rows = SUMMARY_FIELD_IDS.map { id ->
            val f = SheetFields.field(id)
            CardValueRow(
                fieldId = id,
                cn = f.cn,
                value = values[id]?.takeIf { it.isNotBlank() } ?: VALUE_MISSING,
                effective = SheetConsumerTable.cell(id).route ==
                    com.example.zhengdao.baopu.state.cardloop.FieldRoute.READ,
            )
        }
        val frozen = META_ROWS.map { (key, cn) ->
            CardValueRow(
                fieldId = null,
                cn = cn,
                value = meta[key]?.takeIf { it.isNotBlank() } ?: VALUE_MISSING,
                effective = null,
            )
        }
        return CardValueSummary(rel, rows, frozen, VALUE_SOURCE_DISK)
    }

    /** 身子状态与降级原因：UI 不自己算，一律问 660 装配层。 */
    fun bodyStatus(root: File, work: String, roleId: String): BodyStatus {
        val feed = CalibrationBodySource.feed(root, work, roleId)
        return BodyStatus(
            hasState = feed.state != null,
            degrade = CalibrationBodySource.degradeReason(root, work, roleId),
        )
    }
}

/** ③ 提案预览三态。 */
internal sealed interface ProposalView {
    data class Ready(
        val proposal: CardProposal,
        val draft: CardDraft,
        /** 给 UI 显示的那一行，seed 在里面。 */
        val previewLine: String,
    ) : ProposalView

    data class Refused(val code: String, val why: String) : ProposalView
}

/** ⑥⑦ 保存结果。 */
internal sealed interface SaveOutcome {
    data class Written(val rel: String, val revision: Int, val source: String) : SaveOutcome
    data class Refused(val code: String, val why: String) : SaveOutcome
}

/** ⑧ 重载结果（1320：带一张从磁盘读回的卡值摘要）。 */
internal sealed interface ReloadOutcome {
    data class Same(
        val first: String,
        val second: String,
        val frozen: String,
        /** 1320 · 卡值摘要：来源标 card:disk，UI 只渲染、不算值。 */
        val summary: CardValueSummary,
    ) : ReloadOutcome

    data class Refused(val code: String, val why: String) : ReloadOutcome
}

/** 身子状态（不把卡对象暴露给 UI）。 */
internal data class BodyStatus(val hasState: Boolean, val degrade: String)
