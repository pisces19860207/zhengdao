// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百五十批 · 投影刷新闭环（1344 返修）的端到端验收。
// 病根：lastStamps 只在「当前」时刷新 ⇒ 改卡后「已过期」永远刷不掉；stamp 写在 sink 判空前 ⇒
// 没送出去也留缓存；页面 zdprojection://redraw/ 是禁导航预览页里点不动的假链接。
// 本文件走**同一个生产入口** ProjectionTool.open（假 sink 只替换显示落点，不替换判据本体），
// 验四链路 R4 + 三个变异夹具 F1–F3（证明判据有牙，不是恒真）。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.projection.ProjectionDoc
import com.example.zhengdao.baopu.projection.ProjectionStamp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProjectionRefreshTest {

    companion object {
        const val WORK = "走查样例"
        const val ROLE = "hero"
        private const val TOOL_REL = "app/src/main/java/com/example/zhengdao/baopu/agent/tools/ProjectionTool.kt"
    }

    /** 假落点：记录每次 show 的 rel/html 与次数；reason 非 null 模拟送达失败。 */
    private class FakeSink(var reason: String? = null) : PreviewSink {
        var calls = 0
        var lastRel = ""
        var lastHtml = ""
        override fun show(relPath: String, text: String): String? {
            calls++
            lastRel = relPath
            lastHtml = text
            return reason
        }
    }

    private var oldSink: PreviewSink? = null
    private val tempDirs = mutableListOf<File>()

    @Before
    fun setUp() {
        oldSink = PreviewTool.sink
        ProjectionTool.resetForTests()
    }

    @After
    fun tearDown() {
        PreviewTool.sink = oldSink
        ProjectionTool.resetForTests()
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun repoRoot(): File =
        if (File("docs/facts/body-zones.json").isFile) File(".") else File("..")

    private fun cardText(): String =
        File(repoRoot(), "app/src/test/resources/zd1344/卡-设备真卡.json").readText(Charsets.UTF_8)

    /** 最小工作区：真卡按 1207 规范路径放，口径表逐字从仓内拷（与 1344 同一口径）。 */
    private fun workspace(): File {
        val root = Files.createTempDirectory("zd1350-refresh-").toFile().also { tempDirs += it }
        val card = File(root, "抱朴记忆/作品/$WORK/角色/$ROLE/卡.json")
        card.parentFile!!.mkdirs()
        card.writeText(cardText(), Charsets.UTF_8)
        for (name in listOf("body-zones.json", "anatomy-zones.json", "body-proportions.json")) {
            val src = File(repoRoot(), "docs/facts/$name")
            val dst = File(root, "docs/facts/$name")
            dst.parentFile!!.mkdirs()
            Files.copy(src.toPath(), dst.toPath())
        }
        return root
    }

    /** 改卡：只抬 meta.revision（其余逐字不动），模拟「用户在角色卡里改了一版」。 */
    private fun bumpCardRevision(root: File, to: Int) {
        val card = File(root, "抱朴记忆/作品/$WORK/角色/$ROLE/卡.json")
        val before = card.readText(Charsets.UTF_8)
        assertTrue("真卡里找不到 revision 锚点", before.contains("\"revision\": 8"))
        card.writeText(before.replace("\"revision\": 8", "\"revision\": $to"), Charsets.UTF_8)
    }

    private fun open(root: File, refresh: Boolean = false): ToolOutcome =
        ProjectionTool.open(root, WORK, ROLE, "走查样例主角", refresh)

    private fun rev(): Int = ProjectionTool.lastStamp(WORK, ROLE)!!.cardRevision

    private fun staleDoc(root: File): ProjectionDoc {
        val old = ProjectionStamp(7, "proj-1", "2026-12-11", "0".repeat(64))
        val r = ProjectionTool.build(root, WORK, ROLE, "主角", old)
        assertTrue("真卡没跑通：$r", r is ProjectionTool.BuildResult.Ok)
        return (r as ProjectionTool.BuildResult.Ok).doc
    }

    // ── R4 端到端：旧图 → 改卡 → 过期 → 重画 → 恢复当前，四链路各断言 ───────────
    @Test
    fun `R4 四链路_旧图改卡过期重画恢复current`() {
        val root = workspace()
        val sink = FakeSink()
        PreviewTool.sink = sink

        // ① 旧图：首画按当前卡（rev8）出 current，缓存记 8
        val o1 = open(root)
        assertTrue("首画应成功：$o1", o1 is ToolOutcome.Ok)
        assertEquals(8, rev())
        assertTrue("首画应 current", sink.lastHtml.contains("data-state=\"current\""))
        println("[链路1 旧图] 缓存rev=8 · data-state=current · show次数=${sink.calls}")

        // ② 改卡：meta.revision 8 → 9
        bumpCardRevision(root, 9)

        // ③ 过期：普通再开一次带旧图 stamp ⇒ stale，且 stale 那次不覆盖缓存（仍 8）
        val o2 = open(root)
        assertTrue("过期那次也应成功出页：$o2", o2 is ToolOutcome.Ok)
        assertEquals("stale 那次不许覆盖缓存", 8, rev())
        assertTrue("应标 stale", sink.lastHtml.contains("data-state=\"stale\""))
        assertTrue("过期页须给可执行下一步", ProjectionTool.isActionableStale(sink.lastHtml))
        println("[链路2/3 改卡→过期] 缓存rev仍=8 · data-state=stale · 可执行指引=是")

        // ④ 重画：refresh=true ⇒ 按当前卡（rev9）出 current，并强制覆盖缓存到 9
        val o3 = open(root, refresh = true)
        assertTrue("重画应成功：$o3", o3 is ToolOutcome.Ok)
        assertEquals("重画须把 stamp 刷到新 revision", 9, rev())
        assertTrue("重画后页面须恢复 current", sink.lastHtml.contains("data-state=\"current\""))
        assertFalse("重画后不该再 stale", sink.lastHtml.contains("data-state=\"stale\""))
        println("[链路4 重画] 缓存rev=9 · data-state=current · show次数=${sink.calls}")

        // ⑤ 恢复当前：再普通开一次，prior(9)==卡(9) ⇒ 仍 current（死锁确已解开）
        val o4 = open(root)
        assertTrue(o4 is ToolOutcome.Ok)
        assertEquals(9, rev())
        assertTrue("恢复后须仍 current", sink.lastHtml.contains("data-state=\"current\""))
        println("[链路5 恢复] 缓存rev=9 · data-state=current · show次数=${sink.calls}")
    }

    // ── R1 refresh 真刷新：改卡后 refresh ⇒ stamp 更新为新 revision ─────────────
    @Test
    fun `R1 改卡后refresh_stamp更新到新revision且页面current`() {
        val root = workspace()
        PreviewTool.sink = FakeSink()
        open(root) // rev8
        assertEquals(8, rev())
        bumpCardRevision(root, 9)
        // 先证明确实过期、且普通刷新解不开
        open(root)
        assertEquals(8, rev())
        open(root)
        assertEquals(8, rev())
        // refresh 一击解开
        open(root, refresh = true)
        assertEquals(9, rev())
        println("[R1] 普通open×2 缓存仍rev8；refresh=true 后缓存rev9")
    }

    // ── R2 sink 缺失/失败不写 stamp ──────────────────────────────────────────────
    @Test
    fun `R2 sink缺失与show失败_都不写缓存且报错`() {
        val root = workspace()
        // 先成功首画，留下 rev8 缓存
        PreviewTool.sink = FakeSink()
        open(root)
        assertEquals(8, rev())

        // ① sink 没接线：报错且不写
        PreviewTool.sink = null
        val miss = open(root, refresh = true)
        assertTrue("没接线须 Failed：$miss", miss is ToolOutcome.Failed)
        assertTrue((miss as ToolOutcome.Failed).error.contains("没接线"))
        assertEquals("没接线不许动缓存", 8, rev())

        // ② show 返回失败：报错且不写（改卡到 9 也不许写）
        bumpCardRevision(root, 9)
        PreviewTool.sink = FakeSink(reason = "玄览构造卡死")
        val fail = open(root, refresh = true)
        assertTrue("送达失败须 Failed：$fail", fail is ToolOutcome.Failed)
        assertTrue((fail as ToolOutcome.Failed).error.contains("没送进玄览"))
        assertEquals("送达失败不许动缓存", 8, rev())
        println("[R2] sink缺失→Failed且缓存rev8；show失败→Failed且缓存仍rev8")
    }

    // ── R3 过期提示给可执行下一步 ────────────────────────────────────────────────
    @Test
    fun `R3 过期提示_假链接换成可复制指令`() {
        val root = workspace()
        val raw = staleDoc(root).html
        assertTrue("纯核里确实是假链接（变异前提）", raw.contains("zdprojection://redraw/"))
        assertFalse("未替换前不满足可执行判据", ProjectionTool.isActionableStale(raw))

        val fixed = ProjectionTool.actionableStaleHtml(raw, WORK, ROLE)
        assertTrue("替换后须满足可执行判据", ProjectionTool.isActionableStale(fixed))
        assertFalse("假 scheme 必须消失", fixed.contains("zdprojection://"))
        assertTrue("须给出 refresh 参数", fixed.contains("refresh=true"))
        assertTrue("须保留 data-redraw 语义（承 1344 R5）", fixed.contains("data-redraw=\"1\""))
        println("[R3] 可执行指引片段=" + fixed.substringAfter("<b data-redraw").substringBefore("</b>"))
    }

    // ── R5 不回写卡 ──────────────────────────────────────────────────────────────
    @Test
    fun `R5 构建前后真卡逐字不变_图不回写卡`() {
        val root = workspace()
        val card = File(root, "抱朴记忆/作品/$WORK/角色/$ROLE/卡.json")
        val before = card.readText(Charsets.UTF_8)
        PreviewTool.sink = FakeSink()
        open(root)
        open(root, refresh = true)
        assertEquals("卡被回写", before, card.readText(Charsets.UTF_8))
        println("[R5] 普通+重画各一次后，卡逐字不变")
    }

    // ── R6 不调生图 AI + 硬规七（源码门禁，正例+顶层声明唯一锚） ─────────────────
    @Test
    fun `R6 不调生图AI且顶层声明全internal`() {
        val src = File(repoRoot(), TOOL_REL).readText(Charsets.UTF_8)
        for (bad in listOf("image_gen", "text2image", "textToImage", "OkHttp", "Retrofit", "https://", "http://")) {
            assertFalse("投影入口出现生图/联网依赖 $bad", src.contains(bad, ignoreCase = true))
        }
        val publicTop = src.lines().mapIndexed { idx, raw -> idx + 1 to raw }
            .filter { (_, line) -> line.isNotEmpty() && line[0] != ' ' && line[0] != '\t' }
            .map { (n, line) -> n to line.trim() }
            .filter { (_, s) ->
                listOf("class ", "data class ", "object ", "enum class ", "fun ", "val ", "const val ")
                    .any { s.startsWith(it) }
            }
            .filter { (_, s) -> !s.startsWith("internal") && !s.startsWith("package ") && !s.startsWith("import ") }
        assertEquals("顶层出现非 internal 声明：$publicTop", emptyList<Pair<Int, String>>(), publicTop)
        println("[R6] 无生图/联网依赖；顶层声明全 internal")
    }

    // ── F1 没有 refresh 时死锁重现（证明 refresh 那条路径有牙） ───────────────────
    @Test
    fun `F1 无refresh死锁重现_改卡后普通open永远stale`() {
        val root = workspace()
        PreviewTool.sink = FakeSink()
        open(root)
        bumpCardRevision(root, 9)
        // 模拟「用户怎么点都还是过期」：连开三次普通 open（等价于 1344 唯一可用动作）
        repeat(3) { open(root) }
        assertEquals("F1：没有 refresh，缓存应永远停在旧 rev8", 8, rev())
        // 反证：带上 refresh 立刻解开
        open(root, refresh = true)
        assertEquals("F1 反证：refresh 应解开到 rev9", 9, rev())
        println("[F1] 普通open×3 缓存恒rev8（死锁复现）；refresh 一次→rev9（路径有牙）")
    }

    // ── F2 sink 失败却写 stamp 的变异判据（正例绿/变异红） ────────────────────────
    /** 写缓存必须在 sink 判空与 show 之后（F2 判据本体，正例/变异共用）。 */
    private fun stampOrderOk(s: String): Boolean {
        val sinkAt = s.indexOf("val sink = PreviewTool.sink")
        val showAt = s.indexOf("sink.show(")
        val writeAt = s.indexOf("lastStamps[key] = r.doc.stamp")
        return sinkAt in 0 until showAt && showAt < writeAt
    }

    @Test
    fun `F2 把写缓存挪到sink之前_判据必须红`() {
        // 正例：生产源码里 sink 判空 → show → 写缓存，顺序正确。
        val src = File(repoRoot(), TOOL_REL).readText(Charsets.UTF_8).replace("\r\n", "\n")
        assertTrue("正例须绿：写缓存应在 sink 判空与 show 之后", stampOrderOk(src))
        assertTrue("正例前提：三个锚点都要在源码里出现",
            src.contains("val sink = PreviewTool.sink") &&
                src.contains("sink.show(") &&
                src.contains("lastStamps[key] = r.doc.stamp"))
        // 变异：构造 1344 的错误顺序（写缓存 → sink 判空 → show），判据必须红。
        // 用逐字锚点拼最小反例，不带中文、不碰真实源码，避免变异读数的编码坑。
        val mutated = listOf(
            "lastStamps[key] = r.doc.stamp",
            "val sink = PreviewTool.sink",
            "sink.show(r.rel, html)",
        ).joinToString("\n")
        assertFalse("F2 没咬住「sink 失败却写 stamp」", stampOrderOk(mutated))
        println("[F2] 正例=sink→show→写缓存(绿)；变异=写缓存→sink→show(红)")
    }


    // ── F3 重画只是静态文字的变异判据 ─────────────────────────────────────────────
    @Test
    fun `F3 假链接原样送出_可执行判据必须红`() {
        val root = workspace()
        val stale = staleDoc(root).html
        // 变异：不经过 actionableStaleHtml，直接把纯核假链接页送出
        assertFalse("F3：假链接原样送出不该判定为可执行", ProjectionTool.isActionableStale(stale))
        // 正例：经替换后可判定
        assertTrue(
            "正例须绿",
            ProjectionTool.isActionableStale(ProjectionTool.actionableStaleHtml(stale, WORK, ROLE)),
        )
        println("[F3] 假链接直送→判据红；经可执行化→判据绿")
    }
}
