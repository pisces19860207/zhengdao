// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十七批 · reservoir 会话状态独立版本化落盘（R11＋R3 游标持久化）。
//
// 落盘内容（每会话）：游标 lastEventId、压缩 carry（vQ/traceQ/计数）、lastAccessMs；
// 文件 `<状态目录>/reservoir状态.json`（与 776 事件账同目录，**与 1470 的 `脑影状态.json`
// 及 ShadowCarry/ShadowCarryFormat 完全分开**，不共用文件名/格式/读写器）。
// 纪律：
//   · 版本号唯一真源 [CURRENT_VERSION]；版本不符/顶层坏 JSON/全部会话坏 ⇒ 原文件隔离为 `.bad`；
//   · 单会话坏档（数组长度不符/Base64 坏/n 不在闭集/计数为负）只丢该会话，其余照常恢复；
//   · TTL=[STATE_TTL_MS]（30 天）：整档 savedAtMs 过期删文件；逐会话 lastAccessMs 过期清理；
//     nowMs<0 表示不判过期（旧调用/测试口径），此时 savedAtMs 写 0；
//   · 写盘：同目录唯一临时文件 → 原子替换（ATOMIC_MOVE 不支持退 REPLACE_EXISTING），失败不抛；
//     读盘失败保留原文件并隔离（不拿空态覆盖旧档以外的路径）。
package com.example.zhengdao.baopu.reservoirpersist

import com.example.zhengdao.baopu.reservoir.ReservoirCarry
import com.example.zhengdao.baopu.reservoir.ReservoirParams
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject

/** 单会话持久化记录：游标可独立于 carry 存在（全安静轮也推进游标）。 */
internal data class ReservoirPersistedSession(
    val session: String,
    val cursor: String?,
    val carry: ReservoirCarry?,
    val lastAccessMs: Long,
)

internal enum class ReservoirLoadStatus { ABSENT, VALID, CORRUPT_QUARANTINED, EXPIRED }

internal data class ReservoirLoadResult(
    val status: ReservoirLoadStatus,
    val sessions: List<ReservoirPersistedSession>,
    val dropped: Int = 0,
)

internal class ReservoirStateStore(val dir: File) {

    val file: File get() = File(dir, FILE_NAME)
    val badFile: File get() = File(dir, FILE_NAME + BAD_SUFFIX)

    /** 读档：四态 ABSENT / VALID / CORRUPT_QUARANTINED / EXPIRED；坏档隔离不抛。 */
    fun load(nowMs: Long, ttlMs: Long = STATE_TTL_MS): ReservoirLoadResult {
        if (!file.isFile) return ReservoirLoadResult(ReservoirLoadStatus.ABSENT, emptyList())
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return quarantineResult()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return quarantineResult()
        val version = (root.opt("version") as? Number)?.toInt()
        if (version != CURRENT_VERSION) return quarantineResult()
        val savedAt = (root.opt("savedAtMs") as? Number)?.toLong() ?: 0L
        if (isExpired(savedAt, nowMs, ttlMs)) {
            file.delete()
            return ReservoirLoadResult(ReservoirLoadStatus.EXPIRED, emptyList())
        }
        val raw = root.optJSONArray("sessions") ?: return quarantineResult()
        return parseSessions(raw, nowMs, ttlMs)
    }

    /** 写档：原子替换；过期会话/空会话（无 carry 且无游标）自动剔除；失败返回 false 不抛。 */
    fun save(sessions: List<ReservoirPersistedSession>, nowMs: Long, ttlMs: Long = STATE_TTL_MS): Boolean {
        val live = sessions
            .filter { it.carry != null || it.cursor != null }
            .filter { !isExpired(it.lastAccessMs, nowMs, ttlMs) }
            .sortedBy { it.session }
        val root = JSONObject()
        root.put("version", CURRENT_VERSION)
        root.put("savedAtMs", if (nowMs >= 0L) nowMs else 0L)
        val arr = JSONArray()
        for (s in live) arr.put(sessionJson(s))
        root.put("sessions", arr)
        return writeAtomic(root.toString())
    }

    /** 删状态文件（过期清理用）。 */
    fun delete(): Boolean = file.delete()

    private fun parseSessions(raw: JSONArray, nowMs: Long, ttlMs: Long): ReservoirLoadResult {
        val kept = ArrayList<ReservoirPersistedSession>()
        val seen = HashSet<String>()
        var dropped = 0
        for (i in 0 until raw.length()) {
            val o = raw.opt(i) as? JSONObject
            val parsed = if (o == null) null else runCatching { sessionOf(o) }.getOrNull()
            if (parsed == null || !seen.add(parsed.session) || isExpired(parsed.lastAccessMs, nowMs, ttlMs)) {
                dropped++
                continue
            }
            kept += parsed
        }
        if (raw.length() > 0 && kept.isEmpty() && dropped > 0) return quarantineResult()
        return ReservoirLoadResult(ReservoirLoadStatus.VALID, kept, dropped)
    }

    private fun sessionOf(o: JSONObject): ReservoirPersistedSession? {
        val session = o.getString("session").trim()
        if (session.isEmpty()) return null
        val cursor = if (o.isNull("cursor")) null else o.getString("cursor").ifBlank { null }
        val lastAccess = if (o.has("lastAccessMs")) o.getLong("lastAccessMs") else 0L
        if (lastAccess < 0L) return null
        val carry = if (o.isNull("carry")) null else carryOf(o.getJSONObject("carry"))
        return ReservoirPersistedSession(session, cursor, carry, lastAccess)
    }

    private fun carryOf(o: JSONObject): ReservoirCarry {
        val n = o.getInt("n")
        require(ReservoirParams.support(n)) { "carry 规模非法：$n" }
        val totalSteps = o.getLong("totalSteps")
        val windows = o.getInt("windows")
        val active = o.getLong("activeEvents")
        val quiet = o.getLong("quietEvents")
        require(totalSteps >= 0L && windows >= 0 && active >= 0L && quiet >= 0L) { "carry 计数越界" }
        return ReservoirCarry(
            n = n,
            vQ = decode(o.getString("v"), n),
            traceQ = decode(o.getString("trace"), n),
            windowSteps = o.getInt("windowSteps"),
            totalSteps = totalSteps,
            windows = windows,
            activeEvents = active,
            quietEvents = quiet,
        )
    }

    private fun decode(text: String, n: Int): ByteArray {
        val bytes = Base64.getDecoder().decode(text)
        require(bytes.size == n) { "数组长度=${bytes.size} 须 $n" }
        return bytes
    }

    private fun sessionJson(s: ReservoirPersistedSession): JSONObject {
        val o = JSONObject()
        o.put("session", s.session)
        o.put("cursor", s.cursor ?: JSONObject.NULL)
        o.put("lastAccessMs", s.lastAccessMs)
        val c = s.carry
        if (c == null) {
            o.put("carry", JSONObject.NULL)
            return o
        }
        val co = JSONObject()
        co.put("n", c.n)
        co.put("windowSteps", c.windowSteps)
        co.put("totalSteps", c.totalSteps)
        co.put("windows", c.windows)
        co.put("activeEvents", c.activeEvents)
        co.put("quietEvents", c.quietEvents)
        co.put("v", Base64.getEncoder().encodeToString(c.vQ))
        co.put("trace", Base64.getEncoder().encodeToString(c.traceQ))
        o.put("carry", co)
        return o
    }

    private fun writeAtomic(text: String): Boolean {
        val tmp = File(dir, "$FILE_NAME.tmp.$nonce-${seq.incrementAndGet()}")
        val ok = runCatching {
            dir.mkdirs()
            tmp.writeText(text, Charsets.UTF_8)
            replace(tmp, file)
            true
        }.getOrDefault(false)
        if (!ok) runCatching { tmp.delete() }
        return ok
    }

    private fun replace(tmp: File, target: File) {
        val atomic = runCatching {
            Files.move(
                tmp.toPath(), target.toPath(),
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
            )
        }.isSuccess
        if (!atomic) Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun quarantine(): Boolean {
        if (!file.isFile) return false
        return runCatching {
            dir.mkdirs()
            Files.move(file.toPath(), badFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        }.getOrDefault(false)
    }

    private fun quarantineResult(): ReservoirLoadResult {
        quarantine()
        return ReservoirLoadResult(ReservoirLoadStatus.CORRUPT_QUARANTINED, emptyList())
    }

    private fun isExpired(atMs: Long, nowMs: Long, ttlMs: Long): Boolean =
        nowMs >= 0L && atMs > 0L && nowMs - atMs > ttlMs

    companion object {
        const val FILE_NAME = "reservoir状态.json"
        const val BAD_SUFFIX = ".bad"
        const val CURRENT_VERSION = 1
        const val STATE_TTL_MS = 30L * 24 * 60 * 60 * 1000L
        const val NO_TIME = -1L

        private val nonce: String = UUID.randomUUID().toString().replace("-", "")
        private val seq = AtomicLong(0L)
    }
}
