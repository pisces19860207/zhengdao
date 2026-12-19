// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十七批 · 档位枚举：基础六档（E1 齐）＋追加五档＋背景因素闭集。
// 全档位、零数值：label 只有中文档名，level 只表档序不是物理量（分钟、次数、分数）。
// 与 926 四类反射并列、不混（反射≠欲望）；不做医学；不给处置。
package com.example.zhengdao.baopu.state.erect

/** ① 不应期档。无/短/长/很长——与 926 反射勃起并列，反射≠欲望。 */
internal enum class RefractoryTier(val label: String, val level: Int) {
    NONE("无", 0),
    SHORT("短", 1),
    LONG("长", 2),
    VERY_LONG("很长", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "不应期必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "不应期档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): RefractoryTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("不应期档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ② 当次体力恢复档。短/中/长——只给档不给分钟数，默认短/中。
 * 禁「一枪倒」：一次即废不是默认档；这里三档都还是「会恢复」。
 */
internal enum class RecoveryTier(val label: String, val level: Int) {
    SHORT("短", 0),
    MEDIUM("中", 1),
    LONG("长", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "当次恢复必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "当次恢复档序必须 0..$LAST 连续" }
            require(SHORT.level == 0) { "当次恢复缺省必须是最短的「短」，不是「长」" }
        }

        fun of(level: Int): RecoveryTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("当次恢复档序越界：$level（只有 0..$LAST）")
    }
}

/** ③ 二次勃起档。快/中/慢/不成——个体差异，不写「强者才快」。 */
internal enum class SecondRoundTier(val label: String, val level: Int) {
    FAST("快", 0),
    MEDIUM("中", 1),
    SLOW("慢", 2),
    FAIL("不成", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "二次勃起必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "二次档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): SecondRoundTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("二次档序越界：$level（只有 0..$LAST）")
    }
}

/** ④a 压迫性胀痛档。无/隐/明显。 */
internal enum class PressureAcheTier(val label: String, val level: Int) {
    NONE("无", 0),
    FAINT("隐", 1),
    OBVIOUS("明显", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "胀痛必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "胀痛档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): PressureAcheTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("胀痛档序越界：$level（只有 0..$LAST）")
    }
}

/** ④b 干涸档。快/中/慢——只给快慢档不给分钟数。 */
internal enum class DrynessTier(val label: String, val level: Int) {
    FAST("快", 0),
    MEDIUM("中", 1),
    SLOW("慢", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "干涸必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "干涸档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): DrynessTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("干涸档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑤ 安全边界档。安全/需注意/危险——只写风险信号，不写「该怎么做」。 */
internal enum class SafetyBoundary(val label: String, val level: Int) {
    SAFE("安全", 0),
    CAUTION("需注意", 1),
    DANGER("危险", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "安全边界必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "安全边界档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): SafetyBoundary =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("安全边界档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑥ 轮次档（追加）。1 轮/2 轮/多轮——只作个体差异档，不是能力评价。 */
internal enum class RoundCountTier(val label: String, val level: Int) {
    ONE("1 轮", 0),
    TWO("2 轮", 1),
    MANY("多轮", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "轮次必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "轮次档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): RoundCountTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("轮次档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑦ 每轮递减档（追加）。几乎不变/略降/明显降——硬度与感受都可降（引 810 EHS、926）。 */
internal enum class DeclineTier(val label: String, val level: Int) {
    FLAT("几乎不变", 0),
    SLIGHT("略降", 1),
    OBVIOUS("明显降", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "每轮递减必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "递减档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): DeclineTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("递减档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ⑧ 次日状态档（原 multiDayTier 更正改名）。基本恢复/仍略疲/明显未恢复。
 * 默认＝基本恢复（睡一觉就回来了）；「明显未恢复」必须挂背景因素，否则红。
 */
internal enum class NextDayTier(val label: String, val level: Int) {
    RECOVERED("基本恢复", 0),
    SLIGHT_TIRED("仍略疲", 1),
    NOT_RECOVERED("明显未恢复", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "次日状态必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "次日档序必须 0..$LAST 连续" }
            require(RECOVERED.level == 0) { "次日缺省必须是最轻的「基本恢复」，不是「明显未恢复」" }
        }

        fun of(level: Int): NextDayTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("次日档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑨ 次日性欲档（与能力分字段）。低/常/高——「没兴致」≠「硬不起来」。 */
internal enum class NextDayLibido(val label: String, val level: Int) {
    LOW("低", 0),
    NORMAL("常", 1),
    HIGH("高", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "次日性欲必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "次日性欲档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): NextDayLibido =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("次日性欲档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑩ 次日能力档（与性欲分字段）。未恢复/略差/基本恢复。 */
internal enum class NextDayAbility(val label: String, val level: Int) {
    NOT_RECOVERED("未恢复", 0),
    SLIGHT("略差", 1),
    RECOVERED("基本恢复", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "次日能力必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "次日能力档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): NextDayAbility =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("次日能力档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * 背景因素闭集（E11）：次日「明显未恢复」必须挂其中之一，否则红。
 * 连续多轮/熬夜/压力/生病/年龄——只作解释性背景，不作诊断。
 */
internal enum class RecoveryFactor(val label: String) {
    MANY_ROUNDS("连续多轮"),
    SLEEP_DEPRIVED("熬夜/睡眠不足"),
    STRESS("压力大"),
    ILLNESS("生病"),
    AGE("年龄"),
    ;

    companion object {
        const val COUNT = 5
        val ALL: List<RecoveryFactor> = entries.toList()
    }
}
