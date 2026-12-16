// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零一批 · 穿模防线：姿态出口的唯一闸（收口＋三态＋容差钉死）。
//
// 由来：686 的 PoseValidity.check 已有 selfCollisions（段代理自碰）＋穿地穿沙＋限位，
// 但「结论产出」到「姿态输出」之间没有收口——任何地方都能自己拼一个"看着没问题"的姿态
// 交出去，"手肘穿进躯干"就只能靠粗胶囊碰运气。本闸把三件事钉成一处：
//   ① 出口唯一：任何姿态/动作结论出闸只走 PoseOutputGate.emit，闸内一次 PoseValidity.check
//      （含 selfCollisions），检查在构造读数之前、无早退可绕（源码闸钉住，见测试）。
//   ② 三态齐：OK / COLLISION / UNKNOWN。UNKNOWN（判不了）**不是通过**——fail-closed，
//      调用方拿到 UNKNOWN 必须拦，不许当"没问题"。
//   ③ 容差钉死：CONTACT_TOL_CM = 0.0，与 655 签名默认值、686 常量同值；放大＝把"穿进去"
//      判成"搭着"，属物理口径改动，本闸不允许（常量对照见测试）。
//
// 边界（901 派工单§三）：不改 895 的几何算法、不改 655 的容差、不改 660 的形体。
// 本文件只在既有 655 判据外面加一层出口闸，不重算任何几何。
package com.example.zhengdao.baopu.state.geometry

/** 姿态出口三态。名字与 917 的 status/quality 对照表见报告：917 未合前这段是临时口径。 */
internal enum class PoseGateState(val label: String) {
    OK("通过"),
    COLLISION("判出穿模"),
    UNKNOWN("判不了（未排除穿模）"),
}

/**
 * 768 自接触结论的**中性**投影：geometry 只许 import kotlin.*（GeometrySourceAssertTest 钉死），
 * 所以这里**不引用** selfcontact 的类型。由生产侧（motion/FrameCheckEval.gateSelfContact）把
 * SelfContactOutcome 翻成这个形状：
 *   · 条件不足 ⇒ [unknown]（闸记 UNKNOWN，fail-closed）
 *   · 判出 SELF_COLLISION ⇒ [collision]（闸记 COLLISION）
 *   · 合法自身接触（Reached）与不构成碰撞的 Blocked ⇒ 不拦（两者皆空）
 */
internal data class PoseSelfContact(
    val unknown: List<String> = emptyList(),
    val collision: List<String> = emptyList(),
)

/**
 * 送审的一个姿态。
 *
 * [compounds] 是部位名→复合代理（895 复合体）；注册了就用复合体判，没注册而该部位又是
 * 凹形的（腋下/胯/颈侧这类，名单由调用方给）就只能给 UNKNOWN——粗凸代理会把凹口填平，
 * 它说"没碰到"不足信。
 *
 * [selfContact] 是 768 自接触判定结论的**中性投影**（[PoseSelfContact]，可选，默认空＝旧行为不变）：
 * 条件不足 ⇒ gate 记 UNKNOWN（fail-closed，判不了不是通过）；判出 SELF_COLLISION ⇒ gate 记 COLLISION；
 * Reached（合法自身接触）不拦。不重算 768 内部。geometry 只许 import kotlin.*，所以这里不引用
 * selfcontact 的类型，由生产侧 FrameCheckEval 翻译。
 */
internal data class PoseGateScene(
    val segments: List<SegmentProxy>,
    val env: Environment,
    val chain: ChainPose? = null,
    val adjacent: Set<Pair<String, String>> = emptySet(),
    val compounds: Map<String, CompoundProxy> = emptyMap(),
    val concaveParts: Set<String> = emptySet(),
    val selfContact: List<PoseSelfContact> = emptyList(),
) {
    init {
        // 空段集会让四项检查空转成"过"——构造即拒，不留假绿入口。
        require(segments.isNotEmpty()) { "姿态缺段代理体：检查会空转成过" }
    }
}

/**
 * 出口读数：三态＋655 台账＋判不了的理由。
 *
 * [passes] 只由 [state] 推出来（不是另存一个布尔）：三态与放行是同一个事实，
 * 不许出现"state=UNKNOWN 但 passes=true"这种自相矛盾的读数。
 *
 * 第一千三百五十三批 · [passes] 的语义边界（别当成"四项全过"）：
 * 本闸只判**姿态三态**——自碰撞、凹形段缺复合代理的降级、768 自接触判不了，
 * 全部收进 [state]。限位 / 穿地穿沙 / 可达这三项**不在闸的判定范围内**：
 * 由生产侧 motion/FrameCheckEval 从 655 台账与 Reachability 另读，汇总成
 * `FrameChecks.allOk` 才是"四项全过"。所以 [passes] == true 只说明"姿态闸过"，
 * 不等于四项全过；把两者混说会让调用方误以为限位/穿地也已替它判过。
 * [blockNote] 的 OK 文案因此只说"姿态闸判过"，不写"四项"。
 */
internal data class PoseGateReading(
    val state: PoseGateState,
    val verdict: PoseVerdict,
    val unknownReasons: List<String>,
    val compoundParts: Int,
) {
    /** 姿态闸三态是否放行；只含自碰+凹形降级+768 自接触，不含限位/穿地/可达（见类注释）。 */
    val passes: Boolean get() = state == PoseGateState.OK
    val blocks: Boolean get() = !passes

    /** 机读一行：三态＋违规条数＋判不了条数；同输入逐字节一致。 */
    fun render(): String = "${state.name}|v${verdict.violations.size}|u${unknownReasons.size}"

    /** 拦下来时给人看的一句话（不许只给"失败"两个字）。 */
    fun blockNote(): String = when (state) {
        // 1353：只说姿态闸过，不写"四项"——限位/穿地/可达不归本闸判。
        PoseGateState.OK -> "姿态闸判过（自碰已排除；限位/穿地/可达另计）"
        PoseGateState.COLLISION -> {
            val hits = verdict.violations.filter { it.kind == ViolationKind.SELF_COLLISION }
            if (hits.isEmpty()) {
                "有段穿进另一段：" + unknownReasons.joinToString("；")
            } else {
                "有段穿进另一段：" + hits.joinToString("；") { "${it.segment}↔${it.other.orEmpty()}" }
            }
        }
        PoseGateState.UNKNOWN -> "判不了，未排除穿模：" + unknownReasons.joinToString("；")
    }
}

/** 姿态出口的唯一闸。全包（乃至全 `:app`）只有这里把姿态变成可交付的读数。 */
internal object PoseOutputGate {

    /**
     * 接触容差（cm）：钉死 0.0，不放大。
     *
     * 依据：655 `PoseValidity.check` 的形参默认值就是 `contactTolCm = 0.0`（任何正穿透即违规），
     * 686 `CavityTolerances.CONTACT_TOL_CM` 同为 0.0。容差是物理口径（838/839 定性）：
     * 放大到 0.5cm 就等于把"穿进去 3mm"读成"只是搭着"，穿模会直接从正文里漏过去。
     * 本闸只许沿用既有值，不许为了"少报"调大（测试里用常量对照＋行为反例双向钉住）。
     */
    const val CONTACT_TOL_CM: Double = 0.0

    /** 容差出身与"不许放大"的理由，随读数一起交出去（人话）。 */
    const val TOL_BASIS: String =
        "接触容差钉 0.0cm：与 655 PoseValidity.check 的默认值、以及自碰判据包的同名常量同值；" +
            "容差是物理口径，放大即把穿透判成接触"

    /**
     * 655 判"段间几何不可判"时的 detail 前缀（逐字）。本闸据此把自碰撞违规分成 unknown。
     * 这一行与 655 的写法是被源码闸钉住的一对：那边改字、这边立刻红。
     */
    private const val UNKNOWN_SELF_PREFIX = "段间几何不可判"

    /** 唯一出口：先过 655（含 selfCollisions），再判三态；没有第二条返回路径。 */
    fun emit(scene: PoseGateScene): PoseGateReading {
        val verdict = PoseValidity.check(
            segments = scene.segments,
            env = scene.env,
            chain = scene.chain,
            adjacent = scene.adjacent,
            contactTolCm = CONTACT_TOL_CM,
            compounds = scene.compounds,
        )
        val hits = verdict.violations.filter { it.kind == ViolationKind.SELF_COLLISION }
        val collisions = hits.filter { !isUnknown(it) }
        val reasons = ArrayList<String>()
        hits.filter { isUnknown(it) }.forEach { reasons += "${it.segment}↔${it.other.orEmpty()}：${it.detail}" }
        reasons += coarseMisses(scene, collisions)
        reasons += scene.selfContact.flatMap { it.unknown + it.collision }
        val selfCollision = scene.selfContact.any { it.collision.isNotEmpty() }
        return PoseGateReading(classify(collisions, reasons, selfCollision), verdict, reasons, scene.compounds.size)
    }

    /** 三态优先级：判出碰撞就先说碰撞；只剩"判不了"才说判不了；都没有才是通过。 */
    private fun classify(
        collisions: List<Violation>,
        reasons: List<String>,
        selfContactCollision: Boolean,
    ): PoseGateState = when {
        collisions.isNotEmpty() || selfContactCollision -> PoseGateState.COLLISION
        reasons.isNotEmpty() -> PoseGateState.UNKNOWN
        else -> PoseGateState.OK
    }

    private fun isUnknown(v: Violation): Boolean = v.detail.startsWith(UNKNOWN_SELF_PREFIX)

    /** 凹形部位没注册复合体时，粗代理的"没碰到"不算通过——逐对记一条理由。 */
    private fun coarseMisses(scene: PoseGateScene, collisions: List<Violation>): List<String> {
        if (scene.concaveParts.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        val segs = scene.segments
        for (i in segs.indices) {
            for (j in i + 1 until segs.size) {
                coarseMiss(scene, collisions, segs[i], segs[j])?.let { out += it }
            }
        }
        return out
    }

    private fun coarseMiss(
        scene: PoseGateScene,
        collisions: List<Violation>,
        a: SegmentProxy,
        b: SegmentProxy,
    ): String? {
        if (isAdjacent(a.name, b.name, scene.adjacent)) return null
        val coarse = listOf(a.name, b.name)
            .firstOrNull { it in scene.concaveParts && it !in scene.compounds } ?: return null
        if (pairCollided(collisions, a.name, b.name)) return null
        val other = if (coarse == a.name) b.name else a.name
        return "$coarse↔$other：凹形部位没注册复合代理，粗凸代理的「没碰到」不算通过"
    }

    private fun pairCollided(vs: List<Violation>, a: String, b: String): Boolean =
        vs.any { (it.segment == a && it.other == b) || (it.segment == b && it.other == a) }

    private fun isAdjacent(a: String, b: String, adjacent: Set<Pair<String, String>>): Boolean =
        (a to b) in adjacent || (b to a) in adjacent
}
