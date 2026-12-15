// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百三十六批 · 环境.分层场景图：动作与输入。
// 动作闭集六档，每档指定「查哪一条 affordance 边」与「是不是要穿过去」——
// 判定不猜动作意图，只按这两格分派；站位与朝向直接借 741 的档（不新造姿态）。
// 身体几何与目标距离是**输入**（655 的段代理体／关节链／距离），本包不造形体、不测距离。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.containment.Facing
import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.geometry.ChainPose
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.geometry.JointChain
import com.example.zhengdao.baopu.state.geometry.SegmentProxy

/**
 * 动作闭集。
 *
 * [affordance] 是「这个动作要求目标登记哪一项可做」；[traversal] 是「这个动作要不要穿过节点」
 * （要看可通行性；坐下/倚靠/放置不看）。进房间与穿过共用「可穿」这一项，
 * 差别在目标层位：前者目标是房间，后者目标是部件。
 */
internal enum class ActionKind(
    val label: String,
    val affordance: Affordance,
    val traversal: Boolean,
) {
    SIT_ON("坐下", Affordance.SIT, false),
    CRAWL_INTO("钻入", Affordance.CRAWL, true),
    LEAN_ON("倚靠", Affordance.LEAN, false),
    PLACE_ON("放置", Affordance.PLACE, false),
    PASS_THROUGH("穿过", Affordance.PASS, true),
    ENTER_ROOM("进房间", Affordance.PASS, true),
}

/**
 * 655 的输入：段代理体＋环境高度＋（可选）姿态链与关节链＋（可选）节点凸体。
 *
 * [shapes] 按节点 id 存凸体：登记了两个端点的凸体，判定才请 655 判互穿；
 * 没登记就记「未证明」，不拿包围盒凑一个结论。
 */
internal data class PostureInput(
    val segments: List<SegmentProxy>,
    val env: Environment,
    val poseChain: ChainPose? = null,
    val reachChain: JointChain? = null,
    val adjacent: Set<Pair<String, String>> = emptySet(),
    val shapes: Map<String, ConvexShape> = emptyMap(),
) {
    init {
        require(segments.isNotEmpty()) { "655 判姿态至少要给一段身体代理体" }
    }
}

/** 一个待判动作：做什么＋对哪个节点＋什么站位与朝向＋655 的输入＋目标距离（可选）。 */
internal data class ActionRequest(
    val kind: ActionKind,
    val target: String,
    val stance: Stance,
    val facing: Facing,
    val posture: PostureInput,
    val reachSpanCm: Double? = null,
) {
    init {
        require(target.isNotBlank()) { "动作必须指到一个节点" }
    }
}