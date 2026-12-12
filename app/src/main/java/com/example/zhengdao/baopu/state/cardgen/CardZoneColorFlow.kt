// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十一批 · 分区色值的唯一门面：一次授权 → 生成 → 弱签落卡 → 可一键撤回。
//
// 弱签的机器落点：
//   · 一次授权（[authorize]）只允许一次落地；落地后 grant=consumed，第二次用同一 token 直接拒；
//   · 生成后直接落卡，每区 source=generated(seed,version)，卡头 mode=generated、seed 留痕；
//   · 撤回（[undo]）按账本逐区还原 before 三件；before 本来没有的区，从卡里真删。
//
// 只有两种情况打扰（否则不提问、不弹卡）：
//   ① 左右相不一致（年龄/年代 vs 活动习惯差 ≥2 档）⇒ 只落「待核」，不落值；
//   ② 触碰红线字段（年龄档／身份等）⇒ 只留待确认，绝不自动落。
//
// 写卡只走 1250 的唯一写路（[CardSheetSave]）；读卡只走装配层门面（[CardSheetPort]）。
// 本文件不直接写卡文件，也不引第二套写口。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.CardSheetBridge
import com.example.zhengdao.baopu.state.cardloop.CardSheetSave
import com.example.zhengdao.baopu.state.cardloop.SaveGrant
import com.example.zhengdao.baopu.state.cardloop.SaveReceipt
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetClassState
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.ZoneColor
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File

/** 当前作品／角色；null／空＝没选，绝不拿别的卡顶上。 */
internal data class ZoneContext(val work: String?, val roleId: String?)

/** 红线字段：这些格只许强签（作者确认），生成器不自动落。 */
internal val ZONE_REDLINE_FIELDS: Set<String> = linkedSetOf("ageBand", "roleId", "name", "aliases")

internal object ZoneColorFlow {

    const val CODE_NO_CONTEXT = "ZONE-NO-CONTEXT"
    const val CODE_NO_GRANT = "ZONE-NO-GRANT"
    const val CODE_GRANT_USED = "ZONE-GRANT-USED"
    const val CODE_LEDGER_BAD = "ZONE-LEDGER-BAD"
    const val CODE_LEDGER_FAIL = "ZONE-LEDGER-FAIL"
    const val CODE_CARD_INVALID = "ZONE-CARD-INVALID"
    const val CODE_INCOHERENT = "ZONE-INCOHERENT"
    const val CODE_SAVE_FAILED = "ZONE-SAVE-FAILED"
    const val CODE_NO_BATCH = "ZONE-NO-BATCH"

    /** 一次授权：同一 seed＋version 已有未用授权则原样返回（不重复发）。 */
    fun authorize(root: File, ctx: ZoneContext, seed: Long, version: String, asOf: String): ZoneAuthResult {
        gate(ctx)?.let { return ZoneAuthResult.Refused(CODE_NO_CONTEXT, it) }
        val work = WorkScopePaths.validSlug(ctx.work)!!
        val role = WorkScopePaths.validRoleId(ctx.roleId)!!
        val ledger = when (val l = ZoneColorLedger.load(root, work, role)) {
            is ZoneLedgerLoad.Ok -> l.ledger
            is ZoneLedgerLoad.Missing -> ZoneLedger(work, role)
            is ZoneLedgerLoad.Bad -> return ZoneAuthResult.Refused(CODE_LEDGER_BAD, l.why)
        }
        ledger.grants.firstOrNull {
            it.seed == seed && it.version == version && it.status == ZoneGrantStatus.GRANTED
        }?.let { return ZoneAuthResult.Granted(it.batchId, again = true) }

        val token = uniqueId("zcg-$seed@$asOf", ledger)
        val row = ZoneGrantRow(token, seed, version, asOf, "skinSurface.zoneColors", ZoneGrantStatus.GRANTED)
        if (!ZoneColorLedger.save(root, ledger.copy(grants = ledger.grants + row))) {
            return ZoneAuthResult.Refused(CODE_LEDGER_FAIL, "授权账本写不进去——这次不生成")
        }
        return ZoneAuthResult.Granted(token, again = false)
    }

    /**
     * 弱签落卡。未授权／授权已用 ⇒ 一个字节都不写。
     *
     * [era] 是作品年代（作品级，不在卡十类里，由调用方传入）。
     * [zoneIds] 由调用方从 660 区表传入（唯一真源 body-zones.json）。
     */
    fun land(
        root: File,
        ctx: ZoneContext,
        seed: Long,
        version: String,
        asOf: String,
        era: WorkEra,
        token: String?,
        zoneIds: List<String>,
    ): ZoneLandResult {
        gate(ctx)?.let { return ZoneLandResult.Refused(CODE_NO_CONTEXT, it) }
        val work = WorkScopePaths.validSlug(ctx.work)!!
        val role = WorkScopePaths.validRoleId(ctx.roleId)!!
        return withLedger(
            root, work, role,
            onMissing = { ZoneLandResult.Refused(CODE_NO_GRANT, "没有授权记录——先授权再生成") },
            onBad = { ZoneLandResult.Refused(CODE_LEDGER_BAD, it) },
        ) { ledger ->
            landOnLedger(root, ledger, work, role, seed, version, asOf, era, token, zoneIds)
        }
    }

    /** 账本已读出来后的落卡：查授权 → 读卡 → 生成 → 分派四种结果。 */
    private fun landOnLedger(
        root: File,
        ledger: ZoneLedger,
        work: String,
        role: String,
        seed: Long,
        version: String,
        asOf: String,
        era: WorkEra,
        token: String?,
        zoneIds: List<String>,
    ): ZoneLandResult {
        val grant = grantOf(ledger, token, seed, version)
            ?: return ZoneLandResult.Refused(CODE_NO_GRANT, "没有可用的一次性授权——先授权再生成")
        if (grant.status != ZoneGrantStatus.GRANTED) {
            return ZoneLandResult.Refused(CODE_GRANT_USED, "这次授权已经用过（${grant.status.wire}）——要再生成请重新授权")
        }
        val redline = touchesRedline(setOf("zoneColors"))
        if (redline.isNotEmpty()) {
            return ZoneLandResult.StrongSign(redline, "触碰红线字段：须作者确认")
        }

        val sheet = when (val loaded = CardSheetPort.load(root, work, role)) {
            is SheetLoadResult.Loaded -> loaded.sheet
            is SheetLoadResult.Missing -> return ZoneLandResult.Absent("卡不存在：先建卡，不在空处编肤色")
            is SheetLoadResult.Invalid -> return ZoneLandResult.Refused(
                CODE_CARD_INVALID, "已有卡不合格：${loaded.reds.map { it.code }.distinct()}",
            )
        }
        val inputs = inputsOf(sheet, era)
        return when (val outcome = CardZoneColorGen.generate(seed, version, asOf, inputs, zoneIds)) {
            is ZoneOutcome.Absent -> ZoneLandResult.Absent(outcome.why)
            is ZoneOutcome.Refused -> ZoneLandResult.Refused(outcome.code, outcome.why)
            is ZoneOutcome.NeedsReview -> review(root, ledger, grant.batchId, outcome)
            is ZoneOutcome.StrongSign -> ZoneLandResult.StrongSign(outcome.fields, outcome.why)
            is ZoneOutcome.Generated -> write(root, ledger, sheet, grant.batchId, outcome.palette, asOf)
        }
    }

    /** 生成结果写卡：账本先 planned，再写卡；写卡被拒就把计划条回滚。 */
    private fun write(
        root: File,
        ledger: ZoneLedger,
        sheet: CharacterSheet,
        batchId: String,
        palette: ZonePalette,
        asOf: String,
    ): ZoneLandResult {
        val existing = sheet.skinSurface.zoneColors
        val rows = palette.colors.map { (zone, color) ->
            val before = existing[zone]
            ZonePatchRow(
                batchId = batchId, zoneId = zone, beforeHex = before?.hex,
                beforeSource = before?.source, beforeAsOf = before?.asOf,
                afterHex = color.hex, source = color.source,
            )
        }
        val planned = ledger.copy(patches = ledger.patches + rows)
        if (!ZoneColorLedger.save(root, planned)) {
            return ZoneLandResult.Refused(CODE_LEDGER_FAIL, "出处账本写不进去——卡没动")
        }
        val merged = LinkedHashMap(existing).apply { putAll(palette.colors) }
        val draft = CardSheetBridge.draftOf(patchSheet(sheet.work, sheet.roleId, merged), palette.seed, palette.version)
        val receipt = SaveReceipt("user", "generated", asOf, palette.seed)
        return when (val w = CardSheetSave.save(root, draft, SaveGrant.USER_CONFIRMED, receipt)) {
            is SaveResult.Refused -> {
                ZoneColorLedger.save(root, ledger) // 尽力回滚计划条；卡本身没被写
                ZoneLandResult.Refused(CODE_SAVE_FAILED, "${w.code}: ${w.why}")
            }
            is SaveResult.Written -> {
                val done = planned.copy(
                    grants = planned.grants.map {
                        if (it.batchId == batchId) it.copy(status = ZoneGrantStatus.CONSUMED) else it
                    },
                    patches = planned.patches.map {
                        if (it.batchId == batchId && it.status == ZonePatchStatus.PLANNED) {
                            it.copy(status = ZonePatchStatus.APPLIED)
                        } else {
                            it
                        }
                    },
                )
                val ledgerOk = ZoneColorLedger.save(root, done)
                ZoneLandResult.Written(
                    batchId, w.rel, w.revision, palette,
                    note = if (ledgerOk) "" else "卡已落，账本回执没写进去（计划条仍在，可撤回）",
                )
            }
        }
    }

    /** 待核：只记一条 pending（不落值），不消耗授权。 */
    private fun review(
        root: File,
        ledger: ZoneLedger,
        batchId: String,
        outcome: ZoneOutcome.NeedsReview,
    ): ZoneLandResult {
        val exists = ledger.patches.any {
            it.batchId == batchId && it.status == ZonePatchStatus.PENDING && it.code == outcome.code
        }
        if (!exists) {
            val row = ZonePatchRow(
                batchId = batchId, zoneId = "-", status = ZonePatchStatus.PENDING,
                code = outcome.code, note = outcome.why,
            )
            if (!ZoneColorLedger.save(root, ledger.copy(patches = ledger.patches + row))) {
                return ZoneLandResult.Refused(CODE_LEDGER_FAIL, "待核记录写不进去——卡没动")
            }
        }
        return ZoneLandResult.NeedsReview(outcome.code, outcome.why)
    }

    /**
     * 一键撤回：把这一批仍等于当初落值的区还原（before 有值则还原三件，没有则真删）。
     * 后来人自己改过的区不抢。
     */
    fun undo(root: File, ctx: ZoneContext, batchId: String, asOf: String): ZoneUndoResult {
        gate(ctx)?.let { return ZoneUndoResult.Refused(CODE_NO_CONTEXT, it) }
        val work = WorkScopePaths.validSlug(ctx.work)!!
        val role = WorkScopePaths.validRoleId(ctx.roleId)!!
        return withLedger(
            root, work, role,
            onMissing = { ZoneUndoResult.Refused(CODE_NO_BATCH, "没有这批补卡") },
            onBad = { ZoneUndoResult.Refused(CODE_LEDGER_BAD, it) },
        ) { ledger ->
            undoOnLedger(root, ledger, work, role, batchId, asOf)
        }
    }

    /** 账本已读出来后的撤回：找批次 → 读卡 → 还原仍等于当初落值的区 → 记账。 */
    private fun undoOnLedger(
        root: File,
        ledger: ZoneLedger,
        work: String,
        role: String,
        batchId: String,
        asOf: String,
    ): ZoneUndoResult {
        val batch = batchOf(ledger, batchId)
        if (batch.isEmpty()) return ZoneUndoResult.Refused(CODE_NO_BATCH, "这批补卡已撤过或不存在")
        val sheet = when (val loaded = CardSheetPort.load(root, work, role)) {
            is SheetLoadResult.Loaded -> loaded.sheet
            is SheetLoadResult.Missing -> return ZoneUndoResult.Refused(CODE_CARD_INVALID, "卡不存在，无法撤回")
            is SheetLoadResult.Invalid -> return ZoneUndoResult.Refused(CODE_CARD_INVALID, "已有卡不合格，无法撤回")
        }
        val plan = restore(batch, sheet)
        if (plan.cleared.isNotEmpty()) {
            val draft = draftOf(sheet, plan.zones, plan.deleted)
            val receipt = SaveReceipt("user", "manual", asOf, null)
            val w = CardSheetSave.save(root, draft, SaveGrant.USER_CONFIRMED, receipt)
            if (w is SaveResult.Refused) {
                return ZoneUndoResult.Refused(CODE_SAVE_FAILED, "撤回没写成：${w.code}: ${w.why}")
            }
        }
        if (!ZoneColorLedger.save(root, markUndone(ledger, batchId))) {
            return ZoneUndoResult.Refused(CODE_LEDGER_FAIL, "账本写不进去，撤回没记账")
        }
        return ZoneUndoResult.Done(undoHint(plan.cleared), plan.cleared, 1)
    }

    private fun batchOf(ledger: ZoneLedger, batchId: String): List<ZonePatchRow> = ledger.patches.filter {
        it.batchId == batchId &&
            (it.status == ZonePatchStatus.APPLIED || it.status == ZonePatchStatus.PLANNED)
    }

    /** 一批的账本收口：授权 revoked，仍 applied/planned 的 patch 全标 undone（后来已撤的不动）。 */
    private fun markUndone(ledger: ZoneLedger, batchId: String): ZoneLedger = ledger.copy(
        grants = ledger.grants.map {
            if (it.batchId == batchId && it.status != ZoneGrantStatus.REVOKED) {
                it.copy(status = ZoneGrantStatus.REVOKED)
            } else {
                it
            }
        },
        patches = ledger.patches.map {
            if (it.batchId == batchId &&
                (it.status == ZonePatchStatus.APPLIED || it.status == ZonePatchStatus.PLANNED)
            ) {
                it.copy(status = ZonePatchStatus.UNDONE)
            } else {
                it
            }
        },
    )

    private fun undoHint(cleared: List<String>): String = if (cleared.isEmpty()) {
        "没有可撤的区（后来改过的不动）"
    } else {
        "已撤回：" + cleared.joinToString(" · ")
    }

    /** 撤回的纯计算：逐区比对「现在还是不是当初落下的值」。 */
    private class RestorePlan(val zones: Map<String, ZoneColor>, val deleted: Set<String>, val cleared: List<String>)

    private fun restore(batch: List<ZonePatchRow>, sheet: CharacterSheet): RestorePlan {
        val next = LinkedHashMap(sheet.skinSurface.zoneColors)
        val deleted = LinkedHashSet<String>()
        val cleared = ArrayList<String>()
        batch.distinctBy { it.zoneId }.forEach { row ->
            val now = next[row.zoneId] ?: return@forEach
            if (!now.hex.equals(row.afterHex, ignoreCase = true)) return@forEach
            if (row.beforeHex == null) {
                next.remove(row.zoneId)
                deleted += row.zoneId
            } else {
                next[row.zoneId] = ZoneColor(row.beforeHex, row.beforeSource ?: "user", row.beforeAsOf ?: "")
            }
            cleared += row.zoneId
        }
        return RestorePlan(next, deleted, cleared.sorted())
    }

    /**
     * 只带分区色值的补丁卡：其余九类全 absent，skinSurface 只放 zoneColors。
     *
     * 为什么不把整张卡塞进草稿：1250 的 1207 路由闸只许「有读者的格」进卡。baseSkinTone／
     * ageBand 是读入用的卡面事实，但在 [com.example.zhengdao.baopu.state.cardloop.SheetConsumerTable]
     * 里仍是 ABSENT（没有 660 消费者）⇒ 整卡草稿会被 SAVE-ROUTE-REJECTED 拒掉。补丁只写
     * 真正要改的 zoneColors，旧格由 1302 的合并层原样保留。
     */
    private fun patchSheet(work: String, roleId: String, zones: Map<String, ZoneColor>): CharacterSheet {
        val cls = SheetClass(
            SheetGroup.SKIN_SURFACE,
            if (zones.isEmpty()) SheetClassState.ABSENT else SheetClassState.SET,
            emptyMap(), null, zones,
        )
        return CharacterSheet.empty(work, roleId).copy(skinSurface = cls)
    }

    private fun draftOf(sheet: CharacterSheet, zones: Map<String, ZoneColor>, deleted: Set<String>): CardDraft =
        CardSheetBridge.draftOf(patchSheet(sheet.work, sheet.roleId, zones), null, "", deleted)

    /** 从卡里现取生成输入；卡里没有的格一律 null（不编）。 */
    fun inputsOf(sheet: CharacterSheet, era: WorkEra): ZoneGenInputs = ZoneGenInputs(
        baseSkinTone = sheet.skinSurface.of("baseSkinTone").firstOrNull(),
        ageBand = sheet.identity.of("ageBand").firstOrNull(),
        bodyFatPct = sheet.body.of("bodyFatPct").firstOrNull()?.toDoubleOrNull(),
        activity = sheet.habits.of("activity").firstOrNull(),
        era = era,
    )

    /** 红线字段命中：非空即须强签，不自动落。 */
    fun touchesRedline(fields: Set<String>): List<String> = fields.filter { it in ZONE_REDLINE_FIELDS }.sorted()

    private fun grantOf(ledger: ZoneLedger, token: String?, seed: Long, version: String): ZoneGrantRow? {
        if (token.isNullOrBlank()) return null
        val g = ledger.grant(token) ?: return null
        return if (g.seed == seed && g.version == version) g else null
    }

    private fun uniqueId(base: String, ledger: ZoneLedger): String {
        if (ledger.grants.none { it.batchId == base }) return base
        var i = 2
        while (ledger.grants.any { it.batchId == "$base#$i" }) i++
        return "$base#$i"
    }

    /** 读账本的三态收口：Missing / Bad 交给调用方换成各自的拒绝，Ok 才进业务。 */
    private fun <T> withLedger(
        root: File,
        work: String,
        role: String,
        onMissing: () -> T,
        onBad: (String) -> T,
        onOk: (ZoneLedger) -> T,
    ): T = when (val loaded = ZoneColorLedger.load(root, work, role)) {
        is ZoneLedgerLoad.Ok -> onOk(loaded.ledger)
        is ZoneLedgerLoad.Missing -> onMissing()
        is ZoneLedgerLoad.Bad -> onBad(loaded.why)
    }

    private fun gate(ctx: ZoneContext): String? {
        if (WorkScopePaths.validSlug(ctx.work) == null) return "先选作品：还没绑定当前作品"
        if (WorkScopePaths.validRoleId(ctx.roleId) == null) return "先选角色：还没绑定当前角色"
        return null
    }
}
