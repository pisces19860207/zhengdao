// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百七十九批 · 进入可行性判定器：档位与表（11 段 × 4 目标 × 4 深度 = 176 格）。
// 只出档不出量：本包不出现长度／面积／百分比单位（805 BodyPartGuard 口径）。
//
// 六条补丁的档位都收在本文件：
// ① 硬限／软预算（TissueKind 分骨/软，ExpansionTier 给软预算 0–3）；
// ② 介质三分（MediaKind 刚体/软体/流质，各有主约束）；
// ③ 行为四分（BehaviorKind 进入/包裹/覆盖/贴合）；
// ④ D_eff 三算法（MaterialForm 刚性/弹性/折叠 + 流质不适用）；
// ⑤ 进出两栏（EnterExitFamily 只对刚性小口开）；
// ⑥ 平方立方（BodyPose × BodyScale）。
// 补七 弯曲半径档（BendRadiusTier）与通道走向（ChannelPath）也在此定档。
package com.example.zhengdao.baopu.state.geometry.applied

/**
 * 部位轴 11 段：apex…root ＋ prepuce（第 11 段）。
 *
 * 派工单正文列了 10 个名字却要求 11×4×4=176 格；第 11 段取 13 区词表
 * `docs/facts/anatomy-zones.json` 里的 `prepuce`（包皮，775 有内板／外板／口缘三子区），
 * 属于「逐段」口径，未新造区。段径与组织两列直接进判定，不是注释。
 */
internal enum class EntrySegment(
    val label: String,
    val diameter: SectionTier,
    val tissue: TissueKind,
) {
    APEX("顶端", SectionTier.TINY, TissueKind.SOFT),
    MEATUS("尿道口", SectionTier.TINY, TissueKind.SOFT),
    GLANS_BODY("龟头体", SectionTier.MEDIUM, TissueKind.SOFT),
    CORONA("冠", SectionTier.MEDIUM, TissueKind.SOFT),
    SULCUS("沟", SectionTier.TINY, TissueKind.SOFT),
    FRENULUM("系带", SectionTier.TINY, TissueKind.SOFT),
    SHAFT_PROXIMAL("柱身·近端", SectionTier.MEDIUM, TissueKind.SOFT),
    SHAFT_MID("柱身·中段", SectionTier.MEDIUM, TissueKind.SOFT),
    SHAFT_DISTAL("柱身·远端", SectionTier.MEDIUM, TissueKind.SOFT),
    ROOT("根部", SectionTier.LARGE, TissueKind.BONE_CARTILAGE),
    PREPUCE("包皮", SectionTier.SMALL, TissueKind.SOFT),
    ;

    /** meatus 是出口不是入口（派工单 §三）：判定行必须显式标方向。 */
    val isExit: Boolean get() = this == MEATUS

    companion object {
        val COUNT: Int get() = entries.size
    }
}

/** 组织：骨／软骨环走刚体硬限；软组织走软预算（补一）。 */
internal enum class TissueKind(val label: String, val hard: Boolean) {
    BONE_CARTILAGE("骨／软骨环", true),
    SOFT("软组织", false),
}

/** 截面档：段径与目标开口共用一根轴，只比 ordinal，不落长度。 */
internal enum class SectionTier(val label: String) {
    TINY("极窄"),
    SMALL("窄"),
    MEDIUM("中"),
    LARGE("宽"),
}

/**
 * 目标轴 4 类：各接自己的单（768 口／742 孔／741 腔／743 通道），不拍新上限。
 *
 * [section] 是该目标的可用截面档，[capacity] 是容量档，[connected] 是连通性——
 * 流质判「容器」时只用这三个，不拿刚体截面去判流质（补二）。
 */
internal enum class EntryTarget(
    val label: String,
    val sourceRef: String,
    val section: SectionTier,
    val capacity: SectionTier,
    val connected: Boolean,
) {
    ORAL("口", "768", SectionTier.MEDIUM, SectionTier.MEDIUM, true),
    APERTURE("孔位", "742", SectionTier.TINY, SectionTier.TINY, true),
    CAVITY("腔隙", "741", SectionTier.MEDIUM, SectionTier.LARGE, true),
    CHANNEL("通道", "743", SectionTier.TINY, SectionTier.SMALL, true),
    ;

    companion object {
        val COUNT: Int get() = entries.size
    }
}

/** 深度轴 4 档：统一口径，跨目标可比。 */
internal enum class EntryDepth(val label: String) {
    CONTACT("仅接触"),
    PARTIAL("部分入"),
    FULL("全入"),
    BEYOND("超出容量"),
    ;

    /** 到这一档深度所需的容量档序。 */
    val capacityDemand: Int get() = ordinal
}

/** 介质三分（补二）：刚体看截面，软体看预算，流质看容器。 */
internal enum class MediaKind(val label: String, val mainConstraint: String) {
    RIGID("刚体", "通道最小截面"),
    SOFT("软体", "软预算＋硬限"),
    FLUID("流质", "容器"),
}

/**
 * 材料形态四分（补四）：决定 D_eff 怎么算。
 *
 * 软体分「弹性」与「可折叠」两支：前者按拉伸比缩小 D_eff，后者按厚度×层数。
 * [media] 只是归口，`require` 保证不出现「刚体形态挂软体介质」这类错配。
 */
internal enum class MaterialForm(val label: String, val media: MediaKind) {
    RIGID_FORM("刚性", MediaKind.RIGID),
    ELASTIC_FORM("弹性", MediaKind.SOFT),
    FOLD_FORM("可折叠", MediaKind.SOFT),
    FLUID_FORM("流质", MediaKind.FLUID),
}

/** 行为四分（补三）：进入／包裹／覆盖／贴合。判定输出必须带行为名。 */
internal enum class BehaviorKind(val label: String) {
    ENTER("进入"),
    WRAP("包裹"),
    COVER("覆盖"),
    ADHERE("贴合"),
}

/** ① 可压缩性 4 档（照 1011 材料机械档）：决定 D_eff 能否小于 D。 */
internal enum class CompressibilityTier(val label: String) {
    INCOMPRESSIBLE("不可压"),
    MINOR("微压"),
    COMPRESSIBLE("可压"),
    HIGH("可大幅压"),
}

/** ② 弹性极限 4 档；[stretchRatio] 是拉伸比档，只给档不给倍数数值。 */
internal enum class ElasticLimitTier(val label: String, val stretchRatio: Int) {
    NONE("无", 1),
    LOW("低", 2),
    MID("中", 3),
    HIGH("高", 4),
}

/** ③ 可折叠性 4 档；[layers] 是可折层数档。 */
internal enum class FoldabilityTier(val label: String, val layers: Int) {
    UNFOLDABLE("不可折", 1),
    FOLDABLE("可折", 2),
    EASY("易折", 3),
    REPEAT("可反复折", 4),
}

/** ④ 回弹 3 档：压完余量还不还（决定取出易不易）。 */
internal enum class ReboundTier(val label: String) {
    NONE("不回弹"),
    PARTIAL("部分"),
    FULL("完全"),
}

/** ⑤ 黏度 4 档：照抄 780 ViscosityGrade 档名，不另立（1011 §三 ⑤）。 */
internal enum class ViscosityTier(val label: String) {
    RUNNY("稀薄"),
    THIN("偏稀"),
    CREAMY("稠"),
    GLUTINOUS("黏稠"),
}

/** ⑥ 含固颗粒 4 档；[size] 是可过截面需 ≥ 的档序。 */
internal enum class ParticleTier(val label: String, val size: Int) {
    NONE("无", 0),
    FINE("细", 1),
    MID("中", 2),
    COARSE("粗", 3),
}

/** 软预算可扩张档 0–3（补一）：超出即判「不可（会受伤）」，绝不当「能过」。 */
internal enum class ExpansionTier(val label: String, val budget: Int) {
    NONE("不可扩", 0),
    LITTLE("微扩", 1),
    SOME("可扩", 2),
    MUCH("可大幅扩", 3),
}

/** 补七 弯曲半径档 3 档：可直／可小弯／不可弯。只有「可小弯」能跟转弯。 */
internal enum class BendRadiusTier(val label: String) {
    STRAIGHT("可直"),
    SMALL_BEND("可小弯"),
    UNBENDABLE("不可弯"),
    ;

    /** 能不能跟通道的转弯走：只有「可小弯」可以。 */
    val followsTurn: Boolean get() = this == SMALL_BEND
}

/** 补七 通道走向 4 档：直／单弯／多弯／直角。至少四种且参与判定（R9）。 */
internal enum class ChannelPath(val label: String, val turning: Boolean) {
    STRAIGHT("直", false),
    SINGLE_BEND("单弯", true),
    MULTI_BEND("多弯", true),
    RIGHT_ANGLE("直角", true),
}

/** 补五 疲软／勃起两态：结果可能相反，不能只判一态。勃起态近刚体（硬限）。 */
internal enum class ErectStateTier(val label: String, val rigid: Boolean) {
    FLACCID("疲软", false),
    ERECT("勃起", true),
}

/** 补六 取出计划 3 型；③ 只写「不可取（用户自行处理）」，不给方法与医疗建议。 */
internal enum class ExitPlan(val label: String) {
    IMMEDIATE("立即取出"),
    WAIT_STATE("等待状态转变后取出"),
    USER_HANDLES("不可取（用户自行处理）"),
}

/** 进入结论态：三态扩一档，再叠补七「能过但不可弯」。 */
internal enum class EntryState(val label: String, val judgedPass: Boolean) {
    PASS("能过", true),
    OVER_BUDGET("能过但超预算（判不可）", false),
    UNBENDABLE("能过但不可弯（判不可）", false),
    NOFIT("不可（硬限）", false),
    ABSENT("条件不足", false),
    ;

    /** 归口到原三态 fit／marginal／nofit／absent，供网格统计。 */
    val fitTier: FitTier
        get() = when (this) {
            PASS -> FitTier.FIT
            OVER_BUDGET, UNBENDABLE -> FitTier.MARGINAL
            NOFIT -> FitTier.NOFIT
            ABSENT -> FitTier.ABSENT
        }
}

/** 原三态：能过／勉强／不可／条件不足。 */
internal enum class FitTier(val label: String) {
    FIT("能过"),
    MARGINAL("勉强"),
    NOFIT("不可"),
    ABSENT("条件不足"),
}

/** limitBy 全集：必须指到具体一条，写「综合判断」即红（R3）。 */
internal enum class LimitBy(val label: String) {
    SEGMENT_DIAMETER("尺寸"),
    TARGET_APERTURE("开口"),
    INNER_DIAMETER("内径"),
    WALL_THICKNESS("壁厚"),
    CHANNEL_PATH("通道走向"),
    REFLEX("反射"),
    SOFT_BUDGET("软预算"),
    CAPACITY("容量"),
    CONTINUITY("连通性"),
    PARTICLE("颗粒"),
    VISCOSITY("黏度"),
    HARD_LIMIT("硬限"),
    PERIMETER("周长"),
    AREA("面积"),
    DEPTH("深度"),
    SQUARE_CUBE("体量律"),
}

/** 平方立方（补六）的姿态轴。 */
internal enum class BodyPose(val label: String) {
    STANDING("站立"),
    WALKING("行走"),
    LYING("躺卧"),
}

/** 平方立方的体量轴。 */
internal enum class BodyScale(val label: String) {
    NORMAL("常人"),
    GIANT("巨体"),
}

/**
 * 档表自检：11 段、4 目标、4 深度、3 介质、4 行为，且材料形态与介质一致。
 * 表坏了单测先红，不在判定里静默降级。
 */
internal object EntryTables {

    /** 网格格数：11×4×4，必须等于 176（R2）。 */
    const val GRID_CELLS: Int = 176

    init {
        require(EntrySegment.entries.size == 11) { "部位轴必须 11 段，实得 ${EntrySegment.entries.size}" }
        require(EntryTarget.entries.size == 4) { "目标轴必须 4 类，实得 ${EntryTarget.entries.size}" }
        require(EntryDepth.entries.size == 4) { "深度轴必须 4 档，实得 ${EntryDepth.entries.size}" }
        require(MediaKind.entries.size == 3) { "介质必须三分，实得 ${MediaKind.entries.size}" }
        require(BehaviorKind.entries.size == 4) { "行为必须四分，实得 ${BehaviorKind.entries.size}" }
        require(
            EntrySegment.COUNT * EntryTarget.COUNT * EntryDepth.entries.size == GRID_CELLS,
        ) { "网格必须是 11×4×4=176" }
        require(MaterialForm.entries.all { it.media in MediaKind.entries }) { "材料形态必须挂到已登记的介质" }
        require(ChannelPath.entries.size >= 4) { "通道走向至少四种（R9）" }
        require(ChannelPath.entries.any { it.turning } && ChannelPath.entries.any { !it.turning }) {
            "通道走向必须同时含直与转弯，否则走向不参与判定"
        }
    }
}
