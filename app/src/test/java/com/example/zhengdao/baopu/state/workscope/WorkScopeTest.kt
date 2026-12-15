// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十七批 · 按作品隔离判据与夹具：
//   R1 三层路径 · R2 跨作品拒绝 · R3 两书同名 roleId 各取各的 ·
//   R4 无上下文只读未归作品 · R5 索引机器生成（手改即红）·
//   R6 迁移需确认不删原文件 · R7 新作品零预填 · R8 硬规七（全 internal）。
//   F1 A 读 B 角色⇒红 · F2 两书同名 hero 串身体⇒红 · F3 跨作品路径读通⇒红 ·
//   F4 手改索引⇒红 · F5 迁移删原文件⇒红。
// 第一千二百零四批 · R1 原子写（半截件不冒充）· R2 索引回执三态与真实结果一致 ·
//   R3 checksum 改名且兼容旧名 mac · R4 安全边界写明。
//   F1 中断留半截 JSON⇒红 · F2 无角色目录却称已重建⇒红 · F3 把校验值当作带密钥凭据⇒红。
// 断言读「几条/哪一条/什么态」，不读 contains 恒真；判定函数一律喂坏例子。
package com.example.zhengdao.baopu.state.workscope

import com.example.zhengdao.baopu.state.casting.CastingCardSource
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkScopeTest {

    private fun ws(root: File, slug: String): File = File(root, WorkScopePaths.workDir(slug)).also { it.mkdirs() }
    private fun roleBody(root: File, slug: String, roleId: String, text: String): File {
        val dir = File(File(ws(root, slug), WorkScopePaths.ROLE_DIR), roleId).also { it.mkdirs() }
        return File(dir, WorkScopePaths.BODY_NAME).also { it.writeText(text, Charsets.UTF_8) }
    }
    private fun spec(root: File, slug: String, text: String): File =
        File(ws(root, slug), WorkScopePaths.SPEC_NAME).also { it.writeText(text, Charsets.UTF_8) }

    // 607 水位：freshRoot 每调用一次建一个临时根，原先从不删（ci #2568 实测 zd1167-* 泄漏）。
    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanTempDirs() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun freshRoot(tag: String): File =
        File(System.getProperty("java.io.tmpdir"), "zd1167-$tag-${System.nanoTime()}")
            .also { it.mkdirs() }
            .also { tempDirs += it }

    // ── R1：三层路径逐字 ────────────────────────────────────────────────

    @Test
    fun `R1_三层路径逐字`() {
        assertEquals("抱朴记忆/作品", WorkScopePaths.WORK_ROOT)
        assertEquals("抱朴记忆/作品/shu-a/外观描述.json", WorkScopePaths.specRel("shu-a"))
        assertEquals("抱朴记忆/作品/shu-a/角色/hero/身体.json", WorkScopePaths.bodyRel("shu-a", "hero"))
        assertEquals("抱朴记忆/作品/shu-a/角色/_index.json", WorkScopePaths.indexRel("shu-a"))
        assertEquals("抱朴记忆/校准/外观描述.json", WorkScopePaths.LEGACY_SPEC)
    }

    @Test
    fun `R1_作品slug与roleId校验带负例`() {
        assertTrue(WorkScopePaths.validSlug("书A") == "书A")
        assertTrue(WorkScopePaths.validSlug("shu-a") == "shu-a")
        listOf(null, "", " ", ".", "..", "a/b", "a\\b", "../B", "作品/B").forEach { bad ->
            assertNull("slug 非法须 null：$bad", WorkScopePaths.validSlug(bad))
        }
        assertEquals("_index", WorkScopePaths.RESERVED_ROLE_ID)
        assertNull("保留名不许当 roleId", WorkScopePaths.validRoleId("_index"))
        assertEquals("hero", WorkScopePaths.validRoleId("hero"))
    }

    // ── R2 / F1 / F3：跨作品拒绝 ────────────────────────────────────────

    @Test
    fun `R2_F1_作品A读作品B的角色必须拒`() {
        val d = WorkScopeGate.decide("书A", WorkScopePaths.bodyRel("书B", "hero"))
        assertEquals("A 的书域不得读 B 的身体文件", ScopeVerdict.REJECTED, d.verdict)
        assertTrue(d.reason.contains("跨作品拒绝"))
        assertEquals("拒了就无落点", null, d.rel?.let { WorkScopeGate.bodyRel("书A", it) })
    }

    @Test
    fun `R2_F3_跨作品设定路径不许读通`() {
        val root = freshRoot("cross-spec")
        // B 的设定写得再全，A 也读不到。
        spec(root, "书B", """{"characters":[{"roleId":"hero","values":{"face.shape":["鹅蛋"]}}]}""")
        val bCards = CastingCardSource.cards(root, "书B")
        assertEquals("B 有卡", 1, bCards.size)
        val aCards = CastingCardSource.cards(root, "书A")
        assertEquals("A 不能读 B 的设定，空表", 0, aCards.size)
        val d = WorkScopeGate.decide("书A", WorkScopePaths.specRel("书B"))
        assertEquals(ScopeVerdict.REJECTED, d.verdict)
    }

    @Test
    fun `R2_域内读通作正例`() {
        val root = freshRoot("in-scope")
        spec(root, "书A", """{"characters":[{"roleId":"hero","values":{"face.shape":["鹅蛋"]}}]}""")
        val d = WorkScopeGate.decide("书A", WorkScopePaths.specRel("书A"))
        assertEquals(ScopeVerdict.IN_SCOPE, d.verdict)
        assertEquals(1, CastingCardSource.cards(root, "书A").size)
    }

    // ── R3 / F2：两书同名 roleId 各取各的 ────────────────────────────────

    @Test
    fun `R3_F2_两书同名hero身体各取各的`() {
        val root = freshRoot("same-role")
        roleBody(root, "书A", "hero", "{\"who\":\"A-hero\"}")
        roleBody(root, "书B", "hero", "{\"who\":\"B-hero\"}")
        val a = WorkScopeStore.readBody(root, "书A", "hero")
        val b = WorkScopeStore.readBody(root, "书B", "hero")
        assertNotNull(a); assertNotNull(b)
        assertTrue("A 必须读到 A 的身子", a!!.contains("A-hero") && !a.contains("B-hero"))
        assertTrue("B 必须读到 B 的身子", b!!.contains("B-hero") && !b.contains("A-hero"))
        // 负例：同一 roleId 但只有 B 有身体时，A 宁 absent 不跨书取。
        val root2 = freshRoot("same-role-missing")
        roleBody(root2, "书B", "hero", "{\"who\":\"B-hero\"}")
        assertNull("A 无身体 ⇒ absent，不跨书取 B", WorkScopeStore.readBody(root2, "书A", "hero"))
    }

    // ── R4：无上下文只读未归作品 ───────────────────────────────────────

    @Test
    fun `R4_无上下文不扫别的作品`() {
        val root = freshRoot("no-context")
        spec(root, "书A", """{"characters":[{"roleId":"hero","values":{"face.shape":["鹅蛋"]}}]}""")
        spec(root, "书B", """{"characters":[{"roleId":"hero","values":{"face.shape":["瓜子"]}}]}""")
        // 无 slug：绝不扫 作品/，只能看未归作品旧路径（此处没有 ⇒ 空表）。
        assertEquals(0, CastingCardSource.cards(root).size)
        assertEquals(0, CastingCardSource.cards(root, null).size)
        val d = WorkScopeGate.decide(null, null)
        assertEquals(ScopeVerdict.UNASSIGNED, d.verdict)
        assertEquals(WorkScopePaths.LEGACY_SPEC, d.rel)
        assertNull("无上下文身体一律 absent", WorkScopeStore.bodyFile(root, null, "hero"))
    }

    @Test
    fun `R4_未归作品旧路径仍可读且给迁移回执`() {
        val root = freshRoot("legacy-read")
        val legacy = File(root, "抱朴记忆/校准").also { it.mkdirs() }
        File(legacy, "外观描述.json").writeText(
            """{"characters":[{"roleId":"hero","values":{"face.shape":["鹅蛋"]}}]}""", Charsets.UTF_8,
        )
        assertEquals(1, CastingCardSource.cards(root).size)
        assertTrue(WorkScopePaths.unassignedReceipt().contains("可迁移"))
        assertTrue(WorkScopePaths.unassignedReceipt().contains("迁移不删原文件"))
    }

    // ── R5 / F4：索引机器生成，手改即红 ─────────────────────────────────

    @Test
    fun `R5_索引两跑逐字节一致且验签过`() {
        val root = freshRoot("index-stable")
        roleBody(root, "书A", "hero", "A")
        roleBody(root, "书A", "heroine", "B")
        val t1 = WorkScopeStore.regenerateIndex(root, "书A")
        val onDisk = File(File(ws(root, "书A"), WorkScopePaths.ROLE_DIR), WorkScopePaths.INDEX_NAME)
        val first = onDisk.readText(Charsets.UTF_8)
        val t2 = WorkScopeStore.regenerateIndex(root, "书A")
        assertEquals("两跑逐字一致", first, onDisk.readText(Charsets.UTF_8))
        assertEquals(t1, t2)
        assertTrue("真目录验签过", WorkScopeStore.verifyIndex(root, "书A"))
        assertTrue("索引恰 2 条角色", WorkScopeIndex.parse(first)!!.roles.size == 2)
    }

    @Test
    fun `R5_F4_手改索引即红`() {
        val root = freshRoot("index-tamper")
        roleBody(root, "书A", "hero", "A")
        WorkScopeStore.regenerateIndex(root, "书A")
        val idx = File(File(ws(root, "书A"), WorkScopePaths.ROLE_DIR), WorkScopePaths.INDEX_NAME)
        val good = idx.readText(Charsets.UTF_8)
        assertTrue("改之前过", WorkScopeStore.verifyIndex(root, "书A"))
        // 手改 1：改 checksum。
        idx.writeText(good.replace("\"checksum\":\"", "\"checksum\":\"x"), Charsets.UTF_8)
        assertFalse("手改 checksum ⇒ 红", WorkScopeStore.verifyIndex(root, "书A"))
        // 手改 2：改 roleId（保留 checksum）——角色集合与真目录对不上。
        idx.writeText(good.replace("\"roleId\":\"hero\"", "\"roleId\":\"villain\""), Charsets.UTF_8)
        assertFalse("手改 roleId ⇒ 红", WorkScopeStore.verifyIndex(root, "书A"))
        // 手改 3：加一条假角色（锚点取 roles 数组结尾，逐字匹配）。
        val anchor = "\"roles\":[{\"roleId\":\"hero\",\"sha256\":"
        val start = good.indexOf(anchor)
        assertTrue("真索引须含单角色数组锚点", start >= 0)
        val close = good.indexOf("}]", start)
        assertTrue("数组结尾须存在", close >= 0)
        val tampered = good.substring(0, close) + ",{\"roleId\":\"fake\",\"sha256\":\"00\"}" + good.substring(close)
        idx.writeText(tampered, Charsets.UTF_8)
        assertFalse("加假角色 ⇒ 红", WorkScopeStore.verifyIndex(root, "书A"))
    }

    @Test
    fun `R5_新作品没有身体文件时索引为空表且验签过`() {
        val root = freshRoot("index-empty")
        // 角色目录在、但无任何角色身体文件：空索引有效；目录本身不存在时是 R7 的「不造」分支。
        File(ws(root, "书A"), WorkScopePaths.ROLE_DIR).mkdirs()
        val text = WorkScopeStore.regenerateIndex(root, "书A")
        assertNotNull(text)
        assertEquals(0, WorkScopeIndex.parse(text!!)!!.roles.size)
        assertTrue("空索引也验签过", WorkScopeStore.verifyIndex(root, "书A"))
    }

    // ── R6 / F5：迁移需确认、不删原文件 ────────────────────────────────

    @Test
    fun `R6_F5_未确认零写入且原文件不动`() {
        val root = freshRoot("migrate-unconfirmed")
        val legacy = legacySpec(root, "旧设定")
        val r = WorkScopeStore.migrate(root, "书A", false)
        assertFalse("未确认不许成功", r.ok)
        assertTrue(r.reason.contains("需确认"))
        assertTrue("原文件仍在", legacy.isFile)
        assertNull("未确认不许建作品设定", WorkScopeStore.specFile(root, "书A"))
    }

    @Test
    fun `R6_F5_确认后迁移保留原文件`() {
        val root = freshRoot("migrate-confirmed")
        val legacy = legacySpec(root, """{"characters":[{"roleId":"hero","values":{"face.shape":["鹅蛋"]}}]}""")
        val before = legacy.readText(Charsets.UTF_8)
        val r = WorkScopeStore.migrate(root, "书A", true)
        assertTrue("确认后成功", r.ok)
        assertTrue(legacy.isFile)
        assertEquals("原文件一个字节没删没改", before, legacy.readText(Charsets.UTF_8))
        assertEquals(1, CastingCardSource.cards(root, "书A").size)
        // 迁移只搬设定、不造身体：角色目录尚不存在 ⇒ 索引不预填（R7），不是失败。
        assertNull("无角色目录不造索引", WorkScopeStore.indexFile(root, "书A"))
        assertFalse("无索引验签红", WorkScopeStore.verifyIndex(root, "书A"))
        // 负例：目标已存在 ⇒ 拒覆盖。
        val r2 = WorkScopeStore.migrate(root, "书A", true)
        assertFalse("目标已存在须拒", r2.ok)
        assertTrue("仍可读未归作品", CastingCardSource.cards(root).size == 1)
    }

    @Test
    fun `R6_无旧设定时迁移返回失败`() {
        val root = freshRoot("migrate-nolegacy")
        assertFalse(WorkScopeStore.migrate(root, "书A", true).ok)
    }

    // ── R7：新作品零预填 ───────────────────────────────────────────────

    @Test
    fun `R7_新作品零预填`() {
        val root = freshRoot("new-work-empty")
        assertEquals(0, CastingCardSource.cards(root, "全新作品").size)
        assertNull("无设定文件", WorkScopeStore.specFile(root, "全新作品"))
        assertNull("无身体", WorkScopeStore.readBody(root, "全新作品", "hero"))
        assertEquals(0, WorkScopeStore.actualEntries(root, "全新作品").size)
        assertNull("目录不存在 ⇒ 索引不造", WorkScopeStore.regenerateIndex(root, "全新作品"))
        assertFalse("无索引验签红", WorkScopeStore.verifyIndex(root, "全新作品"))
    }

    // ── 1204 R1 / F1：原子写，半截件不冒充 ─────────────────────────────

    @Test
    fun `R1_F1_回读不一致的半截件绝不替换目标`() {
        val root = freshRoot("atomic-half")
        val dir = File(root, WorkScopePaths.workDir("书A")).also { it.mkdirs() }
        val target = File(dir, WorkScopePaths.SPEC_NAME)
        val full = """{"characters":[{"roleId":"hero","values":{"face.shape":["鹅蛋"]}}]}"""
        val truncated = full.substring(0, full.length / 2)
        assertFalse("自检：截断确实产生不同文本", truncated == full)
        // 负例：注入「只写前半截」，模拟写中断。读回不一致 ⇒ 不替换，目标不许出现半截 JSON。
        val ok = WorkScopeStore.writeAtomic(target, full) { f, t ->
            f.writeText(t.substring(0, t.length / 2), Charsets.UTF_8)
        }
        assertFalse("半截写必须失败", ok)
        assertFalse("半截件绝不冒充目标", target.isFile)
        assertEquals("失败只清自建临时件，不留垃圾", 0, dir.listFiles()?.count { it.name.endsWith(".tmp") } ?: 0)
        // 正例：完整写 ⇒ 逐字一致。
        assertTrue("整段写成功", WorkScopeStore.writeAtomic(target, full))
        assertEquals("落盘逐字一致", full, target.readText(Charsets.UTF_8))
    }

    @Test
    fun `R1_迁移走原子写且原文件零删`() {
        val root = freshRoot("migrate-atomic")
        val legacy = legacySpec(root, """{"characters":[]}""")
        val r = WorkScopeStore.migrate(root, "书A", true)
        assertTrue("迁移成功", r.ok)
        val target = WorkScopeStore.specFile(root, "书A")!!
        assertEquals("迁移落点逐字同旧档", legacy.readText(Charsets.UTF_8), target.readText(Charsets.UTF_8))
        assertTrue("原文件仍在", legacy.isFile)
        assertEquals("无残留临时件", 0, target.parentFile!!.listFiles()?.count { it.name.endsWith(".tmp") } ?: 0)
    }

    // ── 1204 R2 / F2：索引回执三态 ─────────────────────────────────────

    @Test
    fun `R2_F2_无角色目录回执不许说索引已重建`() {
        val root = freshRoot("receipt-nodir")
        legacySpec(root, """{"characters":[]}""")
        val r = WorkScopeStore.migrate(root, "书A", true)
        assertTrue("迁移本身成功", r.ok)
        assertEquals("索引态＝无角色目录未生成", IndexRebuildState.NO_ROLE_DIR, r.indexState)
        assertFalse("不许固定写已重建", r.reason.contains("索引已重建"))
        assertTrue("回执要点名无角色目录", r.reason.contains("无角色目录"))
        assertNull("不造索引文件", WorkScopeStore.indexFile(root, "书A"))
    }

    @Test
    fun `R2_三态各有真实例且失败态可注入`() {
        val root = freshRoot("receipt-3states")
        File(File(ws(root, "书A"), WorkScopePaths.ROLE_DIR), "hero").also { it.mkdirs() }
        // 失败态：目录在，但写盘被注入成半截 ⇒ FAILED，索引文件不出现。
        val fail = WorkScopeStore.rebuildIndexReceipt(root, "书A") { f, t ->
            f.writeText(t.substring(0, t.length / 2), Charsets.UTF_8)
        }
        assertEquals(IndexRebuildState.FAILED, fail.state)
        assertNull("失败不给文本", fail.text)
        assertTrue("理由点名写入失败", fail.detail.contains("写入失败"))
        assertNull("失败不留索引", WorkScopeStore.indexFile(root, "书A"))
        // 成功态：同一目录，正常写 ⇒ REBUILT 且验签过。
        val ok = WorkScopeStore.rebuildIndexReceipt(root, "书A")
        assertEquals(IndexRebuildState.REBUILT, ok.state)
        assertNotNull(ok.text)
        assertTrue("重建后验签过", WorkScopeStore.verifyIndex(root, "书A"))
        // 无角色目录态：另一个作品，目录不存在。
        assertEquals(
            IndexRebuildState.NO_ROLE_DIR,
            WorkScopeStore.rebuildIndexReceipt(root, "书B").state,
        )
    }

    // ── 1204 R3 / F3：checksum 改名与旧名兼容 ──────────────────────────

    @Test
    fun `R3_新名checksum与旧名mac兼容读`() {
        val root = freshRoot("checksum-compat")
        roleBody(root, "书A", "hero", "A")
        val text = WorkScopeStore.regenerateIndex(root, "书A")!!
        assertTrue("新索引写 checksum 名", text.contains("\"checksum\":\""))
        assertFalse("新索引不再写 mac 名", text.contains("\"mac\":\""))
        val idx = File(File(ws(root, "书A"), WorkScopePaths.ROLE_DIR), WorkScopePaths.INDEX_NAME)
        val parsed = WorkScopeIndex.parse(text)!!
        assertEquals("纯函数新名可读", WorkScopeIndex.checksum("书A", parsed.roles), parsed.checksum)
        // 兼容读旧名：字段名换回 mac、值不变，仍须验过。
        val legacyText = text.replace("\"checksum\":\"", "\"mac\":\"")
        idx.writeText(legacyText, Charsets.UTF_8)
        assertTrue("旧名 mac 的索引仍验过", WorkScopeStore.verifyIndex(root, "书A"))
        assertEquals("解析旧名拿到同一摘要", parsed.checksum, WorkScopeIndex.parse(legacyText)!!.checksum)
        // 负例：旧名下把值改错仍须红。
        idx.writeText(legacyText.replace("\"mac\":\"", "\"mac\":\"x"), Charsets.UTF_8)
        assertFalse("旧名也防误改", WorkScopeStore.verifyIndex(root, "书A"))
    }

    // ── R8：硬规七（全 internal，顶层无 public） ────────────────────────

    @Test
    fun `R8_硬规七顶层声明全internal`() {
        val dir = File("src/main/java/com/example/zhengdao/baopu/state/workscope")
        val files = listOf("WorkScopePaths.kt", "WorkScopeGate.kt", "WorkScopeIndex.kt", "WorkScopeStore.kt")
        assertEquals("本单四个生产文件", files.sorted(), dir.listFiles()?.map { it.name }?.filter { it.endsWith(".kt") }?.sorted())
        files.forEach { name ->
            val code = File(dir, name).readText(Charsets.UTF_8)
            val stripped = code.lines().filter { !it.trim().startsWith("//") && !it.trim().startsWith("*") && !it.trim().startsWith("/*") }
                .joinToString("\n")
            listOf("public object", "public class", "public fun", "public data class", "public enum class", "public interface").forEach { tok ->
                assertFalse("$name 出现公开顶层声明 $tok（硬规七）", stripped.contains(tok))
            }
        }
    }

    private fun legacySpec(root: File, text: String): File {
        val dir = File(root, "抱朴记忆/校准").also { it.mkdirs() }
        return File(dir, "外观描述.json").also { it.writeText(text, Charsets.UTF_8) }
    }
}
