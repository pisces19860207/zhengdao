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
//
// 第一千二百六十七批 · 保存边界收口（两处病根，开工前已核）：
//   A. 1250 的 save() 只查授权／回执／冻结／1207 自读回，**没重跑 r4Partition**、没独立查 ABSENT
//      路由 ⇒ 绕过编辑器直接 new 一张 CardDraft 就能把「没人读的字段」写进卡。本批在 save() 内、
//      落盘前重跑字段路由闸（复用 CardLoopChecks.r4Partition，不造第二套），并直接扫卡实体里
//      的 ABSENT 字段——集合声明与卡实体两条路都堵死。校验放保存口，不放上游编辑口。
//   B. 读 existing.revision → 算 +1 → writeAtomic(REPLACE_EXISTING) 之间无锁 ⇒ 两并发都读到
//      同一 revision，后者静默覆盖。本批承 1175／1224 的 CREATE_NEW／O_EXCL 目标独占：
//      读-算-写全在 claimTarget 独占区内，抢不到明确回 SAVE-REVISION-CONFLICT（败方读得到成因），
//      finally 归还声明。writeAtomic 只保证「不半截」，不冒充并发安全。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardsheet.CardSheetLoad
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SHEET_FORMAT_VERSION
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetClassState
import com.example.zhengdao.baopu.state.cardsheet.SheetFieldKind
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.cardsheet.SheetMeta
import com.example.zhengdao.baopu.state.form.ZoneColor
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict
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
    /** 1267 A：保存口重跑字段路由闸，含无消费者字段／集合声明不齐，一律拒。 */
    const val CODE_ROUTE_REJECTED = "SAVE-ROUTE-REJECTED"
    /** 1267 B：revision 目标独占没抢到（另一路正在保存），明确未覆盖。 */
    const val CODE_REVISION_CONFLICT = "SAVE-REVISION-CONFLICT"

    /** 1201 §2.3 的 mode 取值域，逐字三条。 */
    val MODES: List<String> = listOf("manual", "generated", "migration-1201")

    /** 冻结判定的主键：卡是 user 写的，就只有 user 能再改。 */
    const val USER_WRITER = "user"
    const val GEN_WRITER = "generator-1202"

    /**
     * 保存。成功返回 [SaveResult.Written]（含重读回来的卡），失败一律带 code。
     *
     * [root] 是工作区根；卡路径由 1207 的 [CardSheetTemplate.cardFile] 归一，越界即拒。
     * [beforeClaim]／[afterClaim] 仅并发夹具注入（让两线程在抢锁前后确定性汇合），
     * 生产永远走默认空实现。两个钩子都不碰卡内容，只是同步点。
     *
     * 顺序（1267 收口后）：授权 → 回执 → **字段路由闸（A）** → 路径 → **目标独占（B）**
     * → 读旧卡算 revision → 冻结 → 渲染 → 自读回 → 原子写 → finally 归还独占。
     */
    fun save(
        root: File,
        draft: CardDraft,
        grant: SaveGrant,
        receipt: SaveReceipt,
        beforeClaim: () -> Unit = {},
        afterClaim: () -> Unit = {},
    ): SaveResult {
        if (grant != SaveGrant.USER_CONFIRMED) {
            return SaveResult.Refused(
                CODE_NO_GRANT,
                "未获用户确认——AI 对角色卡零写权，只读；建议值须用户确认后才走两条白名单之一",
            )
        }
        badReceipt(receipt)?.let { return SaveResult.Refused(CODE_BAD_RECEIPT, it) }

        // ⓪ 1267 A：保存口重跑字段路由闸——绕过编辑器构造的 draft 在这里被拦，不许靠上游自觉。
        //    两条独立路径：mapped/absent 集合声明（r4Partition）＋卡实体里真填的 ABSENT 字段。
        routeRejection(draft)?.let { return SaveResult.Refused(CODE_ROUTE_REJECTED, it) }

        val sheet = draft.sheet
        val target = runCatching { CardSheetTemplate.cardFile(root, sheet.work, sheet.roleId) }
            .getOrElse {
                return SaveResult.Refused(
                    CODE_UNREADABLE_TARGET,
                    "卡路径不合 1167 规则或越出作品作用域：${it.message}",
                )
            }
        val rel = CardSheetTemplate.cardRelPath(sheet.work, sheet.roleId)

        // ① 1267 B：读-算-写串行化到目标独占区（CREATE_NEW／O_EXCL，1175/1224 同思路）。
        //    writeAtomic 的 REPLACE_EXISTING 只保证不半截，不保证不互相覆盖——并发安全靠这把锁。
        beforeClaim()
        if (!WorkScopeStore.claimTarget(target)) {
            return SaveResult.Refused(
                CODE_REVISION_CONFLICT,
                "另一路正在保存这张卡（目标独占未抢到），本次未覆盖：$rel",
            )
        }
        afterClaim()
        return try {
            saveClaimed(root, sheet, receipt, target, rel, draft.deleted)
        } finally {
            WorkScopeStore.releaseClaim(target)
        }
    }

    /**
     * 1267 A：保存口字段路由闸。返回拒绝理由（null＝过）。
     *
     * ① 集合声明层：复用 1207/1250 的 [CardLoopChecks.r4Partition]，不另立判据——
     *    mapped∪absent 须盖住全部字段、不许既填又标 absent、不许填 ABSENT 路由的格。
     * ② 卡实体层：直接扫十类 SET 类里真带值的字段，凡是 [FieldRoute.ABSENT] 就拒。
     *    这一条独立于 mapped 声明——伪造一份「看着齐」的集合挡不住卡里真填了没人读的格。
     */
    private fun routeRejection(draft: CardDraft): String? {
        val all = SheetFields.ALL.map { it.id }
        val part = CardLoopChecks.r4Partition(SheetConsumerTable.ALL, draft.mapped, draft.absent, all)
        val reds = part.filter { it.verdict == SheetVerdict.RED }
        if (reds.isNotEmpty()) return "字段路由不合：${reds.joinToString("；") { it.code + ":" + it.why }}"
        val absentFilled = draft.sheet.groups.values
            .flatMap { it.values.keys }
            .filter { SheetConsumerTable.known(it) && SheetConsumerTable.cell(it).route == FieldRoute.ABSENT }
        return if (absentFilled.isEmpty()) null
        else "卡实体里填了没有消费者的字段（ABSENT 只许缺席）：${absentFilled.sorted().joinToString("、")}"
    }

    /** 目标独占区内：读旧卡 → 算 revision → 冻结 → 合并 → 渲染 → 自读回 → 原子写。 */
    private fun saveClaimed(
        root: File,
        sheet: CharacterSheet,
        receipt: SaveReceipt,
        target: File,
        rel: String,
        /** 1302：调用方显式表达的删除意图（[CardDraft.deleted]），合并时真删。 */
        deleted: Set<String> = emptySet(),
    ): SaveResult {
        // 读旧卡算 revision：走装配层门面 CardSheetPort（本包不许直调 loadSheet，
        // 1207 的 R5 管的是调用点，与谁建了新包无关）。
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

        // 1302：旧卡为底，只把草稿「确实有值」的格覆盖进来；草稿没值的格保留旧卡，
        // 草稿显式删掉的格（[deleted]）真删。Missing（首写）无底可合并，直接用草稿。
        val merged = when (existing) {
            is SheetLoadResult.Loaded -> mergeDraftInto(existing.sheet, sheet, deleted)
            else -> sheet
        }
        val frozen = merged.copy(
            meta = SheetMeta(
                writer = receipt.writer,
                mode = receipt.mode,
                seed = receipt.seed,
                asOf = receipt.asOf,
                revision = revision,
                // 1336：旧卡迁移来的迁移线 不许在保存时被抹掉；这是「它从哪一版来」的唯一痕。
                migratedFrom = merged.meta.migratedFrom,
                renamedFrom = merged.meta.renamedFrom,
            ),
            // 保存出去的卡恒为当前格式。
            version = SHEET_FORMAT_VERSION,
        )
        val text = render(frozen)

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

    /**
     * 1302 · 保存合并。旧卡 [base] 为底，只把草稿 [draft] 里**确实有值**的格覆盖进来；
     * 草稿没值的格一律保留旧卡值。
     *
     * 「确实有值」＝该类 state=SET 且某字段的值列表非空（ZONE_COLORS 字段看 zoneColors 非空）。
     * 草稿里 ABSENT 的类、SET 但某格空列表、或根本没这张键——都解释为「本次没碰这格」，保留旧值。
     *
     * **删除语义（R4 的正反两面）**：
     *   · 正面：草稿 [CardDraft.deleted] 里的格是 [CardSheetEdit.clear] 记下的**显式删格意图**，
     *     合并时真删——否则「撤回」这种显式动作会被合并层悄悄吞掉（丢弃不可见）。
     *   · 反面：空值／absent／被拒后无值**一律不是删除**，合并绝不因草稿缺格而丢旧卡值（F2）。
     * 两种「草稿里没有这张键」在 values 层长得一样，所以删除意图只能靠那个集合带出来；
     * 本合并层自己从不产生删除意图，它只执行调用方显式表达过的那几条。
     *
     * 十类具名属性逐个合并，不引入 map 迭代次序；卡头 meta 由调用方按回执重写，不在这里动。
     */
    private fun mergeDraftInto(
        base: CharacterSheet,
        draft: CharacterSheet,
        deleted: Set<String>,
    ): CharacterSheet = base.copy(
        identity = mergeClass(base.identity, draft.identity, deleted),
        faceHead = mergeClass(base.faceHead, draft.faceHead, deleted),
        skinSurface = mergeClass(base.skinSurface, draft.skinSurface, deleted),
        body = mergeClass(base.body, draft.body, deleted),
        bodyClosure = mergeClass(base.bodyClosure, draft.bodyClosure, deleted),
        genital = mergeClass(base.genital, draft.genital, deleted),
        bodyHair = mergeClass(base.bodyHair, draft.bodyHair, deleted),
        clothing = mergeClass(base.clothing, draft.clothing, deleted),
        voice = mergeClass(base.voice, draft.voice, deleted),
        habits = mergeClass(base.habits, draft.habits, deleted),
    )

    /**
     * 一类合并：旧值全留；草稿有值的键覆盖；[drop] 里的键真删（显式删格才进得来）。
     * 删空的类回到 ABSENT——卡上不留一个「SET 但一格没有」的空壳。
     */
    private fun mergeClass(base: SheetClass, draft: SheetClass, drop: Set<String>): SheetClass {
        val set = draft.state == SheetClassState.SET
        val values = LinkedHashMap(base.values)
        if (set) draft.values.forEach { (id, v) -> if (v.isNotEmpty()) values[id] = v }
        drop.forEach { values.remove(it) }
        val zoneColors = LinkedHashMap(base.zoneColors)
        if (set) zoneColors.putAll(draft.zoneColors)
        // 1271：分区色值也要能逐区撤回。drop 里出现 zoneId 即删该区（before 本来没有该区时
        // 撤回就靠这一行；1260 的字段与 SpecGuard 零改动，只是合并层终于执行删除意图）。
        drop.forEach { zoneColors.remove(it) }
        val merged = values.filterValues { it.isNotEmpty() }
        val state = if (merged.isEmpty() && zoneColors.isEmpty()) SheetClassState.ABSENT else SheetClassState.SET
        return SheetClass(base.group, state, merged, if (set) draft.reason ?: base.reason else base.reason, zoneColors)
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
            append("  \"version\": ").append(SHEET_FORMAT_VERSION).append(",\n")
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
