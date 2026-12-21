// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十八批 · 玩闹落点估计查表：落点方向表、缓冲递减表、能量档索引表。
// 全表只有整数档与标签，无浮点、无积分、无连续弹道（抛物线只做档位估计）。
package com.example.zhengdao.baopu.state.impact

/**
 * 落点方向与能量档查表。
 * 区序＝[LandingZone] 声明序：腹部 下腹 肋缘 胸口 大腿 会阴 耻骨 阴囊/睾丸 阴茎根部 腹股沟 大腿内侧。
 * 方向值：2=更可能，1=可能，0=少见。
 */
internal object PlayfulLandingTable {

    private val ZERO: IntArray = IntArray(LandingZone.entries.size)

    /** 体位基准方向表（未加起跳点/高度/着地/朝向/腿位偏移）。 */
    private val BASE: Map<Posture, IntArray> = mapOf(
        //          腹 下腹 肋 胸 腿 会 耻 睾 根 股 内
        Posture.SUPINE to intArrayOf(2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1),
        Posture.SIT to intArrayOf(1, 2, 1, 1, 2, 1, 1, 1, 1, 1, 1),
        Posture.HALF_RECLINED to intArrayOf(2, 1, 1, 2, 1, 1, 1, 1, 1, 1, 1),
        Posture.STAND to intArrayOf(1, 1, 1, 2, 1, 0, 0, 0, 0, 0, 0),
    )

    /** 腿的位置偏移：分开/屈膝/一腿抬起会把下体与大腿内侧方向抬高。 */
    private val LEGS: Map<LegsPosition, IntArray> = mapOf(
        LegsPosition.TOGETHER to ZERO,
        LegsPosition.APART to intArrayOf(0, 0, 0, 0, 0, 1, 1, 1, 0, 1, 1),
        LegsPosition.BENT to intArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1),
        LegsPosition.ONE_RAISED to intArrayOf(0, 0, 0, 0, 0, 0, 1, 0, 0, 1, 1),
    )

    /** 被撞者朝向偏移。 */
    private val FACING: Map<Facing, IntArray> = mapOf(
        Facing.UP to ZERO,
        Facing.TOWARD to intArrayOf(0, 1, 0, 1, 0, 0, 0, 0, 0, 0, 0),
        Facing.AWAY to intArrayOf(0, 1, -1, -1, 1, 0, 0, 0, 0, 0, 0),
        Facing.SIDE to intArrayOf(0, 0, 1, -1, 0, 0, 0, 0, 0, 1, 1),
    )

    /** 着地部位偏移（孩子用什么着地）。 */
    private val AREA: Map<ContactArea, IntArray> = mapOf(
        ContactArea.BUTT to intArrayOf(1, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0),
        ContactArea.KNEE to intArrayOf(0, 1, 0, 0, 1, 1, 1, 0, 0, 0, 0),
        ContactArea.FOOT to intArrayOf(0, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1),
        ContactArea.HAND to intArrayOf(1, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0),
        ContactArea.HEAD to intArrayOf(0, 0, 1, 1, 0, 0, 0, 0, 0, 0, 0),
    )

    /** 起跳高度偏移。 */
    private val HEIGHT: Map<JumpHeight, IntArray> = mapOf(
        JumpHeight.LOW to intArrayOf(0, 0, -1, -1, 0, 0, 0, 0, 0, 0, 0),
        JumpHeight.MID to ZERO,
        JumpHeight.HIGH to intArrayOf(0, 0, 1, 1, 0, 0, 0, 0, 0, 0, 0),
    )

    /** 起跳点偏移。 */
    private val ORIGIN: Map<JumpOrigin, IntArray> = mapOf(
        JumpOrigin.BED_EDGE to ZERO,
        JumpOrigin.BED_HEAD to intArrayOf(0, 0, 1, 1, 0, 0, 0, 0, 0, 0, 0),
        JumpOrigin.SOFA to intArrayOf(0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0),
        JumpOrigin.FLOOR to intArrayOf(0, 0, 0, -1, 0, 0, 0, 0, 0, 0, 0),
        JumpOrigin.ON_ADULT to intArrayOf(1, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    )

    /**
     * 各区缓冲「硌度」：从 cushionTotal 里扣掉多少档才是该区有效缓冲。
     * 腹部/下腹/大腿/大腿内侧＝0（厚肉区，臀部落点按同档处理）；
     * 胸口/会阴/阴茎根部/腹股沟＝1；耻骨/肋缘/阴囊睾丸＝2（脂肪薄、骨性/缓冲差）。
     * 反例（必写）：耻骨/肋缘/睾丸脂肪薄、缓冲差 ⇒ 同能量后果比腹部/臀部高一档。
     */
    private val ZONE_HARSHNESS: IntArray = intArrayOf(
        0, // 腹部（厚缓冲）
        0, // 下腹
        2, // 肋缘（脂肪薄、骨性）
        1, // 胸口
        0, // 大腿
        1, // 会阴
        2, // 耻骨（脂肪薄、骨性）
        2, // 阴囊/睾丸（脂肪薄、缓冲差）
        1, // 阴茎根部
        1, // 腹股沟
        0, // 大腿内侧（厚缓冲）
    )

    /** 能量分档索引：起跳源 + 高度 + 起跳力 + 失控档 → 速度档（0..8 → 1..4）。 */
    private val SPEED_OF_SCORE: IntArray = intArrayOf(1, 1, 2, 2, 3, 3, 4, 4, 4)

    /** 失控档对能量档的上调：有控制 0；半失控 +1 档；完全失控 +2 档（爆发、不收力）。 */
    private val FORCE_ADD: IntArray = intArrayOf(0, 1, 2)

    /** 不确定性的固定理由（至少两项；每次输出都全给）。 */
    val UNCERTAINTY: List<String> = listOf(
        "起跳角度与身体翻转在空中无法预判：只能按档给落点集合，不能给点值",
        "落点处床垫/被褥/沙发的弹跳会改变最终接触部位",
        "大人本能护住、侧身或伸手接会改变接触部位与受力面积",
        "衣物/被子厚薄与现场滑脱不确定，缓冲只能按档估",
        "孩子落地瞬间的收力、蜷缩或伸腿不可预知",
    )

    /** 判定顺序（写进结果与出口：先减缓冲再判后果，不跳步）。 */
    val ORDER: List<String> = listOf(
        "① 落点集合（可能落在哪：集合＋概率方向）",
        "② 缓冲层先减档（皮下脂肪/肌肉/衣物/毛发 四项→cushionTotal→按落点区有效缓冲）",
        "③ 能量档（起跳源＋高度＋起跳力＋体重＋着地部位 → 727 三段映射；失控档上调）",
        "④ 后果档范围（先减缓冲再判后果；家庭玩闹一般 ≤2 档）",
        "⑤ 上限闸（3 档只在 高处＋硬着地＋无缓冲 且能量到顶时允许，并标罕见）",
    )

    /** 某区的有效缓冲档＝cushionTotal − 该区硌度（下限 0）。 */
    fun zoneCushion(zone: LandingZone, cushion: CushionProfile): Int =
        (cushion.total - ZONE_HARSHNESS[zone.ordinal]).coerceAtLeast(0)

    /** 某区的硌度档（静态表，供结构判据比较薄区 < 厚区）。 */
    fun harshness(zone: LandingZone): Int = ZONE_HARSHNESS[zone.ordinal]

    /** 能量分＝起跳源档＋高度档＋起跳力档＋失控上调档（0..8）。 */
    fun energyScore(input: PlayfulInput): Int =
        input.jumpOrigin.originTier + input.jumpHeight.level +
            input.takeoffForce.level + FORCE_ADD[input.forceControl.level]

    /** 速度档（喂 727 三段映射的第一段）。 */
    fun speedOf(input: PlayfulInput): SpeedTier = SpeedTier.of(SPEED_OF_SCORE[energyScore(input)])

    /** 孩子体重档 → 727 质量档。 */
    fun massOf(input: PlayfulInput): MassTier = MassTier.of(input.childMass.level)

    /**
     * 落点集合：11 区全列，每条只给概率方向（更可能/可能/少见）。
     * 仰卧/坐（孩子从上方落下）：下体六项最低也是「可能」，绝不因敏感删掉。
     * 排序：更可能 → 可能 → 少见，同档按区序。
     */
    fun zoneOdds(input: PlayfulInput): List<ZoneOdds> {
        val floorLower = input.posture == Posture.SUPINE || input.posture == Posture.SIT
        return LandingZone.entries.map { zone ->
            val raw = directionScore(input, zone)
            val floored = if (floorLower && zone in LOWER_BODY_ZONES) maxOf(raw, 1) else raw
            ZoneOdds(zone, ZoneDirection.of(floored.coerceIn(0, 2)))
        }.sortedWith(compareByDescending<ZoneOdds> { it.direction.level }.thenBy { it.zone.ordinal })
    }

    private fun directionScore(input: PlayfulInput, zone: LandingZone): Int {
        val i = zone.ordinal
        return BASE.getValue(input.posture)[i] +
            LEGS.getValue(input.legs)[i] +
            FACING.getValue(input.facing)[i] +
            AREA.getValue(input.contactArea)[i] +
            HEIGHT.getValue(input.jumpHeight)[i] +
            ORIGIN.getValue(input.jumpOrigin)[i]
    }

    /** 先减档后判：对每个有效落点区，后果前先扣掉该区有效缓冲档（下限 0）。 */
    fun zoneTiers(zones: List<ZoneOdds>, energyTier: Int, cushion: CushionProfile): List<Int> {
        val active = zones.filter { it.direction != ZoneDirection.RARE }.ifEmpty { zones }
        return active.map { (energyTier - zoneCushion(it.zone, cushion)).coerceIn(0, 3) }
    }

    /** 范围：默认上限 2 档；只有 rare 闸放行才允许上探 3 档；永不为单值。 */
    fun tierRange(zoneTiers: List<Int>, rare: Boolean): TierRange {
        val lo = zoneTiers.minOrNull() ?: 0
        val hiRaw = zoneTiers.maxOrNull() ?: 0
        val hi = if (rare) 3 else hiRaw.coerceAtMost(2)
        return TierRange.of(lo.coerceAtMost(hi), hi)
    }

    /** 3 档闸的三依据：高处 / 硬着地（头/膝）/ 无缓冲。缺一不给 3 档。 */
    fun rareBases(input: PlayfulInput, cushionTotal: Int): List<String> {
        val out = mutableListOf<String>()
        if (highPlace(input)) out += "高处（起跳源=${input.jumpOrigin.label}｜高度=${input.jumpHeight.label}）"
        if (input.contactArea.hard) out += "硬着地（${input.contactArea.label}）"
        if (cushionTotal == 0) out += "无缓冲（cushionTotal=0）"
        return out
    }

    /** 高处：高起跳且起跳源不是地面。 */
    fun highPlace(input: PlayfulInput): Boolean =
        input.jumpHeight == JumpHeight.HIGH && input.jumpOrigin != JumpOrigin.FLOOR

    /** 能量到顶：高＋助跑＋重＋头/膝着地（判据⑤的上探前提）。 */
    fun energyTop(input: PlayfulInput): Boolean =
        input.jumpHeight == JumpHeight.HIGH &&
            input.takeoffForce == TakeoffForce.RUN_UP &&
            input.childMass == ChildMass.HEAVY &&
            input.contactArea.hard

    /** 护住动作：护住固定「更可能」（真实里多数会被护住），接住/躲开按情境给方向。 */
    fun guardAction(input: PlayfulInput): GuardAction {
        val catchOdds = if (input.jumpHeight == JumpHeight.LOW || input.posture != Posture.STAND) {
            ZoneDirection.POSSIBLE
        } else {
            ZoneDirection.RARE
        }
        val dodgeOdds = if (input.posture == Posture.STAND || input.posture == Posture.SIT) {
            ZoneDirection.POSSIBLE
        } else {
            ZoneDirection.RARE
        }
        return GuardAction(catchOdds = catchOdds, dodgeOdds = dodgeOdds)
    }

    /** 事后两端：撞人者侧只随认知档变；被撞者侧随后果档范围给「疼但忍着 / 真疼」。 */
    fun aftermath(input: PlayfulInput, range: TierRange): Aftermath {
        val child = when (input.awareness) {
            Awareness.UNAWARE -> "觉得是玩：继续笑、继续闹、没察觉"
            Awareness.VAGUE -> "觉得是玩：停一下、看一眼，又凑上来"
            Awareness.UNDERSTANDS -> "觉得是玩：停下来问一句"
        }
        val adult = when {
            range.high >= 3 -> "真疼（说不出话、缓一会儿）"
            range.high >= 2 -> "疼但忍着（怕扫兴）或真疼（说不出话、缓一会儿）"
            else -> "疼但忍着（怕扫兴），缓一会儿就好"
        }
        return Aftermath(childSide = child, adultSide = adult)
    }

    /** 缓冲层出口句：四项＋合计＋厚区/薄区有效缓冲＋反例（必写）。 */
    fun cushionNote(cushion: CushionProfile): String {
        val thick = zoneCushion(LandingZone.ABDOMEN, cushion)
        val thin = zoneCushion(LandingZone.PUBIS, cushion)
        val head = "皮下脂肪=${cushion.fat}｜肌肉=${cushion.muscle}｜衣物=${cushion.clothing}｜" +
            "毛发(阴毛)=${cushion.hair}｜cushionTotal=${cushion.total}｜" +
            "腹部/臀部有效缓冲=${thick}档｜耻骨/肋缘/睾丸有效缓冲=${thin}档"
        val counter = "反例：耻骨/肋缘/睾丸脂肪薄、缓冲差 ⇒ 同能量后果比腹部/臀部高一档"
        return if (thin < thick) "$head｜$counter" else "$head｜$counter（当前无缓冲可用，各处同档）"
    }
}