// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链 v0 档位：四段链（唤起→平台→泄精→射出）＋消退/不应期尾段，
// 每段只给 0–3 档；三态（能/不能/不定）无概率；变体闭集（常态／早泄／无手射／流精软着射／梦遗）。
// 与 810/868/730/780/1379 分列：本文件不定义硬度、增长分型、四维动态、节拍、黏稠或液体属性。
package com.example.zhengdao.baopu.state.ejaculation

/** 段档共契约：level 只表档序（0–3），不是任何物理量测值。 */
internal interface StageGradeValue {
    val level: Int
    val label: String
}

/** 四段链的四个段位（固定顺序，不按数据决定先后）。消退/不应期是链尾，另见 [RecoveryGrade]。 */
internal enum class ChainStage(val id: String, val label: String, val order: Int) {
    AROUSAL("arousal", "唤起", 0),
    PLATEAU("plateau", "平台", 1),
    EMISSION("emission", "泄精", 2),
    EXPULSION("expulsion", "射出", 3),
    ;

    fun basis(): String = when (this) {
        AROUSAL -> BASIS_AROUSAL
        PLATEAU -> BASIS_PLATEAU
        EMISSION -> BASIS_EMISSION
        EXPULSION -> BASIS_EXPULSION
    }

    companion object {
        const val COUNT = 4

        init {
            require(entries.size == COUNT) { "射精链必须恰好四段" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "四段顺序必须连续" }
        }

        fun of(order: Int): ChainStage =
            entries.firstOrNull { it.order == order }
                ?: throw IllegalArgumentException("段序越界：$order（只有 0..3）")
    }
}

/** ① 唤起档 0–3：静息／初起／渐起／高唤起。 */
internal enum class ArousalGrade(override val level: Int, override val label: String) : StageGradeValue {
    NONE(0, "静息"),
    START(1, "初起"),
    RISING(2, "渐起"),
    HIGH(3, "高唤起"),
    ;

    companion object {
        const val COUNT = 4
        const val MAX = 3

        init {
            require(entries.size == COUNT) { "唤起档必须恰好四档" }
            require(entries.map { it.level } == (0..MAX).toList()) { "唤起档序必须 0..$MAX" }
        }

        fun of(level: Int): ArousalGrade =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("唤起档越界：$level（只有 0..$MAX）")
    }
}

/** ② 平台档 0–3：未至平台／初入平台／稳定平台／平台顶峰。 */
internal enum class PlateauGrade(override val level: Int, override val label: String) : StageGradeValue {
    NOT_REACHED(0, "未至平台"),
    ENTERING(1, "初入平台"),
    STEADY(2, "稳定平台"),
    CREST(3, "平台顶峰"),
    ;

    companion object {
        const val COUNT = 4
        const val MAX = 3

        init {
            require(entries.size == COUNT) { "平台档必须恰好四档" }
            require(entries.map { it.level } == (0..MAX).toList()) { "平台档序必须 0..$MAX" }
        }

        fun of(level: Int): PlateauGrade =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("平台档越界：$level（只有 0..$MAX）")
    }
}

/** ③ 泄精档 0–3：未泄精／初泄／明显泄精／泄精完成。 */
internal enum class EmissionGrade(override val level: Int, override val label: String) : StageGradeValue {
    NONE(0, "未泄精"),
    START(1, "初泄"),
    CLEAR(2, "明显泄精"),
    COMPLETE(3, "泄精完成"),
    ;

    companion object {
        const val COUNT = 4
        const val MAX = 3

        init {
            require(entries.size == COUNT) { "泄精档必须恰好四档" }
            require(entries.map { it.level } == (0..MAX).toList()) { "泄精档序必须 0..$MAX" }
        }

        fun of(level: Int): EmissionGrade =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("泄精档越界：$level（只有 0..$MAX）")
    }
}

/** ④ 射出档 0–3：未射出／渗出拉丝／连续流出／节律喷射。只讲形态，不讲量、黏稠或时长。 */
internal enum class ExpulsionGrade(override val level: Int, override val label: String) : StageGradeValue {
    NONE(0, "未射出"),
    SEEP(1, "渗出拉丝"),
    FLOW(2, "连续流出"),
    JET(3, "节律喷射"),
    ;

    companion object {
        const val COUNT = 4
        const val MAX = 3

        init {
            require(entries.size == COUNT) { "射出档必须恰好四档" }
            require(entries.map { it.level } == (0..MAX).toList()) { "射出档序必须 0..$MAX" }
        }

        fun of(level: Int): ExpulsionGrade =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("射出档越界：$level（只有 0..$MAX）")
    }
}

/** 链尾 消退／不应期档 0–3：未消退／回落／不应期／消退。与 868 的勃起消退型分列。 */
internal enum class RecoveryGrade(override val level: Int, override val label: String) : StageGradeValue {
    NONE(0, "未消退"),
    FADING(1, "回落"),
    REFRACTORY(2, "不应期"),
    RESOLVED(3, "消退"),
    ;

    companion object {
        const val COUNT = 4
        const val MAX = 3

        init {
            require(entries.size == COUNT) { "消退/不应期档必须恰好四档" }
            require(entries.map { it.level } == (0..MAX).toList()) { "消退/不应期档序必须 0..$MAX" }
        }

        fun of(level: Int): RecoveryGrade =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("消退/不应期档越界：$level（只有 0..$MAX）")
    }
}

/** 三态：能／不能／不定。不给概率；默认不定（缺省方向反）。 */
internal enum class ThreeState(val label: String, val level: Int) {
    CAN("能", 0),
    CANNOT("不能", 1),
    UNCERTAIN("不定", 2),
    ;

    companion object {
        const val COUNT = 3
        val DEFAULT: ThreeState = UNCERTAIN

        init {
            require(entries.size == COUNT) { "三态必须恰好三个" }
        }

        fun of(level: Int): ThreeState =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("三态档越界：$level（只有 0..2）")
    }
}

/** 变体闭集：各是一种变体，不合并成一种。 */
internal enum class EjaculationVariant(val id: String, val label: String, val sourceRef: String) {
    TYPICAL("typical", "常态", SRC_SEPARATION),
    PREMATURE("premature", "早泄", SRC_PREMATURE),
    HANDS_FREE("handsFree", "无手射", SRC_HANDS_FREE),
    SOFT_FLOW("softFlow", "流精/软着射", SRC_SOFT_FLOW),
    NOCTURNAL("nocturnal", "梦遗", SRC_NOCTURNAL),
    ;

    companion object {
        const val COUNT = 5

        init {
            require(entries.size == COUNT) { "射精链变体必须恰好五种" }
        }

        fun of(id: String): EjaculationVariant =
            entries.firstOrNull { it.id == id }
                ?: throw IllegalArgumentException("未知射精链变体：$id")
    }
}

/** 勃起范围：只做字符串标签引用 EHS 对应形态，不重立刻度（810/906 是正主）。 */
internal enum class ErectionScope(val label: String) {
    FLACCID("疲软"),
    SEMI("半勃"),
    FULL("全勃"),
    UNSPECIFIED("未给"),
}

/** 触碰方式：无手射等变体用它区分，不与硬度互推。 */
internal enum class ContactMode(val label: String) {
    TOUCH("触碰"),
    NO_TOUCH("不碰阴茎"),
    UNSPECIFIED("未给"),
}

/** 场景：梦遗须在睡眠场景（清醒可醒来发现，但射精发生在睡眠中）。 */
internal enum class ContextMode(val label: String) {
    AWAKE("清醒"),
    SLEEP("睡眠"),
    UNSPECIFIED("未给"),
}

/** 射精／高潮／不应期默认耦合，解耦为特例（00-00-男性-生理总纲.txt:54）。 */
internal enum class CouplingState(val label: String) {
    COUPLED("默认耦合"),
    ORGASM_SEPARATE("高潮与射精分离"),
    REFRACTORY_SEPARATE("不应期与射精分离"),
    BOTH_SEPARATE("两者皆分离"),
    ;

    val orgasmCoupled: Boolean get() = this == COUPLED || this == REFRACTORY_SEPARATE
    val refractoryCoupled: Boolean get() = this == COUPLED || this == ORGASM_SEPARATE

    companion object {
        const val COUNT = 4
    }
}

/** 阈值档：只给档，不写时间；早泄固定为极低。 */
internal enum class ThresholdTier(val level: Int, val label: String) {
    LOWEST(0, "极低"),
    NORMAL(1, "常态"),
    UNSTATED(2, "未述"),
}