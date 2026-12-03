// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十批 · 体毛形状轴（新增）＋ 747 四个密度词的别名表。
//
// 两轴**正交**，互不约束：
// · 密度轴＝1010 闭集（正名 无／稀／中／密）——毛本身有多少；本单一个字都不改；
// · 形状轴＝本单新增五档（倒三角／自然／菱形／刮净／其他）——分布轮廓长什么样。
// 「密＋倒三角」「稀＋自然」都是合法组合；「有密度就不能有形状」＝把两轴合成一轴（V3）。
//
// 别名表**只识别、不输出**：747 分布行的四个旧词 浓密／适中／稀疏／无 从这里进档，
// 归一后写 密／中／稀／无。出口（HairSheet）读的是 DensityGrade.label，
// 别名词一旦出现在输出里，就是漏了归一（见 HairSheetTest）。
//
// 「倒三角」不在密度轴：densityOf 对它回 null，declareDensity 给它 absent(表外)；
// 判成密度 ⇒ HairChecks 的 S11 当场红。形状只有 declareShape 一条入口。
package com.example.zhengdao.baopu.state.pubichair

/**
 * 形状轴五档：倒三角／自然／菱形／刮净／其他。**闭集**，说的是分布轮廓，不说毛的多少。
 * 与密度轴的档名不许重叠（HairCatalog 类加载时 require）——重叠就等于两轴可互相顶替。
 */
internal enum class HairShape(val label: String) {
    INVERTED_TRIANGLE("倒三角"),
    NATURAL("自然"),
    DIAMOND("菱形"),
    SHAVED_CLEAN("刮净"),
    OTHER("其他"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}

/** 一个词落在哪条轴上。两轴不认的词回 null，由调用方报表外，不许兜底猜。 */
internal enum class HairAxis(val label: String) {
    DENSITY("密度"),
    SHAPE("形状"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/**
 * 别名表＋归一入口。表驱动：加一个旧写法只改 [DENSITY_ALIASES]，判据不用动。
 * 只认字面完整词，不做相似度、不做词根匹配（「无毛」不会命中「无」）。
 */
internal object HairAxisAlias {

    const val ALIAS_REJECT: String =
        "747 的分布旧词只有四个能进密度轴：浓密→密、适中→中、稀疏→稀、无→无；表外说法一律 absent(表外)"
    const val SHAPE_NOT_DENSITY: String =
        "「倒三角」是形状轴的档，不是密度档：判成密度即红（密度只有无／稀／中／密）"
    const val SHAPE_AXIS_REJECT: String =
        "形状轴与密度轴不许共用档名：「倒三角」只属形状轴"

    /**
     * 747 分布行的四个旧词 → 1010 正名档。**只识别、不输出**。
     * 顺序即 747 原文顺序，便于逐行对账。
     */
    val DENSITY_ALIASES: Map<String, DensityGrade> = linkedMapOf(
        "浓密" to DensityGrade.DENSE,
        "适中" to DensityGrade.MEDIUM,
        "稀疏" to DensityGrade.SPARSE,
        "无" to DensityGrade.NONE,
    )

    /** 正名本身也认（「无」既是别名也是正名，两边同值）。 */
    private val CANONICAL_DENSITY: Map<String, DensityGrade> =
        DensityGrade.entries.associateBy { it.label }

    private val CANONICAL_SHAPE: Map<String, HairShape> =
        HairShape.entries.associateBy { it.label }

    /** 密度轴认词：别名先查，正名兜底；认不出回 null（不猜、不钳到最近档）。 */
    fun densityOf(word: String): DensityGrade? =
        DENSITY_ALIASES[word] ?: CANONICAL_DENSITY[word]

    /** 形状轴认词：只有五档正名；旧说法不进形状轴（不扩表）。 */
    fun shapeOf(word: String): HairShape? = CANONICAL_SHAPE[word]

    /** 这个词落在哪条轴；两轴都不认回 null。 */
    fun axisOf(word: String): HairAxis? = when {
        densityOf(word) != null -> HairAxis.DENSITY
        shapeOf(word) != null -> HairAxis.SHAPE
        else -> null
    }

    /** 747 分布行的口径入口：认得出给档，认不出（含「倒三角」）一律 absent(表外)。 */
    fun declareDensity(word: String): Decl<DensityGrade> =
        densityOf(word)?.let { Decl.of(it) } ?: Decl.offTable()

    /** 形状入口只有这一条：认不出即 absent(表外)，不往密度轴借档。 */
    fun declareShape(word: String): Decl<HairShape> =
        shapeOf(word)?.let { Decl.of(it) } ?: Decl.offTable()

    /** 这个词是不是「别名」（写了要归一、出口不许出现）。正名不算别名。 */
    fun isAliasWord(word: String): Boolean =
        DENSITY_ALIASES[word]?.let { it.label != word } == true

    /** 出口归一：别名词→正名；正名原样；认不出原样回（由调用方报表外）。 */
    fun canonicalDensityWord(word: String): String = densityOf(word)?.label ?: word

    /** 表自检摘要，供报告与测试逐字对账。 */
    fun digest(): String = listOf(
        "形状=" + HairShape.entries.size,
        "别名=" + DENSITY_ALIASES.size,
        "轴=" + HairAxis.entries.size,
        "倒三角轴=" + (axisOf("倒三角")?.label ?: "无"),
    ).joinToString("｜")
}
