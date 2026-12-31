// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十二批 · 1428 空间探针的真实取数口（与 1369《生理读数.json》同管法）。
//
// 真源链：作品作用域 ＋ 角色卡（1207/1200 归属）→ 同目录《空间姿态.json》→
//       每帧 parentFromThis（offset＋rot 列向量）＋ 两个局部凸体 → SceneSpatialPoseReading
//       （source＋asOf 齐）→ 1452 SceneSpatialPoseSource → 1428 探针。
//
// 为什么单独出一份读数而不是塞进角色卡：卡是静态身份/身体设定（1201 十类闭集），
// 逐场空间姿态写进卡就成了「卡内动态状态」，过不了 1207 的十类闸。读数文件与卡同目录、
// 归属跟着卡走，缺卡/缺档/越界/无出处一律 null——绝不拿单位位姿顶上。
//
// 文件格式（人手写，缺一维就是 absent，零夹取）：
// {
//   "work": "<作品 slug>", "roleId": "<角色 id>",
//   "poses": {
//     "part:pelvis": {"offset":[x,y,z], "rot":[ax,ay,az,bx,by,bz,cx,cy,cz]},
//     "part:glans":  {"offset":[x,y,z], "rot":[rot3 列向量]}
//   },
//   "a": {"frame":"part:pelvis", "shape":{"kind":"sphere","center":[x,y,z],"radius":r}},
//   "b": {"frame":"part:glans",  "shape":{"kind":"capsule","a":[x,y,z],"b":[x,y,z],"radius":r}},
//   "source": "作者本轮设定", "asOf": "2026-12-22"
// }
// rot 是 9 个数按 Rot3 三个列向量 ax/ay/az 顺序给；非正交由 Transform3 构造期拒（1424），
// 本件 catch 成 null（fail-closed，不修、不归一）。shape.kind 闭集 sphere/capsule/box/ellipsoid
// 与 655 Shapes.kt 一致；越界半径/非有限数一律 null，不造默认凸体。
//
// 全 internal（硬规七：公开面零变化）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Ellipsoid
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Rot3
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.geometry.Transform3
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.worldmodel.SceneSpatialPoseReading
import java.io.File
import org.json.JSONObject

/** 空间姿态逐场读数的唯一生产取数口；只校验、只返回，不写盘、不缓存。 */
internal object SpatialPoseCardSource {

    /** 读数文件名：与《卡.json》同目录，归属跟着卡走。 */
    const val READING_NAME: String = "空间姿态.json"

    /** 诊断码前缀：asOf 拒收码由 SceneInputFreshness.rejectCode 按此前缀拼出。 */
    private const val CODE_PREFIX: String = "SPS-"
    const val CODE_NO_SCOPE: String = "SPS-NO-SCOPE"
    const val CODE_BAD_SCOPE: String = "SPS-BAD-SCOPE"
    const val CODE_CARD_MISSING: String = "SPS-CARD-MISSING"
    const val CODE_NO_READING: String = "SPS-NO-READING"
    const val CODE_UNREADABLE: String = "SPS-UNREADABLE"
    const val CODE_BAD_JSON: String = "SPS-BAD-JSON"
    const val CODE_CROSS_SCOPE: String = "SPS-CROSS-SCOPE"
    const val CODE_NO_PROVENANCE: String = CODE_PREFIX + "NO-PROVENANCE"
    const val CODE_BAD_ASOF: String = CODE_PREFIX + "BAD-ASOF"
    const val CODE_FUTURE_ASOF: String = CODE_PREFIX + "FUTURE-ASOF"
    const val CODE_EXPIRED_ASOF: String = CODE_PREFIX + "EXPIRED-ASOF"
    const val CODE_BAD_POSE: String = "SPS-BAD-POSE"
    const val CODE_BAD_SHAPE: String = "SPS-BAD-SHAPE"

    /** 装配层唯一调用口：任何缺项返回 null，绝不抛、绝不造默认位姿/凸体。 */
    fun reading(root: File?, work: String?, roleId: String?): SceneSpatialPoseReading? =
        readingDetailed(root, work, roleId).first

    /** 纯解析口（与落盘分开），供判据逐条点名坏例子。 */
    fun parse(text: String, work: String, roleId: String): SceneSpatialPoseReading? =
        parseDetailed(text, work, roleId).first

    /** 诊断码口：null 时点名「缺在哪一条」；成功返回空串。 */
    fun code(text: String, work: String, roleId: String): String =
        parseDetailed(text, work, roleId).second

    private fun readingDetailed(
        root: File?, work: String?, roleId: String?,
    ): Pair<SceneSpatialPoseReading?, String> {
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

    /** 读数相对路径：走 1167 的 roleDir，再过作用域闸，越界抛（不拼外部路径给 File）。 */
    fun relPath(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则：$roleId")
        val rel = "${WorkScopePaths.roleDir(slug, rid)}/$READING_NAME"
        require(WorkScopePaths.isUnderWork(rel, slug)) { "读数路径越出作品作用域：$rel" }
        return rel
    }

    private fun parseDetailed(
        text: String, work: String, roleId: String,
    ): Pair<SceneSpatialPoseReading?, String> {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            return null to CODE_BAD_JSON
        }
        val slug = WorkScopePaths.validSlug(work) ?: return null to CODE_BAD_SCOPE
        val rid = WorkScopePaths.validRoleId(roleId) ?: return null to CODE_BAD_SCOPE
        if (root.optString("work", "") != slug || root.optString("roleId", "") != rid) {
            return null to CODE_CROSS_SCOPE
        }
        val source = root.optString("source", "").trim()
        val asOf = root.optString("asOf", "").trim()
        if (source.isEmpty()) return null to CODE_NO_PROVENANCE
        // 1480：asOf 走与场景输入卡同一套解析/有效期规则（不只看非空）。
        val reject = SceneInputFreshness.rejectCode(asOf, CODE_PREFIX)
        if (reject != null) return null to reject

        val poses = parsePoses(root.optJSONObject("poses")) ?: return null to CODE_BAD_POSE
        val ends = parseEnds(root) ?: return null to CODE_BAD_SHAPE
        return SceneSpatialPoseReading(
            poses, ends.frameA, ends.shapeA, ends.frameB, ends.shapeB, source, asOf,
        ) to ""
    }

    /** 每帧位姿：offset/rot 逐字读，非正交由 Transform3 构造期拒；任一坏 ⇒ null。 */
    private fun parsePoses(obj: JSONObject?): Map<FrameId, Transform3>? {
        if (obj == null) return null
        val out = LinkedHashMap<FrameId, Transform3>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val frame = FrameId.parse(key) ?: return null
            val poseObj = obj.optJSONObject(key) ?: return null
            val offset = vec3(poseObj, "offset") ?: return null
            val rot = rot3(poseObj, "rot") ?: return null
            val tf = try {
                Transform3(offset, rot)
            } catch (_: Exception) {
                return null // 非正交/反射（1424）不修不归一
            }
            out[frame] = tf
        }
        return out.takeIf { it.isNotEmpty() }
    }

    /** 两个端点：frameA/shapeA + frameB/shapeB，四项全齐才返回。 */
    private data class Ends(
        val frameA: FrameId, val shapeA: ConvexShape,
        val frameB: FrameId, val shapeB: ConvexShape,
    )

    private fun parseEnds(root: JSONObject): Ends? {
        val aObj = root.optJSONObject("a") ?: return null
        val bObj = root.optJSONObject("b") ?: return null
        val frameA = FrameId.parse(aObj.optString("frame", "")) ?: return null
        val frameB = FrameId.parse(bObj.optString("frame", "")) ?: return null
        val shapeA = shape(aObj.optJSONObject("shape")) ?: return null
        val shapeB = shape(bObj.optJSONObject("shape")) ?: return null
        return Ends(frameA, shapeA, frameB, shapeB)
    }

    /** 形状闭集：sphere / capsule / box / ellipsoid，与 655 Shapes.kt 同类，零默认半径。 */
    private fun shape(obj: JSONObject?): ConvexShape? {
        if (obj == null) return null
        return when (obj.optString("kind", "")) {
            "sphere" -> sphereOf(obj)
            "capsule" -> capsuleOf(obj)
            "box" -> boxOf(obj)
            "ellipsoid" -> ellipsoidOf(obj)
            else -> null
        }
    }

    private fun sphereOf(obj: JSONObject): ConvexShape? {
        val c = vec3(obj, "center") ?: return null
        val r = num(obj, "radius") ?: return null
        return if (r < 0.0) null else Sphere(c, r)
    }

    private fun capsuleOf(obj: JSONObject): ConvexShape? {
        val a = vec3(obj, "a") ?: return null
        val b = vec3(obj, "b") ?: return null
        val r = num(obj, "radius") ?: return null
        return if (r < 0.0) null else Capsule(a, b, r)
    }

    private fun boxOf(obj: JSONObject): ConvexShape? {
        val c = vec3(obj, "center") ?: return null
        val h = vec3(obj, "half") ?: return null
        return if (h.x < 0.0 || h.y < 0.0 || h.z < 0.0) null else Box(c, h)
    }

    private fun ellipsoidOf(obj: JSONObject): ConvexShape? {
        val c = vec3(obj, "center") ?: return null
        val r = vec3(obj, "radii") ?: return null
        return if (r.x < 0.0 || r.y < 0.0 || r.z < 0.0) null else Ellipsoid(c, r)
    }

    /** rot3 = 9 个数按 Rot3 三列 ax/ay/az；非有限数直接 null。 */
    private fun rot3(obj: JSONObject, key: String): Rot3? {
        val arr = obj.optJSONArray(key) ?: return null
        if (arr.length() != 9) return null
        val n = DoubleArray(9) { arr.optDouble(it, Double.NaN) }
        if (n.any { !it.isFinite() }) return null
        return Rot3(
            Vec3(n[0], n[1], n[2]),
            Vec3(n[3], n[4], n[5]),
            Vec3(n[6], n[7], n[8]),
        )
    }

    /** vec3 = 3 个有限数；缺维/非数/非有限一律 null（不拿 0 补）。 */
    private fun vec3(obj: JSONObject, key: String): Vec3? {
        val arr = obj.optJSONArray(key) ?: return null
        if (arr.length() != 3) return null
        val x = arr.optDouble(0, Double.NaN)
        val y = arr.optDouble(1, Double.NaN)
        val z = arr.optDouble(2, Double.NaN)
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return null
        return Vec3(x, y, z)
    }

    private fun num(obj: JSONObject, key: String): Double? {
        val v = obj.optDouble(key, Double.NaN)
        return v.takeIf { it.isFinite() }
    }
}
