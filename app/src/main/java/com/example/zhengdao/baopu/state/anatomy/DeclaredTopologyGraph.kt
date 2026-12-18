// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百七十六批 · 918 解剖框架 TopologyGraph 的唯一落位实现（922 H10）。
// 沿用 918 AnatomyCore.kt 的三条守则：区域树不承担几何计算；拓扑 ≠ 碰撞；形态 ≠ 状态。
// 关系数据不新造词表：节点一律取自 918 已登记的区域/分区表，未知区返回 Absent。
// 全 internal：公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.anatomy

/**
 * [TopologyGraph] 的显式登记实现：节点来自 918 唯一词表，三类关系逐条写明。
 *
 * - attachments：父子归属，owner 是父区、target 是子区（ genital 是 918 已登记的根区）；
 * - adjacency：同层的比邻关系；
 * - transitions：可迁移的先后关系。
 *
 * 只声明"谁连谁"，不含任何几何/碰撞/距离——那不是拓扑图的职责。
 */
internal object DeclaredTopologyGraph : TopologyGraph {

    /** 918 显式登记的根区（ExistingAnatomyMapping.kt:5）。 */
    private val root = RegionId("genital")

    override val relations: TopologyRelations = TopologyRelations(
        attachments = childZones().map { Attachment(root, RegionId(it.value)) },
        adjacency = listOf(
            Adjacency(RegionId("radix"), RegionId("shaft")),
            Adjacency(RegionId("shaft"), RegionId("glans")),
            Adjacency(RegionId("corona"), RegionId("sulcus")),
            Adjacency(RegionId("sulcus"), RegionId("frenulum")),
            Adjacency(RegionId("prepuce"), RegionId("glans")),
            Adjacency(RegionId("scrotum"), RegionId("testis")),
            Adjacency(RegionId("testis"), RegionId("cord")),
        ),
        transitions = listOf(
            Transition(RegionId("radix"), RegionId("shaft")),
            Transition(RegionId("shaft"), RegionId("glans")),
        ),
    )

    /** 只从 918 已登记词表取孩子，不硬编码第二份区名清单。 */
    private fun childZones(): List<ZoneId> {
        val registered = ExistingAnatomyMapping.zoneIdsForRegion(root)
        return when (registered) {
            is Resolution.Present -> registered.value
            is Resolution.Absent -> throw IllegalStateException("918 根区未登记：" + registered.subject)
        }
    }

    /** 区在册否：在册 Present、不在册 Absent(UNKNOWN_REGION)，与 918 映射同口径。 */
    fun isKnown(region: RegionId): Resolution<RegionId> {
        val registered = ExistingAnatomyMapping.zoneIdsForRegion(root)
        val zones: List<ZoneId> = when (registered) {
            is Resolution.Present -> registered.value
            is Resolution.Absent -> return registered
        }
        val known = zones.any { it.value == region.value }
        return if (known) {
            Resolution.Present(region)
        } else {
            Resolution.Absent(region.value, AbsenceReason.UNKNOWN_REGION)
        }
    }

    /** 某区的出边：只从 relations 读，不另建图。未知区照实 Absent。 */
    fun outgoing(region: RegionId): Resolution<List<RegionId>> {
        if (isKnown(region) is Resolution.Absent) {
            return Resolution.Absent(region.value, AbsenceReason.UNKNOWN_REGION)
        }
        val hits = relations.adjacency.filter { it.from == region }.map { it.to }
        return Resolution.Present(hits)
    }

    /** 一行摘要，供门面/推演只读带出。 */
    fun summaryLine(): String =
        "918拓扑：区" + relations.attachments.size +
            "/邻接" + relations.adjacency.size +
            "/迁移" + relations.transitions.size
}
