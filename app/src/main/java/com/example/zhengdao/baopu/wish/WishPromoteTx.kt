// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百九十九批 · Wish 转正事务凭据（跨落盘点防重／可恢复）。
// 转正不是一次写盘：正式文件（技能正文／产物稿／草稿章）＋业务账（技能审计／产物台账）
// ＋机器账（许愿/_流水线.jsonl 的 PROMOTED 行）各自独立落盘，任何一步都可能失败。
// 本件按**稳定事件键**在盘上留一份 INTENT→COMMIT 凭据：
//   · 首次 begin 就把正式文件落点冻在凭据里——重试永远写同一个落点，不会因序号递增造出重复正式文件；
//   · 每一步成功后立刻把进度写回凭据——故障后重跑跳过已完成步，不重复记业务账；
//   · 机器账 PROMOTED 行带同一事件键（WishLedger.entry.eventKey）——流水线据此去重，
//     不会出现「两行 PROMOTED」或「对外报成功但盘上缺件」。
// 第一千五百二十五批 · 凭据写入原子化与读三态（缺失／有效／损坏或半写）：
//   · 覆盖写不再直接 writeText：同目录唯一临时文件 → 完整写入＋flush＋fsync → 原子 rename 替换；
//     任一步中断，旧凭据保持完整可读，不会把旧凭据截成半写；
//   · 读取分三态，坏凭据/只剩半写临时文件一律判 Damaged，禁止当「缺失」后静默重算落点；
//   · 唯一例外：目标缺失但同目录存在**完整可解析**的凭据临时文件（写完临时文件、rename 前崩）
//     才走恢复路径原子挪回目标；半写临时文件不自动删、不冒充有效凭据，提供显式清理口。
// 落点 `<工作区>/许愿/_转正事务/<sha256(eventKey)前24位>.json`，跟许愿账同目录、不进产物目录。
//
// 第一千五百二十四批 · 目标路径边界收口：
//   · `receipt.target` 是不可信输入：必须是工作区内相对路径；按产品用既有命名规则重新校验；
//   · 目标与每一级父目录做真实路径／符号链接／重解析点检查；工作区自身是链接也拒绝；
//   · 凭据文件读写同样走安全路径＋不跟随符号链接的流式写读；
//   · 凭据「缺失」与「存在但非法／损坏／不安全」必须分清：后者一律 fail-closed。
//
// 第一千五百三十一批 · 原子移动能力与父目录耐久性（P2）：
//   · 凭据替换与正式文件落点一律要求 ATOMIC_MOVE；不支持即安全失败（fail-closed），
//     保留旧文件与旧凭据，绝不静默降级普通 Files.move 后仍返回完整成功；
//   · rename 后按平台能力同步父目录元数据（目录 FileChannel.force(true)）：
//     SYNCED 才可宣称「原子且耐久」；UNSUPPORTED 显式标注能力边界、不再宣称全平台耐久；
//     FAILED 一律安全失败、不报成功。能力结论见 [WishAtomicCapability]／[WishAtomicCommit]。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.agent.NOVEL_BODY_DIR
import com.example.zhengdao.baopu.agent.NOVEL_META_FILE
import com.example.zhengdao.baopu.agent.NOVEL_ROOT_DIR
import com.example.zhengdao.ui.baopu.BaopuLongformPolicy
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest

/** 一份转正事务的盘上凭据（字段名固定；读旧凭据缺字段按缺省值）。 */
internal data class WishPromoteReceipt(
    val eventKey: String,
    val wishId: String,
    val product: String,
    /** 相对工作区的正式文件落点；首次 begin 冻结，后续重试只认它。 */
    val target: String,
    val formalDone: Boolean = false,
    val ledgerDone: Boolean = false,
    val machineDone: Boolean = false,
    /** INTENT 建立时刻（毫秒）：业务账去重的时间下界。 */
    val createdAtMs: Long = 0L,
    val note: String = "",
) {
    /** 正式文件＋业务账都落地（机器账由 WishPipeline 在确认这两步后才落并提交）。 */
    val deliverablesDone: Boolean get() = formalDone && ledgerDone

    /** 三步全齐——只有这时对外才算转正完成。 */
    val committed: Boolean get() = deliverablesDone && machineDone
}

/** 损坏的细分（读三态下 Damaged 再分：正式凭据损坏／只有半写临时件）。 */
internal enum class WishReceiptDamage { CORRUPT, HALF_WRITTEN }

/**
 * 凭据读取结论：缺失 / 有效 / 损坏半写 / 路径或身份非法。
 * 1525 的 Damaged 与 1524 的 Invalid 都表示「存在但不可信」，调用方一律 fail-closed；
 * 只有 [Missing] 才允许重新计算落点。
 */
internal sealed interface WishReceiptRead {
    /** 目标文件和临时文件都没有：从未落过 INTENT。 */
    object Missing : WishReceiptRead

    /** 目标文件是完整合法凭据（或已从完整临时文件恢复）。 */
    data class Valid(val receipt: WishPromoteReceipt) : WishReceiptRead

    /** 目标文件坏/半写，或只剩半写临时文件：必须停手，不许静默重算目标。 */
    data class Damaged(
        val reason: String,
        val damage: WishReceiptDamage = WishReceiptDamage.CORRUPT,
    ) : WishReceiptRead

    /** 路径不安全、事件键不符或目标不合法：一律 fail-closed（不许 freshTarget）。 */
    data class Invalid(val reason: String) : WishReceiptRead
}

/** 全目录扫描结果（跨进程/启动对账入口用；损坏文件只报文件名，不猜内容）。 */
internal data class WishReceiptScan(
    val receipts: List<WishPromoteReceipt>,
    val damagedFiles: List<String>,
)

/** 1531 · 父目录元数据同步结论；UNSUPPORTED 与 FAILED 都不是「耐久已确认」。 */
internal enum class WishDirSyncStatus { SYNCED, UNSUPPORTED, FAILED }

/** 1531 · 一次原子写提交的实际能力（不再用「全平台原子」笼统承诺）。 */
internal data class WishAtomicCapability(
    val atomicMove: Boolean,
    val dirSync: WishDirSyncStatus,
) {
    /** 只有真 ATOMIC_MOVE 且父目录元数据同步成功，才可宣称「原子且耐久落盘」。 */
    val atomicAndDurable: Boolean get() = atomicMove && dirSync == WishDirSyncStatus.SYNCED
}

/** 1531 · 提交结果：成功必须带能力；失败必须带原因，绝不把非原子回退伪装成原子提交。 */
internal sealed interface WishAtomicCommit {
    data class Ok(val capability: WishAtomicCapability) : WishAtomicCommit
    data class Failed(val reason: String) : WishAtomicCommit

    val isOk: Boolean get() = this is Ok
}

/**
 * 1531 · 故障注入点（仅 JVM 单测；生产恒 null）。
 * [moveOverride] 替换底层 `Files.move(..., ATOMIC_MOVE)` 调用，可抛 [AtomicMoveNotSupportedException]
 * 模拟平台不支持原子移动（注入点在真实 move 调用处，回退实现若存在会被真实触发）；
 * [dirSyncStatusWhen] 第二参为 rename 前后阶段，返回 [WishDirSyncStatus.FAILED] 触发安全失败。
 */
internal data class WishAtomicInjection(
    val moveOverride: ((Path, Path, Array<StandardCopyOption>) -> Unit)? = null,
    val dirSyncStatusWhen: ((Path, Boolean) -> WishDirSyncStatus)? = null,
)

/** 转正事务凭据的读写口（纯 IO 壳；判据在调用方与测试矩阵）。 */
internal object WishPromoteTx {

    const val DIR_NAME = "_转正事务"
    const val KEY_PREFIX = "wish-promote|"
    private const val TEMP_SUFFIX = ".tmp"

    /** 测试注入口（生产恒 null）；由单测在 @After 清空，不进入任何持久化状态。 */
    @Volatile
    var testInjection: WishAtomicInjection? = null

    /** 最近一次原子写提交的能力/失败结论（供诊断与断言；生产只读）。 */
    @Volatile
    var lastCommit: WishAtomicCommit = WishAtomicCommit.Failed("尚未提交")
        private set

    /** 稳定事件键：wishId 在 submit 时生成并落账，进程重启仍可复算。 */
    fun keyOf(wishId: String): String = KEY_PREFIX + wishId

    fun fileIn(workspace: File, eventKey: String): File =
        File(File(File(workspace, WishLedger.DIR_NAME), DIR_NAME), "${digest(eventKey)}.json")

    /** 同一事件键的遗留临时文件（同目录、唯一名、`.tmp` 结尾；按名字排序保证可复现）。 */
    fun tempFiles(workspace: File, eventKey: String): List<File> {
        val target = safeWorkspaceFile(workspace, credentialRel(eventKey)) ?: return emptyList()
        val dir = target.parentFile ?: return emptyList()
        return listTempFiles(dir, target.name + ".")
    }

    /**
     * 显式清理同一事件键的遗留临时文件（只删 `.tmp`，绝不碰正式凭据）。
     * 目标有效时旧临时文件已无意义；目标损坏时由人审计后才调用，本函数不替人做决定。
     */
    fun cleanupStaleTemps(workspace: File, eventKey: String): Int =
        tempFiles(workspace, eventKey).count { runCatching { it.delete() }.getOrDefault(false) }

    /**
     * 读凭据并验路径边界：缺失 ⇒ [WishReceiptRead.Missing]；路径不安全、事件键不符、
     * 目标越界或不在允许规则内 ⇒ [WishReceiptRead.Invalid]；文件已坏/半写 ⇒ [Damaged]。
     */
    fun readState(workspace: File, eventKey: String): WishReceiptRead {
        val f = safeWorkspaceFile(workspace, credentialRel(eventKey))
            ?: return WishReceiptRead.Invalid("凭据路径不安全")
        val p = f.toPath()
        if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) return recoverOrMissing(workspace, eventKey, f)
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
            return WishReceiptRead.Invalid("凭据不是普通文件")
        }
        val text = readTextNoFollow(f) ?: return WishReceiptRead.Invalid("凭据读不了")
        return validateReceipt(workspace, text, eventKey)
    }

    /** 兼容旧调用：只返回有效凭据（缺失、损坏与非法都返回 null；判流程必须用 [readState]）。 */
    fun read(workspace: File, eventKey: String): WishPromoteReceipt? =
        (readState(workspace, eventKey) as? WishReceiptRead.Valid)?.receipt

    /** 全目录扫描（只读；不恢复、不清理；损坏/不合法文件按名报告）。 */
    fun scan(workspace: File): WishReceiptScan {
        val dir = safeWorkspaceFile(workspace, "${WishLedger.DIR_NAME}/$DIR_NAME")
            ?: return WishReceiptScan(emptyList(), listOf(DIR_NAME))
        if (!Files.exists(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return WishReceiptScan(emptyList(), emptyList())
        if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            return WishReceiptScan(emptyList(), listOf(DIR_NAME))
        }
        val files = dir.listFiles { f -> Files.isRegularFile(f.toPath(), LinkOption.NOFOLLOW_LINKS) && f.name.endsWith(".json") }
            .orEmpty().sortedBy { it.name }
        val receipts = ArrayList<WishPromoteReceipt>()
        val damaged = ArrayList<String>()
        for (file in files) {
            val state = readTextNoFollow(file)?.let { validateReceipt(workspace, it, null) }
            val receipt = (state as? WishReceiptRead.Valid)?.receipt
            if (receipt != null && "${digest(receipt.eventKey)}.json" == file.name) {
                receipts += receipt
            } else {
                damaged += file.name
            }
        }
        return WishReceiptScan(receipts, damaged)
    }

    private fun recoverOrMissing(workspace: File, eventKey: String, target: File): WishReceiptRead {
        val temps = tempFiles(workspace, eventKey)
        if (temps.isEmpty()) return WishReceiptRead.Missing
        val ordered = temps.sortedWith(
            compareByDescending<File> { it.lastModified() }.thenByDescending { it.name },
        )
        for (tmp in ordered) {
            val state = readTextNoFollow(tmp)?.let { validateReceipt(workspace, it, eventKey) }
            if (state is WishReceiptRead.Valid) {
                return recoverFromTemp(workspace, eventKey, tmp, target, state.receipt)
            }
        }
        return WishReceiptRead.Damaged("只剩半写临时凭据", WishReceiptDamage.HALF_WRITTEN)
    }

    private fun recoverFromTemp(
        workspace: File,
        eventKey: String,
        tmp: File,
        target: File,
        receipt: WishPromoteReceipt,
    ): WishReceiptRead = runCatching {
        val targetPath = target.toPath()
        val dir = targetPath.parent
        val channel = openDirSyncChannel(dir)
        try {
            moveAtomic(tmp.toPath(), targetPath, overwrite = true, testInjection)
            val sync = finishDirSync(dir, channel)
            if (sync == WishDirSyncStatus.FAILED) {
                return@runCatching WishReceiptRead.Damaged("临时凭据恢复后父目录同步失败", WishReceiptDamage.HALF_WRITTEN)
            }
        } finally {
            runCatching { channel?.close() }
        }
        cleanupStaleTemps(workspace, eventKey)
        WishReceiptRead.Valid(receipt)
    }.getOrElse { WishReceiptRead.Damaged("临时凭据恢复失败", WishReceiptDamage.HALF_WRITTEN) }

    /** 解析并校验凭据文本；expectedKey=null 供目录扫描（随后按文件名再核事件键）。 */
    private fun validateReceipt(workspace: File, text: String, expectedKey: String?): WishReceiptRead {
        val o = runCatching { JSONObject(text) }.getOrNull()
            ?: return WishReceiptRead.Damaged("凭据 JSON 损坏或半写")
        val key = o.optString("eventKey")
        if (key.isBlank() || (expectedKey != null && key != expectedKey)) {
            return WishReceiptRead.Invalid("凭据事件键不符")
        }
        val receipt = WishPromoteReceipt(
            eventKey = key,
            wishId = o.optString("wishId"),
            product = o.optString("product"),
            target = o.optString("target"),
            formalDone = o.optBoolean("formalDone"),
            ledgerDone = o.optBoolean("ledgerDone"),
            machineDone = o.optBoolean("machineDone"),
            createdAtMs = o.optLong("createdAtMs", 0L),
            note = o.optString("note"),
        )
        if (receipt.wishId.isBlank() || receipt.product.isBlank() || receipt.target.isBlank()) {
            return WishReceiptRead.Damaged("凭据字段缺失", WishReceiptDamage.CORRUPT)
        }
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product }
            ?: return WishReceiptRead.Invalid("凭据产品类型不合法")
        if (!isValidTarget(product, receipt.target)) {
            return WishReceiptRead.Invalid("凭据目标不在允许规则内")
        }
        if (safeTargetFile(workspace, product, receipt.target) == null) {
            return WishReceiptRead.Invalid("凭据目标路径不安全")
        }
        return WishReceiptRead.Valid(receipt)
    }

    /**
     * 首次落 INTENT（冻结 [target]）；凭据已存在时核对事件身份与落点一致后返回旧凭据。
     * 凭据写不进去／目标不合法／已有凭据损坏、半写或非法 ⇒ 返回 null，调用方**一个落盘点都不许动**。
     */
    fun begin(
        workspace: File,
        eventKey: String,
        wishId: String,
        product: WishProduct,
        target: String,
        nowMs: Long,
    ): WishPromoteReceipt? {
        if (safeTargetFile(workspace, product, target) == null) return null
        return when (val state = readState(workspace, eventKey)) {
            is WishReceiptRead.Valid -> {
                val existing = state.receipt
                if (existing.wishId == wishId && existing.product == product.name &&
                    existing.target == target
                ) {
                    existing
                } else {
                    null
                }
            }
            is WishReceiptRead.Damaged, is WishReceiptRead.Invalid -> null
            WishReceiptRead.Missing -> {
                val fresh = WishPromoteReceipt(eventKey, wishId, product.name, target, createdAtMs = nowMs)
                if (write(workspace, fresh)) fresh else null
            }
        }
    }

    /**
     * 原子写回凭据（同一事件键永远同一个目标文件，整体替换，不建第二份）；
     * 兼容 Boolean 调用口，能力/失败语义见 [commit]。
     */
    fun write(
        workspace: File,
        receipt: WishPromoteReceipt,
        faultAt: ((String) -> Unit)? = null,
    ): Boolean = commit(workspace, receipt, faultAt).isOk

    /**
     * 原子写回凭据并给出能力结论：同目录唯一临时文件 → 完整写入＋flush＋fsync →
     * ATOMIC_MOVE 替换 → 父目录元数据同步；任一步不支持/失败均安全失败、旧凭据保持完整。
     * [faultAt] 仅测试注入：`half-written`（写一半未 sync）、`temp-written`（临时文件完整、rename 前）。
     */
    fun commit(
        workspace: File,
        receipt: WishPromoteReceipt,
        faultAt: ((String) -> Unit)? = null,
    ): WishAtomicCommit {
        if (receipt.eventKey.isBlank() || receipt.wishId.isBlank() ||
            receipt.product.isBlank() || receipt.target.isBlank()
        ) {
            return WishAtomicCommit.Failed("凭据字段为空")
        }
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product }
            ?: return WishAtomicCommit.Failed("凭据产品类型不合法")
        if (safeTargetFile(workspace, product, receipt.target) == null) {
            return WishAtomicCommit.Failed("凭据目标路径不安全")
        }
        val targetName = fileIn(workspace, receipt.eventKey).name
        val bytes = (encode(receipt).toString() + "\n").toByteArray(Charsets.UTF_8)
        return writeAtomicFile(
            workspace = workspace,
            relative = credentialRel(receipt.eventKey),
            bytes = bytes,
            overwrite = true,
            tempPrefix = targetName + ".",
            stagePrefix = "",
            faultAt = faultAt,
        ) { dir -> listTempFiles(dir, targetName + ".") }
    }

    /** 盘上正式文件是否真在（凭据说完成不算，认盘；目标路径不安全一律 false）。 */
    fun formalPresent(workspace: File, receipt: WishPromoteReceipt): Boolean {
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product } ?: return false
        val f = safeTargetFile(workspace, product, receipt.target) ?: return false
        return Files.isRegularFile(f.toPath(), LinkOption.NOFOLLOW_LINKS)
    }

    // ── 路径安全（第一千五百二十四批） ────────────────────────────────────

    /**
     * 产品规则重校验：target 必须是工作区内相对路径，且目标目录/文件名能由既有规则推出。
     *   · SKILL：`技能/<净化技能名>/SKILL.md`；
     *   · CONTENT：`产物/YYYYMMDD_许愿_N_<slug>.md`（含重名 `_N` 后缀，slug 用既有策略重算比对）；
     *   · NOVEL：`小说/<书名>/正文/第NNN章-许愿.md`（章号照 `%03d` 口径）。
     */
    fun isValidTarget(product: WishProduct, target: String): Boolean {
        val parts = splitSafeRelative(target) ?: return false
        return when (product) {
            WishProduct.SKILL -> parts.size == 3 && parts[0] == "技能" &&
                parts[2] == "SKILL.md" && SkillStore.sanitizeName(parts[1]) == parts[1]
            WishProduct.CONTENT -> parts.size == 2 && parts[0] == "产物" &&
                isValidContentName(parts[1])
            WishProduct.NOVEL -> parts.size == 4 && parts[0] == NOVEL_ROOT_DIR &&
                parts[2] == NOVEL_BODY_DIR && parts[1].length in 1..50 &&
                isValidChapterName(parts[3])
        }
    }

    /** 校验目标（规则＋真实路径）；合法返回真实工作区根下的 File，非法返回 null。 */
    fun safeTargetFile(workspace: File, product: WishProduct, target: String): File? {
        if (!isValidTarget(product, target)) return null
        val resolved = safeWorkspaceFile(workspace, target) ?: return null
        if (product == WishProduct.NOVEL) {
            val book = target.split('/')[1]
            val meta = safeWorkspaceFile(workspace, "$NOVEL_ROOT_DIR/$book/$NOVEL_META_FILE") ?: return null
            if (!meta.isFile) return null
        }
        return resolved
    }

    /**
     * 把相对路径解析到工作区真实根下：拒绝绝对路径/盘符/`..`/空段/非法分隔符/控制字符；
     * 工作区自身是符号链接/重解析点或与真实路径不一致 ⇒ 拒绝；
     * 每一级已存在组件拒绝符号链接、且真实路径必须仍在工作区真实根内（父链缺失也逐级检查）。
     */
    fun safeWorkspaceFile(workspace: File, relative: String): File? {
        val parts = splitSafeRelative(relative) ?: return null
        val wsPath = workspace.toPath()
        if (Files.isSymbolicLink(wsPath) || !Files.isDirectory(wsPath)) return null
        val abs = wsPath.toAbsolutePath().normalize()
        val root = runCatching { wsPath.toRealPath() }.getOrNull() ?: return null
        // 工作区自身被替换成符号链接/联接点（真实路径与词法路径不同）⇒ 拒绝，防整棵搬走。
        if (root != abs) return null
        var cur: Path = root
        for (part in parts) {
            cur = cur.resolve(part)
            if (!Files.exists(cur, LinkOption.NOFOLLOW_LINKS)) continue
            if (Files.isSymbolicLink(cur)) return null
            val real = runCatching { cur.toRealPath() }.getOrNull() ?: return null
            if (!real.startsWith(root)) return null
        }
        return cur.toFile()
    }

    /** 不跟随符号链接读文本；非普通文件/符号链接/读失败 ⇒ null。 */
    fun readTextNoFollow(file: File): String? {
        val p = file.toPath()
        if (Files.isSymbolicLink(p)) return null
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) return null
        return runCatching {
            Files.newInputStream(p, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)
                .use { String(it.readBytes(), Charsets.UTF_8) }
        }.getOrNull()
    }

    /**
     * 按产品规则校验目标后原子写文本（不跟随符号链接；父目录按需创建并复验）；
     * 兼容 Boolean 调用口，能力/失败语义见 [commitTargetText]。
     */
    fun writeTargetText(
        workspace: File,
        product: WishProduct,
        target: String,
        text: String,
        overwrite: Boolean,
        faultAt: ((String) -> Unit)? = null,
        stagePrefix: String = "formal-",
    ): Boolean = commitTargetText(
        workspace, product, target, text, overwrite, faultAt, stagePrefix,
    ).isOk

    /** 正式文件原子落点并给出能力结论；不支持 ATOMIC_MOVE 或目录同步失败即安全失败。 */
    fun commitTargetText(
        workspace: File,
        product: WishProduct,
        target: String,
        text: String,
        overwrite: Boolean,
        faultAt: ((String) -> Unit)? = null,
        stagePrefix: String = "formal-",
    ): WishAtomicCommit {
        if (safeTargetFile(workspace, product, target) == null) {
            return WishAtomicCommit.Failed("正式目标路径不安全")
        }
        return writeAtomicFile(
            workspace = workspace,
            relative = target,
            bytes = text.toByteArray(Charsets.UTF_8),
            overwrite = overwrite,
            tempPrefix = ".zd-promote-",
            stagePrefix = stagePrefix,
            faultAt = faultAt,
        ) { dir -> listTempFiles(dir, ".zd-promote-") }
    }

    /** 按产品规则校验目标后读文本（不跟随符号链接）。 */
    fun readTargetText(workspace: File, product: WishProduct, target: String): String? {
        val f = safeTargetFile(workspace, product, target) ?: return null
        return readTextNoFollow(f)
    }

    /** 通用工作区相对文本写（不跟随符号链接；非产品目标如技能备份用，仍过安全路径）。 */
    fun writeWorkspaceText(workspace: File, relative: String, text: String, overwrite: Boolean): Boolean =
        writeFileNoFollow(workspace, relative, text, overwrite)

    private fun writeAtomicFile(
        workspace: File,
        relative: String,
        bytes: ByteArray,
        overwrite: Boolean,
        tempPrefix: String,
        stagePrefix: String,
        faultAt: ((String) -> Unit)?,
        staleInDir: (File) -> List<File>,
    ): WishAtomicCommit {
        val first = safeWorkspaceFile(workspace, relative) ?: return recordFailure("目标路径不安全")
        if (!writeTargetAllowed(first.toPath(), overwrite)) return recordFailure("目标不允许写")
        if (!ensureParentDir(first.toPath())) return recordFailure("父目录建不了")
        val f = safeWorkspaceFile(workspace, relative) ?: return recordFailure("目标路径不安全")
        val p = f.toPath()
        if (!writeTargetAllowed(p, overwrite)) return recordFailure("目标不允许写")
        val dir = p.parent ?: return recordFailure("无父目录")
        val commit = runCatching {
            val stale = staleInDir(dir.toFile())
            val tmp = File.createTempFile(tempPrefix, TEMP_SUFFIX, dir.toFile())
            writeTemp(tmp, bytes, faultAt, stagePrefix)
            val channel = openDirSyncChannel(dir)
            try {
                moveAtomic(tmp.toPath(), p, overwrite, testInjection)
                val sync = finishDirSync(dir, channel)
                if (sync == WishDirSyncStatus.FAILED) {
                    WishAtomicCommit.Failed("父目录元数据同步失败")
                } else {
                    stale.forEach { runCatching { it.delete() } }
                    WishAtomicCommit.Ok(WishAtomicCapability(atomicMove = true, dirSync = sync))
                }
            } finally {
                runCatching { channel?.close() }
            }
        }.getOrElse { WishAtomicCommit.Failed("原子写失败：${it.javaClass.simpleName}(${it.message ?: ""})") }
        lastCommit = commit
        return commit
    }

    private fun recordFailure(reason: String): WishAtomicCommit =
        WishAtomicCommit.Failed(reason).also { lastCommit = it }

    private fun writeTemp(
        tmp: File,
        bytes: ByteArray,
        faultAt: ((String) -> Unit)?,
        stagePrefix: String,
    ) {
        FileOutputStream(tmp).use { out ->
            val cut = bytes.size / 2
            out.write(bytes, 0, cut)
            out.flush()
            faultAt?.invoke(stagePrefix + "half-written")
            out.write(bytes, cut, bytes.size - cut)
            out.flush()
            out.fd.sync()
        }
        faultAt?.invoke(stagePrefix + "temp-written")
    }

    /** 目录同步前置：支持目录句柄的平台先打开并 force 一次，不支持则显式返回 null。 */
    private fun openDirSyncChannel(dir: Path): FileChannel? {
        val override = testInjection?.dirSyncStatusWhen
        if (override != null) {
            if (override(dir, false) == WishDirSyncStatus.FAILED) {
                throw IllegalStateException("父目录同步预检失败")
            }
            return null
        }
        if (!probeDirSyncSupported()) return null
        return FileChannel.open(dir, StandardOpenOption.READ).also { it.force(true) }
    }

    /** rename 后同步父目录；FAILED 由调用方安全失败，不报成功。 */
    private fun finishDirSync(dir: Path, channel: FileChannel?): WishDirSyncStatus {
        val override = testInjection?.dirSyncStatusWhen
        if (override != null) return override(dir, true)
        if (channel == null) return WishDirSyncStatus.UNSUPPORTED
        return runCatching { channel.force(true); WishDirSyncStatus.SYNCED }
            .getOrElse { WishDirSyncStatus.FAILED }
    }

    /** 平台能力探测：自建临时目录能否以 FileChannel 打开并 force（只探一次，进程内缓存）。 */
    private fun probeDirSyncSupported(): Boolean {
        cachedDirSyncSupported?.let { return it }
        val ok = runCatching {
            val probe = Files.createTempDirectory("zd-dirsync-probe")
            try {
                FileChannel.open(probe, StandardOpenOption.READ).use { it.force(true) }
                true
            } finally {
                runCatching { Files.deleteIfExists(probe) }
            }
        }.getOrDefault(false)
        cachedDirSyncSupported = ok
        return ok
    }

    @Volatile
    private var cachedDirSyncSupported: Boolean? = null

    private fun listTempFiles(dir: File, prefix: String): List<File> {
        if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) return emptyList()
        return dir.listFiles { f ->
            Files.isRegularFile(f.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                f.name.startsWith(prefix) && f.name.endsWith(TEMP_SUFFIX)
        }.orEmpty().toList()
    }

    /** 1531：只认 ATOMIC_MOVE；不支持即抛出，绝不降级普通 Files.move 后伪报成功。 */
    private fun moveAtomic(src: Path, target: Path, overwrite: Boolean, inj: WishAtomicInjection?) {
        val opts = if (overwrite) {
            arrayOf(StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } else {
            arrayOf(StandardCopyOption.ATOMIC_MOVE)
        }
        val move = inj?.moveOverride
        if (move != null) move(src, target, opts) else Files.move(src, target, *opts)
    }

    private fun encode(receipt: WishPromoteReceipt): JSONObject = JSONObject()
        .put("eventKey", receipt.eventKey)
        .put("wishId", receipt.wishId)
        .put("product", receipt.product)
        .put("target", receipt.target)
        .put("formalDone", receipt.formalDone)
        .put("ledgerDone", receipt.ledgerDone)
        .put("machineDone", receipt.machineDone)
        .put("createdAtMs", receipt.createdAtMs)
        .put("note", receipt.note)

    private fun writeFileNoFollow(workspace: File, relative: String, text: String, overwrite: Boolean): Boolean {
        val first = safeWorkspaceFile(workspace, relative) ?: return false
        if (!writeTargetAllowed(first.toPath(), overwrite)) return false
        if (!ensureParentDir(first.toPath())) return false
        // 建目录后再验一遍，防创建期间父链被替换。
        val f = safeWorkspaceFile(workspace, relative) ?: return false
        val p = f.toPath()
        if (!writeTargetAllowed(p, overwrite)) return false
        return openAndWrite(p, text, overwrite)
    }

    private fun writeTargetAllowed(path: Path, overwrite: Boolean): Boolean {
        if (Files.isSymbolicLink(path)) return false
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return true
        return overwrite && Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
    }

    private fun ensureParentDir(path: Path): Boolean {
        val parent = path.parent ?: return true
        if (Files.isDirectory(parent)) return true
        if (Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) return false
        return runCatching { Files.createDirectories(parent) }.isSuccess
    }

    private fun openAndWrite(path: Path, text: String, overwrite: Boolean): Boolean = runCatching {
        val opts: Array<OpenOption> = if (overwrite) {
            arrayOf<OpenOption>(StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)
        } else {
            arrayOf<OpenOption>(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE,
                LinkOption.NOFOLLOW_LINKS)
        }
        Files.newOutputStream(path, *opts).use { it.write(text.toByteArray(Charsets.UTF_8)) }
        true
    }.getOrDefault(false)

    private fun splitSafeRelative(relative: String): List<String>? {
        if (relative.isEmpty() || relative.length > 1024) return null
        if (relative.startsWith("/") || relative.startsWith("\\")) return null
        if (relative.any { it.code < 0x20 || it.code == 0x7f }) return null
        if (relative.any { it == '\\' || it == ':' || it in "*?\"<>|" }) return null
        val parts = relative.split('/')
        if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
        if (File(relative).isAbsolute) return null
        return parts.takeIf { relative == it.joinToString("/") }
    }

    private fun isValidContentName(name: String): Boolean {
        val m = CONTENT_FILE_RE.matchEntire(name) ?: return false
        val y = m.groupValues[1].toIntOrNull() ?: return false
        val mo = m.groupValues[2].toIntOrNull() ?: return false
        val d = m.groupValues[3].toIntOrNull() ?: return false
        if (mo !in 1..12 || d !in 1..31) return false
        val seq = m.groupValues[4].toIntOrNull() ?: return false
        if (seq < 1) return false
        val title = m.groupValues[5]
        val dup = m.groupValues[6].toIntOrNull()
        if (dup != null && dup < 2) return false
        val base = BaopuLongformPolicy.trackFileName(y, mo, d, "许愿", seq, title, "md")
        val derived = if (dup != null) base.removeSuffix(".md") + "_$dup.md" else base
        return derived == name
    }

    private fun isValidChapterName(name: String): Boolean {
        val digits = CHAPTER_FILE_RE.matchEntire(name)?.groupValues?.get(1) ?: return false
        val n = digits.toIntOrNull() ?: return false
        return n >= 1 && n.toString().padStart(3, '0') == digits
    }

    private fun credentialRel(eventKey: String): String =
        "${WishLedger.DIR_NAME}/$DIR_NAME/${digest(eventKey)}.json"

    private val CONTENT_FILE_RE = Regex("""^(\d{4})(\d{2})(\d{2})_许愿_(\d+)_(.+?)(?:_(\d+))?\.md$""")
    private val CHAPTER_FILE_RE = Regex("""^第(\d{3,})章-许愿\.md$""")

    private fun digest(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(24)
}
