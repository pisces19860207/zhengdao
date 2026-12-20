// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 冲突检测（只出三态结论，不判罚、不改状态）。
//
// 三条口径：
//   ① 跨场矛盾判定不另造——直接调 1346 `CrossSceneDetector.detect`，本层只把结果套成
//      PASS / CONFLICT / UNKNOWN 三态并补上「冲突对象＋两边证据」；缺输入 ⇒ UNKNOWN，不猜；
//   ② 推演同维冲突取 892 trace 的 SimConflict（可回放：sim:replay/beat=N），不重算推演；
//   ③ 候选与既有确定值对拍：同 subject+predicate 不同 value ⇒ CONFLICT（两边证据都要带上）。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.state.carryover.CarryoverLedger
import com.example.zhengdao.baopu.state.crossscene.CrossSceneDetector
import com.example.zhengdao.baopu.state.crossscene.SceneInput
import com.example.zhengdao.baopu.state.simulate.SimCodes
import com.example.zhengdao.baopu.state.simulate.SimConflict
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime

/** 冲突检测三态（闭集）：PASS＝有足够输入且无矛盾；CONFLICT＝有矛盾；UNKNOWN＝输入不够。 */
internal enum class ConflictVerdict(val cn: String) {
    PASS("通过"),
    CONFLICT("冲突"),
    UNKNOWN("未知"),
}

/** 一条冲突账：必须有冲突对象、两边说的是什么、两边各自的证据定位。 */
internal data class ConflictRecord(
    val id: String,
    val target: String,
    val code: String,
    val verdict: ConflictVerdict,
    val beforeText: String,
    val beforeEvidence: List<Evidence>,
    val nowText: String,
    val nowEvidence: List<Evidence>,
    val time: BItemp,
    val resolved: Boolean = false,
    val resolutionRef: String = "",
    val traceRef: String = "",
) {
    init {
        require(id.isNotBlank() && target.isNotBlank() && code.isNotBlank()) { "冲突账三键不得为空" }
        require(beforeEvidence.isNotEmpty() && nowEvidence.isNotEmpty()) { "CONFLICT 必须带两边证据" }
    }

    fun line(): String = "$target｜$beforeText ↔ $nowText｜$code"
}

/** 一次检测的结论：三态＋冲突明细＋一句为什么。 */
internal data class ConflictCheck(
    val verdict: ConflictVerdict,
    val conflicts: List<ConflictRecord> = emptyList(),
    val reason: String = "",
)

/** 冲突检测门（三态出口只有一个）。 */
internal object LoopConflictGate {

    /** 跨场矛盾：判定交给 1346；本层只读不写，缺余量或缺本场输入 ⇒ UNKNOWN。 */
    fun fromCrossScene(prev: CarryoverLedger?, scene: SceneInput, time: BItemp, sceneRef: String): ConflictCheck {
        if (prev == null) return ConflictCheck(ConflictVerdict.UNKNOWN, reason = "缺上一场余量（825 未入账）")
        if (scene.text.isBlank() && scene.marks.isEmpty()) {
            return ConflictCheck(ConflictVerdict.UNKNOWN, reason = "本场输入为空")
        }
        val raw = CrossSceneDetector.detect(prev, scene)
        if (raw.isEmpty()) return ConflictCheck(ConflictVerdict.PASS, reason = "1346 未报跨场矛盾")
        val out = raw.map { c ->
            ConflictRecord(
                id = "xs:" + c.code + ":" + c.item.name,
                target = c.item.label + "·" + c.kind.label,
                code = c.code,
                verdict = ConflictVerdict.CONFLICT,
                beforeText = c.before,
                beforeEvidence = listOf(Evidence("carryover", "ledger:carryover#" + c.item.name)),
                nowText = c.now + "（" + c.gap + "）",
                nowEvidence = listOf(Evidence("scene", "scene:$sceneRef#" + c.item.name)),
                time = time,
                traceRef = "1346:" + c.code,
            )
        }
        return ConflictCheck(ConflictVerdict.CONFLICT, out, "1346 报 ${out.size} 条跨场矛盾")
    }

    /** 推演同维冲突：直接读 892 trace 的 SimConflict（可回放），不重算推演。 */
    fun fromSimTrace(sim: WorldSimRuntime.SimReading?, time: BItemp): ConflictCheck {
        if (sim == null) return ConflictCheck(ConflictVerdict.UNKNOWN, reason = "本轮无推演 trace 读数")
        if (sim.conflicts.isNotEmpty()) {
            val out = sim.conflicts.map { conflictOf(it, time) }
            return ConflictCheck(ConflictVerdict.CONFLICT, out, "892 trace 报 ${out.size} 条同维冲突（${sim.code}）")
        }
        if (sim.code == SimCodes.OK) return ConflictCheck(ConflictVerdict.PASS, reason = "892 trace 无冲突（SIM-OK）")
        return ConflictCheck(ConflictVerdict.UNKNOWN, reason = "推演未走完（${sim.code}），无冲突可判")
    }

    /** 候选记录与既有状态对拍：同属性不同值 ⇒ CONFLICT；缺可比状态或既有为 UNKNOWN ⇒ UNKNOWN。 */
    fun againstExisting(candidate: LoopRecord, existing: List<LoopRecord>, time: BItemp): ConflictCheck {
        val same = existing.filter {
            it.subject == candidate.subject && it.predicate == candidate.predicate && it.id != candidate.id
        }
        if (same.isEmpty()) return ConflictCheck(ConflictVerdict.UNKNOWN, reason = "无既有状态可比")
        if (same.any { it.status == LoopStatus.UNKNOWN }) return ConflictCheck(ConflictVerdict.UNKNOWN, reason = "既有状态仍为 UNKNOWN")
        val clash = same.filter { it.status == LoopStatus.CONFIRMED && it.value != candidate.value }
        if (clash.isEmpty()) return ConflictCheck(ConflictVerdict.PASS, reason = "与既有状态一致")
        val out = clash.map { old -> conflictOf(candidate, old, time) }
        return ConflictCheck(ConflictVerdict.CONFLICT, out, "与既有确定值冲突 ${out.size} 条")
    }

    private fun conflictOf(c: SimConflict, time: BItemp): ConflictRecord {
        val base = "sim:trace/beat=" + c.beat + "/dim=" + c.dim.name
        return ConflictRecord(
            id = "sim:" + c.beat + ":" + c.dim.name + ":" + c.first + ":" + c.second,
            target = c.dim.label,
            code = "SIM-CONFLICT",
            verdict = ConflictVerdict.CONFLICT,
            beforeText = "先由 " + c.first + " 写 " + c.firstLevel,
            beforeEvidence = listOf(Evidence("sim", "$base/by=" + c.first)),
            nowText = "又由 " + c.second + " 写 " + c.secondLevel,
            nowEvidence = listOf(Evidence("sim", "$base/by=" + c.second)),
            time = time,
            traceRef = "sim:replay/beat=" + c.beat,
        )
    }

    private fun conflictOf(candidate: LoopRecord, old: LoopRecord, time: BItemp): ConflictRecord {
        val before = old.evidence.ifEmpty { listOf(Evidence("ledger", "ledger:" + LedgerFiles.RECORDS + "#" + old.id)) }
        val now = candidate.evidence.ifEmpty { listOf(Evidence("ledger", "ledger:" + LedgerFiles.RECORDS + "#" + candidate.id)) }
        return ConflictRecord(
            id = "fact:" + candidate.id + ":" + old.id,
            target = candidate.subject + "." + candidate.predicate,
            code = "FACT-CONFLICT",
            verdict = ConflictVerdict.CONFLICT,
            beforeText = old.value,
            beforeEvidence = before,
            nowText = candidate.value,
            nowEvidence = now,
            time = time,
            traceRef = "candidate:" + candidate.id,
        )
    }
}