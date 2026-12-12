// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十一批 · 分区色值账本：与 卡.json 同目录的「分区色值授权.json」。
//
// 为什么不把授权塞进卡：1207 的卡是十类定值，没有「一次授权」这一格；硬塞会改 schema。
// 账本是本单自己的文件（zd-zone-color-v1），只记两件：
//   · grant：一次授权（batchId／seed／version／状态）；
//   · patch：一区一条（before 三件＋after＋状态），撤回按它逐区还原。
// 写盘只走 [WorkScopeStore.writeAtomic]；本文件不写卡，卡只走 1250 的唯一写路。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 账本文件名：与 卡.json 同目录，一个角色一份。 */
internal const val ZONE_LEDGER_NAME: String = "分区色值授权.json"

/** 账本 schema 标识（本包自有文件，不进角色卡 schema）。 */
internal const val ZONE_LEDGER_SCHEMA: String = "zd-zone-color-v1"

/** 账本读取三态：有／没有／有但读不了（读不了就别覆盖，交给人看）。 */
internal sealed interface ZoneLedgerLoad {
    data class Ok(val ledger: ZoneLedger) : ZoneLedgerLoad

    data class Missing(val rel: String) : ZoneLedgerLoad

    data class Bad(val rel: String, val why: String) : ZoneLedgerLoad
}

internal object ZoneColorLedger {

    fun rel(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则：$roleId")
        val rel = "${WorkScopePaths.roleDir(slug, rid)}/$ZONE_LEDGER_NAME"
        require(WorkScopePaths.isUnderWork(rel, slug)) { "账本路径越出作品作用域：$rel" }
        return rel
    }

    fun file(root: File, work: String, roleId: String): File = File(root, rel(work, roleId))

    fun load(root: File, work: String, roleId: String): ZoneLedgerLoad {
        val rel = rel(work, roleId)
        val f = File(root, rel)
        if (!f.isFile) return ZoneLedgerLoad.Missing(rel)
        val text = runCatching { f.readText(Charsets.UTF_8) }.getOrElse {
            return ZoneLedgerLoad.Bad(rel, "账本读不了：${it.message}")
        }
        return parse(rel, text, work, roleId)
    }

    /** 纯解析：给测试喂文本，不碰磁盘。 */
    fun parse(rel: String, text: String, work: String, roleId: String): ZoneLedgerLoad {
        val root = runCatching { JSONObject(text) }.getOrElse {
            return ZoneLedgerLoad.Bad(rel, "账本不是合法 JSON：${it.message}")
        }
        if (root.optString("schema") != ZONE_LEDGER_SCHEMA) {
            return ZoneLedgerLoad.Bad(rel, "账本 schema 须为 $ZONE_LEDGER_SCHEMA")
        }
        if (root.optString("work") != work || root.optString("roleId") != roleId) {
            return ZoneLedgerLoad.Bad(rel, "账本 work/roleId 与当前 $work/$roleId 不一致")
        }
        val grants = parseGrants(root.optJSONArray("grants") ?: return ZoneLedgerLoad.Bad(rel, "账本缺 grants"))
            ?: return ZoneLedgerLoad.Bad(rel, "grant 条目缺字段或状态非法")
        val patches = parsePatches(root.optJSONArray("patches") ?: return ZoneLedgerLoad.Bad(rel, "账本缺 patches"))
            ?: return ZoneLedgerLoad.Bad(rel, "patch 条目缺字段或状态非法")
        return ZoneLedgerLoad.Ok(ZoneLedger(work, roleId, grants, patches))
    }

    private fun parseGrants(arr: JSONArray): List<ZoneGrantRow>? {
        val out = ArrayList<ZoneGrantRow>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: return null
            val status = ZoneGrantStatus.ofWire(o.optString("status")) ?: return null
            val row = runCatching {
                ZoneGrantRow(
                    batchId = o.getString("batchId"),
                    seed = o.getLong("seed"),
                    version = o.getString("version"),
                    asOf = o.getString("asOf"),
                    scope = o.optString("scope"),
                    status = status,
                )
            }.getOrNull() ?: return null
            out += row
        }
        return out
    }

    private fun parsePatches(arr: JSONArray): List<ZonePatchRow>? {
        val out = ArrayList<ZonePatchRow>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: return null
            val status = ZonePatchStatus.ofWire(o.optString("status")) ?: return null
            val row = runCatching {
                ZonePatchRow(
                    batchId = o.getString("batchId"),
                    zoneId = o.getString("zoneId"),
                    beforeHex = str(o, "beforeHex"),
                    beforeSource = str(o, "beforeSource"),
                    beforeAsOf = str(o, "beforeAsOf"),
                    afterHex = str(o, "afterHex"),
                    source = o.optString("source"),
                    status = status,
                    code = o.optString("code"),
                    note = o.optString("note"),
                )
            }.getOrNull() ?: return null
            out += row
        }
        return out
    }

    private fun str(o: JSONObject, key: String): String? =
        o.optString(key, "").takeIf { it.isNotBlank() && it != "null" }

    fun save(root: File, ledger: ZoneLedger): Boolean {
        val target = file(root, ledger.work, ledger.roleId)
        target.parentFile?.mkdirs()
        return WorkScopeStore.writeAtomic(target, render(ledger))
    }

    /** 稳定文本：键序固定，条目按记录序；同一份账本两次写出字节相同。 */
    fun render(ledger: ZoneLedger): String = buildString {
        append("{\n")
        append("  \"schema\": ").append(q(ZONE_LEDGER_SCHEMA)).append(",\n")
        append("  \"work\": ").append(q(ledger.work)).append(",\n")
        append("  \"roleId\": ").append(q(ledger.roleId)).append(",\n")
        append("  \"grants\": [")
        appendRows(ledger.grants.size) { i ->
            val g = ledger.grants[i]
            append("{\"batchId\": ").append(q(g.batchId))
            append(", \"seed\": ").append(g.seed)
            append(", \"version\": ").append(q(g.version))
            append(", \"asOf\": ").append(q(g.asOf))
            append(", \"scope\": ").append(q(g.scope))
            append(", \"status\": ").append(q(g.status.wire)).append("}")
        }
        append("],\n")
        append("  \"patches\": [")
        appendRows(ledger.patches.size) { i ->
            val p = ledger.patches[i]
            append("{\"batchId\": ").append(q(p.batchId))
            append(", \"zoneId\": ").append(q(p.zoneId))
            append(", \"beforeHex\": ").append(nz(p.beforeHex))
            append(", \"beforeSource\": ").append(nz(p.beforeSource))
            append(", \"beforeAsOf\": ").append(nz(p.beforeAsOf))
            append(", \"afterHex\": ").append(nz(p.afterHex))
            append(", \"source\": ").append(q(p.source))
            append(", \"status\": ").append(q(p.status.wire))
            append(", \"code\": ").append(q(p.code))
            append(", \"note\": ").append(q(p.note)).append("}")
        }
        append("]\n}\n")
    }

    private fun StringBuilder.appendRows(count: Int, row: (Int) -> Unit) {
        if (count == 0) return
        append('\n')
        for (i in 0 until count) {
            append("    ")
            row(i)
            append(if (i == count - 1) "\n" else ",\n")
        }
    }

    private fun nz(text: String?): String = if (text == null) "null" else q(text)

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
