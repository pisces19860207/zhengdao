// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十五批 · 身体尺寸短时波动：三档闭集 + 驱动档 + 部位闭集。
//
// 为什么单开一包：身高体重在真实里不是常数——晨高晚低、当日体重浮动、久站局部略肿。
// 这是**当天**的浮动，不是有史以来的发育（939 的五维）也不是长期体格（815/920）。
// 三条边界写死在这里，后面每一件都照它走：
// · 只给档，不给任何量与单位（912 口径：内部可连续，外部只给档）；
// · 三档各 0–2，档序只表强弱，不是量测值；
// · 部位只有小腿／踝／手指三处，脸等部位不在闭集里。
package com.example.zhengdao.baopu.state.bodyparts

/** 本单唯一来源口径。对外每条结论都引用它，不许出处不明。 */
const val DIURNAL_SOURCE: String =
    "派工单-2026-11-28-第九百二十五批（身体尺寸短时波动）＋本项目工程假设"

/** 口径成形日：档位定义与夹具都以这一天为准。 */
const val DIURNAL_AS_OF: String = "2026-11-28"

/** 身高当日浮动 0–2：无／略低／明显低。档序只表强弱，不写任何长度口径。 */
enum class StatureShift(val level: Int, val label: String) {
    NONE(0, "无"),
    SLIGHT(1, "略低"),
    MARKED(2, "明显低"),
    ;

    companion object {
        const val LAST = 2

        fun of(level: Int): StatureShift = entries[level.coerceIn(0, LAST)]
    }
}

/** 体重当日浮动 0–2：无／略增／明显增。档序只表强弱，不写任何重量口径。 */
enum class WeightShift(val level: Int, val label: String) {
    NONE(0, "无"),
    SLIGHT(1, "略增"),
    MARKED(2, "明显增"),
    ;

    companion object {
        const val LAST = 2

        fun of(level: Int): WeightShift = entries[level.coerceIn(0, LAST)]
    }
}

/** 局部浮肿 0–2：无／略肿／明显肿。只记外观档，不下任何医学结论。 */
enum class SwellingTier(val level: Int, val label: String) {
    NONE(0, "无"),
    SLIGHT(1, "略肿"),
    MARKED(2, "明显肿"),
    ;

    companion object {
        const val LAST = 2

        fun of(level: Int): SwellingTier = entries[level.coerceIn(0, LAST)]
    }
}

/** 当日已站立时长档 0–2（短／久／很长）。只给档，不给时长数值。 */
enum class StandingBand(val level: Int, val label: String) {
    BRIEF(0, "短"),
    LONG(1, "久"),
    EXTENDED(2, "很长"),
    ;

    companion object {
        const val LAST = 2
    }
}

/** 当日负重档 0–2（无／轻／重）。只给档，不给重量数值。 */
enum class LoadBand(val level: Int, val label: String) {
    NONE(0, "无"),
    LIGHT(1, "轻"),
    HEAVY(2, "重"),
    ;

    companion object {
        const val LAST = 2
    }
}

/**
 * 当日事件闭集六值：进食／饮水／出汗／排尿／休息／睡眠。
 * ①②④ 的驱动只从这里取；前四类对齐 780 三液的事件口径、806 的体液来路口径，
 * 后两类是恢复事件。本单不 import 那两包，只在口径上对齐。
 */
enum class DiurnalEvent(val label: String) {
    MEAL("进食"),
    DRINK("饮水"),
    SWEAT("出汗"),
    URINATE("排尿"),
    REST("休息"),
    SLEEP("睡眠"),
    ;

    companion object {
        const val COUNT = 6

        /** 恢复事件三类：休息／睡眠／排尿后必降档，不许「永远肿着」。 */
        val RECOVERY: Set<DiurnalEvent> = setOf(REST, SLEEP, URINATE)
    }
}

/** 浮肿可记的三处部位。闭集之外（脸等）构造即拒。 */
enum class SwellingSite(val label: String) {
    CALF("小腿"),
    ANKLE("踝"),
    FINGER("手指"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** 日内时点两值：晨／晚。只用来做双向断言，不挂时钟。 */
enum class DayMoment(val label: String) {
    MORNING("晨"),
    EVENING("晚"),
    ;

    companion object {
        const val COUNT = 2
    }
}
