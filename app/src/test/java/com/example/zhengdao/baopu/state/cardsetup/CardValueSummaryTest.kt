// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十批 · 第 8 步卡值摘要**真跑**：临时工作区里真生成、真编辑、真保存、
// 真重开两次，摘要逐项核对。值只有一条来路：CardLoopVerify.reloaded 从卡文件读回。
//
// 夹具三条（派工单 F1–F3）：
//   F1 只给一句提示（0 行值）⇒ 红；
//   F2 显示内存草稿（来源标 draft／草稿改高但磁盘没改）⇒ 红；
//   F3 缺值写成「正常」⇒ 红。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardValueSummaryTest {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    /** 真工作区：docs/facts 拷进来（保存与 660 装配都要它）。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardsummary-1320-").toFile()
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

    private fun savedDraft(root: File): CardDraft {
        val view = CardSetupFlow.propose(20261208L, work, roleId, SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        var draft = (view as ProposalView.Ready).draft
        draft = applied(CardSetupFlow.edit(draft, "heightCm", "176"))
        draft = applied(CardSetupFlow.edit(draft, "bodyFatPct", "21"))
        val habit = CardSetupFlow.editItems(draft).first { it.fieldId == "activity" }.options.first()
        draft = applied(CardSetupFlow.edit(draft, "activity", habit))
        val saved = CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, 20261208L)
        assertTrue("保存须写成，实为 $saved", saved is SaveOutcome.Written)
        return draft
    }

    private fun row(s: CardValueSummary, id: String) = s.rows.first { it.fieldId == id }

    // ── 第 8 步：≥5 项、值来自磁盘、重开同值、缺值—、无读者标暂不生效 ──

    @Test
    fun `第8步摘要至少5项且值来自磁盘`() {
        val root = newRoot()
        savedDraft(root)

        val first = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId)
        assertTrue("重开须一致，实为 $first", first is ReloadOutcome.Same)
        val summary = (first as ReloadOutcome.Same).summary
        println("[读数] 摘要一 " + summary.line())

        assertEquals("摘要须显示 7 项卡值", 7, summary.rows.size)
        assertEquals("身高须是磁盘里的 176", "176", row(summary, "heightCm").value)
        assertEquals("体脂率须是磁盘里的 21", "21", row(summary, "bodyFatPct").value)
        assertTrue("活动习惯须有值（草稿里点了档）", row(summary, "activity").value != VALUE_MISSING)
        assertEquals("体重没填 ⇒ —", VALUE_MISSING, row(summary, "weightKg").value)
        assertEquals("吸烟没填 ⇒ —", VALUE_MISSING, row(summary, "smoking").value)
        assertEquals("饮酒没填 ⇒ —", VALUE_MISSING, row(summary, "drinking").value)
        assertEquals("作息没填 ⇒ —", VALUE_MISSING, row(summary, "schedule").value)

        // 生效性：三数值 READ；activity 1271 起有读者（COLOR_GEN 列）⇒ 生效；
        // 吸烟／饮酒／作息仍是 ABSENT ⇒ 暂不生效。
        assertTrue("身高有读者", row(summary, "heightCm").effective == true)
        assertTrue("体脂率有读者", row(summary, "bodyFatPct").effective == true)
        assertTrue("activity 1271 起有读者", row(summary, "activity").effective == true)
        listOf("smoking", "drinking", "schedule").forEach { id ->
            assertEquals("$id 须标暂不生效", false, row(summary, id).effective)
        }

        // 冻结四件（rev／seed／谁写的／哪天）
        assertEquals("1", summary.frozen.first { it.cn == "第几版" }.value)
        assertEquals("20261208", summary.frozen.first { it.cn == "seed" }.value)
        assertEquals("user", summary.frozen.first { it.cn == "谁写的" }.value)
        assertEquals(SETUP_AS_OF, summary.frozen.first { it.cn == "哪天" }.value)

        // 五条判据全过
        val checks = CardSetupChecks.r1ValueRows(summary) + CardSetupChecks.r3DashMissing(summary) +
            CardSetupChecks.r4SummaryNoEffect(summary) + CardSetupChecks.r5FromDisk(summary)
        assertTrue("摘要判据须全过：" + checks.map { it.line() }, checks.none { it.verdict == SetupVerdict.RED })
        checks.forEach { println("[读数] " + it.line()) }

        // R2：再重开一次，两次摘要逐项同（同 seed、同 rev）
        val second = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId)
        assertTrue(second is ReloadOutcome.Same)
        val s2 = (second as ReloadOutcome.Same).summary
        println("[读数] 摘要二 " + s2.line())
        val r2 = CardSetupChecks.r2SameValues(summary, s2)
        assertTrue("R2 须过：" + r2.map { it.line() }, r2.none { it.verdict == SetupVerdict.RED })
        println("[读数] " + r2.first().line())
    }

    // ── F2：草稿改了、磁盘没改 ⇒ 摘要仍是磁盘值，不是草稿 ──────────────

    @Test
    fun `F2 摘要显示磁盘值不显示草稿`() {
        val root = newRoot()
        var draft = savedDraft(root)
        draft = applied(CardSetupFlow.edit(draft, "heightCm", "190"))
        assertEquals("草稿里已是 190", "190", draft.sheet.of(com.example.zhengdao.baopu.state.cardsheet.SheetGroup.BODY).of("heightCm").first())

        val r = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId)
        assertTrue(r is ReloadOutcome.Same)
        val summary = (r as ReloadOutcome.Same).summary
        println("[读数] F2 草稿=190 磁盘=176 摘要=" + summary.line())
        assertEquals("摘要必须是磁盘的 176，不是草稿的 190", "176", row(summary, "heightCm").value)

        // 来源标成草稿 ⇒ R5 必红
        val fake = summary.copy(source = "card:draft")
        val red = CardSetupChecks.r5FromDisk(fake)
        assertTrue("来源草稿须红：" + red.map { it.line() }, red.any { it.verdict == SetupVerdict.RED })
        println("[读数] F2 " + red.first { it.verdict == SetupVerdict.RED }.line())
    }

    // ── F1：只给一句提示（0 行值）⇒ 红 ────────────────────────────────

    @Test
    fun `F1 只给一句提示必红`() {
        val hintOnly = CardValueSummary("x/卡.json", emptyList(), emptyList(), VALUE_SOURCE_DISK)
        val red = CardSetupChecks.r1ValueRows(hintOnly)
        assertTrue("0 行值须红：" + red.map { it.line() }, red.any { it.verdict == SetupVerdict.RED })
        println("[读数] F1 " + red.first { it.verdict == SetupVerdict.RED }.line())
    }

    // ── F3：缺值显示「正常」⇒ 红 ─────────────────────────────────────

    @Test
    fun `F3 缺值显示正常必红`() {
        val root = newRoot()
        savedDraft(root)
        val summary = (CardSetupFlow.reloadTwice(root.absolutePath, work, roleId) as ReloadOutcome.Same).summary
        val bad = summary.copy(
            rows = summary.rows.map { if (it.fieldId == "smoking") it.copy(value = "正常") else it },
        )
        val red = CardSetupChecks.r3DashMissing(bad)
        assertTrue("缺值写「正常」须红：" + red.map { it.line() }, red.any { it.verdict == SetupVerdict.RED })
        println("[读数] F3 " + red.first { it.verdict == SetupVerdict.RED }.line())

        // 对照：缺值写 — 就过
        val good = CardSetupChecks.r3DashMissing(summary)
        assertTrue("缺值写 — 须过", good.none { it.verdict == SetupVerdict.RED })
    }

    // ── 反向：两次读回不同／无读者标生效 ⇒ 红 ─────────────────────────

    @Test
    fun `R2R4 反向两条必红`() {
        val root = newRoot()
        savedDraft(root)
        val s = (CardSetupFlow.reloadTwice(root.absolutePath, work, roleId) as ReloadOutcome.Same).summary

        val changed = s.copy(rows = s.rows.map { if (it.fieldId == "heightCm") it.copy(value = "177") else it })
        val red2 = CardSetupChecks.r2SameValues(s, changed)
        assertTrue("两次不同须红：" + red2.map { it.line() }, red2.any { it.verdict == SetupVerdict.RED })
        println("[读数] R2 反向 " + red2.first { it.verdict == SetupVerdict.RED }.line())

        // 1271 起 activity 有读者；拿仍无读者的 smoking 造「无读者标生效」的假件。
        val mislabeled = s.copy(rows = s.rows.map { if (it.fieldId == "smoking") it.copy(effective = true) else it })
        val red4 = CardSetupChecks.r4SummaryNoEffect(mislabeled)
        assertTrue("无读者标生效须红：" + red4.map { it.line() }, red4.any { it.verdict == SetupVerdict.RED })
        println("[读数] R4 反向 " + red4.first { it.verdict == SetupVerdict.RED }.line())
    }
}
