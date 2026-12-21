// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段A · 治理中心只读详情（零入口、零开关、只读账本）。
//
// 治理中心只露一行只读摘要：事件入账条数与最近入账、候选待审数与占比、未消解冲突、
// 错题/缺口两队列条数、上浮门槛状态。不写盘、不弹卡、不改任何状态。
package com.example.zhengdao.baopu.loop

import com.example.zhengdao.baopu.agent.RoyalDecisionLedger
import com.example.zhengdao.baopu.loop.evo.EvoGovernance
import com.example.zhengdao.baopu.loop.reflect.ReflectLedger
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 治理中心「智能闭环」只读块的文案来源（拼装在数据层，UI 只负责画）。 */
internal object LoopGovernance {

    private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun snapshot(wsRoot: File): String = runCatching { build(wsRoot) }
        .getOrElse { "读不出（" + it.javaClass.simpleName + "）" }

    private fun build(wsRoot: File): String {
        val ledger = LoopLedger(wsRoot)
        val queues = LoopQueues(wsRoot)
        val events = ledger.events()
        if (events.isEmpty()) return "尚无入账"
        val decisions = RoyalDecisionLedger.replay()
        val tally = LoopEscalation.tallyOf(ledger, decisions)
        val reasons = LoopEscalation.evaluate(tally, conflictMin = LoopEscalation.conflictMinOf(wsRoot))
        val ratioPct = if (tally.candidatesTotal <= 0) 0 else tally.candidatesUnknown * 100 / tally.candidatesTotal
        val lastMs = events.maxOf { it.time.transactionTimeMs }
        val clock = HHMM.format(Instant.ofEpochMilli(lastMs).atZone(ZoneId.systemDefault()))
        val gate = if (reasons.isEmpty()) "未触发" else reasons.joinToString("、") { it.cn }
        val proto = ledger.proto
        val refl = ReflectLedger(wsRoot).records().size
        val evo = runCatching { EvoGovernance.summary(wsRoot) }.getOrDefault("待批 0")
        return "事件 " + events.size + "（最近入账 " + clock + "：" + events.last().summary + "）" +
            "｜候选 " + tally.candidatesTotal + "（待审 " + tally.candidatesUnknown + " · " + ratioPct + "%）" +
            "｜未消解冲突 " + tally.unresolvedConflicts +
            " · 错题 " + queues.wrong().size + " · 缺口 " + queues.gap().size +
            "｜上浮门槛：" + gate +
            "｜世界账 实体" + proto.entities().size + "·事实" + proto.facts().size + "·证据" + proto.evidence().size +
            "｜回放 " + refl + "｜" + evo
    }
}