// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十批 · SNN 跨进程状态文件（脑影状态.json）的版本、编解码与迁移。
//
// 版本策略（唯一真源＝CURRENT_VERSION）：
//   · v1（当前）：zones[].{zoneId,seed,v,theta,refractory,spikes,lastSpikes}，64 维逐值保存；
//   · v0（旧版最小导出）：文件没有 version 字段，只有 v/theta/spikes；
//     读到时补 refractory=0、lastSpikes=false、seed=0x5eed，迁到 v1（下次落盘写回 v1）；
//   · 版本号不在 0..CURRENT_VERSION：不兼容 ⇒ 整份拒收并隔离（不猜、不硬改）；
//   · 单区坏档（维度不是 64、非有限、seed 不符、重复物类）：只丢该区、其余区照常恢复。
// 数值用 java.lang.Double.toString（可精确往返）保存，保证重启后逐位一致。
package com.example.zhengdao.baopu.brain

import java.util.Locale

internal data class ZoneCarryState(
    val zoneId: String,
    val seed: Long,
    val potential: DoubleArray,
    val threshold: DoubleArray,
    val refractory: IntArray,
    val spikes: IntArray,
    val lastSpikes: BooleanArray,
)

internal data class CarrySnapshot(
    val version: Int,
    val savedAtMs: Long,
    val zones: List<ZoneCarryState>,
)

internal enum class CarryReadStatus { ABSENT, OK, MIGRATED, INCOMPATIBLE, CORRUPT }

internal data class CarryReadResult(
    val status: CarryReadStatus,
    val snapshot: CarrySnapshot?,
    val detail: String,
)

internal object ShadowCarryFormat {

    const val CURRENT_VERSION = 1
    const val LEGACY_VERSION = 0

    fun encode(snapshot: CarrySnapshot): String = buildString {
        append("{\"version\":").append(snapshot.version)
        append(",\"savedAtMs\":").append(snapshot.savedAtMs)
        append(",\"zones\":[")
        snapshot.zones.sortedBy { it.zoneId }.forEachIndexed { index, zone ->
            if (index > 0) append(',')
            appendZone(zone)
        }
        append("]}")
    }

    private fun StringBuilder.appendZone(zone: ZoneCarryState) {
        append("{\"zoneId\":\"").append(escape(zone.zoneId)).append('"')
        append(",\"seed\":").append(zone.seed)
        append(",\"v\":").append(doubles(zone.potential))
        append(",\"theta\":").append(doubles(zone.threshold))
        append(",\"refractory\":").append(zone.refractory.joinToString(",", prefix = "[", postfix = "]"))
        append(",\"spikes\":").append(zone.spikes.joinToString(",", prefix = "[", postfix = "]"))
        append(",\"lastSpikes\":")
            .append(zone.lastSpikes.joinToString(",", prefix = "[", postfix = "]") { if (it) "1" else "0" })
        append('}')
    }

    private fun doubles(values: DoubleArray): String =
        values.joinToString(",", prefix = "[", postfix = "]") { java.lang.Double.toString(it) }

    private fun escape(text: String): String = buildString {
        for (c in text) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c < ' ' -> append("\\u").append(String.format(Locale.ROOT, "%04x", c.code))
                else -> append(c)
            }
        }
    }

    fun decode(text: String): CarryReadResult {
        val root = runCatching { ShadowCarryJson.parseObject(text) }.getOrNull()
            ?: return CarryReadResult(CarryReadStatus.CORRUPT, null, "JSON 坏或顶层不是对象")
        val version = versionOf(root) ?: return CarryReadResult(CarryReadStatus.CORRUPT, null, "版本字段不合法")
        if (version < LEGACY_VERSION || version > CURRENT_VERSION) {
            return CarryReadResult(CarryReadStatus.INCOMPATIBLE, null, "版本 $version 不在 $LEGACY_VERSION..$CURRENT_VERSION")
        }
        val savedAt = when (val raw = root["savedAtMs"]) {
            null -> 0L
            is Long -> raw
            else -> return CarryReadResult(CarryReadStatus.CORRUPT, null, "savedAtMs 不是整数")
        }
        val rawZones = root["zones"] as? List<*>
            ?: return CarryReadResult(CarryReadStatus.CORRUPT, null, "缺 zones 数组")
        val parsed = parseZones(rawZones, version)
        if (parsed.zones.isEmpty() && parsed.rejected.isNotEmpty()) {
            return CarryReadResult(CarryReadStatus.CORRUPT, null, "全部区域坏档：${parsed.rejected.joinToString("；")}")
        }
        val status = if (version == LEGACY_VERSION) CarryReadStatus.MIGRATED else CarryReadStatus.OK
        val detail = if (parsed.rejected.isEmpty()) {
            "zone=${parsed.zones.size}"
        } else {
            "zone=${parsed.zones.size}，丢弃=${parsed.rejected.joinToString("；")}"
        }
        return CarryReadResult(status, CarrySnapshot(CURRENT_VERSION, savedAt, parsed.zones), detail)
    }

    private fun versionOf(root: Map<String, Any?>): Int? = when (val raw = root["version"]) {
        null -> LEGACY_VERSION
        is Long -> if (raw in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) raw.toInt() else -1
        else -> null
    }

    private data class ZonesParsed(val zones: List<ZoneCarryState>, val rejected: List<String>)

    private fun parseZones(rawZones: List<*>, version: Int): ZonesParsed {
        val zones = ArrayList<ZoneCarryState>()
        val rejected = ArrayList<String>()
        for (item in rawZones) {
            val map = item as? Map<*, *>
            if (map == null) {
                rejected += "非对象条目"
                continue
            }
            val fields = LinkedHashMap<String, Any?>()
            for ((k, v) in map) if (k is String) fields[k] = v
            runCatching { zoneOf(fields, version) }
                .onSuccess { zone ->
                    if (zones.any { it.zoneId == zone.zoneId }) {
                        rejected += "重复物类 ${zone.zoneId}"
                    } else {
                        zones += zone
                    }
                }
                .onFailure { rejected += (it.message ?: "坏区") }
        }
        return ZonesParsed(zones, rejected)
    }

    private fun zoneOf(fields: Map<String, Any?>, version: Int): ZoneCarryState {
        val zoneId = fields["zoneId"] as? String ?: throw IllegalArgumentException("zoneId 不是字符串")
        require(zoneId.isNotBlank()) { "zoneId 为空" }
        val seed = longOf(fields, "seed", LifParams.SEED, zoneId)
        require(seed == LifParams.SEED) { "$zoneId seed=$seed 与本版 ${LifParams.SEED} 不符" }
        val potential = doublesOf(fields, "v", zoneId)
        val threshold = doublesOf(fields, "theta", zoneId)
        require(potential.all { it.isFinite() }) { "$zoneId v 含非有限数" }
        require(threshold.all { it.isFinite() && it >= LifParams.THETA_BASE }) { "$zoneId theta 越界" }
        return ZoneCarryState(
            zoneId = zoneId,
            seed = seed,
            potential = potential,
            threshold = threshold,
            refractory = refractoryOf(fields, version, zoneId),
            spikes = spikesOf(fields, zoneId),
            lastSpikes = lastSpikesOf(fields, version, zoneId),
        )
    }

    private fun longOf(fields: Map<String, Any?>, key: String, default: Long, zone: String): Long =
        when (val raw = fields[key]) {
            null -> default
            is Long -> raw
            else -> throw IllegalArgumentException("$zone $key 不是整数")
        }

    private fun refractoryOf(fields: Map<String, Any?>, version: Int, zone: String): IntArray {
        if (version == LEGACY_VERSION && !fields.containsKey("refractory")) return IntArray(LifParams.N_TOTAL)
        val values = intsOf(fields, "refractory", zone)
        require(values.all { it in 0..LifParams.REFRACTORY_STEPS }) { "$zone refractory 越界" }
        return values
    }

    private fun spikesOf(fields: Map<String, Any?>, zone: String): IntArray {
        val values = intsOf(fields, "spikes", zone)
        require(values.all { it >= 0 }) { "$zone spikes 为负" }
        return values
    }

    private fun lastSpikesOf(fields: Map<String, Any?>, version: Int, zone: String): BooleanArray {
        if (version == LEGACY_VERSION && !fields.containsKey("lastSpikes")) {
            return BooleanArray(LifParams.N_TOTAL)
        }
        val list = fields["lastSpikes"] as? List<*>
            ?: throw IllegalArgumentException("$zone 缺 lastSpikes 数组")
        require(list.size == LifParams.N_TOTAL) {
            "$zone lastSpikes 长度=${list.size} 必须 ${LifParams.N_TOTAL}"
        }
        return BooleanArray(list.size) { index ->
            val bit = list[index] as? Long ?: throw IllegalArgumentException("$zone lastSpikes[$index] 不是 0/1")
            require(bit == 0L || bit == 1L) { "$zone lastSpikes[$index]=$bit 不是 0/1" }
            bit == 1L
        }
    }

    private fun doublesOf(fields: Map<String, Any?>, key: String, zone: String): DoubleArray {
        val list = fields[key] as? List<*> ?: throw IllegalArgumentException("$zone 缺 $key 数组")
        require(list.size == LifParams.N_TOTAL) { "$zone $key 长度=${list.size} 必须 ${LifParams.N_TOTAL}" }
        return DoubleArray(list.size) { index ->
            // 1470 验收补：JSON 的整数写法（如 v:[0,…]）会被读成 Long；数值字段须一并接受，不能只认 Double。
            val value = list[index] as? Number ?: throw IllegalArgumentException("$zone $key[$index] 不是数")
            value.toDouble()
        }
    }

    private fun intsOf(fields: Map<String, Any?>, key: String, zone: String): IntArray {
        val list = fields[key] as? List<*> ?: throw IllegalArgumentException("$zone 缺 $key 数组")
        require(list.size == LifParams.N_TOTAL) { "$zone $key 长度=${list.size} 必须 ${LifParams.N_TOTAL}" }
        return IntArray(list.size) { index ->
            val value = list[index] as? Long ?: throw IllegalArgumentException("$zone $key[$index] 不是整数")
            require(value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) { "$zone $key[$index] 越界" }
            value.toInt()
        }
    }
}
