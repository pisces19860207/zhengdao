// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十四批 · 对外出口：一条判定（[WeatherFinding]）与一行天候（[WeatherSnapshot]）。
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
 * 一行三维天候读数：气温档＋降水档＋灾种标签（可空，缺就 absent，不补默认灾种）。
 * 三个字段都是闭集枚举，构造即合法；对外只有 [line]。
 * 语义读法：热到哪一档 → 雨下到哪一档 → 挂了哪枚灾种标签（可与前两维组合）。
 */
internal data class WeatherSnapshot(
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

        /** 最低影响档：常温／无降水／无灾种。装配层拿不到读数时给的就是它。 */
        val CALM: WeatherSnapshot = WeatherSnapshot(
            temperature = Temperature.MILD,
            precipitation = Precipitation.NONE,
            disaster = null,
        )
    }
}
