// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十六批 · 检测器（纯函数）：只读「上一场余量 ＋ 本场输入」，只出矛盾清单。
//
// 三条铁律：
//   ① 只报不改：本文件不碰磁盘、不碰卡、不改余量对象，返回值就是全部副作用；
//   ② 无余量不报：上一场缺记／已清／无清单的项一律跳过，不对没数据的情况猜；
//   ③ 三类典型各走一条判据：伤/痕凭空消失、体力/汗/清洁跳变、未完成动作被当没发生。
package com.example.zhengdao.baopu.state.crossscene

import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.carryover.ResidueItem
import com.example.zhengdao.baopu.state.carryover.Slot

internal object CrossSceneDetector {

    const val XS_INJURY_VANISH: String = "XS-INJURY-VANISH"
    const val XS_LEVEL_JUMP: String = "XS-LEVEL-JUMP"
    const val XS_UNFINISHED_DROPPED: String = "XS-UNFINISHED-DROPPED"

    /** 紧邻场里体力/汗/清洁最多许降 1 档；再大就是跳变。 */
    const val MAX_LEVEL_DROP: Int = 1

    /** 输入只有「上一场余量＋本场」；返回按清单顺序排列的矛盾清单。 */
    fun detect(prev: CarryoverLedger?, scene: SceneInput): List<Conflict> {
        if (prev == null) return emptyList()
        val signals = CrossSceneScanner.scan(scene)
        if (signals.isEmpty()) return emptyList()
        val out = mutableListOf<Conflict>()
        ResidueItem.ordered().forEach { item ->
            val before = prev.slot(item)
            val signal = signals[item]
            if (before is Slot.Present && signal != null) {
                conflictOf(item, before.value, signal)?.let { out += it }
            }
        }
        return out
    }

    /** 汇总成一行一行；没有矛盾返回「无」的单行。 */
    fun lines(conflicts: List<Conflict>): String =
        if (conflicts.isEmpty()) "跨场矛盾：无" else conflicts.joinToString("\n") { it.line() }

    private fun conflictOf(item: ResidueItem, before: String, signal: SceneSignal): Conflict? = when (item) {
        ResidueItem.INJURY -> injuryConflict(before, signal)
        ResidueItem.STAMINA, ResidueItem.SWEAT, ResidueItem.CLEANLINESS -> levelConflict(item, before, signal)
        ResidueItem.UNFINISHED -> unfinishedConflict(before, signal)
        else -> null
    }

    private fun injuryConflict(before: String, signal: SceneSignal): Conflict? {
        if (signal !is SceneSignal.Gone) return null
        return Conflict(
            item = ResidueItem.INJURY,
            kind = ConflictClass.INJURY_VANISH,
            before = before,
            now = signal.text,
            gap = "有→无（整项消失：上一场余量还在，本场写成不见）",
            code = XS_INJURY_VANISH,
        )
    }

    private fun levelConflict(item: ResidueItem, before: String, signal: SceneSignal): Conflict? {
        if (signal !is SceneSignal.Seen) return null
        val prevLevel = CrossSceneScanner.levelOf(item, before) ?: return null
        val nowLevel = signal.level ?: return null
        val drop = prevLevel - nowLevel
        if (drop <= MAX_LEVEL_DROP) return null
        return Conflict(
            item = item,
            kind = ConflictClass.LEVEL_JUMP,
            before = before,
            now = signal.text,
            gap = item.label + " 负荷 " + prevLevel + "→" + nowLevel + "，差 " + drop +
                " 档（紧邻场最多许 " + MAX_LEVEL_DROP + " 档）",
            code = XS_LEVEL_JUMP,
        )
    }

    private fun unfinishedConflict(before: String, signal: SceneSignal): Conflict? {
        val now = when (signal) {
            is SceneSignal.Dropped -> signal.text
            is SceneSignal.Gone -> signal.text
            else -> return null
        }
        return Conflict(
            item = ResidueItem.UNFINISHED,
            kind = ConflictClass.UNFINISHED_DROPPED,
            before = before,
            now = now,
            gap = "挂着未了结→本场当作已了结（未写完成/放弃依据）",
            code = XS_UNFINISHED_DROPPED,
        )
    }
}