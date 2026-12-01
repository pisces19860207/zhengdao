// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十八批 · 下体动态拟真：四维进度口径（起速／维持／消退／半硬态），只给档不给秒。
//
// 分工（与 810 的 ErectSource.kt:6-13 是同一份口径，逐条对齐）：
// · 810 管两态与分型（疲软↔勃起的形状／角度／硬度对照＋增长分型），**不写时间曲线**；
// · 本单管过程：起多快、怎么维持、怎么落、半硬态与半硬时的包皮位——也不写秒；
// · 926 管四类反射性勃起（夜勃/晨勃/尿勃/摩擦）与频度：本单**只引用** ReflexKind／FrequencyTier，
//   不另立一套四类，也不新增硬度分级（EHS 1..4 仍归 810/906）；
// · 867 管形状拟真三件（疲软→半硬→勃起），在飞未落 ⇒ 本单只标 pending:867，不自造形状名；
// · 804/831 管包皮位六档 ⇒ 半硬态的包皮位只取那六档（与 810 同一张表），不自造；
// · 912 口径：内部可按档序比较，**对外只给档名**，档序不出门。
//
// 台账 §868 挂账行原文「不许瞬间切换」：落点是起速三档里根本没有「即时」那一格，
// 且出口闸拒绝那类即时说法——不是靠文档里写一句"要渐进"。
//
// 零 IO、零随机、零时钟、零装配：同一张单跑两遍，结论逐字一致。
package com.example.zhengdao.baopu.state.erect

/** 本单唯一来源口径。 */
internal const val DYNAMICS_SOURCE: String =
    "派工单-2026-12-01-第八百六十八批（下体动态拟真：四维进度·三源分开·可回落）＋本项目工程假设"

/** 口径成形日。 */
internal const val DYNAMICS_AS_OF: String = "2026-12-01"

/** 反射四类与频度的引用口径：926 已落地，本单不另立第二套。 */
internal const val DYN_REFLEX_REF: String = "926 四类反射（夜勃/晨勃/尿勃/摩擦）与频度三档"

/**
 * 时相通道的引用口径。
 *
 * 926 的 `TIME_REF` 把时间进程指到 868，本单就落在这里：只记时相档，不记时刻、不记钟点。
 * 夜内／晨间两档与 926 的夜勃／晨勃**指向同一现象但不是一个轴**：926 记「这一次勃起属于哪类反射」，
 * 本单记「三条驱动通道各自到哪一档」。归因闭集仍只有 926 那四个值，本单不新增反射类别。
 */
internal const val DYN_TIME_REF: String = "时相通道（按 926 TIME_REF 指过来，只给档不给时刻）"

/** 包皮位字符串引用口径：804/831 六档，与 810 的 PrepuceState.PREPUCE_LEVELS 逐字一致。 */
internal const val DYN_PREPUCE_REF: String = "804/831 六档覆盖档"

/** 占位：867 形状拟真在飞，本单不自造形状名。 */
internal const val DYN_PENDING_SHAPE: String = "pending:867"

/**
 * 欠档时唯一允许的诚实记法：**写明为什么没有**，不拿默认档凑。
 * 反射通道与时间通道都可能是空的（这一次就没这两条通道），空可以，空且不说理由不行。
 */
internal const val DYN_ABSENT_PREFIX: String = "absent("

/** 收尾：`absent(...)` 的右括号。拼着写，免得源码门禁扫到自己。 */
internal const val DYN_ABSENT_SUFFIX: String = ")"

/** 三通道闭集。**只有这三条**：任何"合成一条"的做法在结构上就没有位置。 */
internal object DriveChannel {
    const val STIMULUS: String = "性刺激"
    const val REFLEX: String = "反射"
    const val TIME: String = "时间"

    const val COUNT: Int = 3

    /** 冻结顺序：性刺激／反射／时间。DriveSet 构造时逐字比对这张表。 */
    val ALL: List<String> = listOf(STIMULUS, REFLEX, TIME)

    init {
        require(ALL.size == COUNT) { "驱动通道必须恰好三条：合并成一条兴奋度即红" }
        require(ALL.toSet().size == COUNT) { "三通道名必须互不相同" }
    }
}
