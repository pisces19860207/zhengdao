// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 内部 3D 真值／外部 2D 呈现（分层原则）· 第一层：3D 真值通道。
//
// 三层只许单向：TRUTH_3D → PROJECTION_2D → TEXT（见 Layer.mayFeed）。
// 本文件只管第一层：七个真值量（位置/朝向/几何/碰撞/遮挡/可达/容纳）各自只认
// 已交付的提供方（票号写死成白名单，表外来源构造期当场拒）；缺项只许是 Absent，
// 且 Absent 必须写明为什么缺——下游要用的唯一读法是 TruthBundle.readingOf，
// 缺键与 Absent 一样都是缺项，绝不悄悄补默认档。
//
// 全 internal（硬规七）：公开面零变化。
package com.example.zhengdao.baopu.state.layering

/** 分层：只许顺着箭头走（3D 真值 → 2D 投影 → 文本），同层／跳层／反向一律不算。 */
internal enum class Layer(val label: String) {
    TRUTH_3D("3D真值"),
    PROJECTION_2D("2D投影"),
    TEXT("文本"),
    ;

    /** 只有两条正向边算数：3D→2D、2D→文本。反向与跳层全 false。 */
    fun mayFeed(target: Layer): Boolean = when (this) {
        TRUTH_3D -> target == PROJECTION_2D
        PROJECTION_2D -> target == TEXT
        TEXT -> false
    }
}

/**
 * 3D 真值的提供方：票号即出处，白名单见 [LayerContract.allowedProviderTickets]。
 *
 * 票号来自 859 原裁定点名的六家（655/686/741/742/790/795）＋已交付的 860（视点/场景格）
 * 与 861（遮挡三判定，复用 655 射线）；660 只作 666 轮廓的形体高度场来源（已交付）。
 */
internal enum class TruthProvider(val ticket: String, val label: String) {
    GEOMETRY_655("655", "几何内核"),
    BODY_660("660", "形体高度场"),
    CAVITY_686("686", "腔隙与碰撞"),
    CONTAINMENT_741("741", "空间容纳"),
    OPENING_742("742", "孔位约束"),
    BEARING_790("790", "方位可达"),
    CAPACITY_795("795", "容量口径"),
    VIEW_860("860", "视点与场景格"),
    OCCLUSION_861("861", "遮挡三判定"),
}

/** 3D 真值七量：每个量只许由表内提供方提供（构造期拒错配）。 */
internal enum class TruthQuantity(val label: String, val providers: Set<TruthProvider>) {
    POSITION("位置", setOf(TruthProvider.VIEW_860)),
    ORIENTATION("朝向", setOf(TruthProvider.VIEW_860, TruthProvider.BEARING_790, TruthProvider.BODY_660)),
    GEOMETRY("几何", setOf(TruthProvider.GEOMETRY_655, TruthProvider.CAVITY_686, TruthProvider.BODY_660)),
    COLLISION("碰撞", setOf(TruthProvider.CAVITY_686, TruthProvider.OPENING_742)),
    OCCLUSION("遮挡", setOf(TruthProvider.OCCLUSION_861)),
    REACHABILITY("可达", setOf(TruthProvider.BEARING_790, TruthProvider.OPENING_742)),
    CONTAINMENT("容纳", setOf(TruthProvider.CONTAINMENT_741, TruthProvider.CAPACITY_795)),
}

/** 一条 3D 真值读数：要么有（带依据词），要么缺（写明为什么缺）。 */
internal sealed interface TruthReading {

    /** 有据：依据词是提供方自己的判读词（如「视野内」「可见」「已落场景格」）。 */
    data class Present(val basis: String) : TruthReading {
        init {
            require(basis.isNotBlank()) { "有据读数必须写清依据" }
        }
    }

    /** 缺项：必须写明来源（未提供／提供方判不出），不许静默填默认值。 */
    data class Absent(val why: String) : TruthReading {
        init {
            require(why.isNotBlank()) { "缺项必须写清为什么缺" }
        }
    }
}

/** 一个已落地的真值引用：只有 Present 才配 TruthRef（类型上造不出「缺项带档」）。 */
internal data class TruthRef(
    val quantity: TruthQuantity,
    val provider: TruthProvider,
    val basis: String,
) {
    init {
        require(basis.isNotBlank()) { "真值引用必须有依据" }
        require(provider in quantity.providers) {
            "${quantity.label} 只能由 ${quantity.providers.map { it.ticket }} 提供，实为 ${provider.ticket}"
        }
    }

    fun line(): String = "${quantity.label}@${provider.ticket}=$basis"
}

/** 一个量的真值条目：提供方 ＋ 读数。 */
internal data class TruthEntry(val provider: TruthProvider, val reading: TruthReading)

/**
 * 3D 真值包：一个量至多一条；缺键＝缺项（不是默认值）。
 *
 * 构造期拒「错配提供方」：表外来源混进来当场抛。
 */
internal class TruthBundle(entries: Map<TruthQuantity, TruthEntry>) {

    private val entries: Map<TruthQuantity, TruthEntry> = entries.toMap()

    init {
        this.entries.forEach { (quantity, entry) ->
            require(entry.provider in quantity.providers) {
                "${quantity.label} 只能由 ${quantity.providers.map { it.ticket }} 提供，实为 ${entry.provider.ticket}"
            }
        }
    }

    /** 读某量：没提供或明确 Absent 都返回 Absent（缺项原样下传的唯一出口）。 */
    fun readingOf(quantity: TruthQuantity): TruthReading =
        entries[quantity]?.reading ?: TruthReading.Absent("该量未提供（缺项）")

    /** 该量若为 Present，给出可追溯引用；缺项返回 null。 */
    fun refOf(quantity: TruthQuantity): TruthRef? {
        val entry = entries[quantity] ?: return null
        val present = entry.reading as? TruthReading.Present ?: return null
        return TruthRef(quantity, entry.provider, present.basis)
    }

    /** 该量挂的提供方（缺键返回 null）。 */
    fun providerOf(quantity: TruthQuantity): TruthProvider? = entries[quantity]?.provider

    /** 已提供且为 Present 的量数（只用于读数与对账，不参与出档）。 */
    fun presentCount(): Int = TruthQuantity.entries.count { readingOf(it) is TruthReading.Present }

    companion object {
        val EMPTY: TruthBundle = TruthBundle(emptyMap())

        fun of(vararg entries: Pair<TruthQuantity, TruthEntry>): TruthBundle = TruthBundle(mapOf(*entries))
    }
}
