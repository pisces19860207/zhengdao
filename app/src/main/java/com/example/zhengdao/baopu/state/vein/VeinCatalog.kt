// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 唯一真相表：八区敏感上限、八区可用驱动、七处位置序、显度与可见档的对应，全在这。
//
// 表驱动＋构造即校验：漏一区、上限降档、驱动错配、位置序断号，一律在类加载时起不来——
// 判据不该等到跑夹具才发现表坏了。派工单给的定性锚（包皮口缘较敏／系带最敏之一／冠状沟较敏／
// 其余一般）在这里落成上限，并且**逐条钉住**：把上限降下来（比如把系带降成 2）即红。
//
// 为什么上限是「钉住」而不是「默认」：敏感度一旦能随手降档，「环切后口缘仍很敏」这类矛盾
// 就永远碰不到上限那道闸，S5 就只剩一条孤零零的分支。上限是判据的尺子，尺子不许悄悄改。
package com.example.zhengdao.baopu.state.vein

/** 一区的敏感口径：上限几档、哪些驱动说得通、派工单的定性锚是原话。 */
internal data class SensSpec(
    val zone: SensZone,
    val ceiling: Int,
    val drivers: Set<VeinDriver>,
    val anchor: String,
) {
    init {
        require(ceiling in 0..SensGrade.MAX) { "${zone.label} 上限越界：$ceiling" }
        require(drivers.isNotEmpty()) { "${zone.label} 一条驱动都不给：非零档将无从解释" }
        require(anchor.isNotBlank()) { "${zone.label} 缺定性锚：档位不许无出处" }
    }
}

internal object VeinCatalog {

    const val SENS_TABLE_REJECT: String = "敏感表必须八区逐区在册：漏一区即红"
    const val SENS_ANCHOR_REJECT: String = "敏感上限与派工单的定性锚不符：上限是判据的尺子，不许降档"
    const val DRIVER_TABLE_REJECT: String = "驱动必须按黏膜／皮肤分开：皮厚不改黏膜敏感，黏膜/角化不改皮下血管可见"
    const val SITE_ORDER_REJECT: String = "七处位置必须从属序连续编号且主干只有一处"
    const val PROMINENCE_REJECT: String = "显度与可见档的对应必须逐档写明：不显就是不可见"

    /** 黏膜区可用驱动：角化/黏膜、暴露、充血、个体、年龄。**皮厚不进**（皮厚不决定黏膜神经密度）。 */
    private val MUCOSAL_DRIVERS: Set<VeinDriver> = setOf(
        VeinDriver.MUCOSA_KERATIN,
        VeinDriver.EXPOSURE,
        VeinDriver.ENGORGEMENT,
        VeinDriver.INDIVIDUAL,
        VeinDriver.AGE,
    )

    /** 皮肤区可用驱动：皮厚、暴露、充血、个体、年龄。**黏膜/角化不进**（那些区没有黏膜）。 */
    private val SKIN_DRIVERS: Set<VeinDriver> = setOf(
        VeinDriver.SKIN_THICKNESS,
        VeinDriver.EXPOSURE,
        VeinDriver.ENGORGEMENT,
        VeinDriver.INDIVIDUAL,
        VeinDriver.AGE,
    )

    /** 八区一张表。上限口径：3＝最敏之一，2＝较敏，1＝一般，0＝不单独记。 */
    private val SPECS: Map<SensZone, SensSpec> = mapOf(
        SensZone.PREPUCE_ORIFICE to SensSpec(
            SensZone.PREPUCE_ORIFICE, 2, MUCOSAL_DRIVERS, "派工单「包皮口/口缘较敏」",
        ),
        SensZone.FRENULUM to SensSpec(
            SensZone.FRENULUM, 3, MUCOSAL_DRIVERS, "派工单「系带最敏之一」",
        ),
        SensZone.SULCUS to SensSpec(
            SensZone.SULCUS, 2, MUCOSAL_DRIVERS, "派工单「冠状沟较敏」",
        ),
        SensZone.GLANS to SensSpec(
            SensZone.GLANS, 3, MUCOSAL_DRIVERS, "派工单「龟头受暴露时长影响接 734」——上限不降，但长期外露须给脱敏说明",
        ),
        SensZone.SHAFT to SensSpec(
            SensZone.SHAFT, 1, SKIN_DRIVERS, "派工单「柱身一般」",
        ),
        SensZone.RADIX to SensSpec(
            SensZone.RADIX, 1, SKIN_DRIVERS, "派工单「根部一般」",
        ),
        SensZone.SCROTUM to SensSpec(
            SensZone.SCROTUM, 1, SKIN_DRIVERS, "派工单「阴囊一般」",
        ),
        SensZone.MONS to SensSpec(
            SensZone.MONS, 1, SKIN_DRIVERS, "派工单「耻骨一般」",
        ),
    )

    /** 七处位置按从属序（0 起、连续、不重号）。 */
    val SITE_ORDER: List<VeinSite> = VeinSite.entries.sortedBy { it.rank }

    init {
        require(SPECS.keys == SensZone.entries.toSet()) {
            "$SENS_TABLE_REJECT（缺：${SensZone.entries.filter { it !in SPECS }.joinToString("、") { it.label }}）"
        }
        SPECS.values.forEach { spec ->
            val mucosal = spec.zone.mucosal
            val wanted = if (mucosal) MUCOSAL_DRIVERS else SKIN_DRIVERS
            require(spec.drivers == wanted) { "$DRIVER_TABLE_REJECT（${spec.zone.label}）" }
        }
        // 定性锚逐条钉住：这四条是派工单原文，降一档就是改尺子。
        require(SPECS.getValue(SensZone.FRENULUM).ceiling == SensGrade.SHARP.level) { SENS_ANCHOR_REJECT }
        require(SPECS.getValue(SensZone.PREPUCE_ORIFICE).ceiling == SensGrade.KEEN.level) { SENS_ANCHOR_REJECT }
        require(SPECS.getValue(SensZone.SULCUS).ceiling == SensGrade.KEEN.level) { SENS_ANCHOR_REJECT }
        require(SPECS.getValue(SensZone.GLANS).ceiling == SensGrade.SHARP.level) { SENS_ANCHOR_REJECT }
        listOf(SensZone.SHAFT, SensZone.RADIX, SensZone.SCROTUM, SensZone.MONS).forEach {
            require(SPECS.getValue(it).ceiling == SensGrade.MILD.level) { SENS_ANCHOR_REJECT }
        }
        require(SITE_ORDER.map { it.rank } == (0 until VeinSite.COUNT).toList()) { SITE_ORDER_REJECT }
        require(VeinSite.entries.count { it.trunk } == 1) { SITE_ORDER_REJECT }
    }

    fun specOf(zone: SensZone): SensSpec = SPECS.getValue(zone)

    fun ceilingOf(zone: SensZone): Int = specOf(zone).ceiling

    /** 该区说得通的敏感驱动；不在表里的驱动不许当因（S4）。 */
    fun legalDriversOf(zone: SensZone): Set<VeinDriver> = specOf(zone).drivers

    /**
     * 显度 → 可见档的合法区间。「不显」只许可见＝0；其余三档至少可见＝1。
     * 这两轴描述同一个现象的两个侧面，差太多就是自相矛盾（S1 的须核条）。
     */
    fun visibleRangeOf(prominence: VeinProminence): IntRange =
        if (prominence == VeinProminence.HIDDEN) 0..0 else 1..VeinDimension.MAX

    /** 表自检（供测试与报告引用）：八区上限一览，按档降序、同档按区序。 */
    fun ceilingDigest(): String = SPECS.values
        .sortedWith(compareByDescending<SensSpec> { it.ceiling }.thenBy { it.zone.ordinal })
        .joinToString("；") { "${it.zone.label}=${it.ceiling}" }
}
