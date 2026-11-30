// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十批 · 双模式接线的判据测试（D1–D6 全部钉在这一个文件里）：
//   D1 硬编码归零（grep 主源码不许再出现 `workMode = true`）；
//   D2 模式来源优先级：会话级设置 > 卡片声明 > 默认 work；
//   D3 判据差异照 §4.2c 表（领域字面与表头逐字对得上，diff 不新造口径）；
//   D4 缺模式 ⇒ work（absent 带理由，从严，不许猜创作）；
//   D5 两模式各一真跑样例（同一输入，结论必须不同）；
//   D6 不改 AnswerGate 判定分支（只换输入——分支原文逐字钉死）。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.BaopuSql
import com.example.zhengdao.baopu.inspect.AnswerSample
import com.example.zhengdao.baopu.inspect.NumberGroundingCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WorkModeRulesTest {

    // ── D2 优先级：① 会话级设置 > ② 卡片声明 > ③ 默认 work ─────────────────

    @Test
    fun `优先级_会话级设置压过卡片声明`() {
        val v = WorkModeRules.resolve(WorkMode.WORK, WorkMode.CREATE)
        assertTrue(v is ModeVerdict.Present)
        assertEquals(WorkMode.WORK, v.mode)
        assertEquals(ModeSource.SESSION_SETTING, (v as ModeVerdict.Present).source)
    }

    @Test
    fun `优先级_会话没设时卡片声明生效`() {
        val v = WorkModeRules.resolve(null, WorkMode.CREATE)
        assertTrue(v is ModeVerdict.Present)
        assertEquals(WorkMode.CREATE, v.mode)
        assertEquals(ModeSource.CARD_DECLARATION, (v as ModeVerdict.Present).source)
    }

    @Test
    fun `优先级_两档都有数时取会话级_两档都空时走默认`() {
        assertEquals(WorkMode.CREATE, WorkModeRules.resolve(WorkMode.CREATE, WorkMode.WORK).mode)
        val fallback = WorkModeRules.resolve(null, null)
        assertTrue("两档都没数必须是 Absent（不是 Present(默认)——缺数要留痕）", fallback is ModeVerdict.Absent)
    }

    // ── D4 缺模式 ⇒ work（absent 带理由，不许猜创作）──────────────────────

    @Test
    fun `缺模式_absent落work且理由非空`() {
        val absent = ModeVerdict.Absent("会话级设置与卡片声明都没数")
        assertEquals(WorkMode.WORK, absent.mode)
        assertTrue("absent 必须走工作口径（从严）", absent.workMode)
        assertTrue("理由必须非空（事后要能指认缺在哪）", absent.reason.isNotBlank())
        assertTrue("来源名要点名默认档", absent.sourceCn.contains("默认 work"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `缺模式_absent不许没理由`() {
        ModeVerdict.Absent("  ")
    }

    @Test
    fun `解析_空串与脏值都是没设过_不静默当任何档`() {
        assertEquals(null, WorkModeRules.parse(null))
        assertEquals(null, WorkModeRules.parse(""))
        assertEquals(null, WorkModeRules.parse("   "))
        assertEquals(null, WorkModeRules.parse("creative")) // 自造值不认（照 Rollback.ofWire 纪律）
        assertEquals(WorkMode.WORK, WorkModeRules.parse("work"))
        assertEquals(WorkMode.CREATE, WorkModeRules.parse("create"))
    }

    // ── D3 卡片声明映射：领域字面照 §4.2c 表头，不扩表不新造 ────────────────

    @Test
    fun `卡片声明_创作列逐字命中_工作列逐字命中_表外领域不猜`() {
        listOf("小说", "微头条", "角色卡", "风月制卡").forEach {
            assertEquals("$it 是 §4.2c 创作列", WorkMode.CREATE, CardModeRules.declared(it))
        }
        listOf("物流查单", "对账", "报表", "客户", "涉钱涉货").forEach {
            assertEquals("$it 是 §4.2c 工作列", WorkMode.WORK, CardModeRules.declared(it))
        }
        // 表里没有的领域 ⇒ null（落③默认 work）——「不许猜创作」在卡片档的形态
        assertEquals(null, CardModeRules.declared("写代码"))
        assertEquals(null, CardModeRules.declared(null))
        assertEquals(null, CardModeRules.declared(""))
    }

    @Test
    fun `卡片声明_领域名册与42c表头逐字对得上`() {
        val doc = listOf(File("docs/抱朴-现行架构-2026-10-24.md"), File("../docs/抱朴-现行架构-2026-10-24.md"))
            .first { it.exists() }.readText()
        val creativeHeader = Regex("""\*\*创作模式\*\*（([^）]+)）""").find(doc)?.groupValues?.get(1)
        val workHeader = Regex("""\*\*工作模式\*\*（([^）]+)）""").find(doc)?.groupValues?.get(1)
        assertTrue("§4.2c 表头找不到（文档挪了位置要同步这条门禁）", creativeHeader != null && workHeader != null)
        creativeHeader!!.split("/").forEach {
            assertTrue("创作列「$it」不在 CardModeRules 名册里（照表接线，不许漏）", it.trim() in CardModeRules.CREATIVE_DOMAINS)
        }
        workHeader!!.split("/").forEach {
            assertTrue("工作列「$it」不在 CardModeRules 名册里（照表接线，不许漏）", it.trim() in CardModeRules.WORK_DOMAINS)
        }
    }

    // ── D5 两模式各一真跑样例：同一输入，结论必须不同 ──────────────────────

    @Test
    fun `真跑分叉_同一句话工作模式报可疑_创作模式一条都不报`() {
        val answer = "本月大概 1,234 元，没找到记录但结论就是 9 条"
        val ground = "表：本月 56 元" // 1,234 与 9 都不在回灌里——工作口径必报

        // 样例①：会话设了创作（①档真来源）
        val createVerdict = WorkModeRules.resolve(WorkModeRules.parse("create"), null)
        assertTrue(createVerdict is ModeVerdict.Present && createVerdict.source == ModeSource.SESSION_SETTING)
        val createFindings = AnswerGate.check(answer, ground, workMode = createVerdict.workMode)
        assertTrue("创作模式必须一条都不报（§4.2c：允许模糊表述）", createFindings.isEmpty())

        // 样例②：会话没设（缺模式 ⇒ absent ⇒ work，从严）
        val workVerdict = WorkModeRules.resolve(WorkModeRules.parse(""), null)
        assertTrue(workVerdict is ModeVerdict.Absent)
        val workFindings = AnswerGate.check(answer, ground, workMode = workVerdict.workMode)
        assertTrue("同一输入在工作模式必须报出可疑（否则分叉不成立）", workFindings.isNotEmpty())
        assertTrue(
            "工作口径要命中「数字不在表里」",
            workFindings.any { it.check == AnswerGate.Check.NUMBER_NOT_FROM_TABLE },
        )
        assertTrue("两模式结论必须不同", createFindings.size != workFindings.size)
    }

    @Test
    fun `真跑分叉_巡检侧同一批样本按模式分叉`() {
        val answer = "一共 1,234 元"
        val ground = "表：0 元"
        val poolWork = listOf(AnswerSample(1L, 1L, 0L, answer, ground, workMode = true))
        val poolCreate = listOf(AnswerSample(1L, 1L, 0L, answer, ground, workMode = false))
        assertTrue("工作口径要命中", NumberGroundingCheck.run(poolWork).hits.isNotEmpty())
        assertTrue("创作口径不许命中（同一输入）", NumberGroundingCheck.run(poolCreate).hits.isEmpty())
    }

    // ── 轮态 holder：没喂过 ⇒ absent ⇒ work（双保险都不偏向创作）──────────

    @Test
    fun `轮态holder_没喂过走absent_喂过读回_清空回到保守`() {
        RoundWorkMode.clear()
        assertTrue("缺省必须是 work（holder 自己也不许偏向创作）", RoundWorkMode.get().workMode)
        assertTrue(RoundWorkMode.get() is ModeVerdict.Absent)
        RoundWorkMode.set(ModeVerdict.Present(WorkMode.CREATE, ModeSource.SESSION_SETTING))
        assertFalse(RoundWorkMode.get().workMode)
        RoundWorkMode.clear()
        assertTrue(RoundWorkMode.get().workMode)
    }

    // ── D1 grep 门禁：主源码硬编码 true 归零 ──────────────────────────────

    @Test
    fun `D1_三处主源码调用方不再硬传workMode等于true`() {
        listOf(
            "src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt",
            "src/main/java/com/example/zhengdao/baopu/agent/tools/TableQueryTool.kt",
            "src/main/java/com/example/zhengdao/baopu/inspect/NumberGroundingCheck.kt",
        ).forEach { rel ->
            val src = repoFile(rel).readText()
            val hits = Regex("""workMode\s*=\s*true""").findAll(src).toList()
            assertTrue("$rel 仍有硬编码 workMode=true（$hits）——990 判据 D1 要求归零", hits.isEmpty())
        }
        // 调用方必须从判定取值（不是随便什么布尔）
        assertTrue(
            "RunEngine 收尾闸要从轮判定取 workMode",
            repoFile("src/main/java/com/example/zhengdao/baopu/agent/RunEngine.kt").readText()
                .contains("workMode = modeVerdict.workMode"),
        )
        assertTrue(
            "TableQueryTool 要从轮判定取 workMode",
            repoFile("src/main/java/com/example/zhengdao/baopu/agent/tools/TableQueryTool.kt").readText()
                .contains("RoundWorkMode.get().workMode"),
        )
    }

    // ── D6 判定分支不许动（只换输入）─────────────────────────────────────

    @Test
    fun `D6_AnswerGate判定分支逐字未动`() {
        val src = repoFile("src/main/java/com/example/zhengdao/baopu/agent/AnswerGate.kt").readText()
        assertTrue("check 签名不许动", src.contains("fun check(answer: String, ground: String, workMode: Boolean): List<Finding>"))
        assertTrue("工作/创作的分流分支不许动", src.contains("if (!workMode || answer.isBlank()) return emptyList()"))
        // 三条判据的文案逐字钉死（F3：顺手改判据文案 ⇒ RED）
        assertTrue(src.contains("数字可能不是来自表："))
        assertTrue(src.contains("疑似推算，不是读数"))
        assertTrue(src.contains("结论与\\\"没找到\\\"矛盾"))
    }

    // ── v26 迁移：work_mode 列的加列语句（纯函数，幂等）───────────────────

    @Test
    fun `迁移_work_mode缺列才ALTER_已有列幂等`() {
        val missing = BaopuSql.sessionWorkModeColumnStmt(listOf("id", "title", "workspace"))
        assertEquals("缺列时恰好一条 ALTER", 1, missing.size)
        assertTrue(missing.single().sql.contains("ADD COLUMN work_mode"))
        assertTrue("'' = 未设置的默认值要写进 DDL", missing.single().sql.contains("NOT NULL DEFAULT ''"))
        assertTrue("已有列必须幂等（重复跑不炸）", BaopuSql.sessionWorkModeColumnStmt(listOf("work_mode")).isEmpty())
    }

    @Test
    fun `读写语句_按会话取work_mode`() {
        val sel = BaopuSql.sessionWorkModeSelect(7L)
        assertTrue(sel.sql.startsWith("SELECT work_mode FROM session WHERE id = ?"))
        assertEquals(listOf("7"), sel.args.toList())
        val upd = BaopuSql.setSessionWorkMode(7L, "create")
        assertTrue(upd.sql.startsWith("UPDATE session SET work_mode = ? WHERE id = ?"))
        assertEquals(listOf("create", "7"), upd.args.toList())
    }

    private fun repoFile(rel: String): File =
        File(rel).let { if (it.exists()) it else File("app/$rel") }
}
