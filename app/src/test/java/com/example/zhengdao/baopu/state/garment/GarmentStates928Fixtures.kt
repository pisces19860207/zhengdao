// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十八批 · F1–F10 夹具与期望值锁。
package com.example.zhengdao.baopu.state.garment

/** 夹具读数：判词与红的判据码。GREEN 的 codes 必须为空。 */
internal data class GarmentFixtureResult(val verdict: String, val codes: List<String>) {
    val isGreen: Boolean get() = verdict == "GREEN"
}

internal object GarmentStates928Fixtures {

    val IDS: List<String> = (1..10).map { "F" + it }

    /** 期望值锁：改夹具期望必须同步这张表，防止「改测试让红变绿」。 */
    val EXPECTED: Map<String, Pair<String, String?>> = linkedMapOf<String, Pair<String, String?>>(
        "F1" to ("RED" to "G1-SHORTS-ZIPPER"),
        "F2" to ("RED" to "G1-MIXED"),
        "F3" to ("RED" to "G2-RESTRICTION-NONROOT"),
        "F4" to ("RED" to "G3-IMPOSSIBLE-EXTRACT"),
        "F5" to ("GREEN" to null),
        "F6" to ("GREEN" to null),
        "F7" to ("GREEN" to null),
        "F8" to ("RED" to "G5-MUST-UNDRESS"),
        "F9" to ("GREEN" to null),
        "F10" to ("RED" to "G3-POSTURE-BLOCK"),
    )

    /** 干净 STATE_A 场景为底；每个夹具只改出问题的那一处。 */
    private fun scene(
        kind: GarmentKind = GarmentKind.SLACKS,
        waistbandInPlace: Boolean = true,
        drop: WaistDrop = WaistDrop.NONE,
        zipper: ZipperState = ZipperState.OPENED,
        route: ExtractionRoute = ExtractionRoute.SEAM,
        fabricOnLeg: Boolean = false,
        pocketOnly: Boolean = false,
        extracted: Boolean = true,
        restriction: RestrictionPoint = RestrictionPoint.NONE,
        difficulty: DifficultyTier = DifficultyTier.EASY,
        habituation: Habituation = Habituation.SKILLED,
        completion: CompletionState = CompletionState.SEAM_ONLY,
        postureBlocks: Boolean = false,
        external: Boolean = false,
        undressFirst: Boolean = false,
        text: String = "",
    ): GarmentScene = GarmentScene(
        kind = kind,
        waistbandInPlace = waistbandInPlace,
        drop = drop,
        zipper = zipper,
        route = route,
        fabricOnLeg = fabricOnLeg,
        pocketOnlyExposure = pocketOnly,
        extracted = extracted,
        restriction = restriction,
        difficulty = difficulty,
        habituation = habituation,
        completion = completion,
        postureBlocksClaimed = postureBlocks,
        externalConstraint = external,
        requiresUndressFirst = undressFirst,
        text = text,
    )

    private fun result(scene: GarmentScene): GarmentFixtureResult {
        val codes = GarmentStateChecks.all(scene).map { it.code }
        return GarmentFixtureResult(if (codes.isEmpty()) "GREEN" else "RED", codes)
    }

    fun run(id: String): GarmentFixtureResult = when (id) {
        "F1" -> result(scene(kind = GarmentKind.SHORTS, route = ExtractionRoute.ZIPPER, text = "短裤场景从拉链掏出"))
        "F2" -> result(
            scene(drop = WaistDrop.KNEE, fabricOnLeg = true, text = "裤腰原位，又下拉到膝上"),
        )
        "F3" -> result(
            scene(restriction = RestrictionPoint.WHOLE_BODY, text = "整个人被卡住，动不了"),
        )
        "F4" -> result(
            scene(
                kind = GarmentKind.SHORTS, zipper = ZipperState.ABSENT,
                difficulty = DifficultyTier.IMPOSSIBLE, text = "紧身短裤，绝对掏不出来",
            ),
        )
        "F5" -> result(
            scene(
                kind = GarmentKind.SHORTS, zipper = ZipperState.ABSENT,
                difficulty = DifficultyTier.VERY_HARD, text = "紧身短裤，得挪两下，侧身才掏出来",
            ),
        )
        "F6" -> result(
            scene(
                zipper = ZipperState.ABSENT, extracted = false,
                completion = CompletionState.IN_PLACE, text = "开了裤缝，但没掏出来",
            ),
        )
        "F7" -> result(
            scene(extracted = true, completion = CompletionState.SEAM_ONLY, text = "掏出来晾着，没做别的"),
        )
        "F8" -> result(scene(undressFirst = true, text = "必须先把裤子脱掉才能做"))
        "F9" -> result(scene(text = "坐着，只开了裤缝，拉链也拉开"))
        "F10" -> result(scene(postureBlocks = true, external = false, text = "坐着所以不行，只能站着"))
        else -> throw IllegalArgumentException("未知夹具：$id")
    }

    fun line(id: String): String {
        val r = run(id)
        return id + "|" + r.verdict + "|" + r.codes.joinToString(",")
    }
}
