// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 判据纯函数（吃观测数据，不读盘、不写盘）。
// 每条判据都返回「过／须核／红」的 findings，负例在测试里喂坏数据必红。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.state.cardloop.FieldRoute
import com.example.zhengdao.baopu.state.cardloop.SheetConsumerTable
import com.example.zhengdao.baopu.state.cardsetup.SetupStep

/** 三态判定（ Severity 取最严，这里只有过/红两态够用）。 */
internal enum class SetupVerdict(val cn: String) { PASS("过"), RED("红") }

internal data class SetupFinding(val code: String, val verdict: SetupVerdict, val why: String) {
    fun line(): String = "[${verdict.cn}] $code：$why"
}

internal object CardSetupChecks {

    const val CODE_STEPS = "R1-STEPS"
    const val CODE_CONFIRM = "R2-CONFIRM"
    const val CODE_SAME = "R3-SAME"
    const val CODE_NO_EFFECT = "R4-NO-EFFECT"
    const val CODE_WRITE_PORT = "R5-WRITE-PORT"
    const val CODE_ZONE_NAMED = "R6-ZONE-NAMED"
    const val CODE_VAGUE_ONLY = "R6-VAGUE-ONLY"

    // 1320 · 第 8 步卡值摘要的五条判据
    const val CODE_VALUE_ROWS = "R1-VALUE-ROWS"
    const val CODE_SAME_VALUES = "R2-SAME-VALUES"
    const val CODE_DASH = "R3-DASH"
    const val CODE_DISK = "R5-FROM-DISK"

    /** 「缺值拿话术糊过去」的禁用词：F3 喂「正常」必红。 */
    private val BANNED_FILL: List<String> = listOf("正常", "默认", "良好")

    /** R1：八步齐全、id 唯一、顺序固定。 */
    fun r1Steps(steps: List<SetupStep>): List<SetupFinding> = buildList {
        val ids = steps.map { it.id }
        if (steps.toSet().size != steps.size) add(SetupFinding(CODE_STEPS, SetupVerdict.RED, "八步 id 重复"))
        if (steps != SetupStep.ALL) {
            add(SetupFinding(CODE_STEPS, SetupVerdict.RED, "八步须齐且顺序固定，实为 $ids"))
        }
        if (isEmpty()) add(SetupFinding(CODE_STEPS, SetupVerdict.PASS, "八步齐：$ids"))
    }

    /**
     * R2：保存前必须有用户确认。喂 grant=NONE ⇒ 红；喂 CONFIRMED ⇒ 过。
     * 这条是 F1 的机器形态：无确认直接保存必须红。
     */
    fun r2Confirm(grant: Grant): List<SetupFinding> = listOf(
        if (grant == Grant.CONFIRMED) {
            SetupFinding(CODE_CONFIRM, SetupVerdict.PASS, "保存前有用户确认（USER_CONFIRMED）")
        } else {
            SetupFinding(CODE_CONFIRM, SetupVerdict.RED, "未获用户确认就保存——AI 对卡零写权，F1 必须红")
        },
    )

    /** R3：重开两次读数逐字相同；不同就点出第一处差异。 */
    fun r3Same(first: String, second: String): List<SetupFinding> {
        if (first == second) {
            return listOf(SetupFinding(CODE_SAME, SetupVerdict.PASS, "两次重开快照逐字相同（${first.length} 字）"))
        }
        val at = first.indices.firstOrNull { it < second.length && first[it] != second[it] } ?: minOf(first.length, second.length)
        return listOf(
            SetupFinding(
                CODE_SAME, SetupVerdict.RED,
                "重开后卡变了，第一处差异 @$at：…${first.drop(at).take(24)}… ≠ …${second.drop(at).take(24)}…",
            ),
        )
    }

    /**
     * R4：无读者字段必须显式标「暂不生效」。喂该项 effective=false 却标成生效 ⇒ 红（F2）。
     * effective=true 的项不许乱标「暂不生效」（反向也咬）。
     */
    fun r4NoEffect(items: List<EditItem>, markedNoEffect: Set<String>): List<SetupFinding> = buildList {
        items.forEach { item ->
            val shouldMark = !item.effective
            val marked = item.fieldId in markedNoEffect
            when {
                shouldMark && !marked -> add(
                    SetupFinding(CODE_NO_EFFECT, SetupVerdict.RED, "字段 ${item.fieldId}（${item.cn}）没人读，UI 却没标「暂不生效」"),
                )
                !shouldMark && marked -> add(
                    SetupFinding(CODE_NO_EFFECT, SetupVerdict.RED, "字段 ${item.fieldId}（${item.cn}）有人读，UI 却标了「暂不生效」"),
                )
            }
        }
        if (isEmpty()) add(SetupFinding(CODE_NO_EFFECT, SetupVerdict.PASS, "${items.size} 项生效标记与字段路由一致"))
    }

    /**
     * R6：state=null 的说明必须点名缺失区中文名（不得只说「数据不完整」）。
     * [line] 是 NullStateExplain.line()；[missingCn] 是应被点名的中文名。
     */
    fun r6ZoneNamed(line: String, missingCn: List<String>): List<SetupFinding> = buildList {
        if (missingCn.isEmpty()) {
            add(SetupFinding(CODE_ZONE_NAMED, SetupVerdict.RED, "缺区集合不能为空——否则本判据恒真，须喂真缺区"))
        }
        val unnamed = missingCn.filterNot { it in line }
        if (unnamed.isNotEmpty()) {
            add(SetupFinding(CODE_ZONE_NAMED, SetupVerdict.RED, "缺失区没点名中文名：$unnamed"))
        }
        if (!line.contains("660")) add(SetupFinding(CODE_ZONE_NAMED, SetupVerdict.RED, "没说清「卡＝设定，身子＝660」两道门"))
        if (!line.contains("下一步")) add(SetupFinding(CODE_ZONE_NAMED, SetupVerdict.RED, "没给下一步"))
        if (isEmpty()) add(SetupFinding(CODE_ZONE_NAMED, SetupVerdict.PASS, "缺区点名齐：${missingCn.joinToString("/")}"))
    }

    /**
     * F4：只说「数据不完整」而没点名任何区 ⇒ 红（负例自检）。
     * 与 r6ZoneNamed 反向：这里专门咬含糊话术。
     */
    fun r6VagueOnly(hasZoneName: Boolean, line: String): List<SetupFinding> = listOf(
        if (line.contains(ZoneDeficiency.VAGUE) && !hasZoneName) {
            SetupFinding(CODE_VAGUE_ONLY, SetupVerdict.RED, "只说「数据不完整」不点名 zoneId——F4 必须红")
        } else {
            SetupFinding(CODE_VAGUE_ONLY, SetupVerdict.PASS, "没有含糊话术单独出现")
        },
    )

    /** R5：写卡口唯一——传给本判据的「写卡调用点文件名」必须恰好一个且是 CardSheetSave。 */
    fun r5WritePort(writeCallFiles: Collection<String>): List<SetupFinding> =
        if (writeCallFiles.size == 1 && writeCallFiles.single().endsWith("CardSheetSave.kt")) {
            listOf(SetupFinding(CODE_WRITE_PORT, SetupVerdict.PASS, "写卡调用点唯一：${writeCallFiles.single()}"))
        } else {
            listOf(SetupFinding(CODE_WRITE_PORT, SetupVerdict.RED, "写卡口不唯一（另开写卡代码 F3）：$writeCallFiles"))
        }

    // ── 1320 · 第 8 步卡值摘要（F1/F2/F3 各一条红臂）────────────────────

    /**
     * R1：摘要至少 5 项卡值。F1 的机器形态——只给一句提示（0 行值）⇒ 红。
     * 判的是**行**不是字数：一句「重开一致」写得再长也补不上用户看不见的值。
     */
    fun r1ValueRows(summary: CardValueSummary): List<SetupFinding> =
        if (summary.rows.size >= 5) {
            listOf(
                SetupFinding(
                    CODE_VALUE_ROWS, SetupVerdict.PASS,
                    "卡值摘要 ${summary.rows.size} 项：${summary.rows.joinToString("／") { it.cn }}",
                ),
            )
        } else {
            listOf(
                SetupFinding(
                    CODE_VALUE_ROWS, SetupVerdict.RED,
                    "卡值只有 ${summary.rows.size} 项（<5）——只给一句提示，用户无法自证存了什么（F1 必须红）",
                ),
            )
        }

    /**
     * R2：重开后同值——两次读回的卡值逐项相同（rev／seed 在 frozen 里，一起比）。
     * 不同就点出第一处不同的行，不静默。
     */
    fun r2SameValues(first: CardValueSummary, second: CardValueSummary): List<SetupFinding> {
        val sameRows = first.rows == second.rows
        val sameFrozen = first.frozen == second.frozen
        if (sameRows && sameFrozen) {
            return listOf(
                SetupFinding(
                    CODE_SAME_VALUES, SetupVerdict.PASS,
                    "两次读回卡值逐项相同（${first.rows.size} 项＋卡头 ${first.frozen.size} 项）",
                ),
            )
        }
        val diff = if (!sameRows) {
            first.rows.zip(second.rows)
                .firstOrNull { (a, b) -> a != b }
                ?.let { (a, b) -> "${a.line()} ≠ ${b.line()}" } ?: "行数不同"
        } else {
            first.frozen.zip(second.frozen)
                .firstOrNull { (a, b) -> a != b }
                ?.let { (a, b) -> "${a.line()} ≠ ${b.line()}" } ?: "卡头行数不同"
        }
        return listOf(SetupFinding(CODE_SAME_VALUES, SetupVerdict.RED, "重开后卡值变了：$diff"))
    }

    /**
     * R3：缺值必须是 [VALUE_MISSING]（—）；空串或「正常／默认／良好」这类话术 ⇒ 红（F3）。
     */
    fun r3DashMissing(summary: CardValueSummary): List<SetupFinding> {
        val bad = (summary.rows + summary.frozen).filter { row ->
            row.value.isBlank() || BANNED_FILL.any { it in row.value }
        }
        if (bad.isEmpty()) {
            return listOf(SetupFinding(CODE_DASH, SetupVerdict.PASS, "缺值一律写 ${VALUE_MISSING}，无「正常／默认」话术"))
        }
        return bad.map {
            SetupFinding(CODE_DASH, SetupVerdict.RED, "「${it.cn}」缺值写成了「${it.value}」——必须写 ${VALUE_MISSING}（F3 必须红）")
        }
    }

    /**
     * R4：无读者格必须标「暂不生效」。摘要行的 effective 由字段路由现取，
     * 这里反核一遍：与路由不一致即红（把 activity 当生效＝F2 的同类）。
     */
    fun r4SummaryNoEffect(summary: CardValueSummary): List<SetupFinding> {
        val wrong = summary.rows.filter { row ->
            val id = row.fieldId ?: return@filter false
            val read = SheetConsumerTable.cell(id).route == FieldRoute.READ
            row.effective != read
        }
        if (wrong.isEmpty()) {
            val marked = summary.rows.filter { it.effective == false }.map { it.cn }
            return listOf(
                SetupFinding(
                    CODE_NO_EFFECT, SetupVerdict.PASS,
                    "生效标记与字段路由一致；标「$VALUE_NO_EFFECT」的是：${marked.joinToString("／").ifEmpty { "（无）" }}",
                ),
            )
        }
        return wrong.map {
            SetupFinding(CODE_NO_EFFECT, SetupVerdict.RED, "「${it.cn}」的生效标记与路由不符（effective=${it.effective}）")
        }
    }

    /**
     * R5：摘要必须来自读盘（[VALUE_SOURCE_DISK]）。来源是草稿／内存 ⇒ 红（F2 的机器形态）。
     */
    fun r5FromDisk(summary: CardValueSummary): List<SetupFinding> =
        if (summary.source == VALUE_SOURCE_DISK) {
            listOf(SetupFinding(CODE_DISK, SetupVerdict.PASS, "摘要来源 ${summary.source}（读盘）"))
        } else {
            listOf(
                SetupFinding(
                    CODE_DISK, SetupVerdict.RED,
                    "摘要来源是「${summary.source}」不是读盘——显示内存草稿＝F2，必须红",
                ),
            )
        }
}
