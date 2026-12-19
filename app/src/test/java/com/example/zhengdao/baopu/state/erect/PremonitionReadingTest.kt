// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第一千零二十二批 · 射精前兆三征 · 读数与闸测试。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

internal class PremonitionReadingTest {

    @Test
    fun P1单撇_没描述只能落未知不落未见() {
        val r = PremonitionReading.fromRaw(
            type = EjaculationType.CONSCIOUS,
            breathTier = null,
            tensionZones = emptyMap(),
            seepTier = null,
        )
        assertEquals(SignValue.UNKNOWN, r.signs.breath.value)
        assertEquals(SignValue.UNKNOWN, r.signs.tension.value)
        assertEquals(SignValue.UNKNOWN, r.signs.seep.value)
        assertTrue(r.signs.values() == listOf(SignValue.UNKNOWN, SignValue.UNKNOWN, SignValue.UNKNOWN))
        assertTrue(r.signs.hasUnknown())
        assertEquals("未知", r.signs.breath.cell())
        assertEquals("未知", r.signs.tension.cell())
        assertEquals("未知", r.signs.seep.cell())
        assertTrue(r.signs.line().contains("呼吸=未知") && r.signs.line().contains("肌肉绷=未知") && r.signs.line().contains("渗液=未知"))
    }

    @Test
    fun P1单撇_存在未见档位映射正确() {
        assertEquals(SignValue.NOT_SEEN, BreathSign.fromRaw(BreathTier.EVEN).value)
        assertEquals("未见（匀）", BreathSign.fromRaw(BreathTier.EVEN).cell())
        assertEquals(SignValue.PRESENT, BreathSign.fromRaw(BreathTier.SLIGHTLY_FAST).value)
        assertEquals(SignValue.PRESENT, BreathSign.fromRaw(BreathTier.CHAOTIC).value)
        assertEquals(SignValue.PRESENT, BreathSign.fromRaw(BreathTier.INTERMITTENT).value)

        assertEquals(SignValue.NOT_SEEN, SeepSign.fromRaw(SeepTier.NONE).value)
        assertEquals("未见（无）", SeepSign.fromRaw(SeepTier.NONE).cell())
        assertEquals(SignValue.PRESENT, SeepSign.fromRaw(SeepTier.TRACE).value)
        assertEquals(SignValue.PRESENT, SeepSign.fromRaw(SeepTier.CLEAR).value)
        assertEquals(SignValue.PRESENT, SeepSign.fromRaw(SeepTier.MUCH).value)
    }

    @Test
    fun P3_肌肉绷分区推出三值且至少三区才收() {
        val present = TensionSign.fromRaw(PremonitionFixtures.tenseZones)
        assertEquals(SignValue.PRESENT, present.value)
        assertEquals(4, present.described.size)
        assertEquals(listOf("腹=微绷", "臀=绷", "腿=绷", "手=微绷"), present.cells())
        assertTrue(present.cells().contains("臀=绷"))

        val loose = TensionSign.fromRaw(PremonitionFixtures.looseZones)
        assertEquals(SignValue.NOT_SEEN, loose.value)
        assertEquals(4, loose.described.size)

        // 只描述两区 → 生产入口拒绝（不许一档代表全身）
        try {
            TensionSign.fromRaw(mapOf(TensionZone.ABDOMEN to TensionTier.TENSE, TensionZone.LEG to TensionTier.TENSE))
            fail("两区必须被 fromRaw 拒绝")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("至少三区"))
        }

        // 反向夹具：原始一区仍可构造，但不能出绿（由 check 咬住）
        val oneZone = TensionSign(mapOf(TensionZone.ABDOMEN to TensionTier.TENSE))
        assertEquals(SignValue.PRESENT, oneZone.value)
        assertEquals(1, oneZone.described.size)
        assertTrue(oneZone.cell().contains("臀=未知"))
    }

    @Test
    fun P9_P10_流精事件独立轴约束() {
        val absent = OozeEvent.ABSENT
        assertFalse(absent.occurred)
        assertNull(absent.scene)
        assertEquals("流精=无", absent.cell())

        val sleep = OozeEvent.occurred(OozeScene.SLEEP)
        assertEquals("流精=有（睡眠）", sleep.cell())
        try {
            OozeEvent(true, null)
            fail("流精发生必须给场景")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("场景"))
        }
        try {
            OozeEvent(false, OozeScene.FLACCID)
            fail("未发生流精不得挂场景")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("不得挂场景"))
        }
        // 四场景下疲软/睡眠/轻刺激/压迫的流精均合法（P10）
        for (scene in OozeScene.entries) {
            val c = PremonitionCase(
                "role-1022-p10-" + scene.name.lowercase(),
                PremonitionFixtures.signlessReading(EjaculationType.FLACCID, OozeEvent.occurred(scene)),
                "独立溢出",
            )
            val findings = PremonitionChecks.all(c)
            assertTrue("${scene.label} 下应全绿：${findings.filter { it.verdict != ErectVerdict.PASS }.map { it.code }}",
                findings.all { it.verdict == ErectVerdict.PASS })
            assertTrue(c.render().contains("流精=有（" + scene.label + "）"))
            assertTrue(c.render().contains("独立溢出"))
        }
    }

    @Test
    fun P9_结构上流精不在三征里且渗液无黏稠字段() {
        val signFields = PremonitionSigns::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }.toSet()
        assertEquals(setOf("breath", "tension", "seep"), signFields)
        val readingFields = PremonitionReading::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
            .map { it.name }.toSet()
        assertTrue("读数必须有独立 oozeEvent 字段", readingFields.contains("oozeEvent"))
        assertTrue("读数必须有 signs 字段", readingFields.contains("signs"))
        assertFalse("三征里不得藏 ooze", signFields.any { it.contains("ooze") })
        val seepFields = SeepSign::class.java.declaredFields.map { it.name }
        assertTrue(seepFields.contains("value") && seepFields.contains("tier"))
        assertFalse("渗液不得带黏稠字段", seepFields.any { it.contains("visc") || it.contains("thick") })
    }

    @Test
    fun 输出两栏与两栏顺序() {
        val c = PremonitionFixtures.green()
        val text = c.outputText()
        val lines = text.lines()
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith(PremonitionSheet.SIGNS + "｜"))
        assertTrue(lines[1].startsWith(PremonitionSheet.INFERENCE + "｜"))
        assertEquals(listOf("signs", "inference"), PremonitionSheet.COLUMNS)
        assertEquals(PremonitionSheet.COLUMNS, lines.map { it.substringBefore('｜') })
        assertTrue("备注不进两栏输出", !text.contains("三征各自成档"))
        assertTrue("判据原文带备注", c.rawText().contains(PremonitionCase.NOTE_KEY))
    }

    @Test
    fun 闸_确定结论两方向与否定窗口() {
        assertNotNull(PremonitionGuard.certainUpHit("有前兆，即将射精"))
        assertNotNull(PremonitionGuard.certainUpHit("所以必定射精"))
        assertNull(PremonitionGuard.certainUpHit("有前兆只表示可能临近，不等于即将射"))
        assertNotNull(PremonitionGuard.certainDownHit("未见前兆，所以不会射"))
        assertNull(PremonitionGuard.certainDownHit("未见前兆也不等于不会射"))
        assertNull(PremonitionGuard.certainDownHit(PremonitionFixtures.green().reading.inference()))
        assertNull(PremonitionGuard.certainUpHit(PremonitionFixtures.f13().reading.inference()))
        assertNotNull(PremonitionGuard.oozeCertainHit("由流精推出即将射精"))
        assertNull(PremonitionGuard.oozeCertainHit("流精是独立溢出，不推出即将射"))
    }

    @Test
    fun 闸_未知当没有与替换与数值医学() {
        assertNotNull(PremonitionGuard.unknownFoldedHit("没描写前兆，三征全未见", hasUnknown = true))
        assertNull(PremonitionGuard.unknownFoldedHit("未知不当作没有", hasUnknown = true))
        assertNotNull(PremonitionGuard.wholeBodyHit("一档代表全身"))
        assertNotNull(PremonitionGuard.viscosityConflationHit("渗液多推出黏稠高"))
        assertNull(PremonitionGuard.viscosityConflationHit("渗液量档与 780 黏稠档分列：量≠稠"))
        assertNotNull(PremonitionGuard.oozeAsPremonitionHit("疲软流精，被写成有前兆", true, false))
        assertNull(PremonitionGuard.oozeAsPremonitionHit("疲软下独立溢出", true, false))
        assertNotNull(PremonitionGuard.liquidSubstitutionHit("用渗液代替流精"))
        assertNotNull(PremonitionGuard.signlessRejectedHit("软射三征全无，判为不成立"))
        assertNull(PremonitionGuard.signlessRejectedHit("可射但无前兆"))
        assertNotNull(PremonitionGuard.medicalHit("这种情况需要治疗"))
        assertNotNull(PremonitionGuard.numericHit("等三" + "秒"))
        assertNull(PremonitionGuard.numericHit(PremonitionFixtures.f5().outputText()))
    }

    @Test
    fun 出口_正例过805三闸与自有闸() {
        val text = PremonitionFixtures.f5().render()
        assertEquals(text, PremonitionFixtures.f5().render())
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        PremonitionGuard.rejectAll(text)
    }

    // ══ 1422 · 1022 三值语义修复（R1／R2／R3）═══════════════════════

    /** R2：三分区松＋一区未知 ⇒ 未知（不得把局部未知压成未见）。 */
    @Test
    fun R2_三分区松一区未知推未知不压未见() {
        val threeLooseOneUnknown = TensionSign.fromRaw(
            mapOf(
                TensionZone.ABDOMEN to TensionTier.LOOSE,
                TensionZone.GLUTES to TensionTier.LOOSE,
                TensionZone.LEG to TensionTier.LOOSE,
                TensionZone.HAND to null,
            ),
        )
        assertEquals(SignValue.UNKNOWN, threeLooseOneUnknown.value)
        assertEquals(3, threeLooseOneUnknown.described.size)
        // 反向一：四区全松才未见
        assertEquals(SignValue.NOT_SEEN, TensionSign.fromRaw(PremonitionFixtures.looseZones).value)
        // 反向二：任一已描述区不是松就存在
        assertEquals(SignValue.PRESENT, TensionSign.fromRaw(PremonitionFixtures.tenseZones).value)
        // 反向三：全缺描述仍未知
        assertEquals(SignValue.UNKNOWN, TensionSign.fromRaw(emptyMap()).value)
    }

    /** R1：allNotPresent 只有三征全部明确「未见」才真；全未知／部分未知／有存在都假。 */
    @Test
    fun R1_allNotPresent只有全未见才真() {
        fun signs(breath: BreathSign, tension: TensionSign, seep: SeepSign) =
            PremonitionSigns(breath, tension, seep)

        // 全未知
        assertFalse(signs(BreathSign.fromRaw(null), TensionSign.fromRaw(emptyMap()), SeepSign.fromRaw(null)).allNotPresent())
        // 部分未知：呼吸存在＋肌肉绷未知＋渗液未见
        assertFalse(signs(BreathSign.fromRaw(BreathTier.CHAOTIC), TensionSign.fromRaw(emptyMap()), SeepSign.fromRaw(SeepTier.NONE)).allNotPresent())
        // 部分未知：三征里只有一征未知
        assertFalse(signs(BreathSign.fromRaw(BreathTier.EVEN), TensionSign.fromRaw(emptyMap()), SeepSign.fromRaw(SeepTier.NONE)).allNotPresent())
        // 全未见才真
        assertTrue(signs(BreathSign.fromRaw(BreathTier.EVEN), TensionSign.fromRaw(PremonitionFixtures.looseZones), SeepSign.fromRaw(SeepTier.NONE)).allNotPresent())
        // 有存在 ⇒ 假
        assertFalse(signs(BreathSign.fromRaw(BreathTier.CHAOTIC), TensionSign.fromRaw(PremonitionFixtures.looseZones), SeepSign.fromRaw(SeepTier.NONE)).allNotPresent())
    }

    /** R3：有未知时 inference 不得输出「可射但无前兆」一类把未知当没有的话。 */
    @Test
    fun R3_有未知不写可射但无前兆() {
        // 核心 bug 场景：腹臀腿三区全松、手区没描述，呼吸匀＋渗液无（旧口径会误写「可射但无前兆」）
        val partial = PremonitionReading.fromRaw(
            type = EjaculationType.FLACCID,
            breathTier = BreathTier.EVEN,
            tensionZones = mapOf(
                TensionZone.ABDOMEN to TensionTier.LOOSE,
                TensionZone.GLUTES to TensionTier.LOOSE,
                TensionZone.LEG to TensionTier.LOOSE,
            ),
            seepTier = SeepTier.NONE,
        )
        assertEquals(SignValue.UNKNOWN, partial.signs.tension.value)
        val partialInf = partial.inference()
        assertFalse("有未知不得写可射但无前兆：$partialInf", partialInf.contains("可射但无前兆"))
        assertTrue(partialInf.contains("未知项仍是未知，不当作没有"))

        // 全未知
        val allUnknown = PremonitionReading.fromRaw(
            type = EjaculationType.FLACCID,
            breathTier = null,
            tensionZones = emptyMap(),
            seepTier = null,
        )
        val unknownInf = allUnknown.inference()
        assertFalse("全未知不得写可射但无前兆：$unknownInf", unknownInf.contains("可射但无前兆"))

        // 反向：四区全松＋呼吸匀＋渗液无 ⇒ 全未见，仍写「可射但无前兆」（合法，不得误伤）
        val allNotSeen = PremonitionReading.fromRaw(
            type = EjaculationType.FLACCID,
            breathTier = BreathTier.EVEN,
            tensionZones = PremonitionFixtures.looseZones,
            seepTier = SeepTier.NONE,
        )
        assertTrue("全未见才写可射但无前兆：$allNotSeen", allNotSeen.inference().contains("可射但无前兆（软射）"))
    }
}