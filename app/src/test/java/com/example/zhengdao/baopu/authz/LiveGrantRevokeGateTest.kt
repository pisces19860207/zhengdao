// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八十一批门禁：**「撤销授权」这颗钮是真的**（缺陷 1078 §五 G-8 的复发闸）。
//
// 这个缺陷的形状是「判据有、界面缺一颗钮」——`revokeGrants` 全仓只有定义处，记录页的
// `undoable` 只有位没有动作。JVM 里跑不起这个界面（Compose＋Context＋引擎），所以钉的
// 是**接线本身**：从 UI 那颗钮一路追到撤销链、再到停止闸与账行，任何一环断了就红。
//
// 五条（每条都取目标段，不整文件扫——整行扫会把注释与同名旧代码算进去）：
//   G1 记录页那一栏真的摆出来了，钮的回调是 `controller.onRevokeLiveGrant(row.id)`
//   G2 控制器那条路真的调了 `LiveGrantRevoke.revoke`，撤销链传的是 `engine.revokeGrants`
//   G3 停口里真的调了 `stop()`（V2「下次启动不跑」在这一条上必红）
//   G4 引擎那个出口真的转发到 `confirmFlow.revokeGrants`（撤销链本体一字未改）
//   G5 账行落的是「人撤」——`actor` 来自调用方且缺省是 `USER`，那段里不许出现 `AUTO`
//
// 负例自检：`code()` 剥掉整行注释后再判——只写一句注释不算接线（[negativeSelfCheck]）。
package com.example.zhengdao.baopu.authz

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveGrantRevokeGateTest {

    private val src = File("src/main/java/com/example/zhengdao")

    private fun text(rel: String): String {
        val f = File(src, rel)
        assertTrue("文件不见了：${f.absolutePath}（门禁按它找接线点）", f.isFile)
        return f.readText(Charsets.UTF_8)
    }

    /** 剥掉**整行**注释（行首是 `//`、`*`、`/*`、`*/` 的行）——代码行里的 `https://` 不受影响。 */
    private fun code(body: String): String = body.lineSequence()
        .filterNot { line ->
            val t = line.trimStart()
            t.startsWith("//") || t.startsWith("*") || t.startsWith("/*") || t.startsWith("*/")
        }
        .joinToString("\n")

    /** 取 [start] 之后、[end] 之前的正文；两个锚都必须找得到（锚点改名＝门禁失效，直接红）。 */
    private fun region(body: String, start: String, end: String): String {
        val a = body.indexOf(start)
        assertTrue("锚点不见了（门禁失效）：$start", a >= 0)
        val b = body.indexOf(end, a + start.length)
        assertTrue("收尾锚点不见了（门禁失效）：$end", b > a)
        return body.substring(a, b)
    }

    private val screen = "ui/baopu/DecisionCenterScreen.kt"
    private val controller = "ui/baopu/BaopuChatController.kt"
    private val engine = "baopu/agent/RunEngine.kt"
    private val flow = "baopu/agent/ConfirmFlow.kt"
    private val wire = "baopu/authz/LiveGrantRevoke.kt"

    @Test
    fun negativeSelfCheck_剥注释之后注释不算接线() {
        val fake = "// controller.onRevokeLiveGrant(row.id)\nval x = 1"
        assertFalse("只写一句注释就被当成接线（这条自检红了说明门禁是假的）", code(fake).contains("onRevokeLiveGrant("))
    }

    @Test
    fun G1_记录页真的摆了授权栏_钮的回调真的到控制器() {
        val raw = text(screen)
        val section = code(region(raw, "item(key = \"live-grants\")", "// 记录与审计都空时"))
        assertTrue("授权栏没摆出来", section.contains("LiveGrantSection("))
        assertTrue("栏里没有撤按钮的回调", section.contains("onRevoke = {"))
        assertTrue("栏的数据没从控制器取", section.contains("controller.liveGrantRows()"))

        // 确认框的本体（1081 起抽成独立 composable，detekt 墙）；它与调用点分开钉：
        // 本体负责"长得像高危"，调用点负责"按下去到控制器"。
        val dialog = code(region(raw, "private fun RevokeGrantConfirmDialog(", "private fun LiveGrantSection("))
        assertTrue("确认框不是高危样式（标题没用 error 色）", dialog.contains("color = MaterialTheme.colorScheme.error"))
        assertTrue("确认钮没接回调（onConfirm）", dialog.contains("onClick = onConfirm"))

        val call = code(region(raw, "confirmRevoke?.let { row ->", "// 回滚二次确认"))
        assertTrue("二次确认那颗钮没接控制器", call.contains("controller.onRevokeLiveGrant(row.id)"))
    }

    @Test
    fun G2_控制器真的调撤销链_且传的是引擎那一口() {
        val fn = code(region(text(controller), "fun onRevokeLiveGrant(", "// ── 第二百零八批"))
        assertTrue("控制器没调撤销实现", fn.contains("LiveGrantRevoke.revoke("))
        assertTrue("撤销链不是 engine.revokeGrants（V1 靶心）", fn.contains("engine.revokeGrants(s, k)"))
        assertTrue("撤销没有落账落点", fn.contains("root = decisionLedgerRoot()"))
    }

    @Test
    fun G3_停口里真的调了停止闸_不是只写个旗() {
        val fn = code(region(text(controller), "fun onRevokeLiveGrant(", "// ── 第二百零八批"))
        val port = fn.indexOf("RunStopPort {")
        assertTrue("没接停口", port >= 0)
        val window = fn.substring(port, minOf(fn.length, port + 400))
        assertTrue("停口里没有真调 stop()（V2 靶心：只保证下次启动不跑）", window.contains("stop()"))
        assertTrue("停口没把「有活在跑」这个事实交回去", window.contains("wasBusy"))
    }

    @Test
    fun G4_引擎出口转发到撤销链_链本体一字未改() {
        val engineBody = text(engine)
        val at = engineBody.indexOf("fun revokeGrants(")
        assertTrue("引擎没有撤销出口", at >= 0)
        val window = code(engineBody.substring(at, minOf(engineBody.length, at + 300)))
        assertTrue("出口没转发到 ConfirmFlow", window.contains("confirmFlow.revokeGrants("))

        val chain = code(region(text(flow), "fun revokeGrants(", "fun activeGrants("))
        assertTrue("撤销链本体被改了（本批边界：不改 1007/1047）", chain.contains("ConfirmGrants.revoke(sessionId, key)"))
        assertTrue("全撤时连租约一起撤的口径被改了", chain.contains("LeaseStore.revoke(sessionId, null"))
    }

    @Test
    fun G5_账行落的是人撤_不许写成系统() {
        val raw = text(wire)
        val fn = code(region(raw, "fun revoke(", "private fun account("))
        assertTrue("缺省 actor 不是 USER", fn.contains("actor: DecisionActor = DecisionActor.USER"))
        val acc = code(region(raw, "private fun account(", "return row != null"))
        assertTrue("账行没把 actor 写进去", acc.contains("actor = actor"))
        assertFalse("账行把撤销写成了系统动作（V3 靶心）", acc.contains("DecisionActor.AUTO"))
    }
}
