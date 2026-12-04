// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零四批 · 接线守卫（R1/R5/R6）：把「会话结束点真的调了收口」钉在**函数体**上，
// 不整文件扫字面量（整文件扫会把注释里的讨论句也算成接线，属假绿）。
// 剥注释后再按花括号取函数体；V1 删任一调用点 ⇒ 本类必红。
package com.example.zhengdao.baopu.authz

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionGrantRevokeWiringTest {

    private fun repoFile(rel: String): File =
        File(rel).let { if (it.isFile) it else File("app/$rel") }

    private fun code(rel: String): String = repoFile(rel).readText()
        .replace("\r\n", "\n")
        .replace(Regex("(?s)/\\*.*?\\*/"), "")
        .replace(Regex("(?m)^[ \\t]*//.*$"), "")

    /** 按花括号取一个函数体（只查目标段，不整文件扫）。 */
    private fun body(src: String, marker: String): String {
        val at = src.indexOf(marker)
        assertTrue("找不到函数：$marker", at >= 0)
        val open = src.indexOf('{', at + marker.length - 1)
        assertTrue("函数没有左括号：$marker", open >= 0)
        var depth = 0
        for (i in open until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(open, i + 1)
                }
            }
        }
        throw AssertionError("函数括号没闭合：$marker")
    }

    private val controller: String by lazy {
        code("src/main/java/com/example/zhengdao/ui/baopu/BaopuChatController.kt")
    }

    @Test
    fun `R1 五个会话结束点都接了收口_实参是当前会话或目标会话`() {
        assertEquals(
            "新会话：封卷后先收旧会话",
            1,
            Regex("revokeSessionGrants\\(sessionId\\)")
                .findAll(body(controller, "fun newSession()")).count(),
        )
        assertEquals(
            "切会话：切走之前收旧会话（busy/同会话两条早退不算）",
            1,
            Regex("revokeSessionGrants\\(sessionId\\)")
                .findAll(body(controller, "fun openSession(sid: Long)")).count(),
        )
        assertEquals(
            "删当前会话回空态：收旧会话",
            1,
            Regex("revokeSessionGrants\\(sessionId\\)")
                .findAll(body(controller, "private fun clearSessionView()")).count(),
        )
        assertEquals(
            "软删：收的是被删那个 sid（哪怕不是当前会话）",
            1,
            Regex("revokeSessionGrants\\(sid\\)")
                .findAll(body(controller, "fun deleteSession(sid: Long)")).count(),
        )
        assertEquals(
            "彻底删除：同样收被删那个 sid",
            1,
            Regex("revokeSessionGrants\\(sid\\)")
                .findAll(body(controller, "fun purgeSession(sid: Long)")).count(),
        )
    }

    @Test
    fun `R1b 收口只走既有全撤口_没有第二套清法`() {
        val helper = body(controller, "private fun revokeSessionGrants(sid: Long?)")
        assertTrue("走 171/467/1007/1081 的全撤口", helper.contains("SessionGrantRevoke.revoke("))
        assertTrue("撤销函数就是 ConfirmFlow 那一条", helper.contains("revokeGrants = { s, k -> engine.revokeGrants(s, k) }"))
        assertTrue("落的是既有 208 根目录", helper.contains("root = decisionLedgerRoot()"))
        assertFalse("不许在控制器里自己清账本", helper.contains("ConfirmGrants."))
        assertFalse("不许在控制器里自己清租约", helper.contains("LeaseStore."))
    }

    @Test
    fun `R5 run收尾仍只调endRun_没有夹带会话收口`() {
        val engine = code("src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt")
        val settle = body(engine, "private fun settle(sessionId: Long")
        assertTrue("977 #2 的调用点还在", settle.contains("confirmFlow.endRun(sessionId)"))
        assertFalse("settle 不许收会话级授权（157/977 同口径）", settle.contains("SessionGrantRevoke"))
        assertFalse("settle 不许调会话收口", settle.contains("revokeSessionGrants"))

        val flow = code("src/main/java/com/example/zhengdao/baopu/agent/ConfirmFlow.kt")
        // endRun 是表达式体（没有花括号），只能按整行取；按 body() 取会误吞下一个函数。
        val endRunLine = flow.lineSequence().first {
            it.trim().startsWith("fun endRun(sessionId: Long)")
        }
        assertTrue("endRun 的转发一字未改", endRunLine.contains("ConfirmGrants.endRun(sessionId)"))
        val grants = code("src/main/java/com/example/zhengdao/baopu/ConfirmScope.kt")
        val endRun = body(grants, "fun endRun(sessionId: Long)")
        assertTrue("run 级仍认 THIS_RUN", endRun.contains("ConfirmScope.THIS_RUN"))
        assertTrue("run 级仍认 THIS_SKILL", endRun.contains("ConfirmScope.THIS_SKILL"))
        assertFalse("run 级不许顺手把 THIS_SESSION 也清了", endRun.contains("ConfirmScope.THIS_SESSION"))
    }

    @Test
    fun `R6 新加的两种类型都是internal_公开面零变化`() {
        val src = code("src/main/java/com/example/zhengdao/baopu/authz/LiveGrantRevoke.kt")
        assertTrue("结论类型不进公开面", src.contains("internal sealed interface SessionRevokeOutcome {"))
        assertTrue("收口对象不进公开面", src.contains("internal object SessionGrantRevoke {"))
    }

    @Test
    fun `R4 五个结束点的共同封装处理Failed_记账且出声`() {
        val helper = body(controller, "private fun revokeSessionGrants(sid: Long?)")
        assertTrue("Failed 必须被识别，不许当没发生", helper.contains("SessionRevokeOutcome.Failed"))
        assertTrue("失败要在界面上说出来", helper.contains("decisionNote = BaopuNote("))
        assertTrue("失败要进日志", helper.contains("RunLog.log("))

        val src = code("src/main/java/com/example/zhengdao/baopu/authz/LiveGrantRevoke.kt")
        assertTrue("失败也要落 208", src.contains("accountFailure("))
        assertFalse("不许再把异常吞成 0", src.contains("getOrDefault(0)"))
        assertTrue("三态齐", src.contains("NothingToRevoke"))
    }
}
