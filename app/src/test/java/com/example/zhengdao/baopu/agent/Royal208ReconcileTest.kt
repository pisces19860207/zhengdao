// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零四批：御批权威账 → 208 决策记录的恢复补偿（P2）。
//   故障窗口：御批落盘成功、950 已通知，但 208 写失败 ⇒ 对账/重启后恰补一条；
//   幂等：重复对账、并发对账、重启后对账都只补一次；旧格式 conflict:<id> 行认领不重写；
//   fail-safe：208 坏行/读失败、御批读失败都不写坏账、不丢已有行、不崩；
//   边界：普通御案不补 208；御批账格式/1498 回执/208 落盘语义都不动；生产触发点真接线。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionDraft
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.baopu.inspect.OpinionConflictSide
import com.example.zhengdao.baopu.inspect.Severity
import com.example.zhengdao.baopu.inspect.Source
import com.example.zhengdao.baopu.userprofile.SimulatedUserStore
import com.example.zhengdao.baopu.userprofile.SimulatedUserWiring
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class Royal208ReconcileTest {

    private companion object {
        const val BASE = 1_796_875_200_000L
    }

    private lateinit var root: File
    private var previousRoot: File? = null

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1504-mem").toFile()
        previousRoot = DecisionLedger.installedRoot()
        DecisionLedger.install(root)
        RoyalDecisionLedger.resetForTest()
        SimulatedUserWiring.resetForTest()
    }

    @After
    fun tearDown() {
        SimulatedUserWiring.resetForTest()
        RoyalDecisionLedger.resetForTest()
        DecisionLedger.uninstallForTest()
        previousRoot?.let { DecisionLedger.install(it) }
        root.walkBottomUp().forEach { runCatching { it.setWritable(true) } }
        root.deleteRecursively()
    }

    private fun conflict(key: String): OpinionConflict = OpinionConflict(
        eventKey = "ev:1504:$key",
        a = OpinionConflictSide("漏账", Severity.CRITICAL, Source.PATROL),
        b = OpinionConflictSide("账实不符", Severity.MAJOR, Source.AUDIT),
        at = BASE - 10_000L,
        evidence = listOf("event:$key"),
    )

    private fun rows() = DecisionLedger.read(root)

    private fun ledgerFile() = DecisionLedger.fileIn(root)

    private fun simLines(): Int =
        SimulatedUserStore.fileIn(root).readText(Charsets.UTF_8).lines().count { it.isNotBlank() }

    private fun occurrences(text: String, needle: String): Int {
        var n = 0
        var i = 0
        while (true) {
            i = text.indexOf(needle, i)
            if (i < 0) return n
            n += 1
            i += needle.length
        }
    }

    @Test
    fun `故障窗口_御批成功后208写失败_对账恰补一条且御批950不重复`() {
        val c = conflict("fault-window")
        val obstruct = ledgerFile()
        assertTrue("用同名目录强制 208 追加失败", obstruct.mkdirs())

        val partial = ConflictRoyalWiring.record(c, RoyalVerdict.REJECT, BASE)
        assertEquals("御批落盘成功但 208 写失败 ⇒ 返回部分成功态", RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING, partial.status)
        assertTrue("权威账已生效", partial.authorityEffective)
        assertTrue("208 待补", partial.missing208)
        assertFalse("950 已成功", partial.missing950)
        assertNull("208 还没记上", partial.record)
        assertEquals("稳定事件键", "conflict:${c.id}:reject:$BASE", partial.eventKey)
        assertEquals("御批权威账已永久生效", 1, RoyalDecisionLedger.replay().size)
        assertTrue("208 此时没有这一行", rows().isEmpty())
        val royalBefore = RoyalDecisionLedger.fileIn(root).readBytes()
        val simBefore = SimulatedUserStore.fileIn(root).readBytes()
        val simLinesBefore = simLines()
        assertTrue("950 在御批落盘后已收到反馈", simLinesBefore > 0)
        assertTrue(obstruct.delete())

        val first = ConflictRoyalWiring.reconcile()
        assertFalse(first.aborted)
        assertEquals(1, first.scanned)
        assertEquals(1, first.appended)
        assertEquals(0, first.failed)
        val rec = rows().single()
        assertEquals(DecisionKind.ADVISOR_OPINION, rec.kind)
        assertEquals(DecisionActor.USER, rec.actor)
        assertEquals("已驳", rec.after)
        assertEquals(BASE, rec.atMs)
        assertFalse(rec.reversible)
        assertEquals("conflict:${c.id}:reject:$BASE", rec.evidence)
        assertTrue(rec.reason.contains("御案冲突裁决") && rec.reason.contains("已驳"))
        assertTrue("御批账一个字节都不改", royalBefore.contentEquals(RoyalDecisionLedger.fileIn(root).readBytes()))
        assertTrue("950 不被重新通知", simBefore.contentEquals(SimulatedUserStore.fileIn(root).readBytes()))
        assertEquals(simLinesBefore, simLines())

        RoyalDecisionLedger.resetForTest() // 模拟重启：进程内存清空，只认磁盘御批账
        val again = ConflictRoyalWiring.reconcile()
        assertEquals(0, again.appended)
        assertEquals(1, again.duplicate)
        assertEquals(1, rows().size)
        assertTrue("重启后对账也不重复写 950", simBefore.contentEquals(SimulatedUserStore.fileIn(root).readBytes()))
    }

    @Test
    fun `对账重复运行两次_第二次零补写且文件字节不变`() {
        val c = conflict("repeat")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertTrue(rows().isEmpty())

        val first = ConflictRoyalWiring.reconcile()
        assertEquals(1, first.appended)
        val bytesAfterFirst = ledgerFile().readBytes()
        val second = ConflictRoyalWiring.reconcile()
        assertEquals(0, second.appended)
        assertEquals(1, second.duplicate)
        assertEquals(1, rows().size)
        assertTrue("重复对账一个字节都不多写", bytesAfterFirst.contentEquals(ledgerFile().readBytes()))
    }

    @Test
    fun `没有御批时对账零写入不造账`() {
        val r = ConflictRoyalWiring.reconcile()
        assertEquals(0, r.scanned)
        assertEquals(0, r.appended)
        assertFalse(r.aborted)
        assertFalse("没有御批依据就不建 208 文件", ledgerFile().exists())
    }

    @Test
    fun `已有旧格式conflict行_不重写不补第二条且历史字节不动`() {
        val c = conflict("legacy")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(
            DecisionLedger.recordTo(
                root,
                DecisionDraft(
                    kind = DecisionKind.ADVISOR_OPINION,
                    actor = DecisionActor.USER,
                    reason = "御案冲突裁决（已批）：漏账／账实不符",
                    evidence = "conflict:${c.id}",
                    before = "PATROL:漏账 ／ AUDIT:账实不符",
                    after = "已批",
                    atMs = BASE,
                    reversible = false,
                ),
            ),
        )
        val old = rows().single()
        assertEquals("537 历史旧格式 evidence", "conflict:${c.id}", old.evidence)
        val before = ledgerFile().readBytes()

        val r = ConflictRoyalWiring.reconcile()
        assertEquals("旧格式行认作已记账 ⇒ 不补写", 0, r.appended)
        assertEquals(1, r.legacyHit)
        assertEquals(1, rows().size)
        assertTrue("历史 208 行一个字节都不改", before.contentEquals(ledgerFile().readBytes()))
    }

    @Test
    fun `同冲突不同时间裁定_旧行认领前者_后一次不被吞`() {
        val c = conflict("multi-time")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.HOLD, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(
            DecisionLedger.recordTo(
                root,
                DecisionDraft(
                    kind = DecisionKind.ADVISOR_OPINION,
                    actor = DecisionActor.USER,
                    reason = "御案冲突裁决（已搁置）：漏账／账实不符",
                    evidence = "conflict:${c.id}",
                    before = "PATROL:漏账 ／ AUDIT:账实不符",
                    after = "已搁置",
                    atMs = BASE,
                    reversible = false,
                ),
            ),
        )
        val firstRowBytes = ledgerFile().readBytes()
        // 第二次裁定：御批已落盘、208 缺失（模拟 208 写失败后的状态）
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE + 1_000L, suggestion = "漏账／账实不符"))
        assertEquals(1, rows().size)

        val r = ConflictRoyalWiring.reconcile()
        assertEquals(1, r.legacyHit)
        assertEquals("后一次裁定必须单独补写", 1, r.appended)
        val all = rows()
        assertEquals(2, all.size)
        val old = all.first { it.evidence == "conflict:${c.id}" }
        assertEquals("已搁置", old.after)
        assertEquals(BASE, old.atMs)
        val added = all.first { it.evidence != "conflict:${c.id}" }
        assertEquals("已批", added.after)
        assertEquals(BASE + 1_000L, added.atMs)
        assertEquals("conflict:${c.id}:approve:${BASE + 1_000L}", added.evidence)
        val afterBytes = ledgerFile().readBytes()
        assertTrue(
            "旧行原样保留在文件开头（只追加不改写）",
            afterBytes.size > firstRowBytes.size &&
                afterBytes.copyOfRange(0, firstRowBytes.size).contentEquals(firstRowBytes),
        )
    }

    @Test
    fun `同冲突两条御批都缺208_按事件键各补一条且重复对账不重复`() {
        val c = conflict("multi-missing")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.REJECT, BASE + 2_000L, suggestion = "漏账／账实不符"))
        assertTrue(rows().isEmpty())

        val r = ConflictRoyalWiring.reconcile()
        assertEquals(2, r.appended)
        val all = rows()
        assertEquals(2, all.size)
        assertEquals(setOf("已批", "已驳"), all.map { it.after }.toSet())
        assertEquals(
            setOf("conflict:${c.id}:approve:$BASE", "conflict:${c.id}:reject:${BASE + 2_000L}"),
            all.map { it.evidence }.toSet(),
        )
        val again = ConflictRoyalWiring.reconcile()
        assertEquals(0, again.appended)
        assertEquals(2, again.duplicate)
        assertEquals(2, rows().size)
    }

    @Test
    fun `208坏行_对账整次不写并保留坏行与已有合法行`() {
        val c1 = conflict("bad-1")
        assertNotNull(ConflictRoyalWiring.record(c1, RoyalVerdict.APPROVE, BASE))
        ledgerFile().appendText("not-json-bad-line\n", Charsets.UTF_8)
        val c2 = conflict("bad-2")
        assertNotNull(RoyalDecisionLedger.record(c2.id, RoyalVerdict.REJECT, BASE + 1_000L, suggestion = "漏账／账实不符"))
        val before = ledgerFile().readBytes()

        val r = ConflictRoyalWiring.reconcile()
        assertTrue("208 有坏行 ⇒ 整次中止不追加", r.aborted)
        assertEquals(0, r.appended)
        assertEquals(0, r.failed)
        assertTrue("坏行与已有行一个字节不动", before.contentEquals(ledgerFile().readBytes()))
        assertEquals("已有合法行仍可读", 1, rows().size)
    }

    @Test
    fun `208不是普通文件_对账读失败不写不崩`() {
        val c = conflict("dir-208")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        assertTrue(ledgerFile().mkdirs())

        val r = ConflictRoyalWiring.reconcile()
        assertTrue(r.aborted)
        assertEquals(0, r.appended)
        assertTrue(ledgerFile().isDirectory)
    }

    @Test
    fun `御批账读失败或全是坏行_不写208不崩`() {
        assertTrue(RoyalDecisionLedger.fileIn(root).mkdirs())
        val readFail = ConflictRoyalWiring.reconcile()
        assertEquals(0, readFail.scanned)
        assertEquals(0, readFail.appended)
        assertFalse(ledgerFile().exists())
        assertTrue(RoyalDecisionLedger.fileIn(root).delete())

        RoyalDecisionLedger.fileIn(root).writeText("{broken-royal-line\n", Charsets.UTF_8)
        val badOnly = ConflictRoyalWiring.reconcile()
        assertEquals(0, badOnly.scanned)
        assertEquals(0, badOnly.appended)
        assertFalse("坏御批行不补造 208", ledgerFile().exists())
    }

    @Test
    fun `御批账混坏行_只补可解析御批_不丢已有行`() {
        val c = conflict("mixed-royal")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        RoyalDecisionLedger.fileIn(root).appendText("{broken-royal-line\n", Charsets.UTF_8)

        val r = ConflictRoyalWiring.reconcile()
        assertEquals(1, r.scanned)
        assertEquals(1, r.appended)
        assertEquals(1, rows().size)
        assertTrue(RoyalDecisionLedger.fileIn(root).readText(Charsets.UTF_8).contains("{broken-royal-line"))
    }

    @Test
    fun `208写失败_当次不虚报不丢行_解除后可重试补齐`() {
        val c1 = conflict("wfail-1")
        assertNotNull(ConflictRoyalWiring.record(c1, RoyalVerdict.APPROVE, BASE))
        val f = ledgerFile()
        assertTrue("置只读以注入 208 追加失败", f.setWritable(false))
        try {
            val c2 = conflict("wfail-2")
            assertNotNull(RoyalDecisionLedger.record(c2.id, RoyalVerdict.REJECT, BASE + 1_000L, suggestion = "漏账／账实不符"))
            val before = f.readBytes()
            val r = ConflictRoyalWiring.reconcile()
            assertEquals("写失败上报为 failed，不算 aborted", 1, r.failed)
            assertFalse(r.aborted)
            assertEquals(0, r.appended)
            assertTrue("写失败不动已有行", before.contentEquals(f.readBytes()))
            assertEquals(1, rows().size)
        } finally {
            f.setWritable(true)
        }
        val ok = ConflictRoyalWiring.reconcile()
        assertEquals("解除失败后重试补齐", 1, ok.appended)
        assertEquals(2, rows().size)
    }

    @Test
    fun `普通御案不补208_只补冲突御批`() {
        assertNotNull(RoyalDecisionLedger.record("op:1700000000000:t1:9", RoyalVerdict.APPROVE, BASE))
        val r = ConflictRoyalWiring.reconcile()
        assertEquals(0, r.scanned)
        assertEquals(0, r.appended)
        assertFalse("普通御案从来没有 208 行，不许补造", ledgerFile().exists())
    }

    @Test
    fun `并发对账_只补一条`() {
        val c = conflict("concurrent")
        assertNotNull(RoyalDecisionLedger.record(c.id, RoyalVerdict.APPROVE, BASE, suggestion = "漏账／账实不符"))
        val n = 6
        val gate = CountDownLatch(1)
        val done = CountDownLatch(n)
        val results = Collections.synchronizedList(mutableListOf<Royal208ReconcileResult>())
        val threads = (1..n).map {
            Thread {
                try {
                    gate.await()
                    results += ConflictRoyalWiring.reconcile()
                } finally {
                    done.countDown()
                }
            }
        }
        threads.forEach { it.start() }
        gate.countDown()
        assertTrue("并发对账须在限定时间内完成", done.await(15, TimeUnit.SECONDS))
        threads.forEach { it.join(2_000L) }

        assertEquals("并发重放合计只补一条", 1, results.sumOf { it.appended })
        assertTrue(results.none { it.failed > 0 || it.aborted })
        assertEquals(1, rows().size)
    }

    @Test
    fun `源码闸_补偿入口接在真实生产触发点且负例被咬住`() {
        val runtime = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")
            .readText(Charsets.UTF_8)
        val trigger = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt")
            .readText(Charsets.UTF_8)
        val wiring = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/agent/ConflictRoyalWiring.kt")
            .readText(Charsets.UTF_8)
        val call = "ConflictRoyalWiring.reconcile()"

        assertEquals("启动装配后恰一处对账调用", 1, occurrences(runtime, call))
        assertEquals("收工同步链恰一处对账调用", 1, occurrences(trigger, call))
        val installAt = runtime.indexOf("DecisionLedger.install(")
        val syncAt = runtime.indexOf("VerdictExperienceStore.sync()")
        val runtimeCallAt = runtime.indexOf(call)
        assertTrue("判断顺序：两个账本根（DecisionLedger.install）先装配", installAt in 0 until runtimeCallAt)
        assertTrue("判决经验回灌 sync 之后再对账", syncAt in 0 until runtimeCallAt)
        assertTrue("收工对账包在 safe 兜底壳里", trigger.contains("safe(\"御批208补偿\")"))
        assertTrue("收工触发里对账调用在 safe 块之后", trigger.indexOf(call) > trigger.indexOf("safe(\"御批208补偿\")"))

        // 补偿路径不碰 950 通知、不改 537 正常落盘调用（1498/1472 边界）
        assertFalse("补偿不重新触发 950 通知", wiring.contains("SimulatedUserWiring.onUserVerdict("))
        assertTrue(
            "537 正常落盘调用原样保留（不改 208 既有语义）",
            wiring.contains("RoyalDecisionLedger.record(conflict.id, verdict, now, suggestion = suggestion) ?: return null"),
        )
        assertTrue("旧格式前缀仍在（旧行兼容）", wiring.contains("\"conflict:${'$'}{conflict.id}\""))

        // 负例自检：把调用删掉后原判据必须变红
        assertEquals(0, occurrences(runtime.replace(call, ""), call))
        assertEquals(0, occurrences(trigger.replace(call, ""), call))
    }
}
