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

import com.example.zhengdao.baopu.state.casting.CastingRefs
import com.example.zhengdao.baopu.state.form.ZoneColor
import org.json.JSONArray
import org.json.JSONObject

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
    /** 1336：这张卡落在哪一版格式上。读侧迁移完成后恒为 [SHEET_FORMAT_VERSION]。 */
    val version: Int = SHEET_FORMAT_VERSION,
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

    /**
     * 1215 · 辨识四组（派生视图，十类定义一字未改）：脸／痕迹／声音／小动作。
     * 每一格都只引用既有字段（[SheetFields]），未落码的组逐格 ABSENT(原因)，不编值。
     */
    val recognizable: Recognition get() = Recognizable.of(this)

    /**
     * 1215 · `[角色卡]` 摘要（≤2 行，只放非常态档）。
     * 没有可辨识项时返回空表——调用方据此**不出这一行**，不写「普通脸、正常声」。
     */
    fun recognizableLines(): List<String> = recognizable.lines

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

    /**
     * 读到。1336 起多带一份 [migration] 预览：
     * 旧版卡被链式迁移后，新 JSON 只在内存里给调用方看／拒，**原文件一个字节都没动**。
     * 已是当前版本的卡，[migration] 为 null。
     */
    data class Loaded(
        override val rel: String,
        val sheet: CharacterSheet,
        val migration: SheetMigrationPreview? = null,
    ) : SheetLoadResult {
        val migrated: Boolean get() = migration != null
    }

    data class Missing(override val rel: String) : SheetLoadResult

    data class Invalid(override val rel: String, val findings: List<SheetFinding>) : SheetLoadResult {
        init {
            require(findings.isNotEmpty()) { "Invalid 必须带判定结论" }
        }

        val reds: List<SheetFinding> get() = findings.filter { it.verdict == SheetVerdict.RED }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 第一千二百一十五批 · 辨识四组与 `[角色卡]` 摘要（2026-12-11）
//
// 本批只做**派生**：1207 的十类、63 格、类序一字未改（R5）；新增的只是「怎么把卡上已有的档
// 读成一句能认出这个人的话」。三条硬口径的落点：
//   ① 引用不新造——四组每一格都挂 [SheetFields] 里已有的 fieldId，档名逐字取上游表
//      （脸引 747 AnchorSpecTable.kt:55-63、痕迹引 852 CastingRefs.kt:143/146、
//      声音引 820 §一、小动作引 940 §二①）；不立第二个词表（1197 M1）。
//   ② 摘要只放辨识性的——≤2 行（[REC_MAX_LINES]），每组最多挑 2 格（[REC_PICK_PER_GROUP]），
//      常态档一律不进（1212 §〇 继承 B）；1334 起四组**一个常态词都没有登记**——747 五官三行的
//      闭集里没有「中／适中」，闭集外的常态词等于虚构档（登记即 init 红）。整张卡只有空白时摘要为空表。
//   ③ 未落码就 absent——820/1015 的音高／音色／语速与 940 的习惯动作仓内未落码，逐格
//      ABSENT(规格未落码)，`words` 恒空、摘要里一个字都不出（R4／F4）。
//
// 不接线：本批只交纯函数＋门禁。`[角色卡]` 挂 738 同族缝要动 1207 的「读卡唯一一处」
// （CardSheetSourceAssertTest > R5）与补卡流程（1272），属另单，本批不碰。
// 全 internal：公开面零变化（硬规七，R6）。
// ─────────────────────────────────────────────────────────────────────────────

/** 1215 口径来源（与邻单同格式）。 */
internal const val REC_SOURCE: String =
    "派工单-第一千二百一十五批（辨识特征进角色卡摘要）＋1212 档表＋852 外观卡＋820/1015 语声＋940 习惯"

/** 口径成形日。 */
internal const val REC_AS_OF: String = "2026-12-11"

/** 注入行头：与 738 尾部同族（1201 §3 表第 11 行），不另开缝。 */
internal const val REC_LINE_HEAD: String = "[角色卡]"

/** 摘要上限 2 行（R2）。超了就是清单，不是「认出他的两件事」。 */
internal const val REC_MAX_LINES: Int = 2

/** 每组最多挑 2 格（869 的同一条口径：摘要不是打勾表）。 */
internal const val REC_PICK_PER_GROUP: Int = 2

/**
 * 辨识四组。声明序＝四组表里的出场序；摘要按 [Recognizable] 的 LINES 分两行：
 * 第一行看得见（脸／痕迹），第二行听得出、看得出来（声音／小动作）。
 */
internal enum class RecGroup(val cn: String, val sheetGroup: SheetGroup) {
    FACE("脸", SheetGroup.FACE_HEAD),
    TRACE("痕迹", SheetGroup.SKIN_SURFACE),
    VOICE("声音", SheetGroup.VOICE),
    GESTURE("小动作", SheetGroup.HABITS),
    ;

    companion object {
        const val COUNT: Int = 4

        init {
            require(entries.size == COUNT) { "辨识四组一个不多一个不少" }
        }
    }
}

/** 一格在卡上的状态。NORMAL 是「填了，但填的是默认值」，与空白一样不进摘要。 */
internal enum class RecState(val cn: String) {
    SET("进摘要"),
    NORMAL("常态档不出"),
    ABSENT("未填或未落码"),
}

/**
 * 一组里的一格：只存 fieldId（1207 已有字段）＋出处，不存任何档名字面。
 * [absentReason] 非空＝该规格仓内未落码，`words` 必须恒空（R4）。
 * [normalWords] 是该格的**默认值**（必须是该格闭集里的档，不进摘要，R3）。
 * 1334 起四组全为空集：747 五官三行的闭集里没有「中／适中」，闭集外的常态词＝虚构档，登记即 init 红。
 */
internal data class RecEntry(
    val id: String,
    val group: RecGroup,
    val fieldId: String,
    val cn: String,
    val caliber: String,
    val absentReason: String? = null,
    val normalWords: Set<String> = emptySet(),
    val wordsOf: () -> List<String> = { emptyList() },
) {
    init {
        require(id.isNotBlank() && cn.isNotBlank()) { "辨识条目 id／中文名不许空" }
        require(caliber.isNotBlank()) { "条目 $id 缺出处（caliber），不许出处不明" }
        // 1334：常态位不许凭空存在——登记了 normalWord，它就**必须**是该格上游闭集里的档。
        // 747 五官三行的闭集里没有「中／适中」，所以那三格只能是空集；写越界即初始化红，
        // 不用等真卡一路写到 accepts 才被拒（那是卡层的事，这里管的是元数据自身自洽）。
        val beyond = normalWords.filterNot { it in words }
        require(beyond.isEmpty()) {
            "条目 $id 的常态档 $beyond 不在该格闭集 $words 内（1334：闭集无常态词 ⇒ normalWord 须为 null）"
        }
    }

    /** 这一格能收的档名：逐字取上游既有表；未落码的恒空。 */
    val words: List<String> get() = wordsOf().distinct()

    /** 规格未落码：一个字都不许收，摘要里也不许出现。 */
    val absent: Boolean get() = absentReason != null

    fun isNormal(value: String): Boolean = value in normalWords
}

/** 一格在卡上的读数：状态＋能进摘要的值（常态档与未落码一律为空）＋原因。 */
internal data class RecSlot(
    val entry: RecEntry,
    val state: RecState,
    val values: List<String>,
    val reason: String,
) {
    fun line(): String = "${entry.group.cn}/${entry.cn}=${values.joinToString("、")}（${state.cn}：$reason）"
}

/**
 * 一张卡的辨识读法：四组逐格状态 ＋ `[角色卡]` 摘要行（≤2 行）。
 *
 * init 是「摘要不许坏」的结构落点：行数、常态档、未落码组三条一有红就装不上——
 * 走到这里的数据已经过 [RecognitionRules.validateLines]，避免摘要层自己悄悄放宽。
 */
internal data class Recognition(
    val groups: Map<RecGroup, List<RecSlot>>,
    val lines: List<String>,
) {
    init {
        require(groups.size == RecGroup.COUNT && groups.keys.toList() == RecGroup.entries.toList()) {
            "辨识四组须齐、序须与声明序一致：${groups.keys}"
        }
        val reds = RecognitionRules.validateLines(lines).filter { it.verdict == SheetVerdict.RED }
        require(reds.isEmpty()) { "摘要自检不过：${reds.map { it.code }}（$lines）" }
    }

    fun of(group: RecGroup): List<RecSlot> = groups.getValue(group)
}

/** 四组表＋摘要渲染的唯一出口（纯函数：给一张卡，出一份读法与 ≤2 行摘要）。 */
internal object Recognizable {

    /** 有闭集的一格：默认从 [SheetFields] 取词；痕迹用 852 的 mark 口径（init 核两处逐字相同）。 */
    fun present(
        group: RecGroup,
        id: String,
        fieldId: String,
        cn: String,
        caliber: String,
        normalWord: String? = null,
        words: (() -> List<String>)? = null,
    ): RecEntry = RecEntry(
        id = id,
        group = group,
        fieldId = fieldId,
        cn = cn,
        caliber = caliber,
        normalWords = if (normalWord == null) emptySet() else setOf(normalWord),
        wordsOf = words ?: { SheetFields.field(fieldId).words() },
    )

    /** 未落码的一格：只登记「该有这一格、为什么没有」，不编档名。 */
    fun missing(group: RecGroup, id: String, fieldId: String, cn: String, caliber: String, why: String): RecEntry =
        RecEntry(id = id, group = group, fieldId = fieldId, cn = cn, caliber = caliber, absentReason = why)

    /**
     * 四组十一条目（声明序＝摘要挑选优先级：脸型→眼→眉→鼻→唇）。
     * 出处一律给 `file:行`；档名一律不写字面，取词仍然只有一处真源。
     */
    val ALL: List<RecEntry> = listOf(
        // ① 脸——1212 §一：脸型 5 档／眉眼／鼻口，逐字取 747 五官行
        present(RecGroup.FACE, "face.shape", "faceShape", "脸型", "AnchorSpecTable.kt:55（1212 §一 脸型）"),
        present(RecGroup.FACE, "face.eyes", "eyes", "眼", "AnchorSpecTable.kt:56（1212 §一 眼形）"),
        // 1334：747 五官三行的闭集（眉 浓／淡／平／剑／弯／断；鼻 高挺／塌／鹰钩／小翘／鼻头肉；
        // 唇 薄／厚／上薄下厚／…）里根本没有「中」「适中」这类常态词 ⇒ 三格都**没有常态档**，
        // normalWord 必须为 null。硬写「中／适中」会让 RecEntry 的 init 护栏当场红（1334 R2），
        // 真卡写这两个词也会被 accepts 拒（CardSheetChecks／CardSheetEdit，越界即拒）。
        present(RecGroup.FACE, "face.brows", "brows", "眉", "AnchorSpecTable.kt:63（1212 §一 眉·浓淡）", normalWord = null),
        present(RecGroup.FACE, "face.nose", "nose", "鼻", "AnchorSpecTable.kt:60（1212 §一 鼻梁）", normalWord = null),
        present(RecGroup.FACE, "face.lips", "lips", "唇", "AnchorSpecTable.kt:61（1212 §一 唇）", normalWord = null),

        // ② 痕迹——852 卡的 mark 口径：疤/痣/斑 取 mark.skin；纹身 mark.tattoo=NONE，只许 absent
        present(
            RecGroup.TRACE, "trace.mark", "surfaceMarks", "痕迹",
            "CastingRefs.kt:143（852 mark.skin）",
            words = { CastingRefs.field("mark.skin").words() },
        ),
        missing(
            RecGroup.TRACE, "trace.tattoo", "tattoo", "纹身",
            "CastingRefs.kt:146（852 mark.tattoo·RefSource.NONE）",
            "仓内无既有闭集（852 mark.tattoo=NONE；816 无档）",
        ),

        // ③ 声音——820 §一①／②／⑥ 与 1015 声线卡仓内未落码
        missing(
            RecGroup.VOICE, "voice.pitch", "pitch", "音高",
            "CardSheetFields.kt:188（820 §一①；1015 pitchTier）",
            "规格未落码（820 §一①／1015 pitchTier 未落码）",
        ),
        missing(
            RecGroup.VOICE, "voice.timbre", "timbre", "音色",
            "CardSheetFields.kt:189（820 §一②）",
            "规格未落码（820 §一② 未落码）",
        ),
        missing(
            RecGroup.VOICE, "voice.speechRate", "speechRate", "语速",
            "CardSheetFields.kt:190（820 §一⑥）",
            "规格未落码（820 §一⑥ 未落码）",
        ),

        // ④ 小动作——940 §二①：该人物自己的习惯库，禁通用模板，仓内未落码
        missing(
            RecGroup.GESTURE, "habit.gestures", "gestures", "习惯动作",
            "SheetConsumerTable.kt:201（940 §二①；1212 §三 9 项候选库）",
            "规格未落码（940 每卡 2–4 项未落码）",
        ),
    )

    /** 摘要的分行：第一行看得见，第二行听得出／看得出来（1212 §五 样例同形状）。 */
    private val LINES: List<List<RecGroup>> = listOf(
        listOf(RecGroup.FACE, RecGroup.TRACE),
        listOf(RecGroup.VOICE, RecGroup.GESTURE),
    )

    init {
        require(ALL.map { it.id }.toSet().size == ALL.size) { "辨识条目 id 重复" }
        RecGroup.entries.forEach { group ->
            require(ALL.any { it.group == group }) { "缺组 ${group.cn}" }
        }
        ALL.forEach { entry ->
            require(SheetFields.known(entry.fieldId)) { "条目 ${entry.id} 的字段不在十类表：${entry.fieldId}" }
            val field = SheetFields.field(entry.fieldId)
            require(field.group == entry.group.sheetGroup) {
                "条目 ${entry.id} 的字段 ${entry.fieldId} 属 ${field.group.key}，与「${entry.group.cn}」不符"
            }
            require(entry.absent != field.hasClosedSet) {
                "条目 ${entry.id} 的落码状态与字段 ${entry.fieldId} 的闭集不符（有闭集≠未落码，反之亦然）"
            }
        }
        // 1197 M1：同一事实只许一个载体。痕迹的取词走 852 的 mark.skin，
        // 必须与 1207 的 surfaceMarks 逐字相同——两处一旦漂移，这里当场装不上。
        val marks = ALL.first { it.id == "trace.mark" }
        require(marks.words == SheetFields.field("surfaceMarks").words()) {
            "痕迹词表与 1207 surfaceMarks 不一致（同一事实两个载体）：${marks.words}"
        }
    }

    /** 一张卡的辨识读法。四组齐、摘要 ≤2 行；空白卡得到空摘要（不出行，不编默认值）。 */
    fun of(sheet: CharacterSheet): Recognition {
        val groups = LinkedHashMap<RecGroup, List<RecSlot>>()
        RecGroup.entries.forEach { group -> groups[group] = slotsOf(group, sheet) }
        return Recognition(groups, linesOf(groups))
    }

    private fun slotsOf(group: RecGroup, sheet: CharacterSheet): List<RecSlot> {
        val cls = sheet.of(group.sheetGroup)
        return ALL.filter { it.group == group }.map { entry -> slotOf(entry, cls) }
    }

    private fun slotOf(entry: RecEntry, cls: SheetClass): RecSlot {
        if (entry.absent) return RecSlot(entry, RecState.ABSENT, emptyList(), entry.absentReason.orEmpty())
        // 整类 absent 或该格没填 ⇒ 默认值：不进摘要，也不补一个「普通脸」。
        val raw = if (cls.state == SheetClassState.SET) cls.of(entry.fieldId).filter { it.isNotBlank() } else emptyList()
        val kept = raw.filterNot { entry.isNormal(it) }
        return when {
            raw.isEmpty() -> RecSlot(entry, RecState.ABSENT, emptyList(), "卡未填（默认值，不出摘要）")
            kept.isEmpty() -> RecSlot(entry, RecState.NORMAL, emptyList(), "常态档（普通脸／正常声＝默认值，不出摘要）")
            else -> RecSlot(entry, RecState.SET, kept, "已填")
        }
    }

    private fun linesOf(groups: Map<RecGroup, List<RecSlot>>): List<String> =
        LINES.mapNotNull { lineGroups ->
            val parts = lineGroups.flatMap { group -> pick(groups.getValue(group)) }
            if (parts.isEmpty()) null else "$REC_LINE_HEAD ${parts.joinToString("｜")}"
        }

    private fun pick(slots: List<RecSlot>): List<String> =
        slots.asSequence()
            .filter { it.state == RecState.SET }
            .take(REC_PICK_PER_GROUP)
            .map { "${it.entry.cn}=${it.values.joinToString("、")}" }
            .toList()
}

/**
 * 摘要与四组表的判据（纯函数，可单独喂坏例子）。
 *
 * 四个 code 对应本单四条夹具：F1 新造档名、F2 摘要超 2 行、F3 常态档进摘要、F4 未落码编值。
 * 判据只读 [Recognizable.ALL] 的**元数据**，不复用渲染结果——渲染坏了它照样能咬住。
 */
internal object RecognitionRules {

    const val CODE_INVENTED = "REC-F1-INVENTED"
    const val CODE_TOO_MANY_LINES = "REC-F2-TOO-MANY-LINES"
    const val CODE_NORMAL_TIER = "REC-F3-NORMAL-TIER"
    const val CODE_ABSENT_VALUE = "REC-F4-ABSENT-VALUE"

    /** 1212 §〇 继承 B：中／平／适中 这类中间档＝常态。这里只收四组真正用到的常态词——**1334 起为空集**
     *  （747 五官三行闭集内无常态词；再登记一个闭集外的词，[RecEntry] 的 init 当场红）。 */
    val NORMAL_WORDS: Set<String> = Recognizable.ALL.flatMap { it.normalWords }.toSet()

    private val ABSENT_CN: Set<String> = Recognizable.ALL.filter { it.absent }.map { it.cn }.toSet()

    /** 四组表：档名必须来自上游既有表（F1）；未落码的条目一个字都不许有（F4）。 */
    fun validateEntries(entries: List<RecEntry>, upstream: (RecEntry) -> List<String>): List<SheetFinding> {
        val out = mutableListOf<SheetFinding>()
        entries.forEach { entry ->
            if (entry.absent) {
                if (entry.words.isNotEmpty()) {
                    out += red(CODE_ABSENT_VALUE, "未落码条目 ${entry.id} 编了值：${entry.words}")
                }
            } else {
                val source = upstream(entry)
                if (source.isEmpty()) {
                    out += red(CODE_INVENTED, "条目 ${entry.id} 的上游表为空，等于没引用")
                }
                val invented = entry.words.filterNot { it in source }
                if (invented.isNotEmpty()) {
                    out += red(CODE_INVENTED, "条目 ${entry.id} 出现既有表没有的档名：$invented")
                }
            }
        }
        return out
    }

    /** 摘要行：≤2 行（F2）；不许常态档（F3）；未落码的组不许出现（F4）。 */
    fun validateLines(lines: List<String>): List<SheetFinding> {
        val out = mutableListOf<SheetFinding>()
        if (lines.size > REC_MAX_LINES) {
            out += red(CODE_TOO_MANY_LINES, "摘要 ${lines.size} 行，上限 $REC_MAX_LINES")
        }
        lines.forEach { line ->
            partsOf(line).forEach { (cn, values) ->
                if (cn in ABSENT_CN) out += red(CODE_ABSENT_VALUE, "摘要出现未落码组「$cn」：$line")
                values.filter { it in NORMAL_WORDS }.forEach { value ->
                    out += red(CODE_NORMAL_TIER, "摘要出现常态档「$value」：$line")
                }
            }
        }
        return out
    }

    private fun partsOf(line: String): List<Pair<String, List<String>>> {
        val body = line.removePrefix(REC_LINE_HEAD).trim()
        if (body.isEmpty()) return emptyList()
        return body.split("｜").map { part ->
            val cn = part.substringBefore("=").trim()
            val values = part.substringAfter("=", "").split("、").map { it.trim() }.filter { it.isNotEmpty() }
            cn to values
        }
    }

    private fun red(code: String, why: String) = SheetFinding(SheetVerdict.RED, code, why)
}

// ── 1336 卡格式迁移链 ────────────────────────────────────────────────
// 并入本文件（不新开第 6 个源文件）：1207／1215／1267／1334 的「cardsheet 恰 5 个」
// 历史闸不许因本批改口；迁移段仍与读/判据分节，R2 的纯函数面单独可扫。

/** 顶层版本键：v3 起每张卡都必须带它。 */
internal const val SHEET_VERSION_KEY: String = "version"

/** 当前卡格式版本。加一版必须同时登记一条单步迁移，否则链式驱动明确拒绝。 */
internal const val SHEET_FORMAT_VERSION: Int = 3

/** 最早的卡没有 version 键——缺键按这一版读，不是「尽力猜」。 */
internal const val SHEET_LEGACY_VERSION: Int = 1

/** 单步 id：写进 meta.migratedFrom，迁移过一次就留一次痕。 */
internal const val STEP_V1_V2: String = "v1→v2"
internal const val STEP_V2_V3: String = "v2→v3"

/** 一次单步迁移的读数：从哪版到哪版、动了哪个字段、动前动后各是什么。 */
internal data class SheetStepReading(
    val step: String,
    val from: Int,
    val to: Int,
    val field: String,
    val before: String,
    val after: String,
) {
    fun line(): String = "$step：$field $before→$after"
}

/** 单步迁移结果：成功给新 JSON＋读数；失败给 code，不抛异常。 */
internal sealed interface SheetStepOutcome {
    data class Ok(val json: JSONObject, val reading: SheetStepReading) : SheetStepOutcome

    data class Failed(val code: String, val why: String) : SheetStepOutcome
}

/** 链式驱动结果：已是最新／迁移成功（带逐步读数）／明确拒绝。 */
internal sealed interface SheetMigration {
    data class Current(val version: Int, val json: JSONObject) : SheetMigration

    data class Migrated(
        val fromVersion: Int,
        val toVersion: Int,
        val json: JSONObject,
        val steps: List<SheetStepReading>,
    ) : SheetMigration

    /** 未知版本、未来版本、缺登记步骤——一律拒绝，**不许尽力解析**。 */
    data class Rejected(val code: String, val why: String) : SheetMigration
}

/**
 * 迁移预览（读路径唯一产物）。**不落盘**：只带内存里的新 JSON 与逐步读数，
 * 调用方要保留旧卡就什么都不做；要落盘必须另走 CardSheetSave（用户确认）。
 */
internal data class SheetMigrationPreview(
    val fromVersion: Int,
    val toVersion: Int,
    val steps: List<SheetStepReading>,
    val lineage: List<String>,
    val text: String,
) {
    val changed: Boolean get() = steps.isNotEmpty()

    fun lines(): List<String> = steps.map { it.line() }
}

internal object CardSheetMigration {

    const val CODE_FUTURE_VERSION = "MIG-FUTURE-VERSION"
    const val CODE_UNKNOWN_VERSION = "MIG-UNKNOWN-VERSION"
    const val CODE_NO_STEP = "MIG-NO-STEP"
    const val CODE_STEP_FAILED = "MIG-STEP-FAILED"

    /**
     * 链式驱动：读版本 → 逐级跑单步 → 到当前版本。
     *
     * 拒绝面（R5）：非整数／≤0／读不出的版本都算未知；大于当前版本算未来版本；
     * 中间缺登记步骤也算拒绝。**没有一条「按当前格式硬解」的兜底分支。**
     */
    fun migrate(source: JSONObject): SheetMigration {
        val version = explicitVersion(source)
            ?: return SheetMigration.Rejected(
                CODE_UNKNOWN_VERSION,
                "version 须为整数，实为「${source.opt(SHEET_VERSION_KEY)}」——不认识就不解析",
            )
        if (version > SHEET_FORMAT_VERSION) {
            return SheetMigration.Rejected(
                CODE_FUTURE_VERSION,
                "版本 v$version 高于当前 v$SHEET_FORMAT_VERSION——未来格式拒绝解析，不拿旧读法硬套",
            )
        }
        if (version < 1) {
            return SheetMigration.Rejected(CODE_UNKNOWN_VERSION, "版本须 ≥1，实为 v$version")
        }
        if (version == SHEET_FORMAT_VERSION) {
            return SheetMigration.Current(version, source)
        }

        var doc: JSONObject = source
        val steps = mutableListOf<SheetStepReading>()
        var cursor = version
        while (cursor < SHEET_FORMAT_VERSION) {
            val outcome = when (cursor) {
                1 -> stepV1ToV2(doc)
                2 -> stepV2ToV3(doc)
                else -> return SheetMigration.Rejected(
                    CODE_NO_STEP,
                    "版本 v$cursor 没有登记单步迁移，链在第 $cursor 级断了",
                )
            }
            when (outcome) {
                is SheetStepOutcome.Failed ->
                    return SheetMigration.Rejected(outcome.code, outcome.why)
                is SheetStepOutcome.Ok -> {
                    doc = outcome.json
                    steps += outcome.reading
                }
            }
            cursor += 1
        }
        return SheetMigration.Migrated(version, SHEET_FORMAT_VERSION, doc, steps)
    }

    /** v1（1207 十类）→ v2（1260 区色）。纯函数：不读盘、不写盘、不抛。 */
    internal fun stepV1ToV2(source: JSONObject): SheetStepOutcome =
        guarded(STEP_V1_V2, 1, 2, "skinSurface.zoneColors", source) { doc ->
            val skin = doc.optJSONObject(SheetGroup.SKIN_SURFACE.key)
            val before = zoneColorsState(skin)
            val after = when {
                skin == null -> "skinSurface 缺席（不补类）"
                skin.optString("state", "") != SheetClassState.SET.key -> "非 SET（不补空表）"
                skin.has(ZONE_COLORS_KEY) -> zoneColorsState(skin)
                else -> {
                    // 只补一个空表：不写任何 hex／source／asOf，660 仍按「缺色值」拒。
                    skin.put(ZONE_COLORS_KEY, JSONObject())
                    "{}（补空表，零默认色）"
                }
            }
            appendLineage(doc, STEP_V1_V2)
            before to after
        }

    /** v2（1260 区色）→ v3（本批版本字段）。纯函数：不读盘、不写盘、不抛。 */
    internal fun stepV2ToV3(source: JSONObject): SheetStepOutcome =
        guarded(STEP_V2_V3, 2, 3, SHEET_VERSION_KEY, source) { doc ->
            val before = if (doc.has(SHEET_VERSION_KEY)) "「${doc.opt(SHEET_VERSION_KEY)}」" else "缺"
            doc.put(SHEET_VERSION_KEY, SHEET_FORMAT_VERSION)
            appendLineage(doc, STEP_V2_V3)
            before to SHEET_FORMAT_VERSION.toString()
        }

    /** 卡上声明的版本；缺键＝v1（1207 卡从来没有这个键）。读不出整数给 null，由调用方拒绝。 */
    internal fun explicitVersion(source: JSONObject): Int? {
        if (!source.has(SHEET_VERSION_KEY)) return SHEET_LEGACY_VERSION
        return when (val raw = source.opt(SHEET_VERSION_KEY)) {
            is Int -> raw
            is Long -> if (raw in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) raw.toInt() else null
            else -> null
        }
    }

    /** 迁移线（meta.migratedFrom）读回。 */
    internal fun lineageOf(doc: JSONObject): List<String> {
        val meta = doc.optJSONObject("meta") ?: return emptyList()
        val arr = meta.optJSONArray(MIGRATED_FROM_KEY) ?: return emptyList()
        return (0 until arr.length()).map { arr.get(it).toString() }
    }

    private const val ZONE_COLORS_KEY = "zoneColors"
    private const val MIGRATED_FROM_KEY = "migratedFrom"

    /**
     * 单步外壳：先深拷贝（不碰调用方的 JSON），再跑变换；任何异常都收成 Failed——
     * 单步迁移对外的承诺是「不抛」，不是「只在好数据上不抛」。
     */
    private inline fun guarded(
        step: String,
        from: Int,
        to: Int,
        field: String,
        source: JSONObject,
        transform: (JSONObject) -> Pair<String, String>,
    ): SheetStepOutcome = try {
        val doc = JSONObject(source.toString())
        val (before, after) = transform(doc)
        SheetStepOutcome.Ok(doc, SheetStepReading(step, from, to, field, before, after))
    } catch (e: Exception) {
        SheetStepOutcome.Failed(CODE_STEP_FAILED, "$step 失败：${e.message}")
    }

    private fun zoneColorsState(skin: JSONObject?): String = when {
        skin == null -> "skinSurface 缺席"
        !skin.has(ZONE_COLORS_KEY) -> "缺"
        skin.opt(ZONE_COLORS_KEY) is JSONObject -> "{}"
        else -> "原样（非对象，留给读判据报红）"
    }

    /** 记一次迁移痕：migratedFrom 已有同一步就不再重复（幂等）。 */
    private fun appendLineage(doc: JSONObject, step: String) {
        val meta = doc.optJSONObject("meta") ?: return
        val existing = meta.optJSONArray(MIGRATED_FROM_KEY)
        val next = JSONArray()
        if (existing != null) {
            for (i in 0 until existing.length()) next.put(existing.get(i))
        }
        val already = (0 until next.length()).any { next.get(it).toString() == step }
        if (!already) next.put(step)
        meta.put(MIGRATED_FROM_KEY, next)
    }
}
