// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 只读装载 loadSheet(root, work, roleId)。
//
// 只读的含义是**字面**的：本文件里没有 write／append／mkdir／rename／delete 任何一处，
// 读不到就报 Missing，绝不在读的路上把目录或空卡建出来（F3 的反面：读不是写）。
//
// 接线（R5，1200 第二步）：生产唯一调用在 calibration/CalibrationBodySource.feed；
// 声明见 [SHEET_WIRING]，源码门禁逐字核「唯一一处」，多开第二个读口即红。
//
// 坏卡不抛：卡是数据，数据坏了要给出「红在哪条」，不是让调用方崩掉。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.form.ZoneColor
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal object CardSheetLoad {

    const val CODE_BAD_JSON = "LOAD-BAD-JSON"
    const val CODE_SCHEMA = "LOAD-SCHEMA"
    const val CODE_WORK_MISMATCH = "LOAD-WORK-MISMATCH"
    const val CODE_ROLE_MISMATCH = "LOAD-ROLE-MISMATCH"
    const val CODE_CLASS_STATE = "LOAD-CLASS-STATE"
    const val CODE_UNREADABLE = "LOAD-UNREADABLE"

    /**
     * 读卡。三态：[SheetLoadResult.Loaded]／[SheetLoadResult.Missing]／[SheetLoadResult.Invalid]。
     * 路径由 [CardSheetTemplate.cardRelPath] 归一（越界即抛，不落地成相对路径再利用）。
     */
    fun loadSheet(root: File, work: String, roleId: String): SheetLoadResult {
        val rel = CardSheetTemplate.cardRelPath(work, roleId)
        val file = File(root, rel)
        if (!file.isFile) return SheetLoadResult.Missing(rel)
        val text = try {
            file.readText()
        } catch (e: Exception) {
            return SheetLoadResult.Invalid(rel, listOf(red(CODE_UNREADABLE, "读不到卡：${e.message}")))
        }
        return parseSheet(rel, text, work, roleId)
    }

    /** 纯解析＋判据：给测试喂文本，不碰磁盘。旧版卡先走 1336 迁移链，只在内存里出预览。 */
    fun parseSheet(rel: String, text: String, work: String, roleId: String): SheetLoadResult {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return SheetLoadResult.Invalid(rel, listOf(red(CODE_BAD_JSON, "卡不是合法 JSON：${e.message}")))
        }

        // 1336：先认版本。未知／未来版本在这里明确拒绝——不许「按当前格式尽力解析」。
        val migration = CardSheetMigration.migrate(root)
        if (migration is SheetMigration.Rejected) {
            return SheetLoadResult.Invalid(rel, listOf(red(migration.code, migration.why)))
        }
        // 后续判据一律吃迁移后的 JSON；原 root 只用于识别版本，不再参与解析。
        val card = when (migration) {
            is SheetMigration.Current -> migration.json
            is SheetMigration.Migrated -> migration.json
            is SheetMigration.Rejected -> root // 上一行已 return，这里只为穷尽分支
        }
        val preview = (migration as? SheetMigration.Migrated)?.let { migrated ->
            SheetMigrationPreview(
                fromVersion = migrated.fromVersion,
                toVersion = migrated.toVersion,
                steps = migrated.steps,
                lineage = CardSheetMigration.lineageOf(migrated.json),
                text = migrated.json.toString(2),
            )
        }
        val findings = mutableListOf<SheetFinding>()

        // R1：十类键必须逐个对上（多一少一都红）
        val rawKeys = card.keys().asSequence().toList()
        findings += CardSheetChecks.r1TenGroups(rawKeys)

        val schema = card.optString("schema", "")
        if (schema != SHEET_SCHEMA) {
            findings += red(CODE_SCHEMA, "schema 须为 $SHEET_SCHEMA，实为「$schema」")
        }
        val workInCard = card.optString("work", "")
        if (workInCard != WorkScopeNorm.slugOrRaw(work)) {
            findings += red(CODE_WORK_MISMATCH, "卡内 work=$workInCard 与请求作品 $work 不一致（跨书取数即红）")
        }
        val roleInCard = card.optString("roleId", "")
        if (roleInCard != WorkScopeNorm.roleOrRaw(roleId)) {
            findings += red(CODE_ROLE_MISMATCH, "卡内 roleId=$roleInCard 与请求 roleId=$roleId 不一致")
        }

        val meta = parseMeta(card.optJSONObject("meta"))

        // 十类：缺类/非法 state 逐类报；值原样收进来，交给 R3 判
        val classes = LinkedHashMap<SheetGroup, SheetClass>()
        for (group in SheetGroup.entries) {
            val obj = card.optJSONObject(group.key)
            if (obj == null) {
                findings += red(CODE_CLASS_STATE, "缺类 ${group.key}（${group.cn}）")
                classes[group] = SheetClass.absent(group)
            } else {
                classes[group] = parseClass(group, obj, findings)
            }
        }

        val sheet = CharacterSheet(
            schema = schema,
            work = workInCard,
            roleId = roleInCard,
            meta = meta,
            identity = classes.getValue(SheetGroup.IDENTITY),
            faceHead = classes.getValue(SheetGroup.FACE_HEAD),
            skinSurface = classes.getValue(SheetGroup.SKIN_SURFACE),
            body = classes.getValue(SheetGroup.BODY),
            bodyClosure = classes.getValue(SheetGroup.BODY_CLOSURE),
            genital = classes.getValue(SheetGroup.GENITAL),
            bodyHair = classes.getValue(SheetGroup.BODY_HAIR),
            clothing = classes.getValue(SheetGroup.CLOTHING),
            voice = classes.getValue(SheetGroup.VOICE),
            habits = classes.getValue(SheetGroup.HABITS),
            version = CardSheetMigration.explicitVersion(card) ?: SHEET_FORMAT_VERSION,
        )
        findings += CardSheetChecks.r3ClosedSet(sheet)

        return if (findings.any { it.verdict == SheetVerdict.RED }) {
            SheetLoadResult.Invalid(rel, findings)
        } else {
            SheetLoadResult.Loaded(rel, sheet, preview)
        }
    }

    /**
     * 一类的解析：缺/坏 state 报红并给空槽；好 state 收 values＋`zoneColors`。
     * 单拎出来是为了把 [parseSheet] 的圈复杂度留在硬墙下面（557／1260 实测：内联会 +3）。
     */
    private fun parseClass(group: SheetGroup, obj: JSONObject, findings: MutableList<SheetFinding>): SheetClass {
        val state = SheetClassState.ofKey(obj.optString("state", ""))
        if (state == null) {
            findings += red(CODE_CLASS_STATE, "${group.key} 的 state 非 set/absent：${obj.optString("state")}")
            return SheetClass.absent(group)
        }
        val values = LinkedHashMap<String, List<String>>()
        obj.keys().asSequence()
            .filter { it != "state" && it != "reason" && !(group == SheetGroup.SKIN_SURFACE && it == ZONE_COLORS_KEY) }
            .forEach { key -> values[key] = readValues(obj.opt(key)) }
        val zoneColors = if (group == SheetGroup.SKIN_SURFACE) {
            parseZoneColors(obj.opt(ZONE_COLORS_KEY), findings)
        } else {
            emptyMap()
        }
        val reason = obj.optString("reason", "").takeIf { it.isNotBlank() }
        return SheetClass(group, state, values, reason, zoneColors)
    }

    /** 一格的原始值：数组按项、单值按一项、null 记空（让 R3 报「有键无值」）。 */
    private fun readValues(raw: Any?): List<String> = when (raw) {
        null, JSONObject.NULL -> emptyList()
        is JSONArray -> (0 until raw.length()).map { raw.get(it).toString() }
        else -> listOf(raw.toString())
    }

    /** `skinSurface.zoneColors` 的键：卡层唯一认的嵌套键（其余一律按「一列字符串」读）。 */
    private const val ZONE_COLORS_KEY = "zoneColors"

    /**
     * 解析分区色值：一个 zoneId → [ZoneColor]（hex＋source／asOf）。
     *
     * 三条口径：
     * · 缺席（整组没写 zoneColors）⇒ 空 map，**不补任何默认色**——660 会因缺区拒收，
     *   上层据此走「卡无肤色数据」的既有路径；
     * · 一区四件（键＋hex＋source＋asOf）齐 ⇒ 收；hex 不合法 / 缺 source／asOf ⇒ 只红这一区、
     *   不把坏值收进来（坏卡是数据问题，报 code，不让它装成合法区色）；
     * · **区名对不对本层不判**：悬空键原样收进来，由 660 SpecGuard 拒（13 区清单只此一份）。
     */
    private fun parseZoneColors(raw: Any?, findings: MutableList<SheetFinding>): Map<String, ZoneColor> {
        if (raw == null || raw === JSONObject.NULL) return emptyMap()
        if (raw !is JSONObject) {
            findings += red(CardSheetChecks.CODE_ZONE_COLOR, "zoneColors 须是「区名→色值」的对象，实为 ${raw.javaClass.simpleName}")
            return emptyMap()
        }
        val out = LinkedHashMap<String, ZoneColor>()
        for (zone in raw.keys()) {
            val cell = raw.optJSONObject(zone)
            if (cell == null) {
                findings += red(CardSheetChecks.CODE_ZONE_COLOR, "zoneColors.$zone 不是对象（须 hex／source／asOf 三件）")
                continue
            }
            val hex = (cell.opt("hex") as? String)?.trim().orEmpty()
            val source = (cell.opt("source") as? String)?.trim().orEmpty()
            val asOf = (cell.opt("asOf") as? String)?.trim().orEmpty()
            val color = runCatching { ZoneColor(hex, source, asOf) }.getOrNull()
            if (color == null) {
                findings += red(
                    CardSheetChecks.CODE_ZONE_COLOR,
                    "zoneColors.$zone 色值不合法（hex=$hex／source=$source／asOf=$asOf），不补默认色",
                )
                continue
            }
            out[zone] = color
        }
        return out
    }

    private fun parseMeta(obj: JSONObject?): SheetMeta {
        if (obj == null) return SheetMeta.EMPTY
        val migrated = obj.optJSONArray("migratedFrom")
        return SheetMeta(
            writer = obj.optString("writer", "").takeIf { it.isNotBlank() && it != "null" },
            mode = obj.optString("mode", "").takeIf { it.isNotBlank() && it != "null" },
            seed = if (obj.isNull("seed")) null else obj.optLong("seed"),
            asOf = obj.optString("asOf", "").takeIf { it.isNotBlank() && it != "null" },
            revision = obj.optInt("revision", 0),
            migratedFrom = if (migrated == null) emptyList() else (0 until migrated.length()).map { migrated.get(it).toString() },
            renamedFrom = obj.optString("renamedFrom", "").takeIf { it.isNotBlank() && it != "null" },
        )
    }

    private fun red(code: String, why: String) = SheetFinding(SheetVerdict.RED, code, why)
}

/**
 * 归一化的小门：比较「卡内 work/roleId」与「请求作品/角色」时用同一把尺。
 * 归一失败时保留原文，让不一致照常报红（不把非法 id 悄悄折成合法）。
 */
private object WorkScopeNorm {
    fun slugOrRaw(raw: String): String =
        com.example.zhengdao.baopu.state.workscope.WorkScopePaths.validSlug(raw) ?: raw

    fun roleOrRaw(raw: String): String =
        com.example.zhengdao.baopu.state.workscope.WorkScopePaths.validRoleId(raw) ?: raw
}
