// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.voice

import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * 第 1494 批 · 私有目录模型状态受控缓存的行为级判据（纯 JVM，真临时文件，小文件等价三件模型）。
 *
 * 全部用计数说话：冷启一次完整读取 + SHA-256；重复 state() 命中缓存后读取/哈希次数不再增长；
 * 文件缺失、尺寸变化、修改时间变化、显式失效后必重新完整校验；损坏模型任何路径都不算可用；
 * 新实例等价进程重启，必须重新全量校验，且目录里多不出任何缓存文件（不跨进程持久信任）。
 */
class AsrModelStateCacheTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val modelBytes: Map<String, ByteArray> = linkedMapOf(
        "model.int8.onnx" to "unit-test-model-payload-v1-".repeat(16).toByteArray(),
        "tokens.txt" to "tokens-unit-test-v1".toByteArray(),
        "bbpe.model" to "bbpe-unit-test-v1".toByteArray(),
    )

    /** 清单用小文件等价：真实字节数 + 真实 SHA-256，让 stateOf 的完整判据原样跑。 */
    private val entries: List<AsrModelEntry> = modelBytes.map { (name, bytes) ->
        AsrModelEntry(
            name = name,
            asset = name,
            assetBytes = bytes.size.toLong(),
            bytes = bytes.size.toLong(),
            sha256 = sha256Hex(bytes),
            gzip = false,
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }

    private fun dirWithModels(mtimeMs: Long = BASE_MS): File {
        val dir = tmp.newFolder()
        for ((name, bytes) in modelBytes) {
            val f = File(dir, name)
            f.writeBytes(bytes)
            f.setLastModified(mtimeMs)
        }
        return dir
    }

    private fun overwrite(dir: File, name: String, bytes: ByteArray, mtimeMs: Long) {
        val f = File(dir, name)
        f.writeBytes(bytes)
        f.setLastModified(mtimeMs)
    }

    private fun assertNotUsable(state: AsrModelState) {
        assertFalse("坏状态不算 installed：$state", AsrModelCatalog.installed(state))
        assertNull("坏状态本地档不许解析出任何通道：$state", AsrModelCatalog.resolveSource(VoiceSource.LOCAL, state))
    }

    @Test
    fun `冷启首次state完整读取并哈希_重复state命中缓存零读取零哈希`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)

        assertEquals(AsrModelState.READY, cache.state())
        val first = cache.stats()
        assertEquals("冷启必须完整校验一次", 1L, first.fullValidations)
        assertEquals("三份模型逐个读盘", 3L, first.fileReads)
        assertEquals("三份模型逐个算 SHA-256", 3L, first.fileHashes)
        assertEquals(0L, first.hits)
        assertEquals(1L, first.misses)

        // 等价于 UI 反复重组 / 状态反复读取：50 次 state() 只查元数据，不读字节、不算哈希。
        repeat(REPEAT_STATE) { assertEquals(AsrModelState.READY, cache.state()) }
        val after = cache.stats()
        assertEquals("命中后不得再读文件字节", 3L, after.fileReads)
        assertEquals("命中后不得再算 SHA-256", 3L, after.fileHashes)
        assertEquals("完整校验仍只有冷启那一次", 1L, after.fullValidations)
        assertEquals(REPEAT_STATE.toLong(), after.hits)
        assertEquals(1L, after.misses)
        assertEquals(REPEAT_STATE.toLong() + 1L, after.metadataChecks)
    }

    @Test
    fun `文件缺失触发失效重校验_回落ABSENT_恢复后重新READY`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)
        assertEquals(AsrModelState.READY, cache.state())

        assertTrue(File(dir, "tokens.txt").delete())
        val absent = cache.state()
        assertEquals(AsrModelState.ABSENT, absent)
        assertNotUsable(absent)
        val afterDelete = cache.stats()
        assertEquals("缺失后必须重新校验", 2L, afterDelete.fullValidations)
        assertEquals("缺失的那份不读字节，另两份照读", 5L, afterDelete.fileReads)
        assertEquals(5L, afterDelete.fileHashes)

        overwrite(dir, "tokens.txt", modelBytes.getValue("tokens.txt"), BASE_MS)
        assertEquals(AsrModelState.READY, cache.state())
        val afterRestore = cache.stats()
        assertEquals("文件回来必须重新完整校验", 3L, afterRestore.fullValidations)
        assertEquals(8L, afterRestore.fileReads)
        assertEquals(8L, afterRestore.fileHashes)
    }

    @Test
    fun `尺寸变化触发失效_重校验判CORRUPT_损坏不得被缓存成可用`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)
        assertEquals(AsrModelState.READY, cache.state())

        val tampered = modelBytes.getValue("model.int8.onnx") + "extra".toByteArray()
        overwrite(dir, "model.int8.onnx", tampered, BASE_MS + 1_000L)
        val corrupt = cache.state()
        assertEquals(AsrModelState.CORRUPT, corrupt)
        assertNotUsable(corrupt)
        val afterTamper = cache.stats()
        assertEquals(2L, afterTamper.fullValidations)
        assertEquals(6L, afterTamper.fileReads)
        assertEquals(6L, afterTamper.fileHashes)

        // 反复查询命中缓存的也是 CORRUPT，不会把损坏模型洗成 READY，也不会反复读字节。
        repeat(REPEAT_STATE) { assertEquals(AsrModelState.CORRUPT, cache.state()) }
        val settled = cache.stats()
        assertEquals(6L, settled.fileReads)
        assertEquals(6L, settled.fileHashes)
        assertEquals(2L, settled.fullValidations)
        assertEquals(REPEAT_STATE.toLong(), settled.hits)
    }

    @Test
    fun `同尺寸篡改_修改时间变化触发重校验判CORRUPT`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)
        assertEquals(AsrModelState.READY, cache.state())

        val original = modelBytes.getValue("model.int8.onnx")
        val sameSize = original.copyOf()
        sameSize[0] = (sameSize[0] + 1).toByte()
        overwrite(dir, "model.int8.onnx", sameSize, BASE_MS + 7_000L)

        val corrupt = cache.state()
        assertEquals(AsrModelState.CORRUPT, corrupt)
        assertNotUsable(corrupt)
        assertEquals("同尺寸篡改也必须重新完整读取 + 哈希", 6L, cache.stats().fileHashes)
        assertEquals(2L, cache.stats().fullValidations)
    }

    @Test
    fun `显式失效_重新安装或刷新后下次state重新完整校验`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)
        assertEquals(AsrModelState.READY, cache.state())
        assertEquals(AsrModelState.READY, cache.state())
        assertEquals("未失效前命中缓存", 3L, cache.stats().fileReads)

        cache.invalidate()
        assertTrue("显式失效后缓存必须标记陈旧", cache.isStale())
        assertEquals(AsrModelState.READY, cache.state())
        val after = cache.stats()
        assertEquals("显式失效后必须重新完整校验", 2L, after.fullValidations)
        assertEquals(6L, after.fileReads)
        assertEquals(6L, after.fileHashes)
        assertFalse("重新校验后缓存恢复新鲜", cache.isStale())
    }

    @Test
    fun `进程重启等价新实例_冷启重新全量校验_目录里没有缓存文件`() {
        val dir = dirWithModels()
        val first = AsrModelStateCache(dir, entries)
        assertEquals(AsrModelState.READY, first.state())
        assertEquals(3L, first.stats().fileReads)

        // 新实例等价进程重启：内存缓存随进程消失，不继承任何旧结论。
        val restarted = AsrModelStateCache(dir, entries)
        assertEquals(AsrStateCacheStats(0L, 0L, 0L, 0L, 0L, 0L), restarted.stats())
        assertEquals(AsrModelState.READY, restarted.state())
        assertEquals(1L, restarted.stats().fullValidations)
        assertEquals(3L, restarted.stats().fileReads)
        assertEquals(3L, restarted.stats().fileHashes)
        assertEquals(0L, restarted.stats().hits)
        assertEquals(
            "私有目录只该有三份模型文件，不许落缓存文件",
            entries.map { it.name }.toSet(),
            dir.list()?.toSet(),
        )
    }

    @Test
    fun `并发重复state单飞_只完整校验一次其余全部命中`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)
        val start = CountDownLatch(1)
        val done = CountDownLatch(THREADS)
        val seen = Collections.synchronizedList(mutableListOf<AsrModelState>())
        val threads = (0 until THREADS).map { index ->
            Thread({
                start.await()
                seen += cache.state()
                done.countDown()
            }, "1494-state-$index")
        }
        threads.forEach { it.start() }
        start.countDown()
        assertTrue("并发调用未在限定时间内结束", done.await(5, TimeUnit.SECONDS))
        threads.forEach { it.join(5_000L) }

        assertEquals(THREADS, seen.size)
        assertTrue("并发调用都应看到 READY", seen.all { it == AsrModelState.READY })
        val stats = cache.stats()
        assertEquals("并发只允许一份完整校验", 1L, stats.fullValidations)
        assertEquals(3L, stats.fileReads)
        assertEquals(3L, stats.fileHashes)
        assertEquals(1L, stats.misses)
        assertEquals((THREADS - 1).toLong(), stats.hits)
    }

    @Test
    fun `schema不匹配判INCOMPATIBLE且不读模型字节`() {
        val dir = dirWithModels()
        val cache = AsrModelStateCache(dir, entries)
        assertEquals(AsrModelState.INCOMPATIBLE, cache.state(schema = AsrModelCatalog.SCHEMA + 1))
        val afterBad = cache.stats()
        assertEquals(0L, afterBad.fileReads)
        assertEquals(0L, afterBad.fileHashes)
        assertEquals(0L, afterBad.fullValidations)

        assertEquals(AsrModelState.READY, cache.state())
        assertEquals(3L, cache.stats().fileReads)
    }

    @Test
    fun `同目录注册表共享同一缓存_两个装配入口不重复校验`() {
        val dir = dirWithModels()
        val first = AsrModelStateCaches.forDir(dir)
        val second = AsrModelStateCaches.forDir(dir)
        assertSame("同一目录必须复用同一份进程内缓存", first, second)

        // 注册表用真清单（尺寸与这几个小文件不符）⇒ 结论是 CORRUPT，但读取次数可证明只校验了一次。
        assertEquals(AsrModelState.CORRUPT, first.state())
        val afterFirst = first.stats()
        assertEquals(3L, afterFirst.fileReads)
        assertEquals(3L, afterFirst.fileHashes)
        assertEquals(AsrModelState.CORRUPT, second.state())
        val afterSecond = second.stats()
        assertEquals("第二个入口命中同一缓存，不得重复读字节", 3L, afterSecond.fileReads)
        assertEquals(3L, afterSecond.fileHashes)
        assertEquals(1L, afterSecond.hits)
        assertEquals(1L, afterSecond.fullValidations)
    }

    private companion object {
        const val BASE_MS = 1_600_000_000_000L
        const val REPEAT_STATE = 50
        const val THREADS = 8
    }
}
