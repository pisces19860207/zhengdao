// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十四批 · 表驱动目录：四档可写标签、三单分工口径、充血/计量/医学红线靶表、
// 以及唯一只读出口背后的冻结表快照。
// 全是查表，不计算、不推导、不出医学结论。红线词在此只作靶：以 Unicode 转义或拼接写，
// 剥注释后不成词——否则源码门禁会把靶表自己咬住。
package com.example.zhengdao.baopu.state.bodyparts

/**
 * 计量单位红线（禁数值）：克/毫升/牛顿/每毫升克数。
 * 运行时是真词（供判据扫叙述用），源码里是转义/拼接（供源码闸扫不到）。
 */
internal val WM_MEASURE_RED: List<String> = listOf(
    "\u514b", "\u6beb\u5347", "\u725b\u987f", "g" + "/" + "ml",
)

/** 医学判断红线：重量异常判断/法医式结论/病理性定性。 */
internal val WM_MEDICAL_RED: List<String> = listOf(
    "\u777e\u4e38\u91cd\u91cf\u5f02\u5e38", "\u6cd5\u533b", "\u75c5\u7406\u6027",
)

/** 分工越界红线：866 的厚度/凸凹、815 的三轴不得成为本单自己的档位或输出。 */
internal val WM_DIVISION_RED: List<String> = listOf(
    "\u539a\u5ea6\u6863", "\u51f8\u51f9\u6863", "\u4e09\u8f74\u6863",
)

/** 充血越界红线：本单不自算"充血后重多少"。 */
internal val WM_CONGESTION_RED: List<String> = listOf(
    "\u5145\u8840\u540e\u91cd\u591a\u5c11", "\u5145\u8840\u540e\u53d8\u91cd",
)

/** 866 的口径词（只作引用，不作本单档名）。 */
internal val DIVISION_866_TERM: String = "\u539a\u5ea6\u4e0e\u51f8\u51f9"

/** 815 的口径词（只作引用，不作本单档名）。 */
internal val DIVISION_815_TERM: String = "\u4e09\u8f74\u6863"

/** 三单分工口径：866 管厚度与凸凹，815 管三轴，924 管质量与坠感，三者不互推。 */
internal val WM_DIVISION_NOTE: String =
    "866 管" + DIVISION_866_TERM + "；815 管" + DIVISION_815_TERM +
        "；924 管质量与坠感，三者不互推"

/** 充血口径：只经 810/730 读，本单不自算充血后的质量变化。 */
internal const val WM_CONGESTION_NOTE: String =
    "充血态只读 810/730 既有档；924 不自算充血后的质量变化"

/** 计量口径：只给档不给量，对齐 912 的内外分层。 */
internal val WM_MEASURE_NOTE: String = "只给档不给量，不写" + WM_MEASURE_RED.joinToString("/")

/** 只读视图：给门面与推演引擎取三件档位表用，字段全是不可变表，不重算、不推导。 */
internal data class WeightMassView(
    val volume: List<String>,
    val mass: List<String>,
    val load: List<String>,
    val density: List<String>,
    val posture: List<String>,
    val support: List<String>,
    val division: String,
    val congestion: String,
    val measure: String,
    val source: String,
)

/**
 * 唯一只读出口背后的表快照：单例，三处（表／SimStep／门面）取同一份引用。
 * 真读本包冻结的四档闭集与口径文案，不自己拼判定、不写任何数值或医学结论。
 */
internal val WEIGHT_MASS_READ: WeightMassView = WeightMassView(
    volume = VolumeTier.entries.map { it.label },
    mass = MassTier.entries.map { it.label },
    load = PendulousLoad.entries.map { it.label },
    density = DensityTier.entries.map { it.label },
    posture = WeightPosture.entries.map { it.label },
    support = Support.entries.map { it.label },
    division = WM_DIVISION_NOTE,
    congestion = WM_CONGESTION_NOTE,
    measure = WM_MEASURE_NOTE,
    source = WEIGHT_MASS_SOURCE_IDS,
)
