// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十三批 · 人格 values/states → SNN 特征档的**档位映射表**（唯一真源）。
//
// 红线（派工单 933 追加判据①）：人格进网络前必须落成**档位映射表**，不许直接塞连续值。
// 所以这里只收离散输入（values 的 1..3 档、states 的枚举序），返回 0..3 档；
// 没有 Double/Float 参数、没有归一化公式、没有可调系数。
package com.example.zhengdao.baopu.brain

/** 人格档位映射表：每条表都是显式 int 数组，下标即输入档/枚举序。 */
internal object PersonaTierMap {

    /** values 八轴单轴 level（1 低 / 2 中 / 3 高）→ SNN 特征档（0..3）。下标 0 不用。 */
    private val VALUE_LEVEL_TO_TIER = intArrayOf(0, 1, 2, 3)

    /** states 压力枚举序（0=LOW / 1=MEDIUM / 2=HIGH）→ 特征档。 */
    private val PRESSURE_TO_TIER = intArrayOf(0, 1, 3)

    /** states 心境枚举序（0=CALM / 1=TIRED / 2=IRRITABLE）→ 特征档。 */
    private val MOOD_TO_TIER = intArrayOf(0, 1, 2)

    /** states 时间预算枚举序（0=PLENTY / 1=TIGHT / 2=NONE）→ 特征档。 */
    private val BUDGET_TO_TIER = intArrayOf(0, 1, 2)

    /** values 档位（1..3）→ 特征档（0..3）；越界当场红。 */
    fun valueTier(level: Int): Int {
        require(level in 1 until VALUE_LEVEL_TO_TIER.size) { "values 档位只收 1..3，收到 $level" }
        return VALUE_LEVEL_TO_TIER[level]
    }

    /** states 三轴的映射表逐条取值，取其中最高档（不合成连续分）。 */
    fun stateTier(pressureOrdinal: Int, moodOrdinal: Int, budgetOrdinal: Int): Int {
        require(pressureOrdinal in PRESSURE_TO_TIER.indices) { "压力枚举序越界：$pressureOrdinal" }
        require(moodOrdinal in MOOD_TO_TIER.indices) { "心境枚举序越界：$moodOrdinal" }
        require(budgetOrdinal in BUDGET_TO_TIER.indices) { "时间预算枚举序越界：$budgetOrdinal" }
        return maxOf(
            PRESSURE_TO_TIER[pressureOrdinal],
            MOOD_TO_TIER[moodOrdinal],
            BUDGET_TO_TIER[budgetOrdinal],
        )
    }

    /** 表读数快照（测试/报告逐字引用，防表被悄悄改宽或改值）。 */
    fun tableSnapshot(): String =
        "values=${VALUE_LEVEL_TO_TIER.joinToString(",")}" +
            "|pressure=${PRESSURE_TO_TIER.joinToString(",")}" +
            "|mood=${MOOD_TO_TIER.joinToString(",")}" +
            "|budget=${BUDGET_TO_TIER.joinToString(",")}"
}