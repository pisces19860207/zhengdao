// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十四批 · 天候三维：气温／降水／灾种 —— 只给档＋一句体感／影响。
// 第一千二百零三批 · 与 1187 同病同修：删掉「常温／无雨／灾种空」的默认组合，
//   缺读数一律走 WeatherReading.Absent，注入行不出行或显式 absent。
//
// 三条硬口径（写死，机器可判）：
// ① 只给档不给数值：档名与体感句里没有度数、没有雨量、没有概率。
//    本文件与同包其余三文件一行都不写温度/雨量的量值符号（源码闸扫得到）。
// ② 与 657 并存不动：657 的风级（蒲福）／湿度／日照一个字节都不改；
//    本包只新增三个维度，不覆盖、不替换、不重名（canary 钉住 657 三处声明）。
// ③ 与 1142 同批风格：档表用 internal enum class（level＋label），构造期表驱动，
//    三态过/须核/红，机读码逐条固定——与 need 包（1145）同一套写法，不另造一套。
//
// 灾种只作标签：不带概率、不带成因、不带季节，可与气温/降水档组合（如「旱＋酷热」）。
// 顶层声明全部 internal ⇒ 公开面零变化（硬规七 W7 免登记，978 先例）。
package com.example.zhengdao.baopu.state.environment

/** 本单唯一来源口径。批号写中文数字，免得读数口径混进档位行。 */
internal const val WEATHER_SOURCE: String =
    "派工单-第一千一百四十四批（气温·降水·灾种）＋本项目工程假设"

/** 口径成形日。只做出处元数据，不进档位行。 */
internal const val WEATHER_AS_OF: String = "2026-12-06"

/** 本包只产档位与体感/影响、不下预报的统一附言。 */
internal const val WEATHER_DISCLAIMER: String = "非气象预测·只给档与影响"

/** 三态判定：过／须核／红。与 807／1145 同口径，本包自持不跨包引。 */
internal enum class WeatherVerdict(val label: String) {
    PASS("过"),
    WARN("须核"),
    RED("红"),
}

/** 机读红码与过码：逐字固定，测试与变异按码断言消息前缀，绝不按「有红」笼统断言。 */
internal object WeatherCodes {
    /** R1 三维齐。 */
    const val DIM_MISSING: String = "WEATHER-DIM-MISSING"
    /** R2 气温档缺体感／后果。 */
    const val TEMP_NO_FEELS: String = "WEATHER-TEMP-NO-FEELS"
    /** R2 气温档缺后果。 */
    const val TEMP_NO_AFTER: String = "WEATHER-TEMP-NO-AFTER"
    /** R2 降水档缺通行／劳作。 */
    const val RAIN_NO_TRAVEL: String = "WEATHER-RAIN-NO-TRAVEL"
    /** R2 降水档缺劳作。 */
    const val RAIN_NO_LABOR: String = "WEATHER-RAIN-NO-LABOR"
    /** R2 灾种带了概率或成因（只许作标签）。 */
    const val DISASTER_HAS_CAUSE: String = "WEATHER-DISASTER-HAS-CAUSE"
    /** R3 档位行出现数值。 */
    const val NUMERIC_LEAK: String = "WEATHER-NUMERIC-LEAK"
    /** R4 改了 657 或与其重名。 */
    const val OVERRIDE_657: String = "WEATHER-OVERRIDE-657"
    /** R5 与 1142 同批命名风格不符。 */
    const val STYLE_MISMATCH: String = "WEATHER-STYLE-MISMATCH"
    /** 1203 R1/F1：生产源码出现默认组合，或缺读数却出了档位行。 */
    const val FIXTURE_IN_PROD: String = "WEATHER-FIXTURE-IN-PROD"
    const val ABSENT_FILLED: String = "WEATHER-ABSENT-FILLED"
    /** 1203 R3/F2：只有一维读数就敢当 Measured。 */
    const val PARTIAL_MEASURED: String = "WEATHER-PARTIAL-MEASURED"

    /** 与红码一一对应的「过」码。 */
    const val OK_DIMS: String = "WEATHER-OK-DIMS"
    const val OK_TEMP: String = "WEATHER-OK-TEMP"
    const val OK_RAIN: String = "WEATHER-OK-RAIN"
    const val OK_TAG: String = "WEATHER-OK-TAG"
    const val OK_NUMERIC: String = "WEATHER-OK-NUMERIC"
    const val OK_657: String = "WEATHER-OK-657"
    const val OK_STYLE: String = "WEATHER-OK-STYLE"
    const val OK_ABSENT: String = "WEATHER-OK-ABSENT"
    const val OK_READING: String = "WEATHER-OK-READING"
    const val OK_NO_FIXTURE: String = "WEATHER-OK-NO-FIXTURE"

    val ALL: List<String> = listOf(
        DIM_MISSING, TEMP_NO_FEELS, TEMP_NO_AFTER, RAIN_NO_TRAVEL, RAIN_NO_LABOR,
        DISASTER_HAS_CAUSE, NUMERIC_LEAK, OVERRIDE_657, STYLE_MISMATCH,
        FIXTURE_IN_PROD, ABSENT_FILLED, PARTIAL_MEASURED,
        OK_DIMS, OK_TEMP, OK_RAIN, OK_TAG, OK_NUMERIC, OK_657, OK_STYLE,
        OK_ABSENT, OK_READING, OK_NO_FIXTURE,
    )
}

/**
 * 气温六档：严寒 / 冷 / 凉 / 常温 / 热 / 酷热。
 * 每档 = 体感一句（[feels]）＋后果一句（[after]），两句拼成一条对外档位行。
 * 档序只表冷热先后，不是温度计读数。
 */
internal enum class Temperature(
    val level: Int,
    val label: String,
    val feels: String,
    val after: String,
) {
    SEVERE_COLD(0, "严寒", "手脚发木", "出门先裹厚衣，户外久留会冻僵"),
    COLD(1, "冷", "缩肩拢袖", "活儿连着做，停久就发僵"),
    COOL(2, "凉", "皮肤发紧", "加一件外衣就顶得住"),
    MILD(3, "常温", "不冷不热", "照常出工，无需额外准备"),
    HOT(4, "热", "背上出汗", "正午挪到阴凉处歇"),
    SCORCHING(5, "酷热", "不动也出汗", "午后不能下地"),
    ;

    companion object {
        /** 规模锁：六档，多一少一都得改表与测试计数。 */
        const val COUNT: Int = 6

        fun of(level: Int): Temperature = entries.first { it.level == level.coerceIn(0, COUNT - 1) }
    }
}

/**
 * 降水六档：无 / 小雨 / 中雨 / 大雨 / 暴雨 / 雪。
 * 每档 = 通行一句（[travel]）＋劳作一句（[labor]）。
 * 档序只表雨势强弱先后；「雪」排在末档是派工单给定序，不与前五档比大小。
 */
internal enum class Precipitation(
    val level: Int,
    val label: String,
    val travel: String,
    val labor: String,
) {
    NONE(0, "无", "土路干硬，车马都好走", "照常出工，无需遮护"),
    LIGHT(1, "小雨", "路面微湿，照常通行", "短时活儿照做，久淋要遮头"),
    MODERATE(2, "中雨", "土路发滑，慢行不误", "露天活儿要停，屋内可继续"),
    HEAVY(3, "大雨", "土路成泥，板车走不了", "露天活儿全停，先排水"),
    DOWNPOUR(4, "暴雨", "沟渠漫溢，绕高处走", "就地避险，不抢收不抢运"),
    SNOW(5, "雪", "路面结冰，稳步慢行", "室外活儿改到化雪后"),
    ;

    companion object {
        const val COUNT: Int = 6

        fun of(level: Int): Precipitation = entries.first { it.level == level.coerceIn(0, COUNT - 1) }
    }
}

/**
 * 灾种七标签：旱 / 涝 / 霜冻 / 冰雹 / 大风 / 蝗 / 地震。
 * **只作标签**：没有概率字段、没有成因字段、没有数值刻度（构造子只有 level＋label）。
 * 可与气温/降水档组合（如「旱＋酷热」），组合语义在 [WeatherSnapshot]。
 */
internal enum class Disaster(val level: Int, val label: String) {
    DROUGHT(0, "旱"),
    FLOOD(1, "涝"),
    FROST(2, "霜冻"),
    HAIL(3, "冰雹"),
    GALE(4, "大风"),
    LOCUST(5, "蝗"),
    EARTHQUAKE(6, "地震"),
    ;

    companion object {
        const val COUNT: Int = 7

        fun of(level: Int): Disaster = entries.first { it.level == level.coerceIn(0, COUNT - 1) }
    }
}
