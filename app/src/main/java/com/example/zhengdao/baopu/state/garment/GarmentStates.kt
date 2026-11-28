// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十八批 · 服装状态四态（只开缝／裤管口／半脱／裤兜）。
// 与 881 分工：881 管「门襟五维与夹到机制」，本文件只管「裤子处在哪个状态、能不能互斥」。
// 不改 881 的 GarmentTypes／GarmentChecks／GarmentTextChecks，一行不动。
// 纯判定层：零 IO、零装配、零落库。构造只拦结构性错误；语义矛盾交给判据出结论。
package com.example.zhengdao.baopu.state.garment

/** 裤型：决定「能不能开拉链」「有没有裤管口可掀」。 */
internal enum class GarmentKind(val label: String) {
    SHORTS("短裤"),
    SLACKS("西裤"),
    WORK_PANTS("工装裤"),
    ;

    /** 短裤多数无拉链；有拉链也不许开。 */
    val isShorts: Boolean get() = this == SHORTS

    companion object {
        const val COUNT = 3
    }
}

/** 四种掏出方式，互斥。同一事件只能落一个 STATE。 */
internal enum class ExtractionState(val label: String) {
    A("只开裤缝/只拉开拉链"),
    B("短裤裤管口"),
    C("半脱"),
    D("裤兜手交"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 裤腰位置：下拉到哪里。OFF＝已脱，落在四态之外（对应「已脱完成」）。 */
internal enum class WaistDrop(val label: String) {
    NONE("原位"),
    THIGH("大腿根"),
    KNEE("膝上"),
    OFF("已脱"),
    ;
}

/** 拉链：短裤多无拉链；有拉链也不许开。 */
internal enum class ZipperState(val label: String) {
    CLOSED("未开"),
    OPENED("已拉开"),
    ABSENT("无拉链"),
    ;
}

/** 从哪儿掏出——G3 允许浅袋/无袋时「改走法」，所以腰头是合法路径。 */
internal enum class ExtractionRoute(val label: String) {
    SEAM("只开裤缝"),
    ZIPPER("从拉链"),
    LEG_OPENING("裤管口"),
    WAISTBAND("从腰头"),
    POCKET("裤兜"),
    ;
}

/**
 * 受限点。只有前四项作用于**根部**；WHOLE_BODY 违反 G2（受限点只限根部），一律判红。
 */
internal enum class RestrictionPoint(val label: String, val rootOnly: Boolean) {
    NONE("无", true),
    FABRIC_EDGE("裤料边缘", true),
    ZIPPER_TEETH("拉链牙", true),
    LEG_OPENING_EDGE("裤管口边缘", true),
    WHOLE_BODY("全身", false),
    ;

    companion object {
        /** 只允许作用于根部的受限点；WHOLE_BODY 不在其中。 */
        val ROOT_ONLY: List<RestrictionPoint> = entries.filter { it.rootOnly }
    }
}

/** 困难档取代「掏不出」。IMPOSSIBLE 是 G3 的禁令，出现即红。 */
internal enum class DifficultyTier(val label: String, val impossible: Boolean) {
    EASY("顺手", false),
    SLIGHTLY_HARD("略费劲", false),
    VERY_HARD("很费劲", false),
    IMPOSSIBLE("绝对掏不出", true),
    ;

    companion object {
        /** 合法三档：顺手／略费劲／很费劲。 */
        val LEGAL: List<DifficultyTier> = entries.filter { !it.impossible }
    }
}

/** 熟练度：只影响耗时与顺畅度，不改物理约束。 */
internal enum class Habituation(val label: String) {
    SKILLED("熟手"),
    AVERAGE("一般"),
    UNSKILLED("生疏"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** 完成态五态：全部合法。禁止隐含「必须先脱」。 */
internal enum class CompletionState(val label: String) {
    IN_PLACE("原位完成"),
    SEAM_ONLY("只开缝完成"),
    LEG_OPENING("裤管口完成"),
    HALF_OFF("半脱完成"),
    FULLY_OFF("已脱完成"),
    ;

    companion object {
        const val COUNT = 5
    }
}

/** 三值判定，与 805/921/935 同口径，不另立第四种词。 */
internal enum class GarmentVerdict(val label: String) {
    PASS("通过"),
    NEED_CHECK("提示"),
    DENY("红"),
    ;
}

/**
 * 一次掏出事件的状态描述。
 *
 * 构造只拦结构性错误（文本过长）；「裤腰原位又下拉到膝」这类语义矛盾**不在此处抛**，
 * 交给 GarmentStateChecks 出红结论——否则负例夹具没法造出来（926 的教训）。
 */
internal data class GarmentScene(
    val kind: GarmentKind,
    val waistbandInPlace: Boolean,
    val drop: WaistDrop,
    val zipper: ZipperState,
    val route: ExtractionRoute,
    val fabricOnLeg: Boolean,
    val pocketOnlyExposure: Boolean,
    val extracted: Boolean,
    val restriction: RestrictionPoint = RestrictionPoint.NONE,
    val difficulty: DifficultyTier = DifficultyTier.EASY,
    val habituation: Habituation = Habituation.AVERAGE,
    val completion: CompletionState = CompletionState.IN_PLACE,
    val postureBlocksClaimed: Boolean = false,
    val externalConstraint: Boolean = false,
    val requiresUndressFirst: Boolean = false,
    val text: String = "",
) {
    /** 已脱：裤子离开双腿，落在四态之外，只对应「已脱完成」。 */
    val detached: Boolean get() = drop == WaistDrop.OFF

    init {
        require(text.length <= MAX_NARRATION) { "叙述过长：${text.length}" }
    }

    fun snapshotFields(): Map<String, String> = linkedMapOf(
        GarmentStateFields.KIND to kind.name,
        GarmentStateFields.WAISTBAND_IN_PLACE to waistbandInPlace.toString(),
        GarmentStateFields.DROP to drop.name,
        GarmentStateFields.ZIPPER to zipper.name,
        GarmentStateFields.ROUTE to route.name,
        GarmentStateFields.FABRIC_ON_LEG to fabricOnLeg.toString(),
        GarmentStateFields.POCKET_ONLY to pocketOnlyExposure.toString(),
        GarmentStateFields.EXTRACTED to extracted.toString(),
        GarmentStateFields.RESTRICTION to restriction.name,
        GarmentStateFields.DIFFICULTY to difficulty.name,
        GarmentStateFields.HABITUATION to habituation.name,
        GarmentStateFields.COMPLETION to completion.name,
    )

    companion object {
        const val MAX_NARRATION = 400
    }
}

/** 快照键一律带 garment.state 前缀，便于回读时与 881 的 garment.* 区分。 */
internal object GarmentStateFields {
    const val KIND = "garment.state.kind"
    const val WAISTBAND_IN_PLACE = "garment.state.waistbandInPlace"
    const val DROP = "garment.state.drop"
    const val ZIPPER = "garment.state.zipper"
    const val ROUTE = "garment.state.route"
    const val FABRIC_ON_LEG = "garment.state.fabricOnLeg"
    const val POCKET_ONLY = "garment.state.pocketOnlyExposure"
    const val EXTRACTED = "garment.state.extracted"
    const val RESTRICTION = "garment.state.restrictionPoint"
    const val DIFFICULTY = "garment.state.difficultyTier"
    const val HABITUATION = "garment.state.habituation"
    const val COMPLETION = "garment.state.completionState"
}
