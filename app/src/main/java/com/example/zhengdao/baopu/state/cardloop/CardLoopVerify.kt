// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 重载校验（补的最后一段）：把「重启后卡还一样」变成一行可比的字。
//
// 为什么要有快照而不是直接比对象：重启的语义是「下一次从磁盘读回来」，
// 比对象比的是内存里的同一份东西（恒真）。快照从磁盘读出来的卡现算，
// 两次各自算、逐字比，才算真的验了重启（R3 的落点）。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetClassState
import com.example.zhengdao.baopu.state.cardsheet.SheetFieldKind
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import java.io.File

internal object CardLoopVerify {

    /**
     * 从磁盘现读（模拟下一次启动：不持任何缓存、不复用上一轮的卡）。
     *
     * 读卡走装配层门面 [CardSheetPort]：1207 的 R5 管「生产调用点唯一」，本包是新开的包也不能自己调
     * `loadSheet`（返修前就是这里多开了一个读口，全量当场红）。
     */
    fun reload(root: File, work: String, roleId: String): SheetLoadResult =
        CardSheetPort.load(root, work, roleId)

    /** 读回来必须是 Loaded，否则 null——调用方据此报「重启读不回」。 */
    fun reloaded(root: File, work: String, roleId: String): CharacterSheet? =
        (reload(root, work, roleId) as? SheetLoadResult.Loaded)?.sheet

    /**
     * 稳定快照：卡头 + 十类（声明序）＋类内字段（字段表序）。
     * 空值不出现；缺席类显式写 `[absent] —`（免得「这一格没了」和「这一类本来就没有」混起来）。
     */
    fun snapshot(sheet: CharacterSheet): String = buildString {
        append("卡 ").append(sheet.schema).append('|').append(sheet.work).append('|').append(sheet.roleId).append('\n')
        val m = sheet.meta
        append("meta writer=").append(m.writer ?: "null")
        append("|mode=").append(m.mode ?: "null")
        append("|seed=").append(m.seed?.toString() ?: "null")
        append("|asOf=").append(m.asOf ?: "null")
        append("|rev=").append(m.revision)
        append('\n')
        SheetGroup.entries.forEachIndexed { i, g ->
            val cls = sheet.of(g)
            append(g.key).append('[').append(cls.state.key).append("] ")
            if (cls.state == SheetClassState.ABSENT && cls.values.isEmpty() && cls.zoneColors.isEmpty()) {
                append("—")
            } else {
                append(
                    SheetFields.ofGroup(g).mapNotNull { f ->
                        // 1260：分区色值在结构化槽里；快照要照出来，否则「卡变了」这一臂看不见它。
                        if (f.kind == SheetFieldKind.ZONE_COLORS) {
                            return@mapNotNull if (cls.zoneColors.isEmpty()) {
                                null
                            } else {
                                f.id + "=" + cls.zoneColors.toSortedMap().entries.joinToString("+") { (z, c) ->
                                    "$z(${c.hex}|${c.source}|${c.asOf})"
                                }
                            }
                        }
                        val v = cls.values[f.id] ?: return@mapNotNull null
                        if (v.isEmpty()) null else f.id + "=" + v.joinToString("+")
                    }.joinToString("|"),
                )
                cls.reason?.let { append("|reason=").append(it) }
            }
            if (i != SheetGroup.entries.lastIndex) append('\n')
        }
    }

    /**
     * 1320 · 卡值摘要的读侧原料：字段 id → 卡上的首值（缺就不出现，不补默认）。
     *
     * **只对从磁盘读回的 sheet 调用**（[reloaded] 的返回）：这是「值来自读盘」的机器约束——
     * 本函数不碰草稿、不碰内存里的 draft，1320 的 UI 摘要因此拿不到没落盘的数。
     * 值一个不改写，`176` 就是卡里写的 `176`（界面不自己算）。
     */
    fun values(sheet: CharacterSheet): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        sheet.groups.forEach { (_, cls) ->
            SheetFields.ofGroup(cls.group).forEach { f ->
                if (f.kind == SheetFieldKind.ZONE_COLORS) return@forEach
                cls.of(f.id).firstOrNull()?.takeIf { it.isNotBlank() }?.let { out[f.id] = it }
            }
        }
        return out
    }

    /**
     * 1320 · 卡头四件：谁写的／哪天／seed／第几版。缺就是 null（不补默认、不写 0 装成有值）。
     * revision 只有在 >0 时才算「有值」——空模板的 0 是「还没被谁写过」，不是第 0 版。
     */
    fun metaParts(sheet: CharacterSheet): Map<String, String?> = linkedMapOf(
        "revision" to sheet.meta.revision.takeIf { it > 0 }?.toString(),
        "seed" to sheet.meta.seed?.toString(),
        "writer" to sheet.meta.writer,
        "asOf" to sheet.meta.asOf,
    )

    /** 「source 冻结」那一行：卡从哪来、谁写的、哪天、第几版。报告与测试共用。 */
    fun frozenLine(sheet: CharacterSheet): String {
        val m = sheet.meta
        return "src=card:${m.writer ?: "未署"}|mode=${m.mode ?: "无"}|seed=${m.seed ?: "无"}" +
            "|asOf=${m.asOf ?: "无"}|rev=${m.revision}"
    }
}
