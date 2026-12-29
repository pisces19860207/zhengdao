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
// 落点 `<工作区>/许愿/_转正事务/<sha256(eventKey)前24位>.json`，跟许愿账同目录、不进产物目录。
//
// 第一千五百二十四批 · 目标路径边界收口：
//   · `receipt.target` 是不可信输入：必须是工作区内相对路径；按产品用既有命名规则重新校验；
//   · 目标与每一级父目录做真实路径／符号链接／重解析点检查；工作区自身是链接也拒绝；
//   · 凭据文件读写同样走安全路径＋不跟随符号链接的流式写读；
//   · 凭据「缺失」与「存在但非法／损坏／不安全」必须分清：后者一律 fail-closed。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.agent.NOVEL_BODY_DIR
import com.example.zhengdao.baopu.agent.NOVEL_META_FILE
import com.example.zhengdao.baopu.agent.NOVEL_ROOT_DIR
import com.example.zhengdao.ui.baopu.BaopuLongformPolicy
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.Path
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

/** 凭据读取结果：缺失与存在但非法必须分开（非法一律 fail-closed，不许落到 freshTarget）。 */
internal sealed interface WishReceiptRead {
    object Missing : WishReceiptRead
    data class Present(val receipt: WishPromoteReceipt) : WishReceiptRead
    data class Invalid(val reason: String) : WishReceiptRead
}

/** 转正事务凭据的读写口（纯 IO 壳；判据在调用方与测试矩阵）。 */
internal object WishPromoteTx {

    const val DIR_NAME = "_转正事务"
    const val KEY_PREFIX = "wish-promote|"

    /** 稳定事件键：wishId 在 submit 时生成并落账，进程重启仍可复算。 */
    fun keyOf(wishId: String): String = KEY_PREFIX + wishId

    fun fileIn(workspace: File, eventKey: String): File =
        File(File(File(workspace, WishLedger.DIR_NAME), DIR_NAME), "${digest(eventKey)}.json")

    /**
     * 读凭据并验路径边界：缺失 ⇒ [WishReceiptRead.Missing]；
     * 文件被换成符号链接／目录、JSON 损坏、事件键/字段不合法、目标越界或不在允许规则内
     * ⇒ [WishReceiptRead.Invalid]（调用方必须直接拒绝，不许 freshTarget）。
     */
    fun readState(workspace: File, eventKey: String): WishReceiptRead {
        val f = safeWorkspaceFile(workspace, credentialRel(eventKey))
            ?: return WishReceiptRead.Invalid("凭据路径不安全")
        val p = f.toPath()
        if (!Files.exists(p, LinkOption.NOFOLLOW_LINKS)) return WishReceiptRead.Missing
        if (!Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)) {
            return WishReceiptRead.Invalid("凭据不是普通文件")
        }
        val text = readTextNoFollow(f) ?: return WishReceiptRead.Invalid("凭据读不了")
        val o = runCatching { JSONObject(text) }.getOrNull()
            ?: return WishReceiptRead.Invalid("凭据 JSON 损坏")
        val key = o.optString("eventKey")
        if (key != eventKey) return WishReceiptRead.Invalid("凭据事件键不符")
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
            return WishReceiptRead.Invalid("凭据字段缺失")
        }
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product }
            ?: return WishReceiptRead.Invalid("凭据产品类型不合法")
        if (!isValidTarget(product, receipt.target)) {
            return WishReceiptRead.Invalid("凭据目标不在允许规则内")
        }
        if (safeTargetFile(workspace, product, receipt.target) == null) {
            return WishReceiptRead.Invalid("凭据目标路径不安全")
        }
        return WishReceiptRead.Present(receipt)
    }

    /** 兼容旧调用：仅 Present 返回凭据；缺失与非法都返回 null（生产调用方必须改用 readState）。 */
    fun read(workspace: File, eventKey: String): WishPromoteReceipt? =
        (readState(workspace, eventKey) as? WishReceiptRead.Present)?.receipt

    /**
     * 首次落 INTENT（冻结 [target]）；凭据已存在时核对事件身份与落点一致后返回旧凭据。
     * 凭据写不进去／目标不合法／已有凭据非法 ⇒ 返回 null，调用方**一个落盘点都不许动**。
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
            is WishReceiptRead.Invalid -> null
            is WishReceiptRead.Present -> {
                val existing = state.receipt
                if (existing.wishId == wishId && existing.product == product.name &&
                    existing.target == target
                ) {
                    existing
                } else {
                    null
                }
            }
            WishReceiptRead.Missing -> {
                val fresh = WishPromoteReceipt(eventKey, wishId, product.name, target, createdAtMs = nowMs)
                if (write(workspace, fresh)) fresh else null
            }
        }
    }

    /** 全量写回凭据（同一事件键永远同一个文件，覆盖即追加进度，不建第二份）。 */
    fun write(workspace: File, receipt: WishPromoteReceipt): Boolean {
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product } ?: return false
        if (safeTargetFile(workspace, product, receipt.target) == null) return false
        val o = JSONObject()
            .put("eventKey", receipt.eventKey)
            .put("wishId", receipt.wishId)
            .put("product", receipt.product)
            .put("target", receipt.target)
            .put("formalDone", receipt.formalDone)
            .put("ledgerDone", receipt.ledgerDone)
            .put("machineDone", receipt.machineDone)
            .put("createdAtMs", receipt.createdAtMs)
            .put("note", receipt.note)
        return writeFileNoFollow(workspace, credentialRel(receipt.eventKey), o.toString() + "\n", overwrite = true)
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

    /** 按产品规则校验目标后写文本（不跟随符号链接；父目录按需创建并复验）。 */
    fun writeTargetText(
        workspace: File,
        product: WishProduct,
        target: String,
        text: String,
        overwrite: Boolean,
    ): Boolean {
        if (safeTargetFile(workspace, product, target) == null) return false
        return writeFileNoFollow(workspace, target, text, overwrite)
    }

    /** 按产品规则校验目标后读文本（不跟随符号链接）。 */
    fun readTargetText(workspace: File, product: WishProduct, target: String): String? {
        val f = safeTargetFile(workspace, product, target) ?: return null
        return readTextNoFollow(f)
    }

    /** 通用工作区相对文本写（不跟随符号链接；非产品目标如技能备份用，仍过安全路径）。 */
    fun writeWorkspaceText(workspace: File, relative: String, text: String, overwrite: Boolean): Boolean =
        writeFileNoFollow(workspace, relative, text, overwrite)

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
