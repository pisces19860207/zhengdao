// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百四十二批 · 孔位约束：三态判定本体。
// 三参数都进通过条件：孔心高度进「够不够得着」，内径与壁厚一起进「有效通道够不够宽」。
// 989 的坑是「参数收了不用」——本单把壁厚写成判定式里的减项，删掉它结论就会变。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.containment.StanceTable
import com.example.zhengdao.baopu.state.geometry.GeometryNotes

/**
 * 有效内径档序 = 孔径档序 − 壁厚侵蚀。
 *
 * 壁厚真参与通过判定：薄壁侵蚀 0 档、中壁 1 档、厚壁 2 档。厚墙让通道变窄，
 * 与 989 的厚墙推导同源（杆在通道内倾斜，进出口在墙面上错开），这里只取档、不取量。
 */
internal fun effectiveDiameter(diameter: ApertureTier, wall: WallTier): Int =
    diameter.ordinal - wall.erosion

/** 三态判定与四档总表。纯函数：无 IO、无时钟、无落库。 */
internal object OpeningJudge {

    /**
     * 单档判定。缺任一参数 ⇒ ABSENT，只列缺参，绝不落 PASS/BLOCKED（R6）。
     */
    fun judge(params: OpeningParams, stance: Stance): OpeningVerdict {
        val height = params.centerHeight
        val diameter = params.innerDiameter
        val wall = params.wallThickness
        val scope = scopeNoteOf(stance)

        // 缺参 fail closed：不给结论，不拿默认档凑数。
        if (height == null || diameter == null || wall == null) {
            return OpeningVerdict(
                state = OpeningState.ABSENT,
                params = params,
                stance = stance,
                blockers = emptyList(),
                missing = params.missing,
                effectiveDiameter = null,
                note = GeometryNotes.NOT_MEASUREMENT,
                scopeCovered = scope.covered,
                scopeDropped = scope.dropped,
                scopeLimitedReason = scope.reason,
            )
        }

        // 三参数齐：三个都进通过条件。
        val eff = effectiveDiameter(diameter, wall)      // ← wallThickness 经 erosion 参与
        val demand = StanceTable.of(stance)              // ← 741 的宽度需求
        val reach = STANCE_REACH_HEIGHT.getValue(stance) // ← 741 的站位集合
        val blockers = ArrayList<BlockReason>()

        // 条件一：孔心高度 vs 这一档站位够得着的最高孔（centerHeight 参与）。
        if (height.ordinal > reach.ordinal) {
            blockers += BlockReason.HEIGHT_UNREACHABLE
        }

        // 条件二：有效内径 vs 这一档站位的宽度需求（innerDiameter 与 wallThickness 都参与）。
        if (eff < containmentOrdinal(demand.width)) {
            blockers += BlockReason.APERTURE_TOO_NARROW
        }

        val state = if (blockers.isEmpty()) OpeningState.PASS else OpeningState.BLOCKED
        return OpeningVerdict(
            state = state,
            params = params,
            stance = stance,
            blockers = blockers.distinct().sortedBy { it.ordinal },
            missing = emptyList(),
            effectiveDiameter = eff,
            note = GeometryNotes.NOT_MEASUREMENT,
            scopeCovered = scope.covered,
            scopeDropped = scope.dropped,
            scopeLimitedReason = scope.reason,
        )
    }

    /** 四档站位总表：同一组孔参数，四档结论逐档给出（R3）。 */
    fun survey(params: OpeningParams): List<OpeningVerdict> =
        StanceTable.stances().map { judge(params, it) }

    /** C7 判定结果：覆盖的站位／没判的站位／为什么没判。 */
    private class ScopeNote(val covered: List<String>, val dropped: List<String>, val reason: String)

    /**
     * C7 判定：一次判定只吃一档站位，站位全量是四档 ⇒ 覆盖域＝这一档，未判＝其余三档。
     *
     * 改前行为：单档判定在输出里跟「四档全判过」长得一模一样，属默默限缩；
     * 改后行为：每次判定都把「只判了哪一档、哪三档没判、为什么」落进结论，[OpeningGuard.line] 带出。
     * 四档全量走 [survey]——那是四份结论各标各的覆盖域，不是一份结论假装覆盖四档。
     */
    private fun scopeNoteOf(stance: Stance): ScopeNote {
        val dropped = StanceTable.stances().filter { it != stance }
        return ScopeNote(
            covered = listOf(stance.label),
            dropped = dropped.map { it.label },
            reason = "单档判定：只判了「${stance.label}」一档，未判${dropped.joinToString("、") { it.label }}" +
                "（C7 限缩显式标注；四档全量走 survey）",
        )
    }
}
