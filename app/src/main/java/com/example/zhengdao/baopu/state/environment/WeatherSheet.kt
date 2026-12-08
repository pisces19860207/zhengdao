// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十四批 · 对外出口：一条判定（[WeatherFinding]）与一行天候（[WeatherSnapshot]）。
// 第一千二百零三批 · 缺读数一律 absent（同 1187）：删掉「常温／无雨／灾种空」默认组合；
//   [WeatherReading] 只有 Absent / Measured 两态，缺一维构造不出 Measured；
//   注入只走 [WeatherInject]——有读数一行档位，没读数不出行或显式 absent。
// 第一千二百二十三批 · 把 1203 的纪律焊死：快照构造器私有，全包只有 [WeatherSnapshot.of]
//   一处能造快照；别处直接写构造器取快照 ⇒ 编译不过（含 src/test）。
//
// 两道闸都过：805 的文字口径闸（长度／面积／百分比／色号／判定词，真源
// [WordingGate]）＋本包零数值闸（[WeatherGuard.rejectNumeric]）。
// 档位行里**不含来源与日期**——那两项是出处元数据，混进来就会让「零数值」被批号与日期顶掉。
package com.example.zhengdao.baopu.state.environment

/** 一条判定：三态＋机读码＋理由＋出处。理由过 805 尺度闸，不写度数/雨量。 */
internal data class WeatherFinding(
    val verdict: WeatherVerdict,
    val code: String,
    val why: String,
    val source: String = WEATHER_SOURCE,
    val asOf: String = WEATHER_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        WeatherGuard.rejectShape(why)
    }

    /** 唯一出口：判定＋机读码＋理由（来源 日期）。 */
    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/**
 * 一行三维天候读数：气温档＋降水档＋灾种标签。
 * 三维都是闭集枚举；**只由 [WeatherReading.Measured] 经 [WeatherSnapshot.of] 产出**，
 * 构造器私有（1223）：本包外、连 src/test 都无法直接构造，对外只有 [line]。
 * 灾种为 null 表示「确实没有灾种」，不是「没测到」——没测到走 [WeatherReading.Absent]。
 * 语义读法：热到哪一档 → 雨下到哪一档 → 挂了哪枚灾种标签（可与前两维组合）。
 */
internal data class WeatherSnapshot private constructor(
    val temperature: Temperature,
    val precipitation: Precipitation,
    val disaster: Disaster? = null,
    val source: String = WEATHER_SOURCE,
    val asOf: String = WEATHER_AS_OF,
) {
    /** 当前气温档的体感与后果（取自唯一真相表）。 */
    fun tempLine(): String = WeatherCatalog.tempLine(temperature)

    /** 当前降水档的通行与劳作（取自唯一真相表）。 */
    fun rainLine(): String = WeatherCatalog.rainLine(precipitation)

    /** 灾种标签：缺就写「无」，不造第二枚标签。 */
    fun disasterLabel(): String = disaster?.label ?: "无"

    /** 对外唯一出口：一行三维档名＋影响句＋灾种标签。过 805 与零数值两道闸。 */
    fun line(): String {
        val text = LINE_HEAD +
            "气温=" + tempLine() +
            "；降水=" + rainLine() +
            "；灾种=" + disasterLabel() +
            TAIL
        WeatherGuard.rejectShape(text)
        WeatherGuard.rejectNumeric(text)
        return text
    }

    companion object {
        const val LINE_HEAD: String = "[天候]"
        const val TAIL: String = "（○派工单约定）"

        /** 缺读数时那一行只写这一句：说清「没有读数、不出档位」，一个档名都不带。 */
        const val ABSENT_NOTE: String = "absent：本轮无读数，不出档位"

        /**
         * 唯一允许的「读数 → 档位」转换（1203 R2／1223 R1）：全包仅此一处构造快照。
         *
         * 没测到 ⇒ **null**，绝不回退到「常温／无雨／灾种空」那组默认值——
         * 那不是读数，是把「未知」伪装成「已测」（1187 同病）。
         * 拿到 null 的调用方只有两条路：[WeatherInject.lines] 不出行，
         * 或 [WeatherInject.absentLine] 写显式 absent；不许自己拿档名顶上。
         */
        fun of(reading: WeatherReading): WeatherSnapshot? = when (reading) {
            is WeatherReading.Absent -> null
            is WeatherReading.Measured -> WeatherSnapshot(
                reading.temperature, reading.precipitation, reading.disaster,
            )
        }
    }
}

/**
 * 一条读数的两种状态，**没有第三种**（1203）。
 *
 * [Measured] 在类型上就要求气温＋降水两维齐（灾种可空＝确实没有灾种，不是没测到）；
 * 缺任何一维，整行档位就是编的。装配层拿到两个可空值时只许走 [fromParts]。
 */
internal sealed interface WeatherReading {

    /** 没测到。必须写清为什么，不许空着。 */
    data class Absent(val why: String) : WeatherReading {
        init {
            require(why.isNotBlank()) { "absent 必须写清为什么没有读数" }
        }
    }

    /** 测到了：气温与降水两维齐，才谈得上一行档位。灾种空＝没有灾种标签。 */
    data class Measured(
        val temperature: Temperature,
        val precipitation: Precipitation,
        val disaster: Disaster? = null,
    ) : WeatherReading

    companion object {
        /** 可空入参的唯一收口：缺一维就 Absent，绝不构造 Measured（1203 R3）。 */
        fun fromParts(
            temperature: Temperature?,
            precipitation: Precipitation?,
            disaster: Disaster? = null,
        ): WeatherReading = if (temperature != null && precipitation != null) {
            Measured(temperature, precipitation, disaster)
        } else {
            val missing = ArrayList<String>(2)
            if (temperature == null) missing += "气温"
            if (precipitation == null) missing += "降水"
            Absent("缺" + missing.joinToString("、") + "读数")
        }
    }
}

/**
 * 注入行的唯一出口（1203 规则③）：**有读数才出行**。
 * 装配层只许走这三个函数，不许自己拼默认值。
 */
internal object WeatherInject {

    /** 要注入的行：有读数 ⇒ 一行档位；没读数 ⇒ 空表。 */
    fun lines(reading: WeatherReading): List<String> =
        WeatherSnapshot.of(reading)?.let { listOf(it.line()) }.orEmpty()

    /** 缺读数时的显式标记（不是档位行）：只说「没有读数」，档名一个都不许带。 */
    fun absentLine(reading: WeatherReading): String? = when (reading) {
        is WeatherReading.Measured -> null
        is WeatherReading.Absent -> {
            val text = WeatherSnapshot.LINE_HEAD + " " + WeatherSnapshot.ABSENT_NOTE +
                "（" + reading.why + "）" + WeatherSnapshot.TAIL
            WeatherGuard.rejectShape(text)
            WeatherGuard.rejectNumeric(text)
            text
        }
    }

    /** 回执：永远恰好一行——有读数就是档位行，没读数就是 absent 行。 */
    fun receipt(reading: WeatherReading): String =
        lines(reading).firstOrNull() ?: absentLine(reading).orEmpty()
}
