// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十七批（2026-12-14）· **续跑（resume）**：重启后把目标读回来，
// 只显示「做到第几步 / 下一步是什么」——**只提示，不动笔**。
//
// 这一层是**只读层**，三条纪律（派工单 §三 与 §边界）：
// 1. 只读盘：只调 [WritingGoalStore.read]（内部只 `isFile`＋读文本），
//    本文件里**没有任何写/删/改名调用**（[GoalResumeAudit] 在源级咬这一条）。
// 2. 只出字：产出的是给人看的一段提示，不产生正文、不改正文、不调写作工具。
// 3. 丢了就说丢了：盘上没有目标 ⇒ 「目标丢了」明说（不是「做到第 1 步」）——
//    假装有进度比没有进度更糟（夹具 F1 咬这一条）。
package com.example.zhengdao.baopu.goal

import com.example.zhengdao.baopu.goal.WritingGoalRules.Status
import java.io.File

internal object GoalResume {

    /** 续跑读数（一次读盘的全部结论；没有任何写口）。 */
    data class View(
        /** 盘上有没有目标。**false ⇒ 后面几个字段全是空值**，不许编一步出来。 */
        val found: Boolean,
        val sentence: String,
        val status: Status,
        /** 当前步（1 起；0 ＝ 还没开工）。 */
        val stepNo: Int,
        val totalSteps: Int,
        val currentText: String,
        val doneCount: Int,
        val nextText: String,
        /** 没有目标时的那句话（有目标时为空串）。 */
        val missing: String,
    ) {
        val statusCn: String get() = status.cn
    }

    /** 盘上没有目标时的那句（夹具 F1 认的就是这句话，不许换成「做到第 1 步」）。 */
    const val MISSING_TEXT: String = "目标丢了：产物/${WritingGoalRules.FILE_NAME} 不存在或读不回来（不编一份）"

    /** 续跑的落款（每个提示都带一句：这一层只提示、不改正文）。 */
    const val READ_ONLY_NOTE: String = "只提示，不改正文——要动笔请人来点头"

    /**
     * 重启后读回目标（**只读**；新进程/新实例都从盘上拿，不靠内存态）。
     *
     * @return 有目标 ⇒ 带步号与下一步；没有 ⇒ [View.found]=false ＋ [MISSING_TEXT]
     */
    fun readBack(workspace: File): View {
        val goal = WritingGoalStore.read(workspace)
            ?: return View(
                found = false,
                sentence = "",
                status = Status.ACTIVE,
                stepNo = 0,
                totalSteps = 0,
                currentText = "",
                doneCount = 0,
                nextText = "",
                missing = MISSING_TEXT,
            )
        return View(
            found = true,
            sentence = goal.sentence,
            status = goal.status,
            stepNo = goal.current,
            totalSteps = goal.total,
            currentText = goal.currentText,
            doneCount = goal.doneCount,
            nextText = goal.nextText(),
            missing = "",
        )
    }

    /**
     * 渲染成给人看的几行（纯字符串拼接：不读盘、不写盘）。
     *
     * 形状（逐字）：
     * `【目标续跑】<一句话目标>`
     * `做到第 2 步（共 5 步）：<当前步标题>；已完成 1 步`
     * `下一步：<下一步标题>（只提示，不改正文——要动笔请人来点头）`
     * `状态：进行中`
     */
    fun render(view: View): String {
        if (!view.found) return "【目标续跑】${view.missing}；${READ_ONLY_NOTE}"
        val where = if (view.stepNo <= 0 || view.totalSteps <= 0) {
            "还没开工（共 ${view.totalSteps} 步）"
        } else {
            "做到第 ${view.stepNo} 步（共 ${view.totalSteps} 步）：${view.currentText}；已完成 ${view.doneCount} 步"
        }
        val next = when {
            view.status == Status.ACHIEVED -> "下一步：没有了——目标已达成（${view.totalSteps} 步全做完）"
            view.nextText.isBlank() -> "下一步：账上没有下一步（把 steps 补上或改 current）"
            else -> "下一步：${view.nextText}（$READ_ONLY_NOTE）"
        }
        return "【目标续跑】${view.sentence}\n$where\n$next\n状态：${view.statusCn}"
    }

    /**
     * 一行读数（判据机与报告贴的就是它；字段顺序固定，改一个字都要同步报告）。
     */
    fun readout(view: View): String =
        "ZD1337|R3|found=${if (view.found) 1 else 0}|step=${view.stepNo}|total=${view.totalSteps}" +
            "|done=${view.doneCount}|next=${view.nextText}|status=${view.status.wire}" +
            "|missing=${if (view.missing.isEmpty()) "-" else view.missing}"
}