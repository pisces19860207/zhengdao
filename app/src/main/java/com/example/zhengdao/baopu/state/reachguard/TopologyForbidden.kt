// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零二批 · 形轨.可达性前置：拓扑禁触表（结构 impossibility，不进 790）。
// 「嘴-手肘」「手-对侧肩胛正中」一律不可达：不是采样没找到证据，是结构上就没有这条路。
package com.example.zhengdao.baopu.state.reachguard

/** 一行拓扑禁触：两端无序（A→B 与 B→A 同禁），带固定原因。 */
internal data class ForbiddenTouch(
    val from: ReachPoint,
    val to: ReachPoint,
    val code: String,
    val reason: String,
)

internal object TopologyForbidden {

    const val CODE_MOUTH_ELBOW: String = "TOPOLOGY_MOUTH_ELBOW"
    const val CODE_HAND_CROSS_SCAPULA: String = "TOPOLOGY_HAND_CROSS_SCAPULA"

    const val SOURCE: String =
        "工程假设○：口部没有连到自身肘的关节链，且肘位于口部可达面之外；" +
            "手到对侧肩胛正中须越过本侧肩胛与胸廓，手链无此通路——两条都是结构禁触，非采样不足；非事实底盘"

    private const val MOUTH_ELBOW_REASON: String =
        "口到肘没有臂链：口部无肩／肘／腕关节链，哪段链都不够长，哪个关节都到不了"
    private const val HAND_CROSS_REASON: String =
        "手到对侧肩胛正中没有通路：本侧肩胛与胸廓挡在中间，手链的哪个关节都绕不过去"

    /** 至少三组，实际四组（嘴-双肘、双手-对侧肩胛正中），逐字钉在夹具里。 */
    val ROWS: List<ForbiddenTouch> = listOf(
        ForbiddenTouch(ReachPoint.MOUTH, ReachPoint.ELBOW_L, CODE_MOUTH_ELBOW, MOUTH_ELBOW_REASON),
        ForbiddenTouch(ReachPoint.MOUTH, ReachPoint.ELBOW_R, CODE_MOUTH_ELBOW, MOUTH_ELBOW_REASON),
        ForbiddenTouch(ReachPoint.HAND_L, ReachPoint.SCAPULA_CENTER_R, CODE_HAND_CROSS_SCAPULA, HAND_CROSS_REASON),
        ForbiddenTouch(ReachPoint.HAND_R, ReachPoint.SCAPULA_CENTER_L, CODE_HAND_CROSS_SCAPULA, HAND_CROSS_REASON),
    )

    /** 无序查表：同输入同结果，查不到返回 null（不猜近义点）。 */
    fun of(a: ReachPoint, b: ReachPoint): ForbiddenTouch? = ROWS.firstOrNull {
        (it.from == a && it.to == b) || (it.from == b && it.to == a)
    }

    fun codes(): List<String> = ROWS.map { it.code }.distinct().sorted()
}
