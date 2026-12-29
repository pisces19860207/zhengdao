// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第五百一十批 · 许愿流水线：六步编排器（IO 壳）。
// 判据全在纯函数件（WishSpecBuilder/WishRedLine/WishSelfCheck/WishGrayRelease），
// 本件只做状态推进＋落账＋调既有零件。不新造技能引擎/沙盒。
// 试跑失败回③改草稿，连续 3 次停并报人（复用 GapFeedback.HAND_OVER_ATTEMPTS 同口径）。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.verify.GapFeedback
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** 试跑读数（从 RehearsalReport 提取；IO 壳填，纯判据消费）。 */
data class RehearsalReading(val ok: Boolean, val realUntouched: Boolean, val note: String)

/** 注入的 IO 操作（生产接既有零件，测试接假件）。 */
data class WishPorts(
    val generateBody: (WishContext) -> String,
    val writeDraft: (WishContext, String) -> Boolean,
    val runRehearsal: (WishContext) -> RehearsalReading,
    val collectCheck: (WishContext) -> SelfCheckVerdict,
    val doPromote: (WishContext) -> Boolean,
    val doRollback: (WishContext, String) -> Boolean,
)

/** 许愿流水线编排器（六步，缺一不算）。 */
internal class WishPipeline(
    /** 本流水线绑定的工作区根（只读给测试/诊断核对缓存归属；流水线只用构造时这一份）。 */
    internal val workspaceRoot: File,
    private val ports: WishPorts,
    /** 核对正式文件＋业务账确实完整（生产接 WishIOWiring.verifyPromote；测试可注入假件）。 */
    private val verifyPromote: (WishPromoteReceipt) -> Boolean = { receipt ->
        WishPromoteTx.formalPresent(workspaceRoot, receipt)
    },
    /** 凭据落盘口（1525：默认走原子写；测试注入崩溃/截断模拟）。 */
    private val writeReceipt: (WishPromoteReceipt) -> Boolean = { receipt ->
        WishPromoteTx.write(workspaceRoot, receipt)
    },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    companion object {
        /** 交人线：不自定，引既有那把（同 `EvolutionLoop` 触发 c 的口径）。 */
        const val MAX_FAILURES = GapFeedback.HAND_OVER_ATTEMPTS
    }

    private val seq = AtomicLong(0)
    private val contexts = mutableMapOf<String, WishContext>()
    private val grays = mutableMapOf<String, GrayRecord>()

    fun contextOf(wishId: String): WishContext? = contexts[wishId]

    /** 当前灰度里的使用次数（没进灰度／不认识 ⇒ null；测试与读数用）。 */
    fun usesOf(wishId: String): Int? = grays[wishId]?.uses

    /**
     * 第五百二十五批：按**归属键**在灰度里认领许愿（技能名／卡片候选 id／台账文件名 → wishId）。
     *
     * 为什么按归属键而不是让调用方报 wishId：真实使用发生在**别人的**代码里（工具跑成、卡片被采纳、
     * 台账被记），那时手上只有一个名字（技能名／候选 id／文件名）。让那些地方去查"这是哪条许愿"
     * 就是把许愿的状态机漏进调用方；认领归流水线自己——**只有灰度期的许愿才认**（转正/回滚后不再计）。
     */
    fun grayWishFor(target: String): String? {
        val key = target.trim()
        if (key.isEmpty()) return null
        return grays.entries.firstOrNull { (wishId, gray) ->
            gray.state == GrayState.GRAY && claims(wishId, key)
        }?.key
    }

    /**
     * 这条许愿是否认这个归属键（三档，从紧到松）：
     *   ① wishId 本身；② 许愿原话；③ 技能名——等号，或**台账文件名里含技能名**
     *   （`20260101_许愿_1_<技能名>.md` 是 179 的命名形状）。
     * 第③档的"含"只多认一层：候选/卡片/台账三处拿到的就是名字，不给这一档，
     * 内容进台账这条腿永远对不上归属。
     */
    private fun claims(wishId: String, key: String): Boolean {
        val ctx = contexts[wishId] ?: return false
        if (key == wishId || key == ctx.wishText.trim()) return true
        val name = WishWiring.skillName(ctx.wishText) ?: return false
        return key == name || (name.length >= 2 && key.contains(name))
    }

    /** ① 许愿 → ② 规格（含候选验收）→ 等确认。红线在生成期就拦。 */
    fun submit(wishText: String, product: WishProduct): WishOutcome {
        val wishId = "wish-${seq.incrementAndGet()}-${clock()}"
        val danger = WishRedLine.refuseReason(wishText)
        if (danger != null) {
            log(wishId, product, WishStage.REJECTED, danger, wishText)
            return WishOutcome.Rejected(danger)
        }
        val spec = WishSpecBuilder.build(wishText, product)
        val ctx = WishContext(wishId, wishText, product, spec, WishStage.SPEC_PENDING)
        contexts[wishId] = ctx
        log(wishId, product, WishStage.SPEC_PENDING, "规格已生成，${spec.candidates.size} 条候选验收", wishText)
        return WishOutcome.AwaitingConfirmation(wishId, spec)
    }

    /** 用户确认规格 → ③草稿 → ④试跑 → ⑤自检 → ⑥灰度。 */
    fun confirm(wishId: String, chosenIds: List<String>): WishOutcome {
        val ctx = contexts[wishId] ?: return WishOutcome.Rejected("未知的许愿 ID：$wishId")
        val spec = ctx.spec ?: return WishOutcome.Rejected("规格丢失")
        val confirmed = WishSpecBuilder.confirm(spec, chosenIds)
        if (!confirmed.confirmed) return WishOutcome.Rejected("未选择验收判据")
        val updated = ctx.copy(spec = confirmed, stage = WishStage.DRAFTING)
        contexts[wishId] = updated
        log(wishId, ctx.product, WishStage.DRAFTING, "用户确认规格，选了 ${chosenIds.size} 条判据", confirmed.acceptance.joinToString { it.id })
        return runSteps(updated)
    }

    /** 灰度期记一次使用；达阈值自动转正，命中回滚条件自动回滚。 */
    fun recordUse(wishId: String): WishOutcome {
        val ctx = contexts[wishId] ?: return WishOutcome.Rejected("未知的许愿 ID")
        val gray = grays[wishId] ?: return WishOutcome.Rejected("不在灰度期")
        val evaluated = WishGrayRelease.evaluate(WishGrayRelease.recordUse(gray), selfCheckPassed = true)
        grays[wishId] = evaluated
        return resolveGray(ctx, evaluated)
    }

    /** ③④ 重试循环：试跑失败回③，连续 MAX_FAILURES 次停并报人。 */
    private fun runSteps(ctx: WishContext): WishOutcome {
        var current = ctx
        repeat(MAX_FAILURES) {
            val body = ports.generateBody(current)
            val danger = WishRedLine.refuseReason(body)
            if (danger != null) {
                log(current, WishStage.REJECTED, danger, body.take(80))
                return WishOutcome.Rejected(danger)
            }
            if (!ports.writeDraft(current, body)) {
                current = current.copy(consecutiveFailures = current.consecutiveFailures + 1)
                return@repeat
            }
            current = current.copy(draftVersion = current.draftVersion + 1, stage = WishStage.REHEARSAL)
            log(current, WishStage.REHEARSAL, "草稿 v${current.draftVersion} 已落，开始试跑", body.take(80))
            val reading = ports.runRehearsal(current)
            log(current, WishStage.REHEARSAL, "试跑 ok=${reading.ok} 真文件不变=${reading.realUntouched}", reading.note)
            if (reading.ok && reading.realUntouched) {
                current = current.copy(rehearsalOk = true, consecutiveFailures = 0, stage = WishStage.SELF_CHECK)
                return afterRehearsal(current)
            }
            current = current.copy(consecutiveFailures = current.consecutiveFailures + 1)
        }
        log(current, WishStage.HALTED, "连续 ${current.consecutiveFailures} 次失败，停并报人", "max=$MAX_FAILURES")
        contexts[current.wishId] = current.copy(stage = WishStage.HALTED)
        return WishOutcome.Halted(current.wishId, current.consecutiveFailures)
    }

    /** ⑤ 自检 → ⑥ 灰度入口。模型给自己发票 ⇒ 拦并记账。 */
    private fun afterRehearsal(ctx: WishContext): WishOutcome {
        val verdict = ports.collectCheck(ctx)
        log(ctx, WishStage.SELF_CHECK, verdictLabel(verdict), verdictDetail(verdict))
        if (verdict is SelfCheckVerdict.ModelPassBlocked) {
            return doRollback(ctx, "模型自评被拦：${verdict.modelClaim}")
        }
        if (verdict is SelfCheckVerdict.Fail) {
            return doRollback(ctx, verdict.reason)
        }
        val gray = GrayRecord(ctx.wishId, ctx.product, uses = 1)
        val evaluated = WishGrayRelease.evaluate(gray, selfCheckPassed = true)
        grays[ctx.wishId] = evaluated
        val updated = ctx.copy(selfCheckOk = true, stage = WishStage.GRAY, grayUses = evaluated.uses)
        contexts[ctx.wishId] = updated
        log(updated, WishStage.GRAY, "自检通过，进灰度（${evaluated.uses}/${WishGrayRelease.PROMOTE_THRESHOLD}）", verdictDetail(verdict))
        return resolveGray(updated, evaluated)
    }

    private fun resolveGray(ctx: WishContext, gray: GrayRecord): WishOutcome = when (gray.state) {
        GrayState.PROMOTED -> promote(ctx, gray)
        GrayState.ROLLED_BACK -> doRollback(ctx, gray.rollbackReason ?: "回滚条件命中")
        GrayState.GRAY -> WishOutcome.InGray(ctx.wishId, ctx.product, gray.uses)
    }

    /**
     * 第一千四百九十九批 · 转正事务的**最后一道闸**（承接 526 的写盘失败防御）。
     *
     * 526 只挡了 `ports.doPromote` 返回 false，却把随后 `log(PROMOTED)` 的 Boolean 丢了：
     * 机器账写失败时照样对外报 `Promoted`（「账没说成功，却报成功」）。本批把转正收成
     * 三步可恢复事务，每一步都认盘不认内存：
     *   ① `ports.doPromote(ctx)`：正式文件＋业务账（技能审计／产物台账），落点由
     *      [WishPromoteTx] 的稳定事件键冻结，失败不报成功、返回可重试的 `PromoteFailed`；
     *   ② 机器账 `许愿/_流水线.jsonl` 的 PROMOTED 一行（带同一事件键）：写失败同样退回
     *      GRAY 并返回 `PromoteFailed`，不落 PROMOTED；
     *   ③ 事务凭据标 `machineDone=true` 提交——1525 起凭据原子写；凭据写失败也不报成功。
     *
     * 1525 收口：机器账已有本事件键的 PROMOTED 行时不再直接报成功，而走 [reconcilePromoted]：
     *   先三态读凭据（缺失/损坏/半写一律拒绝），再核对正式文件与业务账确实完整，
     *   才幂等补写 `machineDone=true`；只有凭据完整提交后才返回 `Promoted`。
     * 重放（[retryPromote]/[reconcilePromote] 或下次使用）不重复调 doPromote、不重复落任何账。
     *
     * 为什么不退回更早的态：草稿与自检结论都在且都过了，唯一没成的是"落库"；退回去等于
     * 抹掉已验证的读数、白烧一次试跑。
     */
    private fun promote(ctx: WishContext, gray: GrayRecord): WishOutcome {
        val key = WishPromoteTx.keyOf(ctx.wishId)
        if (WishLedger.hasPromotedKey(workspaceRoot, key)) {
            return reconcilePromoted(ctx, gray, key)
        }
        // 1524/1525：已有凭据存在但非法/损坏/半写/路径不安全 ⇒ fail-closed（不 freshTarget、不改凭据）。
        receiptBlockedReason(WishPromoteTx.readState(workspaceRoot, key))?.let {
            return promoteRejected(ctx, gray, it)
        }
        if (!ports.doPromote(ctx)) {
            return promoteFailed(ctx, gray, key, "转正写盘失败", "转正写盘失败（uses=${gray.uses}）")
        }
        val receiptState = WishPromoteTx.readState(workspaceRoot, key)
        receiptBlockedReason(receiptState)?.let { return promoteRejected(ctx, gray, it) }
        val entry = WishLedgerEntry(
            wishId = ctx.wishId,
            stage = WishStage.PROMOTED,
            product = ctx.product,
            detail = "灰度达标，自动转正",
            evidence = "uses=${gray.uses}; key=$key",
            atMs = clock(),
            eventKey = key,
        )
        if (!WishLedger.record(workspaceRoot, entry)) {
            return promoteFailed(ctx, gray, key, "转正机器账写失败，保持灰度待重试（未记 PROMOTED）",
                "转正机器账写失败（uses=${gray.uses}）")
        }
        return reconcilePromoted(ctx, gray, key)
    }

    /**
     * 1525 · 机器账/凭据对账：机器账已有本事件键的 PROMOTED 行（或刚落完），核对凭据与落盘事实后
     * 幂等补写 `machineDone=true`。任何一项无法确认 ⇒ 失败退回灰度，不伪报成功、不把 machineDone 改 true。
     */
    private fun reconcilePromoted(ctx: WishContext, gray: GrayRecord?, key: String): WishOutcome {
        val receipt = when (val state = WishPromoteTx.readState(workspaceRoot, key)) {
            is WishReceiptRead.Valid -> state.receipt
            WishReceiptRead.Missing -> return reconcileBlocked(ctx, gray, "机器账已有 PROMOTED 但事务凭据缺失")
            is WishReceiptRead.Damaged ->
                return reconcileBlocked(ctx, gray, "事务凭据损坏/半写（${state.reason}）")
            is WishReceiptRead.Invalid ->
                return reconcileBlocked(ctx, gray, "事务凭据非法（${state.reason}）")
        }
        if (receipt.wishId != ctx.wishId || receipt.product != ctx.product.name) {
            return reconcileBlocked(ctx, gray, "事务凭据身份与本次许愿不一致")
        }
        if (!verifyPromote(receipt)) {
            return reconcileBlocked(ctx, gray, "正式文件或业务账无法确认完整，拒绝提交 machineDone")
        }
        val committed = receipt.copy(formalDone = true, ledgerDone = true, machineDone = true)
        if (committed != receipt && !writeReceipt(committed)) {
            return reconcileBlocked(ctx, gray, "转正事务提交凭据写失败（机器账已落，待重放收口）")
        }
        grays[ctx.wishId] = (gray ?: grays[ctx.wishId]
            ?: GrayRecord(ctx.wishId, ctx.product, uses = ctx.grayUses))
            .copy(state = GrayState.PROMOTED)
        contexts[ctx.wishId] = ctx.copy(stage = WishStage.PROMOTED)
        return WishOutcome.Promoted(ctx.wishId, ctx.product)
    }

    /** 非法/损坏/半写都可能被 readState 报出；两者都只退回灰度，不落任何盘。 */
    private fun receiptBlockedReason(state: WishReceiptRead): String? = when (state) {
        is WishReceiptRead.Invalid -> state.reason
        is WishReceiptRead.Damaged -> state.reason
        else -> null
    }

    /** 安全拒绝：凭据非法时只退回内存灰度、不落任何盘（连 PROMOTE_FAILED 也不写）。 */
    private fun promoteRejected(ctx: WishContext, gray: GrayRecord, reason: String): WishOutcome {
        grays[ctx.wishId] = gray.copy(state = GrayState.GRAY)
        contexts[ctx.wishId] = ctx.copy(stage = WishStage.GRAY, grayUses = gray.uses)
        return WishOutcome.PromoteFailed(ctx.wishId, ctx.product, "转正事务凭据非法：$reason")
    }

    /**
     * 对账受阻：退回可重试的灰度态并如实返回失败；**不写机器账/正式文件/业务账**
     * （重复对账也不产生新行；机器账上已有的 PROMOTED 行保持原样作审计）。
     */
    private fun reconcileBlocked(ctx: WishContext, gray: GrayRecord?, reason: String): WishOutcome {
        val uses = gray?.uses ?: ctx.grayUses
        if (gray != null) {
            grays[ctx.wishId] = gray.copy(state = GrayState.GRAY)
        } else {
            grays[ctx.wishId]?.let { grays[ctx.wishId] = it.copy(state = GrayState.GRAY) }
        }
        contexts[ctx.wishId] = ctx.copy(stage = WishStage.GRAY, grayUses = uses)
        return WishOutcome.PromoteFailed(ctx.wishId, ctx.product, reason)
    }

    /** 失败一律退回灰度、落 PROMOTE_FAILED、返回失败态；不对外报成功。 */
    private fun promoteFailed(
        ctx: WishContext,
        gray: GrayRecord?,
        key: String,
        detail: String,
        reason: String,
    ): WishOutcome {
        val uses = gray?.uses ?: ctx.grayUses
        if (gray != null) {
            grays[ctx.wishId] = gray.copy(state = GrayState.GRAY)
        } else {
            grays[ctx.wishId]?.let { grays[ctx.wishId] = it.copy(state = GrayState.GRAY) }
        }
        contexts[ctx.wishId] = ctx.copy(stage = WishStage.GRAY, grayUses = uses)
        log(ctx, WishStage.PROMOTE_FAILED, detail, "uses=$uses; key=$key")
        return WishOutcome.PromoteFailed(ctx.wishId, ctx.product, reason)
    }

    /**
     * 显式重试一次转正事务（不额外增加 uses）：供故障恢复与幂等重放调用。
     * 机器账已有 PROMOTED ⇒ 走对账（核实完整后幂等补凭据）；已成功且凭据齐 ⇒ 不再写任何盘。
     */
    fun retryPromote(wishId: String): WishOutcome {
        val ctx = contexts[wishId] ?: return WishOutcome.Rejected("未知的许愿 ID")
        val key = WishPromoteTx.keyOf(wishId)
        if (WishLedger.hasPromotedKey(workspaceRoot, key)) {
            return reconcilePromoted(ctx, grays[wishId], key)
        }
        if (ctx.stage == WishStage.PROMOTED) {
            return WishOutcome.PromoteFailed(wishId, ctx.product, "已报转正但机器账缺凭据")
        }
        val gray = grays[wishId] ?: return WishOutcome.Rejected("不在灰度期")
        if (gray.state != GrayState.GRAY) return WishOutcome.Rejected("当前不可重试转正")
        return promote(ctx, gray)
    }

    /**
     * 1525 · 显式对账入口（同进程）：机器账已有 PROMOTED 行时核对凭据/正式文件/业务账并补提交凭据；
     * 重复调用不再写文件/账。跨进程无内存状态时用 `WishIOWiring.reconcilePendingPromotions`。
     */
    fun reconcilePromote(wishId: String): WishOutcome {
        val ctx = contexts[wishId] ?: return WishOutcome.Rejected("未知的许愿 ID")
        val key = WishPromoteTx.keyOf(wishId)
        if (!WishLedger.hasPromotedKey(workspaceRoot, key)) {
            return WishOutcome.PromoteFailed(wishId, ctx.product, "机器账无 PROMOTED 行，无可对账凭据")
        }
        return reconcilePromoted(ctx, grays[wishId], key)
    }

    /**
     * 第五百二十六批 · 回滚：**回滚失败要升级，不许静默**。
     *
     * false ⇒ 落 `ROLLBACK_FAILED` 一行并把阶段钉在 [WishStage.ROLLBACK_FAILED]（不再是 ROLLED_BACK），
     * 返回 [WishOutcome.RollbackFailed]（`needsHuman=true`）——半截回滚（草稿删了、正文没恢复）
     * 是最坏的一种中间态，只能报人，不许当"已回滚"收场。
     */
    private fun doRollback(ctx: WishContext, reason: String): WishOutcome {
        if (!ports.doRollback(ctx, reason)) {
            contexts[ctx.wishId] = ctx.copy(stage = WishStage.ROLLBACK_FAILED)
            log(ctx, WishStage.ROLLBACK_FAILED, "回滚落盘失败，升级需人工：$reason", reason)
            return WishOutcome.RollbackFailed(ctx.wishId, reason)
        }
        contexts[ctx.wishId] = ctx.copy(stage = WishStage.ROLLED_BACK)
        log(ctx, WishStage.ROLLED_BACK, "自动回滚：$reason", reason)
        return WishOutcome.RolledBack(ctx.wishId, reason)
    }

    private fun log(ctx: WishContext, stage: WishStage, detail: String, evidence: String) {
        log(ctx.wishId, ctx.product, stage, detail, evidence)
    }

    private fun log(wishId: String, product: WishProduct, stage: WishStage, detail: String, evidence: String) {
        WishLedger.record(workspaceRoot, WishLedgerEntry(wishId, stage, product, detail, evidence, clock()))
    }

    private fun verdictLabel(v: SelfCheckVerdict): String = when (v) {
        is SelfCheckVerdict.Pass -> "自检通过"
        is SelfCheckVerdict.Fail -> "自检不通过"
        is SelfCheckVerdict.ModelPassBlocked -> "模型自评被拦"
    }

    private fun verdictDetail(v: SelfCheckVerdict): String = when (v) {
        is SelfCheckVerdict.Pass -> v.detail
        is SelfCheckVerdict.Fail -> v.reason
        is SelfCheckVerdict.ModelPassBlocked -> v.modelClaim
    }
}
