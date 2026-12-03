// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 断言与结论的形状：
// · 七个字段各自「有档」或「缺席（未声明／表外）」，缺字段本身就造得出，交给判据咬（S1/S10/S11）；
// · S1 三件齐＝体毛（分布＋形状＋边界＋位点＋体味）＋季节时段＋刺激部位，缺一件即红；
// · 三态词表沿用 805 的 [Verdict]（过／须核／红），本包不另立同义词。
//
// 第一千一百二十批：体毛件里多一条**形状轴**（[HairShape]），与分布（密度）两轴正交：
// 密＋倒三角、稀＋自然都装得下；缺席照样逐字写 absent(...)，不拿「自然」顶上。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.bodyparts.Verdict

/**
 * 一格声明：要么有档，要么有缺席原因，二者恰一。
 * 这是 S10/S11 的机器落点——AI 想补一个「看起来合理」的档，结构上就补不出来。
 */
internal data class Decl<T>(val value: T?, val absence: Absence? = null) {
    init {
        require((value == null) != (absence == null)) { "一格声明必须有档或有缺席原因，二者恰一" }
    }

    /** 出口写法：有档给档名，没档就逐字写 absent(未声明) 或 absent(表外)。 */
    fun word(show: (T) -> String): String =
        value?.let(show) ?: "absent(" + absence!!.label + ")"

    val isAbsent: Boolean get() = value == null

    companion object {
        fun <T> of(value: T): Decl<T> = Decl(value, null)

        fun <T> undeclared(): Decl<T> = Decl(null, Absence.UNDECLARED)

        fun <T> offTable(): Decl<T> = Decl(null, Absence.OFF_TABLE)
    }
}

/** 季节时段的一整份断言：三十二格必须齐，缺一格起不来。 */
internal data class SeasonTimeClaim(
    val offsets: Map<OffsetKey, Offset>,
    val note: String = "",
) {
    init {
        require(offsets.keys.toSet() == HairCatalog.ALL_KEYS.toSet()) {
            "季节时段必须四季×昼夜×四项共三十二格齐：这里只有 ${offsets.size} 格"
        }
    }

    /**
     * 逐格出行。序由目录钉死（季→昼→项），档只认**本份断言**收到的 offsets——
     * 目录基准是造夹具用的底稿，不是这条线的读源：读目录等于把角色提交的三十二格扔掉（1105 病根）。
     */
    fun line(): String = HairCatalog.ALL_KEYS.joinToString("｜") { key ->
        key.season.label + key.day.label + key.item.label + "=" + offsets.getValue(key).label
    }
}

/** 刺激部位的一整份断言：十处按刺激强弱排序，次序就是判据要检查的东西。 */
internal data class TriggerClaim(
    val sites: List<TriggerSite>,
    val note: String = "",
) {
    init {
        require(sites.isNotEmpty()) { "刺激部位至少给一处" }
        require(sites.distinct().size == sites.size) { "同一处刺激部位只记一笔" }
    }

    fun labels(): String = sites.joinToString(">") { it.label }
}

/**
 * 一条体毛断言。构造口 [of] 允许字段缺席——缺席不是构造错误，是判据要报的缺口，
 * 提前拦掉就看不到 S1/S10 了。
 */
internal data class HairClaim private constructor(
    val density: Decl<DensityGrade>,
    val shape: Decl<HairShape>,
    val edge: Decl<EdgeGrade>,
    val sites: Decl<Set<HairSite>>,
    val odor: Decl<OdorGrade>,
    val seasonTime: Decl<SeasonTimeClaim>,
    val trigger: Decl<TriggerClaim>,
    val note: String,
    val hygieneNote: String?,
) {
    fun siteLabels(): String = sites.value?.joinToString("·") { it.label } ?: "absent(" + sites.absence!!.label + ")"

    fun declLabels(): String = listOf(
        "分布=" + density.word { it.label },
        "形状=" + shape.word { it.label },
        "边界=" + edge.word { it.label },
        "体味=" + odor.word { it.label },
    ).joinToString("｜")

    companion object {
        /** 唯一构造口：null 的字段转成 absent(未声明)，表外声明原样传进来。 */
        fun of(
            density: Decl<DensityGrade>? = null,
            shape: Decl<HairShape>? = null,
            edge: Decl<EdgeGrade>? = null,
            sites: Decl<Set<HairSite>>? = null,
            odor: Decl<OdorGrade>? = null,
            seasonTime: Decl<SeasonTimeClaim>? = null,
            trigger: Decl<TriggerClaim>? = null,
            note: String = "",
            hygieneNote: String? = null,
        ): HairClaim = HairClaim(
            density = density ?: Decl.undeclared(),
            shape = shape ?: Decl.undeclared(),
            edge = edge ?: Decl.undeclared(),
            sites = sites ?: Decl.undeclared(),
            odor = odor ?: Decl.undeclared(),
            seasonTime = seasonTime ?: Decl.undeclared(),
            trigger = trigger ?: Decl.undeclared(),
            note = note,
            hygieneNote = hygieneNote,
        )
    }
}

/** 一条结论：三态＋代码＋理由。 */
internal data class HairFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
    }

    fun line(): String = "[" + verdict.label + "] " + code + "：" + why
}
