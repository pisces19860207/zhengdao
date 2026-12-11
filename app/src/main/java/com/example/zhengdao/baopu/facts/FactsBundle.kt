// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百零三批 · facts 随包内置（供给层）。
// 病根（1296 设备基线实证）：docs/facts/ 14 件在设备上、APK 里 0 件 ⇒ AnatomyZones.load:33
// 在新装/清数据的机器上必崩。本层把 14 件打进 assets/facts/，首启/运行时缺失才导出到
// 工作根 docs/facts/：assets 读 → writeAtomic 写；已存在一律不覆盖（用户可能改过）。
//
// 三条硬纪律：
//   ① facts 是数据不是代码：assets/facts/manifest.json 带 version + 每件 sha256 + 字节数，
//      升级能识别旧版；校验不符（包被改）⇒ 拒绝导出该件，绝不写进工作根。
//   ② 只补缺失：目标 isFile ⇒ 原样保留（哪怕内容与内置不同——那是用户改过的）。
//   ③ 与 1292 协作：本层只管"给到"；缺文件/校验失败时不写、不抛到调用方之外，
//      降级＋提示归 1292。本层绝不因缺文件崩，也不改 AnatomyZones 的任何口径。
//
// 顶层声明全 internal（硬规七）：公开面零变化。
package com.example.zhengdao.baopu.facts

import android.content.Context
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject

/** 随包事实包：唯一对外出口（全 internal，只服务 :app）。 */
internal object FactsBundle {
    /** assets 侧目录与清单名。 */
    const val ASSETS_DIR = "facts"
    const val MANIFEST_NAME = "manifest.json"
    const val MANIFEST_ASSET = "$ASSETS_DIR/$MANIFEST_NAME"

    /** 工作根下的目标目录——与 AnatomyZones.REL_PATH 的父目录逐字一致。 */
    const val REL_DIR = "docs/facts"

    /** 清单 schema 与内置版本。升级时版本＋1；旧版能被识别。 */
    const val SCHEMA = "facts-bundle/v1"
    const val VERSION = 1

    /** 清单里的一件：文件名（basename，不许含路径分隔符）＋ sha256 ＋ 字节数。 */
    data class Entry(val file: String, val sha256: String, val bytes: Long)

    /** 解析后的清单：schema 必须是 [SCHEMA]，version 必须 > 0，files 非空且唯一。 */
    data class Manifest(val version: Int, val files: List<Entry>)

    /**
     * 解析清单（纯函数，fail-closed）。格式错、版本错、缺字段、重复文件名、
     * 文件名带路径分隔符、sha256 非 64 位小写 hex、字节数 ≤ 0 ⇒ 抛 [IllegalArgumentException]。
     */
    fun parseManifest(json: String): Manifest {
        val root = JSONObject(json)
        require(root.optString("schema") == SCHEMA) { "facts 清单 schema 必须是 $SCHEMA" }
        val version = root.optInt("version", 0)
        require(version > 0) { "facts 清单 version 必须 > 0" }
        val arr = root.optJSONArray("files") ?: throw IllegalArgumentException("facts 清单缺 files")
        val entries = (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val file = o.optString("file")
            require(file.isNotBlank() && !file.contains('/') && !file.contains('\\')) {
                "facts 文件名必须是 basename：$file"
            }
            val sha = o.optString("sha256")
            require(SHA64.matches(sha)) { "facts sha256 必须是 64 位小写 hex：$file" }
            val bytes = o.optLong("bytes", 0L)
            require(bytes > 0L) { "facts 字节数必须 > 0：$file" }
            Entry(file, sha, bytes)
        }
        require(entries.isNotEmpty()) { "facts 清单 files 为空" }
        require(entries.map { it.file }.toSet().size == entries.size) { "facts 清单文件名重复" }
        return Manifest(version, entries.sortedBy { it.file })
    }

    private val SHA64 = Regex("[0-9a-f]{64}")

    /** sha256 小写 hex（供导出前校验内置件与测试自证）。 */
    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /**
     * 仓库形态归一：CRLF → LF。
     *
     * 清单的 `bytes`／`sha256` 一律按 **LF 形态**记（`tools/gen-facts-manifest.py` 生成）。
     * 为什么必须归一：`* text=auto` 下 Linux 检出是 LF、Windows 工作树是 CRLF，同一件差 N 个字节；
     * 清单若按本机字节生成，Windows 打包的 assets 能过、CI 的 assets 全被判「校验不符」⇒ 一件都不导出
     * （ci #2496 实测：8388 vs 8123，written=0）。APK 里的 assets 就是仓库形态，归一是唯一稳定的口径。
     */
    private fun lf(bytes: ByteArray): ByteArray =
        if (bytes.indexOf(0x0D) < 0) bytes
        else bytes.toString(Charsets.UTF_8).replace("\r\n", "\n").toByteArray(Charsets.UTF_8)

    /**
     * 导出结果：written=本次新写；kept=已存在原样保留；rejected=校验不符未写；failed=IO 失败。
     * 只给计数与文件名，不给内容——调用方据此写一行可读日志。
     */
    data class Result(
        val written: List<String>,
        val kept: List<String>,
        val rejected: List<String>,
        val failed: List<String>,
    ) {
        val ok: Boolean get() = rejected.isEmpty() && failed.isEmpty()
    }

    /**
     * 把内置清单里的文件导出到 [workspaceRoot]/docs/facts/。
     *
     * [readAsset] 吃 assets 相对路径，返回字节或 null（不存在）；测试用它喂负例，生产传
     * `context.assets::open` 的包装。[writeAtomic] 同 [com.example.zhengdao.baopu.state.workscope.WorkScopeStore.writeAtomic]
     * 的签名（目标、文本、可选写中断钩子）——注入是为了测试模拟写失败。
     *
     * 每件三步：① 目标 isFile ⇒ kept，绝不写；② 读 assets 字节，sha256/字节数与清单不符 ⇒
     * rejected，绝不写；③ writeAtomic 写 UTF-8 文本（facts 全是 UTF-8，已逐件核过往返一致）。
     * 单件失败不影响其余件；整段不抛（除清单本身非法——那交给 install 的 runCatching）。
     */
    fun export(
        workspaceRoot: File,
        readAsset: (String) -> ByteArray?,
        writeAtomic: (File, String, (File, String) -> Unit) -> Boolean,
    ): Result {
        val manifestJson = readAsset(MANIFEST_ASSET)?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("内置 facts 清单不存在：$MANIFEST_ASSET")
        val manifest = parseManifest(manifestJson)
        val targetDir = File(workspaceRoot, REL_DIR)
        val written = mutableListOf<String>()
        val kept = mutableListOf<String>()
        val rejected = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (entry in manifest.files) {
            when (exportOne(targetDir, entry, readAsset, writeAtomic)) {
                Outcome.WRITTEN -> written += entry.file
                Outcome.KEPT -> kept += entry.file
                Outcome.REJECTED -> rejected += entry.file
                Outcome.FAILED -> failed += entry.file
            }
        }
        return Result(written, kept, rejected, failed)
    }

    /** 单件导出结果；[export] 只按它归桶，不再自己长分支（detekt 复杂度预算只降不升）。 */
    private enum class Outcome { WRITTEN, KEPT, REJECTED, FAILED }

    /**
     * 导出一件：已存在 ⇒ KEPT（绝不覆盖）；assets 缺失或校验不符 ⇒ REJECTED；建目录/写盘失败 ⇒ FAILED。
     * 校验按 **LF 归一**后的字节比（与清单生成器同口径）。
     */
    private fun exportOne(
        targetDir: File,
        entry: Entry,
        readAsset: (String) -> ByteArray?,
        writeAtomic: (File, String, (File, String) -> Unit) -> Boolean,
    ): Outcome {
        val target = File(targetDir, entry.file)
        if (target.isFile) return Outcome.KEPT
        val bytes = readAsset("$ASSETS_DIR/${entry.file}")?.let { lf(it) } ?: return Outcome.REJECTED
        if (bytes.size.toLong() != entry.bytes || sha256(bytes) != entry.sha256) return Outcome.REJECTED
        val parent = target.parentFile ?: return Outcome.FAILED
        if (!parent.isDirectory && !parent.mkdirs()) return Outcome.FAILED
        val text = bytes.toString(Charsets.UTF_8)
        val ok = writeAtomic(target, text) { f, t -> f.writeText(t, Charsets.UTF_8) }
        return if (ok) Outcome.WRITTEN else Outcome.FAILED
    }

    /**
     * 生产安装入口：首启把缺失的 facts 导出到工作根。只读 assets + 写工作根，主线程零 IO
     * （丢后台线程，遵守 264 主线程读盘探针）；任何失败只落一行日志，绝不阻断启动、绝不抛
     * （缺文件的降级＋提示归 1292）。
     */
    fun install(context: Context) {
        Thread {
            runCatching {
                val appCtx = context.applicationContext
                // 工作根解析也在后台：BaopuWorkspace.hostDir 会读 SharedPreferences + mkdirs。
                val workspaceRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
                val assets = appCtx.assets
                val result = export(
                    workspaceRoot,
                    readAsset = { rel ->
                        runCatching { assets.open(rel).use { it.readBytes() } }.getOrNull()
                    },
                    writeAtomic = { target, text, hook ->
                        com.example.zhengdao.baopu.state.workscope.WorkScopeStore.writeAtomic(target, text, hook)
                    },
                )
                com.example.zhengdao.core.RunLog.log(
                    "facts 随包供给 v${VERSION}：新写 ${result.written.size}／保留 ${result.kept.size}／" +
                        "校验拒 ${result.rejected.size}／失败 ${result.failed.size}" +
                        (if (result.ok) "" else "｜细节 ${result.rejected + result.failed}"),
                )
            }.onFailure { e ->
                com.example.zhengdao.core.RunLog.log(
                    "facts 随包供给失败（降级由 1292 管）：${e.javaClass.simpleName}: ${e.message}",
                )
            }
        }.apply { isDaemon = true; name = "zhengdao-facts-bundle" }.start()
    }
}
