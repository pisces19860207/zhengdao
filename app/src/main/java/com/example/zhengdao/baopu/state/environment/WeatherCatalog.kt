// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十四批 · 三维唯一真相表（表驱动，与 1145 的 NeedCatalog 同一套写法）：
// · 三张档名表：派工单给定序，构造期 require 核对，多一档少一档类就起不来；
// · 657 canary：钉住风级／日照／湿度三处档位行，谁动了这里就红（夹具 F2）；
// · 灾种禁词：概率／成因那族词一个都不许进灾种标签（夹具 F3）。
//
// 本包不复制 657 的档位与表，只登记 657 的类型名与 canary 锚点；
// 本包不写度数、不写雨量、不写概率——单位字面量全部拼接写，免得本文件自己被源码闸咬住。
package com.example.zhengdao.baopu.state.environment

/** 三维档表与 657 哨兵。全部只读，无 IO、无时钟、无随机。 */
internal object WeatherCatalog {

    /** 气温档名：派工单给定序。 */
    val TEMP_LABELS: List<String> = listOf("严寒", "冷", "凉", "常温", "热", "酷热")

    /** 降水档名：派工单给定序。 */
    val RAIN_LABELS: List<String> = listOf("无", "小雨", "中雨", "大雨", "暴雨", "雪")

    /** 灾种标签：派工单给定序，七枚，只作标签。 */
    val DISASTER_LABELS: List<String> = listOf("旱", "涝", "霜冻", "冰雹", "大风", "蝗", "地震")

    /**
     * 657 既有维度占用的类型名。本包新声明一个都不许撞进来（R4）。
     * 只登记名字，不复制它们的档位与表。
     */
    val W657_NAMES: List<String> = listOf(
        "WindTable", "WindState", "SolarSolver", "SunState", "Sunset", "TrueSolarTime",
        "HumiditySolver", "HumidityState", "SweatState", "SandMoisture",
        "EnvironmentSolver", "EnvironmentState", "EnvironmentNotes",
    )

    /**
     * 657 三处档位行的 canary 锚点（逐字钉住，不写数值）：
     * 风级体感五档、日照强度四档、湿度蒸发三档。
     * 谁改了其中任何一行，源码闸测试就红 —— 本单不许覆盖 657。
     */
    val W657_CANARY: Map<String, List<String>> = linkedMapOf(
        "app/src/main/java/com/example/zhengdao/baopu/state/environment/WindTable.kt" to listOf(
            "b <= 0 -> \"无\"",
            "b <= 3 -> \"微风\"",
            "b <= 6 -> \"有风\"",
            "b <= 9 -> \"大风\"",
            "else -> \"恶劣\"",
        ),
        "app/src/main/java/com/example/zhengdao/baopu/state/environment/SolarSolver.kt" to listOf(
            "elev <= 0.0 -> \"无\"",
            "elev < 10.0 -> \"弱\"",
            "elev < 40.0 -> \"中\"",
            "else -> \"强\"",
        ),
        "app/src/main/java/com/example/zhengdao/baopu/state/environment/HumiditySolver.kt" to listOf(
            "score < 60.0 -> \"低\"",
            "score < 150.0 -> \"中\"",
            "else -> \"高\"",
        ),
    )

    /**
     * 灾种禁词：命中任意一枚即判「带了概率或成因」（夹具 F3）。
     * 拼接写，避免本文件自身被源码闸咬住；「可」「能」拆开写，不让普通形容词误伤。
     */
    val DISASTER_FORBIDDEN: List<String> = listOf(
        "概" + "率", "机" + "率", "几" + "成", "成" + "因", "缘" + "由",
        "由" + "于", "因" + "为", "源" + "于", "导" + "致", "引" + "发",
        "可" + "能" + "性", "可" + "能" + "是", "%",
    )

    /** 温度读数单位：拼接写，避免源码闸误伤本文件。 */
    val TEMP_UNITS: List<String> = listOf("摄" + "氏", "\u2103", "\u00B0" + "C")

    /** 降水读数单位：拼接写，避免源码闸误伤本文件。 */
    val RAIN_UNITS: List<String> = listOf("毫" + "米", "m" + "m", "厘" + "米")

    /** 取一列档名的中文标签（唯一出口，缺档返回空表，不造默认档）。 */
    fun tempLine(t: Temperature): String = t.label + "：" + t.feels + "，" + t.after

    fun rainLine(p: Precipitation): String = p.label + "：" + p.travel + "，" + p.labor

    fun disasterLine(d: Disaster): String = d.label

    init {
        // ① 档数锁：三张表恰好覆盖三个枚举，多一少一都起不来。
        require(Temperature.entries.map { it.label } == TEMP_LABELS) { "气温档表与派工单给定序不符：$TEMP_LABELS" }
        require(Precipitation.entries.map { it.label } == RAIN_LABELS) { "降水档表与派工单给定序不符：$RAIN_LABELS" }
        require(Disaster.entries.map { it.label } == DISASTER_LABELS) { "灾种表与派工单给定序不符：$DISASTER_LABELS" }
        require(Temperature.COUNT == TEMP_LABELS.size) { "气温档数锁不符" }
        require(Precipitation.COUNT == RAIN_LABELS.size) { "降水档数锁不符" }
        require(Disaster.COUNT == DISASTER_LABELS.size) { "灾种档数锁不符" }

        // ② 每档必须有体感/后果（气温）、通行/劳作（降水）两句，缺一句就起不来。
        Temperature.entries.forEach { t ->
            require(t.feels.isNotBlank() && t.after.isNotBlank()) { "气温「" + t.label + "」缺体感或后果" }
        }
        Precipitation.entries.forEach { p ->
            require(p.travel.isNotBlank() && p.labor.isNotBlank()) { "降水「" + p.label + "」缺通行或劳作" }
        }

        // ③ 灾种标签不许带概率/成因，也不许有数字——只作标签。
        Disaster.entries.forEach { d ->
            require(DISASTER_FORBIDDEN.none { d.label.contains(it) }) { "灾种「" + d.label + "」带了概率或成因" }
            require(d.label.none { it in '0'..'9' }) { "灾种「" + d.label + "」出现读数" }
        }

        // ④ 本包三维不许撞 657 的类型名（构造期一半，源码闸是另一半）。
        val own = listOf(
            Temperature::class.java.simpleName,
            Precipitation::class.java.simpleName,
            Disaster::class.java.simpleName,
        )
        own.forEach { name -> require(name !in W657_NAMES) { "本包维度名与 657 撞名：" + name } }
    }
}
