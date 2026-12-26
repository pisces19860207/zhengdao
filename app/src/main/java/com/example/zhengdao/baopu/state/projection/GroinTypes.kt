// GZAG · 抱朴 · :policy · 第875批（2026-12-25）· 原创纯判定。
// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝；官方资料清单见 PROVENANCE.md。
//
// 第八百七十五批 · 裆部隆起度（外观凸起，≠本体形状）。
// 三层严格分开、不可混算：
//   ① 本体形状（814/810）：它本身长什么样 —— 本单只按引用消费，不重定义档名、不推数量；
//   ② 外观隆起（本单）：隔着一层（皮肤/衣物）看鼓不鼓 —— groinBulge 0–3；
//   ③ 衣物可见度（687）：布料遮不遮 —— 本单只做一致性互检，不重算 r/H/C。
// 边界：无渲染、无布料仿真、无数值尺寸、不并重做 687/814/830/881、不做行为指导。
// 与 830 同域（state/projection）但独立文件与独立判据，不合并成「投影总表」。
package com.example.zhengdao.baopu.state.projection

import com.example.zhengdao.baopu.body.ClothClingTier
import com.example.zhengdao.baopu.body.ClothDrapeTier
import com.example.zhengdao.baopu.body.ClothElasticity
import com.example.zhengdao.baopu.body.ClothSheerTier
import com.example.zhengdao.baopu.body.ClothThickness
import com.example.zhengdao.baopu.body.SilhouetteTier
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.bodytype.BodyFatTier
import com.example.zhengdao.baopu.state.garment.Tightness
import com.example.zhengdao.baopu.state.prepuce.AreaLevel

/** 本单唯一口径来源与成形日。 */
internal const val GROIN_SOURCE: String =
    "派工单-第八百七十五批（裆部隆起度）＋裁定记录 2026-11-23 两次用户纠正＋§八完整性矩阵"
internal const val GROIN_AS_OF: String = "2026-12-25"

/** 三值字段：有据 / 上游缺位（带 pending 单号）/ 明确无此层（如裸体无裤）。 */
internal sealed interface GroinField<out T> {
    data class Known<T>(val value: T, val basis: String) : GroinField<T> {
        init { require(basis.isNotBlank()) { "Known 必须给依据（basis）" } }
    }

    /** 上游未落地或调用方未给：只出 absent＋pending，绝不补默认档。 */
    data class Absent(val why: String, val pending: String) : GroinField<Nothing> {
        init {
            require(why.isNotBlank()) { "Absent 必须说明缺什么" }
            require(pending.matches(Regex("pending:[0-9]+"))) { "pending 须形如 pending:875：$pending" }
        }
    }

    /** 明确不存在该覆盖层（如裸体档无裤），不是「不知道」。 */
    data class None(val note: String) : GroinField<Nothing> {
        init { require(note.isNotBlank()) { "None 必须说明为何无此层" } }
    }
}

internal fun <T> GroinField<T>.knownOrNull(): T? = when (this) {
    is GroinField.Known -> value
    is GroinField.Absent, is GroinField.None -> null
}

internal fun <T> GroinField<T>.pendingTicket(): String? = (this as? GroinField.Absent)?.pending

/** ① groinBulge 0–3（几乎不显／略／明显／极明显）。level 只是档序，不是物理量。 */
internal enum class GroinBulge(val level: Int, val label: String) {
    NONE(0, "几乎不显"),
    SLIGHT(1, "略显"),
    CLEAR(2, "明显"),
    STRONG(3, "极明显"),
    ;
    companion object {
        fun of(level: Int): GroinBulge = entries.firstOrNull { it.level == level }
            ?: throw IllegalArgumentException("groinBulge 越界：$level（仅 0..3）")
    }
}

/** ② groinMode：裸体／内裤／外裤三档分别给，缺一即红。 */
internal enum class GroinMode(val label: String) { BARE("裸体"), UNDERWEAR("内裤"), OUTERWEAR("外裤") }

/** ③ groinAxis：偏前突／偏下垂／偏侧／上翘被束住。 */
internal enum class GroinAxis(val label: String) {
    FRONT("前突"), DOWN("下垂"), SIDE("偏侧"), BOUND("被束"),
}

/** ④ groinCover：压成一团／贴出轮廓／顶起一块／侧边被挤。 */
internal enum class GroinCover(val label: String) {
    COMPRESSED("压成一团"), CONTOUR("贴出轮廓"), LIFTED("顶起一块"), SIDE_SQUEEZE("侧挤"),
}

/** ⑤ groinPose 的四个姿态名（按 §七拆成两对象分别判）。 */
internal enum class GroinPose(val label: String) {
    STAND("站"), SIT("坐"), SQUAT("蹲"), BEND("弯腰"),
}

/** §七两个对象：阴茎轮廓讲「被压不压」，阴囊讲「沉不沉、挤不挤」。 */
internal enum class GroinObject(val label: String) {
    PENILE_OUTLINE("阴茎轮廓"), SCROTUM("阴囊"),
}

/** 姿态显隐结论（档，不给尺寸）。 */
internal enum class PoseOutcome(val label: String, val rank: Int) {
    HIDDEN("不显", 0), SLIGHT("略显", 1), CLEAR("明显", 2), STRONG("极显", 3),
}

/** §七④：弯腰必须落到「不一定」的两种结果之一。 */
internal enum class BendOutcome(val label: String) { SHOWN("显"), SUPPRESSED("不显") }

/** §七④：弯腰结果依据（裤腰／衣褶／前倾角）。 */
internal enum class BendBasis(val label: String) {
    WAIST("裤腰"), FOLD("衣褶"), TILT("前倾角"),
}

internal data class PoseObjectReading(
    val target: GroinObject,
    val pose: GroinPose,
    val outcome: PoseOutcome,
    val basis: String,
) {
    init { require(basis.isNotBlank()) { "姿态读数必须给依据" } }
}

internal data class BendReading(
    val target: GroinObject,
    val outcome: BendOutcome,
    val basis: BendBasis,
    val detail: String,
) {
    init { require(detail.isNotBlank()) { "弯腰读数必须写依据细节（裤腰/衣褶/前倾角）" } }
}

/** A 侧①：814/810 本体档位只以「上游标签＋票号」引用，本单不解释、不重定义档名。 */
internal data class BodyShapeRef(val ticket: String, val tierLabel: String, val basis: String) {
    init {
        require(ticket in setOf("810", "814", "920")) { "本体档位只许引用 810/814/920：$ticket" }
        require(tierLabel.isNotBlank()) { "本体档位标签不能为空" }
        require(basis.isNotBlank()) { "本体档位必须给依据" }
    }
}

/** A 侧②：走向（810 口径，只收三档闭集）。 */
internal enum class BodyOrientation(val label: String) { UP("上翘"), FLAT("平"), DOWN("下垂") }

/** A 侧④⑤：阴囊内容／余量档 0–3（730 派工单口径，档序不是体积或长度）。 */
internal enum class ScrotTier(val level: Int, val label: String) {
    T0(0, "0档"), T1(1, "1档"), T2(2, "2档"), T3(3, "3档"),
}

/** A 侧⑥：左右不对称。 */
internal enum class AsymState(val label: String) { SYMMETRIC("对称"), ONE_SIDE("一侧偏") }

/** B 侧⑦：裤型＋裤腰（裤型六档来自 §八⑦）。 */
internal enum class PantsCut(val label: String) {
    BRIEF("三角"), BOXER("平角"), TIGHT("紧身"), WIDE("阔腿"), ATHLETIC_SHORT("运动短"), CARGO("工装"),
}

internal enum class WaistHeight(val label: String) { HIGH("高腰"), MID("中腰"), LOW("低腰") }

internal data class PantsSpec(val cut: PantsCut, val waist: WaistHeight)

/** B 侧⑧：叠层＋各自紧度（紧度直接引用 881 的闭集，不新造）。 */
internal data class LayersSpec(
    val count: LayerCount,
    val innerTightness: Tightness,
    val outerTightness: Tightness,
)

internal enum class LayerCount(val label: String) { SINGLE("单层"), DOUBLE("两层") }

/** B 侧⑨：材质直接引用 687 的面料名与四因素档，不新造档位。 */
internal data class FabricSpecRef(
    val fabricName: String,
    val drape: ClothDrapeTier,
    val cling: ClothClingTier,
    val sheer: ClothSheerTier,
    val thickness: ClothThickness,
    val elasticity: ClothElasticity,
    val wetFilm: Int = 0,
)

/** B 侧⑩：缝线与裆缝走向＋是否被顶起。 */
internal enum class SeamRoute(val label: String) { CENTER("中缝"), ZIPPER("拉链"), SIDE("侧缝"), DIAGONAL("斜裁") }

internal data class SeamSpec(val route: SeamRoute, val lifted: Boolean)

/** 内裤档覆盖规格：与外裤档独立，供 groinMode 三档分别给；缺即 Absent，不凭空套外裤参数。 */
internal data class UnderwearCover(
    val cut: PantsCut,
    val waist: WaistHeight,
    val tightness: Tightness,
    val fabric: FabricSpecRef,
    val seam: SeamSpec,
)

/** C 侧⑪：勃起态软／半勃／硬（接 810/868）。 */
internal enum class ErectState(val label: String) { SOFT("软"), HALF("半勃"), HARD("硬") }

/** C 侧⑫：温度与松紧（接 730/657）。 */
internal enum class ThermalTightness(val label: String) { HOT_LOOSE("热松"), NEUTRAL("中性"), COLD_TIGHT("冷缩") }

/** C 侧⑬：体脂方向必须为「抚平」或「反而更鼓」两种之一（裁定：两种都可能）。 */
internal enum class FatDirection(val label: String) { SMOOTH("抚平"), MORE_BULGE("反而更鼓") }

internal enum class HairDensity(val label: String) { SPARSE("稀"), MEDIUM("中"), DENSE("浓密") }

/** D 侧⑭：视角与光线（归 859 判，本单只许引用，不许进入 groinBulge 驱动）。 */
internal enum class ViewAngle(val label: String) { FRONT("正面"), OBLIQUE("斜侧"), SIDE("侧面") }
internal enum class LightAngle(val label: String) { FLAT("平光"), SIDE_LIGHT("侧光") }
internal data class ObserveRef(val angle: ViewAngle, val light: LightAngle, val basis: String = "引用859")

/** 687 衣物可见度引用：只做一致性互检，不参与隆起计算。 */
internal data class VisibilityRef(val tier: SilhouetteTier, val basis: String)

/** 驱动种类（用于「至少两项驱动」与跨侧引用审计）。 */
internal enum class DriverKind(val label: String) {
    BODY("本体"), COVER("衣物"), BODYFAT("体脂"), POSE("姿势"), STATE("状态"), THERMAL("冷热"), HAIR("毛发"),
}

/** 引用账所属的输出轴（1514：按输出字段隔离，不许跨轴凑引用）。 */
internal enum class GroinCitationAxis(val fieldKey: String) {
    BULGE("groinBulge"),
    AXIS("groinAxis"),
}

/** 一条可追溯引用：侧＋变量（groinPose 为 null）＋驱动＋依据＋上游票号＋归轴。 */
internal data class GroinCitation(
    val side: MatrixSide,
    val variable: MatrixVariable?,
    val driver: DriverKind,
    val basis: String,
    val ticket: String,
    val axis: GroinCitationAxis = GroinCitationAxis.BULGE,
)

/** 判定严重度：红（拒绝出档）／提示（出档但带提醒）／通过。 */
internal enum class FindingLevel(val label: String) { RED("红"), HINT("提示"), PASS("通过") }

internal data class GroinFinding(val level: FindingLevel, val code: String, val detail: String) {
    fun line(): String = "${level.label}|$code|$detail"
}

/** 三档分别给的隆起读数。 */
internal data class ModeBulge(val mode: GroinMode, val bulge: GroinBulge, val basis: String)

/** 两对象姿态读数（§七）与五字段汇合后的完整结论。 */
internal data class GroinVerdictData(
    val groinBulge: GroinBulge,
    val groinModeReadings: List<ModeBulge>,
    val groinAxis: GroinAxis,
    val groinCover: GroinCover,
    val groinPose: GroinPose,
    val poseReadings: List<PoseObjectReading>,
    val bendReadings: List<BendReading>,
    /** groinBulge 判档引用账（只记真正进入隆起度判档的输入）。 */
    val citations: List<GroinCitation>,
    /** groinAxis 判档引用账（只记真正进入走向轴判档的输入）。 */
    val axisCitations: List<GroinCitation>,
    val hints: List<GroinFinding>,
    val matrix: GroinMatrix,
    val sentence: String,
)

/** 判读结果三态：出档 / 上游缺位（NONE/absent+pending）/ 硬判据拒绝（红）。 */
internal sealed interface GroinVerdict {
    val findings: List<GroinFinding>

    data class Graded(val data: GroinVerdictData, override val findings: List<GroinFinding>) : GroinVerdict
    data class Absent(val missing: List<String>, val pending: Set<String>, override val findings: List<GroinFinding>) : GroinVerdict
    data class Refused(override val findings: List<GroinFinding>) : GroinVerdict
}

/**
 * 875 的输入证据包。所有字段默认 Absent＋pending（绝不补默认档）。
 * 判档关键变量（pose、每档覆盖、state、thermal、推导姿态所需的 content/slack）缺位 → [GroinVerdict.Absent]；
 * 其余非关键变量缺位仍可能出 Graded，但引用只算真正参与的 Known 变量、并如实给提示。
 */
internal data class GroinEvidence(
    // A 本体侧（814/810/804/831/730/731）
    val bodyShape: GroinField<BodyShapeRef> = GroinField.Absent("814/810 本体档位未给", "pending:814"),
    val orientation: GroinField<BodyOrientation> = GroinField.Absent("810 走向未给", "pending:810"),
    val prepuceCover: GroinField<AreaLevel> = GroinField.Absent("804/831 包皮覆盖位未给", "pending:804"),
    val scrotContentTier: GroinField<ScrotTier> = GroinField.Absent("730 contentTier 未落地", "pending:730"),
    val scrotSlackTier: GroinField<ScrotTier> = GroinField.Absent("730 slackTier 未落地", "pending:730"),
    val groinAsym: GroinField<AsymState> = GroinField.Absent("731 左右不对称未给", "pending:731"),
    // B 覆盖侧
    val groinPants: GroinField<PantsSpec> = GroinField.Absent("裤型与裤腰未给", "pending:875"),
    val groinLayers: GroinField<LayersSpec> = GroinField.Absent("叠层未给", "pending:881"),
    val groinFabric: GroinField<FabricSpecRef> = GroinField.Absent("687 材质读数未给", "pending:687"),
    val groinSeam: GroinField<SeamSpec> = GroinField.Absent("裆缝走向未给", "pending:875"),
    val underwearCover: GroinField<UnderwearCover> = GroinField.Absent("内裤档覆盖未给", "pending:875"),
    // C 状态侧
    val groinState: GroinField<ErectState> = GroinField.Absent("810/868 勃起态未给", "pending:810"),
    val groinThermal: GroinField<ThermalTightness> = GroinField.Absent("730/657 冷热松紧未给", "pending:730"),
    val bodyFat: GroinField<BodyFatTier> = GroinField.Absent("815 体脂档未给", "pending:815"),
    val fatDirection: GroinField<FatDirection> = GroinField.Absent("体脂方向未写明", "pending:875"),
    val groinHair: GroinField<HairDensity> = GroinField.Absent("807 毛发档未给", "pending:807"),
    val groinAge: GroinField<AgeTier> = GroinField.Absent("815 年龄档未给", "pending:815"),
    // D 观察侧（归 859，只许引用）
    val groinObserve: GroinField<ObserveRef> = GroinField.Absent("859 视角光线未给", "pending:859"),
    // 场景与互检（姿态未给即 Absent，不默认站姿；「只给姿态不给裤型」才判红）
    val pose: GroinField<GroinPose> = GroinField.Absent("姿态未给", "pending:875"),
    val poseReadings: List<PoseObjectReading> = emptyList(),
    val bendReadings: List<BendReading> = emptyList(),
    val visibility687: GroinField<VisibilityRef> = GroinField.Absent("687 可见度未给", "pending:687"),
    val claimText: String? = null,
)
