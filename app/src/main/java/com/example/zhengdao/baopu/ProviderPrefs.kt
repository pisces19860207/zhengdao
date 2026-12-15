// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第九批追加（2026-10-17 刀 1 补丁）§1.1——provider 从硬编码挪到可改的地方，
// 选型 (b)（抱朴页「换通道」入口）；硬约束：API Key 不进日志、不进库、不进崩溃上报。
// 存储选 SharedPreferences（派工单 §5：先落 SP 就够，加密归设置体系）。
// 项目惯例：`zhengdao-*` 一个用途一个 SP 文件（AppearancePrefs / TerminalPrefs 同款）。
package com.example.zhengdao.baopu

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.zhengdao.baopu.consequence.ConsequenceWiring
import com.example.zhengdao.baopu.consequence.CredentialBinding
import com.example.zhengdao.baopu.consequence.CredentialKind

/**
 * 抱朴通道选择（刀 1 补丁）——用户选了哪个通道、填了什么 Key 的**唯一真相**。
 *
 * ## 为什么判据抽成 Context-free 内核
 * 本仓无 Robolectric ⇒ SharedPreferences 在 JVM 单测里实例化不了（BaopuDb 同款教训）。
 * [resolve] / [fallbackFrom] 只吃字符串与 lambda，JVM 直测；薄壳只做 SP 读写。
 *
 * ## Key 的纪律
 * 第一千三百零四批起：Key **只以 AndroidKeyStore AES-GCM 密文**落在独立 SP 文件
 * （`zhengdao-baopu-key`，按文件名排除备份/迁移）；旧明文 `user_key_$id`/`user_keys_$id`
 * 首启经 [readKeySlot] 迁移到密文后抹掉——迁移不能丢 Key（回读逐字一致才抹）。
 * 原文不进 RunLog、不进 baopu.db、不进崩溃上报、不进设置导出；通道切换时引擎通知里
 * 只出现通道 id 与 label，永不出现 Key。
 */
internal object ProviderPrefs {

    private const val FILE = "zhengdao-baopu-provider"

    // 第一千三百零四批（2026-12-11，P0 安全）：Key 原文不再住在这个文件里。
    // 新文件只放 AndroidKeyStore AES-GCM 密文，按文件名排除云备份/近场迁移（见备份规则）；
    // 通道配置（channel_id / custom_* / 游标）仍留在原文件——**存储方式变了、语义一字未动**。
    private const val SECURE_FILE = "zhengdao-baopu-key"

    private const val KEY_CHANNEL = "channel_id"
    private const val KEY_CUSTOM_BASE = "custom_base_url"
    private const val KEY_CUSTOM_MODEL = "custom_model"

    // 第一百三十六批：自定义通道的协议（二选一）。存的是下面两个线值；老数据没有这一格，
    // 读出来按 OPENAI_COMPAT 处理——与 136 之前「自定义写死 OpenAI 兼容」逐字节一致。
    private const val KEY_CUSTOM_PROTOCOL = "custom_protocol"
    const val PROTOCOL_OPENAI_COMPAT = "openai_compat"
    const val PROTOCOL_ANTHROPIC = "anthropic"

    /** 自定义通道（OpenAI 兼容形状；baseUrl/model/key 三件齐才可用）。 */
    const val CHANNEL_CUSTOM = "custom"

    private fun keyOf(id: String) = "user_key_$id"

    // 第一百三十一批 ②：一条通道从「一把 Key」变成「一池 Key」。
    // 新增两格：`user_keys_$id`（池子本体，JSON）＋ `user_key_cursor_$id`（轮询走到哪一把）。
    // 老格 `user_key_$id` **保留只读**做迁移（见 KeyPool.migrate），首次写池子时清掉，
    // 免得"一格一池"两份真相同时存在。
    private fun keysOf(id: String) = "user_keys_$id"
    private fun cursorOf(id: String) = "user_key_cursor_$id"

    // 第一百三十一批 ③：预设也能选模型 ⇒ 每个提供商名下存一格"用户选定的模型"（连同那一刻的
    // 元数据）。**自定义不用这格**——它的模型名早就存在 `custom_model` 里，再存一份就是第二真相。
    private fun modelOf(id: String) = "user_model_$id"

    /**
     * 1348 R5 故障注入缝：**生产恒 null**，只有 JVM 单测显式设置。
     * 注入的是实现 [SharedPreferences] 接口的真对象（带 commit 语义的内存实现），
     * 让测试能走 [saveKeyPool] → [commitPut] → [commitOn] → editor.commit() 的**真链路**，
     * 而不是只测 Context-free 的回执计算器。生产路径与注入前逐字一致。
     */
    @Volatile
    internal var sharedPrefsFactoryForTest: ((Context?, String) -> SharedPreferences)? = null

    private fun sp(context: Context?, file: String): SharedPreferences =
        sharedPrefsFactoryForTest?.invoke(context, file)
            ?: checkNotNull(context).applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)

    private fun prefs(context: Context?) = sp(context, FILE)

    /** 密文文件：只放 AES-GCM 密文，键名与旧格一一对应（`user_keys_$id` 等）。 */
    private fun securePrefs(context: Context?) = sp(context, SECURE_FILE)

    // 加密实现只在真机构造；JVM 单测只跑 [ProviderKeyMigration] 的纯判据与源码闸，
    // 不 instantiate 本类（android.jar 是 stub）。用 lazy 避免测试类初始化时碰 Keystore。
    // 1348 R5：新增 cipher 注入缝，让真 SP 链路单测能加密 KeyPool（不碰 AndroidKeyStore）。
    @Volatile
    internal var cipherForTest: ProviderKeyCipher? = null

    private val cipher: ProviderKeyCipher by lazy { cipherForTest ?: AndroidProviderKeyCipher() }

    // 第一千三百二十九批（P0 并发）：迁移线程与用户改 Key 的**唯一共用锁**。
    // 所有 Key 池读写（readKeySlot / saveKeyPool / migrateAll）都进这把锁 ⇒
    // 不可能「迁移读旧 → 用户存新 → 迁移写回旧」把新 Key 覆盖掉（判据④⑧）。
    private val KEY_LOCK = Any()

    /**
     * 1341①：最近一次 [saveKeyPool] 的写回结果——「密文已存」与「明文已清」两件事分开存。
     * internal 仅供判据/上层观察（Key 原文从不进这里，只有布尔）；写发生在 KEY_LOCK 内。
     */
    @Volatile
    internal var lastKeySaveOutcome: KeySaveOutcome? = null

    /**
     * 同步落盘写入/删除并拿布尔确认——1329 的核心修复。
     *
     * AndroidX KTX `edit {}` 走 `apply()`（异步），回读读到的是进程内存新值，不代表落盘；
     * 且它不返回布尔，拿不到「是否真的写进磁盘」。这里显式取 editor、按动作分派、**commit 并返回布尔**。
     * 失败返回 false ⇒ 调用方**绝不**往下抹旧明文（顺序硬约束）。
     *
     * 把写与删合成一个带动作分派的入口（而非两个「单 put / 单 remove」小函数）：
     * 一是两处共用同一个 commit 确认语义、不许各自漂移；二是 editor 承接多种动作，
     * 不存在「一次 put 就能用 edit{} 代替」的形态——那条 KTX 建议恰恰会把 commit 换成 apply，
     * 与 1329 的持久化确认要求冲突（未压制该 lint 规则，也未改 lint 基线）。
     */
    private fun commitWrite(context: Context?, file: String, key: String, value: String?, remove: Boolean): Boolean =
        commitOn(
            // edit() 的返回值直接作为实参交给 commitOn，editor 的 put/remove/commit 全在那边完成。
            // 1348 R5：走 sp() 注入缝（生产恒等于原 getSharedPreferences 调用），故障注入才能咬到真链路。
            sp(context, file).edit(),
            key, value, remove,
        )

    /**
     * editor 的同步落盘出口：做一次 put/remove + **commit 并返回布尔确认**。
     *
     * 1329 要的是 commit() 的落盘确认；KTX `edit {}` 走 apply（异步、无布尔返回），会把
     * 持久化确认换成假确认——正是本批要治的病根，故不采用该 KTX 建议（未压制规则、未改基线）。
     */
    private fun commitOn(editor: android.content.SharedPreferences.Editor, key: String, value: String?, remove: Boolean): Boolean {
        when {
            remove -> editor.remove(key)
            value != null -> editor.putString(key, value)
        }
        return editor.commit()
    }

    /** 同步落盘写入并拿布尔确认（密文 blob / 迁移账本）。 */
    private fun commitPut(context: Context?, file: String, key: String, value: String): Boolean =
        commitWrite(context, file, key, value, remove = false)

    /** 同步落盘删除并拿布尔确认（抹旧明文同样要确认，避免半删状态）。 */
    private fun commitRemove(context: Context?, file: String, key: String): Boolean =
        commitWrite(context, file, key, null, remove = true)

    /**
     * 读一格 Key 的**统一出口**：先读密文文件，解不开再回旧明文格迁移。
     *
     * 一「格」对应一个旧键名（[keysOf] 池子格 / [keyOf] 老格）。两格逐格独立走
     * [ProviderKeyMigration.plan]，保持 KeyPool.read 的双参数语义逐字不变。
     *
     * 顺序是「不能丢 Key」的关键：
     * ① 密文解得开 ⇒ 用它，且顺手清掉可能残留的旧明文（上次半途中断）；
     * ② 没密文、有旧明文 ⇒ 加密写密文格 → **回读逐字比对** → 一致才抹旧明文；
     * ③ 任何一步失败 ⇒ 旧明文原样留着、当次仍可用（下一次启动再迁）。
     *
     * @param legacyKey 旧明文格的键名（[keysOf] / [keyOf]）；密文格用同名
     */
    private fun readKeySlot(context: Context?, legacyKey: String): String? = synchronized(KEY_LOCK) {
        val secure = securePrefs(context)
        val legacy = prefs(context)
        val blob = secure.getString(legacyKey, null)
        val deciphered = if (blob == null) null else runCatching { cipher.decrypt(blob) }.getOrNull()
        val plan = ProviderKeyMigration.plan(blob, deciphered, legacy.getString(legacyKey, null))
        when (plan.step) {
            ProviderKeyMigration.Step.USE_CIPHER -> {
                // 密文是真源；抹掉半途残留的旧明文（此时新密文已验证可解，抹了不丢 Key）。
                // 1329：抹除也走 commit 确认，避免「明文半删」残留。
                if (legacy.getString(legacyKey, null) != null) {
                    commitRemove(context, FILE, legacyKey)
                }
                plan.plaintext
            }
            ProviderKeyMigration.Step.MIGRATE -> {
                val plain = plan.plaintext!!
                val enc = runCatching { cipher.encrypt(plain) }.getOrNull() ?: return@synchronized plain
                // 1329 顺序硬约束：① commit 拿持久化确认；② 确认成功后才回读；③ 一致才抹明文。
                // commit() 返回 false ⇒ 密文未必落盘 ⇒ 一步都不往下走，旧明文原样留着。
                val committed = commitPut(context, SECURE_FILE, legacyKey, enc)
                if (!committed) return@synchronized plain
                val back = runCatching { secure.getString(legacyKey, null)?.let { cipher.decrypt(it) } }.getOrNull()
                if (ProviderKeyMigration.mayErasePlaintext(true, back == plain)) {
                    commitRemove(context, FILE, legacyKey)
                }
                plain
            }
            // ABSENT / UNRECOVERABLE：没有可返回的原文；调用方按「没存 Key」处理。
            else -> null
        }
    }

    /**
     * 首启把**所有**明文 Key 格迁到密文文件——不论该通道是否被读过。
     *
     * 为什么不能只靠 [readKeySlot] 的惰性迁移：1306 实测同一条 Key 存在
     * `user_keys_deepseek` 与 `user_keys_custom` 两处；用户升级后若只用 deepseek，
     * `user_keys_custom` 的明文**永远不会被读** ⇒ 永远留在 `zhengdao-baopu-provider.xml`
     * 里（1306 的复验判据 `grep -c 'sk-'` 归零就会红）。
     *
     * 扫的是 prefs 文件里的**全部键名**（[ProviderKeyMigration.plaintextSlots]），
     * 不是硬编码的通道清单——老版本可能留下已不在 `Provider` 目录里的 id，硬编码必漏。
     *
     * 每一格仍走 [readKeySlot] 的既有判据（回读逐字一致才抹旧明文、失败保留明文）。
     * 本函数只负责「**不漏格**」，不重写、不放松迁移判据（返修边界①②）。单格失败
     * （Keystore 暂不可用等）只跳过该格、明文留着下次再迁，不影响其它格。
     */
    internal fun migrateAllPlaintextKeys(context: Context): KeyMigrationReport = synchronized(KEY_LOCK) {
        val secure = securePrefs(context)
        val plain = prefs(context)
        val keyNames = ProviderKeyMigration.plaintextSlots(prefs(context).all.keys)
        // ③⑦ 迁移账本：上次没跑完（账本停在 INCOMPLETE）⇒ 本轮标记「续跑未完成迁移」。
        val ledgerRaw = secure.getString(KeyMigrateLedger.KEY, null)
        val resumedIncomplete = ProviderKeyMigrateSafe.isIncomplete(ledgerRaw)
        var ledger = ProviderKeyMigrateSafe.ledgerStart(keyNames.size)
        // 开跑先把账本写成 INCOMPLETE；崩在任意格 ⇒ 下次启动 isIncomplete 为真、能识别。
        // 1341③：拿 commit 的布尔确认——账本写失败不再静默，收尾时并入报告的 ledgerCommitted。
        val startCommitted = commitPut(context, SECURE_FILE, KeyMigrateLedger.KEY, ledger.encode())
        val tally = KeyTally()
        val failures = mutableListOf<KeyFail>()
        for (keyName in keyNames) {
            // ⑤ 单格失败不再静默吞：一次归因、分别计数；失败只记 slot 名 + 失败类型。
            val plainBefore = plain.getString(keyName, null)
            val (result, kind) = try {
                readKeySlot(context, keyName)
                val inferred = ProviderKeyMigrateSafe.inferOutcome(
                    plainBefore,
                    plain.getString(keyName, null),
                    secure.getString(keyName, null),
                )
                // 推断为失败但没有异常 ⇒ 归因为「持久化未确认」（明文还在 / 密文未落）。
                inferred to if (inferred == SlotResult.FAILED) KeyFailKind.PERSIST else null
            } catch (t: Throwable) {
                SlotResult.FAILED to ProviderKeyMigrateSafe.classify(t)
            }
            ProviderKeyMigrateSafe.account(tally, failures, keyName, SlotOutcome(result, kind))
            ledger = ProviderKeyMigrateSafe.ledgerAdvance(ledger, result == SlotResult.MIGRATED)
        }
        // 全部处理完（含失败格）落 COMPLETE：失败格明文仍在，下轮按全量重扫再迁。
        // 1341③：收尾账本同样拿确认，开跑/收尾两处都成功才算账本落成，否则报告标记未确认。
        val finishCommitted = commitPut(context, SECURE_FILE, KeyMigrateLedger.KEY, ProviderKeyMigrateSafe.ledgerFinish(ledger).encode())
        KeyMigrationReport(tally, failures, resumedIncomplete, ProviderKeySaveTail.ledgerCommitted(startCommitted, finishCommitted))
    }

    /** 当前通道（BaopuRuntime.provider() 的实现细节都委托到这里）。 */
    fun current(context: Context): Provider = resolve(
        channelId = prefs(context).getString(KEY_CHANNEL, null),
        keyFor = { id -> storedKey(context, id) },
        customBase = prefs(context).getString(KEY_CUSTOM_BASE, null),
        customModel = prefs(context).getString(KEY_CUSTOM_MODEL, null),
        customProtocol = prefs(context).getString(KEY_CUSTOM_PROTOCOL, null),
        presetModelFor = { id -> modelOverride(context, id) },
    )

    /**
     * 某个**预设**被用户选定的模型（第一百三十一批 ③；自定义不走这里，见 [storedCustom]）。
     * 没选过 / 存坏了 ⇒ null（照预设自带的模型跑，**不猜**）。
     */
    fun modelOverride(context: Context, id: String): ModelPickerRules.ModelOverride? =
        ModelPickerRules.decodeOverride(prefs(context).getString(modelOf(id), null))

    /**
     * 写下用户在预设上选定的模型（连同那一刻从清单里拿到的元数据）。
     *
     * 传 null 或空 id = **删掉这一格**（"恢复预设默认模型"）；不许传空串假装改好了。
     */
    fun saveModelOverride(
        context: Context,
        id: String,
        override: ModelPickerRules.ModelOverride?,
    ) {
        val text = ModelPickerRules.encodeOverride(override)
        prefs(context).edit {
            if (text.isEmpty()) remove(modelOf(id)) else putString(modelOf(id), text)
        }
    }

    /** 当前通道 id（UI 弹层初始选中态用；不算 provider 解析，不算第二入口）。 */
    fun currentChannelId(context: Context): String =
        prefs(context).getString(KEY_CHANNEL, null) ?: ""

    /**
     * 只翻「当前通道」选择位（第六十四批安全点切换的落点）。
     *
     * 与 [save] 的分工：[save] 是设置页「启用此通道」（Key 与自定义三件一起写）；
     * 本方法**只写 KEY_CHANNEL**——Key / custom_base / custom_model 原样保留。
     * 解析后的校验与失败回滚由调用方（BaopuRuntime 装配层）负责：
     * 解析没落到目标 ⇒ 回滚到 oldId，ProviderPrefs 永远与引擎看到的一致。
     */
    fun selectChannel(context: Context, channelId: String) {
        prefs(context).edit { putString(KEY_CHANNEL, channelId) }
    }

    /**
     * 某通道**此刻该带出去的那把** Key（BaopuRuntime 组装候选闭包、UI 回填都用它）。
     *
     * 第一百三十一批 ②：一格变一池——池子非空时从 `cursor` 起取第一把「没禁用、没在冷却」的；
     * 池子空但老格 `user_key_$id` 有货 ⇒ 照旧给老格（迁移前的单 Key 形态，行为不变）。
     * 整池都在冷却／禁用 ⇒ **null**：调用方给可读提示，不许静默退回第一把硬试（派工单 ②）。
     */
    fun storedKey(context: Context, id: String): String? {
        // 1256：这是 KEY_POOL 的**使用点**（出请求的那把 key 只从这里取）。
        // 先查身份再读池——撤销当刻起给 null；key 原文依旧不进绑定表（handle 只有 providerId）。
        if (!ConsequenceWiring.credentialPermitted(CredentialKind.KEY_POOL, id)) return null
        val p = prefs(context)
        // 第一千三百零四批：两格都经加密出口读（首启自动迁移旧明文）；KeyPool.read 的
        // 双参数语义、坏池三档判定一字未动。光标仍在原文件（非敏感，不搬）。
        val read = KeyPool.read(readKeySlot(context, keysOf(id)), readKeySlot(context, keyOf(id)))
        if (read is KeyPool.PoolRead.Corrupt) {
            // 改前：坏池被压成空池 ⇒ 回落到老格，把用户**早就删掉的那把**发进请求。
            // 现在坏池就当「这把 Key 拿不准」：不给 key、不回落老格。理由在本层不外传——
            // Key 池这一层没有日志设施（93/251 两批的门禁钉死），要报的人自己走 keyPoolRead()。
            return null
        }
        val pool = read.entriesOrEmpty()
        if (pool.isEmpty()) return null
        return KeyPool.activeKey(pool, p.getInt(cursorOf(id), 0), System.currentTimeMillis())
    }

    /** 某通道的 Key 池（选模型抽屉列 Key 用；给的是原文，**界面自己 [KeyPool.mask]**）。 */
    fun keyPool(context: Context, id: String): List<KeyPool.Entry> = keyPoolRead(context, id).entriesOrEmpty()

    /**
     * 某通道 Key 池的**读取结果**（三档：没存过／读出来／读坏了；257 审计 A-P2-13）。
     *
     * 为什么要单独给这一层：[keyPool] 返回的是列表，坏池与空池在这里又混成一件事——
     * 写侧（加/删/禁用/保存）必须先看清档位，否则会把读坏了的那一格整池盖掉。
     */
    fun keyPoolRead(context: Context?, id: String): KeyPool.PoolRead =
        KeyPool.read(readKeySlot(context, keysOf(id)), readKeySlot(context, keyOf(id)))

    /** 轮询走到哪一把（0 = 从头）。 */
    fun keyCursor(context: Context?, id: String): Int = prefs(context).getInt(cursorOf(id), 0)

    /**
     * 写池子：写新格、**清掉老格**（一格一池两份真相就是漂移的开始），并把游标夹回范围内。
     * 空池 ⇒ 新格写 `"[]"`（"删光了"与"从来没填过"在读取端仍是两件事，见 KeyPool.encode）。
     */
    fun saveKeyPool(context: Context?, id: String, entries: List<KeyPool.Entry>, cursor: Int = 0): KeySaveOutcome = synchronized(KEY_LOCK) {
        val p = prefs(context)
        val kept = entries.take(KeyPool.MAX_KEYS)
        val blob = cipher.encrypt(KeyPool.encode(kept))
        // 1329（日常保存同此风险）：写密文、清旧明文分处两个文件，先 commit 密文拿落盘确认，
        // 确认成功才抹明文；顺序反了/未确认就抹 ⇒ 「旧明文没了、新密文未落」⇒ 丢 Key。
        val stored = commitPut(context, SECURE_FILE, keysOf(id), blob)
        if (!stored) {
            // 1341①（失败可见的同一半）：密文没落盘就一步都不往下走（明文原样留着，不丢 Key），
            // 但**这次也要留一条回执**——否则上一次保存的「全部落定」会被当成这一次的结果，
            // 那就是拿旧读数给新失败背书。明文一动没动 ⇒ plaintextCleared=false。
            lastKeySaveOutcome = ProviderKeySaveTail.outcome(stored, false, false)
            // 1348①：把这一档原样返回给写口，别让上层拿"上一次的成功"当这一次的结果。
            return@synchronized checkNotNull(lastKeySaveOutcome)
        }
        // 1341①：旧明文两格的抹除同样要同步落盘确认（commitRemove），不再用 p.edit{remove}
        // 的 apply 异步——否则磁盘上旧明文可能还在。两格各自拿布尔，交给内核分别记：
        // 「密文已存」是上一行的 commitPut，「明文已清」是下面两次 commitRemove，两件事不合并。
        val legacyClear = commitRemove(context, FILE, keyOf(id))
        val poolClear = commitRemove(context, FILE, keysOf(id))
        // 「密文已存」与「明文已清」分别记：存成两字段的 outcome（不是合并的一个 bool），
        // 供上层/判据读出；明文没清不等于保存失败，但绝不能被当成「全部落定」。
        lastKeySaveOutcome = ProviderKeySaveTail.outcome(stored, legacyClear, poolClear)
        p.edit {
            putInt(cursorOf(id), if (kept.isEmpty()) 0 else cursor.mod(kept.size))
        }
        // 1348①：三态结果贯通到底——写口拿这个 outcome 决定返回值，UI 拿它显示文案。
        checkNotNull(lastKeySaveOutcome)
    }

    /**
     * 加一把 Key（② 用户自管；App 不自动创建/购买、不预填、不读剪贴板）。
     *
     * @return false = 空串／这把已在池里／池子到 [KeyPool.MAX_KEYS] 上限／**这一格读坏了**
     *   （坏池一律「一个字都不写」，理由由 [poolWriteRefusal] 交给调用方）／**密文没落盘**。
     *   1348②：写入前算出来的 true 一律不作数，返回值只信 [saveKeyPool] 的落盘回执。
     */
    fun addKey(context: Context?, id: String, key: String): Boolean = synchronized(KEY_LOCK) {
        // 1348④：本次操作的回执先归零——业务拒绝（空串/重复/上限/坏池）不该读到上一次的旧回执。
        lastKeySaveOutcome = null
        val read = keyPoolRead(context, id)
        if (poolWriteRefusal(read) != null) return@synchronized false
        val pool = read.entriesOrEmpty()
        val next = KeyPool.add(pool, key)
        if (next.size == pool.size) return@synchronized false
        val outcome = saveKeyPool(context, id, next, keyCursor(context, id))
        // 1348②：密文没落盘就不许报成功（F1：此前这里无条件 return true）。
        if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false
        // 1244：Key 入池成功即投行，handle 用 providerId（id）——key 原文永不进绑定表。
        // 1257：返回值必须处理——池子已写进 SP（操作成功），但归属没记上要留回执，不许静默。
        val issued = CredentialBinding.issue(
            CredentialKind.KEY_POOL, id, ConsequenceWiring.credentialRows(), ConsequenceWiring.credentialNowMs(),
        )
        when {
            issued == null -> ConsequenceWiring.noteCredentialUnbanked(
                CredentialKind.KEY_POOL, id, "签发被拒（没有在用身份）",
            )
            !ConsequenceWiring.bankCredential(issued) -> ConsequenceWiring.noteCredentialUnbanked(
                CredentialKind.KEY_POOL, id, "绑定表写失败",
            )
            else -> Unit // 归属已记
        }
        return@synchronized true
    }

    /** 删一把（按原文精确匹配）；1348②：密文没落盘返回 false。 */
    fun removeKey(context: Context?, id: String, key: String): Boolean = synchronized(KEY_LOCK) {
        lastKeySaveOutcome = null
        val read = keyPoolRead(context, id)
        if (poolWriteRefusal(read) != null) return@synchronized false
        val pool = read.entriesOrEmpty()
        val next = KeyPool.remove(pool, key)
        if (next.size == pool.size) return@synchronized false
        val outcome = saveKeyPool(context, id, next, keyCursor(context, id))
        if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false
        return@synchronized true
    }

    /**
     * 禁用／解禁一把（**只有用户点**：401 自动置位的禁用，引擎永不自己解开）。
     * 解禁顺带清掉它的冷却——用户既然说"这把还能用"，就别再拿旧冷却挡它。
     * 1348②：密文没落盘返回 false。
     */
    fun setKeyDisabled(context: Context?, id: String, index: Int, disabled: Boolean): Boolean = synchronized(KEY_LOCK) {
        lastKeySaveOutcome = null
        val read = keyPoolRead(context, id)
        if (poolWriteRefusal(read) != null) return@synchronized false
        val pool = read.entriesOrEmpty()
        if (index !in pool.indices) return@synchronized false
        val next = KeyPool.setDisabled(pool, index, disabled)
            .mapIndexed { i, e -> if (i == index && !disabled) e.copy(cooldownUntil = 0L) else e }
        val outcome = saveKeyPool(context, id, next, keyCursor(context, id))
        if (!ProviderKeySaveTail.persisted(outcome)) return@synchronized false
        return@synchronized true
    }

    /**
     * 失败一次之后换下一把 Key（第一百三十一批 ② 的落点；由 BaopuRuntime 的候选闭包调，
     * 引擎只看到 [KeyRotation] 这个结果，不持 context、不写 SP——与 [storedKey] 同一纪律）。
     *
     * 三种结论：
     * - [KeyRotation.NotKeyRelated]：这次失败与 Key 无关（超时/断流/5xx）⇒ **一个字都不写**，
     *   交回通道级策略（第五十四批 P1-2 的同一条教训：别把不相干的失败记到凭据头上）；
     * - [KeyRotation.Rotated]：处罚这把（429 冷却 60s／403·额度 5min／401 禁用）＋给出下一把；
     * - [KeyRotation.Exhausted]：处罚完这把之后没有可用的了 ⇒ 带一句可读提示（不静默重试）。
     */
    fun rotateAfterFailure(context: Context?, id: String, usedKey: String, rawError: String): KeyRotation = synchronized(KEY_LOCK) {
        lastKeySaveOutcome = null
        val outcome = KeyPool.classify(rawError)
        if (outcome == KeyPool.Outcome.NOT_ABOUT_KEY) return@synchronized KeyRotation.NotKeyRelated
        val p = prefs(context)
        val pool = KeyPool.migrate(readKeySlot(context, keysOf(id)), readKeySlot(context, keyOf(id)))
        if (pool.isEmpty()) return@synchronized KeyRotation.NotKeyRelated
        val now = System.currentTimeMillis()
        // 失败的就是"刚刚带出去的那把"：按原文定位；对不上（用户刚改过池子）⇒ 用当前游标那把。
        val byKey = pool.indexOfFirst { it.key == usedKey.trim() }
        val index = if (byKey >= 0) byKey else KeyPool.activeIndex(pool, p.getInt(cursorOf(id), 0), now)
        if (index < 0) return@synchronized KeyRotation.Exhausted(KeyPool.allUnavailableNotice(pool, now))
        val (punished, next, key) = KeyPool.rotate(pool, index, outcome, now)
        if (next < 0 || key == null) {
            val saved = saveKeyPool(context, id, punished, index)
            if (!ProviderKeySaveTail.persisted(saved)) {
                // 1348③：处罚与"全池不可用"都没落盘 ⇒ 不冒充 Exhausted，交出可见的保存失败态。
                return@synchronized KeyRotation.SaveFailed(ProviderKeySaveTail.noticeOf(saved))
            }
            return@synchronized KeyRotation.Exhausted(KeyPool.allUnavailableNotice(punished, now))
        }
        val saved = saveKeyPool(context, id, punished, next)
        // 1348③：新池没落盘就不许把新 Key 交出去——否则引擎拿一把只在内存里的 Key 去发请求，
        // 界面还会以为轮换成功。失败态带三态人话，由 BaopuRuntime 带给界面（R4）。
        if (!ProviderKeySaveTail.persisted(saved)) {
            return@synchronized KeyRotation.SaveFailed(ProviderKeySaveTail.noticeOf(saved))
        }
        return@synchronized KeyRotation.Rotated(key)
    }

    /** 换 Key 的三种结论（见 [rotateAfterFailure]；`Rotated` 里是**原文** Key，只在内存里传）。 */
    sealed interface KeyRotation {
        /** 这次失败不是这把 Key 的锅 ⇒ 池子不动。 */
        data object NotKeyRelated : KeyRotation

        /** 已处罚这把并换到下一把。 */
        data class Rotated(val key: String) : KeyRotation

        /** 全池不可用：带一句给用户的人话（不含任何 Key 原文）。 */
        data class Exhausted(val notice: String) : KeyRotation

        /**
         * 1348③：新池没落盘——**不给新 Key**，带一句三态人话（不含任何 Key 原文）。
         * 与 [Exhausted] 的区别：那是"处罚已落盘但没可用的了"，这是"处罚本身没写进去"。
         */
        data class SaveFailed(val notice: String) : KeyRotation
    }

    /** 自定义通道的 baseUrl / model（同上）。 */
    fun storedCustom(context: Context): Pair<String?, String?> = prefs(context).let {
        it.getString(KEY_CUSTOM_BASE, null) to it.getString(KEY_CUSTOM_MODEL, null)
    }

    /**
     * 自定义通道的协议（第一百三十六批）。缺省/脏值 ⇒ [PROTOCOL_OPENAI_COMPAT]：
     * 老数据（没这一格）与手改坏的值都不许把请求发去错的端点。
     */
    fun storedCustomProtocol(context: Context): String =
        protocolKeyOf(prefs(context).getString(KEY_CUSTOM_PROTOCOL, null))

    /**
     * 保存选择（UI「启用此通道」落点；保存即生效——调用方随后重建引擎）。
     *
     * 第一百三十一批 ②：Key 那一格改成进**池子**——填进来的这把追加到池尾（已在池里就原样不动），
     * 空串不写（不许把用户已经存好的池子清空）。老格式那条 `user_key_$id` 由
     * [saveKeyPool] 顺手清掉，避免一格一池两份真相。
     *
     * ③「预设也拉、预设也能选模型」**不在本方法里落**：预设上选定的模型走
     * [saveModelOverride]（它带得下元数据那一截，本方法的 `model` 只是一个字符串）。
     *
     * 1341②：本方法同样是「读池 → 算新池 → 写池」，与四个写口同病——读与写之间必须
     * 没有窗口，故整段进 [KEY_LOCK]（saveKeyPool 的锁是同一把、可重入）。
     */
    fun save(
        context: Context,
        channelId: String,
        apiKey: String,
        baseUrl: String? = null,
        model: String? = null,
        protocol: String? = null,
    ): Unit = synchronized(KEY_LOCK) {
        val key = apiKey.trim()
        val read = keyPoolRead(context, channelId)
        // 坏池（读坏了）只有两种命运：用户当场填了一把新 Key ⇒ 按他说的重建这一格；
        // 没填新 Key ⇒ 一个字都不盖——盖下去就把唯一的一份残留变成了「空池」（本批第 3 条）。
        val refusal = poolWriteRefusal(read, key)
        val pool = if (refusal == null) read.entriesOrEmpty() else emptyList()
        val next = if (key.isEmpty()) pool else KeyPool.add(pool, key)
        val cursor = if (next.isEmpty()) 0 else keyCursor(context, channelId).mod(next.size)
        prefs(context).edit {
            putString(KEY_CHANNEL, channelId)
            putString(KEY_CUSTOM_BASE, baseUrl)
            putString(KEY_CUSTOM_MODEL, model)
            // 协议只属于自定义通道：与 base/model 同口径，切到预设时这三格一起清；
            // 写进来之前先归一（脏值不落盘），读取端 [protocolOf] 再兜一层。
            putString(
                KEY_CUSTOM_PROTOCOL,
                if (channelId == CHANNEL_CUSTOM) protocolKeyOf(protocol) else null,
            )
        }
        if (next.isNotEmpty()) saveKeyPool(context, channelId, next, cursor)
    }

    // ── Context-free 判据内核（JVM 直测） ─────────────────────────────────

    /**
     * 坏池面前的落盘判据（第二百五十九批 B 段第 3 条；257 审计 A-P2-13 的写侧半边）。
     *
     * 为什么单独做成 Context-free 函数：本仓无 Robolectric，SharedPreferences 在 JVM 里
     * 实例化不了（文件头既有教训），而这条判据恰恰是最该被钉住的——「读坏了」被当成
     * 「空池」之后再整池写回去，用户那几把 Key 就**真没了**，坏数据是唯一的一份残留。
     *
     * @param explicitKey 用户当场填进来的新 Key（非空 ⇒ 这是他明确要求的替换）
     * @return null = 允许回写；非 null = 拒绝原因。调用方必须跳过整池写回；
     *   这句话**不在本层记日志**（Key 池这一层没有日志设施），要报由上层取走。
     */
    internal fun poolWriteRefusal(read: KeyPool.PoolRead, explicitKey: String? = null): String? {
        if (!read.isCorrupt()) return null
        if (!explicitKey.isNullOrBlank()) return null
        return "存过的数据读坏了，不拿它当空池覆写"
    }

    /**
     * 「存出来的协议」→「真正发请求用的协议」（Context-free，JVM 直测）。
     *
     * 只认 [PROTOCOL_ANTHROPIC]（trim 后精确相等）；null / 空串 / 大小写不符 / 别的脏值
     * 一律 [LlmProtocol.OPENAI_COMPAT]——缺省与今天（136 之前）的自定义行为完全一致，
     * 手改坏的值也不许把用户的请求发去 `/messages`。
     */
    internal fun protocolOf(stored: String?): LlmProtocol =
        if (stored?.trim() == PROTOCOL_ANTHROPIC) {
            LlmProtocol.ANTHROPIC
        } else {
            LlmProtocol.OPENAI_COMPAT
        }

    /** [protocolOf] 的线值版本（UI 选中态与 SP 回写共用这一条判据，不另造一套）。 */
    internal fun protocolKeyOf(stored: String?): String =
        if (stored?.trim() == PROTOCOL_ANTHROPIC) PROTOCOL_ANTHROPIC else PROTOCOL_OPENAI_COMPAT

    /**
     * 解析当前通道。
     * - 自定义通道：三件（base/model）齐 + URL 过得了许可判据 ⇒ 自定义 Provider；
     *   协议按 [customProtocol] 取（第一百三十六批），缺省/脏值 ⇒ OpenAI 兼容；
     *   缺件或非法 ⇒ 回退免费车道（**不静默装好**——UI 保存时已拦截，这里是兜底）。
     * - 预设通道：填了 Key 就套上（[Providers.withUserKey]：只换 key，其余保留）；
     *   第一百三十一批 ③ 再叠一层"用户在这条预设上选定的模型"（[presetModelFor]），
     *   模型名与它的元数据**一起换**——留着上一个模型的窗口数就是假数据。
     * - 认不出的 id（含 null/脏数据）⇒ 免费车道（第一百三十一批 ①：OpenRouter 免费档）。
     */
    /**
     * 这个 baseUrl 是不是 Google 的生成式接口（原生或它的 OpenAI 兼容层）。
     *
     * 纯字符串判据：只看 host（大小写不敏感），解析不了 ⇒ false。
     */
    internal fun isGoogleGenerativeBase(base: String): Boolean =
        runCatching { java.net.URI(base.trim()).host }
            .getOrNull()
            ?.equals("generativelanguage.googleapis.com", ignoreCase = true) == true

    /**
     * 把 Google 的 baseUrl 归一成原生端点前缀 `https://generativelanguage.googleapis.com/v1beta`。
     *
     * 为什么不用用户原样填的：`…/v1beta/openai` 是兼容层前缀，原生路径要拼
     * `/models/{model}:generateContent`，多带 `/openai` 会 404。host 拿不到时退回官方默认。
     */
    internal fun googleNativeBase(base: String): String {
        val host = runCatching { java.net.URI(base.trim()).host }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: "generativelanguage.googleapis.com"
        return "https://$host/v1beta"
    }

    internal fun resolve(
        channelId: String?,
        keyFor: (String) -> String?,
        customBase: String? = null,
        customModel: String? = null,
        customProtocol: String? = null,
        presetModelFor: (String) -> ModelPickerRules.ModelOverride? = { null },
    ): Provider {
        if (channelId == CHANNEL_CUSTOM) {
            val base = customBase?.trim().orEmpty()
            val model = customModel?.trim().orEmpty()
            val key = keyFor(CHANNEL_CUSTOM)?.trim().orEmpty()
            if (base.isNotEmpty() && model.isNotEmpty() && Provider.isPermittedBaseUrl(base)) {
                // 2026-10-23：自定义通道指向 Google 时**强制走原生协议**。
                // 真机形态之一：自定义通道里填 `generativelanguage.googleapis.com/v1beta/openai`
                // （Google 的 OpenAI 兼容层），那条路对 functionDeclarations 参数表的处理与原生不同
                // （同 9fc6bec0 的教训），工具参数会被模型丢弃/乱造；只有原生 `:generateContent`
                // 才带完整参数表。baseUrl 一并归一化成 `https://generativelanguage.googleapis.com/v1beta`。
                val google = isGoogleGenerativeBase(base)
                return runCatching {
                    Provider(
                        id = CHANNEL_CUSTOM,
                        label = "自定义通道",
                        protocol = if (google) LlmProtocol.GEMINI_NATIVE else protocolOf(customProtocol),
                        baseUrl = if (google) googleNativeBase(base) else base,
                        model = model,
                        apiKey = key,
                    )
                }.getOrDefault(Providers.UNCONFIGURED)
            }
            return Providers.UNCONFIGURED
        }
        // 第 1208 批（用户 2026-12-06）：没配置就是没配置 —— 不再兜底到 OPENROUTER_FREE。
        val chosen = Providers.of(channelId ?: "") ?: return Providers.UNCONFIGURED
        val userKey = keyFor(chosen.id)?.trim().orEmpty()
        val withKey = if (userKey.isEmpty()) chosen else Providers.withUserKey(chosen, userKey)
        val picked = presetModelFor(chosen.id) ?: return withKey
        val name = picked.id.trim()
        if (name.isEmpty() || name == withKey.model) return withKey
        return withKey.copy(model = name, contextWindow = picked.contextWindow, maxOutput = picked.maxOutput)
    }

    /**
     * 熔断**共用的一套候选规则**（第九十三批从 [fallbackFrom] 里原样抽出：
     * 一条判据都没改，只是从「当场取第一个」变成「先把名单列出来」）。
     *
     * 排除规则照旧：
     * - 排除当前通道（熔断的就是它，切回去等于没切）；
     * - 排除免费车道（第一百三十一批 ① 之后它是 OpenRouter 免费档，**要 Key 也能干活**，
     *   但它仍是"没得选才用"的默认值而不是降级去向：免费档有 50 次/天的额度上限，
     *   把它当降级去向等于拿用户的免费额度去兜另一条通道的故障）；
     * - 预设必须已填 Key。
     * 都不行再看自定义通道（三件齐才可用）；顺序照旧（Providers.all() 的预设序，自定义在最后）。
     * 全没有 ⇒ 空表（调用方走 ask_user，不抛异常）。
     */
    internal fun routeCandidates(
        currentId: String,
        keyFor: (String) -> String?,
        customBase: String? = null,
        customModel: String? = null,
        customProtocol: String? = null,
    ): List<Provider> {
        val out = mutableListOf<Provider>()
        Providers.all().forEach { p ->
            if (p.id != currentId && !p.builtinFree) {
                val key = keyFor(p.id)?.trim().orEmpty()
                if (key.isNotEmpty()) out += Providers.withUserKey(p, key)
            }
        }
        if (currentId != CHANNEL_CUSTOM) {
            val custom = resolve(CHANNEL_CUSTOM, keyFor, customBase, customModel, customProtocol)
            if (custom.id == CHANNEL_CUSTOM) out += custom
        }
        return out
    }

    /**
     * 熔断后的下一个通道（纯判据）：取 [routeCandidates] 的第一个。
     *
     * 第九十三批曾在这里挂「AUTO_ROUTE 开着就交给 [ModelRouter.plan] 排序」，但那个开关
     * 从落地起就没有写入口（`setAutoRoute` 生产零调用、key 私有），读到的永远是 false ⇒
     * 第一百六十九批按派工单 A 案整条移除。现在只有一条路径：**当前通道 + 候选名单第一个**。
     *
     * 本方法不写存储、不碰状态机：切不切、什么时候切仍是第六十四批的三个安全点说了算
     * （「当前模型」的真相仍然只在 SP 的 channel_id 那一处）。
     */
    internal fun fallbackFrom(
        currentId: String,
        keyFor: (String) -> String?,
        customBase: String? = null,
        customModel: String? = null,
        customProtocol: String? = null,
    ): Provider? =
        routeCandidates(currentId, keyFor, customBase, customModel, customProtocol).firstOrNull()
}
