// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 判据的纯函数臂（数据判据，不做 IO）。
//
// 三条能在数据上复算的：
//   · [r1Context] 上下文门：没作品／没角色必须红（F2 的机器形态）；
//   · [f3Source] 出处：每条活条目都要有 chat(引用句)，缺一条红（F3）；
//   · [f1Overwrite] 静默覆盖：卡里的值与已记下的值不同，却没有任何待核／已确认记录 ⇒ 红（F1）。
//
// 负例自检由测试喂坏数据（空上下文／空出处／被改掉的卡值），判据本身不依赖被测流程。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.state.cardsheet.SheetFinding
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict

internal object ChatCardChecks {

    const val CODE_NO_CONTEXT = "CHAT-R1-NO-CONTEXT"
    const val CODE_NO_SOURCE = "CHAT-F3-NO-SOURCE"
    const val CODE_SILENT_OVERWRITE = "CHAT-F1-SILENT-OVERWRITE"

    /** R1：当前作品与当前角色都必须在。 */
    fun r1Context(ctx: ChatContext): SheetFinding =
        if (ChatCardGate.refusal(ctx) == null) {
            SheetFinding(SheetVerdict.PASS, "CHAT-R1-CONTEXT", "已绑定作品 ${ctx.work}／角色 ${ctx.roleId}")
        } else {
            SheetFinding(
                SheetVerdict.RED, CODE_NO_CONTEXT,
                "无上下文（work=${ctx.work}／role=${ctx.roleId}）：只提示，不许落卡",
            )
        }

    /** F3：活条目逐条查出处；空出处／不是 chat(...) 一律红。 */
    fun f3Source(entries: List<ChatEntry>): List<SheetFinding> {
        val out = ArrayList<SheetFinding>()
        for (e in entries.filter { it.status != ChatEntryStatus.UNDONE && it.status != ChatEntryStatus.FAILED }) {
            val ok = e.source.startsWith("chat(") && e.source.endsWith(")") && e.source.length > 6 &&
                e.quote.isNotBlank()
            if (!ok) {
                out += SheetFinding(
                    SheetVerdict.RED, CODE_NO_SOURCE,
                    "补卡 ${e.label} ${e.value} 没有出处：source=「${e.source}」",
                )
            }
        }
        return out.ifEmpty {
            listOf(SheetFinding(SheetVerdict.PASS, "CHAT-F3-SOURCE", "全部补卡条目都有 chat(引用句) 出处"))
        }
    }

    /**
     * F3 的裸臂：直接喂「出处字符串」也能判红（不用先造一个合法条目再改坏——
     * 合法条目改坏会在构造期就抛，反而测不到判据）。
     */
    fun f3Sources(sources: List<String?>): SheetFinding {
        val bad = sources.filter { it == null || !it.startsWith("chat(") || !it.endsWith(")") || it.length <= 6 }
        return if (bad.isEmpty()) {
            SheetFinding(SheetVerdict.PASS, "CHAT-F3-SOURCE", "${sources.size} 条出处都合格")
        } else {
            SheetFinding(
                SheetVerdict.RED, CODE_NO_SOURCE,
                "有 ${bad.size} 条补卡没有 chat(引用句) 出处：$bad",
            )
        }
    }

    /**
     * F1：卡值与账本里「已记下」的值不一致时，必须有对应的待核或已确认记录；
     * 一条都没有 ⇒ 说明有人静默覆盖了已定值。
     */
    fun f1Overwrite(ledger: ChatLedger, card: Map<String, String>): List<SheetFinding> {
        val out = ArrayList<SheetFinding>()
        for (e in ledger.live().filter { it.tier == FactTier.CARD && it.fieldId != null }) {
            val id = e.fieldId ?: continue
            val now = card[id] ?: continue
            if (ChatCardValues.same(now, e.value)) continue
            val known = ledger.live().any { other ->
                other.fieldId == id && (
                    (other.status == ChatEntryStatus.CONFIRMED && ChatCardValues.same(other.value, now)) ||
                        (other.status == ChatEntryStatus.PENDING && ChatCardValues.same(other.otherValue, now))
                    )
            }
            if (!known) {
                out += SheetFinding(
                    SheetVerdict.RED, CODE_SILENT_OVERWRITE,
                    "字段 $id 卡里是 $now，账本记的是 ${e.value}，且没有待核／确认记录（静默覆盖）",
                )
            }
        }
        return out.ifEmpty {
            listOf(SheetFinding(SheetVerdict.PASS, "CHAT-F1-STABLE", "卡值与账本一致，或冲突都有待核记录"))
        }
    }

    fun summary(findings: List<SheetFinding>): String {
        val red = findings.count { it.verdict == SheetVerdict.RED }
        return "判据 ${findings.size} 条｜红 $red｜" + findings.joinToString("；") { it.code }
    }
}
