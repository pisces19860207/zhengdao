// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十二批 · 13 区色值「来源与确认」两件事的交付判据（R1–R7）与四条夹具（F1–F4）。
//
// 病根（开工前只读核实＋真跑）：1322 把 1271 的生成器接进向导后，UI 与 CardSetupFlow.editZoneColors
// 两处都把整组色值写死成 `card:user` ⇒ 用户一个 hex 都没手输，卡里也记成「用户手填」。
// 本单只改「怎么标来源、怎么记确认」，不改 1260 的 13 区结构，不改 1271 的生成算法。
//
// 判据口径（每条一个方法，逐字可断言「红在哪条」）：
//   R1 卡里两个事实都在（原始来源 + acceptedByUser；源码断言＋真卡读数）
//   R2 生成器产的值不再标 card:user（用例：生成即写入 ⇒ 来源=generated）
//   R3 改过的那几区标 user(edited)、其余保持 generated（用例＋贴读数）
//   R4 撤回仍能区分生成批与手填格（1271 的批次撤回＋用户改过的那一区不抢）
//   R5 不改 1260 的 13 区结构 / 不改 1271 的生成算法（源码锚点）
//   R6 硬规七（改动文件零 public 顶层声明）
//   R7 报告首行 DONE
// 夹具：F1 生成值仍标 card:user；F2 只留一个事实；F3 改一区却整组标 user；F4 撤回把用户改的也撤。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.ReportFixtures

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardgen.ZONE_COLOR_VERSION
import com.example.zhengdao.baopu.state.cardgen.ZoneColorFlow
import com.example.zhengdao.baopu.state.cardgen.ZoneColorLedger
import com.example.zhengdao.baopu.state.cardgen.ZoneContext
import com.example.zhengdao.baopu.state.cardgen.ZoneGrantStatus
import com.example.zhengdao.baopu.state.cardgen.ZoneLandResult
import com.example.zhengdao.baopu.state.cardgen.ZoneLedgerLoad
import com.example.zhengdao.baopu.state.cardgen.ZoneAuthResult
import com.example.zhengdao.baopu.state.cardgen.ZoneUndoResult
import com.example.zhengdao.baopu.state.cardgen.WorkEra
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.CardSheetBridge
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetClassState
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.ZoneColor
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneColorSource1342Test {

    private val work = "作品丁"
    private val roleId = "沈砚"
    private val seed = 20261208L
    private val asOf = "2026-12-13"
    private val tempDirs = mutableListOf<File>()

    private val flowKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/CardSetupFlow.kt"
    private val provKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/ZoneColorProvenance.kt"
    private val editKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetEdit.kt"
    private val uiKt = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val typesKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet/CardSheetTypes.kt"
    private val saveKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetSave.kt"
    private val specKt = "app/src/main/java/com/example/zhengdao/baopu/state/form/HumanBodySpec.kt"
    private val genTypesKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardgen/CardZoneColorTypes.kt"

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun repoRoot(): File = FormFixtures.repoRoot()

    private fun src(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8).replace("\r\n", "\n")

    private fun zoneIds(): List<String> = FormFixtures.zones.zones.map { it.zoneId }

    private fun applied(r: EditResult): CardDraft {
        assertTrue("编辑须成功，实为 $r", r is EditResult.Applied)
        return (r as EditResult.Applied).draft
    }

    /** 真工作区：docs/facts 拷进来（13 区真源 anatomy-zones.json 与生成器输入都要它，与 1322 同一夹具）。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("zonesrc-1342-").toFile()
        tempDirs += dir
        val facts = File(dir, "docs/facts").also { it.mkdirs() }
        File(repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        return dir
    }

    private fun freshDraft(): CardDraft {
        val view = CardSetupFlow.propose(seed, work, roleId, SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        return (view as ProposalView.Ready).draft
    }

    /** 三数齐＋活动习惯（与 1322 的八步同一条路），只为让保存口的整卡判据过得去。 */
    private fun draftWithNumbers(): CardDraft {
        var d = freshDraft()
        d = applied(CardSetupFlow.edit(d, "heightCm", "176"))
        d = applied(CardSetupFlow.edit(d, "weightKg", "70.5"))
        d = applied(CardSetupFlow.edit(d, "bodyFatPct", "22"))
        val habit = CardSetupFlow.editItems(d).first { it.fieldId == "activity" }.options.first()
        return applied(CardSetupFlow.edit(d, "activity", habit))
    }

    /** 真调 1271 生成器拿一套 13 区（基础肤色作色阶锚点，不落卡）。 */
    private fun suggestion(root: File, draft: CardDraft): Map<String, ZoneColor> {
        val tone = CardSetupFlow.baseSkinToneChoices().first()
        val st = CardSetupFlow.zoneGeneratorState(root, draft, seed, baseSkinTone = tone)
        assertTrue("生成器须给出 Ready，实为 $st", st is ZoneGenState.Ready)
        return (st as ZoneGenState.Ready).palette.colors
    }

    private fun cardJson(root: File): String =
        File(root, CardSheetTemplate.cardRelPath(work, roleId)).readText(Charsets.UTF_8)

    private fun loadedSheet(root: File): CharacterSheet =
        (CardSheetPort.load(root, work, roleId) as SheetLoadResult.Loaded).sheet

    // ── 纯判据（正例／负例共用，F1–F4 靠它咬）──────────────────────────────

    /**
     * R1 的纯判据：写卡链上必须同时有「原始来源」与「用户确认」两个落点。
     *
     * 只看字面会恒真（注释里写一句也算），所以剥注释后核**调用点**与**常量**：
     * 逐区打来源的那一步（`ZoneColorProvenance.accepted(`）＋ 确认标记常量（`acceptedByUser`）
     * ＋ 落卡走的是「保留逐区 source」的新口。生成器标签是否逐字沿用 1271，另有更强的行为断言：
     * R2 断言卡里逐字等于 `generated(seed,ver)+acceptedByUser`，比扫源码更硬。
     */
    private fun r1Violations(flow: String, prov: String): List<String> {
        val f = stripComments(flow)
        val p = stripComments(prov)
        val out = ArrayList<String>()
        if (!f.contains("ZoneColorProvenance.accepted(")) out += "写卡链里没有逐区打来源的调用点（原始来源）"
        if (!p.contains("\"acceptedByUser\"")) out += "没有用户确认标记 acceptedByUser"
        if (!f.contains("CardSheetEdit.setZoneColorsTagged(")) out += "落卡仍走整组一个 source 的旧口"
        return out
    }

    /** 剥注释：只留代码，免「注释里写了一句」把判据喂成恒真。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    /** R2 的纯判据：生成器给的区不许留 card:user，且必须逐字带 generated(。 */
    private fun r2Violations(colors: Map<String, ZoneColor>): List<String> {
        val out = ArrayList<String>()
        colors.forEach { (zone, c) ->
            if (!c.source.startsWith("generated(")) out += "区 $zone 的来源不是 generated(：${c.source}"
            if (c.source.startsWith(ZoneColorProvenance.TAG_TYPED)) out += "区 $zone 仍标 card:user"
        }
        return out
    }

    /** R3 的纯判据：被改的区必须 user(edited)，其余必须仍是生成批标签。 */
    private fun r3Violations(colors: Map<String, ZoneColor>, edited: Set<String>): List<String> {
        val out = ArrayList<String>()
        colors.forEach { (zone, c) ->
            val facts = ZoneColorProvenance.factsOf(c.source)
            if (zone in edited) {
                if (!facts.editedByUser) out += "改过的区 $zone 没标 user(edited)：${c.source}"
            } else if (facts.editedByUser || facts.acceptedTag == null) {
                out += "没改的区 $zone 不再标 generated：${c.source}"
            }
            if (!facts.acceptedByUser) out += "区 $zone 缺用户确认标记：${c.source}"
        }
        return out
    }

    /** R4 的纯判据：撤回之后，用户改过的那一区必须还在，且来源仍归用户。 */
    private fun r4Violations(after: Map<String, ZoneColor>, editedZone: String): List<String> {
        val out = ArrayList<String>()
        val kept = after[editedZone] ?: return listOf("用户改过的区 $editedZone 被撤回了")
        val facts = ZoneColorProvenance.factsOf(kept.source)
        if (!facts.editedByUser) out += "留下的区来源不是用户改过：${kept.source}"
        return out
    }

    // ── R1 两个事实都在 ────────────────────────────────────────────────

    @Test
    fun `R1 卡里原始来源与用户确认两件事都在`() {
        val v = r1Violations(src(flowKt), src(provKt))
        assertTrue("R1 写卡链缺事实：$v", v.isEmpty())

        // 真卡读数：生成即写入 ⇒ 每区都带 generated(seed,ver) 与 acceptedByUser。
        val root = newRoot()
        var draft = draftWithNumbers()
        val sug = suggestion(root, draft)
        draft = applied(CardSetupFlow.editZoneColors(draft, CardSetupFlow.zoneColorsForWrite(sug, sug.mapValues { it.value.hex })))
        CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, seed)
        val json = cardJson(root)
        val row = sug.keys.first()
        println("[读数] R1 卡里 $row 那条=${json.substringAfter("\"$row\": ").substringBefore("}")}")
        assertTrue("卡里须有原始来源 generated(", json.contains("\"source\": \"generated($seed,$ZONE_COLOR_VERSION)+acceptedByUser\""))
        assertTrue("卡里须有用户确认", json.contains("+acceptedByUser"))
    }

    @Test
    fun `F2 只留一个事实必红`() {
        // 夹具：把「确认」那一半从写卡链里拿掉／把「来源」那一半拿掉，R1 判据都必须红。
        val flow = src(flowKt)
        val prov = src(provKt)
        val noAccepted = r1Violations(flow, prov.replace("\"acceptedByUser\"", "…"))
        assertTrue("只有来源、没有确认 ⇒ 须红，实为 $noAccepted", noAccepted.any { it.contains("没有用户确认标记") })
        val noSource = r1Violations(flow.replace("ZoneColorProvenance.accepted(", "…("), prov)
        assertTrue("只有确认、没有来源 ⇒ 须红，实为 $noSource", noSource.any { it.contains("来源") })
        println("[读数] F2 缺确认=${noAccepted.first()}｜缺来源=${noSource.first()}")
    }

    // ── R2 生成的值不再标 card:user ─────────────────────────────────────

    @Test
    fun `R2 生成即写入来源是generated不是card_user`() {
        val root = newRoot()
        var draft = draftWithNumbers()
        val sug = suggestion(root, draft)
        val colors = CardSetupFlow.zoneColorsForWrite(sug, sug.mapValues { it.value.hex })
        assertEquals("13 区都该写进来", 13, colors.size)
        val v = r2Violations(colors)
        assertTrue("R2 红：$v", v.isEmpty())
        draft = applied(CardSetupFlow.editZoneColors(draft, colors))
        assertFalse("草稿里不许有任何 card:user", draft.sheet.skinSurface.zoneColors.values.any { it.source.startsWith("card:user") })
        CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, seed)
        assertFalse("落盘后卡里不许残留 card:user", cardJson(root).contains("\"source\": \"card:user\""))
        println("[读数] R2 13 区 source=${colors.values.first().source}｜卡里 card:user 残留=0")
    }

    @Test
    fun `F1 生成值仍标card_user必红`() {
        val root = newRoot()
        val draft = draftWithNumbers()
        val sug = suggestion(root, draft)
        // 夹具（1322 的旧形态）：整组盖成 card:user。
        val bad = sug.mapValues { ZoneColor(it.value.hex, "card:user", SETUP_AS_OF) }
        val v = r2Violations(bad)
        assertTrue("整组标 card:user 须被判据咬住", v.any { it.contains("仍标 card:user") })
        println("[读数] F1 ${v.first()}")
    }

    // ── R3 改过的那几区 ────────────────────────────────────────────────

    @Test
    fun `R3 改一区标user_edited其余保持generated`() {
        val root = newRoot()
        var draft = draftWithNumbers()
        val sug = suggestion(root, draft)
        val ids = sug.keys.toList()
        val editedZone = ids[2]
        val texts = sug.mapValues { it.value.hex }.toMutableMap()
        texts[editedZone] = differentHex(sug.getValue(editedZone).hex)

        val colors = CardSetupFlow.zoneColorsForWrite(sug, texts)
        val v = r3Violations(colors, setOf(editedZone))
        assertTrue("R3 红：$v", v.isEmpty())
        assertEquals("改过的那一区标 user(edited)+acceptedByUser", "user(edited)+acceptedByUser", colors.getValue(editedZone).source)
        assertEquals(
            "其余 12 区仍是生成批标签",
            "generated($seed,$ZONE_COLOR_VERSION)+acceptedByUser",
            colors.getValue(ids[0]).source,
        )
        draft = applied(CardSetupFlow.editZoneColors(draft, colors))
        CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, seed)
        val reloaded = loadedSheet(root).skinSurface.zoneColors
        assertEquals("落盘后改过的区仍是 user(edited)", "user(edited)+acceptedByUser", reloaded.getValue(editedZone).source)
        println("[读数] R3 改过=$editedZone→${colors.getValue(editedZone).source}｜其余=${colors.getValue(ids[0]).source}")
    }

    @Test
    fun `F3 改一区却整组标user必红`() {
        val root = newRoot()
        val draft = draftWithNumbers()
        val sug = suggestion(root, draft)
        val editedZone = sug.keys.toList()[1]
        // 夹具：实现把整组都当「用户改过」⇒ 没改的 12 区也丢了生成批标签。
        val bad = sug.mapValues { ZoneColor(it.value.hex, "user(edited)+acceptedByUser", SETUP_AS_OF) }
        val v = r3Violations(bad, setOf(editedZone))
        assertTrue("整组标 user 须被判据咬住", v.count { it.contains("不再标 generated") } == 12)
        println("[读数] F3 ${v.first()}")
    }

    // ── R4 撤回仍能区分生成批与手填格 ──────────────────────────────────

    @Test
    fun `R4 撤回保留用户改过的那一区`() {
        val root = newRoot()
        // 先按 1271 的路落一批（账本里有批次，才能撤）。
        val card = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        card.parentFile?.mkdirs()
        card.writeText(textForGeneration())
        val ctx = ZoneContext(work, roleId)
        val token = (ZoneColorFlow.authorize(root, ctx, seed, ZONE_COLOR_VERSION, asOf) as ZoneAuthResult.Granted).token
        val land = ZoneColorFlow.land(root, ctx, seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        assertTrue("1271 落卡须写成，实为 $land", land is ZoneLandResult.Written)
        val batchId = (land as ZoneLandResult.Written).batchId
        val batchColors = land.palette.colors
        val editedZone = batchColors.keys.toList().first()

        // 用户在向导里把这一区改成另一个 hex，并保存（新的 revision）。
        // 草稿只带 zoneColors：承 1260／1207 的路由闸只许「有读者的格」进卡，整卡草稿会被 SAVE-ROUTE 拒
        // （1271 的 patchSheet 同一理由），所以这里照它的形状造一张只补色值的草稿。
        val texts = batchColors.mapValues { it.value.hex }.toMutableMap()
        texts[editedZone] = differentHex(batchColors.getValue(editedZone).hex)
        val colors = CardSetupFlow.zoneColorsForWrite(batchColors, texts)
        val patch = CharacterSheet.empty(work, roleId).copy(
            skinSurface = SheetClass(SheetGroup.SKIN_SURFACE, SheetClassState.SET, emptyMap(), null, colors),
        )
        val draft0: CardDraft = CardSheetBridge.draftOf(patch, seed, ZONE_COLOR_VERSION)
        val withEdit = applied(CardSetupFlow.editZoneColors(draft0, colors))
        val saved = CardSetupFlow.save(root, withEdit, Grant.CONFIRMED, SETUP_AS_OF, seed)
        assertTrue("改过的区须真写进卡，实为 $saved", saved is SaveOutcome.Written)

        val undo = ZoneColorFlow.undo(root, ctx, batchId, asOf)
        assertTrue("撤回须成功，实为 $undo", undo is ZoneUndoResult.Done)
        val after = loadedSheet(root).skinSurface.zoneColors
        val v = r4Violations(after, editedZone)
        assertTrue("R4 红：$v", v.isEmpty())
        assertEquals("只留用户改过的那一区", 1, after.size)
        assertEquals("批次授权须已 revoked", ZoneGrantStatus.REVOKED,
            (ZoneColorLedger.load(root, work, roleId) as ZoneLedgerLoad.Ok).ledger.grant(batchId)!!.status)
        println("[读数] R4 撤回后剩 ${after.size} 区：$editedZone=${after.getValue(editedZone).source}；被撤 ${13 - after.size} 区")
    }

    @Test
    fun `F4 撤回把用户改过的也撤必红`() {
        // 夹具：模拟「撤回只按区名清、不比对值」的坏实现——用户改过的那一区也消失。
        val bad = mapOf<String, ZoneColor>()
        val v = r4Violations(bad, "mons")
        assertTrue("用户改过的区被撤走须被判据咬住", v.any { it.contains("被撤回") })
        println("[读数] F4 ${v.first()}")
    }

    /** 归一换行后核内容锚（工作树 CRLF／库存 LF 都成立；锚点须恰出现一次）。 */
    private fun anchorOk(rel: String, vararg anchors: String) {
        val text = src(rel)
        anchors.forEach { a -> ContentAnchor.violations(text, a).forEach { throw AssertionError("$rel：$it") } }
    }

    // ── R5 不改 1260 结构 / 不改 1271 生成算法 ─────────────────────────

    @Test
    fun `R5 1260结构与1271算法未改`() {
        // 1260：13 区仍是 Map<String, ZoneColor>，卡 JSON 仍三件 hex／source／asOf。
        anchorOk(typesKt, "val zoneColors: Map<String, ZoneColor> = emptyMap(),")
        anchorOk(saveKt, "quoted(zone) + \": {\\\"hex\\\": \"")
        // ZoneColor 仍**恰好三件**（多一个字段就是改 1260 结构）。
        anchorOk(
            specKt,
            "data class ZoneColor(\n    val hex: String,\n    val source: String,\n    val asOf: String,\n)",
        )
        // 1271：每区 source 的逐字形状与生成器版本一个字都没动。
        anchorOk(genTypesKt, "internal fun zoneSourceTag(seed: Long, version: String): String = \"generated(\$seed,\$version)\"")
        assertEquals("生成器版本仍 1.0.0", "1.0.0", ZONE_COLOR_VERSION)
        println("[读数] R5 1260 三件不变｜1271 zoneSourceTag 逐字不变｜ZONE_COLOR_VERSION=$ZONE_COLOR_VERSION")
    }

    // ── R6 硬规七 ──────────────────────────────────────────────────────

    @Test
    fun `R6 改动文件零public顶层声明`() {
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        listOf(flowKt, provKt, editKt, uiKt).forEach { rel ->
            val leaks = src(rel).lines().map { it.substringBefore("//") }
                .filter { it.isNotEmpty() && !it.first().isWhitespace() }
                .filter { !it.startsWith("internal ") && !it.startsWith("private ") && !it.startsWith("@") }
                .filter { decl.containsMatchIn(it) }
            assertTrue("$rel 顶层不许非 internal／private 声明：$leaks", leaks.isEmpty())
        }
        println("[读数] R6 四个改动文件顶层声明全 internal/private，公开面零变化")
    }

    // ── R7 报告首行 DONE ───────────────────────────────────────────────

    @Test
    fun `R7 报告首行DONE`() {
        val rel = "docs/批次报告/1342-交付-2026-12-13.md"
        val report = File(repoRoot(), rel)
        assertTrue("缺 1342 交付报告：$rel", report.isFile)
        // 1340 收口：首行判定走同一条生产断言（只认 DONE 或 DONE 起头；DONE? 必红）。
        val first = ReportFixtures.assertDoneFirstLine(report)
        println("[读数] R7 报告首行 ${first.take(60)}")
    }

    /** 换一个 hex：只改末位字符，保证与原值不同、且仍是合法十六进制（避免「改了个一样的值」假绿）。 */
    private fun differentHex(hex: String): String {
        val last = hex.last().lowercaseChar()
        return hex.dropLast(1) + if (last == 'a') "b" else "a"
    }

    /** 一张只填生成所需四格的卡（照 1271 夹具同一形状，不另造卡模板）。 */
    private fun textForGeneration(): String {
        var text = CardSheetTemplate.emptyCardJson(work, roleId)
        text = text.replace(
            "\"identity\": {\"state\": \"absent\"}",
            "\"identity\": {\"state\": \"set\", \"roleId\": \"$roleId\", \"name\": \"$roleId\", \"ageBand\": \"中年\"}",
        )
        text = text.replace("\"skinSurface\": {\"state\": \"absent\"}", "\"skinSurface\": {\"state\": \"set\", \"baseSkinTone\": \"麦色\"}")
        text = text.replace("\"body\": {\"state\": \"absent\"}", "\"body\": {\"state\": \"set\", \"bodyFatPct\": \"22\"}")
        text = text.replace("\"habits\": {\"state\": \"absent\"}", "\"habits\": {\"state\": \"set\", \"activity\": \"久坐\"}")
        return text
    }
}
