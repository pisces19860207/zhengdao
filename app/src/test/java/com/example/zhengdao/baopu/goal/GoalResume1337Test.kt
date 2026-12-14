// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十七批 · 目标与续跑的取证轮（R1–R5 ＋ 夹具 F1–F3）。
//
// 只打印不改判据：本文件里的 `ZD1337|` 行是判据机（`tools/check-1337-goal-resume.py`）
// 的读数源，一条行头都不许改。
//
// 「重启」怎么模拟：本层不靠任何进程态——`WritingGoalStore.read` / `GoalResume.readBack`
// 每次都是从盘上现读。用例里「重启」＝**丢掉上一轮写盘时的对象，重新从目录读**，
// 与真进程重启走的是同一条路（`GoalBoard` 只有工作区根，不缓存目标内容）。
package com.example.zhengdao.baopu.goal

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalResume1337Test {

    // ── 夹具 ──────────────────────────────────────────────────────────────

    private val steps = listOf("把第一章初稿写完", "把第二章初稿写完", "把第二章过通读")

    private fun goal(
        current: Int = 1,
        done: List<Int> = emptyList(),
        blockers: List<String> = emptyList(),
        status: WritingGoalRules.Status = WritingGoalRules.Status.ACTIVE,
    ) = WritingGoalRules.Goal(
        sentence = "《归墟》第一卷写完并过通读",
        criteria = listOf(
            WritingGoalRules.Criterion("c1", "第一章正文在", WritingGoalRules.CriterionKind.FILE, "正文/第1章.md"),
            WritingGoalRules.Criterion("c2", "第二章正文在", WritingGoalRules.CriterionKind.FILE, "正文/第2章.md"),
        ),
        steps = steps,
        current = current,
        done = done,
        blockers = blockers,
        status = status,
        updated = "2026-12-14 18:00",
    )

    private fun manuscript(dir: File, name: String, text: String): File {
        val f = File(dir, "正文/$name")
        f.parentFile.mkdirs()
        f.writeText(text, Charsets.UTF_8)
        return f
    }

    private fun sha(f: File): String =
        MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }.take(12)

    private fun sourceOf(name: String): File =
        File(ReportFixtures.repoRoot(), "app/src/main/java/com/example/zhengdao/baopu/goal/$name")

    // ── R1 目标对象落盘且可读回 ────────────────────────────────────────────

    @Test
    fun `R1 目标对象落盘且可读回`() = TempSandbox.use("zd1337-r1") { dir ->
        val g = goal(current = 1, done = listOf(1))
        assertTrue("目标账应写成功", WritingGoalStore.write(dir, g))

        val f = WritingGoalStore.fileOf(dir)
        assertTrue("落点应是 产物/.writing-goal.json：${f.absolutePath}", f.isFile)
        val raw = f.readText(Charsets.UTF_8)

        val back = WritingGoalStore.read(dir)
        assertNotNull("读回不许为空", back)
        assertEquals(g.sentence, back!!.sentence)
        assertEquals(g.steps, back.steps)
        assertEquals(1, back.current)
        assertEquals(listOf(1), back.done)
        assertEquals(WritingGoalRules.Status.ACTIVE, back.status)

        // 人可改：把 current 手改成 2、把第 2 步补进 done，再读回——改字不用懂代码
        val edited = raw.replace("\"current\": 1", "\"current\": 2").replace("\"done\": [1]", "\"done\": [1, 2]")
        assertTrue("用例要真的改到字", edited != raw)
        f.writeText(edited, Charsets.UTF_8)
        val again = WritingGoalStore.read(dir)
        assertNotNull(again)
        assertEquals(2, again!!.current)
        assertEquals(listOf(1, 2), again.done)

        val lines = raw.lines().size
        println(
            "ZD1337|R1|file=${f.relativeTo(dir).invariantSeparatorsPath}|lines=$lines|bytes=${raw.length}" +
                "|readback=1|current_after_edit=${again.current}|done_after_edit=${again.done}",
        )
    }

    // ── R2 每轮判三态（达成／未达成／阻塞） ────────────────────────────────

    @Test
    fun `R2 每轮判三态 达成`() = TempSandbox.use("zd1337-r2a") { dir ->
        manuscript(dir, "第1章.md", "第一章正文")
        manuscript(dir, "第2章.md", "第二章正文")
        WritingGoalStore.write(dir, goal(current = 3, done = listOf(1, 2, 3)))

        val r = GoalRoundDriver.endRound(dir, GoalRoundDriver.Evidence(), "2026-12-14 18:10")
        assertNotNull(r)
        assertEquals(GoalRoundDriver.Verdict.ACHIEVED, r!!.verdict)
        assertEquals(WritingGoalRules.Status.ACHIEVED, r.goal.status)
        assertEquals("账上的状态要跟判读一致", WritingGoalRules.Status.ACHIEVED, WritingGoalStore.read(dir)!!.status)

        println(
            "ZD1337|R2|case=achieved|verdict=${r.verdict.cn}|wire=${r.verdict.wire}" +
                "|met=${r.results.count { it.met }}/${r.results.size}|status_disk=${WritingGoalStore.read(dir)!!.status.wire}",
        )
    }

    @Test
    fun `R2 每轮判三态 未达成`() = TempSandbox.use("zd1337-r2b") { dir ->
        manuscript(dir, "第1章.md", "第一章正文")
        // 第二章没写：判据 c2 不兑现
        WritingGoalStore.write(dir, goal(current = 2, done = listOf(1)))

        val r = GoalRoundDriver.endRound(dir, GoalRoundDriver.Evidence(), "2026-12-14 18:10")
        assertNotNull(r)
        assertEquals(GoalRoundDriver.Verdict.MISSED, r!!.verdict)
        assertTrue("原因要点名没兑现的那条", r.reasons.any { it.contains("第二章正文在") })
        assertEquals(WritingGoalRules.Status.MISSED, WritingGoalStore.read(dir)!!.status)

        println(
            "ZD1337|R2|case=missed|verdict=${r.verdict.cn}|wire=${r.verdict.wire}" +
                "|met=${r.results.count { it.met }}/${r.results.size}|reasons=${r.reasons.size}" +
                "|status_disk=${WritingGoalStore.read(dir)!!.status.wire}",
        )
    }

    @Test
    fun `R2 每轮判三态 阻塞`() = TempSandbox.use("zd1337-r2c") { dir ->
        manuscript(dir, "第1章.md", "第一章正文")
        manuscript(dir, "第2章.md", "第二章正文")
        WritingGoalStore.write(dir, goal(current = 2, done = listOf(1), blockers = listOf("缺第三章细纲，写不下去")))

        val r = GoalRoundDriver.endRound(dir, GoalRoundDriver.Evidence(), "2026-12-14 18:10")
        assertNotNull(r)
        assertEquals(GoalRoundDriver.Verdict.BLOCKED, r!!.verdict)
        assertTrue("阻塞原因要带出来", r.reasons.any { it.contains("缺第三章细纲") })
        assertEquals(WritingGoalRules.Status.BLOCKED, WritingGoalStore.read(dir)!!.status)

        println(
            "ZD1337|R2|case=blocked|verdict=${r.verdict.cn}|wire=${r.verdict.wire}" +
                "|met=${r.results.count { it.met }}/${r.results.size}|reasons=${r.reasons.size}" +
                "|status_disk=${WritingGoalStore.read(dir)!!.status.wire}",
        )
    }

    // ── R3 重启后显示「第几步／下一步」 ───────────────────────────────────

    @Test
    fun `R3 重启后读回并显示第几步与下一步`() = TempSandbox.use("zd1337-r3") { dir ->
        manuscript(dir, "第1章.md", "第一章正文")
        WritingGoalStore.write(dir, goal(current = 1, done = listOf(1)))

        // 「重启」：不带走任何上一轮的对象，只给目录（与 seedPledge 同一条路）
        val view = GoalResume.readBack(dir)
        assertTrue("盘上有目标就该读回来", view.found)
        assertEquals(1, view.stepNo)
        assertEquals(3, view.totalSteps)
        assertEquals(1, view.doneCount)
        assertEquals("把第二章初稿写完", view.nextText)

        val text = GoalResume.render(view)
        assertTrue("要说出做到第几步：$text", text.contains("做到第 1 步（共 3 步）"))
        assertTrue("要说出下一步：$text", text.contains("下一步：把第二章初稿写完"))
        assertTrue("要带只读落款：$text", text.contains(GoalResume.READ_ONLY_NOTE))

        println(GoalResume.readout(view))
        println("ZD1337|R3-RENDER|" + text.replace("\n", " ⏎ "))
    }

    // ── R4 续跑不改正文（源级断言：只提示不写） ────────────────────────────

    @Test
    fun `R4 续跑不改正文`() = TempSandbox.use("zd1337-r4") { dir ->
        val body = manuscript(dir, "第1章.md", "第一章正文：雨夜，码头，沈砚没有回头。")
        val beforeSha = sha(body)
        val beforeAt = body.lastModified()
        WritingGoalStore.write(dir, goal(current = 1, done = listOf(1)))

        val view = GoalResume.readBack(dir)
        val text = GoalResume.render(view)
        assertTrue(text.isNotBlank())

        assertEquals("正文一个字节都不许改", beforeSha, sha(body))
        assertEquals("正文的 mtime 也不许动", beforeAt, body.lastModified())

        val source = sourceOf("GoalResume.kt")
        assertTrue("续跑源文件找不到：${source.absolutePath}", source.isFile)
        val hits = GoalResumeAudit.violations(source.readText(Charsets.UTF_8))
        assertTrue("续跑层不许出现写调用：$hits", hits.isEmpty())

        println(GoalResumeAudit.readout(hits) + "|body_sha=" + beforeSha + "|body_mtime_kept=1")
    }

    // ── R5 与在飞表不冲突（两本账各管各的） ────────────────────────────────

    @Test
    fun `R5 在飞表一个字不动`() = TempSandbox.use("zd1337-r5") { dir ->
        // 人的账（在飞表）与目标的账在同一级：轮末判读只碰 产物/.writing-goal.json
        val ledger = File(dir, "在飞.md")
        val ledgerText = "- 1337｜目标与续跑 —— **已发豆包**：目标落盘＋三态＋续跑只提示\n"
        ledger.writeText(ledgerText, Charsets.UTF_8)
        val ledgerSha = sha(ledger)

        manuscript(dir, "第1章.md", "第一章正文")
        WritingGoalStore.write(dir, goal(current = 1, done = listOf(1)))
        GoalRoundDriver.endRound(dir, GoalRoundDriver.Evidence(), "2026-12-14 18:10")
        GoalResume.readBack(dir)

        assertEquals("在飞表（人的账）一个字节都不许动", ledgerSha, sha(ledger))
        assertEquals(ledgerText, ledger.readText(Charsets.UTF_8))

        // 源级：目标层不认在飞表、不认 _zd-private（两本账结构上分开）
        val dirty = listOf("WritingGoal.kt", "GoalRoundDriver.kt", "GoalResume.kt", "WritingGoalRound.kt")
            .map { sourceOf(it) }
            .filter { it.isFile }
            .filter { src ->
                val t = src.readText(Charsets.UTF_8)
                t.contains("在飞") || t.contains("_zd-private")
            }
            .map { it.name }
        assertTrue("目标层不许碰在飞表：$dirty", dirty.isEmpty())

        println("ZD1337|R5|ledger_sha=$ledgerSha|ledger_touched=0|sources_ref_ledger=${dirty.size}")
    }

    // ── F1 重启后目标丢了 ⇒ 红（不许假装有进度） ───────────────────────────

    @Test
    fun `F1 目标丢了不许假装有进度`() = TempSandbox.use("zd1337-f1") { dir ->
        manuscript(dir, "第1章.md", "第一章正文") // 正文在，目标账不在

        val view = GoalResume.readBack(dir)
        assertFalse("没有目标账就必须 found=false", view.found)
        assertEquals(0, view.stepNo)
        assertEquals("", view.nextText)

        val text = GoalResume.render(view)
        assertTrue("要明说目标丢了：$text", text.contains("目标丢了"))
        assertFalse("不许编出「做到第 N 步」：$text", text.contains("做到第"))
        println(GoalResume.readout(view))
    }

    // ── F2 续跑自己改了正文 ⇒ 红 ───────────────────────────────────────────

    @Test
    fun `F2 续跑自己改正文必须被咬住`() = TempSandbox.use("zd1337-f2") { dir ->
        val body = manuscript(dir, "第1章.md", "第一章正文：她把伞留在了码头的栏杆上。")
        val before = sha(body)
        WritingGoalStore.write(dir, goal(current = 1, done = listOf(1)))

        // 走完续跑整条路（读回＋渲染＋读数）
        val view = GoalResume.readBack(dir)
        GoalResume.render(view)
        GoalResume.readout(view)

        assertEquals("续跑路径改动了正文", before, sha(body))
        println("ZD1337|F2|body_sha=$before|after=" + sha(body) + "|touched=0")
    }

    // ── F3 未达成也判达成 ⇒ 红 ─────────────────────────────────────────────

    @Test
    fun `F3 未达成不许判成达成`() = TempSandbox.use("zd1337-f3") { dir ->
        manuscript(dir, "第1章.md", "第一章正文")
        WritingGoalStore.write(dir, goal(current = 2, done = listOf(1)))

        val r = GoalRoundDriver.endRound(dir, GoalRoundDriver.Evidence(), "2026-12-14 18:10")!!
        assertTrue("缺一条判据就只能是未达成，实为 ${r.verdict.cn}", r.verdict != GoalRoundDriver.Verdict.ACHIEVED)
        assertEquals(GoalRoundDriver.Verdict.MISSED, r.verdict)

        // 人判判据没点头 ⇒ 也不算过（不许拿其余几条的绿替它下结论）
        val humanGoal = goal(current = 1).copy(
            criteria = listOf(
                WritingGoalRules.Criterion("h1", "通读无出戏", WritingGoalRules.CriterionKind.HUMAN),
            ),
        )
        val human = GoalRoundDriver.judge(humanGoal, GoalRoundDriver.Evidence(), { false })
        assertEquals("人判没点头不许算达成", GoalRoundDriver.Verdict.MISSED, human.verdict)

        // 没有判据 ⇒ 也判不了，不许冒充达成
        val noCriteria = GoalRoundDriver.judge(goal().copy(criteria = emptyList()), GoalRoundDriver.Evidence(), { true })
        assertEquals(GoalRoundDriver.Verdict.MISSED, noCriteria.verdict)

        println(
            "ZD1337|F3|missing_one=${r.verdict.wire}|human_unjudged=${human.verdict.wire}" +
                "|no_criteria=${noCriteria.verdict.wire}|achieved_paths=0",
        )
    }

    // ── R7 报告首行 DONE（与生产同一条断言） ───────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        val rel = ReportFixtures.reportFor("1337")
        assertNotNull("1337 的交付报告要找得到（${ReportFixtures.MISSING_NOTE}）", rel)
        val report = File(ReportFixtures.repoRoot(), rel!!)
        val first = ReportFixtures.assertDoneFirstLine(report)
        println("ZD1337|R7|report=$rel|first=$first")
    }
}