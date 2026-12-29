// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十七批 · 外发花费预算的纯判据（零临时目录 ⇒ 607 水位不涨）。
//
// 逐条对应派工单判据：
//   ① 超预算 ⇒ 拦下＋出卡（含本周用量与本轮预计）   → [超预算_闸返回Blocked并出卡_含本周用量与本轮预计]
//   ② 预算内 ⇒ 放行，账里一行 usage（动作名＋单位数） → [预算内_放行], [记账_写一行usage_动作名与单位数]
//   ③ 改上限即时生效、只改上限不动记账              → [改上限即时生效_只改上限不动记账]
//   ④ 价目/权重只来自 json（带 source＋asOf）        → [权重表_随包json带source与asOf_三类动作权重来自json] ＋源码断言
//   ⑥ 预算闸默认开、不许自动关                      → [闸默认开_读坏不自动关_只有用户显式关才关]
package com.example.zhengdao.baopu.spend

import java.io.File
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendBudgetTest {

    private class MemoryStorage(var raw: String? = null) : SpendBudgetStorage {
        var writes = 0
        override fun read(): String? = raw
        override fun write(json: String) {
            writes++
            raw = json
        }
    }

    private fun repoFile(rel: String): File = File(rel).let { if (it.exists()) it else File("app/$rel") }

    private fun repoWeightsText(): String = repoFile("src/main/assets/baopu/spend/weights.json").readText()

    private fun weights(): SpendWeights = SpendWeights.parse(repoWeightsText())

    /** 2026-12-24 周四 10:00（UTC+8）——周一是 12-21。 */
    private val now: Long = ZonedDateTime.of(2026, 12, 24, 10, 0, 0, 0, ZoneOffset.ofHours(8)).toInstant().toEpochMilli()
    private val zone: ZoneId = ZoneOffset.ofHours(8)

    private fun at(y: Int, m: Int, d: Int, h: Int = 12): Long =
        ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    // ── ④ 权重表：随包 json 带 source＋asOf，三类动作权重都从 json 来 ─────────

    @Test
    fun `权重表_随包json带source与asOf_三类动作权重来自json`() {
        val raw = JSONObject(repoWeightsText())
        assertTrue("source 必填且非空", raw.optString("source").isNotBlank())
        assertTrue("asOf 必填且非空", raw.optString("asOf").isNotBlank())
        val w = weights()
        assertEquals(raw.getString("source"), w.source)
        assertEquals(raw.getString("asOf"), w.asOf)
        assertTrue("unitLabel 来自 json", w.unitLabel.isNotBlank())
        SpendAction.entries.forEach { a ->
            assertEquals("权重必须等于 json 里的值（${a.key}）", raw.getJSONObject("weights").getInt(a.key), w.weightOf(a))
            assertTrue("权重为正", w.weightOf(a) > 0)
        }
    }

    @Test
    fun `权重表_缺source或缺asOf或动作权重_拒收`() {
        val ok = repoWeightsText()
        val noSource = JSONObject(ok).put("source", "  ").toString()
        val noAsOf = JSONObject(ok).also { it.remove("asOf") }.toString()
        val noWeight = JSONObject(ok).put("weights", JSONObject().put("image_generation", 4)).toString()
        val badWeight = JSONObject(ok).put(
            "weights",
            JSONObject().put("image_generation", 0).put("vision_describe", 1).put("eval_v35", 2),
        ).toString()
        listOf(noSource, noAsOf, noWeight, badWeight).forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { SpendWeights.parse(bad) }
        }
    }

    @Test
    fun `估算取自json权重_换一份权重数字就跟着变`() {
        val custom = SpendWeights.parse(
            """{"schema":"x","unitLabel":"格","source":"夹具","asOf":"2026-12-24",""" +
                """"weights":{"image_generation":7,"vision_describe":3,"eval_v35":5}}""",
        )
        val store = SpendBudgetStore(MemoryStorage())
        store.setDailyLimit(4)
        store.setWeeklyLimit(4)
        val blocked = SpendGate.check(store, custom, SpendAction.IMAGE_GENERATION, 2, now, zone)
        assertTrue(blocked is SpendVerdict.Blocked)
        assertEquals("estimate = json 权重 7 × 2 张", 14, blocked.estimate)
        val card = (blocked as SpendVerdict.Blocked).card
        assertEquals(14, card.roundEstimate)
        assertEquals("格", card.unitLabel)
        assertEquals("夹具", card.source)
        assertEquals("2026-12-24", card.asOf)
    }

    // ── 日/周窗口：本地自然日 ＋ 周一起算 ───────────────────────────────────

    @Test
    fun `账本_日周窗口_按本地自然日与周一起算`() {
        val store = SpendBudgetStore(MemoryStorage())
        store.record(SpendAction.VISION_DESCRIBE, 1, "上周日", at(2026, 12, 20))
        store.record(SpendAction.VISION_DESCRIBE, 1, "周一", at(2026, 12, 21))
        store.record(SpendAction.VISION_DESCRIBE, 2, "昨天", at(2026, 12, 23))
        store.record(SpendAction.VISION_DESCRIBE, 4, "今天", at(2026, 12, 24, 9))
        assertEquals("今日窗只算今天：4", 4L, store.usedDaily(now, zone))
        assertEquals("周窗从周一 00:00 起：1+2+4=7（不含上周日）", 7L, store.usedWeekly(now, zone))
    }

    @Test
    fun `记账_写一行usage_动作名与单位数`() {
        val storage = MemoryStorage()
        val store = SpendBudgetStore(storage)
        store.record(SpendAction.EVAL_V35, 2, "eval:case-1", now)
        val rows = store.rows()
        assertEquals(1, rows.size)
        assertEquals(SpendAction.EVAL_V35, rows[0].action)
        assertEquals(2, rows[0].units)
        assertEquals("eval:case-1", rows[0].note)
        val persisted = JSONObject(storage.raw!!).getJSONArray("ledger").getJSONObject(0)
        assertEquals("eval_v35", persisted.getString("action"))
        assertEquals(2, persisted.getInt("units"))
    }

    // ── ① 超预算 ⇒ Blocked ＋ 卡（本周用量＋本轮预计）；② 预算内 ⇒ 放行 ───────

    @Test
    fun `超预算_闸返回Blocked并出卡_含本周用量与本轮预计`() {
        val w = weights()
        val storage = MemoryStorage()
        val store = SpendBudgetStore(storage)
        store.setDailyLimit(4)
        store.setWeeklyLimit(8)
        store.record(SpendAction.IMAGE_GENERATION, w.weightOf(SpendAction.IMAGE_GENERATION), "已画一张", now)
        val before = store.rows()

        val verdict = SpendGate.check(store, w, SpendAction.IMAGE_GENERATION, 1, now, zone)
        assertTrue("超预算必须 Blocked", verdict is SpendVerdict.Blocked)
        val card = (verdict as SpendVerdict.Blocked).card
        assertEquals("预算已用尽", card.title())
        val text = card.text()
        assertTrue("卡上要有本周用量：$text", text.contains("本周已用：4/8 单位"))
        assertTrue("卡上要有本轮预计：$text", text.contains("本轮预计：${w.weightOf(SpendAction.IMAGE_GENERATION)} 单位"))
        assertTrue("卡上要写明动作名", text.contains("图像生成"))
        assertTrue("卡上要写出来源与 asOf", text.contains(w.source) && text.contains(w.asOf))
        assertTrue("拦下不记账：账本一行不多", store.rows() == before)
    }

    @Test
    fun `预算内_放行`() {
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        val verdict = SpendGate.check(store, w, SpendAction.IMAGE_GENERATION, 1, now, zone)
        assertTrue("预算内必须 Allow", verdict is SpendVerdict.Allow)
        assertEquals(w.weightOf(SpendAction.IMAGE_GENERATION).toLong(), verdict.estimate)
    }

    @Test
    fun `周上限卡与日上限卡分得清`() {
        val w = weights()
        val store = SpendBudgetStore(MemoryStorage())
        store.setDailyLimit(100)
        store.setWeeklyLimit(8)
        store.record(SpendAction.EVAL_V35, 6, "本周已用 6", now)
        val verdict = SpendGate.check(store, w, SpendAction.EVAL_V35, 2, now, zone)
        assertTrue(verdict is SpendVerdict.Blocked)
        val card = (verdict as SpendVerdict.Blocked).card
        assertEquals(SpendLimitTier.WEEK, card.tier)
        assertTrue(card.text().contains("本周已用：6/8") && card.text().contains("本轮预计：4"))
        assertTrue(card.text().contains("本周上限不足"))
    }

    // ── ③ 拨盘改上限即时生效；改的是上限，不是记账 ─────────────────────────

    @Test
    fun `改上限即时生效_只改上限不动记账`() {
        val w = weights()
        val storage = MemoryStorage()
        val store = SpendBudgetStore(storage)
        val unit = w.weightOf(SpendAction.VISION_DESCRIBE)
        repeat(4) { store.record(SpendAction.VISION_DESCRIBE, unit, "已发", now) }
        val before = store.rows()
        assertEquals(4, before.size)
        assertEquals("默认日上限 20，4 次共 4 个单位 ⇒ 还放行", true, SpendGate.check(store, w, SpendAction.VISION_DESCRIBE, 1, now, zone) is SpendVerdict.Allow)

        assertEquals(4, store.setDailyLimit(4))
        assertTrue("改成 4 后当场生效（同一实例不重启）", SpendGate.check(store, w, SpendAction.VISION_DESCRIBE, 1, now, zone) is SpendVerdict.Blocked)
        assertEquals("改上限不动记账：行数与内容原样", before, store.rows())

        store.setDailyLimit(20)
        assertTrue("再调高又放行", SpendGate.check(store, w, SpendAction.VISION_DESCRIBE, 1, now, zone) is SpendVerdict.Allow)
        assertEquals("账本仍然原样", before, store.rows())

        val reloaded = SpendBudgetStore(storage)
        assertEquals(20, reloaded.dailyLimit())
        assertEquals("重进（重新读盘）账本还在", before, reloaded.rows())
    }

    @Test
    fun `越界档位夹回合法范围`() {
        val store = SpendBudgetStore(MemoryStorage())
        assertEquals(SpendLimits.MIN_DAILY, store.setDailyLimit(-5))
        assertEquals(SpendLimits.MAX_DAILY, store.setDailyLimit(9999))
        assertEquals(SpendLimits.MIN_WEEKLY, store.setWeeklyLimit(0))
        assertEquals(SpendLimits.MAX_WEEKLY, store.setWeeklyLimit(99999))
    }

    // ── ⑥ 闸默认开、不许自动关；只有用户显式关才关 ─────────────────────────

    @Test
    fun `闸默认开_读坏不自动关_只有用户显式关才关`() {
        val w = weights()
        val broken = MemoryStorage(raw = "这不是 JSON")
        val store = SpendBudgetStore(broken)
        assertTrue("读坏 ⇒ 闸仍然开着（绝不自动关）", store.gateEnabled())
        val over = SpendBudgetStore(MemoryStorage()).apply {
            setDailyLimit(4)
            record(SpendAction.IMAGE_GENERATION, w.weightOf(SpendAction.IMAGE_GENERATION), "已用满", now)
        }
        assertTrue("默认开时超预算被拦", SpendGate.check(over, w, SpendAction.IMAGE_GENERATION, 1, now, zone) is SpendVerdict.Blocked)

        over.setGateEnabled(false)
        assertTrue("用户显式关闭后放行", SpendGate.check(over, w, SpendAction.IMAGE_GENERATION, 1, now, zone) is SpendVerdict.Allow)
        over.record(SpendAction.VISION_DESCRIBE, 1, "关闸也记账", now)
        assertEquals("关闸后账本照记", 2, over.rows().size)

        val storage = MemoryStorage()
        val s2 = SpendBudgetStore(storage)
        s2.setGateEnabled(false)
        assertFalse("显式关闭会落盘", SpendBudgetStore(storage).gateEnabled())
        val missingFlag = MemoryStorage(raw = """{"dailyLimit":4,"weeklyLimit":8,"ledger":[]}""")
        assertTrue("旧账本缺 gateEnabled 字段 ⇒ 默认开", SpendBudgetStore(missingFlag).gateEnabled())
    }

    // ── 摘要读数（689 同源）─────────────────────────────────────────────────

    @Test
    fun `摘要读数_来自同一份账本`() {
        val store = SpendBudgetStore(MemoryStorage())
        store.setDailyLimit(20)
        store.setWeeklyLimit(80)
        store.record(SpendAction.VISION_DESCRIBE, 1, "已发", now)
        val line = store.summaryLine(now, zone, "单位")
        assertEquals("外发花费：本周 1/80 单位（今日 1/20，账 1 行）", line)
    }

    // ── ④ 源码断言：价目/权重只来自 json，代码里不出现价格字面量 ─────────────

    private fun codeOnly(src: String): String =
        src.split("\n").joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

    /** 命中价格字面量的行（注释已剥）。 */
    private fun priceLiteralHits(code: String): List<String> {
        val tokens = listOf("¥", "￥", "人民币", "美元", "单价", "价目", "RMB", "CNY", "USD", "price", "Price", "cost", "Cost")
        val hits = tokens.filter { code.contains(it) }.toMutableList()
        Regex("""\b\d+\.\d+\b""").findAll(code).forEach { hits += it.value }
        Regex(""""(image_generation|vision_describe|eval_v35)"\s*(to|:)\s*\d""").findAll(code).forEach { hits += it.value }
        return hits
    }

    @Test
    fun `源码断言_价目权重只来自json_代码无价格字面量`() {
        val targets = mutableListOf(
            repoFile("src/main/java/com/example/zhengdao/baopu/spend/SpendWeights.kt"),
            repoFile("src/main/java/com/example/zhengdao/baopu/spend/SpendBudget.kt"),
            repoFile("src/main/java/com/example/zhengdao/baopu/spend/SpendBudgetRuntime.kt"),
            repoFile("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetDial.kt"),
            repoFile("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetDialRow.kt"),
            repoFile("src/main/java/com/example/zhengdao/ui/baopu/SpendBudgetCard.kt"),
        )
        targets.forEach { f ->
            assertTrue("找不到源码：${f.path}", f.isFile)
            val hits = priceLiteralHits(codeOnly(f.readText()))
            assertTrue("${f.name} 出现价格字面量/硬编码权重：$hits", hits.isEmpty())
        }
        // 负例自检：门禁函数真能咬住写死的单价与权重 map。
        assertTrue(priceLiteralHits("val price = 0.03").isNotEmpty())
        assertTrue(priceLiteralHits("""val m = mapOf("image_generation" to 4)""").isNotEmpty())

        val weightsSrc = codeOnly(repoFile("src/main/java/com/example/zhengdao/baopu/spend/SpendWeights.kt").readText())
        assertTrue("权重表路径指向随包 json", weightsSrc.contains("baopu/spend/weights.json"))
        assertTrue("parse 校验 source", weightsSrc.contains("\"source\""))
        assertTrue("parse 校验 asOf", weightsSrc.contains("\"asOf\""))
        val budgetSrc = codeOnly(repoFile("src/main/java/com/example/zhengdao/baopu/spend/SpendBudget.kt").readText())
        assertTrue("闸的估算来自权重表", budgetSrc.contains("weights.weightOf(action)"))
        val runtimeSrc = codeOnly(repoFile("src/main/java/com/example/zhengdao/baopu/spend/SpendBudgetRuntime.kt").readText())
        assertTrue("记账单位数来自权重表", runtimeSrc.contains("cur.weights.weightOf(action)"))
        assertNotNull("权重表解析没产出", weights())
    }
}