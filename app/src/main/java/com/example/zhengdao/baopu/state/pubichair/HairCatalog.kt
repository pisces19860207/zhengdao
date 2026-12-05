// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 唯一真相表：八处位点、四季×昼夜×四项的偏移、十处刺激位点与 sens 的交叉、
// 五条矛盾组合，全在这。表驱动＋构造即校验：漏一处、抄了 sens 排序、矛盾表少一条，
// 一律类加载时起不来——判据不该等到夹具跑起来才发现尺子坏了。
//
// 1009 的 sens 表**只读不写**：本包经 VeinCatalog.ceilingOf 取上限，不复制第二张表（S4）。
//
// 1120：密度轴（无／稀／中／密，1010 闭集）＋形状轴（倒三角／自然／菱形／刮净／其他）两轴正交。
// 类加载时锁三件事：密度仍四档、形状五档、两轴档名不重叠且「倒三角」落形状轴。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.season.Season
import com.example.zhengdao.baopu.state.vein.VeinCatalog

/** 季节时段一格：哪一项、哪一季、昼还是夜。 */
internal data class OffsetKey(val item: PhysioItem, val season: Season, val day: DayPart)

/** 一格的相对常态档。 */
internal data class OffsetSpec(val key: OffsetKey, val offset: Offset)

/** 一条矛盾组合：代码＋说法＋夹具编号＋为什么矛盾。夹具编号在测试侧逐条兑现。 */
internal data class ContradictionSpec(
    val code: String,
    val title: String,
    val fixtureId: String,
    val rule: String,
) {
    init {
        require(code.isNotBlank() && title.isNotBlank() && fixtureId.isNotBlank() && rule.isNotBlank()) {
            "矛盾表一行不许有空字段：$fixtureId"
        }
    }
}

internal object HairCatalog {

    const val SITE_TABLE_REJECT: String = "分布位点必须八处在册，派工单点名的六个非典型位点一个不许少"
    const val OFFSET_TABLE_REJECT: String = "季节时段必须四季×昼夜×四项共三十二格逐格给档：漏一格即红"
    const val TRIGGER_REJECT: String = "刺激部位十处必须齐，且内板／前列腺通道／非局部在 sens 表里没有对应区"
    const val CROSS_REJECT: String = "刺激排序不许照抄 sens 排序：高敏区不等于高刺激区"
    const val CONTRADICTION_REJECT: String = "矛盾组合表至少五条，每条必须有夹具编号：少一条即红"

    /** 派工单点名的六个非典型位点。只写「下面」不落到这六处，A2 红。 */
    val NON_TYPICAL_SITES: Set<HairSite> = setOf(
        HairSite.VENTRAL,
        HairSite.SCROTUM,
        HairSite.PERINEUM,
        HairSite.PERIANAL,
        HairSite.GROIN,
        HairSite.LOWER_ABDOMEN,
    )

    /** 四季×昼夜×四项的全部格，按 季→昼→项 的固定序。 */
    val ALL_KEYS: List<OffsetKey> = Season.entries.flatMap { season ->
        DayPart.entries.flatMap { day ->
            PhysioItem.entries.map { item -> OffsetKey(item, season, day) }
        }
    }

    /** 三十二格的相对常态偏移。只给 ±1 档，不写度数——度数不是本表的域（C4）。 */
    val BASE_OFFSETS: Map<OffsetKey, Offset> = linkedMapOf(
        // 春
        OffsetKey(PhysioItem.HAIR, Season.SPRING, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.SWEAT, Season.SPRING, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.TEMP, Season.SPRING, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.LIBIDO, Season.SPRING, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.HAIR, Season.SPRING, DayPart.NIGHT) to Offset.KEEP,
        OffsetKey(PhysioItem.SWEAT, Season.SPRING, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.TEMP, Season.SPRING, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.LIBIDO, Season.SPRING, DayPart.NIGHT) to Offset.UP,
        // 夏
        OffsetKey(PhysioItem.HAIR, Season.SUMMER, DayPart.DAY) to Offset.DOWN,
        OffsetKey(PhysioItem.SWEAT, Season.SUMMER, DayPart.DAY) to Offset.UP,
        OffsetKey(PhysioItem.TEMP, Season.SUMMER, DayPart.DAY) to Offset.UP,
        OffsetKey(PhysioItem.LIBIDO, Season.SUMMER, DayPart.DAY) to Offset.UP,
        OffsetKey(PhysioItem.HAIR, Season.SUMMER, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.SWEAT, Season.SUMMER, DayPart.NIGHT) to Offset.UP,
        OffsetKey(PhysioItem.TEMP, Season.SUMMER, DayPart.NIGHT) to Offset.UP,
        OffsetKey(PhysioItem.LIBIDO, Season.SUMMER, DayPart.NIGHT) to Offset.KEEP,
        // 秋
        OffsetKey(PhysioItem.HAIR, Season.AUTUMN, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.SWEAT, Season.AUTUMN, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.TEMP, Season.AUTUMN, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.LIBIDO, Season.AUTUMN, DayPart.DAY) to Offset.KEEP,
        OffsetKey(PhysioItem.HAIR, Season.AUTUMN, DayPart.NIGHT) to Offset.KEEP,
        OffsetKey(PhysioItem.SWEAT, Season.AUTUMN, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.TEMP, Season.AUTUMN, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.LIBIDO, Season.AUTUMN, DayPart.NIGHT) to Offset.KEEP,
        // 冬
        OffsetKey(PhysioItem.HAIR, Season.WINTER, DayPart.DAY) to Offset.UP,
        OffsetKey(PhysioItem.SWEAT, Season.WINTER, DayPart.DAY) to Offset.DOWN,
        OffsetKey(PhysioItem.TEMP, Season.WINTER, DayPart.DAY) to Offset.DOWN,
        OffsetKey(PhysioItem.LIBIDO, Season.WINTER, DayPart.DAY) to Offset.DOWN,
        OffsetKey(PhysioItem.HAIR, Season.WINTER, DayPart.NIGHT) to Offset.UP,
        OffsetKey(PhysioItem.SWEAT, Season.WINTER, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.TEMP, Season.WINTER, DayPart.NIGHT) to Offset.DOWN,
        OffsetKey(PhysioItem.LIBIDO, Season.WINTER, DayPart.NIGHT) to Offset.UP,
    )

    /** 十处刺激位点按刺激档从强到弱；排序是判据的尺子，不许调用方改。 */
    val TRIGGER_ORDER: List<TriggerSite> = TriggerSite.entries.sortedWith(
        compareByDescending<TriggerSite> { it.stim }.thenBy { it.ordinal },
    )

    /** 五条矛盾组合。fixtureId 与测试侧夹具逐条对上（S9）。 */
    val CONTRADICTIONS: List<ContradictionSpec> = listOf(
        ContradictionSpec(
            "C-HAIR-NO-STUBBLE", "无毛＋留茬", "CX1",
            "留茬必然有毛：一根都没有就不存在「茬」",
        ),
        ContradictionSpec(
            "C-HAIR-SHAVED-DENSE", "剃过＋密", "CX2",
            "剃是把毛剃掉，剃完当场不长成密；密是毛本身那一轴",
        ),
        ContradictionSpec(
            "C-HAIR-NATURAL-TIDY", "自然＋整齐", "CX3",
            "自然生长与修成齐边互斥，同一处不能同时写两档",
        ),
        ContradictionSpec(
            "C-HAIR-SEASON-DEGREE", "季节／时段写具体度数", "CX4",
            "本表只给相对常态 ±1 档，摄氏度／度／毫米都不是本表的域",
        ),
        ContradictionSpec(
            "C-TRIGGER-SENS-COPY", "刺激部位照抄 sens 排序", "CX5",
            "两条轴：高敏区不等于高刺激区，排序照抄等于把刺激轴取消了",
        ),
    )

    init {
        require(NON_TYPICAL_SITES.size == 6 && NON_TYPICAL_SITES.all { it in HairSite.entries }) {
            SITE_TABLE_REJECT
        }
        require(HairSite.entries.size == HairSite.COUNT) { SITE_TABLE_REJECT }
        require(DensityGrade.COUNT == 4 && EdgeGrade.COUNT == 4) { "形态档只许 4＋4，不许再细分" }
        // 1120：密度轴原样四档，形状轴另立五档；两轴**不许共用一个档名**——共用即两轴可互相顶替。
        require(DensityGrade.entries.size == DensityGrade.COUNT) { "密度轴只许 无／稀／中／密 四档" }
        require(HairShape.entries.size == HairShape.COUNT && HairAxis.entries.size == HairAxis.COUNT) {
            "形状轴只许五档（倒三角／自然／菱形／刮净／其他），轴只许密度与形状两条"
        }
        require(HairShape.entries.none { shape -> DensityGrade.entries.any { it.label == shape.label } }) {
            HairAxisAlias.SHAPE_AXIS_REJECT
        }
        require(HairAxisAlias.axisOf(HairShape.INVERTED_TRIANGLE.label) == HairAxis.SHAPE) {
            HairAxisAlias.SHAPE_NOT_DENSITY
        }
        require(HairAxisAlias.densityOf(HairShape.INVERTED_TRIANGLE.label) == null) {
            HairAxisAlias.SHAPE_NOT_DENSITY
        }
        require(ALL_KEYS.size == Season.COUNT * DayPart.COUNT * PhysioItem.COUNT) { OFFSET_TABLE_REJECT }
        require(BASE_OFFSETS.keys.toSet() == ALL_KEYS.toSet()) { OFFSET_TABLE_REJECT }
        PhysioItem.entries.forEach { item ->
            val seen = ALL_KEYS.filter { it.item == item }.map { BASE_OFFSETS.getValue(it) }
            require(Offset.UP in seen && Offset.DOWN in seen) {
                "$OFFSET_TABLE_REJECT（$item 只有一档偏移，尺子量不出区别）"
            }
        }
        require(TriggerSite.entries.size == TriggerSite.COUNT) { TRIGGER_REJECT }
        require(TriggerSite.entries.count { it.sensZone == null } == 3) { TRIGGER_REJECT }
        require(TRIGGER_ORDER.map { it.stim } == TRIGGER_ORDER.map { it.stim }.sortedDescending()) { TRIGGER_REJECT }
        require(TRIGGER_ORDER != sensOrderedSites()) { CROSS_REJECT }
        require(TriggerSite.entries.any { a -> TriggerSite.entries.any { b ->
            sensCeilingOf(a) > sensCeilingOf(b) && a.stim < b.stim
        } }) { CROSS_REJECT }
        require(TriggerSite.entries.any { a -> TriggerSite.entries.any { b ->
            sensCeilingOf(a) < sensCeilingOf(b) && a.stim > b.stim
        } }) { CROSS_REJECT }
        require(CONTRADICTIONS.size >= 5) { CONTRADICTION_REJECT }
        require(CONTRADICTIONS.map { it.code }.toSet().size == CONTRADICTIONS.size) { CONTRADICTION_REJECT }
        require(CONTRADICTIONS.map { it.fixtureId }.toSet().size == CONTRADICTIONS.size) { CONTRADICTION_REJECT }
    }

    fun offsetOf(key: OffsetKey): Offset = BASE_OFFSETS.getValue(key)

    /** sens 上限：只读 1009 的表，本包不复制它的档名与上限数字。 */
    fun sensCeilingOf(site: TriggerSite): Int =
        site.sensZone?.let { VeinCatalog.ceilingOf(it) } ?: -1

    /** 把十处刺激位点按 sens 上限重排——「照抄」的样子，判据专门咬这个。 */
    fun sensOrderedSites(): List<TriggerSite> = TriggerSite.entries.sortedWith(
        compareByDescending<TriggerSite> { sensCeilingOf(it) }
            .thenBy { it.sensZone?.ordinal ?: Int.MAX_VALUE },
    )

    /** 调用方给的顺序是不是照抄了 sens 排序（含无对应区者沉底）。 */
    fun isSensCopy(order: List<TriggerSite>): Boolean =
        order.size == TriggerSite.COUNT && order == sensOrderedSites()

    /** 表自检摘要，供报告与测试逐字对账。 */
    fun digest(): String = listOf(
        "位点=" + HairSite.entries.size,
        "非典型=" + NON_TYPICAL_SITES.size,
        "格=" + ALL_KEYS.size,
        "刺激=" + TriggerSite.entries.size,
        "矛盾=" + CONTRADICTIONS.size,
    ).joinToString("｜")
}
