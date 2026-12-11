// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百零二批 · 保存丢值（两段同一份夹具）：
//   第一段 A／B／C 三场景：构造「草稿里只有 heightCm 有值」的三种来路，真写卡、真读回，
//     打印**保存前／保存后整份卡.json**与字段级读数。改前跑一遍＝复现证据；改后跑一遍＝现象是否消失。
//   第二段 F1／F2／F3 三条判据：
//     F1 保存后 heightCm／bodyFatPct 任一消失 ⇒ 红；
//     F2 用空值／缺席表达「删除」⇒ 红（旧卡值必须还在）；
//     F3 显式删格（CardSheetEdit.clear 记的删除意图）⇒ 真删（否则「撤回」被合并层悄悄吞掉）。
//
// 本文件只碰 test 目录：cardloop 生产包仍恰好 7 个源文件、写 API 仍只在 CardSheetSave。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardgen.Habit
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveMergeReproTest {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    private fun newRoot(): File {
        val dir = Files.createTempDirectory("savemerge-1302-").toFile()
        tempDirs += dir
        val facts = File(dir, "docs/facts").also { it.mkdirs() }
        File(FormFixtures.repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        return dir
    }

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun applied(r: EditResult): CardDraft {
        assertTrue("编辑须成功，实为 $r", r is EditResult.Applied)
        return (r as EditResult.Applied).draft
    }

    private fun emptyDraft(): CardDraft = CardSheetBridge.draftOf(CharacterSheet.empty(work, roleId))

    private fun receipt() = SaveReceipt("user", "manual", "2026-12-11", 20261211L)

    /** 卡文件的原始 JSON 文本（就是「卡.json」本体，不经过任何转述）。 */
    private fun cardJson(root: File): String =
        File(root, CardSheetTemplate.cardRelPath(work, roleId)).readText(Charsets.UTF_8)

    private fun oneLine(text: String): String = text.replace("\r", "").replace("\n", " ")

    /** 字段级快照：只取旧卡里那几处会被丢的值。 */
    private fun snap(root: File): String {
        val loaded = CardSheetPort.load(root, work, roleId)
        assertTrue("卡须读回 Loaded，实为 $loaded", loaded is SheetLoadResult.Loaded)
        val sheet = (loaded as SheetLoadResult.Loaded).sheet
        val body = sheet.of(SheetGroup.BODY)
        val habits = sheet.of(SheetGroup.HABITS)
        return "heightCm=${body.of("heightCm").firstOrNull() ?: "<空>"}" +
            " bodyFatPct=${body.of("bodyFatPct").firstOrNull() ?: "<空>"}" +
            " weightKg=${body.of("weightKg").firstOrNull() ?: "<空>"}" +
            " activity=${habits.of("activity").firstOrNull() ?: "<空>"}"
    }

    /** 先落一张含 bodyFatPct + weightKg + habits.activity 的旧卡。 */
    private fun seedOld(root: File) {
        var d = emptyDraft()
        d = applied(CardSheetEdit.set(d, "heightCm", "176"))
        d = applied(CardSheetEdit.set(d, "weightKg", "68.5"))
        d = applied(CardSheetEdit.set(d, "bodyFatPct", "21"))
        d = applied(CardSheetEdit.set(d, "activity", Habit.entries.first().label))
        val w = CardSheetSave.save(root, d, SaveGrant.USER_CONFIRMED, receipt())
        assertTrue("旧卡须写成，实为 $w", w is SaveResult.Written)
    }

    private fun seeded(): File = newRoot().also { seedOld(it) }

    private fun saveDraft(root: File, d: CardDraft): SaveResult {
        val w = CardSheetSave.save(root, d, SaveGrant.USER_CONFIRMED, receipt())
        assertTrue("草稿须写成，实为 $w", w is SaveResult.Written)
        return w
    }

    private fun lost(after: String): Boolean =
        after.contains("bodyFatPct=<空>") || after.contains("activity=<空>")

    /** 三场景的三份真草稿：来路不同，落到卡上的形态都是「只有 heightCm 有值」。 */
    private fun draftA(): CardDraft = applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180"))

    /** B：试图写一个非法体脂，被拒（EDIT-BAD-VALUE）⇒ 草稿里那格仍没值。 */
    private fun draftB(): CardDraft {
        val d = draftA()
        val bad = CardSheetEdit.set(d, "bodyFatPct", "不是数字")
        assertTrue("非法体脂必须被拒，实为 $bad", bad is EditResult.Refused)
        assertEquals(CardSheetEdit.CODE_BAD_VALUE, (bad as EditResult.Refused).code)
        return d
    }

    /** C：试图改一个真改不动的格（name：ABSENT 路由，EDIT-NO-READER）⇒ 草稿不变。 */
    private fun draftC(): CardDraft {
        val d = draftA()
        val ro = CardSheetEdit.set(d, "name", "沈砚")
        assertTrue("只读格必须改不动，实为 $ro", ro is EditResult.Refused)
        assertEquals(CardSheetEdit.CODE_NO_READER, (ro as EditResult.Refused).code)
        return d
    }

    // ── 第一段：三场景保存前后对照（改前跑＝复现，改后跑＝现象消失） ──────────

    private fun repro(tag: String, d: CardDraft) {
        val root = seeded()
        val beforeFields = snap(root)
        val beforeJson = oneLine(cardJson(root))
        saveDraft(root, d)
        val afterFields = snap(root)
        val afterJson = oneLine(cardJson(root))
        println("[1302-$tag-保存前-字段] $beforeFields")
        println("[1302-$tag-保存前-卡json] $beforeJson")
        println("[1302-$tag-保存后-字段] $afterFields")
        println("[1302-$tag-保存后-卡json] $afterJson")
        println("[1302-$tag-结论] " + if (lost(afterFields)) "旧值已丢 ⇒ 证实丢值" else "旧值保留 ⇒ 未复现")
        assertEquals("草稿 heightCm 必须落进去", "180", afterFields.substringAfter("heightCm=").substringBefore(" "))
    }

    @Test
    fun `场景A 草稿只含heightCm`() = repro("A", draftA())

    @Test
    fun `场景B 草稿含heightCm加一个非法体脂被拒后草稿里那格没值`() = repro("B", draftB())

    @Test
    fun `场景C 草稿含heightCm加一个只读格改不动`() {
        // 两种「骨架／只读」理解都真跑一遍，读数写进报告由人判定：
        //  ① 映射表里 frame（骨架档）其实 UNWIRED、可填（fillable）；
        //  ② 真正改不动的是 ABSENT 路由格（name），set 返回 CODE_NO_READER。
        val frameWord = AXIS_WORDS.getValue(Axis.FRAME).first()
        val frameTry = CardSheetEdit.set(emptyDraft(), "frame", frameWord)
        println(
            "[1302-C-frame尝试] " + if (frameTry is EditResult.Applied) "可填(UNWIRED) 值=$frameWord" else "被拒(${(frameTry as EditResult.Refused).code})",
        )
        repro("C", draftC())
    }

    // ── 第二段：改后夹具。改前 F1／F2 红（旧值丢），F3 绿；改后三条全绿 ──────────

    /** F1：保存后 heightCm／bodyFatPct 任一消失 ⇒ 红。三场景各自的真草稿都必留旧值。 */
    @Test
    fun `F1 改后三场景旧值都不丢`() {
        listOf<Pair<String, () -> CardDraft>>(
            "A-只heightCm" to { draftA() },
            "B-非法体脂被拒后" to { draftB() },
            "C-只读格改不动后" to { draftC() },
        ).forEach { (name, build) ->
            val root = seeded()
            saveDraft(root, build())
            val after = snap(root)
            println("[1302-F1-$name 保存后] $after")
            assertFalse2("[$name] 保存后 bodyFatPct 消失（应为旧值 21）", after.contains("bodyFatPct=<空>"))
            assertFalse2("[$name] 保存后 heightCm 消失", after.contains("heightCm=<空>"))
            assertTrue2("[$name] 旧卡 bodyFatPct 须保留 21", after.contains("bodyFatPct=21"))
            assertTrue2("[$name] 旧卡 weightKg 须保留 68.5", after.contains("weightKg=68.5"))
            assertTrue2("[$name] 旧卡 activity 须保留", after.contains("activity=劳作"))
        }
    }

    /** F2：用空值／缺席表达「删除」⇒ 红：空值草稿绝不能删掉旧卡已落的值。 */
    @Test
    fun `F2 用空值表达删除必红`() {
        val root = seeded()
        // 草稿只带 heightCm：bodyFatPct／weightKg／activity 一律「没值」且没有删除意图。
        // 若把这些空值当删除，旧卡的三个值就会消失 —— 合并层必须保留它们。
        val d = applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180"))
        assertTrue2("夹具：空值草稿不该带删除意图", d.deleted.isEmpty())
        saveDraft(root, d)
        val after = snap(root)
        println("[1302-F2-空值草稿保存后] $after")
        assertFalse2("用空值表达删除必须失败：bodyFatPct 被删了", after.contains("bodyFatPct=<空>"))
        assertFalse2("用空值表达删除必须失败：weightKg 被删了", after.contains("weightKg=<空>"))
        assertFalse2("用空值表达删除必须失败：activity 被删了", after.contains("activity=<空>"))
    }

    /**
     * F3：显式删格才真删（R4 的正面）。撤回（1272 的 clear）走的就是这条：
     * 全卡草稿 + clear(bodyFatPct) ⇒ 保存后 bodyFatPct 真的没了，别的旧值一个不动。
     * 改前这条也绿（整卡覆盖）；它的作用是**防止合并层把显式删除也吞掉**。
     */
    @Test
    fun `F3 显式清格才真删 其余旧值不动`() {
        val root = seeded()
        val loaded = CardSheetPort.load(root, work, roleId)
        assertTrue2("夹具：旧卡须可读", loaded is SheetLoadResult.Loaded)
        val full = CardSheetBridge.draftOf((loaded as SheetLoadResult.Loaded).sheet)
        val cleared = applied(CardSheetEdit.clear(full, "bodyFatPct"))
        assertTrue2("夹具：显式清格须留下删除意图", cleared.deleted.contains("bodyFatPct"))
        saveDraft(root, cleared)
        val after = snap(root)
        val json = oneLine(cardJson(root))
        println("[1302-F3-显式清bodyFatPct-保存后] $after")
        assertTrue2("显式删除被合并层吞了：bodyFatPct 还在旧值 21", after.contains("bodyFatPct=<空>"))
        assertTrue2("显式删一格外不许连坐：heightCm 仍是 176", after.contains("heightCm=176"))
        assertTrue2("显式删一格外不许连坐：weightKg 仍是 68.5", after.contains("weightKg=68.5"))
        assertTrue2("显式删一格外不许连坐：activity 仍是 劳作", after.contains("activity=劳作"))
        assertFalse2("卡.json 里 body 段不许再出现 bodyFatPct", json.contains("\"bodyFatPct\""))
    }

    // 小工具：避免引入 kotlin.test，保持与现有测试同一套 assert 风格。
    private fun assertTrue2(msg: String, cond: Boolean) { if (!cond) throw AssertionError(msg) }
    private fun assertFalse2(msg: String, cond: Boolean) { if (cond) throw AssertionError(msg) }
}
