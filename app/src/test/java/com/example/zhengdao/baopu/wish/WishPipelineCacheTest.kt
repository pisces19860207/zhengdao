// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千五百零五批 · 许愿流水线缓存工作区作用域：行为测试＋生产接线源码门禁。
// 行为（纯 JVM，不碰 Android Context）：同工作区复用；A↔B 重建不串；A→B→A 回到对应当前 A 的
// 流水线；规范路径不同写法同一键；并发同键只建一份；并发双工作区各拿各自的。
// 接线门禁：生产 WishFlow 必须持有 WishPipelineCache，每次先解析当前工作区根再按键取，
// 且不得退回进程级单例字段（防「改了 helper、生产仍用旧单例」）。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.FilePolicy
import com.example.zhengdao.baopu.constitution.GateIo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class WishPipelineCacheTest {

    private val roots = mutableListOf<File>()

    @After
    fun tearDown() {
        roots.forEach { runCatching { it.deleteRecursively() } }
        roots.clear()
    }

    private fun tempDir(sub: String): File {
        val base = File.createTempFile("zd-1505-", "").let { it.delete(); it.mkdirs(); it }
        roots += base
        return File(base, sub).also { it.mkdirs() }
    }

    private fun ports(): WishPorts = WishPorts(
        generateBody = { "安全正文：只做测试占位" },
        writeDraft = { _, _ -> true },
        runRehearsal = { RehearsalReading(ok = true, realUntouched = true, note = "测试") },
        collectCheck = { SelfCheckVerdict.Pass("测试") },
        doPromote = { true },
        doRollback = { _, _ -> true },
    )

    private fun pipelineFor(workspace: File): WishPipeline = WishPipeline(workspace, ports()) { 1_000L }

    @Test
    fun 同工作区重复调用复用同一流水线() {
        val a = tempDir("A")
        val cache = WishPipelineCache()
        val created = AtomicInteger(0)
        val create = { ws: File -> created.incrementAndGet(); pipelineFor(ws) }

        val p1 = cache.getOrCreate(a, create)
        val p2 = cache.getOrCreate(a, create)
        val p3 = cache.getOrCreate(a, create)

        assertSame("同一工作区必须复用缓存实例", p1, p2)
        assertSame("同一工作区必须复用缓存实例", p1, p3)
        assertEquals("只装配一次", 1, created.get())
        assertEquals("流水线绑定当前规范根", FilePolicy.rootKey(a), FilePolicy.rootKey(p1.workspaceRoot))
    }

    @Test
    fun 切到另一工作区必须重建且旧流水线不服务新工作区() {
        val a = tempDir("A")
        val b = tempDir("B")
        val keyA = FilePolicy.rootKey(a)
        val keyB = FilePolicy.rootKey(b)
        assertNotEquals("Precondition：两个工作区根不同", keyA, keyB)

        val cache = WishPipelineCache()
        val created = AtomicInteger(0)
        val create = { ws: File -> created.incrementAndGet(); pipelineFor(ws) }

        val pA = cache.getOrCreate(a, create)
        val pB = cache.getOrCreate(b, create)

        assertNotSame("切到 B 必须重建，不得返回 A 的实例", pA, pB)
        assertEquals("A 流水线绑定 A", keyA, FilePolicy.rootKey(pA.workspaceRoot))
        assertEquals("B 流水线绑定 B", keyB, FilePolicy.rootKey(pB.workspaceRoot))
        assertEquals("A、B 各建一次", 2, created.get())
        assertSame("B 重复调用仍复用", pB, cache.getOrCreate(b, create))
    }

    @Test
    fun A到B再到A返回对应当前A的流水线且不残留B() {
        val a = tempDir("A")
        val b = tempDir("B")
        val keyA = FilePolicy.rootKey(a)
        val keyB = FilePolicy.rootKey(b)

        val cache = WishPipelineCache()
        val create = { ws: File -> pipelineFor(ws) }

        val pA1 = cache.getOrCreate(a, create)
        val pB = cache.getOrCreate(b, create)
        val pA2 = cache.getOrCreate(a, create)

        assertNotSame("回 A 不得返回 B 的实例", pB, pA2)
        assertEquals("回 A 后绑定的是当前 A", keyA, FilePolicy.rootKey(pA2.workspaceRoot))
        assertNotEquals("回 A 后不得残留 B 的根", keyB, FilePolicy.rootKey(pA2.workspaceRoot))
        assertSame("回 A 后再取仍复用当前 A 实例", pA2, cache.getOrCreate(a, create))
        // 允许实现复用最初的 A 实例，也允许重建：只要对应当前 A 且不是 B。
        assertTrue("必须是对应当前 A 的实例（可复用 pA1 或重建）",
            pA2 === pA1 || FilePolicy.rootKey(pA2.workspaceRoot) == keyA)
    }

    @Test
    fun 同一目录的不同写法按规范根命中同一缓存() {
        val a = tempDir("A")
        val sub = File(a, "sub").also { it.mkdirs() }
        val variant = File(sub, "..")
        assertEquals("Precondition：不同写法规范根相同", FilePolicy.rootKey(a), FilePolicy.rootKey(variant))

        val cache = WishPipelineCache()
        val created = AtomicInteger(0)
        val create = { ws: File -> created.incrementAndGet(); pipelineFor(ws) }

        val p1 = cache.getOrCreate(a, create)
        val p2 = cache.getOrCreate(variant, create)
        assertSame("同一规范根命中同一缓存", p1, p2)
        assertEquals(1, created.get())
    }

    @Test
    fun 并发同工作区只装配一份且拿到同一实例() {
        val a = tempDir("A")
        val cache = WishPipelineCache()
        val created = AtomicInteger(0)
        val threads = 8
        val ready = CountDownLatch(threads)
        val start = CountDownLatch(1)
        val results = java.util.Collections.synchronizedList(ArrayList<WishPipeline>())
        val pool = Executors.newFixedThreadPool(threads)
        try {
            repeat(threads) {
                pool.submit {
                    ready.countDown()
                    start.await()
                    results += cache.getOrCreate(a) { ws ->
                        created.incrementAndGet()
                        Thread.sleep(80)
                        pipelineFor(ws)
                    }
                }
            }
            assertTrue("线程就绪", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            pool.shutdown()
            assertTrue("线程收尾", pool.awaitTermination(15, TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertEquals("同键并发只创建一份", 1, created.get())
        assertEquals(threads, results.size)
        val first = results.first()
        assertTrue("所有线程拿到同一实例", results.all { it === first })
    }

    @Test
    fun 并发访问两个工作区各拿各自流水线不串() {
        val a = tempDir("A")
        val b = tempDir("B")
        val cache = WishPipelineCache()
        val pool = Executors.newFixedThreadPool(4)
        val start = CountDownLatch(1)
        val errors = java.util.Collections.synchronizedList(ArrayList<String>())
        try {
            val futures = listOf(a, b, a, b).map { ws ->
                pool.submit {
                    val want = FilePolicy.rootKey(ws)
                    start.await()
                    repeat(100) {
                        val p = cache.getOrCreate(ws) { w -> pipelineFor(w) }
                        val got = FilePolicy.rootKey(p.workspaceRoot)
                        if (got != want) errors += "要 $want 拿到 $got"
                    }
                }
            }
            start.countDown()
            futures.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
        assertTrue("不得跨工作区串流水线：$errors", errors.isEmpty())
    }

    @Test
    fun 生产WishFlow必须走按工作区键控缓存() {
        val rel = "src/main/java/com/example/zhengdao/baopu/wish/WishFlow.kt"
        val raw = File(rel).let { if (it.isFile) it else File("app/$rel") }.readText()
        val code = GateIo.stripComments(raw)

        assertTrue("必须持有键控缓存实例", code.contains("WishPipelineCache()"))
        assertTrue("必须每次按当前工作区根解析",
            code.contains("val workspace = BaopuRuntime.workspaceRoot(appCtx)"))
        assertTrue("必须按键取流水线", code.contains("pipelines.getOrCreate(workspace)"))
        assertTrue("装配必须用本次解析出的工作区",
            code.contains("WishPipeline(") && code.contains("workspaceRoot = ws") &&
                code.contains("ports = ports"))
        assertFalse("不得退回进程级单例字段", code.contains("pipelineRef"))
        assertFalse("不得保留进程级可变流水线字段",
            Regex("""private\s+var\s+\w*[Pp]ipeline\w*\s*:""").containsMatchIn(code))

        val fnAt = code.indexOf("fun pipeline(context: Context)")
        assertTrue("找不到生产 pipeline(context)", fnAt >= 0)
        val resolveAt = code.indexOf("val workspace = BaopuRuntime.workspaceRoot(appCtx)", fnAt)
        val cacheAt = code.indexOf("pipelines.getOrCreate(workspace)", fnAt)
        assertTrue("必须先解析当前工作区再查缓存（resolve=$resolveAt cache=$cacheAt）",
            resolveAt > fnAt && cacheAt > resolveAt)
    }
}
