// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十五批 · 三维的唯一真相表（表驱动，不是散在枚举里的字面量）：
// · [HUNGER_SIGNS] 四档现象；· [REST_STEPS] 歇多久回到哪一档；
// · [HUNGER_MARK] / [TIRED_MARK] 饿与累的分辨标记；· [FOREIGN_NAMES] 730/658 已占用的维度名。
//
// 本表的 init 是**构造期闸**：缺一档现象、缺一档歇回、歇回越档、危险信号不是恰好一档、
// 饿与累标记相交 —— 任何一条不成立，类就起不来。判据（R1–R5）再在外面兜一层读回，
// 两处都咬同一个真相，谁也不许拿默认值补齐。
package com.example.zhengdao.baopu.state.need

/** 三维的表驱动目录。全部只读，无 IO、无时钟、无随机。 */
internal object NeedCatalog {

    /**
     * 四档现象。饱也要给**看得见的现象**（肚子踏实／不找吃的），不留空档——
     * 「没有现象」也是一种现象，写空就分不出「真饱」与「没记」。
     */
    val HUNGER_SIGNS: Map<HungerTier, List<String>> = mapOf(
        HungerTier.FULL to listOf("肚子踏实", "不找吃的"),
        HungerTier.HUNGRY to listOf("肚子空响", "想吃东西"),
        HungerTier.VERY_HUNGRY to listOf("手抖", "发虚"),
        HungerTier.STARVING to listOf("冒虚汗", "站不起来"),
    )

    /** 某一档的现象；档不在表内返回空表（缺就 absent，不造默认现象）。 */
    fun signsOf(tier: HungerTier): List<String> = HUNGER_SIGNS[tier].orEmpty()

    /** 一行歇回：从哪一档起步、歇多久、回到哪一档。 */
    data class RestStep(val from: HungerTier, val to: HungerTier, val span: RecoverySpanTier)

    /**
     * 「歇多久回到哪一档」的四行。跨度越长，起点越深（单调），且必须往上走（from 比 to 更饿）。
     * 这是本单 RecoverySpanTier 的语义本体：档名只是这四个答案的短称。
     */
    val REST_STEPS: List<RestStep> = listOf(
        RestStep(HungerTier.HUNGRY, HungerTier.FULL, RecoverySpanTier.QUARTER),
        RestStep(HungerTier.VERY_HUNGRY, HungerTier.HUNGRY, RecoverySpanTier.HALF_DAY),
        RestStep(HungerTier.VERY_HUNGRY, HungerTier.FULL, RecoverySpanTier.FULL_DAY),
        RestStep(HungerTier.STARVING, HungerTier.FULL, RecoverySpanTier.SEVERAL_DAYS),
    )

    /** 某一跨度档的那一行；档不在表内即抛（表必须全覆，缺一档不许跑）。 */
    fun stepOf(span: RecoverySpanTier): RestStep = REST_STEPS.first { it.span == span }

    /** 饿的标记：手抖、想吃。 */
    val HUNGER_MARK: List<String> = listOf("手抖", "想吃")

    /** 累的标记：想躺。 */
    val TIRED_MARK: List<String> = listOf("想躺")

    /** 「不抖了」为危险信号的说明。不写度数、不写时长。 */
    const val DANGER_NOTE: String = "不再发抖不是好转，是危险信号"

    /**
     * 730 与 658 已占用的维度名。本包新声明的名字一个都不许撞进来（R4／夹具 F1）。
     * 这里只登记**名字**，不复制它们的档位与表。
     */
    val FOREIGN_NAMES: List<String> = listOf(
        "ThermalBand", "HumidityBand", "WindBand", // 730 局部温湿（与本单全身反应不同物）
        "BodyTempShift", "HeartRateBand", "SweatLevel", "Fatigue", "FluidAmount", // 658 轻生理
        "RecoveryTier", // impact 受击消退预算（与本单歇回跨度不同物）
    )

    init {
        // ① 现象表必须恰好覆盖四档，且每档非空。
        require(HUNGER_SIGNS.keys == HungerTier.entries.toSet()) {
            "现象表缺档：$HUNGER_SIGNS"
        }
        HUNGER_SIGNS.forEach { (tier, signs) ->
            require(signs.isNotEmpty()) { "「" + tier.label + "」没有现象：每档都要给看得见的现象" }
        }

        // ② 歇回表必须恰好覆盖四档，一行一档，不重不漏。
        require(REST_STEPS.size == RecoverySpanTier.COUNT) { "歇回行数不等于档数" }
        require(REST_STEPS.map { it.span }.toSet() == RecoverySpanTier.entries.toSet()) {
            "歇回表缺档或重复：$REST_STEPS"
        }
        REST_STEPS.forEach { step ->
            require(step.from.level > step.to.level) {
                "歇回必须往上走：「" + step.from.label + "」歇完不能退回「" + step.to.label + "」"
            }
        }

        // ③ 单调：跨度越长，起点越深、爬升越多。乱序即起不来。
        val bySpan = REST_STEPS.sortedBy { it.span.level }
        bySpan.zipWithNext().forEach { (a, b) ->
            require(b.from.level >= a.from.level) { "跨度更长却起点更浅：" + a.span.label + "→" + b.span.label }
            require(b.from.level - b.to.level >= a.from.level - a.to.level) {
                "跨度更长却爬升更少：" + a.span.label + "→" + b.span.label
            }
        }

        // ④ 危险信号恰好一档，且就是「不抖了」。
        val danger = ThermalResponse.DANGER_TIERS
        require(danger.size == 1) { "危险信号必须恰好一档，实际 " + danger.size + " 档" }
        require(danger.single() == ThermalResponse.NO_SHIVER) { "危险信号挂错了档" }

        // ⑤ 饿与累的标记不许相交：相交就分不出「把累写成饿」。
        require(HUNGER_MARK.intersect(TIRED_MARK.toSet()).isEmpty()) { "饿与累的标记相交" }

        // ⑥ 外来名册不许与本包三维同名（同批自查，R4 的构造期一半）。
        val own = listOf(
            HungerTier::class.java.simpleName,
            RecoverySpanTier::class.java.simpleName,
            ThermalResponse::class.java.simpleName,
        )
        own.forEach { name -> require(name !in FOREIGN_NAMES) { "本包维度名与 730／658 撞名：" + name } }
    }
}
