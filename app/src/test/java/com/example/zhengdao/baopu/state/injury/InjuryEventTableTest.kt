// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十八批 · 行为判据：机制×部位×强度表可查、强度单调、睾丸≠阴囊、
// 长期痕迹三值、恢复必然、深浅只升痕迹、疼痛性质×强度正交、727 换算、机制差异、确定性。
// 零写盘（只读 JSON 与纯函数），水位不受影响。
package com.example.zhengdao.baopu.state.injury

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InjuryEventTableTest {

    private fun anatomyJson(): List<Pair<String, String>> {
        val candidates = listOf(
            File("docs/facts/anatomy-zones.json"),
            File("../docs/facts/anatomy-zones.json"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("找不到 anatomy-zones.json，试过：${candidates.joinToString { it.path }}")
        val text = file.readText()
        val ids = Regex("\"zone_id\"\\s*:\\s*\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toList()
        val names = Regex("\"name\"\\s*:\\s*\"([^\"]+)\"").findAll(text).map { it.groupValues[1] }.toList()
        return ids.zip(names)
    }

    @Test
    fun `判据一_七机制十三区三强度共273格可查且与十三区真源一致`() {
        assertEquals(7, InjuryMechanism.COUNT)
        assertEquals(7, InjuryMechanism.entries.size)
        assertEquals(13, InjuryZone.COUNT)
        assertEquals(13, InjuryZone.entries.size)
        assertEquals(3, InjuryIntensity.COUNT)
        assertEquals(273, InjuryTable.rows().size)
        assertEquals(273, InjuryTable.rows().map { Triple(it.mechanism, it.zone, it.intensity) }.distinct().size)

        val expectedMechanisms = listOf(
            "钝击", "挤压", "扭转·牵拉", "摩擦·擦伤", "热（烫/冻）", "化学刺激", "撕裂/裂伤",
        )
        assertEquals(expectedMechanisms, InjuryMechanism.entries.map { it.label })

        val jsonZones = anatomyJson()
        assertEquals(13, jsonZones.size)
        assertEquals(jsonZones, InjuryZone.entries.map { it.zoneId to it.label })

        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) for (i in InjuryIntensity.entries) {
            val c = InjuryTable.cell(m, z, i)
            assertEquals(m, c.mechanism)
            assertEquals(z, c.zone)
            assertEquals(i, c.intensity)
            assertTrue("$m/$z/$i 色变越界", c.color in 0..3)
            assertTrue("$m/$z/$i 肿起越界", c.swell in 0..3)
            assertTrue("$m/$z/$i 形态越界", c.shape in 0..2)
            assertTrue("$m/$z/$i 活动受限越界", c.motionLimit in 0..3)
            assertTrue("$m/$z/$i 触碰敏感越界", c.touchSensitive in 0..3)
            assertTrue("$m/$z/$i 恢复档越界", c.recovery.level in 1..3)
            assertTrue("$m/$z/$i 痕迹越界", c.trace.order in 0..2)
            assertTrue("$m/$z/$i 缺可写词", c.words.isNotEmpty())
        }
        assertTrue("表完整性自检须通过", InjuryChecks.tableComplete())
    }

    @Test
    fun `判据一_强度上升后果每一项都不降_全表逐格断言`() {
        assertTrue("表单调自检须通过", InjuryChecks.monotonic())
        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) {
            val light = InjuryTable.cell(m, z, InjuryIntensity.LIGHT)
            val medium = InjuryTable.cell(m, z, InjuryIntensity.MEDIUM)
            val heavy = InjuryTable.cell(m, z, InjuryIntensity.HEAVY)
            val names = listOf("色变", "肿起", "形态", "活动受限", "触碰敏感", "恢复", "痕迹")
            val l = light.consequences()
            val md = medium.consequences()
            val h = heavy.consequences()
            for (d in l.indices) {
                assertTrue("$m/$z/${names[d]} 轻→中 降了：$l -> $md", md[d] >= l[d])
                assertTrue("$m/$z/${names[d]} 中→重 降了：$md -> $h", h[d] >= md[d])
            }
        }
    }

    @Test
    fun `判据二_睾丸与阴囊皮肤同机制同强度后果不同_不许一律处理`() {
        assertTrue("睾丸/阴囊分离自检须通过", InjuryChecks.testisScrotumDistinct())
        for (m in InjuryMechanism.entries) for (i in InjuryIntensity.entries) {
            val testis = InjuryTable.cell(m, InjuryZone.TESTIS, i)
            val scrotum = InjuryTable.cell(m, InjuryZone.SCROTUM, i)
            assertNotEquals("$m/$i 下睾丸与阴囊皮肤后果不应相同", scrotum.consequences(), testis.consequences())
        }
        val bluntHeavyTestis = InjuryTable.cell(InjuryMechanism.BLUNT, InjuryZone.TESTIS, InjuryIntensity.HEAVY)
        val bluntHeavyScrotum = InjuryTable.cell(InjuryMechanism.BLUNT, InjuryZone.SCROTUM, InjuryIntensity.HEAVY)
        assertTrue("钝击重档：深在睾丸活动受限应高于阴囊皮肤", bluntHeavyTestis.motionLimit > bluntHeavyScrotum.motionLimit)
        assertTrue("钝击重档：睾丸长期痕迹应更多未知/有", bluntHeavyTestis.trace.order > bluntHeavyScrotum.trace.order)
    }

    @Test
    fun `判据三_长期痕迹只三值_绝不给概率`() {
        assertTrue(InjuryChecks.traceThreeValues())
        assertEquals(listOf("无", "未知", "有"), LongTermTrace.entries.map { it.label })
        val tracePattern = Regex("长期痕迹=([^|]+)")
        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) {
            val text = InjurySheet.render(InjuryInput(m, z, InjuryIntensity.MEDIUM))
            val trace = tracePattern.find(text)?.groupValues?.get(1)
            assertNotNull("输出缺长期痕迹字段：$text", trace)
            assertTrue("长期痕迹只能是三值：$trace", trace in listOf("无", "未知", "有"))
            assertFalse("不得带概率：$text", text.contains("%") || text.contains("％") || text.contains("概率"))
        }
    }

    @Test
    fun `判据三_恢复必然_时间夹具到点急性观察全回落`() {
        assertTrue("恢复必然自检须通过", InjuryChecks.recoveryInevitable())
        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) for (i in InjuryIntensity.entries) {
            for (depth in DepthTier.entries) for (speed in RecoverySpeedTier.entries) {
                val profile = InjuryProfile(ToleranceTier.MEDIUM, speed, PainShowTier.OBVIOUS)
                val input = InjuryInput(m, z, i, depth, profile)
                val live = InjurySheet.evaluate(input)
                assertFalse("$m/$z/$i 起始不应已回落", live.recovered)
                val gone = InjurySheet.evaluate(input.copy(elapsedRounds = RecoveryGrade.LONGEST_ROUNDS + 1))
                assertTrue("$m/$z/$i/$depth/${speed.label} 超时未回落", gone.recovered)
                assertEquals(0, gone.color)
                assertEquals(0, gone.swell)
                assertEquals(0, gone.shape)
                assertEquals(0, gone.motionLimit)
                assertEquals(0, gone.touchSensitive)
                assertEquals(ObservationTier.NONE, gone.observation)
                assertEquals(PainIntensity.NONE, gone.painIntensity)
                assertNull(gone.recoveryNow)
                assertEquals(listOf("未见变化"), gone.words)
                assertEquals("长期痕迹不随恢复消失", live.trace, gone.trace)
                val line = InjurySheet.line(gone)
                assertTrue("已恢复须写看不出还在：$line", line.contains("恢复=看不出还在"))
                assertTrue("已恢复仍带免责：$line", line.endsWith("（非医疗判断）"))
            }
        }
    }

    @Test
    fun `判据三_恢复档随轮次只降不升且终点回落`() {
        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) {
            val input = InjuryInput(m, z, InjuryIntensity.HEAVY)
            val seq = (0..RecoveryGrade.LONGEST_ROUNDS + 2).map { r ->
                InjurySheet.evaluate(input.copy(elapsedRounds = r)).recoveryNow?.level ?: 0
            }
            for (i in 1 until seq.size) {
                assertTrue("$m/$z 恢复档回升了：$seq", seq[i] <= seq[i - 1])
            }
            assertEquals("$m/$z 终点未回落", 0, seq.last())
        }
    }

    @Test
    fun `深浅_深只把长期痕迹升一档_其余后果不变`() {
        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) for (i in InjuryIntensity.entries) {
            val shallow = InjurySheet.evaluate(InjuryInput(m, z, i, DepthTier.SHALLOW))
            val deep = InjurySheet.evaluate(InjuryInput(m, z, i, DepthTier.DEEP))
            assertTrue("$m/$z/$i 深在痕迹不得低于浅层", deep.trace.order >= shallow.trace.order)
            assertTrue("$m/$z/$i 深在最多升一档", deep.trace.order <= (shallow.trace.order + 1).coerceAtMost(2))
            assertEquals("$m/$z/$i 深在不应改色变", shallow.color, deep.color)
            assertEquals("$m/$z/$i 深在不应改肿起", shallow.swell, deep.swell)
            assertEquals("$m/$z/$i 深在不应改形态", shallow.shape, deep.shape)
            assertEquals("$m/$z/$i 深在不应改活动受限", shallow.motionLimit, deep.motionLimit)
            assertEquals("$m/$z/$i 深在不应改触碰敏感", shallow.touchSensitive, deep.touchSensitive)
            assertEquals("$m/$z/$i 深在不应改恢复档", shallow.recoveryStart, deep.recoveryStart)
        }
    }

    @Test
    fun `追加_疼痛性质六类与强度四档正交`() {
        assertEquals(6, PainNature.COUNT)
        assertEquals(6, PainNature.entries.size)
        assertEquals(listOf("刺痛", "钝痛", "灼痛", "胀痛", "放射", "抽痛"), PainNature.entries.map { it.label })
        assertEquals(4, PainIntensity.COUNT)
        assertEquals(listOf("无", "提示", "持续", "影响动作"), PainIntensity.entries.map { it.label })
        assertTrue(InjuryChecks.painOrthogonal())
        for (n in PainNature.entries) for (i in PainIntensity.entries) {
            val phrase = PainWording.phrase(n, i)
            assertTrue("$n/$i 缺写法", phrase.isNotBlank())
            if (i != PainIntensity.NONE) assertTrue("$n/$i 写法须带性质名：$phrase", phrase.contains(n.label))
        }
        val steady = PainNature.entries.map { PainWording.phrase(it, PainIntensity.STEADY) }
        assertEquals("六种性质在持续档写法须互不相同", 6, steady.distinct().size)
        val naturesInTable = InjuryTable.rows().map { it.painNature }.toSet()
        val intensitiesInTable = InjuryTable.rows().map { it.painIntensity }.toSet()
        assertEquals("六种性质都要在映射表中出现", 6, naturesInTable.size)
        assertEquals("四档疼痛强度都要在映射表中出现", 4, intensitiesInTable.size)
    }

    @Test
    fun `联动_727冲击档0到4换算三档单调且0档无事件`() {
        assertNull(InjuryLink.fromImpactTier(0))
        assertEquals(InjuryIntensity.LIGHT, InjuryLink.fromImpactTier(1))
        assertEquals(InjuryIntensity.MEDIUM, InjuryLink.fromImpactTier(2))
        assertEquals(InjuryIntensity.HEAVY, InjuryLink.fromImpactTier(3))
        assertEquals(InjuryIntensity.HEAVY, InjuryLink.fromImpactTier(4))
        val seq = (0..4).map { InjuryLink.fromImpactTier(it)?.level ?: -1 }
        for (i in 1 until seq.size) {
            val prev = seq[i - 1]
            val cur = seq[i]
            assertTrue("冲击档换算不得回落：$seq", prev < 0 || cur >= prev)
        }
        assertNull("越界低端钳到 0 档", InjuryLink.fromImpactTier(-5))
        assertEquals("越界高端钳到 4 档", InjuryIntensity.HEAVY, InjuryLink.fromImpactTier(99))
    }

    @Test
    fun `联动_727十三部位id显式映射到十三区_会阴返回空`() {
        val ids = InjuryLink.impactSiteIds()
        assertEquals(13, ids.size)
        assertEquals(InjuryZone.GLANS, InjuryLink.fromImpactSiteId("glans"))
        assertEquals(InjuryZone.CORONA, InjuryLink.fromImpactSiteId("corona"))
        assertEquals(InjuryZone.FRENULUM, InjuryLink.fromImpactSiteId("frenulum"))
        assertEquals(InjuryZone.MEATUS, InjuryLink.fromImpactSiteId("meatus"))
        assertEquals(InjuryZone.PREPUCE, InjuryLink.fromImpactSiteId("prepuce.inner"))
        assertEquals(InjuryZone.PREPUCE, InjuryLink.fromImpactSiteId("prepuce.outer"))
        assertEquals(InjuryZone.SHAFT, InjuryLink.fromImpactSiteId("shaft"))
        assertEquals(InjuryZone.RADIX, InjuryLink.fromImpactSiteId("radix"))
        assertEquals(InjuryZone.SCROTUM, InjuryLink.fromImpactSiteId("scrotum"))
        assertEquals(InjuryZone.TESTIS, InjuryLink.fromImpactSiteId("testis"))
        assertEquals(InjuryZone.CORD, InjuryLink.fromImpactSiteId("cord"))
        assertEquals(InjuryZone.MONS, InjuryLink.fromImpactSiteId("mons"))
        assertNull("会阴不在 13 区（731 越界 sentinel）", InjuryLink.fromImpactSiteId("perineum.x1"))
        assertThrows(IllegalArgumentException::class.java) { InjuryLink.fromImpactSiteId("no-such-site") }
    }

    @Test
    fun `机制差异_签名现象词各自可查且机制间不混用`() {
        for (m in InjuryMechanism.entries) {
            val words = InjuryIntensity.entries.flatMap { InjuryTable.cell(m, InjuryZone.SHAFT, it).words }
            assertTrue("$m 缺签名现象词 ${m.signature}：$words", words.any { it.contains(m.signature) })
        }
        val heavySets = InjuryMechanism.entries.map { m ->
            InjuryIntensity.entries.flatMap { InjuryTable.cell(m, InjuryZone.SHAFT, it).words }.toSet()
        }
        assertEquals("七机制现象词库应互不相同", 7, heavySets.distinct().size)
        val laceration = InjuryTable.cell(InjuryMechanism.LACERATION, InjuryZone.SHAFT, InjuryIntensity.LIGHT)
        assertTrue("撕裂/裂伤须写连续性中断类现象", laceration.words.any { it.contains("线状破口") })
        val compression = InjuryTable.cell(InjuryMechanism.COMPRESSION, InjuryZone.SHAFT, InjuryIntensity.HEAVY)
        assertTrue("挤压须写压扁", compression.words.any { it.contains("压扁") })
        val torsion = InjuryTable.cell(InjuryMechanism.TORSION_TRACTION, InjuryZone.SHAFT, InjuryIntensity.HEAVY)
        assertTrue("扭转须写歪斜", torsion.words.any { it.contains("歪斜") })
    }

    @Test
    fun `确定性_同输入两次渲染逐字一致`() {
        for (m in InjuryMechanism.entries) for (z in InjuryZone.entries) {
            for (i in InjuryIntensity.entries) for (d in DepthTier.entries) {
                val input = InjuryInput(m, z, i, d, elapsedRounds = 2)
                assertEquals(InjurySheet.render(input), InjurySheet.render(input))
            }
        }
    }
}
