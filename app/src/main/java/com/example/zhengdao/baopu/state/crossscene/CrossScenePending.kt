// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十六批 · 矛盾入既有「待核」通道（不另立账）。
//
// 承 1272：冲突只记待核、不覆盖已定值。本文件只往既有「对话补卡.json」追加
// status=PENDING 的账本条目（tier=LEDGER，fieldId=null），不新建账本文件、不碰卡。
// 确认/丢弃直接复用既有 [ChatCardFlow.confirm]（tier=LEDGER 的待核确认不写卡）。
package com.example.zhengdao.baopu.state.crossscene

import com.example.zhengdao.baopu.state.chatcard.CHAT_QUOTE_MAX
import com.example.zhengdao.baopu.state.chatcard.ChatCardFlow
import com.example.zhengdao.baopu.state.chatcard.ChatCardGate
import com.example.zhengdao.baopu.state.chatcard.ChatCardLedger
import com.example.zhengdao.baopu.state.chatcard.ChatContext
import com.example.zhengdao.baopu.state.chatcard.ChatEntry
import com.example.zhengdao.baopu.state.chatcard.ChatEntryStatus
import com.example.zhengdao.baopu.state.chatcard.ChatLedger
import com.example.zhengdao.baopu.state.chatcard.FactTier
import com.example.zhengdao.baopu.state.chatcard.LedgerLoad
import java.io.File

/** 记待核的结果：记了几条 + 走的是哪本既有账。 */
internal sealed interface PendingResult {
    val recorded: List<ChatEntry>

    data class Recorded(
        val batchId: String,
        override val recorded: List<ChatEntry>,
        val ledgerRel: String,
    ) : PendingResult

    data class Refused(val code: String, val why: String) : PendingResult {
        override val recorded: List<ChatEntry> = emptyList()
    }
}

internal object CrossScenePending {

    const val CODE_BAD_ARGS: String = "XS-BAD-ARGS"
    const val CODE_LEDGER_BAD: String = "XS-LEDGER-BAD"
    const val CODE_SAVE_FAILED: String = "XS-LEDGER-SAVE-FAILED"

    /**
     * 把矛盾逐条记进既有待核通道（对话补卡.json 的 PENDING 条目）。
     * 无矛盾 ⇒ 一个字节都不写；同一批同一项同一值已待核 ⇒ 不重复记。
     */
    fun record(
        root: File,
        ctx: ChatContext,
        sceneId: String,
        asOf: String,
        conflicts: List<Conflict>,
    ): PendingResult {
        ChatCardGate.refusal(ctx)?.let { return PendingResult.Refused(ChatCardGate.codeOf(ctx), it) }
        if (sceneId.isBlank() || asOf.isBlank()) {
            return PendingResult.Refused(CODE_BAD_ARGS, "跨场待核缺场次或日期")
        }
        val work = ChatCardGate.workOf(ctx)!!
        val role = ChatCardGate.roleOf(ctx)!!
        val ledgerRel = ChatCardLedger.rel(work, role)
        val batchId = "xs:" + sceneId + "@" + asOf
        if (conflicts.isEmpty()) return PendingResult.Recorded(batchId, emptyList(), ledgerRel)

        val ledger = when (val loaded = ChatCardLedger.load(root, work, role)) {
            is LedgerLoad.Ok -> loaded.ledger
            is LedgerLoad.Missing -> ChatLedger(work, role)
            is LedgerLoad.Bad -> return PendingResult.Refused(CODE_LEDGER_BAD, loaded.why)
        }
        val fresh = entriesFor(batchId, sceneId, asOf, conflicts)
            .filter { candidate -> ledger.live().none { it.key == candidate.key } }
        if (fresh.isEmpty()) return PendingResult.Recorded(batchId, emptyList(), ledgerRel)

        val saved = ChatCardLedger.save(root, ChatLedger(work, role, ledger.entries + fresh))
        if (!saved) return PendingResult.Refused(CODE_SAVE_FAILED, "跨场待核写不进既有账本——没动卡")
        return PendingResult.Recorded(batchId, fresh, ledgerRel)
    }

    /** 纯函数：把矛盾翻成既有通道的待核条目（便于在写盘前单测）。 */
    fun entriesFor(
        batchId: String,
        sceneId: String,
        asOf: String,
        conflicts: List<Conflict>,
    ): List<ChatEntry> = conflicts.map { entryOf(batchId, sceneId, asOf, it) }

    private fun entryOf(batchId: String, sceneId: String, asOf: String, conflict: Conflict): ChatEntry {
        val quote = sceneId.take(CHAT_QUOTE_MAX)
        return ChatEntry(
            batchId = batchId,
            turnId = sceneId,
            fieldId = null,
            label = "跨场矛盾·" + conflict.item.label,
            value = conflict.now,
            display = conflict.line(),
            tier = FactTier.LEDGER,
            status = ChatEntryStatus.PENDING,
            source = ChatCardFlow.sourceOf(quote),
            quote = quote,
            asOf = asOf,
            otherValue = conflict.before,
            requiresConfirm = false,
            note = conflict.gap + "｜" + conflict.code,
        )
    }
}