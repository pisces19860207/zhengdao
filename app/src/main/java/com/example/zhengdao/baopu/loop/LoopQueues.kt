// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 错题 / 缺口 两队列（物理分本，混装即拒读）。
//
// 错题＝判错 / 被否（CONFLICT）；缺口＝UNKNOWN 待补。两队列只有各自的写入入口与各自的
// 文件（错题队列.jsonl / 缺口队列.jsonl），读方也只认自己那本、对不上 kind 的行直接跳过。
// 每条必须带可跳 ref（回原文或账行），没有落点的条目写不进来。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONObject

/** 两队列的闭集：文件分开，kind 绑定文件。 */
internal enum class QueueKind(val wire: String, val file: String, val cn: String) {
    WRONG("wrong", LedgerFiles.WRONG, "错题队列"),
    GAP("gap", LedgerFiles.GAP, "缺口队列"),
}

/** 队列一条：带目标、摘要、可跳 ref 与两边/原始证据。 */
internal data class QueueItem(
    val id: String,
    val kind: QueueKind,
    val key: String,
    val target: String,
    val summary: String,
    val ref: String,
    val evidence: List<Evidence>,
    val time: BItemp,
) {
    init {
        require(key.isNotBlank() && target.isNotBlank() && summary.isNotBlank()) { "队列条目不得为空" }
        require(LoopRefs.jumpable(ref)) { "队列条目 ref 必须可跳回原文/账行：$ref" }
    }

    fun line(): String = "${kind.cn}｜$target｜$summary｜$ref"
}

/** 两队列读写：同一 key 未结不重复堆；写失败不抛，记 RunLog 后返回 false。 */
internal class LoopQueues(private val wsRoot: File) {

    private val dir: File = LedgerFiles.dirOf(wsRoot)

    fun fileOf(kind: QueueKind): File = File(dir, kind.file)

    fun wrong(): List<QueueItem> = read(QueueKind.WRONG)

    fun gap(): List<QueueItem> = read(QueueKind.GAP)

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

    private fun add(
        kind: QueueKind,
        key: String,
        target: String,
        summary: String,
        ref: String,
        evidence: List<Evidence>,
        time: BItemp,
    ): Boolean {
        if (read(kind).any { it.key == key }) return false
        val item = QueueItem(kind.wire + ":" + key, kind, key, target, summary, ref, evidence, time)
        val f = fileOf(kind)
        return runCatching {
            f.parentFile?.mkdirs()
            f.appendText(itemToJson(item).toString() + "\n", Charsets.UTF_8)
        }.onFailure {
            RunLog.log("智能闭环：${kind.cn}没落上——${it.javaClass.simpleName}: ${it.message}")
        }.isSuccess
    }

    private fun read(kind: QueueKind): List<QueueItem> {
        val f = fileOf(kind)
        if (!f.isFile) return emptyList()
        val lines = runCatching { f.readLines(Charsets.UTF_8) }.getOrDefault(emptyList())
        return lines.mapNotNull { parse(it, kind) }
    }

    private fun parse(raw: String, expect: QueueKind): QueueItem? {
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val kind = QueueKind.entries.firstOrNull { it.wire == o.optString("kind") } ?: return null
        if (kind != expect) return null
        val key = o.optString("key")
        val target = o.optString("target")
        val summary = o.optString("summary")
        val ref = o.optString("ref")
        if (key.isBlank() || target.isBlank() || summary.isBlank() || !LoopRefs.jumpable(ref)) return null
        return QueueItem(
            id = o.optString("id"),
            kind = kind,
            key = key,
            target = target,
            summary = summary,
            ref = ref,
            evidence = LoopLedger.evidenceFrom(o.optJSONArray("ev")),
            time = BItemp(o.optLong("valid", 0L), o.optLong("tx", 0L)),
        )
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
}