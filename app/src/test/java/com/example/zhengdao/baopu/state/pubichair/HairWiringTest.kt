// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零六批 · 判据①②③④：体毛结论真的被送出去了。
// 口径：真轮——真 722 三行（FormFixtures＋BodyReadback）、真 738 管道、真 852 卡、真 1010 判据；
// 只换卡里写了什么词。断言一律读「第几条／哪一行／什么档」，不读 contains 恒真。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.casting.CastingRuntime
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.readback.BodyReadback
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HairWiringTest {

    @Before
    fun setUp() {
        CalibrationWiring.resetForTest()
        HairRuntime.resetForTest()
        CastingRuntime.resetForTest()
        CalibrationWiring.readbackProvider = { BodyReadback.render(FormFixtures.state(), FormFixtures.anatomy).lines }
    }

    @After
    fun tearDown() {
        HairRuntime.detach()
        CastingRuntime.detach()
        CalibrationWiring.resetForTest()
    }

    private fun hairLines(): List<String> =
        CalibrationWiring.notes(TRIGGER).filter { it.startsWith(HairSheet.LINE_HEAD) }

    /** 747 锚定词表里「阴毛·分布」那一栏的逐字词（测试里不自造档名）。 */
    private fun anchorWord(target: String): String =
        AnchorFields.spec(HairRuntime.SPREAD_FIELD).words.first { it == target }

    /** 852 夹具同口径的一张最小卡：只填阴毛分布在册词。 */
    private fun hairCard(role: String, word: String): CastingCard = CastingCard(
        roleId = role,
        profileId = "profile-$role",
        isMain = true,
        values = mapOf(HairRuntime.SPREAD_FIELD to listOf(anchorWord(word))),
    )

    /** 与 BaopuRuntime 装配点**同一段 lambda**：卡 → 断言（不是另写一套取数）。 */
    private fun installFromCards() = HairRuntime.install(
        claims = {
            CastingRuntime.currentCards().mapNotNull { card ->
                HairRuntime.claimFrom(card.roleId, card.of(HairRuntime.SPREAD_FIELD))
            }
        },
    )

    // ── 判据② 「只接测试」当场红：不装缝就没有行，卸缝与没有本单逐字节一致 ──────────

    @Test
    fun `判据二_未装配时一条体毛行都不出`() {
        val notes = CalibrationWiring.notes(TRIGGER)
        assertEquals("722 三行原样，一行都不多", 3, notes.size)
        assertTrue("未装配不该有体毛行", notes.none { it.startsWith(HairSheet.LINE_HEAD) })
        assertEquals("未装配时块为空表", 0, HairRuntime.notes().size)
    }

    @Test
    fun `判据二_装了缝但卡源为空_与没有本单逐字节一致`() {
        val before = CalibrationWiring.notes(TRIGGER)
        installFromCards()
        val after = CalibrationWiring.notes(TRIGGER)
        assertEquals("未绑卡源 ⇒ 空表 ⇒ 逐字节一致", before, after)
        assertEquals("回执也不该多出一行", 0, HairRuntime.receiptLines().size)
    }

    @Test
    fun `判据二_卸缝后回到没有本单的样子`() {
        CastingRuntime.install(cards = { listOf(hairCard("hero", "无")) })
        installFromCards()
        assertEquals("装了就该出 1 行", 1, hairLines().size)
        HairRuntime.detach()
        assertEquals("卸缝后体毛行归零", 0, hairLines().size)
        assertTrue("卸缝后回执清空", HairRuntime.receiptLines().isEmpty())
    }

    // ── 判据① 结论真的送到了注入位（一条真链：卡 → 断言 → 档名行）─────────────────

    @Test
    fun `判据一_卡里声明了分布_注入位出一行且不抢外观卡的末段`() {
        CastingRuntime.install(cards = { listOf(hairCard("hero", "无")) })
        installFromCards()
        val notes = CalibrationWiring.notes(TRIGGER)
        println("── 1106 判据① 本轮注入口 ──\n" + notes.joinToString("\n"))
        assertEquals("恰好一行体毛行", 1, hairLines().size)
        val hairAt = notes.indexOfFirst { it.startsWith(HairSheet.LINE_HEAD) }
        val castingAt = notes.indexOfFirst { it.startsWith(CastingRuntime.LINE_HEAD) }
        assertTrue("两块都得在", hairAt >= 0 && castingAt >= 0)
        assertTrue("体毛块排在外观卡之前", hairAt < castingAt)
        assertEquals("外观卡仍是本轮最后一段（852 的门禁不许被顶掉）", notes.size - 1, castingAt)
        assertTrue("回执里能看见写前那一行", HairRuntime.receiptLines().any { it.startsWith("${HairRuntime.TRACE_TAG} 写前 ") })
    }

    @Test
    fun `判据一_上下文只给档_判据代码只进只读回执`() {
        CastingRuntime.install(cards = { listOf(hairCard("hero", "无")) })
        installFromCards()
        val lines = CalibrationWiring.notes(TRIGGER)
        assertTrue("上下文里不许出现判据代码（912：对外只给档）", lines.none { it.contains("H-S") })
        assertFalse("体毛行本身也不许带判据代码", hairLines().any { it.contains("H-S") })
        val findings = HairRuntime.findingsOf("hero")
        assertTrue("只读回执里必须有结论", findings.isNotEmpty())
        assertEquals("结论落在 1010 自己的代码上", HairChecks.S1_COMPLETE, findings.first().code)
        assertNotNull("三态合成也要落回执", HairRuntime.verdictOf("hero"))
    }

    // ── 判据③ 只认逐字档名：不建第二张对应表、不猜 747 与 1010 的对应 ──────────────

    @Test
    fun `判据三_四档逐字各出一例`() {
        DensityGrade.entries.forEach { grade ->
            val pair = HairRuntime.claimFrom("hero", listOf(grade.label))
            assertNotNull("1010 的原档名必须直接认：${grade.label}", pair)
            val line = HairSheet.line(pair!!.second)
            assertTrue("档名要逐字写进体毛行：${line}", line.contains("分布=" + grade.label))
        }
    }

    @Test
    fun `判据三_747的其它词一律表外_不改写成1010的档`() {
        // 747 的分布表是「浓密／适中／稀疏／无／倒三角」；1010 的闭集是「无／稀／中／密」。
        // 两表不同名，747 §九 标 ○ 待核 ⇒ 本单只逐字认档，其余一律 absent(表外)，不猜对应。
        listOf("浓密", "适中", "稀疏", "倒三角").forEach { word ->
            val pair = HairRuntime.claimFrom("hero", listOf(anchorWord(word)))
            assertNotNull(pair)
            val line = HairSheet.line(pair!!.second)
            assertTrue("表外写法不许被改写成 1010 的档：$word → $line", line.contains("分布=absent(表外)"))
        }
    }

    @Test
    fun `判据三_表外要红在S11上_不是静默放过`() {
        CastingRuntime.install(cards = { listOf(hairCard("hero", "浓密")) })
        installFromCards()
        CalibrationWiring.notes(TRIGGER)
        val codes = HairRuntime.findingsOf("hero").map { it.code }
        assertTrue("表外必须红 S11：$codes", HairChecks.S11_OFF_TABLE in codes)
        assertTrue("三件不齐仍要红 S1：$codes", HairChecks.S1_COMPLETE in codes)
        assertEquals("一红顶万绿", Verdict.DENY, HairRuntime.verdictOf("hero"))
    }

    @Test
    fun `判据三_一条词都没声明就一个字都不给`() {
        assertNull("空词表不许造断言（缺就报缺）", HairRuntime.claimFrom("hero", emptyList()))
        assertNull("空角色不许造断言", HairRuntime.claimFrom("  ", listOf("无")))
        // 卡上没写阴毛字段的角色，一条行都不该有
        CastingRuntime.install(
            cards = {
                listOf(
                    CastingCard(
                        roleId = "quiet",
                        profileId = "profile-quiet",
                        isMain = false,
                        values = mapOf("face.shape" to listOf(AnchorFields.spec("face.shape").words.first())),
                    ),
                )
            },
        )
        installFromCards()
        assertEquals("没声明阴毛的角色不出体毛行", 0, hairLines().size)
    }

    // ── 判据④ 同输入两跑逐字一致 ─────────────────────────────────────────────

    @Test
    fun `判据四_同输入两跑逐字一致`() {
        CastingRuntime.install(cards = { listOf(hairCard("hero", "无"), hairCard("second", "倒三角")) })
        installFromCards()
        val first = CalibrationWiring.notes(TRIGGER)
        val second = CalibrationWiring.notes(TRIGGER)
        assertEquals("两跑必须逐字一致", first, second)
        assertEquals("两个角色各一行", 2, hairLines().size)
    }

    private companion object {
        const val TRIGGER = "写一下龟头的形态"
    }
}
