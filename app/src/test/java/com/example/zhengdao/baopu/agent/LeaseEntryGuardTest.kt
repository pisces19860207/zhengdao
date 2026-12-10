// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第四百六十七批 · **入口净增 0** 的源级门禁（这类判据只能靠"谁碰了租约"这张账单钉住）：
//   · 生产代码里提到租约的文件**必须**就是登记在册的那些（558 登记后共 12 个：
//     6 新 ＋ 6 改），一个也不许多——扩面必须回来改名册，不许静默长；
//   · 设置页/偏好/提示词/工具目录里**一个提都不许有**（不加设置项、不加工具、不进前缀）；
//   · 建议层不许持 Store（自进化只能出建议，不能自己授租约）。
//
// 1277（T66）：名册**不再写在本测试里**（否则改测试＝改判据）。唯一名册是
//   tools/lease-entry-roster.json，本测试只读它；旁附理由 tools/lease-entry-roster.WHY.md。
//   往名册加文件名却不在 WHY 写理由 ⇒ 红（理由要与名册同 diff 出现）。
package com.example.zhengdao.baopu.agent

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaseEntryGuardTest {

    private val mainJava = File("src/main/java")
    private val rosterFile = File("..", "tools/lease-entry-roster.json")
    private val whyFile = File("..", "tools/lease-entry-roster.WHY.md")

    /** 1277：名册在测试之外——只读 tools/lease-entry-roster.json，测试里不再有内联 allowed。 */
    private fun roster(): Set<String> {
        assertTrue("名册文件不存在：${rosterFile.absolutePath}", rosterFile.isFile)
        return parseRoster(rosterFile.readText(Charsets.UTF_8))
    }

    /** 文本 → 名册集合（纯解析：真闸喂文件内容，闸自检喂注入内容）。 */
    private fun parseRoster(text: String): Set<String> {
        val json = JSONObject(text)
        assertTrue("名册缺 entries 数组", json.has("entries"))
        val arr = json.getJSONArray("entries")
        val out = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val v = arr.getString(i)
            assertTrue("名册第 $i 条不是非空路径：$v", v.isNotBlank())
            assertTrue("名册路径须相对 src/main/java 且斜杠归一：$v",
                !v.startsWith("/") && !v.contains("\\") && !v.startsWith("src/"))
            assertTrue("名册条目重复：$v", out.add(v))
        }
        assertTrue("名册不许为空", out.isNotEmpty())
        return out
    }

    /** 旁附 WHY 表：只认 `| 文件路径 | 理由 |` 这类数据行。 */
    private fun whyReasons(): Map<String, String> {
        assertTrue("WHY 文件不存在：${whyFile.absolutePath}", whyFile.isFile)
        return parseWhy(whyFile.readText(Charsets.UTF_8))
    }

    /** 文本 → 理由表（纯解析，同上）。 */
    private fun parseWhy(text: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (!line.startsWith("|")) continue
            val cells = line.trim('|').split('|').map { it.trim() }
            if (cells.size < 2) continue
            val path = cells[0]
            if (!path.contains("/") || !path.endsWith(".kt")) continue
            val reason = cells[1]
            assertTrue("WHY 里 $path 的理由为空——加文件名必须写理由", reason.isNotBlank())
            assertTrue("WHY 里 $path 的理由太短，不算理由：$reason", reason.length >= 8)
            assertTrue("WHY 里 $path 重复登记", !out.containsKey(path))
            out[path] = reason
        }
        return out
    }

    /** 名册有、理由没有 ⇒ 该被咬住的那些（1277 R3：改判据必须写理由）。 */
    private fun withoutReason(entries: Set<String>, reasons: Map<String, String>): Set<String> =
        entries - reasons.keys

    /** 理由有、名册已经没有 ⇒ 过期理由（删条目也要留痕，不许留过期行冒充登记）。 */
    private fun staleReasons(entries: Set<String>, reasons: Map<String, String>): Set<String> =
        reasons.keys - entries

    /** 只认本批的**标识符**：仓里"租约"一词另有旧含义（派工单的文件租约），不能按中文扫。 */
    private val marker = Regex(
        // 558 加 Readings：读数口是新词族，不进 marker 就抓不住谁在读租约
        "Lease(Store|Rules|Gate|Ledger|Offer|Advice|Limits|Scope|Grant|Verdict|Facts|Kinds|Readings)|leaseOffer",
    )

    private fun rel(f: File): String = f.relativeTo(mainJava).invariantSeparatorsPath

    private fun mentioned(): Set<String> =
        mainJava.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { f -> marker.containsMatchIn(f.readText(Charsets.UTF_8)) }
            .map(::rel)
            .toSet()

    @Test
    fun `入口净增0_碰租约的文件只有登记在册的那些`() {
        val actual = mentioned()
        assertEquals(
            "多一个文件就是多一个入口（或不许碰的地方碰了）；名册在 tools/lease-entry-roster.json，改名册须在 WHY 写理由",
            roster(), actual)
    }

    @Test
    fun `名册每条都有理由_没写理由就红`() {
        val entries = roster()
        val reasons = whyReasons()
        val noWhy = withoutReason(entries, reasons)
        assertTrue("往名册加文件名却没写理由 ⇒ 红：$noWhy", noWhy.isEmpty())
        val stale = staleReasons(entries, reasons)
        assertTrue("WHY 里有过期条目（名册里已没有）：$stale", stale.isEmpty())
    }

    /**
     * 1277 夹具（闸自检）：**往名册加一个文件名却不写理由 ⇒ 必须被咬住**。
     * 注入的是文本，不动真文件；正例（补上理由）同时验一遍不冤杀。
     */
    @Test
    fun `闸自检_名册加了文件却没写理由必被咬住`() {
        val ghost = "com/example/zhengdao/baopu/authz/LeaseGhost.kt"
        val entries = roster() + ghost
        val reasons = whyReasons()
        assertEquals("注入未写理由的文件名，必须正好咬住它一个",
            setOf(ghost), withoutReason(entries, reasons))
        assertTrue("补上理由后不该再咬：",
            withoutReason(entries, reasons + (ghost to "1277：自检注入的假理由，够长")).isEmpty())
    }

    /** 1277 夹具（闸自检反向）：名册删了条目、WHY 留着过期行 ⇒ 必须被咬住。 */
    @Test
    fun `闸自检_WHY留了过期行必被咬住`() {
        val entries = roster()
        val victim = entries.first()
        val reasons = whyReasons()
        assertEquals("删掉名册条目后，WHY 那行必须成为过期行",
            setOf(victim), staleReasons(entries - victim, reasons))
        assertTrue("WHY 同步删掉后不该再咬",
            staleReasons(entries - victim, reasons - victim).isEmpty())
    }

    @Test
    fun `设置页与偏好里一个提都不许有`() {
        val offenders = mentioned().filter {
            it.contains("Settings", ignoreCase = true) ||
                it.contains("Prefs", ignoreCase = true) ||
                it.contains("Preferences", ignoreCase = true)
        }
        assertTrue("租约不许有设置项：$offenders", offenders.isEmpty())
    }

    @Test
    fun `C层零引用_提示词与上下文组装里没有租约`() {
        val offenders = mentioned().filter {
            it.contains("Preset", ignoreCase = true) ||
                it.contains("ContextAssembler", ignoreCase = true) ||
                it.contains("HistoryCodec", ignoreCase = true) ||
                it.contains("SystemPrompt", ignoreCase = true)
        }
        assertTrue("租约不进前缀：$offenders", offenders.isEmpty())
    }

    @Test
    fun `工具目录里没有租约工具`() {
        val hits = BaopuToolCatalog.ENTRIES.filter { it.name.contains("lease", ignoreCase = true) }
        assertTrue("不许新增工具：$hits", hits.isEmpty())
    }

    @Test
    fun `建议层不持 Store_不调 grant`() {
        val src = File(mainJava, "com/example/zhengdao/baopu/authz/LeaseAdvice.kt").readText(Charsets.UTF_8)
        val body = src.substringAfter("internal object LeaseAdviceRules")
        assertTrue("LeaseAdvice 不许引用 LeaseStore", !body.contains("LeaseStore"))
        assertTrue("LeaseAdvice 不许调 grant", !body.contains(".grant("))
    }

    @Test
    fun `卡面文案中英各一条_不许只加一半`() {
        val zh = File("src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        val en = File("src/main/res/values-en/strings.xml").readText(Charsets.UTF_8)
        assertTrue(zh.contains("name=\"baopu_confirm_lease_line\""))
        assertTrue(en.contains("name=\"baopu_confirm_lease_line\""))
    }
}
