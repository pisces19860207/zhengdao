// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：抱朴线刀 2 追加包（通用写工具）。四条硬纪律逐条落地：
// 1. 权限 CONFIRM——每次写都走单步确认（GuardPipeline 第 ③ 段 ⇒ NeedsConfirm，
//    RunEngine 现有 AwaitConfirm 骨架；确认后的执行归下一刀，本刀只交工具本身）；
// 2. 路径过 fileAccessCheck（287：工作区不是权限边界，只有系统/凭据目录一律拒；管线第 ② 段
//    已按 path 参数名守过一次，这里是工具层自检双保险，且让纯函数层 JVM 直测）；备份区禁区另用 PathGuard 硬拒；
// 3. overwrite=true 时先把旧文件备份到 <工作区>/备份/ 再写（157 起可见化，原 .baopu-bak；不静默毁内容）；
//    **287 追加**：旧文件 >5MB 不备份，但回执与确认卡都要说明（静默跳过＝骗用户「留了退路」）；
// 4. 单次写入上限 200 行，超了拒绝并提示分次；**不提供任何删除能力**。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.core.PathGuard
import com.example.zhengdao.baopu.PersonaGuard
import com.example.zhengdao.baopu.FilePaths
import com.example.zhengdao.baopu.backupSkippedFor
import com.example.zhengdao.baopu.fileAccessCheck
import com.example.zhengdao.baopu.kernel.BaopuKernel
import com.example.zhengdao.core.TimeFormats
import java.io.File

/**
 * `write_file`：把文本写进工作区内的一个文件（刀 2 追加包）。
 *
 * 为什么备份而不是直接覆盖：模型「覆盖写」最常见的用法是改文件——直接盖掉旧内容，
 * 用户连「原来写过什么」都看不到；`备份/`（157 起由旧 `.baopu-bak` 改为可见目录）留在
 * 工作区内，用户自己看得见、摸得着，也不需要 App 额外提供「恢复」入口（那是另一把刀的事）。
 *
 * 为什么拒绝写 `备份/` 自己：备份区被写就会互相覆盖，备份就白做了。
 *
 * 路径不在本文件守卫第一道（管线第 ② 段按 path 参数名做）；本文件的 [write]
 * 自检 `fileAccessCheck`（287：只拒系统/凭据目录，其余全盘可写）是第二道
 * ——纯函数层因此可直测「系统目录即拒」；
 * `备份/` 禁区仍用 [PathGuard.isInside] 硬拒。
 */
internal object WriteFileTool {

    const val ARG_PATH = "path"
    const val ARG_CONTENT = "content"
    const val ARG_OVERWRITE = "overwrite"

    /** 单次写入行数上限（超了拒绝并提示分次——一次写 200 行以上的「文件」应该分几次给）。 */
    const val MAX_WRITE_LINES = 200

    /** 备份目录名（工作区内；用户可见。157 目录收口：旧 `.baopu-bak` 可见化为 `备份/`）。 */
    const val BACKUP_DIR_NAME = BaopuKernel.Data.DIR_BACKUP

    /** 构造注册用 Spec（workspaceRoot 注入：备份目录要落在工作区根下）。 */
    fun spec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = "write_file",
        description = "把文本写进一个文件（不存在则新建，存在需 overwrite=true " +
            "且会把旧版本备份到 $BACKUP_DIR_NAME/；旧文件超过 5MB 时不备份，回执里会说明）。" +
            "相对路径相对工作区；**绝对路径可以写全盘**（系统目录与凭据目录除外）。" +
            "单次最多 $MAX_WRITE_LINES 行，超了请分次写。" +
            "确认由 App 弹确认卡完成（用户点头才落盘，不点作废）——直接调用即可，" +
            "不要在回复里先问一句「要我写吗」。本工具没有任何删除能力。" +
            "只改已有文件的一部分用 edit_file（按行改，不必整篇重写）。",
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_PATH to jsonObjectOf(
                    "type" to "string",
                    "description" to "目标路径：相对工作区根（如 产物/设定.md），或全盘绝对路径（如 /storage/emulated/0/小说/人物/某笔记.md）",
                ),
                ARG_CONTENT to jsonObjectOf(
                    "type" to "string",
                    "description" to "要写入的完整文本（不超过 $MAX_WRITE_LINES 行）",
                ),
                ARG_OVERWRITE to jsonObjectOf(
                    "type" to "boolean",
                    "description" to "目标已存在时是否覆盖（默认 false；true 时先把旧文件备份到 $BACKUP_DIR_NAME/）",
                ),
            ),
            "required" to jsonArrayOf(ARG_PATH, ARG_CONTENT),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.CONFIRM,
        timeoutMs = ToolTimeout.FILE_MS,
    ) { args -> run(args, workspaceRoot()) }

    /**
     * 写文件（**纯函数**：root/content 已定、无 Android 依赖，JVM 直测）。
     *
     * 四种拒绝（追加包判据①）：
     * - 越界：[Rejected]（终止本轮，与 GuardPipeline 第 ② 段同口径）；
     * - 超行数：[Failed]（可重试——模型看到上限会分次写）；
     * - 已存在而未 overwrite：[Failed]（可重试——模型可改 overwrite 或换路径）；
     * - 无删除能力：本对象没有任何删除 API；Schema 也没有 delete 参数
     *   （`additionalProperties: false`，幻觉出的 delete 参数过不了 SchemaCheck）。
     *
     * @param root   工作区根（越界判定 + 备份目录定位）
     * @param path   相对路径（或绝对路径；绝对路径也必须落在 root 内）
     * @param stamp 备份文件名时间戳（注入以便 JVM 直测确定性输出）
     */
    fun write(
        root: File,
        path: String,
        content: String,
        overwrite: Boolean,
        stamp: String = TimeFormats.fileStamp(),
    ): ToolOutcome {
        // 前置闸：参数／越界／行数／已存在等一连串检查，过了才有「要写的目标」。
        val (target, exists, lines) = when (val p = writePreflight(root, path.trim(), content, overwrite)) {
            is WritePreflight.Stop -> return p.outcome
            is WritePreflight.Ready -> p
        }
        // 覆盖前先备份（备份失败 ⇒ 拒绝写：宁可写不进去，也不能把旧内容弄丢）。
        // 287：旧文件 >5MB 不备份——**但要说出来**（回执与确认卡都写「未备份」）。
        val backupNote = backupExisting(root, target, exists, stamp).getOrElse { cause ->
            return ToolOutcome.Failed("备份旧版本失败（${target.name}）${cause.message}，已放弃本次写入。旧文件原样未动。")
        }
        // 原子写：先 .tmp 再 rename（与资料库导出口径一致——半截文件比不写更坏）
        val tmp = File(target.parentFile, target.name + ".write-tmp")
        val ok = runCatching {
            tmp.writeText(content, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                // rename 失败（个别文件系统）退回复制，再删临时文件
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }.isSuccess
        if (!ok) {
            runCatching { tmp.delete() }
            return ToolOutcome.Failed("写入失败（IO 错误）：${target.name}；目标目录状态未保证，请用 read_file 复核")
        }
        val verb = if (exists) "已覆盖" else "已新建"
        return ToolOutcome.Ok(
            "$verb ${target.name}（${lines.size} 行，${content.length} 字符）$backupNote",
        )
    }

    /** 前置闸的结论：要么停在某条拒绝/失败上，要么给出「目标文件＋是否已存在＋行数」。 */
    private sealed interface WritePreflight {
        data class Ready(val target: File, val exists: Boolean, val lines: List<String>) : WritePreflight
        data class Stop(val outcome: ToolOutcome) : WritePreflight
    }

    private fun writePreflight(root: File, rel: String, content: String, overwrite: Boolean): WritePreflight {
        if (rel.isBlank()) return WritePreflight.Stop(ToolOutcome.Failed("缺少必填参数「$ARG_PATH」"))
        // 第三十七批 A 段：人设与技能索引只能走提案/设置页，工具不许直接写（动手之前就拒）
        PersonaGuard.blocked(rel)?.let { return WritePreflight.Stop(ToolOutcome.Rejected(it)) }
        // 1076：小说正文／镜像也不许通用写工具直写（正文只走 novel_chapter_write，它写前过 579 门禁；
        // 镜像只读）。与上一行同口径：**在动手之前**拒，拒 ⇒ Rejected ⇒ 工具失败审计自动记一笔。
        NovelPaths.writeBlocked(root, rel)?.let { return WritePreflight.Stop(ToolOutcome.Rejected(it)) }
        if (content.isEmpty()) {
            return WritePreflight.Stop(
                ToolOutcome.Failed("参数「$ARG_CONTENT」为空（没有要写的内容；不想写就别调 write_file）"),
            )
        }
        val target = if (File(rel).isAbsolute) File(rel) else File(root, rel)
        // 第二百八十七批：工作区不是权限边界——绝对路径可写全盘；只有系统/凭据目录一律拒。
        fileAccessCheck(target, FilePaths.display(root, target))?.let {
            return WritePreflight.Stop(ToolOutcome.Rejected(it))
        }
        val backupDir = File(root, BACKUP_DIR_NAME)
        if (PathGuard.isInside(backupDir, target)) {
            return WritePreflight.Stop(
                ToolOutcome.Failed("不能写进 $BACKUP_DIR_NAME/（那是旧版本备份区，写进去会互相覆盖）"),
            )
        }
        val lines = content.lines()
        if (lines.size > MAX_WRITE_LINES) {
            return WritePreflight.Stop(
                ToolOutcome.Failed(
                    "一次最多写 $MAX_WRITE_LINES 行，这次有 ${lines.size} 行。" +
                        "请分次写（比如先写前 100 行，再写剩下的），或改用 read_file 确认结构后精简。",
                ),
            )
        }
        val exists = target.exists()
        writeTargetChecks(target, exists, overwrite)?.let { return WritePreflight.Stop(it) }
        return WritePreflight.Ready(target, exists, lines)
    }

    /** 目标侧三道闸：已存在而未允许覆盖／目标是目录／建不了父目录。返回拒绝原因，通过则 null。 */
    private fun writeTargetChecks(target: File, exists: Boolean, overwrite: Boolean): ToolOutcome? {
        if (exists && !overwrite) {
            return ToolOutcome.Failed(
                "目标已存在：${target.name}。要覆盖它就把 overwrite 设为 true" +
                    "（旧版本会先备份到 $BACKUP_DIR_NAME/），或者换个路径写。",
            )
        }
        if (exists && target.isDirectory) {
            return ToolOutcome.Failed("目标是个目录：${target.name}（write_file 只写文件）")
        }
        val parent = target.parentFile
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            return ToolOutcome.Failed("建不了目标目录：${parent.name}（权限或 IO 错误）")
        }
        return null
    }

    /**
     * 覆盖前备份旧版本到 `备份/`。返回成功时给回执附言（没旧文件＝空串）；
     * 失败时 Result.failure，理由以「：」开头（调用方拼进「备份旧版本失败（文件名）…」）。
     */
    private fun backupExisting(root: File, target: File, exists: Boolean, stamp: String): Result<String> {
        if (!exists) return Result.success("")
        if (backupSkippedFor(target.length())) {
            return Result.success("；旧版本 ${target.length() / 1024 / 1024} MB 超过 5MB 上限，**没有备份**（覆盖后不可恢复）")
        }
        val backupName = FilePaths.backupName(root, target, stamp)
        var cause = ""
        val ok = runCatching {
            File(root, BACKUP_DIR_NAME).mkdirs()
            target.copyTo(File(root, BACKUP_DIR_NAME + "/" + backupName), overwrite = true)
        }.onFailure { cause = "：${it.javaClass.simpleName}: ${it.message}" }.isSuccess
        return if (ok) {
            Result.success("；旧版本已备份到 $BACKUP_DIR_NAME/$backupName")
        } else {
            Result.failure(IllegalStateException(cause))
        }
    }

    /** executor：arguments 里的 path 已是守卫过的绝对路径（无 path 参数时走原始值）。 */
    private fun run(args: org.json.JSONObject, root: File): ToolOutcome {
        val path = args.optString(ARG_PATH).trim()
        if (path.isBlank()) return ToolOutcome.Failed("缺少必填参数「$ARG_PATH」")
        return write(
            root = root,
            path = path,
            content = args.optString(ARG_CONTENT),
            overwrite = args.optBoolean(ARG_OVERWRITE, false),
        )
    }
}
