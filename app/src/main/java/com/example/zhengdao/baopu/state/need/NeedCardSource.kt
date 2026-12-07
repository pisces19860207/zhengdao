// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百三十批 · need 真源（装配层唯一喂 needProvider 的取数口）。
//
// 真源链：作品作用域 + 角色卡（1207/1200 的路径与归属）→ 同目录《需要读数.json》
//       → NeedReading.fromLevels（1187 两态 / 1218 越界即 absent，零夹取）
//       → 1225 的唯一消费者 NeedInject.lines → NeedSnapshot。
//
// 为什么不把读数写进卡里：卡是静态身份/身体设定（1201 十类闭集），动态需要读数写进卡
// 就成了「卡内动态状态」，也过不了 1207 的十类闸。卡在这里只当**身份与作用域锚点**：
// 卡不在 ⇒ 不替这个角色出档；卡在 ⇒ 只读它旁边的《需要读数.json》，绝不跨作品、跨角色取数。
//
// 读数文件格式（人手写，缺一维就是 Absent，不许补默认）：
// {
//   "work": "<作品 slug>", "roleId": "<角色 id>",
//   "hunger": 2, "rest": 1, "thermal": 4,
//   "source": "作者本轮设定", "asOf": "2026-12-07"
// }
// 三维是档序整数（精确匹配既有档表，不接受小数/字符串/越界）；source 与 asOf 必须齐，
// 缺任一即 Absent——没有出处的档位和编出来的没有区别。本文件只校验、不写盘。
//
// 顶层声明全 internal ⇒ 公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.need

import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File
import org.json.JSONObject

internal object NeedCardSource {

    /** 读数文件名：与《卡.json》同目录，归属跟着卡走。 */
    const val READING_NAME: String = "需要读数.json"

    // 机读码不带数字：Absent 的那一行还要过 NeedGuard 的零数值闸。
    const val CODE_NO_SCOPE: String = "NCS-NO-SCOPE"
    const val CODE_BAD_SCOPE: String = "NCS-BAD-SCOPE"
    const val CODE_CARD_MISSING: String = "NCS-CARD-MISSING"
    const val CODE_NO_READING: String = "NCS-NO-READING"
    const val CODE_UNREADABLE: String = "NCS-UNREADABLE"
    const val CODE_BAD_JSON: String = "NCS-BAD-JSON"
    const val CODE_CROSS_SCOPE: String = "NCS-CROSS-SCOPE"
    const val CODE_NO_PROVENANCE: String = "NCS-NO-PROVENANCE"

    /**
     * 读数相对路径：走 1167 的 [WorkScopePaths.roleDir]，再过作用域闸；
     * 越界在这里抛，不把外部传来的相对路径直接拼给 File。
     */
    fun relPath(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则：$roleId")
        val rel = "${WorkScopePaths.roleDir(slug, rid)}/$READING_NAME"
        require(WorkScopePaths.isUnderWork(rel, slug)) { "读数路径越出作品作用域：$rel" }
        return rel
    }

    /**
     * 取一轮读数。任何缺项都返回 [NeedReading.Absent] 并点名原因，绝不抛到装配层、
     * 更绝不返回「看起来正常」的那一组档——缺就是缺。
     */
    fun reading(root: File?, work: String?, roleId: String?): NeedReading {
        if (root == null || work.isNullOrBlank() || roleId.isNullOrBlank()) {
            return absent(CODE_NO_SCOPE, "无作品作用域或角色，不跨书取数")
        }
        val slug = WorkScopePaths.validSlug(work) ?: return absent(CODE_BAD_SCOPE, "作品标识非法")
        val rid = WorkScopePaths.validRoleId(roleId) ?: return absent(CODE_BAD_SCOPE, "角色标识非法")
        val card = runCatching { CardSheetTemplate.cardFile(root, slug, rid) }.getOrNull()
            ?: return absent(CODE_BAD_SCOPE, "卡路径不合法")
        if (!card.isFile) return absent(CODE_CARD_MISSING, "角色卡缺失，不替无卡角色出档")
        val file = File(root, relPath(slug, rid))
        if (!file.isFile) return absent(CODE_NO_READING, "本轮无读数：角色卡同目录无需要读数文件")
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            ?: return absent(CODE_UNREADABLE, "读数文件读不动")
        return parse(text, slug, rid)
    }

    /** 纯解析：与落盘分开，坏 JSON／跨作用域／无出处／越界逐条走 Absent，零夹取。 */
    fun parse(text: String, work: String, roleId: String): NeedReading {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            return absent(CODE_BAD_JSON, "读数不是合法 JSON")
        }
        val inWork = root.optString("work", "")
        val inRole = root.optString("roleId", "")
        if (inWork != WorkScopePaths.validSlug(work) || inRole != WorkScopePaths.validRoleId(roleId)) {
            return absent(CODE_CROSS_SCOPE, "读数文件跨作品或跨角色")
        }
        val source = root.optString("source", "").trim()
        val asOf = root.optString("asOf", "").trim()
        if (source.isEmpty() || asOf.isEmpty()) return absent(CODE_NO_PROVENANCE, "读数缺出处或时点")
        return NeedReading.fromLevels(level(root, "hunger"), level(root, "rest"), level(root, "thermal"))
    }

    /** 档序只认 Integer：小数、字符串、null 全交给 1218 的 fromLevels 走 Absent。 */
    private fun level(root: JSONObject, key: String): Int? = root.opt(key) as? Int

    private fun absent(code: String, why: String): NeedReading = NeedReading.Absent("$code：$why")
}
