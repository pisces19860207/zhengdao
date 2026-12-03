// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零八批判据测试（1094 独占创建的遗留代价）：
//   R1 claim 带 owner（pid ＋ 进程启动时刻 ＋ 主机名）
//   R2 过期判定有依据且可配（owner 已退出 / pid 复用 / 无 owner 且 mtime 超阈值）
//   R3 gc 幂等且只删确认过期
//   R4 不误删活 claim（活进程哪怕 mtime 很旧也必须保留）
//   R5 concurrent 有提示且不自动删
//   V1 活 claim 被删 / V2 残留永远拦住 / V3 无提示 —— 三条必须各自红。
// 判据一律「跑出来的结果」；源码门禁带负例自检，杜绝恒真。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.testkit.TempSandboxPool
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NovelClaimGcTest {

    @After
    fun zdCleanSandboxes() = TempSandboxPool.clean()

    private fun tmp(): File = TempSandboxPool.create("novel-1108")

    private fun project(root: File, title: String = "测试书"): File {
        val dir = File(File(root, NOVEL_ROOT_DIR), title)
        File(dir, NOVEL_BODY_DIR).mkdirs()
        File(dir, NOVEL_META_FILE).writeText("""{"format":"zhengdao-novel/1","title":"$title"}""")
        return dir
    }

    /** 七字段章纲（与 1076/1094 夹具同形，门禁过）。 */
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

    private fun claim(root: File, no: Int = 1, mirror: Boolean = false): File {
        val body = if (mirror) {
            NovelPaths.mirrorFile(root, "测试书", NovelPaths.Asset.BODY, no)
        } else {
            NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, no)
        }
        val f = NovelPaths.claimFile(body)
        f.parentFile?.mkdirs()
        return f
    }

    private fun putOwner(f: File, owner: NovelPaths.ClaimOwner) {
        assertTrue("夹具：占位必须独占创建", f.createNewFile())
        assertTrue("夹具：owner 写盘成功", NovelPaths.writeClaimOwner(f, owner))
    }

    /** 不存在的 pid（同主机）＝崩溃残留；启动时刻任意非零值。 */
    private fun deadOwner(): NovelPaths.ClaimOwner =
        NovelPaths.ClaimOwner(Int.MAX_VALUE.toLong(), 1_700_000_000_000L, NovelPaths.currentClaimOwner().host)

    private fun gc(root: File, vararg pairs: Pair<String, Any>, nowMs: Long? = null): ToolOutcome {
        val args = JSONObject()
        pairs.forEach { (k, v) -> args.put(k, v) }
        return if (nowMs == null) {
            NovelChapterWriteTool.gc(root, args)
        } else {
            NovelChapterWriteTool.gc(root, args, nowMs)
        }
    }

    private fun write(root: File, no: Int = 1): ToolOutcome =
        NovelChapterWriteTool.write(root, JSONObject().put("no", no).put("body", "正文"))

    private fun reproject(root: File, no: Int = 1): ToolOutcome =
        NovelChapterReprojectTool.reproject(root, JSONObject().put("no", no))

    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")

    // ── R1：owner 三件套 ──────────────────────────────────────────────────

    @Test
    fun `R1_claim带owner三件套_写入两路都落owner`() {
        val root = tmp()
        project(root)
        val owner = NovelPaths.currentClaimOwner()
        assertTrue("pid 必须有：$owner", owner.pid > 0)
        assertTrue("进程启动时刻必须有：$owner", owner.startedAtMs > 0)
        assertTrue("主机名必须有：$owner", owner.host.isNotBlank())

        val f = claim(root)
        putOwner(f, owner)
        val read = NovelPaths.readClaimOwner(f)
        assertNotNull("owner 必须读得回来", read)
        assertEquals(owner.pid, read!!.pid)
        assertEquals(owner.startedAtMs, read.startedAtMs)
        assertEquals(owner.host, read.host)
        assertEquals("同主机当前进程判活", NovelPaths.OwnerState.ALIVE, NovelPaths.claimOwnerState(read))

        // 源码门禁：两个持锁入口抢到占位后都必须写 owner；带负例自检（撤掉就红）。
        val writeSrc = stripComments(File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterWriteTool.kt").readText())
        val reprojSrc = stripComments(File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterReprojectTool.kt").readText())
        assertTrue("写入口必须给 claim 写 owner", writesOwner(writeSrc))
        assertTrue("补投影也必须给 claim 写 owner", writesOwner(reprojSrc))
        // 负例自检：判定函数必须真能抓到「没写 owner」，而不是恒真。
        assertFalse("负例：没有 owner 写入必须红", writesOwner("val claimed = claim.createNewFile()"))
        assertTrue("负例：有 owner 写入必须绿", writesOwner("runCatching { NovelPaths.writeClaimOwner(claim) }"))
    }

    // ── R2：过期判定与可配阈值 ────────────────────────────────────────────

    @Test
    fun `R2_owner进程已退出判过期_pid复用也判过期`() {
        val root = tmp()
        project(root)
        val now = 1_800_000_000_000L

        val crashed = claim(root, no = 1)
        putOwner(crashed, deadOwner())
        crashed.setLastModified(now - 1L) // 刚崩，mtime 很新：判据靠 owner 死，不靠时间
        assertTrue("owner 已退出 ⇒ 过期（哪怕刚写）", NovelPaths.claimExpired(crashed, 600_000L, now))

        val reused = claim(root, no = 2)
        val current = NovelPaths.currentClaimOwner()
        putOwner(reused, current.copy(startedAtMs = current.startedAtMs + 60_000L))
        assertTrue("同 pid 但启动时刻不符（pid 被复用）⇒ 原 owner 已退出", NovelPaths.claimExpired(reused, 600_000L, now))

        assertEquals("阈值显式可配", 1_234L, NovelPaths.claimGcMaxAgeMs(1_234L))
        assertEquals("默认阈值 10 分钟", 600_000L, NovelPaths.DEFAULT_CLAIM_GC_MAX_AGE_MS)
    }

    @Test
    fun `R2_无owner时按可配mtime阈值_活着owner不受阈值影响`() {
        val root = tmp()
        project(root)
        val now = 1_800_000_000_000L

        val unknown = claim(root, no = 1)
        assertTrue("夹具：旧版空占位", unknown.createNewFile())
        assertTrue("夹具：5 秒前", unknown.setLastModified(now - 5_000L))
        assertTrue("阈值 1 秒 ⇒ 过期", NovelPaths.claimExpired(unknown, 1_000L, now))
        assertFalse("阈值 60 秒 ⇒ 不过期", NovelPaths.claimExpired(unknown, 60_000L, now))

        val live = claim(root, no = 2)
        putOwner(live, NovelPaths.currentClaimOwner())
        assertTrue("夹具：活进程占位也很旧", live.setLastModified(now - 86_400_000L))
        assertFalse("活 owner 不受 mtime 阈值影响", NovelPaths.claimExpired(live, 1_000L, now))
        assertFalse("文件不存在不算过期", NovelPaths.claimExpired(claim(root, no = 3), 1_000L, now))
    }

    // ── R3：gc 幂等 ───────────────────────────────────────────────────────

    @Test
    fun `R3_gc幂等_只删确认过期_正文一个字节不碰`() {
        val root = tmp()
        project(root)
        val now = 1_800_000_000_000L

        val dead = claim(root, no = 1)
        putOwner(dead, deadOwner())
        val live = claim(root, no = 2)
        putOwner(live, NovelPaths.currentClaimOwner())
        live.setLastModified(now - 86_400_000L)
        val unknownFresh = claim(root, no = 3)
        assertTrue(unknownFresh.createNewFile())
        unknownFresh.setLastModified(now - 1_000L)

        val body = NovelPaths.sourceFile(root, "测试书", NovelPaths.Asset.BODY, 1)
        body.parentFile?.mkdirs()
        body.writeText("正文不许动")

        val first = gc(root, "max_age_ms" to 60_000L, nowMs = now)
        assertTrue("gc 必须成功：$first", first is ToolOutcome.Ok)
        assertTrue("第一次只清 1 把：${(first as ToolOutcome.Ok).text}", (first as ToolOutcome.Ok).text.contains("清理 1 把"))
        assertFalse("崩溃残留必须被清掉", dead.exists())
        assertTrue("活 claim 必须保留", live.exists())
        assertTrue("时间未到的旧式占位必须保留", unknownFresh.exists())
        assertEquals("正文不许被顺手删", "正文不许动", body.readText())

        val second = gc(root, "max_age_ms" to 60_000L, nowMs = now)
        assertTrue("第二次也必须成功：$second", second is ToolOutcome.Ok)
        assertTrue("幂等：第二次零改动：${(second as ToolOutcome.Ok).text}", (second as ToolOutcome.Ok).text.contains("清理 0 把"))
        assertTrue("幂等：活 claim 还在", live.exists())
    }

    @Test
    fun `R3_gc按book与章号收窄_别名章号不误伤`() {
        val root = tmp()
        project(root)
        val now = 1_800_000_000_000L
        putOwner(claim(root, no = 1), deadOwner())
        putOwner(claim(root, no = 2), deadOwner())

        val one = gc(root, "book" to "测试书", "no" to 1, "max_age_ms" to 60_000L, nowMs = now)
        assertTrue("单章清理成功：$one", one is ToolOutcome.Ok)
        assertTrue("只扫 1 把：${(one as ToolOutcome.Ok).text}", one.text.contains("扫描 1 把"))
        assertFalse("第 1 章已清", claim(root, no = 1).exists())
        assertTrue("第 2 章不许被顺手清", claim(root, no = 2).exists())

        val invalid = gc(root, "max_age_ms" to 0L)
        assertTrue("阈值 0 必须拒：$invalid", invalid is ToolOutcome.Rejected)
    }

    // ── R4：不误删活 claim ────────────────────────────────────────────────

    @Test
    fun `R4_活进程claim必须保留_并守镜像侧`() {
        val root = tmp()
        project(root)
        val now = 1_800_000_000_000L
        val live = claim(root, no = 7, mirror = true)
        putOwner(live, NovelPaths.currentClaimOwner())
        live.setLastModified(now - 86_400_000L)

        val r = gc(root, "max_age_ms" to 1_000L, nowMs = now)
        assertTrue(r is ToolOutcome.Ok)
        assertTrue("镜像侧活 claim 也必须保留：${(r as ToolOutcome.Ok).text}", live.exists())
        assertNotEquals("活 claim 不许被算进清理数", 1, regexCleaned(r.text))
    }

    /** 回执里「清理 N 把」的 N（避免整句 contains 被别的数字顶替）。 */
    private fun regexCleaned(text: String): Int =
        Regex("清理 (\\d+) 把").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: -1

    // ── R5：concurrent 提示，且不自动删 ───────────────────────────────────

    @Test
    fun `R5_concurrent提示可用gc清理_但绝不自动删`() {
        val root = tmp()
        project(root)
        outline(root, chapterNo = 1)

        val residue = claim(root, no = 1)
        putOwner(residue, deadOwner()) // 模拟崩溃残留：owner 已退出
        val w = write(root, 1)
        assertTrue("残留会让写入 concurrent：$w", w is ToolOutcome.Rejected)
        val reason = (w as ToolOutcome.Rejected).reason
        assertTrue("前缀仍是 concurrent（1094 语义不变）：$reason", reason.startsWith("concurrent:"))
        assertTrue("必须提示可能残留：$reason", reason.contains("可能残留"))
        assertTrue("必须点名清理入口：$reason", reason.contains("novel_claim_gc"))
        assertTrue("必须声明不自动删：$reason", reason.contains("不自动删"))
        assertTrue("不自动删：写完占位还在", residue.exists())

        val rp = reproject(root, 1)
        assertTrue("补投影也撞同一残留：$rp", rp is ToolOutcome.Rejected)
        assertTrue("补投影也要给提示：${(rp as ToolOutcome.Rejected).reason}", (rp as ToolOutcome.Rejected).reason.contains("可能残留"))
        assertTrue("补投影也不自动删", residue.exists())

        // 显式 gc 之后才清得掉 —— 提示不是空话。
        val cleaned = gc(root, "max_age_ms" to 60_000L)
        assertTrue(cleaned is ToolOutcome.Ok)
        assertFalse("显式调用 gc 后才删", residue.exists())
    }

    @Test
    fun `源码门禁_写入与补投影路径绝不自动调gc`() {
        val writeSrc = stripComments(File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterWriteTool.kt").readText())
        val start = writeSrc.indexOf("fun write(root: File, args: JSONObject): ToolOutcome {")
        val end = writeSrc.indexOf("fun claimGcSpec(")
        assertTrue("夹具：写入段必须有头有尾", start >= 0 && end > start)
        val writeBody = writeSrc.substring(start, end)
        assertFalse("写入路径不许自动调 gc / 判过期", autoGc(writeBody))

        val reprojSrc = stripComments(File("src/main/java/com/example/zhengdao/baopu/agent/tools/NovelChapterReprojectTool.kt").readText())
        assertFalse("补投影路径不许自动调 gc", autoGc(reprojSrc))

        // 负例自检：判定函数真能抓到两种自动删形态（换个源码就会红）。
        assertTrue("负例：写入路径调 gc 必须被测出来", autoGc("gc(root, args)"))
        assertTrue("负例：写入路径自己判过期必须被测出来", autoGc("NovelPaths.claimExpired(claim, maxAge, now)"))
        assertFalse("负例：仅提示不自动删不算违规", autoGc("return Rejected(msg + NovelPaths.CLAIM_GC_HINT)"))
    }

    private fun writesOwner(code: String): Boolean = code.contains("writeClaimOwner(claim)")

    private fun autoGc(code: String): Boolean = code.contains("gc(root") || code.contains("claimExpired(")
}
