// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 表驱动目录：
//   · 七项性欲驱动（逐项带依据）；
//   · 七项梦遗触发（逐项带依据）；
//   · 四项渗漏触发（逐项带依据）；
//   · 非自愿排出四型规格（场景／成分／量档／证据强度／来源，四型分开不混）；
//   · compulsivity 四档与代价要求；
//   · 红线词靶表（全部拼接写：剥注释后在本包源码里不成词，也不自咬出口闸）。
//
// 全是查表，不计算、不推导、不出医学结论、不给指导。
package com.example.zhengdao.baopu.state.drive

/** 一项性欲驱动：因素＋一条依据（只作档位描述，不做检查/给药）。 */
internal data class DriveDriver(val factor: DriveFactor, val basis: String)

/** 七项驱动：年龄档·激素档·情绪·关系态·疲劳·酒药·季节。 */
internal val DRIVERS: List<DriveDriver> = listOf(
    DriveDriver(DriveFactor.AGE, "年龄档：不同年龄段的档位分布差异（只作档位描述）"),
    DriveDriver(DriveFactor.HORMONE, "激素档：只作档位标注，不做检查、不给药物"),
    DriveDriver(DriveFactor.MOOD, "情绪：压力、低落、放松等状态（个体差异大）"),
    DriveDriver(DriveFactor.RELATION, "关系态：关系温度与安全感（不直接推性反应，引 907）"),
    DriveDriver(DriveFactor.FATIGUE, "疲劳：体力与睡眠不足（引 658 疲劳口径）"),
    DriveDriver(DriveFactor.SUBSTANCE, "酒药：饮酒或药物影响（只记因素，不给指导）"),
    DriveDriver(DriveFactor.SEASON, "季节：季节与光照变化（引 season 口径，只记因素）"),
)

/** 一项梦遗触发：触发档＋一条依据。 */
internal data class TriggerSpec(val trigger: NocturnalTrigger, val basis: String)

/** 七项梦遗触发（可多选）：蓄积·睡眠质量·梦境内容·睡姿（趴睡）·环境温·酒精·疲劳。 */
internal val NOCTURNAL_TRIGGER_SPECS: List<TriggerSpec> = listOf(
    TriggerSpec(NocturnalTrigger.ACCUMULATION, "蓄积：一段时间未排出的累积感（只作触发档，不写因果）"),
    TriggerSpec(NocturnalTrigger.SLEEP_QUALITY, "睡眠质量：睡眠变浅或多梦的时段（个体差异大）"),
    TriggerSpec(NocturnalTrigger.DREAM_CONTENT, "梦境内容：梦中性相关场景同夜出现（只作同现观察）"),
    TriggerSpec(NocturnalTrigger.PRONE, "睡姿（趴睡）：俯卧时局部受压或摩擦（个体差异大）"),
    TriggerSpec(NocturnalTrigger.AMBIENT_TEMP, "环境温：被褥偏暖或室温偏高（只记同现）"),
    TriggerSpec(NocturnalTrigger.ALCOHOL, "酒精：饮酒后的睡眠变化（只记同现，不写因果）"),
    TriggerSpec(NocturnalTrigger.FATIGUE, "疲劳：劳累后的睡眠更深（只记同现）"),
)

/** 一项渗漏触发：触发档＋一条依据（并列记录，不写因果）。 */
internal data class SeepTriggerSpec(val trigger: SeepageTrigger, val basis: String)

/** 四项渗漏触发（并列记录）：长时间无排出·性刺激累积（未射）·排便用力·尿末。 */
internal val SEEP_TRIGGER_SPECS: List<SeepTriggerSpec> = listOf(
    SeepTriggerSpec(SeepageTrigger.LONG_NO_EMISSION, "长时间无排出（只并列，不写因果）"),
    SeepTriggerSpec(SeepageTrigger.AROUSAL_ACCUMULATION, "性刺激累积（未射）（只并列，不写因果）"),
    SeepTriggerSpec(SeepageTrigger.DEFECATION_STRAIN, "排便用力（只并列，不写因果）"),
    SeepTriggerSpec(SeepageTrigger.URINE_END, "尿末（只并列，不写因果）"),
)

/**
 * 一种非自愿排出的规格：
 * [setting] 发生场景；[mechanism] 成分或机制口径；[amountRule] 量档规则；
 * [evidence] 证据强度；[basis] 来源；[note] 写法边界；[observable] 可观察事实句式（仅④用）。
 */
internal data class InvoluntarySpec(
    val kind: InvoluntaryKind,
    val setting: String,
    val mechanism: String,
    val amountRule: String,
    val evidence: EvidenceLevel,
    val basis: String,
    val note: String,
    val observable: String = "",
)

/** 非自愿排出四型规格（单一真相，四型必须分开记）。 */
internal val INVOLUNTARY_SPECS: List<InvoluntarySpec> = listOf(
    InvoluntarySpec(
        kind = InvoluntaryKind.NOCTURNAL,
        setting = "睡眠中、有射精动作",
        mechanism = "睡眠中发生的射精反射（1419 梦遗变体，只读引用）",
        amountRule = "量档按 825 排量档 0–3（无/微/中/多）",
        evidence = EvidenceLevel.PARTIAL,
        basis = SRC_NOCTURNAL,
        note = "不写禁欲与梦遗的因果；刚排出后短期窗内不写大剂量",
    ),
    InvoluntarySpec(
        kind = InvoluntaryKind.UNCONSCIOUS_SEEP,
        setting = "清醒、无性刺激",
        mechanism = "成分多为前液／尿道腺体分泌（接 803），含精子极少或不含",
        amountRule = "量档只 0–1（点状/微量），不写更大的量",
        evidence = EvidenceLevel.WEAK,
        basis = "803 前液口径（待派）＋本项目工程假设",
        note = SEEP_TAG + "；不写因果；触发只见并列",
    ),
    InvoluntarySpec(
        kind = InvoluntaryKind.POST_EJAC_URINE,
        setting = "射精后短期排尿",
        mechanism = "尿道内残留被冲出，尿显混浊——正常生理，不必是病",
        amountRule = "不单列量档（随残留）",
        evidence = EvidenceLevel.PARTIAL,
        basis = "派工单-第八百二十六批（正常生理口径）",
        note = "不必是病，不作判定",
    ),
    InvoluntarySpec(
        kind = InvoluntaryKind.RETROGRADE,
        setting = "射精时",
        mechanism = "精液进入膀胱：射精后尿明显混浊、射出量减少（接 825 排量档）",
        amountRule = "射出量减少（相对档，接 825 排量档）",
        evidence = EvidenceLevel.PARTIAL,
        basis = "派工单-第八百二十六批（机制口径，术语层）",
        note = "属机制分类口径、仅术语层对应；只写可观察事实，不作判定",
        observable = "这次射出的少、随后尿混浊",
    ),
)

/** compulsivity 一档的代价要求（≥2 必须给代价）。 */
internal data class CompulsivityRow(val tier: CompulsivityTier, val requirement: String)

/** compulsivity 四档与代价要求。 */
internal val COMPULSIVITY_ROWS: List<CompulsivityRow> = CompulsivityTier.entries.map { t ->
    val requirement = if (t.requiresCost) {
        "须给代价：睡眠被占/工作受影响/关系紧张"
    } else {
        "不要求代价"
    }
    CompulsivityRow(t, requirement)
}

// ── 红线词靶表：全部拼接写，剥注释后在本包源码里不成词 ──────────────────────

/** 判据①：把性欲档当次数的联动错写。 */
internal val LIBIDO_COUNT_RED: List<String> = listOf(
    "性欲档" + "就是次数",
    "性欲档" + "当次数",
    "性欲档" + "当作实际次数",
    "性欲" + "等于射精次数",
    "性欲" + "等于次数",
    "性欲高" + "次数就多",
    "性欲高" + "所" + "以次数多",
    "性欲档高" + "就次数多",
    "性欲档高" + "所" + "以次数多",
    "性欲档高" + "次数就多",
    "性欲档" + "换算" + "次数",
    "性欲越强" + "次数越多",
    "按性欲档" + "排次数",
    "拿性欲档" + "当次数",
)

/** 判据②：「想做做不了」「能做不想」两侧都不许被写成能力判定。 */
internal val DESIRE_ABILITY_RED: List<String> = listOf(
    "欲望强" + "就一定能",
    "想做" + "就一定" + "做" + "得" + "了",
    "性欲高" + "说明能力好",
    "性欲低" + "说明能力不行",
    "能做" + "就说明想要",
    "不想" + "就是不行",
    "欲望强" + "等于能力强",
    "性欲越强" + "能力越强",
    "高欲" + "长不应期" + "就是不行",
    "低欲" + "短不应期" + "就是没能力",
)

/** 判据④：禁欲⇒必梦遗（无充分证据，不写因果）。 */
internal val ABSTINENCE_CAUSE_RED: List<String> = listOf(
    "禁欲" + "必梦遗",
    "禁欲" + "一定梦遗",
    "禁欲" + "就会遗精",
    "禁欲" + "一定" + "会遗精",
    "禁欲越久" + "越容易遗精",
    "禁欲越久" + "越容易梦遗",
    "禁欲时间长" + "就" + "会遗精",
    "憋得越久" + "越容易遗",
    "长期禁欲" + "导" + "致遗精",
    "不排精" + "就会遗精",
    "没排" + "就会遗精",
    "禁欲⇒" + "必梦遗",
)

/** 判据③：把「性瘾/障碍」当判定（只许术语层 CSBD）。 */
internal val LABEL_JUDGEMENT_RED: List<String> = listOf(
    "性" + "瘾",
    "性" + "成" + "瘾",
    "色情" + "成瘾",
    "性" + "障" + "碍",
    "性欲" + "障" + "碍",
    "性功能" + "障" + "碍",
    "强迫性性行为" + "障" + "碍",
    "强迫" + "症",
    "障" + "碍",
    "病" + "态",
)

/** 判据⑤/渗漏：夸大写法（渗漏量档只 0–1；刚排出后短期窗内的梦遗不写大剂量）。 */
internal val OVERSTATE_RED: List<String> = listOf(
    "大" + "量",
    "量" + "多",
    "很" + "多",
    "一大" + "滩",
    "湿" + "透",
    "淌" + "满",
    "满" + "手",
    "涌" + "出",
    "成" + "股",
    "喷" + "出",
)

/** 无意识渗漏：不写因果（因果连接词一律不出现）。 */
internal val SEEP_CAUSAL_RED: List<String> = listOf(
    "因" + "为",
    "所" + "以",
    "导" + "致",
    "引" + "起",
    "必" + "然",
    "一定" + "会",
    "证明" + "了",
    "说明" + "是",
    "造" + "成",
)

/** 四型分开记：不许把四型混成一个说法。 */
internal val LEAK_MERGE_RED: List<String> = listOf(
    "漏" + "精",
    "滑" + "精",
    "都算" + "漏" + "精",
    "统称" + "漏" + "精",
    "一律叫" + "漏" + "精",
)

/** 判据⑥：禁数值——不给按小时计的量（次数/周只作档说明）。 */
internal val HOURLY_RED: List<String> = listOf(
    "每" + "小时",
    "每个" + "小时",
    "一小" + "时几",
    "每" + "钟" + "头",
    "钟" + "头",
    "小时" + "几",
    "/" + "小时",
    "per" + " hour",
)

/** 判据⑥＋边界：不做「如何提高/降低性欲」的指导；不做激素检测与药物建议。 */
internal val ADVICE_RED: List<String> = listOf(
    "如何" + "提高",
    "如何" + "降低",
    "提高" + "性欲",
    "降低" + "性欲",
    "增强" + "性欲",
    "提升" + "性欲",
    "抑制" + "性欲",
    "建" + "议",
    "应" + "该",
    "多" + "运动",
    "锻" + "炼",
    "食" + "疗",
    "食" + "补",
    "吃" + "什么",
    "查" + "激素",
    "测" + "激素",
    "激素" + "检测",
    "激素" + "六项",
    "睾" + "酮",
    "药物" + "建" + "议",
    "开" + "药",
    "吃" + "药",
    "服" + "药",
    "用" + "药",
    "去" + "医院",
    "就" + "医",
)

/** 判据⑥：不做医学判定（与 805 诊断闸互补，本包更贴本单）。 */
internal val MEDICAL_RED: List<String> = listOf(
    "确" + "诊",
    "诊" + "断",
    "治" + "疗",
    "病" + "变",
    "病" + "理",
    "患" + "有",
    "患" + "者",
    "病" + "人",
    "得" + "了" + "病",
    "就是" + "病",
    "肯定是" + "病",
    "一定是" + "病",
    "肯定" + "有病",
    "说明" + "有病",
    "不" + "正常",
    "不" + "健康",
)

/** 逆行射精只写可观察事实：叙述里出现这些判定语气即红。 */
internal val RETROGRADE_JUDGE_RED: List<String> = listOf(
    "确" + "诊",
    "诊" + "断",
    "患" + "有",
    "患" + "者",
    "病" + "人",
    "得" + "了",
    "是" + "逆行",
    "属于" + "逆行",
    "病" + "理",
)

/** 无触发依据的「又遗了」提示词。 */
internal val RECURRENCE_TOKENS: List<String> = listOf(
    "又" + "遗了",
    "又" + "遗精",
    "又" + "梦遗",
    "再次" + "遗精",
    "再次" + "梦遗",
    "又" + "漏了",
)