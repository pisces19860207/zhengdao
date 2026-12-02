// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 形轨.青筋形数＋分区敏感度（763 拆 B）。
//
// 口径先写在最前，后面每个文件都按它写：
// · 青筋只给档，不给口径数：四维各 0–2，形数三组各落闭集；本包没有长度、压强、直径字段。
// · **非零档必须给因**：青筋任一维或显度非零 ⇒ 至少两条驱动因（S2）；敏感度非零 ⇒ 至少一条（S4）。
// · **静脉本身不搏动**：写「跳」必须标来源（相邻动脉／组织传递／手指脉搏），否则红（S3）。
// · 敏感度 0–3 只表强弱，不是测量值；「较敏」「高敏」是档名，不是判词，也不宣称医学标准。
// · 734 的长期适应**只引用不重写**：龟头长期外露后仍写高敏，必须给脱敏说明——
//   这一条直接读 734 的降档口径（[com.example.zhengdao.baopu.state.stimulus.LongTermAdaptation]）。
//
// 与邻单分工：区名与 13 区事实归 669／731（本包只引 zoneId 字面量，不读 731 的区态类型）；
// 血管可见档的既有读数在 730 `surface.vesselVisible`（0–2，不见／隐约／可见），
// 本包把它扩成四维＋形数，**不新造第二套可见档**：可见维的档名逐字沿用 730 那三个词。
package com.example.zhengdao.baopu.state.vein

/** 本单唯一来源口径。对外每条结论都引用它，不许出处不明。 */
internal const val VEIN_SOURCE: String =
    "派工单-2026-12-02-第一千零九批（763 拆 B：青筋形数＋分区敏感度）＋" +
        "730 surface.vesselVisible ＋ 734 长期适应口径 ＋ 本项目工程假设"

/** 口径成形日。 */
internal const val VEIN_AS_OF: String = "2026-12-02"

/** 性质说明：档位与方向模型，不是测量。 */
internal const val VEIN_NOTE: String = "档位与方向模型，非测量值；不宣称医学标准"

/**
 * 四维各自的档数（0–2 共三档）。
 * 放在文件级：枚举构造期读不到自己的 companion（Kotlin 的枚举初始化顺序），
 * 所以档数只能由文件级常量给，[VeinDimension.MAX] 再从这个常量减一，两处不会漂。
 */
private const val VEIN_DIM_LEVELS: Int = 3

/**
 * 青筋四维：可见／触感硬／可推移／搏动，各 0–2。
 * [levels] 是该维三档的档名（下标即档序）；[levels] 长度必须等于 [MAX] + 1，构造即校验。
 *
 * 四维互相独立，不许互推：摸得到不等于看得见，推得动不等于软——
 * 每条都要单独给档、单独记账（判据 S1）。
 */
internal enum class VeinDimension(val key: String, val label: String, val levels: List<String>) {
    /** 可见维逐字沿用 730 `surface.vesselVisible` 的三个档名（不见／隐约／可见）。 */
    VISIBLE("visible", "可见", listOf("不见", "隐约", "可见")),
    FIRM("firm", "触感硬", listOf("柔软", "略韧", "硬索")),
    MOBILE("mobile", "可推移", listOf("固定", "略动", "可自由推移")),
    PULSE("pulse", "搏动", listOf("无", "微弱", "明显")),
    ;

    init {
        require(levels.size == VEIN_DIM_LEVELS) { "$label 维必须三档：0–" + (VEIN_DIM_LEVELS - 1) }
    }

    /** 档序 → 档名。越界钳进 0–[MAX]，不抛（读数越界由 [VeinClaim] 的构造器拦）。 */
    fun word(level: Int): String = levels[level.coerceIn(0, MAX)]

    companion object {
        const val MAX: Int = 2
        const val COUNT: Int = 4
    }
}

/** 形数之一：干数与分支形态。三档闭集，加一档要改表与计数锁。 */
internal enum class VeinPattern(val label: String) {
    SINGLE("单干"),
    DOUBLE("双干"),
    NETWORK("多支网状"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/**
 * 形数之二：显度。四档：不显／微鼓／明显／盘曲。
 * 「盘曲」是最强的一档，不是「更明显」的同义词——盘曲必须有驱动因（S2、夹具 F1）。
 */
internal enum class VeinProminence(val level: Int, val label: String) {
    HIDDEN(0, "不显"),
    SLIGHT(1, "微鼓"),
    OBVIOUS(2, "明显"),
    TORTUOUS(3, "盘曲"),
    ;

    companion object {
        const val MAX: Int = 3
        const val COUNT: Int = 4
    }
}

/** 形数之三：走向。「环状」是少数情形，写它必须同时标「少见」（S6）。 */
internal enum class VeinCourse(val level: Int, val label: String) {
    STRAIGHT(0, "直"),
    OBLIQUE(1, "斜"),
    BRANCHED(2, "分叉"),
    RING(3, "环状"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 位置：七处。这个枚举把「从属级（主干／侧支／末支）」与「位置（外板／口／系带旁／阴囊）」
 * 放在同一张表里，是派工单的写法；因此**主干只能用在它到得了的地方**——
 * 包皮口没有主干（S6）：主干止于冠后，口外只有末支与侧支。
 *
 * [rank] 是从属序，不是粗细：沿「主干 → 侧支 → 末支 → 外板 → 口 → 系带旁 → 阴囊表面」
 * 这条**分支树**排下来。多选时按这个序，最强（最靠主干）的一支排最前（S6）。
 */
internal enum class VeinSite(val rank: Int, val label: String, val trunk: Boolean) {
    DORSAL_TRUNK(0, "背侧主干", true),
    LATERAL(1, "侧支", false),
    SHAFT_TERMINAL(2, "柱身末支", false),
    PREPUCE_OUTER(3, "包皮外板", false),
    PREPUCE_ORIFICE(4, "包皮口", false),
    FRENULUM_SIDE(5, "系带旁", false),
    SCROTUM_SURFACE(6, "阴囊表面", false),
    ;

    companion object {
        const val COUNT: Int = 7
    }
}

/**
 * 敏感度分区：八区，每区 0–3。区与 13 区的对应只认 zoneId 字面量（[zoneId]），
 * 不读 731 的区态类型——本包不改 731，也不替它记账。
 *
 * 「包皮口」与「口缘」是同一处（包皮·口缘＝`prepuceOrifice` 子区），并成一区：
 * 派工单写「包皮口/口缘较敏」，两者不并列成两区，免得同一处记两笔、互相顶替。
 */
internal enum class SensZone(val zoneId: String, val label: String, val mucosal: Boolean) {
    PREPUCE_ORIFICE("prepuce", "包皮口缘", true),
    FRENULUM("frenulum", "系带", true),
    SULCUS("sulcus", "冠状沟", true),
    GLANS("glans", "龟头", true),
    SHAFT("shaft", "柱身", false),
    RADIX("radix", "根部", false),
    SCROTUM("scrotum", "阴囊", false),
    MONS("mons", "耻骨", false),
    ;

    companion object {
        const val COUNT: Int = 8
    }
}

/**
 * 敏感度档 0–3。0 是「未标」不是「无感」——零档表示没有给出敏感度断言，
 * 因此它不需要驱动；一旦非零就必须有驱动（S4）。
 * 档名不写判词，也不与 734 的「迟钝／偏低／常态／敏锐」混用：那两个刻度回答的不是同一个问题
 * （734 记的是受刺激当下的敏感度曲线，本单记的是**这个区本身**的基线敏度）。
 */
internal enum class SensGrade(val level: Int, val label: String) {
    NONE(0, "未标"),
    MILD(1, "一般"),
    KEEN(2, "较敏"),
    SHARP(3, "高敏"),
    ;

    companion object {
        const val MAX: Int = 3
        const val COUNT: Int = 4
    }
}

/** 驱动因六条，闭集。青筋四维与显度都从这里取因（S2）；敏感度按区取其中一部分（S4）。 */
internal enum class VeinDriver(val label: String) {
    SKIN_THICKNESS("皮厚"),
    MUCOSA_KERATIN("黏膜/角化"),
    EXPOSURE("暴露时长"),
    ENGORGEMENT("充血"),
    INDIVIDUAL("个体差异"),
    AGE("年龄"),
    ;

    companion object {
        const val COUNT: Int = 6
    }
}

/**
 * 搏动来源三分。静脉自己没有搏动——写「跳」只有一个可能：那是别处传过来的。
 * 来源缺失即红（S3），来源写不出来就说明不该写「跳」。
 */
internal enum class PulseSource(val label: String) {
    ADJACENT_ARTERY("相邻动脉"),
    TISSUE_TRANSMIT("组织传递"),
    FINGER_PULSE("手指脉搏"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}
