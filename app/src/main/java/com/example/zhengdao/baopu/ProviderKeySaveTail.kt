// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十一批 · Key 写回「尾部」与读改写的 Context-free 内核（JVM 直测）。
//
// 病根（1341 派工单，ProviderPrefs.kt 逐行核过，基线 ade1548c8）：
//   ① saveKeyPool 密文走 commitPut（有落盘确认），旧明文两格却走 p.edit{remove}（apply 异步）
//      ⇒ 磁盘上旧明文可能还在；「密文已存」与「明文已清」被合并成一个「保存成功」。
//   ② addKey/removeKey/setKeyDisabled/rotateAfterFailure 都是先读(keyPoolRead)后写(saveKeyPool)，
//      KEY_LOCK 只在 saveKeyPool 里 ⇒ 读在锁外 ⇒ 并发两路 add 后写覆盖先写、丢一把。
//   ③ migrateAllPlaintextKeys 两处账本 commitPut 返回值没检查 ⇒ 「账本已记」不成立、报告看不出来。
//
// 本文件只做判定与可注入夹具：不碰 Context、不碰 Keystore、不记日志，全部 internal
// （顶层声明全 internal ⇒ 公开面零变化，硬规七）。加密算法一字不动，仍在 ProviderKeyCipher。
package com.example.zhengdao.baopu

import java.util.concurrent.CyclicBarrier

/**
 * 一次写回的两件**独立**的事——绝不合并成一个「保存成功」布尔。
 *
 * 条铁律：「密文已存」与「明文已清」是两件事。commitPut 成功只说明密文进了磁盘，
 * 旧明文两格是否抹干净要靠各自的 commitRemove 布尔；任一为 false 就是「明文清理未确认」。
 */
internal data class KeySaveOutcome(
    val cipherCommitted: Boolean,
    val plaintextCleared: Boolean,
)

/** 分别记的一条回执（只记档位，不含 Key 原文）。 */
internal enum class SaveNote {
    CIPHER_SAVED,           // 密文已存（commit 确认）
    PLAINTEXT_UNCONFIRMED,  // 明文清理未确认（commitRemove 未确认）
    FULLY_SETTLED,          // 两件都落定
}

internal object ProviderKeySaveTail {

    /**
     * 两格明文都要 commitRemove 确认才算「明文已清」；一格失败即未清。
     * F1：删除失败仍报全部成功 ⇒ [allSettled] 判据红。
     */
    fun outcome(cipherCommitted: Boolean, legacyClear: Boolean, poolClear: Boolean): KeySaveOutcome =
        KeySaveOutcome(cipherCommitted, legacyClear && poolClear)

    /**
     * 「全部落定」只在两件事都确认时成立。
     * 坏实现把「密文已存」当成「保存成功」⇒ 明文失败被吞 ⇒ 本判据必须咬住。
     */
    fun allSettled(o: KeySaveOutcome): Boolean = o.cipherCommitted && o.plaintextCleared

    /**
     * 分别记：两件事各自一条回执，而不是合起来一个 bool。
     * - 密文已存 ⇒ CIPHER_SAVED（单列，绝不代替「明文已清」）；
     * - 明文清理未确认 ⇒ PLAINTEXT_UNCONFIRMED；
     * - 只有两件都成立才额外记 FULLY_SETTLED。
     */
    fun notes(o: KeySaveOutcome): List<SaveNote> {
        val out = mutableListOf<SaveNote>()
        if (o.cipherCommitted) out += SaveNote.CIPHER_SAVED
        if (!o.plaintextCleared) out += SaveNote.PLAINTEXT_UNCONFIRMED
        if (allSettled(o)) out += SaveNote.FULLY_SETTLED
        return out
    }

    /**
     * 账本两处 commitPut（开跑 INCOMPLETE / 收尾 COMPLETE）都要确认。
     * 任一失败 ⇒ 报告里必须看得出「账本未落」，不许因为「账本只是账本」就静默。
     * F4：账本失败无记录 ⇒ 本判据红。
     */
    fun ledgerCommitted(startCommitted: Boolean, finishCommitted: Boolean): Boolean =
        startCommitted && finishCommitted

    /**
     * 1348：一次写回的三态归纳——展示层唯一口径，不再让 UI 自己拿两个布尔拼文案。
     *
     * 三态恰好覆盖 outcome 的全部有效组合（cipherCommitted=false 时 plaintextCleared
     * 恒为 false，因为薄壳在 commitPut 失败处 early return）：
     * - [CIPHER_MISSING] 密文未存（写失败，Key 根本没落盘）；
     * - [CIPHER_ONLY] 密文已存、旧明文未清（Key 可用，但残留待补清）；
     * - [FULLY_SETTLED] 全部落定。
     *
     * 这是「归纳/映射」，不是第二套判据：真值仍只有 [KeySaveOutcome] 那两个布尔，
     * 判定仍走 [allSettled]；这里只把它们翻成用户能读懂的三档。
     */
    internal fun tierOf(o: KeySaveOutcome): KeySaveTier = when {
        !o.cipherCommitted -> KeySaveTier.CIPHER_MISSING
        !o.plaintextCleared -> KeySaveTier.CIPHER_ONLY
        else -> KeySaveTier.FULLY_SETTLED
    }

    /** 是否真正持久化（密文落盘）——四个写口 Boolean 返回值的唯一依据。 */
    internal fun persisted(o: KeySaveOutcome): Boolean = o.cipherCommitted

    /**
     * 1348 三态人话：不含任何 Key 原文，只说落盘状态。
     * UI 显示 [notice]；失败态明确告诉用户「没保存成功、请重试」，不许再说成功。
     */
    internal fun notice(tier: KeySaveTier): String = when (tier) {
        KeySaveTier.CIPHER_MISSING ->
            "Key 没能存进本机：加密写入失败，这次没有保存成功，请重试。"
        KeySaveTier.CIPHER_ONLY ->
            "Key 已加密保存，但旧明文还没清干净；下次启动会自动补清。"
        KeySaveTier.FULLY_SETTLED ->
            "Key 已安全保存到本机。"
    }

    /** 便捷：从 outcome 直接出文案，UI 调用这一条即可。 */
    internal fun noticeOf(o: KeySaveOutcome): String = notice(tierOf(o))
}

/** 1348：一次 Key 写回对用户可见的三态（详见 [ProviderKeySaveTail.tierOf]）。 */
internal enum class KeySaveTier {
    CIPHER_MISSING,      // 密文未存
    CIPHER_ONLY,         // 密文已存·明文未清
    FULLY_SETTLED,       // 全部落定
}

/**
 * Key 池的一格（Context-free，仅供 JVM 并发夹具用）：模拟四个写方法的读—算—写。
 *
 * 真机的池子在 SP，JVM 不可实例化（同 ProviderPrefs 文件头教训）；这里用内存 cell
 * 复刻同一结构，专咬「读在锁外 ⇒ 并发丢一把」。
 */
internal class KeyPoolCell(initial: List<String> = emptyList()) {

    private val lock = Any()
    private var keys: List<String> = initial.toList()

    /** 正解：读—算—写全程持同一把锁。 */
    fun addLocked(key: String): Boolean = synchronized(lock) {
        val read = keys          // 读
        keys = read + key        // 算 + 写（在锁内）
        true
    }

    /** 坏解夹具（F3 对照）：读在锁外、写才进锁——复刻病根②的丢写窗口。 */
    fun addReadOutsideLock(key: String, barrier: CyclicBarrier): Boolean {
        val read = keys          // 读在锁外
        barrier.await()          // 两路都读完，放大交错
        return synchronized(lock) { keys = read + key; true }
    }

    fun snapshot(): List<String> = synchronized(lock) { keys.toList() }
}
