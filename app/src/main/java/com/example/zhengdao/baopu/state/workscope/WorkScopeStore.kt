// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十七批 · 作用域读写入口（唯一碰盘层）。
//
// [specFile]/[bodyFile] 一律先过 WorkScopeGate，域外路径绝不落 File 读取；
// 无 slug ⇒ specFile 指未归作品旧路径，bodyFile 直接 null（宁 absent 不跨书取）。
// [regenerateIndex] 只扫本作品 角色/ 目录，按 roleId 排序生成 _index.json；
// [verifyIndex] 把落盘索引与真目录对账，手改即红。
// [migrate] 确认制：未确认零写入；确认后复制旧设定进作品域并立即重建索引，
// 原文件一个字节都不删——「未归作品」始终是回退读口。
//
// 第一千二百零四批 · 三处封口：
//   ① 迁移写盘改「唯一临时件 + 回读逐字校验 + 原子替换」（1175 口径：半截文件比不写更坏）；
//   ② 索引回执三态（成功 / 无角色目录未生成 / 失败），不再无条件写「索引已重建」；
//   ③ 索引字段 mac 改名 checksum（公开规则算的摘要，兼容读旧名）。
// 失败只清自建临时件；对 legacy/target 两个原文件零 delete / 零 renameTo。
// 顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.state.workscope

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 索引重建三态。只给状态与理由，不给身体内容。 */
internal enum class IndexRebuildState { REBUILT, NO_ROLE_DIR, FAILED }

/** 一次索引重建的回执：状态 + 落盘文本（仅 REBUILT 有）+ 理由。 */
internal data class IndexRebuild(
    val state: IndexRebuildState,
    val text: String? = null,
    val detail: String = "",
)

/** 迁移结果：给回执用，只给状态与落点，不给身体内容。[indexState] 为索引真实结果。 */
internal data class MigrateResult(
    val ok: Boolean,
    val rel: String?,
    val reason: String,
    val indexState: IndexRebuildState? = null,
)

/** 作用域读写入口。全 internal，公开面零变化。 */
internal object WorkScopeStore {

    /** 设定文件；slug 空 ⇒ 未归作品旧路径（若存在）；域外/非法 ⇒ null。 */
    fun specFile(root: File?, slug: String?): File? {
        if (root == null) return null
        val rel = WorkScopeGate.specRel(slug) ?: return null
        return File(root, rel).takeIf { it.isFile }
    }

    /** 角色身体文件；slug 空 ⇒ null（铁律三：宁 absent 不跨书取）；域外/非法 ⇒ null。 */
    fun bodyFile(root: File?, slug: String?, roleId: String?): File? {
        if (root == null) return null
        val rel = WorkScopeGate.bodyRel(slug, roleId) ?: return null
        return File(root, rel).takeIf { it.isFile }
    }

    /** 索引文件；slug 空/非法 ⇒ null。 */
    fun indexFile(root: File?, slug: String?): File? {
        if (root == null) return null
        val rel = WorkScopeGate.indexRel(slug) ?: return null
        return File(root, rel).takeIf { it.isFile }
    }

    /** 读角色身体文本；缺文件 ⇒ null。绝不跨作品取。 */
    fun readBody(root: File?, slug: String?, roleId: String?): String? =
        bodyFile(root, slug, roleId)?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }

    /**
     * 真目录 ⇒ 角色项（roleId + 身体文件 sha256），只扫本作品 角色/<roleId>/身体.json。
     * 目录缺 / 角色无身体文件 ⇒ 空表（新作品零预填，绝不造默认身体）。
     */
    fun actualEntries(root: File?, slug: String?): List<IndexEntry> {
        if (root == null) return emptyList()
        val valid = WorkScopePaths.validSlug(slug) ?: return emptyList()
        val dir = File(root, WorkScopePaths.workDir(valid) + "/" + WorkScopePaths.ROLE_DIR)
        val out = ArrayList<IndexEntry>()
        dir.listFiles()?.filter { it.isDirectory }?.forEach { roleDir ->
            val rid = WorkScopePaths.validRoleId(roleDir.name) ?: return@forEach
            val body = File(roleDir, WorkScopePaths.BODY_NAME)
            if (body.isFile) {
                val text = runCatching { body.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
                out += IndexEntry(rid, WorkScopeIndex.sha256(text))
            }
        }
        return out.sortedBy { it.roleId }
    }

    /**
     * 原子写（1204，1175 口径）：唯一临时件 → 回读逐字校验 → 原子替换。
     * 回读不一致（例如写中断留下半截 JSON）⇒ 绝不替换目标，只清自建临时件。
     * [writeTemp] 仅测试注入用（模拟写中断），生产永远走默认的整段写。
     */
    internal fun writeAtomic(
        target: File,
        text: String,
        writeTemp: (File, String) -> Unit = { f, t -> f.writeText(t, Charsets.UTF_8) },
    ): Boolean {
        val parent = target.parentFile ?: return false
        val tmp = runCatching { File.createTempFile("." + target.name + ".", ".tmp", parent) }.getOrNull()
            ?: return false
        val ok = runCatching {
            writeTemp(tmp, text)
            if (tmp.readText(Charsets.UTF_8) != text) return@runCatching false
            try {
                Files.move(
                    tmp.toPath(), target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: Exception) {
                // 少数文件系统不支持原子替换：退回普通替换，但临时件仍是写完整并回读过的。
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        }.getOrDefault(false)
        if (!ok) runCatching { Files.deleteIfExists(tmp.toPath()) }
        return ok
    }

    /**
     * 索引重建三态：成功 / 无角色目录未生成 / 失败。
     * 目录不存在时不造目录（1167 R7 零预填语义不变），返回 NO_ROLE_DIR 而不是 FAILED。
     * [writeTemp] 仅测试注入用（模拟写失败），生产永远走默认整段写。
     */
    internal fun rebuildIndexReceipt(
        root: File?,
        slug: String?,
        writeTemp: (File, String) -> Unit = { f, t -> f.writeText(t, Charsets.UTF_8) },
    ): IndexRebuild {
        if (root == null) return IndexRebuild(IndexRebuildState.FAILED, detail = "无工作区根")
        val valid = WorkScopePaths.validSlug(slug)
            ?: return IndexRebuild(IndexRebuildState.FAILED, detail = "作品标识非法")
        val dir = File(root, WorkScopePaths.workDir(valid) + "/" + WorkScopePaths.ROLE_DIR)
        if (!dir.isDirectory) {
            return IndexRebuild(IndexRebuildState.NO_ROLE_DIR, detail = "无角色目录，索引未生成（非失败）")
        }
        val text = WorkScopeIndex.render(valid, actualEntries(root, valid))
        val file = File(dir, WorkScopePaths.INDEX_NAME)
        if (!writeAtomic(file, text, writeTemp)) {
            return IndexRebuild(IndexRebuildState.FAILED, detail = "索引写入失败")
        }
        val onDisk = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
        if (onDisk != text) return IndexRebuild(IndexRebuildState.FAILED, detail = "索引回读不一致")
        return IndexRebuild(IndexRebuildState.REBUILT, text = text)
    }

    /** 重建本作品索引：写 `_index.json`；返回落盘文本。目录不存在时不造目录、返回 null。 */
    fun regenerateIndex(root: File?, slug: String?): String? =
        rebuildIndexReceipt(root, slug).let { r ->
            if (r.state == IndexRebuildState.REBUILT) r.text else null
        }

    /** 验索引：落盘文本与真目录对账；手改任一处即红（false）。 */
    fun verifyIndex(root: File?, slug: String?): Boolean {
        if (root == null) return false
        val valid = WorkScopePaths.validSlug(slug) ?: return false
        val file = indexFile(root, valid) ?: return false
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return false
        return WorkScopeIndex.verify(valid, text, actualEntries(root, valid))
    }

    /**
     * 迁移（确认制）：未确认零写入且原文件不动；确认后把未归作品设定复制进作品域，
     * 立即重建索引；**原文件不删**——回退读口始终在。目标已存在 ⇒ 拒覆盖。
     */
    fun migrate(root: File?, slug: String?, confirmed: Boolean): MigrateResult {
        if (root == null) return MigrateResult(false, null, "无工作区根")
        if (!confirmed) return MigrateResult(false, null, "迁移需确认；未确认零写入，原文件不动")
        val valid = WorkScopePaths.validSlug(slug)
            ?: return MigrateResult(false, null, "作品标识非法")
        val legacy = File(root, WorkScopePaths.LEGACY_SPEC)
        if (!legacy.isFile) return MigrateResult(false, null, "未归作品设定不存在，无可迁移内容")
        val rel = WorkScopePaths.specRel(valid)
        val target = File(root, rel)
        if (target.exists()) return MigrateResult(false, rel, "作品设定已存在，拒覆盖")
        val text = runCatching { legacy.readText(Charsets.UTF_8) }.getOrNull()
            ?: return MigrateResult(false, rel, "旧设定读不动")
        if (runCatching { target.parentFile?.mkdirs() }.getOrNull() != true && target.parentFile?.isDirectory != true) {
            return MigrateResult(false, rel, "作品目录建不出来")
        }
        if (!writeAtomic(target, text)) return MigrateResult(false, rel, "写入失败")
        // 原文件不删：本函数对 legacy/target 零 delete / 零 renameTo；临时件失败清理只碰自建 .tmp。
        val index = rebuildIndexReceipt(root, valid)
        val indexNote = when (index.state) {
            IndexRebuildState.REBUILT -> "索引已重建"
            IndexRebuildState.NO_ROLE_DIR -> "索引未生成（无角色目录；新作品零预填，不是失败）"
            IndexRebuildState.FAILED -> "索引重建失败（${index.detail}）"
        }
        return MigrateResult(
            legacy.isFile && target.isFile,
            rel,
            "已迁移且保留原文件；$indexNote",
            index.state,
        )
    }

    /**
     * 一千二百批 · 显式归属：roleId → 身体文件，只读机器索引 [WorkScopeIndex]，**不扫目录猜归属**。
     *
     * 为什么不用 [actualEntries]：那份是给「重建索引」用的真目录对账表；装配层要是也拿目录里
     * 有几个角色来推归属，就又回到 `size == 1` 那条巧合。这里以 `_index.json` 的 roles[] 为唯一
     * 名单：mac 对不上 ⇒ 整表空（手改索引不认）；名单里某个 roleId 没有身体文件 ⇒ 只缺那一个，
     * 绝不拿同作品里别人的身子补（更不跨作品取）。每个 roleId 仍经 [bodyFile] 过闸。
     */
    fun bodyFilesFromIndex(root: File?, slug: String?): Map<String, File> {
        val valid = WorkScopePaths.validSlug(slug) ?: return emptyMap()
        val out = LinkedHashMap<String, File>()
        roleIdsFromIndex(root, valid).forEach { rid ->
            bodyFile(root, valid, rid)?.let { out[rid] = it }
        }
        return out
    }

    /**
     * 一千二百批第二步 · 角色名单：只认 `_index.json` 的 roles[]（checksum 对不上 ⇒ 空表）。
     * 与 [bodyFilesFromIndex] 分开：卡优先之后，角色**不必**先有 `身体.json` 才算在册——
     * 卡本身就是这一轮的身子来源，缺身体文件不等于缺角色（缺谁由读取层逐角色报）。
     */
    fun roleIdsFromIndex(root: File?, slug: String?): List<String> {
        val valid = WorkScopePaths.validSlug(slug) ?: return emptyList()
        if (root == null) return emptyList()
        val file = indexFile(root, valid) ?: return emptyList()
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return emptyList()
        val index = WorkScopeIndex.parse(text) ?: return emptyList()
        if (index.checksum != WorkScopeIndex.checksum(valid, index.roles)) return emptyList()
        return index.roles.mapNotNull { WorkScopePaths.validRoleId(it.roleId) }.distinct().sorted()
    }
}
