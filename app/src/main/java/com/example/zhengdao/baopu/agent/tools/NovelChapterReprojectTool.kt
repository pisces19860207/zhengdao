// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一千零九十四批 ③（`novel_chapter_reproject` 幂等补投影）。
//
// 这个文件解的是 1076 如实登记的缺口：
//   `novel_chapter_write` 写真源成功、投影镜像失败时，回执说「重调会被 exists 拦」。
//   真源已经存在 ⇒ 原入口永远拒，镜像永久缺章，读者 novel_project/novel_continue 看不见它。
//   现在给一条**自愈**路：只把真源这一章重新压到镜像，重复调用不重写（幂等）。
//
// 单向是死规矩（变异 V3 专抓）
//   真源 → 镜像，**从不反向**。镜像缺章就从真源补；真源缺章就拒并说明，
//   绝不拿镜像当真源回填 —— 镜像是只读投影，反向写等于凭空造正文。
//   本工具只动这一章（正文＋该章章纲），别章一个字节不碰。
package com.example.zhengdao.baopu.agent

import org.json.JSONObject
import java.io.File

internal object NovelChapterReprojectTool {

    const val ARG_BOOK = "book"
    const val ARG_NO = "no"

    /** 回执固定前缀（判据按前缀比对）。 */
    const val REPAIR_PREFIX = "reproject: "

    fun spec(workspaceRoot: () -> File): ToolSpec = ToolSpec(
        name = "novel_chapter_reproject",
        description = "幂等补投影一章：把 ${NovelPaths.sourceLabel()}/正文/NNN.md 重新压到只读镜像 " +
            "${NovelPaths.mirrorLabel()}/正文/NNN.md（该章章纲同向补一次）。" +
            "只在镜像缺章/落后时用；已经一致则零改动。真源不存在就拒，**绝不反向写回真源**。" +
            "只动指定章号，别章不碰；同一章正在写时回 concurrent。" +
            "**no 必填**（章号 1–999）；book 省略＝唯一项目。每次补投影都要用户点确认卡。",
        inputSchema = jsonObjectOf(
            "type" to "object",
            "properties" to jsonObjectOf(
                ARG_BOOK to jsonObjectOf(
                    "type" to "string",
                    "description" to "书名（小说/<书名>/ 的目录名）；省略＝工作区里只有一个项目时用它",
                ),
                ARG_NO to jsonObjectOf(
                    "type" to "integer",
                    "description" to "章号（1–999；补 007.md 就传 7）",
                ),
            ),
            "required" to jsonArrayOf(ARG_NO),
            "additionalProperties" to false,
        ),
        permission = ToolPermission.CONFIRM,
        timeoutMs = ToolTimeout.FILE_MS,
    ) { args -> reproject(workspaceRoot(), args) }

    /**
     * 补投影（纯函数：root/args 已定，无 Android 依赖，JVM 直测）。
     *
     * - 章号越界／项目无效 ⇒ Rejected／Failed；
     * - 抢不到同章独占 ⇒ Rejected(concurrent)（与写入口共用同一把占位）；
     * - 真源缺章 ⇒ Rejected：**不反向写**，镜像也不动；
     * - 真源在、镜像一致 ⇒ Ok「零改动」（幂等，重复调用不重写）；
     * - 真源在、镜像缺／旧 ⇒ Ok「补投影 N 项」，只写真源→镜像方向。
     */
    fun reproject(root: File, args: JSONObject): ToolOutcome {
        val chapterNo = args.optInt(ARG_NO, -1)
        if (chapterNo !in 1..999) {
            return ToolOutcome.Rejected("章号必须在 1..999（三位章号）：收到 $chapterNo")
        }
        val book = args.optString(ARG_BOOK).trim()
        val picked = NovelProjectStore.pick(root, if (book.isEmpty()) "" else "$NOVEL_ROOT_DIR/$book")
        val dir = picked.dir ?: return ToolOutcome.Failed(picked.error ?: "项目目录无效")
        val title = dir.name

        val source = NovelPaths.sourceFile(root, title, NovelPaths.Asset.BODY, chapterNo)
        val mirror = NovelPaths.mirrorFile(root, title, NovelPaths.Asset.BODY, chapterNo)
        val claim = NovelPaths.claimFile(source)
        claim.parentFile?.mkdirs()
        if (claim.parentFile?.isDirectory != true) {
            return ToolOutcome.Failed("建不了正文目录（IO 错误）：${claim.parentFile?.path}")
        }
        val claimed = try {
            claim.createNewFile()
        } catch (t: Throwable) {
            return ToolOutcome.Failed("建不了独占占位（IO 错误）：${claim.name}")
        }
        if (!claimed) {
            return ToolOutcome.Rejected(
                "concurrent: 第 ${NovelPaths.chapterName(chapterNo)} 正被另一路写入/补投影；本路一个字节都不碰。" +
                    NovelPaths.CLAIM_GC_HINT,
            )
        }
        runCatching { NovelPaths.writeClaimOwner(claim) }
        try {
            // 单向闸：真源不存在就停在这里。镜像是投影，不许反过来当真源。
            if (!source.isFile) {
                return ToolOutcome.Rejected(
                    "缺真源：${NovelPaths.rel(title, NovelPaths.Asset.BODY, chapterNo, mirror = false)} 不存在；" +
                        "镜像只读，绝不反向写回真源（要补先在真源写这一章）",
                )
            }
            val repaired = mutableListOf<String>()
            if (!NovelPaths.sameBytes(source, mirror)) {
                if (!NovelPaths.project(source, mirror)) {
                    return ToolOutcome.Failed(
                        "补投影失败（IO 错误）：${NovelPaths.rel(title, NovelPaths.Asset.BODY, chapterNo, mirror = true)}；" +
                            "真源完好、镜像没动，可重试",
                    )
                }
                repaired += NovelPaths.rel(title, NovelPaths.Asset.BODY, chapterNo, mirror = true)
            }
            // 这一章的章纲同向补一次（与写入口的投影口径一致）；缺真源章纲就跳过，不反向造。
            val outline = NovelPaths.sourceFile(root, title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
            val outlineMirror = NovelPaths.mirrorFile(root, title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
            if (outline.isFile && !NovelPaths.sameBytes(outline, outlineMirror)) {
                if (!NovelPaths.project(outline, outlineMirror)) {
                    return ToolOutcome.Failed(
                        "章纲补投影失败（IO 错误）：${NovelPaths.rel(title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo, mirror = true)}；" +
                            "正文镜像已补，真源未改",
                    )
                }
                repaired += NovelPaths.rel(title, NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo, mirror = true)
            }
            return ToolOutcome.Ok(receipt(title, chapterNo, repaired))
        } finally {
            runCatching { claim.delete() }
        }
    }

    private fun receipt(book: String, chapterNo: Int, repaired: List<String>): String = if (repaired.isEmpty()) {
        "$REPAIR_PREFIX 第 $chapterNo 章已是最新（真源与镜像逐字节一致，零改动）；幂等重调不重写。"
    } else {
        "$REPAIR_PREFIX 第 $chapterNo 章补投影 ${repaired.size} 项：${repaired.joinToString("、")}；" +
            "真源一个字节未改，镜像只是只读投影。"
    }
}
