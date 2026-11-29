// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十九批 · 目录表（唯一真相源）：五件各有哪些档、跨段怎么继承、汇总怎么推出。
// 全程查表，不做布料计算、不独立填写汇总档。补档必须改这张表，别在判据里加分支。
package com.example.zhengdao.baopu.state.garment

/** 一处变化：只记档位差，不解释成因。 */
internal data class GarmentLockChange(
    val item: String,
    val from: Int,
    val to: Int,
) {
    /** 跨了几档；只用来判「一步到位」，不用来推演中间过程。 */
    val distance: Int get() = if (to >= from) to - from else from - to
}

internal object GarmentLockCatalog {

    /** 五件的档位表。顺序即快照字段顺序，改顺序等于改协议。 */
    val ITEMS: Map<String, List<GarmentItemState>> = linkedMapOf(
        "pants" to PantsState.entries,
        "top" to TopState.entries,
        "underwear" to UnderwearState.entries,
        "socks" to SockState.entries,
        "shoes" to ShoeState.entries,
    )

    private val NAMES: List<String> = ITEMS.keys.toList()

    /**
     * 覆盖自检：漏件、空表、档序断裂多算一件都出账。
     * 纯函数——变异测试可以喂删过档的表，不靠「文件里有这几个字」自证。
     */
    fun issues(table: Map<String, List<GarmentItemState>> = ITEMS): List<String> {
        val out = mutableListOf<String>()
        if (table.keys != NAMES.toSet()) out.add("K1-ITEMS:件数或件名不符")
        NAMES.forEach { name ->
            val list = table[name]
            if (list.isNullOrEmpty()) {
                out.add("K1-MISSING:$name 无档")
                return@forEach
            }
            if (list.map { it.level } != list.indices.toList()) {
                out.add("K1-ORDER:$name 档序不连续")
            }
            if (list.first().level != 0 || list.last().isOff.not()) {
                out.add("K1-END:$name 端点不是原位到已脱")
            }
        }
        return out
    }

    init {
        val found = issues()
        require(found.isEmpty()) { "服装状态锁目录不齐：" + found.joinToString("；") }
        require(PantsState.COUNT == 6 && TopState.COUNT == 6 && UnderwearState.COUNT == 6) {
            "三件主衣必须各六态"
        }
        require(SockState.COUNT == 3 && ShoeState.COUNT == 3) { "袜子与鞋必须各三态" }
    }

    val totalStates: Int get() = ITEMS.values.sumOf { it.size }

    /** 继承：本段没写开头就取上段收尾；没有上段才算全穿。 */
    fun opening(segment: GarmentLockSegment): GarmentLockSnapshot =
        segment.opening ?: segment.previous ?: GarmentLockSnapshot()

    /** 本段的五件变化，顺序固定，零变化返回空表。 */
    fun changes(segment: GarmentLockSegment): List<GarmentLockChange> {
        val from = opening(segment)
        val to = segment.closing
        return listOf(
            GarmentLockChange("pants", from.pants.level, to.pants.level),
            GarmentLockChange("top", from.top.level, to.top.level),
            GarmentLockChange("underwear", from.underwear.level, to.underwear.level),
            GarmentLockChange("socks", from.socks.level, to.socks.level),
            GarmentLockChange("shoes", from.shoes.level, to.shoes.level),
        ).filter { it.to != it.from }
    }

    /**
     * 汇总只从单件推出：先数已脱件数，再看最深档。
     * 已脱件数 1–4 记 NEAR；全部已脱记 NUDE；无人已脱再按最深档分穿齐／已开／半脱。
     */
    fun tierOf(snapshot: GarmentLockSnapshot): UndressedTier {
        val items = snapshot.items()
        val off = items.count { it.isOff }
        val deepest = items.maxOf { it.level }
        return when {
            off == items.size -> UndressedTier.NUDE
            off > 0 -> UndressedTier.NEAR
            deepest == 0 -> UndressedTier.DRESSED
            deepest <= 2 -> UndressedTier.OPENED
            else -> UndressedTier.HALF
        }
    }

    /** 一行档位表，供报告与夹具打印，档名从枚举现场取。 */
    fun line(item: String): String = ITEMS.getValue(item).joinToString("｜") { it.label }
}
