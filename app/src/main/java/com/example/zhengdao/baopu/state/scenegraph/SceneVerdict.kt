// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：三态与阻塞原因。
// 三态只有三个名字：合适／勉强／不合适；阻塞原因必须指到**哪个节点、哪条边**——
// 「这个房间不能做这个动作」这句话没有落点，等于没说。
// 硬原因一出现就判不合适；软原因（差一档、未证明、距离档大）只把结论压到勉强。
package com.example.zhengdao.baopu.state.scenegraph

/** 三态：合适／勉强／不合适。 */
internal enum class SceneState(val label: String) {
    FIT("合适"),
    MARGINAL("勉强"),
    NOFIT("不合适"),
}

/**
 * 一条阻塞原因。
 *
 * [nodeId] 指到具体节点；[edge] 指到具体边，null 表示「本应存在却没有的那条边」
 * （例如缺可坐边）——缺边也要说清缺的是哪一项，否则只剩一句「做不了」。
 */
internal data class SceneBlocker(
    val nodeId: String,
    val edge: SceneEdge?,
    val hard: Boolean,
    val reason: String,
) {
    init {
        require(nodeId.isNotBlank()) { "阻塞原因必须指到节点" }
        require(reason.isNotBlank()) { "阻塞原因不许空着" }
    }

    /** 机读快照：节点｜边（或缺边）｜原因。 */
    fun line(): String = buildString {
        append(nodeId)
        append(if (edge == null) "｜缺边" else "｜边[${edge.line()}]")
        append('｜').append(reason)
    }

    companion object {
        /** 确定性次序：硬原因在前→节点→边→原因。 */
        val ORDER: Comparator<SceneBlocker> = compareBy<SceneBlocker>(
            { !it.hard },
            { it.nodeId },
            { it.edge?.line() ?: "" },
            { it.reason },
        )
    }
}

/**
 * 一次场景判定结论。
 *
 * 构造即自证三态自洽：合适不带阻塞、勉强必给原因、不合适必给硬原因；
 * [basis] 记录这次真的调了哪些既有件（655／741／742／795），空着就说明判定没接线。
 */
internal data class SceneVerdict(
    val state: SceneState,
    val action: ActionKind,
    val target: String,
    val blockers: List<SceneBlocker>,
    val basis: List<String>,
) {
    init {
        require(blockers == blockers.distinct().sortedWith(SceneBlocker.ORDER)) {
            "阻塞原因须去重且按固定次序"
        }
        require(state != SceneState.FIT || blockers.isEmpty()) { "合适不许带阻塞原因" }
        require(state != SceneState.MARGINAL || blockers.isNotEmpty()) { "勉强必须给原因" }
        require(state != SceneState.NOFIT || blockers.any { it.hard }) { "不合适必须给硬阻塞原因" }
        require(basis.isNotEmpty()) { "必须写明调用过哪个既有件（655／741／742／795）" }
    }

    /** 一行的机读快照（只含档名、三态、节点/边与文案，用于两跑逐字比对）。 */
    fun line(): String = buildString {
        append("[场景]").append(state.label).append('|').append(action.label).append('|').append(target)
        if (blockers.isNotEmpty()) append("|阻塞=").append(blockers.joinToString("；") { it.line() })
        append("|依据=").append(basis.joinToString("、"))
    }
}