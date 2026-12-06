// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零二批 · 两张入口表 + 互斥规则。
// 入口 A 职业：只给「体型倾向」——偏离不判红（农民白皙纤细可以），只需可选一句成因。
// 入口 B 形容词：每档写清改哪几档（档序 delta），职业为主、形容为修正。
// 互斥：肌量满档＋体脂低档＋久坐（「肌肉最高+体脂最低+从不锻炼」）这类不自洽组合不产出。
package com.example.zhengdao.baopu.state.cardgen

/** 表口径常量。 */
internal const val CARDGEN_SOURCE = "派工单-第一千二百零二批-角色卡生成器（纯函数）"
internal const val CARDGEN_AS_OF = "2026-12-06"

/** 入口 A：11 类职业（≥10）。倾向是坐标不是决定。 */
internal object OccupationTable {
    val ALL: List<OccupationSpec> = listOf(
        OccupationSpec("farmer", "农民", BodyLevels(1, 2, 1), Habit.LABOR,
            listOf("手掌有薄茧", "小臂有晒痕", "肩颈略前倾"),
            listOf("苍白无晒痕", "指节纤细无茧")),
        OccupationSpec("soldier", "士兵", BodyLevels(1, 3, 0), Habit.TRAIN,
            listOf("站姿挺拔", "肩背肌量足", "步幅稳定"),
            listOf("含胸驼背", "体脂偏高")),
        OccupationSpec("worker", "工人", BodyLevels(1, 2, 1), Habit.LABOR,
            listOf("前臂粗于常人", "指腹有硬茧", "腰背有劳损痕迹"),
            listOf("手部无茧", "体态久坐松垮")),
        OccupationSpec("miner", "矿工", BodyLevels(2, 3, 0), Habit.LABOR,
            listOf("背阔厚实", "手掌厚茧", "肩宽腰窄"),
            listOf("骨架窄小", "体脂堆积")),
        OccupationSpec("fisher", "渔民", BodyLevels(1, 2, 1), Habit.LABOR,
            listOf("小臂紧实", "面色偏麦", "手指有绳痕"),
            listOf("皮肤苍白", "肌量单薄")),
        OccupationSpec("hunter", "猎人", BodyLevels(1, 2, 0), Habit.LABOR,
            listOf("下肢耐力好", "肩背匀称", "反应姿态前倾"),
            listOf("体脂很高", "动作迟缓")),
        OccupationSpec("craftsman", "匠人", BodyLevels(1, 2, 1), Habit.LABOR,
            listOf("手指灵活有薄茧", "坐姿端正", "前臂匀称"),
            listOf("手粗大满茧", "肩背过分魁梧")),
        OccupationSpec("scholar", "书生", BodyLevels(0, 0, 1), Habit.SEDENTARY,
            listOf("肩窄", "肌量薄", "指节细长"),
            listOf("虎背熊腰", "体脂很高")),
        OccupationSpec("cadre", "干部", BodyLevels(1, 1, 2), Habit.SEDENTARY,
            listOf("坐姿端正", "体态稳定", "体脂略高"),
            listOf("肌量很厚", "骨架极窄")),
        OccupationSpec("student", "学生", BodyLevels(1, 1, 1), Habit.SEDENTARY,
            listOf("体态未定", "肌量中等", "肩背略含"),
            listOf("手掌满茧", "肩背极宽")),
        OccupationSpec("porter", "脚夫", BodyLevels(2, 3, 0), Habit.LABOR,
            listOf("肩背负重痕迹", "下肢结实", "手掌厚茧"),
            listOf("体脂很高", "肩窄肌薄")),
    )

    val BY_ID: Map<String, OccupationSpec> = ALL.associateBy { it.id }

    fun of(id: String): OccupationSpec = BY_ID[id]
        ?: throw IllegalArgumentException("职业 id 不在入口 A 白名单：$id")

    init {
        require(ALL.size >= 10) { "职业入口须 ≥10 类，实为 ${ALL.size}" }
        require(BY_ID.size == ALL.size) { "职业 id 重复" }
        require(ALL.all { it.mustNot.size == 2 && it.mustAppear.size == 3 }) { "每类须 3 必现＋2 不应" }
    }
}

/** 入口 B：12 档形容词（≥12）。每档写清改哪几档；delta 以档序计。 */
internal object AdjectiveTable {
    val ALL: List<AdjectiveSpec> = listOf(
        AdjectiveSpec("qiangzhuang", "强壮", listOf(AxisEdit(Axis.MUSCLE, +1), AxisEdit(Axis.FAT, -1))),
        AdjectiveSpec("zhuangshi", "壮实", listOf(AxisEdit(Axis.MUSCLE, +1), AxisEdit(Axis.FAT, +1))),
        AdjectiveSpec("jieshi", "结实", listOf(AxisEdit(Axis.MUSCLE, +1))),
        AdjectiveSpec("jingshou", "精瘦", listOf(AxisEdit(Axis.FAT, -1), AxisEdit(Axis.MUSCLE, -1))),
        AdjectiveSpec("kuwu", "魁梧", listOf(AxisEdit(Axis.FRAME, +2), AxisEdit(Axis.MUSCLE, +1))),
        AdjectiveSpec("cuzhuang", "粗壮", listOf(AxisEdit(Axis.FRAME, +1), AxisEdit(Axis.MUSCLE, +1), AxisEdit(Axis.FAT, +1))),
        AdjectiveSpec("jinggan", "精干", listOf(AxisEdit(Axis.FAT, -1), AxisEdit(Axis.MUSCLE, +1))),
        AdjectiveSpec("wenruo", "文弱", listOf(AxisEdit(Axis.MUSCLE, -1), AxisEdit(Axis.FRAME, -1))),
        AdjectiveSpec("danbo", "单薄", listOf(AxisEdit(Axis.MUSCLE, -1), AxisEdit(Axis.FRAME, -1), AxisEdit(Axis.FAT, -1))),
        AdjectiveSpec("weipang", "微胖", listOf(AxisEdit(Axis.FAT, +1))),
        AdjectiveSpec("qingshou", "清瘦", listOf(AxisEdit(Axis.FAT, -1), AxisEdit(Axis.FRAME, -1))),
        AdjectiveSpec("yinglang", "硬朗", listOf(AxisEdit(Axis.MUSCLE, +1), AxisEdit(Axis.FAT, -1), AxisEdit(Axis.FRAME, +1))),
    )

    val BY_ID: Map<String, AdjectiveSpec> = ALL.associateBy { it.id }

    fun of(id: String): AdjectiveSpec = BY_ID[id]
        ?: throw IllegalArgumentException("形容词 id 不在入口 B 白名单：$id")

    init {
        require(ALL.size >= 12) { "形容词入口须 ≥12 档，实为 ${ALL.size}" }
        require(BY_ID.size == ALL.size) { "形容词 id 重复" }
        require(ALL.all { it.edits.isNotEmpty() }) { "每档须写清改哪几档" }
    }
}

/** 互斥规则：命中即不产出（约束式生成，不许不自洽组合）。 */
internal object MutexRules {
    val ALL: List<MutexRule> = listOf(
        MutexRule(
            "M-MAXMUSCLE-MINFOAT-SEDENTARY",
            "肌量满档＋体脂低档＋从不锻炼不自洽：没有训练/劳作支撑的肌量满档不能配低体脂",
            { levels, habit -> levels.muscle == AXIS_WORDS.getValue(Axis.MUSCLE).lastIndex &&
                levels.fat == 0 && habit == Habit.SEDENTARY }
        ),
        MutexRule(
            "M-FRAMEWIDE-MUSCLESCANT",
            "骨架宽档＋肌量空档不自洽：宽骨架配无肌量在封闭档口径里没有对应体型",
            { levels, _ -> levels.frame == AXIS_WORDS.getValue(Axis.FRAME).lastIndex && levels.muscle == 0 }
        ),
    )

    fun hit(levels: BodyLevels, habit: Habit): MutexRule? = ALL.firstOrNull { it.test(levels, habit) }

    init {
        require(ALL.isNotEmpty()) { "互斥规则表不许空" }
        require(ALL.map { it.id }.toSet().size == ALL.size) { "互斥规则 id 重复" }
    }
}
