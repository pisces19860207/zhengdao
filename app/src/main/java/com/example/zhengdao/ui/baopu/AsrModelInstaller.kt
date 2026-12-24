// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui.baopu

import android.content.Context
import com.example.zhengdao.baopu.voice.AsrModelCatalog
import com.example.zhengdao.baopu.voice.AsrModelEntry
import com.example.zhengdao.baopu.voice.AsrModelReading
import com.example.zhengdao.baopu.voice.AsrModelState
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * 第六百九十三批 · 内置模型首启落位（装配层，唯一碰模型文件的地方）。
 *
 * 口径（11-19 定案）：模型随 APK 内置于 `assets/asr/`，**首启解压/复制到私有目录**
 * `filesDir/asr/`，逐文件 sha256 校验；校验不过 ⇒ 本地档灰掉并提示，**绝不静默回退系统 ASR**。
 *
 * 硬线：
 * - 只读写 `filesDir` 私有目录里的**模型**文件；音频一个字节都不落盘（见 [LocalSpeechEngine]）。
 * - 零网络：本类没有任何网络/下载 API，模型只能来自随包 assets。
 * - 不崩：assets 缺文件 / 解压失败 / 写盘失败一律收成状态读数，不抛给界面。
 * - 只删自己刚写的 `.tmp`（单文件、当场创建），不批量清理、不动别的目录。
 */
internal class AsrModelInstaller(private val ctx: Context) {

    /** 首启调用一次；已经是 READY 就原样返回，不重复解压。 */
    fun ensureInstalled(): AsrModelState {
        val schema = manifestSchema()
        if (schema != AsrModelCatalog.SCHEMA) return AsrModelState.INCOMPATIBLE
        val before = state(schema)
        if (before == AsrModelState.READY) return before
        return install(schema)
    }

    /** 当前私有目录的真实状态（缺 / 空 / 坏 / 不兼容 / 就绪）。 */
    fun state(schema: Int = manifestSchema()): AsrModelState =
        AsrModelCatalog.stateOf(readings(), schema)

    /** 给本地引擎的三个绝对路径；只在 READY 之后调用。 */
    fun paths(): Map<String, String> =
        AsrModelCatalog.ENTRIES.associate { it.name to File(installDir(), it.name).absolutePath }

    private fun install(schema: Int): AsrModelState {
        val dir = installDir()
        if (!dir.isDirectory && !dir.mkdirs()) return AsrModelState.CORRUPT
        for (entry in AsrModelCatalog.ENTRIES) {
            if (!writeOne(dir, entry)) return AsrModelState.CORRUPT
        }
        return state(schema)
    }

    /** 单文件：assets → 临时文件（边写边算 sha256）→ 校验 → 改名。失败只丢自己的临时文件。 */
    private fun writeOne(dir: File, entry: AsrModelEntry): Boolean {
        val tmp = File(dir, entry.name + TMP_SUFFIX)
        val target = File(dir, entry.name)
        val written = runCatching {
            openAsset(entry).use { input ->
                tmp.outputStream().use { out ->
                    val digest = MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(BUFFER_BYTES)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        total += n
                    }
                    out.flush()
                    DigestResult(total, hex(digest.digest()))
                }
            }
        }.getOrNull() ?: return dropTmp(tmp)
        if (written.bytes != entry.bytes || !written.sha256.equals(entry.sha256, ignoreCase = true)) {
            return dropTmp(tmp)
        }
        if (target.exists() && !target.delete()) return dropTmp(tmp)
        return if (tmp.renameTo(target)) true else dropTmp(tmp)
    }

    private fun dropTmp(tmp: File): Boolean {
        runCatching { if (tmp.exists()) tmp.delete() }
        return false
    }

    private fun openAsset(entry: AsrModelEntry): InputStream {
        val raw = ctx.assets.open(AsrModelCatalog.ASSET_DIR + "/" + entry.asset)
        return if (entry.gzip) GZIPInputStream(raw) else raw
    }

    private fun readings(): Map<String, AsrModelReading> =
        AsrModelCatalog.ENTRIES.associate { entry ->
            val f = File(installDir(), entry.name)
            val seen = runCatching {
                if (!f.isFile) {
                    AsrModelReading(false, 0L, "")
                } else {
                    val bytes = f.readBytes()
                    AsrModelReading(true, bytes.size.toLong(), hex(MessageDigest.getInstance("SHA-256").digest(bytes)))
                }
            }.getOrDefault(AsrModelReading(false, 0L, ""))
            entry.name to seen
        }

    /** manifest.json 只是随包可核对的镜像；schema 不符即「不兼容」，不许拿旧模型硬跑。 */
    private fun manifestSchema(): Int = runCatching {
        val text = ctx.assets.open(AsrModelCatalog.ASSET_MANIFEST)
            .bufferedReader().use { it.readText() }
        Regex("\"schema\"\\s*:\\s*(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: -1
    }.getOrDefault(-1)

    private fun installDir(): File = File(ctx.filesDir, AsrModelCatalog.INSTALL_DIR)

    private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) append(HEX[(b.toInt() shr 4) and 0xF]).append(HEX[b.toInt() and 0xF])
    }

    private data class DigestResult(val bytes: Long, val sha256: String)

    companion object {
        private const val TMP_SUFFIX = ".tmp"
        private const val BUFFER_BYTES = 64 * 1024
        private const val HEX = "0123456789abcdef"
    }
}
