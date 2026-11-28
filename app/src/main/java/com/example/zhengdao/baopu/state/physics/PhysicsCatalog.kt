// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十六批 · 目录表：哪一族有哪几档，是唯一真相。
// 档名从枚举现场取，这里只登记「族 → 档位枚举」；构造时把漏族、档序断裂一次拦下。
// 两张查表只做索引，不做求值：质量／体积只取既有档，地形／接触面也只取既有档。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.baopu.state.impact.AreaTier
import com.example.zhengdao.baopu.state.impact.MassTier
import com.example.zhengdao.baopu.state.topography.DepthGrade

/** 物理目录表。顺序＝族声明序（惯性／形变／支撑／形态）。 */
internal object PhysicsCatalog {

    val GRADES: Map<PhysicsFamily, List<PhysicsGrade>> = mapOf(
        PhysicsFamily.INERTIA to InertiaTier.entries,
        PhysicsFamily.DEFORM to DeformTier.entries,
        PhysicsFamily.LOAD to LoadPath.entries,
        PhysicsFamily.FORM to CurvatureTier.entries.toList() + TorsionTier.entries.toList(),
    )

    /**
     * 覆盖检查：漏族、空表、档序断裂都出账。纯函数，变异测试可以喂删过档的表。
     * 形态族两张枚举拼在一起，档序各自从零起，所以按族核验时先看 ID 是否重复，
     * 再看两族的档序是否各自连续。
     */
    fun coverageIssues(grades: Map<PhysicsFamily, List<PhysicsGrade>>): List<String> {
        val issues = mutableListOf<String>()
        PhysicsFamily.entries.forEach { family ->
            val list = grades[family]
            if (list.isNullOrEmpty()) {
                issues.add("PHYS-MISSING-TIER:" + family.label + "族无档")
                return@forEach
            }
            // 形态族是弯曲与扭转两张枚举拼接，各自的档序都从零起，不能按整族连排核验。
            if (family == PhysicsFamily.FORM) {
                val curves = list.filterIsInstance<CurvatureTier>()
                val twists = list.filterIsInstance<TorsionTier>()
                if (curves.isEmpty() || twists.isEmpty()) {
                    issues.add("PHYS-MISSING-TIER:形态族缺弯曲或扭转档")
                } else if (curves.map { it.level } != curves.indices.toList() ||
                    twists.map { it.level } != twists.indices.toList()
                ) {
                    issues.add("PHYS-BAD-ORDER:形态族档序不连续")
                }
            } else if (list.map { it.level } != list.indices.toList()) {
                issues.add("PHYS-BAD-ORDER:" + family.label + "族档序不连续")
            }
        }
        return issues
    }

    init {
        val issues = coverageIssues(GRADES)
        require(issues.isEmpty()) { "物理目录表不齐：" + issues.joinToString("；") }
        require(CurvatureTier.entries.map { it.level } == CurvatureTier.entries.indices.toList()) {
            "弯曲档序必须连续"
        }
        require(TorsionTier.entries.map { it.level } == TorsionTier.entries.indices.toList()) {
            "扭转档序必须连续"
        }
    }

    /** 惯性查表：既有质量档 × 体积只读档 → 惯性档。表内只有档，没有力和质量的值。 */
    private val INERTIA_TABLE: List<List<InertiaTier>> = listOf(
        listOf(InertiaTier.LOW, InertiaTier.LOW, InertiaTier.MEDIUM, InertiaTier.MEDIUM),
        listOf(InertiaTier.LOW, InertiaTier.MEDIUM, InertiaTier.MEDIUM, InertiaTier.HIGH),
        listOf(InertiaTier.MEDIUM, InertiaTier.MEDIUM, InertiaTier.HIGH, InertiaTier.HIGH),
        listOf(InertiaTier.MEDIUM, InertiaTier.HIGH, InertiaTier.HIGH, InertiaTier.HIGH),
    )

    /**
     * 形变查表：866 的厚档 × 895 的接触面积档 → 形变档。
     * 866 的凸凹属于形状，不参与形变档（与 866「厚度≠形状」同口径）；
     * 917 尚未落地，本包不替它造接触面档。
     */
    private val DEFORM_TABLE: List<List<DeformTier>> = listOf(
        listOf(DeformTier.NONE, DeformTier.LIGHT, DeformTier.LIGHT, DeformTier.CLEAR),
        listOf(DeformTier.NONE, DeformTier.LIGHT, DeformTier.CLEAR, DeformTier.CLEAR),
        listOf(DeformTier.LIGHT, DeformTier.CLEAR, DeformTier.CLEAR, DeformTier.STRETCH),
    )

    fun grades(family: PhysicsFamily): List<PhysicsGrade> = GRADES.getValue(family)

    /** 每族可选档数合计（表驱动，不手数）。 */
    val totalChoices: Int get() = GRADES.values.sumOf { it.size }

    fun inertia(mass: MassTier, volume: VolumePort): InertiaTier {
        require(volume.level in INERTIA_TABLE.first().indices) { "体积档越界：" + volume.level }
        return INERTIA_TABLE[mass.level][volume.level]
    }

    fun deform(depth: DepthGrade, contact: AreaTier): DeformTier {
        require(depth.level in DEFORM_TABLE.indices) { "地形厚档越界：" + depth.level }
        require(contact.level in DEFORM_TABLE.first().indices) { "接触面积档越界：" + contact.level }
        return DEFORM_TABLE[depth.level][contact.level]
    }

    /** 某族的档名序列（对外快照用，不手抄）。 */
    fun words(family: PhysicsFamily): List<String> = grades(family).map { it.label }
}
