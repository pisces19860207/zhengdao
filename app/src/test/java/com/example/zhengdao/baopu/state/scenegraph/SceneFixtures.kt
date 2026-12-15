// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百三十六批 · 测试侧夹具：一栋住宅（四层齐）、三种房间（装得下／进不去／容量矛盾）、
// 一件可坐的床、一只可钻的柜子、一张可放可倚的桌子、一扇能过的门与一块过不去的孔板。
// 这里的厘米只用来喂 655（身体段与关节链），不是场景图的尺寸档——尺寸档一律是 Grade。
package com.example.zhengdao.baopu.state.scenegraph

import com.example.zhengdao.baopu.state.capacity.CapacityClaim
import com.example.zhengdao.baopu.state.capacity.ExcludedAlternative
import com.example.zhengdao.baopu.state.capacity.Place
import com.example.zhengdao.baopu.state.capacity.SourceAnchor
import com.example.zhengdao.baopu.state.containment.Facing
import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.Opening
import com.example.zhengdao.baopu.state.containment.SpaceProfile
import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.geometry.JointChain
import com.example.zhengdao.baopu.state.geometry.JointLimit
import com.example.zhengdao.baopu.state.geometry.JointSpec
import com.example.zhengdao.baopu.state.geometry.SegmentProxy
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.geometry.applied.ApertureTier
import com.example.zhengdao.baopu.state.geometry.applied.CenterHeightTier
import com.example.zhengdao.baopu.state.geometry.applied.OpeningParams
import com.example.zhengdao.baopu.state.geometry.applied.WallTier

internal object SceneFixtures {

    const val BUILDING = "b1"
    const val BEDROOM = "r1"
    const val CORRIDOR = "r2"
    const val GUEST = "r3"
    const val BED = "bed"
    const val CABINET = "cabinet"
    const val TABLE = "table"
    const val WARDROBE = "wardrobe"
    const val BOX = "box"
    const val DRAWER = "drawer"
    const val DOOR = "door"
    const val HOLE = "hole"
    const val SIDE_DOOR = "side-door"

    /** 主卧：站姿装得下（中/中/小，前开口）。 */
    fun fitSpace(): SpaceProfile = SpaceProfile(Grade.MEDIUM, Grade.MEDIUM, Grade.SMALL, Opening.FRONT)

    fun supportedClaim(): CapacityClaim = CapacityClaim(
        quantity = "两人",
        allocation = "主卧给客人",
        scope = Place.entries.toSet(),
        period = "今夜",
        confirmations = listOf(SourceAnchor("主卧可睡两人", "两人")),
    )

    fun contradictedClaim(): CapacityClaim = CapacityClaim(
        quantity = "两人",
        allocation = "客房给客人",
        scope = Place.entries.toSet(),
        period = "今夜",
        alternatives = listOf(ExcludedAlternative("睡客厅", SourceAnchor("客厅没有沙发", "没有沙发"))),
    )

    fun passableDoor(): OpeningParams =
        OpeningParams(CenterHeightTier.HIGH, ApertureTier.LARGE, WallTier.THIN)

    fun blockedHole(): OpeningParams =
        OpeningParams(CenterHeightTier.LOW, ApertureTier.SMALL, WallTier.THICK)

    private fun node(
        id: String,
        type: NodeType,
        size: Grade,
        passability: Passability = Passability.OPEN,
        space: SpaceProfile? = null,
        opening: OpeningParams? = null,
        capacity: CapacityClaim? = null,
    ): SceneNode = SceneNode(id, type, size, passability, space, opening, capacity)

    fun nodes(): List<SceneNode> = listOf(
        node(BUILDING, NodeType.HOUSE, Grade.LARGE),
        node(BEDROOM, NodeType.BEDROOM, Grade.MEDIUM, space = fitSpace(), capacity = supportedClaim()),
        node(
            CORRIDOR,
            NodeType.CORRIDOR,
            Grade.SMALL,
            Passability.NARROW,
            space = SpaceProfile(Grade.SMALL, Grade.SMALL, Grade.SMALL, Opening.SIDE),
        ),
        node(GUEST, NodeType.BEDROOM, Grade.MEDIUM, space = fitSpace(), capacity = contradictedClaim()),
        node(BED, NodeType.BED, Grade.MEDIUM, Passability.BLOCKED),
        node(
            CABINET,
            NodeType.CABINET,
            Grade.MEDIUM,
            space = SpaceProfile(Grade.SMALL, Grade.SMALL, Grade.MEDIUM, Opening.SIDE),
        ),
        node(TABLE, NodeType.TABLE, Grade.MEDIUM, Passability.BLOCKED),
        node(
            WARDROBE,
            NodeType.CABINET,
            Grade.MEDIUM,
            Passability.BLOCKED,
            space = SpaceProfile(Grade.SMALL, Grade.MEDIUM, Grade.MEDIUM, Opening.SIDE),
        ),
        node(BOX, NodeType.CABINET, Grade.SMALL),
        node(DRAWER, NodeType.DRAWER, Grade.SMALL),
        node(DOOR, NodeType.DOOR_LEAF, Grade.MEDIUM, opening = passableDoor()),
        node(HOLE, NodeType.APERTURE, Grade.SMALL, opening = blockedHole()),
        node(SIDE_DOOR, NodeType.DOOR_LEAF, Grade.SMALL, Passability.NARROW, opening = passableDoor()),
    )

    fun edges(): List<SceneEdge> = listOf(
        SceneEdge.partOf(BEDROOM, BUILDING),
        SceneEdge.partOf(CORRIDOR, BUILDING),
        SceneEdge.partOf(GUEST, BUILDING),
        SceneEdge.partOf(BED, BEDROOM),
        SceneEdge.partOf(CABINET, BEDROOM),
        SceneEdge.partOf(TABLE, BEDROOM),
        SceneEdge.partOf(WARDROBE, BEDROOM),
        SceneEdge.partOf(BOX, BEDROOM),
        SceneEdge.partOf(DRAWER, CABINET),
        SceneEdge.partOf(DOOR, BEDROOM),
        SceneEdge.partOf(HOLE, BEDROOM),
        SceneEdge.partOf(SIDE_DOOR, BEDROOM),
        SceneEdge.placed(BED, BEDROOM, Placement.IN, Grade.SMALL),
        SceneEdge.placed(CABINET, BEDROOM, Placement.IN, Grade.SMALL),
        SceneEdge.placed(TABLE, BEDROOM, Placement.IN, Grade.LARGE),
        SceneEdge.placed(WARDROBE, BEDROOM, Placement.IN, Grade.SMALL),
        SceneEdge.placed(BOX, BEDROOM, Placement.IN, Grade.SMALL),
        SceneEdge.placed(DRAWER, CABINET, Placement.IN, Grade.SMALL),
        SceneEdge.placed(DOOR, BEDROOM, Placement.IN, Grade.SMALL),
        SceneEdge.placed(SIDE_DOOR, BEDROOM, Placement.IN, Grade.SMALL),
        SceneEdge.affords(BED, BEDROOM, Affordance.SIT),
        SceneEdge.affords(CABINET, BEDROOM, Affordance.CRAWL),
        SceneEdge.affords(WARDROBE, BEDROOM, Affordance.CRAWL),
        SceneEdge.affords(BOX, BEDROOM, Affordance.CRAWL),
        SceneEdge.affords(TABLE, BEDROOM, Affordance.PLACE),
        SceneEdge.affords(TABLE, BEDROOM, Affordance.LEAN),
        SceneEdge.affords(DRAWER, CABINET, Affordance.PLACE),
        SceneEdge.affords(DOOR, BEDROOM, Affordance.PASS),
        SceneEdge.affords(HOLE, BEDROOM, Affordance.PASS),
        SceneEdge.affords(SIDE_DOOR, BEDROOM, Affordance.PASS),
        SceneEdge.affords(BEDROOM, BUILDING, Affordance.PASS),
        SceneEdge.affords(CORRIDOR, BUILDING, Affordance.PASS),
        SceneEdge.affords(GUEST, BUILDING, Affordance.PASS),
    )

    fun graph(): SceneGraph = SceneGraph(nodes(), edges())

    /** 一段落在离地 40 厘米以上的身体：655 判合法。 */
    fun standingBody(): List<SegmentProxy> =
        listOf(SegmentProxy("body", Box(Vec3(0.0, 50.0, 0.0), Vec3(10.0, 10.0, 10.0))))

    /** 陷进地里的身体：655 判穿地。 */
    fun sunkBody(): List<SegmentProxy> =
        listOf(SegmentProxy("body", Box(Vec3(0.0, 5.0, 0.0), Vec3(10.0, 10.0, 10.0))))

    /** 单连杆（30 cm）：目标 30 cm 可达，300 cm 够不着。 */
    fun reachChain(): JointChain = JointChain(
        joints = listOf(JointSpec("shoulder", 30.0, Vec3.UNIT_Y, JointLimit(-2.6, 2.6))),
        rootPosCm = Vec3(0.0, 0.0, 0.0),
    )

    fun posture(
        segments: List<SegmentProxy> = standingBody(),
        env: Environment = Environment(0.0, 0.0),
        chain: JointChain? = null,
        shapes: Map<String, ConvexShape> = emptyMap(),
    ): PostureInput = PostureInput(segments = segments, env = env, reachChain = chain, shapes = shapes)

    fun action(
        kind: ActionKind,
        target: String,
        stance: Stance = Stance.STAND_FRONT,
        facing: Facing = Facing.TOWARD,
        posture: PostureInput = posture(),
        spanCm: Double? = null,
    ): ActionRequest = ActionRequest(kind, target, stance, facing, posture, spanCm)
}