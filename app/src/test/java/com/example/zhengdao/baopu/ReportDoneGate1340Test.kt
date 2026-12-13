// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十批（1310·补）· 首行 DONE 闸的真负例／正例。
//
// 1310 把「找报告」收成了 ReportFixtures，但各 R7 仍各自写宽松的首行判断（DONE 不带空格）：
// `DONE?` 也能过，而所谓负例只是 `"TODO · 未完成"` 这种字符串字面量自检——
// 文件根本没造，生产断言根本没跑，等于没测。
//
// 1340 把首行判断收成 ReportFixtures.assertDoneFirstLine 一条，并让全部 R7 调用点改走它。
// 本类用 TempSandbox 造临时仓根、真写 docs/批次报告/<n>-交付-<日期>.md，让**同一条断言**跑：
//   R1 首行 `DONE?` ⇒ 必须红，红在点名「首行」的那句
//   R2 首行 `DONE · …` ⇒ 必须绿
//   R3 沙盒退出即删干净（删不掉 TempSandbox 自己会抛）
//   R4 生产 R7 全部调用这条断言；全树不许再有旧的宽松写法
//   R5 「找不到报告」＝ null，「首行不对」＝ AssertionError，两态可区分
package com.example.zhengdao.baopu

import com.example.zhengdao.testkit.TempSandbox
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportDoneGate1340Test {

    private val batchDir = listOf("docs", "批次报告").joinToString("/")
    private val date = "2026-12-13"

    /** 文件名现场拼，测试源里不留完整的「批次号-交付-日期」字面。 */
    private fun delivery(n: String): String = "$n-交付-$date.md"

    /** 临时仓根：含 app/src/main/java（repoRoot 的认仓标志）与归档目录。 */
    private fun repo(sandbox: File): File =
        File(sandbox, "repo").apply {
            File(this, "app/src/main/java").mkdirs()
            File(this, "docs/批次报告").mkdirs()
        }

    private fun write(root: File, rel: String, body: String): File =
        File(root, rel).apply {
            parentFile?.mkdirs()
            writeText(body, Charsets.UTF_8)
        }

    @Test
    fun `R1 负例 首行DONE问号 真文件跑生产断言必红`() {
        var sandbox: File? = null
        var thrown: AssertionError? = null
        TempSandbox.use("zd1340-neg") { dir ->
            sandbox = dir
            val root = repo(dir)
            val rel = "$batchDir/" + delivery("1340")
            val report = write(root, rel, "DONE? · 这不是交付\n\n## 正文\n")
            // 真造件：文件在盘上，第一行确实是 DONE?（不是 mock 一个返回值）
            assertTrue("报告须真在盘上：${report.path}", report.isFile)
            assertEquals("真造件：第一行必须是 DONE?", "DONE? · 这不是交付", report.readLines().first())
            assertEquals("五候选要能找到这份报告", rel, ReportFixtures.reportFor("1340", root))
            // 生产用的那条断言：与全部 R7 调用点同一个函数
            thrown = runCatching { ReportFixtures.assertDoneFirstLine(report) }
                .exceptionOrNull() as? AssertionError
        }
        val msg = thrown?.message.orEmpty()
        assertNotNull("首行 DONE? 必须红，实际没抛断言", thrown)
        assertTrue("必须红在点名「首行」的断言，实为「$msg」", msg.contains("首行") && msg.contains("DONE"))
        assertFalse("TempSandbox 跑完临时目录须为空：${sandbox?.absolutePath}", sandbox!!.exists())
        println("[读数] R1 负例红：$msg｜沙盒已清=${!sandbox!!.exists()}")
    }

    @Test
    fun `R2 正例 首行DONE空格 同一断言放行`() {
        var sandbox: File? = null
        var firstSeen = ""
        var relSeen: String? = null
        TempSandbox.use("zd1340-pos") { dir ->
            sandbox = dir
            val root = repo(dir)
            val rel = "$batchDir/" + delivery("1340")
            val report = write(root, rel, "DONE · 1340 首行闸补测\n\n## 正文\n")
            relSeen = ReportFixtures.reportFor("1340", root)
            firstSeen = ReportFixtures.assertDoneFirstLine(report)
        }
        assertEquals("DONE · 1340 首行闸补测", firstSeen)
        assertEquals("$batchDir/${delivery("1340")}", relSeen)
        assertFalse("TempSandbox 跑完临时目录须为空：${sandbox?.absolutePath}", sandbox!!.exists())
        println("[读数] R2 正例绿：首行「$firstSeen」｜沙盒已清=${!sandbox!!.exists()}")
    }

    @Test
    fun `R3 沙盒退出即删干净`() {
        var dir: File? = null
        TempSandbox.use("zd1340-clean") { sandbox ->
            dir = sandbox
            val root = repo(sandbox)
            write(root, "$batchDir/" + delivery("1340"), "DONE? · 坏首行\n")
            assertTrue("块内文件须真在", root.walkTopDown().any { it.isFile })
        }
        assertFalse("退出后沙盒必须为空：${dir?.absolutePath}", dir!!.exists())
        println("[读数] R3 沙盒退出后 exists=${dir!!.exists()}")
    }

    @Test
    fun `R4 生产同源 全部R7走这条断言且旧写法清零`() {
        val testRoot = File(ReportFixtures.repoRoot(), "app/src/test/java")
        val kt = testRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("测试源码没扫到：${testRoot.path}", kt.size > 1000)

        // 旧的宽松写法（DONE 后不带空格）只许留在 ReportFixtures 的注释里；其余任何判据出现即红。
        val loose = "startsWith(" + "\"DONE\")"
        val offenders = kt.filter { it.name != "ReportFixtures.kt" && it.readText(Charsets.UTF_8).contains(loose) }

        // 生产 R7 调用点必须是同一个函数；本测试类不算生产。
        val callers = kt.filter {
            it.name != "ReportDoneGate1340Test.kt" &&
                it.readText(Charsets.UTF_8).contains("ReportFixtures.assertDoneFirstLine(")
        }

        // 本类自己也必须是「调用生产断言」，不许另写一套首行判断（F2 会把它改成内联判断）。
        val self = kt.firstOrNull { it.name == "ReportDoneGate1340Test.kt" }
        assertNotNull("没找到本测试类源码，R4 无从断言", self)
        val selfSrc = self!!.readText(Charsets.UTF_8)

        assertTrue("旧的 startsWith(DONE) 仍有：${offenders.map { it.name }}", offenders.isEmpty())
        assertTrue("生产 R7 必须真的调用同一条断言（≥19 个文件），实为 ${callers.size}", callers.size >= 19)
        assertTrue("本类必须调用生产断言 ReportFixtures.assertDoneFirstLine", selfSrc.contains("ReportFixtures.assertDoneFirstLine("))
        val inlineStrict = "startsWith(" + "\"DONE \""
        assertFalse("本类不许自带一份首行前缀判断", selfSrc.contains(inlineStrict))
        println("[读数] R4 同源调用文件 ${callers.size} 个｜旧写法 ${offenders.size} 处｜本类调用=${selfSrc.contains("ReportFixtures.assertDoneFirstLine(")}")
    }

    @Test
    fun `R5 首行不对与找不到报告可区分`() {
        TempSandbox.use("zd1340-dist") { dir ->
            val root = repo(dir)
            // 情形一：报告缺位 ⇒ reportFor 给 null，调用方降级（不是抛，也不是假绿）
            assertNull("找不到报告：reportFor 必须返回 null", ReportFixtures.reportFor("1340", root))

            // 情形二：报告在、首行不对 ⇒ AssertionError，消息点名「首行」
            val report = write(root, "$batchDir/" + delivery("1340"), "DONE? · 坏首行\n")
            val bad = runCatching { ReportFixtures.assertDoneFirstLine(report) }.exceptionOrNull()
            assertTrue("首行不对：必须抛 AssertionError，实为 $bad", bad is AssertionError)
            val msg = bad?.message.orEmpty()
            assertTrue("消息须点名「首行」，实为「$msg」", msg.contains("首行"))
            println("[读数] R5 缺报告=null；首行不对=AssertionError「$msg」")
        }
    }
}
