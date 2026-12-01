// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：工程几何（内部件，所有 Double 只活在本文件与 655/790 的件里）。
// **本单不造任何几何件**：链来自 790 的 armChain、采样与四项诊断来自 790 的 BearingSampler、
// 跨距闭式来自 655 的 Reachability、支撑面点来自 655 的 support —— 本文件只做三件装配活：
// ① 按受限系数收窄限位；② 从 660 代理体里取实例与静置集；③ 用 655 的支撑函数量目标包围尺寸。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.ArmAttempt
import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.bearing.BearingGeometry
import com.example.zhengdao.baopu.state.bearing.BearingSampler
import com.example.zhengdao.baopu.state.bearing.DistanceTier
import com.example.zhengdao.baopu.state.bearing.dirOf
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.geometry.JointChain
import com.example.zhengdao.baopu.state.geometry.JointLimit
import com.example.zhengdao.baopu.state.geometry.JointSpec
import com.example.zhengdao.baopu.state.geometry.Reachability
import com.example.zhengdao.baopu.state.geometry.SegmentProxy
import com.example.zhengdao.baopu.state.geometry.Vec3

internal object SelfContactGeometry {
    /** 贴体带宽：逐字复用 790 的贴体档（BearingGeometry.TIERS[CONTACT].bandCm），不在本单另设口径。 */
    val BAND_CM: Double get() = BearingGeometry.TIERS.getValue(DistanceTier.CONTACT).bandCm

    /** 包围尺寸分档线（厘米）：≤1.5 点、≤6 面、更大为大面。 */
    const val POINT_MAX_CM: Double = 1.5
    const val SURFACE_MAX_CM: Double = 6.0

    const val EXTENT_SOURCE: String =
        "工程假设○：包围尺寸档 1.5cm／6cm 两条分界线是本单工程口径（指尖约 1–1.5cm、掌面约 6cm），非事实底盘"

    /** 主动手的臂链（790 工程抽象）按受限系数收窄限位后返回；系数 ≥1 原样返回（零改动）。 */
    fun chainFor(side: String, body: BodyState, limitFactor: Double): JointChain =
        narrow(BearingGeometry.armChain(side, body), limitFactor)

    /** 限位收窄：只缩不扩（factor∈(0,1]）；链结构与根位姿一字不动。 */
    fun narrow(chain: JointChain, limitFactor: Double): JointChain {
        if (limitFactor >= 1.0) return chain
        val joints = chain.joints.map { j ->
            JointSpec(j.name, j.lengthCm, j.axis, JointLimit(j.limit.minRad * limitFactor, j.limit.maxRad * limitFactor))
        }
        return JointChain(joints, chain.rootPosCm, chain.rootRot)
    }

    /** 接触目标点＝目标代理体沿方位六档的支撑面点（655 support 是唯一入口，偏移 0＝贴体）。 */
    fun contactPoint(shape: ConvexShape, bearing: Bearing6): Vec3 = shape.support(dirOf(bearing))

    /** 目标包围尺寸（cm）：三轴对称跨度的最大值，全部用 655 的支撑函数量，不碰顶点/网格。 */
    fun extentCm(shape: ConvexShape): Double {
        var best = 0.0
        for (dir in listOf(Vec3.UNIT_X, Vec3.UNIT_Y, Vec3.UNIT_Z)) {
            val span = shape.support(dir).dot(dir) - shape.support(-dir).dot(dir)
            if (span > best) best = span
        }
        return best
    }

    fun extentTier(shape: ConvexShape): AreaTier {
        val e = extentCm(shape)
        return when {
            e <= POINT_MAX_CM -> AreaTier.POINT
            e <= SURFACE_MAX_CM -> AreaTier.SURFACE
            else -> AreaTier.LARGE
        }
    }

    /** 目标实例：区取同名前缀全部实例（睾丸左右各一），段取同名段。按名排序保确定性。 */
    fun instancesOf(body: BodyState, target: ContactTarget): List<SegmentProxy> = when (target.kind) {
        TargetKind.ZONE -> body.proxies.genital
            .filter { it.name.substringBefore('.') == target.id }
            .sortedBy { it.name }
        TargetKind.SEGMENT -> body.proxies.segments.filter { it.name == target.id }.sortedBy { it.name }
    }

    /** 静置体：全代理体去掉主动手同侧臂三段与目标同区兄弟实例（与 790 的 staticSet 同口径）。 */
    fun staticSet(body: BodyState, side: String, targetInstance: String): List<SegmentProxy> {
        val own = setOf("shoulder_$side", "elbow_$side", "wrist_$side")
        val targetZone = targetInstance.substringBefore('.')
        return body.proxies.all.filter {
            it.name != targetInstance && it.name !in own && it.name.substringBefore('.') != targetZone
        }
    }

    /** 其余区实例（手对它们一律走「目标点不深陷才豁免」的守卫）；目标为段时全部区实例都算其余。 */
    fun otherInstances(body: BodyState, target: ContactTarget): List<String> {
        val targetZone = if (target.kind == TargetKind.ZONE) target.id else null
        return body.proxies.genital.filter { it.name.substringBefore('.') != targetZone }.map { it.name }
    }

    /**
     * 一次完整评估，全部转手给既有件：
     * 跨距闭式＝655 Reachability（UNREACHABLE 只可能来自链长三角界）⇒ 直接交给采样器短路；
     * 采样＋四项诊断＝790 BearingSampler（8192 点 Halton＋离散细化＋GJK/EPA）。
     */
    fun attempt(
        body: BodyState,
        env: Environment,
        side: String,
        target: ContactTarget,
        targetInstance: String,
        targetCm: Vec3,
        limitFactor: Double,
    ): ArmAttempt {
        val chain = chainFor(side, body, limitFactor)
        val spanBlocked = Reachability.ofChain(chain, (targetCm - chain.rootPosCm).norm(), BAND_CM, 1)
            .state == Reachability.State.UNREACHABLE
        val permissions = BearingGeometry.permissions(side, targetInstance, otherInstances(body, target))
        return BearingSampler.evaluate(
            chain = chain,
            staticSet = staticSet(body, side, targetInstance),
            permissions = permissions,
            env = env,
            targetCm = targetCm,
            bandCm = BAND_CM,
            side = side,
            body = body,
            spanBlocked = spanBlocked,
        )
    }
}

/**
 * 受限输入：只许减、不许增（判据 S4 的输入侧）。
 * 两条腿各管一件事：[boundParts] 把主动方整条退出可达集合，[limitFactor] 收窄关节活动度。
 * 系数限制在 (0,1] 由 init 钉死——**结构上不存在「因为灵活而变好」的输入**。
 */
internal data class SelfContactRestriction(
    val id: String,
    val label: String,
    val boundParts: Set<ContactPart>,
    val limitFactor: Double,
    val source: String,
) {
    init {
        require(id.isNotBlank()) { "受限 id 不得为空" }
        require(limitFactor > 0.0 && limitFactor <= 1.0) { "受限系数必须在 (0,1]：只许收窄，不许放开" }
        require(source.isNotBlank()) { "受限必须有出身声明" }
    }

    val active: Boolean get() = boundParts.isNotEmpty() || limitFactor < 1.0
}

/** 受限档位表（别处不许再写一个系数或一个绑手集合）。 */
internal object SelfContactRestrictions {

    val NONE: SelfContactRestriction = SelfContactRestriction(
        id = "NONE",
        label = "无外部约束",
        boundParts = emptySet(),
        limitFactor = 1.0,
        source = "未加外部约束：可达集合＝未受限集合",
    )

    val LEFT_ARM_BOUND: SelfContactRestriction = SelfContactRestriction(
        id = "LEFT_ARM_BOUND",
        label = "左手被绑",
        boundParts = setOf(ContactPart.HAND_L),
        limitFactor = 1.0,
        source = "工程假设○：绑手＝该手整条退出可达集合（不是「够得更别扭」，是够不到；非事实底盘）",
    )

    val BOTH_ARMS_BOUND: SelfContactRestriction = SelfContactRestriction(
        id = "BOTH_ARMS_BOUND",
        label = "双手被绑",
        boundParts = setOf(ContactPart.HAND_L, ContactPart.HAND_R),
        limitFactor = 1.0,
        source = "工程假设○：双手被绑＝两手都退出可达集合；非事实底盘）",
    )

    val SEATED_LIMITED: SelfContactRestriction = SelfContactRestriction(
        id = "SEATED_LIMITED",
        label = "坐姿受限",
        boundParts = emptySet(),
        limitFactor = 0.6,
        source = "工程假设○：坐姿把肩/肘/腕活动度收到 60%（只缩不放），非临床活动度、非事实底盘）",
    )

    val BOUND_AND_SEATED: SelfContactRestriction = SelfContactRestriction(
        id = "BOUND_AND_SEATED",
        label = "绑左手＋坐姿",
        boundParts = setOf(ContactPart.HAND_L),
        limitFactor = 0.6,
        source = "工程假设○：绑手与坐姿叠加＝两手约束各按自身口径生效（绑手退出集合、余下收窄 60%；非事实底盘）",
    )

    val ALL: List<SelfContactRestriction> =
        listOf(NONE, LEFT_ARM_BOUND, BOTH_ARMS_BOUND, SEATED_LIMITED, BOUND_AND_SEATED)
}
