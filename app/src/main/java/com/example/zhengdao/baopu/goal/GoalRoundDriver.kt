// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十七批（2026-12-14）· **轮驱动（goal-round-driver）**：
// 一轮结束 ⇒ 对照「完成判据」判 **达成／未达成／阻塞** 三态。
//
// 为什么要有这一层（派工单 §病根）：
// 有目标账不等于有人对照。写完一章、进程一停，最怕的是「没做完也记成做完」——
// 所以三态判定放在这里，且只有一条换「达成」的路：**每一条判据都真的过了**。
// 没有判据、有人判判据没人点头、文件判据的路径不在 ⇒ 都不是达成。
//
// 判读顺序（硬序，写在 [judge] 里）：
// 1. 有 blocker（人写进账的、或本轮上游报的）⇒ **阻塞**（不是「未达成」：这不是判了不过，
//    是压根没法判——缺素材、等人确认、工具挂了）。
// 2. 没有判据 ⇒ **未达成**（「判不了」不许冒充「达成」）。
// 3. 有判据没过 ⇒ **未达成**（人判判据没点头也算没过）。
// 4. 判据全过 ⇒ **达成**。
package com.example.zhengdao.baopu.goal

import com.example.zhengdao.baopu.goal.WritingGoalRules.Criterion
import com.example.zhengdao.baopu.goal.WritingGoalRules.Goal
import com.example.zhengdao.baopu.goal.WritingGoalRules.Status
import com.example.zhengdao.core.RunLog
import java.io.File

internal object GoalRoundDriver {

    /** 一轮的结局（三态；中文是贴给人看的那个词）。 */
    enum class Verdict(val wire: String, val cn: String) {
        ACHIEVED("achieved", "达成"),
        MISSED("missed", "未达成"),
        BLOCKED("blocked", "阻塞"),
        ;

        /** 三态 ⇒ 目标账上的状态（同一把尺，处处只认这一处映射）。 */
        fun status(): Status = when (this) {
            ACHIEVED -> Status.ACHIEVED
            MISSED -> Status.MISSED
            BLOCKED -> Status.BLOCKED
        }
    }

    /**
     * 本轮带进来的事实。
     *
     * @param met 本轮**已确认兑现**的判据 id（人判判据由人点头后填这里）
     * @param blockers 本轮卡住的原因（缺素材/等人确认/工具失败……写一条就判阻塞）
     */
    data class Evidence(
        val met: Set<String> = emptySet(),
        val blockers: List<String> = emptyList(),
    )

    /** 单条判据的结局（[why] 是给人看的一句话，账上/报告里都贴它）。 */
    data class CriterionResult(val criterion: Criterion, val met: Boolean, val why: String)

    /**
     * 一次判读的结果。
     *
     * @param goal 判完之后的目标（状态已换成三态对应的那一格）
     */
    data class RoundResult(
        val verdict: Verdict,
        val reasons: List<String>,
        val results: List<CriterionResult>,
        val goal: Goal,
    )

    /**
     * 判三态（纯函数：文件在不在由 [exists] 注入，判据层自己不碰磁盘）。
     *
     * @param exists 工作区内相对路径在不在（生产传 `File(ws, path).isFile`，单测传假件）
     */
    fun judge(goal: Goal, evidence: Evidence, exists: (String) -> Boolean): RoundResult {
        val results = goal.criteria.map { c -> resultOf(c, evidence.met, exists) }
        val blockers = (goal.blockers + evidence.blockers).map { it.trim() }.filter { it.isNotEmpty() }

        // ① 阻塞：判不了就是判不了（先于「未达成」——它不是判了不过）
        if (blockers.isNotEmpty()) {
            val unmet = results.filter { !it.met }.map { "「${it.criterion.text}」${it.why}" }
            return RoundResult(Verdict.BLOCKED, blockers + unmet, results, goal.copy(status = Status.BLOCKED))
        }
        // ② 没有判据：判不了，不许冒充达成
        if (goal.criteria.isEmpty()) {
            return RoundResult(
                Verdict.MISSED,
                listOf("没有完成判据：判不了（不冒充达成）"),
                results,
                goal.copy(status = Status.MISSED),
            )
        }
        // ③ 有判据没过：未达成（人判没点头也在这里）
        val missed = results.filter { !it.met }
        if (missed.isNotEmpty()) {
            return RoundResult(
                Verdict.MISSED,
                missed.map { "「${it.criterion.text}」${it.why}" },
                results,
                goal.copy(status = Status.MISSED),
            )
        }
        // ④ 全过才是达成
        return RoundResult(Verdict.ACHIEVED, emptyList(), results, goal.copy(status = Status.ACHIEVED))
    }

    private fun resultOf(c: Criterion, met: Set<String>, exists: (String) -> Boolean): CriterionResult = when {
        !c.mechanical -> CriterionResult(
            c,
            c.id in met,
            if (c.id in met) "人判：已确认" else "人判：等人看（没点头不算过）",
        )
        exists(c.path) -> CriterionResult(c, true, "文件在：${c.path}")
        else -> CriterionResult(c, false, "文件不在：${c.path}")
    }

    /**
     * 一轮收工：读目标 ⇒ 判三态 ⇒ 把状态写回账（**只写目标账，不碰正文一个字**）。
     *
     * @return null ＝盘上没有目标（没有就不判、不写、不吵——不编一份出来）
     */
    fun endRound(workspace: File, evidence: Evidence, atText: String): RoundResult? {
        val goal = WritingGoalStore.read(workspace) ?: return null
        val result = judge(goal, evidence, { path -> File(workspace, path).isFile })
        val next = result.goal.copy(updated = atText)
        val wrote = WritingGoalStore.write(workspace, next)
        RunLog.log(
            "抱朴写作目标：本轮判 ${result.verdict.cn}（判据 ${result.results.count { it.met }}/" +
                "${result.results.size} 过；状态 ${next.status.cn}${if (wrote) "" else "；账没写成"}）",
        )
        return result.copy(goal = next)
    }

    /** 贴给人看的那一句（达成/未达成/阻塞各一句，不装）。 */
    fun noticeText(result: RoundResult): String = when (result.verdict) {
        Verdict.ACHIEVED -> "【写作目标】达成：${result.goal.sentence}（${result.results.size} 条判据全过）"
        Verdict.MISSED -> "【写作目标】未达成：${result.reasons.joinToString("；")}"
        Verdict.BLOCKED ->
            "【写作目标】阻塞：${result.reasons.joinToString("；")}——先解决卡点，别硬接着写"
    }
}