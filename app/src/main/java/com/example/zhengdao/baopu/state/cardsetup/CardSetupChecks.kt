// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 判据纯函数（吃观测数据，不读盘、不写盘）。
// 每条判据都返回「过／须核／红」的 findings，负例在测试里喂坏数据必红。
package com.example.zhengdao.baopu.state.cardsetup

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
}
