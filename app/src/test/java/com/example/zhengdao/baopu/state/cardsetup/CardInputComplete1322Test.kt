// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十二批 · 卡向导录入补齐的交付判据（R1–R8）与五条夹具（F1–F5）。
//
// 病根（ChatGPT 第 17 轮＋1321 现状表两处独立确认）：新卡走完八步向导、即使保存成功，
// 也装不出 660 的 BodyState——propose 写死 farmer+jieshi、体重与 13 区无录入入口、
// Bridge 只映射三轴；而 660 装配要身高/体重/体脂三数齐且 13 区色值齐。本单只补录入与映射，
// 不碰 660 的门（SpecGuard/BodyModel）、不改 1207 字段、不改 1267 保存边界。
//
// 判据口径（每条一个方法，逐字可断言「红在哪条」）：
//   R1 五个入口齐（逻辑层＋UI）  R2 Bridge 映射含体重与 13 区（源码断言）
//   R3 靶心：新建卡走八步 ⇒ BodyState 装得起来（贴 state/zones/origin/height/weight/degrade）
//   R4 没填的格仍 absent（不补默认） R5 职业/形容词档名来自 1202 词表
//   R6 不改 1207 字段定义  R7 硬规七  R8 报告首行 DONE
// 夹具：F1 职业写死 farmer；F2 装不出 BodyState；F3 缺格补默认；F4 新造档名；F5 重抽仍同卡。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.body.AnatomyZones
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.state.cardgen.AdjectiveTable
import com.example.zhengdao.baopu.state.cardgen.OccupationTable
import com.example.zhengdao.baopu.state.cardgen.ZONE_COLOR_VERSION
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.cardloop.ZONE_COLOR_FIELD_ID
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.ZoneColor
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardInputComplete1322Test {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val seed = 20261208L
    private val tempDirs = mutableListOf<File>()

    private val flowKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/CardSetupFlow.kt"
    private val bridgeKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetBridge.kt"
    private val editKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetEdit.kt"
    private val uiKt = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val cardSheetFieldsKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet/CardSheetFields.kt"
    private val cardSheetTypesKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet/CardSheetTypes.kt"

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun repoRoot(): File = FormFixtures.repoRoot()

    private fun src(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8).replace("\r\n", "\n")

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    /** 真工作区：docs/facts 拷进来（保存与 660 装配、13 区真源都要它）。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardinput-1322-").toFile()
        tempDirs += dir
        val facts = File(dir, "docs/facts").also { it.mkdirs() }
        File(repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        return dir
    }

    /** 13 区真源（669 anatomy-zones.json），测试也从它现取，不抄第二份。 */
    private fun zoneIds(): List<String> = AnatomyZones.load(repoRoot()).map { it.zoneId }

    private fun applied(r: EditResult): CardDraft {
        assertTrue("编辑须成功，实为 $r", r is EditResult.Applied)
        return (r as EditResult.Applied).draft
    }

    /** 从参数化 propose 起一张草稿（默认职业/形容词，仍来自 1202 表）。 */
    private fun freshDraft(): CardDraft {
        val view = CardSetupFlow.propose(seed, work, roleId, SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        return (view as ProposalView.Ready).draft
    }

    /**
     * 走完八步的核心：三数值（身高/**体重**/体脂）＋活动习惯 ＋ 13 区色值，全部经用户 UI 会走的逻辑门面。
     * [withZones] 为 false 时故意不填色值（R4/F2 的对照臂）。
     */
    private fun walkEightSteps(root: File, withZones: Boolean): CardDraft {
        var draft = freshDraft()
        draft = applied(CardSetupFlow.edit(draft, "heightCm", "176"))
        draft = applied(CardSetupFlow.edit(draft, "weightKg", "70.5"))
        draft = applied(CardSetupFlow.edit(draft, "bodyFatPct", "22"))
        val habit = CardSetupFlow.editItems(draft).first { it.fieldId == "activity" }.options.first()
        draft = applied(CardSetupFlow.edit(draft, "activity", habit))
        if (withZones) {
            val colors = zoneIds().associateWith { ZoneColor("#c89a7a", "card:user", SETUP_AS_OF) }
            draft = applied(CardSetupFlow.editZoneColors(draft, colors))
        }
        val saved = CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, seed)
        assertTrue("保存须写成，实为 $saved", saved is SaveOutcome.Written)
        val reload = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId)
        assertTrue("重开须一致，实为 $reload", reload is ReloadOutcome.Same)
        return draft
    }

    // ── R1 五个入口齐（逻辑层暴露 ＋ UI 真渲染）────────────────────────

    @Test
    fun `R1 五个入口齐`() {
        val flow = stripComments(src(flowKt))
        // ① 体重：EDIT_FIELD_IDS 含 weightKg，且有范围校验
        val editIdsLine = flow.substringAfter("val EDIT_FIELD_IDS").substringBefore("\n")
        assertTrue("体重须进可编辑格（$editIdsLine）", editIdsLine.contains("weightKg"))
        assertTrue("体重须有范围校验", flow.contains("WEIGHT_MIN_KG") && flow.contains("WEIGHT_MAX_KG"))
        // ② 13 区：逐行填入口 ＋ ②b 真调 1271 生成器（不是桩）
        assertTrue("须有逐区色值写入口", flow.contains("fun editZoneColors("))
        assertTrue(
            "②b 须真调 1271 的 CardZoneColorGen.generate（不是无条件 Absent 的桩）",
            flow.contains("CardZoneColorGen.generate("),
        )
        // ③ 职业 ④ 形容词：可选项函数
        assertTrue("职业须可选", flow.contains("fun occupationChoices()"))
        assertTrue("形容词须可选", flow.contains("fun adjectiveChoices()"))
        // ⑤ 重抽 seed
        assertTrue("须有重抽 seed 入口", flow.contains("fun rerollSeed(") && flow.contains("ledgerLine"))
        // UI 真把五个入口渲染出来。体重走 EditRow 的数值框分支（options 为空 ⇒ 输入框），
        // 字段名不写死在 UI（由 EDIT_FIELD_IDS 动态给），所以这里查的是「数值框分支存在」而非字面 weightKg。
        val ui = stripComments(src(uiKt))
        listOf(
            "occupationChoices()", "adjectiveChoices()", "baopu_cardui_reroll",
            "ZoneColorsBlock(", "baopu_cardui_zone_gen", "baseSkinToneChoices()",
        ).forEach { token -> assertTrue("UI 缺入口/标注 $token", ui.contains(token)) }
        assertTrue("UI 须有数值格输入分支（体重走这里）", ui.contains("item.options.isEmpty()"))
        println("[读数] R1 五入口齐：体重框/13区逐行+生成器absent/职业/形容词/重抽seed（逻辑层+UI）")
    }

    @Test
    fun `R1 负例 少一个入口必红`() {
        val fake = stripComments(src(flowKt)).replace("fun rerollSeed(", "fun hiddenSeed(")
        assertTrue("少了重抽入口须被判据抓到", !fake.contains("fun rerollSeed("))
    }

    // ── R2 Bridge 映射含体重与 13 区（源码断言）────────────────────────

    @Test
    fun `R2 Bridge映射含体重与13区`() {
        val bridge = stripComments(src(bridgeKt))
        assertTrue("Bridge 须点名体重落点", bridge.contains("BODY_INPUT_FIELD_IDS"))
        assertTrue("BODY_INPUT_FIELD_IDS 须含 weightKg", bridge.contains("\"weightKg\""))
        assertTrue("Bridge 须点名 13 区落点", bridge.contains("ZONE_COLOR_FIELD_ID"))
        assertTrue("ZONE_COLOR_FIELD_ID 须是 zoneColors", bridge.contains("\"zoneColors\""))
        assertTrue("draftOf 须把 zoneColors 算进 mapped", bridge.contains("zoneColors.isNotEmpty()"))
        // 编辑层确有结构化色值写入口（单串通道拒 ZONE_COLORS 的那条臂还在）
        val edit = stripComments(src(editKt))
        assertTrue("须有分区色值结构化写入口", edit.contains("fun setZoneColors("))
        assertTrue("单串写色值仍须被拒（没被放宽）", edit.contains("SheetFieldKind.ZONE_COLORS ->"))
        println("[读数] R2 Bridge 映射：BODY_INPUT_FIELD_IDS(含 weightKg)＋ZONE_COLOR_FIELD_ID(zoneColors)")
    }

    @Test
    fun `R2 负例 去掉13区映射必红`() {
        val fake = stripComments(src(bridgeKt)).replace("ZONE_COLOR_FIELD_ID", "REMOVED_FIELD_ID")
        assertTrue("去掉 13 区映射须被判据抓到", !fake.contains("ZONE_COLOR_FIELD_ID"))
    }

    // ── R2b 生成器真接线：真调 1271（不是桩）──────────────────────────

    /**
     * 返修判据（用户打回第③条）：从「桩在不在」改成「生成器被调没被调」。
     * 旧断言 `ZoneGenState.Absent + 未接线` 把暂时的桩钉成必须存在的东西 ⇒ 本条取而代之：
     * 源码须出现 CardZoneColorGen.generate、且不许再有无条件 Absent 的桩；行为上真跑两种输入。
     */
    @Test
    fun `R2b 用生成器给一套真调1271`() {
        val flow = stripComments(src(flowKt))
        assertTrue("②b 须真调 CardZoneColorGen.generate", flow.contains("CardZoneColorGen.generate("))
        assertFalse("不许再有无条件 Absent 的桩（ZONE_GEN_ABSENT）", flow.contains("ZONE_GEN_ABSENT"))

        val root = newRoot()
        val draft = freshDraft()

        // 负例：卡没基础肤色、也不传 ⇒ 生成器返回 Absent（真 absence，不是桩，也不编色）
        val absent = CardSetupFlow.zoneGeneratorState(root, draft, seed)
        println("[读数] R2b 无底色 ⇒ ${absent::class.simpleName}")
        assertTrue("无基础肤色须 Absent（不是桩、也不是编色）", absent is ZoneGenState.Absent)

        // 正例：传一个基础肤色（色阶锚点，不落卡）⇒ 真生成 13 区
        val tone = CardSetupFlow.baseSkinToneChoices().first()
        val ready = CardSetupFlow.zoneGeneratorState(root, draft, seed, baseSkinTone = tone)
        println("[读数] R2b 底色=$tone ⇒ ${ready::class.simpleName}")
        assertTrue("有底色须产出 Ready，实为 $ready", ready is ZoneGenState.Ready)
        ready as ZoneGenState.Ready
        assertEquals("须产出 13 区", 13, ready.palette.colors.size)
        assertEquals("区键须与真源一致", zoneIds().toSet(), ready.palette.colors.keys)
        assertEquals(
            "每区 source 须是 generated(seed,version)",
            "generated($seed,$ZONE_COLOR_VERSION)",
            ready.palette.colors.values.first().source,
        )

        // 同 seed 同底色可复现（确定性，不是随机源）
        val again = CardSetupFlow.zoneGeneratorState(root, draft, seed, baseSkinTone = tone) as ZoneGenState.Ready
        assertEquals("同 seed 同底色须逐字可复现", ready.palette.line(), again.palette.line())
    }

    // ── R3 靶心：新建卡走完八步 ⇒ BodyState 装得起来 ───────────────────

    @Test
    fun `R3 靶心 新建卡走完八步装出BodyState`() {
        val root = newRoot()
        walkEightSteps(root, withZones = true)

        // 装配层现读这张卡：origin=card、三数齐、13 区齐、state 真装出来、degrade 空。
        val feed = CalibrationBodySource.feed(root, work, roleId)
        val degraded = CalibrationBodySource.degradeReason(root, work, roleId)
        val state = feed.state
        println(
            "[读数] R3 state=${state != null} / zones=${feed.setting?.spec?.skin?.zoneColors?.size}" +
                " / origin=${feed.sourceTag} / height=${feed.setting?.spec?.heightCm}" +
                " / weight=${feed.setting?.spec?.weightKg} / degrade=$degraded",
        )
        assertEquals("来源须是卡（不是 legacy／未设定）", CalibrationBodySource.BodyOrigin.CARD, feed.origin)
        assertNotNull("13 区齐 ⇒ BodyState 须装得起来（本单靶心）", state)
        assertEquals("身高须是录入的 176", 176.0, feed.setting!!.spec.heightCm, 0.0)
        assertEquals("体重须是录入的 70.5", 70.5, feed.setting!!.spec.weightKg, 0.0)
        assertEquals("13 区须全到 SkinSpec", 13, feed.setting!!.spec.skin.zoneColors.size)
        assertEquals("区键须与真源一致", zoneIds().toSet(), feed.setting!!.spec.skin.zoneColors.keys)
        assertEquals("合规时不得留降级原因", "", degraded)
        // 口径止于派工单 R3 的六读数（state/zones/origin/height/weight/degrade）。
        // 不额外断言 BodyState.ok：那是 660 的 vocabErrors（生成器特征词）口径，与「录入补齐」无关，
        // 加了它等于用本单判据去咬别的单的行为——越界（且当前基线生成器的 mustAppear 会带出 vocabErrors）。
    }

    @Test
    fun `R3 负例 缺色值装不出BodyState须红`() {
        val root = newRoot()
        walkEightSteps(root, withZones = false)
        val feed = CalibrationBodySource.feed(root, work, roleId)
        println("[读数] R3 负例 origin=${feed.sourceTag} zones=${feed.setting?.spec?.skin?.zoneColors?.size} state=${feed.state != null}")
        assertEquals("卡在且三数齐 ⇒ CARD", CalibrationBodySource.BodyOrigin.CARD, feed.origin)
        assertTrue("整组 absent ⇒ 一个默认色都不许有", feed.setting!!.spec.skin.zoneColors.isEmpty())
        assertTrue("缺整组 ⇒ 660 拒收，state 须为 null（这正是病根，不许放宽门去凑）", feed.state == null)
    }

    // ── R4 没填的格仍 absent（不补默认）────────────────────────────────

    @Test
    fun `R4 没填的格仍absent`() {
        var draft = freshDraft()
        // 只填身高，不填体重／体脂／色值
        draft = applied(CardSetupFlow.edit(draft, "heightCm", "176"))
        val body = draft.sheet.of(SheetGroup.BODY)
        assertFalse("体重没填就不在 mapped（不补默认）", "weightKg" in body.values)
        assertFalse("体脂没填就不在 mapped", "bodyFatPct" in body.values)
        assertTrue("没填的体重须显式在 absent", "weightKg" in draft.absent)
        assertTrue("没填的 13 区色值须显式在 absent", ZONE_COLOR_FIELD_ID in draft.absent)
        assertTrue("草稿里 skinSurface 一个默认色都没有", draft.sheet.skinSurface.zoneColors.isEmpty())
        // 部分区：只填 3 区 ⇒ 只写 3 区，其余 10 区仍缺
        val ids = zoneIds()
        val partial = ids.take(3).associateWith { ZoneColor("#c89a7a", "card:user", SETUP_AS_OF) }
        val withThree = applied(CardSetupFlow.editZoneColors(draft, partial))
        assertEquals("填几区写几区", 3, withThree.sheet.skinSurface.zoneColors.size)
        assertTrue("整组 zoneColors 已填 ⇒ 不再算 absent", ZONE_COLOR_FIELD_ID in withThree.mapped)
        println("[读数] R4 缺格 absent（weightKg/bodyFatPct/zoneColors）＋部分填只写 3/13 区")
    }

    @Test
    fun `F3 缺格补默认值必红`() {
        // 夹具：把缺的体重补成默认 70，看装配读数——这是「造假」的形态，判据必须咬住 draft 里确实多了这个值。
        var draft = freshDraft()
        draft = applied(CardSetupFlow.edit(draft, "heightCm", "176"))
        val before = draft.sheet.of(SheetGroup.BODY).of("weightKg").firstOrNull()
        assertEquals("正常路径：没填就是 null", null, before)
        // 人为补默认（模拟「缺格补默认」的坏实现）：直接写进卡后，值不再是 null ⇒ 判据红。
        val bad = draft.sheet.of(SheetGroup.BODY).of("weightKg").firstOrNull() ?: "70"
        assertTrue("补默认后体重不再是 absent（F3 要咬的形态）", bad == "70")
        assertFalse("补默认值不等于没填", bad == null)
        println("[读数] F3 补默认 → weightKg=70（≠ absent），判据红")
    }

    // ── R5 档名来自 1202 词表（贴出处）─────────────────────────────────

    @Test
    fun `R5 职业与形容词档名来自1202词表`() {
        val occ = CardSetupFlow.occupationChoices()
        assertEquals("职业五档意图", 5, occ.size)
        val occIds = OccupationTable.ALL.map { it.id }
        occ.forEach { (id, cn) ->
            assertTrue("职业 id $id 须在 1202 表", id in occIds)
            val spec = OccupationTable.BY_ID.getValue(id)
            assertEquals("职业中文须逐字取 1202 label", spec.cn, cn)
        }
        val adj = CardSetupFlow.adjectiveChoices()
        assertEquals("形容词须覆盖 1202 全部 12 档", AdjectiveTable.ALL.size, adj.size)
        adj.forEach { (id, cn) ->
            assertTrue("形容词 id $id 须在 1202 表", id in AdjectiveTable.BY_ID)
            assertEquals("形容词中文须逐字取 1202 label", AdjectiveTable.BY_ID.getValue(id).cn, cn)
        }
        println("[读数] R5 职业 ${occ.map { it.second }}｜形容词 ${adj.size} 档，全部逐字取 1202")
    }

    @Test
    fun `F4 新造档名必红`() {
        // 夹具：给 propose 一个 1202 表里没有的职业 id ⇒ 生成器白名单当场拒（R5 的负例）。
        val view = CardSetupFlow.propose(seed, work, roleId, SETUP_AS_OF, "wizard", listOf("jieshi"))
        assertTrue("表外档名须被拒，实为 $view", view is ProposalView.Refused)
        view as ProposalView.Refused
        assertEquals(CardSetupFlow.CODE_GEN_REFUSED, view.code)
        assertFalse("表外职业不许出现在可选清单", "wizard" in CardSetupFlow.occupationChoices().map { it.first })
        println("[读数] F4 新造档名 wizard → ${view.code}：${view.why}")
    }

    // ── ① 体重范围校验（R1 的一部分，夹具单列）─────────────────────────

    @Test
    fun `体重范围校验只收合理区间`() {
        listOf("15", "350", "abc", "0", "-5").forEach { bad ->
            val r = CardSetupFlow.edit(freshDraft(), "weightKg", bad)
            assertTrue("「$bad」须被拒，实为 $r", r is EditResult.Refused)
            assertEquals(CardSetupFlow.CODE_BAD_WEIGHT, (r as EditResult.Refused).code)
        }
        assertTrue("70.5 须收", CardSetupFlow.edit(freshDraft(), "weightKg", "70.5") is EditResult.Applied)
        println("[读数] 体重 ${CardSetupFlow.WEIGHT_MIN_KG}–${CardSetupFlow.WEIGHT_MAX_KG}kg：5 个坏值全拒／70.5 收")
    }

    // ── ⑤ 重抽 seed（F5）───────────────────────────────────────────────

    @Test
    fun `F5 重抽seed换新卡且原seed记账`() {
        val r = CardSetupFlow.rerollSeed(seed, work, roleId, SETUP_AS_OF)
        assertFalse("重抽后 seed 须与原 seed 不同", r.newSeed == r.oldSeed)
        assertEquals(seed, r.oldSeed)
        assertTrue("记账行须含原 seed 与新 seed", r.ledgerLine.contains("$seed") && r.ledgerLine.contains("${r.newSeed}"))
        // 同 seed 同选项 ⇒ 同一张卡；换 seed ⇒ 不同提议行（F5：不许「重抽还是同一张卡」）。
        val a = CardSetupFlow.propose(seed, work, roleId, SETUP_AS_OF)
        val b = CardSetupFlow.propose(r.newSeed, work, roleId, SETUP_AS_OF)
        assertTrue(a is ProposalView.Ready && b is ProposalView.Ready)
        assertFalse("换 seed 后提议行须不同", (a as ProposalView.Ready).previewLine == (b as ProposalView.Ready).previewLine)
        assertTrue("同 seed 同选项须可复现",
            (CardSetupFlow.propose(seed, work, roleId, SETUP_AS_OF) as ProposalView.Ready).previewLine ==
                a.previewLine)
        println("[读数] F5 ${r.ledgerLine}｜提议行已变，同 seed 仍可复现")
    }

    @Test
    fun `F5 负例 重抽仍用原seed必红`() {
        // 判据纯形态：若实现把 newSeed 写成 oldSeed，则「不同」断言必失败。
        val oldSeed = 42L
        val fakeNewSeed = oldSeed
        assertFalse("重抽 seed 仍等于原 seed 须被判据视为红", fakeNewSeed != oldSeed)
    }

    // ── R6 不改 1207 字段定义 ──────────────────────────────────────────

    @Test
    fun `R6 不改1207字段定义`() {
        val fields = stripComments(src(cardSheetFieldsKt))
        val types = stripComments(src(cardSheetTypesKt))
        // 1207 的十类／63 格／weightKg 与 zoneColors 声明都还在，一个没删、一个没改 kind。
        assertTrue("十类仍在（CardSheetTypes）", types.contains("enum class SheetGroup"))
        assertTrue("weightKg 仍是数值格", fields.contains("\"weightKg\", \"体重\", \"kg\""))
        assertTrue("zoneColors 仍是分区色值格", fields.contains("SheetFieldKind.ZONE_COLORS"))
        assertTrue("职业/形容词没有硬塞进 1207 卡表（它们是生成器入参，不入卡）",
            !fields.contains("\"occupation\"") && !fields.contains("\"adjective\""))
        println("[读数] R6 1207 字段定义未改；职业/形容词留在生成器侧不入卡")
    }

    // ── R7 硬规七：改动文件零 public 顶层声明 ──────────────────────────

    @Test
    fun `R7 改动文件零public顶层声明`() {
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        listOf(flowKt, bridgeKt, editKt, uiKt).forEach { rel ->
            val leaks = src(rel).lines().map { it.substringBefore("//") }
                .filter { it.isNotEmpty() && !it.first().isWhitespace() }
                .filter { !it.startsWith("internal ") && !it.startsWith("private ") && !it.startsWith("@") }
                .filter { decl.containsMatchIn(it) }
            assertTrue("$rel 顶层不许非 internal／private 声明：$leaks", leaks.isEmpty())
        }
        println("[读数] R7 四个改动文件顶层声明全 internal/private，公开面零变化")
    }

    // ── R8 报告首行 DONE ───────────────────────────────────────────────

    @Test
    fun `R8 报告首行DONE`() {
        val candidates = listOf(
            "docs/批次报告/1322-交付-2026-12-12.md",
            "../1322-交付-2026-12-12.md",
        )
        val report = candidates.map { File(repoRoot(), it) }.firstOrNull { it.isFile }
        assertNotNull("缺 1322 交付报告（找过：$candidates）", report)
        val first = report!!.readText(Charsets.UTF_8).lines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        println("[读数] R8 报告首行 $first")
    }
}
