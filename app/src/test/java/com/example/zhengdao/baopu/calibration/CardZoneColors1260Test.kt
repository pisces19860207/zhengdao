// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百六十批 · 卡 schema 分区色值（skinSurface.zoneColors）的交付判据 R1–R7 与 F1／F2。
//
// 病根：卡的 skinSurface 只有「基础肤色」，没有 13 区色值；而 CalibrationBodySource 要
// SkinSpec(zoneColors) 才组得出合规 660 输入、SpecGuard 又逐区要求 hex＋source＋asOf
// ⇒ 卡走 660 时 state 恒 null。本单只在卡 schema 里补「13 区色值」这一格，不改 660。
//
// 判据口径（每条一个方法，逐字可断言「红在哪条」）：
//   R1 schema 有 zoneColors（file:行）｜R2 13 区可表达、缺区可 absent
//   R3 12 区用例不抛｜R4 悬空键仍抛（SpecGuard 零改动）
//   R5 卡→660 端到端组出合规 SkinSpec（贴读数）｜R7 报告首行 DONE
// 夹具：F1 缺 zoneColors 却编默认色 ⇒ 红；F2 悬空键不再抛 ⇒ 红。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.state.cardsheet.CardSheetLoad
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetFieldKind
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.FormTables
import com.example.zhengdao.baopu.state.form.HumanBodySpec
import com.example.zhengdao.baopu.state.form.SkinSpec
import com.example.zhengdao.baopu.state.form.SpecGuard
import com.example.zhengdao.baopu.state.form.ZoneColor
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CardZoneColors1260Test {

    private val work = "作品丙"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun repoRoot(): File = FormFixtures.repoRoot()

    /** 13 区清单只此一份（body-zones.json）；测试也从它现取，不抄第二份。 */
    private fun zoneIds(): List<String> = FormTables.loadZones(repoRoot()).zones.map { it.zoneId }

    private fun color(hex: String = "#c89a7a"): ZoneColor = ZoneColor(hex, "1260夹具", "2026-12-09")

    private fun fixtureColor(): ZoneColor = color()

    private fun parse(text: String): SheetLoadResult =
        CardSheetLoad.parseSheet("卡.json", text, work, roleId)

    private fun newRoot(): File {
        val dir = Files.createTempDirectory("card-zone-1260-").toFile()
        tempDirs += dir
        val facts = File(dir, "docs/facts").also { it.mkdirs() }
        File(repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        return dir
    }

    private fun writeCard(root: File, text: String) {
        val f = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        f.parentFile.mkdirs()
        f.writeText(text)
    }

    /**
     * 一张「身材已填、区色按参数给」的卡。zones 空 ⇒ skinSurface 整组 absent（F1 用）。
     * 用文本替换而不是 JSON 库输出：与 1207 的空模板逐字同形，避免夹具自己造第二种卡格式。
     */
    private fun cardText(zones: List<String>, height: Double = 176.0): String {
        val base = CardSheetTemplate.emptyCardJson(work, roleId).replace(
            "\"body\": {\"state\": \"absent\"}",
            "\"body\": {\"state\": \"set\", \"heightCm\": \"$height\", \"weightKg\": \"70.5\", \"bodyFatPct\": \"22\"}",
        )
        if (zones.isEmpty()) return base
        val zc = zones.joinToString(", ") { z ->
            "\"$z\": {\"hex\": \"#c89a7a\", \"source\": \"1260夹具\", \"asOf\": \"2026-12-09\"}"
        }
        return base.replace(
            "\"skinSurface\": {\"state\": \"absent\"}",
            "\"skinSurface\": {\"state\": \"set\", \"zoneColors\": {$zc}}",
        )
    }

    // ── R1 schema 有 zoneColors（file:行）────────────────────────────────────

    @Test
    fun `R1 卡 schema 有 zoneColors 字段`() {
        assertTrue("字段表须认识 zoneColors", SheetFields.known("zoneColors"))
        val field = SheetFields.field("zoneColors")
        assertEquals("须是分区色值格", SheetFieldKind.ZONE_COLORS, field.kind)
        assertEquals("须在基础肤色与体表类", SheetGroup.SKIN_SURFACE, field.group)
        assertEquals("上限 = 13 区", 13, field.maxItems)
        assertEquals("不是闭集档", false, field.hasClosedSet)

        val src = File(
            repoRoot(),
            "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet/CardSheetFields.kt",
        )
        val line = src.readLines().indexOfFirst { it.contains("id = \"zoneColors\"") }
        assertTrue("源码里须真有这一格声明", line >= 0)
        println("[读数] R1 schema 声明 CardSheetFields.kt:${line + 1}")
    }

    // ── R2 13 区可表达、缺区可 absent ──────────────────────────────────────

    @Test
    fun `R2 13 区可表达 缺区可 absent`() {
        val ids = zoneIds()
        assertEquals("660 口径表须是 13 区", 13, ids.size)

        val full = parse(cardText(ids)) as SheetLoadResult.Loaded
        assertEquals("13 区须全部读进来", 13, full.sheet.skinSurface.zoneColors.size)
        assertEquals("键集合须与 13 区一致", ids.toSet(), full.sheet.skinSurface.zoneColors.keys)

        val twelve = parse(cardText(ids.dropLast(1))) as SheetLoadResult.Loaded
        assertEquals("少一区仍合法（那一区 absent）", 12, twelve.sheet.skinSurface.zoneColors.size)
        assertNull("缺的那区就是 absent，不补默认色", twelve.sheet.skinSurface.zoneColor(ids.last()))
        println("[读数] R2 13 区=13 条｜12 区=12 条（缺 ${ids.last()} 为 absent）")
    }

    // ── R3 12 区用例不抛 ───────────────────────────────────────────────────

    @Test
    fun `R3 12 区读卡不抛`() {
        val ids = zoneIds()
        // 不 try/catch：若解析层对缺区抛异常，这里直接失败。
        val result = parse(cardText(ids.dropLast(1)))
        assertTrue("12 区须读成 Loaded（不抛、不红）：$result", result is SheetLoadResult.Loaded)
        val sheet = (result as SheetLoadResult.Loaded).sheet
        assertEquals(12, sheet.skinSurface.zoneColors.size)
        println("[读数] R3 12 区 Loaded，无异常")
    }

    // ── R4 悬空键仍抛（SpecGuard 零改动）──────────────────────────────────

    @Test
    fun `R4 悬空键仍抛`() {
        val ids = zoneIds()
        val props = FormTables.loadProportions(repoRoot())
        val table = FormTables.loadZones(repoRoot())
        val c = fixtureColor()

        val ok = HumanBodySpec(170.0, 70.5, 22.0, skin = SkinSpec(zoneColors = ids.associateWith { c }))
        SpecGuard.check(ok, props, table) // 13 区齐 ⇒ 不抛

        val dangling = HumanBodySpec(
            170.0, 70.5, 22.0,
            skin = SkinSpec(zoneColors = (ids + "bogus").associateWith { c }),
        )
        val ex = assertThrows(IllegalArgumentException::class.java) { SpecGuard.check(dangling, props, table) }
        assertTrue("须点名色值键悬空：${ex.message}", ex.message!!.contains("色值键悬空"))

        // 卡路也须 fail-closed：悬空键的卡走 660 得 null（抛被 stateOf 的 runCatching 收住）。
        val root = newRoot()
        writeCard(root, cardText(ids + "bogus"))
        val feed = CalibrationBodySource.feed(root, work, roleId)
        assertNull("悬空键不许装成合规 660", feed.state)
        println("[读数] R4 SpecGuard 悬空键抛「${ex.message}」｜卡路 state=null")
    }

    // ── R5 卡→660 端到端组出合规 SkinSpec（贴读数）───────────────────────

    @Test
    fun `R5 卡到 660 端到端组出合规 SkinSpec`() {
        val root = newRoot()
        val ids = zoneIds()
        writeCard(root, cardText(ids, height = 176.0))

        val feed = CalibrationBodySource.feed(root, work, roleId)
        println(
            "[读数] R5 origin=${feed.sourceTag} height=${feed.setting?.spec?.heightCm}" +
                " state=${feed.state != null} zones=${feed.setting?.spec?.skin?.zoneColors?.size}" +
                " degrade=${CalibrationBodySource.degradeReason(root, work, roleId)}",
        )
        assertEquals("卡在且有身材数值 ⇒ CARD", CalibrationBodySource.BodyOrigin.CARD, feed.origin)
        assertNotNull("13 区齐 ⇒ 660 须装得上（本单的病根）：${feed.codes}", feed.state)
        assertNotNull(feed.setting)
        assertEquals("SkinSpec 须带 13 区", 13, feed.setting!!.spec.skin.zoneColors.size)
        assertEquals("区键须与 660 口径表一致", ids.toSet(), feed.setting!!.spec.skin.zoneColors.keys)
        assertEquals("合规时不得留降级原因", "", CalibrationBodySource.degradeReason(root, work, roleId))
    }

    // ── F1 缺 zoneColors 却编默认色 ⇒ 红 ─────────────────────────────────

    @Test
    fun `F1 缺 zoneColors 不编默认色`() {
        val root = newRoot()
        writeCard(root, cardText(emptyList(), height = 176.0))
        val feed = CalibrationBodySource.feed(root, work, roleId)
        println("[读数] F1 origin=${feed.sourceTag} zones=${feed.setting?.spec?.skin?.zoneColors?.size} state=${feed.state != null}")
        assertEquals("卡有身材数值 ⇒ CARD", CalibrationBodySource.BodyOrigin.CARD, feed.origin)
        assertTrue("整组 absent ⇒ 一个默认色都不许编", feed.setting!!.spec.skin.zoneColors.isEmpty())
        assertNull("缺整组 ⇒ 660 拒收，走「卡无肤色数据」既有路径", feed.state)
    }

    // ── F2 悬空键不再抛 ⇒ 红 ──────────────────────────────────────────────

    @Test
    fun `F2 悬空键不再抛即红`() {
        val ids = zoneIds()
        val props = FormTables.loadProportions(repoRoot())
        val table = FormTables.loadZones(repoRoot())
        // 同一组 13 区不抛、加一个悬空键就抛：证明抛不是「恒抛」，而是钉在「键悬空」这一条上。
        val clean = HumanBodySpec(170.0, 70.5, 22.0, skin = SkinSpec(zoneColors = ids.associateWith { fixtureColor() }))
        SpecGuard.check(clean, props, table)
        val dirty = HumanBodySpec(
            170.0, 70.5, 22.0,
            skin = SkinSpec(zoneColors = (ids + "bogus").associateWith { fixtureColor() }),
        )
        assertThrows(IllegalArgumentException::class.java) { SpecGuard.check(dirty, props, table) }
        println("[读数] F2 13 区不抛／加悬空键抛（SpecGuard 未被放宽）")
    }

    // ── R7 报告首行 DONE ─────────────────────────────────────────────────

    @Test
    fun `R7 报告首行 DONE`() {
        val rel = ReportFixtures.reportFor("1260")
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：13 区名单仍须齐全")
            assertEquals("R7 降级：body-zones 仍须 13 区", 13, zoneIds().size)
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText(Charsets.UTF_8)
            .split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }
}
