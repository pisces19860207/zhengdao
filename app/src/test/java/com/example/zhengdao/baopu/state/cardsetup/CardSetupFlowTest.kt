// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 八步链**真跑**：临时工作区里真生成、真编辑、真保存、真重开两次，
// 读数是跑出来的（贴报告），不是看源码猜的。调用的全是用户 UI 会走的那条逻辑门面
// （CardSetupFlow），不是 1250 的测试专用直调——这正是本单要证明的点。
//
// 夹具四条（派工单 F1–F4）：
//   F1 无确认直接保存 ⇒ 红（save 返回 refused，且文件不存在）；
//   F2 无读者字段当「已生效」⇒ 红（r4NoEffect 咬住）；
//   F3 另开写卡代码 ⇒ 红（源码门禁 CardSetupSourceAssertTest 咬，本类只核 r5WritePort 纯函数）；
//   F4 state=null 只说「数据不完整」⇒ 红（r6VagueOnly 咬住）。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSetupFlowTest {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    /** 真工作区：docs/facts 拷进来（660 装配与 13 区中文名都要它）。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardsetup-1268-").toFile()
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

    private fun readyDraft(): CardDraft {
        val view = CardSetupFlow.propose(20261208L, work, roleId, SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        return (view as ProposalView.Ready).draft
    }

    // ── 八步一条龙（R1/R2/R3/R6），读数贴报告 ────────────────────────────

    @Test
    fun `八步链 生成到重开一条真实流程`() {
        println("[读数] 步骤清单 " + SetupStep.ALL.joinToString(" → ") { "${it.id}${it.cn}" })
        val r1 = CardSetupChecks.r1Steps(SetupStep.ALL)
        assertTrue("八步须齐：" + r1.map { it.line() }, r1.none { it.verdict == SetupVerdict.RED })
        println("[读数] R1 " + r1.first().line())

        // ③ 生成提案（含 seed 预览行）
        val root = newRoot()
        val view = CardSetupFlow.propose(20261208L, work, roleId, SETUP_AS_OF)
        assertTrue(view is ProposalView.Ready)
        view as ProposalView.Ready
        println("[读数] ③ " + view.previewLine)
        assertTrue("预览行必须含 seed", view.previewLine.contains("20261208"))
        var draft = view.draft

        // ④ 逐字段编辑：身高 / 体脂 / 一个习惯（档名从世界模型取，不写死）
        val items = CardSetupFlow.editItems(draft)
        println("[读数] ④ 编辑项 " + items.joinToString(" ") { "${it.fieldId}:${if (it.effective) "生效" else "暂不生效"}" })
        // 1269 起三轴经唯一映射口 AxisTier 真接上了（SheetConsumerTable 里 frame/muscle/fat 已从
        // UNWIRED 改 READ）⇒ 它们**生效**了。1268 时那句「三轴都须标暂不生效」是在当时基线上为真、
        // 现在为假——改的是现状，不是放宽判据：紧接着仍有一条反向断言钉住「谁还标暂不生效」。
        val axes = items.filter { !it.editable }
        assertEquals("提案三轴须只读展示", setOf("frame", "muscle", "fat"), axes.map { it.fieldId }.toSet())
        assertTrue(
            "三轴 1269 起有读者，须标生效；仍标暂不生效的是 " + axes.filter { !it.effective }.map { it.fieldId },
            axes.all { it.effective },
        )
        // 反向一条（不许省略）：1271 起 activity 也有读者（COLOR_GEN 列）⇒ 可编辑项**全部生效**。
        // 少了这一条，「全生效」与「UI 把暂不生效标记整个丢了」会同时为绿。
        assertEquals(
            "1271 起可编辑项应全部生效（activity 也已登记读者）；实为",
            emptySet<String>(),
            items.filter { !it.effective }.map { it.fieldId }.toSet(),
        )

        val heightItem = items.first { it.fieldId == "heightCm" }
        assertTrue("身高是数值格，options 应为空", heightItem.options.isEmpty())
        draft = applied(CardSetupFlow.edit(draft, "heightCm", "176"))
        draft = applied(CardSetupFlow.edit(draft, "bodyFatPct", "21"))
        val habitWords = CardSetupFlow.editItems(draft).first { it.fieldId == "activity" }.options
        assertTrue("活动习惯须有闭集档名", habitWords.isNotEmpty())
        draft = applied(CardSetupFlow.edit(draft, "activity", habitWords.first()))
        println("[读数] ④ 改后身高=" + draft.sheet.of(com.example.zhengdao.baopu.state.cardsheet.SheetGroup.BODY).of("heightCm").first())

        // ⑤ 用户确认（不可跳过）
        val r2ok = CardSetupChecks.r2Confirm(Grant.CONFIRMED)
        assertTrue("确认态须过：" + r2ok.map { it.line() }, r2ok.none { it.verdict == SetupVerdict.RED })
        println("[读数] ⑤ " + r2ok.first().line())

        // ⑥ 保存 → ⑦ 冻结
        val saved = CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, 20261208L)
        assertTrue("保存须写成，实为 $saved", saved is SaveOutcome.Written)
        saved as SaveOutcome.Written
        println("[读数] ⑥⑦ " + saved.rel + " rev=" + saved.revision + " " + saved.source)
        assertEquals(1, saved.revision)
        assertEquals("card:user", saved.source)

        // ⑧ 重开两次，逐字比（R3）
        val reload = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId)
        assertTrue("重开须一致，实为 $reload", reload is ReloadOutcome.Same)
        reload as ReloadOutcome.Same
        println("[读数] ⑧ 首次读回\n" + reload.first)
        println("[读数] ⑧ 二次读回\n" + reload.second)
        println("[读数] ⑧ 冻结行 " + reload.frozen)
        val r3 = CardSetupChecks.r3Same(reload.first, reload.second)
        assertTrue("R3 须过：" + r3.map { it.line() }, r3.none { it.verdict == SetupVerdict.RED })
        assertEquals("冻结行须含 writer=user", true, reload.frozen.contains("card:user"))

        // state=null 的降级说明（承 1260）：点名缺失区、两道门、下一步
        val status = CardSetupFlow.bodyStatus(root, work, roleId)
        println("[读数] 身子 state=${status.hasState} degrade=${status.degrade}")
        val explain = ZoneDeficiency.explain(root, emptySet())
        println("[读数] 降级 " + explain.line())
        assertTrue("13 区须全缺", explain.missingZoneIds.size == 13)
        assertTrue("中文名须点名龟头冠", explain.missingCn.contains("龟头冠"))
        assertTrue("中文名须点名系带", explain.missingCn.contains("系带"))
        val r6 = CardSetupChecks.r6ZoneNamed(explain.line(), explain.missingCn)
        assertTrue("R6 须过：" + r6.map { it.line() }, r6.none { it.verdict == SetupVerdict.RED })
    }

    // ── F1 无确认直接保存 ⇒ 红 ──────────────────────────────────────────

    @Test
    fun `F1 无确认直接保存必红且不落盘`() {
        val root = newRoot()
        val draft = readyDraft()

        // 判据纯函数：NONE ⇒ 红
        val f = CardSetupChecks.r2Confirm(Grant.NONE)
        assertTrue("无确认判据须红：" + f.map { it.line() }, f.any { it.verdict == SetupVerdict.RED })
        println("[读数] F1 判据 " + f.first().line())

        // 行为：未确认调 save ⇒ refused，文件根本不建（AI 零写权的落点）
        val refused = CardSetupFlow.save(root, draft, Grant.NONE, SETUP_AS_OF, 20261208L)
        assertTrue("未确认必须拒，实为 $refused", refused is SaveOutcome.Refused)
        assertEquals(CardSetupFlow.CODE_NO_CONFIRM, (refused as SaveOutcome.Refused).code)
        // 路径用与生产同一表达式造（别手写中文路径——slug 化后可能不同，手写会假绿）
        val cardFile = File(root, com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate.cardRelPath(work, roleId))
        assertFalse("未确认连卡文件都不该建", cardFile.exists())
        println("[读数] F1 行为 " + refused.code + "：" + refused.why)
    }

    // ── F2 无读者字段当「已生效」⇒ 红 ────────────────────────────────────

    @Test
    fun `F2 无读者字段当已生效必红`() {
        val draft = readyDraft()
        val items = CardSetupFlow.editItems(draft)
        // 正确：标「暂不生效」的只该是 effective=false 的格（没人读/660 不读）
        val correct = items.filter { !it.effective }.map { it.fieldId }.toSet()
        val pass = CardSetupChecks.r4NoEffect(items, correct)
        assertTrue("正确标记须过：" + pass.map { it.line() }, pass.none { it.verdict == SetupVerdict.RED })

        // 夹具：把全部格（含真实生效的 heightCm/bodyFatPct/三轴）都标成「暂不生效」
        val fake = items.filter { !it.effective }.map { it.fieldId }.toSet() +
            items.filter { it.effective }.map { it.fieldId }.toSet()
        val red = CardSetupChecks.r4NoEffect(items, fake)
        assertTrue(
            "把无读者字段当生效必须红在 R4-NO-EFFECT：${red.map { it.line() }}",
            red.any { it.verdict == SetupVerdict.RED && it.code == CardSetupChecks.CODE_NO_EFFECT },
        )
        println("[读数] F2 " + red.first { it.verdict == SetupVerdict.RED }.line())
    }

    // ── F3 另开写卡代码 ⇒ 红（纯函数臂；源码臂在 CardSetupSourceAssertTest）──

    @Test
    fun `F3 另开写卡口判据必红`() {
        val one = CardSetupChecks.r5WritePort(listOf("CardSheetSave.kt"))
        assertTrue("唯一写口须过", one.none { it.verdict == SetupVerdict.RED })
        val two = CardSetupChecks.r5WritePort(listOf("CardSheetSave.kt", "OtherWriter.kt"))
        assertTrue("多开写口须红：" + two.map { it.line() }, two.any { it.verdict == SetupVerdict.RED })
        println("[读数] F3 " + two.first { it.verdict == SetupVerdict.RED }.line())
    }

    // ── F4 state=null 只说「数据不完整」⇒ 红 ─────────────────────────────

    @Test
    fun `F4 只说数据不完整必红`() {
        // 坏说明：只有一句「数据不完整」，没点名任何 zoneId ⇒ 红
        val vague = CardSetupChecks.r6VagueOnly(hasZoneName = false, line = ZoneDeficiency.VAGUE)
        assertTrue("只说数据不完整须红：" + vague.map { it.line() }, vague.any { it.verdict == SetupVerdict.RED })
        println("[读数] F4 " + vague.first { it.verdict == SetupVerdict.RED }.line())

        // 对照：点名了 zoneId 的行就过
        val goodLine = "state=null 缺区=龟头冠/系带｜卡＝设定，身子＝660｜下一步=补齐色值"
        val good = CardSetupChecks.r6VagueOnly(hasZoneName = true, line = goodLine)
        assertTrue("点名缺失区须过", good.none { it.verdict == SetupVerdict.RED })
    }

    private fun applied(r: EditResult): CardDraft {
        assertTrue("编辑须成功，实为 $r", r is EditResult.Applied)
        return (r as EditResult.Applied).draft
    }
}
