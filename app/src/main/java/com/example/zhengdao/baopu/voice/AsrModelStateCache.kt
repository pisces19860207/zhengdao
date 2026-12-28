// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.io.File
import java.security.MessageDigest

/**
 * 第 1494 批 · 私有目录模型状态的受控缓存（纯 JVM）。
 *
 * 问题：`state()` 每次都会对三份模型文件逐个 `readBytes()` ＋ SHA-256（约 26 MB）；
 * 状态组装 / 重复查询反复走到这里，每次都要把全量校验重跑一遍。
 *
 * 口径：
 * - 缓存键 = 三份模型文件的元数据指纹（是否存在 / 字节数 / 修改时间），只缓存**结论**，不缓存文件字节；
 * - 指纹一致 ⇒ 命中：零 `readBytes`、零 SHA-256；指纹任一项变化（缺失、尺寸、修改时间）⇒ 失效并重新完整校验；
 * - [invalidate] 显式失效：重新安装完成、用户显式刷新后，下一次 [state] 必须重新完整读取 + SHA-256；
 * - 只活在本对象字段里：不写盘、不跨进程、不跨应用重启 ⇒ 进程重启后的冷启动第一次 [state] 必做完整校验；
 * - 损坏 / 缺失 / 空文件 / 不兼容同样如实照旧返回，绝不给 READY。
 */
internal data class AsrModelStamp(val exists: Boolean, val bytes: Long, val modifiedMs: Long)

/** 缓存计数（证据用）：元数据检查次数 / 完整校验次数 / 逐文件读取次数 / 逐文件哈希次数 / 命中 / 未命中。 */
internal data class AsrStateCacheStats(
    val metadataChecks: Long,
    val fullValidations: Long,
    val fileReads: Long,
    val fileHashes: Long,
    val hits: Long,
    val misses: Long,
)

internal class AsrModelStateCache(
    private val dir: File,
    private val entries: List<AsrModelEntry> = AsrModelCatalog.ENTRIES,
) {
    private val lock = Any()
    private var cachedState: AsrModelState? = null
    private var cachedSchema: Int = -1
    private var cachedStamp: List<AsrModelStamp>? = null
    private var metadataChecks = 0L
    private var fullValidations = 0L
    private var fileReads = 0L
    private var fileHashes = 0L
    private var hits = 0L
    private var misses = 0L

    fun stats(): AsrStateCacheStats = synchronized(lock) {
        AsrStateCacheStats(metadataChecks, fullValidations, fileReads, fileHashes, hits, misses)
    }

    /** 真实状态（缺 / 空 / 坏 / 不兼容 / 就绪）；指纹命中直接返回上次结论，不读字节。 */
    fun state(schema: Int = AsrModelCatalog.SCHEMA): AsrModelState = synchronized(lock) {
        if (schema != AsrModelCatalog.SCHEMA) return@synchronized AsrModelState.INCOMPATIBLE
        val stamp = entries.map { stampOf(File(dir, it.name)) }
        metadataChecks += 1
        val cached = cachedState
        if (cached != null && cachedSchema == schema && cachedStamp == stamp) {
            hits += 1
            return@synchronized cached
        }
        misses += 1
        val readings = entries.associate { entry ->
            entry.name to readAndHash(File(dir, entry.name))
        }
        fullValidations += 1
        val next = AsrModelCatalog.stateOf(readings, schema, entries)
        cachedState = next
        cachedSchema = schema
        cachedStamp = stamp
        next
    }

    /** 缓存是否已不可信：从未校验过，或当前元数据指纹已与缓存时不同。只看元数据，不读字节。 */
    fun isStale(): Boolean = synchronized(lock) {
        metadataChecks += 1
        cachedState == null || cachedStamp != entries.map { stampOf(File(dir, it.name)) }
    }

    /** 显式失效：下一次 [state] 必须重新完整读取 + SHA-256。 */
    fun invalidate() = synchronized(lock) {
        cachedState = null
        cachedSchema = -1
        cachedStamp = null
    }

    private fun stampOf(f: File): AsrModelStamp = runCatching {
        if (!f.isFile) AsrModelStamp(false, 0L, 0L) else AsrModelStamp(true, f.length(), f.lastModified())
    }.getOrDefault(AsrModelStamp(false, 0L, 0L))

    private fun readAndHash(f: File): AsrModelReading = runCatching {
        if (!f.isFile) {
            AsrModelReading(false, 0L, "")
        } else {
            val raw = f.readBytes()
            fileReads += 1
            fileHashes += 1
            AsrModelReading(true, raw.size.toLong(), hex(MessageDigest.getInstance("SHA-256").digest(raw)))
        }
    }.getOrDefault(AsrModelReading(false, 0L, ""))

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) append(HEX[(b.toInt() shr 4) and 0xF]).append(HEX[b.toInt() and 0xF])
    }

    private companion object {
        const val HEX = "0123456789abcdef"
    }
}

/**
 * 第 1494 批 · 进程内状态缓存注册表：同一模型目录（`filesDir/asr`）在进程内共用一份缓存。
 *
 * 装配层的 [com.example.zhengdao.ui.baopu.AndroidSpeechEngine] 与受管加载句柄各持一个安装器实例，
 * 若各缓存各的，同一次页面组装仍会校验两遍。这里只按目录路径复用内存对象——
 * 不落盘、不跨进程，进程重启即清空（冷启动照旧完整校验）。
 */
internal object AsrModelStateCaches {
    private val byDir = HashMap<String, AsrModelStateCache>()

    fun forDir(dir: File): AsrModelStateCache = synchronized(this) {
        byDir.getOrPut(dir.absolutePath) { AsrModelStateCache(dir) }
    }
}
