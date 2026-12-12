// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十二批 · 补卡账本：与 卡.json 同目录的「对话补卡.json」。
//
// 为什么不把出处塞进卡：1207 的卡是十类定值，没有逐格 source 位；硬塞会改 schema。
// 账本是本单自己的文件（zd-chat-patch-v1），只记四件：谁（作品／角色）、哪一句（引用）、
// 落在哪（卡／账本）、现在什么状态。卡里出现的每个对话值，账本里都先有一条**带出处的计划条**，
// 再落卡——顺序反了就等于「补卡没有出处」。
//
// 写盘只走 1175／1204 的 [WorkScopeStore.writeAtomic]（唯一临时件 → 回读逐字校验 → 原子替换）；
// 本文件不写卡，卡只走 1250 的唯一写路。
package com.example.zhengdao.baopu.state.chatcard

import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import org.json.JSONObject

/** 账本读取三态：有／没有／有但读不了（读不了就别覆盖，交给人看）。 */
internal sealed interface LedgerLoad {
    data class Ok(val ledger: ChatLedger) : LedgerLoad

    data class Missing(val rel: String) : LedgerLoad

    data class Bad(val rel: String, val why: String) : LedgerLoad
}

internal object ChatCardLedger {

    /** 账本相对路径：与卡同目录，仍在作品作用域内。 */
    fun rel(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则：$roleId")
        val rel = "${WorkScopePaths.roleDir(slug, rid)}/$CHAT_LEDGER_NAME"
        require(WorkScopePaths.isUnderWork(rel, slug)) { "账本路径越出作品作用域：$rel" }
        return rel
    }

    fun file(root: File, work: String, roleId: String): File = File(root, rel(work, roleId))

    fun load(root: File, work: String, roleId: String): LedgerLoad {
        val rel = rel(work, roleId)
        val f = File(root, rel)
        if (!f.isFile) return LedgerLoad.Missing(rel)
        val text = runCatching { f.readText(Charsets.UTF_8) }.getOrElse {
            return LedgerLoad.Bad(rel, "账本读不了：${it.message}")
        }
        return parse(rel, text, work, roleId)
    }

    /** 纯解析：给测试喂文本，不碰磁盘。 */
    fun parse(rel: String, text: String, work: String, roleId: String): LedgerLoad {
        val root = runCatching { JSONObject(text) }.getOrElse {
            return LedgerLoad.Bad(rel, "账本不是合法 JSON：${it.message}")
        }
        val schema = root.optString("schema", "")
        if (schema != CHAT_SCHEMA) return LedgerLoad.Bad(rel, "账本 schema 须为 $CHAT_SCHEMA，实为「$schema」")
        val w = root.optString("work", "")
        val r = root.optString("roleId", "")
        if (w != work || r != roleId) return LedgerLoad.Bad(rel, "账本 work/roleId=$w/$r 与当前 $work/$roleId 不一致")
        val arr = root.optJSONArray("entries") ?: return LedgerLoad.Bad(rel, "账本缺 entries")
        val entries = ArrayList<ChatEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: return LedgerLoad.Bad(rel, "条目 $i 不是对象")
            val parsed = entryOf(obj) ?: return LedgerLoad.Bad(rel, "条目 $i 缺字段或状态非法")
            entries += parsed
        }
        return LedgerLoad.Ok(ChatLedger(w, r, entries))
    }

    private fun entryOf(obj: JSONObject): ChatEntry? {
        val tier = when (obj.optString("tier", "")) {
            FactTier.CARD.wire -> FactTier.CARD
            FactTier.LEDGER.wire -> FactTier.LEDGER
            else -> return null
        }
        val status = ChatEntryStatus.ofWire(obj.optString("status", "")) ?: return null
        val fieldId = obj.optString("fieldId", "").takeIf { it.isNotBlank() && it != "null" }
        return runCatching {
            ChatEntry(
                batchId = obj.optString("batchId", ""),
                turnId = obj.optString("turnId", ""),
                fieldId = fieldId,
                label = obj.optString("label", ""),
                value = obj.optString("value", ""),
                display = obj.optString("display", ""),
                tier = tier,
                status = status,
                source = obj.optString("source", ""),
                quote = obj.optString("quote", ""),
                asOf = obj.optString("asOf", ""),
                beforeValue = obj.optString("beforeValue", "").takeIf { it.isNotBlank() && it != "null" },
                otherValue = obj.optString("otherValue", "").takeIf { it.isNotBlank() && it != "null" },
                requiresConfirm = obj.optBoolean("requiresConfirm", false),
                note = obj.optString("note", ""),
                dedupeKey = obj.optString("dedupeKey", ""),
            )
        }.getOrNull()
    }

    /**
     * 写账本。父目录幂等建（新角色目录）；内容走原子写。
     * 并发：卡由 1250 的目标独占保护，账本不做第二把锁——本单的写只发生在同一轮对话内，
     * 且账本是 append-only 的状态机，最坏是后写覆盖先写的一条状态，不会让卡多值。
     */
    fun save(root: File, ledger: ChatLedger): Boolean {
        val target = file(root, ledger.work, ledger.roleId)
        target.parentFile?.mkdirs()
        return WorkScopeStore.writeAtomic(target, render(ledger))
    }

    /** 稳定文本：键序固定，条目按记录序，同一份账本两次写出字节相同。 */
    fun render(ledger: ChatLedger): String = buildString {
        append("{\n")
        append("  \"schema\": ").append(q(CHAT_SCHEMA)).append(",\n")
        append("  \"work\": ").append(q(ledger.work)).append(",\n")
        append("  \"roleId\": ").append(q(ledger.roleId)).append(",\n")
        append("  \"entries\": [")
        if (ledger.entries.isEmpty()) {
            append("]\n")
        } else {
            append('\n')
            ledger.entries.forEachIndexed { i, e ->
                append("    {")
                append("\"batchId\": ").append(q(e.batchId)).append(", ")
                append("\"turnId\": ").append(q(e.turnId)).append(", ")
                append("\"fieldId\": ").append(if (e.fieldId == null) "null" else q(e.fieldId)).append(", ")
                append("\"label\": ").append(q(e.label)).append(", ")
                append("\"value\": ").append(q(e.value)).append(", ")
                append("\"display\": ").append(q(e.display)).append(", ")
                append("\"tier\": ").append(q(e.tier.wire)).append(", ")
                append("\"status\": ").append(q(e.status.wire)).append(", ")
                append("\"source\": ").append(q(e.source)).append(", ")
                append("\"quote\": ").append(q(e.quote)).append(", ")
                append("\"asOf\": ").append(q(e.asOf)).append(", ")
                append("\"beforeValue\": ").append(if (e.beforeValue == null) "null" else q(e.beforeValue)).append(", ")
                append("\"otherValue\": ").append(if (e.otherValue == null) "null" else q(e.otherValue)).append(", ")
                append("\"requiresConfirm\": ").append(e.requiresConfirm).append(", ")
                append("\"note\": ").append(q(e.note)).append(", ")
                append("\"dedupeKey\": ").append(q(e.dedupeKey))
                append("}")
                append(if (i == ledger.entries.lastIndex) "\n" else ",\n")
            }
            append("  ]\n")
        }
        append("}\n")
    }

    /** 最小转义：引号、反斜杠、控制字符（账本里的引用句是用户原文）。 */
    private fun q(text: String): String = buildString {
        append('"')
        text.forEach { ch ->
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch.isISOControl() -> append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                else -> append(ch)
            }
        }
        append('"')
    }
}
