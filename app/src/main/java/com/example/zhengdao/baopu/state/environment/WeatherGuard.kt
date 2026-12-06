// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十四批 · R1–R7 的纯函数落点，外加 F1–F3 三条夹具的红分支。
// 不读时钟、不读盘、不调模型；同一份输入跑两遍结论逐字一致。
//
// 判据与机读码（逐字固定，测试与变异按码断言，不按「有红」笼统断言）：
// · R1 三维齐                → WEATHER-DIM-MISSING ／ OK 码 WEATHER-OK-DIMS
// · R2 每档体感/影响＋灾种只标签 → WEATHER-TEMP-NO-FEELS / TEMP-NO-AFTER / RAIN-NO-TRAVEL /
//                                RAIN-NO-LABOR / DISASTER-HAS-CAUSE ／ OK 码 OK_TEMP/OK_RAIN/OK_TAG
// · R3 零数值                → WEATHER-NUMERIC-LEAK ／ OK 码 WEATHER-OK-NUMERIC
// · R4 不覆盖 657            → WEATHER-OVERRIDE-657 ／ OK 码 WEATHER-OK-657
// · R5 与 1142 同批风格       → WEATHER-STYLE-MISMATCH ／ OK 码 WEATHER-OK-STYLE
// · R6 硬规七                → 顶层声明全 internal（源码闸 assert，非运行期判据）
// · R7 首行 DONE             → 报告首行（docs 判据，非运行期判据）
//
// 第一千二百零三批 · 缺读数一律 absent（与 1187 同病同修）：
// · R1 生产源码零默认组合    → WEATHER-FIXTURE-IN-PROD ／ OK 码 WEATHER-OK-NO-FIXTURE
// · R2 缺读数不出档位行      → WEATHER-ABSENT-FILLED ／ OK 码 WEATHER-OK-ABSENT
// · R3 缺一维不算 Measured   → WEATHER-PARTIAL-MEASURED ／ OK 码 WEATHER-OK-READING
//
// ⚠ R3 的扫描范围写死为「档名／体感／后果／通行／劳作／灾种标签」这张表；
//   来源与日期是出处元数据，不进档位行——所以本包「零数值」可整行扫，不靠跳段取巧。
package com.example.zhengdao.baopu.state.environment

import com.example.zhengdao.baopu.state.wording.WordingGate

/** 五条运行期判据＋三条夹具的共同落点。 */
internal object WeatherGuard {

    /** 三维必需的类型名（R1）。 */
    val REQUIRED_DIMS: List<String> = listOf("Temperature", "Precipitation", "Disaster")

    /** 每档对外文本拼成一行：档名：体感，后果（气温）／档名：通行，劳作（降水）。 */
    fun tempLine(t: Temperature): String = WeatherCatalog.tempLine(t)

    fun rainLine(p: Precipitation): String = WeatherCatalog.rainLine(p)

    fun disasterLine(d: Disaster): String = WeatherCatalog.disasterLine(d)

    // ── R3 零数值 ────────────────────────────────────────────────────────────

    /** 读数单位：温度侧＋降水侧，全部取自唯一真相表，本文件不重写字面量。 */
    val READING_UNITS: List<String> = WeatherCatalog.TEMP_UNITS + WeatherCatalog.RAIN_UNITS

    /** 任一 ASCII 数字即读数泄漏。 */
    fun digitHits(text: String): List<String> = text.filter { it in '0'..'9' }.map { "数字:" + it }

    /** 命中的读数单位。 */
    fun unitHits(text: String): List<String> = READING_UNITS.filter { text.contains(it) }

    /** R3 汇总：数字＋单位，空表＝零数值。 */
    fun numericProblems(text: String): List<String> = digitHits(text) + unitHits(text)

    fun rejectNumeric(text: String) {
        val hits = numericProblems(text)
        require(hits.isEmpty()) { "档位与影响只写档、不写读数（命中「" + hits.joinToString("、") + "」）" }
    }

    /**
     * 805 那把尺子（长度／面积／百分比／色号／判定词）：不另立第二套。
     * 真源在 state/wording/WordingGate——它零 import、纯字符串，天候包直接用它，
     * 不必绕道 state/bodyparts（1144 打回选项①）。
     */
    fun rejectShape(text: String) {
        WordingGate.rejectMeasures(text)
        WordingGate.rejectAbsoluteColor(text)
        WordingGate.rejectDiagnosis(text)
    }

    // ── R2 每档一句 ──────────────────────────────────────────────────────────

    /** 气温六档：体感与后果各一句，缺哪句咬哪条码（绝不笼统报「缺影响」）。 */
    fun tempProblems(): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(2)
        val noFeels = Temperature.entries.filter { it.feels.isBlank() }
        out += if (noFeels.isEmpty()) {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TEMP, "气温六档都有体感与后果")
        } else {
            WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.TEMP_NO_FEELS,
                "气温档缺体感：" + noFeels.joinToString("、") { it.label },
            )
        }
        val noAfter = Temperature.entries.filter { it.after.isBlank() }
        if (noAfter.isNotEmpty()) {
            out += WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.TEMP_NO_AFTER,
                "气温档缺后果：" + noAfter.joinToString("、") { it.label },
            )
        }
        return out
    }

    /** 降水六档：通行与劳作各一句。 */
    fun rainProblems(): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(2)
        val noTravel = Precipitation.entries.filter { it.travel.isBlank() }
        out += if (noTravel.isEmpty()) {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_RAIN, "降水六档都有通行与劳作")
        } else {
            WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.RAIN_NO_TRAVEL,
                "降水档缺通行：" + noTravel.joinToString("、") { it.label },
            )
        }
        val noLabor = Precipitation.entries.filter { it.labor.isBlank() }
        if (noLabor.isNotEmpty()) {
            out += WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.RAIN_NO_LABOR,
                "降水档缺劳作：" + noLabor.joinToString("、") { it.label },
            )
        }
        return out
    }

    /**
     * 一条气温档位行自身的零数值闸（夹具 F1 的落点）：
     * 「酷热：三十五度，午后不能下地」这类写进任何气温档位行都咬 NUMERIC_LEAK。
     */
    fun tempLineProblems(text: String): List<WeatherFinding> {
        val num = numericProblems(text)
        return if (num.isEmpty()) {
            listOf(WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TEMP, "气温档位行零数值"))
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.NUMERIC_LEAK,
                    "气温档只写体感与后果、不写读数（命中「" + num.joinToString("、") + "」）",
                ),
            )
        }
    }

    /** 一条降水档位行自身的零数值闸（对称落点，F1 的降水侧镜像）。 */
    fun rainLineProblems(text: String): List<WeatherFinding> {
        val num = numericProblems(text)
        return if (num.isEmpty()) {
            listOf(WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_RAIN, "降水档位行零数值"))
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.NUMERIC_LEAK,
                    "降水档只写通行与劳作、不写读数（命中「" + num.joinToString("、") + "」）",
                ),
            )
        }
    }

    /**
     * R2 灾种：只作标签，不带概率、不带成因（夹具 F3）。
     * 命中禁词一律红；好例子（七枚光秃秃的标签）一条红都不出。
     */
    fun disasterProblems(text: String): List<WeatherFinding> {
        val hit = WeatherCatalog.DISASTER_FORBIDDEN.filter { text.contains(it) }
        return if (hit.isEmpty()) {
            listOf(WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TAG, "灾种七标签只作标签"))
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.DISASTER_HAS_CAUSE,
                    "灾种只作标签，不许带概率或成因（命中「" + hit.joinToString("、") + "」）",
                ),
            )
        }
    }

    /** 灾种表整体自检：七枚标签逐个过禁词闸。 */
    fun disasterTableProblems(): List<WeatherFinding> {
        val bad = Disaster.entries.filter { disasterProblems(it.label).any { f -> f.verdict == WeatherVerdict.RED } }
        return if (bad.isEmpty()) {
            listOf(WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_TAG, "灾种七标签均只作标签"))
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.DISASTER_HAS_CAUSE,
                    "灾种标签带了概率或成因：" + bad.joinToString("、") { it.label },
                ),
            )
        }
    }

    // ── R1／R4 源码形状 ──────────────────────────────────────────────────────

    /** 从一段 Kotlin 源码里抓类型名（剥注释由调用方负责）。 */
    fun declaredNames(source: String): List<String> =
        DECL.findAll(source).map { it.groupValues[1] }.distinct().toList()

    /**
     * R1＋R4（夹具 F1：气温写成数值不在此判，走 R3）：三维齐，且一个都不撞 657 的类型名。
     * 撞名判在**声明**上，不判在注释上（注释里正常会提到 657 作对照）。
     */
    fun nameProblems(source: String): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(2)
        val declared = declaredNames(source)
        val missing = REQUIRED_DIMS.filter { it !in declared }
        out += if (missing.isEmpty()) {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_DIMS, "气温·降水·灾种三维齐")
        } else {
            WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.DIM_MISSING,
                "三维不齐：缺「" + missing.joinToString("、") + "」",
            )
        }
        val dup = declared.filter { it in WeatherCatalog.W657_NAMES }
        out += if (dup.isEmpty()) {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_657, "与 657 类型名无重复")
        } else {
            WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.OVERRIDE_657,
                "与 657 已占用的类型名同名：只许新增不许覆盖（命中「" + dup.joinToString("、") + "」）",
            )
        }
        return out
    }

    /**
     * R4 canary（夹具 F2）：657 三处档位行必须逐字在原位。
     * 传入 657 三个文件的源码原文（path → text），缺哪条锚点就咬哪条，
     * 不拿「看起来差不多」糊过去。
     */
    fun canary657(sourceByPath: Map<String, String>): List<WeatherFinding> {
        val broken = ArrayList<String>(3)
        WeatherCatalog.W657_CANARY.forEach { (path, anchors) ->
            val text = sourceByPath[path]
            if (text == null) {
                broken += path + "（读不到）"
            } else {
                anchors.filterNot { text.contains(it) }.forEach { a -> broken += path + " :: " + a }
            }
        }
        return if (broken.isEmpty()) {
            listOf(WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_657, "657 风级/日照/湿度档位行原样"))
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.OVERRIDE_657,
                    "657 既有档位行被改动：" + broken.joinToString("；"),
                ),
            )
        }
    }

    // ── R5 与 1142 同批风格 ─────────────────────────────────────────────────

    /**
     * R5：三枚举都得是 internal enum class，首两个构造参是 level:Int / label:String，
     * 各带 COUNT 规模锁与 of(level) 取名器——与 1145 NeedGrades 同一套写法。
     * 批号注释与来源常量也按同批口径（中文数字、唯一来源）。
     */
    fun styleProblems(source: String): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(3)
        val missing = REQUIRED_DIMS.filter { dim ->
            !Regex("internal enum class $dim\\b").containsMatchIn(source)
        }
        val shapeBad = listOf("val level: Int", "val label: String", "const val COUNT: Int", "fun of(level: Int)")
            .filterNot { source.contains(it) }
        val sourceBad = listOf("WEATHER_SOURCE", "第一千一百四十四批").filterNot { source.contains(it) }
        val bad = missing + shapeBad.map { "缺写法「" + it + "」" } + sourceBad.map { "缺口径「" + it + "」" }
        out += if (bad.isEmpty()) {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_STYLE, "三枚举与 1142 同批风格一致")
        } else {
            WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.STYLE_MISMATCH,
                "与 1142 同批风格不符：" + bad.joinToString("、"),
            )
        }
        return out
    }

    // ── 1203 缺读数一律 absent ───────────────────────────────────────────────

    /**
     * 「看起来正常」的那一对：常温＋无雨。取自唯一真相表（不另写第二份字面量），
     * 第二个词由降水表的「无」拼出——别处说「无灾种」「无读数」不会被误咬。
     */
    val NORMAL_LOOKING: List<String> = listOf(
        Temperature.MILD.label,
        Precipitation.NONE.label + "雨",
    )

    /** 命中的「看起来正常」档名。 */
    fun normalLookingHits(text: String): List<String> = NORMAL_LOOKING.filter { text.contains(it) }

    /**
     * 档位行的结构标记：只要气温或降水出了行，就已经在冒充「已测」。
     * 用「气温=」「降水=」锚住，避免单独的「无」把 absent 行的「无读数」误咬。
     */
    fun gradeHits(text: String): List<String> {
        val out = ArrayList<String>(2)
        WeatherCatalog.TEMP_LABELS.filter { text.contains("气温=" + it) }.forEach { out += "气温=" + it }
        WeatherCatalog.RAIN_LABELS.filter { text.contains("降水=" + it) }.forEach { out += "降水=" + it }
        return out
    }

    /**
     * R2／F1：缺读数时实际注入的行只许两种形态——空表（不出行），或一行显式 absent。
     * 出现任何档位标记即红，且逐字点名命中项。
     */
    fun absentProblems(emitted: List<String>): List<WeatherFinding> {
        val hits = emitted.flatMap { normalLookingHits(it) + gradeHits(it) }.distinct()
        return if (hits.isEmpty()) {
            listOf(WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_ABSENT, "缺读数时没有出任何档位"))
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.ABSENT_FILLED,
                    "缺读数却出了「常温·无雨」这类档位（命中「" + hits.joinToString("、") + "」）",
                ),
            )
        }
    }

    /**
     * R3／F2：气温与降水必须两维齐。缺任何一维都不算 Measured——
     * [WeatherReading.Measured] 的类型已经挡住，这里给装配层的可空入参再挡一道，
     * 并让「只有温度没降水」这件事能被夹具直接喂出红。
     */
    fun partialProblems(temperature: Temperature?, precipitation: Precipitation?): List<WeatherFinding> {
        val missing = ArrayList<String>(2)
        if (temperature == null) missing += "气温"
        if (precipitation == null) missing += "降水"
        return if (missing.isEmpty()) {
            listOf(
                WeatherFinding(
                    WeatherVerdict.PASS, WeatherCodes.OK_READING,
                    "气温与降水两维齐，才谈得上一行档位",
                ),
            )
        } else {
            listOf(
                WeatherFinding(
                    WeatherVerdict.RED, WeatherCodes.PARTIAL_MEASURED,
                    "缺维度不算 Measured：缺「" + missing.joinToString("、") + "」",
                ),
            )
        }
    }

    /** 源码里出现整词 CALM 标识符（含 FIXTURE_CALM、WeatherSnapshot.CALM）。 */
    fun calmHits(source: String): List<String> = CALM_TOKEN.findAll(source).map { it.value }.toList()

    /** 全仓源码里对 `WeatherSnapshot.CALM` 的引用。 */
    fun weatherCalmRefs(source: String): List<String> =
        WEATHER_CALM_REF.findAll(source).map { it.value }.toList()

    /**
     * R1／F2：生产源码里不许有默认组合。两种写法都咬：
     * · 整词 CALM 标识符；· 同一处 `WeatherSnapshot(` 构造同时给常温＋无降水。
     * 判在构造实参上（括号配平），不判整行，表里那几行档名不会被误咬。
     */
    fun defaultComboProblems(source: String): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(2)
        val hit = calmHits(source).firstOrNull()
        if (hit != null) {
            out += WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.FIXTURE_IN_PROD,
                "生产源码里出现默认组合「" + hit + "」：缺读数走 absent，不给兜底值",
            )
        }
        val filled = snapshotArgs(source).filter { args ->
            args.contains(DEFAULT_TEMP) && args.contains(DEFAULT_RAIN)
        }
        if (filled.isNotEmpty()) {
            out += WeatherFinding(
                WeatherVerdict.RED, WeatherCodes.FIXTURE_IN_PROD,
                "生产源码里按「常温＋无降水」构造了档位：那组值只许在测试夹具里",
            )
        }
        return out
    }

    /** 源码里 `WeatherSnapshot(` 的实参原文（括号配平，跨行也算一处）。 */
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

    // ── 汇总 ────────────────────────────────────────────────────────────────

    /** 整张表摊平：档名＋体感/后果＋通行/劳作＋灾种标签，供 R3 整段扫。 */
    fun catalogText(): String = buildString {
        Temperature.entries.forEach { append(tempLine(it)).append('\n') }
        Precipitation.entries.forEach { append(rainLine(it)).append('\n') }
        Disaster.entries.forEach { append(disasterLine(it)).append('\n') }
    }

    /** R2／R3 在整张表上读回一遍，防止有人把构造期闸拆掉。 */
    fun catalogFindings(): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(5)
        out += tempProblems()
        out += rainProblems()
        out += disasterTableProblems()
        val num = numericProblems(catalogText())
        out += if (num.isEmpty()) {
            WeatherFinding(WeatherVerdict.PASS, WeatherCodes.OK_NUMERIC, "档位行零数值")
        } else {
            WeatherFinding(WeatherVerdict.RED, WeatherCodes.NUMERIC_LEAK, "表里出现读数：" + num.joinToString("、"))
        }
        return out
    }

    /** 五条判据全跑（R1／R4／R5 读源码，R2／R3 读表）。 */
    fun checkAll(source: String, w657Sources: Map<String, String>): List<WeatherFinding> {
        val out = ArrayList<WeatherFinding>(8)
        out += nameProblems(source)
        out += catalogFindings()
        out += canary657(w657Sources)
        out += styleProblems(source)
        return out
    }

    /** 汇总一行：过／须核／红 三态计数。 */
    fun summary(findings: List<WeatherFinding>): String =
        "过=" + findings.count { it.verdict == WeatherVerdict.PASS } +
            " 须核=" + findings.count { it.verdict == WeatherVerdict.WARN } +
            " 红=" + findings.count { it.verdict == WeatherVerdict.RED }

    /**
     * 注：剥注释由调用方（源码闸测试）负责，本文件不放那份状态机——
     * 以免生产侧单函数圈复杂度顶到 detekt 的 15 硬墙。撞名只判声明，不判注释。
     */

    /** 类型声明名：enum class 与 class 都命中。用转义串，免得剥注释器失手。 */
    private val DECL = Regex("\\bclass\\s+([A-Za-z_]\\w*)")

    /**
     * 默认组合的标识符：任何整词 CALM（`CALM`／`FIXTURE_CALM`／`WeatherSnapshot.CALM`）。
     * 拼接写——本文件要是被自己的扫描器咬住就没法当闸了（1187 教训）。
     */
    private val CALM_TOKEN = Regex("(?<![A-Za-z0-9])[A-Za-z0-9_]*CAL" + "M(?![A-Za-z0-9_])")

    /** 全仓引用标记，同样拼接写。 */
    private val WEATHER_CALM_REF = Regex("WeatherSnapshot\\." + "CAL" + "M\\b")

    /** 常温＋无降水两枚枚举常量；拼接写，免得注释闸与自咬。 */
    private val DEFAULT_TEMP = "Temperature." + "MILD"
    private val DEFAULT_RAIN = "Precipitation." + "NONE"

    /** 构造点标记。拼接写：本文件要是被自己的扫描器咬住就没法当闸了。 */
    private const val SNAPSHOT_CTOR = "WeatherSnapshot" + "("
}
