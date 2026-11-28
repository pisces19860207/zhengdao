// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 用户画像（用户层，**不进虚构世界模型**）。
//
// 三层边界（先写死；源码门禁 ProfileSourceAssertTest 逐条钉住）：
//   B1  state/ 创作包不 import 本包——本包是用户层唯一入口，创作包（persona/relation/…）看不见它；
//   B2  本包不读 persona / relation——八轴是**用户自己的**八轴，与角色人格八轴分命名空间（W1），
//       名字、字段、取值全部另起一套，不从角色人格推导；
//   B3  桥只许「用户行为 → 画像」单向——画像不写回任何创作包，也不写回角色人格。
//
// 本文件只放字段与形状：八轴三档（1 低 / 2 中 / 3 高）、观测时刻、冲突（显式二选一）。
// 没有聚合分、没有总分、没有隐式权重——W10「禁黑箱分数」在这里是类型上的：能存的只有逐轴档位。
//
// 零 Android / 零 IO / 零时钟：`now` 一律由调用方传入。
package com.example.zhengdao.baopu.state.profile

/** 用户价值观八轴（**用户层**；与角色人格的八轴不是同一套，也不许互相赋值）。 */
internal enum class UserValueAxis(val label: String) {
    FAMILY("家庭"),
    CAREER("事业"),
    FREEDOM("自由"),
    SECURITY("安稳"),
    INTIMACY("亲密"),
    FACE("面子"),
    MONEY("金钱"),
    FAITH("信念"),
}

/**
 * 一个轴上的**显式档位**：1 低 / 2 中 / 3 高。
 *
 * 只有三档、没有小数、没有权重系数——`why` 里要能原样写出「家庭 3」这种可核对的字样（W6/F9）。
 */
internal data class UserValueWeight(val axis: UserValueAxis, val level: Int) {
    init {
        require(level in MIN_LEVEL..MAX_LEVEL) { "价值观档位越界（1–3）：$level" }
    }

    /** 用于 `why` 的唯一写法：「家庭 3」。 */
    fun line(): String = "${axis.label} $level"

    companion object {
        const val MIN_LEVEL = 1
        const val MAX_LEVEL = 3
    }
}

/**
 * 一次价值观冲突：**必须由用户二选一**，系统不许自己拍（W9/F7）。
 *
 * @param options 恰好两个候选（两句人话，不是分数）
 * @param chosen 用户显式选的的那一项；null＝未决。生产代码没有任何函数能填这个字段——
 *   它只能从用户输入进来（构造参数），这是「不自己拍」的结构保证。
 */
internal data class UserValueConflict(
    val axis: UserValueAxis,
    val options: List<String>,
    val chosen: String? = null,
) {
    init {
        require(options.size == 2) { "冲突必须恰好两个选项：${options.size}" }
        require(options.none { it.isBlank() }) { "冲突选项不许为空" }
        require(chosen == null || chosen in options) { "选中的必须是给定选项之一：$chosen" }
    }

    /** 还没二选一 ⇒ 任何卡都不许弹（见 CardDecision）。 */
    val unresolved: Boolean get() = chosen == null
}

/**
 * 用户画像的价值观面（纯数据；持久化不在这里）。
 *
 * @param userWeights 八轴各一条，轴不许重复、不许缺（[UserValueAxis.entries] 全覆盖）
 * @param observedAtMs 最后一次观测时刻；超过 [STALE_DAYS] 天即「旧画像」（W8）
 * @param conflict 当前冲突（可空）；未决冲突优先于一切弹卡判断（W9）
 */
internal data class UserValues(
    val userWeights: List<UserValueWeight>,
    val observedAtMs: Long,
    val conflict: UserValueConflict? = null,
) {
    init {
        require(observedAtMs > 0L) { "画像观测时刻不合法：$observedAtMs" }
        require(userWeights.size == UserValueAxis.entries.size) {
            "八轴必须齐全：${userWeights.size}/${UserValueAxis.entries.size}"
        }
        require(userWeights.map { it.axis }.distinct().size == userWeights.size) { "八轴不许重复" }
    }

    /** 某轴的档位；八轴齐全，所以一定取得到。 */
    fun levelOf(axis: UserValueAxis): Int = userWeights.first { it.axis == axis }.level

    /** 档位最高的轴（同档取枚举序在前者，保证可复算）。 */
    fun top(): UserValueWeight = userWeights.maxWithOrNull(
        compareBy<UserValueWeight>({ it.level }, { -it.axis.ordinal }),
    ) ?: userWeights.first()

    /** 画像是否过期（**严格大于** 30 天；第 30 天当天还不算旧）。 */
    fun isStale(now: Long): Boolean = now - observedAtMs > STALE_DAYS * DAY_MS

    companion object {
        /** 先验纪律：TTL 30 天。 */
        const val STALE_DAYS = 30L
        const val DAY_MS = 24L * 60L * 60L * 1000L
    }
}
