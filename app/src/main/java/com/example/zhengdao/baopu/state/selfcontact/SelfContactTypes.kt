// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：类型层（本文件零浮点声明）。
// 判据结论类型零浮点（310 尺四，同 655 PoseVerdict / 790 BearingVerdict 做法）：
// 面积与压强只落档，几何浮点全部活在 SelfContactGeometry 与 790 的采样器里。
// 三态是**类型**而不是字符串：Reached / Blocked（必带阻断）/ Insufficient（缺参缺席）。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.geometry.GeometryNotes

/**
 * 主动方（部位对里的「谁去碰」）。[judged]＝本批是否有链可判：
 * 手两条链来自 790 的工程抽象（肩两自由度＋肘＋腕），本批直接复用；
 * 足/口没有链（足链与口部子层不在本批，见派工单 §五–八与 §追加）⇒ 判「条件不足」而不假装判过。
 */
internal enum class ContactPart(val label: String, val side: String?, val judged: Boolean) {
    HAND_L("左手", "l", true),
    HAND_R("右手", "r", true),
    FOOT_L("左足", "l", false),
    FOOT_R("右足", "r", false),
    MOUTH("口", null, false),
}

/** 目标类别。区＝660 十三区实例（区表唯一来源是 660 代理体，不在本包存第二份）。 */
internal enum class TargetKind(val label: String) {
    ZONE("区"),
    SEGMENT("体段"),
}

/** 目标：区 id（如 glans）或体段名（如 ankle_l＝足、chest_upper＝背、waist＝腰）。 */
internal data class ContactTarget(val kind: TargetKind, val id: String) {
    init {
        require(id.isNotBlank()) { "目标 id 不得为空" }
    }

    val ref: String get() = "${kind.name.lowercase()}:$id"
}

/** 接触方式。ceiling＝这种方式最多能贴多大（模式定上限，目标尺寸定实际，取小者）。 */
internal enum class ContactMode(val label: String, val ceiling: AreaTier) {
    FINGER("指腹", AreaTier.POINT),
    PALM("掌面", AreaTier.SURFACE),
    PRESS("按压", AreaTier.SURFACE),
    RUB("摩擦", AreaTier.SURFACE),
    SQUEEZE("握住", AreaTier.LARGE),
}

/** 接触面积档：无/点/面/大面。序数即面积大小，比较只用序数。 */
internal enum class AreaTier(val label: String) {
    NONE("无接触面"),
    POINT("点"),
    SURFACE("面"),
    LARGE("大面"),
}

/** 力档（输入侧）：无/轻/中/重。 */
internal enum class ForceTier(val label: String) {
    NONE("无力"),
    LIGHT("轻"),
    MEDIUM("中"),
    HEAVY("重"),
}

/** 压强档（结论侧）：无/轻/中/重。这是「疼不疼」的真变量，不是力度本身。 */
internal enum class PressureTier(val label: String) {
    NONE("无压"),
    LIGHT("轻压"),
    MEDIUM("中压"),
    HEAVY("重压"),
}

/** 一次自接触询问。三轴（部位对／方位／接触方式）＋力档；缺一项由 [SelfContactAbsence] 记账。 */
internal data class SelfContactRequest(
    val part: ContactPart,
    val target: ContactTarget,
    val bearing: Bearing6,
    val mode: ContactMode,
    val force: ForceTier,
) {
    val ref: String get() = "${part.name}→${target.ref}@${bearing.name}/${mode.name}/${force.name}"
}

/** 阻断名的闭集：655 四项＋790 跨距＋本单两条（受限、区态）。 */
internal object SelfContactBlocked {
    const val REACH_SPAN: String = "REACH_SPAN"
    const val RESTRICTION_BOUND: String = "RESTRICTION_BOUND"
    const val ZONE_CLUNG_TIGHT: String = "ZONE_CLUNG_TIGHT"
    const val ZONE_FLATTENED: String = "ZONE_FLATTENED"
    const val ZONE_UNREACHABLE: String = "ZONE_UNREACHABLE"
}

/** 可达结论：接触面多大、压强多重、用的是哪个实例、采样了多少次。 */
internal data class SelfContactReading(
    val part: ContactPart,
    val target: ContactTarget,
    val targetInstance: String,
    val bearing: Bearing6,
    val mode: ContactMode,
    val area: AreaTier,
    val pressure: PressureTier,
    val jointUtilPermille: Int,
    val samplesTried: Int,
    val evidenceNote: String,
    val assumption: String = SELF_CONTACT_ASSUMPTION,
    val note: String = GeometryNotes.NOT_MEASUREMENT,
)

/** 不可达：必带阻断（判据 S5 后半，blockedBy 非空由 init 钉死）。 */
internal data class SelfContactBlockage(
    val part: ContactPart,
    val target: ContactTarget,
    val bearing: Bearing6,
    val blockedBy: List<String>,
    val detail: String,
    val assumption: String = SELF_CONTACT_ASSUMPTION,
    val note: String = GeometryNotes.NOT_MEASUREMENT,
) {
    init {
        require(blockedBy.isNotEmpty()) { "不可达必须给阻断（blockedBy 非空）" }
    }
}

/** 一条缺席：缺什么、欠哪一批、为什么不补默认（731 的 Absent 同形）。 */
internal data class SelfContactAbsence(
    val what: String,
    val pending: String?,
    val reason: String,
) {
    init {
        require(what.isNotBlank()) { "缺席项名不得为空" }
        require(reason.isNotBlank()) { "缺席理由不得为空" }
    }
}

/** 三态出口：可达 / 不可达（带阻断）/ 条件不足（带缺席清单）。 */
internal sealed interface SelfContactOutcome {
    data class Reached(val reading: SelfContactReading) : SelfContactOutcome
    data class Blocked(val blockage: SelfContactBlockage) : SelfContactOutcome
    data class Insufficient(val absences: List<SelfContactAbsence>, val given: String) : SelfContactOutcome {
        init {
            require(absences.isNotEmpty()) { "条件不足必须列出缺什么" }
        }
    }
}

internal const val SELF_CONTACT_ASSUMPTION: String =
    "自接触＝工程判定：可达性复用 655（Reachability 链长三角界＋GJK/EPA 四项），摆姿搜索复用 790 的确定性采样器；" +
        "目标点取目标代理体沿方位六档的支撑面点（655 support 是唯一入口，本单不造几何原语）；" +
        "面积档＝目标包围尺寸档与接触方式上限取小；压强档＝力档×面积档查表（表在 SelfContactGrades，逐格标工程假设○）；" +
        "与 731 区态交叉：区态说该面被紧贴占用/已被压扁/区级判不可达 ⇒ 一律不给接触；" +
        "受限只减不增（受限结果取「不优于未受限结果」的那个，见 SelfContactMonotonic）；" +
        "不做连续形变、不做曲面、不做积分器，不判进入可行性（779）与穿透后果（686）"
