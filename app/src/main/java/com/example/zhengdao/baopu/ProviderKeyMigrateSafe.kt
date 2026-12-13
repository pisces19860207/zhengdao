// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十九批 · Key 迁移**安全内核**（Context-free，JVM 直测）。
//
// 病根（1329 派工单，main 已核实）：1304 的迁移用 AndroidX `edit {}`——它走
// `apply()`（异步落盘），紧接着的 `getString()` 读到的是**进程内存新值**，回读一致
// 根本不代表落盘；密文与旧明文又分处两个 SP 文件、无事务。崩在中间就是
// 「旧明文已删（落盘）+ 新密文未落盘」⇒ 丢 Key。`saveKeyPool()` 同序，日常保存也有险。
// 第二个 P0：Application 起后台线程跑全量迁移，与用户改 Key 无共用锁 ⇒
// 「迁移读旧 → 用户存新 → 迁移写回旧」⇒ 旧覆盖新。
//
// 本文件只做判定与流程编排：不碰 Context、不碰 Keystore、不记日志，全部接口注入。
// 真机薄壳在 ProviderPrefs（commit 落盘 + 统一串行闸门），JVM 单测用内存假件跑五件事：
// ① 持久化确认（commit 的 boolean）② 删明文在确认之后 ③ 迁移账本可恢复
// ④ 串行化/revision 双保险 ⑤ 返回计数 + 失败只记类型不记 Key 原文。
// 加密算法（AES-GCM / KeyStore / 别名分工）一行不动，仍全在 ProviderKeyCipher。
package com.example.zhengdao.baopu

/**
 * 一格写入的**持久化确认**结果——Android `SharedPreferences.commit()` 的布尔折叠。
 *
 * 与 `apply()` 的根本差别：commit 返回 true 表示数据已真正写进磁盘；apply 只保证
 * 进程内存可见（回读能读到新值），落盘是异步的，中途被杀就丢。判据只认 [CONFIRMED]。
 */
internal enum class KeyPersist {
    CONFIRMED,
    FAILED,
}

/** 失败类型——只记「哪一步失败」，**永不携带 Key 原文**（R5 脱敏）。 */
internal enum class KeyFailKind {
    ENCRYPT,
    PERSIST,
    DECRYPT,
}

/** 一格迁移的三种去向（计数用，[SKIPPED] = revision 变了，主动不覆盖）。 */
internal enum class SlotResult {
    MIGRATED,
    SKIPPED,
    FAILED,
}

/** 一条失败账：slot 是 SP 键名（如 `user_keys_deepseek`），不是 Key 原文。 */
internal data class KeyFail(val slot: String, val kind: KeyFailKind)

/** 三档计数（成功 / 跳过 / 失败），R5「不许静默吞」的落点。 */
internal data class KeyTally(var migrated: Int = 0, var skipped: Int = 0, var failed: Int = 0) {
    fun total(): Int = migrated + skipped + failed
}

/**
 * 一次全量迁移的可观察结果：计数 + 脱敏失败账 + 是否从「未完成迁移」续跑。
 * 调用方（ZhengdaoApp）据此记一行计数日志——只记档位与数量，不记任何 Key 原文。
 */
internal data class KeyMigrationReport(
    val tally: KeyTally,
    val failures: List<KeyFail>,
    val resumedIncomplete: Boolean,
    /**
     * 1341③：开跑/收尾两处账本 commitPut 的落盘确认。
     * false = 账本没写成，「账本已记」不成立——报告必须看得出来，不许静默。
     */
    val ledgerCommitted: Boolean = true,
)

/**
 * 一格迁移的注入点（Context-free）。真机薄壳把 commit / 解密 / 删明文接进来；
 * JVM 假件用两张 map 模拟「内存可见层」与「磁盘层」的分离，专门咬 apply 的假确认。
 */
internal data class KeySlotOps(
    /** R8：写入前再问一次 revision；与捕获值不同 ⇒ 有人改过，放弃写回。 */
    val currentRevision: () -> Long,
    /** 可能抛异常（Keystore 暂不可用）。 */
    val encrypt: (String) -> String,
    /** 必须返回 commit() 的真实布尔（同步落盘确认），不是 apply。 */
    val persist: (String, String) -> KeyPersist,
    /** 从**已落盘层**读回（真机 = commit 之后再 getString；假件 = disk map）。 */
    val persistedRead: (String) -> String?,
    /** 可能抛异常。 */
    val decrypt: (String) -> String,
    /** 抹旧明文，仅在持久化确认 + 回读逐字一致后才调用。 */
    val erase: (String) -> Unit,
)

/** 一格迁移的可观察去向（结果 + 失败类型，无原文）。 */
internal data class SlotOutcome(val result: SlotResult, val failure: KeyFailKind? = null)

/** 迁移账本：中途被杀停在 INCOMPLETE，下次启动据此标「未完成迁移」并重跑（R3/R7）。 */
internal data class KeyMigrateLedger(val total: Int, val done: Int, val complete: Boolean) {
    /** 线值：`KML1|<total>|<done>|<0/1>`，纯字符串，不进日志、不含原文。 */
    fun encode(): String = "$PREFIX|$total|$done|${if (complete) "1" else "0"}"

    companion object {
        const val KEY = "zhengdao_key_migrate_ledger_v1"
        const val PREFIX = "KML1"

        /** 解析坏值返回 null（当没账本处理，不许猜）。 */
        fun decode(value: String?): KeyMigrateLedger? {
            if (value == null) return null
            val parts = value.split("|")
            if (parts.size != 4 || parts[0] != PREFIX) return null
            val total = parts[1].toIntOrNull() ?: return null
            val done = parts[2].toIntOrNull() ?: return null
            val complete = parts[3] == "1"
            if (total < 0 || done < 0 || done > total) return null
            return KeyMigrateLedger(total, done, complete)
        }
    }
}

/**
 * Key 迁移安全内核——五件事的全部机器判据。
 *
 * 任何一条判据都既能喂坏例子（变异必须红）、也能对真流程断言干净；这是防「恒真绿灯」
 * 的硬要求，`ProviderKeyMigrateSafeTest` 里四夹具逐条自证。
 */
internal object ProviderKeyMigrateSafe {

    /**
     * ①⑥ 是否允许抹旧明文：**持久化确认**且回读逐字一致，两个条件缺一不可。
     *
     * 变异点：把 `persist == CONFIRMED` 去掉（只看 roundTrip）⇒ F1 咬住；
     * 把 roundTrip 去掉 ⇒ 回读失败也会抹 ⇒ F2/F1 咬住。
     */
    fun mayErase(persist: KeyPersist, roundTripSame: Boolean): Boolean =
        persist == KeyPersist.CONFIRMED && roundTripSame

    /**
     * ② 顺序判据：动作序列里 `ERASE_LEGACY` 之前必须先有 `PERSIST_CONFIRMED`。
     * 只看「有没有 erase」不够——「先删后写」也必须红。
     */
    fun eraseBeforeConfirm(ops: List<String>): Boolean {
        val erase = ops.indexOfFirst { it == "ERASE_LEGACY" }
        val confirm = ops.indexOfFirst { it == "PERSIST_CONFIRMED" }
        return erase >= 0 && (confirm < 0 || erase < confirm)
    }

    /**
     * ④ revision 判据：捕获值与当前值相等才允许写回。用户在这期间存了新 Key
     * 会 bump revision ⇒ 不等 ⇒ [SlotResult.SKIPPED]，旧值绝不覆盖新值。
     */
    fun revisionStable(captured: Long, current: Long): Boolean = captured == current

    /** ⑤ 失败分类：只按异常类型落账，输入原文不进返回值。 */
    fun classify(t: Throwable): KeyFailKind = when (t) {
        is java.io.IOException -> KeyFailKind.PERSIST
        is IllegalStateException -> KeyFailKind.ENCRYPT
        is IllegalArgumentException -> KeyFailKind.DECRYPT
        else -> KeyFailKind.ENCRYPT
    }

    // ── ③⑦ 迁移账本 ────────────────────────────────────────────────────────

    /** 开始一轮迁移：total 格、0 完成、未完成。 */
    fun ledgerStart(total: Int): KeyMigrateLedger = KeyMigrateLedger(total, 0, false)

    /** 一格结束：成功才 +1。 */
    fun ledgerAdvance(cur: KeyMigrateLedger, ok: Boolean): KeyMigrateLedger =
        cur.copy(done = cur.done + if (ok) 1 else 0)

    /** 一轮正常收尾：标记完成。 */
    fun ledgerFinish(cur: KeyMigrateLedger): KeyMigrateLedger =
        cur.copy(done = cur.total, complete = true)

    /** 重启时是否要标「未完成迁移」：坏账本/没账本按没跑过处理（不当未完成）。 */
    fun isIncomplete(value: String?): Boolean =
        KeyMigrateLedger.decode(value)?.let { !it.complete || it.done < it.total } ?: false

    // ── 核心流程编排 ────────────────────────────────────────────────────────

    /**
     * 迁移一格的可执行流程（真机薄壳与 JVM 假件共用同一份逻辑）。
     *
     * 顺序被本函数钉死：先查 revision → 加密 → **commit 确认** → 从磁盘层回读解密 →
     * 逐字一致且已确认，才 `ERASE_LEGACY`。任何一步失败都保留明文（不丢 Key）。
     *
     * @param capturedRevision 进入本次迁移时捕获的 revision（R8）
     * @param plain 旧明文原文（只在内存里传，绝不写日志）
     * @param ops 操作序列输出，供 R2 顺序断言
     */
    fun migrateSlot(
        slot: String,
        plain: String,
        capturedRevision: Long,
        ops: KeySlotOps,
        trace: MutableList<String>,
    ): SlotOutcome {
        if (!revisionStable(capturedRevision, ops.currentRevision())) {
            trace += "SKIP_REVISION"
            return SlotOutcome(SlotResult.SKIPPED)
        }
        val enc = try {
            ops.encrypt(plain)
        } catch (t: Throwable) {
            trace += "FAIL_ENCRYPT"
            return SlotOutcome(SlotResult.FAILED, classify(t))
        }
        val persist = try {
            ops.persist(slot, enc)
        } catch (t: Throwable) {
            trace += "FAIL_PERSIST"
            return SlotOutcome(SlotResult.FAILED, classify(t))
        }
        trace += if (persist == KeyPersist.CONFIRMED) "PERSIST_CONFIRMED" else "PERSIST_FAILED"
        // ⑥ 写失败绝不往后走——明文原样留着。
        if (persist != KeyPersist.CONFIRMED) {
            return SlotOutcome(SlotResult.FAILED, KeyFailKind.PERSIST)
        }
        val back = try {
            ops.persistedRead(slot)?.let { ops.decrypt(it) }
        } catch (t: Throwable) {
            trace += "FAIL_DECRYPT"
            return SlotOutcome(SlotResult.FAILED, classify(t))
        }
        val same = back == plain
        if (mayErase(persist, same)) {
            trace += "ERASE_LEGACY"
            ops.erase(slot)
        }
        return if (same) SlotOutcome(SlotResult.MIGRATED) else SlotOutcome(SlotResult.FAILED, KeyFailKind.DECRYPT)
    }

    /**
     * 从薄壳的「迁移前明文 / 迁移后明文 / 迁移后密文」三态，推断这一格的结果档位。
     * 让真机薄壳无需把内核回调接进 SP（Context-free），JVM 直测这个映射即可。
     *
     * - 迁移前无明文 ⇒ [SlotResult.SKIPPED]（本来就没东西可迁）；
     * - 迁移前明文在、迁移后明文没了且密文在 ⇒ [SlotResult.MIGRATED]；
     * - 其余（明文还在 / 密文没落 / 崩在中间） ⇒ [SlotResult.FAILED]，绝不误记成功。
     */
    fun inferOutcome(plainBefore: String?, plainAfter: String?, blobAfter: String?): SlotResult =
        when {
            plainBefore == null -> SlotResult.SKIPPED
            plainAfter == null && blobAfter != null -> SlotResult.MIGRATED
            else -> SlotResult.FAILED
        }

    /** ⑤ 记一次结果到计数/失败账；失败只存 slot + 类型。 */
    fun account(tally: KeyTally, failures: MutableList<KeyFail>, slot: String, outcome: SlotOutcome) {
        when (outcome.result) {
            SlotResult.MIGRATED -> tally.migrated++
            SlotResult.SKIPPED -> tally.skipped++
            SlotResult.FAILED -> {
                tally.failed++
                outcome.failure?.let { failures += KeyFail(slot, it) }
            }
        }
    }
}
