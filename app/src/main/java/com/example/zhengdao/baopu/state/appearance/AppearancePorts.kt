// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：三源供稿口（谁把模型递进来）。
//
// 为什么是"口"而不是"库"：仓内**本来就没有** roleId → 模型 的来源——
//   · 815 的 BodyState 由装配层持有（660 起就是"零装配"）；
//   · 852 的原话：「卡源至今是 provider 而不是真源……仓内没有 roleId→封闭档卡 的来源」；
//   · 597 只出**单图**读数，按角色归并属于装配层的活。
// 所以本包不假装自己有库：三个口由装配层注入，没注入就是**明确的缺源**（带理由），
// 不是"空表"、不是"默认值"。这套写法和 852 的 provider 缝同一路数。
//
// 缺省口一律返回 [SourceSupply.Miss] 并写明为什么——判据 R4 的"缺源 absent(reason)"
// 从这里开始：理由在源头就得说清，聚合层只负责原样带出去。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.portrait.PortraitRead
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.form.BodyState

/** 一个源的供稿结果：给了（[Hit]）／没给（[Miss]，必带理由）。 */
internal sealed interface SourceSupply<out T> {
    data class Hit<out T>(val value: T) : SourceSupply<T>

    data class Miss(val reason: String) : SourceSupply<Nothing> {
        init {
            require(reason.isNotBlank()) { "缺源必须给理由（不许空默认）" }
        }
    }
}

/** 形态源：roleId → 815 的 BodyState。 */
internal fun interface FormSupply {
    fun bodyFor(roleId: String): SourceSupply<BodyState>
}

/** 外观卡源：roleId → 817 的 CastingCard（850 的 provider 缝同形）。 */
internal fun interface CastingSupply {
    fun cardFor(roleId: String): SourceSupply<CastingCard>
}

/** 立绘源：roleId → 597 的 PortraitRead（597 只出单图读数，按角色归并由装配层做）。 */
internal fun interface PortraitSupply {
    fun portraitFor(roleId: String): SourceSupply<PortraitRead>
}

/**
 * 三源供稿口的集合。缺省＝未接线：每个口都返回"为什么没有"，
 * 于是 `appearanceReadingOf(roleId)` 在这个仓里永远给出 **Absent＋三条理由**，而不是空读数。
 */
internal class AppearanceSupplies(
    val form: FormSupply = FormSupply { SourceSupply.Miss(UNWIRED_FORM) },
    val casting: CastingSupply = CastingSupply { SourceSupply.Miss(UNWIRED_CASTING) },
    val portrait: PortraitSupply = PortraitSupply { SourceSupply.Miss(UNWIRED_PORTRAIT) },
) {
    companion object {
        const val UNWIRED_FORM: String =
            "形态源未接线：roleId→BodyState 的提供方未注入（815 的 BodyState 由装配层持有，仓内无 roleId→BodyState 来源）"
        const val UNWIRED_CASTING: String =
            "外观卡源未接线：roleId→CastingCard 的提供方未注入（852 自述仓内无 roleId→封闭档卡的来源，卡源是 provider 缝）"
        const val UNWIRED_PORTRAIT: String =
            "立绘源未接线：roleId→PortraitRead 的提供方未注入（597 只出单图读数，按角色归并归装配层）"
    }
}
