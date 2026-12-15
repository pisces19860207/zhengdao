// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百批 · 骨架目录表：点（865）→ 线（本单段）→ 关节（本单，限位归 655）。
//
// 点与关节都不在本单另立真相：
//   · 点＝865 的 FramePoint，Skeleton.points 直接引用 FrameCatalog.POINTS，只有一份；
//   · 关节限位＝655 的 JointChain，Joint 只记 655 关节名与 limitOwner，本包零 min/max。
// 本单只新增"段"这一种结构，并把三层装配成一张只读骨架。
package com.example.zhengdao.baopu.state.frame

import com.example.zhengdao.baopu.state.geometry.JointNames
import com.example.zhengdao.baopu.state.view.Octant

/** 限位归属常量：一切限位去 655 的 JointChain 查，本包只记这个出处。 */
internal const val LIMIT_OWNER: String = "655"

/**
 * 一段骨架线：两端点 + 长档 + 关节名 + 粗档。
 *
 * [from]/[to] 都是 865 冻结的 FramePoint（不改其定义）；
 * [jointAt] 必须是 655 的 [JointNames] 之一——本单不自造关节名；
 * [lengthTier]/[radiusTier] 都是相对档，不含任何量纲。
 */
internal data class BoneSegment(
    val id: String,
    val from: FramePoint,
    val to: FramePoint,
    val lengthTier: LengthTier,
    val jointAt: String,
    val radiusTier: RadiusTier,
) {
    init {
        require(id.isNotBlank()) { "骨段缺 id：下游点名不了" }
        require(from != to) { "骨段两端不能是同一骨点" }
        require(jointAt in JointNames.ALL) { "关节名「$jointAt」不在 655 的冻结名册里" }
    }

    /** 所在位置群：两端须同群，否则不算一段（跨群要拆两段）。 */
    val region: FrameRegion get() = from.region

    fun line(): String = id + "｜" + from.label + "→" + to.label +
        " 长" + lengthTier.label + "·粗" + radiusTier.label + "·关节" + jointAt
}

/**
 * 一处关节：关节名 + 它连接的两段 + 限位出处。
 *
 * 限位**不存本包**：[limitOwner] 恒为 "655"，真值去 655 的 JointChain 查。
 * 这是"关节限位只引用 655"的机器可判形态——本包没有 minRad/maxRad 字段。
 */
internal data class Joint(
    val name: String,
    val first: String,
    val second: String,
    val limitOwner: String = LIMIT_OWNER,
) {
    init {
        require(name in JointNames.ALL) { "关节名「$name」不在 655 的冻结名册里" }
        require(first != second) { "关节不能自己接自己" }
        require(limitOwner == LIMIT_OWNER) { "限位出处只能是 655，实为 $limitOwner" }
    }

    fun line(): String = name + "｜连 " + first + "+" + second + "·限位归 " + limitOwner
}

/** 两张冻结表的计数下界：少一段/一关节就装不出可判定的骨架。 */
internal object SkeletonLimits {
    const val MIN_SEGMENTS: Int = 6
    const val MIN_JOINTS: Int = 3
}

/**
 * 一张骨架：点集合（865）＋段集合（本单）＋关节集合（本单）。
 *
 * 构造即校验三层齐、段 id 唯一、关节两端都点名到真段、限位全归 655。
 * 只读：对外只给 List，不给可变入口；同输入同输出（无时钟、无随机）。
 */
internal data class Skeleton(
    val points: List<FramePoint>,
    val segments: List<BoneSegment>,
    val joints: List<Joint>,
) {
    private val byId: Map<String, BoneSegment> = segments.associateBy { it.id }

    init {
        require(points.isNotEmpty()) { "骨架不能没有点层（865）" }
        require(segments.size >= SkeletonLimits.MIN_SEGMENTS) { "段不足：" + segments.size }
        require(joints.size >= SkeletonLimits.MIN_JOINTS) { "关节不足：" + joints.size }
        require(byId.size == segments.size) { "段 id 重复：两个真相" }
        require(points.toSet().size == points.size) { "点重复：865 表被抄重了" }
        require(joints.map { it.name }.toSet().size == joints.size) { "关节名重复" }
        require(joints.all { byId.containsKey(it.first) && byId.containsKey(it.second) }) {
            "关节点名了不存在的段"
        }
    }

    fun segment(id: String): BoneSegment = byId.getValue(id)

    /**
     * 两段的最近邻接档：供姿态校验（655/686/901）读。
     *
     * 判据④的判定核心——同位置群＋同朝向 ⇒ [ProximityTier.TOUCH]（贴，穿模风险）；
     * 相邻朝向 ⇒ [ProximityTier.NEIGHBOR]；跨位置群或相隔两向以上 ⇒ [ProximityTier.APART]。
     * "手肘在躯干侧面"落在"分"，"手肘插进躯干"落在"贴"——由格数判，不靠感觉。
     */
    fun proximity(a: BoneSegment, b: BoneSegment, facingA: Octant, facingB: Octant): ProximityTier {
        if (a.region != b.region) return ProximityTier.APART
        val steps = kotlin.math.abs(Octant.stepsBetween(facingA, facingB))
        return when {
            steps == 0 -> ProximityTier.TOUCH
            steps == 1 -> ProximityTier.NEIGHBOR
            else -> ProximityTier.APART
        }
    }

    /** 唯一出口：三层逐行，顺序固定，逐字可回放。 */
    fun line(): String = buildString {
        append("点 ").append(points.size).append("｜段 ").append(segments.size)
            .append("｜关节 ").append(joints.size).append('\n')
        append("─ 段 ─\n")
        segments.forEach { append(it.line()).append('\n') }
        append("─ 关节 ─\n")
        joints.forEach { append(it.line()).append('\n') }
    }
}

/** 目录表：十八骨点全收（865 唯一真相的引用），段与关节各一份。 */
internal object SkeletonCatalog {

    /** 点层直接引用 865，不复制——"与 865 不重复"的机器可判形态。 */
    val POINTS: List<FramePoint> get() = FrameCatalog.POINTS

    val SEGMENTS: List<BoneSegment> = listOf(
        BoneSegment("shoulder-l", FramePoint.CLAVICLE, FramePoint.ACROMION,
            LengthTier.SHORT, JointNames.SHOULDER_L, RadiusTier.THIN),
        BoneSegment("chest", FramePoint.STERNAL_ANGLE, FramePoint.COSTAL_MARGIN,
            LengthTier.MID, JointNames.CHEST, RadiusTier.THICK),
        BoneSegment("spine", FramePoint.COSTAL_MARGIN, FramePoint.ILIAC_CREST,
            LengthTier.MID, JointNames.SPINE, RadiusTier.THICK),
        BoneSegment("pelvis", FramePoint.ILIAC_CREST, FramePoint.SACRUM,
            LengthTier.SHORT, JointNames.ROOT, RadiusTier.THICK),
        BoneSegment("arm-r", FramePoint.ACROMION, FramePoint.COSTAL_MARGIN,
            LengthTier.LONG, JointNames.ELBOW_R, RadiusTier.MID),
        BoneSegment("thigh-l", FramePoint.GREATER_TROCHANTER, FramePoint.PATELLA,
            LengthTier.LONG, JointNames.KNEE_L, RadiusTier.THICK),
        BoneSegment("shank-l", FramePoint.PATELLA, FramePoint.FIBULAR_HEAD,
            LengthTier.MID, JointNames.ANKLE_L, RadiusTier.MID),
        BoneSegment("neck", FramePoint.MANDIBULAR_ANGLE, FramePoint.CLAVICLE,
            LengthTier.SHORT, JointNames.NECK, RadiusTier.THIN),
    )

    val JOINTS: List<Joint> = listOf(
        Joint(JointNames.SHOULDER_L, "shoulder-l", "chest"),
        Joint(JointNames.SPINE, "chest", "spine"),
        Joint(JointNames.ROOT, "spine", "pelvis"),
        Joint(JointNames.ELBOW_R, "arm-r", "chest"),
        Joint(JointNames.KNEE_L, "thigh-l", "shank-l"),
    )

    /** 正式入口：一张默认骨架。只读，不装配、不落库。 */
    fun of(): Skeleton = Skeleton(POINTS, SEGMENTS, JOINTS)

    init {
        require(SEGMENTS.size >= SkeletonLimits.MIN_SEGMENTS) { "目录段数不足" }
        require(JOINTS.size >= SkeletonLimits.MIN_JOINTS) { "目录关节数不足" }
        require(SEGMENTS.map { it.id }.toSet().size == SEGMENTS.size) { "目录段 id 重复" }
        require(JOINTS.map { it.name }.toSet().size == JOINTS.size) { "目录关节名重复" }
    }
}
