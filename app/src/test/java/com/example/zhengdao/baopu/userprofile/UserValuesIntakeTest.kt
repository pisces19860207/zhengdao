// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十批 · 931 用户画像真实表达采集＋写入生产链（R1–R4）：
//   R1 生产写入点（UserValuesWiring.ingestChatRows → UserValuesSource.record）＋真落盘；
//   R2 非用户来源 / 缺原话被拒（assistant / 模型 / 无显式措辞一律不落盘）；
//   R3 八轴缺一 ⇒ 读侧 absent（不造默认档）；
//   R4 观测时刻取最后一次真实表达时间（消息 created_at，非当前时钟）。
// 全部经生产类真跑（真实临时目录 → WorldModel 门面 / SimStep 读到同一真源）。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.UserValueAxis
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class UserValuesIntakeTest {

    private companion object {
        /** 固定真实时刻基（2026-12-10 12:00 UTC+8 附近；不读当前时钟）。 */
        const val BASE = 1_796_875_200_000L
    }

    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("zd1450-root").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun userRow(id: Long, text: String, atMs: Long, sessionId: Long = 1L): ChatTextRow =
        ChatTextRow(id, sessionId, "user", atMs, text)

    private fun assistantRow(id: Long, text: String, atMs: Long, sessionId: Long = 1L): ChatTextRow =
        ChatTextRow(id, sessionId, "assistant", atMs, text)

    /** 八条真实用户自述：八轴各一条（档位由原话显式措辞给出，时刻递增）。 */
    private fun fullRows(base: Long = BASE): List<ChatTextRow> = listOf(
        userRow(1, "我最看重家庭", base + 1),
        userRow(2, "我重视事业", base + 2),
        userRow(3, "自由对我最重要", base + 3),
        userRow(4, "安全感是我最看重的", base + 4),
        userRow(5, "我看重亲密感情", base + 5),
        userRow(6, "我不在乎面子", base + 6),
        userRow(7, "金钱对我很重要", base + 7),
        userRow(8, "信念最重要", base + 8),
    )

    private fun file(): File = File(root, UserValuesSource.REL_PATH)

    private fun line(nowMs: Long): String = WorldModel.userValues(root.absolutePath, nowMs)

    // ── R1：生产写入点真落盘，WorldModel 门面读到真写入后的值 ───────────────

    @Test
    fun R1_生产写入点真落盘_WorldModel门面读到八轴画像() {
        val added = UserValuesWiring.ingestChatRows(root, fullRows())
        assertEquals("八条真实表达应新增 8 条", 8, added)
        assertTrue("必须真写到 抱朴记忆/用户画像/价值观表达.json：${file().path}", file().isFile)

        val now = BASE + 1_000L
        val viaFacade = WorldModel.userValues(root.absolutePath, now)
        val viaSim = SimStep.userValuesLine(root.absolutePath, now)
        assertEquals("门面与 SimStep 读到同一真源", viaFacade, viaSim)
        assertTrue("门面读到八轴齐全：$viaFacade", viaFacade.contains("八轴齐全"))
        // 逐轴档位与用户原话一致（显式措辞：最高级=3 / 肯定=2 / 否定=1）。
        listOf("家庭 3", "事业 2", "自由 3", "安稳 3", "亲密 2", "面子 1", "金钱 2", "信念 3")
            .forEach { assertTrue("画像须含「$it」：$viaFacade", viaFacade.contains(it)) }
        assertTrue("观测时刻取最后一条表达时刻：$viaFacade", viaFacade.contains("观测 ${BASE + 8}"))
        assertFalse("未过期不标旧画像：$viaFacade", viaFacade.contains("旧画像"))
    }

    @Test
    fun R1_幂等重扫不重写_同一批消息再次收工返回0且文件不变() {
        assertEquals(8, UserValuesWiring.ingestChatRows(root, fullRows()))
        val before = file().readText(Charsets.UTF_8)
        assertEquals("同一批消息再扫不应新增", 0, UserValuesWiring.ingestChatRows(root, fullRows()))
        assertEquals("重扫不得改写已落盘表达", before, file().readText(Charsets.UTF_8))
    }

    // ── R2：非用户来源 / 缺原话被拒，不造画像 ────────────────────────────────

    @Test
    fun R2_非用户来源与无显式表达全部被拒_不落盘仍absent() {
        val rows = listOf(
            // assistant 说「我最看重家庭」：不是用户表达，绝不能成来源。
            assistantRow(1, "我最看重家庭", BASE + 1),
            // 用户普通聊天：无价值观轴、无显式档位措辞。
            userRow(2, "今天工作好累", BASE + 2),
            // 数字形但整句不是「轴＋档位」的普通叙述。
            userRow(3, "我工作3年了", BASE + 3),
            // 空/纯空白：缺原话。
            userRow(4, "   ", BASE + 4),
        )
        assertEquals("非用户来源/无原话/无显式表达一律不抽", 0, UserValuesWiring.ingestChatRows(root, rows))
        assertFalse("没有合法表达就不许建画像文件", file().exists())
        assertEquals("读侧仍 absent", UserValuesSource.ABSENT, line(BASE + 1_000L))
    }

    @Test
    fun R2_抽取器对非用户说话人与空原话直接返回空() {
        val assistant = UserUtterance(UtteranceSpeaker.ASSISTANT, ExpressionSource.SELF_REPORT, "我最看重家庭", BASE + 1)
        assertTrue("assistant 说话人必须被拒", UserValuesIntake.extract(assistant).isEmpty())
        val model = UserUtterance(UtteranceSpeaker.MODEL, ExpressionSource.SELF_REPORT, "我最看重家庭", BASE + 1)
        assertTrue("模型推断说话人必须被拒", UserValuesIntake.extract(model).isEmpty())
        val blank = UserUtterance(UtteranceSpeaker.USER, ExpressionSource.SELF_REPORT, "   ", BASE + 1)
        assertTrue("空白原话必须被拒", UserValuesIntake.extract(blank).isEmpty())

        // 返回的每条表达必须带原话子串（不是补写/改写）。
        val ok = UserValuesIntake.extract(
            UserUtterance(UtteranceSpeaker.USER, ExpressionSource.SELF_REPORT, "对我来说，我最看重家庭！", BASE + 1),
        )
        assertEquals(1, ok.size)
        assertEquals("引用必须是用户原话的连续子串", "我最看重家庭", ok.single().quote)
        assertTrue("原话必须包含引用", "对我来说，我最看重家庭！".contains(ok.single().quote))
        assertEquals(ExpressionSource.SELF_REPORT, ok.single().source)
        assertEquals(3, ok.single().level)

        // 构造器层面的缺原话校验原样保留（不放宽）。
        val threw = runCatching {
            UserExpression(UserValueAxis.FACE, 3, "  ", ExpressionSource.SELF_REPORT, BASE + 1)
        }.isFailure
        assertTrue("无原话构造 UserExpression 必须抛", threw)
    }

    // ── R3：缺轴 absent（不补默认档、不凑） ───────────────────────────────────

    @Test
    fun R3_七轴可落盘但读侧absent_补齐第八轴才八轴齐全() {
        val partial = fullRows().dropLast(1)
        assertEquals(7, partial.size)
        assertEquals(7, UserValuesWiring.ingestChatRows(root, partial))
        assertTrue("已说出的七轴可先落盘累积", file().isFile)
        assertEquals("缺一轴整张画像 absent", UserValuesSource.ABSENT, line(BASE + 1_000L))
        assertNull("缺轴读不出 UserValues", UserValuesSource.readValues(root))

        // 用户后来自己说出第八轴（信念）：只新增这一条，读侧立刻八轴齐全。
        val added = UserValuesWiring.ingestChatRows(root, fullRows())
        assertEquals("只新增缺的那一条表达", 1, added)
        val after = line(BASE + 1_000L)
        assertTrue("补齐第八轴后八轴齐全：$after", after.contains("八轴齐全"))
        assertTrue("第八轴档位来自用户原话：$after", after.contains("信念 3"))
    }

    // ── R4：取最后一次真实表达时间（用消息时刻，不取当前时钟） ───────────────

    @Test
    fun R4_取最后真实表达时间_新表达覆盖同轴旧档且旧消息回扫不顶替() {
        assertEquals(8, UserValuesWiring.ingestChatRows(root, fullRows()))
        val laterAt = BASE + 5_000L
        val update = listOf(userRow(9, "我现在不看重家庭了", laterAt))
        assertEquals(1, UserValuesWiring.ingestChatRows(root, update))

        val updated = line(laterAt + 100L)
        assertTrue("同轴新表达覆盖旧档：$updated", updated.contains("家庭 1"))
        assertTrue("观测时刻取最后一次真实表达：$updated", updated.contains("观测 $laterAt"))
        assertFalse("旧时刻不被拿来顶：$updated", updated.contains("观测 ${BASE + 8}"))

        // 即使旧消息又被扫到一次，也不得把已更新的档/时刻改回去。
        assertEquals(0, UserValuesWiring.ingestChatRows(root, fullRows()))
        val afterRescan = line(laterAt + 100L)
        assertTrue("旧消息回扫不覆盖新表达", afterRescan.contains("家庭 1"))
        assertTrue("观测时刻仍是最后真实表达", afterRescan.contains("观测 $laterAt"))
    }

    // ── 回话（REPLY）：回答价值问句，轴来自问句、引用仍是用户原话 ─────────────

    @Test
    fun 回话_回答问句定位轴且来源记REPLY() {
        val rows = listOf(
            assistantRow(1, "你有多看重家庭？", BASE + 1),
            userRow(2, "很重要", BASE + 2),
            assistantRow(3, "你有多看重事业？", BASE + 3),
            userRow(4, "事业 3", BASE + 4),
        )
        assertEquals("两条回话都应抽成表达", 2, UserValuesWiring.ingestChatRows(root, rows))
        val dumped = file().readText(Charsets.UTF_8)
        assertTrue("回话来源记 REPLY：$dumped", dumped.contains("\"source\":\"REPLY\""))
        assertTrue("轴来自问句（家庭）", dumped.contains("\"axis\":\"FAMILY\""))
        assertTrue("引用取用户原话（很重要）", dumped.contains("\"quote\":\"很重要\""))
        assertTrue("显式数字回话（事业 3）", dumped.contains("\"axis\":\"CAREER\"") && dumped.contains("\"level\":3"))
        // 只说了两轴 ⇒ 读侧仍 absent。
        assertEquals(UserValuesSource.ABSENT, line(BASE + 1_000L))
    }

    @Test
    fun 自述_无问句时按SELF_REPORT记来源() {
        assertEquals(1, UserValuesWiring.ingestChatRows(root, listOf(userRow(1, "我最看重家庭", BASE + 1))))
        val dumped = file().readText(Charsets.UTF_8)
        assertTrue("自述来源记 SELF_REPORT：$dumped", dumped.contains("\"source\":\"SELF_REPORT\""))
        assertTrue("时刻取消息 created_at", dumped.contains("\"atMs\":${BASE + 1}"))
    }
}
