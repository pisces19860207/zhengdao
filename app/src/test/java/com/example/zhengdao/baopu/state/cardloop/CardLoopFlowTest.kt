// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 端到端：生成 → 映射 → 用户编辑 → 授权保存 → 冻结 → 重载校验。
//
// 全用真文件吃饭：临时工作区里真的写一张 卡.json，再从磁盘读回来两次（第二次换 File 实例，
// 模拟下一次启动），两次快照逐字比。不用「源码里有没有某个词」代替行为。
//
// 夹具三条（派工单 F1／F2／F3）各有一处红臂：
//   F1 没人读的字段填不进去 ＋ 判据对「填了没人读的格」报红；
//   F2 重启后卡变了 ⇒ 快照比对必红；
//   F3 保存后生成器再来覆盖 ⇒ 被冻结闸挡住，卡字节不动；真被改动则快照比对红。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.state.bodyparts.CurveTier
import com.example.zhengdao.baopu.state.bodyparts.Girth
import com.example.zhengdao.baopu.state.bodyparts.GlansShapeTier
import com.example.zhengdao.baopu.state.bodyparts.LengthTier
import com.example.zhengdao.baopu.state.bodyparts.PhaseTier
import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.SkinTier
import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardgen.CardGenerator
import com.example.zhengdao.baopu.state.cardgen.CardProposal
import com.example.zhengdao.baopu.state.cardgen.GENERATOR_VERSION
import com.example.zhengdao.baopu.state.cardgen.GenAuthorization
import com.example.zhengdao.baopu.state.cardgen.GenOutcome
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict
import com.example.zhengdao.baopu.state.form.FormFixtures
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLoopFlowTest {

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    /** 临时工作区：docs/facts 口径表要拷进来，否则 660 连装配都进不去（读数会混两个原因）。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardloop-1250-").toFile()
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

    private fun proposal(seed: Long = 20261208L): CardProposal {
        val out = CardGenerator.generate(seed, GENERATOR_VERSION, "farmer", listOf("jieshi"), GenAuthorization.GRANTED)
        return (out as GenOutcome.Single).proposal
    }

    private fun drafted(): CardDraft =
        CardSheetBridge.fromProposal(proposal(), work, roleId, LOOP_AS_OF)

    private fun applied(r: EditResult): CardDraft {
        assertTrue("编辑须成功，实为 $r", r is EditResult.Applied)
        return (r as EditResult.Applied).draft
    }

    private fun allIds(): List<String> = SheetFields.ALL.map { it.id }

    // ── R2／R3／R4／R5 一条龙 ────────────────────────────────────────────

    @Test
    fun `R2 生成到重载一条真实流程`() {
        val root = newRoot()
        val p = proposal()

        // ① 生成（1202）
        val d0 = CardSheetBridge.fromProposal(p, work, roleId, LOOP_AS_OF)
        println("[读数] ① 生成 " + p.line())
        assertEquals("生成只产三轴＋活动习惯四格", setOf("frame", "muscle", "fat", "activity"), d0.mapped)

        // ② 映射后的卡（十类里只有两类有值）
        assertEquals("映射后应有 4 格有值", 4, d0.mapped.size)
        assertEquals("显式 absent 须是 62−4", allIds().size - 4, d0.absent.size)
        val part0 = CardLoopChecks.r4Partition(SheetConsumerTable.ALL, d0.mapped, d0.absent, allIds())
        assertFalse("映射后分流必须齐：" + part0.map { it.line() }, part0.any { it.verdict == SheetVerdict.RED })

        // ③ 用户编辑（最小：改一项）——肌量换到另一档
        val genMuscle = d0.sheet.of(SheetGroup.BODY_CLOSURE).of("muscle").single()
        val edit = AXIS_WORDS.getValue(Axis.MUSCLE).first { it != genMuscle }
        val d1 = applied(CardSheetEdit.set(d0, "muscle", edit))
        println("[读数] ② 编辑 muscle：$genMuscle → $edit")
        assertEquals(listOf(edit), d1.sheet.of(SheetGroup.BODY_CLOSURE).of("muscle"))

        // ④ 授权保存（user／manual）＋ 冻结在卡头
        val w = CardSheetSave.save(
            root, d1, SaveGrant.USER_CONFIRMED,
            SaveReceipt("user", "manual", LOOP_AS_OF, p.seed),
        )
        assertTrue("保存须写成，实为 $w", w is SaveResult.Written)
        w as SaveResult.Written
        println("[读数] ③ 保存 ${w.rel} rev=${w.revision} ${w.source}")
        assertEquals(1, w.revision)
        assertEquals("card:user", w.source)

        // ⑤ 重载（第一次启动）
        val first = CardLoopVerify.reloaded(root, work, roleId)
        assertNotNull("重载须读回 Loaded", first)
        val snap1 = CardLoopVerify.snapshot(first!!)
        println("[读数] ④ 首次读回\n$snap1")
        println("[读数] ④ 冻结行 " + CardLoopVerify.frozenLine(first))

        // ⑥ 重载（第二次启动：换 File 实例，不持任何内存）
        val second = CardLoopVerify.reloaded(File(root.absolutePath), work, roleId)
        assertNotNull(second)
        val snap2 = CardLoopVerify.snapshot(second!!)
        println("[读数] ⑤ 二次读回\n$snap2")

        val same = CardLoopChecks.r3Same(snap1, snap2)
        assertFalse("R3 重启一致：" + same.map { it.line() }, same.any { it.verdict == SheetVerdict.RED })
        assertEquals("关键字段两次必须一样", "muscle=$edit", muscleOf(second))

        // ⑦ 冻结三项（R5 的静态半边：卡头自己说得清谁写的、哪天、第几版）
        val frozen = CardLoopChecks.r5Frozen(second, p.seed)
        assertFalse("R5 冻结：" + frozen.map { it.line() }, frozen.any { it.verdict == SheetVerdict.RED })
        assertEquals("user", second.meta.writer)
        assertEquals(p.seed, second.meta.seed)
        assertEquals(1, second.meta.revision)

        // ⑧ 未映射字段显式 absent：卡上只有两类的 state 是 set
        val setGroups = second.groups.filterValues { it.state.key == "set" }.keys
        assertEquals("只有这两类被填", setOf(SheetGroup.BODY_CLOSURE, SheetGroup.HABITS), setGroups)
        println("[读数] ⑥ 已填类 $setGroups｜absent 类 " + second.absentGroups.map { it.key })

        // ⑨ 卡→660：卡在、身材没填 ⇒ CARD_INCOMPLETE（不拿默认身材顶上）
        val feed = CalibrationBodySource.feed(root, work, roleId)
        println("[读数] ⑦ feed origin=${feed.sourceTag} degrade=${CalibrationBodySource.degradeReason(root, work, roleId)}")
        assertEquals(CalibrationBodySource.BodyOrigin.CARD_INCOMPLETE, feed.origin)
        assertEquals("角色卡缺身材数值（还没填）", CalibrationBodySource.degradeReason(root, work, roleId))
    }

    @Test
    fun `R2 补齐身材与七轴后卡进 660 仍被拒（卡无分区色值）`() {
        val root = newRoot()
        val p = proposal()
        val d0 = CardSheetBridge.fromProposal(p, work, roleId, LOOP_AS_OF)
        val d1 = filled(d0)
        val w = CardSheetSave.save(
            root, d1, SaveGrant.USER_CONFIRMED,
            SaveReceipt("user", "manual", LOOP_AS_OF, p.seed),
        )
        assertTrue("保存须写成，实为 $w", w is SaveResult.Written)

        val back = CardLoopVerify.reloaded(root, work, roleId)!!
        println("[读数] 补齐后快照\n" + CardLoopVerify.snapshot(back))

        val feed = CalibrationBodySource.feed(root, work, roleId)
        val reason = CalibrationBodySource.degradeReason(root, work, roleId)
        println("[读数] feed origin=${feed.sourceTag} 身高=${feed.setting?.spec?.heightCm} state=${feed.state != null} degrade=$reason")
        assertEquals("卡在且有身材数值 ⇒ CARD", CalibrationBodySource.BodyOrigin.CARD, feed.origin)
        assertEquals(176.0, feed.setting!!.spec.heightCm, 0.0001)
        assertNotNull("七轴须被收进来", feed.setting!!.genital)
        assertNull("660 会因缺分区色值拒收：这是卡 schema 的缺口，不是本单能补的", feed.state)
        assertEquals("660 拒收（卡无分区色值，不补默认色）", reason)
    }

    // ── F1 没人读的字段：填不进去、填了也判红 ─────────────────────────────

    @Test
    fun `F1 没人读的字段一律拒填`() {
        val d0 = drafted()
        val abdomen = CardSheetEdit.set(d0, "abdomen", "微凸")
        assertTrue("没人读的字段必须拒填，实为 $abdomen", abdomen is EditResult.Refused)
        assertEquals(CardSheetEdit.CODE_NO_READER, (abdomen as EditResult.Refused).code)
        println("[读数] F1 拒填：" + abdomen.why)

        val name = CardSheetEdit.set(d0, "name", "沈砚")
        assertEquals(CardSheetEdit.CODE_NO_READER, (name as EditResult.Refused).code)

        // 判据臂：假使有人把没人读的格填了，分流判据必须红
        val fakeMapped = d0.mapped + "abdomen"
        val fakeAbsent = d0.absent - "abdomen"
        val f = CardLoopChecks.r4Partition(SheetConsumerTable.ALL, fakeMapped, fakeAbsent, allIds())
        assertTrue(
            "填了没人读的格必须红在 FILL-ABSENT：${f.map { it.line() }}",
            f.any { it.verdict == SheetVerdict.RED && it.code == CardLoopChecks.CODE_FILL_ABSENT },
        )
        // 另一半：漏标 absent（既没填也没标）也要红
        val g = CardLoopChecks.r4Partition(SheetConsumerTable.ALL, d0.mapped, d0.absent - "abdomen", allIds())
        assertTrue(
            "漏标 absent 必须红在 PARTITION：${g.map { it.line() }}",
            g.any { it.verdict == SheetVerdict.RED && it.code == CardLoopChecks.CODE_PARTITION },
        )
    }

    // ── F2 重启后卡变了 ⇒ 红 ─────────────────────────────────────────────

    @Test
    fun `F2 重启后卡变了必红`() {
        val root = newRoot()
        val d0 = drafted()
        val w = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED,
            SaveReceipt("user", "manual", LOOP_AS_OF, proposal().seed),
        )
        assertTrue(w is SaveResult.Written)
        val before = CardLoopVerify.snapshot(CardLoopVerify.reloaded(root, work, roleId)!!)

        // 夹具：把卡上的肌量改掉，再看快照比对
        val file = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        val old = d0.sheet.of(SheetGroup.BODY_CLOSURE).of("muscle").single()
        val other = AXIS_WORDS.getValue(Axis.MUSCLE).first { it != old }
        file.writeText(file.readText(Charsets.UTF_8).replace("\"$old\"", "\"$other\""))
        val after = CardLoopVerify.snapshot(CardLoopVerify.reloaded(root, work, roleId)!!)

        val same = CardLoopChecks.r3Same(before, after)
        assertTrue(
            "卡变了必须红在 R3-SAME：${same.map { it.line() }}",
            same.any { it.verdict == SheetVerdict.RED && it.code == CardLoopChecks.CODE_SAME },
        )
        println("[读数] F2 " + same.first { it.verdict == SheetVerdict.RED }.line())
    }

    // ── F3 保存后生成器再来覆盖 ⇒ 被冻结挡住 ───────────────────────────────

    @Test
    fun `F3 冻结后生成器不许覆盖`() {
        val root = newRoot()
        val p = proposal()
        val d0 = CardSheetBridge.fromProposal(p, work, roleId, LOOP_AS_OF)
        val first = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED,
            SaveReceipt("user", "manual", LOOP_AS_OF, p.seed),
        )
        assertTrue(first is SaveResult.Written)

        val file = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        val bytes = file.readText(Charsets.UTF_8)
        val again = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED,
            SaveReceipt("generator-1202", "generated", LOOP_AS_OF, p.seed),
        )
        assertTrue("生成器覆盖冻结卡必须被拒，实为 $again", again is SaveResult.Refused)
        assertEquals(CardSheetSave.CODE_FROZEN, (again as SaveResult.Refused).code)
        assertEquals("被拒之后卡字节一个都不许变", bytes, file.readText(Charsets.UTF_8))
        println("[读数] F3 拒写：" + again.why)

        // 用户仍可改（冻结挡的是生成器，不是人）
        val byUser = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED,
            SaveReceipt("user", "manual", LOOP_AS_OF, p.seed),
        )
        assertTrue("用户再改应放行，实为 $byUser", byUser is SaveResult.Written)
        assertEquals("rev 递增", 2, (byUser as SaveResult.Written).revision)
    }

    // ── 授权与回执：AI 零写权 ─────────────────────────────────────────────

    @Test
    fun `未获确认一律不落盘`() {
        val root = newRoot()
        val d0 = drafted()
        val r = CardSheetSave.save(root, d0, SaveGrant.NONE, SaveReceipt("user", "manual", LOOP_AS_OF, 1L))
        assertTrue(r is SaveResult.Refused)
        assertEquals(CardSheetSave.CODE_NO_GRANT, (r as SaveResult.Refused).code)
        assertFalse("无授权连目录都不该建", File(root, CardSheetTemplate.cardRelPath(work, roleId)).exists())

        val bad = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED, SaveReceipt("ai", "manual", LOOP_AS_OF),
        )
        assertEquals("writer 不在白名单必须拒", CardSheetSave.CODE_BAD_RECEIPT, (bad as SaveResult.Refused).code)

        val noSeed = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED,
            SaveReceipt("generator-1202", "generated", LOOP_AS_OF, null),
        )
        assertEquals("生成器缺 seed 必须拒", CardSheetSave.CODE_BAD_RECEIPT, (noSeed as SaveResult.Refused).code)

        val gen = CardSheetSave.save(
            root, d0, SaveGrant.USER_CONFIRMED,
            SaveReceipt("generator-1202", "generated", LOOP_AS_OF, 7L),
        )
        assertTrue("生成器首写（无卡）是白名单第二条路，应放行", gen is SaveResult.Written)
        assertEquals("card:generator-1202", (gen as SaveResult.Written).source)
    }

    // ── 夹具与工具 ──────────────────────────────────────────────────────

    /** key 字段读数：报告里贴的就是这一行。 */
    private fun muscleOf(sheet: com.example.zhengdao.baopu.state.cardsheet.CharacterSheet): String =
        "muscle=" + sheet.of(SheetGroup.BODY_CLOSURE).of("muscle").firstOrNull()

    /** 补齐身材三项 ＋ 下体七轴（档名全部从 867／920／939 的枚举现取，不抄字面）。 */
    private fun filled(d0: CardDraft): CardDraft {
        var d = d0
        d = applied(CardSheetEdit.set(d, "heightCm", "176"))
        d = applied(CardSheetEdit.set(d, "weightKg", "68.5"))
        d = applied(CardSheetEdit.set(d, "bodyFatPct", "21"))
        val mid = { labels: List<String> -> labels[labels.size / 2] }
        val axes = listOf(
            "length" to mid(LengthTier.entries.map { it.label }),
            "girth" to mid(Girth.entries.map { it.label }),
            "curve" to mid(CurveTier.entries.map { it.label }),
            "glans" to mid(GlansShapeTier.entries.map { it.label }),
            "skin" to mid(SkinTier.entries.map { it.label }),
            "puberty" to mid(PubertyTier.entries.map { it.label }),
            "phase" to mid(PhaseTier.entries.map { it.label }),
        )
        axes.forEach { (id, label) -> d = applied(CardSheetEdit.set(d, id, label)) }
        return d
    }
}
