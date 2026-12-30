// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 错题 / 缺口 两队列（物理分本，混装即拒读）。
// 第一千四百五十一批 · 队列消费闭环：条目四态生命周期（待处理 → 处理中 → 已解/驳回；
// 处理失败由「处理中」回「待处理」重新入队），写盘仍是 append-only 行账（enqueue 行＋state 迁移行），
// 读方按行折叠出每条最新状态；`wrong()`/`gap()` 只返回在队条目（待处理/处理中），终态即退出队列。
// 第一千四百七十六批 · PROCESSING 租约（owner/start/expires）与过期回收为 PENDING；
// 另设只增的 lastFailure 保留上一轮失败原因，note 语义不变。
//
// 错题＝判错 / 被否（CONFLICT）；缺口＝UNKNOWN 待补。两队列只有各自的写入入口与各自的
// 文件（错题队列.jsonl / 缺口队列.jsonl），读方也只认自己那本、对不上 kind 的行直接跳过。
// 每条必须带可跳 ref（回原文或账行），没有落点的条目写不进来。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.core.RunLog
import java.io.File
import java.util.UUID
import org.json.JSONObject

/** 两队列的闭集：文件分开，kind 绑定文件。 */
internal enum class QueueKind(val wire: String, val file: String, val cn: String) {
    WRONG("wrong", LedgerFiles.WRONG, "错题队列"),
    GAP("gap", LedgerFiles.GAP, "缺口队列"),
}

/** 队列条目生命周期四态（闭集）：待处理 → 处理中 → 已解/驳回；处理中失败回待处理重入。 */
internal enum class QueueState(val wire: String, val cn: String) {
    PENDING("pending", "待处理"),
    PROCESSING("processing", "处理中"),
    RESOLVED("resolved", "已解"),
    REJECTED("rejected", "驳回"),
    ;

    /** 状态机唯一迁移表：终态（已解/驳回）不再迁移；处理中可因失败回到待处理。 */
    fun canGoTo(next: QueueState): Boolean = when (this) {
        PENDING -> next == PROCESSING
        PROCESSING -> next == RESOLVED || next == REJECTED || next == PENDING
        RESOLVED, REJECTED -> false
    }

    /** 在队＝待处理或处理中；终态即退出队列。 */
    val active: Boolean get() = this == PENDING || this == PROCESSING
}

/** PROCESSING 租约：owner 令牌 + 开始/到期时刻（毫秒）。 */
internal data class QueueLease(val owner: String, val startedAtMs: Long, val expiresAtMs: Long)

/** 队列租约策略：默认 5 分钟（毫秒）；到期边界 nowMs >= expiresAtMs 算过期。 */
internal object QueueLeasePolicy {
    const val TTL_MS: Long = 5 * 60L * 1000L
    const val OWNER_PREFIX: String = "lease-"

    fun isExpired(item: QueueItem, nowMs: Long): Boolean =
        item.state == QueueState.PROCESSING && nowMs >= item.leaseExpiresAtMs
}

/** 队列一条：带目标、摘要、可跳 ref 与两边/原始证据；另带生命周期状态。 */
internal data class QueueItem(
    val id: String,
    val kind: QueueKind,
    val key: String,
    val target: String,
    val summary: String,
    val ref: String,
    val evidence: List<Evidence>,
    val time: BItemp,
    val state: QueueState = QueueState.PENDING,
    val attempts: Int = 0,
    val resolutionRef: String = "",
    val note: String = "",
    /** 上一轮失败原因（只增：claim/回收不清空）；成功/驳回不抹掉历史。 */
    val lastFailure: String = "",
    val leaseOwner: String = "",
    val leaseStartedAtMs: Long = 0L,
    val leaseExpiresAtMs: Long = 0L,
) {
    init {
        require(key.isNotBlank() && target.isNotBlank() && summary.isNotBlank()) { "队列条目不得为空" }
        require(LoopRefs.jumpable(ref)) { "队列条目 ref 必须可跳回原文/账行：$ref" }
        require(attempts >= 0) { "重入次数不得为负" }
        require(state != QueueState.RESOLVED || resolutionRef.isNotBlank()) { "已解条目必须带裁定/结果落点" }
        require(resolutionRef.isBlank() || LoopRefs.jumpable(resolutionRef)) { "解决落点必须可跳：$resolutionRef" }
    }

    fun line(): String = "${kind.cn}｜$target｜$summary｜$ref"
}

/** 两队列读写：同一 key 不重复堆；终态退出在队清单；写失败不抛，记 RunLog 后返回 false。 */
internal class LoopQueues(
    private val wsRoot: File,
    private val writeGate: ((QueueKind, String) -> Boolean)? = null,
) {

    private val dir: File = LedgerFiles.dirOf(wsRoot)

    fun fileOf(kind: QueueKind): File = File(dir, kind.file)

    /** 在队错题（待处理/处理中）；已解/驳回已退出队列。 */
    fun wrong(): List<QueueItem> = activeOf(QueueKind.WRONG)

    /** 在队缺口（待处理/处理中）；已解/驳回已退出队列。 */
    fun gap(): List<QueueItem> = activeOf(QueueKind.GAP)

    /** 全部条目最新状态（含终态），用于只读看板与追溯。 */
    fun all(kind: QueueKind): List<QueueItem> = snapshot(kind).values.toList()

    /** 按 key 找最新一条（含终态）。 */
    fun find(kind: QueueKind, key: String): QueueItem? = snapshot(kind).values.lastOrNull { it.key == key }

    @Synchronized
    fun addWrong(
        key: String,
        target: String,
        summary: String,
        ref: String,
        evidence: List<Evidence>,
        time: BItemp,
    ): Boolean = add(QueueKind.WRONG, key, target, summary, ref, evidence, time)

    @Synchronized
    fun addGap(
        key: String,
        target: String,
        summary: String,
        ref: String,
        evidence: List<Evidence>,
        time: BItemp,
    ): Boolean = add(QueueKind.GAP, key, target, summary, ref, evidence, time)

    /** 待处理 → 处理中（仅当条目当前为待处理）；签发新租约并落盘。 */
    @Synchronized
    fun claim(kind: QueueKind, key: String, nowMs: Long): Boolean =
        claimLease(kind, key, nowMs) != null

    /** 认领并返回本次租约令牌（owner/start/expires）；写盘失败或状态不符返回 null。 */
    @Synchronized
    fun claimLease(
        kind: QueueKind,
        key: String,
        nowMs: Long,
        ttlMs: Long = QueueLeasePolicy.TTL_MS,
    ): QueueLease? {
        if (ttlMs <= 0L) return null
        val lease = QueueLease(
            owner = QueueLeasePolicy.OWNER_PREFIX + UUID.randomUUID(),
            startedAtMs = nowMs,
            expiresAtMs = expiryOf(nowMs, ttlMs),
        )
        val ok = move(
            kind, key, QueueState.PROCESSING, nowMs, resolutionRef = "", note = "",
            bumpAttempts = false, lease = lease,
        )
        return if (ok) lease else null
    }

    /** 处理中 → 已解（必须带可跳的裁定/结果落点；传 leaseOwner 时校验当前租约）。 */
    @Synchronized
    fun resolve(
        kind: QueueKind,
        key: String,
        resolutionRef: String,
        nowMs: Long,
        leaseOwner: String = "",
    ): Boolean {
        if (!LoopRefs.jumpable(resolutionRef)) return false
        return move(
            kind, key, QueueState.RESOLVED, nowMs, resolutionRef = resolutionRef, note = "",
            bumpAttempts = false, leaseOwner = leaseOwner, clearLease = true,
        )
    }

    /** 处理中 → 驳回（终态；理由记 note，可选带可跳落点；传 leaseOwner 时校验当前租约）。 */
    @Synchronized
    fun reject(
        kind: QueueKind,
        key: String,
        reason: String,
        nowMs: Long,
        resolutionRef: String = "",
        leaseOwner: String = "",
    ): Boolean {
        if (resolutionRef.isNotBlank() && !LoopRefs.jumpable(resolutionRef)) return false
        return move(
            kind, key, QueueState.REJECTED, nowMs, resolutionRef = resolutionRef, note = reason,
            bumpAttempts = false, leaseOwner = leaseOwner, clearLease = true,
        )
    }

    /** 处理失败：处理中 → 待处理（重新入队），重入次数 +1，note 与 lastFailure 记原因。 */
    @Synchronized
    fun fail(kind: QueueKind, key: String, reason: String, nowMs: Long, leaseOwner: String = ""): Boolean =
        move(
            kind, key, QueueState.PENDING, nowMs, resolutionRef = "", note = reason,
            bumpAttempts = true, leaseOwner = leaseOwner, lease = null,
            lastFailure = reason, clearLease = true,
        )

    /** 回收所有已过期的 PROCESSING 为 PENDING；幂等，不加 attempts、不覆盖 note/lastFailure。 */
    @Synchronized
    fun recoverExpired(nowMs: Long): Int {
        var recovered = 0
        QueueKind.entries.forEach { kind ->
            snapshot(kind).values
                .filter { QueueLeasePolicy.isExpired(it, nowMs) }
                .forEach { item ->
                    val ok = move(
                        kind, item.key, QueueState.PENDING, nowMs, resolutionRef = "", note = null,
                        bumpAttempts = false, lastFailure = null, clearLease = true,
                    )
                    if (ok) recovered++
                }
        }
        return recovered
    }

    private fun add(
        kind: QueueKind,
        key: String,
        target: String,
        summary: String,
        ref: String,
        evidence: List<Evidence>,
        time: BItemp,
    ): Boolean {
        if (snapshot(kind).values.any { it.key == key }) return false
        val item = QueueItem(kind.wire + ":" + key, kind, key, target, summary, ref, evidence, time)
        return append(kind, itemToJson(item).toString())
    }

    private fun expiryOf(startMs: Long, ttlMs: Long): Long =
        if (startMs > Long.MAX_VALUE - ttlMs) Long.MAX_VALUE else startMs + ttlMs

    private fun move(
        kind: QueueKind,
        key: String,
        next: QueueState,
        nowMs: Long,
        resolutionRef: String,
        note: String?,
        bumpAttempts: Boolean,
        leaseOwner: String = "",
        lease: QueueLease? = null,
        lastFailure: String? = null,
        clearLease: Boolean = false,
    ): Boolean {
        val cur = find(kind, key) ?: return false
        if (!cur.state.canGoTo(next)) return false
        if (leaseOwner.isNotBlank() && leaseOwner != cur.leaseOwner) return false
        val updated = cur.copy(
            state = next,
            attempts = if (bumpAttempts) cur.attempts + 1 else cur.attempts,
            resolutionRef = resolutionRef,
            note = note ?: cur.note,
            lastFailure = lastFailure ?: cur.lastFailure,
            leaseOwner = if (clearLease) "" else lease?.owner ?: cur.leaseOwner,
            leaseStartedAtMs = if (clearLease) 0L else lease?.startedAtMs ?: cur.leaseStartedAtMs,
            leaseExpiresAtMs = if (clearLease) 0L else lease?.expiresAtMs ?: cur.leaseExpiresAtMs,
        )
        return append(kind, stateLine(kind, updated, nowMs))
    }

    private fun stateLine(kind: QueueKind, updated: QueueItem, nowMs: Long): String =
        JSONObject()
            .put("v", 1)
            .put("op", "state")
            .put("kind", kind.wire)
            .put("id", updated.id)
            .put("key", updated.key)
            .put("state", updated.state.wire)
            .put("attempts", updated.attempts)
            .put("resRef", updated.resolutionRef)
            .put("note", updated.note)
            .put("lastFailure", updated.lastFailure)
            .put("leaseOwner", updated.leaseOwner)
            .put("leaseStartedAtMs", updated.leaseStartedAtMs)
            .put("leaseExpiresAtMs", updated.leaseExpiresAtMs)
            .put("at", nowMs)
            .toString()

    private fun append(kind: QueueKind, line: String): Boolean {
        if (writeGate != null && !writeGate.invoke(kind, line)) {
            runCatching { RunLog.log("智能闭环：${kind.cn}写盘被闸拦下") }
            return false
        }
        return runCatching {
            val f = fileOf(kind)
            f.parentFile?.mkdirs()
            f.appendText(line + "\n", Charsets.UTF_8)
        }.onFailure {
            runCatching { RunLog.log("智能闭环：${kind.cn}没落上——${it.javaClass.simpleName}: ${it.message}") }
        }.isSuccess
    }

    private fun activeOf(kind: QueueKind): List<QueueItem> = snapshot(kind).values.filter { it.state.active }

    /** 按行折叠：enqueue 行建/盖条目，state 迁移行只在当前状态允许时套用。 */
    private fun snapshot(kind: QueueKind): Map<String, QueueItem> {
        val f = fileOf(kind)
        if (!f.isFile) return emptyMap()
        val lines = runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
        val out = LinkedHashMap<String, QueueItem>()
        lines.forEach { raw -> applyLine(raw, kind, out) }
        return out
    }

    private fun applyLine(raw: String, expect: QueueKind, out: MutableMap<String, QueueItem>) {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val kind = QueueKind.entries.firstOrNull { it.wire == o.optString("kind") } ?: return
        if (kind != expect) return
        if (o.optString("op") == "state") {
            applyTransition(o, kind, out)
            return
        }
        val item = parseItem(o, kind) ?: return
        out[item.id] = item
    }

    private fun applyTransition(o: JSONObject, kind: QueueKind, out: MutableMap<String, QueueItem>) {
        val key = o.optString("key")
        val id = o.optString("id").ifBlank { kind.wire + ":" + key }
        val cur = out[id] ?: out.values.lastOrNull { it.key == key } ?: return
        val next = QueueState.entries.firstOrNull { it.wire == o.optString("state") } ?: return
        if (!cur.state.canGoTo(next)) return
        val resRef = o.optString("resRef")
        if (resRef.isNotBlank() && !LoopRefs.jumpable(resRef)) return
        if (next == QueueState.RESOLVED && resRef.isBlank()) return
        val attempts = o.optInt("attempts", cur.attempts).let { if (it < 0) cur.attempts else it }
        val note = o.optString("note")
        val lastFailure = transitionFailure(o, next, note, cur.lastFailure)
        val lease = leaseFromStateRow(o, next)
        val updated = runCatching {
            cur.copy(
                state = next,
                attempts = attempts,
                resolutionRef = resRef,
                note = note,
                lastFailure = lastFailure,
                leaseOwner = lease.owner,
                leaseStartedAtMs = lease.startedAtMs,
                leaseExpiresAtMs = lease.expiresAtMs,
            )
        }.getOrNull() ?: return
        out[cur.id] = updated
    }

    private fun transitionFailure(o: JSONObject, next: QueueState, note: String, previous: String): String =
        when {
            o.has("lastFailure") -> o.optString("lastFailure")
            next == QueueState.PENDING && note.isNotBlank() -> note
            else -> previous
        }

    /** 新格式按显式租约字段回读；旧格式（无 owner）只用旧 state 行的 at 作旧时间依据，缺时间即过期。 */
    private fun leaseFromStateRow(o: JSONObject, next: QueueState): QueueLease {
        if (next != QueueState.PROCESSING) return QueueLease("", 0L, 0L)
        val owner = o.optString("leaseOwner")
        if (owner.isNotBlank()) {
            val start = o.optLong("leaseStartedAtMs", 0L).coerceAtLeast(0L)
            val rawExpires = o.optLong("leaseExpiresAtMs", 0L)
            val expires = when {
                rawExpires > 0L -> rawExpires
                start > 0L -> expiryOf(start, QueueLeasePolicy.TTL_MS)
                else -> 0L
            }
            return QueueLease(owner, start, expires)
        }
        val legacyStart = o.optLong("at", 0L).coerceAtLeast(0L)
        val legacyExpires = if (legacyStart > 0L) expiryOf(legacyStart, QueueLeasePolicy.TTL_MS) else 0L
        return QueueLease("", legacyStart, legacyExpires)
    }

    private fun parseItem(o: JSONObject, kind: QueueKind): QueueItem? {
        val key = o.optString("key")
        val target = o.optString("target")
        val summary = o.optString("summary")
        val ref = o.optString("ref")
        if (key.isBlank() || target.isBlank() || summary.isBlank() || !LoopRefs.jumpable(ref)) return null
        val state = QueueState.entries.firstOrNull { it.wire == o.optString("state") } ?: QueueState.PENDING
        val resRef = o.optString("resRef")
        if (resRef.isNotBlank() && !LoopRefs.jumpable(resRef)) return null
        if (state == QueueState.RESOLVED && resRef.isBlank()) return null
        val lease = leaseFromStateRow(o, state)
        return runCatching {
            QueueItem(
                id = o.optString("id").ifBlank { kind.wire + ":" + key },
                kind = kind,
                key = key,
                target = target,
                summary = summary,
                ref = ref,
                evidence = LoopLedger.evidenceFrom(o.optJSONArray("ev")),
                time = BItemp(o.optLong("valid", 0L), o.optLong("tx", 0L)),
                state = state,
                attempts = o.optInt("attempts", 0).coerceAtLeast(0),
                resolutionRef = resRef,
                note = o.optString("note"),
                lastFailure = o.optString("lastFailure"),
                leaseOwner = lease.owner,
                leaseStartedAtMs = lease.startedAtMs,
                leaseExpiresAtMs = lease.expiresAtMs,
            )
        }.getOrNull()
    }

    private fun itemToJson(item: QueueItem): JSONObject = JSONObject()
        .put("v", 1)
        .put("id", item.id)
        .put("kind", item.kind.wire)
        .put("key", item.key)
        .put("target", item.target)
        .put("summary", item.summary)
        .put("ref", item.ref)
        .put("ev", LoopLedger.evidenceToJson(item.evidence))
        .put("valid", item.time.validTimeMs)
        .put("tx", item.time.transactionTimeMs)
        .put("state", item.state.wire)
        .put("attempts", item.attempts)
        .put("resRef", item.resolutionRef)
        .put("note", item.note)
        .put("lastFailure", item.lastFailure)
}
