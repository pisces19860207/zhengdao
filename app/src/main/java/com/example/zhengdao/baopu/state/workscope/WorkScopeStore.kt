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
// 顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.state.workscope

import java.io.File

/** 迁移结果：给回执用，只给状态与落点，不给身体内容。 */
internal data class MigrateResult(val ok: Boolean, val rel: String?, val reason: String)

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

    /** 重建本作品索引：写 `_index.json`；返回落盘文本。目录不存在时不造目录、返回 null。 */
    fun regenerateIndex(root: File?, slug: String?): String? {
        if (root == null) return null
        val valid = WorkScopePaths.validSlug(slug) ?: return null
        val dir = File(root, WorkScopePaths.workDir(valid) + "/" + WorkScopePaths.ROLE_DIR)
        if (!dir.isDirectory) return null
        val text = WorkScopeIndex.render(valid, actualEntries(root, valid))
        val file = File(dir, WorkScopePaths.INDEX_NAME)
        runCatching { file.writeText(text, Charsets.UTF_8) }.getOrNull() ?: return null
        return text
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
        val written = runCatching {
            target.writeText(text, Charsets.UTF_8)
            target.isFile
        }.getOrDefault(false)
        if (!written) return MigrateResult(false, rel, "写入失败")
        // 原文件不删：这里没有任何 delete / renameTo —— 未归作品始终可读。
        regenerateIndex(root, valid)
        return MigrateResult(legacy.isFile && target.isFile, rel, "已迁移且保留原文件；索引已重建")
    }
}
