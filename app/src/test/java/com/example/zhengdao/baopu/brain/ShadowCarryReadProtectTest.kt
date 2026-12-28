// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零二批 · SNN 影子状态读取失败保护与唯一临时文件：
//   S0 四态来源（CarrySource）：VALID（含 v0 迁移）、ABSENT、CORRUPT、READ_FAILED；
//   S1 读 I/O 失败（注入 IOException ＋ 状态路径被目录占用的真实 OS 读错）：
//      旧档字节不变、不隔离不删、不落新状态、不登记持久网、save 拒绝、可观测不崩；
//   S2 读取失败的账根超 TTL 清理只清内存桶，不删旧档；
//   S3 ABSENT 保持首次新网且允许保存；坏 JSON 仍按 .bad 隔离（与读失败保护相反）；
//   S4 临时文件名每次唯一（同目录、非固定 .tmp）；失败只清本次临时文件不误删别人的；
//   S5 双写/多写手并发：临时文件不冲突、无残留、最终为完整一份。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ShadowCarryReadProtectTest {

    private val feed = ShadowFeed("glans", proxyTier = 2, stimulusTier = 2, elapsedMs = 6000)
    private val t0 = 1_800_000_000_000L

    private fun stateFile(dir: File): File = File(dir, ShadowRecorder.STATE_FILE_NAME)
    private fun badFile(dir: File): File =
        File(dir, ShadowRecorder.STATE_FILE_NAME + ShadowRecorder.STATE_BAD_SUFFIX)

    private fun noTempLeft(dir: File): Boolean =
        dir.listFiles().orEmpty().none { it.name.startsWith(ShadowRecorder.STATE_FILE_NAME + ".tmp") }

    private fun resetAll() {
        ShadowRecorder.readStateTestHook = null
        ShadowRecorder.beforeReplaceTestHook = null
        BrainShadow.resetForTest()
        ShadowCarry.resetForTest()
    }

    @Before
    fun setUp() = resetAll()

    @After
    fun tearDown() = resetAll()

    @Test
    fun `S0_VALID四态_正常恢复与v0迁移都归VALID`() {
        TempSandbox.use("zd1502-valid") { dir ->
            BrainShadow.onRoundEnd(dir, 1, listOf(feed), nowMs = t0)
            resetAll()
            val net = ShadowCarry.netFor(dir, "glans", t0)
            assertTrue(net.neurons.any { it.spikes > 0 })
            assertEquals("正常恢复归 VALID", CarrySource.VALID, ShadowCarry.sourceOf(dir))
            assertTrue(ShadowCarry.statusLine().contains("状态=已恢复"))
        }
        TempSandbox.use("zd1502-v0src") { dir ->
            resetAll()
            val n = LifParams.N_TOTAL
            val v = List(n) { 0.5 }.joinToString(",")
            val theta = List(n) { 1.5 }.joinToString(",")
            val spikes = List(n) { 3 }.joinToString(",")
            stateFile(dir).writeText(
                "{\"savedAtMs\":$t0,\"zones\":[{\"zoneId\":\"glans\"," +
                    "\"v\":[$v],\"theta\":[$theta],\"spikes\":[$spikes]}]}",
                Charsets.UTF_8,
            )
            ShadowCarry.netFor(dir, "glans", t0)
            assertEquals("v0 迁移仍归 VALID", CarrySource.VALID, ShadowCarry.sourceOf(dir))
            assertTrue(ShadowCarry.statusLine().contains("状态=已迁移"))
        }
    }

    @Test
    fun `S1_读IO失败_旧档字节不变不隔离不删不落新状态且不崩`() {
        TempSandbox.use("zd1502-read-fail") { dir ->
            assertEquals(1, BrainShadow.onRoundEnd(dir, 1, listOf(feed), nowMs = t0))
            val file = stateFile(dir)
            val before = file.readBytes().toList()
            resetAll()

            ShadowRecorder.readStateTestHook = { throw IOException("1502 注入：文件存在但读失败") }
            val wrote = BrainShadow.onRoundEnd(dir, 2, listOf(feed), nowMs = t0 + 1000)
            assertEquals("读取失败不得影响本轮账行（主链不崩）", 1, wrote)
            assertEquals(CarrySource.READ_FAILED, ShadowCarry.sourceOf(dir))
            assertTrue("状态必须可观测：${ShadowCarry.statusLine()}", "状态=读取失败" in ShadowCarry.statusLine())
            assertTrue("快照必须报落盘失败：${BrainShadow.snapshotLine()}", "落盘=失败" in BrainShadow.snapshotLine())
            assertEquals("旧档字节必须逐字节不变", before, file.readBytes().toList())
            assertTrue("旧档仍在原路径", file.isFile)
            assertFalse("读失败绝不隔离成 .bad", badFile(dir).exists())
            assertEquals("读失败桶不得登记持久网", 0, ShadowCarry.heldZones(dir))
            assertFalse("读失败期间 save 必须拒绝", ShadowCarry.save(dir, t0 + 2000))
            assertEquals("save 拒绝后旧档仍逐字节不变", before, file.readBytes().toList())
            assertTrue("不得留临时文件", noTempLeft(dir))
            assertEquals("账本仍照常追加", 2, File(dir, ShadowRecorder.FILE_NAME).readLines(Charsets.UTF_8).size)

            resetAll()
            val restored = ShadowCarry.netFor(dir, "glans", t0 + 3000)
            assertEquals("故障解除重启后旧档可恢复 ⇒ VALID", CarrySource.VALID, ShadowCarry.sourceOf(dir))
            assertTrue("恢复出的状态应保留原运行态", restored.neurons.any { it.spikes > 0 })
        }
    }

    @Test
    fun `S1_状态路径存在但读不了_目录占位触发真实OS读错_原路径不删不隔离`() {
        TempSandbox.use("zd1502-dir-fail") { dir ->
            val blocker = stateFile(dir)
            assertTrue(blocker.mkdirs())
            val keep = File(blocker, "keep.txt").apply { writeText("old", Charsets.UTF_8) }
            val outcome = ShadowRecorder.readState(dir)
            assertEquals("存在但不能按文件读必须判 FAILED", StateReadKind.FAILED, outcome.kind)
            assertTrue("应带异常类别：${outcome.detail}", outcome.detail.isNotBlank())
            val net = ShadowCarry.netFor(dir, "glans", t0)
            assertEquals("glans", net.zoneId)
            assertEquals(CarrySource.READ_FAILED, ShadowCarry.sourceOf(dir))
            assertTrue(ShadowCarry.statusLine().contains("状态=读取失败"))
            assertFalse("不覆盖：save 拒绝", ShadowCarry.save(dir, t0))
            assertTrue("原路径（目录）仍在", blocker.isDirectory)
            assertEquals("目录内容未动", "old", keep.readText(Charsets.UTF_8))
            assertFalse("不隔离 .bad", badFile(dir).exists())
            assertEquals("不登记持久网", 0, ShadowCarry.heldZones(dir))
        }
    }

    @Test
    fun `S2_读取失败过期清理只清内存桶_不删旧档`() {
        TempSandbox.use("zd1502-prune") { dir ->
            BrainShadow.onRoundEnd(dir, 1, listOf(feed), nowMs = t0)
            val before = stateFile(dir).readBytes().toList()
            resetAll()
            ShadowRecorder.readStateTestHook = { throw IOException("1502 注入：读失败") }
            ShadowCarry.netFor(dir, "glans", t0 + 1000)
            assertEquals(CarrySource.READ_FAILED, ShadowCarry.sourceOf(dir))
            val removed = ShadowCarry.pruneExpired(t0 + 1000 + ShadowCarry.STATE_TTL_MS + 1)
            assertEquals("超 TTL 只清内存桶", 1, removed)
            assertTrue("旧档绝不能被 prune 删掉", stateFile(dir).isFile)
            assertEquals("旧档字节不变", before, stateFile(dir).readBytes().toList())
            assertFalse("不隔离 .bad", badFile(dir).exists())
        }
    }

    @Test
    fun `S3_真absent_保持首次新网且允许保存`() {
        TempSandbox.use("zd1502-absent") { dir ->
            assertEquals(StateReadKind.ABSENT, ShadowRecorder.readState(dir).kind)
            val net = ShadowCarry.netFor(dir, "glans", t0)
            assertTrue(net.neurons.all { it.potential == LifParams.V_REST && it.spikes == 0 && it.carryState().refractory == 0 })
            assertEquals(CarrySource.ABSENT, ShadowCarry.sourceOf(dir))
            assertTrue("状态=新网：${ShadowCarry.statusLine()}", "状态=新网" in ShadowCarry.statusLine())
            assertTrue("absent 允许正常保存", ShadowCarry.save(dir, t0))
            assertTrue("首次保存应建状态文件", stateFile(dir).isFile)
            assertFalse("absent 不隔离", badFile(dir).exists())
            assertTrue(noTempLeft(dir))
        }
    }

    @Test
    fun `S3_坏JSON仍隔离_与读失败保护相反`() {
        TempSandbox.use("zd1502-bad") { dir ->
            stateFile(dir).writeText("{not json", Charsets.UTF_8)
            val net = ShadowCarry.netFor(dir, "glans", t0)
            assertTrue(net.neurons.all { it.spikes == 0 })
            assertEquals(CarrySource.CORRUPT, ShadowCarry.sourceOf(dir))
            assertTrue(ShadowCarry.statusLine().contains("状态=损坏已隔离"))
            assertFalse("坏档移走", stateFile(dir).exists())
            assertTrue("坏档进 .bad", badFile(dir).isFile)
        }
    }

    @Test
    fun `S4_临时文件名每次唯一_同目录且不是固定tmp`() {
        TempSandbox.use("zd1502-tmpname") { dir ->
            val a = ShadowRecorder.newTempFile(dir)
            val b = ShadowRecorder.newTempFile(dir)
            assertNotEquals("每次临时文件名必须不同", a.name, b.name)
            assertEquals("临时文件必须同目录", dir.canonicalFile, a.parentFile.canonicalFile)
            assertEquals(dir.canonicalFile, b.parentFile.canonicalFile)
            assertNotEquals("不许固定 .tmp", ShadowRecorder.STATE_FILE_NAME + ".tmp", a.name)
            assertTrue("必须带唯一后缀：${a.name}", a.name.startsWith(ShadowRecorder.STATE_FILE_NAME + ".tmp."))
            assertFalse("只造名字不建文件", a.exists() || b.exists())
        }
    }

    @Test
    fun `S4_保存失败只清本次临时文件_不误删别人的`() {
        TempSandbox.use("zd1502-cleanup") { dir ->
            val blocker = stateFile(dir)
            assertTrue(blocker.mkdirs())
            val keep = File(blocker, "keep.txt").apply { writeText("old", Charsets.UTF_8) }
            val other = File(dir, ShadowRecorder.STATE_FILE_NAME + ".tmp.other-writer").apply {
                writeText("other", Charsets.UTF_8)
            }
            val namesBefore = dir.listFiles().orEmpty().map { it.name }.sorted()
            assertFalse("目标被目录占用时保存必须失败", ShadowRecorder.writeState(dir, "{\"version\":1}"))
            val namesAfter = dir.listFiles().orEmpty().map { it.name }.sorted()
            assertEquals("只清自己的临时文件，别人的临时文件与原有项必须还在", namesBefore, namesAfter)
            assertEquals("别人的临时文件内容不动", "other", other.readText(Charsets.UTF_8))
            assertEquals("占用目录内容不动", "old", keep.readText(Charsets.UTF_8))
        }
    }

    @Test
    fun `S5_双写并发_临时文件互不冲突且都成功_最终为完整一份`() {
        TempSandbox.use("zd1502-double") { dir ->
            val wroteFirst = CountDownLatch(1)
            val releaseFirst = CountDownLatch(1)
            val seen = Collections.synchronizedList(mutableListOf<String>())
            ShadowRecorder.beforeReplaceTestHook = { tmp, _ ->
                seen += tmp.name
                if (Thread.currentThread().name == "zd1502-writer-A") {
                    wroteFirst.countDown()
                    assertTrue("等待第二写手超时", releaseFirst.await(10, TimeUnit.SECONDS))
                }
            }
            val payloadA = "{\"version\":1,\"savedAtMs\":1,\"zones\":[]}"
            val payloadB = "{\"version\":1,\"savedAtMs\":2,\"zones\":[]}"
            val resultA = AtomicBoolean(false)
            val threadA = Thread({ resultA.set(ShadowRecorder.writeState(dir, payloadA)) }, "zd1502-writer-A")
            threadA.start()
            val secondOk = try {
                assertTrue("第一写手未到改名前钩子", wroteFirst.await(10, TimeUnit.SECONDS))
                ShadowRecorder.writeState(dir, payloadB)
            } finally {
                releaseFirst.countDown()
            }
            threadA.join(10_000)
            assertFalse("第一写手线程未结束", threadA.isAlive)
            assertTrue("第二写手必须成功", secondOk)
            assertTrue("第一写手也必须成功（临时文件被覆盖/移走即失败）", resultA.get())
            assertEquals("两次临时文件名必须不同", 2, seen.distinct().size)
            assertTrue(
                "临时文件名必须在账根同目录且非固定 .tmp",
                seen.all { it.startsWith(ShadowRecorder.STATE_FILE_NAME + ".tmp.") && it != ShadowRecorder.STATE_FILE_NAME + ".tmp" },
            )
            assertEquals("后完成的第一写手内容应完整落盘", payloadA, stateFile(dir).readText(Charsets.UTF_8))
            assertTrue("不得留临时文件", noTempLeft(dir))
        }
    }

    @Test
    fun `S5_多写手并发保存_无临时残留且最终为完整一份`() {
        TempSandbox.use("zd1502-stress") { dir ->
            val n = 8
            val payloads = List(n) { "{\"version\":1,\"savedAtMs\":$it,\"zones\":[]}" }
            val start = CountDownLatch(1)
            val done = CountDownLatch(n)
            val okCount = AtomicInteger(0)
            val errors = Collections.synchronizedList(mutableListOf<Throwable>())
            val threads = List(n) { i ->
                Thread({
                    try {
                        start.await(10, TimeUnit.SECONDS)
                        if (ShadowRecorder.writeState(dir, payloads[i])) okCount.incrementAndGet()
                    } catch (t: Throwable) {
                        errors += t
                    } finally {
                        done.countDown()
                    }
                }, "zd1502-stress-$i")
            }
            threads.forEach { it.start() }
            start.countDown()
            assertTrue("并发写手未在限时内结束", done.await(20, TimeUnit.SECONDS))
            threads.forEach { it.join(5000) }
            assertTrue("写状态不得抛异常：$errors", errors.isEmpty())
            assertTrue("至少一笔成功", okCount.get() >= 1)
            val finalText = stateFile(dir).readText(Charsets.UTF_8)
            assertTrue("最终必须是某一次完整写入，不得交错：$finalText", finalText in payloads)
            assertTrue("并发后不得留临时文件", noTempLeft(dir))
        }
    }
}
