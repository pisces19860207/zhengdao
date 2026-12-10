// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第五百零七批 · 停机记录落盘壳的 JVM 用例：mark→load 回读、clear→没有、
// 会话 id 可空（叫停时没记住会话＝全停口径）。
//
// 第一千二百八十七批返修：坏文件/半成品 **不再** 当「没停」——按最保守解释＝已停，
// 且与「从未停」（null）读数不同形。补写一半崩/注入写失败两条恢复用例。
package com.example.zhengdao.baopu.agent

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StopStateStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `mark后load回读_会话id与时刻原样`() {
        val store = StopStateStore(File(tmp.root, "baopu/run-stop-state.json"))
        assertTrue(store.mark(42L, 1_234L))
        assertEquals(StoppedRun(sessionId = 42L, atMs = 1_234L, kind = StopReadKind.RECORD), store.load())
    }

    @Test
    fun `叫停时没有会话_sessionId为null_读回仍是停`() {
        val store = StopStateStore(File(tmp.root, "run-stop-state.json"))
        store.mark(null, 9L)
        assertEquals(StoppedRun(sessionId = null, atMs = 9L, kind = StopReadKind.RECORD), store.load())
    }

    @Test
    fun `clear后load为空_重复clear幂等`() {
        val store = StopStateStore(File(tmp.root, "run-stop-state.json"))
        store.mark(7L, 1L)
        assertTrue(store.clear())
        assertNull(store.load())
        assertTrue("文件已不在 ⇒ clear 仍算成功（幂等）", store.clear())
    }

    @Test
    fun `文件不在_等于没有叫停`() {
        assertNull("从未停 ⇒ null（与坏文件的 UNKNOWN 不同形）", StopStateStore(File(tmp.root, "absent/run-stop-state.json")).load())
    }

    @Test
    fun `R2_坏文件视为已停_且与从未停读数可区分`() {
        val bad = File(tmp.root, "run-stop-state.json")
        bad.writeText("不是json{")
        val read = StopStateStore(bad).load()
        assertTrue("坏文件不许读成 null（那是「没停」）", read != null)
        assertEquals("会话身份不猜 ⇒ null", null, read!!.sessionId)
        assertEquals(StopReadKind.UNKNOWN, read.kind)

        val never = StopStateStore(File(tmp.root, "never/run-stop-state.json")).load()
        assertNull(never)
        assertNotEquals("R3：从未停(null) 与 未知(UNKNOWN) 不许同形", never, read)
        println("[读数] R3 从未停=$never ｜ 坏文件=$read")
    }

    @Test
    fun `stopped_false仍是明确解除_不是未知`() {
        val file = File(tmp.root, "run-stop-state.json")
        file.writeText("""{"stopped":false,"sessionId":1,"atMs":2}""")
        assertNull("明确解除过 ⇒ 没停，不套 UNKNOWN", StopStateStore(file).load())
    }

    @Test
    fun `写一半崩_只剩半成品temp_重启仍视为已停`() {
        val file = File(tmp.root, "baopu/run-stop-state.json")
        // kill -9 落在 temp 写完之前：目标文件根本没生成，temp 是半截 JSON。
        File(tmp.root, "baopu").mkdirs()
        File(file.path + ".tmp").writeText("""{"stopped":true,"ses""")
        val read = StopStateStore(file).load()
        assertTrue("半截文件 ⇒ 保守视为已停", read != null)
        assertEquals(StopReadKind.UNKNOWN, read!!.kind)
        println("[读数] 写一半崩 → $read")
    }

    @Test
    fun `R4_注入写失败时旧停机态不丢`() {
        val file = File(tmp.root, "run-stop-state.json")
        val good = StopStateStore(file)
        assertTrue(good.mark(7L, 1_234L))

        // 第二次叫停：temp 写完、rename 前注入失败 ⇒ 目标文件保持上一次的有效记录。
        val failing = StopStateStore(file, faultAt = { throw IllegalStateException("注入：写到一半崩") })
        assertFalse("写失败须返回 false，不许把主流程带崩", failing.mark(9L, 9_999L))
        val after = good.load()
        assertEquals("旧的停机态必须原封不动", StoppedRun(7L, 1_234L, StopReadKind.RECORD), after)
        println("[读数] R4 注入写失败后仍读到 $after")
    }

    @Test
    fun `R4_首次写就崩_只留半成品_仍视为已停`() {
        val file = File(tmp.root, "run-stop-state.json")
        val failing = StopStateStore(file, faultAt = { throw IllegalStateException("注入：rename 前崩") })
        assertFalse(failing.mark(5L, 3L))
        assertTrue("半成品须留在 temp 当证据", File(file.path + ".tmp").isFile)
        val read = StopStateStore(file).load() // 新进程重新构造 store
        assertEquals(StopReadKind.UNKNOWN, read!!.kind)
        println("[读数] R4 首次写失败 → $read")
    }

    @Test
    fun `clear把半成品一并删掉_重启不再停`() {
        val file = File(tmp.root, "run-stop-state.json")
        File(file.path + ".tmp").writeText("""{"stopped":true,"ses""")
        val store = StopStateStore(file)
        assertEquals(StopReadKind.UNKNOWN, store.load()!!.kind)
        assertTrue(store.clear())
        assertNull("解除后连半成品一起没，才不会再被误判为已停", store.load())
    }

    @Test
    fun `mark覆盖写_同一时刻至多一条叫停记录`() {
        val store = StopStateStore(File(tmp.root, "run-stop-state.json"))
        store.mark(1L, 1L)
        store.mark(2L, 3L)
        assertEquals(StoppedRun(sessionId = 2L, atMs = 3L, kind = StopReadKind.RECORD), store.load())
    }
}
