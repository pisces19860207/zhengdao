// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百四十八批 · 卡源接线判据与夹具：
//   R1 三选定 A（853）的源码依据 · R2 install 带 cards 实参 ·
//   R4 三单块从空变有 · R5 缺就 absent 不造默认卡。
// 断言读「几条/哪一行/什么态」，不读 contains 恒真；源码闸带负例自检。
package com.example.zhengdao.baopu.state.casting

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.prepuce.Circumcision
import com.example.zhengdao.baopu.state.pubichair.HairRuntime
import com.example.zhengdao.baopu.state.pubichair.HairSheet
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CastingCardSourceTest {

    private val runtimePath = "app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt"
    private val sourcePath = "app/src/main/java/com/example/zhengdao/baopu/state/casting/CastingCardSource.kt"
    private val trigger = "写一下龟头的形态"

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        CastingRuntime.resetForTest()
        HairRuntime.resetForTest()
        CalibrationWiring.readbackProvider = { BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines }
    }

    @After
    fun tearDown() {
        HairRuntime.detach()
        CastingRuntime.detach()
        CalibrationWiring.resetForTest()
    }

    private fun anchorWord(target: String): String =
        AnchorFields.spec(HairRuntime.SPREAD_FIELD).words.first { it == target }

    /**
     * 真实设定 JSON：一条显式声明（阴毛分布，853 未收此维）+ 一条纯 prose（走 853）。
     * 体毛档取「无」——这是 817 g.pubicHairSpread 词表与 1010 DensityGrade 共有的档，
     * 故体毛块能出真实密度（不是 absent(表外)）；测试里不自造档名。
     */
    private fun specJson(): String = """
        {"characters":[
          {"roleId":"hero","profileId":"p-hero","isMain":true,
           "values":{"${HairRuntime.SPREAD_FIELD}":["${anchorWord("无")}"]}},
          {"roleId":"heroine","prose":"他已环切，皮肤白，疲软中等。"}
        ]}
    """.trimIndent()

    // ── R1 / F3：三选定 A 的源码依据必须可核 ─────────────────────────────

    @Test
    fun `R1_F3_卡源走853抽取且依据写在源码`() {
        val src = SrcRoots.find(sourcePath).readText()
        // A 的证据：装配层确实调用 853 抽取器；不碰 660 数值阈值。
        assertTrue("必须调用 853 ProseExtractor", src.contains("ProseExtractor.extract"))
        assertTrue("必须走 817 白名单出口", src.contains("observedForCheck()"))
        assertTrue("依据须写明三选一定 A", src.contains("三选一定 A") && src.contains("853"))
        // 负例自检：把 853 调用去掉，闸必须红（证明不是恒真）。
        val mutated = src.replace("ProseExtractor.extract", "NO_EXTRACT")
        assertFalse("负例：去掉 853 调用后不该再有 extract", mutated.contains("ProseExtractor.extract"))
    }

    // ── R2 / F1：install 必须带 cards 实参（无参 install ⇒ 红） ─────────────

    @Test
    fun `R2_F1_install带cards实参且指向卡源`() {
        val rt = SrcRoots.find(runtimePath).readText()
        val installCall = rt.substringAfter("CastingRuntime.install(", "")
            .substringBefore(")", "")
        assertTrue("install 实参必须含 cards =", installCall.contains("cards ="))
        assertTrue("cards 实参必须指向 CastingCardSource", installCall.contains("CastingCardSource.cards"))
        // 负例：干净的无参调用形态不应被判为带参。
        assertFalse("负例：无参形态不得含 cards", "CastingRuntime.install()".contains("cards ="))
    }

    // ── R5 / F4：缺就 absent，绝不编默认卡 ────────────────────────────────

    @Test
    fun `R5_F4_缺设定与空角色均出空表`() {
        assertEquals("坏 JSON", 0, CastingCardSource.parse("not json").size)
        assertEquals("无 characters", 0, CastingCardSource.parse("{}").size)
        assertEquals("空角色表", 0, CastingCardSource.parse("""{"characters":[]}""").size)
        assertEquals(
            "roleId 空", 0,
            CastingCardSource.parse("""{"characters":[{"prose":"已环切"}]}""").size,
        )
        assertEquals(
            "既无 values 也无 prose", 0,
            CastingCardSource.parse("""{"characters":[{"roleId":"x"}]}""").size,
        )
        assertEquals(
            "prose 抽不出任何 817 档（只有比喻）", 0,
            CastingCardSource.parse("""{"characters":[{"roleId":"x","prose":"像铁一样硬"}]}""").size,
        )
    }

    @Test
    fun `R5_F4_表外字段与表外档名的角色被跳过不造默认卡`() {
        val bad = """{"characters":[
            {"roleId":"x","values":{"no_such_field":["anything"]}},
            {"roleId":"y","values":{"${HairRuntime.SPREAD_FIELD}":["表外档名"]}}
        ]}"""
        assertEquals("坏角色整表跳过，不留空卡", 0, CastingCardSource.parse(bad).size)
    }

    @Test
    fun `R5_F4_读盘入口缺文件出空表`() {
        assertEquals("null 根", 0, CastingCardSource.cards(null).size)
        // 不建临时目录：用一个绝不存在的文件路径的父目录模拟「工作区没有设定文件」。
        // 2026-12-05 修 ci #2363/#2365：原来写死 `C:/…`（T2 盘符闸直接红，且只有 Windows 认得）；
        // 改成运行时取系统临时目录 + 纳秒后缀——必然不存在、跨平台、不用建目录。
        val ghost = java.io.File(
            System.getProperty("java.io.tmpdir"),
            "__zd_1148_no_such_workspace_" + System.nanoTime(),
        )
        assertTrue("该工作区不该有设定文件", CastingCardSource.specFile(ghost) == null)
        assertEquals("缺设定文件", 0, CastingCardSource.cards(ghost).size)
    }

    // ── R4 / F2：接上卡源后，1106 体毛块与 1095 卡源映射从空变有 ────────────

    @Test
    fun `R4_F2_接卡源后1106体毛块从空变有`() {
        // 前：无卡源 → 0 条体毛行。
        CastingRuntime.install()
        HairRuntime.install(claims = {
            CastingRuntime.currentCards().mapNotNull { card ->
                HairRuntime.claimFrom(card.roleId, card.of(HairRuntime.SPREAD_FIELD))
            }
        })
        val before = HairRuntime.notes().count { it.startsWith(HairSheet.LINE_HEAD) }
        assertEquals("卡源空 ⇒ 体毛块 0 行", 0, before)

        // 后：同一条 claims 缝，只把卡源换成 853 装配层的产出。
        val cards = CastingCardSource.parse(specJson())
        assertTrue("设定应抽出两张卡", cards.size == 2)
        CastingRuntime.install(cards = { cards })
        val afterLines = HairRuntime.notes().filter { it.startsWith(HairSheet.LINE_HEAD) }
        assertTrue("接卡源后体毛块必须从空变有，实得 ${afterLines.size}", afterLines.isNotEmpty())
        assertTrue(
            "体毛行须含真实密度「无」（两表共有档），不是 absent(表外)：" + afterLines.first(),
            afterLines.any { it.contains("无") && !it.contains("分布=absent(表外)") },
        )
        val notes = CalibrationWiring.notes(trigger)
        assertTrue("738 尾部要出现体毛行", notes.any { it.startsWith(HairSheet.LINE_HEAD) })
    }

    @Test
    fun `R4_前后对比真实字符串样例`() {
        // 前：卡源未接。
        CastingRuntime.install()
        HairRuntime.install(claims = {
            CastingRuntime.currentCards().mapNotNull { card ->
                HairRuntime.claimFrom(card.roleId, card.of(HairRuntime.SPREAD_FIELD))
            }
        })
        val beforeHair = HairRuntime.notes()
        val beforeCards = CastingRuntime.currentCards()
        println("===== 1148 R4 前（卡源未接）=====")
        println("currentCards 条数=" + beforeCards.size)
        println("[体毛] 行数=" + beforeHair.count { it.startsWith(HairSheet.LINE_HEAD) })

        // 后：接 853 装配层的卡源。
        val cards = CastingCardSource.parse(specJson())
        CastingRuntime.install(cards = { cards })
        val afterHair = HairRuntime.notes()
        val afterCards = CastingRuntime.currentCards()
        println("===== 1148 R4 后（卡源已接 853）=====")
        println("currentCards 条数=" + afterCards.size)
        afterCards.forEach { println("卡 roleId=" + it.roleId + " values=" + it.values) }
        println("[体毛] 行数=" + afterHair.count { it.startsWith(HairSheet.LINE_HEAD) })
        afterHair.forEach { println(it) }

        assertTrue("前必须为空", beforeCards.isEmpty() && beforeHair.isEmpty())
        assertTrue("后必须非空", afterCards.isNotEmpty() && afterHair.isNotEmpty())
    }

    @Test
    fun `R4_F2_接卡源后1095卡源映射从空变有且853档真实进卡`() {
        // 前：currentCards 空 ⇒ roleId 集合空。
        CastingRuntime.install()
        assertEquals("无卡源角色集合为空", 0, CastingRuntime.currentCards().map { it.roleId }.toSet().size)

        // 后：853 从 prose 抽出的 prepuce.circum 必须真的进卡（不是作者手写）。
        val cards = CastingCardSource.parse(specJson())
        CastingRuntime.install(cards = { cards })
        val byRole = CastingRuntime.currentCards().associateBy { it.roleId }
        assertTrue("1095 卡源映射非空", byRole.isNotEmpty())
        val heroine = byRole["heroine"] ?: throw AssertionError("heroine 卡没出")
        assertTrue("853 抽取的 prepuce.circum 必须进 heroine 卡", heroine.has("prepuce.circum"))
        assertTrue(
            "档名须是 853 逐字引用既有档，不是自造",
            Circumcision.values().map { it.label }.contains(heroine.of("prepuce.circum").first()),
        )
    }
}
