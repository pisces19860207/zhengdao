// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百九十九批 · Wish 转正事务凭据（跨落盘点防重／可恢复）。
// 转正不是一次写盘：正式文件（技能正文／产物稿／草稿章）＋业务账（技能审计／产物台账）
// ＋机器账（许愿/_流水线.jsonl 的 PROMOTED 行）各自独立落盘，任何一步都可能失败。
// 本件按**稳定事件键**在盘上留一份 INTENT→COMMIT 凭据：
//   · 首次 begin 就把正式文件落点冻在凭据里——重试永远写同一个落点，不会因序号递增造出重复正式文件；
//   · 每一步成功后立刻把进度写回凭据——故障后重跑跳过已完成步，不重复记业务账；
//   · 机器账 PROMOTED 行带同一事件键（WishLedger.entry.eventKey）——流水线据此去重，
//     不会出现「两行 PROMOTED」或「对外报成功但盘上缺件」。
// 落点 `<工作区>/许愿/_转正事务/<sha256(eventKey)前24位>.json`，跟许愿账同目录、不进产物目录。
package com.example.zhengdao.baopu.wish

import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** 一份转正事务的盘上凭据（字段名固定；读旧凭据缺字段按缺省值）。 */
internal data class WishPromoteReceipt(
    val eventKey: String,
    val wishId: String,
    val product: String,
    /** 相对工作区的正式文件落点；首次 begin 冻结，后续重试只认它。 */
    val target: String,
    val formalDone: Boolean = false,
    val ledgerDone: Boolean = false,
    val machineDone: Boolean = false,
    /** INTENT 建立时刻（毫秒）：业务账去重的时间下界。 */
    val createdAtMs: Long = 0L,
    val note: String = "",
) {
    /** 正式文件＋业务账都落地（机器账由 WishPipeline 在确认这两步后才落并提交）。 */
    val deliverablesDone: Boolean get() = formalDone && ledgerDone

    /** 三步全齐——只有这时对外才算转正完成。 */
    val committed: Boolean get() = deliverablesDone && machineDone
}

/** 转正事务凭据的读写口（纯 IO 壳；判据在调用方与测试矩阵）。 */
internal object WishPromoteTx {

    const val DIR_NAME = "_转正事务"
    const val KEY_PREFIX = "wish-promote|"

    /** 稳定事件键：wishId 在 submit 时生成并落账，进程重启仍可复算。 */
    fun keyOf(wishId: String): String = KEY_PREFIX + wishId

    fun fileIn(workspace: File, eventKey: String): File =
        File(File(File(workspace, WishLedger.DIR_NAME), DIR_NAME), "${digest(eventKey)}.json")

    fun read(workspace: File, eventKey: String): WishPromoteReceipt? {
        val f = fileIn(workspace, eventKey)
        if (!f.isFile) return null
        val o = runCatching { JSONObject(f.readText(Charsets.UTF_8)) }.getOrNull() ?: return null
        val key = o.optString("eventKey")
        if (key != eventKey) return null
        return WishPromoteReceipt(
            eventKey = key,
            wishId = o.optString("wishId"),
            product = o.optString("product"),
            target = o.optString("target"),
            formalDone = o.optBoolean("formalDone"),
            ledgerDone = o.optBoolean("ledgerDone"),
            machineDone = o.optBoolean("machineDone"),
            createdAtMs = o.optLong("createdAtMs", 0L),
            note = o.optString("note"),
        ).takeIf { it.wishId.isNotBlank() && it.product.isNotBlank() && it.target.isNotBlank() }
    }

    /**
     * 首次落 INTENT（冻结 [target]）；凭据已存在时核对事件身份与落点一致后返回旧凭据。
     * 凭据写不进去 ⇒ 返回 null，调用方**一个落盘点都不许动**。
     */
    fun begin(
        workspace: File,
        eventKey: String,
        wishId: String,
        product: WishProduct,
        target: String,
        nowMs: Long,
    ): WishPromoteReceipt? {
        val existing = read(workspace, eventKey)
        if (existing != null) {
            if (existing.wishId != wishId || existing.product != product.name || existing.target != target) {
                return null
            }
            return existing
        }
        val fresh = WishPromoteReceipt(eventKey, wishId, product.name, target, createdAtMs = nowMs)
        return if (write(workspace, fresh)) fresh else null
    }

    /** 全量写回凭据（同一事件键永远同一个文件，覆盖即追加进度，不建第二份）。 */
    fun write(workspace: File, receipt: WishPromoteReceipt): Boolean = runCatching {
        val o = JSONObject()
            .put("eventKey", receipt.eventKey)
            .put("wishId", receipt.wishId)
            .put("product", receipt.product)
            .put("target", receipt.target)
            .put("formalDone", receipt.formalDone)
            .put("ledgerDone", receipt.ledgerDone)
            .put("machineDone", receipt.machineDone)
            .put("createdAtMs", receipt.createdAtMs)
            .put("note", receipt.note)
        val f = fileIn(workspace, receipt.eventKey)
        f.parentFile?.mkdirs()
        f.writeText(o.toString() + "\n", Charsets.UTF_8)
        true
    }.getOrDefault(false)

    /** 盘上正式文件是否真在（凭据说完成不算，认盘）。 */
    fun formalPresent(workspace: File, receipt: WishPromoteReceipt): Boolean {
        val f = File(workspace, receipt.target)
        return f.isFile
    }

    private fun digest(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(24)
}
