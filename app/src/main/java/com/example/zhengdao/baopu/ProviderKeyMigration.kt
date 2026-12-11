// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零四批 · 模型 Key 加密存储：**迁移判据（Context-free，JVM 直测）**。
//
// 为什么判据不写在 ProviderPrefs/加密实现里：本仓无 Robolectric，SharedPreferences 与
// AndroidKeyStore 在 JVM 单测里都不可用；而「迁移不能丢 Key」是本次 P0 最硬的一条，
// 必须能在纯 JVM 上喂坏例子咬住。这里只做「一格明文 → 一格密文」的档位判定，
// 不碰 Context、不碰 cipher、不记日志（Key 池这一层没有日志设施，见 ProviderPrefs）。
package com.example.zhengdao.baopu

/**
 * 一格 Key 存储的迁移档位。
 *
 * 一「格」= 一个 provider 名下的一个存储槽（`user_keys_$id` 池子格 或 `user_key_$id` 老格）。
 * 两格**逐格独立**迁移，不合并：KeyPool.read 的双参数语义（含「新格是 `[]` 也回落老格」
 * 这条既有怪癖）必须逐字保留，合并成一格会让老 Key 在迁移中凭空消失。
 */
internal object ProviderKeyMigration {

    /** 这一格此刻该走哪条路（[plan] 的出口）。 */
    enum class Step {
        /**
         * 密文解得开 ⇒ 直接用解出来的原文；顺手抹掉可能残留的旧明文（上次迁移半途
         * 断在「加密成功、删明文之前」）。**密文优先于明文**：迁移完成后密文是真源。
         */
        USE_CIPHER,

        /** 没密文、有旧明文 ⇒ 加密后写密文格；回读一致才抹旧明文。 */
        MIGRATE,

        /** 密文与旧明文都没有 ⇒ 这一格本来就没存过（新用户）。 */
        ABSENT,

        /**
         * 有密文但解不开、旧明文也没了 ⇒ 这把 Key 真拿不回来（换机／Keystore 被清）。
         * 本层只判定、不外传理由：调用方按「没存 Key」处理，用户需重新填。
         * **不许**把这条压成 ABSENT 后静默写一个空池——那会把「Key 失效」伪装成「没有 Key」。
         */
        UNRECOVERABLE,
    }

    /** 判定结果。[plaintext] 只在 [USE_CIPHER]／[MIGRATE] 两档有值，其余为 null。 */
    data class Plan(val step: Step, val plaintext: String?)

    /**
     * 一格 migration 的纯判定。
     *
     * @param blob 密文格里的字串（null = 没存过密文）
     * @param deciphered 尝试解密的结果（null = 没密文 或 解不开；调用方负责区分）
     * @param legacyPlain 旧明文格里的字串（null/空 = 没有）
     */
    fun plan(blob: String?, deciphered: String?, legacyPlain: String?): Plan = when {
        deciphered != null -> Plan(Step.USE_CIPHER, deciphered)
        blob != null && legacyPlain.isNullOrEmpty() -> Plan(Step.UNRECOVERABLE, null)
        !legacyPlain.isNullOrEmpty() -> Plan(Step.MIGRATE, legacyPlain)
        else -> Plan(Step.ABSENT, null)
    }

    /** 是否需要对这一格做迁移（密文格还空、旧明文还在）。 */
    fun needsMigration(blob: String?, legacyPlain: String?): Boolean =
        blob == null && !legacyPlain.isNullOrEmpty()

    /**
     * 迁移后**是否允许抹掉旧明文**——「不能丢 Key」的机器判据。
     *
     * 两个条件缺一不可：加密成功、且回读解密与原文逐字相同。任何一档失败都保留旧明文
     * （新旧并存最多是「下次启动再迁一次」，绝不丢 Key）。
     */
    fun mayErasePlaintext(encryptOk: Boolean, roundTripSame: Boolean): Boolean =
        encryptOk && roundTripSame

    /**
     * 从 prefs 的**全部键名**里挑出「Key 存储格」——首启全量迁移的入口判据。
     *
     * 本函数解决 1304 打回的那个缺口：惰性迁移只在 `readKeySlot(id)` 被调用时迁该 id，
     * 而 1306 实测同一条 Key 存在 `user_keys_deepseek` 与 `user_keys_custom` 两处；
     * 用户若只用其中一个，另一个的明文会永远留在 `zhengdao-baopu-provider.xml` 里。
     * 所以扫的是**键名全集**（不是硬编码的通道清单——老版本可能留下已不在
     * `Provider` 目录里的 id，硬编码清单必漏）。
     *
     * 只认两类格：池子格 `user_keys_$id`、老格 `user_key_$id`。
     * 排除：`user_key_cursor_*`（轮询游标，不是 Key 原文）、`user_model_*`（模型选择）、
     * `channel_id` / `custom_*`（通道配置）。注意 `user_keys_*` 不以 `user_key_` 开头，
     * 两分支不重叠；`user_key_cursor_*` 以 `user_key_` 开头，必须显式排除。
     */
    fun plaintextSlots(allKeys: Set<String>): List<String> =
        allKeys.asSequence().filter { isKeySlot(it) }.sorted().toList()

    /** 一个键名是不是 Key 存储格（[plaintextSlots] 的唯一判据）。 */
    fun isKeySlot(key: String): Boolean =
        key.startsWith("user_keys_") ||
            (key.startsWith("user_key_") && !key.startsWith("user_key_cursor_"))
}
