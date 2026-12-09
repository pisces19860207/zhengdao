// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 角色卡 schema（读侧）：十类模型、三态判定与读取结果。
//
// 前置：1201 十类 schema 已定案（docs/批次报告/1201-角色卡schema-交付-2026-12-06.md），
// 1202 生成器（state/cardgen）已给三轴档名与活动习惯档。本包**只引用、不新造**：
// 卡里一个档名都不写死，全部经 [SheetFields] 的函数取回（R8／R9）。
//
// 三条硬口径：
//   ① 零预填（R2）——空模板只有类键与 state，没有一个值、没有一个默认身高体重；
//   ② 闭集（R3）——档字段只收既有表里的词；仓内无闭集的字段只许 absent；
//   ③ 接线（R5，1200 第二步；1250 返修）——读卡的生产调用点**唯一**在
//      `calibration/CalibrationBodySource.kt` 的 `CardSheetPort`（同文件的 feed 也只调它）；
//      本包仍只读，写路一条都没加。门禁从「0 处」改成「唯一一处」，1250 起口径落成一个门面口。
//
// 顶层声明全 internal：公开面零变化（硬规七，R6）。
//
// 1260 追补（2026-12-09）：`skinSurface` 增 `zoneColors`（669 词表 13 区各一个 ZoneColor）。
// 原来的缺口：卡只有「基础色调」，而 660 的 SpecGuard 要求**每一区**都有 hex＋source＋asOf，
// 缺一区即整份拒收 ⇒ 卡走 660 时 SkinSpec 组不出来、state 恒 null。12 区仍可 absent（不抛），
// 悬空键照旧留给 SpecGuard 拒（本层不复制 13 区清单，唯一真源仍是 body-zones.json）。
// 详见 docs/批次报告/1260-卡分区色值-交付-2026-12-09.md。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.form.ZoneColor

/** 本单唯一来源口径（与邻单同格式）。 */
internal const val SHEET_SOURCE: String = "派工单-第一千二百零七批-角色卡 schema（十类分组）"

/** 口径成形日：字段表、空模板与夹具都以这一天为准。 */
internal const val SHEET_AS_OF: String = "2026-12-06"

/** 卡 schema 标识，逐字取自 1201 §2.1。 */
internal const val SHEET_SCHEMA: String = "zd-character-card-v1"

/**
 * 接线声明（R5 的文本落点，1200 第二步改口径）。生产侧只允许**一个**调用点：
 * `calibration/CalibrationBodySource.feed`；源码门禁逐字核这句在 [CardSheetLoad] 里，
 * 并核生产全树除该文件外零调用——防止多开第二个读口或悄悄删掉声明。
 */
internal const val SHEET_WIRING: String =
    "已接线：生产唯一调用在 calibration/CalibrationBodySource.feed（只读、不缓存）"

/** 十类。数量、名称、次序都不许改；加一类或减一类等同改 schema（1201 §2.1）。 */
internal enum class SheetGroup(val key: String, val cn: String) {
    IDENTITY("identity", "身份"),
    FACE_HEAD("faceHead", "面部"),
    SKIN_SURFACE("skinSurface", "基础肤色与体表"),
    BODY("body", "体型"),
    BODY_CLOSURE("bodyClosure", "封闭档"),
    GENITAL("genital", "下体七轴"),
    BODY_HAIR("bodyHair", "体毛"),
    CLOTHING("clothing", "衣物尺码"),
    VOICE("voice", "声音口吻"),
    HABITS("habits", "习惯动作"),
    ;

    companion object {
        const val COUNT: Int = 10

        /** 十类键（稳定次序＝声明序），模板与装载共用这一份。 */
        val KEYS: List<String> = entries.map { it.key }

        fun ofKey(key: String): SheetGroup? = entries.firstOrNull { it.key == key }

        init {
            require(entries.size == COUNT) { "十类一个不多一个不少" }
            require(entries.map { it.key }.toSet().size == COUNT) { "类键重复" }
        }
    }
}

/** 一类里一个字段的取值方式。 */
internal enum class SheetFieldKind(val cn: String) {
    CLOSED("闭集"),
    NUMBER("数值"),
    TEXT("文本"),

    /** 分区色值：一个 zoneId → ZoneColor（hex＋source＋asOf）。13 区清单不在卡层，见 [SheetClass.zoneColors]。 */
    ZONE_COLORS("分区色值"),
}

/** 类状态：set＝已填，absent＝未填。整类缺席是合法状态（1201「允许整类 absent」）。 */
internal enum class SheetClassState(val key: String) {
    SET("set"),
    ABSENT("absent"),
    ;

    companion object {
        fun ofKey(key: String): SheetClassState? = entries.firstOrNull { it.key == key }
    }
}

/** 三态。severity 越大越严；取最严时用它，不依赖枚举声明次序（同族 959／1202 口径）。 */
internal enum class SheetVerdict(val cn: String, val severity: Int) {
    PASS("过", 0),
    HINT("须核", 1),
    RED("红", 2),
    ;

    companion object {
        fun worst(a: SheetVerdict, b: SheetVerdict): SheetVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 一条判定结论。code 逐字固定，供夹具断言「红在哪条判据上」。 */
internal data class SheetFinding(val verdict: SheetVerdict, val code: String, val why: String) {
    init {
        require(code.isNotBlank() && why.isNotBlank()) { "判定须带 code 与理由" }
    }

    fun line(): String = "[${verdict.cn}] $code：$why"
}

/**
 * 一个字段的声明。
 *
 * [wordsOf] 是**函数**而不是列表：档名从既有表取回（747／805／867／1010／1202），
 * 本包不复制一份——这是 R8「档字段全引用既有定义」与 R9「同名档只一处」的结构落点。
 * 仓内无既有闭集的字段（1201 的「用户表」「规格未落码」）[wordsOf] 恒空，只许 absent。
 */
internal data class SheetField(
    val id: String,
    val group: SheetGroup,
    val cn: String,
    val kind: SheetFieldKind,
    val multi: Boolean = false,
    val required: Boolean = false,
    val unit: String = "",
    val maxItems: Int = 8,
    val caliber: String,
    val wordsOf: () -> List<String> = { emptyList() },
) {
    init {
        require(id.isNotBlank() && cn.isNotBlank()) { "字段 id／中文名不许空" }
        require(caliber.isNotBlank()) { "字段 $id 缺出处（caliber），不许出处不明" }
        require(multi || maxItems == 1) { "单值字段 $id 的 maxItems 须为 1" }
    }

    fun words(): List<String> = wordsOf().distinct()

    val closed: Boolean get() = kind == SheetFieldKind.CLOSED

    /** 有既有闭集可引用；NONE 源恒空 ⇒ 本批只许 absent（1201「先 absent 占位」）。 */
    val hasClosedSet: Boolean get() = closed && words().isNotEmpty()

    /** 这一格能不能收这个值：闭集只收表内词；无闭集的字段一个字都不收。 */
    fun accepts(value: String): Boolean = value.isNotBlank() && hasClosedSet && value in words()
}

/**
 * 一类的内容：state ＋ 该类各字段的取值（值只有「档名」或「数值字符串」，没有自由文本位）。
 *
 * [zoneColors] 是 `skinSurface.zoneColors` 的结构化落点（1260）：键＝zoneId，值＝[ZoneColor]。
 * 它不是 `values` 里的一条字符串——13 个区各带 hex／source／asOf 三件，塞进「档名列表」会把
 * 结构压平、逼下游二次解析。键**不在本层校验**（卡层不复制 13 区清单）：
 * 缺区 ⇒ 660 SpecGuard 判「缺色值」；悬空键 ⇒ SpecGuard 判「键悬空」，两处都 fail-closed。
 */
internal data class SheetClass(
    val group: SheetGroup,
    val state: SheetClassState,
    val values: Map<String, List<String>> = emptyMap(),
    val reason: String? = null,
    val zoneColors: Map<String, ZoneColor> = emptyMap(),
) {
    fun of(fieldId: String): List<String> = values[fieldId].orEmpty()

    /** 一区的色值；没填就是 null（不补默认色）。 */
    fun zoneColor(zoneId: String): ZoneColor? = zoneColors[zoneId]

    val isEmpty: Boolean get() = values.isEmpty() && zoneColors.isEmpty()

    companion object {
        fun absent(group: SheetGroup): SheetClass = SheetClass(group, SheetClassState.ABSENT)

        fun set(group: SheetGroup, values: Map<String, List<String>>): SheetClass =
            SheetClass(group, SheetClassState.SET, values)
    }
}

/**
 * 卡头。零预填口径下**每一项都允许为空**：空模板不写 writer/mode/seed/asOf——
 * 那是「谁写的、什么时候写的」，模板还没被谁写过，先写一个就是伪造回执。
 */
internal data class SheetMeta(
    val writer: String? = null,
    val mode: String? = null,
    val seed: Long? = null,
    val asOf: String? = null,
    val revision: Int = 0,
    val migratedFrom: List<String> = emptyList(),
    val renamedFrom: String? = null,
) {
    companion object {
        /** 空白卡头：零预填的唯一形状。 */
        val EMPTY: SheetMeta = SheetMeta()

        /** 写权白名单只有两条（1201 §0.2）：用户手填／生成器 1202。 */
        val WRITERS: List<String> = listOf("user", "generator-1202")
    }
}

/**
 * 一张角色卡（读侧模型）。十个类**是十个具名属性**，不是 map——
 * 缺类在类型上就写不出来，R1 不靠测试补救（与 747「存储恒为全量」同一条纪律）。
 */
internal data class CharacterSheet(
    val schema: String,
    val work: String,
    val roleId: String,
    val meta: SheetMeta,
    val identity: SheetClass,
    val faceHead: SheetClass,
    val skinSurface: SheetClass,
    val body: SheetClass,
    val bodyClosure: SheetClass,
    val genital: SheetClass,
    val bodyHair: SheetClass,
    val clothing: SheetClass,
    val voice: SheetClass,
    val habits: SheetClass,
) {
    /** 十类按声明序的稳定视图（模板、装载、摘要共用）。 */
    val groups: Map<SheetGroup, SheetClass> = linkedMapOf(
        SheetGroup.IDENTITY to identity,
        SheetGroup.FACE_HEAD to faceHead,
        SheetGroup.SKIN_SURFACE to skinSurface,
        SheetGroup.BODY to body,
        SheetGroup.BODY_CLOSURE to bodyClosure,
        SheetGroup.GENITAL to genital,
        SheetGroup.BODY_HAIR to bodyHair,
        SheetGroup.CLOTHING to clothing,
        SheetGroup.VOICE to voice,
        SheetGroup.HABITS to habits,
    )

    init {
        require(groups.size == SheetGroup.COUNT) { "卡必须恰好十类，实为 ${groups.size}" }
        require(groups.keys.toList() == SheetGroup.entries.toList()) { "类序须与 SheetGroup 声明序一致" }
        groups.forEach { (group, cls) ->
            require(cls.group == group) { "类槽与类键不符：${group.key}" }
        }
    }

    fun of(group: SheetGroup): SheetClass = groups.getValue(group)

    val absentGroups: List<SheetGroup>
        get() = groups.filterValues { it.state == SheetClassState.ABSENT }.keys.toList()

    companion object {
        /** 空骨架：十类全 absent、零值、卡头空白。空模板与装载失败态都用它。 */
        fun empty(work: String, roleId: String): CharacterSheet = CharacterSheet(
            schema = SHEET_SCHEMA,
            work = work,
            roleId = roleId,
            meta = SheetMeta.EMPTY,
            identity = SheetClass.absent(SheetGroup.IDENTITY),
            faceHead = SheetClass.absent(SheetGroup.FACE_HEAD),
            skinSurface = SheetClass.absent(SheetGroup.SKIN_SURFACE),
            body = SheetClass.absent(SheetGroup.BODY),
            bodyClosure = SheetClass.absent(SheetGroup.BODY_CLOSURE),
            genital = SheetClass.absent(SheetGroup.GENITAL),
            bodyHair = SheetClass.absent(SheetGroup.BODY_HAIR),
            clothing = SheetClass.absent(SheetGroup.CLOTHING),
            voice = SheetClass.absent(SheetGroup.VOICE),
            habits = SheetClass.absent(SheetGroup.HABITS),
        )
    }
}

/** 读取结果三态：读到／没有／有但不过判据（不抛异常——卡坏了是数据问题，不是崩溃理由）。 */
internal sealed interface SheetLoadResult {
    val rel: String

    data class Loaded(override val rel: String, val sheet: CharacterSheet) : SheetLoadResult

    data class Missing(override val rel: String) : SheetLoadResult

    data class Invalid(override val rel: String, val findings: List<SheetFinding>) : SheetLoadResult {
        init {
            require(findings.isNotEmpty()) { "Invalid 必须带判定结论" }
        }

        val reds: List<SheetFinding> get() = findings.filter { it.verdict == SheetVerdict.RED }
    }
}
