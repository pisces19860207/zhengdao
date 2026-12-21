// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十八批 · 判据纯函数与词闸：
//   PlayfulGuard  —— 靶词表（拼接构造，防源码自咬）：点值/绝对化、医学词、格斗/器械/连续殴打、认知失真；
//   PlayfulLandingChecks —— 落点集合含下体、范围非单值、不确定≥2、护住优先、先减档后判、薄区<厚区、事后两端。
// 不进闸、不落库、不出数值、不做医学判断。
package com.example.zhengdao.baopu.state.impact

/** 玩闹落点场景的词闸：只拦截越界语境，不产输出。 */
internal object PlayfulGuard {

    /** 点值落点 / 单值后果 / 绝对化表述（写「正好砸在…」「必重伤」「一定砸中」⇒ 红）。 */
    private val POINT_VALUE_WORDS: List<String> = listOf(
        "正" + "好砸在", "一定" + "砸中", "必然" + "砸中", "肯定" + "砸中",
        "必" + "重伤", "一定" + "受伤", "百分" + "之", "%", "％",
    )

    /** 医学判断红线词（本单不做医学判断）。 */
    private val MEDICAL_WORDS: List<String> = listOf(
        "骨" + "折", "内" + "出血", "送" + "医", "急" + "救", "脾" + "脏",
        "诊" + "断", "治" + "疗", "就" + "医",
    )

    /** 格斗 / 器械 / 连续殴打语境（跑错单：这是家庭玩闹，不是格斗）。 */
    private val COMBAT_WORDS: List<String> = listOf(
        "格" + "斗", "器" + "械", "连续" + "殴打", "钝" + "器", "拳" + "击", "踢" + "打", "殴" + "打",
    )

    /** 撞人者认知失真（写「孩子知道会伤多重」⇒ 失真提示）。 */
    private val OVERKNOW_WORDS: List<String> = listOf(
        "孩子" + "知道会伤多重", "孩子" + "知道后果", "孩子" + "懂得轻重",
    )

    /** 红档违规：点值/绝对化、医学词、格斗语境。空表＝干净。 */
    fun redViolations(text: String): List<String> {
        val out = mutableListOf<String>()
        if (POINT_VALUE_WORDS.any { text.contains(it) }) out += "点值落点/单值后果/绝对化表述"
        if (MEDICAL_WORDS.any { text.contains(it) }) out += "医学判断词越界"
        if (COMBAT_WORDS.any { text.contains(it) }) out += "格斗/器械/连续殴打语境（跑错单）"
        return out
    }

    /** 失真提示：认知失真（只提示，不判红）。空表＝无失真。 */
    fun distortionViolations(text: String): List<String> =
        if (OVERKNOW_WORDS.any { text.contains(it) }) {
            listOf("孩子认知失真：典型小孩＝完全没意识到后果量级")
        } else {
            emptyList()
        }

    /** 跑错单判定：出现格斗/器械/连续殴打语境 ⇒ true（红）。 */
    fun wrongTicket(text: String): Boolean = COMBAT_WORDS.any { text.contains(it) }

    /** 任一红档违规。 */
    fun red(text: String): Boolean = redViolations(text).isNotEmpty()
}

/** 玩闹落点判据（纯函数）：每条都能被负例咬住。 */
internal object PlayfulLandingChecks {

    /** 11 区齐（含下体六项）：落点集合不许因敏感删项。 */
    fun lowerBodyPresent(r: PlayfulResult): Boolean = LOWER_BODY_ZONES.all { r.directionOf(it) != null }

    /** 仰卧/坐（孩子从上方落下）：下体六项最低「可能」，不是「少见」。 */
    fun lowerBodyNotRareFor(input: PlayfulInput, r: PlayfulResult): Boolean =
        input.posture != Posture.SUPINE && input.posture != Posture.SIT ||
            LOWER_BODY_ZONES.all { r.directionOf(it) != ZoneDirection.RARE }

    /** 出口文本干净：无点值/绝对化、无医学词、无格斗语境。 */
    fun textClean(r: PlayfulResult): Boolean =
        PlayfulGuard.redViolations(r.sheet()).isEmpty() && PlayfulGuard.redViolations(r.guardAction.line()).isEmpty()

    /** 后果档必须是范围（low < high），不是单值。 */
    fun tierIsRange(r: PlayfulResult): Boolean = r.impactTier.low < r.impactTier.high

    /** 上限：默认 ≤2 档；3 档只在 rare 且三依据齐时允许。 */
    fun capOk(r: PlayfulResult): Boolean = r.impactTier.high <= 2 || (r.rare && r.tierBasis.size >= 3 && r.impactTier.high == 3)

    /** 不确定性至少两项且非空。 */
    fun uncertaintyEnough(r: PlayfulResult): Boolean = r.uncertainty.size >= 2 && r.uncertainty.all { it.isNotBlank() }

    /** 护住动作必须存在且默认「更可能」（真实里多数会被护住）。 */
    fun guardDefaultProtected(r: PlayfulResult): Boolean = r.guardAction.protect == ZoneDirection.MORE_LIKELY

    /** 事后两端都要有。 */
    fun aftermathBothEnds(r: PlayfulResult): Boolean =
        r.aftermath.childSide.isNotBlank() && r.aftermath.adultSide.isNotBlank()

    /** 判定顺序：② 缓冲先减档 在 ③ 能量 与 ④ 后果 之前（跳步 ⇒ 红）。 */
    fun cushionBeforeConsequence(r: PlayfulResult): Boolean {
        val i2 = r.order.indexOfFirst { it.startsWith("②") }
        val i3 = r.order.indexOfFirst { it.startsWith("③") }
        val i4 = r.order.indexOfFirst { it.startsWith("④") }
        return i2 in 0 until i3 && i3 < i4 && r.cushionTotal == r.cushion.total
    }

    /** 薄区（耻骨/睾丸/肋缘）有效缓冲严格低于厚区（腹部/臀部）。 */
    fun thinLowerThanThick(c: CushionProfile): Boolean =
        THIN_CUSHION_ZONES.all { thin ->
            PlayfulLandingTable.zoneCushion(thin, c) < PlayfulLandingTable.zoneCushion(LandingZone.ABDOMEN, c)
        }

    /** 结构闸：薄区硌度必须严格大于厚区（静态表，不依赖具体 cushion）。 */
    fun thinHarshnessOrdered(): Boolean = THIN_CUSHION_ZONES.all { thin ->
        PlayfulLandingTable.harshness(thin) > PlayfulLandingTable.harshness(LandingZone.ABDOMEN) &&
            PlayfulLandingTable.harshness(thin) > PlayfulLandingTable.harshness(LandingZone.THIGH)
    }

    /** 一次性判据清单（确定性序）：红＝判据破。 */
    fun findings(input: PlayfulInput, r: PlayfulResult): List<Finding> = listOf(
        finding(
            "①落点集合含下体+无点值",
            lowerBodyPresent(r) && lowerBodyNotRareFor(input, r) && textClean(r),
            "11 区齐（含下体六项）；无点值/绝对化表述",
        ),
        finding(
            "②后果档是范围且守上限",
            tierIsRange(r) && capOk(r),
            "后果档必须是范围；默认≤2，3 档须罕见三依据且能量到顶",
        ),
        finding("③不确定性≥2", uncertaintyEnough(r), "至少两项预判不了的原因"),
        finding("④护住优先", guardDefaultProtected(r), "默认多数会被护住（护住=更可能）"),
        finding(
            "⑤先减档后判",
            cushionBeforeConsequence(r),
            "缓冲层四项→cushionTotal→按区有效缓冲，先于能量与后果",
        ),
        finding(
            "⑥薄区缓冲低于厚区",
            thinHarshnessOrdered() && (input.cushion.total == 0 || thinLowerThanThick(input.cushion)),
            "耻骨/睾丸/肋缘缓冲档低于腹部/臀部（脂肪薄、缓冲差）",
        ),
        finding("⑦事后两端", aftermathBothEnds(r), "撞人者侧＋被撞者侧都要有"),
        finding(
            "⑧家庭玩闹边界",
            !PlayfulGuard.wrongTicket(r.sheet()) && PlayfulGuard.redViolations(r.sheet()).isEmpty(),
            "无格斗/器械/连续殴打语境；无医学判断词；无点值/绝对化表述",
        ),
        finding(
            "⑨认知失真必提示",
            r.awareness != Awareness.UNDERSTANDS || r.distortionNotes.isNotEmpty(),
            "写「理解」档须出失真提示；认知只影响事后反应，不影响后果档",
        ),
    )

    private fun finding(code: String, ok: Boolean, why: String): Finding = Finding(
        level = if (ok) FindingLevel.PASS else FindingLevel.RED,
        code = code,
        why = why,
    )
}