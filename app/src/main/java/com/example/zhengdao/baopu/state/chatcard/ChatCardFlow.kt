// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 对话补卡的唯一门面：捕获 → 绑定 → 三态 → 落卡／记账 → 轻提示。
//
// 一轮对话只调一个 [onUtterance]：
//   ① 先过上下文门（没作品／没角色 ⇒ 直接回「先选」，磁盘一个字节都不碰）；
//   ② 抽取可稳定的事实；
//   ③ 逐条与卡／账本比三态：
//        卡空     ⇒ 弱签落卡（值先有出处，再写卡）；
//        一致     ⇒ 零写入（不重复、不留痕）；
//        冲突     ⇒ 只记「待核」，**不覆盖**卡；
//        红线     ⇒ 强签：只留待确认，绝不自动落；
//   ④ 落完给一行轻提示（可撤回），不提问、不弹卡。
//
// 写卡只走 1250 的唯一写路；本文件不碰任何写盘 API。读卡只走装配层门面。
// 这样既没有第二个写口，也不必在本包引卡对象类型（1250 的读表面门禁照旧只一处）。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.CardSheetBridge
import com.example.zhengdao.baopu.state.cardloop.CardSheetEdit
import com.example.zhengdao.baopu.state.cardloop.CardSheetSave
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.cardloop.SaveGrant
import com.example.zhengdao.baopu.state.cardloop.SaveReceipt
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardsheet.CardSheetLoad
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import java.io.File
import java.security.MessageDigest

internal object ChatCardFlow {

    const val CODE_CARD_INVALID = "CHAT-CARD-INVALID"
    const val CODE_LEDGER_BAD = "CHAT-LEDGER-BAD"
    const val CODE_SAVE_FAILED = "CHAT-SAVE-FAILED"
    const val CODE_NO_BATCH = "CHAT-NO-BATCH"
    const val CODE_NO_PENDING = "CHAT-NO-PENDING"

    /**
     * 一轮对话。返回的 [ChatTurn.hint] 由对话层原样显示一行；本函数不产生任何提问。
     *
     * [turnId] 由对话层给（消息 id 或轮次 id），同一次对话的多句用同一个；撤回按
     * `turnId@asOf` 成批撤。
     */
    fun onUtterance(
        root: File,
        ctx: ChatContext,
        text: String,
        asOf: String,
        turnId: String,
    ): ChatTurn {
        ChatCardGate.refusal(ctx)?.let {
            return ChatTurn.Refused(ChatCardGate.codeOf(ctx), it)
        }
        val work = ChatCardGate.workOf(ctx)!!
        val role = ChatCardGate.roleOf(ctx)!!
        val facts = ChatCardCapture.extract(text)
        if (facts.isEmpty()) return ChatTurn.Nothing(null)

        val base = baseDraft(root, work, role)
            ?: return ChatTurn.Refused(CODE_CARD_INVALID, "已有卡不合格，先把卡修好再补（这次一句都没落）")
        val ledger0 = when (val l = ChatCardLedger.load(root, work, role)) {
            is LedgerLoad.Ok -> l.ledger
            is LedgerLoad.Missing -> ChatLedger(work, role)
            is LedgerLoad.Bad -> return ChatTurn.Refused(CODE_LEDGER_BAD, l.why)
        }

        // 1325 幂等：同一句（同一作品／角色／同一天）重复发送，账本里已经有指纹 ⇒ 整轮不写。
        // 放在三态之前：pending 分支本来不查账本，不短路就会重复记「待核」。
        val dedupe = dedupeKeyOf(role, text, asOf)
        if (ledger0.entries.any { it.dedupeKey.isNotBlank() && it.dedupeKey == dedupe }) {
            return ChatTurn.Nothing(null)
        }

        val batchId = "$turnId@$asOf"
        val plan = Plan(base)
        facts.forEach { classify(it, plan, ledger0, batchId, turnId, asOf) }
        applyCardFacts(plan, batchId, turnId, asOf)
        plan.applied.indices.forEach { i -> plan.applied[i] = plan.applied[i].copy(dedupeKey = dedupe) }
        plan.pending.indices.forEach { i -> plan.pending[i] = plan.pending[i].copy(dedupeKey = dedupe) }
        if (plan.applied.size + plan.pending.size == 0) return ChatTurn.Nothing(null) // 一致：真零写

        val persisted = persist(root, work, role, plan, ledger0, asOf)
        if (persisted is Persist.Failed) return ChatTurn.Refused(CODE_SAVE_FAILED, persisted.why)

        return ChatTurn.Done(
            batchId = batchId,
            hint = hintOf(plan.applied, plan.pending),
            applied = plan.applied,
            pending = plan.pending,
            cardRel = (persisted as Persist.Ok).cardRel,
            revision = persisted.revision,
            ledgerRel = ChatCardLedger.rel(work, role),
        )
    }

    /** 一轮里的中间态：草稿、待落卡的格、已记账条目、待核条目。 */
    private class Plan(val start: CardDraft) {
        var draft: CardDraft = start
        val cardFacts: MutableList<ChatFact> = ArrayList()
        val applied: MutableList<ChatEntry> = ArrayList()
        val pending: MutableList<ChatEntry> = ArrayList()
    }

    private sealed interface Persist {
        data class Ok(val cardRel: String?, val revision: Int?) : Persist

        data class Failed(val why: String) : Persist
    }

    /** 单条事实的三态。Card 空 ⇒ 待落卡；Ledger 空 ⇒ 已记；两处一致 ⇒ 什么都不做；冲突 ⇒ 待核。 */
    private fun classify(
        fact: ChatFact,
        plan: Plan,
        ledger: ChatLedger,
        batchId: String,
        turnId: String,
        asOf: String,
    ) {
        val source = sourceOf(fact.quote)
        if (fact.sign == FactSign.STRONG) {
            plan.pending += entry(
                fact, batchId, turnId, FactTier.LEDGER, ChatEntryStatus.PENDING, source, asOf,
                requiresConfirm = true, note = fact.note.ifBlank { "红线字段：须作者确认" },
            )
            return
        }
        if (ChatCardGate.tierOf(fact) == FactTier.CARD) {
            val id = fact.fieldId!!
            val current = currentValue(plan.draft, id)
            when {
                current == null -> plan.cardFacts += fact
                ChatCardValues.same(current, fact.value) -> Unit // 一致：零写入
                else -> plan.pending += entry(
                    fact, batchId, turnId, FactTier.CARD, ChatEntryStatus.PENDING, source, asOf,
                    otherValue = current, note = "冲突待核：不覆盖已定值",
                )
            }
            return
        }
        val prev = ledger.latest(fact.fieldId, fact.label)
        when {
            prev == null -> plan.applied += entry(
                fact, batchId, turnId, FactTier.LEDGER, ChatEntryStatus.APPLIED, source, asOf,
            )
            ChatCardValues.same(prev.value, fact.value) -> Unit // 一致：零写入
            else -> plan.pending += entry(
                fact, batchId, turnId, FactTier.LEDGER, ChatEntryStatus.PENDING, source, asOf,
                otherValue = prev.value, note = "与已记值冲突",
            )
        }
    }

    /** 卡空 ⇒ 弱签落卡（只改草稿，不写盘）。卡拒收的格退回账本，不硬塞。 */
    private fun applyCardFacts(plan: Plan, batchId: String, turnId: String, asOf: String) {
        for (fact in plan.cardFacts) {
            when (val r = CardSheetEdit.set(plan.draft, fact.fieldId!!, fact.value)) {
                is EditResult.Applied -> {
                    plan.draft = r.draft
                    plan.applied += entry(
                        fact, batchId, turnId, FactTier.CARD, ChatEntryStatus.PLANNED,
                        sourceOf(fact.quote), asOf, beforeValue = null,
                    )
                }
                is EditResult.Refused -> plan.pending += entry(
                    fact, batchId, turnId, FactTier.LEDGER, ChatEntryStatus.PENDING,
                    sourceOf(fact.quote), asOf, note = "卡拒收：${r.why}",
                )
            }
        }
    }

    /**
     * 落盘顺序：**先账本（planned）后卡**。任何一刻卡里出现的对话值，账本里都已经先有一条
     * 带出处的计划条；卡写失败就把账本回滚到本轮之前。
     */
    private fun persist(
        root: File,
        work: String,
        role: String,
        plan: Plan,
        before: ChatLedger,
        asOf: String,
    ): Persist {
        val cardApplied = plan.applied.filter { it.tier == FactTier.CARD }
        var revision: Int? = null
        var cardRel: String? = null
        if (cardApplied.isNotEmpty()) {
            val planned = ChatLedger(
                work, role,
                before.entries + plan.applied.map { it.copy(status = ChatEntryStatus.PLANNED) } + plan.pending,
            )
            if (!ChatCardLedger.save(root, planned)) return Persist.Failed("出处账本写不进去——卡没动，这句先不落")
            val receipt = SaveReceipt("user", "manual", asOf, null)
            when (val w = CardSheetSave.save(root, plan.draft, SaveGrant.USER_CONFIRMED, receipt)) {
                is SaveResult.Written -> {
                    revision = w.revision
                    cardRel = w.rel
                }
                is SaveResult.Refused -> {
                    ChatCardLedger.save(root, before) // 尽力回滚计划条；卡本身没被写
                    return Persist.Failed("${w.code}: ${w.why}")
                }
            }
        }
        val finalEntries = before.entries + plan.applied.map { it.copy(status = ChatEntryStatus.APPLIED) } + plan.pending
        if (!ChatCardLedger.save(root, ChatLedger(work, role, finalEntries))) {
            val why = if (revision != null) {
                "卡已落，账本最终回执没写进去（计划条仍在，可撤回）"
            } else {
                "账本写不进去——卡没动"
            }
            return Persist.Failed(why)
        }
        return Persist.Ok(cardRel, revision)
    }

    /**
     * 一键撤回：把这一批落卡的值撤回到对话前的值（空则回到 absent），账本整批标 undone。
     * 只撤「卡里现在仍是当初落下的那个值」的格——后来人自己改过的，不抢。
     */
    fun undo(root: File, ctx: ChatContext, batchId: String, asOf: String): ChatUndo {
        ChatCardGate.refusal(ctx)?.let { return ChatUndo.Refused(ChatCardGate.codeOf(ctx), it) }
        val work = ChatCardGate.workOf(ctx)!!
        val role = ChatCardGate.roleOf(ctx)!!
        val ledger = when (val l = ChatCardLedger.load(root, work, role)) {
            is LedgerLoad.Ok -> l.ledger
            is LedgerLoad.Missing -> return ChatUndo.Refused(CODE_NO_BATCH, "没有这批补卡")
            is LedgerLoad.Bad -> return ChatUndo.Refused(CODE_LEDGER_BAD, l.why)
        }
        val batch = ledger.ofBatch(batchId)
        if (batch.isEmpty()) return ChatUndo.Refused(CODE_NO_BATCH, "这批补卡已撤过或不存在")
        val base = baseDraft(root, work, role)
            ?: return ChatUndo.Refused(CODE_CARD_INVALID, "已有卡不合格，无法撤回")

        val plan = clearApplied(batch, base)
        if (plan.displays.isNotEmpty()) {
            val w = CardSheetSave.save(
                root, plan.draft, SaveGrant.USER_CONFIRMED, SaveReceipt("user", "manual", asOf, null),
            )
            if (w is SaveResult.Refused) {
                return ChatUndo.Refused(CODE_SAVE_FAILED, "撤回没写成：${w.code}: ${w.why}")
            }
        }
        if (!ChatCardLedger.save(root, markBatchUndone(ledger, batchId))) {
            return ChatUndo.Refused(CODE_SAVE_FAILED, "账本写不进去，撤回没记账")
        }
        val hint = if (plan.displays.isEmpty()) {
            "已撤回：账本 ${batch.size} 条（卡上无可撤值）"
        } else {
            "已撤回：" + plan.displays.joinToString(" · ")
        }
        return ChatUndo.Done(hint, plan.displays, batch.size)
    }

    /** 撤回的纯计算：逐条把仍是当初弱签落下的格清回去；后来改过的不动。 */
    private class ClearPlan(val draft: CardDraft, val displays: List<String>)

    private fun clearApplied(batch: List<ChatEntry>, start: CardDraft): ClearPlan {
        var draft = start
        val displays = ArrayList<String>()
        for (e in batch) {
            if (e.tier != FactTier.CARD) continue
            val id = e.fieldId ?: continue
            val now = currentValue(draft, id) ?: continue
            if (!ChatCardValues.same(now, e.value)) continue // 后来改过，不抢
            val r = if (e.beforeValue == null) {
                CardSheetEdit.clear(draft, id)
            } else {
                CardSheetEdit.set(draft, id, e.beforeValue)
            }
            if (r is EditResult.Applied) {
                draft = r.draft
                displays += e.display
            }
        }
        return ClearPlan(draft, displays)
    }

    /**
     * 强签：作者看过「待核」后确认或丢弃。确认冲突值才允许覆盖；
     * 红线条目确认后也只进账本（卡里没有对应的格）。
     */
    fun confirm(root: File, ctx: ChatContext, entryKey: String, asOf: String, accept: Boolean): ChatConfirm {
        ChatCardGate.refusal(ctx)?.let { return ChatConfirm.Refused(ChatCardGate.codeOf(ctx), it) }
        val work = ChatCardGate.workOf(ctx)!!
        val role = ChatCardGate.roleOf(ctx)!!
        val ledger = when (val l = ChatCardLedger.load(root, work, role)) {
            is LedgerLoad.Ok -> l.ledger
            is LedgerLoad.Missing -> return ChatConfirm.Refused(CODE_NO_PENDING, "没有这条待核")
            is LedgerLoad.Bad -> return ChatConfirm.Refused(CODE_LEDGER_BAD, l.why)
        }
        val entry = ledger.live().firstOrNull { it.key == entryKey && it.status == ChatEntryStatus.PENDING }
            ?: return ChatConfirm.Refused(CODE_NO_PENDING, "没有这条待核（或已处理）")
        if (!accept) return reject(root, work, role, ledger, entry)

        applyConfirmedCard(root, work, role, entry, asOf)?.let {
            return ChatConfirm.Refused(CODE_SAVE_FAILED, it)
        }
        if (!ChatCardLedger.save(root, markEntry(ledger, entry.key, ChatEntryStatus.CONFIRMED))) {
            return ChatConfirm.Refused(CODE_SAVE_FAILED, "账本写不进去")
        }
        val hint = if (entry.tier == FactTier.CARD) "已确认并落卡：${entry.display}" else "已确认：${entry.display}"
        return ChatConfirm.Done(hint, true, entry.copy(status = ChatEntryStatus.CONFIRMED))
    }

    private fun reject(
        root: File,
        work: String,
        role: String,
        ledger: ChatLedger,
        entry: ChatEntry,
    ): ChatConfirm {
        val updated = ChatLedger(
            work, role,
            ledger.entries.map { if (it.key == entry.key) it.copy(status = ChatEntryStatus.UNDONE) else it },
        )
        if (!ChatCardLedger.save(root, updated)) {
            return ChatConfirm.Refused(CODE_SAVE_FAILED, "账本写不进去")
        }
        return ChatConfirm.Done("已丢弃：${entry.display}", false, entry.copy(status = ChatEntryStatus.UNDONE))
    }

    /** 确认落卡：只有卡层冲突才写卡；红线（账本层）永远不写。返回 null＝成功。 */
    private fun applyConfirmedCard(
        root: File,
        work: String,
        role: String,
        entry: ChatEntry,
        asOf: String,
    ): String? {
        if (entry.tier != FactTier.CARD) return null
        val id = entry.fieldId ?: return "待核条目缺字段"
        val base = baseDraft(root, work, role) ?: return "已有卡不合格，无法确认落卡"
        val applied = CardSheetEdit.set(base, id, entry.value)
        if (applied is EditResult.Refused) return "卡拒收：${applied.why}"
        val receipt = SaveReceipt("user", "manual", asOf, null)
        val w = CardSheetSave.save(root, (applied as EditResult.Applied).draft, SaveGrant.USER_CONFIRMED, receipt)
        return if (w is SaveResult.Refused) "确认落卡失败：${w.code}: ${w.why}" else null
    }

    private fun markEntry(ledger: ChatLedger, key: String, status: ChatEntryStatus): ChatLedger =
        ChatLedger(ledger.work, ledger.roleId, ledger.entries.map {
            if (it.key == key) it.copy(status = status) else it
        })

    private fun markBatchUndone(ledger: ChatLedger, batchId: String): ChatLedger =
        ChatLedger(ledger.work, ledger.roleId, ledger.entries.map {
            if (it.batchId == batchId && it.status != ChatEntryStatus.UNDONE) {
                it.copy(status = ChatEntryStatus.UNDONE)
            } else {
                it
            }
        })

    // ── 第一千三百二十五批 · 未完成批次与恢复 ────────────────────────────

    /**
     * 幂等指纹：SHA-256 前 8 字节（16 位 hex），输入是 `roleId|asOf|原话(trim)`。
     * 同一句、同一角色、同一天 ⇒ 同一指纹；换一天重说是新的一句，不吞。
     */
    private fun dedupeKeyOf(role: String, text: String, asOf: String): String {
        val raw = "$role|$asOf|${text.trim()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(16) {
            digest.take(8).forEach { b -> append((b.toInt() and 0xff).toString(16).padStart(2, '0')) }
        }
    }

    /**
     * 启动识别：账本里还留着 planned 的批次，就是「卡可能已写、最终回执没落」的未完成批次。
     * 读不了账本时返回空表——不冒充「已完成」，也不覆盖坏账本；调用方另有诊断行可读。
     */
    fun unfinished(root: File, ctx: ChatContext): List<UnfinishedBatch> {
        val work = ChatCardGate.workOf(ctx) ?: return emptyList()
        val role = ChatCardGate.roleOf(ctx) ?: return emptyList()
        val ledger = when (val l = ChatCardLedger.load(root, work, role)) {
            is LedgerLoad.Ok -> l.ledger
            else -> return emptyList()
        }
        return ledger.entries
            .filter { it.status == ChatEntryStatus.PLANNED }
            .groupBy({ it.batchId }, { it.fieldId ?: it.label })
            .map { (batchId, fields) -> UnfinishedBatch(batchId, fields.size, fields.distinct()) }
    }

    /**
     * 恢复二选一。两条路都不碰 1272 的三态判定，只把卡／账本各自的中间态收口：
     *  · ADOPT_CARD       按卡为准：卡里的值已是真相，账本 planned 追认为 applied；
     *  · ROLLBACK_LEDGER  按账本回滚：卡上仍是当初计划值的格清回去，账本 planned 标 undone。
     */
    fun recover(
        root: File,
        ctx: ChatContext,
        batchId: String,
        asOf: String,
        choice: RecoveryChoice,
    ): ChatRecovery {
        ChatCardGate.refusal(ctx)?.let { return ChatRecovery.Refused(ChatCardGate.codeOf(ctx), it) }
        val work = ChatCardGate.workOf(ctx)!!
        val role = ChatCardGate.roleOf(ctx)!!
        val ledger = when (val l = ChatCardLedger.load(root, work, role)) {
            is LedgerLoad.Ok -> l.ledger
            is LedgerLoad.Missing -> return ChatRecovery.Refused(CODE_NO_BATCH, "没有这批补卡")
            is LedgerLoad.Bad -> return ChatRecovery.Refused(CODE_LEDGER_BAD, l.why)
        }
        val batch = ledger.entries.filter { it.batchId == batchId && it.status == ChatEntryStatus.PLANNED }
        if (batch.isEmpty()) {
            return ChatRecovery.Refused(CODE_NO_BATCH, "这批没有未完成的计划条（已处理或不存在）")
        }
        return when (choice) {
            RecoveryChoice.ADOPT_CARD -> adoptPlanned(root, work, role, ledger, batchId, batch.size)
            RecoveryChoice.ROLLBACK_LEDGER -> rollbackPlanned(root, work, role, ledger, batchId, batch, asOf)
        }
    }

    /** 按卡为准：只追认账本，卡一个字节不动。 */
    private fun adoptPlanned(
        root: File,
        work: String,
        role: String,
        ledger: ChatLedger,
        batchId: String,
        size: Int,
    ): ChatRecovery {
        val updated = ChatLedger(work, role, ledger.entries.map {
            if (it.batchId == batchId && it.status == ChatEntryStatus.PLANNED) {
                it.copy(status = ChatEntryStatus.APPLIED)
            } else {
                it
            }
        })
        if (!ChatCardLedger.save(root, updated)) {
            return ChatRecovery.Refused(CODE_SAVE_FAILED, "账本写不进去，没追认")
        }
        return ChatRecovery.Done("已按卡为准：$batchId 共 $size 条已追认", batchId, RecoveryChoice.ADOPT_CARD, size)
    }

    /** 按账本回滚：卡上仍是计划值的格清回去，账本 planned 标 undone。 */
    private fun rollbackPlanned(
        root: File,
        work: String,
        role: String,
        ledger: ChatLedger,
        batchId: String,
        batch: List<ChatEntry>,
        asOf: String,
    ): ChatRecovery {
        val base = baseDraft(root, work, role)
            ?: return ChatRecovery.Refused(CODE_CARD_INVALID, "卡不合格，无法回滚")
        val cleared = clearApplied(batch, base)
        if (cleared.displays.isNotEmpty()) {
            val w = CardSheetSave.save(
                root, cleared.draft, SaveGrant.USER_CONFIRMED, SaveReceipt("user", "manual", asOf, null),
            )
            if (w is SaveResult.Refused) {
                return ChatRecovery.Refused(CODE_SAVE_FAILED, "回滚没写成：${w.code}: ${w.why}")
            }
        }
        val updated = ChatLedger(work, role, ledger.entries.map {
            if (it.batchId == batchId && it.status == ChatEntryStatus.PLANNED) {
                it.copy(status = ChatEntryStatus.UNDONE)
            } else {
                it
            }
        })
        if (!ChatCardLedger.save(root, updated)) {
            return ChatRecovery.Refused(CODE_SAVE_FAILED, "账本写不进去，回滚没记账")
        }
        val detail = if (cleared.displays.isEmpty()) {
            "（卡上无可撤值）"
        } else {
            "（卡：${cleared.displays.joinToString(" · ")}）"
        }
        return ChatRecovery.Done(
            "已按账本回滚：$batchId 共 ${batch.size} 条已撤销$detail",
            batchId, RecoveryChoice.ROLLBACK_LEDGER, batch.size,
        )
    }


    /** 当前卡上的值（只给读数／跨章节判据用；读不到返回空表，不造默认值）。 */
    fun currentValues(root: File, ctx: ChatContext): Map<String, String> {
        val work = ChatCardGate.workOf(ctx) ?: return emptyMap()
        val role = ChatCardGate.roleOf(ctx) ?: return emptyMap()
        val loaded = CardSheetPort.load(root, work, role)
        if (loaded !is SheetLoadResult.Loaded) return emptyMap()
        val out = LinkedHashMap<String, String>()
        SheetFields.ALL.forEach { f ->
            loaded.sheet.of(f.group).of(f.id).firstOrNull()?.let { out[f.id] = it }
        }
        return out
    }

    /** 卡基线：有卡读卡；没卡用 1207 的空模板（零预填）；坏卡返回 null（不许在坏卡上补）。 */
    private fun baseDraft(root: File, work: String, role: String): CardDraft? =
        when (val loaded = CardSheetPort.load(root, work, role)) {
            is SheetLoadResult.Loaded -> CardSheetBridge.draftOf(loaded.sheet, null, "")
            is SheetLoadResult.Missing -> {
                val rel = CardSheetTemplate.cardRelPath(work, role)
                val parsed = CardSheetLoad.parseSheet(rel, CardSheetTemplate.emptyCardJson(work, role), work, role)
                (parsed as? SheetLoadResult.Loaded)?.let { CardSheetBridge.draftOf(it.sheet, null, "") }
            }
            is SheetLoadResult.Invalid -> null
        }

    private fun currentValue(draft: CardDraft, fieldId: String): String? {
        val f = SheetFields.field(fieldId)
        return draft.sheet.of(f.group).of(fieldId).firstOrNull()
    }

    private fun entry(
        fact: ChatFact,
        batchId: String,
        turnId: String,
        tier: FactTier,
        status: ChatEntryStatus,
        source: String,
        asOf: String,
        beforeValue: String? = null,
        otherValue: String? = null,
        requiresConfirm: Boolean = false,
        note: String = "",
    ): ChatEntry = ChatEntry(
        batchId = batchId,
        turnId = turnId,
        fieldId = fact.fieldId,
        label = fact.label,
        value = fact.value,
        display = fact.display,
        tier = tier,
        status = status,
        source = source,
        quote = fact.quote,
        asOf = asOf,
        beforeValue = beforeValue,
        otherValue = otherValue,
        requiresConfirm = requiresConfirm,
        note = note,
    )

    /** 出处只有一个写法：chat(引用句)。 */
    fun sourceOf(quote: String): String = "chat($quote)"

    /** 轻提示：一行，先「已记录」，再「冲突待核」，最后「待你确认」；永不提问。 */
    private fun hintOf(applied: List<ChatEntry>, pending: List<ChatEntry>): String? {
        val parts = ArrayList<String>()
        if (applied.isNotEmpty()) {
            // 先报卡上的数值／档，再报只进账本的习惯；同类按显示名，避免提示顺序随抽取臂漂。
            val shown = applied.sortedWith(
                compareBy({ if (it.tier == FactTier.CARD) 0 else 1 }, { it.display }),
            )
            parts += "已记录：" + shown.joinToString(" · ") { it.display } + "（可撤回）"
        }
        val conflicts = pending.filter { !it.requiresConfirm }
        if (conflicts.isNotEmpty()) {
            parts += "冲突待核：" + conflicts.joinToString(" · ") {
                "${it.label} 卡里 ${it.otherValue ?: "已记"} / 你说 ${it.value}"
            } + "（未改）"
        }
        val strong = pending.filter { it.requiresConfirm }
        if (strong.isNotEmpty()) {
            parts += "待你确认：" + strong.joinToString(" · ") { "${it.label} ${it.value}" } + "（红线字段，未落卡）"
        }
        return parts.joinToString("；").ifBlank { null }
    }
}

/**
 * 第一千三百二十五批 · 接线薄壳。
 *
 * 真实入口 `BaopuChatController.send` 调 [contextOf]：作品／角色任一拿不到 ⇒ null ⇒ **不调捕获**，
 * 绝不传空进账本。测试夹具也走这里，所以「生产调用点存在」由结构判据单独钉住（只测调用不算）。
 * 本对象定义在 [ChatCardFlow] 同一文件：chatcard 包仍是 6 个源文件、顶层声明全 internal。
 */
internal object ChatCardWiring {

    /** 拿不到上下文就返回 null；空串与 null 一样算「没选」。 */
    fun contextOf(work: String?, roleId: String?): ChatContext? =
        if (work.isNullOrBlank() || roleId.isNullOrBlank()) null else ChatContext(work, roleId)

    /** 唯一捕获出口：生产发送路径与行为夹具走同一条线。 */
    fun capture(
        root: File,
        ctx: ChatContext,
        text: String,
        asOf: String,
        turnId: String,
    ): ChatTurn = ChatCardFlow.onUtterance(root, ctx, text, asOf, turnId)
}
