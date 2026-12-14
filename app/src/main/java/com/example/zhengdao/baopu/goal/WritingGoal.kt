// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十七批（2026-12-14）· **目标对象（goal）**：写作任务钉一本「做到哪一步」的账。
//
// 治的病（派工单 §病根）：DSH 有 goal ＋ goal-round-driver（目标断了能自己续跑）；
// 我们只有人手写的派工账本 ⇒ 写完一章断了，没人知道「这个目标做到哪、下一步是什么」。
//
// 三件分工：
// 1. **目标对象**（本文件）：一句话目标 ＋ 完成判据 ＋ 当前步 ＋ 已完成步[] ＋ 状态，
//    落盘成 `<工作区>/产物/.writing-goal.json`——**人可读可改**（一行一个字段，
//    改文字不用懂代码）。点号开头 ⇒ 不计入「产物 N 件」（512/322 同口径）。
// 2. **轮驱动**（GoalRoundDriver）：一轮结束对照判据判三态（达成／未达成／阻塞）。
// 3. **续跑**（GoalResume）：重启后读回目标，只显示「做到第几步 / 下一步」，**不写正文**。
//
// 两条边界（派工单 §边界）：
// - **不碰人的派工账**：那份账（行首状态人手写的那本）是「人的账」，本文件是「目标的账」，
//   两本账各管各的；本层不认识那份账的路径，也不改它一个字（源级不相交，见 R5 用例）。
// - **不自动续写**：本层只产出提示文本；正文由人点头后由既有的写作工具去写。
package com.example.zhengdao.baopu.goal

import com.example.zhengdao.baopu.MemoryLayout
import com.example.zhengdao.core.RunLog
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * 写作目标的判据层（纯函数：零 Android、零 IO、零时钟——时刻一律由调用方传字符串）。
 *
 * 房型照 `GoalRules`（482）/`PlanPledgeRules`（312）：判定与落盘分家，JVM 直测。
 */
internal object WritingGoalRules {

    /** 稳定键：点号开头 ⇒ 不计入「产物 N 件」（512 口径）。改这个名字等于换一个文件。 */
    const val FILE_NAME: String = ".writing-goal.json"

    /** 账的格式号（人改坏了能认出来是哪一版）。 */
    const val FORMAT: String = "writing-goal/v1"

    /** 目标句字数上限（卡面/提示一行放得下）。 */
    const val MAX_SENTENCE: Int = 160

    /** 单条判据/步骤一句话的字数上限。 */
    const val MAX_TEXT: Int = 80

    /** 步骤数与判据数的上限（多了提示念不完，也管不过来）。 */
    const val MAX_STEPS: Int = 200
    const val MAX_CRITERIA: Int = 12

    /** 目标的四态（「已达成」只由判据全兑现换来，见 [GoalRoundDriver.judge]）。 */
    enum class Status(val wire: String, val cn: String) {
        ACTIVE("active", "进行中"),
        ACHIEVED("achieved", "已达成"),
        MISSED("missed", "未达成"),
        BLOCKED("blocked", "阻塞"),
        ;

        companion object {
            fun ofWire(raw: String): Status? =
                entries.firstOrNull { it.wire == raw.trim().lowercase() }
        }
    }

    /** 判据的种类：能机械验 vs 只能人来判（后者没点头就**不算过**，不许冒充达成）。 */
    enum class CriterionKind(val wire: String) {
        FILE("file"),
        HUMAN("human"),
        ;

        companion object {
            fun ofWire(raw: String): CriterionKind? =
                entries.firstOrNull { it.wire == raw.trim().lowercase() }
        }
    }

    /**
     * 一条完成判据。
     *
     * @param id 稳定短号（`c1`…；轮驱动按它认「这条过没过」）
     * @param text 一句话说清「满足什么算达成」
     * @param kind FILE＝轮末机器去查 [path] 在不在；HUMAN＝只能人来判
     * @param path 工作区内的相对路径（`kind=file` 必填；不许写绝对路径）
     */
    data class Criterion(
        val id: String,
        val text: String,
        val kind: CriterionKind,
        val path: String = "",
    ) {
        /** 机械可验：文件类且给了路径。 */
        val mechanical: Boolean get() = kind == CriterionKind.FILE && path.isNotBlank()
    }

    /**
     * 目标本体（`.writing-goal.json` 的内容）。
     *
     * @param current 当前步（1 起）：**已经走到/停在第几步**（写完第 1 章、停在第 1 步）；
     *   0 ＝ 还没开工。它与 [done] 不矛盾：`done` 是明细，`current` 是「做到哪」的那一句话。
     * @param done 已完成的步号（1 起，乱序也认）
     * @param blockers 卡住的原因（人/上游写的；非空 ⇒ 本轮判「阻塞」，不判「未达成」）
     */
    data class Goal(
        val sentence: String,
        val criteria: List<Criterion>,
        val steps: List<String>,
        val current: Int,
        val done: List<Int>,
        val blockers: List<String>,
        val status: Status,
        val updated: String,
    ) {
        val total: Int get() = steps.size

        /** 当前步的标题（越界 ⇒ 空串，不编一步出来）。 */
        val currentText: String get() = steps.getOrNull(current - 1).orEmpty()

        /** 已完成的步数（只数落在 1..total 里的号）。 */
        val doneCount: Int get() = done.count { it in 1..total }

        /**
         * 下一步是哪一步（1 起；null ＝ 没有下一步：已达成或没有步骤）。
         *
         * 口径：当前步之后第一个没完成的步；后面没有就从头找（回填漏记的步）。
         */
        fun nextStepNo(): Int? {
            if (status == Status.ACHIEVED || total <= 0) return null
            ((current + 1)..total).firstOrNull { it !in done }?.let { return it }
            return (1..total).firstOrNull { it !in done }
        }

        /** 下一步的标题（没有 ⇒ 空串）。 */
        fun nextText(): String = nextStepNo()?.let { steps[it - 1] }.orEmpty()
    }

    // ── 落盘形 ────────────────────────────────────────────────────────────

    /**
     * 写成**人可读可改**的一段文本。
     *
     * 为什么手拼字符串而不用 `JSONObject.toString()`：键序与缩进要**固定**（读回逐字可比），
     * 还要塞一行中文「手改说明」——人打开文件就知道哪几个字段能改、能填什么值。
     */
    fun encode(goal: Goal): String = buildString {
        append("{\n")
        append("  \"format\": ").append(JSONObject.quote(FORMAT)).append(",\n")
        append("  \"读法\": ").append(
            JSONObject.quote(
                "这个文件可以直接改：sentence 一句话目标；steps 计划步骤（顺序即步号）；" +
                    "current 当前步（1 起）；done 已完成步号；blockers 卡住的原因（写一条就判阻塞）；" +
                    "criteria 完成判据（kind=file 要 path，kind=human 要人判）；" +
                    "status 只认 active/achieved/missed/blocked。",
            ),
        ).append(",\n")
        append("  \"sentence\": ").append(JSONObject.quote(goal.sentence)).append(",\n")
        append("  \"status\": ").append(JSONObject.quote(goal.status.wire)).append(",\n")
        append("  \"current\": ").append(goal.current).append(",\n")
        append("  \"done\": ").append(goal.done.distinct().sorted().joinToString(",", "[", "]")).append(",\n")
        append("  \"updated\": ").append(JSONObject.quote(goal.updated)).append(",\n")
        append("  \"steps\": [")
        if (goal.steps.isEmpty()) {
            append("],\n")
        } else {
            append("\n")
            goal.steps.forEachIndexed { i, s ->
                append("    ").append(JSONObject.quote(s))
                append(if (i == goal.steps.lastIndex) "\n" else ",\n")
            }
            append("  ],\n")
        }
        append("  \"blockers\": ").append(arrayText(goal.blockers)).append(",\n")
        append("  \"criteria\": [")
        if (goal.criteria.isEmpty()) {
            append("]\n")
        } else {
            append("\n")
            goal.criteria.forEachIndexed { i, c ->
                append("    {")
                append("\"id\": ").append(JSONObject.quote(c.id)).append(", ")
                append("\"text\": ").append(JSONObject.quote(c.text)).append(", ")
                append("\"kind\": ").append(JSONObject.quote(c.kind.wire)).append(", ")
                append("\"path\": ").append(JSONObject.quote(c.path))
                append("}")
                append(if (i == goal.criteria.lastIndex) "\n" else ",\n")
            }
            append("  ]\n")
        }
        append("}\n")
    }

    private fun arrayText(items: List<String>): String {
        if (items.isEmpty()) return "[]"
        return items.joinToString(",\n    ", "[\n    ", "\n  ]") { JSONObject.quote(it) }
    }

    /**
     * 读回（坏文件/坏字段 ⇒ null，宁缺勿崩——账读不回来当没目标，不编一份）。
     *
     * 人改出来的小毛病能容就容：缺 `status` 当进行中、缺 `current` 当 1、缺 `done` 当空表；
     * 但**目标句空**或**步骤空**就不算一份目标（没有步骤就说不清「下一步是什么」）。
     */
    fun decode(text: String): Goal? {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val sentence = o.optString("sentence").trim()
        if (sentence.isEmpty()) return null
        val steps = stringsOf(o.optJSONArray("steps")).map { it.take(MAX_TEXT) }.take(MAX_STEPS)
        if (steps.isEmpty()) return null
        val criteria = criteriaOf(o.optJSONArray("criteria"))
        val current = o.optInt("current", 1).let { if (it < 0) 0 else if (it > steps.size) steps.size else it }
        val done = intsOf(o.optJSONArray("done")).filter { it in 1..steps.size }.distinct().sorted()
        return Goal(
            sentence = sentence.take(MAX_SENTENCE),
            criteria = criteria,
            steps = steps,
            current = current,
            done = done,
            blockers = stringsOf(o.optJSONArray("blockers")).map { it.take(MAX_TEXT) },
            status = Status.ofWire(o.optString("status")) ?: Status.ACTIVE,
            updated = o.optString("updated").trim(),
        )
    }

    private fun criteriaOf(arr: JSONArray?): List<Criterion> {
        if (arr == null) return emptyList()
        val out = mutableListOf<Criterion>()
        for (i in 0 until minOf(arr.length(), MAX_CRITERIA)) {
            val o = arr.optJSONObject(i) ?: continue
            val text = o.optString("text").trim()
            if (text.isEmpty()) continue
            out += Criterion(
                id = o.optString("id").trim().ifEmpty { "c${i + 1}" },
                text = text.take(MAX_TEXT),
                kind = CriterionKind.ofWire(o.optString("kind")) ?: CriterionKind.HUMAN,
                path = o.optString("path").trim(),
            )
        }
        return out
    }

    private fun stringsOf(arr: JSONArray?): List<String> =
        if (arr == null) emptyList()
        else (0 until arr.length()).mapNotNull { arr.optString(it).trim().ifEmpty { null } }

    private fun intsOf(arr: JSONArray?): List<Int> =
        if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optInt(it, -1).takeIf { v -> v > 0 } }

    // ── 记一步（「已完成步[]」的唯一写口）─────────────────────────────────

    /**
     * 把第 [stepNo] 步记为已完成，并把「做到哪」推到这一步。
     *
     * 幂等：已经记过的步再记一次，账不动（不让「已完成 3 步」变成 6 步）。
     */
    fun markStep(goal: Goal, stepNo: Int, atText: String): Goal {
        if (stepNo !in 1..goal.total) return goal
        val done = (goal.done + stepNo).distinct().sorted()
        val current = if (stepNo > goal.current) stepNo else goal.current
        return goal.copy(done = done, current = current, updated = atText)
    }
}

/**
 * 目标的落盘口（全仓唯一碰 `.writing-goal.json` 的地方；判据层不认识磁盘）。
 *
 * 写盘先写同目录 `.tmp` 再改名（同 `GoalStore`／`BoardStore` 房型）：
 * 半份目标比没有目标更糟——下一轮会把半截当全文读。
 */
internal object WritingGoalStore {

    /** 落点：`<工作区>/产物/.writing-goal.json`。 */
    fun fileOf(wsRoot: File): File = File(MemoryLayout.productsDir(wsRoot), WritingGoalRules.FILE_NAME)

    /** 读（没有/读不出 ⇒ null：没目标就是没目标，不编一份）。 */
    fun read(wsRoot: File): WritingGoalRules.Goal? {
        val f = fileOf(wsRoot)
        if (!f.isFile) return null
        val text = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return WritingGoalRules.decode(text)
    }

    /** 整篇替换（写成 ⇒ true；盘上一个字节没动 ⇒ false）。 */
    fun write(wsRoot: File, goal: WritingGoalRules.Goal): Boolean = runCatching {
        val f = fileOf(wsRoot)
        val dir = f.parentFile ?: return@runCatching false
        if (!dir.isDirectory && !dir.mkdirs()) return@runCatching false
        if (f.exists() && !f.isFile) return@runCatching false
        val tmp = File(dir, "${WritingGoalRules.FILE_NAME}.tmp")
        tmp.writeText(WritingGoalRules.encode(goal), Charsets.UTF_8)
        if (f.exists() && !f.delete()) return@runCatching false
        val ok = tmp.renameTo(f)
        if (!ok) RunLog.log("写作目标账改名失败（盘上仍是旧内容）")
        ok
    }.getOrElse {
        RunLog.log("写作目标账写失败：${it.javaClass.simpleName}")
        false
    }
}