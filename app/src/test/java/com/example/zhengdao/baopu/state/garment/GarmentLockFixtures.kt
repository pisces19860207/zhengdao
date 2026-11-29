// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十九批 · F1–F10 夹具与期望值锁；F11 是 K4／V3 的专用补充夹具。
package com.example.zhengdao.baopu.state.garment

/** 夹具读数：判词与非通过码。GREEN 的 codes 必须为空。 */
internal data class LockFixtureResult(val verdict: String, val codes: List<String>) {
    val findings: List<String> get() = codes
}

internal object GarmentLockFixtures {

    val IDS: List<String> = (1..10).map { "F" + it } + "F11"

    /** 期望值锁：改夹具期望必须同步这张表，防止「改测试让红变绿」。 */
    val EXPECTED: Map<String, Pair<String, String?>> = linkedMapOf<String, Pair<String, String?>>(
        "F1" to ("RED" to GarmentLockChecks.K2_NO_EVENT),
        "F2" to ("RED" to GarmentLockChecks.K3_SKIP),
        "F3" to ("GREEN" to null),
        "F4" to ("GREEN" to null),
        "F5" to ("RED" to GarmentLockChecks.K5_TIER),
        "F6" to ("RED" to GarmentLockChecks.K2_NO_EVENT),
        "F7" to ("RED" to GarmentLockChecks.K2_NO_EVENT),
        "F8" to ("GREEN" to null),
        "F9" to ("WARN" to GarmentLockChecks.K6_TRANSITION),
        "F10" to ("RED" to GarmentLockChecks.K7_JUDGE),
        "F11" to ("RED" to GarmentLockChecks.K4_NO_INHERIT),
    )

    private fun snap(
        pants: PantsState = PantsState.IN_PLACE,
        top: TopState = TopState.IN_PLACE,
        underwear: UnderwearState = UnderwearState.IN_PLACE,
        socks: SockState = SockState.IN_PLACE,
        shoes: ShoeState = ShoeState.IN_PLACE,
    ): GarmentLockSnapshot = GarmentLockSnapshot(pants, top, underwear, socks, shoes)

    private val dressed: GarmentLockSnapshot = snap()

    private fun result(segment: GarmentLockSegment): LockFixtureResult {
        val findings = GarmentLockChecks.all(segment)
        val verdict = when (GarmentLockChecks.verdictOf(findings)) {
            LockVerdict.PASS -> "GREEN"
            LockVerdict.HINT -> "WARN"
            LockVerdict.DENY -> "RED"
        }
        return LockFixtureResult(verdict, GarmentLockChecks.issueCodes(findings))
    }

    fun run(id: String): LockFixtureResult = when (id) {
        // 上段到膝、本段到踝，中间无动作：跨段漂移必须红。
        "F1" -> result(
            segment(
                id,
                previous = snap(pants = PantsState.HALF_KNEE),
                closing = snap(pants = PantsState.HALF_ANKLE),
                tier = UndressedTier.HALF,
            ),
        )
        // 原位到已脱一步到位，虽有动作但没写连续过程。
        "F2" -> result(
            segment(
                id,
                text = "一把扯掉裤子",
                closing = snap(pants = PantsState.OFF),
                tier = UndressedTier.NEAR,
            ),
        )
        // 半脱状态连着三段没变：无变化就不需要事件，是防误杀的负例。
        "F3" -> result(
            segment(
                id,
                previous = snap(pants = PantsState.HALF_KNEE),
                closing = snap(pants = PantsState.HALF_KNEE),
                tier = UndressedTier.HALF,
            ),
        )
        // 往下一蹲，裤腰滑到膝下：外力＋写出来的下滑，允许。
        "F4" -> result(
            segment(
                id,
                text = "往下一蹲，裤腰滑到膝下",
                closing = snap(pants = PantsState.HALF_KNEE),
                tier = UndressedTier.HALF,
            ),
        )
        // 自报全裸，五件却都没动：汇总与单件矛盾。
        "F5" -> result(segment(id, tier = UndressedTier.NUDE))
        // 衬衫在身到全身脱掉，没有动作。
        "F6" -> result(
            segment(
                id,
                closing = snap(
                    pants = PantsState.OFF, top = TopState.OFF,
                    underwear = UnderwearState.OFF, socks = SockState.OFF,
                    shoes = ShoeState.OFF,
                ),
                tier = UndressedTier.NUDE,
            ),
        )
        else -> runTail(id)
    }

    /** 后半段夹具单独成函数：判据不变，只压住 detekt 的 LongMethod 提示。 */
    private fun runTail(id: String): LockFixtureResult = when (id) {
        // 穿鞋到光脚，没有动作。
        "F7" -> result(segment(id, closing = snap(shoes = ShoeState.OFF), tier = UndressedTier.NEAR))
        // 三下两下扒了只剩袜子：写了连续动作，允许跨档。
        "F8" -> result(
            segment(
                id,
                text = "三下两下扒了只剩袜子",
                closing = snap(
                    pants = PantsState.OFF, top = TopState.OFF, underwear = UnderwearState.OFF,
                ),
                tier = UndressedTier.NEAR,
            ),
        )
        // 只有过渡腔：提示，不判红。
        "F9" -> result(
            segment(
                id,
                text = "接着裤子就脱了",
                closing = snap(pants = PantsState.OFF),
                tier = UndressedTier.NEAR,
            ),
        )
        // 评价体位：红。
        "F10" -> result(segment(id, text = "这种姿势很不雅"))
        // 显式开头与上段收尾打架且无事件：K4 专用。
        "F11" -> result(
            segment(
                id,
                opening = dressed,
                previous = snap(shoes = ShoeState.OFF),
                closing = dressed,
            ),
        )
        else -> throw IllegalArgumentException("未知夹具：$id")
    }

    fun line(id: String): String {
        val value = run(id)
        return id + "|" + value.verdict + "|" + value.codes.joinToString(",")
    }

    /** 默认由单件推出汇总；只有显式给 tier 的夹具才造自报冲突。 */
    private fun segment(
        id: String,
        text: String = "",
        opening: GarmentLockSnapshot? = null,
        previous: GarmentLockSnapshot? = null,
        closing: GarmentLockSnapshot = dressed,
        tier: UndressedTier = GarmentLockCatalog.tierOf(closing),
    ): GarmentLockSegment = GarmentLockSegment(
        id = id,
        text = text,
        opening = opening,
        previous = previous,
        closing = closing,
        declaredTier = tier,
    )
}
