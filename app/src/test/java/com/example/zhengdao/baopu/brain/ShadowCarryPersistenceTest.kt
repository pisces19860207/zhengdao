// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十批 · SNN 跨进程状态持久化行为断言（R1–R5）：
//   R1 轮末落盘 / 重启读回 / 门面只读口 / 生产读写锚点；
//   R2 模拟进程重启后五类状态（V、θ、不应期、lastSpikes、spikes）逐项一致，下一轮账行一致；
//   R3 v0 迁移（补默认值并写回 v1）、未来版本不兼容隔离、坏 JSON 隔离、单区坏档只丢该区；
//   R4 TTL 过期删档、byRoot 过期清理、安静轮不重写 / 静息首轮不建状态文件；
//   R5 默认关零落盘、已有状态文件不被触碰、门面 absent、排序器零引用。
package com.example.zhengdao.baopu.brain

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ShadowCarryPersistenceTest {

    private val feed = ShadowFeed("glans", proxyTier = 2, stimulusTier = 2, elapsedMs = 6000)
    private val quiet = ShadowFeed("glans", proxyTier = 0, stimulusTier = 0, elapsedMs = 6000)
    private val t0 = 1_800_000_000_000L
    private val n = LifParams.N_TOTAL

    private data class NetState(val neurons: List<NeuronCarry>, val lastSpikes: List<Boolean>)

    private fun stateOf(net: ShadowNet): NetState =
        NetState(net.neurons.map { it.carryState() }, net.lastSpikes.toList())

    private fun stateFile(dir: File): File = File(dir, ShadowRecorder.STATE_FILE_NAME)

    private fun spikeRateOf(line: String): String =
        Regex("\"spikeRate\":([0-9.]+)").find(line)?.groupValues?.get(1)
            ?: error("账行缺 spikeRate：$line")

    private fun resetAll() {
        BrainShadow.resetForTest()
        ShadowCarry.resetForTest()
    }

    @Before
    fun setUp() = resetAll()

    @After
    fun tearDown() = resetAll()

    @Test
    fun `R1_轮末落盘状态文件_重启读回与门面只读出口`() {
        TempSandbox.use("zd1470-r1") { dir ->
            val wrote = BrainShadow.onRoundEnd(dir, 7, listOf(feed), nowMs = t0)
            assertEquals(1, wrote)
            val file = stateFile(dir)
            assertTrue("轮末必须落盘状态文件 ${file.name}", file.isFile)
            assertFalse("原子写完不许留临时文件", File(dir, ShadowRecorder.STATE_FILE_NAME + ".tmp").exists())
            val text = file.readText(Charsets.UTF_8)
            assertTrue("状态文件必须带 v1 头：$text", text.startsWith("{\"version\":1,"))
            assertTrue("必须写保存时刻：$text", "\"savedAtMs\":$t0" in text)
            assertTrue("必须含物类：$text", "\"zoneId\":\"glans\"" in text)
            for (key in listOf("\"v\":[", "\"theta\":[", "\"refractory\":[", "\"spikes\":[", "\"lastSpikes\":[")) {
                assertTrue("状态文件缺字段 $key", key in text)
            }
            assertTrue("快照须报落盘：${BrainShadow.snapshotLine()}", "落盘=已存" in BrainShadow.snapshotLine())
            val before = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertTrue("跑完应离开静息", before.neurons.any { it.spikes > 0 })
            assertEquals(WorldModel.snnCarry(), SimStep.snnCarry())
            val line = WorldModel.snnCarry()
            assertTrue("门面回显行头：$line", line.startsWith("[SNN跨进程] 版本=1"))
            assertTrue("门面回显物类：$line", "物类=1" in line)
            assertTrue("门面回显落盘：$line", "落盘=是" in line)
            resetAll()
            assertEquals("清内存后门面 absent", ShadowCarry.ABSENT, WorldModel.snnCarry())
            val restored = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertEquals("重启后从文件逐项恢复", before, restored)
        }
    }

    @Test
    fun `R1_生产读写锚点都在源里`() {
        val brain = "app/src/main/java/com/example/zhengdao/baopu/"
        val shadow = SrcRoots.find("${brain}brain/BrainShadow.kt").readText()
        val carry = SrcRoots.find("${brain}brain/ShadowCarry.kt").readText()
        val recorder = SrcRoots.find("${brain}brain/ShadowRecorder.kt").readText()
        assertTrue(shadow.contains("ShadowCarry.save(globalRoot, nowMs)"))
        assertTrue(shadow.contains("ShadowCarry.netFor(globalRoot, feed.zoneId, nowMs)"))
        assertTrue(carry.contains("ShadowRecorder.writeState(root, text)"))
        assertTrue(carry.contains("ShadowRecorder.readState(bucket.root)"))
        assertTrue(recorder.contains("fun writeState(") && recorder.contains("fun readState("))
        assertTrue(
            SrcRoots.find("${brain}inspect/TriggerWiring.kt").readText()
                .contains("BrainShadow.onRoundEnd(root, round, feeds, enabled = true, nowMs = nowMs)"),
        )
        assertTrue(
            SrcRoots.find("${brain}state/simulate/SimStep.kt").readText()
                .contains("fun snnCarry(): String = BrainShadow.carryStateLine()"),
        )
        assertTrue(
            SrcRoots.find("${brain}worldmodel/WorldModel.kt").readText()
                .contains("fun snnCarry(): String = SimStep.snnCarry()"),
        )
    }

    @Test
    fun `R2_重启一致_五类状态逐项一致且下一轮账行与不重启相同`() {
        TempSandbox.use("zd1470-r2-a") { a ->
            resetAll()
            BrainShadow.onRoundEnd(a, 1, listOf(feed), nowMs = t0)
            BrainShadow.onRoundEnd(a, 2, listOf(feed), nowMs = t0 + 1000)
            val ratesA = File(a, ShadowRecorder.FILE_NAME).readLines(Charsets.UTF_8).map { spikeRateOf(it) }
            val stateA = stateOf(ShadowCarry.netFor(a, "glans", t0 + 1000))
            TempSandbox.use("zd1470-r2-b") { b ->
                resetAll()
                BrainShadow.onRoundEnd(b, 1, listOf(feed), nowMs = t0)
                val after1 = stateOf(ShadowCarry.netFor(b, "glans", t0))
                assertTrue("轮 1 后阈值应高于基线", after1.neurons.any { it.threshold > LifParams.THETA_BASE })
                resetAll()
                val restored = stateOf(ShadowCarry.netFor(b, "glans", t0))
                assertEquals("重启后五类状态逐项一致", after1, restored)
                BrainShadow.onRoundEnd(b, 2, listOf(feed), nowMs = t0 + 1000)
                val ratesB = File(b, ShadowRecorder.FILE_NAME).readLines(Charsets.UTF_8).map { spikeRateOf(it) }
                assertEquals("两轮账行 spikeRate 与不重启逐行一致", ratesA, ratesB)
                assertEquals("第二轮末状态逐项一致", stateA, stateOf(ShadowCarry.netFor(b, "glans", t0 + 1000)))
            }
        }
    }

    @Test
    fun `R2_五类状态全字段往返_非零不应期与上一步放电也落盘`() {
        TempSandbox.use("zd1470-fields") { dir ->
            val net = ShadowCarry.netFor(dir, "glans", t0)
            net.neurons.forEachIndexed { i, neuron ->
                neuron.restoreCarry(
                    NeuronCarry(
                        potential = 0.125 + i * 0.01,
                        threshold = 1.0 + (i % 5) * 0.05,
                        refractory = i % (LifParams.REFRACTORY_STEPS + 1),
                        spikes = i,
                    ),
                )
            }
            net.lastSpikes = BooleanArray(n) { it % 3 == 1 }
            val crafted = stateOf(net)
            assertTrue("构造态应含非零不应期", crafted.neurons.any { it.refractory > 0 })
            assertTrue("构造态应含上一步放电", crafted.lastSpikes.any { it } && crafted.lastSpikes.any { !it })
            assertTrue(ShadowCarry.save(dir, t0))
            resetAll()
            assertEquals("五类字段逐位往返", crafted, stateOf(ShadowCarry.netFor(dir, "glans", t0)))
        }
    }

    @Test
    fun `R3_v0迁移_缺字段补默认并写回v1`() {
        TempSandbox.use("zd1470-v0") { dir ->
            val v = List(n) { 0.5 }.joinToString(",")
            val theta = List(n) { 1.5 }.joinToString(",")
            val spikes = List(n) { 3 }.joinToString(",")
            val legacy = "{\"savedAtMs\":$t0,\"zones\":[{\"zoneId\":\"glans\"," +
                "\"v\":[$v],\"theta\":[$theta],\"spikes\":[$spikes]}]}"
            stateFile(dir).writeText(legacy, Charsets.UTF_8)
            val state = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertTrue(state.neurons.all { it.potential == 0.5 && it.threshold == 1.5 && it.spikes == 3 })
            assertTrue("v0 缺不应期 ⇒ 补 0", state.neurons.all { it.refractory == 0 })
            assertTrue("v0 缺上一步放电 ⇒ 全 false", state.lastSpikes.none { it })
            assertTrue("状态行应报已迁移：${ShadowCarry.statusLine()}", "状态=已迁移" in ShadowCarry.statusLine())
            // 安静轮也要把迁移后的 v1 写回（pendingUpgrade）
            BrainShadow.onRoundEnd(dir, 1, listOf(quiet), nowMs = t0)
            val migrated = stateFile(dir).readText(Charsets.UTF_8)
            assertTrue("迁移后必须写回 v1", migrated.startsWith("{\"version\":1,"))
            assertTrue("v1 必须带不应期与上一步放电", "\"refractory\":[" in migrated && "\"lastSpikes\":[" in migrated)
            resetAll()
            assertEquals("迁移结果重启后可读回", state, stateOf(ShadowCarry.netFor(dir, "glans", t0)))
        }
    }

    @Test
    fun `R3_v0迁移_整数写法数值也接受`() {
        TempSandbox.use("zd1470-v0-int") { dir ->
            val v = List(n) { 0 }.joinToString(",")
            val theta = List(n) { 1 }.joinToString(",")
            val spikes = List(n) { 0 }.joinToString(",")
            val legacy = "{\"savedAtMs\":$t0,\"zones\":[{\"zoneId\":\"glans\"," +
                "\"v\":[$v],\"theta\":[$theta],\"spikes\":[$spikes]}]}"
            stateFile(dir).writeText(legacy, Charsets.UTF_8)
            val state = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertTrue(
                "v0 的整数写法 v=0/theta=1/spikes=0 必须恢复，不得判坏区",
                state.neurons.all { it.potential == 0.0 && it.threshold == 1.0 && it.spikes == 0 },
            )
            assertTrue("状态行应报已迁移：${ShadowCarry.statusLine()}", "状态=已迁移" in ShadowCarry.statusLine())
        }
    }

    @Test
    fun `R3_未来版本不兼容_隔离并从零不崩`() {
        TempSandbox.use("zd1470-v99") { dir ->
            stateFile(dir).writeText("{\"version\":99,\"savedAtMs\":$t0,\"zones\":[]}", Charsets.UTF_8)
            val state = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertTrue(
                "不兼容版必须从零开始",
                state.neurons.all { it.potential == LifParams.V_REST && it.spikes == 0 && it.refractory == 0 },
            )
            assertTrue(state.lastSpikes.none { it })
            assertFalse("原文件应移走", stateFile(dir).isFile)
            assertTrue(File(dir, ShadowRecorder.STATE_FILE_NAME + ShadowRecorder.STATE_BAD_SUFFIX).isFile)
            assertTrue(ShadowCarry.statusLine().contains("状态=不兼容已隔离"))
            assertEquals(1, BrainShadow.onRoundEnd(dir, 1, listOf(feed), nowMs = t0))
            assertTrue("下一轮应重写 v1", stateFile(dir).readText(Charsets.UTF_8).startsWith("{\"version\":1,"))
        }
    }

    @Test
    fun `R3_坏JSON与单区坏档_损坏隔离或只丢坏区`() {
        TempSandbox.use("zd1470-bad-json") { dir ->
            stateFile(dir).writeText("{not json", Charsets.UTF_8)
            val state = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertTrue(state.neurons.all { it.spikes == 0 })
            assertTrue(ShadowCarry.statusLine().contains("状态=损坏已隔离"))
            assertTrue(File(dir, ShadowRecorder.STATE_FILE_NAME + ShadowRecorder.STATE_BAD_SUFFIX).isFile)
        }
        TempSandbox.use("zd1470-partial") { dir ->
            val good = ZoneCarryState(
                "glans", LifParams.SEED, DoubleArray(n) { 0.5 }, DoubleArray(n) { 1.0 },
                IntArray(n), IntArray(n) { 2 }, BooleanArray(n),
            )
            val bad = ZoneCarryState(
                "shaft", LifParams.SEED, DoubleArray(n - 1) { 0.5 }, DoubleArray(n) { 1.0 },
                IntArray(n), IntArray(n), BooleanArray(n),
            )
            stateFile(dir).writeText(
                ShadowCarryFormat.encode(CarrySnapshot(1, t0, listOf(good, bad))),
                Charsets.UTF_8,
            )
            val glans = stateOf(ShadowCarry.netFor(dir, "glans", t0))
            assertEquals("好区照常恢复", 2, glans.neurons.first().spikes)
            val shaft = stateOf(ShadowCarry.netFor(dir, "shaft", t0))
            assertTrue("坏区从零", shaft.neurons.all { it.spikes == 0 })
            assertTrue(ShadowCarry.statusLine().contains("状态=已恢复"))
        }
    }

    @Test
    fun `R4_TTL过期_未超恢复_超时删档并从零`() {
        TempSandbox.use("zd1470-ttl") { dir ->
            BrainShadow.onRoundEnd(dir, 1, listOf(feed), nowMs = t0)
            assertTrue(stateFile(dir).isFile)
            resetAll()
            val inside = stateOf(ShadowCarry.netFor(dir, "glans", t0 + ShadowCarry.STATE_TTL_MS))
            assertTrue("恰好 TTL 不判过期（> 才过期）", inside.neurons.any { it.spikes > 0 })
            resetAll()
            val outside = stateOf(
                ShadowCarry.netFor(dir, "glans", t0 + ShadowCarry.STATE_TTL_MS + 1),
            )
            assertTrue(
                "过期必须从零",
                outside.neurons.all { it.spikes == 0 && it.potential == LifParams.V_REST },
            )
            assertFalse("过期必须删文件", stateFile(dir).isFile)
            assertTrue(ShadowCarry.statusLine().contains("状态=已过期清理"))
        }
    }

    @Test
    fun `R4_byRoot过期清理_清桶删文件_未超保留`() {
        TempSandbox.use("zd1470-prune-a") { a ->
            TempSandbox.use("zd1470-prune-b") { b ->
                resetAll()
                BrainShadow.onRoundEnd(a, 1, listOf(feed), nowMs = t0)
                BrainShadow.onRoundEnd(b, 1, listOf(feed), nowMs = t0)
                assertEquals(1, ShadowCarry.heldZones(a))
                assertEquals(1, ShadowCarry.heldZones(b))
                assertEquals("未超 TTL 不清理", 0, ShadowCarry.pruneExpired(t0 + ShadowCarry.STATE_TTL_MS))
                assertTrue(stateFile(a).isFile && stateFile(b).isFile)
                assertEquals("超 TTL 清两个桶", 2, ShadowCarry.pruneExpired(t0 + ShadowCarry.STATE_TTL_MS + 1))
                assertEquals(0, ShadowCarry.heldZones(a))
                assertEquals(0, ShadowCarry.heldZones(b))
                assertFalse(stateFile(a).exists() || stateFile(b).exists())
                assertEquals(ShadowCarry.ABSENT, ShadowCarry.statusLine())
            }
        }
    }

    @Test
    fun `R4_轮末自动清理过期byRoot_另一账根文件也被清`() {
        TempSandbox.use("zd1470-auto-a") { a ->
            TempSandbox.use("zd1470-auto-b") { b ->
                resetAll()
                BrainShadow.onRoundEnd(a, 1, listOf(feed), nowMs = t0)
                BrainShadow.onRoundEnd(b, 1, listOf(feed), nowMs = t0)
                BrainShadow.onRoundEnd(a, 2, listOf(feed), nowMs = t0 + ShadowCarry.STATE_TTL_MS + 1)
                assertEquals("b 的桶应被自动清理", 0, ShadowCarry.heldZones(b))
                assertFalse("b 的状态文件应被删", stateFile(b).exists())
                assertEquals("a 只有本轮一个物类", 1, ShadowCarry.heldZones(a))
                val aLine = File(a, ShadowRecorder.FILE_NAME).readLines(Charsets.UTF_8)[1]
                TempSandbox.use("zd1470-auto-fresh") { fresh ->
                    resetAll()
                    BrainShadow.onRoundEnd(fresh, 2, listOf(feed), nowMs = t0)
                    assertEquals(
                        "过期后 a 应从零重跑",
                        File(fresh, ShadowRecorder.FILE_NAME).readLines(Charsets.UTF_8)[0],
                        aLine,
                    )
                }
            }
        }
    }

    @Test
    fun `R4_保存频率_安静轮不重写_静息首轮不建状态文件`() {
        TempSandbox.use("zd1470-freq") { dir ->
            BrainShadow.onRoundEnd(dir, 1, listOf(quiet), nowMs = t0)
            assertFalse("安静首轮不建状态文件", stateFile(dir).exists())
            assertTrue("快照应报落盘=跳过：${BrainShadow.snapshotLine()}", "落盘=跳过" in BrainShadow.snapshotLine())
            BrainShadow.onRoundEnd(dir, 2, listOf(feed), nowMs = t0 + 10)
            val first = stateFile(dir).readText(Charsets.UTF_8)
            assertTrue("\"savedAtMs\":${t0 + 10}" in first)
            BrainShadow.onRoundEnd(dir, 3, listOf(quiet), nowMs = t0 + 999)
            assertEquals("安静轮不许重写状态文件", first, stateFile(dir).readText(Charsets.UTF_8))
            assertTrue("落盘=跳过" in BrainShadow.snapshotLine())
        }
    }

    @Test
    fun `R5_默认关零落盘_不改既有文件且门面absent`() {
        TempSandbox.use("zd1470-off") { dir ->
            val wrote = BrainShadow.onRoundEnd(dir, 1, listOf(feed), enabled = false, nowMs = t0)
            assertEquals(0, wrote)
            assertTrue("默认关一个文件都不许建", dir.listFiles().isNullOrEmpty())
            assertEquals("[SNN影子] absent", BrainShadow.snapshotLine())
            assertEquals(ShadowCarry.ABSENT, WorldModel.snnCarry())
            BrainShadow.onRoundEnd(dir, 1, listOf(feed), nowMs = t0)
            val before = stateFile(dir).readText(Charsets.UTF_8)
            resetAll()
            assertEquals(0, BrainShadow.onRoundEnd(dir, 2, listOf(feed), enabled = false, nowMs = t0 + 999))
            assertEquals("关着不许改状态文件", before, stateFile(dir).readText(Charsets.UTF_8))
            assertEquals("关着不许载入内存", 0, ShadowCarry.heldZones(dir))
            assertEquals(ShadowCarry.ABSENT, SimStep.snnCarry())
        }
        val ranker = SrcRoots.find(
            "app/src/main/java/com/example/zhengdao/baopu/brain/SnnRanker.kt",
        ).readText()
        assertFalse("排序器不许引用持久化件", "ShadowCarry" in ranker || "ShadowRecorder" in ranker)
    }
}
