// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 角色卡 UI 链的唯一逻辑门面。
//
// 病根：1250 的 CardSheetSave.save／CardSheetBridge.fromProposal／CardSheetEdit.set
// 调用点全在 CardLoopFlowTest 等测试里——能力在，用户在 App 里够不着。
// 本文件把这三件既有的纯函数串成八步链供 UI 调用，**不重写任何一环**：
//   ① 选作品（1249，UI 已给 work）→ ② 男主 roleId（UI 给）
//   ③ 生成提案（1202 CardGenerator，显式 GRANTED）＋ seed 预览（CardProposal.line）
//   ④ 逐字段编辑（1250 CardSheetEdit.set；字段/档位由 SheetFields 现取）
//   ⑤ 用户确认（Grant.CONFIRMED，UI 点过才给）
//   ⑥ 保存（1250 CardSheetSave.save，本仓唯一写卡口）
//   ⑦ 冻结（回执 writer=user/mode=manual/seed/asOf → 卡头逐字）
//   ⑧ 重开一致（1250 CardLoopVerify.reloaded＋snapshot，两次新 File 实例）
//
// 三条硬口径：
//   ① AI 不直接写卡 —— [save] 的第一件事就是核 [Grant]；NONE 直接返回 refused，
//      **根本不调用 CardSheetSave.save**（源码门禁另咬「save 前置确认态」）。
//   ② UI 不自己算 —— 档位/形态只来自世界模型：[editItems] 的档名取 SheetFields.field().words()，
//      生效与否取 SheetConsumerTable.cell().route == READ；本文件不写死任何档名字面。
//   ③ 无读者字段显式 —— [editItems] 给每个可编辑格标注 effective，UI 据此标「暂不生效」。
//
// 结构纪律：全 internal；不出现卡对象字面（1250 R1 读表面只许一处）、
// 不出现 loadSheet（读卡单门面）、不出现任何写盘 API（写卡只许 CardSheetSave）。
// 读卡走 CardSheetPort（经 CardLoopVerify.reloaded），写卡走 CardSheetSave.save。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.body.AnatomyZones
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.calibration.WorkScopeSelection
import com.example.zhengdao.baopu.state.cardgen.AdjectiveTable
import com.example.zhengdao.baopu.state.cardgen.CardGenerator
import com.example.zhengdao.baopu.state.cardgen.CardProposal
import com.example.zhengdao.baopu.state.cardgen.CardZoneColorGen
import com.example.zhengdao.baopu.state.cardgen.GenAuthorization
import com.example.zhengdao.baopu.state.cardgen.GenOutcome
import com.example.zhengdao.baopu.state.cardgen.GENERATOR_VERSION
import com.example.zhengdao.baopu.state.cardgen.OccupationTable
import com.example.zhengdao.baopu.state.cardgen.WorkEra
import com.example.zhengdao.baopu.state.cardgen.ZONE_COLOR_VERSION
import com.example.zhengdao.baopu.state.cardgen.ZoneGenInputs
import com.example.zhengdao.baopu.state.cardgen.ZoneOutcome
import com.example.zhengdao.baopu.state.cardgen.mix
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.form.ZoneColor
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.CardLoopVerify
import com.example.zhengdao.baopu.state.cardloop.CardSheetBridge
import com.example.zhengdao.baopu.state.cardloop.CardSheetEdit
import com.example.zhengdao.baopu.state.cardloop.CardSheetSave
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.cardloop.SaveGrant
import com.example.zhengdao.baopu.state.cardloop.SaveReceipt
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardloop.SheetConsumerTable
import com.example.zhengdao.baopu.state.workscope.IndexRebuildState
import java.io.File

internal object CardSetupFlow {

    const val CODE_NO_CONFIRM = "SETUP-NO-CONFIRM"
    const val CODE_GEN_REFUSED = "SETUP-GEN-REFUSED"
    const val CODE_EDIT_REFUSED = "SETUP-EDIT-REFUSED"
    const val CODE_SAVE_REFUSED = "SETUP-SAVE-REFUSED"
    const val CODE_RELOAD_MISSING = "SETUP-RELOAD-MISSING"
    const val CODE_RELOAD_DIFF = "SETUP-RELOAD-DIFF"
    /** 1322③：体重范围——小于此值或大于上限都拒（合理区间，不写字面默认值）。 */
    const val CODE_BAD_WEIGHT = "SETUP-BAD-WEIGHT"
    const val WEIGHT_MIN_KG: Double = 20.0
    const val WEIGHT_MAX_KG: Double = 300.0
    /** 1322②b：色值生成器接线后的两类失败（不是「未接线」——1271 已合入，真调它）。 */
    const val CODE_ZONE_NO_TABLE = "SETUP-ZONE-NO-TABLE"
    const val CODE_ZONE_BAD_INPUT = "SETUP-ZONE-BAD-INPUT"

    /** UI 可编辑的格：身高／**体重**／体脂率（数值）／活动习惯（闭集）。1322① 起体重有入口。 */
    val EDIT_FIELD_IDS: List<String> = listOf("heightCm", "weightKg", "bodyFatPct", "activity")

    /**
     * 1322③／④ 职业与形容词的可选档：**逐字取自 1202 既有词表**，本单一个新档都不造（R5／F4）。
     * 职业给农民／工人／学生／职员／兵士五档意图；1202 表里对应 `farmer`／`worker`／`student`／
     * `cadre`(干部， nearest "职员")／`soldier`(士兵， "兵士")——档名与中文一律从表取，
     * UI 显示的 [cn] 就是 1202 的 label，不在这行写死。
     */
    val OCCUPATION_CHOICE_IDS: List<String> = listOf("farmer", "worker", "student", "cadre", "soldier")
    fun occupationChoices(): List<Pair<String, String>> =
        OCCUPATION_CHOICE_IDS.map { it to OccupationTable.of(it).cn }

    /** 形容词全量来自 1202 的 12 档，逐条取 label。 */
    fun adjectiveChoices(): List<Pair<String, String>> =
        AdjectiveTable.ALL.map { it.id to it.cn }

    /**
     * 1320 · 第 8 步摘要显示哪几格：三数值＋四习惯格。
     * 吸烟／饮酒／作息档是 1266 判「暂不读」的格（无闭集、无读者），摘要照样列出、缺值显示
     * [VALUE_MISSING]，并标「暂不生效」——显示它们不是让用户去填（编辑闸照旧拒 ABSENT 格）。
     */
    val SUMMARY_FIELD_IDS: List<String> =
        listOf("heightCm", "weightKg", "bodyFatPct", "activity", "smoking", "drinking", "schedule")

    /** 1320 · 卡头四件的显示名（rev／seed／谁写的／哪天）；值由 1250 从卡头取，不补默认。 */
    private val META_ROWS: List<Pair<String, String>> = listOf(
        "revision" to "第几版",
        "seed" to "seed",
        "writer" to "谁写的",
        "asOf" to "哪天",
    )

    /**
     * ③ 生成提案预览。seed 逐字进 proposal.line()（1202 的既有快照），UI 显示这一行即可，
     * 不另造 seed 显示逻辑。生成同样要显式授权（1202 的第一道闸）。
     */
    fun propose(seed: Long, work: String, roleId: String, asOf: String): ProposalView =
        propose(seed, work, roleId, asOf, DEFAULT_OCCUPATION_ID, DEFAULT_ADJECTIVE_IDS)

    /** 1322③／④ 默认入口值——仍是 1202 词表里的既有档（farmer／jieshi），只作为"未选时"的提案起点。 */
    private const val DEFAULT_OCCUPATION_ID: String = "farmer"
    private val DEFAULT_ADJECTIVE_IDS: List<String> = listOf("jieshi")

    /**
     * 1322 参数化生成：职业与形容词由用户在向导里选，档名逐字来自 1202 表（[CardGenerator.generate]
     * 内部再过一次 [OccupationTable.of]／[AdjectiveTable.of] 白名单，表外档当场拒）。seed 原样透传，
     * 同 seed＋同职业＋同形容词 ⇒ 同一张卡；换 seed 或换选项 ⇒ 重出提议。
     */
    fun propose(
        seed: Long,
        work: String,
        roleId: String,
        asOf: String,
        occupationId: String,
        adjectiveIds: List<String>,
    ): ProposalView {
        val outcome = runCatching {
            CardGenerator.generate(seed, GENERATOR_VERSION, occupationId, adjectiveIds, GenAuthorization.GRANTED)
        }.getOrElse { return ProposalView.Refused(CODE_GEN_REFUSED, "职业/形容词档名不在 1202 词表：$it") }
        val proposal = when (outcome) {
            is GenOutcome.Single -> outcome.proposal
            is GenOutcome.TwoOptions -> outcome.occupationLed // 冲突两案取职业案；人可在 UI 换（本单最小）
            else -> return ProposalView.Refused(CODE_GEN_REFUSED, "生成器未产出单卡：$outcome")
        }
        val draft = CardSheetBridge.fromProposal(proposal, work, roleId, asOf)
        return ProposalView.Ready(proposal, draft, proposal.line())
    }

    /**
     * ④ 编辑项清单：档位与生效性都现取世界模型，UI 不写死。
     * 数值格 options 为空（UI 给输入框），闭集格 options 为词表（UI 给下拉/单选）。
     *
     * 三格可编辑；另把生成器产出的三轴（frame/muscle/fat）列为**只读**项。
     * 注意两件事各取各的真源，别混：**editable**（能不能改）由本文件按 [EDIT_FIELD_IDS] 决定；
     * **effective**（有没有读者）由 [SheetConsumerTable.cell] 的 route 现取。
     * 1269 起三轴在映射表里已从 UNWIRED 改 READ ⇒ effective=true（生效），只读≠不生效；
     * 现在仍标「暂不生效」的只剩 activity（HABIT 列未接）。
     */
    fun editItems(draft: CardDraft): List<EditItem> {
        val editable = EDIT_FIELD_IDS.map { id -> itemOf(draft, id, editable = true) }
        val readOnly = GEN_AXIS_IDS
            .filter { id -> id in draft.mapped }
            .map { id -> itemOf(draft, id, editable = false) }
        return editable + readOnly
    }

    /** 生成器产出的三轴：UI 里只读展示（不可编辑）。1269 起它们已有读者（route=READ）。 */
    val GEN_AXIS_IDS: List<String> = listOf("frame", "muscle", "fat")

    private fun itemOf(draft: CardDraft, id: String, editable: Boolean): EditItem {
        val f = SheetFields.field(id)
        return EditItem(
            fieldId = id,
            cn = f.cn,
            // 生效与否取路由 READ，而不是 fillable：UNWIRED 能存卡但 660 不读 ⇒ 暂不生效。
            effective = SheetConsumerTable.cell(id).route == com.example.zhengdao.baopu.state.cardloop.FieldRoute.READ,
            options = f.words(),
            current = draft.sheet.of(f.group).of(id).firstOrNull(),
            editable = editable,
        )
    }

    /** ④ 改一格：转调 1250 的 CardSheetEdit.set，不自己改卡；体重多过一道"合理区间"闸（1322①）。 */
    fun edit(draft: CardDraft, fieldId: String, value: String): EditResult {
        if (fieldId == "weightKg") {
            val kg = value.trim().toDoubleOrNull()
            if (kg == null || !kg.isFinite() || kg !in WEIGHT_MIN_KG..WEIGHT_MAX_KG) {
                return EditResult.Refused(
                    CODE_BAD_WEIGHT,
                    "体重须是 $WEIGHT_MIN_KG–$WEIGHT_MAX_KG kg 的有限数值，实为「$value」",
                )
            }
        }
        return CardSheetEdit.set(draft, fieldId, value)
    }

    /**
     * 1322②a · 1342 订正过的逐区色值落卡。转调 1250 的 [CardSheetEdit.setZoneColorsTagged]，
     * **保留每区自己的 source／asOf**——本层不再把整组盖成 `card:user`。
     *
     * 病根（1342 开工前真跑核过）：原来这里写死 `"card:user"`，UI 也写死一次 ⇒ 生成器给的值
     * 一进卡就冒充「用户手填」。现在来源由 [zoneColorsForWrite] 按事实逐区算好，本层只做透传。
     * 传几区写几区，缺区由编辑层与 660 的门 fail-closed，本层一个默认色都不补（R4）。
     */
    fun editZoneColors(draft: CardDraft, colors: Map<String, ZoneColor>): EditResult =
        CardSheetEdit.setZoneColorsTagged(draft, colors)

    /**
     * 1342 · 把 13 行输入框的文本折成「逐区色值」，**每区按事实标来源**（整组一个 source 是病根）。
     *
     * 判法只看两件已在手上的事实，不猜：
     *   · 这一区在生成批里、且文本仍等于生成值的 hex ⇒ 原始来源＝生成器（`generated(seed,ver)`）；
     *   · 这一区在生成批里、但文本已被改 ⇒ 这一区归用户（`user(edited)`），批次仍在；
     *   · 这一区不在生成批里（没点生成器／生成没给这一区）⇒ 用户从头手填（`card:user`）；
     * 三种都打上 `acceptedByUser`：能走到这一步，就是用户点了「写入色值」这个确认动作。
     *
     * hex 不合法的行照旧跳过（与 1322 UI 的 runCatching 同口径），让编辑层与 660 的门去拒缺区。
     * [asOf] 用向导当天，写进每区；[suggestion] 是生成批（zoneId → 生成器给的 ZoneColor），可为空。
     */
    fun zoneColorsForWrite(
        suggestion: Map<String, ZoneColor>,
        texts: Map<String, String>,
        asOf: String = SETUP_AS_OF,
    ): Map<String, ZoneColor> {
        val out = LinkedHashMap<String, ZoneColor>()
        texts.forEach { (zoneId, raw) ->
            val hex = raw.trim()
            if (zoneId.isBlank() || hex.isEmpty()) return@forEach
            runCatching { ZoneColor(hex, sourceFor(suggestion[zoneId], hex), asOf) }
                .onSuccess { out[zoneId] = it }
        }
        return out
    }

    /**
     * 1342 · 一行「现在点写入会记成什么」——UI 只渲染这个结论，不自己在界面上判来源。
     * 返回 null＝这一行还是空的（空行不落卡，也不标来源）。
     */
    fun zoneWriteFacts(zoneId: String, suggestion: Map<String, ZoneColor>, text: String): ZoneColorProvenance.Facts? {
        val hex = text.trim()
        if (zoneId.isBlank() || hex.isEmpty()) return null
        return ZoneColorProvenance.factsOf(sourceFor(suggestion[zoneId], hex))
    }

    /** 三种来源标注的唯一取舍处（[zoneColorsForWrite] 与 [zoneWriteFacts] 共用，不各写一遍）。 */
    private fun sourceFor(suggestion: ZoneColor?, hex: String): String = when {
        suggestion == null -> ZoneColorProvenance.typed()
        hex.equals(suggestion.hex, ignoreCase = true) -> ZoneColorProvenance.accepted(suggestion.source)
        else -> ZoneColorProvenance.edited()
    }

    /**
     * 1322②a · 逐行填色值的 13 区清单：id 与中文名都从 669 真源（anatomy-zones.json）现取，
     * 本单不复制第二份区表（与 [ZoneDeficiency] 同一真源）。读不到口径表 ⇒ 空表，UI 据实提示，
     * 不拿假区名凑数。
     */
    fun zoneColorRows(root: File): List<Pair<String, String>> =
        runCatching { AnatomyZones.load(root).map { it.zoneId to it.name } }.getOrNull() ?: emptyList()

    /**
     * 1322②b ·「用生成器给一套」——**真调** 1271 的 [CardZoneColorGen.generate]（不再是无条件 Absent 的桩）。
     *
     * 输入取卡里真有的格（ageBand／bodyFatPct／activity）＋作品年代；**基础肤色**优先用 [baseSkinTone]
     * （UI 让用户选的临时输入，只决定色阶锚点、**不落卡**——1207 里这格是 ABSENT，1267 保存口会拒写它），
     * 未传则从卡取（卡里通常 absent ⇒ 返回 Absent，这正是「没有基础肤色不编色」的合法缺省）。
     * 13 区清单从 669 真源现取（唯一真源 body-zones.json），本层不内置第二份。
     *
     * 四态返回照生成器：Generated ⇒ [ZoneGenState.Ready]（UI 一键填入，用户仍可改）；
     * 无基础肤色 ⇒ [ZoneGenState.Absent]（真 absence，不编默认色）；其余（版本／区表／左右相不一致／越界）
     * ⇒ [ZoneGenState.Refused] 带 code。
     */
    fun zoneGeneratorState(
        root: File,
        draft: CardDraft,
        seed: Long,
        asOf: String = SETUP_AS_OF,
        baseSkinTone: String? = null,
    ): ZoneGenState {
        val zoneIds = runCatching { AnatomyZones.load(root).map { it.zoneId } }.getOrNull().orEmpty()
        if (zoneIds.isEmpty()) {
            return ZoneGenState.Refused(CODE_ZONE_NO_TABLE, "读不到 13 区口径表（anatomy-zones.json），不能生成色值")
        }
        val inputs = runCatching {
            ZoneGenInputs(
                baseSkinTone = baseSkinTone?.takeIf { it.isNotBlank() }
                    ?: draft.sheet.of(SheetGroup.SKIN_SURFACE).of("baseSkinTone").firstOrNull(),
                ageBand = draft.sheet.of(SheetGroup.IDENTITY).of("ageBand").firstOrNull(),
                bodyFatPct = draft.sheet.of(SheetGroup.BODY).of("bodyFatPct").firstOrNull()?.toDoubleOrNull(),
                activity = draft.sheet.of(SheetGroup.HABITS).of("activity").firstOrNull(),
                // 卡上没有「年代」格：取零偏移中性（RECENT），不替用户编年代（不写进卡）。
                era = WorkEra.RECENT,
            )
        }.getOrElse { return ZoneGenState.Refused(CODE_ZONE_BAD_INPUT, "色值生成输入不合法：${it.message}") }

        return when (val r = CardZoneColorGen.generate(seed, ZONE_COLOR_VERSION, asOf, inputs, zoneIds)) {
            is ZoneOutcome.Generated -> ZoneGenState.Ready(r.palette)
            is ZoneOutcome.Absent -> ZoneGenState.Absent(r.why)
            is ZoneOutcome.NeedsReview -> ZoneGenState.Refused(r.code, r.why)
            is ZoneOutcome.StrongSign -> ZoneGenState.Refused("ZONE-STRONG-SIGN", r.why)
            is ZoneOutcome.Refused -> ZoneGenState.Refused(r.code, r.why)
        }
    }

    /**
     * 1322②b · 基础肤色的可选项：逐字取 1207 的 `baseSkinTone` 词表（白／黄／麦色／深），本层不写死。
     * 这是生成器的色阶锚点输入，**不入卡**（那格 ABSENT）；选一个才能「用生成器给一套」。
     */
    fun baseSkinToneChoices(): List<String> = SheetFields.field("baseSkinTone").words()

    /**
     * 1322⑤ · 换一个 seed 重出提议，并把原 seed 记入账。
     *
     * 不读时钟、不用随机源：以「原 seed + 版本 + salt」经 1202 的确定性哈希 [mix] 派生，
     * 再 `+1` 保证必与原 seed 不同（防「重抽还是同一张卡」F5）。返回 [RerollResult] 同时带
     * 原 seed／新 seed／记账行与一次新提议，UI 只渲染、不算值。
     */
    fun rerollSeed(
        oldSeed: Long,
        work: String,
        roleId: String,
        asOf: String,
        occupationId: String = DEFAULT_OCCUPATION_ID,
        adjectiveIds: List<String> = DEFAULT_ADJECTIVE_IDS,
    ): RerollResult {
        var next = mix(oldSeed, GENERATOR_VERSION, "reroll-1322")
        if (next == oldSeed) next += 1
        val view = propose(next, work, roleId, asOf, occupationId, adjectiveIds)
        return RerollResult(oldSeed, next, "seed 重抽记账：$oldSeed → $next", view)
    }

    /**
     * ⑥＋⑦ 保存并冻结。第一道闸就是确认态：未确认 ⇒ 不调 save，卡一个字节都不写。
     * 确认后回执固定 user/manual（1201 白名单第一条），seed/asOf 进卡头，冻结可见。
     */
    fun save(root: File, draft: CardDraft, grant: Grant, asOf: String, seed: Long?): SaveOutcome {
        if (grant != Grant.CONFIRMED) {
            return SaveOutcome.Refused(CODE_NO_CONFIRM, "用户未点「确认写入」——AI 对角色卡零写权，不落盘")
        }
        val receipt = SaveReceipt("user", "manual", asOf, seed)
        return when (val w = CardSheetSave.save(root, draft, SaveGrant.USER_CONFIRMED, receipt)) {
            is SaveResult.Written -> SaveOutcome.Written(
                w.rel, w.revision, w.source,
                // 1323：写卡成功后同一条链里补索引＋刷新名单，不让用户回去重点作品。
                indexRefresh(root, draft.sheet.work, draft.sheet.roleId),
            )
            is SaveResult.Refused -> SaveOutcome.Refused(CODE_SAVE_REFUSED, "${w.code}: ${w.why}")
        }
    }

    /**
     * 1323 · 保存后的索引回执：先只补这一张卡的 roleId，再从 `_index.json` 现取名单。
     * 取不到上下文就明确报「没刷出来」，不拿空名单冒充成功。
     */
    private fun indexRefresh(root: File, work: String, roleId: String): IndexRefreshView {
        val rebuilt = WorkScopeSelection.refreshIndexAfterCard(root, work, roleId)
        val roles = WorkScopeSelection.availableRoles(root, work)
        return IndexRefreshView(
            ok = rebuilt.state == IndexRebuildState.REBUILT && roleId in roles,
            addedRole = roleId.takeIf { rebuilt.state == IndexRebuildState.REBUILT && roleId in roles },
            roles = roles,
            detail = rebuilt.detail,
        )
    }

    /**
     * ⑧ 重开后一致：两次各自 new File（不复用对象），各取快照，逐字比。
     * 1320：两次读回后再各算一张**卡值摘要**（值来自磁盘），摘要也逐项比——
     * 「同 seed、同 rev」不是看内存草稿，是看两次从卡文件读回来的同一份值。
     * 返回两次读数与摘要供 UI 显示、报告贴。
     */
    fun reloadTwice(rootPath: String, work: String, roleId: String): ReloadOutcome {
        val rel = com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate.cardRelPath(work, roleId)
        val first = CardLoopVerify.reloaded(File(rootPath), work, roleId)
            ?: return ReloadOutcome.Refused(CODE_RELOAD_MISSING, "第一次重开读不回卡")
        val snap1 = CardLoopVerify.snapshot(first)
        val second = CardLoopVerify.reloaded(File(rootPath), work, roleId)
            ?: return ReloadOutcome.Refused(CODE_RELOAD_MISSING, "第二次重开读不回卡")
        val snap2 = CardLoopVerify.snapshot(second)
        if (snap1 != snap2) {
            return ReloadOutcome.Refused(CODE_RELOAD_DIFF, "两次重开快照不同：$snap1 ≠ $snap2")
        }
        val summary1 = summaryOf(rel, CardLoopVerify.values(first), CardLoopVerify.metaParts(first))
        val summary2 = summaryOf(rel, CardLoopVerify.values(second), CardLoopVerify.metaParts(second))
        if (summary1.rows != summary2.rows || summary1.frozen != summary2.frozen) {
            return ReloadOutcome.Refused(
                CODE_RELOAD_DIFF,
                "两次读回的卡值不同：${summary1.line()} ≠ ${summary2.line()}",
            )
        }
        return ReloadOutcome.Same(snap1, snap2, CardLoopVerify.frozenLine(second), summary2)
    }

    /**
     * 1320 · 卡值摘要：**只吃读盘取回的原料**（[values]／[meta] 来自
     * [CardLoopVerify.values]／[CardLoopVerify.metaParts]，即 [CardLoopVerify.reloaded] 的卡），
     * 中文名取 SheetFields、生效性取字段路由（READ 才算生效）。UI 一个值都不自己算，
     * 缺值一律 [VALUE_MISSING]、不补「正常／默认」。
     */
    fun summaryOf(rel: String, values: Map<String, String>, meta: Map<String, String?>): CardValueSummary {
        val rows = SUMMARY_FIELD_IDS.map { id ->
            val f = SheetFields.field(id)
            CardValueRow(
                fieldId = id,
                cn = f.cn,
                value = values[id]?.takeIf { it.isNotBlank() } ?: VALUE_MISSING,
                effective = SheetConsumerTable.cell(id).route ==
                    com.example.zhengdao.baopu.state.cardloop.FieldRoute.READ,
            )
        }
        val frozen = META_ROWS.map { (key, cn) ->
            CardValueRow(
                fieldId = null,
                cn = cn,
                value = meta[key]?.takeIf { it.isNotBlank() } ?: VALUE_MISSING,
                effective = null,
            )
        }
        return CardValueSummary(rel, rows, frozen, VALUE_SOURCE_DISK)
    }

    /**
     * 身子状态与降级原因：UI 不自己算，一律问 660 装配层。
     *
     * 1324：**一次取数拿齐**。原来这里是 `feed()` 拿状态、再 `degradeReason(root, work, roleId)`
     * 拿原因——后者内部又完整 feed 一遍 ⇒ 一次界面读数做了两次取数（读卡两遍、facts 两遍、
     * 660 装配两遍）。现在只 feed 一次，状态与原因都从**同一份** [CalibrationBodySource.BodyFeed]
     * 推出：`hasState = feed.state != null`、原因走单参 [CalibrationBodySource.degradeReason]（纯映射）。
     *
     * [read] 是给「一次读取」这条判据留的计数缝：生产调用不传（默认就是
     * [CalibrationBodySource.feed]），判据传一个会计数的同签名函数。它不改变任何判定，
     * 也不构成第二条取数路径——本函数体里 `read(` 只出现一次。
     */
    fun bodyStatus(
        root: File,
        work: String,
        roleId: String,
        read: (File?, String?, String?) -> CalibrationBodySource.BodyFeed = CalibrationBodySource::feed,
    ): BodyStatus {
        val feed = read(root, work, roleId)
        return BodyStatus(
            hasState = feed.state != null,
            degrade = CalibrationBodySource.degradeReason(feed),
        )
    }
}

/** ③ 提案预览三态。 */
internal sealed interface ProposalView {
    data class Ready(
        val proposal: CardProposal,
        val draft: CardDraft,
        /** 给 UI 显示的那一行，seed 在里面。 */
        val previewLine: String,
    ) : ProposalView

    data class Refused(val code: String, val why: String) : ProposalView
}

/** ⑥⑦ 保存结果。[index] 是 1323 同一条链里的索引补录回执（成功才算走完）。 */
internal sealed interface SaveOutcome {
    data class Written(
        val rel: String,
        val revision: Int,
        val source: String,
        val index: IndexRefreshView = IndexRefreshView(false, null, emptyList(), "索引未刷新"),
    ) : SaveOutcome

    data class Refused(val code: String, val why: String) : SaveOutcome
}

/**
 * 1323 · 保存后索引回执：只展示真读到的名单，不把「没刷出来」说成成功。
 * [addedRole] 非空 ⇔ 新角色已经进 `_index.json` 且 `availableRoles` 能读到它。
 */
internal data class IndexRefreshView(
    val ok: Boolean,
    val addedRole: String?,
    val roles: List<String>,
    val detail: String,
) {
    fun line(): String =
        if (ok) "索引已补进 $addedRole（可发现角色：${roles.joinToString("、")}）"
        else "索引没刷出来：${detail.ifBlank { "新角色不在名单里" }}"
}

/**
 * 1323 · 第 2 步角色取值的纯判定：有当前角色就当默认值；没有就给现有角色下拉，
 * 同时留一句明确提示——空串不是「已经选好」，导航闸仍不放行。
 */
internal object RolePickFlow {
    const val HINT_PICK = "还没选当前角色：点下面已有角色，或手填一个新角色 id 再走下一步。"
    const val HINT_NONE = "这部作品还没有可发现角色：请手填一个新角色 id（留空不能走下一步）。"

    fun of(currentRole: String?, available: List<String>): RolePickView {
        val fromContext = com.example.zhengdao.baopu.state.workscope.WorkScopePaths.validRoleId(currentRole)
        val choices = (available + listOfNotNull(fromContext)).distinct().sorted()
        return RolePickView(
            roleId = fromContext.orEmpty(),
            choices = choices,
            hint = if (fromContext != null) null else if (choices.isEmpty()) HINT_NONE else HINT_PICK,
        )
    }
}

/** 第 2 步的三件可见事实：默认值、可选名单、无上下文时的提示。 */
internal data class RolePickView(
    val roleId: String,
    val choices: List<String>,
    val hint: String?,
)

/** ⑧ 重载结果（1320：带一张从磁盘读回的卡值摘要）。 */
internal sealed interface ReloadOutcome {
    data class Same(
        val first: String,
        val second: String,
        val frozen: String,
        /** 1320 · 卡值摘要：来源标 card:disk，UI 只渲染、不算值。 */
        val summary: CardValueSummary,
    ) : ReloadOutcome

    data class Refused(val code: String, val why: String) : ReloadOutcome
}

/** 身子状态（不把卡对象暴露给 UI）。 */
internal data class BodyStatus(val hasState: Boolean, val degrade: String)

/**
 * 1322②b ·「用生成器给一套」的三态（1271 已接线）。
 * [Ready] 带 13 区色值提议（UI 一键填入、用户仍可改）；[Absent] 是真 absence（如卡没基础肤色，不编默认色）；
 * [Refused] 带 code（版本／区表／左右相不一致等）。**不再有无条件的「未接线」态**。
 */
internal sealed interface ZoneGenState {
    data class Ready(val palette: com.example.zhengdao.baopu.state.cardgen.ZonePalette) : ZoneGenState
    data class Absent(val why: String) : ZoneGenState
    data class Refused(val code: String, val why: String) : ZoneGenState
}

/** 1322⑤ · 重抽 seed 的结果：原／新 seed ＋ 记账行 ＋ 一次新提议（同一份读数给 UI 与判据）。 */
internal data class RerollResult(
    val oldSeed: Long,
    val newSeed: Long,
    val ledgerLine: String,
    val view: ProposalView,
)
