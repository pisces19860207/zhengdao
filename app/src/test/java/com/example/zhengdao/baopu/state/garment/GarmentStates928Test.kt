// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第九百二十八批 · 四态互斥状态机测试：夹具期望、四态覆盖、互斥矩阵、五态完成、熟练度只影响耗时。
package com.example.zhengdao.baopu.state.garment

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GarmentStates928Test {

    // ── F1–F10 夹具：逐条对期望值锁 ──────────────────────────────────────────

    @Test
    fun `F1到F10逐条对期望值锁`() {
        GarmentStates928Fixtures.IDS.forEach { id ->
            val expected = GarmentStates928Fixtures.EXPECTED.getValue(id)
            val actual = GarmentStates928Fixtures.run(id)
            assertEquals("$id 判词", expected.first, actual.verdict)
            val wantCode = expected.second
            if (wantCode == null) {
                assertTrue("$id 期望绿，实际红码 ${actual.codes}", actual.codes.isEmpty())
            } else {
                assertTrue("$id 期望命中 $wantCode，实际 ${actual.codes}", actual.codes.contains(wantCode))
            }
            println(GarmentStates928Fixtures.line(id))
        }
        assertEquals("夹具数量", 10, GarmentStates928Fixtures.IDS.size)
        assertEquals("期望表覆盖全部夹具", GarmentStates928Fixtures.IDS.toSet(), GarmentStates928Fixtures.EXPECTED.keys)
    }

    @Test
    fun `F5紧身短裤很费劲不是绝对掏不出`() {
        val r = GarmentStates928Fixtures.run("F5")
        assertEquals("紧身短裤得挪两下＝绿", "GREEN", r.verdict)
        assertNull("不许出现绝对掏不出", r.codes.firstOrNull { it == GarmentStateChecks.G3_IMPOSSIBLE })
    }

    // ── G1 四态枚举齐 + 覆盖自检 ────────────────────────────────────────────

    @Test
    fun `G1四态枚举齐且各态规范样本唯一落态`() {
        assertEquals("四态", 4, ExtractionState.entries.size)
        ExtractionState.entries.forEach { state ->
            val matched = GarmentStateCatalog.matched(GarmentStateCatalog.sample(state))
            assertEquals("$state 规范样本只落一态", listOf(state), matched)
        }
    }

    @Test
    fun `G1四态签名两两互斥_全矩阵最多落一态`() {
        var combos = 0
        for (kind in GarmentKind.entries) {
            for (inPlace in listOf(true, false)) {
                for (drop in WaistDrop.entries) {
                    for (zip in ZipperState.entries) {
                        for (route in ExtractionRoute.entries) {
                            for (fabric in listOf(true, false)) {
                                for (pocket in listOf(true, false)) {
                                    val scene = GarmentScene(
                                        kind = kind, waistbandInPlace = inPlace, drop = drop,
                                        zipper = zip, route = route, fabricOnLeg = fabric,
                                        pocketOnlyExposure = pocket, extracted = true,
                                    )
                                    val matched = GarmentStateCatalog.matched(scene)
                                    assertTrue(
                                        "组合撞多态：$kind/$inPlace/$drop/$zip/$route/$fabric/$pocket → $matched",
                                        matched.size <= 1,
                                    )
                                    combos++
                                }
                            }
                        }
                    }
                }
            }
        }
        assertEquals("矩阵组合数", 3 * 2 * 4 * 3 * 5 * 2 * 2, combos)
    }

    // ── G5 完成态五态全合法；不预设 ──────────────────────────────────────────

    @Test
    fun `G5完成态五态全合法`() {
        assertEquals("五态", 5, CompletionState.entries.size)
        CompletionState.entries.forEach { completion ->
            val findings = GarmentStateChecks.all(GarmentStateCatalog.completionSample(completion))
            assertTrue("$completion 必须合法，实际红码 ${findings.map { it.code }}", findings.isEmpty())
        }
    }

    @Test
    fun `G4开了没掏与掏了晾着都能构造`() {
        val openedNotOut = GarmentStates928Fixtures.run("F6")
        val outIdle = GarmentStates928Fixtures.run("F7")
        assertEquals("开了没掏＝绿", "GREEN", openedNotOut.verdict)
        assertEquals("掏了晾着＝绿", "GREEN", outIdle.verdict)
    }

    @Test
    fun `G5已脱完成落在四态之外且合法`() {
        val scene = GarmentStateCatalog.completionSample(CompletionState.FULLY_OFF)
        assertTrue("已脱标记", scene.detached)
        assertTrue("已脱不落四态", GarmentStateCatalog.matched(scene).isEmpty())
        assertTrue("已脱场景合法", GarmentStateChecks.all(scene).isEmpty())
    }

    // ── G3 改走法 + 熟练度只影响耗时 ────────────────────────────────────────

    @Test
    fun `G3无袋可改走腰头_仍是绿`() {
        val reroute = GarmentScene(
            kind = GarmentKind.SHORTS, waistbandInPlace = true, drop = WaistDrop.NONE,
            zipper = ZipperState.ABSENT, route = ExtractionRoute.WAISTBAND,
            fabricOnLeg = false, pocketOnlyExposure = false, extracted = true,
            difficulty = DifficultyTier.VERY_HARD, text = "口袋太浅，改从腰头掏",
        )
        assertTrue("改走法必须允许", GarmentStateChecks.all(reroute).isEmpty())
    }

    @Test
    fun `熟练度只影响耗时不改判词`() {
        val base = GarmentScene(
            kind = GarmentKind.SLACKS, waistbandInPlace = true, drop = WaistDrop.NONE,
            zipper = ZipperState.OPENED, route = ExtractionRoute.SEAM, fabricOnLeg = false,
            pocketOnlyExposure = false, extracted = true,
        )
        val skilled = GarmentStateChecks.verdict(base.copy(habituation = Habituation.SKILLED))
        val green = GarmentStateChecks.verdict(base.copy(habituation = Habituation.AVERAGE))
        val raw = GarmentStateChecks.verdict(base.copy(habituation = Habituation.UNSKILLED))
        assertEquals("熟手与一般同判", skilled, green)
        assertEquals("生疏不改物理约束", green, raw)
    }

    // ── 纯函数：同输入同输出 ────────────────────────────────────────────────

    @Test
    fun `纯判定同输入同输出且不读时钟随机`() {
        GarmentStates928Fixtures.IDS.forEach { id ->
            val a = GarmentStates928Fixtures.run(id)
            val b = GarmentStates928Fixtures.run(id)
            assertEquals("$id 两次判词一致", a.verdict, b.verdict)
            assertEquals("$id 两次红码一致", a.codes, b.codes)
        }
        val scene = GarmentStateCatalog.sample(ExtractionState.A)
        val first = GarmentStateChecks.all(scene).map { it.line() }
        val second = GarmentStateChecks.all(scene).map { it.line() }
        assertEquals("line 逐字一致", first, second)
    }

    @Test
    fun `快照字段全部带garment_state前缀`() {
        val fields = GarmentStateCatalog.sample(ExtractionState.C).snapshotFields()
        assertEquals("快照键数", 12, fields.size)
        fields.keys.forEach { key ->
            assertTrue("键须带 garment.state 前缀：$key", key.startsWith("garment.state."))
        }
    }

    // ── 负例自检：红分支不是死代码 ──────────────────────────────────────────

    @Test
    fun `负例自检_四态全不落必须红`() {
        // 裤腰不在原位、也没下拉到腿/膝 —— 四态一态都不落。
        val incoherent = GarmentScene(
            kind = GarmentKind.SLACKS, waistbandInPlace = false, drop = WaistDrop.NONE,
            zipper = ZipperState.OPENED, route = ExtractionRoute.SEAM, fabricOnLeg = false,
            pocketOnlyExposure = false, extracted = true,
        )
        val findings = GarmentStateChecks.all(incoherent)
        assertTrue("不落态必须红在 G1-MIXED", findings.any { it.code == GarmentStateChecks.G1_MIXED })
    }

    @Test
    fun `负例自检_受限点全集只有四项属根部`() {
        assertEquals("根部受限点四项", 4, RestrictionPoint.ROOT_ONLY.size)
        assertTrue("WHOLE_BODY 不在根部项", RestrictionPoint.WHOLE_BODY !in RestrictionPoint.ROOT_ONLY)
        assertEquals("合法困难三档", 3, GarmentStateCatalog.legalDifficulty().size)
    }
}
