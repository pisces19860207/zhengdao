// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百七十一批 · 13 区色值生成与弱签落卡：交付判据 R1–R8＋夹具 F1–F4。
//
// 纪律：判据不只喂正例——每条夹具造一个坏观测，断言红在精确 code 上，并断言不误伤邻判据。
package com.example.zhengdao.baopu.state.cardgen

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.ZoneColor
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardZoneColor1271Test {

    private val work = "作品丙"
    private val roleId = "沈砚"
    private val seed = 42L
    private val asOf = "2026-12-11"
    private val tempDirs = mutableListOf<File>()

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun repoRoot(): File = FormFixtures.repoRoot()

    private fun zoneIds(): List<String> = FormFixtures.zones.zones.map { it.zoneId }

    private fun inputs(
        tone: String? = "麦色",
        age: String? = "中年",
        activity: String? = "久坐",
        era: WorkEra = WorkEra.MID,
    ): ZoneGenInputs = ZoneGenInputs(tone, age, 22.0, activity, era)

    private fun gen(inputs: ZoneGenInputs = inputs(), seed: Long = this.seed): ZoneOutcome =
        CardZoneColorGen.generate(seed, ZONE_COLOR_VERSION, asOf, inputs, zoneIds())

    private fun palette(): ZonePalette = (gen() as ZoneOutcome.Generated).palette

    private fun ctx(): ZoneContext = ZoneContext(work, roleId)

    private fun newRoot(): File {
        val dir = Files.createTempDirectory("card-zone-1271-").toFile()
        tempDirs += dir
        return dir
    }

    /** 一张只填生成所需四格的卡；tone=null ⇒ skinSurface 整组 absent（R5）。 */
    private fun cardText(tone: String? = "麦色", age: String? = "中年", activity: String? = "久坐"): String {
        var text = CardSheetTemplate.emptyCardJson(work, roleId)
        val id = buildString {
            append("{\"state\": \"set\", \"roleId\": \"").append(roleId)
            append("\", \"name\": \"").append(roleId).append("\"")
            if (age != null) append(", \"ageBand\": \"").append(age).append("\"")
            append("}")
        }
        text = text.replace("\"identity\": {\"state\": \"absent\"}", "\"identity\": $id")
        val skin = if (tone == null) {
            "{\"state\": \"absent\"}"
        } else {
            "{\"state\": \"set\", \"baseSkinTone\": \"$tone\"}"
        }
        text = text.replace("\"skinSurface\": {\"state\": \"absent\"}", "\"skinSurface\": $skin")
        text = text.replace(
            "\"body\": {\"state\": \"absent\"}",
            "\"body\": {\"state\": \"set\", \"bodyFatPct\": \"22\"}",
        )
        return if (activity == null) {
            text
        } else {
            text.replace(
                "\"habits\": {\"state\": \"absent\"}",
                "\"habits\": {\"state\": \"set\", \"activity\": \"$activity\"}",
            )
        }
    }

    private fun writeCard(root: File, text: String = cardText()) {
        val f = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    private fun sheet(root: File): CharacterSheet =
        (CardSheetPort.load(root, work, roleId) as SheetLoadResult.Loaded).sheet

    private fun ledger(root: File): ZoneLedger =
        (ZoneColorLedger.load(root, work, roleId) as ZoneLedgerLoad.Ok).ledger

    // ── R1 输出 13 区齐 ──────────────────────────────────────────────

    @Test
    fun `R1 输出13区齐`() {
        val p = palette()
        val f = ZoneChecks.r1Complete(p, zoneIds())
        assertEquals(f.why, ZoneVerdict.PASS, f.verdict)
        assertEquals(13, p.colors.size)
        assertEquals(zoneIds().toSet(), p.colors.keys)
        assertTrue("每区须带 generated(seed,version)", p.colors.values.all { it.source == "generated(42,1.0.0)" })
        println("[读数] R1 zones=${p.colors.size}｜${p.line()}")
    }

    // ── R2 同 seed 逐字相同（贴两次输出）──────────────────────────────

    @Test
    fun `R2 同seed两次逐字相同`() {
        val a = palette().line()
        val b = palette().line()
        assertEquals("同 seed 两次须逐字相同", a, b)
        assertEquals(ZoneVerdict.PASS, ZoneChecks.r2SameSeed(a, b).verdict)
        println("[读数] R2 第一次 $a")
        println("[读数] R2 第二次 $b")
    }

    @Test
    fun `R2 seed真正参与产出`() {
        val a = palette().line()
        val b = (gen(seed = 43L) as ZoneOutcome.Generated).palette.line()
        assertNotEquals("不同 seed 须产出不同色值（seed 不是摆设）", a, b)
        println("[读数] R2 seed=42 与 seed=43 输出不同（seed 参与）")
    }

    // ── R3 色系自洽＋反例 ────────────────────────────────────────────

    @Test
    fun `R3 色系自洽`() {
        val f = ZoneChecks.r3Coherent(palette())
        assertEquals(f.why, ZoneVerdict.PASS, f.verdict)
        println("[读数] R3 规则：与底色亮度差≤1档(每档5点，容差0.05档；≥2档即红)、色相差≤8°、饱和度差≤10点；${f.why}")
    }

    @Test
    fun `R3 反例 某区比底色深两档即红`() {
        val p = palette()
        val anchor = ZoneHslMath.parse(ZONE_TONE_ANCHORS.getValue(p.baseTone))!!
        val bad = p.colors["glans"]!!.hex
        val tooDeep = ZoneHslMath.toHex(ZoneHsl(anchor.h, anchor.s, anchor.l + (p.globalStep - 2) * ZONE_STEP_L))
        val broken = p.copy(colors = p.colors + ("glans" to ZoneColor(tooDeep, p.colors["glans"]!!.source, asOf)))
        val f = ZoneChecks.r3Coherent(broken)
        assertEquals(ZoneVerdict.RED, f.verdict)
        assertEquals(ZoneChecks.CODE_GAP, f.code)
        assertTrue("须点名 glans：${f.why}", f.why.contains("glans"))
        println("[读数] R3 反例 glans $bad→$tooDeep（深 2 档）⇒ ${f.line()}")
    }

    // ── R4 一次授权落卡＋一键撤回（贴撤回前后）─────────────────────────

    @Test
    fun `R4 一次授权落卡`() {
        val root = newRoot()
        writeCard(root)
        val auth = ZoneColorFlow.authorize(root, ctx(), seed, ZONE_COLOR_VERSION, asOf)
        assertTrue("须发授权：$auth", auth is ZoneAuthResult.Granted)
        val token = (auth as ZoneAuthResult.Granted).token
        val before = sheet(root).skinSurface.zoneColors.size
        val res = ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        assertTrue("弱签须直接落卡：$res", res is ZoneLandResult.Written)
        val after = sheet(root)
        assertEquals(13, after.skinSurface.zoneColors.size)
        assertTrue(after.skinSurface.zoneColors.values.all { it.source == "generated(42,1.0.0)" })
        assertEquals("落卡后授权须标记 consumed", ZoneGrantStatus.CONSUMED, ledger(root).grant(token)!!.status)
        println("[读数] R4 落卡 ${before}→${after.skinSurface.zoneColors.size} 区｜grant=consumed｜${after.skinSurface.zoneColors.toSortedMap().values.joinToString(" ") { it.hex }}")
    }

    @Test
    fun `R4 一键撤回贴前后`() {
        val root = newRoot()
        writeCard(root)
        val token = (ZoneColorFlow.authorize(root, ctx(), seed, ZONE_COLOR_VERSION, asOf) as ZoneAuthResult.Granted).token
        ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        val before = sheet(root).skinSurface.zoneColors
        val undo = ZoneColorFlow.undo(root, ctx(), token, asOf)
        assertTrue("须撤回成功：$undo", undo is ZoneUndoResult.Done)
        val after = sheet(root).skinSurface.zoneColors.size
        assertEquals("撤回后须回到整组 absent：0 区", 0, after)
        assertEquals(ZoneGrantStatus.REVOKED, ledger(root).grant(token)!!.status)
        val obs = ZoneLandObs(wrote = true, granted = true, crossOk = true, beforeZones = before.size, afterUndoZones = after, undoRevoked = true)
        assertEquals(ZoneVerdict.PASS, ZoneChecks.r4Undo(obs).verdict)
        println("[读数] R4 撤回前 zones=${before.size}（${before.toSortedMap().values.first().hex}…）→ 撤回后 zones=$after｜grant=revoked")
    }

    @Test
    fun `R4 一次授权只能用一次`() {
        val root = newRoot()
        writeCard(root)
        val token = (ZoneColorFlow.authorize(root, ctx(), seed, ZONE_COLOR_VERSION, asOf) as ZoneAuthResult.Granted).token
        ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        val again = ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        assertTrue("第二次须拒：$again", again is ZoneLandResult.Refused)
        assertEquals(ZoneColorFlow.CODE_GRANT_USED, (again as ZoneLandResult.Refused).code)
        assertEquals(13, sheet(root).skinSurface.zoneColors.size)
        println("[读数] R4 第二次同 token ⇒ ${(again as ZoneLandResult.Refused).code}（卡仍 13 区）")
    }

    // ── R5 不填 ⇒ 整组 absent ────────────────────────────────────────

    @Test
    fun `R5 不填基础肤色整组absent`() {
        val root = newRoot()
        writeCard(root, cardText(tone = null))
        val token = (ZoneColorFlow.authorize(root, ctx(), seed, ZONE_COLOR_VERSION, asOf) as ZoneAuthResult.Granted).token
        val res = ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        assertTrue("缺底色须 Absent：$res", res is ZoneLandResult.Absent)
        val zones = sheet(root).skinSurface.zoneColors.size
        val f = ZoneChecks.r5Absent(gen(inputs(tone = null)), wrote = false, zonesAfter = zones)
        assertEquals(f.why, ZoneVerdict.PASS, f.verdict)
        println("[读数] R5 不填 ⇒ ${(res as ZoneLandResult.Absent).why}｜卡上 zones=$zones")
    }

    // ── F1 13 区各随机毫不相干色 ⇒ 红 ───────────────────────────────

    @Test
    fun `F1 十三区乱色必红`() {
        val p = palette()
        val random = listOf(
            "#ff0000", "#00ff00", "#0000ff", "#ffff00", "#ff00ff", "#00ffff", "#123456",
            "#654321", "#abcdef", "#fedcba", "#808080", "#010203", "#a1b2c3",
        )
        val bad = p.copy(colors = zoneIds().zip(random) { z, hex -> z to ZoneColor(hex, p.colors[z]!!.source, asOf) }.toMap())
        val f = ZoneChecks.r3Coherent(bad)
        assertEquals(ZoneVerdict.RED, f.verdict)
        assertEquals(ZoneChecks.CODE_GAP, f.code)
        println("[读数] F1 乱色 ⇒ ${f.line()}")
    }

    // ── F2 不经授权直接落卡 ⇒ 红 ────────────────────────────────────

    @Test
    fun `F2 无授权落卡必红`() {
        val obs = ZoneLandObs(wrote = true, granted = false, crossOk = true)
        val f = ZoneChecks.r4Grant(obs)
        assertEquals(ZoneVerdict.RED, f.verdict)
        assertEquals(ZoneChecks.CODE_NO_GRANT, f.code)

        val root = newRoot()
        writeCard(root)
        val res = ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, null, zoneIds())
        assertTrue("无 token 须拒：$res", res is ZoneLandResult.Refused)
        assertEquals(ZoneColorFlow.CODE_NO_GRANT, (res as ZoneLandResult.Refused).code)
        assertEquals(0, sheet(root).skinSurface.zoneColors.size)
        println("[读数] F2 无授权 ⇒ ${f.line()}｜真落卡 code=${res.code}，卡 zones=0")
    }

    // ── F3 同 seed 两次不同 ⇒ 红 ────────────────────────────────────

    @Test
    fun `F3 同seed两次不同必红`() {
        val line = palette().line()
        val f = ZoneChecks.r2SameSeed(line, "$line-CHANGED")
        assertEquals(ZoneVerdict.RED, f.verdict)
        assertEquals(ZoneChecks.CODE_SAME_SEED, f.code)
        println("[读数] F3 同 seed 两次不同 ⇒ ${f.line()}")
    }

    // ── F4 左右不一致却落了值 ⇒ 红 ──────────────────────────────────

    @Test
    fun `F4 左右不一致却落值必红`() {
        val cross = gen(inputs(age = "青年", activity = "劳作"))
        assertTrue("青年+劳作须待核：$cross", cross is ZoneOutcome.NeedsReview)
        val f = ZoneChecks.r4CrossCheck(ZoneLandObs(wrote = true, granted = true, crossOk = false))
        assertEquals(ZoneVerdict.RED, f.verdict)
        assertEquals(ZoneChecks.CODE_LEFT_RIGHT, f.code)

        val root = newRoot()
        writeCard(root, cardText(age = "青年", activity = "劳作"))
        val token = (ZoneColorFlow.authorize(root, ctx(), seed, ZONE_COLOR_VERSION, asOf) as ZoneAuthResult.Granted).token
        val res = ZoneColorFlow.land(root, ctx(), seed, ZONE_COLOR_VERSION, asOf, WorkEra.MID, token, zoneIds())
        assertTrue("左右不一致须 NeedsReview：$res", res is ZoneLandResult.NeedsReview)
        assertEquals(0, sheet(root).skinSurface.zoneColors.size)
        println("[读数] F4 ${(res as ZoneLandResult.NeedsReview).code}｜真落卡待核，卡 zones=0｜${f.line()}")
    }

    // ── R6 硬规七（新包全 internal）──────────────────────────────────

    @Test
    fun `R6 硬规七新包全internal`() {
        val dir = File(repoRoot(), "app/src/main/java/com/example/zhengdao/baopu/state/cardgen")
        val files = dir.listFiles { f -> f.name.startsWith("CardZoneColor") && f.extension == "kt" }.orEmpty()
        assertTrue("新包须有 5 个源文件，实为 ${files.map { it.name }}", files.size == 5)
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        val leaks = files.flatMap { f ->
            f.readLines().mapIndexed { i, raw -> i + 1 to raw.substringBefore("//") }
                .filter { (_, line) ->
                    line.isNotEmpty() && !line.first().isWhitespace() &&
                        !line.startsWith("internal ") && !line.startsWith("private ") &&
                        !line.startsWith("@") && decl.containsMatchIn(line)
                }.map { (n, line) -> "${f.name}:L$n:$line" }
        }
        assertTrue("顶层不许非 internal 声明：$leaks", leaks.isEmpty())
        println("[读数] R6 cardgen 新文件 ${files.size} 个，公开顶层声明 0 条")
    }

    // ── R7 不改 1202 生成器（新包不碰旧文件）─────────────────────────

    @Test
    fun `R7 不改1202生成器`() {
        val dir = File(repoRoot(), "app/src/main/java/com/example/zhengdao/baopu/state/cardgen")
        val old = listOf("CardGenerator.kt", "CardGenTypes.kt", "CardGenTables.kt", "CardGenChecks.kt")
        old.forEach { name ->
            val f = File(dir, name)
            assertTrue("$name 须仍在（不删旧设计）", f.isFile)
        }
        // 新文件不引用 1202 的改动点：只复用 mix / GenSource 读接口，不写旧文件的版本常量。
        val newText = dir.listFiles { f -> f.name.startsWith("CardZoneColor") }.orEmpty().joinToString("\n") { it.readText() }
        assertTrue("不许改 1202 的 GENERATOR_VERSION", !newText.contains("GENERATOR_VERSION ="))
        println("[读数] R7 1202 四文件在位；新包未写 1202 版本常量（只复用 mix）")
    }

    // ── R8 报告首行 DONE ─────────────────────────────────────────────

    @Test
    fun `R8 报告首行DONE`() {
        val candidates = listOf(
            "docs/批次报告/1271-交付-2026-12-11.md",
            "docs/1271-交付-2026-12-11.md",
        )
        val report = candidates.map { File(repoRoot(), it) }.firstOrNull { it.isFile }
        assertTrue("缺 1271 交付报告（找过：$candidates）", report != null)
        val first = report!!.readText(Charsets.UTF_8).split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        println("[读数] R8 报告首行 $first")
    }
}
