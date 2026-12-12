// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十六批 · 就绪屏障／换工作区供给／校验修复的行为用例（R1/R2/R3/R4/R5 + F1/F2/F3）。
// 全程 JVM：临时工作根放在 java.io.tmpdir 下、跑完 deleteRecursively（水位口径 607）。
// 不碰 Android Context——assets 读与落盘都用 lambda 注入，直指仓内 assets/facts 与临时目录。
package com.example.zhengdao.baopu.facts

import com.example.zhengdao.baopu.body.AnatomyZones
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FactsReadinessTest {

    private fun repoRoot(): File = if (File("docs/facts/anatomy-zones.json").isFile) File(".") else File("..")
    private fun dir(): File = File(System.getProperty("java.io.tmpdir"), "zd1326-facts-${System.nanoTime()}")

    private val dirs = mutableListOf<File>()

    private fun newDir(): File = dir().also { dirs += it }

    @After
    fun clean() {
        FactsBundle.resetReadinessForTest()
        dirs.forEach { it.deleteRecursively() }
        dirs.clear()
    }

    /** 生产同构的 assets 读法：把 assets/facts 当作 lambda 的键空间。 */
    private fun assetReader(root: File = repoRoot()): (String) -> ByteArray? = { rel ->
        File(root, "app/src/main/assets/$rel").takeIf { it.isFile }?.readBytes()
    }

    /** 生产同构的 writeAtomic：写完回读逐字校验（失败钩子的语义与 WorkScopeStore 一致）。 */
    private fun writeAtomic(target: File, text: String, hook: (File, String) -> Unit): Boolean {
        val tmp = File(target.parentFile, "." + target.name + ".tmp")
        return try {
            hook(tmp, text)
            if (tmp.readText(Charsets.UTF_8) != text) return false
            tmp.renameTo(target)
        } finally {
            tmp.delete()
        }
    }

    private fun sha(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun lf(bytes: ByteArray): ByteArray =
        if (bytes.indexOf(0x0D) < 0) bytes
        else bytes.toString(Charsets.UTF_8).replace("\r\n", "\n").toByteArray(Charsets.UTF_8)

    /** 一次「卡在写盘上」的供给：用来复刻冷启抢跑（install 还没跑完就被读）。 */
    private class BlockingWriter {
        val started = CountDownLatch(1)
        private val release = CountDownLatch(1)

        fun letGo() = release.countDown()

        fun write(target: File, text: String, hook: (File, String) -> Unit): Boolean {
            started.countDown()
            release.await(20, TimeUnit.SECONDS)
            val tmp = File(target.parentFile, "." + target.name + ".tmp")
            return try {
                hook(tmp, text)
                if (tmp.readText(Charsets.UTF_8) != text) return false
                tmp.renameTo(target)
            } finally {
                tmp.delete()
            }
        }
    }

    // ── F1 / R1：冷启抢跑 ⇒ UNAVAILABLE（不是「缺文件」）──────────────────────

    @Test(timeout = 60_000)
    fun `F1未就绪就判缺文件须红`() {
        val root = newDir()
        val slow = BlockingWriter()
        FactsBundle.resetReadinessForTest()
        val worker = Thread { FactsBundle.provision(root, assetReader(), slow::write) }
        worker.isDaemon = true
        worker.start()
        try {
            assertTrue("供给须真的进到写盘那一步", slow.started.await(20, TimeUnit.SECONDS))
            assertEquals("抢跑时相位必须是 PROVISIONING", FactsBundle.Phase.PROVISIONING, FactsBundle.phase())
            val read = FactsGate.zones(root)
            assertTrue("抢跑时必须 UNAVAILABLE，实为 $read", read is FactsGate.ZonesRead.Unavailable)
            assertEquals("理由必须说「还没供给完」", FactsGate.NOT_READY, (read as FactsGate.ZonesRead.Unavailable).reason)
            // 夹具自证（判据咬得住）：同一时刻「文件不在就当缺文件」的错判法必然判 missing。
            val naive = if (File(root, AnatomyZones.REL_PATH).isFile) "ready" else "missing"
            assertEquals("夹具自证：naive 判法这时会判 missing", "missing", naive)

            slow.letGo()
            worker.join(20_000)
            assertEquals("供给完必须是 READY", FactsBundle.Phase.READY, FactsBundle.phase())
            assertTrue("供给完才允许读到 13 区", FactsGate.zones(root) is FactsGate.ZonesRead.Ready)
        } finally {
            slow.letGo()
            worker.join(5_000)
        }
    }

    @Test(timeout = 30_000)
    fun `R1屏障等不到就绪不冒充READY`() {
        val root = newDir()
        FactsBundle.resetReadinessForTest()
        val t0 = System.currentTimeMillis()
        val read = FactsBundle.awaitReady(root, 80)
        val cost = System.currentTimeMillis() - t0
        assertEquals("没供给过 ⇒ 等完仍是 PROVISIONING", FactsBundle.Readiness.PROVISIONING, read)
        assertEquals("未就绪时消费侧口径是 UNAVAILABLE", FactsGate.NOT_READY, gateReason(root))
        assertTrue("屏障须真的等过一会儿（实为 ${cost}ms）", cost >= 60)
    }

    private fun gateReason(root: File): String? =
        (FactsGate.zones(root) as? FactsGate.ZonesRead.Unavailable)?.reason

    // ── R6：真缺才说 MISSING（与 UNAVAILABLE 分开）───────────────────────────

    @Test
    fun `R6已就绪但文件不在才判MISSING`() {
        val root = newDir()
        FactsBundle.provision(root, assetReader(), ::writeAtomic)
        assertTrue("前提：供给后读到 13 区", FactsGate.zones(root) is FactsGate.ZonesRead.Ready)
        val file = File(root, AnatomyZones.REL_PATH)
        assertTrue("前提：文件确实在", file.delete())
        val read = FactsGate.zones(root)
        assertTrue("已就绪后缺文件才是 MISSING，实为 $read", read is FactsGate.ZonesRead.Missing)
        assertEquals(FactsGate.MISSING_FILE, (read as FactsGate.ZonesRead.Missing).detail)
        // 负例：坏内容（json 解析不过）也算 MISSING，不许说成「没就绪」。
        file.writeText("{\"schema\": ", Charsets.UTF_8)
        assertTrue(FactsGate.zones(root) is FactsGate.ZonesRead.Missing)
    }

    // ── F2 / R3：换工作区后新工作根也有 14 件 ─────────────────────────────────

    @Test
    fun `F2切工作区后新根没facts须红`() {
        val first = newDir()
        val second = newDir()
        FactsBundle.provision(first, assetReader(), ::writeAtomic)
        assertEquals(14, factsFiles(first).size)

        val switched = FactsBundle.provision(second, assetReader(), ::writeAtomic)
        assertEquals("换根也要新写 14 件", 14, switched.written.size)

        val names = factsFiles(second)
        assertEquals("新工作根必须有 14 件", 14, names.size)
        val manifest = FactsBundle.parseManifest(File(repoRoot(), "app/src/main/assets/facts/manifest.json").readText())
        for (e in manifest.files) {
            assertTrue("新根缺件 ${e.file}", names.contains(e.file))
            assertEquals("新根 ${e.file} 字节须与内置一致", e.sha256, sha(lf(File(second, FactsBundle.REL_DIR + "/" + e.file).readBytes())))
        }
        // 贴 ls：构造证据直接打印（14 行）。
        val out = File(second, FactsBundle.REL_DIR)
        println("[ls] ${out.absolutePath}")
        names.sorted().forEach { n -> println("  $n ${File(out, n).length()}B") }
        println("[ls] 共 ${names.size} 件")

        // 换根后：新根 READY、旧根回到「未就绪」（相位只认当前根，不冒充）。
        assertEquals(FactsBundle.Readiness.READY, FactsBundle.readinessFor(second))
        assertEquals(FactsBundle.Readiness.PROVISIONING, FactsBundle.readinessFor(first))
        // 夹具自证：切完还拿旧根来读 13 区，判法必须是 UNAVAILABLE 而不是「缺文件」。
        assertTrue(FactsGate.zones(first) is FactsGate.ZonesRead.Unavailable)
    }

    private fun factsFiles(root: File): List<String> =
        (File(root, FactsBundle.REL_DIR).listFiles() ?: emptyArray()).filter { it.isFile }.map { it.name }

    // ── F3 / R5：修复只碰损坏与缺失，用户改过的一律保留 ────────────────────────

    @Test
    fun `F3修复时覆盖用户改过的件须红`() {
        val root = newDir()
        FactsBundle.provision(root, assetReader(), ::writeAtomic)
        val out = File(root, FactsBundle.REL_DIR)
        // 用户改过：结构仍然合法（能解析），只是多了一个自己的字段——这种**必须原样保留**。
        val builtin = File(repoRoot(), "app/src/main/assets/facts/anatomy-zones.json")
            .readText(Charsets.UTF_8).replace("\r\n", "\n")
        val userText = builtin.replace("\"zones\": [", "\"user_note\": \"我改过\",\n  \"zones\": [")
        assertNotEquals("前提：用户版本须与内置不同", builtin, userText)
        val userFile = File(out, "anatomy-zones.json").apply { writeText(userText, Charsets.UTF_8) }
        val damagedFile = File(out, "deictic-index.json").apply { writeText("{{{ 不是 json", Charsets.UTF_8) }
        val missingFile = File(out, "body-zones.json")
        assertTrue("前提：缺一件", missingFile.delete())

        val report = FactsBundle.verifyAndRepair(root, assetReader(), ::writeAtomic)
        assertEquals("用户改过的文件一个字节都不许动", userText, userFile.readText(Charsets.UTF_8))
        assertTrue("用户改过的件须记 kept", report.kept.contains("anatomy-zones.json"))
        assertEquals("坏件须被换回内置", listOf("deictic-index.json"), report.repaired)
        assertEquals("缺件须被补回", listOf("body-zones.json"), report.filled)
        assertEquals("其余 11 件 + 用户改过的那件都算 kept", 12, report.kept.size)
        assertTrue("回执必须 ok", report.ok)
        assertNotEquals(
            "前提：用户版本 sha 与内置不同",
            sha(userText.toByteArray(Charsets.UTF_8)),
            sha(File(repoRoot(), "app/src/main/assets/facts/anatomy-zones.json").readBytes()),
        )
        // 用户版本仍能解析 ⇒ 修完之后 13 区照样读得出来（修复没把好文件弄坏）。
        assertTrue("修完 13 区必须可读", FactsGate.zones(root) is FactsGate.ZonesRead.Ready)
        // 第二次跑：全 kept（幂等，不重复写）。
        val again = FactsBundle.verifyAndRepair(root, assetReader(), ::writeAtomic)
        assertEquals("幂等：第二次一件都不写", emptyList<String>(), again.touched)
        assertTrue(damagedFile.readText(Charsets.UTF_8).startsWith("{"))
    }

    @Test
    fun `R5内置件校验不符时修复不写盘`() {
        val root = newDir()
        val bad = FactsBundle.verifyAndRepair(
            root,
            // 清单照给，其余件故意等长但内容错：只有 sha 闸能咬到。
            { rel ->
                val manifest = File(repoRoot(), "app/src/main/assets/facts/manifest.json").readBytes()
                if (rel == FactsBundle.MANIFEST_ASSET) manifest
                else ByteArray(16) { 0x41 }
            },
            ::writeAtomic,
        )
        assertEquals("14 件应全部被拒", 14, bad.rejected.size)
        assertEquals("被拒时一件都不写", 0, bad.touched.size)
        assertFalse("不许留下 facts 目录里的东西", File(root, FactsBundle.REL_DIR).listFiles()?.isNotEmpty() ?: false)
        assertFalse(bad.ok)
    }

    @Test
    fun `R5空文件与乱码也算损坏`() {
        val root = newDir()
        FactsBundle.provision(root, assetReader(), ::writeAtomic)
        val out = File(root, FactsBundle.REL_DIR)
        File(out, "anatomy-zones.json").writeText("", Charsets.UTF_8)
        File(out, "observable-index.md").writeBytes(byteArrayOf(0xC3.toByte(), 0x28, 0x00))
        val report = FactsBundle.verifyAndRepair(root, assetReader(), ::writeAtomic)
        assertEquals("空文件 + 非 UTF-8 两件都要修", 2, report.repaired.size)
        val zones = JSONObject(File(out, "anatomy-zones.json").readText(Charsets.UTF_8))
        assertEquals("anatomy-zones/v1", zones.getString("schema"))
    }
}
