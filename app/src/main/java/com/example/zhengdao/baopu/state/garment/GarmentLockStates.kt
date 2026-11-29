// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十九批 · 服装状态锁：五件衣物的档位与快照。
// 只给档、只记继承；不重算布料、不判定体位、不改 928 的四态判定。
// 纯数据层：零 IO、零装配、零落库。构造只拦结构性错误，语义矛盾交给判据出结论。
package com.example.zhengdao.baopu.state.garment

internal const val GARMENT_LOCK_SOURCE = "929 服装状态锁定与防漂移"
internal const val GARMENT_LOCK_AS_OF = "2026-11-29"

/** 五件衣物共用的档位身份：0＝原位，末档＝已脱。跨件只比「变没变」，不比绝对档数。 */
internal interface GarmentItemState {
    val level: Int
    val label: String
    val lastLevel: Int
    val isOff: Boolean get() = level == lastLevel
}

/** 裤子六态。半脱按「膝／踝」分档，不再细分位置。 */
internal enum class PantsState(
    override val level: Int,
    override val label: String,
) : GarmentItemState {
    IN_PLACE(0, "原位"),
    SEAM_ONLY(1, "只开缝"),
    LEG_OPEN(2, "裤管口"),
    HALF_KNEE(3, "半脱至膝"),
    HALF_ANKLE(4, "半脱至踝"),
    OFF(5, "已脱"),
    ;

    override val lastLevel: Int get() = 5

    companion object {
        const val COUNT = 6

        fun of(level: Int): PantsState = entries.first { it.level == level }
    }
}

/** 上衣六态。臂弯是「已脱但未离身」，与已脱分档。 */
internal enum class TopState(
    override val level: Int,
    override val label: String,
) : GarmentItemState {
    IN_PLACE(0, "原位"),
    LIFTED(1, "掀起"),
    UNBUTTONED(2, "解开扣"),
    OPENED(3, "敞开"),
    ARM_CROOK(4, "脱至臂弯"),
    OFF(5, "已脱"),
    ;

    override val lastLevel: Int get() = 5

    companion object {
        const val COUNT = 6

        fun of(level: Int): TopState = entries.first { it.level == level }
    }
}

/** 下身内层六态。只拉下前片算一档，不与「半脱」合并。 */
internal enum class UnderwearState(
    override val level: Int,
    override val label: String,
) : GarmentItemState {
    IN_PLACE(0, "原位"),
    FRONT_LOWERED(1, "只拉下前片"),
    THIGH(2, "拉至大腿"),
    KNEE(3, "至膝"),
    ANKLE(4, "至踝"),
    OFF(5, "已脱"),
    ;

    override val lastLevel: Int get() = 5

    companion object {
        const val COUNT = 6

        fun of(level: Int): UnderwearState = entries.first { it.level == level }
    }
}

/** 袜子三态：也要跨段继承，不许「突然光脚」。 */
internal enum class SockState(
    override val level: Int,
    override val label: String,
) : GarmentItemState {
    IN_PLACE(0, "原位"),
    HALF_OFF(1, "半脱"),
    OFF(2, "已脱"),
    ;

    override val lastLevel: Int get() = 2

    companion object {
        const val COUNT = 3

        fun of(level: Int): SockState = entries.first { it.level == level }
    }
}

/** 鞋三态：也要跨段继承，不许「突然光脚」。 */
internal enum class ShoeState(
    override val level: Int,
    override val label: String,
) : GarmentItemState {
    IN_PLACE(0, "原位"),
    HALF_OFF(1, "半脱"),
    OFF(2, "已脱"),
    ;

    override val lastLevel: Int get() = 2

    companion object {
        const val COUNT = 3

        fun of(level: Int): ShoeState = entries.first { it.level == level }
    }
}

/** 汇总档：由五件单件推出，不独立填写。NEAR 是「有单件已脱、未全脱」。 */
internal enum class UndressedTier(val level: Int, val label: String) {
    DRESSED(0, "穿齐"),
    OPENED(1, "已开未脱"),
    HALF(2, "半脱"),
    NEAR(3, "有单件已脱"),
    NUDE(4, "全裸"),
    ;

    companion object {
        const val COUNT = 5
    }
}

/** 一处快照：五件各自一档。顺序固定为裤子／上衣／内层／袜子／鞋。 */
internal data class GarmentLockSnapshot(
    val pants: PantsState = PantsState.IN_PLACE,
    val top: TopState = TopState.IN_PLACE,
    val underwear: UnderwearState = UnderwearState.IN_PLACE,
    val socks: SockState = SockState.IN_PLACE,
    val shoes: ShoeState = ShoeState.IN_PLACE,
) {
    fun items(): List<GarmentItemState> = listOf(pants, top, underwear, socks, shoes)
}

/**
 * 一段叙述的服装账。
 *
 * @param opening 本段开头；null 表示「继承上段收尾」，这是默认路径
 * @param previous 上段收尾快照；没有上段时为 null
 * @param closing 本段收尾
 * @param declaredTier 叙述里写的汇总档；必须等于单件推出的档
 * @param text 叙述正文，事件与过渡写法从这里取
 */
internal data class GarmentLockSegment(
    val id: String,
    val text: String = "",
    val opening: GarmentLockSnapshot? = null,
    val previous: GarmentLockSnapshot? = null,
    val closing: GarmentLockSnapshot = GarmentLockSnapshot(),
    val declaredTier: UndressedTier = UndressedTier.DRESSED,
) {
    init {
        require(id.isNotBlank()) { "段落缺标识：结论点名不了" }
    }
}

/** 快照键一律带 garment.lock 前缀，与 928 的 garment.state.* 区分。 */
internal object GarmentLockFields {
    const val PANTS = "garment.lock.pantsState"
    const val TOP = "garment.lock.topState"
    const val UNDERWEAR = "garment.lock.underwearState"
    const val SOCKS = "garment.lock.socksState"
    const val SHOES = "garment.lock.shoesState"
    const val TIER = "garment.lock.undressedTier"

    fun of(snapshot: GarmentLockSnapshot, tier: UndressedTier): Map<String, String> = linkedMapOf(
        PANTS to snapshot.pants.label,
        TOP to snapshot.top.label,
        UNDERWEAR to snapshot.underwear.label,
        SOCKS to snapshot.socks.label,
        SHOES to snapshot.shoes.label,
        TIER to tier.label,
    )
}
