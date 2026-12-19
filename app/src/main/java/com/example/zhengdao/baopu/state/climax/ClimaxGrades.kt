// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十四批 · 三因子档位与三态输出。全档位、零数值预测、零概率。
//
// ① 个体差异 ejacVariance：早／中／晚／难 —— 长期固有，来自人物设定，单场不可改；
// ② 偏好匹配 preferenceFit：−2 强烈排斥／−1 不喜欢／0 中性／+1 喜欢／+2 痴迷 ——
//    长期倾向，**不是**当下的愉悦（pleasure，归 781；781 未合 ⇒ absent(pending:781)）；
// ③ 情境调制：心理在场／关系信任／疲劳档（658 原枚举）／分心紧张／是否被迫。
// 三态输出：likely／possible／unlikely。
package com.example.zhengdao.baopu.state.climax

/**
 * ① 个体差异 ejacVariance：早／中／晚／难。长期固有，来自人物设定，单场不可改。
 * [weight] 只表档序倾向，不是概率或时长。
 */
internal enum class EjacVariance(val key: String, val label: String, val weight: Int) {
    EARLY("early", "早", 2),
    MID("mid", "中", 1),
    LATE("late", "晚", 0),
    DIFFICULT("difficult", "难", -2),
    ;

    /** 个体差异是人物设定，不因单场事件改写。 */
    val sceneMutable: Boolean get() = false

    companion object {
        const val COUNT = 4

        fun of(key: String): EjacVariance? = entries.firstOrNull { it.key == key }
    }
}

/**
 * ② 偏好匹配 preferenceFit：−2 强烈排斥／−1 不喜欢／0 中性／+1 喜欢／+2 痴迷。
 * 长期倾向；与 781 的 pleasure（当下愉悦）分属两轴，不许合成一个评价量。
 */
internal enum class PreferenceFit(val level: Int, val label: String) {
    STRONG_AVERSION(-2, "强烈排斥"),
    DISLIKE(-1, "不喜欢"),
    NEUTRAL(0, "中性"),
    LIKE(1, "喜欢"),
    OBSESSION(2, "痴迷"),
    ;

    companion object {
        const val COUNT = 5
        const val MIN = -2
        const val MAX = 2

        fun of(level: Int): PreferenceFit? = entries.firstOrNull { it.level == level }
    }
}

/** ③ 情境调制·心理在场。 */
internal enum class MentalPresence(val label: String, val weight: Int) {
    ABSENT("不在场", -1),
    PARTIAL("部分在场", 0),
    PRESENT("在场", 1),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** ③ 情境调制·关系信任。 */
internal enum class RelationTrust(val label: String, val weight: Int) {
    LOW("低信任", -1),
    MID("中等信任", 0),
    HIGH("高信任", 1),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** ③ 情境调制·分心紧张。 */
internal enum class DistractionTension(val label: String, val weight: Int) {
    NONE("无", 1),
    MILD("轻", 0),
    CLEAR("明显", -1),
    STRONG("强", -2),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** ③ 情境调制·是否被迫。 */
internal enum class Coercion(val label: String, val weight: Int) {
    FREE("非被迫", 0),
    FORCED("被迫", -3),
    ;

    companion object {
        const val COUNT = 2
    }
}

/** 三态输出：likely／possible／unlikely。不用概率；[rank] 只表档序（0..2）。 */
internal enum class ClimaxTriState(val id: String, val label: String, val rank: Int) {
    LIKELY("likely", "较可能", 2),
    POSSIBLE("possible", "可能", 1),
    UNLIKELY("unlikely", "不大可能", 0),
    ;

    companion object {
        const val COUNT = 3
        const val MAX_RANK = 2

        fun ofRank(rank: Int): ClimaxTriState =
            entries.first { it.rank == rank.coerceIn(0, MAX_RANK) }
    }
}

/** 依据链来源闭集：每条必须可指回 735／734／781／658。 */
internal enum class EvidenceSource(val batch: String) {
    E735("735"),
    E734("734"),
    E781("781"),
    E658("658"),
    ;

    companion object {
        const val COUNT = 4
        val BATCHES: Set<String> = entries.map { it.batch }.toSet()
    }
}

/** 判据结论三值。 */
internal enum class ClimaxCheckVerdict {
    PASS,
    HINT,
    DENY,
}

/** 引用件在场状态：present 或 absent(pending:<号>)。 */
internal data class PieceStatus(val batch: String, val status: String, val note: String) {
    fun cell(): String = "$batch=$status"
}