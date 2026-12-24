// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第六百八十七批 · 布料与着装可见度（增强版）：五分区（腰线/裆缝/大腿根/胸前/肩背）
// × 四因素档（悬垂/贴合/张力/透度）× 姿态·压迫·湿度。r = H 档区间上界 / C（C 查 666 实测表）。
// 口径表与来源登记见 docs/facts/fabric-visibility.md。
// 边界：不做布料网格仿真、不做悬垂解算、不做渲染（只输出档与区间）。
package com.example.zhengdao.baopu.body

import com.example.zhengdao.baopu.state.wet.SkinWet
import com.example.zhengdao.baopu.state.wet.WetClock

/** 悬垂档：面料硬度（666 的 C 表）+ 重力方向（向下）。CLOSE 最贴，LOOSE 最松。 */
enum class ClothDrapeTier(val label: String) { CLOSE("贴身"), HALF("半垂"), LOOSE("松垂") }

/** 贴合档：汗湿（730 wetFilm / 897 skinWet）+ 静电/材质。湿 ⇒ 贴合↑。 */
enum class ClothClingTier(val label: String) { OFF("不贴"), HALF("半贴"), ON("贴身") }

/** 张力档：姿态（抬手/弯腰/蹲）× 部位（腰间/裆/腋下）。 */
enum class ClothTensionTier(val label: String) { LOOSE("松"), MID("中"), TIGHT("紧") }

/** 透度档：666 的 C + 颜色深浅；深色不透（薄不等于透）。 */
enum class ClothSheerTier(val label: String) { OPAQUE("不透"), SEMI("半透"), SHEER("透") }

/** 衣着颜色深浅（输入标签）。 */
enum class ColorDepth(val label: String) { LIGHT("浅"), MEDIUM("中"), DARK("深") }

/** 外力压迫：无 / 手 / 物。只改 H 档区间（不给点值）。 */
enum class ExternalPressure(val label: String) { NONE("无压迫"), HAND("手压"), OBJECT("物压") }

/** 材质扩展的来源标记（对齐 922/923 来源分级）：无实测来源一律 ○ 设定。 */
enum class MaterialSource(val label: String) { MEASURED("实测"), SETTING("○ 设定") }

/** 弹性：弹 / 不弹。 */
enum class ClothElasticity(val label: String) { ELASTIC("弹"), NON_ELASTIC("不弹") }

/** 厚度：薄 / 中 / 厚。 */
enum class ClothThickness(val label: String) { THIN("薄"), MEDIUM("中"), THICK("厚") }

/** 光泽：哑 / 微光。 */
enum class ClothSheen(val label: String) { MATTE("哑"), SLIGHT("微光") }

/** 带来源标记的材质属性（来源不许省略）。 */
data class MarkedAttr<T>(val value: T, val source: MaterialSource)

/** 面料扩展属性（除 666 的 C 表外）：elasticity / thickness / sheen。 */
data class FabricProfile(
    val fabricName: String,
    val elasticity: MarkedAttr<ClothElasticity>,
    val thickness: MarkedAttr<ClothThickness>,
    val sheen: MarkedAttr<ClothSheen>,
    val basis: String,
)

/**
 * 687 材质扩展表：与 666 实测 C 表同 7 个名字，不扩面料表。
 * 三项均无实测来源 ⇒ 全标 ○ 设定（不许冒充实测；登记见 docs/facts/fabric-visibility.md §七）。
 */
object FabricProfiles {
    const val SETTING_BASIS = "○ 设定（材料学常识分档，无 ASTM/ISO 成衣实测来源）"

    private fun p(
        name: String,
        elasticity: ClothElasticity,
        thickness: ClothThickness,
        sheen: ClothSheen,
    ): FabricProfile = FabricProfile(
        name,
        MarkedAttr(elasticity, MaterialSource.SETTING),
        MarkedAttr(thickness, MaterialSource.SETTING),
        MarkedAttr(sheen, MaterialSource.SETTING),
        SETTING_BASIS,
    )

    val ALL: List<FabricProfile> = listOf(
        p("雪纺/真丝薄料", ClothElasticity.NON_ELASTIC, ClothThickness.THIN, ClothSheen.SLIGHT),
        p("针织内裤(棉)", ClothElasticity.ELASTIC, ClothThickness.THIN, ClothSheen.MATTE),
        p("棉衬衫布", ClothElasticity.NON_ELASTIC, ClothThickness.MEDIUM, ClothSheen.MATTE),
        p("7.5oz卡其", ClothElasticity.NON_ELASTIC, ClothThickness.MEDIUM, ClothSheen.MATTE),
        p("10oz斜纹", ClothElasticity.NON_ELASTIC, ClothThickness.THICK, ClothSheen.MATTE),
        p("12oz牛仔", ClothElasticity.NON_ELASTIC, ClothThickness.THICK, ClothSheen.MATTE),
        p("厚帆布", ClothElasticity.NON_ELASTIC, ClothThickness.THICK, ClothSheen.MATTE),
    )

    private val BY_NAME: Map<String, FabricProfile> = ALL.associateBy { it.fabricName }

    fun byName(name: String): FabricProfile? = BY_NAME[name]
}

/** H 变化档：只给档名与倍率区间（low..high），不给点值。 */
data class HChangeBand(val grade: String, val low: Double, val high: Double) {
    init {
        require(grade.isNotBlank()) { "H 档名不能为空" }
        require(low.isFinite() && high.isFinite() && low > 0.0 && low <= high) { "H 区间非法：$low..$high" }
    }
}

/**
 * 姿态/压迫/湿度对 H 的份表（○ 设定；只给档与区间，不给点值）。
 * 行=姿态，列=五分区（腰线/裆缝/大腿根/胸前/肩背）；表值＝相对基准 H 的倍率区间。
 */
object HChangeBands {
    private val UNIT = HChangeBand("A", 1.0, 1.0)
    private val ZONE_ORDER = listOf(
        SilhouettePosition.WAIST, SilhouettePosition.CROTCH, SilhouettePosition.THIGH,
        SilhouettePosition.CHEST, SilhouettePosition.SHOULDER_BACK,
    )

    private fun zones(vararg bands: HChangeBand): Map<SilhouettePosition, HChangeBand> {
        require(bands.size == ZONE_ORDER.size) { "H 姿态份表须覆盖五分区：${bands.size}" }
        return ZONE_ORDER.zip(bands.toList()).toMap()
    }

    private val POSTURE: Map<SilhouettePosture, Map<SilhouettePosition, HChangeBand>> = mapOf(
        SilhouettePosture.STAND to zones(UNIT, UNIT, UNIT, UNIT, UNIT),
        SilhouettePosture.SIT to zones(
            HChangeBand("B", 1.04, 1.12), HChangeBand("B", 1.06, 1.15), HChangeBand("B", 1.04, 1.10),
            HChangeBand("A", 1.00, 1.04), HChangeBand("A", 1.00, 1.03),
        ),
        SilhouettePosture.SQUAT to zones(
            HChangeBand("B", 1.08, 1.18), HChangeBand("C", 1.12, 1.30), HChangeBand("B", 1.08, 1.18),
            HChangeBand("B", 1.03, 1.08), HChangeBand("B", 1.03, 1.07),
        ),
        SilhouettePosture.BEND to zones(
            HChangeBand("C", 1.12, 1.25), HChangeBand("B", 1.05, 1.12), HChangeBand("B", 1.04, 1.10),
            HChangeBand("A", 1.00, 1.03), HChangeBand("B", 1.02, 1.08),
        ),
        SilhouettePosture.RAISE_ARM to zones(
            HChangeBand("B", 1.02, 1.08), HChangeBand("A", 1.00, 1.02), HChangeBand("A", 1.00, 1.03),
            HChangeBand("C", 1.10, 1.22), HChangeBand("B", 1.05, 1.12),
        ),
    )

    private val PRESSURE: Map<ExternalPressure, HChangeBand> = mapOf(
        ExternalPressure.NONE to UNIT,
        ExternalPressure.HAND to HChangeBand("手压", 1.05, 1.15),
        ExternalPressure.OBJECT to HChangeBand("物压", 1.08, 1.22),
    )

    /** 湿度只抬 H 区间上界/下界（显形↑），不让贴合档以外的因素随机化。 */
    private val WET: Map<Int, HChangeBand> = mapOf(
        0 to UNIT,
        1 to HChangeBand("湿1", 1.03, 1.08),
        2 to HChangeBand("湿2", 1.06, 1.14),
        3 to HChangeBand("湿3", 1.10, 1.20),
    )

    fun forPosture(zone: SilhouettePosition, posture: SilhouettePosture): HChangeBand =
        POSTURE.getValue(posture).getValue(zone)

    fun forPressure(pressure: ExternalPressure): HChangeBand = PRESSURE.getValue(pressure)

    fun forWet(wetFilm: Int): HChangeBand = WET.getValue(wetFilm)

    /** 合成档：姿态档 × 压迫档 × 湿度档（有介入才进档名，如 B·手压·湿2）。 */
    fun combined(
        zone: SilhouettePosition,
        posture: SilhouettePosture,
        pressure: ExternalPressure,
        wetFilm: Int,
    ): HChangeBand {
        val p = forPosture(zone, posture)
        val pr = forPressure(pressure)
        val w = forWet(wetFilm)
        val grade = buildList {
            add(p.grade)
            if (pressure != ExternalPressure.NONE) add(pr.grade)
            if (wetFilm > 0) add(w.grade)
        }.joinToString("·")
        return HChangeBand(grade, p.low * pr.low * w.low, p.high * pr.high * w.high)
    }
}

/** 湿度输入：730 wetFilm 0..3 与 897 SkinWet 四档一一对应；衰减按拍回干。 */
internal object WetInput {
    const val MIN_WET_FILM = 0
    const val MAX_WET_FILM = 3

    /** 三拍回干：对齐 897 WetClock.DRY_CHECK_BEATS。 */
    val DRY_BEATS: Int = WetClock.DRY_CHECK_BEATS

    fun of(skinWet: SkinWet): Int = skinWet.level.coerceIn(MIN_WET_FILM, MAX_WET_FILM)

    /** 每拍退一档，三拍后必回干（900：干了以后又回去）。 */
    fun decay(wetFilm: Int, beats: Int): Int {
        require(wetFilm in MIN_WET_FILM..MAX_WET_FILM) { "wetFilm 须在 0..3：$wetFilm" }
        require(beats >= 0) { "beats 不能为负：$beats" }
        return (wetFilm - beats).coerceAtLeast(0)
    }
}

/** 分区读数：一个分区 × 四因素档 + r 区间 + H 变化档（不含 cm 尺寸）。 */
data class ZoneVisibility(
    val zone: SilhouettePosition,
    val tier: SilhouetteTier,
    val ratioLow: Double,
    val ratioHigh: Double,
    val heightBand: HChangeBand,
    val drapeTier: ClothDrapeTier,
    val clingTier: ClothClingTier,
    val tensionTier: ClothTensionTier,
    val sheerTier: ClothSheerTier,
)

/** 分区表：五分区必须齐（缺/乱序 ⇒ 构造即红）；总述 ≤40 字且不出现模糊词。 */
data class VisibilityTable(
    val fabricName: String,
    val posture: SilhouettePosture,
    val pressure: ExternalPressure,
    val colorDepth: ColorDepth,
    val wetFilm: Int,
    val zones: List<ZoneVisibility>,
    val summary: String,
) {
    init {
        require(zones.map { it.zone } == SilhouettePosition.entries.toList()) {
            "五分区不齐（缺或乱序）：${zones.map { it.zone }}"
        }
        require(wetFilm in WetInput.MIN_WET_FILM..WetInput.MAX_WET_FILM) { "wetFilm 须在 0..3：$wetFilm" }
        for (z in zones) FabricVisibility.validateSheer(z.sheerTier, colorDepth)
        require(summary.length <= FabricVisibility.SUMMARY_MAX) {
            "总述超 40 字（${summary.length}）：$summary"
        }
        for (bad in FabricVisibility.HEDGES) {
            require(bad !in summary) { "总述出现模糊词「$bad」：$summary" }
        }
    }
}

/** 687 判读结果（三态沿用 666）：Graded 带分区表；Refused 带拒绝态＋一句话。 */
sealed interface FabricVisibilityVerdict {
    val state: SilhouetteState
    val sentence: String

    data class Graded(val table: VisibilityTable) : FabricVisibilityVerdict {
        override val state: SilhouetteState get() = SilhouetteState.GRADED
        override val sentence: String get() = table.summary
    }

    data class Refused(override val state: SilhouetteState, override val sentence: String) : FabricVisibilityVerdict
}

/** 687 核心模型：纯函数，零模型、零联网、零随机（同输入恒同输出）。 */
object FabricVisibility {
    const val SUMMARY_MAX = 40
    const val GRAVITY_DIRECTION = "向下"

    val HEDGES: List<String> = listOf("大概", "可能", "也许")

    private val T_LOOSE = ClothTensionTier.LOOSE
    private val T_MID = ClothTensionTier.MID
    private val T_TIGHT = ClothTensionTier.TIGHT

    private fun tension(vararg of: ClothTensionTier): Map<SilhouettePosture, ClothTensionTier> =
        SilhouettePosture.entries.zip(of.toList()).toMap()

    private val TENSION: Map<SilhouettePosition, Map<SilhouettePosture, ClothTensionTier>> = mapOf(
        SilhouettePosition.WAIST to tension(T_LOOSE, T_MID, T_TIGHT, T_TIGHT, T_LOOSE),
        SilhouettePosition.CROTCH to tension(T_LOOSE, T_MID, T_TIGHT, T_MID, T_LOOSE),
        SilhouettePosition.THIGH to tension(T_LOOSE, T_MID, T_TIGHT, T_MID, T_LOOSE),
        SilhouettePosition.CHEST to tension(T_LOOSE, T_LOOSE, T_MID, T_MID, T_TIGHT),
        SilhouettePosition.SHOULDER_BACK to tension(T_LOOSE, T_LOOSE, T_MID, T_TIGHT, T_TIGHT),
    )

    /**
     * 五分区 × 四因素档判读。
     * [wetFilm] 是 730 的 0..3 档（897 skinWet 用 [WetInput.of] 映射）；
     * [beatsElapsed] 是湿后经过的拍数（三拍后回干）；[pressure] 是外力压迫标签。
     */
    fun grade(
        heightField: HeightFieldSource,
        fabricName: String,
        posture: SilhouettePosture,
        pressure: ExternalPressure = ExternalPressure.NONE,
        colorDepth: ColorDepth = ColorDepth.MEDIUM,
        wetFilm: Int = 0,
        beatsElapsed: Int = 0,
        thresholds: SilhouetteThresholds = SilhouetteThresholds.DEFAULT,
    ): FabricVisibilityVerdict {
        require(wetFilm in WetInput.MIN_WET_FILM..WetInput.MAX_WET_FILM) { "wetFilm 须在 0..3：$wetFilm" }
        require(beatsElapsed >= 0) { "beatsElapsed 不能为负：$beatsElapsed" }
        if (!thresholds.isComplete()) {
            return refused(SilhouetteState.REFUSED_NO_THRESHOLD, "阈值表缺失，拒绝判读（fail-closed）")
        }
        val fabric = FabricSpec.byName(fabricName) ?: return refusedNoFabric(fabricName)
        val profile = FabricProfiles.byName(fabricName) ?: return refusedNoFabric(fabricName)
        val wet = WetInput.decay(wetFilm, beatsElapsed)
        val zones = SilhouettePosition.entries.map { zone ->
            zoneReading(heightField, fabric, profile, zone, posture, pressure, colorDepth, wet, thresholds)
        }
        val summary = summaryOf(posture, fabric.name, zones)
        return FabricVisibilityVerdict.Graded(
            VisibilityTable(fabric.name, posture, pressure, colorDepth, wet, zones, summary),
        )
    }

    private fun zoneReading(
        heightField: HeightFieldSource,
        fabric: FabricSpec,
        profile: FabricProfile,
        zone: SilhouettePosition,
        posture: SilhouettePosture,
        pressure: ExternalPressure,
        colorDepth: ColorDepth,
        wet: Int,
        thresholds: SilhouetteThresholds,
    ): ZoneVisibility {
        val h = heightField.bumpHeightCm(zone)
        require(h.isFinite() && h >= 0.0) { "H 须为非负有限值：$zone=$h" }
        val band = HChangeBands.combined(zone, posture, pressure, wet)
        val c = fabric.bendingLengthCm
        val ratioLow = h * band.low / c
        val ratioHigh = h * band.high / c
        val tier = Silhouette.tierOfRatio(ratioHigh, thresholds)
        val drape = drapeTierFor(c, zone)
        val cling = clingTierFor(profile, wet, drape)
        val tension = tensionTierFor(zone, posture)
        val sheer = sheerTierFor(c, colorDepth)
        validateSheer(sheer, colorDepth)
        return ZoneVisibility(zone, tier, ratioLow, ratioHigh, band, drape, cling, tension, sheer)
    }

    /** 悬垂：C≤2.5 贴身、C≤5.0 半垂、否则松垂；重力向下，肩背承托面松一档。 */
    internal fun drapeTierFor(c: Double, zone: SilhouettePosition): ClothDrapeTier {
        require(c.isFinite() && c > 0.0) { "C 须为正有限值：$c" }
        val base = when {
            c <= 2.5 -> 0
            c <= 5.0 -> 1
            else -> 2
        }
        // 重力方向向下：肩背是近水平朝上的承托面，布料受重力离开体表 ⇒ 松一档；其余分区竖向面沿身向下。
        val shift = if (zone == SilhouettePosition.SHOULDER_BACK) 1 else 0
        return ClothDrapeTier.entries[(base + shift).coerceAtMost(ClothDrapeTier.entries.lastIndex)]
    }

    /** 贴合：干态基线（薄且不弹＝半贴）+ 湿增（+1/+2，松垂挺料封顶+1）。 */
    internal fun clingTierFor(profile: FabricProfile, wetFilm: Int, drape: ClothDrapeTier): ClothClingTier {
        val thinNonElastic = profile.thickness.value == ClothThickness.THIN &&
            profile.elasticity.value == ClothElasticity.NON_ELASTIC
        val dryBase = if (thinNonElastic) 1 else 0
        val wetBoost = when {
            wetFilm <= 0 -> 0
            wetFilm == 1 -> 1
            else -> 2
        }
        val capped = if (drape == ClothDrapeTier.LOOSE) minOf(wetBoost, 1) else wetBoost
        val idx = (dryBase + capped).coerceAtMost(ClothClingTier.entries.lastIndex)
        return ClothClingTier.entries[idx]
    }

    internal fun tensionTierFor(zone: SilhouettePosition, posture: SilhouettePosture): ClothTensionTier =
        TENSION.getValue(zone).getValue(posture)

    /** 透度：深色恒不透；浅/中按 C（≤1.5 透/半透、≤2.5 半透/不透、>2.5 不透）。 */
    internal fun sheerTierFor(c: Double, color: ColorDepth): ClothSheerTier {
        require(c.isFinite() && c > 0.0) { "C 须为正有限值：$c" }
        if (color == ColorDepth.DARK) return ClothSheerTier.OPAQUE
        val base = when {
            c <= 1.5 -> 2
            c <= 2.5 -> 1
            else -> 0
        }
        val adjusted = if (color == ColorDepth.MEDIUM) (base - 1).coerceAtLeast(0) else base
        return ClothSheerTier.entries[adjusted]
    }

    /** 判据③红线：透 + 深色 ⇒ 红（结构性拒绝，不是靠自觉）。 */
    internal fun validateSheer(tier: ClothSheerTier, color: ColorDepth) {
        require(!(tier == ClothSheerTier.SHEER && color == ColorDepth.DARK)) { "深色不得判透（薄不等于透）" }
    }

    private fun summaryOf(posture: SilhouettePosture, fabricName: String, zones: List<ZoneVisibility>): String {
        val tail = zones.joinToString("，") { "${it.zone.label}${it.tier.label}" }
        return "${posture.label}·$fabricName：$tail"
    }

    private fun refused(state: SilhouetteState, why: String): FabricVisibilityVerdict =
        FabricVisibilityVerdict.Refused(state, why)

    /** 拒绝语也守 ≤40 字（面料名外部输入，截到 16 字加省略号）。 */
    private fun refusedNoFabric(name: String): FabricVisibilityVerdict {
        val shown = if (name.length > 16) name.take(16) + "…" else name
        return refused(SilhouetteState.REFUSED_NO_FABRIC, "面料「$shown」无实测 C，拒绝判读")
    }
}

/** 687 接线：高度场 → 五分区四因素模型。总装（WorldModel/SimStep）待 1469 合入后另接。 */
object FabricVisibilityWire {
    val FIXTURE: HeightFieldSource get() = SilhouetteWire.FIXTURE

    fun grade(
        heightField: HeightFieldSource,
        fabricName: String,
        posture: SilhouettePosture,
        pressure: ExternalPressure = ExternalPressure.NONE,
        colorDepth: ColorDepth = ColorDepth.MEDIUM,
        wetFilm: Int = 0,
        beatsElapsed: Int = 0,
        thresholds: SilhouetteThresholds = SilhouetteThresholds.DEFAULT,
    ): FabricVisibilityVerdict = FabricVisibility.grade(
        heightField, fabricName, posture, pressure, colorDepth, wetFilm, beatsElapsed, thresholds,
    )
}
