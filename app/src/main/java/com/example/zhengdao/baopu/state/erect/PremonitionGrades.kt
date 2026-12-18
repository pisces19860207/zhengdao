// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零二十二批 · 射精前兆三征 · 档位层（全档位、零数值）。
//
// 八套枚举互不通兑：
//   SignValue（三征三值）／BreathTier（呼吸四档）／TensionZone＋TensionTier（肌肉绷分区四档）／
//   SeepTier（渗液量四档，与 780 黏稠档分列）／EjaculationType（射精类型四类）／
//   OozeScene＋OozeEvent（流精独立轴场景）／LiquidEventKind（四类液体事件对照）。
//
// 每一档都带 label（档名）与 trigger（触发：这一档凭什么算这一档）。
// level 只表档序，不是物理量，也不出门（912）。
package com.example.zhengdao.baopu.state.erect

/** 三征各自的独立三值：存在／未见／未知（未知＝没描述，不许当「没有」）。 */
internal enum class SignValue(val label: String, val level: Int) {
    PRESENT("存在", 0),
    NOT_SEEN("未见", 1),
    UNKNOWN("未知", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "三征三值必须恰好三个：存在／未见／未知" }
            require(entries.map { it.level } == (0..LAST).toList()) { "三值档序必须连续" }
            require(entries.map { it.label }.toSet() == setOf("存在", "未见", "未知")) {
                "三值档名必须是存在／未见／未知"
            }
        }

        fun ofLabel(label: String): SignValue? = entries.firstOrNull { it.label == label }
    }
}

/** ① 呼吸档四档：匀／略促／乱／断续（节拍对齐 730 实现侧 1/3/6 拍，见 BreathCadence730）。 */
internal enum class BreathTier(
    val label: String,
    val trigger: String,
    val level: Int,
) {
    EVEN("匀", "呼吸平稳均匀，没有乱的样子", 0),
    SLIGHTLY_FAST("略促", "呼吸比平常紧一点、快一点，还没乱", 1),
    CHAOTIC("乱", "呼吸节奏散开、时快时慢，没准头", 2),
    INTERMITTENT("断续", "呼吸接不上，有停顿、屏住或断一下再喘", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "呼吸档必须恰好四档：匀／略促／乱／断续" }
            require(entries.map { it.level } == (0..LAST).toList()) { "呼吸档序必须连续" }
            require(entries.map { it.label }.toSet() == setOf("匀", "略促", "乱", "断续")) {
                "呼吸档名必须是匀／略促／乱／断续"
            }
            require(entries.all { it.trigger.isNotBlank() }) { "呼吸每档必须给触发" }
        }

        fun of(level: Int): BreathTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("呼吸档序越界：$level（只有 0..$LAST）")
    }
}

/** ② 肌肉绷分区：腹／臀／腿／手（四区，≥3 区；不许一档代表全身）。 */
internal enum class TensionZone(val label: String, val level: Int) {
    ABDOMEN("腹", 0),
    GLUTES("臀", 1),
    LEG("腿", 2),
    HAND("手", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3
        const val MIN_ZONES = 3

        init {
            require(entries.size == COUNT) { "肌肉绷分区必须恰好四区：腹／臀／腿／手" }
            require(entries.map { it.level } == (0..LAST).toList()) { "分区档序必须连续" }
            require(COUNT >= MIN_ZONES) { "肌肉绷分区至少三区" }
            require(entries.map { it.label }.toSet() == setOf("腹", "臀", "腿", "手")) {
                "肌肉绷分区名必须是腹／臀／腿／手"
            }
        }

        fun of(level: Int): TensionZone =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("肌肉绷分区档序越界：$level（只有 0..$LAST）")
    }
}

/** ② 肌肉绷四档：松／微绷／绷／僵直。每一区各自一档，不设「全身档」。 */
internal enum class TensionTier(
    val label: String,
    val trigger: String,
    val level: Int,
) {
    LOOSE("松", "这一区摸着放松，没有绷起来", 0),
    SLIGHT("微绷", "这一区有一点紧，还能按下去", 1),
    TENSE("绷", "这一区明显绷着，按下去发硬", 2),
    RIGID("僵直", "这一区僵住发硬，动一下都紧", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "肌肉绷档必须恰好四档：松／微绷／绷／僵直" }
            require(entries.map { it.level } == (0..LAST).toList()) { "肌肉绷档序必须连续" }
            require(entries.map { it.label }.toSet() == setOf("松", "微绷", "绷", "僵直")) {
                "肌肉绷档名必须是松／微绷／绷／僵直"
            }
            require(entries.all { it.trigger.isNotBlank() }) { "肌肉绷每档必须给触发" }
        }

        fun of(level: Int): TensionTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("肌肉绷档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ③ 渗液量档四档：无／微／明显／多。
 * 只记「量」，与 780 的黏稠档（稀薄／偏稀／稠／黏稠）分列：量≠稠。
 */
internal enum class SeepTier(
    val label: String,
    val trigger: String,
    val level: Int,
) {
    NONE("无", "没有见到渗出", 0),
    TRACE("微", "刚见一点润意，量很少", 1),
    CLEAR("明显", "能清楚看到渗出", 2),
    MUCH("多", "渗出多，成片或往下淌", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "渗液档必须恰好四档：无／微／明显／多" }
            require(entries.map { it.level } == (0..LAST).toList()) { "渗液档序必须连续" }
            require(entries.map { it.label }.toSet() == setOf("无", "微", "明显", "多")) {
                "渗液档名必须是无／微／明显／多"
            }
            require(entries.all { it.trigger.isNotBlank() }) { "渗液每档必须给触发" }
        }

        fun of(level: Int): SeepTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("渗液档序越界：$level（只有 0..$LAST）")
    }
}

/** ② 射精类型四类：决定该不该期待前兆（三征在三种类型下可以全无且合法）。 */
internal enum class EjaculationType(
    val label: String,
    val id: String,
    val trigger: String,
    val signlessLegal: Boolean,
) {
    CONSCIOUS("清醒渐近", "conscious", "清醒状态下逐步靠近高峰；三征可见可不齐（个体差异）", true),
    FLACCID("软射", "flaccid", "不硬也能射；三征可以全无（合法）", true),
    NOCTURNAL("睡眠", "nocturnal", "睡梦／梦遗里无意识发生；三征可以全无（合法）", true),
    REFLEX("反射", "reflex", "反射性直接发生（引 926）；几乎无前兆，三征可以全无（合法）", true),
    ;

    companion object {
        const val COUNT = 4

        /** 点名三类：三征全无必须判合法（不得判红）。 */
        val SIGNLESS_EXPLICIT: Set<EjaculationType> = setOf(FLACCID, NOCTURNAL, REFLEX)

        init {
            require(entries.size == COUNT) { "射精类型必须恰好四类：conscious／flaccid／nocturnal／reflex" }
            require(entries.map { it.id }.toSet() == setOf("conscious", "flaccid", "nocturnal", "reflex")) {
                "射精类型 id 必须恰为 conscious／flaccid／nocturnal／reflex"
            }
            require(entries.all { it.trigger.isNotBlank() }) { "射精类型每类必须给触发" }
            require(SIGNLESS_EXPLICIT.all { it.signlessLegal }) { "软射／睡眠／反射三类三征全无必须合法" }
        }

        fun ofId(id: String): EjaculationType? = entries.firstOrNull { it.id == id }
    }
}

/** 流精（oozeEvent）场景：疲软／睡眠／轻刺激／压迫——无需前兆。 */
internal enum class OozeScene(val label: String, val level: Int) {
    FLACCID("疲软", 0),
    SLEEP("睡眠", 1),
    MILD_STIMULUS("轻刺激", 2),
    PRESSURE("压迫", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "流精场景必须恰好四类：疲软／睡眠／轻刺激／压迫" }
            require(entries.map { it.level } == (0..LAST).toList()) { "流精场景档序必须连续" }
            require(entries.map { it.label }.toSet() == setOf("疲软", "睡眠", "轻刺激", "压迫")) {
                "流精场景名必须是疲软／睡眠／轻刺激／压迫"
            }
        }

        fun of(level: Int): OozeScene =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("流精场景档序越界：$level（只有 0..$LAST）")
    }
}

/** 四类液体事件：渗液／流精／射精／射后残留——各有触发，互不替代。 */
internal enum class LiquidEventKind(
    val label: String,
    val id: String,
    val trigger: String,
    val relationToSigns: String,
    val note: String,
) {
    PRE_EJACULATE(
        "渗液", "pre-ejaculate", "性唤起", "可有可无",
        "量少；与 780 黏稠档分列（量≠稠）",
    ),
    OOZE(
        "流精", "oozeEvent", "疲软／睡眠／轻刺激／压迫；无需前兆", "无关",
        "独立轴 oozeEvent，不并入渗液",
    ),
    EJACULATION(
        "射精", "ejaculation", "高峰", "三征可能有也可能无",
        "按射精类型维度看，三征非必经",
    ),
    POST_RESIDUE(
        "射后残留", "post-residue", "射精后", "无关",
        "缓慢溢出，时间相关（引 868 消退档）",
    ),
    ;

    companion object {
        const val COUNT = 4

        init {
            require(entries.size == COUNT) { "液体事件必须恰好四类：渗液／流精／射精／射后残留" }
            require(entries.map { it.label }.toSet() == setOf("渗液", "流精", "射精", "射后残留")) {
                "液体事件名必须是渗液／流精／射精／射后残留"
            }
            require(entries.all { it.trigger.isNotBlank() && it.relationToSigns.isNotBlank() && it.note.isNotBlank() }) {
                "液体事件每类必须给触发、与三征关系、备注"
            }
        }

        fun ofId(id: String): LiquidEventKind? = entries.firstOrNull { it.id == id }
    }
}

/** 四类液体事件对照表（P11）：只读渲染，四行齐、互不替代。 */
internal object LiquidEventTable {
    val KEYS: List<String> = LiquidEventKind.entries.map { it.label }

    fun rows(): List<String> = LiquidEventKind.entries.map { e ->
        e.label + "｜触发：" + e.trigger + "｜与三征：" + e.relationToSigns + "｜" + e.note
    }

    fun line(): String = rows().joinToString("\n")
}