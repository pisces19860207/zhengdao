// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百二十五批 · 判据 R1／R2／R5 的真跑轮：1042 的判定结果**真从 738 尾部出得去**。
// 口径照 995（`ProportionWiringTest`）／1103（`GenitalShapeWiringTest`）：真 722 三行
// （FormFixtures＋BodyReadback）、真 738 管道、真 1095 装配，只换三源夹具。五件事必须当场判得出：
//   · 装了三源 ⇒ 每个已索引角色恰好一行，且逐字等于 1042 的 `line()`（装配层不改字）；
//   · 两源冲突 ⇒ 那一行里 verdict=RED／conflict=1，**不许静默取一**（1042 的 judge 一个字未改）；
//   · 缺一源 ⇒ 只缺该源，其余照出（1095 的粒度经由消费端再核一遍）；
//   · 未装配／读源抛错 ⇒ 一条都不出，与「没有本单」逐字节一致（不许编一份默认外观）；
//   · 一次快照：三个 provider 各只调一次（597 的 readIndex 逐图真解码，逐角色重取就是每轮 N 次重解码）。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.agent.PaletteColor
import com.example.zhengdao.baopu.authz.ActionStepClock
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.portrait.Extent
import com.example.zhengdao.baopu.portrait.PortraitRead
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.PartsSpec
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppearanceReadingRuntimeTest {

    private val role = "alice"

    /** 738 的触发词（与 CalibrationWiringTest 同一枚）。 */
    private val trigger = "一柱擎天"

    private val body: BodyState by lazy { FormFixtures.state(FormFixtures.spec(parts = PartsSpec(absBlocks = 6))) }

    private fun formHeadFraction(): Double = body.frame.ratios.headHeightFrac

    private fun portrait(
        head: Double = formHeadFraction() + 0.004,
        extent: Extent = Extent.FULL,
    ): PortraitRead = PortraitRead(
        width = 800,
        height = 1200,
        aspect = "2:3",
        extent = extent,
        headFraction = head,
        box = null,
        hair = listOf(PaletteColor("#241a14", 0.62)),
        eyes = listOf(PaletteColor("#3b3a20", 0.55)),
        clothing = listOf(PaletteColor("#2f4a6b", 0.48)),
    )

    private fun card(roleId: String = role): CastingCard = CastingCard(
        roleId = roleId,
        profileId = "p1",
        isMain = true,
        values = linkedMapOf("body.frame" to listOf("中")),
    )

    private fun install(
        forms: Map<String, BodyState> = mapOf(role to body),
        cards: Map<String, CastingCard> = mapOf(role to card()),
        portraits: Map<String, PortraitRead> = mapOf(role to portrait()),
    ) {
        AppearanceAssembly.install({ forms }, { cards }, { portraits })
        AppearanceReadingRuntime.install(readings = { AppearanceAssembly.readings() })
    }

    private fun runtimeLines(): List<String> =
        CalibrationWiring.notes(trigger).filter { it.startsWith(AppearanceReadingRuntime.LINE_HEAD) }

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        AppearanceAssembly.resetForTest()
        AppearanceReadingRuntime.resetForTest()
        CastingRuntime.resetForTest()
        ActionStepClock.resetForTest()
        CalibrationWiring.readbackProvider = { BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines }
    }

    @After
    fun tearDown() {
        AppearanceReadingRuntime.detach()
        AppearanceAssembly.resetForTest()
        CastingRuntime.detach()
        CalibrationWiring.resetForTest()
    }

    /** 取一次调用的整块源码（括号配平）；空源码／无调用返回空串，供负例自检。 */
    private fun callBlock(code: String, marker: String): String {
        val start = code.indexOf(marker)
        if (start < 0) return ""
        val open = code.indexOf('(', start)
        if (open < 0) return ""
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) return code.substring(start, i + 1)
                }
            }
        }
        return ""
    }

    /** R1 的机器尺：装配块里两个实参在不在（1158 加 `trace`；负例自检在下面另一条）。 */
    fun wiringGaps(code: String): List<String> {
        val block = callBlock(code, "AppearanceReadingRuntime.install(")
        if (block.isEmpty()) return listOf("没有生产装配调用")
        return listOf("readings =", "trace =").filter { it !in block }
    }

    // ── R1：一条生产调用点（file:行，主链可追）──────────────────────────────

    @Test
    fun R1_生产链路四处锚点都在磁盘上() {
        val runtime = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt").readText()
        assertEquals(
            "生产装配缺实参（只接测试正是 V1）：${wiringGaps(runtime)}",
            emptyList<String>(),
            wiringGaps(runtime),
        )

        val wiring = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationWiring.kt").readText()
        assertTrue("738 尾部没有那条多贡献者出口", "fun addBodyLine(" in wiring)
        assertTrue("notes() 没遍历那条出口", "bodyLineProviders.flatMap" in wiring)

        val runtimeSrc = SrcRoots.find(
            "app/src/main/java/com/example/zhengdao/baopu/state/appearance/AppearanceReadingRuntime.kt",
        ).readText()
        // 1238：出口改成先构造 InjectionLine 再交唯一渲染函数，1042 的 line() 仍是正文唯一来源。
        assertTrue("唯一出口没走 1042 的 line()", "reading.line()" in runtimeSrc)
        assertTrue("回滚位没摘缝", "CalibrationWiring.removeBodyLine(provider)" in runtimeSrc)

        // 主链的另一半：批量读数口一次快照后仍走 1042 的唯一入口。
        val assembly = SrcRoots.find(
            "app/src/main/java/com/example/zhengdao/baopu/state/appearance/AppearanceAssembly.kt",
        ).readText()
        assertTrue("角色集合没走 1095 的三段索引并集", "forms.keys + cards.keys + portraits.keys" in assembly)
        assertTrue("批量口没走 1042 的唯一入口", "appearanceReadingOf(it, snapshot)" in assembly)
        assertTrue("装配层没接批量口", "AppearanceAssembly.readings()" in runtime)
    }

    @Test
    fun R1_1158的trace实参接的是工具审计账_不是空壳() {
        val runtime = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt").readText()
        val block = callBlock(runtime, "AppearanceReadingRuntime.install(")
        assertTrue("生产装配块没找到", block.isNotEmpty())
        assertTrue(
            "1158 病根：trace 没接真实接收者（只留 readings 就是静默降级）",
            "RunLog.log" in block,
        )
        // 负例自检：空壳接收者不许被当成真接收者。
        assertFalse("负例自检：空块不许假红成接了账", "RunLog.log" in callBlock("", "AppearanceReadingRuntime.install("))
        assertFalse("负例自检：只写 trace = { } 不算接账", "RunLog.log" in "AppearanceReadingRuntime.install(trace = { })")
    }

    @Test
    fun R1反例_没装配或少实参必被咬住() {
        assertEquals("无调用不许假绿", listOf("没有生产装配调用"), wiringGaps(""))
        val half = "AppearanceReadingRuntime.install(trace = { })"
        assertEquals("少 readings 必被咬住", listOf("readings ="), wiringGaps(half))
        val noTrace = "AppearanceReadingRuntime.install(readings = { emptyList() })"
        assertEquals("少 trace 正是 1158 的病根，必被咬住", listOf("trace ="), wiringGaps(noTrace))
        val full = "AppearanceReadingRuntime.install(readings = { emptyList() }, trace = { })"
        assertTrue("完整调用不许假红", wiringGaps(full).isEmpty())
    }

    // ── R2：接上之后真的出行，且逐字来自 1042 ────────────────────────────────

    @Test
    fun R2_三源齐_每个角色恰好一行且逐字等于1042的出口() {
        install()
        val reading = AppearanceAssembly.reading(role)
        assertTrue("夹具应出 Present，实际是 $reading", reading is AppearanceReading.Present)
        val notes = CalibrationWiring.notes(trigger)
        println("── 1125 R2 本轮注入口 ──\n" + notes.joinToString("\n"))
        val lines = runtimeLines()
        assertEquals("恰好一行", 1, lines.size)
        assertEquals("装配层不许改字", "${AppearanceReadingRuntime.LINE_HEAD} ${reading.line()}", lines.single())
        assertTrue("722 三行仍在最前", notes.indexOf(lines.single()) >= 3)
        assertTrue(
            "回执里能看见注入的那一行",
            AppearanceReadingRuntime.receiptLines().contains(lines.single()),
        )
    }

    @Test
    fun R2_排在比例块之后_外观卡之前() {
        CastingRuntime.install(cards = { listOf(card()) })
        install()
        val notes = CalibrationWiring.notes(trigger)
        val appearanceAt = notes.indexOfFirst { it.startsWith(CastingRuntime.LINE_HEAD) }
        val readingAt = notes.indexOfFirst { it.startsWith(AppearanceReadingRuntime.LINE_HEAD) }
        assertTrue("两块都得在：$notes", appearanceAt >= 0 && readingAt >= 0)
        assertTrue("读数行排在外观卡之前", readingAt < appearanceAt)
        assertEquals("外观卡仍是本轮最后一段（852 的门禁不许被顶掉）", notes.size - 1, appearanceAt)
    }

    // ── R3：冲突仍判红，消费端不许静默取一 ──────────────────────────────────

    @Test
    fun R3_两源冲突_消费端那一行仍是verdict_RED() {
        val hf = minOf(formHeadFraction() + 0.06, 0.20)
        assertTrue("冲突夹具必须仍在 597 的全身档（≤0.20）", hf <= 0.20)
        install(cards = emptyMap(), portraits = mapOf(role to portrait(head = hf)))
        val field = (AppearanceAssembly.reading(role) as AppearanceReading.Present).of("head_fraction")!!
        assertEquals("1042 的判定不许被本单改成一致", FieldStatus.CONFLICT, field.status)
        assertNull("冲突不许静默取一", field.chosen)

        val line = runtimeLines().single()
        assertTrue("判红没到消费端：$line", "verdict=RED" in line)
        assertTrue("冲突条数没到消费端：$line", "conflict=1" in line)
        assertFalse("不许把冲突写成一致：$line", "head_fraction=AGREED" in line)
    }

    // ── R4：不回填默认值；缺谁只缺谁 ────────────────────────────────────────

    @Test
    fun R4_缺卡_只缺该源且不冒卡字段() {
        install(cards = emptyMap())
        val line = runtimeLines().single()
        assertTrue("只缺卡源：$line", "gap=1" in line)
        assertTrue("形态与立绘照常到：$line", "src=FORM+PORTRAIT" in line)
        assertFalse("缺卡不许留卡字段：$line", "cast.body.frame" in line)
        assertTrue("没冲突就该是 GREEN：$line", "verdict=GREEN" in line)
    }

    @Test
    fun R5_未装配_一条都不出且逐字节一致() {
        install()
        assertTrue("夹具轮本身要有内容，否则这条断言是空的", runtimeLines().isNotEmpty())
        val baseline = CalibrationWiring.notes(trigger)
        AppearanceReadingRuntime.detach()
        AppearanceAssembly.resetForTest()
        assertEquals("只摘缝 ⇒ 零注入", emptyList<String>(), runtimeLines())
        assertEquals(
            "与没有本单逐字节一致",
            baseline.filterNot { it.startsWith(AppearanceReadingRuntime.LINE_HEAD) },
            CalibrationWiring.notes(trigger),
        )
        assertTrue("摘了缝就没有回执", AppearanceReadingRuntime.receiptLines().isEmpty())
    }

    @Test
    fun R5_读源抛错当这一轮没有_不把异常带进主链() {
        install()
        val baseline = CalibrationWiring.notes(trigger)
        AppearanceReadingRuntime.install(readings = { error("读源炸了") })
        assertEquals("抛错 ⇒ 一条都不出", emptyList<String>(), runtimeLines())
        assertEquals(
            "抛错也当没有（722 三行一字不动）",
            baseline.filterNot { it.startsWith(AppearanceReadingRuntime.LINE_HEAD) },
            CalibrationWiring.notes(trigger),
        )
    }

    /** 一次快照：三个 provider 各只调一次（逐角色重取＝每轮 N 次重解码，597 的 readIndex 会真解码）。 */
    @Test
    fun R5_批量读数_三个源各只取一次() {
        var formReads = 0
        var cardReads = 0
        var portraitReads = 0
        AppearanceAssembly.install(
            {
                formReads++
                mapOf(role to body, "bob" to body)
            },
            {
                cardReads++
                mapOf(role to card())
            },
            {
                portraitReads++
                mapOf(role to portrait())
            },
        )
        val readings = AppearanceAssembly.readings()
        assertEquals("两个角色（forms 里有两个）", 2, readings.size)
        assertEquals("形态源只取一次", 1, formReads)
        assertEquals("卡源只取一次", 1, cardReads)
        assertEquals("立绘源只取一次", 1, portraitReads)
        assertEquals("bob 只有形态源", listOf(AppearanceSource.FORM), (readings[1] as AppearanceReading.Present).sources)
    }

    // ── 1158：异常回执接真实接收者 / 不阻断 / 同轮同因只报一次 ───────────────

    @Test
    fun R2_1158_注入异常_账本收到一行回执且逐字是约定文案() {
        val sink = ArrayList<String>()
        AppearanceReadingRuntime.install(
            readings = { error("读源炸了") },
            trace = { sink += it },
        )
        assertEquals("异常仍返空表（读数不编造）", emptyList<AppearanceReading>(), AppearanceReadingRuntime.readings())
        assertEquals(
            "回执行逐字样例（原因取异常类型，不靠可能为空的 message）",
            listOf("[外观读数] 读取失败：IllegalStateException（本轮无外观读数）"),
            sink.toList(),
        )
        assertEquals("内存回执与账本同一行", sink.toList(), AppearanceReadingRuntime.receiptLines())
    }

    @Test
    fun R3_1158_异常不阻断_本轮其余行逐字不动() {
        install()
        val baseline = CalibrationWiring.notes(trigger)
        assertTrue("夹具轮本身要有内容，否则这条断言是空的", baseline.size >= 3)
        AppearanceReadingRuntime.install(
            readings = { error("读源炸了") },
            trace = { },
        )
        val after = CalibrationWiring.notes(trigger)
        assertEquals(
            "异常只拿掉读数行，722 三行与其余块照走",
            baseline.filterNot { it.startsWith(AppearanceReadingRuntime.LINE_HEAD) },
            after,
        )
        assertTrue("本轮仍完成：notes 非空", after.isNotEmpty())
    }

    @Test
    fun R4_1158_同轮同因只报一次_换轮可再报_不同因各报() {
        var kind = "A"
        val sink = ArrayList<String>()
        AppearanceReadingRuntime.install(
            readings = {
                if (kind == "A") error("第一种") else throw IllegalArgumentException("第二种")
            },
            trace = { sink += it },
        )
        repeat(10) { AppearanceReadingRuntime.readings() }
        assertEquals("同轮同因刷 10 次只能留 1 条", 1, sink.size)

        ActionStepClock.beginRound()
        AppearanceReadingRuntime.readings()
        assertEquals("换轮同因可再报一条", 2, sink.size)

        kind = "B"
        repeat(3) { AppearanceReadingRuntime.readings() }
        assertEquals("同轮不同因各报一条", 3, sink.size)
        assertEquals(
            listOf(
                "[外观读数] 读取失败：IllegalStateException（本轮无外观读数）",
                "[外观读数] 读取失败：IllegalStateException（本轮无外观读数）",
                "[外观读数] 读取失败：IllegalArgumentException（本轮无外观读数）",
            ),
            sink.toList(),
        )
    }
}
