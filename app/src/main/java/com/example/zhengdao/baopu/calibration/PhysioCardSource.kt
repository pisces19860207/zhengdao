// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百六十九批 · 生理真源（装配层唯一喂 sceneProvider 的取数口）。
//
// 真源链：作品作用域 + 角色卡（1207/1200 的路径与归属）→ 同目录《生理读数.json》
//       → 六类档位精确匹配 658 档表（零夹取）→ PhysioScene（source＋asOf 齐）
//       → 1225 的唯一消费者 CalibrationPhysiology.statusLine。
//
// 为什么不把档位写进卡里：卡是静态身份/身体设定（1201 十类闭集），逐场档位写进卡
// 就成了「卡内动态状态」，也过不了 1207 的十类闸。卡在这里只当身份与作用域锚点：
// 卡不在 ⇒ 不替这个角色出档；卡在 ⇒ 只读它旁边的《生理读数.json》，绝不跨作品、跨角色取数。
//
// 读数文件格式（人手写，缺一维就是 absent，不许补默认）：
// {
//   "work": "<作品 slug>", "roleId": "<角色 id>",
//   "ambientTemp": 1, "humidity": 1, "activity": 2,
//   "duration": 1, "emotion": 0, "individual": 1,
//   "source": "作者本轮设定", "asOf": "2026-12-17"
// }
// 六维是档序整数（精确匹配既有档表，不接受小数/字符串/越界）；source 与 asOf 必须齐，
// 缺任一即 null——没有出处的档位和编出来的没有区别。本文件只校验、不写盘。
//
// 顶层声明全 internal ⇒ 公开面零变化（硬规七）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.physiology.AmbientTempBand
import com.example.zhengdao.baopu.state.physiology.ActivityBand
import com.example.zhengdao.baopu.state.physiology.DurationBand
import com.example.zhengdao.baopu.state.physiology.EmotionBand
import com.example.zhengdao.baopu.state.physiology.HumidityBand
import com.example.zhengdao.baopu.state.physiology.IndividualBand
import com.example.zhengdao.baopu.state.physiology.PhysioInputs
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File
import org.json.JSONObject

/** 逐场生理档位的唯一生产取数口；只校验、只返回，不写盘、不缓存。 */
internal object PhysioCardSource {

    /** 读数文件名：与《卡.json》同目录，归属跟着卡走。 */
    const val READING_NAME: String = "生理读数.json"

    // 机读码不带数字：absent 的回执还要过零数值闸。
    const val CODE_NO_SCOPE: String = "PCS-NO-SCOPE"
    const val CODE_BAD_SCOPE: String = "PCS-BAD-SCOPE"
    const val CODE_CARD_MISSING: String = "PCS-CARD-MISSING"
    const val CODE_NO_READING: String = "PCS-NO-READING"
    const val CODE_UNREADABLE: String = "PCS-UNREADABLE"
    const val CODE_BAD_JSON: String = "PCS-BAD-JSON"
    const val CODE_CROSS_SCOPE: String = "PCS-CROSS-SCOPE"
    const val CODE_NO_PROVENANCE: String = "PCS-NO-PROVENANCE"
    const val CODE_BAD_GRADE: String = "PCS-BAD-GRADE"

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

    /** 装配层唯一调用口：任何缺项返回 null（消费者留「未接入」），绝不抛、绝不返回合成基线。 */
    fun scene(root: File?, work: String?, roleId: String?): PhysioScene? = sceneDetailed(root, work, roleId).first

    /** 纯解析口（与落盘分开），供判据逐条点名坏例子。 */
    fun parse(text: String, work: String, roleId: String): PhysioScene? = parseDetailed(text, work, roleId).first

    /** 诊断码口：null 场景时点名「缺在哪一条」；成功返回空串。 */
    fun code(text: String, work: String, roleId: String): String = parseDetailed(text, work, roleId).second

    private fun sceneDetailed(root: File?, work: String?, roleId: String?): Pair<PhysioScene?, String> {
        if (root == null || work.isNullOrBlank() || roleId.isNullOrBlank()) {
            return null to CODE_NO_SCOPE
        }
        val slug = WorkScopePaths.validSlug(work) ?: return null to CODE_BAD_SCOPE
        val rid = WorkScopePaths.validRoleId(roleId) ?: return null to CODE_BAD_SCOPE
        val card = runCatching { CardSheetTemplate.cardFile(root, slug, rid) }.getOrNull()
            ?: return null to CODE_BAD_SCOPE
        if (!card.isFile) return null to CODE_CARD_MISSING
        val file = File(root, relPath(slug, rid))
        if (!file.isFile) return null to CODE_NO_READING
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            ?: return null to CODE_UNREADABLE
        return parseDetailed(text, slug, rid)
    }

    private fun parseDetailed(text: String, work: String, roleId: String): Pair<PhysioScene?, String> {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            return null to CODE_BAD_JSON
        }
        val inWork = root.optString("work", "")
        val inRole = root.optString("roleId", "")
        if (inWork != WorkScopePaths.validSlug(work) || inRole != WorkScopePaths.validRoleId(roleId)) {
            return null to CODE_CROSS_SCOPE
        }
        val source = root.optString("source", "").trim()
        val asOf = root.optString("asOf", "").trim()
        if (source.isEmpty() || asOf.isEmpty()) return null to CODE_NO_PROVENANCE

        // 精确匹配档序：不走枚举 of() 的 coerceIn——越界夹取会把坏读数伪装成合法档。
        val ambient = exact(AmbientTempBand.values(), level(root, "ambientTemp")) { it.level }
            ?: return null to CODE_BAD_GRADE
        val humidity = exact(HumidityBand.values(), level(root, "humidity")) { it.level }
            ?: return null to CODE_BAD_GRADE
        val activity = exact(ActivityBand.values(), level(root, "activity")) { it.level }
            ?: return null to CODE_BAD_GRADE
        val duration = exact(DurationBand.values(), level(root, "duration")) { it.level }
            ?: return null to CODE_BAD_GRADE
        val emotion = exact(EmotionBand.values(), level(root, "emotion")) { it.level }
            ?: return null to CODE_BAD_GRADE
        val individual = exact(IndividualBand.values(), level(root, "individual")) { it.level }
            ?: return null to CODE_BAD_GRADE

        val inputs = PhysioInputs(
            ambientTemp = ambient,
            humidity = humidity,
            activity = activity,
            duration = duration,
            emotion = emotion,
            individual = individual,
        )
        return PhysioScene(inputs, source, asOf) to ""
    }

    /** 档序只认 Integer：小数、字符串、null 一律 BAD_GRADE，零夹取。 */
    private fun level(root: JSONObject, key: String): Int? = root.opt(key) as? Int

    private fun <T> exact(values: Array<T>, level: Int?, grade: (T) -> Int): T? =
        level?.let { v -> values.firstOrNull { grade(it) == v } }
}
