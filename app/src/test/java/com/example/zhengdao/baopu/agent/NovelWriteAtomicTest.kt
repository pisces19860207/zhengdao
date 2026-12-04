// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零九十四批判据测试：
//   R1 独占创建（OS 当裁判，抢不到 ⇒ Rejected(concurrent)，不许「先查 exists 再写」）
//   R2 临时名唯一（时间戳＋随机＋pid，两路 tmp 互不截断）
//   R3 补投影幂等（缺章自愈／已一致零改动）＋单向（真源→镜像，真源缺章不许反向写）
//   V1 保留「先查 exists 再写」／V2 临时名固定／V3 双向同步 —— 三条都必须红。
// 判据一律「跑出来的结果」；源码门禁带负例自检，杜绝恒真。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.testkit.TempSandboxPool
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class NovelWriteAtomicTest {

    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun tmp(): File = TempSandboxPool.create("novel-1094")

    private fun project(root: File, title: String = "测试书"): File {
        val dir = File(File(root, NOVEL_ROOT_DIR), title)
        File(dir, NOVEL_BODY_DIR).mkdirs()
        File(dir, NOVEL_META_FILE).writeText("""{"format":"zhengdao-novel/1","title":"$title"}""")
        return dir
    }

    /** 七字段章纲（与 1076 夹具同形，门禁过）。 */
    private fun outline(root: File, chapterNo: Int = 1) {
        val fields = listOf(
            "地点" to "roomId: room-0217",
            "在场" to "charId: char-0931-01",
            "道具" to "objectId: obj-1012-004",
            "时间锚" to "eventId: ev-1012-118",
            "目标" to "让二人进入旧屋并发现缺口",
            "冲突" to "门闩从里面卡住",
            "结果" to "门被撬开，物件留在原地",
        )
        val text = buildString {
            append("# 章纲 ").append(NovelPaths.chapterName(chapterNo)).append('\n')
            for ((k, v) in fields) {
                append("## ").append(k).append('\n').append(v).append('\n')
            }
        }
        val f = NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.CHAPTER_OUTLINE, chapterNo)
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    private fun write(root: File, no: Int, body: String, book: String = ""): ToolOutcome =
        NovelChapterWriteTool.write(root, JSONObject().put("no", no).put("body", body).put("book", book))

    private fun reproject(root: File, no: Int, book: String = ""): ToolOutcome =
        NovelChapterReprojectTool.reproject(root, JSONObject().put("no", no).put("book", book))

    private fun bodyFile(root: File, no: Int = 1, mirror: Boolean = false): File =
        if (mirror) NovelPaths.mirrorFile(root, "测试书", NovelPaths.Asset.BODY, no)
        else NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, no)

    private fun claimFile(root: File, no: Int = 1): File = NovelPaths.claimFile(bodyFile(root, no))

    private fun fixedTmp(target: File): File = File(target.parentFile, target.name + ".novel-tmp")

    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")

    private fun slice(code: String, from: String, to: String): String {
        val i = code.indexOf(from)
        if (i < 0) return ""
        val j = code.indexOf(to, i)
        return if (j < 0) code.substring(i) else code.substring(i, j)
    }

    // ── R1：独占创建 ──────────────────────────────────────────────────────

    @Test
    fun `并发两写同章_只有一路写成_另一路concurrent`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)
        val start = CountDownLatch(1)
        val done = CountDownLatch(2)
        val outs = listOf(AtomicReference<ToolOutcome>(), AtomicReference<ToolOutcome>())
        val bodies = listOf("甲".repeat(30_000), "乙".repeat(30_000))
        val threads = bodies.indices.map { i ->
            Thread {
                try {
                    start.await()
                    outs[i].set(write(root, 1, bodies[i]))
                } catch (t: Throwable) {
                    outs[i].set(ToolOutcome.Failed("thread crashed: $t"))
                } finally {
                    done.countDown()
                }
            }.apply { start() }
        }
        start.countDown()
        assertTrue("两路都要在 20s 内收口", done.await(20, TimeUnit.SECONDS))
        threads.forEach { it.join(1_000) }
        val values = outs.map { it.get() }
        assertEquals("恰好一路写成：$values", 1, values.count { it is ToolOutcome.Ok })
        val rejected = values.filterIsInstance<ToolOutcome.Rejected>()
        assertEquals("另一路必须是 concurrent（不是 exists/失败）：$values", 1, rejected.size)
        assertTrue("话术前缀 concurrent：${rejected.first().reason}", rejected.first().reason.startsWith("concurrent:"))
        val winner = values.indexOfFirst { it is ToolOutcome.Ok }
        assertEquals("赢家正文必须完整，不许互相覆盖", bodies[winner], bodyFile(root).readText())
        assertEquals("镜像必须等于赢家", bodies[winner], bodyFile(root, mirror = true).readText())
    }

    @Test
    fun `占位已被占_直接concurrent_一个字节都不碰`() {
        val root = tmp()
        project(root)
        outline(root)
        val claim = claimFile(root)
        claim.parentFile?.mkdirs()
        assertTrue("夹具：先占住这一章", claim.createNewFile())
        val r = write(root, 1, "正文")
        assertTrue("抢不到必须拒：$r", r is ToolOutcome.Rejected)
        assertTrue("必须是 concurrent：${(r as ToolOutcome.Rejected).reason}", r.reason.startsWith("concurrent:"))
        assertFalse("真源不许落盘", bodyFile(root).exists())
        assertFalse("镜像不许落盘", bodyFile(root, mirror = true).exists())
    }

    @Test
    fun `写成后占位释放_不同章互不挡`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)
        outline(root, chapterNo = 2)
        assertNotEquals("占位按章分，不是全局一把", claimFile(root, 1).name, claimFile(root, 2).name)
        assertTrue(write(root, 1, "第一章") is ToolOutcome.Ok)
        assertTrue(write(root, 2, "第二章") is ToolOutcome.Ok)
        assertFalse("占位必须释放", claimFile(root, 1).exists())
        assertFalse("占位必须释放", claimFile(root, 2).exists())
        assertEquals("第一章", bodyFile(root, 1).readText())
        assertEquals("第二章", bodyFile(root, 2).readText())
    }

    // ── R2：临时名唯一 ────────────────────────────────────────────────────

    @Test
    fun `临时名带时间戳随机与pid_两次不撞`() {
        val root = tmp()
        project(root)
        val target = bodyFile(root, 1)
        val a = NovelPaths.uniqueTmp(target)
        val b = NovelPaths.uniqueTmp(target)
        assertNotEquals("固定名会撞：${a.name}", a.name, b.name)
        // 真机 pid 来自 android.os.Process.myPid()（Android 没有 java.lang.ProcessHandle，
        // R8 release 会报 Missing class —— build #2471/#2472）。JVM 单测开了
        // unitTests.isReturnDefaultValues ⇒ myPid() 返回 0；断言仍核对「用的就是这只 pid」。
        val expectedPid = runCatching { android.os.Process.myPid() }.getOrDefault(0).toString()
        assertTrue("要带 pid（JVM 里 myPid=0）：${a.name}", a.name.endsWith("-$expectedPid.tmp"))
        assertTrue(
            "要带单调时间戳和随机段：${a.name}",
            Regex("""^\.001\.md\.novel-tmp-\d+-[0-9a-f]{12}-\d+\.tmp$""").matches(a.name),
        )
        assertTrue("隐藏＋.tmp 双保险，不冒充章节", a.name.startsWith(".") && a.name.endsWith(".tmp"))
        // 负例自检：判定函数必须真的区分「固定名」与「三件套」，否则上面的断言是恒真。
        assertEquals("固定名两次相同（负例）", fixedTmp(target).name, fixedTmp(target).name)
        assertNotEquals("判定函数要能抓固定名", fixedTmp(target).name, a.name)
    }

    @Test
    fun `两路临时名不同_同目录写互不截断`() {
        val root = tmp()
        project(root)
        val target = bodyFile(root, 1)
        target.parentFile?.mkdirs()
        val a = NovelPaths.uniqueTmp(target)
        val b = NovelPaths.uniqueTmp(target)
        val textA = "甲".repeat(1_000)
        val textB = "乙".repeat(1_000)
        a.writeText(textA)
        b.writeText(textB)
        val tmpCount = a.parentFile.listFiles()?.count { it.name.contains(".novel-tmp") } ?: 0
        assertEquals("两件 tmp 必须并存", 2, tmpCount)
        assertEquals("第一路不许被截断", textA, a.readText())
        assertEquals("第二路不许被截断", textB, b.readText())
    }

    @Test
    fun `投影实现必须用唯一临时名_源码门禁`() {
        val src = File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelPaths.kt")
        assertTrue("找不到 NovelPaths.kt", src.exists())
        val body = slice(stripComments(src.readText()), "fun project(", "fun writeBlocked(")
        assertTrue("投影必须调 uniqueTmp", body.contains("uniqueTmp("))
        assertFalse("固定 tmp 名不许再出现", body.contains("\".novel-tmp\""))
        assertFalse("负例自检：固定名判定为假", fixedUsesUnique("val tmp = File(p, n + \".novel-tmp\")"))
        assertTrue("负例自检：唯一名判定为真", fixedUsesUnique("val tmp = uniqueTmp(mirror)"))
    }

    private fun fixedUsesUnique(code: String): Boolean = code.contains("uniqueTmp(")

    // ── R3：补投影幂等 + 单向 ─────────────────────────────────────────────

    @Test
    fun `写完镜像被删_补投影自愈且可重复`() {
        val root = tmp()
        project(root)
        outline(root)
        assertTrue(write(root, 1, "正文") is ToolOutcome.Ok)
        assertTrue("夹具：删掉镜像模拟投影失败", bodyFile(root, mirror = true).delete())
        val first = reproject(root, 1)
        assertTrue("缺章要能补：$first", first is ToolOutcome.Ok)
        assertTrue("回执前缀：${(first as ToolOutcome.Ok).text}", first.text.startsWith(NovelChapterReprojectTool.REPAIR_PREFIX))
        assertTrue("要说补了什么：${first.text}", first.text.contains("补投影 1 项"))
        assertEquals("镜像已自愈", "正文", bodyFile(root, mirror = true).readText())
        val second = reproject(root, 1)
        assertTrue("重复调用仍 Ok：$second", second is ToolOutcome.Ok)
        assertTrue("幂等要说零改动：${(second as ToolOutcome.Ok).text}", second.text.contains("零改动"))
        assertEquals("内容不被重写", "正文", bodyFile(root, mirror = true).readText())
    }

    @Test
    fun `镜像落后_只按真源覆盖_真源不动`() {
        val root = tmp()
        project(root)
        outline(root)
        assertTrue(write(root, 1, "真源正文") is ToolOutcome.Ok)
        bodyFile(root, mirror = true).writeText("镜像旧文")
        val r = reproject(root, 1)
        assertTrue(r is ToolOutcome.Ok)
        assertEquals("镜像按真源覆盖", "真源正文", bodyFile(root, mirror = true).readText())
        assertEquals("真源一个字节不动", "真源正文", bodyFile(root).readText())
    }

    @Test
    fun `真源缺章_拒且不反向回填`() {
        val root = tmp()
        project(root)
        val mirror = bodyFile(root, mirror = true)
        mirror.parentFile?.mkdirs()
        mirror.writeText("镜像独有")
        val r = reproject(root, 1)
        assertTrue("真源缺章必须拒：$r", r is ToolOutcome.Rejected)
        val reason = (r as ToolOutcome.Rejected).reason
        assertTrue("要说缺真源：$reason", reason.contains("缺真源"))
        assertTrue("要说不反向：$reason", reason.contains("绝不反向"))
        assertFalse("不许拿镜像造真源", bodyFile(root).exists())
        assertEquals("镜像也不动", "镜像独有", mirror.readText())
    }

    @Test
    fun `补投影只动指定章_别章一个字节不碰`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)
        outline(root, chapterNo = 2)
        assertTrue(write(root, 1, "一章") is ToolOutcome.Ok)
        assertTrue(write(root, 2, "二章") is ToolOutcome.Ok)
        bodyFile(root, 2, mirror = true).writeText("别章脏文")
        val r = reproject(root, 1)
        assertTrue(r is ToolOutcome.Ok)
        assertEquals("指定章镜像正确", "一章", bodyFile(root, 1, mirror = true).readText())
        assertEquals("别章镜像不许被顺手同步", "别章脏文", bodyFile(root, 2, mirror = true).readText())
        assertEquals("别章真源不许动", "二章", bodyFile(root, 2).readText())
    }

    @Test
    fun `补投影抢不到占位也concurrent`() {
        val root = tmp()
        project(root)
        outline(root)
        assertTrue(write(root, 1, "正文") is ToolOutcome.Ok)
        val claim = claimFile(root)
        assertTrue("夹具：占住这一章", claim.createNewFile())
        val r = reproject(root, 1)
        assertTrue("补投影与写入口共用同一把占位：$r", r is ToolOutcome.Rejected)
        assertTrue((r as ToolOutcome.Rejected).reason.startsWith("concurrent:"))
    }

    @Test
    fun `补投影章号越界_拒`() {
        val root = tmp()
        project(root)
        val r = reproject(root, 0)
        assertTrue("三位章号才成立：$r", r is ToolOutcome.Rejected)
    }

    @Test
    fun `补投影源码里不许有反向写_源码门禁`() {
        val src = File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterReprojectTool.kt")
        assertTrue("找不到补投影源文件", src.exists())
        val code = stripComments(src.readText())
        assertFalse("不许把镜像写回真源：$code", writesBackToSource(code))
        // 负例自检：判定函数必须真能抓到双向同步的四种写法。
        assertTrue("负例：mirror→source copyTo", writesBackToSource("mirror.copyTo(source, overwrite = true)"))
        assertTrue("负例：反向 project", writesBackToSource("NovelPaths.project(mirror, source)"))
        assertTrue("负例：写真源", writesBackToSource("source.writeText(body)"))
        assertFalse("负例：单向投影不算反向", writesBackToSource("NovelPaths.project(source, mirror)"))
    }

    private fun writesBackToSource(code: String): Boolean = listOf(
        "mirror.copyTo(", "mirror.writeText(", "mirror.writeBytes(", "mirror.appendText(",
        "source.writeText(", "source.writeBytes(", "source.appendText(", "copyTo(source",
        "project(mirror, source",
    ).any { code.contains(it) }
}
