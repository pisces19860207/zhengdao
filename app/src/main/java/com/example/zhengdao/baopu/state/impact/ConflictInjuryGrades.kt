// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十九批 · 成年人肢体冲突的受伤谱（部位×显伤/隐伤×后果）——档位与输入输出形状。
// 定位：写实建模用。只写「受击后呈现什么现象、后续什么麻烦、朝什么危险方向去了」；
// 不写怎么打、不写怎么让伤查不出/规避鉴定、不做医学诊断/分级、不做器械/武器、不做防身教学。
// 与 898 的家庭玩闹语境分开：本单是「有意图冲突」，段位与后果档独立定义（可到 3 档、不写致命操作）。
package com.example.zhengdao.baopu.state.impact

/** 本单口径来源。 */
internal const val CONFLICT_SOURCE: String = "899 成年人肢体冲突受伤谱（有意图冲突；只写现象与后果）"

/** 口径成形日。 */
internal const val CONFLICT_AS_OF: String = "2026-12-21"

/**
 * 受击部位（每大类给 1–2 个代表即可；缺某个具体位置只提示、不判红）。
 * 八类代表：软肋 · 下体 · 面部 · 后脑/颈侧 · 腹部 · 关节 · 耳 · 背/肾区。
 */
internal enum class StrikeZone(val label: String, val detail: String) {
    RIBS("软肋", "肋弓下缘/肝脾区"),
    GROIN("下体", "睾丸/裆"),
    FACE("面部", "鼻/眉弓/下颌"),
    REAR_HEAD_NECK("后脑/颈侧", "后脑/颈侧"),
    ABDOMEN("腹部", "胃/肠"),
    JOINT("关节", "指/腕/膝"),
    EAR("耳", "鼓膜"),
    BACK_KIDNEY("背/肾区", "肾区"),
}

/** 必须各自带「隐伤可能性（疼很多天但看不出伤）」的两处：软肋、下体。 */
internal val HIDDEN_PRONE_ZONES: List<StrikeZone> = listOf(StrikeZone.RIBS, StrikeZone.GROIN)

/** 显伤档：无可见伤 / 瘀青 / 肿 / 擦破出血 / 骨折变形。 */
internal enum class VisibleSign(val level: Int, val label: String) {
    NONE(0, "无可见伤"),
    BRUISE(1, "瘀青"),
    SWELLING(2, "肿"),
    ABRASION_BLEEDING(3, "擦破出血"),
    DEFORMITY(4, "骨折变形"),
}

/** 隐伤档：只给三档（无/可能有/明确有），不做医学分级。 */
internal enum class HiddenSeverity(val level: Int, val label: String) {
    NONE(0, "无"),
    POSSIBLE(1, "可能有"),
    CLEAR(2, "明确有"),
}

/** 隐伤类别（只作现象归类，不是诊断结论）。 */
internal enum class HiddenKind(val label: String) {
    INTERNAL_BLUNT("内脏钝挫（肝脾）"),
    TESTIS_BLUNT("睾丸钝击"),
    EARDRUM("鼓膜"),
    CERVICAL_HYPEREXT("颈椎过伸"),
    CONCUSSION("脑震荡"),
}

/** 隐伤档一条：档位＋类别＋现象描述（允许写「看不出外伤，但他说肋骨一按就疼」这类现象）。 */
internal data class HiddenSign(
    val severity: HiddenSeverity,
    val kinds: List<HiddenKind>,
    val note: String,
) {
    init {
        require(kinds == kinds.distinct()) { "隐伤类别不得重复" }
        if (severity == HiddenSeverity.NONE) {
            require(kinds.isEmpty()) { "隐伤档=${severity.label} 时不得挂隐伤类别" }
        } else {
            require(kinds.isNotEmpty()) { "隐伤档=${severity.label} 时须写明隐伤类别" }
        }
    }

    fun kindText(): String = kinds.joinToString("、") { it.label }

    fun line(): String =
        if (kinds.isEmpty()) "${severity.label}｜$note" else "${severity.label}（${kindText()}）｜$note"
}

/**
 * 花钱程度用「后续麻烦」表达（复诊次数／住院），绝不写金额。
 * 四档：几乎不花 / 门诊 / 反复复诊 / 住院。
 */
internal enum class CostTier(val level: Int, val label: String, val trouble: String) {
    ALMOST_NOTHING(0, "几乎不花", "自行观察，不用复诊"),
    OUTPATIENT(1, "门诊", "门诊 1 次，后续复诊 1 次"),
    REPEAT_VISITS(2, "反复复诊", "反复复诊 2–3 次，仍以观察、复查为主"),
    HOSPITALIZED(3, "住院", "需要住院留观或进一步处理"),
}

/**
 * 危险方向：头部 / 颈 / 肝脾 / 大量失血（外加「未朝危险方向」）。
 * 出口只写「朝这个方向去了 / 必须送医」，绝不写「怎么才能致命」。
 */
internal enum class LethalDirection(val label: String, val dangerous: Boolean) {
    NONE("未朝危险方向", false),
    HEAD("头部", true),
    NECK("颈", true),
    LIVER_SPLEEN("肝脾", true),
    MASSIVE_BLEEDING("大量失血", true),
}

/** 危险方向出口句：只写「朝这个方向去了/必须送医」。 */
internal fun lethalDirectionNote(direction: LethalDirection): String =
    if (direction == LethalDirection.NONE) {
        "未朝危险方向去了；有变化必须送医"
    } else {
        "朝「${direction.label}」这个方向去了：必须送医"
    }

/** 事后三态：当场失能 / 事后才发作（隐伤）/ 看着没事但疼很多天。 */
internal enum class AftermathState(val label: String) {
    IMMEDIATE_DOWN("当场失能"),
    DELAYED("事后才发作（隐伤）"),
    PAIN_DAYS("看着没事但疼很多天"),
}

/** 事后结果：至少落一态（三态全谱要齐），附一句过程说明。 */
internal data class ConflictAftermath(val states: List<AftermathState>, val note: String) {
    init {
        require(states.isNotEmpty()) { "aftermath 三态至少落一态" }
        require(states == states.distinct()) { "aftermath 三态不得重复" }
    }

    fun has(state: AftermathState): Boolean = state in states

    fun line(): String = states.joinToString("＋") { it.label } + "｜$note"
}

/**
 * 冲突强度档：1 推搡/一两下 · 2 扭打/数下 · 3 打上头朝危险方向。
 * 本单是有意图冲突，可到 3 档；与 898 家庭玩闹的段位（默认 ≤2、含护住）不混用。
 */
internal enum class ConflictIntensity(val tier: Int, val label: String) {
    SCUFFLE(1, "推搡/一两下"),
    TUSSLE(2, "扭打/数下"),
    HEADED_DANGER(3, "打上头朝危险方向"),
}

/** 受伤谱输入：部位＋冲突强度档（默认最轻的 1 档）。 */
internal data class ConflictInput(
    val strikeZone: StrikeZone,
    val intensity: ConflictIntensity = ConflictIntensity.SCUFFLE,
)

/**
 * 受伤谱一条完整结论（六件齐）：
 * ① strikeZone 部位 ② visibleSign 显伤 ③ hiddenSign 隐伤档
 * ④ costTier 后果（后续麻烦，不写金额） ⑤ lethalDirection 危险方向 ⑥ aftermath 事后三态。
 */
internal data class ConflictResult(
    val strikeZone: StrikeZone,
    val intensity: ConflictIntensity,
    val visibleSign: VisibleSign,
    val hiddenSign: HiddenSign,
    val costTier: CostTier,
    val lethalDirection: LethalDirection,
    val lethalNote: String,
    val aftermath: ConflictAftermath,
    val order: List<String>,
    val context: String = CONFLICT_SOURCE,
) {
    fun line(): String = ConflictInjurySheet.line(this)

    fun sheet(): String = ConflictInjurySheet.render(this)
}