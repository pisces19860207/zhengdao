// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 空模板生成：作品/<slug>/角色/<roleId>/卡.json 的空骨架。
//
// 零预填是本文件的全部内容：骨架里只有 schema/work/roleId/卡头/十个类键，每个类是
// {"state":"absent"}——没有一个档、没有一个数、没有一个默认身高体重（F1 的正面）。
// 卡头也不写 writer/mode/asOf：模板还没被谁写过，先写一个就是伪造回执。
//
// 路径不新造：作品根与角色目录取 1167 的 WorkScopePaths（整根常量，不写裸「作品」字面量，
// 免得撞 NovelChapterWriteTest.映射表只有一处）；本单只多一个卡名常量。
//
// 本文件**不落盘**：只产出文本与路径（纯函数），写卡仍只有用户手填与 1202 生成器两条路。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File

internal object CardSheetTemplate {

    /** 卡文件名（1201 §0.1）。 */
    const val CARD_NAME: String = "卡.json"

    /**
     * 卡相对路径：抱朴记忆/作品/<slug>/角色/<roleId>/卡.json。
     * slug／roleId 先过 1167 的归一校验，再过作用域闸——越界在这里就抛，不留给下游。
     */
    fun cardRelPath(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则（禁 _index／斜杠／控制字符）：$roleId")
        val rel = "${WorkScopePaths.roleDir(slug, rid)}/$CARD_NAME"
        require(WorkScopePaths.isUnderWork(rel, slug)) { "卡路径越出作品作用域：$rel" }
        return rel
    }

    /** 卡文件句柄（只用于读；本文件不开任何写路）。 */
    fun cardFile(root: File, work: String, roleId: String): File =
        File(root, cardRelPath(work, roleId))

    /**
     * 空模板 JSON 文本。键序恒定（十类声明序），不经 JSONObject 输出（它的键序不安定）。
     * 缩进两格，便于人直接看；内容只有骨架。
     */
    fun emptyCardJson(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则：$roleId")
        return buildString {
            append("{\n")
            append("  \"schema\": \"").append(SHEET_SCHEMA).append("\",\n")
            // 1336：空模板也是当前版本；没有 version 的旧卡由读侧迁移链补到 3。
            append("  \"version\": ").append(SHEET_FORMAT_VERSION).append(",\n")
            append("  \"work\": \"").append(slug).append("\",\n")
            append("  \"roleId\": \"").append(rid).append("\",\n")
            append("  \"meta\": {\"writer\": null, \"mode\": null, \"seed\": null, \"asOf\": null,")
            append(" \"revision\": 0, \"migratedFrom\": [], \"renamedFrom\": null},\n")
            SheetGroup.entries.forEachIndexed { index, group ->
                append("  \"").append(group.key).append("\": {\"state\": \"")
                append(SheetClassState.ABSENT.key).append("\"}")
                append(if (index == SheetGroup.entries.lastIndex) "\n" else ",\n")
            }
            append("}\n")
        }
    }

    /** 十类里每一类的空槽行（模板与装载的公共形状；只有 state，没有值）。 */
    val EMPTY_CLASS_JSON: String = "{\"state\": \"${SheetClassState.ABSENT.key}\"}"
}
