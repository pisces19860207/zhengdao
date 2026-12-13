// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 判据 R1／R2／R3（纯函数）。
// 每条判据唯一 code，逐字可断言「红在哪条」。判据吃观测数据，不复用被测逻辑；
// 自检带负例（喂坏观测必须红），避免「撤掉红分支照样全绿」。
//
// R4（只读）／R5（生产调用 0 处）／R6（全 internal）／R8（档字段全引用）／R9（同名档只一处）
// 是源码/文件判据，由 CardSheetSourceAssertTest 读盘核；本文件只管能在数据上判的三条。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import org.json.JSONObject

/** 一条观测：一次装载尝试看到的原文与解析结果（供判据复算，不替判据做判断）。 */
internal data class SheetObservation(
    val jsonText: String,
    val keys: List<String>,
    val sheet: CharacterSheet?,
)

internal object CardSheetChecks {

    const val CODE_TEN_GROUPS = "R1-TEN-GROUPS"
    const val CODE_ZERO_PREFILL = "R2-ZERO-PREFILL"
    const val CODE_UNPARSEABLE = "R2-UNPARSEABLE"
    const val CODE_UNKNOWN_FIELD = "R3-UNKNOWN-FIELD"
    const val CODE_WRONG_GROUP = "R3-WRONG-GROUP"
    const val CODE_ABSENT_WITH_VALUES = "R3-ABSENT-WITH-VALUES"
    const val CODE_NO_CLOSED_SET = "R3-NO-CLOSED-SET"
    const val CODE_NOT_IN_CLOSED = "R3-NOT-IN-CLOSED"
    const val CODE_BAD_NUMBER = "R3-BAD-NUMBER"
    const val CODE_EMPTY_VALUE = "R3-EMPTY-VALUE"
    const val CODE_DUP_VALUE = "R3-DUP-VALUE"
    const val CODE_TOO_MANY = "R3-TOO-MANY"
    const val CODE_REQUIRED_MISSING = "R3-REQUIRED-MISSING"
    const val CODE_SEVEN_AXES = "R3-SEVEN-AXES"
    const val CODE_ROLE_MISMATCH = "R3-ROLE-MISMATCH"

    /** 1260：分区色值不是「一列字符串」——写成单串、或一区缺 hex／source／asOf，报这条。 */
    const val CODE_ZONE_COLOR = "R3-ZONE-COLOR"

    /** 卡头五键：它们不是类，判「十类齐」时必须先摘掉（否则每条合法卡都红）。1336 起含 version。 */
    val HEADER_KEYS: List<String> = listOf("schema", SHEET_VERSION_KEY, "work", "roleId", "meta")

    /** R1 十类齐：卡里的类键必须与十类**逐个对上**（缺一红、多一也红）。 */
    fun r1TenGroups(keys: Collection<String>): SheetFinding {
        val got = keys.toSet() - HEADER_KEYS
        val want = SheetGroup.KEYS.toSet()
        val missing = want - got
        val extra = got - want
        return if (missing.isEmpty() && extra.isEmpty()) {
            SheetFinding(SheetVerdict.PASS, CODE_TEN_GROUPS, "十类齐：${SheetGroup.KEYS.joinToString("／")}")
        } else {
            SheetFinding(
                SheetVerdict.RED, CODE_TEN_GROUPS,
                "类键与十类不符：缺 ${missing.toList()}／多 ${extra.toList()}",
            )
        }
    }

    /**
     * R2 空模板零预填：十类全 absent、类里没有任何值、卡头 writer/mode/seed/asOf 全空。
     * 只判空模板，不判用户填好的卡——填好的卡本来就该有值。
     */
    fun r2ZeroPrefill(jsonText: String): SheetFinding {
        val root = try {
            JSONObject(jsonText)
        } catch (e: Exception) {
            return SheetFinding(SheetVerdict.RED, CODE_UNPARSEABLE, "空模板不是合法 JSON：${e.message}")
        }
        val problems = mutableListOf<String>()
        for (group in SheetGroup.entries) {
            val cls = root.optJSONObject(group.key)
            if (cls == null) {
                problems += "${group.key} 缺类"
                continue
            }
            val state = cls.optString("state", "")
            if (state != SheetClassState.ABSENT.key) problems += "${group.key} state=$state（须 absent）"
            cls.keys().forEach { k ->
                if (k != "state" && k != "reason") problems += "${group.key}.$k 带了值（零预填不许）"
            }
        }
        val meta = root.optJSONObject("meta")
        if (meta == null) {
            problems += "缺 meta"
        } else {
            problems += metaPrefillProblems(meta)
        }
        return if (problems.isEmpty()) {
            SheetFinding(SheetVerdict.PASS, CODE_ZERO_PREFILL, "空模板零预填：十类全 absent、无值、卡头空白")
        } else {
            SheetFinding(SheetVerdict.RED, CODE_ZERO_PREFILL, "空模板被预填：${problems.joinToString("；")}")
        }
    }

    /** 卡头里「谁写的、什么时候写的」五项必须空；空模板先写一个就是伪造回执。 */
    private fun metaPrefillProblems(meta: JSONObject): List<String> {
        val out = mutableListOf<String>()
        listOf("writer", "mode", "seed", "asOf", "renamedFrom").forEach { k ->
            if (meta.has(k) && !meta.isNull(k)) out += "meta.$k 有值（零预填不许）"
        }
        if (meta.optInt("revision", 0) != 0) out += "meta.revision 非 0"
        val migrated = meta.optJSONArray("migratedFrom")?.length() ?: 0
        if (migrated != 0) out += "meta.migratedFrom 非空"
        return out
    }

    /**
     * R3 闭集：档字段只收既有表里的词；无闭集的字段只许 absent；数值只收有限正数；
     * 七轴同有或全无；身份 roleId 与卡头对齐。返回全部结论，调用方取最严。
     *
     * 分四臂写而不是一段长 if：单函数圈复杂度过 15 会撞 detekt 硬墙（557），
     * 且四臂各自可单独喂坏例子。
     */
    fun r3ClosedSet(sheet: CharacterSheet): List<SheetFinding> {
        val findings = mutableListOf<SheetFinding>()
        for ((group, cls) in sheet.groups) findings += checkClass(group, cls)
        findings += checkSevenAxes(sheet)
        findings += checkIdentity(sheet)
        return findings.ifEmpty {
            listOf(SheetFinding(SheetVerdict.PASS, "R3-CLOSED-SET", "闭集、数值与七轴口径全过"))
        }
    }

    /** 一类的逐格检查：absent 带值、逐字段、必填（只在「这一类已填」时要求）。 */
    private fun checkClass(group: SheetGroup, cls: SheetClass): List<SheetFinding> {
        val out = mutableListOf<SheetFinding>()
        if (cls.state == SheetClassState.ABSENT && cls.values.isNotEmpty()) {
            out += red(CODE_ABSENT_WITH_VALUES, "absent 类 ${group.key} 带了值：${cls.values.keys}")
        }
        if (cls.state == SheetClassState.ABSENT && cls.zoneColors.isNotEmpty()) {
            out += red(CODE_ABSENT_WITH_VALUES, "absent 类 ${group.key} 带了分区色值：${cls.zoneColors.keys}")
        }
        for ((fieldId, values) in cls.values) out += checkValueList(group, fieldId, values)
        if (cls.state == SheetClassState.SET) {
            for (f in SheetFields.ofGroup(group).filter { it.required }) {
                if (cls.values[f.id].isNullOrEmpty()) {
                    out += red(CODE_REQUIRED_MISSING, "${group.key} 已填，缺必填项 ${f.id}（${f.cn}）")
                }
            }
        }
        return out
    }

    /** 一个字段的一组值：越界字段、错类槽、空值、超项、重复逐条判，单值再走 [checkValue]。 */
    private fun checkValueList(group: SheetGroup, fieldId: String, values: List<String>): List<SheetFinding> {
        if (!SheetFields.known(fieldId)) {
            return listOf(red(CODE_UNKNOWN_FIELD, "字段 ${group.key}.$fieldId 不在十类表里（越界即红）"))
        }
        val field = SheetFields.field(fieldId)
        val out = mutableListOf<SheetFinding>()
        if (field.group != group) {
            out += red(CODE_WRONG_GROUP, "字段 $fieldId 属 ${field.group.key}，却写在 ${group.key} 里")
        }
        if (values.isEmpty()) out += red(CODE_EMPTY_VALUE, "字段 $fieldId 有键无值（要么给值，要么 absent）")
        if (values.size > field.maxItems) {
            out += red(CODE_TOO_MANY, "字段 $fieldId 给了 ${values.size} 项，上限 ${field.maxItems}")
        }
        if (values.distinct().size != values.size) out += red(CODE_DUP_VALUE, "字段 $fieldId 有重复值：$values")
        for (value in values) checkValue(field, value)?.let { out += it }
        return out
    }

    /** 七轴：给了任意一轴就必须七轴齐（867／1121 的「全收或全不收」）。 */
    private fun checkSevenAxes(sheet: CharacterSheet): List<SheetFinding> {
        val genital = sheet.genital
        val present = SheetFields.SEVEN_AXES.filter { !genital.values[it].isNullOrEmpty() }
        if (present.isEmpty() || present.size == SheetFields.SEVEN_AXES.size) return emptyList()
        return listOf(
            red(CODE_SEVEN_AXES, "下体七轴缺 ${SheetFields.SEVEN_AXES - present.toSet()}：须七轴同有或全无"),
        )
    }

    /** 身份 id 与卡头对齐：跨卡串值的机器落点（1201 C7 的一半）。 */
    private fun checkIdentity(sheet: CharacterSheet): List<SheetFinding> {
        val identityId = sheet.identity.of("roleId").firstOrNull() ?: return emptyList()
        if (identityId == sheet.roleId) return emptyList()
        return listOf(red(CODE_ROLE_MISMATCH, "identity.roleId=$identityId 与卡头 roleId=${sheet.roleId} 不一致"))
    }

    /** 单值校验：返回 null 表示这一格合规。三档各走一臂，免得单函数圈复杂度顶到硬墙。 */
    private fun checkValue(field: SheetField, value: String): SheetFinding? {
        if (value.isBlank()) return red(CODE_EMPTY_VALUE, "字段 ${field.id} 给了空串")
        return when (field.kind) {
            SheetFieldKind.CLOSED -> checkClosed(field, value)
            SheetFieldKind.NUMBER -> checkNumber(field, value)
            SheetFieldKind.TEXT -> checkText(field, value)
            // 分区色值不是单串：结构化的那一份在 [SheetClass.zoneColors]，走到这里就是被压平成字符串了。
            SheetFieldKind.ZONE_COLORS ->
                red(CODE_ZONE_COLOR, "字段 ${field.id}（${field.cn}）须按区给对象，不许写成单串「$value」")
        }
    }

    /** 闭集一格：仓内无闭集的字段一个字都不收；有闭集只收表内词。 */
    private fun checkClosed(field: SheetField, value: String): SheetFinding? = when {
        !field.hasClosedSet ->
            red(CODE_NO_CLOSED_SET, "字段 ${field.id}（${field.cn}）仓内无既有闭集，只许 absent，不许填「$value」")
        !field.accepts(value) ->
            red(
                CODE_NOT_IN_CLOSED,
                "字段 ${field.id}（${field.cn}）不收表外值「$value」：闭集 ${field.words().joinToString("／")}",
            )
        else -> null
    }

    /** 数值一格：只收有限正数（NaN／Infinity／0／负数都红）。 */
    private fun checkNumber(field: SheetField, value: String): SheetFinding? {
        val d = value.toDoubleOrNull()
        if (d != null && d.isFinite() && d > 0.0) return null
        return red(CODE_BAD_NUMBER, "字段 ${field.id}（${field.cn}）须为正的有限数值，实为「$value」")
    }

    /** 文本一格：长度、控制字符、命名规则三条（不是档，允许用户原文）。 */
    private fun checkText(field: SheetField, value: String): SheetFinding? = when {
        value.length > TEXT_MAX -> red(CODE_NOT_IN_CLOSED, "字段 ${field.id} 文本超长（>${TEXT_MAX}）")
        value.any { it.isISOControl() } -> red(CODE_NOT_IN_CLOSED, "字段 ${field.id} 文本含控制字符")
        field.id == "roleId" && WorkScopePaths.validRoleId(value) != value ->
            red(CODE_NOT_IN_CLOSED, "roleId 不合 1167 规则（禁 _index／斜杠／控制字符）：$value")
        else -> null
    }

    private const val TEXT_MAX = 64

    private fun red(code: String, why: String) = SheetFinding(SheetVerdict.RED, code, why)

    /** 汇总：给报告与测试一句话读数。 */
    fun summary(findings: List<SheetFinding>): String {
        val red = findings.count { it.verdict == SheetVerdict.RED }
        return "判据 ${findings.size} 条｜红 $red｜" + findings.joinToString("；") { it.code }
    }
}
