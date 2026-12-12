// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百四十九批 · 当前作品的唯一写入点（选择 → slug → 取数）。
//
// 病根（开工时已核）：`BaopuRuntime.workScopeSlug` 默认 null，`CalibrationAssembly` 只读它，
// 全仓 `workScopeSlug =` 零写入点 ⇒ 作品隔离的管道与卡读取器都在，用户却没有「选中作品」的入口。
//
// 三条口径（本单的全部内容）：
//   ① **决定权在人**（设置页点选，可清空）：显式、可撤销、留得住。
//      不按会话猜——同一部作品在不同会话里必须读到同一具身子；也不让模型裁决（零模型裁决）。
//   ② **一处写入**：`apply` 是本文件之外生产端唯一给 `BaopuRuntime.workScopeSlug` 赋值的地方，
//      选择、清空、重启恢复三条路都走它，不另开第二个写口。
//   ③ **选择即对账**：选完按磁盘重算该作品的 `_index.json`（卡优先、缺卡退身体文件）。
//      1167 的机器索引在 1249 之前没有任何生产生成点 ⇒ 选了也读不到角色；对账补的正是这一环。
//      目录一个都不造（新作品零预填，1167 R7 照旧）：作品目录不存在就什么都不写。
//
// 持久化：App 私有 SharedPreferences（`baopu_workscope`，slug 键 `current_slug`、
// 1255 角色键 `current_role`），重启后由 `CalibrationAssembly.install` 调 `restore`
// 把两者一起放回运行时缝 ⇒ **能保持，不需要每次重选**。
//
// 第一千二百五十五批 · 当前角色（同一套上下文，不另造）：
//   作品与角色都由人在这一个设置节里点选；角色写入同样只走本文件（`applyRole`），
//   同样复用 1167 的 `validRoleId` 归一闸与 `_index.json` 名单，没有第二个"当前是谁"的来源。
//   needReading 只读显式 roleId；没选就是 absent，绝不拿 `singleOrNull()` 猜第一个。
//
// 顶层声明全 internal（硬规七，公开面零变化）；1167 的目录结构与四个文件一字未改，
// 本文件只读它的路径常量与归一闸。
package com.example.zhengdao.baopu.calibration

import android.content.Context
import androidx.core.content.edit
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.workscope.IndexEntry
import com.example.zhengdao.baopu.state.workscope.IndexRebuild
import com.example.zhengdao.baopu.state.workscope.IndexRebuildState
import com.example.zhengdao.baopu.state.workscope.WorkScopeIndex
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File

/** 当前作品的读写壳。全 internal，公开面零变化。 */
internal object WorkScopeSelection {

    /** App 私有偏好文件名（只存一个 slug，不存任何身体数据）。 */
    const val PREFS: String = "baopu_workscope"

    /** 偏好键：当前作品 slug。缺键＝未归作品（不是空串，空串与 null 在闸里等价）。 */
    const val KEY: String = "current_slug"

    /**
     * 1267 C：最近一次索引对账的失败回执文本（只记失败，成功/未生成清空）。
     *
     * 1250 的病根：`ensureIndex` 调 `writeAtomic` 后**没检查 Boolean**，索引没建成界面不说。
     * 本批让 `ensureIndex` 检查返回值，失败在这里留一条可读记录（"索引未重建：…"）。
     * 只存文字不存身体数据；internal，公开面零变化（硬规七）。
     */
    internal var lastIndexRebuildDetail: String = ""
        private set

    /** 1255 · 同一份偏好里的角色键：缺键＝没有选中角色（need 取数走 absent，不猜）。 */
    const val KEY_ROLE: String = "current_role"

    /** 运行时缝现在是什么（装配层读的就是它）。 */
    fun current(): String? = BaopuRuntime.workScopeSlug

    /** 清回执（测试夹具用；生产每次 apply 自己覆盖）。 */
    internal fun clearIndexRebuildDetail() { lastIndexRebuildDetail = "" }

    /** 1255 · 当前角色（装配层 needReading 读的就是它）。 */
    fun currentRole(): String? = BaopuRuntime.currentRoleId

    /**
     * 生产写入：用户点选 / 清空作品（设置页唯一入口）。
     * 返回归一后的 slug；null＝未归作品（旧路径照读，读数里标 `source=legacy`）。
     */
    fun select(context: Context, raw: String?): String? {
        val app = context.applicationContext
        return apply(raw, BaopuRuntime.workspaceRoot(app)) { slug ->
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY, slug) }
        }
    }

    /**
     * 1255 · 生产写入：用户在同一个设置节点选 / 清空当前角色。
     * 返回归一后的 roleId；null＝没有选中角色（need 明确 absent，不猜索引第一个）。
     * 与作品选择同写一份偏好，只是键不同；这里不碰作品选择，也不造第二套上下文。
     */
    fun selectRole(context: Context, raw: String?): String? {
        val app = context.applicationContext
        return applyRole(raw) { roleId ->
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY_ROLE, roleId) }
        }
    }

    /** 启动恢复：把持久化的作品与角色一起放回运行时缝。坏值/空值一律当「未选」，不猜。 */
    fun restore(context: Context): String? {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val restored = apply(prefs.getString(KEY, null), null, persist = null)
        applyRole(prefs.getString(KEY_ROLE, null), persist = null)
        return restored
    }

    /**
     * 三条路共用的唯一写入函数（1249 三参数口径一字未改——尾随 lambda 仍绑到 persist）。
     *
     * [persist] 为 null ⇒ 只改运行时（启动恢复走这条，不回头再写一遍偏好）；
     * [root] 为 null ⇒ 不碰磁盘（恢复时由 `install` 已经接好的工作区缝负责取数）。
     * 写 `BaopuRuntime.workScopeSlug` 这一行是**全仓唯一**的生产赋值点（R1）。
     */
    fun apply(raw: String?, root: File?, persist: ((String?) -> Unit)? = null): String? =
        applyWithIndexWrite(raw, root, persist, null)

    /**
     * 1267 C 注入版：仅供测试注入索引写失败（[writeTemp] 为 null 走生产整段写）。
     * 与 [apply] 同一条逻辑，不另立写路；三参数签名保持不变，既有调用点零改动。
     */
    internal fun applyWithIndexWrite(
        raw: String?,
        root: File?,
        persist: ((String?) -> Unit)?,
        writeTemp: ((File, String) -> Unit)?,
    ): String? {
        // 归一校验：空 / `..` / 斜杠 / 控制字符 / 超长 ⇒ null（未归作品），不折成别的名字。
        val valid = WorkScopePaths.validSlug(raw)
        BaopuRuntime.workScopeSlug = valid
        persist?.invoke(valid)
        if (valid != null && root != null) {
            // 1267 C：写失败不再无声——回执写进 lastIndexRebuildDetail，调用方读得到。
            val rebuild = if (writeTemp == null) ensureIndex(root, valid) else ensureIndex(root, valid, writeTemp)
            lastIndexRebuildDetail = if (rebuild.state == IndexRebuildState.FAILED) rebuild.detail else ""
        } else {
            lastIndexRebuildDetail = ""
        }
        // 指纹里含作品 slug 与卡摘要：换作品必须重建，不能拿上一个作品的快照顶。
        CalibrationAssembly.rebuild()
        return valid
    }

    /**
     * 1255 · 角色选择的唯一写入函数（作品/角色两条路共用本文件的两处写口）。
     *
     * 归一校验复用 1167 的 [WorkScopePaths.validRoleId]：空 / `..` / 斜杠 / 保留名 `_index`
     * / 超长 ⇒ null（没有选中角色），不折成怪名字、不替用户猜一个。
     * 写 `BaopuRuntime.currentRoleId` 这一行是**全仓唯一**的生产赋值点（R2）。
     * 不需要 root：角色是否真的属于当前作品由 NeedCardSource 的路径闸与卡存在性再验一次。
     */
    fun applyRole(raw: String?, persist: ((String?) -> Unit)? = null): String? {
        val valid = WorkScopePaths.validRoleId(raw)
        BaopuRuntime.currentRoleId = valid
        persist?.invoke(valid)
        // 与换作品同一条纪律：换角色必须重建，不能拿上一个角色的读数快照顶。
        CalibrationAssembly.rebuild()
        return valid
    }

    /**
     * 1255 · 可选择的角色：只列当前作品 `_index.json` 的显式名单（1249 选作品时已对账生成），
     * 不扫目录猜、不按会话推。无作品 / 索引 checksum 不对 ⇒ 空表，界面就没有可选角色。
     */
    fun availableRoles(root: File?, slug: String?): List<String> {
        if (slug == null) return emptyList()
        return WorkScopeStore.roleIdsFromIndex(root, slug)
    }

    /**
     * 可选作品：`抱朴记忆/作品/` 下**名字本身就是合法 slug** 的目录（折叠后会改名的目录不列出，
     * 免得列出来却读不到）。不造目录、不排序猜意图，按名字升序。
     */
    fun available(root: File?): List<String> {
        if (root == null) return emptyList()
        val base = File(root, WorkScopePaths.WORK_ROOT)
        return base.listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.filter { WorkScopePaths.validSlug(it) == it }
            ?.sorted()
            ?: emptyList()
    }

    /**
     * 索引对账（机器索引的唯一生产生成点）：按磁盘重算 `_index.json`。
     * 作品没有 角色/ 目录 ⇒ 返 NO_ROLE_DIR，一个目录都不造（新作品零预填）。
     *
     * 1267 C：检查 `writeAtomic` 的 Boolean——写失败返 FAILED 带"索引未重建"理由，
     * 不再无条件当成功。[writeTemp] 仅测试注入写失败，生产永远走默认整段写。
     */
    internal fun ensureIndex(
        root: File,
        slug: String,
        writeTemp: (File, String) -> Unit = { f, t -> f.writeText(t, Charsets.UTF_8) },
    ): IndexRebuild {
        val roleRoot = File(root, WorkScopePaths.workDir(slug) + "/" + WorkScopePaths.ROLE_DIR)
        if (!roleRoot.isDirectory) {
            return IndexRebuild(IndexRebuildState.NO_ROLE_DIR, detail = "无角色目录，索引未生成（非失败）")
        }
        val text = WorkScopeIndex.render(slug, roster(roleRoot))
        if (!WorkScopeStore.writeAtomic(File(root, WorkScopePaths.indexRel(slug)), text, writeTemp)) {
            return IndexRebuild(IndexRebuildState.FAILED, detail = "索引未重建：写入失败（$slug）")
        }
        return IndexRebuild(IndexRebuildState.REBUILT, text = text)
    }

    /**
     * 1323 · 卡保存成功后**只补缺失**地刷索引：把这张卡的 roleId 并进现有 `_index.json`，
     * 别的角色项、别的文件、角色目录本身一律不动（不删、不 mkdirs、不整目录重建）。
     *
     * 与 [ensureIndex] 的分工：那一条是「选作品时按真目录对账」，会按目录重算整表；
     * 本条是「刚写完一张卡」的增量补录——以现有索引为底，只 upsert 本次保存的角色，
     * 免得为刷新一个角色把同作品其它人的条目顺手改掉。已有条目逐字保留（只改同一 roleId
     * 的 sha256，因为卡内容刚变过），按 roleId 排序后仍走 1167 的 render + 原子写。
     *
     * 上下文拿不到（无作品／无角色／卡不在）一律返 FAILED 带理由，绝不静默用空串继续。
     */
    internal fun refreshIndexAfterCard(root: File, slug: String?, roleId: String?): IndexRebuild {
        val work = WorkScopePaths.validSlug(slug)
            ?: return IndexRebuild(IndexRebuildState.FAILED, detail = "索引未刷新：没有当前作品上下文")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: return IndexRebuild(IndexRebuildState.FAILED, detail = "索引未刷新：没有当前角色上下文")
        val card = CardSheetTemplate.cardFile(root, work, rid)
        if (!card.isFile) {
            return IndexRebuild(IndexRebuildState.FAILED, detail = "索引未刷新：卡文件不存在（$work/$rid）")
        }
        val index = File(root, WorkScopePaths.indexRel(work))
        val previous = runCatching { index.readText(Charsets.UTF_8) }.getOrNull()
            ?.let { WorkScopeIndex.parse(it)?.roles }.orEmpty()
        val text = runCatching { WorkScopeIndex.sha256(card.readText(Charsets.UTF_8)) }
            .getOrElse {
                return IndexRebuild(IndexRebuildState.FAILED, detail = "索引未刷新：卡读不动（$work/$rid）")
            }
            .let { sha -> WorkScopeIndex.render(work, (previous.filterNot { it.roleId == rid } + IndexEntry(rid, sha))) }
        if (!WorkScopeStore.writeAtomic(index, text)) {
            val failed = IndexRebuild(IndexRebuildState.FAILED, detail = "索引未重建：写入失败（$work）")
            lastIndexRebuildDetail = failed.detail
            return failed
        }
        lastIndexRebuildDetail = ""
        return IndexRebuild(IndexRebuildState.REBUILT, text = text)
    }

    /**
     * 入册名单：**卡优先**（1207 的卡是这一轮的身子来源），缺卡才退 1167 的身体文件；
     * 两样都没有的角色不认领（缺谁由读取层逐角色报，不拿别人的身子补）。
     * 摘要仍走 1167 的公开规则（SHA-256），schema／字段名一字未改。
     */
    private fun roster(roleRoot: File): List<IndexEntry> {
        val out = ArrayList<IndexEntry>()
        roleRoot.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            val rid = WorkScopePaths.validRoleId(dir.name) ?: return@forEach
            val source = listOf(CardSheetTemplate.CARD_NAME, WorkScopePaths.BODY_NAME)
                .map { File(dir, it) }
                .firstOrNull { it.isFile } ?: return@forEach
            val text = runCatching { source.readText(Charsets.UTF_8) }.getOrNull() ?: return@forEach
            out += IndexEntry(rid, WorkScopeIndex.sha256(text))
        }
        return out.sortedBy { it.roleId }
    }
}
