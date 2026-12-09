// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 授权保存与冻结（补的第四、五段）。**本包唯一的写路。**
//
// 这条写路不是新开第三种写权：1201 §0.2 的白名单还是那两条（user／generator-1202），
// 本文件只是把「用户确认后落卡」这件一直没人写的事写出来。AI 零写权的机器落点是
// [SaveGrant]：没有 USER_CONFIRMED 一律拒，连一次写入都发不出去。
//
// 四道闸，缺一条都算白写：
//   ① 授权（NONE ⇒ 拒）；
//   ② 回执合法（writer／mode 在 1201 的取值域里；generator 必须带 seed）；
//   ③ 冻结（已有卡是 user 写的，生成器再来覆盖 ⇒ 拒——F3 的机器落点）；
//   ④ 自读回（写出去的文本必须能被 1207 读回成 Loaded；读不回就别落地）。
//
// 落盘用 1175／1204 的 writeAtomic：唯一临时件 → 回读逐字校验 → 原子替换。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardsheet.CardSheetLoad
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetClassState
import com.example.zhengdao.baopu.state.cardsheet.SheetFieldKind
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.cardsheet.SheetMeta
import com.example.zhengdao.baopu.state.form.ZoneColor
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File

internal object CardSheetSave {

    const val CODE_WRITTEN = "SAVE-WRITTEN"
    const val CODE_NO_GRANT = "SAVE-NO-GRANT"
    const val CODE_BAD_RECEIPT = "SAVE-BAD-RECEIPT"
    const val CODE_BAD_EXISTING = "SAVE-BAD-EXISTING"
    const val CODE_FROZEN = "SAVE-FROZEN"
    const val CODE_UNREADABLE_TARGET = "SAVE-UNREADABLE-TARGET"
    const val CODE_SELF_UNREADABLE = "SAVE-SELF-UNREADABLE"
    const val CODE_WRITE_FAIL = "SAVE-WRITE-FAIL"

    /** 1201 §2.3 的 mode 取值域，逐字三条。 */
    val MODES: List<String> = listOf("manual", "generated", "migration-1201")

    /** 冻结判定的主键：卡是 user 写的，就只有 user 能再改。 */
    const val USER_WRITER = "user"
    const val GEN_WRITER = "generator-1202"

    /**
     * 保存。成功返回 [SaveResult.Written]（含重读回来的卡），失败一律带 code。
     *
     * [root] 是工作区根；卡路径由 1207 的 [CardSheetTemplate.cardFile] 归一，越界即拒。
     */
    fun save(root: File, draft: CardDraft, grant: SaveGrant, receipt: SaveReceipt): SaveResult {
        if (grant != SaveGrant.USER_CONFIRMED) {
            return SaveResult.Refused(
                CODE_NO_GRANT,
                "未获用户确认——AI 对角色卡零写权，只读；建议值须用户确认后才走两条白名单之一",
            )
        }
        badReceipt(receipt)?.let { return SaveResult.Refused(CODE_BAD_RECEIPT, it) }

        val sheet = draft.sheet
        val target = runCatching { CardSheetTemplate.cardFile(root, sheet.work, sheet.roleId) }
            .getOrElse {
                return SaveResult.Refused(
                    CODE_UNREADABLE_TARGET,
                    "卡路径不合 1167 规则或越出作品作用域：${it.message}",
                )
            }

        // ③ 之前先读旧卡算 revision：走装配层门面 CardSheetPort（本包不许直调 loadSheet，
        //    1207 的 R5 管的是调用点，与谁建了新包无关）。
        val existing = runCatching { CardSheetPort.load(root, sheet.work, sheet.roleId) }
            .getOrElse { return SaveResult.Refused(CODE_BAD_EXISTING, "已有卡读不了：${it.message}") }

        val revision = when (existing) {
            is SheetLoadResult.Missing -> 1
            is SheetLoadResult.Invalid -> return SaveResult.Refused(
                CODE_BAD_EXISTING,
                "已有卡不合格，不许覆盖（先修卡或另存）：${existing.reds.map { it.code }.distinct()}",
            )
            is SheetLoadResult.Loaded -> {
                // ③ 冻结：user 写过的卡，生成器不许再来改。
                if (existing.sheet.meta.writer == USER_WRITER && receipt.writer == GEN_WRITER) {
                    return SaveResult.Refused(
                        CODE_FROZEN,
                        "这张卡已冻结（writer=user，revision=${existing.sheet.meta.revision}）：" +
                            "生成器不许覆盖，改卡只能走用户手填",
                    )
                }
                existing.sheet.meta.revision + 1
            }
        }

        val frozen = sheet.copy(
            meta = SheetMeta(
                writer = receipt.writer,
                mode = receipt.mode,
                seed = receipt.seed,
                asOf = receipt.asOf,
                revision = revision,
            ),
        )
        val text = render(frozen)
        val rel = CardSheetTemplate.cardRelPath(sheet.work, sheet.roleId)

        // ④ 自读回：自己render 出来的文本，1207 必须读成 Loaded，否则不落地。
        val back = CardSheetLoad.parseSheet(rel, text, sheet.work, sheet.roleId)
        if (back !is SheetLoadResult.Loaded) {
            val reds = (back as? SheetLoadResult.Invalid)?.reds?.map { "${it.code}:${it.why}" } ?: emptyList()
            return SaveResult.Refused(CODE_SELF_UNREADABLE, "写出去读不回来，拒绝落地：$reds")
        }

        target.parentFile?.mkdirs()
        if (!WorkScopeStore.writeAtomic(target, text)) {
            return SaveResult.Refused(CODE_WRITE_FAIL, "原子写失败（回读不一致或临时件建不出来）：$rel")
        }
        return SaveResult.Written(rel, revision, receipt.source(), back.sheet)
    }

    /** 回执合法性：writer／mode 的取值域，以及「生成器必须带 seed」（1201 C10）。 */
    private fun badReceipt(r: SaveReceipt): String? = when {
        r.writer !in SheetMeta.WRITERS ->
            "writer=${r.writer} 不在白名单 ${SheetMeta.WRITERS}（写权只有这两条）"
        r.mode !in MODES ->
            "mode=${r.mode} 不在 1201 取值域 $MODES"
        r.writer == GEN_WRITER && r.mode != "generated" ->
            "生成器落卡 mode 须为 generated，实为 ${r.mode}"
        r.writer == GEN_WRITER && r.seed == null ->
            "生成器落卡必须带 seed（否则同 seed 的旧卡无法复现）"
        else -> null
    }

    /**
     * 卡 → JSON 文本。键序恒定：卡头四键 → 十类声明序 → 类内字段声明序。
     *
     * 不用 JSONObject 输出（它的键序不安定），也不用它转义：只在这里做一次最小转义，
     * 免得「同一张卡两次写出来字节不同」这种事混进 R3（重启一致）。
     */
    fun render(sheet: CharacterSheet): String {
        val work = WorkScopePaths.validSlug(sheet.work) ?: sheet.work
        val roleId = WorkScopePaths.validRoleId(sheet.roleId) ?: sheet.roleId
        return buildString {
            append("{\n")
            append("  \"schema\": ").append(quoted(sheet.schema)).append(",\n")
            append("  \"work\": ").append(quoted(work)).append(",\n")
            append("  \"roleId\": ").append(quoted(roleId)).append(",\n")
            append("  \"meta\": ").append(metaJson(sheet.meta)).append(",\n")
            SheetGroup.entries.forEachIndexed { index, group ->
                append("  ").append(quoted(group.key)).append(": ")
                append(classJson(sheet.of(group)))
                append(if (index == SheetGroup.entries.lastIndex) "\n" else ",\n")
            }
            append("}\n")
        }
    }

    private fun metaJson(meta: SheetMeta): String = buildString {
        append("{")
        append("\"writer\": ").append(nullable(meta.writer)).append(", ")
        append("\"mode\": ").append(nullable(meta.mode)).append(", ")
        append("\"seed\": ").append(meta.seed?.toString() ?: "null").append(", ")
        append("\"asOf\": ").append(nullable(meta.asOf)).append(", ")
        append("\"revision\": ").append(meta.revision).append(", ")
        append("\"migratedFrom\": [")
        append(meta.migratedFrom.joinToString(", ") { quoted(it) })
        append("], ")
        append("\"renamedFrom\": ").append(nullable(meta.renamedFrom))
        append("}")
    }

    private fun classJson(cls: SheetClass): String = buildString {
        append("{\"state\": ").append(quoted(cls.state.key))
        if (cls.state == SheetClassState.SET) {
            SheetFields.ofGroup(cls.group).forEach { f ->
                // 1260：分区色值是结构化那一份（cls.zoneColors），不是 values 里的一条字符串。
                if (f.kind == SheetFieldKind.ZONE_COLORS) {
                    if (cls.zoneColors.isNotEmpty()) {
                        append(", ").append(quoted(f.id)).append(": ").append(zoneColorsJson(cls.zoneColors))
                    }
                    return@forEach
                }
                val values = cls.values[f.id] ?: return@forEach
                if (values.isEmpty()) return@forEach
                append(", ").append(quoted(f.id)).append(": ")
                append(if (values.size == 1) quoted(values[0]) else values.joinToString(", ", "[", "]") { quoted(it) })
            }
        }
        cls.reason?.let { append(", \"reason\": ").append(quoted(it)) }
        append("}")
    }

    /**
     * 分区色值：一个 zoneId → {hex, source, asOf}。键按字典序写出，
     * 保证「同一张卡两次写出来字节相同」（R3 重启一致不靠 map 迭代次序碰运气）。
     */
    private fun zoneColorsJson(colors: Map<String, ZoneColor>): String =
        colors.toSortedMap().entries.joinToString(", ", "{", "}") { (zone, c) ->
            quoted(zone) + ": {\"hex\": " + quoted(c.hex) +
                ", \"source\": " + quoted(c.source) + ", \"asOf\": " + quoted(c.asOf) + "}"
        }

    private fun nullable(text: String?): String = if (text == null) "null" else quoted(text)

    /** 最小转义：引号、反斜杠、控制字符。卡里的文本格是用户原文，不转义就会写出坏 JSON。 */
    private fun quoted(text: String): String = buildString {
        append('"')
        text.forEach { ch ->
            when {
                ch == '"' -> append("\\\"")
                ch == '\\' -> append("\\\\")
                ch == '\n' -> append("\\n")
                ch == '\r' -> append("\\r")
                ch == '\t' -> append("\\t")
                ch.isISOControl() -> append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                else -> append(ch)
            }
        }
        append('"')
    }
}
