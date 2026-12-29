// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十七批 · 推演引擎补一步：**阴茎状态推进**（只搬档，不算档）。
//
// 这一步为什么在：892 的六步里 ② 是 730 的温湿提睾（睾丸/提睾反射），**不是阴茎**；
// 810（硬度/分型/角度/廓形）、926（四类无性欲反射）、731（区级现值）、734（当下敏感档）、
// 1009（青筋四维＋形数三组）五件都已合，缺的只是"按时序叫它们"的这一格。于是本文件只做三件事：
//   ① **读**：把 810 的五行、926 的一次反射、731 的一个区级现值、734 的敏感档、1009 的一条青筋形数读成档；
//   ② **搬**：读出来的档原样交给调用方写账（[PenileRead.writes]），一个系数都不乘；
//   ③ **对账**：810 当前态的角度档与 730 的垂度/727 的压扁同格（形态·垂度）——两边都在时
//      由引擎探一次（[SimLedger.probe]），不同档就报冲突，**不静默取一**。
//
// 不是什么：
//   · **不是勃起计算器**：EHS、分型、角度、廓形全部来自 810 的类型，本文件不加减乘除；
//   · **不是敏感/青筋的第二套刻度**：敏感只读 734 的 `SensitivityGrade`，青筋只读 1009 的
//     `VeinClaim`（四维各 0–2、形数三组、驱动因），不拿青筋或受击字段冒充敏感；
//   · **不是 926 的判据口**：反射事件在它自己那一层判完才进来，这里只搬类别与频度；
//   · **不造受击后果**：727 的本体在 ④ 步，后果由 748 真源 [InjurySource] 给出；缺读数记明确 absent，不补档。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.erect.AnglePair
import com.example.zhengdao.baopu.state.injury.InjuryInput
import com.example.zhengdao.baopu.state.erect.CoronaState
import com.example.zhengdao.baopu.state.erect.ErectSheet
import com.example.zhengdao.baopu.state.erect.HardnessState
import com.example.zhengdao.baopu.state.erect.ReflexEvent
import com.example.zhengdao.baopu.state.erect.SheetRow
import com.example.zhengdao.baopu.state.erect.SizeState
import com.example.zhengdao.baopu.state.stimulus.SensitivityGrade
import com.example.zhengdao.baopu.state.vein.VeinClaim
import com.example.zhengdao.baopu.state.vein.VeinDimension
import com.example.zhengdao.baopu.state.zone.ZoneState

/** 这一拍阴茎处于哪一态。由调用方给，**不由引擎从硬度反推**（反推就是自造判定）。 */
internal enum class PenileState(val label: String) {
    FLACCID("疲软"),
    ERECT("勃起"),
}

/**
 * 阴茎状态这一拍的输入。五件都可缺——缺谁就记谁的 `absent(pending:<号>)`，不拿默认顶。
 *
 * [erect] 是 810 已产好的五行两态表（本步只读行，不改表）；
 * [reflex] 是 926 的一次反射事件（可空＝这一拍没有反射）；
 * [zone] 是 731 `getZoneState` 给的一个区级现值（本步取 `shape.radius` 作充血现值）；
 * [sensitivity] 是 734 的当下敏感档（只读，不从青筋/受击反推）；
 * [vein] 是 1009 的一条青筋形数断言（四维＋三组＋驱动，只读）；
 * [injury] 是 748 已判好的受击后果（1519 总装给源 [InjurySource.inputFrom] 生产；缺 ⇒ absent）。
 */
internal data class PenileTick(
    val state: PenileState,
    val erect: ErectSheet? = null,
    val reflex: ReflexEvent? = null,
    val zone: ZoneState? = null,
    val sensitivity: SensitivityGrade? = null,
    val vein: VeinClaim? = null,
    val injury: InjuryInput? = null,
)

/** 一条写：来自哪件（810/926/731）＋落到哪一维。trace 的"写"按来源分开记账。 */
internal data class PenileWrite(val part: String, val level: SimLevel)

/**
 * 读出来的这一拍：一行读数（trace 的"读"）＋要落的写 ＋ 用于对账的垂度探针 ＋ 附注。
 *
 * [hangClaim] **不落账**：它只是 810 当前态角度档，拿去和已写的"形态·垂度"探一次；
 * 没人写过这一维时它也不写——引擎不替 730 造垂度。
 */
internal data class PenileRead(
    val line: String,
    val writes: List<PenileWrite>,
    val hangClaim: SimLevel?,
    val note: String,
)

internal object SimPenile {

    /** 读一拍。顺序固定：810 → 926 → 731 → 734 → 1009 → 748 真源读数；同一输入逐字同输出。 */
    fun read(tick: PenileTick): PenileRead {
        val writes = ArrayList<PenileWrite>()
        val parts = ArrayList<String>()
        val notes = ArrayList<String>()
        val hang = erectOf(tick, writes, parts)
        reflexOf(tick.reflex, writes, parts, notes)
        zoneOf(tick.zone, writes, parts, notes)
        sensitivityOf(tick.sensitivity, writes, parts)
        veinOf(tick.vein, writes, parts, notes)
        parts.add(InjurySource.line(tick.injury))
        return PenileRead(
            line = parts.joinToString("｜"),
            writes = writes.toList(),
            hangClaim = hang,
            note = notes.joinToString("；"),
        )
    }

    /** 734 的当下敏感档：只认这一件；读不到就记缺，不拿青筋/受击字段冒充。 */
    private const val SENSITIVITY_TOKEN = "敏感=absent(pending:734)"

    // ── 810 ───────────────────────────────────────────────────────────

    /** 810 五行 → 五条写（硬度按当前态取列）＋ 一条垂度探针。 */
    private fun erectOf(tick: PenileTick, writes: MutableList<PenileWrite>, parts: MutableList<String>): SimLevel? {
        val sheet = tick.erect
        if (sheet == null) {
            parts.add("810=absent(pending:810)")
            return null
        }
        val hardness = sheet.row(SheetRow.HARDNESS) as HardnessState
        val size = sheet.row(SheetRow.SIZE) as SizeState
        val angle = sheet.row(SheetRow.ANGLE) as AnglePair
        val corona = sheet.row(SheetRow.CORONA) as CoronaState
        hardnessOf(tick.state, hardness, writes, parts)
        writes.add(PenileWrite("810", SimLevel(SimDim.PENILE_GROWTH_TYPE, size.type.level)))
        writes.add(PenileWrite("810", SimLevel(SimDim.PENILE_GROWTH_TIER, size.tier.level)))
        writes.add(PenileWrite("810", SimLevel(SimDim.PENILE_PROFILE, corona.profile.level)))
        parts.add("分型=" + size.type.label + "／增长=" + size.tier.label)
        parts.add("廓形=" + corona.profile.label)
        val column = if (tick.state == PenileState.ERECT) angle.erect else angle.flaccid
        writes.add(PenileWrite("810", SimLevel(SimDim.PENILE_ANGLE, column.level)))
        parts.add("角度=" + column.label + "（" + tick.state.label + "列）")
        return SimLevel(SimDim.SHAPE_EXTENT, column.level)
    }

    /** 硬度：勃起列取 810 的 EHS 1..4；疲软列取 810 的疲软档 0。缺档就记缺，不补 0。 */
    private fun hardnessOf(
        state: PenileState,
        hardness: HardnessState,
        writes: MutableList<PenileWrite>,
        parts: MutableList<String>,
    ) {
        if (state == PenileState.ERECT) {
            writes.add(PenileWrite("810", SimLevel(SimDim.PENILE_EHS, hardness.tier.ehs)))
            parts.add("EHS=" + hardness.tier.ehs + "（" + hardness.tier.label + "）")
            return
        }
        val flaccid = hardness.flaccidness
        if (flaccid == null) {
            parts.add("EHS=absent(810 疲软档未给)")
            return
        }
        writes.add(PenileWrite("810", SimLevel(SimDim.PENILE_EHS, flaccid.fullness)))
        parts.add("EHS=" + flaccid.fullness + "（" + flaccid.label + "）")
    }

    // ── 926 ───────────────────────────────────────────────────────────

    /**
     * 926：只认**无性欲**的反射。来源为性欲时不当反射记（926 E9：不淡化），
     * 但必须在读数里留一句——"没记"和"没发生"是两回事。
     */
    private fun reflexOf(
        event: ReflexEvent?,
        writes: MutableList<PenileWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
    ) {
        if (event == null) {
            parts.add("反射=本拍无")
            return
        }
        val source = event.source
        if (!source.isReflexive()) {
            parts.add("反射=不归本步（来源=" + source.label + "）")
            notes.add("926：来源是" + source.label + "，不当无性欲反射记（不淡化）")
            return
        }
        writes.add(PenileWrite("926", SimLevel(SimDim.PENILE_REFLEX, event.kind.level)))
        writes.add(PenileWrite("926", SimLevel(SimDim.PENILE_REFLEX_FREQ, event.frequency.level)))
        parts.add("反射=" + event.kind.label + "（频度=" + event.frequency.label + "，来源=" + source.label + "）")
    }

    // ── 731 ───────────────────────────────────────────────────────────

    /**
     * 731：区级现值。`shape.radius`（充血后半径档 0..3）是本步能拿到的唯一充血现值，
     * 按 731 自己的口径当 turgor 用，**不自造第二个充血档**；缺区或缺档就记缺。
     */
    private fun zoneOf(
        zone: ZoneState?,
        writes: MutableList<PenileWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
    ) {
        if (zone == null) {
            parts.add("turgor=absent(pending:731)")
            return
        }
        val radius = zone.shape.radius
        if (radius == null) {
            parts.add("turgor=absent(pending:731)")
            notes.add("731 的区 " + zone.zone.id + " 没有半径档，不补零")
            return
        }
        writes.add(PenileWrite("731", SimLevel(SimDim.PENILE_TURGOR, radius)))
        parts.add("turgor=" + radius + "（区=" + zone.zone.id + "）")
    }

    // ── 734 ───────────────────────────────────────────────────────────

    /** 734：当下敏感档（迟钝／偏低／常态／敏锐）。**只读**；读不到记缺，不拿青筋/受击冒充。 */
    private fun sensitivityOf(
        grade: SensitivityGrade?,
        writes: MutableList<PenileWrite>,
        parts: MutableList<String>,
    ) {
        if (grade == null) {
            parts.add(SENSITIVITY_TOKEN)
            return
        }
        writes.add(PenileWrite("734", SimLevel(SimDim.PENILE_SENS, grade.level)))
        parts.add("敏感=" + grade.label + "（←734）")
    }

    // ── 1009 ──────────────────────────────────────────────────────────

    /**
     * 1009：青筋四维（可见／触感硬／可推移／搏动，各 0–2）＋形数三组（干数与分支形态／显度／走向）。
     * 驱动因只进读数、不落维——它不是档，是这条断言的来路（1009 的 S2/S4）。
     */
    private fun veinOf(
        claim: VeinClaim?,
        writes: MutableList<PenileWrite>,
        parts: MutableList<String>,
        notes: MutableList<String>,
    ) {
        if (claim == null) {
            parts.add("青筋=absent(pending:1009)")
            return
        }
        val dims = VeinDimension.entries.map { it to claim.levelOf(it) }
        dims.forEach { (dim, level) -> writes.add(PenileWrite("1009", SimLevel(veinDimOf(dim), level))) }
        // 三组的档序就是枚举表序（单干/双干/多支网状）；这里只搬，不重排。
        writes.add(PenileWrite("1009", SimLevel(SimDim.VEIN_PATTERN, claim.pattern.ordinal)))
        writes.add(PenileWrite("1009", SimLevel(SimDim.VEIN_PROMINENCE, claim.prominence.level)))
        writes.add(PenileWrite("1009", SimLevel(SimDim.VEIN_COURSE, claim.course.level)))
        parts.add(
            "青筋=" + dims.joinToString("·") { (dim, level) -> dim.label + "=" + level + "（" + dim.word(level) + "）" } +
                "（←1009）",
        )
        parts.add("形数=" + claim.pattern.label + "/" + claim.prominence.label + "/" + claim.course.label + "（←1009）")
        parts.add("驱动=" + claim.driverLabels().ifBlank { "无" })
        if (claim.pulse > 0 && claim.pulseSource == null) {
            notes.add("1009：搏动非零但没给来源（S3 归 1009 判，这里只留痕）")
        }
    }

    /** 1009 的四维 → 本包的四个维格（一一对应，不换序、不合并）。 */
    private fun veinDimOf(dim: VeinDimension): SimDim = when (dim) {
        VeinDimension.VISIBLE -> SimDim.VEIN_VISIBLE
        VeinDimension.FIRM -> SimDim.VEIN_FIRM
        VeinDimension.MOBILE -> SimDim.VEIN_MOBILE
        VeinDimension.PULSE -> SimDim.VEIN_PULSE
    }
}