// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

/**
 * 第六百九十三批 · 内置离线 ASR 模型目录与状态判据（纯 JVM）。
 *
 * 11-19 定案：模型随 APK 内置于 `app/src/main/assets/asr/`（不进 ABI 库目录），
 * 首启复制/解压到私有目录并做 sha256 校验；校验不过 ⇒ 本地档灰掉并提示，
 * **绝不静默回退系统 ASR**。这里只放「清单 + 状态纯判据」，不认识 Context / AssetManager，
 * 于是空文件、缺文件、坏哈希、版本不兼容四类都能在 JVM 单测里真跑出来。
 *
 * 体积口径：`assets/asr/` 里三个模型资产合计 20,266,783 B（19.3 MiB）≤ 25 MiB 预算；
 * `model.int8.onnx.gz.bin` 是 gzip 后的权重（`.bin` 后缀避开 aapt2 对 `.gz` 资产的
 * 构建期解压/去后缀），首启由 [java.util.zip.GZIPInputStream] 解压到私有目录，
 * 解压后的三份文件按 [AsrModelEntry.sha256] 逐个校验（不是校验压缩包了事）。
 */
internal enum class AsrModelState {
    /** 三份文件都在、非空、大小与 sha256 全对 ⇒ 本地档可用。 */
    READY,

    /** 私有目录里缺文件（首启还没装 / 被清掉）。 */
    ABSENT,

    /** 文件在但是 0 字节（空文件 / 复制中断）。 */
    EMPTY,

    /** 大小或 sha256 对不上（损坏 / 篡改）。 */
    CORRUPT,

    /** 清单 schema 或模型版本与这份代码不兼容。 */
    INCOMPATIBLE,
}

/** 清单里的一条：资产名 → 私有目录文件名、体积与期望 sha256。 */
internal data class AsrModelEntry(
    val name: String,
    val asset: String,
    val assetBytes: Long,
    val bytes: Long,
    val sha256: String,
    val gzip: Boolean,
)

/** 一次实测读数：装配层从私有目录读到的真实值（不构造、不推断）。 */
internal data class AsrModelReading(
    val exists: Boolean,
    val bytes: Long,
    val sha256: String,
)

internal object AsrModelCatalog {

    const val SCHEMA = 1
    const val ENGINE = "sherpa-onnx"
    const val ENGINE_VERSION = "2.0.4"
    const val MODEL = "sherpa-onnx-streaming-zipformer-small-ctc-zh-int8-2025-04-01"
    const val LICENSE = "Apache-2.0"

    /** assets 里的目录（不进 jniLibs/ABI 目录）。 */
    const val ASSET_DIR = "asr"
    const val ASSET_MANIFEST = "$ASSET_DIR/manifest.json"

    /** 私有目录：filesDir/asr/。 */
    const val INSTALL_DIR = ASSET_DIR

    const val SAMPLE_RATE = 16_000
    const val MODELING_UNIT = "bpe"
    const val DECODING_METHOD = "greedy_search"

    /** 11-19 体积预算：随包模型 ≤25 MiB（按 1024² 算）。 */
    const val MAX_ASSET_BYTES = 25L * 1024L * 1024L

    val ENTRIES: List<AsrModelEntry> = listOf(
        AsrModelEntry(
            name = "model.int8.onnx",
            asset = "model.int8.onnx.gz.bin",
            assetBytes = 19_998_237L,
            bytes = 26_342_340L,
            sha256 = "68c9c943840f7d9cf3e8a4970ba50f404feb5277f611fa82b7e72267786fa84a",
            gzip = true,
        ),
        AsrModelEntry(
            name = "tokens.txt",
            asset = "tokens.txt",
            assetBytes = 13_366L,
            bytes = 13_366L,
            sha256 = "6fed8c6c248516f38e7faa19404b57413e8ce259f1cbc1fa4aebc86eac32fdfd",
            gzip = false,
        ),
        AsrModelEntry(
            name = "bbpe.model",
            asset = "bbpe.model",
            assetBytes = 255_180L,
            bytes = 255_180L,
            sha256 = "503204e0690eff065e30d0e01898c9ab06d0e6dc376a741eb6846198f95b2f82",
            gzip = false,
        ),
    )

    /** 随包资产总体积（判据只读这一处，不许别处另算一份）。 */
    fun totalAssetBytes(): Long = ENTRIES.sumOf { it.assetBytes }

    fun withinBudget(totalAssetBytes: Long = totalAssetBytes()): Boolean =
        totalAssetBytes in 1..MAX_ASSET_BYTES

    /**
     * 状态判据：缺 → ABSENT；0 字节 → EMPTY；大小/哈希不符 → CORRUPT；全对 → READY。
     * 负例就在这几行里：把任一哈希改一个字符必须立刻从 READY 变 CORRUPT。
     * 第 1494 批：`entries` 默认仍是随包清单 [ENTRIES]；受控状态缓存可注入同口径的小清单做行为判据。
     */
    fun stateOf(
        readings: Map<String, AsrModelReading>,
        schema: Int = SCHEMA,
        entries: List<AsrModelEntry> = ENTRIES,
    ): AsrModelState {
        if (schema != SCHEMA) return AsrModelState.INCOMPATIBLE
        for (entry in entries) {
            val seen = readings[entry.name] ?: return AsrModelState.ABSENT
            if (!seen.exists) return AsrModelState.ABSENT
            if (seen.bytes <= 0L) return AsrModelState.EMPTY
            if (seen.bytes != entry.bytes) return AsrModelState.CORRUPT
            if (!seen.sha256.equals(entry.sha256, ignoreCase = true)) return AsrModelState.CORRUPT
        }
        return AsrModelState.READY
    }

    /** 只有 READY 才叫「装上了」；空/损坏/不兼容一律不算装上。 */
    fun installed(state: AsrModelState): Boolean = state == AsrModelState.READY

    /**
     * 通道解析：LOCAL 且 READY ⇒ LOCAL；LOCAL 且非 READY ⇒ **null（拒绝起步，不降级）**；
     * SYSTEM 永远 SYSTEM（显式可选，不因为本地坏了就被改掉，也不因为本地好了就被顶掉）。
     * 返回 null 表示「本轮不许起识别」，绝不返回 SYSTEM 充当静默回退。
     */
    fun resolveSource(preferred: VoiceSource, state: AsrModelState): VoiceSource? = when (preferred) {
        VoiceSource.SYSTEM -> VoiceSource.SYSTEM
        VoiceSource.LOCAL -> if (installed(state)) VoiceSource.LOCAL else null
    }

    /** 端口选择：只有 LOCAL 走本地实现；SYSTEM 走系统端口。两档共用 [SpeechSessionPort] 接口。 */
    fun usesLocalPort(source: VoiceSource): Boolean = source == VoiceSource.LOCAL
}
