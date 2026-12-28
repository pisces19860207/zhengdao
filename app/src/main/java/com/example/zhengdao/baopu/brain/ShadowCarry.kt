// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十批 · SNN 影子跨轮状态层（按账根 + 物类持有 ShadowNet 实例）。
// 第一千四百七十批 · 跨进程状态持久化：
//   · 落盘文件：<账根>/脑影状态.json（与 脑影.jsonl 同级）；版本/迁移见 [ShadowCarryFormat]；
//   · 保存时机/频率：每轮收工（[BrainShadow.onRoundEnd]）有活跃步才写一次，一轮一账根一文件；
//     安静轮零步进 ⇒ 状态不变不重写；原子替换（临时文件 + REPLACE_EXISTING）；
//   · 恢复时机：进程重启后首次触碰该账根（netFor / onRoundEnd）懒加载一次；
//   · 第一千五百零二批：读取来源四态 ABSENT / READ_FAILED / CORRUPT / VALID：
//     ABSENT（无文件）⇒ 沿用首次新网；CORRUPT（坏 JSON/不兼容）⇒ 沿用 .bad 隔离；
//     READ_FAILED（文件存在但读 I/O 失败）⇒ 保留旧档、不隔离不删、不登记持久网、save 恒拒绝
//     覆盖（上层仍可拿一次性临时网跑本轮）；VALID ⇒ 正常恢复/迁移；
//   · 共享边界：同一账根跨进程共享同一文件，但**不保证多进程同时保存**（无文件锁/版本比较；
//     唯一临时文件名只避免临时文件互相覆盖/误删，进程内由本对象 synchronized 串行）；
//   · 过期清理：TTL=30 天；载入时按 savedAtMs 判过期并删文件；每轮收工/显式 [pruneExpired]
//     按 lastAccessMs 清理内存 byRoot 桶并删过期文件（READ_FAILED 桶只清内存不删旧档）；
//     无墙钟（nowMs 由接线层传入，缺省 -1 不判过期）。
// 不落盘什么：拓扑（入边表）、权重、偏置——由 `Random(seed xor fnv1a(zoneId))` 确定性重建，不改模型。
package com.example.zhengdao.baopu.brain

import java.io.File

/** 1502：账根载入来源四态（旧版迁移仍归 VALID；不兼容与坏档归 CORRUPT）。 */
internal enum class CarrySource { ABSENT, READ_FAILED, CORRUPT, VALID }

internal object ShadowCarry {

    /** 状态 TTL（30 天）；过期即丢弃，不拿旧状态继续推。 */
    const val STATE_TTL_MS = 30L * 24 * 60 * 60 * 1000L

    /** 只读回显行头（WorldModel.snnCarry → SimStep.snnCarry → BrainShadow.carryStateLine）。 */
    const val STATUS_HEAD = "[SNN跨进程]"
    const val ABSENT = "$STATUS_HEAD absent"

    /** 时间未知（旧调用方不传 nowMs）：不做过期判定。 */
    const val NO_TIME = -1L

    private const val DAY_MS = 24L * 60 * 60 * 1000L

    private class Bucket(val root: File) {
        val nets = HashMap<String, ShadowNet>()
        var loaded = false
        var lastAccessMs = NO_TIME
        var state: String = "未载入"
        var lastSave: String = "未落盘"
        var needsUpgrade = false
        var source: CarrySource? = null
    }

    private val byRoot = HashMap<String, Bucket>()

    @Volatile
    private var lastRootKey: String? = null

    private fun rootKey(root: File): String = root.absoluteFile.normalize().path

    /**
     * 取（没有就建）该账根该物类的影子网；首次触碰账根时先从磁盘恢复。
     * 同一实例跨轮复用 ⇒ 状态延续；跨进程由 脑影状态.json 恢复。
     */
    fun netFor(root: File, zoneId: String, nowMs: Long = NO_TIME): ShadowNet = synchronized(this) {
        val key = rootKey(root)
        val bucket = byRoot.getOrPut(key) { Bucket(root).also { load(it, nowMs) } }
        // 1502：READ_FAILED 桶不登记持久网；仍给一次性临时网跑本轮，save 恒拒绝覆盖旧档。
        val net = if (bucket.source == CarrySource.READ_FAILED) {
            ShadowNet(zoneId)
        } else {
            bucket.nets.getOrPut(zoneId) { ShadowNet(zoneId) }
        }
        touch(bucket, nowMs)
        lastRootKey = key
        net
    }

    /** 该账根当前持有的物类数（读数行/测试用；未载入前为 0）。 */
    fun heldZones(root: File): Int = synchronized(this) { byRoot[rootKey(root)]?.nets?.size ?: 0 }

    /** 1502：该账根载入来源四态（测试/诊断用；未载入 ⇒ null）。 */
    fun sourceOf(root: File): CarrySource? = synchronized(this) { byRoot[rootKey(root)]?.source }

    /** 该账根是否刚从 v0 迁移、尚未写回 v1（安静轮也要补写一次）。 */
    fun pendingUpgrade(root: File): Boolean = synchronized(this) { byRoot[rootKey(root)]?.needsUpgrade == true }

    /**
     * 落盘当前账根的内存网状态（原子替换；失败返回 false 不抛）。
     * 编码版本恒为当前版本；zones 按 zoneId 排序 ⇒ 同状态逐字节确定。
     */
    fun save(root: File, nowMs: Long = NO_TIME): Boolean {
        return synchronized(this) {
            val bucket = byRoot[rootKey(root)] ?: return false
            if (bucket.source == CarrySource.READ_FAILED) {
                // 1502：读失败保护——旧档可能完好，绝不用新网覆盖；可观测但不抛。
                bucket.lastSave = "失败"
                touch(bucket, nowMs)
                return false
            }
            val zones = bucket.nets.values.sortedBy { it.zoneId }.map { zoneStateOf(it) }
            val savedAt = if (nowMs >= 0) nowMs else 0L
            val text = ShadowCarryFormat.encode(CarrySnapshot(ShadowCarryFormat.CURRENT_VERSION, savedAt, zones))
            val ok = ShadowRecorder.writeState(root, text)
            bucket.lastSave = if (ok) "成功" else "失败"
            if (ok) bucket.needsUpgrade = false
            touch(bucket, nowMs)
            ok
        }
    }

    /**
     * 过期清理：内存 byRoot 桶按 lastAccessMs 超 TTL 移除并删其状态文件；返回清掉的内存桶数。
     * nowMs < 0 ⇒ 不判（保持旧调用语义）。
     */
    fun pruneExpired(nowMs: Long, ttlMs: Long = STATE_TTL_MS): Int {
        return synchronized(this) {
            if (nowMs < 0) return 0
            val dead = byRoot.entries.filter { (_, bucket) ->
                bucket.lastAccessMs >= 0 && nowMs - bucket.lastAccessMs > ttlMs
            }
            for ((key, bucket) in dead) {
                byRoot.remove(key)
                // 1502：READ_FAILED 桶只清内存，绝不删盘上旧档。
                if (bucket.source != CarrySource.READ_FAILED) ShadowRecorder.deleteState(bucket.root)
                if (lastRootKey == key) lastRootKey = null
            }
            dead.size
        }
    }

    /** 只读回显（WorldModel 门面可读）：最近一次触碰的账根状态摘要；未触碰/已清 ⇒ absent。 */
    fun statusLine(): String {
        return synchronized(this) {
            val key = lastRootKey ?: return ABSENT
            val bucket = byRoot[key] ?: return ABSENT
            val onDisk = if (ShadowRecorder.stateFile(bucket.root).isFile) "是" else "否"
            "$STATUS_HEAD 版本=${ShadowCarryFormat.CURRENT_VERSION}｜物类=${bucket.nets.size}" +
                "｜落盘=$onDisk｜最近保存=${bucket.lastSave}｜状态=${bucket.state}" +
                "｜TTL天=${STATE_TTL_MS / DAY_MS}"
        }
    }

    /** 测试收尾：清空进程内全部跨轮状态（不删盘；用于模拟进程重启）。 */
    fun resetForTest() {
        synchronized(this) {
            byRoot.clear()
            lastRootKey = null
        }
    }

    private fun touch(bucket: Bucket, nowMs: Long) {
        if (nowMs >= 0) bucket.lastAccessMs = nowMs
    }

    private fun load(bucket: Bucket, nowMs: Long) {
        bucket.loaded = true
        val read = ShadowRecorder.readState(bucket.root)
        if (read.kind == StateReadKind.FAILED) {
            // 1502：读失败 ≠ absent：保留旧档、不隔离不删、不建新网。
            bucket.source = CarrySource.READ_FAILED
            bucket.state = "读取失败"
            return
        }
        if (read.kind == StateReadKind.ABSENT) {
            bucket.source = CarrySource.ABSENT
            bucket.state = "新网"
            return
        }
        val result = ShadowCarryFormat.decode(read.text ?: "")
        if (result.status == CarryReadStatus.INCOMPATIBLE || result.status == CarryReadStatus.CORRUPT) {
            ShadowRecorder.quarantineState(bucket.root)
            bucket.source = CarrySource.CORRUPT
            bucket.state = if (result.status == CarryReadStatus.INCOMPATIBLE) "不兼容已隔离" else "损坏已隔离"
            return
        }
        val snapshot = result.snapshot
        if (snapshot == null) {
            bucket.source = CarrySource.ABSENT
            bucket.state = "新网"
            return
        }
        if (expired(snapshot, bucket.root, nowMs)) {
            ShadowRecorder.deleteState(bucket.root)
            bucket.source = CarrySource.VALID
            bucket.state = "已过期清理"
            return
        }
        for (zone in snapshot.zones) {
            val net = ShadowNet(zone.zoneId)
            applyState(net, zone)
            bucket.nets[zone.zoneId] = net
        }
        bucket.source = CarrySource.VALID
        bucket.state = if (result.status == CarryReadStatus.MIGRATED) "已迁移" else "已恢复"
        bucket.needsUpgrade = result.status == CarryReadStatus.MIGRATED
        touch(bucket, nowMs)
    }

    private fun expired(snapshot: CarrySnapshot, root: File, nowMs: Long): Boolean {
        if (nowMs < 0) return false
        val savedAt = if (snapshot.savedAtMs > 0) {
            snapshot.savedAtMs
        } else {
            ShadowRecorder.stateFile(root).lastModified()
        }
        return savedAt > 0 && nowMs - savedAt > STATE_TTL_MS
    }

    private fun applyState(net: ShadowNet, zone: ZoneCarryState) {
        net.neurons.forEachIndexed { index, neuron ->
            neuron.restoreCarry(
                NeuronCarry(
                    potential = zone.potential[index],
                    threshold = zone.threshold[index],
                    refractory = zone.refractory[index],
                    spikes = zone.spikes[index],
                ),
            )
        }
        zone.lastSpikes.copyInto(net.lastSpikes)
    }

    private fun zoneStateOf(net: ShadowNet): ZoneCarryState {
        val carries = net.neurons.map { it.carryState() }
        return ZoneCarryState(
            zoneId = net.zoneId,
            seed = LifParams.SEED,
            potential = DoubleArray(carries.size) { carries[it].potential },
            threshold = DoubleArray(carries.size) { carries[it].threshold },
            refractory = IntArray(carries.size) { carries[it].refractory },
            spikes = IntArray(carries.size) { carries[it].spikes },
            lastSpikes = net.lastSpikes.copyOf(),
        )
    }
}