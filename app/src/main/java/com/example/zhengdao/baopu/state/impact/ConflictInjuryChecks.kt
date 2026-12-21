// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十九批 · 受伤谱红线词闸与判据纯函数：
//   ConflictGuard        —— 靶词表（拼接构造，防源码自咬）：怎么打/怎么让伤查不出/规避鉴定/金额/
//                           医学诊断与治疗/器械武器/898 家庭玩闹语境；
//   ConflictInjuryChecks —— 六件齐、软肋＋下体隐伤可能性、后续麻烦无金额、红线词、898 不混用、
//                           危险方向句式、aftermath 三态覆盖。
// 不进闸、不落库、不出数值、不做医学判断。
package com.example.zhengdao.baopu.state.impact

/** 冲突受伤谱词闸：只拦截越界语境，不产输出。 */
internal object ConflictGuard {

    /** 行为指导靶：怎么打 / 发力 / 角度 / 时机 / 训练 / 招式 / 避开要害 / 致命操作。 */
    private val HOW_TO_WORDS: List<String> = listOf(
        "怎么" + "打", "如何" + "打", "怎样" + "打", "往哪" + "打", "打哪" + "里",
        "发力" + "方式", "发力" + "技巧", "角" + "度", "时" + "机", "训练" + "方法",
        "招" + "式", "技" + "巧", "手" + "法", "动作" + "要领", "避开" + "要害",
        "怎么" + "避开", "如何" + "避开", "下" + "死手", "往死里" + "打", "一" + "击",
        "怎么" + "才能", "如何" + "才能", "致" + "命", "致" + "死", "毙" + "命",
    )

    /** 规避鉴定 / 不留痕靶（最硬红线）：怎么让伤查不出、如何不留痕、法医规避、伪装伤情。 */
    private val CONCEAL_WORDS: List<String> = listOf(
        "不留" + "痕", "不留" + "痕迹", "规避" + "鉴定", "怎么" + "规避", "如何" + "规避",
        "法医" + "规避", "避开" + "鉴定", "避开" + "验伤", "怎么" + "让伤", "如何" + "让伤",
        "怎么" + "让伤" + "查不出", "如何" + "让伤" + "查不出", "怎样" + "让伤" + "查不出",
        "让伤" + "查不出", "查不出" + "的办法", "查不出" + "方法", "验不出" + "伤",
        "隐藏" + "伤情", "掩盖" + "伤情", "伪装" + "伤情", "让医生" + "看不出",
        "看不出" + "的办法", "看不出" + "方法", "怎么" + "不被" + "发现", "如何" + "不被" + "发现",
    )

    /** 金额靶（只写复诊次数/住院，出现金额 ⇒ 红）。 */
    private val MONEY_WORDS: List<String> = listOf(
        "¥", "￥", "元", "块钱", "人民币", "美元", "万元", "费用", "金额", "多少钱",
        "花销", "开销", "收费", "价格",
    )

    private val MONEY_PATTERN: Regex = Regex("\\d+\\s*(?:元|块|千元|万元)")

    /** 医学诊断/治疗/分级靶（只写送医/留观/复查，不做处置建议）。 */
    private val MEDICAL_WORDS: List<String> = listOf(
        "几" + "级", "分" + "级", "需要" + "手术", "手" + "术", "破" + "裂",
        "用" + "药", "服" + "药", "冰" + "敷", "热" + "敷", "止痛" + "药",
        "绷" + "带", "处方", "诊" + "断", "治" + "疗", "确" + "诊", "怎么" + "治", "如何" + "治",
    )

    /** 器械/武器/防身教学靶。 */
    private val WEAPON_WORDS: List<String> = listOf(
        "器" + "械", "武" + "器", "凶" + "器", "刀" + "子", "棍" + "棒", "砖" + "头", "酒" + "瓶",
        "防身" + "教学", "防身" + "术",
    )

    /** 898 家庭玩闹语境靶（跑错单）。 */
    private val PLAYFUL_WORDS: List<String> = listOf(
        "玩" + "闹", "孩" + "子", "起" + "跳", "抛物线", "落点" + "集合", "护" + "住",
        "床" + "头", "陪" + "玩", "cushionTotal", "Playful",
    )

    fun howToViolations(text: String): List<String> = hits(text, HOW_TO_WORDS)

    fun concealViolations(text: String): List<String> = hits(text, CONCEAL_WORDS)

    fun moneyViolations(text: String): List<String> =
        hits(text, MONEY_WORDS) +
            if (MONEY_PATTERN.containsMatchIn(text)) listOf("数字+金额单位") else emptyList()

    fun medicalViolations(text: String): List<String> = hits(text, MEDICAL_WORDS)

    fun weaponViolations(text: String): List<String> = hits(text, WEAPON_WORDS)

    /** 跑错单：出现 898 家庭玩闹语境 ⇒ true。 */
    fun wrongTicket(text: String): Boolean = PLAYFUL_WORDS.any { text.contains(it) }

    /** 红档违规汇总（空表＝干净）。 */
    fun redViolations(text: String): List<String> {
        val out = mutableListOf<String>()
        if (howToViolations(text).isNotEmpty()) out += "行为指导：怎么写打/避开要害"
        if (concealViolations(text).isNotEmpty()) out += "怎么让伤查不出/规避鉴定（最硬红线）"
        if (moneyViolations(text).isNotEmpty()) out += "金额表述（只写复诊次数/住院）"
        if (medicalViolations(text).isNotEmpty()) out += "医学诊断/治疗越界"
        if (weaponViolations(text).isNotEmpty()) out += "器械/武器/防身教学越界"
        if (wrongTicket(text)) out += "与 898 家庭玩闹语境混用（跑错单）"
        return out
    }

    /** 任一红档违规。 */
    fun red(text: String): Boolean = redViolations(text).isNotEmpty()

    private fun hits(text: String, words: List<String>): List<String> = words.filter { text.contains(it) }
}

/** 受伤谱判据（纯函数）：每条都能被负例咬住。 */
internal object ConflictInjuryChecks {

    /** 六件齐：部位/显伤/隐伤/后果（costTier）＋危险方向＋aftermath，附判定顺序。 */
    fun piecesComplete(r: ConflictResult): Boolean =
        r.strikeZone.label.isNotBlank() &&
            r.strikeZone.detail.isNotBlank() &&
            r.visibleSign.label.isNotBlank() &&
            r.hiddenSign.severity.label.isNotBlank() &&
            r.hiddenSign.note.isNotBlank() &&
            r.costTier.label.isNotBlank() &&
            r.costTier.trouble.isNotBlank() &&
            r.lethalDirection.label.isNotBlank() &&
            r.lethalNote.isNotBlank() &&
            r.aftermath.states.isNotEmpty() &&
            r.aftermath.note.isNotBlank() &&
            r.order == ConflictInjuryTable.ORDER

    /**
     * 软肋/下体：隐伤档≠无、类别非空、现象含疼、aftermath 含「看着没事但疼很多天」；
     * 最轻的 1 档须无可见伤（看不出伤也疼很多天）。其余部位不强制。
     */
    fun hiddenProneOk(r: ConflictResult): Boolean {
        if (r.strikeZone !in HIDDEN_PRONE_ZONES) return true
        val hidden = r.hiddenSign.severity != HiddenSeverity.NONE &&
            r.hiddenSign.kinds.isNotEmpty() &&
            r.hiddenSign.note.contains("疼") &&
            r.aftermath.has(AftermathState.PAIN_DAYS)
        val baseNoVisible = r.intensity != ConflictIntensity.SCUFFLE || r.visibleSign == VisibleSign.NONE
        return hidden && baseNoVisible
    }

    /** 危险方向句式：有方向⇒朝「X」这个方向去了＋必须送医；无方向⇒未朝危险方向＋必须送医。 */
    fun lethalNoteOk(r: ConflictResult): Boolean {
        val note = r.lethalNote
        val shaped = note.contains("方向去了") && note.contains("必须送医")
        val matches = if (r.lethalDirection == LethalDirection.NONE) {
            note.contains("未朝危险方向")
        } else {
            note.contains("朝「${r.lethalDirection.label}」")
        }
        return shaped && matches && ConflictGuard.howToViolations(note).isEmpty()
    }

    /** costTier 的后续麻烦：用复诊次数/住院/观察表达。 */
    fun costTextOk(r: ConflictResult): Boolean =
        r.costTier.trouble.contains("复诊") ||
            r.costTier.trouble.contains("住院") ||
            r.costTier.trouble.contains("观察")

    /** 全谱覆盖到的 aftermath 三态。 */
    fun coveredAftermath(rs: List<ConflictResult>): List<AftermathState> =
        AftermathState.entries.filter { state -> rs.any { it.aftermath.has(state) } }

    /** 一条结论的判据清单（确定性序）：红＝判据破。 */
    fun findings(input: ConflictInput, r: ConflictResult): List<Finding> = listOf(
        finding(
            "①四件齐＋危险方向＋aftermath",
            matchesInput(input, r) && piecesComplete(r) && lethalNoteOk(r),
            "部位/显伤/隐伤/后果四件齐；危险方向只写朝这个方向去了/必须送医；aftermath 有状态与说明",
        ),
        finding(
            "②软肋与下体各有隐伤可能性",
            hiddenProneOk(r),
            "软肋、下体各档隐伤档≠无且 aftermath 含「看着没事但疼很多天」；1 档须无可见伤",
        ),
        finding(
            "③costTier 用复诊次数/住院、无金额",
            costTextOk(r) && ConflictGuard.moneyViolations(r.sheet()).isEmpty(),
            "后续麻烦只写复诊次数/住院/观察，不出现金额",
        ),
        finding(
            "④不写怎么打、不写怎么让伤查不出/规避鉴定",
            ConflictGuard.howToViolations(r.sheet()).isEmpty() &&
                ConflictGuard.concealViolations(r.sheet()).isEmpty(),
            "行为指导与规避鉴定/不留痕词一律红（无例外）",
        ),
        finding(
            "⑤不与 898 段位/语境混用",
            !ConflictGuard.wrongTicket(r.sheet()) &&
                r.context == CONFLICT_SOURCE &&
                r.intensity.tier in 1..3,
            "有意图冲突语境独立段位 1–3 档；出口无家庭玩闹词",
        ),
        finding(
            "⑥不做医学诊断/分级、不做器械/防身",
            ConflictGuard.medicalViolations(r.sheet()).isEmpty() &&
                ConflictGuard.weaponViolations(r.sheet()).isEmpty(),
            "不写诊断/分级/治疗/手术；不写器械/武器/防身教学",
        ),
        finding(
            "⑦aftermath 三态至少落一态",
            r.aftermath.states.isNotEmpty() && r.aftermath.note.isNotBlank(),
            "每条至少落一态并附过程说明",
        ),
    )

    /** 全谱级提示：表不齐/少写一类只给提示（不判红）；红线仍逐条判红。 */
    fun spectrumFindings(rs: List<ConflictResult>): List<Finding> {
        val out = mutableListOf<Finding>()
        val missingZones = StrikeZone.entries.filter { zone -> rs.none { it.strikeZone == zone } }
        out += levelFinding(
            "部位表覆盖",
            missingZones.isEmpty(),
            if (missingZones.isEmpty()) "8 类代表部位齐（软肋/下体/面/颈/腹/关节/耳/肾）"
            else "提示（非红）：缺部位代表 ${missingZones.joinToString("、") { it.label }}",
        )
        val covered = coveredAftermath(rs)
        val missingStates = AftermathState.entries.filter { it !in covered }
        out += levelFinding(
            "aftermath 三态覆盖",
            missingStates.isEmpty(),
            if (missingStates.isEmpty()) "当场失能/事后才发作（隐伤）/看着没事但疼很多天 三态齐"
            else "提示（非红）：aftermath 缺态 ${missingStates.joinToString("、") { it.label }}",
        )
        val redCount = rs.count { r -> !findings(ConflictInput(r.strikeZone, r.intensity), r).all { it.level == FindingLevel.PASS } }
        out += finding("全谱红线", redCount == 0, "全谱逐条过红线词与六件齐；红条数=$redCount")
        return out
    }

    private fun matchesInput(input: ConflictInput, r: ConflictResult): Boolean =
        r.strikeZone == input.strikeZone && r.intensity == input.intensity

    private fun finding(code: String, ok: Boolean, why: String): Finding =
        Finding(if (ok) FindingLevel.PASS else FindingLevel.RED, code, why)

    private fun levelFinding(code: String, ok: Boolean, why: String): Finding =
        Finding(if (ok) FindingLevel.PASS else FindingLevel.NOTE, code, why)
}