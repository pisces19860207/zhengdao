// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十五批 · 五条判据的纯函数落点，外加三个夹具的红分支。
// 不读时钟、不读盘、不调模型；同一份输入跑两遍结论逐字一致。
//
// 判据与机读码（逐字固定，测试与变异都按码断言）：
// · R1 三维齐                → NEED-DIM-MISSING ／ OK 码 NEED-OK-DIMS
// · R2 每档带现象/恢复语义    → NEED-TIER-NO-SIGN ／ NEED-RECOVERY-NO-SEMANTIC ／ NEED-DANGER-UNMARKED
// · R3 零数值                → NEED-NUMERIC-LEAK
// · R4 与 730/658 不撞名      → NEED-DUP-NAME
// · R5 饿与累可区分           → NEED-HUNGER-AS-TIRED
// · 1187 R2／R3 缺读数          → NEED-ABSENT-FILLED ／ OK 码 NEED-OK-ABSENT
// · 1187 R1 生产源码零默认组合  → NEED-FIXTURE-IN-PROD ／ OK 码 NEED-OK-NO-FIXTURE
//
// 单位字面量全部拼接写（"分" + "钟"），免得本文件自己被源码门禁咬住——658/805 的做法沿用。
//
// ⚠ R3 的扫描范围写死为「档名／现象／歇回语义／对外档位行」；来源与日期是出处元数据，
//   不进档位行（[NeedSnapshot.line] 里没有它们），所以本包「零数值」是可整行扫的。
package com.example.zhengdao.baopu.state.need

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 五条判据＋三个夹具的共同落点。 */
internal object NeedGuard {

    /** 本包必需的三个维度名（R1）。 */
    val REQUIRED_DIMS: List<String> = listOf("HungerTier", "RecoverySpanTier", "ThermalResponse")

    /** 累那一族的词：出现即说明「写的是累，不是饿」（R5／F2）。拼接写，避免自咬。 */
    private val FATIGUE_WORDS: List<String> = listOf(
        "累", "困", "想躺", "乏", "倦",
    )

    /**
     * 读数单位（R3）：时间与温度。**不含「刻」「钟」**——
     * 「一刻钟」是档名（中文相对说法），不是读数；把档名当读数拦掉，判据就会误伤自己。
     */
    private val READING_UNITS: List<String> = listOf(
        "分" + "钟", "小" + "时", "秒" + "钟", "秒",
        "摄" + "氏", "\u2103", "\u00B0" + "C",
    )

    /** 长度／面积／百分比／色号／判定词：全部复用 805 的那一把尺子，不另立第二套。 */
    fun rejectShape(text: String) {
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        BodyPartGuard.rejectDiagnosis(text)
    }

    // ── R3 零数值 ────────────────────────────────────────────────────────────

    /** 任一 ASCII 数字即读数泄漏。 */
    fun digitHits(text: String): List<String> = text.filter { it in '0'..'9' }.map { "数字:" + it }

    /** 命中的读数单位。 */
    fun unitHits(text: String): List<String> = READING_UNITS.filter { text.contains(it) }

    /** R3 汇总：数字＋单位，空表＝零数值。 */
    fun numericProblems(text: String): List<String> = digitHits(text) + unitHits(text)

    fun rejectNumeric(text: String) {
        val hits = numericProblems(text)
        require(hits.isEmpty()) {
            "档位与现象只写档、不写读数（命中「" + hits.joinToString("、") + "」）"
        }
    }

    // ── R5 饿与累 ────────────────────────────────────────────────────────────

    /** 命中的「累」族词。 */
    fun fatigueHits(text: String): List<String> = FATIGUE_WORDS.filter { text.contains(it) }

    /**
     * 这句话在说饿还是说累。两边都命中（或都不命中）＝不明 ——
     * **绝不默认成饿**：默认成饿，正好就是本单要防的那个错。
     */
    fun leanOf(text: String): NeedLean {
        val hunger = NeedCatalog.HUNGER_MARK.any { text.contains(it) }
        val tired = NeedCatalog.TIRED_MARK.any { text.contains(it) } || fatigueHits(text).isNotEmpty()
        return when {
            hunger && !tired -> NeedLean.HUNGER
            tired && !hunger -> NeedLean.TIRED
            else -> NeedLean.UNCLEAR
        }
    }

    /** R5（夹具 F2）：把「累」写进饿的一档 ⇒ 红。数字同时命中则一并报。 */
    fun hungerProblems(text: String): List<NeedFinding> {
        val out = ArrayList<NeedFinding>(2)
        val fat = fatigueHits(text)
        if (fat.isNotEmpty()) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.HUNGER_AS_TIRED,
                "饿档写成了「累」族词：累＝想躺，饿＝手抖＋想吃（命中「" + fat.joinToString("、") + "」）",
            )
        }
        val num = numericProblems(text)
        if (num.isNotEmpty()) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.NUMERIC_LEAK,
                "饿档出现读数（命中「" + num.joinToString("、") + "」）",
            )
        }
        return out
    }

    /** R3（夹具 F3）：歇回档写了读数（「四十五分钟」这类）⇒ 红。 */
    fun recoveryProblems(text: String): List<NeedFinding> {
        val num = numericProblems(text)
        return if (num.isEmpty()) {
            emptyList()
        } else {
            listOf(
                NeedFinding(
                    NeedVerdict.RED, NeedCodes.NUMERIC_LEAK,
                    "歇回档只写「半天」「几天」这种相对说法（命中「" + num.joinToString("、") + "」）",
                ),
            )
        }
    }

    /** 寒反应档同样只写现象，不写度数。 */
    fun thermalProblems(text: String): List<NeedFinding> {
        val num = numericProblems(text)
        return if (num.isEmpty()) {
            emptyList()
        } else {
            listOf(
                NeedFinding(
                    NeedVerdict.RED, NeedCodes.NUMERIC_LEAK,
                    "寒反应只写现象、不写读数（命中「" + num.joinToString("、") + "」）",
                ),
            )
        }
    }

    // ── 1187 R2／R3 缺读数 ───────────────────────────────────────────────────
    //
    // 「看起来正常」的那一组档名：饱／一刻钟／打寒战。它**不是默认值**，是读数。
    // 缺读数时这一组一个都不许出现——出现一个，就是拿兜底值冒充「已测」。

    /**
     * 那一组档名，**取自唯一真相表**（不另写第二份字面量）：
     * 改了表，这把尺子跟着改，不会漏。
     */
    val NORMAL_LOOKING: List<String> = listOf(
        HungerTier.FULL.label,
        RecoverySpanTier.QUARTER.label,
        ThermalResponse.SHIVER.label,
    )

    /** 命中的「看起来正常」档名。 */
    fun normalLookingHits(text: String): List<String> = NORMAL_LOOKING.filter { text.contains(it) }

    /**
     * R2／R3（夹具 F1）：缺读数时**实际注入的行**，只许两种形态——
     * 空表（不出行），或一行显式 absent。出现任何「看起来正常」的档名 ⇒ 红。
     */
    fun absentProblems(emitted: List<String>): List<NeedFinding> {
        val hits = emitted.flatMap { normalLookingHits(it) }.distinct()
        return if (hits.isEmpty()) {
            listOf(
                NeedFinding(NeedVerdict.PASS, NeedCodes.OK_ABSENT, "缺读数时没有出任何档名"),
            )
        } else {
            listOf(
                NeedFinding(
                    NeedVerdict.RED, NeedCodes.ABSENT_FILLED,
                    "缺读数却出了「看起来正常」的档名（命中「" + hits.joinToString("、") + "」）",
                ),
            )
        }
    }

    // ── 1218 R3 档位映射不许夹取 ────────────────────────────────────────────
    //
    // 夹取把「读数坏了」装成「读数正常」：越界值被拉回端点档，NaN 被整数化后也落进档序。
    // 本包只认两种写法——精确匹配，或 null。词表**拼接写**：本文件要是被自己的扫描器
    // 咬住，就没法当闸了（1187 的 CALM 同法）。

    private val CLAMP_TOKENS: List<String> = listOf(
        "coerce" + "In",
        "coerceAt" + "Least",
        "coerceAt" + "Most",
        "roundTo" + "Int",
        "to" + "Int(",
    )

    /** 命中的夹取／洗值词（R3）。 */
    fun clampHits(text: String): List<String> = CLAMP_TOKENS.filter { text.contains(it) }

    /** R3（夹具 F1）：档位层出现夹取即红；一个都没有才给「过」码。 */
    fun clampProblems(source: String): List<NeedFinding> {
        val hits = clampHits(source).distinct()
        return if (hits.isEmpty()) {
            listOf(NeedFinding(NeedVerdict.PASS, NeedCodes.OK_NO_CLAMP, "档位映射零夹取"))
        } else {
            listOf(
                NeedFinding(
                    NeedVerdict.RED, NeedCodes.CLAMP_IN_GRADE,
                    "档位映射出现夹取或整数化（命中「" + hits.joinToString("、") + "」）：越界即 absent，不夹",
                ),
            )
        }
    }

    // ── R1／R4 源码形状 ──────────────────────────────────────────────────────

    /** 从一段 Kotlin 源码里抓顶层/嵌套的类型名（剥注释由调用方负责）。 */
    fun declaredNames(source: String): List<String> =
        DECL.findAll(source).map { it.groupValues[1] }.distinct().toList()

    /** R1＋R4（夹具 F1）：三维齐、且一个都不撞 730／658 的名册。 */
    fun nameProblems(source: String): List<NeedFinding> {
        val out = ArrayList<NeedFinding>(2)
        val declared = declaredNames(source)
        val missing = REQUIRED_DIMS.filter { it !in declared }
        if (missing.isNotEmpty()) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.DIM_MISSING,
                "三维不齐：缺「" + missing.joinToString("、") + "」",
            )
        }
        val dup = declared.filter { it in NeedCatalog.FOREIGN_NAMES }
        if (dup.isNotEmpty()) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.DUP_NAME,
                "与 730／658 已占用的维度同名：同名不同物必须分名（命中「" + dup.joinToString("、") + "」）",
            )
        }
        return out
    }

    /**
     * R1（夹具 F2）：生产源码里**不许有默认组合**。两种写法都咬：
     * · 标识符里带 `CALM`（`val CALM`、`NeedSnapshot.CALM`、`FIXTURE_CALM` 都算）；
     * · 同一处构造同时给出 饱＋一刻钟＋打寒战（改了名的兜底值，靠值也认得出来）。
     *
     * 判在**构造的实参**上（括号配平），不判整行：多行写法逃不掉，表里那几行
     * `HungerTier.FULL`／`RecoverySpanTier.QUARTER` 也不会被误咬（它们不在同一处构造里）。
     */
    fun defaultComboProblems(source: String): List<NeedFinding> {
        val out = ArrayList<NeedFinding>(2)
        val hit = CALM_TOKEN.find(source)?.value
        if (hit != null) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.FIXTURE_IN_PROD,
                "生产源码里出现默认组合「" + hit + "」：缺读数走 absent，不给兜底值",
            )
        }
        val filled = snapshotArgs(source).filter { args -> DEFAULT_TOKENS.all { args.contains(it) } }
        if (filled.isNotEmpty()) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.FIXTURE_IN_PROD,
                "生产源码里按「饱＋一刻钟＋打寒战」构造了档位：那组值只许在测试夹具里",
            )
        }
        return out
    }

    /** 源码里 `NeedSnapshot(` 的实参原文（括号配平，跨行也算一处）。 */
    fun snapshotArgs(source: String): List<String> {
        val out = ArrayList<String>(2)
        var i = source.indexOf(SNAPSHOT_CTOR)
        while (i >= 0) {
            val start = i + SNAPSHOT_CTOR.length
            var j = start
            var depth = 1
            while (j < source.length && depth > 0) {
                when (source[j]) {
                    '(' -> depth++
                    ')' -> depth--
                }
                j++
            }
            out += source.substring(start, if (depth == 0) j - 1 else source.length)
            i = source.indexOf(SNAPSHOT_CTOR, j)
        }
        return out
    }

    // ── R2／R3／R5 表驱动读数 ────────────────────────────────────────────────
    /** 表里所有对外文本（档名、现象、歇回语义、危险说明）摊平，供 R3 整段扫。 */
    fun catalogText(): String = buildString {
        HungerTier.entries.forEach { tier ->
            append(tier.label).append('：').append(NeedCatalog.signsOf(tier).joinToString("、")).append('\n')
        }
        RecoverySpanTier.entries.forEach { span ->
            val step = NeedCatalog.stepOf(span)
            append(span.label).append('：').append(step.from.label).append('→').append(step.to.label).append('\n')
        }
        ThermalResponse.entries.forEach { append(it.label).append('\n') }
        append(NeedCatalog.DANGER_NOTE).append('\n')
    }

    /**
     * R2／R3／R5 在整张表上跑一遍，逐条出结论。
     * 表构造期已经 require 过一遍；这里再读回，防止有人把 init 的闸拆掉。
     */
    fun catalogFindings(): List<NeedFinding> {
        val out = ArrayList<NeedFinding>(4)

        val noSign = HungerTier.entries.filter { NeedCatalog.signsOf(it).isEmpty() }
        out += if (noSign.isEmpty()) {
            NeedFinding(NeedVerdict.PASS, NeedCodes.OK_SIGNS, "四档都有现象")
        } else {
            NeedFinding(
                NeedVerdict.RED, NeedCodes.TIER_NO_SIGN,
                "有档没有现象：" + noSign.joinToString("、") { it.label },
            )
        }

        val covered = NeedCatalog.REST_STEPS.map { it.span }.toSet()
        val uncovered = RecoverySpanTier.entries.filter { it !in covered }
        out += if (uncovered.isEmpty() && NeedCatalog.REST_STEPS.size == RecoverySpanTier.COUNT) {
            NeedFinding(NeedVerdict.PASS, NeedCodes.OK_RECOVERY, "四档歇回都写了「回到哪一档」")
        } else {
            NeedFinding(
                NeedVerdict.RED, NeedCodes.RECOVERY_NO_SEMANTIC,
                "歇回档缺语义：" + uncovered.joinToString("、") { it.label },
            )
        }

        val danger = ThermalResponse.DANGER_TIERS
        out += if (danger.size == 1 && danger.single() == ThermalResponse.NO_SHIVER) {
            NeedFinding(NeedVerdict.PASS, NeedCodes.OK_DANGER, "危险信号恰好一档，挂在「不抖了」上")
        } else {
            NeedFinding(
                NeedVerdict.RED, NeedCodes.DANGER_UNMARKED,
                "危险信号必须恰好一档且挂在「不抖了」上",
            )
        }

        val num = numericProblems(catalogText())
        out += if (num.isEmpty()) {
            NeedFinding(NeedVerdict.PASS, NeedCodes.OK_NUMERIC, "档名与现象零数值")
        } else {
            NeedFinding(NeedVerdict.RED, NeedCodes.NUMERIC_LEAK, "表里出现读数：" + num.joinToString("、"))
        }

        val fat = HungerTier.entries.filter { tier ->
            fatigueHits(tier.label + NeedCatalog.signsOf(tier).joinToString("")).isNotEmpty()
        }
        if (fat.isNotEmpty()) {
            out += NeedFinding(
                NeedVerdict.RED, NeedCodes.HUNGER_AS_TIRED,
                "饿档混进「累」族词：" + fat.joinToString("、") { it.label },
            )
        }
        return out
    }

    /** 五条判据全跑（R1／R4 读源码，R2／R3／R5 读表）。 */
    fun checkAll(source: String): List<NeedFinding> {
        val out = ArrayList<NeedFinding>(6)
        val declared = declaredNames(source)
        val missing = REQUIRED_DIMS.filter { it !in declared }
        out += if (missing.isEmpty()) {
            NeedFinding(NeedVerdict.PASS, NeedCodes.OK_DIMS, "三维齐")
        } else {
            NeedFinding(NeedVerdict.RED, NeedCodes.DIM_MISSING, "三维不齐：缺「" + missing.joinToString("、") + "」")
        }
        val dup = declared.filter { it in NeedCatalog.FOREIGN_NAMES }
        out += if (dup.isEmpty()) {
            NeedFinding(NeedVerdict.PASS, NeedCodes.OK_NAMES, "与 730／658 无同名")
        } else {
            NeedFinding(
                NeedVerdict.RED, NeedCodes.DUP_NAME,
                "与 730／658 已占用的维度同名（命中「" + dup.joinToString("、") + "」）",
            )
        }
        out += catalogFindings()
        return out
    }

    /** 汇总一行：过／须核／红 三态计数。 */
    fun summary(findings: List<NeedFinding>): String =
        "过=" + findings.count { it.verdict == NeedVerdict.PASS } +
            " 须核=" + findings.count { it.verdict == NeedVerdict.WARN } +
            " 红=" + findings.count { it.verdict == NeedVerdict.RED }

    /** 类型声明名：`class X` 及 `enum class X` 都命中。用转义串（不用多行原串），免得剥注释器失手。 */
    private val DECL = Regex("\\bclass\\s+([A-Za-z_]\\w*)")

    /**
     * 默认组合的标识符：任何以 `CALM` 结尾的整词（`CALM`／`FIXTURE_CALM`／`NeedSnapshot.CALM`
     * 都命中）。**拼接写**——本文件要是被自己的扫描器咬住就没法当闸了。
     */
    private val CALM_TOKEN = Regex("(?<![A-Za-z0-9])[A-Za-z0-9_]*CAL" + "M(?![A-Za-z0-9_])")

    /** 那一组兜底值的三个枚举常量：同一处构造里出现三个，就是默认组合换了名字回来。 */
    private val DEFAULT_TOKENS: List<String> = listOf(
        "HungerTier.FULL",
        "RecoverySpanTier.QUARTER",
        "ThermalResponse.SHIVER",
    )

    /** 构造点标记。拼接写：本文件要是被自己的扫描器咬住就没法当闸了。 */
    private const val SNAPSHOT_CTOR = "NeedSnapshot" + "("
}
