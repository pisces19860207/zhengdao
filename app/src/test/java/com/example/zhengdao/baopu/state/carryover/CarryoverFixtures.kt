// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百二十五批 · 夹具：一场刚打完的实录，十项都有值；换项即成「坏形态」。
package com.example.zhengdao.baopu.state.carryover

internal object CarryoverFixtures {

    fun present(item: ResidueItem, value: String): Slot = Slot.Present(item, value, SlotOrigin.OBSERVED)

    /** 基准十项：一场刚结束、什么都没收拾的实录。 */
    private val base: Map<ResidueItem, Slot> = mapOf(
        ResidueItem.STAMINA to present(ResidueItem.STAMINA, "汗还没落，腿发沉"),
        ResidueItem.SWEAT to present(ResidueItem.SWEAT, "衬衫前襟湿了一片"),
        ResidueItem.CLOTHING to present(ResidueItem.CLOTHING, "衬衫起皱，扣子散了两颗"),
        ResidueItem.CLEANLINESS to present(ResidueItem.CLEANLINESS, "一整天没洗"),
        ResidueItem.INJURY to present(ResidueItem.INJURY, "左肩三道抓痕，还在渗血"),
        ResidueItem.TURGOR to present(ResidueItem.TURGOR, "包皮口略水肿，触碰即躲"),
        ResidueItem.WARMTH to present(ResidueItem.WARMTH, "刚拌过嘴，话是冷的"),
        ResidueItem.POSTURE to present(ResidueItem.POSTURE, "坐在沙发扶手边，侧身"),
        ResidueItem.STAMP to present(ResidueItem.STAMP, "第 12 场 22:40"),
        ResidueItem.UNFINISHED to present(ResidueItem.UNFINISHED, "那句话没说完，被门铃打断"),
    )

    /** 十项槽位，按清单顺序，可换项。 */
    fun slots(vararg overrides: Slot): List<Slot> {
        val merged = base.toMutableMap()
        overrides.forEach { merged[it.item] = it }
        return ResidueItem.ordered().map { merged.getValue(it) }
    }

    /** 合格清单。 */
    fun ledger(vararg overrides: Slot): CarryoverLedger = CarryoverLedger.of(slots(*overrides))

    /** 缺一项的槽位清单：用来证明「缺项不许顶替，构造就起不来」。 */
    fun slotsMissing(item: ResidueItem): List<Slot> = slots().filter { it.item != item }

    val injuryValue: String = "左肩三道抓痕，还在渗血"
    val unfinishedValue: String = "那句话没说完，被门铃打断"
}
