// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十八批 · 默认场景真实输入扩展：卡同目录《场景输入.json》的真源取数口。
//
// 由来（ChatGPT 2026-12-23 第 2 轮审计 / 派工单 1468）：WorldSimSceneSource.scene() 原先只给
// surface.physiology，默认生产场景喂不全 1437 已接进 SimStep ⑤ 段的 1419 真实链。本件按
// 1369《生理读数.json》／1230《需要读数.json》／1452《空间姿态.json》同一套管法，从角色卡
// 同目录《场景输入.json》读人写的**阴茎状态（含 731 区级充血半径档）**与**735 前列腺通道输入**，
// 卡只当身份与作用域锚点，动态档不写进卡内。
//
// 缺项一律 null：无作用域/无卡/无读数/坏 JSON/跨作品/无出处/档序越界/区名不在 669 词表
// ⇒ 对应字段 null（缺一项不连坐另一项；整卡无出处则整条为 null），绝不编默认档、不补零。
// 输入的刺激强度档与 SexualDrive 另走既有真源：1369《生理读数.json》→ 1440 driveTierOf
// → 1436 StimulusReading/SexualDriveSource.driveFrom，本件不重复取数。
//
// 全 internal（硬规七：公开面零变化）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.body.AnatomyZones
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.OutflowVolume
import com.example.zhengdao.baopu.state.prostate.ProstateSensation
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.state.simulate.PenileTick
import com.example.zhengdao.baopu.state.simulate.PenileState
import com.example.zhengdao.baopu.state.simulate.ProstateTick
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.zone.Absent
import com.example.zhengdao.baopu.state.zone.EventState
import com.example.zhengdao.baopu.state.zone.PoseState
import com.example.zhengdao.baopu.state.zone.ShapeState
import com.example.zhengdao.baopu.state.zone.SurfaceState
import com.example.zhengdao.baopu.state.zone.ZoneDimensions
import com.example.zhengdao.baopu.state.zone.ZoneEvidence
import com.example.zhengdao.baopu.state.zone.ZoneRef
import com.example.zhengdao.baopu.state.zone.ZoneState
import com.example.zhengdao.baopu.state.zone.pending
import com.example.zhengdao.baopu.state.zone.present
import java.io.File
import org.json.JSONObject

/** 一条真实场景输入读数：两个字段各自可缺；[source]/[asOf] 必须齐且 asOf 在有效期内。 */
internal data class SceneInputReading(
    val penile: PenileTick?,
    val prostate: ProstateTick?,
    val source: String,
    val asOf: String,
) {
    /** 1480：出处齐且 asOf 合法、未过期、未超出未来容忍（与 SceneInputFreshness 同口径）。 */
    val usable: Boolean get() = source.isNotBlank() && SceneInputFreshness.fresh(asOf)

    /** 1480：读数行回显用的有效期结论（fresh / missing / bad-format / future / expired）。 */
    val freshness: String get() = SceneInputFreshness.tag(asOf)
}

/** 默认场景输入卡取数口（与 1369/1230/1452 同一管法）：只校验、只返回，不写盘、不缓存。 */
internal object SceneInputCardSource {

    /** 读数文件名：与《卡.json》同目录，归属跟着卡走。 */
    const val READING_NAME: String = "场景输入.json"

    /** 诊断码前缀：asOf 拒收码由 SceneInputFreshness.rejectCode 按此前缀拼出。 */
    private const val CODE_PREFIX: String = "SIC-"
    const val CODE_NO_SCOPE: String = "SIC-NO-SCOPE"
    const val CODE_BAD_SCOPE: String = "SIC-BAD-SCOPE"
    const val CODE_CARD_MISSING: String = "SIC-CARD-MISSING"
    const val CODE_NO_READING: String = "SIC-NO-READING"
    const val CODE_UNREADABLE: String = "SIC-UNREADABLE"
    const val CODE_BAD_JSON: String = "SIC-BAD-JSON"
    const val CODE_CROSS_SCOPE: String = "SIC-CROSS-SCOPE"
    const val CODE_NO_PROVENANCE: String = CODE_PREFIX + "NO-PROVENANCE"
    const val CODE_BAD_ASOF: String = CODE_PREFIX + "BAD-ASOF"
    const val CODE_FUTURE_ASOF: String = CODE_PREFIX + "FUTURE-ASOF"
    const val CODE_EXPIRED_ASOF: String = CODE_PREFIX + "EXPIRED-ASOF"
    const val CODE_BAD_GRADE: String = "SIC-BAD-GRADE"

    /** 731 区级输入只取充血半径档；其余维按 731 口径记缺席，不补默认零。 */
    private const val ZONE_PENDING_WHY: String = "场景输入卡只给区级充血半径档；其余维按 731 口径缺席不补零"
    private const val PUBIC_EVIDENCE: String = "入口未核"

    fun relPath(work: String, roleId: String): String {
        val slug = WorkScopePaths.validSlug(work)
            ?: throw IllegalArgumentException("作品名不合 1167 规则：$work")
        val rid = WorkScopePaths.validRoleId(roleId)
            ?: throw IllegalArgumentException("roleId 不合 1167 规则：$roleId")
        val rel = "${WorkScopePaths.roleDir(slug, rid)}/$READING_NAME"
        require(WorkScopePaths.isUnderWork(rel, slug)) { "读数路径越出作品作用域：$rel" }
        return rel
    }

    /** 装配层唯一调用口：任何缺项把对应字段收敛为 null，整卡无出处则整条 null；绝不抛。 */
    fun reading(root: File?, work: String?, roleId: String?): SceneInputReading? =
        readingDetailed(root, work, roleId).first

    /** 纯解析口（与落盘分开）；传 [root] 时把区名对 669 词表核一次，供判据逐条点名坏例子。 */
    fun parse(text: String, work: String, roleId: String, root: File? = null): SceneInputReading? =
        parseDetailed(text, work, roleId, root).first

    /** 诊断码口：null 读数时点名「缺在哪一条」；成功返回空串。 */
    fun code(text: String, work: String, roleId: String): String =
        parseDetailed(text, work, roleId, null).second

    private fun readingDetailed(
        root: File?,
        work: String?,
        roleId: String?,
    ): Pair<SceneInputReading?, String> {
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
        return parseDetailed(text, slug, rid, root)
    }

    private fun parseDetailed(
        text: String,
        work: String,
        roleId: String,
        root: File?,
    ): Pair<SceneInputReading?, String> {
        val json = try {
            JSONObject(text)
        } catch (_: Exception) {
            return null to CODE_BAD_JSON
        }
        val slug = WorkScopePaths.validSlug(work) ?: return null to CODE_BAD_SCOPE
        val rid = WorkScopePaths.validRoleId(roleId) ?: return null to CODE_BAD_SCOPE
        if (json.optString("work", "") != slug || json.optString("roleId", "") != rid) {
            return null to CODE_CROSS_SCOPE
        }
        val source = json.optString("source", "").trim()
        val asOf = json.optString("asOf", "").trim()
        if (source.isEmpty()) return null to CODE_NO_PROVENANCE
        // 1480：asOf 必须过统一解析/有效期规则（格式/未来容忍/最大有效期），坏/过期一律拒绝。
        val reject = SceneInputFreshness.rejectCode(asOf, CODE_PREFIX)
        if (reject != null) return null to reject

        val penile = json.optJSONObject("penile")?.let { penileOf(it, source, root) }
        val prostate = json.optJSONObject("prostate")?.let(::prostateOf)
        return SceneInputReading(penile, prostate, source, asOf) to ""
    }

    /** 810 两态 ＋ 731 区级充血半径档；缺一即该字段 null，不拿疲软/零档顶。 */
    private fun penileOf(json: JSONObject, source: String, root: File?): PenileTick? {
        val state = exact(PenileState.entries, json.optString("state", "")) { it.name } ?: return null
        val zoneJson = json.optJSONObject("zone") ?: return PenileTick(state = state)
        val zoneId = zoneJson.optString("zoneId", "").trim()
        val radius = zoneJson.opt("radius") as? Int ?: return null
        if (radius !in 0..3) return null
        val ref = root?.let { anatomyRefOf(it, zoneId) } ?: return null
        return PenileTick(state = state, zone = zoneStateOf(ref, radius, source))
    }

    /** 区名/别名/observable 逐字取自 669 词表，本件不自造区定义。 */
    private fun anatomyRefOf(root: File, zoneId: String): ZoneRef? {
        val anatomy = runCatching { AnatomyZones.load(root) }.getOrNull() ?: return null
        val zone = anatomy.firstOrNull { it.zoneId == zoneId } ?: return null
        return ZoneRef(
            id = zone.zoneId, name = zone.name, latin = zone.latin,
            aliases = zone.aliases.toList(), observable = zone.observable.toList(),
            commonErrors = zone.commonErrors.toList(),
        )
    }

    /** 只把人写的 radius 落进 731 区级现值，其余 18 维按 731 缺席口径给 evidence。 */
    private fun zoneStateOf(ref: ZoneRef, radius: Int, source: String): ZoneState {
        val evidence = ZoneDimensions.ALL.map { dim ->
            when (dim) {
                "zone" -> present(dim, source, "区名与口径取自 669 词表")
                "shape.radius" -> present(dim, source, "场景输入卡人写的区级充血半径档")
                "pubicStyle" -> ZoneEvidence(dim, "723", PUBIC_EVIDENCE, Absent("723", PUBIC_EVIDENCE))
                else -> pending(dim, source, "731", ZONE_PENDING_WHY)
            }
        }
        return ZoneState(
            zone = ref,
            shape = ShapeState(radius = radius, curvature = null, corona = null, rugosity = null),
            pose = PoseState(null, null, null, null),
            surface = SurfaceState(null, null, null),
            event = EventState(null, null, null),
            prepuce = null,
            evidence = evidence,
        )
    }

    /** 735 前列腺通道输入：枚举名逐字匹配既有档，required 两项缺/坏即 null。 */
    private fun prostateOf(json: JSONObject): ProstateTick? {
        val sensation = exact(ProstateSensation.entries, json.optString("sensation", "")) { it.name }
            ?: return null
        val trigger = exact(TriggerClass.entries, json.optString("trigger", "")) { it.name }
            ?: return null
        val (hasKind, kind) = optExact(json, "kind", ExpulsionKind.entries) { it.name }
        if (hasKind && kind == null) return null
        val (hasVolume, volume) = optExact(json, "outflowVolume", OutflowVolume.entries) { it.name }
        if (hasVolume && volume == null) return null
        val condition = json.optString("emissionCondition", "").trim().takeIf { it.isNotEmpty() }
        return ProstateTick(
            sensation = sensation,
            trigger = trigger,
            kind = kind,
            outflowVolume = volume,
            emissionCondition = condition,
            allowUnverified = json.optBoolean("allowUnverified", false),
        )
    }

    private fun <T> exact(values: Iterable<T>, raw: String, name: (T) -> String): T? =
        values.firstOrNull { name(it) == raw }

    /** 可空枚举口：键不在⇒(false,null)；键在但值不认识⇒(true,null)（调用方 fail-closed）。 */
    private fun <T> optExact(
        json: JSONObject,
        key: String,
        values: Iterable<T>,
        name: (T) -> String,
    ): Pair<Boolean, T?> {
        val raw = json.optString(key, "")
        return if (raw.isEmpty()) false to null else true to exact(values, raw, name)
    }
}
