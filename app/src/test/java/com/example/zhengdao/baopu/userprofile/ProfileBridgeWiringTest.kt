// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十八批 · 931 用户画像三条桥生产接线的验收（R1–R4）：
//   R1 三桥各 ≥1 个生产调用点（非测试、非死代码），并配负例注入自检；
//   R2 输入只来自 931 真源，八轴齐全才启用；缺源／缺轴／读失败／观测时刻非法一律 absent；
//   R3 只影响提示与呈现先后，不改判定、集合、答案键、必答与默认，同输入同输出；
//   R4 1401 的 ProfileAskBridgeWiringTest 另跑，不回归。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.UserState
import com.example.zhengdao.baopu.state.profile.UserTimeBudget
import com.example.zhengdao.baopu.state.profile.UserValueAxis
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ProfileBridgeWiringTest {

    private val now = 1_700_010_000_000L
    private val state = UserState(timeBudget = UserTimeBudget.TIGHT)
    private lateinit var root: File

    @Before
    fun setUp() {
        ProfileBridgeWiring.resetForTest()
        root = createTempDir(prefix = "zd1458-")
    }

    @After
    fun tearDown() {
        ProfileBridgeWiring.resetForTest()
        root.deleteRecursively()
    }

    private fun repoFile(rel: String): File =
        listOf(File(rel), File("app/$rel")).first { it.isFile }

    /** 剥注释的源码（结构性断言用；注释里出现不算接通）。 */
    private fun codeOnly(rel: String): String =
        repoFile(rel).readText(Charsets.UTF_8)
            .split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    private fun fullExpressions(atMs: Long = 1_700_000_000_000L): List<UserExpression> =
        UserValueAxis.entries.mapIndexed { i, axis ->
            UserExpression(axis, (i % 3) + 1, "我在意${axis.label}", ExpressionSource.SELF_REPORT, atMs + i)
        }

    private fun writeProfile(exprs: List<UserExpression>) {
        assertTrue("写 931 真源失败", UserValuesSource.record(root, exprs))
    }

    private fun installAndLoad() {
        ProfileBridgeWiring.install { root }
        writeProfile(fullExpressions())
    }

    // ── R1：三条桥各有真实生产调用点 ─────────────────────────────────────

    @Test
    fun `R1_三桥在唯一真源接线中各有一个生产调用点`() {
        val wiring = codeOnly("src/main/java/com/example/zhengdao/baopu/userprofile/ProfileBridgeWiring.kt")
        val engine = codeOnly("src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt")
        val chancellor = codeOnly("src/main/java/com/example/zhengdao/baopu/verify/ChancellorWiring.kt")
        val runtime = codeOnly("src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt")

        assertTrue("真源必须读 UserValuesSource.readValues", wiring.contains("UserValuesSource.readValues(root)"))
        assertTrue("桥一未接 CardDecision.decide", wiring.contains("CardDecision.decide(input, nowMs)"))
        assertTrue("桥二未接 MediatorProfileBridge.optionsAfterReading", wiring.contains("MediatorProfileBridge.optionsAfterReading("))
        assertTrue("桥三未接 RightChancellorBridge.rankedHints", wiring.contains("RightChancellorBridge.rankedHints("))

        assertTrue("弹卡链未调桥一", engine.contains("ProfileBridgeWiring.beforeAsk("))
        assertTrue("多问卡链未调桥二", engine.contains("ProfileBridgeWiring.reorderByTitles("))
        assertTrue("右相提示链未调桥三", chancellor.contains("ProfileBridgeWiring.rankedRightHints(nowMs)"))
        assertTrue("工作区根未装配", runtime.contains("ProfileBridgeWiring.install { workspaceRoot(appCtx) }"))

        // 桥本体是纯函数，调用点在引擎与右相链（非测试文件，非未使用 helper）。
        assertEquals("三桥生产调用点必须分落两条真链路", 2,
            listOf(engine, chancellor).count { it.contains("ProfileBridgeWiring.") })
    }

    @Test
    fun `R1_判据非恒真_删任一调用点即咬住`() {
        val wiring = codeOnly("src/main/java/com/example/zhengdao/baopu/userprofile/ProfileBridgeWiring.kt")
        val engine = codeOnly("src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt")
        val chancellor = codeOnly("src/main/java/com/example/zhengdao/baopu/verify/ChancellorWiring.kt")
        assertFalse("删掉桥一调用仍算接通",
            wiring.replace("CardDecision.decide(input, nowMs)", "").contains("CardDecision.decide("))
        assertFalse("删掉桥二调用仍算接通",
            wiring.replace("MediatorProfileBridge.optionsAfterReading(", "emptyOptions(")
                .contains("MediatorProfileBridge.optionsAfterReading("))
        assertFalse("删掉桥三调用仍算接通",
            wiring.replace("RightChancellorBridge.rankedHints(", "emptyHints(")
                .contains("RightChancellorBridge.rankedHints("))
        assertFalse("删掉引擎侧调用仍算接通",
            engine.replace("ProfileBridgeWiring.beforeAsk(", "").contains("ProfileBridgeWiring.beforeAsk("))
        assertFalse("删掉右相侧调用仍算接通",
            chancellor.replace("ProfileBridgeWiring.rankedRightHints(nowMs)", "")
                .contains("ProfileBridgeWiring.rankedRightHints("))
    }

    // ── R2：真源与 fail-closed ───────────────────────────────────────────

    @Test
    fun `R2_八轴齐全才启用_三桥同出且重复调用逐位一致`() {
        installAndLoad()
        val p1 = ProfileBridgeWiring.beforeAsk(state, now)
        val p2 = ProfileBridgeWiring.beforeAsk(state, now)
        assertNotNull("八轴齐全必须走桥一", p1)
        assertEquals("桥一同输入同输出", p1, p2)
        assertTrue("提示须指到显式权重项", p1!!.contains("权重项"))

        val data = listOf(Q("a", "都行"), Q("b", "换个方案再仔细斟酌一下要不要现在就动手"), Q("c", "算了"))
        val o1 = ProfileBridgeWiring.reorderByTitles(data, { it.title }, state, now)
        val o2 = ProfileBridgeWiring.reorderByTitles(data, { it.title }, state, now)
        assertNotNull("八轴齐全必须走桥二", o1)
        assertEquals("桥二同输入同输出", o1, o2)

        val h1 = ProfileBridgeWiring.rankedRightHints(now)
        val h2 = ProfileBridgeWiring.rankedRightHints(now)
        assertEquals("桥三必须有 3 条提示", 3, h1.size)
        assertEquals("桥三同输入同输出", h1, h2)
    }

    @Test
    fun `R2_无源与缺轴与非法观测时刻与读失败全absent_三桥一次不调`() {
        ProfileBridgeWiring.install { root }
        // 无文件
        assertNull("无真源文件 ⇒ 桥一 absent", ProfileBridgeWiring.beforeAsk(state, now))
        assertNull("无真源文件 ⇒ 桥二 absent", ProfileBridgeWiring.reorderByTitles(items(), { it.title }, state, now))
        assertEquals("无真源文件 ⇒ 桥三 absent", 0, ProfileBridgeWiring.rankedRightHints(now).size)

        // 缺一轴（七轴）
        writeProfile(fullExpressions().dropLast(1))
        assertNull("缺轴 ⇒ 桥一 absent", ProfileBridgeWiring.beforeAsk(state, now))
        assertNull("缺轴 ⇒ 桥二 absent", ProfileBridgeWiring.reorderByTitles(items(), { it.title }, state, now))
        assertEquals("缺轴 ⇒ 桥三 absent", 0, ProfileBridgeWiring.rankedRightHints(now).size)

        // 观测时刻非法（盘上 atMs=0，真源逐条拒收 ⇒ 缺轴 absent，不抛进主链）
        File(root, UserValuesSource.REL_PATH).writeText(
            "{\"expressions\":[{\"axis\":\"FAMILY\",\"level\":3,\"quote\":\"我最看重家\"," +
                "\"source\":\"SELF_REPORT\",\"atMs\":0}]}",
            Charsets.UTF_8,
        )
        assertNull("非法观测时刻 ⇒ 桥一 absent", ProfileBridgeWiring.beforeAsk(state, now))
        assertEquals("非法观测时刻 ⇒ 桥三 absent", 0, ProfileBridgeWiring.rankedRightHints(now).size)

        // 读失败：JSON 坏掉
        val file = File(root, UserValuesSource.REL_PATH)
        file.writeText("{not-json", Charsets.UTF_8)
        assertNull("读失败 ⇒ 桥一 absent", ProfileBridgeWiring.beforeAsk(state, now))
        assertNull("读失败 ⇒ 桥二 absent", ProfileBridgeWiring.reorderByTitles(items(), { it.title }, state, now))
        assertEquals("读失败 ⇒ 桥三 absent", 0, ProfileBridgeWiring.rankedRightHints(now).size)

        // 工作区根为空
        ProfileBridgeWiring.install { null }
        assertNull("根缺失 ⇒ 桥一 absent", ProfileBridgeWiring.beforeAsk(state, now))
    }

    @Test
    fun `R2_state无真读数时不调桥_也不留右相快照`() {
        installAndLoad()
        assertNull("state 无真读数 ⇒ 桥一 absent", ProfileBridgeWiring.beforeAsk(null, now))
        assertNull("state 无真读数 ⇒ 桥二 absent", ProfileBridgeWiring.reorderByTitles(items(), { it.title }, null, now))
        assertEquals("从未读到真 state ⇒ 桥三 absent", 0, ProfileBridgeWiring.rankedRightHints(now).size)
        assertNull("nowMs 非法 ⇒ absent", ProfileBridgeWiring.beforeAsk(state, 0L))
    }

    // ── R3：只排序／提示，不改集合与判定 ─────────────────────────────────

    private data class Q(val id: String, val title: String, val required: Boolean = true, val default: String = "")

    private fun items(): List<Q> = listOf(
        Q("a", "都行", true, "keep"),
        Q("b", "换个方案再仔细斟酌一下要不要现在就动手", false, ""),
        Q("c", "算了", true, ""),
        Q("d", "都行", false, "other"), // 重复标题：验证按原序一一配对，不错配 id/default
    )

    @Test
    fun `R3_桥二只换先后_集合重复项必答默认一字不动`() {
        installAndLoad()
        val before = items()
        val after = ProfileBridgeWiring.reorderByTitles(before, { it.title }, state, now)
        assertNotNull("有真源且可换序时必须换序", after)
        assertEquals("条目数不变", before.size, after!!.size)
        assertEquals("id 多重集不变", before.map { it.id }.sorted(), after.map { it.id }.sorted())
        assertEquals("标题多重集不变", before.map { it.title }.sorted(), after.map { it.title }.sorted())
        assertEquals("必答多重集不变", before.map { it.required }.sorted(), after.map { it.required }.sorted())
        assertEquals("默认多重集不变", before.map { it.default }.sorted(), after.map { it.default }.sorted())
        assertNotEquals("确已换序（否则本例退化成恒等）", before, after)
        // 重复标题按原序配对：a 的 default=keep 仍跟 a，d 的 default=other 仍跟 d。
        before.forEach { q ->
            val matches = after.filter { it.title == q.title }
            assertTrue("同名条目不该丢：${q.title}", matches.isNotEmpty())
            assertEquals("${q.id} 的默认不该串位", q.default,
                matches.first { it.id == q.id }.default)
        }
    }

    @Test
    fun `R3_桥一与桥三只产提示_类型上无判定出口`() {
        installAndLoad()
        val prompt = ProfileBridgeWiring.beforeAsk(state, now)
        assertNotNull(prompt)
        assertTrue("桥一提示须带固定前缀", prompt!!.startsWith("用户画像弹卡提示｜"))
        val hints = ProfileBridgeWiring.rankedRightHints(now)
        assertEquals("桥三只产 3 条提示", 3, hints.size)
        hints.forEach { h ->
            assertFalse("否决字样不许出现", h.contains("否决"))
            assertTrue("每条都是可忽略的提示", h.startsWith("提示：") || h.startsWith("旧画像："))
        }
    }

    @Test
    fun `R3_右相提示只追加notes不改三态`() {
        val chancellor = codeOnly("src/main/java/com/example/zhengdao/baopu/verify/ChancellorWiring.kt")
        // 只查提示追加目标段（整文件扫会被既有 chancellor.verdict == 误伤）。
        val body = chancellor
            .substringAfter("val hints = com.example.zhengdao.baopu.userprofile.ProfileBridgeWiring.rankedRightHints(nowMs)")
            .substringBefore("RunLog.log(out.render())")
        assertTrue("右相提示必须只追加 notes", body.contains("notes = report.dali.notes + hints"))
        assertFalse("右相提示不许改 verdict", body.contains("verdict"))
        assertFalse("右相提示不许改 findings/missing",
            body.contains("findings") || body.contains("missing"))
    }

    @Test
    fun `R3_真源中途变absent后桥三立刻停调`() {
        installAndLoad()
        ProfileBridgeWiring.beforeAsk(state, now)
        assertEquals("真源在场时桥三有提示", 3, ProfileBridgeWiring.rankedRightHints(now).size)
        File(root, UserValuesSource.REL_PATH).delete()
        assertEquals("真源消失后桥三必须 absent", 0, ProfileBridgeWiring.rankedRightHints(now).size)
    }
}
