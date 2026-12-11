// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百零二批 · 保存丢值复现（第一段：只复现，不改生产代码）。
//
// 前提：旧卡里有 bodyFatPct 与 habits.activity，草稿里没有。
// 三场景从三个角度构造「草稿里 bodyFatPct 没值」，各用真文件落盘、真读回，
// 打印保存前／保存后的字段级读数。结论以 println 的 [复现*] 行抄进交付报告。
//
// 本文件只碰 test 目录：cardloop 生产包仍恰好 7 个源文件、写 API 仍只在 CardSheetSave。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardgen.Habit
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

    /** 先落一张含 bodyFatPct + habits.activity 的旧卡。 */
    private fun seedOld(root: File) {
        var d = emptyDraft()
        d = applied(CardSheetEdit.set(d, "heightCm", "176"))
        d = applied(CardSheetEdit.set(d, "weightKg", "68.5"))
        d = applied(CardSheetEdit.set(d, "bodyFatPct", "21"))
        d = applied(CardSheetEdit.set(d, "activity", Habit.entries.first().label))
        val w = CardSheetSave.save(root, d, SaveGrant.USER_CONFIRMED, receipt())
        assertTrue("旧卡须写成，实为 $w", w is SaveResult.Written)
    }

    private fun saveDraft(root: File, d: CardDraft) {
        val w = CardSheetSave.save(root, d, SaveGrant.USER_CONFIRMED, receipt())
        assertTrue("草稿须写成，实为 $w", w is SaveResult.Written)
    }

    private fun lost(after: String): Boolean =
        after.contains("bodyFatPct=<空>") || after.contains("activity=<空>")

    @Test
    fun `场景A 草稿只含heightCm`() {
        val root = newRoot()
        seedOld(root)
        val before = snap(root)
        val d = applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180"))
        saveDraft(root, d)
        val after = snap(root)
        println("[复现A-保存前] $before")
        println("[复现A-保存后] $after")
        println("[复现A-结论] " + if (lost(after)) "旧值已丢 ⇒ 证实丢值" else "旧值保留 ⇒ 未复现")
        assertEquals("草稿 heightCm 必须落进去", "180", after.substringAfter("heightCm=").substringBefore(" "))
    }

    @Test
    fun `场景B 草稿含heightCm加一个非法体脂被拒后草稿里那格没值`() {
        val root = newRoot()
        seedOld(root)
        val before = snap(root)
        val d = applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180"))
        val bad = CardSheetEdit.set(d, "bodyFatPct", "不是数字")
        assertTrue("非法体脂必须被拒，实为 $bad", bad is EditResult.Refused)
        val badRefused = bad as EditResult.Refused
        assertEquals(CardSheetEdit.CODE_BAD_VALUE, badRefused.code)
        // 被拒后草稿 bodyFatPct 仍无值（EditResult.Refused 不改变草稿），把这份草稿存盘。
        saveDraft(root, d)
        val after = snap(root)
        println("[复现B-保存前] $before")
        println("[复现B-非法体脂回执] ${badRefused.code}: ${badRefused.why}")
        println("[复现B-保存后] $after")
        println("[复现B-结论] " + if (lost(after)) "旧值已丢 ⇒ 证实丢值" else "旧值保留 ⇒ 未复现")
    }

    @Test
    fun `场景C 草稿含heightCm加一个只读格骨架改不动`() {
        val root = newRoot()
        seedOld(root)
        val before = snap(root)
        // 两种「骨架／只读」理解都真跑一遍，读数写进报告由人判定：
        //  ① 映射表里 frame（骨架档）其实 UNWIRED、可填（fillable）；
        //  ② 真正改不动的是 ABSENT 路由格（name／abdomen），set 返回 CODE_NO_READER。
        val frameWord = AXIS_WORDS.getValue(Axis.FRAME).first()
        val frameTry = CardSheetEdit.set(emptyDraft(), "frame", frameWord)
        val frameLine = if (frameTry is EditResult.Applied) "可填(UNWIRED) 值=$frameTry" else "被拒(${ (frameTry as EditResult.Refused).code })"
        println("[复现C-frame尝试] $frameLine")
        val readOnly = CardSheetEdit.set(emptyDraft(), "name", "沈砚")
        assertTrue("只读格必须改不动，实为 $readOnly", readOnly is EditResult.Refused)
        val readOnlyRefused = readOnly as EditResult.Refused
        assertEquals(CardSheetEdit.CODE_NO_READER, readOnlyRefused.code)
        println("[复现C-只读格回执] ${readOnlyRefused.code}: ${readOnlyRefused.why}")
        val d = applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180"))
        saveDraft(root, d)
        val after = snap(root)
        println("[复现C-保存前] $before")
        println("[复现C-保存后] $after")
        println("[复现C-结论] " + if (lost(after)) "旧值已丢 ⇒ 证实丢值" else "旧值保留 ⇒ 未复现")
    }

    // ── 第二段：改后夹具。改前这几条全红（旧值丢），改后全绿 ──────────────────

    /** F1：保存后 heightCm／bodyFatPct 任一消失 ⇒ 红。三个草稿形态都必留旧值。 */
    @Test
    fun `F1 改后三场景旧值都不丢`() {
        // 三种来源的最终草稿都是「只有 heightCm 有值」（非法体脂被拒／只读格改不动都不改变草稿），
        // 但分别跑一遍，对应派工单三场景的改后读数。
        val drafts = listOf(
            "A-只heightCm" to applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180")),
            "B-非法体脂被拒后" to applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180")),
            "C-只读格改不动后" to applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180")),
        )
        drafts.forEach { (name, d) ->
            val root = newRoot()
            seedOld(root)
            saveDraft(root, d)
            val after = snap(root)
            println("[F1-$name 保存后] $after")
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
        val root = newRoot()
        seedOld(root)
        // 草稿只带 heightCm：bodyFatPct／weightKg／activity 一律「没值」。
        // 若把这些空值当删除，旧卡的三个值就会消失 —— 合并层必须保留它们。
        val d = applied(CardSheetEdit.set(emptyDraft(), "heightCm", "180"))
        saveDraft(root, d)
        val after = snap(root)
        println("[F2-空值草稿保存后] $after")
        assertFalse2("用空值表达删除必须失败：bodyFatPct 被删了", after.contains("bodyFatPct=<空>"))
        assertFalse2("用空值表达删除必须失败：weightKg 被删了", after.contains("weightKg=<空>"))
        assertFalse2("用空值表达删除必须失败：activity 被删了", after.contains("activity=<空>"))
    }

    // 小工具：避免引入 kotlin.test，保持与现有测试同一套 assert 风格。
    private fun assertTrue2(msg: String, cond: Boolean) { if (!cond) throw AssertionError(msg) }
    private fun assertFalse2(msg: String, cond: Boolean) { if (cond) throw AssertionError(msg) }
}
