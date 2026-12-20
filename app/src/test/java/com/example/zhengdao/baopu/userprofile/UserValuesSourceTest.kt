// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百三十批 · 真源业务判据（R1–R4）：
//   R1 生产构造点可用 · R2 只从用户实际表达取、缺轴 absent ·
//   R3 八轴构造校验未放宽 · R4 不用 persona / 280 凑。
package com.example.zhengdao.baopu.userprofile

import com.example.zhengdao.baopu.state.profile.UserValueAxis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class UserValuesSourceTest {

    private val axes = UserValueAxis.entries

    /** 八轴齐全的表达（每轴一条，档位按 ordinal+1，观测时刻递增）。 */
    private fun fullExpressions(): List<UserExpression> = axes.mapIndexed { i, axis ->
        UserExpression(axis, (i % 3) + 1, "我在意${axis.label}", ExpressionSource.SELF_REPORT, 1_700_000_000_000L + i)
    }

    // ── R1：生产构造点 —— 八轴齐全能造出 UserValues ────────────────────────
    @Test
    fun `R1_八轴齐全生产构造点可用`() {
        val values = UserValuesSource.valuesFrom(fullExpressions())
        assertNotNull("八轴齐全必须造得出画像", values)
        assertEquals(8, values!!.userWeights.size)
        assertEquals(1_700_000_000_000L + axes.size - 1L, values.observedAtMs)
        // 逐轴档位可核对（无黑箱分）。
        axes.forEach { axis -> assertTrue(values.userWeights.any { it.axis == axis }) }
    }

    // ── R2：缺一轴 ⇒ absent（不凑） ────────────────────────────────────────
    @Test
    fun `R2_缺任一轴即absent不凑默认档`() {
        val missing = fullExpressions().dropLast(1)
        assertEquals(7, missing.size)
        assertNull("缺一轴必须 absent，不许补默认档", UserValuesSource.valuesFrom(missing))
        assertNull("空表达必须 absent", UserValuesSource.valuesFrom(emptyList()))
        assertNull("缺全部必须 absent", UserValuesSource.valuesFrom(listOf(fullExpressions().first())))
    }

    @Test
    fun `R2_每轴取最新一条表达为准`() {
        val base = UserValuesSource.valuesFrom(fullExpressions())!!
        val newer = fullExpressions().toMutableList().also {
            val idx = it.indexOfFirst { e -> e.axis == UserValueAxis.FAMILY }
            it[idx] = UserExpression(
                UserValueAxis.FAMILY, 3, "我现在最看重家", ExpressionSource.REPLY, 1_800_000_000_000L,
            )
        }
        val values = UserValuesSource.valuesFrom(newer)!!
        assertEquals("最新表达档位生效", 3, values.levelOf(UserValueAxis.FAMILY))
        assertTrue("观测时刻取最后表达", values.observedAtMs > base.observedAtMs)
    }

    @Test
    fun `R2_无原话引用的表达构造即拒`() {
        val threw = runCatching {
            UserExpression(UserValueAxis.FACE, 3, "   ", ExpressionSource.SELF_REPORT, 1_700_000_000_100L)
        }.isFailure
        assertTrue("空原话构造即抛（无引用不算实际表达）", threw)
    }

    // ── R3：构造校验未放宽 —— 观测时刻 <= 0 的画像造不出来 ─────────────────
    @Test
    fun `R3_观测时刻非正造不出画像`() {
        // UserValues 构造器 require(observedAtMs > 0)；真源取用户表达时刻，不拿时钟顶。
        val atZero = axes.mapIndexed { i, axis ->
            UserExpression(axis, 1, "我在意${axis.label}", ExpressionSource.SELF_REPORT, 1_700_000_000_000L + i)
        }
        // 正常路径观测时刻 > 0 → 可造。
        assertNotNull(UserValuesSource.valuesFrom(atZero))
        // 若强行把观测时刻归零，构造器必须抛——证明校验没被放宽。
        val threw = runCatching {
            com.example.zhengdao.baopu.state.profile.UserValues(
                userWeights = UserValuesSource.valuesFrom(atZero)!!.userWeights,
                observedAtMs = 0L,
            )
        }.isFailure
        assertTrue("UserValues 观测时刻 > 0 校验必须仍在", threw)
    }

    // ── R4：来源只认自述 / 回话，persona / 280 / 推断进不来 ─────────────────
    @Test
    fun `R4_来源枚举只有两档`() {
        assertEquals(2, ExpressionSource.entries.size)
        assertTrue(ExpressionSource.entries.contains(ExpressionSource.SELF_REPORT))
        assertTrue(ExpressionSource.entries.contains(ExpressionSource.REPLY))
    }

    @Test
    fun `R4_parse据收persona与推断来源及无原话条目`() {
        val json = """
            {"expressions":[
              {"axis":"FAMILY","level":3,"quote":"我家最重要","source":"SELF_REPORT","atMs":1700000000000},
              {"axis":"CAREER","level":3,"quote":"事业第一","source":"PERSONA","atMs":1700000000001},
              {"axis":"FREEDOM","level":3,"quote":"爱自由","source":"INFERRED","atMs":1700000000002},
              {"axis":"SECURITY","level":3,"quote":"   ","source":"SELF_REPORT","atMs":1700000000003}
            ]}
        """.trimIndent()
        val parsed = UserValuesSource.parse(json)
        assertEquals("只有自述那条被收，persona/推断/无原话都被拒", 1, parsed.size)
        assertEquals(UserValueAxis.FAMILY, parsed.first().axis)
        // 缺七轴 ⇒ absent。
        assertNull(UserValuesSource.valuesFrom(parsed))
    }

    @Test
    fun `R4_parse表外轴名与越界档位被拒`() {
        val json = """
            {"expressions":[
              {"axis":"NOT_AN_AXIS","level":3,"quote":"x","source":"SELF_REPORT","atMs":1},
              {"axis":"FAMILY","level":9,"quote":"家","source":"SELF_REPORT","atMs":1}
            ]}
        """.trimIndent()
        assertTrue(UserValuesSource.parse(json).isEmpty())
    }

    // ── 落盘 → 读回 roundtrip（缺轴 absent） ────────────────────────────────
    @Test
    fun `落盘读回_八轴齐全可回读`() {
        val root = File(System.getProperty("java.io.tmpdir"), "zd-1430-full-${System.nanoTime()}")
        root.mkdirs()
        try {
            assertTrue(UserValuesSource.record(root, fullExpressions()))
            val back = UserValuesSource.readValues(root)
            assertNotNull("八轴齐全落盘后可回读", back)
            assertEquals(axes.size, back!!.userWeights.size)
            val line = UserValuesSource.line(root, 1_700_000_000_000L + axes.size + 1)
            assertTrue("回显行标八轴齐全", line.contains("八轴齐全"))
            assertFalse("未过期不应标旧画像", line.contains("旧画像"))
        } finally {
            File(root, UserValuesSource.REL_PATH).delete()
            root.delete()
        }
    }

    @Test
    fun `读回_缺轴文件与无文件均absent`() {
        val root = File(System.getProperty("java.io.tmpdir"), "zd-1430-miss-${System.nanoTime()}")
        root.mkdirs()
        try {
            assertEquals(UserValuesSource.ABSENT, UserValuesSource.line(root, 1_700_000_000_000L))
            assertNull(UserValuesSource.readValues(root))
            val partial = fullExpressions().dropLast(2)
            assertTrue(UserValuesSource.record(root, partial))
            assertNull("落盘缺两轴，回读仍 absent", UserValuesSource.readValues(root))
        } finally {
            File(root, UserValuesSource.REL_PATH).delete()
            root.delete()
        }
    }

    // ── 用户 12-17 定：WorldModel 门面可读 + SimStep 可达 ────────────────────
    @Test
    fun `世界模型可达_门面与SimStep读到同一真源`() {
        val root = File(System.getProperty("java.io.tmpdir"), "zd-1430-wiring-${System.nanoTime()}")
        root.mkdirs()
        try {
            assertTrue(UserValuesSource.record(root, fullExpressions()))
            val now = 1_700_000_000_000L + axes.size + 1
            val viaFacade = com.example.zhengdao.baopu.worldmodel.WorldModel.userValues(root.absolutePath, now)
            val viaSim = com.example.zhengdao.baopu.state.simulate.SimStep.userValuesLine(root.absolutePath, now)
            assertTrue("门面读到八轴画像", viaFacade.contains("八轴齐全"))
            assertEquals("门面与 SimStep 读到同一行", viaFacade, viaSim)
            // 缺源时门面与 SimStep 一致回 absent。
            val emptyRoot = File(root, "empty")
            emptyRoot.mkdirs()
            assertEquals(UserValuesSource.ABSENT, com.example.zhengdao.baopu.worldmodel.WorldModel.userValues(emptyRoot.absolutePath, now))
            assertEquals(UserValuesSource.ABSENT, com.example.zhengdao.baopu.state.simulate.SimStep.userValuesLine(emptyRoot.absolutePath, now))
        } finally {
            File(root, UserValuesSource.REL_PATH).delete()
            root.delete()
        }
    }
}
