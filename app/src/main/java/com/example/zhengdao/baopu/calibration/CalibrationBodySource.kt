// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十四批 · 校准装配①（BodyStateProvider 的真身）：660 设定 → 660 BodyState。
//
// 三条纪律：
//   ① 只吃"人读可改"的设定文件 `<工作区>/抱朴记忆/校准/身体.json` ＋ 660 口径表（docs/facts），
//      一个身材数字都不在本文件发明；
//   ② 设定缺项 / 缺 source+asOf / 口径表缺失 / 660 可行域拒收 ⇒ 一律 null，
//      由上层出「未设定」——**不许回落默认身材**（判据②）；
//   ③ 只做 JSON 结构解析（JSONObject），不写检索、不打分、不进任何闸（判据⑤）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.state.axis.AxisLevels
import com.example.zhengdao.baopu.state.axis.AxisTier
import com.example.zhengdao.baopu.state.bodyparts.CurveTier
import com.example.zhengdao.baopu.state.bodyparts.Girth
import com.example.zhengdao.baopu.state.bodyparts.GlansShapeTier
import com.example.zhengdao.baopu.state.bodyparts.LengthTier
import com.example.zhengdao.baopu.state.bodyparts.PhaseTier
import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.SkinTier
import com.example.zhengdao.baopu.state.cardsheet.CardSheetLoad
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.BodyModel
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.HumanBodySpec
import com.example.zhengdao.baopu.state.form.Origin
import com.example.zhengdao.baopu.state.form.Override
import com.example.zhengdao.baopu.state.form.SkinSpec
import com.example.zhengdao.baopu.state.form.Sourced
import com.example.zhengdao.baopu.state.form.ZoneColor
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import org.json.JSONObject

/** 一次读到的 660 设定：规格本体 + 这份设定是谁填的（敏感层条目要引它做来源）。 */
internal data class BodySetting(
    val spec: HumanBodySpec,
    val source: String,
    val asOf: String,
    /** 1121 · 下体七档；null＝这份设定没写这一段（⇒ 不出 `[下体形状]` 块，不补默认档）。 */
    val genital: GenitalTierSetting? = null,
    /**
     * 1269 · 卡上三轴的只读投影（1 起档序）；null＝这份设定不是卡、或卡上三格都没写。
     *
     * 只有 `muscle` 同时进了 660：它被写进 [HumanBodySpec.muscleGrade]（本类只存记录，
     * 由 [CalibrationBodySource.settingFromCard] 送）。`frame`／`fat` **不进 660**：
     * 660 没有骨架档入参，体脂走连续量 `bodyFatPct`（1261 的源侧限制）⇒ 这里只留档序与档名，
     * 不许反填 660 任何字段。
     */
    val axis: AxisLevels? = null,
)

/**
 * 第一千一百二十一批 · 身体设定里的下体七档：**只存档序，不存档名**。
 *
 * 档名（「中」「锥顶」…）是作者在 `身体.json` 里写的东西，进门前就被译成档序，出门后才能与
 * 867 的枚举一一对上。为什么不在字段里留档名：同一档名在 867 的七张表里各归各轴
 * （「中」是长短、「中等」是粗细），留成字符串就得在消费侧再认一次轴，等于把「哪个字属于哪轴」
 * 抄成第二份真相。七档的具体出处（source／asOf）跟着这一组走，不借文件级那一份
 * ——借了就是把旧日期的身子写成今天的。
 */
internal data class GenitalTierSetting(
    val length: Int,
    val girth: Int,
    val curve: Int,
    val glans: Int,
    val skin: Int,
    val puberty: Int,
    val phase: Int,
    val source: String,
    val asOf: String,
)

/** 660 身体设定的读入口。纯取数：不缓存、不渲染、不判定。 */
internal object CalibrationBodySource {

    /** 设定文件落点（157「根里没有裸文件」：放在抱朴记忆/校准 下面）。 */
    const val REL_SPEC = "抱朴记忆/校准/身体.json"

    /** 660 口径表根：BodyModel.load 的 repoRoot 判据是这张表在不在。 */
    private const val FACTS_PROBE = "docs/facts/anatomy-zones.json"

    const val MUSCLE_MIN = 1
    const val MUSCLE_MAX = 5

    private const val F_HEIGHT = "heightCm"
    private const val F_WEIGHT = "weightKg"
    private const val F_FAT = "bodyFatPct"
    private const val F_MUSCLE = "muscleGrade"
    private const val F_SHOULDER = "shoulderRatio"
    private const val F_SKIN = "skin"
    private const val F_ZONE_COLORS = "zoneColors"
    private const val F_HEX = "hex"
    private const val F_ELASTICITY = "elasticityGrade"
    private const val F_HAIR = "hairGrade"
    private const val F_SOURCE = "source"
    private const val F_AS_OF = "asOf"
    private const val F_VALUE = "value"

    /** 1121 · 下体七档那一段：`genitalTiers` 下面七个轴名 + 这一组的出处。 */
    private const val F_GENITAL = "genitalTiers"
    private const val F_GLENGTH = "length"
    private const val F_GGIRTH = "girth"
    private const val F_GCURVE = "curve"
    private const val F_GGLANS = "glans"
    private const val F_GSKIN = "skin"
    private const val F_GPUBERTY = "puberty"
    private const val F_GPHASE = "phase"

    /** 档序单位（进 [Sourced.unit]）：让人一眼看出这不是毫米、不是比例。 */
    const val TIER_UNIT = "档"

    /**
     * 七张「档名→档序」表，**全部由 867 自己的枚举现取**（`entries`），本层一个档名都不写死。
     * 作者写错一个字（「中等」写到长短轴）就查不到 ⇒ 整段不收，而不是猜成最近那一档。
     */
    private val LENGTH_TIERS = LengthTier.entries.associate { it.label to it.level }
    private val GIRTH_TIERS = Girth.entries.associate { it.label to it.level }
    private val CURVE_TIERS = CurveTier.entries.associate { it.label to it.level }
    private val GLANS_TIERS = GlansShapeTier.entries.associate { it.label to it.level }
    private val SKIN_TIERS = SkinTier.entries.associate { it.label to it.level }
    private val PUBERTY_TIERS = PubertyTier.entries.associate { it.label to it.order }
    private val PHASE_TIERS = PhaseTier.entries.associate { it.label to it.level }

    /** 设定文件：不存在 ⇒ null。 */
    fun specFile(root: File?): File? = root?.let { File(it, REL_SPEC) }?.takeIf { it.isFile }

    /** 口径表根：缺 669 表 ⇒ null（半套口径表比没有更危险，宁可不装配）。 */
    fun factsRoot(root: File?): File? = root?.takeIf { File(it, FACTS_PROBE).isFile }

    /** 现读设定文件；读不动/解析不出 ⇒ null。 */
    fun readSetting(root: File?): BodySetting? {
        val file = specFile(root) ?: return null
        val text = runCatching { file.readText() }.getOrNull() ?: return null
        return parseSetting(text)
    }

    /**
     * 解析 660 输入。硬门槛：身高/体重/体脂三项为正有限数，且 source、asOf 都在——
     * 缺任一项即 null（不许拿"平均值"补一个身材出来）。肌肉档越界只丢这一项。
     */
    fun parseSetting(json: String): BodySetting? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val height = o.optDouble(F_HEIGHT)
        val weight = o.optDouble(F_WEIGHT)
        val fat = o.optDouble(F_FAT)
        val source = o.optString(F_SOURCE).trim()
        val asOf = o.optString(F_AS_OF).trim()
        if (!(height.isPositive() && weight.isPositive() && fat.isPositive())) return null
        if (source.isEmpty() || asOf.isEmpty()) return null
        val muscle = if (o.has(F_MUSCLE)) o.optInt(F_MUSCLE).takeIf { it in MUSCLE_MIN..MUSCLE_MAX } else null
        val spec = runCatching {
            HumanBodySpec(
                heightCm = height, weightKg = weight, bodyFatPct = fat, muscleGrade = muscle,
                shoulderRatio = ratioOverride(o), skin = skin(o),
            )
        }.getOrNull() ?: return null
        return BodySetting(spec, source, asOf, genital(o))
    }

    /**
     * 1121 · 下体七档：**全收或全不收**。
     *
     * 三档行为写清：
     * · 没有 `genitalTiers` 这一段 ⇒ null（这份设定没写这七档，不是"写错了"）；
     * · 七轴有一轴缺、或档名不在 867 的表里、或这一组缺 source／asOf ⇒ **整段 null**
     *   （867 的块七字段全必填；凑六档等于替人认领一具身子）；
     * · 七轴齐且出处齐 ⇒ 七个档序 + 这一组的出处。
     *
     * 为什么不给缺的那一轴补「中性档」：920 的中性档是「不额外声称偏离」，不是"没有"。
     * 用它补一个没写过的轴，等于把「没说过」写成「说过是中等」——939／867 同一条禁令。
     */
    private fun genital(o: JSONObject): GenitalTierSetting? {
        val node = o.optJSONObject(F_GENITAL) ?: return null
        val source = node.optString(F_SOURCE).trim()
        val asOf = node.optString(F_AS_OF).trim()
        if (source.isEmpty() || asOf.isEmpty()) return null
        val length = tierOf(node, F_GLENGTH, LENGTH_TIERS) ?: return null
        val girth = tierOf(node, F_GGIRTH, GIRTH_TIERS) ?: return null
        val curve = tierOf(node, F_GCURVE, CURVE_TIERS) ?: return null
        val glans = tierOf(node, F_GGLANS, GLANS_TIERS) ?: return null
        val skin = tierOf(node, F_GSKIN, SKIN_TIERS) ?: return null
        val puberty = tierOf(node, F_GPUBERTY, PUBERTY_TIERS) ?: return null
        val phase = tierOf(node, F_GPHASE, PHASE_TIERS) ?: return null
        return GenitalTierSetting(length, girth, curve, glans, skin, puberty, phase, source, asOf)
    }

    /** 单个轴的档名 → 档序；没写、不在表里、写成数字 ⇒ null（**不夹紧、不猜最近档**）。 */
    private fun tierOf(node: JSONObject, key: String, table: Map<String, Int>): Int? {
        val name = node.optString(key).trim()
        if (name.isEmpty()) return null
        return table[name]
    }

    /**
     * 皮肤：弹性档/体毛档原样透传；分区色值只吃设定文件里"作者填的那一份"。
     *
     * 660 的 SpecGuard 要求 669 词表里每一区都带 source+asOf 的色值，缺任何一区就整份拒收
     * （`IllegalArgumentException: 缺色值的区…`）。本函数**不给任何区补色**——缺色的条目直接丢掉，
     * 丢到不齐 ⇒ 660 拒收 ⇒ 上层出「未设定」（判据②：宁可没有，不许编一个身材出来）。
     */
    private fun skin(o: JSONObject): SkinSpec {
        val node = o.optJSONObject(F_SKIN) ?: return SkinSpec()
        val elastic = if (node.has(F_ELASTICITY)) node.optInt(F_ELASTICITY) else null
        val hair = if (node.has(F_HAIR)) node.optInt(F_HAIR) else null
        return SkinSpec(elasticityGrade = elastic, hairGrade = hair, zoneColors = zoneColors(node))
    }

    /** 单区色值：hex 与 source、asOf 三者齐了才收，缺任一项即丢这一区（不补默认色）。 */
    private fun zoneColors(node: JSONObject): Map<String, ZoneColor> {
        val table = node.optJSONObject(F_ZONE_COLORS) ?: return emptyMap()
        val out = LinkedHashMap<String, ZoneColor>()
        for (zone in table.keys()) {
            val cell = table.optJSONObject(zone) ?: continue
            val hex = cell.optString(F_HEX).trim()
            val src = cell.optString(F_SOURCE).trim()
            val stamp = cell.optString(F_AS_OF).trim()
            if (hex.isEmpty() || src.isEmpty() || stamp.isEmpty()) continue
            runCatching { out[zone] = ZoneColor(hex, src, stamp) }
        }
        return out
    }

    /** 肩峰比覆盖：必须自带 source+asOf（660 Override 的门槛），缺则不带覆盖。 */
    private fun ratioOverride(o: JSONObject): Override? {
        val node = o.optJSONObject(F_SHOULDER) ?: return null
        val value = node.optDouble(F_VALUE)
        val src = node.optString(F_SOURCE).trim()
        val asOf = node.optString(F_AS_OF).trim()
        if (!(value.isPositive() && src.isNotEmpty() && asOf.isNotEmpty())) return null
        return runCatching { Override(value, src, asOf) }.getOrNull()
    }

    /**
     * 真装配：设定与口径表都在 ⇒ 660 BodyState；660 拒收（超可行域）⇒ null。
     *
     * 1121：下体七档在这里挂上去（经 `copy` 注入，与 723 的变体层同一手法）——
     * 660 的几何推算一个字不动，七档只是**附加字段**。设定里没这一段 ⇒ 七个字段保持 null
     * ⇒ 下游 `[下体形状]` 一条都不出（与没有本单逐字节一致）。
     */
    fun loadState(root: File?): BodyState? {
        val setting = readSetting(root) ?: return null
        val facts = factsRoot(root) ?: return null
        val state = runCatching { BodyModel.load(setting.spec, facts) }.getOrNull() ?: return null
        return state.withGenitalTiers(setting.genital)
    }

    /**
     * 七档上身的唯一位置：一组出处覆盖七轴（不是七份出处——同一份设定、同一天写的）。
     * 档序以 [Sourced.value] 装，单位写「档」；`origin` 记「实测」——作者写下的档就是这一份
     * 身子的实测口径（与 [ratioOverride] 给 `Origin.MEASURED` 同一条规矩）。
     */
    private fun BodyState.withGenitalTiers(g: GenitalTierSetting?): BodyState {
        if (g == null) return this
        fun tier(level: Int): Sourced =
            Sourced(level.toDouble(), TIER_UNIT, Origin.MEASURED, g.source, g.asOf)
        return copy(
            genitalLengthTier = tier(g.length),
            genitalGirthTier = tier(g.girth),
            genitalCurveTier = tier(g.curve),
            genitalGlansShapeTier = tier(g.glans),
            genitalSkinTier = tier(g.skin),
            genitalPubertyTier = tier(g.puberty),
            genitalPhaseTier = tier(g.phase),
        )
    }

    /** 降级原因（只给治理只读看，不进注入文本）：说清缺哪一环，不编数。 */
    fun degradeReason(root: File?): String = when {
        specFile(root) == null -> "无 660 设定文件"
        readSetting(root) == null -> "设定缺项或缺来源"
        factsRoot(root) == null -> "缺 docs/facts 口径表"
        loadState(root) == null -> "660 可行域拒收"
        else -> ""
    }

    private fun Double.isPositive(): Boolean = isFinite() && this > 0.0

    // ── 1200 第二步 · 卡优先（1207 CardSheetLoad），旧文件只作显式兼容回落 ─────
    //
    // 三态口径（照 1207 的接口，不猜）：
    //   Loaded  ⇒ 只用卡；卡缺身材数值 ⇒ CARD_INCOMPLETE（卡存在但还没填，不回退）
    //   Missing ⇒ 兼容回落：先看作品域的角色身体文件，再看未归作品 校准/身体.json；
    //             回落一律把 source 标成 legacy，读数里看得见，禁静默。
    //   Invalid ⇒ 卡坏了，不回退；findings 的 code 原样带进 feed，读数里点名坏在哪条。
    // 每次调用都现读（loadSheet 本身只读不缓存）；本层不持任何缓存。
    //
    // 1250 返修：读卡的**唯一转发口**下沉为同文件的 [CardSheetPort]。1207 的 R5 在 1200 已放宽成
    // 「生产唯一一处」，那条管的是**调用点**、与谁建了新包无关 ⇒ 1250 新包若要读卡，只能走这个口，
    // 不许自己再调 loadSheet（否则 17656 例全量里的 CardSheetSourceAssertTest > R5 当场红）。

    /** 这一具身子这轮从哪来。 */
    internal enum class BodyOrigin { CARD, LEGACY, NONE, CARD_INCOMPLETE, CARD_INVALID }

    /** 一次取数的完整结果：来源＋设定＋660 状态＋坏卡 code。 */
    internal data class BodyFeed(
        val origin: BodyOrigin,
        val rel: String? = null,
        val setting: BodySetting? = null,
        val state: BodyState? = null,
        val codes: List<String> = emptyList(),
    ) {
        /** 读数里可直接打出来的一格：卡／legacy／坏卡 code。 */
        val sourceTag: String
            get() = when (origin) {
                BodyOrigin.CARD -> "card"
                BodyOrigin.LEGACY -> "legacy"
                BodyOrigin.CARD_INVALID -> "invalid"
                BodyOrigin.CARD_INCOMPLETE -> "card-incomplete"
                BodyOrigin.NONE -> "none"
            }
    }

    /**
     * 取数唯一入口。work/roleId 为空 ⇒ 未归作品旧路径（与第一版口径一致）；
     * 有作品上下文 ⇒ 先 [CardSheetPort.load]，按三态处理。
     */
    fun feed(root: File?, work: String?, roleId: String?): BodyFeed {
        if (root == null) return BodyFeed(BodyOrigin.NONE)
        if (work.isNullOrBlank() || roleId.isNullOrBlank()) return legacyFeed(root, null, null)
        val result = runCatching { CardSheetPort.load(root, work, roleId) }.getOrElse {
            return BodyFeed(BodyOrigin.CARD_INVALID, codes = listOf(CardSheetLoad.CODE_UNREADABLE))
        }
        return when (result) {
            is SheetLoadResult.Loaded -> {
                val setting = settingFromCard(result.sheet)
                if (setting == null) {
                    BodyFeed(BodyOrigin.CARD_INCOMPLETE, rel = result.rel)
                } else {
                    BodyFeed(BodyOrigin.CARD, result.rel, setting, stateOf(root, setting))
                }
            }
            is SheetLoadResult.Missing -> legacyFeed(root, work, roleId)
            is SheetLoadResult.Invalid -> BodyFeed(
                BodyOrigin.CARD_INVALID,
                rel = result.rel,
                codes = result.reds.map { it.code }.distinct(),
            )
        }
    }

    /** 兼容回落：作品域角色身体 → 未归作品旧文件；两者都标 legacy，绝不冒充卡。 */
    private fun legacyFeed(root: File?, work: String?, roleId: String?): BodyFeed {
        val scoped = if (work != null && roleId != null) WorkScopeStore.bodyFile(root, work, roleId) else null
        val file = scoped ?: specFile(root) ?: return BodyFeed(BodyOrigin.NONE)
        val text = runCatching { file.readText() }.getOrNull() ?: return BodyFeed(BodyOrigin.NONE)
        val parsed = parseSetting(text) ?: return BodyFeed(BodyOrigin.NONE, rel = file.path)
        // source 只写 legacy：读数是哪条路来的，必须一眼看见（F6 的反面）。
        val setting = parsed.copy(source = "legacy")
        return BodyFeed(BodyOrigin.LEGACY, file.path, setting, stateOf(root, setting))
    }

    /** 卡 → 660 设定。卡里没有的（弹性/体毛档）不猜、不补默认。 */
    private fun settingFromCard(sheet: CharacterSheet): BodySetting? {
        val body = sheet.body
        val height = body.of("heightCm").firstOrNull()?.toDoubleOrNull()
        val weight = body.of("weightKg").firstOrNull()?.toDoubleOrNull()
        val fat = body.of("bodyFatPct").firstOrNull()?.toDoubleOrNull()
        if (height == null || weight == null || fat == null) return null
        if (!(height.isPositive() && weight.isPositive() && fat.isPositive())) return null
        val asOf = sheet.meta.asOf?.takeIf { it.isNotBlank() } ?: AS_OF_UNRECORDED
        val source = "card:${sheet.meta.writer ?: WRITER_UNRECORDED}"
        val shoulder = body.of("shoulderRatio").firstOrNull()?.toDoubleOrNull()
            ?.takeIf { it.isPositive() }
            ?.let { runCatching { Override(it, source, asOf) }.getOrNull() }
        // 1269 · 三轴（骨架／肌肉／体脂）从这里第一次有人读：
        //   档名 → 档序走唯一映射口 [AxisTier]（全仓只此一处换算，档名仍只有 747 那份）。
        //   肌肉是**唯一**有 660 数字口径的轴（HumanBodySpec.muscleGrade 1–5）⇒ 直送；
        //   骨架（660 无口径）与体脂（660 收连续量 bodyFatPct）只作卡侧投影，不反填 660。
        // 三轴在卡上是**封闭档类**（bodyClosure），不在数值类 body 里——取错类就永远读不到。
        val closure = sheet.bodyClosure
        val axis = AxisTier.levelsOf(
            frame = closure.of("frame").firstOrNull(),
            muscle = closure.of("muscle").firstOrNull(),
            fat = closure.of("fat").firstOrNull(),
        )
        val spec = HumanBodySpec(
            heightCm = height!!, weightKg = weight!!, bodyFatPct = fat!!,
            // 肌肉档只来自 `muscle` 一格；卡上没写就 null（不拿 frame／fat 的档序顶替）。
            muscleGrade = axis?.muscle,
            // 1260：分区色值原样搬进 SkinSpec（卡层已按 ZoneColor 校过 hex／source／asOf）。
            // 整组 absent ⇒ 空 map ⇒ 660 SpecGuard 判「缺色值」拒收 ⇒ 上层走「卡无肤色数据」的既有路径；
            // 缺一区/悬空键也由 SpecGuard 判——本层一个默认色都不补（判据②：宁可没有，不许编）。
            shoulderRatio = shoulder, skin = SkinSpec(zoneColors = sheet.skinSurface.zoneColors),
        )
        return BodySetting(spec, source, asOf, genitalFromCard(sheet, source, asOf), axis)
    }

    /** 七轴：全有才收（与 1121 同一条「全收或全不收」）；档名查不到 ⇒ 整段 null。 */
    private fun genitalFromCard(sheet: CharacterSheet, source: String, asOf: String): GenitalTierSetting? {
        val g = sheet.genital
        val labels = listOf("length", "girth", "curve", "glans", "skin", "puberty", "phase")
            .map { g.of(it).firstOrNull() }
        if (labels.any { it.isNullOrBlank() }) return null
        return runCatching {
            GenitalTierSetting(
                length = LENGTH_TIERS.getValue(labels[0]!!),
                girth = GIRTH_TIERS.getValue(labels[1]!!),
                curve = CURVE_TIERS.getValue(labels[2]!!),
                glans = GLANS_TIERS.getValue(labels[3]!!),
                skin = SKIN_TIERS.getValue(labels[4]!!),
                puberty = PUBERTY_TIERS.getValue(labels[5]!!),
                phase = PHASE_TIERS.getValue(labels[6]!!),
                source = source,
                asOf = asOf,
            )
        }.getOrNull()
    }

    /** 660 真装配：口径表共用；卡没有分区色值（整组 absent）或只填了一部分 ⇒ 660 拒（不补默认色）；13 区齐才装得上。 */
    private fun stateOf(root: File?, setting: BodySetting): BodyState? {
        val facts = factsRoot(root) ?: return null
        val state = runCatching { BodyModel.load(setting.spec, facts) }.getOrNull() ?: return null
        return state.withGenitalTiers(setting.genital)
    }

    /** 带作用域读设定：卡优先；卡 Missing 才回 legacy（source 已标）。 */
    fun readSetting(root: File?, work: String?, roleId: String?): BodySetting? =
        feed(root, work, roleId).setting

    /** 带作用域真装配：与 [feed] 同一次判定，读数不另走一套。 */
    fun loadState(root: File?, work: String?, roleId: String?): BodyState? =
        feed(root, work, roleId).state

    /**
     * 带作用域降级原因：坏卡把 code 原样带出，不吞。
     *
     * 1324：本函数自己取一次数——**这是它唯一的取数**。调用方若手上已经有一份 [BodyFeed]
     * （例如 UI 要的「状态＋原因」是同一次装配的两面），必须走 [degradeReason] 的单参版，
     * 不许为了问原因再取一遍（一次界面读数两次取数的病根就在这儿）。
     */
    fun degradeReason(root: File?, work: String?, roleId: String?): String =
        degradeReason(feed(root, work, roleId))

    /**
     * 1324 · 从**已经取到的那一份**读数推降级原因：纯映射，不读盘、不装配。
     * 三参版与本函数是同一份判定（三参版只是先 feed 一次再转进来），理由字面只此一处。
     */
    fun degradeReason(f: BodyFeed): String {
        return when (f.origin) {
            BodyOrigin.NONE -> "无 660 设定文件"
            BodyOrigin.CARD_INVALID -> "角色卡不合格：${f.codes.joinToString(",")}"
            BodyOrigin.CARD_INCOMPLETE -> "角色卡缺身材数值（还没填）"
            BodyOrigin.CARD -> if (f.state == null) "660 拒收（卡无分区色值，不补默认色）" else ""
            BodyOrigin.LEGACY -> if (f.state == null) "660 可行域拒收" else ""
        }
    }

    /** 带作用域的设定文件（兼容旧读口）：slug 非空经 bodyFile 过闸；slug 空 ⇒ 未归作品旧路径。 */
    fun specFile(root: File?, slug: String?, roleId: String?): File? {
        if (!slug.isNullOrBlank()) return WorkScopeStore.bodyFile(root, slug, roleId)
        return specFile(root)
    }

    private const val AS_OF_UNRECORDED = "卡未记日期"
    private const val WRITER_UNRECORDED = "未署"
}

/**
 * 第一千二百五十批 · 角色卡的**唯一读口**（装配层门面）。
 *
 * 为什么要有这个口：1207 的 R5 在 1200 已从「生产调用 0 处」放宽成「生产唯一一处」。
 * 那条判的是**调用点**，跟谁建了新包无关——1250 在 `state/cardloop` 新开包，绕开的是 cardsheet 包
 * 自己的文件门禁（恰好 5 个源文件、零写 API），绕不开这一条。cardloop 里两个读卡需求
 * （① 重载校验要现读；② 保存前要算 revision）都是正当的，但都不许自己调 loadSheet，
 * 否则全量里 `CardSheetSourceAssertTest > R5` 当场红（它的口径是「除
 * CalibrationBodySource.kt 外，任何生产文件出现读卡调用即红」）。
 *
 * 形状照 1244 的 `ConsequenceWiring`：装配层留一个口，业务侧只调口，不再各开各的。
 * 本文件的 [CalibrationBodySource.feed] 也只调本口 ⇒ 全仓生产内的读卡调用点只剩下面这一处。
 */
internal object CardSheetPort {

    /** 三态原样透传（Loaded／Missing／Invalid），不折叠——调用方各按自己的口径降级。 */
    fun load(root: File, work: String, roleId: String): SheetLoadResult =
        CardSheetLoad.loadSheet(root, work, roleId)
}
