// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百七十七批 · R11 会话 carry／R3 游标跨进程持久化与坏档隔离判据：
//   · 独立版本化文件（reservoir状态.json，与 1470 脑影状态.json 分开）；
//   · 重启恢复 carry＋游标且不重复处理、会话隔离、reset 只清目标会话；
//   · 坏 JSON/坏版本 ⇒ 隔离 .bad 并从空态起跑；单会话坏档只丢该会话；
//   · TTL 过期清理；默认关零落盘。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.loop.BItemp
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.loop.SchemaTerm
import com.example.zhengdao.baopu.reservoir.ReservoirCarry
import com.example.zhengdao.baopu.reservoir.ReservoirParams
import com.example.zhengdao.baopu.reservoir.ReservoirShadow
import com.example.zhengdao.baopu.reservoirpersist.ReservoirLoadStatus
import com.example.zhengdao.baopu.reservoirpersist.ReservoirPersistedSession
import com.example.zhengdao.baopu.reservoirpersist.ReservoirStateStore
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReservoirCarryPersistenceTest {

    @JvmField
    @Rule
    val tmp = TemporaryFolder()

    private fun appendRound(ws: File, session: Long, atMs: Long) {
        val ledger = LoopLedger(ws)
        val time = BItemp(atMs, atMs)
        assertTrue(
            ledger.appendEvent(
                LoopEvent(
                    id = "ev:round:$session:$atMs",
                    kind = LoopEventKind.ROUND_SETTLED,
                    subject = "session",
                    summary = "收工落账（session=$session）",
                    time = time,
                    fields = mapOf("sessionId" to session.toString()),
                ),
            ),
        )
        assertTrue(
            ledger.appendEvent(
                LoopEvent(
                    id = "ev:world:$atMs",
                    kind = LoopEventKind.WORLD_STATE,
                    term = SchemaTerm.STATE,
                    subject = "world-state",
                    summary = "世界状态只读",
                    time = time,
                    fields = mapOf(
                        "simCalled" to "8", "simBeats" to "3", "simConflicts" to "1",
                        "simAbsent" to "2", "simPending" to "1",
                    ),
                ),
            ),
        )
    }

    private fun install(ws: File, stateDir: File?, enabled: () -> Boolean) {
        val sd: (() -> File?)? = if (stateDir == null) null else ({ stateDir })
        ReservoirWiring.install(
            enabled = enabled,
            events = { after -> ReservoirEventSource.feed(ws, afterId = after) },
            stateDir = sd,
        )
    }

    private fun stateFile(stateDir: File): File = File(stateDir, ReservoirStateStore.FILE_NAME)

    @Test
    fun R11_重启恢复carry与游标_不重复处理_会话隔离() {
        val ws = tmp.newFolder("ws-r11")
        val stateDir = tmp.newFolder("state-r11")
        appendRound(ws, 101L, 1_000L)
        appendRound(ws, 101L, 2_000L)
        appendRound(ws, 202L, 3_000L)
        ReservoirWiring.resetForTest()
        ReservoirShadow.resetForTest()
        install(ws, stateDir) { true }
        try {
            assertNotNull(ReservoirWiring.onRunSettled(101L, 10_000L))
            assertNotNull(ReservoirWiring.onRunSettled(202L, 10_000L))
            assertEquals(8L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertEquals(4L, ReservoirShadow.carryOf("202")!!.totalSteps)
            val c101 = ReservoirShadow.carryOf("101")!!
            val v101 = c101.vQ.copyOf()
            val t101 = c101.traceQ.copyOf()
            val steps101 = c101.totalSteps
            val win101 = c101.windowSteps
            val cur101 = ReservoirWiring.cursorOf(101L)
            val cur202 = ReservoirWiring.cursorOf(202L)
            assertNotNull("游标须已推进", cur101)
            assertTrue("状态文件须落盘", stateFile(stateDir).isFile)

            // 模拟进程重启：清进程内状态但保留盘上文件
            ReservoirWiring.resetForTest()
            ReservoirShadow.resetForTest()
            install(ws, stateDir) { true }
            assertNull("无新事件，重启后不得重复处理", ReservoirWiring.onRunSettled(101L, 20_000L))
            assertEquals(ReservoirLoadStatus.VALID, ReservoirWiring.stateLoadStatus())
            val restored101 = ReservoirShadow.carryOf("101")
            assertNotNull("101 carry 须从盘恢复", restored101)
            assertEquals(steps101, restored101!!.totalSteps)
            assertEquals(win101, restored101.windowSteps)
            assertTrue("vQ 逐字节恢复", v101.contentEquals(restored101.vQ))
            assertTrue("traceQ 逐字节恢复", t101.contentEquals(restored101.traceQ))
            assertEquals("101 游标恢复", cur101, ReservoirWiring.cursorOf(101L))
            val restored202 = ReservoirShadow.carryOf("202")
            assertNotNull("202 carry 须从盘恢复", restored202)
            assertEquals(4L, restored202!!.totalSteps)
            assertEquals("202 游标恢复", cur202, ReservoirWiring.cursorOf(202L))
            assertFalse("两会话状态互不串", restored101.sameState(restored202))

            // 新事件接上恢复后的 carry（8+4=12），202 不动
            appendRound(ws, 101L, 4_000L)
            assertNotNull(ReservoirWiring.onRunSettled(101L, 30_000L))
            assertEquals(12L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertEquals(4L, ReservoirShadow.carryOf("202")!!.totalSteps)
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R11_默认关零落盘() {
        val ws = tmp.newFolder("ws-off")
        val stateDir = tmp.newFolder("state-off")
        appendRound(ws, 101L, 1_000L)
        ReservoirWiring.resetForTest()
        ReservoirShadow.resetForTest()
        install(ws, stateDir) { false }
        try {
            assertNull("默认关不收工喂入", ReservoirWiring.onRunSettled(101L, 10_000L))
            assertFalse("默认关不建 1024 网", ReservoirShadow.isInstalled())
            assertFalse("默认关不落任何状态文件", stateFile(stateDir).exists())
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R11_resetSession只清目标会话carry_保留游标不重放() {
        val ws = tmp.newFolder("ws-reset")
        val stateDir = tmp.newFolder("state-reset")
        appendRound(ws, 101L, 1_000L)
        appendRound(ws, 202L, 2_000L)
        ReservoirWiring.resetForTest()
        ReservoirShadow.resetForTest()
        install(ws, stateDir) { true }
        try {
            assertNotNull(ReservoirWiring.onRunSettled(101L, 10_000L))
            assertNotNull(ReservoirWiring.onRunSettled(202L, 10_000L))
            val cur101 = ReservoirWiring.cursorOf(101L)
            ReservoirWiring.resetSession(101L, 50_000L)
            assertNull("显式 reset 清 101 carry", ReservoirShadow.carryOf("101"))
            assertEquals("202 不受影响", 4L, ReservoirShadow.carryOf("202")!!.totalSteps)

            val disk = ReservoirStateStore(stateDir).load(50_000L)
            assertEquals(ReservoirLoadStatus.VALID, disk.status)
            val bySession = disk.sessions.associateBy { it.session }
            assertTrue("盘上 101 保留游标", bySession.containsKey("101"))
            assertNull("盘上 101 carry 已清", bySession["101"]!!.carry)
            assertEquals(cur101, bySession["101"]!!.cursor)
            assertEquals(4L, bySession["202"]!!.carry!!.totalSteps)

            // 重启后 101 旧事件不得重放；新事件从空 carry 起跑（4 步）
            ReservoirWiring.resetForTest()
            ReservoirShadow.resetForTest()
            install(ws, stateDir) { true }
            assertNull("旧事件不重放", ReservoirWiring.onRunSettled(101L, 60_000L))
            assertNull(ReservoirShadow.carryOf("101"))
            appendRound(ws, 101L, 3_000L)
            assertNotNull(ReservoirWiring.onRunSettled(101L, 70_000L))
            assertEquals("重置后新事件从空 carry 起跑", 4L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertEquals("202 仍保留", 4L, ReservoirShadow.carryOf("202")!!.totalSteps)
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R11_坏档隔离_坏JSON进bad并从空态起跑() {
        val ws = tmp.newFolder("ws-bad")
        val stateDir = tmp.newFolder("state-bad")
        appendRound(ws, 101L, 1_000L)
        val file = stateFile(stateDir)
        file.writeText("not json {{{")
        ReservoirWiring.resetForTest()
        ReservoirShadow.resetForTest()
        install(ws, stateDir) { true }
        try {
            val report = ReservoirWiring.onRunSettled(101L, 10_000L)
            assertNotNull("坏档不得拖垮收工链", report)
            assertEquals(ReservoirLoadStatus.CORRUPT_QUARANTINED, ReservoirWiring.stateLoadStatus())
            val bad = File(stateDir, ReservoirStateStore.FILE_NAME + ".bad")
            assertTrue("坏档须隔离为 .bad", bad.isFile)
            assertEquals("not json {{{", bad.readText())
            assertEquals("坏档后从空态起跑", 4L, ReservoirShadow.carryOf("101")!!.totalSteps)
            assertTrue("本轮新状态另落盘", file.isFile)
        } finally {
            ReservoirWiring.resetForTest()
        }
    }

    @Test
    fun R11_状态存储_版本不符隔离_部分坏会话只丢坏_TTL清理_与1470分开() {
        val dir = tmp.newFolder("state-unit")
        val store = ReservoirStateStore(dir)
        val c1 = ReservoirCarry(
            n = ReservoirParams.N_DEFAULT,
            vQ = ByteArray(ReservoirParams.N_DEFAULT) { (it % 7).toByte() },
            traceQ = ByteArray(ReservoirParams.N_DEFAULT) { (it % 5).toByte() },
            windowSteps = 4,
            totalSteps = 4,
            windows = 0,
            activeEvents = 1,
            quietEvents = 0,
        )
        val c2 = ReservoirCarry.zero(ReservoirParams.N_DEFAULT)
        assertTrue(
            store.save(
                listOf(
                    ReservoirPersistedSession("101", "ev:1", c1, 5_000L),
                    ReservoirPersistedSession("202", "ev:2", c2, 5_000L),
                ),
                nowMs = 5_000L,
            ),
        )
        val ok = store.load(5_000L)
        assertEquals(ReservoirLoadStatus.VALID, ok.status)
        assertEquals(listOf("101", "202"), ok.sessions.map { it.session })
        val r101 = ok.sessions[0]
        assertTrue(c1.vQ.contentEquals(r101.carry!!.vQ))
        assertTrue(c1.traceQ.contentEquals(r101.carry!!.traceQ))
        assertEquals(4L, r101.carry!!.totalSteps)
        assertEquals("ev:1", r101.cursor)

        // 单会话坏档：改坏 101 的 base64 ⇒ 只丢 101，202 照常恢复，不隔离整档
        val root = JSONObject(store.file.readText())
        val arr = root.getJSONArray("sessions")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.getString("session") == "101") o.getJSONObject("carry").put("v", "!!!")
        }
        store.file.writeText(root.toString())
        val partial = store.load(5_000L)
        assertEquals(ReservoirLoadStatus.VALID, partial.status)
        assertEquals(1, partial.dropped)
        assertEquals(listOf("202"), partial.sessions.map { it.session })
        assertFalse(File(dir, ReservoirStateStore.FILE_NAME + ".bad").exists())

        // TTL：过期会话保存时清理；整档 savedAt 过期 ⇒ EXPIRED 并删文件
        val ttl = ReservoirStateStore.STATE_TTL_MS
        val now = ttl + 2_000L
        assertTrue(
            store.save(
                listOf(
                    ReservoirPersistedSession("old", "ev:o", c2, 1_000L),
                    ReservoirPersistedSession("new", "ev:n", c2, now),
                ),
                nowMs = now,
            ),
        )
        val pruned = store.load(now)
        assertEquals(listOf("new"), pruned.sessions.map { it.session })
        val expired = store.load(now + ttl + 1L)
        assertEquals(ReservoirLoadStatus.EXPIRED, expired.status)
        assertTrue(expired.sessions.isEmpty())
        assertFalse("过期整档删文件", store.file.exists())

        // 版本不符 ⇒ 隔离 .bad
        store.file.writeText("{\"version\":99,\"savedAtMs\":1,\"sessions\":[]}")
        val badVer = store.load(1_000L)
        assertEquals(ReservoirLoadStatus.CORRUPT_QUARANTINED, badVer.status)
        assertTrue(store.badFile.isFile)
        assertTrue(store.badFile.readText().contains("\"version\":99"))

        // 与 1470 脑影状态文件分开：文件名/读写器均不共用
        assertFalse(ReservoirStateStore.FILE_NAME.contains("脑影"))
        assertFalse(ReservoirStateStore.FILE_NAME.contains("Shadow"))
        val src = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/reservoirpersist/ReservoirStateStore.kt").readText()
        val code = src.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("//[^\\n]*"), "")
        assertFalse("代码不得依赖 1470 ShadowCarry", code.contains("ShadowCarry"))
        assertFalse("代码不得写脑影状态", code.contains("脑影状态"))
    }
}
