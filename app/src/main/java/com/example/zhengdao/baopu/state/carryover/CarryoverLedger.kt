// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十五批 · 余量清单本体：十格，每格三态之一（有值／已清／缺记）。
//
// 为什么是「三态」而不是「值 + 可空」：可空字段最容易被顺手填成基线，
//   「缺记」与「已经回到基线」是两件事，混成一个 null 就再也分不开。
//   → 有值=余量还在；已清=余量没了且写清凭什么没的；缺记=本场压根没记这一项。
//
// 清单只装「落下来的事实」：这里不做任何按速率重算，也不认识任何生理公式。
package com.example.zhengdao.baopu.state.carryover

/** 一格余量。三态互斥，构造即守：有值不许空、已清必须有依据、缺记必须写理由。 */
internal sealed class Slot {

    abstract val item: ResidueItem

    /** 余量还在。value 是上一场落下来的原话，原样带过去，不改写。 */
    internal data class Present(
        override val item: ResidueItem,
        val value: String,
        val origin: SlotOrigin,
    ) : Slot() {
        init {
            require(value.isNotBlank()) { "有值就得有内容" }
        }

        override fun line(): String = item.label + "＝" + value + "（" + origin.label + "）"
    }

    /** 余量已经没了，并且写清了凭什么没的。 */
    internal data class Cleared(
        override val item: ResidueItem,
        val cause: ClearCause,
        val basis: String,
    ) : Slot() {
        init {
            require(basis.isNotBlank()) { "清掉余量要写依据" }
            CarryoverGuard.requireStated(basis)
        }

        override fun line(): String = item.label + "＝已清（" + cause.label + "：" + basis + "）"
    }

    /** 本场没记这一项。缺就写缺，不许拿基线顶上。 */
    internal data class Absent(
        override val item: ResidueItem,
        val reason: String,
    ) : Slot() {
        init {
            require(reason.isNotBlank()) { "缺项必须写清为什么没记" }
            CarryoverGuard.requireStated(reason)
        }

        override fun line(): String = item.label + "＝缺记（" + reason + "）"
    }

    abstract fun line(): String

    val isPresent: Boolean get() = this is Present
}

/**
 * 一份余量清单。构造只走 [of]，它要求十项齐、不重复、每格自洽；
 * 不合格当场抛，半成品清单结构上造不出来。
 */
internal class CarryoverLedger private constructor(val slots: List<Slot>) {

    private val byItem: Map<ResidueItem, Slot> = slots.associateBy { it.item }

    fun slot(item: ResidueItem): Slot = byItem.getValue(item)

    /** 未完成动作：挂在清单上、还没了结的那些。 */
    fun openActions(): List<String> = slots
        .filterIsInstance<Slot.Present>()
        .filter { it.item == ResidueItem.UNFINISHED }
        .map { it.value }

    fun line(): String = slots.joinToString("\n") { it.line() }

    companion object {
        /** 唯一入口：先过结构检查（R1），不合格直接抛。 */
        fun of(slots: List<Slot>): CarryoverLedger {
            val bad = CarryoverChecks.structural(slots).filter { it.verdict != CarryVerdict.PASS }
            require(bad.isEmpty()) {
                "余量清单不合格：" + bad.joinToString("；") { it.code + " " + it.why }
            }
            return CarryoverLedger(slots)
        }

        /** 一场什么都没记：十项都在，但是十条「缺记」。这是合法的空清单，不是空表。 */
        fun unrecorded(reason: String): CarryoverLedger =
            of(ResidueItem.ordered().map { Slot.Absent(it, reason) })
    }
}
