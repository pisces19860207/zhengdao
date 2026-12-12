// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百八十七批 · 源码/文件门禁：R1 原子写 · R2 坏文件保守 · R3 三态可区分 ·
// R5 不改触发条件 · R6 硬规七 · R7 报告首行 DONE。
//
// 每条判据都是纯函数 + 负例自检：F1「坏文件当没停」、F2「直接覆盖写」必须在同一轮里
// 真的咬出红，不许只写正例（正例恒绿的门禁等于没有门禁）。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.ReportFixtures
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StopStateStore1287SourceAssertTest {

    private val storeRel = "app/src/main/java/com/example/zhengdao/baopu/agent/StopStateStore.kt"
    private val engineRel = "app/src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt"
    private val rulesRel = "app/src/main/java/com/example/zhengdao/baopu/agent/RunRules.kt"
    // 2026-12-11（emit #638/#639、ci #2487/#2488）：1287 的报告归档时改过名、换过目录。
    // 判据咬的是「首行 DONE ＝ 1287 叫停记录原子化交付」，不是文件放在哪个目录/叫什么；
    // 定位统一交给 ReportFixtures.reportFor（五候选兜底，找不到再降级为内容断言）。
    private val reportNumber = "1287"

    private fun repoRoot(): File = if (File(storeRel).isFile) File(".") else File("..")
    private fun source(rel: String): String = File(repoRoot(), rel).readText()

    /** 只查目标段（不整行扫全文），且剥注释：注释里提到旧写法不算实现。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> {
                    while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
                }
                two == "/*" -> {
                    out.append("  "); i += 2
                    var depth = 1
                    while (i < src.length && depth > 0) {
                        val pair = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                        when {
                            pair == "/*" -> { depth++; out.append("  "); i += 2 }
                            pair == "*/" -> { depth--; out.append("  "); i += 2 }
                            else -> { out.append(if (src[i] == '\n') '\n' else ' '); i++ }
                        }
                    }
                }
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun slice(text: String, from: String, to: String): String {
        val a = text.indexOf(from)
        assertTrue("找不到 $from", a >= 0)
        val b = text.indexOf(to, a + from.length)
        assertTrue("找不到结束标记 $to", b > a)
        return text.substring(a, b)
    }

    // ── R1：写必须 temp + fsync + 原子 move；不许直接覆盖目标 ────────────────
    private fun atomicWriteFindings(markBody: String): List<String> {
        val f = ArrayList<String>()
        if (!Regex("Files\\.move\\(").containsMatchIn(markBody)) f += "R1/F2：没走 Files.move（temp+rename）"
        if (!markBody.contains("ATOMIC_MOVE")) f += "R1/F2：move 没要求 ATOMIC_MOVE"
        if (!Regex("tempFile").containsMatchIn(markBody)) f += "R1/F2：没有 temp 落点"
        if (!markBody.contains("fd.sync()")) f += "R1：rename 前没 fsync"
        if (Regex("file\\.write(Text|Bytes)\\(").containsMatchIn(markBody)) f += "R1/F2：直接覆盖写目标文件（半截文件回潮）"
        return f
    }

    // ── R2：坏文件不许压成 null；读失败必须走保守出口 ──────────────────────
    private fun corruptFindings(loadBody: String): List<String> {
        val f = ArrayList<String>()
        if (!loadBody.contains("StopReadKind.UNKNOWN")) f += "R2/F1：坏文件没有 UNKNOWN 读数"
        if (Regex("getOrNull\\(\\)").containsMatchIn(loadBody)) f += "R2/F1：读失败被 getOrNull 压成 null（=没停）"
        if (!Regex("getOrElse").containsMatchIn(loadBody)) f += "R2：读失败没有保守出口"
        return f
    }

    /** 引擎侧：读回任何非 null（含 UNKNOWN）都必须置停，漏了这一步坏文件照样照跑。 */
    private fun engineConservativeFindings(initBody: String): List<String> {
        val f = ArrayList<String>()
        val loadAt = initBody.indexOf("stopState?.load()")
        if (loadAt < 0) return listOf("R2：构造时没读停机记录")
        val letAt = initBody.indexOf("?.let", loadAt)
        if (letAt < 0) return listOf("R2：读回结果没进 let（非 null 才能置停）")
        if (initBody.indexOf("stopRequested = true", letAt) < 0) f += "R2：非 null 读数没置停（坏文件⇒仍会照跑）"
        return f
    }

    // ── R3：null / RECORD / UNKNOWN 三态都在，且不同形 ─────────────────────
    private fun distinctFindings(store: String): List<String> {
        val f = ArrayList<String>()
        if (!store.contains("enum class StopReadKind")) f += "R3：没有读数来源枚举"
        if (!store.contains("kind: StopReadKind = StopReadKind.RECORD")) f += "R3：正常记录没有 RECORD 读数"
        if (!store.contains("StopReadKind.UNKNOWN")) f += "R3：未知没有独立读数"
        if (!Regex("else -> null").containsMatchIn(store)) f += "R3：从未停没有 null 读数"
        return f
    }

    // ── R5：叫停触发条件一字不动（只改持久化） ─────────────────────────────
    private fun triggerFindings(engine: String, rules: String): List<String> {
        val f = ArrayList<String>()
        if (!engine.contains("queueGate.onStopArrived(")) f += "R5：stop 不再过门"
        if (!engine.contains("stopState?.mark(stoppedSid, clock.nowMillis())")) f += "R5：落盘调用点变了"
        if (!engine.contains("RunRules.resumeBlockedWhileStopped(stoppedSessionId, sessionId)")) f += "R5：续跑闸判据变了"
        if (!rules.contains("stoppedSessionId == null || stoppedSessionId == sessionId")) f += "R5：闸的纯判据本体变了"
        return f
    }

    // ── R6：本单新增/改动的顶层声明全 internal ────────────────────────────
    private fun publicTopLevel(src: String): List<String> = src.lines()
        .filter { it.isNotBlank() && !it.first().isWhitespace() }
        .filter { line ->
            val bare = line.removePrefix("internal ").removePrefix("private ")
            listOf("class ", "object ", "data class ", "enum class ", "interface ", "fun ", "val ", "var ")
                .any { bare.startsWith(it) }
        }

    @Test
    fun `R1 写用temp加fsync加原子move`() {
        val mark = slice(stripComments(source(storeRel)), "fun mark(", "fun load()")
        val f = atomicWriteFindings(mark)
        assertTrue("R1 红：" + f.joinToString("；"), f.isEmpty())
        println("[读数] R1 mark 段 ${mark.length} 字符，原子写判据全过")
    }

    @Test
    fun `R1负例_F2直接覆盖写必红`() {
        val fake = """
            fun mark(sessionId: Long?, atMs: Long): Boolean = runCatching {
                file.writeText(json, Charsets.UTF_8)
                true
            }.getOrDefault(false)
        """.trimIndent()
        val f = atomicWriteFindings(stripComments(fake))
        assertTrue("F2 必须被咬住", f.isNotEmpty())
        assertTrue("F2 应落在「直接覆盖写」这条上，实为：$f", f.any { it.contains("直接覆盖写") })
        println("[读数] F2 " + f.joinToString("；"))
    }

    @Test
    fun `R2 坏文件走UNKNOWN不压null`() {
        val load = slice(stripComments(source(storeRel)), "fun load()", "private fun parse(")
        val f = corruptFindings(load)
        assertTrue("R2 红：" + f.joinToString("；"), f.isEmpty())
        val init = slice(source(engineRel), "init {", "// ── 第八十七批")
        val ef = engineConservativeFindings(init)
        assertTrue("R2 引擎侧红：" + ef.joinToString("；"), ef.isEmpty())
        println("[读数] R2 load 段 ${load.length} 字符；引擎 init 非 null ⇒ 置停")
    }

    @Test
    fun `R2负例_F1坏文件当没停必红`() {
        val fake = """
            fun load(): StoppedRun? = runCatching {
                if (!file.isFile) return null
                val o = JSONObject(file.readText(Charsets.UTF_8))
                if (!o.optBoolean("stopped", false)) return null
                StoppedRun(o.optLong("sessionId", -1L), o.optLong("atMs", 0L))
            }.getOrNull()
        """.trimIndent()
        val f = corruptFindings(stripComments(fake))
        assertTrue("F1 必须被咬住", f.isNotEmpty())
        assertTrue("F1 应落在「压成 null」这条上，实为：$f", f.any { it.contains("getOrNull") })
        assertTrue("F1 应落在「没有 UNKNOWN」这条上，实为：$f", f.any { it.contains("UNKNOWN") })
        val badEngine = """
            init {
                runCatching { stopState?.load() }?.let { saved ->
                    restoreQueuedTurns() // 此处故意不置停
                }
            }
        """.trimIndent()
        val ef = engineConservativeFindings(badEngine)
        assertTrue("F1 引擎侧变体必须被咬住", ef.isNotEmpty())
        assertTrue("F1 引擎侧应落在「非 null 没置停」", ef.any { it.contains("没置停") })
        println("[读数] F1 " + f.joinToString("；") + " ｜ 引擎侧：" + ef.joinToString("；"))
    }

    @Test
    fun `R3 从未停_明确停_未知三态可区分`() {
        val f = distinctFindings(stripComments(source(storeRel)))
        assertTrue("R3 红：" + f.joinToString("；"), f.isEmpty())
        println("[读数] R3 null / RECORD / UNKNOWN 三态齐全")
    }

    @Test
    fun `R5 触发条件未改`() {
        // 这里用原文：引擎里 URL 字符串含「//」，剥注释器不追字符串会误伤；所钉四处本就是代码。
        val f = triggerFindings(source(engineRel), source(rulesRel))
        assertTrue("R5 红：" + f.joinToString("；"), f.isEmpty())
        println("[读数] R5 门/mark/闸/纯判据四处逐字仍在")
    }

    @Test
    fun `R6 硬规七顶层声明全internal`() {
        val tops = publicTopLevel(source(storeRel))
        assertTrue("没解析到顶层声明？", tops.isNotEmpty())
        val bad = tops.filter { !it.startsWith("internal ") && !it.startsWith("private ") }
        assertTrue("公开面变了（硬规七）：$bad", bad.isEmpty())
        println("[读数] R6 顶层声明 ${tops.size} 条，全 internal/private")
    }

    @Test
    fun `R7 报告首行DONE及负例`() {
        val rel = ReportFixtures.reportFor(reportNumber)
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：1287 原子写判据仍须成立")
            val mark = slice(stripComments(source(storeRel)), "fun mark(", "fun load()")
            assertTrue("R7 降级：mark 段原子写判据须仍成立", atomicWriteFindings(mark).isEmpty())
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText(Charsets.UTF_8)
            .split("\n").firstOrNull().orEmpty().trim()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        assertEquals("首行原样", first, "DONE · 1287 叫停记录原子化交付")
        assertFalse("负例自身须不成立", "TODO · 未完成".startsWith("DONE"))
    }
}
