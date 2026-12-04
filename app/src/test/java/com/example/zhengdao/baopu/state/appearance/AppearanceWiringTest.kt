// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九十五批 · 三源装配注入的行为测试：缺哪源缺哪源、冲突仍判红、缺省口不放宽。
// 夹具口径同 1042：形态用 815 自己的 FormFixtures，卡与立绘直接构造真实类型，
// 全身取景的头高占比守 ≤0.20，冲突夹具仍在 597 的全身档内。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.agent.PaletteColor
import com.example.zhengdao.baopu.portrait.Extent
import com.example.zhengdao.baopu.portrait.PortraitRead
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.PartsSpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceWiringTest {

    private val role = "alice"

    /** 815 全链只跑一次（docs/facts 两张表解析不便宜）。 */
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
        eyes = listOf(PaletteColor("#3b2a20", 0.55)),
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
    ) = AppearanceAssembly.install({ forms }, { cards }, { portraits })

    private fun read(): AppearanceReading.Present {
        val reading = AppearanceAssembly.reading(role)
        assertTrue("装配后应出读数，实际是 $reading", reading is AppearanceReading.Present)
        return reading as AppearanceReading.Present
    }

    @After
    fun reset() = AppearanceAssembly.resetForTest()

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

    // ── R1：三段注入点各自有 file:片段，且机器回查得到 ────────────────────────

    @Test
    fun R1_三段索引锚点片段逐条对得上磁盘() {
        assertEquals("恰好三段索引，不多不少", 3, AppearanceAssembly.INDEX_ANCHORS.size)
        val bad = ArrayList<String>()
        for (a in AppearanceAssembly.INDEX_ANCHORS) {
            bad.addAll(ContentAnchor.violationsOf(a.file, a.anchor))
        }
        assertTrue("三段索引锚点对不上磁盘（片段缺失或重复才改表）：$bad", bad.isEmpty())
        assertEquals(
            "三段索引必须覆盖三源",
            setOf(AppearanceSource.FORM, AppearanceSource.CASTING, AppearanceSource.PORTRAIT),
            AppearanceAssembly.INDEX_ANCHORS.map { it.source }.toSet(),
        )
    }

    @Test
    fun R1_生产装配一次接满三段索引() {
        val names = setOf("forms =", "cards =", "portraits =")
        val block = callBlock(
            SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt").readText(),
            "AppearanceAssembly.install(",
        )
        assertEquals("生产装配缺一源（只接一源正是 V1）：$block", names, names.filter { it in block }.toSet())
        assertTrue("负例自检：无调用不许假红成有调用", callBlock("", "AppearanceAssembly.install(").isEmpty())
        val forged = "AppearanceAssembly.install(forms = {}, cards = {})"
        assertEquals("负例自检：少一段必被咬住", setOf("forms =", "cards ="), names.filter { it in forged }.toSet())
    }

    @Test
    fun R1_三源都接上_缺源清单为空且各源字段就位() {
        install()
        val reading = read()
        assertTrue("三源都到了不该有 gap：${reading.gaps}", reading.gaps.isEmpty())
        assertEquals("到了三个源", 3, reading.sources.size)
        assertEquals(AppearanceSource.FORM, reading.of("height_cm")?.chosen?.source)
        assertEquals(AppearanceSource.CASTING, reading.of("cast.body.frame")?.chosen?.source)
        assertEquals(AppearanceSource.PORTRAIT, reading.of("portrait.extent")?.chosen?.source)
        assertEquals(AppearanceVerdict.GREEN, reading.verdict)
    }

    // ── R2／R3：三源齐 / 两源 / 一源，缺谁只缺谁 ──────────────────────────────

    @Test
    fun R2_缺卡_形态与立绘照常出() {
        install(cards = emptyMap())
        val reading = read()
        assertEquals("只缺卡源", listOf(AppearanceSource.CASTING), reading.gaps.map { it.source })
        assertEquals(
            "其余两源照常到",
            listOf(AppearanceSource.FORM, AppearanceSource.PORTRAIT),
            reading.sources,
        )
        assertNotNull("形态字段照出", reading.of("height_cm"))
        assertNotNull("立绘字段照出", reading.of("portrait.extent"))
        assertNull("缺卡不许留卡字段", reading.of("cast.body.frame"))
        assertEquals(AppearanceVerdict.GREEN, reading.verdict)
    }

    @Test
    fun R2_缺形态_卡与立绘照常出() {
        install(forms = emptyMap())
        val reading = read()
        assertEquals("只缺形态源", listOf(AppearanceSource.FORM), reading.gaps.map { it.source })
        assertEquals(AppearanceSource.CASTING, reading.of("cast.body.frame")?.chosen?.source)
        assertEquals(AppearanceSource.PORTRAIT, reading.of("portrait.extent")?.chosen?.source)
        assertNull("缺形态不许留身高", reading.of("height_cm"))
        assertEquals("立绘单源自己出头高占比", FieldStatus.SINGLE, reading.of("head_fraction")?.status)
    }

    @Test
    fun R2_缺立绘_形态与卡照常出() {
        install(portraits = emptyMap())
        val reading = read()
        assertEquals("只缺立绘源", listOf(AppearanceSource.PORTRAIT), reading.gaps.map { it.source })
        assertNotNull("形态字段照出", reading.of("height_cm"))
        assertNotNull("卡字段照出", reading.of("cast.body.frame"))
        assertNull("缺立绘不许留立绘字段", reading.of("portrait.extent"))
        assertEquals("形态单源自己出头高占比", FieldStatus.SINGLE, reading.of("head_fraction")?.status)
    }

    @Test
    fun R2_只接一源仍出读数且另两源各留理由() {
        install(cards = emptyMap(), portraits = emptyMap())
        val onlyForm = read()
        assertEquals(listOf(AppearanceSource.FORM), onlyForm.sources)
        assertEquals("另两源都要留理由", 2, onlyForm.gaps.size)
        assertNotNull(onlyForm.of("height_cm"))

        install(forms = emptyMap(), portraits = emptyMap())
        val onlyCard = read()
        assertEquals(listOf(AppearanceSource.CASTING), onlyCard.sources)
        assertEquals(2, onlyCard.gaps.size)
        assertNotNull(onlyCard.of("cast.body.frame"))

        install(forms = emptyMap(), cards = emptyMap())
        val onlyPortrait = read()
        assertEquals(listOf(AppearanceSource.PORTRAIT), onlyPortrait.sources)
        assertEquals(2, onlyPortrait.gaps.size)
        assertNotNull(onlyPortrait.of("portrait.extent"))
    }

    @Test
    fun R3_缺源理由非空且指名角色与源() {
        install(cards = emptyMap())
        val gap = read().gaps.single()
        assertEquals(AppearanceSource.CASTING, gap.source)
        assertTrue("缺源理由不许空", gap.reason.isNotBlank())
        assertTrue("理由要指名角色：${gap.reason}", gap.reason.contains(role))
        assertTrue("理由要指名源：${gap.reason}", gap.reason.contains("外观卡"))
    }

    // ── R4／R5：接上不许放宽；全缺才 Absent；不许默认值补洞 ─────────────────────

    @Test
    fun R4_接线后两源冲突仍判红_不静默取一() {
        val hf = minOf(formHeadFraction() + 0.06, 0.20)
        assertTrue("冲突夹具必须仍在 597 的全身档（≤0.20）", hf <= 0.20)
        install(cards = emptyMap(), portraits = mapOf(role to portrait(head = hf)))
        val reading = read()
        val field = reading.of("head_fraction")!!
        assertEquals("接上了也不许把冲突改成一致", FieldStatus.CONFLICT, field.status)
        assertNull("冲突不许静默取一", field.chosen)
        assertEquals(AppearanceVerdict.RED, reading.verdict)
        assertTrue("理由要带形态侧 file:行：${field.reason}", field.reason.contains("BodyFrame.kt:"))
        assertTrue("理由要带立绘侧 file:行：${field.reason}", field.reason.contains("PortraitFeatures.kt:"))
        assertNotNull("判红不等于整份作废", reading.of("height_cm"))
    }

    @Test
    fun R5_全缺才Absent_逐源写明理由() {
        install(forms = emptyMap(), cards = emptyMap(), portraits = emptyMap())
        val reading = AppearanceAssembly.reading(role)
        assertTrue("三源全缺才走 Absent，实际是 $reading", reading is AppearanceReading.Absent)
        val reason = (reading as AppearanceReading.Absent).reason
        assertTrue("理由要点名形态源：$reason", reason.contains("形态源"))
        assertTrue("理由要点名卡源：$reason", reason.contains("外观卡源"))
        assertTrue("理由要点名立绘源：$reason", reason.contains("立绘源"))
    }

    @Test
    fun R5_缺源不许拿别的源或默认值补洞() {
        install(cards = emptyMap(), portraits = emptyMap())
        assertNull("没接卡就不该冒出卡字段", read().of("cast.body.frame"))
        install(forms = emptyMap(), portraits = emptyMap())
        assertNull("没接形态就不该冒出身高", read().of("height_cm"))
        install(portraits = emptyMap())
        assertNull("没接立绘就不该冒出立绘字段", read().of("portrait.extent"))
    }

    @Test
    fun R6_未装配时缺省口仍是1042的三条未接线理由() {
        AppearanceAssembly.resetForTest()
        val reading = appearanceReadingOf(role)
        assertTrue("1042 的缺省口没被本单改动", reading is AppearanceReading.Absent)
        val reason = (reading as AppearanceReading.Absent).reason
        assertTrue(reason.contains(AppearanceSupplies.UNWIRED_FORM))
        assertTrue(reason.contains(AppearanceSupplies.UNWIRED_CASTING))
        assertTrue(reason.contains(AppearanceSupplies.UNWIRED_PORTRAIT))
    }

    // ── 1128 · 内容锚：R 号是 1128 派工单的判据号（不是 1095 的）────────────────
    //
    // 拿真文件在内存里改，老口径／新口径各判一次。同一条锚点上三种改动、三种结论：
    //   锚点上方插 9 行（1103 事故）  老口径红（假红）   新口径绿
    //   删掉锚点行                   老口径红           新口径红
    //   锚点行原样再来一行           老口径绿（看不见） 新口径红

    /** 1103 当年加进 CalibrationAssembly.kt 的 9 行，逐字（32eb1fba6：1 import＋6 行注释＋1 装配＋1 reset）。 */
    private val lines1103Added = listOf(
        "import com.example.zhengdao.baopu.state.bodyparts.GenitalShapeRuntime",
        "        // 1103：867 的下体形状结论进写作上下文——挂在 738 尾部同一片追加段（比例块之后、外观卡之前）。",
        "        // 块源今天**没有真源**，所以这里如实不绑（与 852 `CastingRuntime.install()` 无参同一种写法）。",
        "        // 为什么不是\"顺手编一个块\"：① 660 的 身体.json 只吃身高／体重／体脂／肌肉／肩峰／皮肤，",
        "        // 没有下体七档；② 852 的卡源在生产上未绑；③ 920／810／939 有档位却没有\"连续量→档\"的",
        "        // 换算表（747 明确：阈值不许猜）。而 867 的块七字段全必填、不许默认身子。",
        "        // ⇒ 本层宁可一声不出，也不替人认领一具身子。真源落地时只改这一个实参（同 852 先例）。",
        "        GenitalShapeRuntime.install()",
        "        GenitalShapeRuntime.resetForTest()",
    )

    private val formAnchor: IndexAnchor
        get() = AppearanceAssembly.INDEX_ANCHORS.single { it.source == AppearanceSource.FORM }

    @Test
    fun 内容锚R3_插入1103那九行_内容锚仍过() {
        for (a in AppearanceAssembly.INDEX_ANCHORS) {
            val original = SrcRoots.find(a.file).readText()
            val pinned = ContentAnchor.lineOf(original, a.anchor)
            val shifted = ContentAnchor.insertAbove(original, a.anchor, lines1103Added)
            assertEquals("${a.source.cn} 夹具必须真的把锚点整九行顶下去", pinned + 9, ContentAnchor.lineOf(shifted, a.anchor))
            val old = ContentAnchor.oldLineViolations(shifted, pinned, a.anchor)
            assertTrue("${a.source.cn} 老口径在这条必红（夹具没咬住病根）：$old", old.isNotEmpty())
            val verdict = ContentAnchor.violations(shifted, a.anchor)
            assertTrue("${a.source.cn} 新口径插入九行不许红：$verdict", verdict.isEmpty())
        }
    }

    @Test
    fun 内容锚R1_真文件里删掉锚点行_新老口径都红() {
        val a = formAnchor
        val original = SrcRoots.find(a.file).readText()
        val deleted = ContentAnchor.removeLine(original, a.anchor)
        val bad = ContentAnchor.violations(deleted, a.anchor)
        assertEquals("删了锚点必须红：$bad", listOf("没找到锚点片段「${a.anchor}」"), bad)
        val old = ContentAnchor.oldLineViolations(deleted, ContentAnchor.lineOf(original, a.anchor), a.anchor)
        assertTrue("老口径同样红——这一类两个口径结论相同：$old", old.isNotEmpty())
    }

    @Test
    fun 内容锚R4_真文件里锚点行原样重复_只有新口径红() {
        val a = formAnchor
        val original = SrcRoots.find(a.file).readText()
        val pinned = ContentAnchor.lineOf(original, a.anchor)
        val twice = ContentAnchor.insertAbove(original, a.anchor, listOf(original.lines()[pinned - 1]))
        val bad = ContentAnchor.violations(twice, a.anchor)
        assertTrue("锚点行重复必须红：$bad", bad.any { it.contains("出现 2 次") })
        assertTrue(
            "老口径看不见第二处（这正是新口径收紧的地方）：${ContentAnchor.oldLineViolations(twice, pinned, a.anchor)}",
            ContentAnchor.oldLineViolations(twice, pinned, a.anchor).isEmpty(),
        )
    }
}
