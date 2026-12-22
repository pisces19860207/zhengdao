// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十九批 · 冲突受伤谱查表：8 类代表部位 × 3 档冲突强度，每条六件齐。
// 只读表、不做计算、不写怎么打、不写怎么让伤查不出/规避鉴定、不做医学诊断与分级。
package com.example.zhengdao.baopu.state.impact

/**
 * 受伤谱查表。
 * 判定顺序（写进结果 order 与出口，不跳步）：
 *   ① 部位 → ② 显伤 → ③ 隐伤档 → ④ 后果（costTier 后续麻烦）→ ⑤ 危险方向 → ⑥ 事后三态。
 */
internal object ConflictInjuryTable {

    /** 判定顺序（6 步写死；先部位、再显伤/隐伤、再后果，最后危险方向与事后三态）。 */
    val ORDER: List<String> = listOf(
        "① 部位（strikeZone：哪一处受击）",
        "② 显伤（visibleSign：无可见伤/瘀青/肿/擦破出血/骨折变形）",
        "③ 隐伤档（hiddenSign：无/可能有/明确有；只给档）",
        "④ 后果（costTier：后续麻烦用复诊次数/住院表达）",
        "⑤ 危险方向（lethalDirection：朝这个方向去了/必须送医）",
        "⑥ 事后（aftermath 三态：当场失能/事后才发作（隐伤）/看着没事但疼很多天）",
    )

    /** 全部受伤谱条目（8 类代表部位 × 3 档 = 24 条），顺序＝部位声明序 × 强度声明序。 */
    private val ALL: List<ConflictResult> =
        ribs() + groin() + face() + rearHeadNeck() + abdomen() + joint() + ear() + backKidney()

    /** 唯一查表口：部位 × 强度 → 六件齐的受伤谱一条。 */
    fun resultOf(zone: StrikeZone, intensity: ConflictIntensity): ConflictResult =
        ALL.first { it.strikeZone == zone && it.intensity == intensity }

    /** 全谱只读快照。 */
    fun all(): List<ConflictResult> = ALL

    // ── 软肋（肋弓下缘/肝脾区）：隐伤易发区，看不出伤也要写疼很多天 ─────────────

    private fun ribs(): List<ConflictResult> = listOf(
        row(
            StrikeZone.RIBS, ConflictIntensity.SCUFFLE, VisibleSign.NONE,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.INTERNAL_BLUNT),
            "看不出外伤，但他说肋骨一按就疼，跑了三趟医院",
            CostTier.REPEAT_VISITS, LethalDirection.LIVER_SPLEEN,
            listOf(AftermathState.PAIN_DAYS),
            "当时揉两下就过去了，看着没事，后来疼了很多天",
        ),
        row(
            StrikeZone.RIBS, ConflictIntensity.TUSSLE, VisibleSign.BRUISE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.INTERNAL_BLUNT),
            "瘀青不重，但肋弓下缘深处按着疼，复查时也说不出所以然，只让继续观察",
            CostTier.REPEAT_VISITS, LethalDirection.LIVER_SPLEEN,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当场还能站着，过一会儿才发作；看着没事，之后疼了很多天",
        ),
        row(
            StrikeZone.RIBS, ConflictIntensity.HEADED_DANGER, VisibleSign.BRUISE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.INTERNAL_BLUNT),
            "肋弓下缘大片瘀青，疼得站不直、脸色发白——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.LIVER_SPLEEN,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.PAIN_DAYS),
            "当场蹲下起不来；后面很多天都缓不过来，必须送医留观",
        ),
    )

    // ── 下体（睾丸/裆）：隐伤易发区，外表看不出伤也可能疼很多天 ────────────────

    private fun groin(): List<ConflictResult> = listOf(
        row(
            StrikeZone.GROIN, ConflictIntensity.SCUFFLE, VisibleSign.NONE,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.TESTIS_BLUNT),
            "外表看不出伤，但他说一碰就疼，疼了很多天",
            CostTier.OUTPATIENT, LethalDirection.NONE,
            listOf(AftermathState.PAIN_DAYS),
            "看着没事，走路却别扭，疼了很多天",
        ),
        row(
            StrikeZone.GROIN, ConflictIntensity.TUSSLE, VisibleSign.NONE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.TESTIS_BLUNT),
            "看不出明显外伤，但他一直弓着腰、说坠着疼",
            CostTier.REPEAT_VISITS, LethalDirection.NONE,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.PAIN_DAYS),
            "当场弯腰蹲下缓了半天；看着没事，之后疼了很多天",
        ),
        row(
            StrikeZone.GROIN, ConflictIntensity.HEADED_DANGER, VisibleSign.SWELLING,
            HiddenSeverity.CLEAR, listOf(HiddenKind.TESTIS_BLUNT),
            "肿得明显，疼得直不起腰——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.NONE,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.PAIN_DAYS),
            "当场失能蹲下；必须送医，后续还要复查、疼很多天",
        ),
    )

    // ── 面部（鼻/眉弓/下颌）────────────────────────────────────────────────

    private fun face(): List<ConflictResult> = listOf(
        row(
            StrikeZone.FACE, ConflictIntensity.SCUFFLE, VisibleSign.SWELLING,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.CONCUSSION),
            "眉弓肿起，他说有点发懵，过了一会儿才清亮",
            CostTier.OUTPATIENT, LethalDirection.HEAD,
            listOf(AftermathState.PAIN_DAYS),
            "看着没事，但按着疼、吃饭咬牙也疼了好几天",
        ),
        row(
            StrikeZone.FACE, ConflictIntensity.TUSSLE, VisibleSign.ABRASION_BLEEDING,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.CONCUSSION),
            "鼻子出血、脸颊擦破，人有点发懵、反应慢半拍",
            CostTier.REPEAT_VISITS, LethalDirection.HEAD,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时站着没倒，事后才头晕恶心；脸上疼了很多天",
        ),
        row(
            StrikeZone.FACE, ConflictIntensity.HEADED_DANGER, VisibleSign.DEFORMITY,
            HiddenSeverity.CLEAR, listOf(HiddenKind.CONCUSSION),
            "鼻梁或下颌变形，人发懵、站不稳——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.HEAD,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.DELAYED),
            "当场眼前一黑蹲下；过后头痛恶心才发作，必须送医留观",
        ),
    )

    // ── 后脑/颈侧 ──────────────────────────────────────────────────────────

    private fun rearHeadNeck(): List<ConflictResult> = listOf(
        row(
            StrikeZone.REAR_HEAD_NECK, ConflictIntensity.SCUFFLE, VisibleSign.NONE,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.CONCUSSION, HiddenKind.CERVICAL_HYPEREXT),
            "看不出外伤，他说后脑发闷、转头时脖子发紧",
            CostTier.OUTPATIENT, LethalDirection.HEAD,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时没在意，第二天才觉得头晕、脖子僵了很多天",
        ),
        row(
            StrikeZone.REAR_HEAD_NECK, ConflictIntensity.TUSSLE, VisibleSign.SWELLING,
            HiddenSeverity.CLEAR, listOf(HiddenKind.CONCUSSION, HiddenKind.CERVICAL_HYPEREXT),
            "后脑肿起，他说恶心、转头受限——必须送医",
            CostTier.REPEAT_VISITS, LethalDirection.NECK,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时还能说话，过后恶心、脖子不敢转；必须送医复查",
        ),
        row(
            StrikeZone.REAR_HEAD_NECK, ConflictIntensity.HEADED_DANGER, VisibleSign.ABRASION_BLEEDING,
            HiddenSeverity.CLEAR, listOf(HiddenKind.CONCUSSION, HiddenKind.CERVICAL_HYPEREXT),
            "后脑/颈侧有擦破出血，人发懵、站不稳——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.NECK,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.DELAYED),
            "当场失能站不住；必须送医留观，后面仍可能发作",
        ),
    )

    // ── 腹部（胃/肠）───────────────────────────────────────────────────────

    private fun abdomen(): List<ConflictResult> = listOf(
        row(
            StrikeZone.ABDOMEN, ConflictIntensity.SCUFFLE, VisibleSign.NONE,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.INTERNAL_BLUNT),
            "看不出外伤，他说肚子隐隐作痛，按下去更明显",
            CostTier.OUTPATIENT, LethalDirection.NONE,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时以为没事，后来才隐隐作痛；看着没事却疼了很多天",
        ),
        row(
            StrikeZone.ABDOMEN, ConflictIntensity.TUSSLE, VisibleSign.NONE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.INTERNAL_BLUNT),
            "肚子上看不出重伤，但他捂着肚子、脸色不对——必须送医",
            CostTier.REPEAT_VISITS, LethalDirection.LIVER_SPLEEN,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时还能弯着腰走，过后才发作；反复复查仍要留观",
        ),
        row(
            StrikeZone.ABDOMEN, ConflictIntensity.HEADED_DANGER, VisibleSign.BRUISE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.INTERNAL_BLUNT),
            "腹部大片瘀青，人屈着身子不敢动、脸色发白——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.MASSIVE_BLEEDING,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.DELAYED),
            "当场蹲下直不起腰；必须送医，后续还要留观复查",
        ),
    )

    // ── 关节（指/腕/膝）────────────────────────────────────────────────────

    private fun joint(): List<ConflictResult> = listOf(
        row(
            StrikeZone.JOINT, ConflictIntensity.SCUFFLE, VisibleSign.SWELLING,
            HiddenSeverity.NONE, emptyList(),
            "未见上述隐伤迹象；肿痛不退就复查",
            CostTier.ALMOST_NOTHING, LethalDirection.NONE,
            listOf(AftermathState.PAIN_DAYS),
            "看着没事，但握东西、上下楼疼了很多天",
        ),
        row(
            StrikeZone.JOINT, ConflictIntensity.TUSSLE, VisibleSign.SWELLING,
            HiddenSeverity.NONE, emptyList(),
            "未见上述隐伤迹象；肿得消不下去就复查",
            CostTier.OUTPATIENT, LethalDirection.NONE,
            listOf(AftermathState.PAIN_DAYS),
            "看着没事，后来使不上劲，疼了很多天",
        ),
        row(
            StrikeZone.JOINT, ConflictIntensity.HEADED_DANGER, VisibleSign.DEFORMITY,
            HiddenSeverity.NONE, emptyList(),
            "伤处变形明显；隐伤另查，先必须送医",
            CostTier.HOSPITALIZED, LethalDirection.NONE,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.PAIN_DAYS),
            "当场疼得不敢动；必须送医留观，后面很久都使不上劲",
        ),
    )

    // ── 耳（鼓膜）──────────────────────────────────────────────────────────

    private fun ear(): List<ConflictResult> = listOf(
        row(
            StrikeZone.EAR, ConflictIntensity.SCUFFLE, VisibleSign.NONE,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.EARDRUM),
            "看不出外伤，他说耳朵发闷、嗡嗡响",
            CostTier.OUTPATIENT, LethalDirection.NONE,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时没在意，事后才觉得听东西发闷，好几天不舒服",
        ),
        row(
            StrikeZone.EAR, ConflictIntensity.TUSSLE, VisibleSign.NONE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.EARDRUM),
            "耳道看不出外伤，但他说听不清、一直嗡嗡响——必须送医复查",
            CostTier.REPEAT_VISITS, LethalDirection.NONE,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "事后才发作（隐伤）：听声音发闷，反复复查仍要观察",
        ),
        row(
            StrikeZone.EAR, ConflictIntensity.HEADED_DANGER, VisibleSign.ABRASION_BLEEDING,
            HiddenSeverity.CLEAR, listOf(HiddenKind.EARDRUM),
            "耳道有出血，他说听不清、头晕——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.NONE,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当场耳鸣得厉害，过后才显出听力发闷；必须送医留观",
        ),
    )

    // ── 背/肾区 ────────────────────────────────────────────────────────────

    private fun backKidney(): List<ConflictResult> = listOf(
        row(
            StrikeZone.BACK_KIDNEY, ConflictIntensity.SCUFFLE, VisibleSign.NONE,
            HiddenSeverity.POSSIBLE, listOf(HiddenKind.INTERNAL_BLUNT),
            "看不出外伤，但他说后腰一按就疼，弯腰费劲",
            CostTier.REPEAT_VISITS, LethalDirection.NONE,
            listOf(AftermathState.PAIN_DAYS),
            "看着没事，后腰却疼了很多天，一按就躲",
        ),
        row(
            StrikeZone.BACK_KIDNEY, ConflictIntensity.TUSSLE, VisibleSign.BRUISE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.INTERNAL_BLUNT),
            "腰背一片瘀青，他说深处的钝痛一直不停——必须送医",
            CostTier.REPEAT_VISITS, LethalDirection.LIVER_SPLEEN,
            listOf(AftermathState.DELAYED, AftermathState.PAIN_DAYS),
            "当时还能直着走，过后才发作；反复复查，疼了很多天",
        ),
        row(
            StrikeZone.BACK_KIDNEY, ConflictIntensity.HEADED_DANGER, VisibleSign.BRUISE,
            HiddenSeverity.CLEAR, listOf(HiddenKind.INTERNAL_BLUNT),
            "腰背瘀青大片，人直不起腰、脸色发白——必须送医",
            CostTier.HOSPITALIZED, LethalDirection.LIVER_SPLEEN,
            listOf(AftermathState.IMMEDIATE_DOWN, AftermathState.PAIN_DAYS),
            "当场蹲下缓不过来；必须送医留观，后面还会疼很多天",
        ),
    )

    // ── 行构造 ─────────────────────────────────────────────────────────────

    @Suppress("LongParameterList")
    private fun row(
        zone: StrikeZone,
        intensity: ConflictIntensity,
        visible: VisibleSign,
        hiddenSeverity: HiddenSeverity,
        hiddenKinds: List<HiddenKind>,
        hiddenNote: String,
        cost: CostTier,
        lethal: LethalDirection,
        aftermathStates: List<AftermathState>,
        aftermathNote: String,
    ): ConflictResult = ConflictResult(
        strikeZone = zone,
        intensity = intensity,
        visibleSign = visible,
        hiddenSign = HiddenSign(hiddenSeverity, hiddenKinds, hiddenNote),
        costTier = cost,
        lethalDirection = lethal,
        lethalNote = lethalDirectionNote(lethal),
        aftermath = ConflictAftermath(aftermathStates, aftermathNote),
        order = ORDER,
    )
}