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
// 第一千三百二十六批 · 三件补强（供给层的三个缺口，判据 R1–R7）：
//   ① 就绪屏障：install 起的是 daemon thread、调完就返回 ⇒「启动时调过」不等于「读的时候已经有了」。
//      本层现在给 Phase／Readiness／awaitReady 三种读数，消费侧（FactsGate）就绪前一律 UNAVAILABLE，
//      **不许把「没供给完」解释成「缺文件」**。
//   ② 换工作区也供给一次：ensureProvisioned（BaopuWorkspace 三个写口各调一次），
//      新工作根不必重启就有这 14 件。
//   ③ 校验/修复入口：verifyAndRepair —— 只补缺失、只换损坏；能解析的一律保留（用户改过的算）。
// 三条硬口径：①启动时调过≠读时已有 ②读不到不许当缺文件（UNAVAILABLE 与真缺分开）
//   ③修复只碰损坏/缺失，用户改过的一律保留。
//
// 顶层声明全 internal（硬规七）：公开面零变化。
package com.example.zhengdao.baopu.facts

import android.content.Context
import com.example.zhengdao.baopu.agent.RunRules
import com.example.zhengdao.baopu.science.time.RealClock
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

    // ── 就绪屏障（第一千三百二十六批）────────────────────────────────────────
    //
    // 病根：install 起的是 daemon thread，调完就返回 ⇒「启动时调过」不等于「读的时候已经有了」；
    // 而消费侧一律「读不到就当缺文件」⇒ 冷启抢跑时把「还没供给完」误判成「资料缺失」。
    // 这里只回答两个问题：①这次供给跑到哪了 ②这个工作根现在能不能读。文件在不在由消费侧再判。

    /** 本进程内供给相位（与「文件在不在」是两件事）。 */
    enum class Phase { NOT_STARTED, PROVISIONING, READY, FAILED }

    /** 消费侧读数：PROVISIONING/FAILED 一律按 UNAVAILABLE 说，绝不当「缺文件」。 */
    enum class Readiness { PROVISIONING, READY, FAILED }

    private val gate = Object()
    private var phase: Phase = Phase.NOT_STARTED

    /** 相位对应的那个工作根（换根后旧根的读数一律回到 PROVISIONING）。 */
    private var phaseRoot: File? = null

    /** 正在供给的根（单写者：同一时刻只允许一次供给）。 */
    private var provisioning: File? = null

    /** 最近一次失败的类型名（只留类型，不留消息——消息里可能带路径）。 */
    @Volatile
    private var failureKind: String? = null

    fun phase(): Phase = synchronized(gate) { phase }

    fun failureKind(): String? = failureKind

    /**
     * 这个工作根现在能不能读：只有 READY 才允许消费侧判「缺文件」。
     * 没跑过／正在跑／换了根还没供给 ⇒ PROVISIONING（消费侧必须说 UNAVAILABLE）。
     */
    fun readinessFor(workspaceRoot: File): Readiness = synchronized(gate) { readinessLocked(workspaceRoot) }

    /**
     * 就绪屏障：最多等 [timeoutMs]，等到就给当时的相位，等不到给 PROVISIONING。
     * **超时不是就绪**——「等过了还没好」不等于「文件缺」。
     */
    fun awaitReady(workspaceRoot: File, timeoutMs: Long): Readiness {
        // 1326：等的是「过多久」，用单调钟（用户/网络改墙钟不影响超时）；也避开全仓墙钟直调计数（C4）。
        val deadline = RealClock.uptimeMillis() + timeoutMs.coerceAtLeast(0L)
        synchronized(gate) {
            while (true) {
                val now = readinessLocked(workspaceRoot)
                if (now != Readiness.PROVISIONING) return now
                val left = deadline - RealClock.uptimeMillis()
                if (left <= 0L) return Readiness.PROVISIONING
                gate.wait(left)
            }
        }
    }

    private fun readinessLocked(workspaceRoot: File): Readiness {
        val root = phaseRoot
        if (root == null || !samePath(root, workspaceRoot)) return Readiness.PROVISIONING
        return when (phase) {
            Phase.READY -> Readiness.READY
            Phase.FAILED -> Readiness.FAILED
            else -> Readiness.PROVISIONING
        }
    }

    /** 路径同一性：复用 RunRules.samePath（剥根前缀全仓只写一次，别在本文件再拼一遍）。 */
    private fun samePath(a: File, b: File): Boolean = RunRules.samePath(a, b)

    /**
     * 供一次：同步执行并维护相位（[install]／[ensureProvisioned] 的后台线程调它；测试可直接调）。
     * 清单读不到/解析不了 ⇒ 相位 FAILED 并**向上抛**——供给层不吞，调用方那一侧只记一行。
     */
    fun provision(
        workspaceRoot: File,
        readAsset: (String) -> ByteArray?,
        writeAtomic: (File, String, (File, String) -> Unit) -> Boolean,
    ): Result {
        beginProvisioning(workspaceRoot)
        return try {
            val result = export(workspaceRoot, readAsset, writeAtomic)
            endProvisioning(workspaceRoot, Phase.READY, null)
            result
        } catch (t: Throwable) {
            endProvisioning(workspaceRoot, Phase.FAILED, t.javaClass.simpleName)
            throw t
        }
    }

    /**
     * 单写者：同一时刻只允许一次供给（后来的调用等前一次收尾）。
     * 为什么串行：冷启与「切工作区」会同时喊供给，两个线程各写一半最容易留下半份资料。
     */
    private fun beginProvisioning(root: File) {
        synchronized(gate) {
            while (provisioning != null) gate.wait()
            provisioning = root
            phaseRoot = root
            phase = Phase.PROVISIONING
            failureKind = null
            gate.notifyAll()
        }
    }

    private fun endProvisioning(root: File, next: Phase, failure: String?) {
        synchronized(gate) {
            provisioning = null
            phaseRoot = root
            phase = next
            failureKind = failure
            gate.notifyAll()
        }
    }

    /**
     * 修复完成＝这个根已经供给过：相位标 READY/FAILED。
     * **不碰单写者位**：真有供给在跑时，让那一次自己收尾（否则会放进第二个写者）。
     */
    private fun markSupplied(root: File, ok: Boolean) {
        synchronized(gate) {
            if (provisioning != null) return
            phaseRoot = root
            phase = if (ok) Phase.READY else Phase.FAILED
            failureKind = null
            gate.notifyAll()
        }
    }

    /** 测试收尾：相位回到「没供给过」（不碰文件）。 */
    fun resetReadinessForTest() {
        synchronized(gate) {
            provisioning = null
            phaseRoot = null
            phase = Phase.NOT_STARTED
            failureKind = null
            gate.notifyAll()
        }
    }

    /**
     * 生产安装入口：首启把缺失的 facts 导出到工作根。只读 assets + 写工作根，主线程零 IO
     * （丢后台线程，遵守 264 主线程读盘探针）；任何失败只落一行日志，绝不阻断启动、绝不抛
     * （缺文件的降级＋提示归 1292；「没供给完」与「真的缺」的区分归本批的就绪屏障）。
     */
    fun install(context: Context) = supplyAsync(context, "冷启")

    /**
     * 换了工作区再供给一次（1326②）：新工作根不会因为「冷启时 install 调过」就自动有这 14 件。
     * 与 [install] 同一条路、同一把单写者闸——只是**触发时机**多了一个。
     */
    fun ensureProvisioned(context: Context, reason: String = "工作区切换") = supplyAsync(context, reason)

    private fun supplyAsync(context: Context, reason: String) {
        val appCtx = context.applicationContext
        Thread { supply(appCtx, reason) }
            .apply { isDaemon = true; name = "zhengdao-facts-bundle" }.start()
    }

    private fun supply(appCtx: Context, reason: String) {
        runCatching {
            // 工作根解析也在后台：BaopuRuntime.workspaceRoot → BaopuWorkspace.hostDir 读 SP + mkdirs。
            val workspaceRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
            val result = provision(workspaceRoot, assetReader(appCtx), workScopeWriter())
            com.example.zhengdao.core.RunLog.log(
                "facts 随包供给[$reason] v${VERSION}：新写 ${result.written.size}／保留 ${result.kept.size}／" +
                    "校验拒 ${result.rejected.size}／失败 ${result.failed.size}" +
                    (if (result.ok) "" else "｜细节 ${result.rejected + result.failed}"),
            )
        }.onFailure { e ->
            com.example.zhengdao.core.RunLog.log(
                "facts 随包供给失败[$reason]（降级由 1292 管）：${e.javaClass.simpleName}: ${e.message}" +
                    "｜相位 ${phase()}／${failureKind() ?: "-"}",
            )
        }
    }

    /** assets 读口（生产）：读不到返回 null，语义与 [export] 的注入参数一致。 */
    private fun assetReader(appCtx: Context): (String) -> ByteArray? = { rel ->
        runCatching { appCtx.assets.open(rel).use { it.readBytes() } }.getOrNull()
    }

    /** 落盘口（生产）：与 1267 的 WorkScopeStore.writeAtomic 同一个实现，不另写一套。 */
    private fun workScopeWriter(): (File, String, (File, String) -> Unit) -> Boolean = { target, text, hook ->
        com.example.zhengdao.baopu.state.workscope.WorkScopeStore.writeAtomic(target, text, hook)
    }

    // ── 校验 / 修复（1326③）────────────────────────────────────────────────

    /** 修复回执：filled＝缺失补回；repaired＝坏件换回内置；kept＝原样保留（含用户改过的）。 */
    data class RepairReport(
        val filled: List<String> = emptyList(),
        val repaired: List<String> = emptyList(),
        val kept: List<String> = emptyList(),
        val rejected: List<String> = emptyList(),
        val failed: List<String> = emptyList(),
    ) {
        val ok: Boolean get() = rejected.isEmpty() && failed.isEmpty()
        val touched: List<String> get() = filled + repaired
    }

    /**
     * 校验并修复：**只碰缺失与损坏**，能解析的一律原样保留（用户改过的也算）。
     *
     * 「损坏」只看三件可判的事实：空文件、非 UTF-8（解出替换符）、json 解析不过。
     * markdown 的「内容截断」判不出来 ⇒ **不猜、不覆盖**（宁可留一份用户版本，也不替他改回去）。
     */
    fun verifyAndRepair(
        workspaceRoot: File,
        readAsset: (String) -> ByteArray?,
        writeAtomic: (File, String, (File, String) -> Unit) -> Boolean,
    ): RepairReport {
        val manifestJson = readAsset(MANIFEST_ASSET)?.toString(Charsets.UTF_8)
            ?: throw IllegalArgumentException("内置 facts 清单不存在：$MANIFEST_ASSET")
        val manifest = parseManifest(manifestJson)
        val targetDir = File(workspaceRoot, REL_DIR)
        val filled = mutableListOf<String>()
        val repaired = mutableListOf<String>()
        val kept = mutableListOf<String>()
        val rejected = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for (entry in manifest.files) {
            when (repairOne(targetDir, entry, readAsset, writeAtomic)) {
                Repair.FILLED -> filled += entry.file
                Repair.REPAIRED -> repaired += entry.file
                Repair.KEPT -> kept += entry.file
                Repair.REJECTED -> rejected += entry.file
                Repair.FAILED -> failed += entry.file
            }
        }
        return RepairReport(filled, repaired, kept, rejected, failed)
    }

    /** 单件修复结果；[verifyAndRepair] 只按它归桶。 */
    private enum class Repair { FILLED, REPAIRED, KEPT, REJECTED, FAILED }

    /**
     * 修一件：内置件先过 sha/字节数闸（包被改过就拒，绝不写）；目标不存在 ⇒ FILLED；
     * 存在但损坏 ⇒ REPAIRED；存在且能解析 ⇒ KEPT（**不写盘**）。
     */
    private fun repairOne(
        targetDir: File,
        entry: Entry,
        readAsset: (String) -> ByteArray?,
        writeAtomic: (File, String, (File, String) -> Unit) -> Boolean,
    ): Repair {
        val builtin = readAsset("$ASSETS_DIR/${entry.file}")?.let { lf(it) } ?: return Repair.REJECTED
        if (builtin.size.toLong() != entry.bytes || sha256(builtin) != entry.sha256) return Repair.REJECTED
        val target = File(targetDir, entry.file)
        val existing = if (target.isFile) runCatching { target.readBytes() }.getOrNull() else null
        if (existing != null && !damaged(entry.file, existing)) return Repair.KEPT
        if (!writeOne(target, builtin, writeAtomic)) return Repair.FAILED
        return if (existing == null) Repair.FILLED else Repair.REPAIRED
    }

    private fun writeOne(
        target: File,
        bytes: ByteArray,
        writeAtomic: (File, String, (File, String) -> Unit) -> Boolean,
    ): Boolean {
        val parent = target.parentFile ?: return false
        if (!parent.isDirectory && !parent.mkdirs()) return false
        return writeAtomic(target, bytes.toString(Charsets.UTF_8)) { f, t -> f.writeText(t, Charsets.UTF_8) }
    }

    /** 损坏判据（只判能判的）：空／空白／非 UTF-8（解出替换符）／json 解析不过。 */
    private fun damaged(name: String, bytes: ByteArray): Boolean {
        if (bytes.isEmpty()) return true
        val text = bytes.toString(Charsets.UTF_8)
        if (text.isBlank() || text.contains('\uFFFD')) return true
        return name.endsWith(".json") && runCatching { JSONObject(text) }.isFailure
    }

    /**
     * 生产修复入口（设置页「校验内置资料并修复」调它，跑在 IO 线程）：
     * 修完即视作该根供给过一次 ⇒ 相位标 READY/FAILED，消费侧不必等下一次冷启。
     */
    fun verifyAndRepairInWorkspace(context: Context): RepairReport {
        val appCtx = context.applicationContext
        val workspaceRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(appCtx)
        val report = verifyAndRepair(workspaceRoot, assetReader(appCtx), workScopeWriter())
        markSupplied(workspaceRoot, report.ok)
        com.example.zhengdao.core.RunLog.log(
            "facts 校验修复：补 ${report.filled.size}／修 ${report.repaired.size}／保留 ${report.kept.size}／" +
                "校验拒 ${report.rejected.size}／失败 ${report.failed.size}",
        )
        return report
    }
}
