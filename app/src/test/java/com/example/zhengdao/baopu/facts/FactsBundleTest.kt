// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零三批 · facts 随包供给的行为用例（R1/R2/R3/R4 + F1/F2 夹具的可复现核心）。
// 全程 JVM：临时工作根放在 java.io.tmpdir 下、跑完 deleteRecursively（水位口径 607）。
// 不碰 Android Context——assets 读用一个 lambda 注入，直指仓内 docs/facts/ 与 assets/facts/。
package com.example.zhengdao.baopu.facts

import com.example.zhengdao.baopu.body.AnatomyZones
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class FactsBundleTest {

    private fun repoRoot(): File = if (File("docs/facts/anatomy-zones.json").isFile) File(".") else File("..")
    private fun root(): File = File(System.getProperty("java.io.tmpdir"), "zd1303-facts-${System.nanoTime()}")
    private fun clean(dir: File) = dir.deleteRecursively()

    /** 生产同构的 assets 读法：把 assets/facts 当作 lambda 的键空间。 */
    private fun assetReader(root: File): (String) -> ByteArray? = { rel ->
        val f = File(root, "app/src/main/assets/$rel")
        f.takeIf { it.isFile }?.readBytes()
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

    /**
     * 仓库形态：CRLF → LF（与 `tools/gen-facts-manifest.py` 同口径）。
     * 清单按 LF 记字节数/sha，Windows 工作树检出的是 CRLF ⇒ 断言前必须归一（ci #2496 真因）。
     */
    private fun lf(bytes: ByteArray): ByteArray =
        if (bytes.indexOf(0x0D) < 0) bytes
        else bytes.toString(Charsets.UTF_8).replace("\r\n", "\n").toByteArray(Charsets.UTF_8)

    // ── R3：内置清单带版本 + sha256 ────────────────────────────────────────

    @Test
    fun `R3 清单带版本和sha256且十四件逐字对上docs`() {
        val repo = repoRoot()
        val text = File(repo, "app/src/main/assets/facts/manifest.json").readText()
        val m = FactsBundle.parseManifest(text)
        assertEquals(1, m.version)
        assertEquals(14, m.files.size)
        assertEquals(14, m.files.map { it.file }.toSet().size)
        for (e in m.files) {
            val asset = File(repo, "app/src/main/assets/facts/${e.file}").readBytes()
            val doc = File(repo, "docs/facts/${e.file}").readBytes()
            assertTrue("assets 与 docs 必须逐字相同：${e.file}", asset.contentEquals(doc))
            val assetLf = lf(asset)
            assertEquals("字节数须与清单一致（LF 形态）：${e.file}", e.bytes, assetLf.size.toLong())
            assertEquals("sha256 须与清单一致（LF 形态）：${e.file}", e.sha256, sha(assetLf))
        }
    }

    @Test
    fun `R3清单负例_schema错版本零重复名路径名坏sha全拒`() {
        val base = JSONObject(File(repoRoot(), "app/src/main/assets/facts/manifest.json").readText())
        fun with(mut: JSONObject.() -> Unit): String {
            val copy = JSONObject(base.toString())
            copy.mut()
            return copy.toString()
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with { put("schema", "facts-bundle/v0") })
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with { put("version", 0) })
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with { put("files", org.json.JSONArray()) })
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with {
                put("files", org.json.JSONArray().put(JSONObject().put("file", "../x").put("sha256", "a".repeat(64)).put("bytes", 1)))
            })
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with {
                put("files", org.json.JSONArray().put(JSONObject().put("file", "x.json").put("sha256", "xyz").put("bytes", 1)))
            })
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with {
                val dup = org.json.JSONArray()
                repeat(2) { dup.put(JSONObject().put("file", "dup.json").put("sha256", "a".repeat(64)).put("bytes", 1)) }
                put("files", dup)
            })
        }
        assertThrows(IllegalArgumentException::class.java) {
            FactsBundle.parseManifest(with {
                put("files", org.json.JSONArray().put(JSONObject().put("file", "x.json").put("sha256", "a".repeat(64)).put("bytes", 0)))
            })
        }
        // 正例兜底：原清单必须解析通过——上面七条红是判据真咬，不是解析器整体坏掉。
        assertEquals(14, FactsBundle.parseManifest(base.toString()).files.size)
    }

    // ── R1：清数据新装 ⇒ 首启后 14 文件齐 ──────────────────────────────────

    @Test
    fun `R1清数据空工作根首启导出十四件且sha逐字对`() {
        val repo = repoRoot()
        val dir = root()
        try {
            assertFalse("前提：工作根下 facts 必须为空", File(dir, FactsBundle.REL_DIR).isDirectory)
            val result = FactsBundle.export(dir, assetReader(repo), this::writeAtomic)
            assertEquals("本次新写应为 14 件", 14, result.written.size)
            assertEquals(0, result.kept.size)
            assertTrue("校验/失败须为空：${result.rejected} ${result.failed}", result.ok)

            val out = File(dir, FactsBundle.REL_DIR)
            val names = (out.listFiles() ?: emptyArray()).map { it.name }.sorted()
            assertEquals(14, names.size)
            val manifest = FactsBundle.parseManifest(File(repo, "app/src/main/assets/facts/manifest.json").readText())
            for (e in manifest.files) {
                assertTrue("缺件 ${e.file}", names.contains(e.file))
                val bytes = File(out, e.file).readBytes()
                assertEquals(e.sha256, sha(bytes))
            }
            // 贴 ls 读数用的落地文本：14 个文件名 + 字节数，构造证据可直接打印。
            val ls = names.joinToString("\n") { n -> "$n ${File(out, n).length()}B" }
            assertTrue("ls 须含 14 行", ls.lines().size == 14)
        } finally {
            clean(dir)
        }
    }

    // ── R2：第 8 步不崩（ZoneDeficiency 从真源读 13 区） ────────────────────

    @Test
    fun `R2首启导出后第八步读真源不崩且十三区齐`() {
        val repo = repoRoot()
        val dir = root()
        try {
            FactsBundle.export(dir, assetReader(repo), this::writeAtomic)
            // 第 8 步的两条读盘链：AnatomyZones.load + ZoneDeficiency.explain 都从工作根读。
            val zones = AnatomyZones.load(dir)
            assertEquals(13, zones.size)
            val explain = com.example.zhengdao.baopu.state.cardsetup.ZoneDeficiency.explain(dir, emptySet())
            assertEquals(13, explain.missingZoneIds.size)
            assertEquals(zones.map { it.zoneId }, explain.missingZoneIds)
        } finally {
            clean(dir)
        }
    }

    @Test
    fun `R2负例空工作根第八步读真源必崩_证明供给不可省`() {
        val dir = root()
        try {
            assertThrows(Exception::class.java) { AnatomyZones.load(dir) }
        } finally {
            clean(dir)
        }
    }

    // ── R4 / F2：已存在不覆盖（用户可能改过） ──────────────────────────────

    @Test
    fun `R4已存在的件原样保留哪怕用户改过`() {
        val repo = repoRoot()
        val dir = root()
        try {
            val out = File(dir, FactsBundle.REL_DIR).apply { mkdirs() }
            val userText = "{\"schema\":\"USER-EDITED\",\"note\":\"别覆盖我\"}"
            val userFile = File(out, "anatomy-zones.json").apply { writeText(userText, Charsets.UTF_8) }
            val result = FactsBundle.export(dir, assetReader(repo), this::writeAtomic)
            assertEquals("已有 1 件应 kept", 1, result.kept.size)
            assertEquals("只应新写其余 13 件", 13, result.written.size)
            assertEquals("用户改过的文件不得被覆盖", userText, userFile.readText())
            assertNotEquals("用户版本 sha 须与内置不同", sha(userText.toByteArray()), sha(File(repo, "app/src/main/assets/facts/anatomy-zones.json").readBytes()))
        } finally {
            clean(dir)
        }
    }

    @Test
    fun `F1夹具_assets清单缺失时导出失败而不是静默写空`() {
        val dir = root()
        try {
            assertThrows(IllegalArgumentException::class.java) {
                FactsBundle.export(dir, { null }, this::writeAtomic)
            }
            assertFalse("清单缺失不该建出 facts 目录", File(dir, FactsBundle.REL_DIR).isDirectory)
        } finally {
            clean(dir)
        }
    }

    @Test
    fun `F2夹具_内置件sha不符时拒绝写出而非污染工作根`() {
        val repo = repoRoot()
        val dir = root()
        try {
            val manifestBytes = File(repo, "app/src/main/assets/facts/manifest.json").readBytes()
            val parsed = FactsBundle.parseManifest(manifestBytes.toString(Charsets.UTF_8))
            val sizeByFile = parsed.files.associate { it.file to it.bytes.toInt() }
            val result = FactsBundle.export(
                dir,
                { rel ->
                    if (rel == "facts/manifest.json") manifestBytes
                    else ByteArray(sizeByFile[rel.removePrefix("facts/")] ?: 1) { 0x41 } // 等长但内容错：只有 sha 闸能咬到
                },
                this::writeAtomic,
            )
            assertEquals("14 件应全部被拒", 14, result.rejected.size)
            assertEquals(0, result.written.size)
            assertFalse("被拒时不应留下 facts 文件", File(dir, FactsBundle.REL_DIR).listFiles()?.isNotEmpty() ?: false)
        } finally {
            clean(dir)
        }
    }

    @Test
    fun `写失败只记failed不影响其余件`() {
        val repo = repoRoot()
        val dir = root()
        try {
            var calls = 0
            val result = FactsBundle.export(dir, assetReader(repo)) { target, text, hook ->
                calls++
                if (calls == 1) false else { hook(target, text); true }
            }
            assertEquals(1, result.failed.size)
            assertEquals(13, result.written.size)
            assertFalse(result.ok)
        } finally {
            clean(dir)
        }
    }
}
