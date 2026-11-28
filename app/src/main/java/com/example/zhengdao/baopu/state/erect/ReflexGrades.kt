// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十六批 · 六套枚举互不通兑：类别／频度／时长／察觉／消退／来源／libido。
// 全档位、零数值：label 只有中文档名，level 只表档序不是物理量（次数、分钟数）。
package com.example.zhengdao.baopu.state.erect

/** ① 四类反射性勃起。夜勃醒来才知、晨勃起身自消、尿勃排尿消退、摩擦紧衣久坐。 */
enum class ReflexKind(val label: String, val level: Int) {
    NOCTURNAL("夜勃", 0),
    MORNING("晨勃", 1),
    BLADDER("尿勃", 2),
    FRICTION("摩擦", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "反射性勃起必须恰好四类" }
            require(entries.map { it.level } == (0..LAST).toList()) {
                "四类档序必须 0..$LAST 连续"
            }
        }

        fun of(level: Int): ReflexKind =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("反射类别档序越界：$level（只有 0..$LAST）")
    }
}

/** ② 频度档：只给频度不给次数（不说「每晚几次」）。 */
enum class FrequencyTier(val label: String, val level: Int) {
    RARE("少见", 0),
    SOMETIMES("时有", 1),
    OFTEN("常见", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "频度必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "频度档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): FrequencyTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("频度档序越界：$level（只有 0..$LAST）")
    }
}

/** ③ 时长档：只给时长档不给分钟数（不说「持续几分钟」）。 */
enum class DurationTier(val label: String, val level: Int) {
    BRIEF("短暂", 0),
    MODERATE("中等", 1),
    LONG("较长", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "时长必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "时长档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): DurationTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("时长档序越界：$level（只有 0..$LAST）")
    }
}

/** ④ 察觉档：什么时候察觉到。夜勃只许「未察觉／醒来才知」，不许「当时察觉」。 */
enum class NoticedTier(val label: String, val level: Int) {
    UNNOTICED("未察觉", 0),
    ON_WAKE("醒来才知", 1),
    AFTER_ACTIVITY("活动后自消", 2),
    AFTER_VOID("排尿后消退", 3),
    DURING("当时察觉", 4),
    ;

    companion object {
        const val COUNT = 5
        const val LAST = 4
        /** 夜勃允许的察觉档：醒来才知道，不可能逐次察觉。 */
        val NOCTURNAL_ALLOWED: Set<NoticedTier> = setOf(UNNOTICED, ON_WAKE)

        init {
            require(entries.size == COUNT) { "察觉必须恰好五档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "察觉档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): NoticedTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("察觉档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑤ 消退触发档：尿勃必须「排尿后消退」，不许笼统「自行消退」了事。 */
enum class ResolutionTier(val label: String, val level: Int) {
    SPONTANEOUS("自行消退", 0),
    AFTER_ACTIVITY("活动后消退", 1),
    AFTER_VOID("排尿后消退", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "消退触发必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "消退档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): ResolutionTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("消退档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ⑥ 来源闭集：性欲一条、四类反射各一条、未指明一条。
 * [isReflexive] 对 SEXUAL 为假，其余为真——「未指明」按反射性处理，绝不脑补成性欲。
 */
enum class ErectionSource(val label: String, val level: Int) {
    SEXUAL("性欲", 0),
    NOCTURNAL("夜勃", 1),
    MORNING("晨勃", 2),
    BLADDER("尿勃", 3),
    FRICTION("摩擦", 4),
    UNSPECIFIED("未指明", 5),
    ;

    companion object {
        const val COUNT = 6
        const val LAST = 5

        init {
            require(entries.size == COUNT) { "来源必须恰好六值" }
            require(entries.map { it.level } == (0..LAST).toList()) { "来源档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): ErectionSource =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("来源档序越界：$level（只有 0..$LAST）")
    }

    /** 缺来源按反射：只有 SEXUAL 不算反射，其余（含 UNSPECIFIED）都算。 */
    fun isReflexive(): Boolean = this != SEXUAL
}

/**
 * ⑦ libido 状态四档：未证明（默认）／无／低／有。
 * UNKNOWN 档序最小、是缺省值——默认方向必须反，不是「有」。
 * libido 与反射性勃起分离：低性欲也照常有夜勃晨勃（F6/F8）。
 */
enum class LibidoTier(val label: String, val level: Int) {
    UNKNOWN("未证明", 0),
    ABSENT("无", 1),
    LOW("低", 2),
    PRESENT("有", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "libido 必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "libido 档序必须 0..$LAST 连续" }
            require(UNKNOWN.level == 0) { "libido 缺省必须是最小的 UNKNOWN（未证明），不是「有」" }
        }

        fun of(level: Int): LibidoTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("libido 档序越界：$level（只有 0..$LAST）")
    }
}
