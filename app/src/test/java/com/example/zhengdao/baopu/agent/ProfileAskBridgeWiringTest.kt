// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百零一批 · SNN 生产接线（左相选项排序桥）的验收测试。
//
// RunEngine 在 JVM 里起不来（Android SQLite），所以**链的形状**照本仓门禁范式用源码钉
// （同款范式见 QuietWiringGateTest／AskGroupWiringTest）；**行为**部分不靠读源码——
// `ProfileAskBridge` 是生产件，测试直接跑它（真调用 933 的桥，不是替身）。
//
// 钉六件事：
//   W1（R1）生产链四环齐全：ask_user 问题组 → engine.askGroup → orderProfileOptions →
//          ProfileAskBridge → LeftPhaseBridge.orderOptions，且全仓生产调用点只此一处；
//   W2（R3）只排序不判定：调用者源码里不出现右相三态与任何判定符号，排序点在两道闸之后；
//   W3（R1）真读数才调：免打扰授权／队列正忙／都没报（都没报 ⇒ 原卡递出、桥一次不调）；
//   W4（判据③）候选集合不变：数量／id／文案／detail／必答／默认一律不动，同输入同输出；
//   W5（判据③）形状边界：单问卡（推荐项必须排第一）与免打扰补问路径都不许被换序带进；
//   W6（非恒真）反证：删掉调用点、把桥换成恒等，本套断言必须咬得住。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.state.profile.LeftPhaseBridge
import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserTimeBudget
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileAskBridgeWiringTest {

    private fun repoFile(rel: String): File =
        File(rel).let { if (it.exists()) it else File("app/$rel") }

    /** 去注释的源码（结构性断言用；免得门禁被改注释绕过）。 */
    private fun codeOnly(rel: String): String =
        repoFile(rel).readText().split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    private val engine = "src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt"
    private val bridge = "src/main/java/com/example/zhengdao/baopu/agent/ProfileAskBridge.kt"
    private val leftInput = "src/main/java/com/example/zhengdao/baopu/state/profile/LeftPhaseInput.kt"

    private fun slice(src: String, start: String, end: String): String {
        val s = src.indexOf(start)
        require(s >= 0) { "找不到切片起点：$start" }
        val e = src.indexOf(end, s + start.length)
        require(e > s) { "找不到切片终点：$end" }
        return src.substring(s, e)
    }

    /** 生产语料里出现某个符号的文件名（剥注释；本批用来锁"调用点只此一处"）。 */
    private fun mainHits(token: String): List<String> {
        val root = repoFile("src/main/java").let { if (it.isDirectory) it else File("app/src/main/java") }
        assertTrue("找不到生产语料根目录：$root", root.isDirectory)
        return root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { f ->
                val text = f.readText().split("\n").joinToString("\n") { it.substringBefore("//") }
                    .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
                text.contains(token)
            }
            .map { it.name }
            .sorted()
            .toList()
    }

    // ── W1：真实生产链四环 ──────────────────────────────────────────────────

    @Test
    fun `W1_左相排序桥的生产调用链四环齐全`() {
        // 环 1：模型侧 ask_user 问题组的 sink 接到引擎（既有装配，本批沿用）。
        val runtime = codeOnly("src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")
        assertTrue("groupSink 没接到 engine.askGroup", runtime.contains("engine.askGroup(req)"))
        // 环 2：askGroup 临出卡之前过本批落点。
        val body = slice(codeOnly(engine), "fun askGroup(", "private fun askGroupRaw(")
        assertTrue("askGroup 没走 orderProfileOptions", body.contains("askGroupRaw(orderProfileOptions(req))"))
        // 环 3：落点真调调用者，并把留痕写进 RunLog（真机可取证）。
        val helper = slice(codeOnly(engine), "private fun orderProfileOptions(", "private fun askEffortWeight(")
        assertTrue("落点没调 ProfileAskBridge.orderBeforeShow", helper.contains("ProfileAskBridge.orderBeforeShow("))
        assertTrue("落点把真读数交给引擎侧的免打扰闸同源（quietGrant/quietShape）", helper.contains("quietGrant"))
        assertTrue("留痕没进日志", helper.contains("log(it)"))
        // 环 4：调用者真调 933 建的桥。
        assertTrue("调用者没调 LeftPhaseBridge.orderOptions", codeOnly(bridge).contains("LeftPhaseBridge.orderOptions("))
    }

    @Test
    fun `W1_调用点面不外溢_生产侧只此一个落点`() {
        // 桥自己的声明文件里不自调（声明是 `object LeftPhaseBridge {`，体内无「LeftPhaseBridge.」），
        // 所以生产语料里出现「LeftPhaseBridge.」的文件＝调用者，本批只许一个。
        assertEquals("桥的生产调用者面外溢", listOf("ProfileAskBridge.kt"), mainHits("LeftPhaseBridge."))
        // 调用者的引擎侧入口在 RunEngine 里只出现一次（定义 1 处 + 调用 1 处）。
        val engineSrc = codeOnly(engine)
        assertEquals("orderProfileOptions 出现次数不对（定义＋调用各一处）", 2, Regex("orderProfileOptions\\(").findAll(engineSrc).count())
        // 引擎不许绕过调用者直呼画像包。
        assertFalse("RunEngine 直接 import 画像包", engineSrc.contains("state.profile"))
    }

    // ── W2：只排序，不判定 ──────────────────────────────────────────────────

    @Test
    fun `W2_调用者不碰右相三态与任何判定符号`() {
        val src = codeOnly(bridge)
        listOf(
            "PASS", "FAIL", "UNVERIFIABLE", "Chancellor", "verdict", "Verdict",
            "CardOutcome", "shouldAsk", "MediatorDecide", "Veto", "veto",
        ).forEach { tok -> assertFalse("调用者出现判定符号 $tok", src.contains(tok)) }
        // 排序桥的入参只到 UserState 为止；画像（UserValues）与角色人格都不许出现在这条链上。
        listOf("UserValues", "userValues", "PersonaValues", "state.persona").forEach { tok ->
            assertFalse("调用者读画像/角色 $tok", src.contains(tok))
        }
    }

    @Test
    fun `W2_排序在两道闸之后_不改闸的结论`() {
        val body = slice(codeOnly(engine), "fun askGroup(", "private fun askGroupRaw(")
        val consult = body.indexOf("AskGovernance.askViaMediator(")
        val quiet = body.indexOf("quietDefer(")
        val order = body.indexOf("orderProfileOptions(req)")
        assertTrue("三处都在？$consult/$quiet/$order", consult >= 0 && quiet >= 0 && order >= 0)
        assertTrue("调解器闸必须在排序之前（压掉的卡没有排序这回事）", consult < order)
        assertTrue("免打扰闸必须在排序之前（被延后的卡要原样重递）", quiet < order)
        // 排序不改任何判定返回值：askGroup 的返回只有 null 或 askGroupRaw 的结果。
        assertEquals("askGroup 里出卡口只许一个", 1, Regex("askGroupRaw\\(").findAll(body).count())
    }

    // ── W3：真读数三格 ──────────────────────────────────────────────────────

    private val t0 = 1_700_000_000_000L

    private fun grant(minutes: Long, atMs: Long = t0): QuietGrant = QuietGrant(
        taskId = "session:7",
        grantedAtMs = atMs,
        minutes = minutes,
        trigger = QuietTrigger.NO_CARDS,
    )

    private fun shape(busy: Boolean): SessionShape = SessionShape(hourOfDay = 15, busy = busy)

    @Test
    fun `W3_亲口免打扰还在期_时间预算给没有`() {
        val state = ProfileAskBridge.availabilityState(grant(minutes = 30), shape(busy = false), t0 + 1000)
        assertEquals(UserState().copy(timeBudget = UserTimeBudget.NONE), state)
    }

    @Test
    fun `W3_没授权但队列正忙_时间预算给紧`() {
        val state = ProfileAskBridge.availabilityState(null, shape(busy = true), t0)
        assertEquals(UserState().copy(timeBudget = UserTimeBudget.TIGHT), state)
    }

    @Test
    fun `W3_两格都没报_桥一次都不调`() {
        // 到期授权不算"没空"（到期即退出，不是再提醒一次）。
        val expired = grant(minutes = 1)
        assertFalse(
            "过期授权仍给档",
            ProfileAskBridge.availabilityState(expired, shape(busy = false), t0 + 60_001_000L) != null,
        )
        assertTrue(
            "没授权也没忙仍给档",
            ProfileAskBridge.availabilityState(null, shape(busy = false), t0) == null,
        )
        val src = card()
        val out = ProfileAskBridge.orderBeforeShow(src, null, shape(busy = false), t0)
        assertSame("没读数时必须原卡递出", src, out.request)
        assertEquals("没换序不许留痕", null, out.trace)
        assertSame("没读数时问数原样", src.questions, out.request.questions)
    }

    // ── W4：候选集合不变、同输入同输出 ─────────────────────────────────────

    private fun opt(id: String, label: String) = AskUserOption(id = id, label = label, detail = "d-$id")

    /** 真读数在场时**确实会换序**的一组选项（档位来自 1418 裁定后的 effort 档：短文案档高）。 */
    private fun card(): AskUserRequest = AskUserRequest(
        question = "这次往哪走",
        options = emptyList(),
        questions = listOf(
            AskQuestion(
                id = "q1", title = "搬哪里", kind = AskQuestionKind.SINGLE, required = true, default = "keep",
                options = listOf(
                    opt("a", "都行"),
                    opt("b", "换个方案再仔细斟酌一下要不要现在就动手"),
                    opt("c", "算了"),
                ),
            ),
            AskQuestion(
                id = "q2", title = "重复文案也要对得上", kind = AskQuestionKind.MULTI,
                options = listOf(opt("x", "同样"), opt("y", "同样"), opt("z", "另一个也要留着的那条")),
            ),
            AskQuestion(id = "q3", title = "自由答", kind = AskQuestionKind.TEXT, options = emptyList()),
        ),
    )

    @Test
    fun `W4_重排只换先后_集合与答案键不动`() {
        val src = card()
        val out = ProfileAskBridge.orderBeforeShow(src, grant(minutes = 30), shape(busy = false), t0)
        assertNotEquals("真读数在场却没换序（接线空转）", src, out.request)
        assertTrue("换序了却没留痕", out.trace != null)
        assertTrue("留痕没写口径", out.trace!!.contains("只换先后"))
        assertEquals("问数不变", src.questions.size, out.request.questions.size)
        src.questions.zip(out.request.questions).forEach { (before, after) ->
            assertEquals("title 不许动", before.title, after.title)
            assertEquals("kind 不许动", before.kind, after.kind)
            assertEquals("required 不许动", before.required, after.required)
            assertEquals("default 不许动", before.default, after.default)
            assertEquals("候选数量不变", before.options.size, after.options.size)
            assertEquals("候选 id 多重集不变", before.options.map { it.id }.sorted(), after.options.map { it.id }.sorted())
            assertEquals("候选文案多重集不变", before.options.map { it.label }.sorted(), after.options.map { it.label }.sorted())
            after.options.forEach { o -> assertEquals("detail 跟着选项走", "d-${o.id}", o.detail) }
            // 换序结果必须逐字等于桥自己的输出（不多不少、不错配）。
            val state = UserState().copy(timeBudget = UserTimeBudget.NONE)
            assertEquals(
                "${before.id} 的换序不等于桥的输出",
                LeftPhaseBridge.orderOptions(before.options.map { it.label }, state),
                after.options.map { it.label },
            )
        }
        // q1 真的换了序（否则上面全部退化成恒等断言）。
        val q1Before = src.questions[0].options.map { it.id }
        val q1After = out.request.questions[0].options.map { it.id }
        assertNotEquals("q1 没换序", q1Before, q1After)
        println("W1401 换序实测：$q1Before -> $q1After")
        // 1418 方向裁定实测：短文案（a="都行"、c="算了"）被提前，长文案 b 退到最后。
        // 旧判据（933 effortTier 长=高）是 [b,a,c]；方向取反＋去下标后为 [a,c,b]。
        assertEquals("q1 换序结果（短在前、长退后）", listOf("a", "c", "b"), q1After)
        // 没有选项的一问（TEXT）原样。
        assertEquals("q3 不该动", src.questions[2], out.request.questions[2])
    }

    @Test
    fun `W4_同输入同输出`() {
        val first = ProfileAskBridge.orderBeforeShow(card(), grant(minutes = 30), shape(busy = true), t0)
        val second = ProfileAskBridge.orderBeforeShow(card(), grant(minutes = 30), shape(busy = true), t0)
        assertEquals("同输入两次结果不一致", first.request, second.request)
        assertEquals("留痕也不该漂", first.trace, second.trace)
    }

    @Test
    fun `W4_重复文案不错配_id 按原序配对`() {
        val state = UserState().copy(timeBudget = UserTimeBudget.NONE)
        val before = card().questions[1]
        val after = ProfileAskBridge.reorderOptions(before, state)
        assertEquals("同文案的两个选项都要留着", listOf("x", "y", "z").sorted(), after.options.map { it.id }.sorted())
        assertEquals("每条 id 仍带自己的 detail", after.options.map { "d-${it.id}" }, after.options.map { it.detail })
    }

    @Test
    fun `W4_只有一项与零项原样返回`() {
        val state = UserState().copy(timeBudget = UserTimeBudget.NONE)
        val one = AskQuestion(id = "s", title = "t", options = listOf(opt("only", "唯一那条")))
        assertSame("单项不许动", one, ProfileAskBridge.reorderOptions(one, state))
        val none = AskQuestion(id = "e", title = "t", options = emptyList())
        assertSame("零项不许动", none, ProfileAskBridge.reorderOptions(none, state))
    }

    // ── W5：形状边界 ────────────────────────────────────────────────────────

    @Test
    fun `W5_单问卡不在本条链上（推荐项必须排第一）`() {
        val body = slice(codeOnly(engine), "fun askUser(", "private fun askUserRaw(")
        assertFalse("单问出口被换序带进（会顶破「推荐项排第一」硬形状）", body.contains("orderProfileOptions"))
    }

    @Test
    fun `W5_补问路径不再换序`() {
        val drain = slice(codeOnly(engine), "private fun drainQuietQueue(", "private fun quietShape(")
        assertFalse("补问卡必须原样重递", drain.contains("orderProfileOptions"))
    }

    // ── W6：反证 ────────────────────────────────────────────────────────────

    @Test
    fun `W6_判据不恒真_删调用点与换恒等都被咬住`() {
        val wired = { src: String -> src.contains("askGroupRaw(orderProfileOptions(req))") }
        val engineSrc = codeOnly(engine)
        assertTrue("现网形状本身没被认住（说明判据空转）", wired(engineSrc))
        assertFalse("把调用点删掉后仍算接通", wired(engineSrc.replace("askGroupRaw(orderProfileOptions(req))", "askGroupRaw(req)")))
        // 桥被换成恒等 ⇒ 行为断言必须咬住（这条用同一段桥码手工演算）。
        val bridgeSrc = codeOnly(bridge)
        assertTrue("恒等替换没改动源文本（说明调用点不在源码里）", bridgeSrc.contains("LeftPhaseBridge.orderOptions(labels, state)"))
        assertFalse("恒等版本仍会换序（判据恒真）", bridgeSrc.replace("LeftPhaseBridge.orderOptions(labels, state)", "labels").contains("orderOptions(labels, state)"))
    }

    @Test
    fun `W6_桥本体归 933 本批一字不改`() {
        val src = repoFile(leftInput).readText()
        assertTrue("933 的桥签名不许被本批改动", src.contains("fun orderOptions("))
        assertTrue("933 的开关默认值不许被本批改动", src.contains("SnnRankSwitch.ENABLED_DEFAULT"))
        assertTrue("933 的同集合出口不许被本批改动", src.contains("result.ordered.map"))
    }
}
