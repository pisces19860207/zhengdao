// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百四十二批 · 孔位约束：穿帮清单与可见范围。
// 穿帮清单每条都能判定「这一组参数＋这一档站位会不会露馅」，不是往报告里贴的句子。
// 可见范围只消费 860 的视锥与 861 的遮挡结论：不新造视锥、不算几何求交。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.containment.StanceTable
import com.example.zhengdao.baopu.state.view.FovTier
import com.example.zhengdao.baopu.state.view.Frustum
import com.example.zhengdao.baopu.state.view.OcclusionClaim
import com.example.zhengdao.baopu.state.view.Visibility

/** 穿帮代号：五条，各管一种露馅机制。 */
internal enum class TellCode(val label: String) {
    THIN_WALL_BREAKTHROUGH("薄壁穿出"),
    HIGH_HOLE_OVERREACH("高孔够不着"),
    NARROW_JAM("窄孔卡住"),
    THICK_TUNNEL("厚墙隧道"),
    LOW_HOLE_BEND("低孔弯腰"),
}

/** 一条穿帮规则：什么情况会露馅（可判）＋一句人话。 */
internal data class TellRule(
    val code: TellCode,
    val detail: String,
    val happens: (OpeningParams, Stance) -> Boolean,
)

/** 一条已命中的穿帮。 */
internal data class Tell(val code: TellCode, val detail: String) {
    fun line(): String = "${code.label}：$detail"
}

/** 可见范围档：站位 × 视锥 → 860 的可见三态 ＋ 861 送来的遮挡条数。 */
internal data class OpeningVisibility(
    val stance: Stance,
    val fov: FovTier,
    val band: Visibility,
    val blockedBy: Int,
) {
    fun line(): String = "${stance.label}|视锥${fov.label}|${band.label}|861挡${blockedBy}条"
}

/** 穿帮清单与可见范围的唯一居所。 */
internal object OpeningSheet {

    /** 穿帮清单：五条，每条给参数＋站位就能判真伪（R4）。 */
    val TELLS: List<TellRule> = listOf(
        TellRule(
            TellCode.THIN_WALL_BREAKTHROUGH,
            "薄壁小孔：杆稍一摆动就穿出墙面，从侧面看到墙外的杆体",
        ) { p, _ -> p.wallThickness == WallTier.THIN && p.innerDiameter == ApertureTier.SMALL },
        TellRule(
            TellCode.HIGH_HOLE_OVERREACH,
            "孔心高于这一档站位够得着的最高孔：要踮脚／攀爬，身体贴墙露馅",
        ) { p, s -> p.centerHeight != null && p.centerHeight.ordinal > STANCE_REACH_HEIGHT.getValue(s).ordinal },
        TellRule(
            TellCode.NARROW_JAM,
            "壁厚侵蚀后有效内径小于站位宽度需求：卡在孔口，肩／体露在墙外",
        ) { p, s ->
            p.innerDiameter != null && p.wallThickness != null &&
                effectiveDiameter(p.innerDiameter, p.wallThickness) < containmentOrdinal(StanceTable.of(s).width)
        },
        TellRule(
            TellCode.THICK_TUNNEL,
            "厚墙大孔成深隧道：斜视时看到杆体在墙内的一段，遮挡关系穿帮",
        ) { p, _ -> p.wallThickness == WallTier.THICK && p.innerDiameter == ApertureTier.LARGE },
        TellRule(
            TellCode.LOW_HOLE_BEND,
            "站姿够低孔必须深弯腰：镜头里看到背／臀，站姿本身不成立",
        ) { p, s -> p.centerHeight == CenterHeightTier.LOW && s == Stance.STAND_FRONT },
    )

    init {
        require(TELLS.size >= 3) { "穿帮清单至少三条，实得 ${TELLS.size}" }
        require(TELLS.map { it.code }.toSet() == TellCode.entries.toSet()) {
            "五个代号各一条，缺：${TellCode.entries - TELLS.map { it.code }.toSet()}"
        }
    }

    /** 命中哪些穿帮：每条独立判，不因别的条目命中而省略。 */
    fun tellsFor(params: OpeningParams, stance: Stance): List<Tell> =
        TELLS.filter { it.happens(params, stance) }.map { Tell(it.code, it.detail) }

    /**
     * 可见范围：哪一档站位、哪一档视锥下看得到孔。
     *
     * 横向偏差由站位推出，纵向偏差由孔心高度推出；两轴交给 860 的 [Frustum.visibility] 合成，
     * 本包不另算视锥、不另写三态。861 的遮挡结论只收不算：调用方只传与本孔相关的结论，
     * 这里数几条真的挡了，几何求交留给 861。缺参时纵向偏差取中档，仅供展示，不参与三态结论。
     */
    fun visibilityFor(
        params: OpeningParams,
        stance: Stance,
        fov: FovTier,
        claims: List<OcclusionClaim> = emptyList(),
    ): OpeningVisibility {
        val bearing = bearingStepsOf(stance)
        val vertical = verticalStepsOf(params.centerHeight)
        val band = Frustum(fov).visibility(bearing, vertical) // 860 唯一出口，不新造视锥
        return OpeningVisibility(stance, fov, band, claims.count { it.blocks })
    }

    /** 四档站位的可见范围总表。 */
    fun visibilityTable(
        params: OpeningParams,
        fov: FovTier,
        claims: List<OcclusionClaim> = emptyList(),
    ): List<OpeningVisibility> = StanceTable.stances().map { visibilityFor(params, it, fov, claims) }

    /** 站位相对孔的方位偏差（格数，不是角度）。 */
    private fun bearingStepsOf(stance: Stance): Int = when (stance) {
        Stance.STAND_FRONT -> 0
        Stance.SIDLE -> 1
        Stance.KNEEL -> 0
        Stance.PRONE -> 2
    }

    /** 孔心相对这一档站位视高的纵向偏差（格数，不是长度）。 */
    private fun verticalStepsOf(height: CenterHeightTier?): Int = when (height) {
        CenterHeightTier.HIGH -> 1
        CenterHeightTier.MID -> 0
        CenterHeightTier.LOW -> -1
        null -> 0
    }
}
