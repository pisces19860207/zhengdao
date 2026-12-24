// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第六百八十七批 · 布料与着装可见度（增强版）单测：增强判据①–⑧＋保留的原七条逐条钉死。
// 造红思路：只写「缺区/深色透/湿不升/姿态全同/未实测还敢答」必须红的断言。
package com.example.zhengdao.baopu.body

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.wet.SkinWet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FabricVisibilityTest {

    private val fixture: HeightFieldSource = FabricVisibilityWire.FIXTURE
    private val expectedZones = listOf(
        SilhouettePosition.WAIST,
        SilhouettePosition.CROTCH,
        SilhouettePosition.THIGH,
        SilhouettePosition.CHEST,
        SilhouettePosition.SHOULDER_BACK,
    )

    private fun table(
        fabric: String,
        posture: SilhouettePosture = SilhouettePosture.STAND,
        pressure: ExternalPressure = ExternalPressure.NONE,
        colorDepth: ColorDepth = ColorDepth.MEDIUM,
        wetFilm: Int = 0,
        beatsElapsed: Int = 0,
        thresholds: SilhouetteThresholds = SilhouetteThresholds.DEFAULT,
        field: HeightFieldSource = fixture,
    ): VisibilityTable = (FabricVisibility.grade(
        field, fabric, posture, pressure, colorDepth, wetFilm, beatsElapsed, thresholds,
    ) as FabricVisibilityVerdict.Graded).table

    private fun zoneOf(t: VisibilityTable, zone: SilhouettePosition): ZoneVisibility =
        t.zones.first { it.zone == zone }

    // ── 判据① 五分区 × 四个新档 齐；缺 ⇒ 红 ──

    @Test
    fun `判据一_五分区四档齐_缺区构造即红`() {
        for (fabric in FabricSpec.ALL) {
            val t = table(
                fabric.name, SilhouettePosture.BEND, ExternalPressure.HAND, ColorDepth.LIGHT, wetFilm = 2,
            )
            assertEquals("五分区须按序齐", expectedZones, t.zones.map { it.zone })
            for (z in t.zones) {
                assertTrue("悬垂档名空：$z", z.drapeTier.label.isNotBlank())
                assertTrue("贴合档名空：$z", z.clingTier.label.isNotBlank())
                assertTrue("张力档名空：$z", z.tensionTier.label.isNotBlank())
                assertTrue("透度档名空：$z", z.sheerTier.label.isNotBlank())
                assertTrue("r 区间须有序非负：${z.ratioLow}..${z.ratioHigh}", z.ratioLow >= 0.0 && z.ratioHigh >= z.ratioLow)
                assertTrue("H 档区间须有序：$z", z.heightBand.low <= z.heightBand.high)
            }
        }
        // 缺一区 / 乱序：构造即红（结构性拒绝）
        val full = table("10oz斜纹")
        assertThrows(IllegalArgumentException::class.java) { full.copy(zones = full.zones.dropLast(1)) }
        assertThrows(IllegalArgumentException::class.java) { full.copy(zones = full.zones.reversed()) }
    }

    @Test
    fun `判据一_悬垂随C单调_肩背按重力松一档`() {
        for (zone in expectedZones) {
            var prev = -1
            for (f in FabricSpec.ALL.sortedBy { it.bendingLengthCm }) {
                val d = FabricVisibility.drapeTierFor(f.bendingLengthCm, zone)
                assertTrue("C 升悬垂不得更贴：$zone C=${f.bendingLengthCm}", d.ordinal >= prev)
                prev = d.ordinal
            }
        }
        assertEquals(ClothDrapeTier.CLOSE, FabricVisibility.drapeTierFor(1.2, SilhouettePosition.CHEST))
        assertEquals(ClothDrapeTier.HALF, FabricVisibility.drapeTierFor(1.2, SilhouettePosition.SHOULDER_BACK))
        assertEquals(ClothDrapeTier.LOOSE, FabricVisibility.drapeTierFor(11.0, SilhouettePosition.SHOULDER_BACK))
    }

    // ── 判据② 湿 ⇒ 贴合↑；随时间衰减（三拍后回落）──

    @Test
    fun `判据二_湿则贴合升_三拍回落`() {
        for (fabric in FabricSpec.ALL) {
            for (zone in expectedZones) {
                for (posture in SilhouettePosture.entries) {
                    val dry = zoneOf(table(fabric.name, posture, wetFilm = 0), zone)
                    val w1 = zoneOf(table(fabric.name, posture, wetFilm = 1), zone)
                    val w2 = zoneOf(table(fabric.name, posture, wetFilm = 2), zone)
                    val w3 = zoneOf(table(fabric.name, posture, wetFilm = 3), zone)
                    val tag = "${fabric.name}·$zone·${posture.label}"
                    assertTrue("湿1 贴合档须高于干：$tag", w1.clingTier.ordinal > dry.clingTier.ordinal)
                    assertTrue("湿2 贴合档须高于干：$tag", w2.clingTier.ordinal > dry.clingTier.ordinal)
                    assertTrue("湿3 贴合档须高于干：$tag", w3.clingTier.ordinal > dry.clingTier.ordinal)
                    assertTrue("湿态显形不得降：$tag", w3.ratioHigh >= dry.ratioHigh && w3.heightBand.high >= dry.heightBand.high)
                }
            }
        }
        assertEquals(3, WetInput.DRY_BEATS)
        assertTrue("一把湿拍后仍湿", WetInput.decay(3, 1) > 0)
        assertTrue("两拍后仍湿", WetInput.decay(3, 2) > 0)
        assertEquals("三拍后须回干", 0, WetInput.decay(3, WetInput.DRY_BEATS))
        // 三拍后的整表与干态逐位一致（干了以后又回去）
        for (fabric in FabricSpec.ALL) {
            for (posture in SilhouettePosture.entries) {
                val dry = table(fabric.name, posture, wetFilm = 0)
                val decayed = table(fabric.name, posture, wetFilm = 3, beatsElapsed = WetInput.DRY_BEATS)
                assertEquals("三拍后须回落到干态：${fabric.name}·${posture.label}", dry, decayed)
                assertEquals(0, decayed.wetFilm)
            }
        }
        // 897 skinWet 四档映射到 730 wetFilm 0..3
        assertEquals(0, WetInput.of(SkinWet.HALF_DRY))
        assertEquals(1, WetInput.of(SkinWet.BEADING))
        assertEquals(2, WetInput.of(SkinWet.GLOSSY))
        assertEquals(3, WetInput.of(SkinWet.DRIPPING))
    }

    // ── 判据③ 深色不透：透 + 深 ⇒ 红 ──

    @Test
    fun `判据三_深色不透_透加深即红`() {
        for (fabric in FabricSpec.ALL) {
            for (posture in SilhouettePosture.entries) {
                val t = table(fabric.name, posture, colorDepth = ColorDepth.DARK)
                for (z in t.zones) {
                    assertEquals("深色恒不透：${fabric.name}·${z.zone}", ClothSheerTier.OPAQUE, z.sheerTier)
                    assertNotEquals(ClothSheerTier.SHEER, z.sheerTier)
                }
            }
        }
        assertEquals(ClothSheerTier.SHEER, FabricVisibility.sheerTierFor(1.2, ColorDepth.LIGHT))
        assertEquals(ClothSheerTier.OPAQUE, FabricVisibility.sheerTierFor(1.2, ColorDepth.DARK))
        assertThrows(IllegalArgumentException::class.java) {
            FabricVisibility.validateSheer(ClothSheerTier.SHEER, ColorDepth.DARK)
        }
        FabricVisibility.validateSheer(ClothSheerTier.OPAQUE, ColorDepth.DARK)
        FabricVisibility.validateSheer(ClothSheerTier.SHEER, ColorDepth.LIGHT)
        val light = table("雪纺/真丝薄料", colorDepth = ColorDepth.LIGHT)
        assertTrue("浅色薄料应有透档", light.zones.any { it.sheerTier == ClothSheerTier.SHEER })
        assertThrows("copy 成深色也要被构造校验咬住", IllegalArgumentException::class.java) {
            light.copy(colorDepth = ColorDepth.DARK)
        }
    }

    // ── 判据④ 姿态改变 ⇒ tensionTier 与分区态必须变（站 vs 蹲 至少一例不同）──

    @Test
    fun `判据四_姿态变则张力与分区态必变`() {
        for (fabric in FabricSpec.ALL) {
            val stand = table(fabric.name, SilhouettePosture.STAND)
            val squat = table(fabric.name, SilhouettePosture.SQUAT)
            assertNotEquals(
                "站 vs 蹲 张力档不得全同（${fabric.name}）",
                stand.zones.map { it.tensionTier }, squat.zones.map { it.tensionTier },
            )
            assertTrue("H 档须随姿态变", stand.zones.zip(squat.zones).all { (a, b) -> a.heightBand != b.heightBand })
            assertTrue("姿态标签须进总述", stand.summary.contains(SilhouettePosture.STAND.label))
            assertTrue("姿态标签须进总述", squat.summary.contains(SilhouettePosture.SQUAT.label))
        }
        // 站 vs 蹲 分区态翻转：12oz牛仔胸前 H=2.5，站 r≈0.481 隐藏；蹲高界 0.519 隐约
        val standChest = zoneOf(table("12oz牛仔", SilhouettePosture.STAND), SilhouettePosition.CHEST)
        val squatChest = zoneOf(table("12oz牛仔", SilhouettePosture.SQUAT), SilhouettePosition.CHEST)
        assertEquals(SilhouetteTier.HIDDEN, standChest.tier)
        assertEquals(SilhouetteTier.FAINT, squatChest.tier)
        // 全同 ⇒ 红：分区态向量不得与站姿完全相同
        assertNotEquals(
            table("12oz牛仔", SilhouettePosture.STAND).zones.map { it.tier },
            table("12oz牛仔", SilhouettePosture.SQUAT).zones.map { it.tier },
        )
        // 压迫也改 H 档并可翻档：同为站姿，12oz牛仔胸前 无压隐藏 → 手压隐约
        val hand = table("12oz牛仔", SilhouettePosture.STAND, pressure = ExternalPressure.HAND)
        assertEquals(SilhouetteTier.FAINT, zoneOf(hand, SilhouettePosition.CHEST).tier)
        assertNotEquals(standChest.heightBand, zoneOf(hand, SilhouettePosition.CHEST).heightBand)
        // 只来自标签：同参数重跑逐位一致
        assertEquals(squatChest, zoneOf(table("12oz牛仔", SilhouettePosture.SQUAT), SilhouettePosition.CHEST))
        // 部位 × 姿态：腰间弯腰紧 / 裆蹲紧 / 腋下（胸前）抬手紧
        assertEquals(ClothTensionTier.TIGHT, FabricVisibility.tensionTierFor(SilhouettePosition.WAIST, SilhouettePosture.BEND))
        assertEquals(ClothTensionTier.TIGHT, FabricVisibility.tensionTierFor(SilhouettePosition.CROTCH, SilhouettePosture.SQUAT))
        assertEquals(ClothTensionTier.TIGHT, FabricVisibility.tensionTierFor(SilhouettePosition.CHEST, SilhouettePosture.RAISE_ARM))
        assertEquals(ClothTensionTier.TIGHT, FabricVisibility.tensionTierFor(SilhouettePosition.SHOULDER_BACK, SilhouettePosture.RAISE_ARM))
    }

    // ── 判据⑤ 面料不在实测表 ⇒ 拒绝；弹性/厚度无来源 ⇒ 标 ○ 设定 ──

    @Test
    fun `判据五_未实测面料拒绝_材质无来源标设定`() {
        for (name in listOf("自填面料(C=5)", "不存在的尼龙", "")) {
            val verdict = FabricVisibility.grade(fixture, name, SilhouettePosture.STAND)
            assertEquals("「$name」应拒绝", SilhouetteState.REFUSED_NO_FABRIC, verdict.state)
            assertTrue("拒绝语要点明拒绝：${verdict.sentence}", verdict.sentence.contains("拒绝判读"))
            assertTrue("拒绝语也 ≤40 字", verdict.sentence.length <= 40)
        }
        assertEquals(FabricSpec.ALL.map { it.name }, FabricProfiles.ALL.map { it.fabricName })
        assertEquals(7, FabricProfiles.ALL.size)
        for (p in FabricProfiles.ALL) {
            assertEquals(MaterialSource.SETTING, p.elasticity.source)
            assertEquals(MaterialSource.SETTING, p.thickness.source)
            assertEquals(MaterialSource.SETTING, p.sheen.source)
            assertTrue("来源说明须标 ○ 设定：${p.fabricName}", p.basis.contains("○ 设定"))
        }
    }

    // ── 判据⑥ 可复现：同输入两次逐位一致 ──

    @Test
    fun `判据六_同输入两次逐位一致`() {
        for (fabric in FabricSpec.ALL) {
            for (posture in SilhouettePosture.entries) {
                for (pressure in ExternalPressure.entries) {
                    for (color in ColorDepth.entries) {
                        for (wet in 0..3) {
                            val a = FabricVisibility.grade(fixture, fabric.name, posture, pressure, color, wet, 1)
                            val b = FabricVisibility.grade(fixture, fabric.name, posture, pressure, color, wet, 1)
                            assertEquals(a, b)
                            assertEquals(a.sentence, b.sentence)
                        }
                    }
                }
            }
        }
    }

    // ── 判据⑦ 不做网格/解算/渲染（源码断言，闸有牙自检）──

    @Test
    fun `判据七_不做网格解算渲染_源码断言`() {
        val files = listOf(
            "app/src/main/java/com/example/zhengdao/baopu/body/FabricVisibility.kt",
            "app/src/main/java/com/example/zhengdao/baopu/body/Silhouette.kt",
            "app/src/main/java/com/example/zhengdao/baopu/body/SilhouetteWire.kt",
        )
        val banned = listOf(
            "Mesh", "mesh", "Render", "render", "Solver", "solver", "Verlet", "FEM",
            "Canvas", "OpenGL", "glDraw", "triangle", "simulateCloth", "drapeSolve",
        )
        fun gateHits(text: String): List<String> = banned.filter { it in text }
        for (f in files) {
            val code = codeOf(f)
            assertTrue("$f 剥注释后不得为空", code.length > 200)
            assertTrue("$f（剥注释后）不得出现禁词：${gateHits(code)}", gateHits(code).isEmpty())
        }
        // 闸有牙自检：注入 mesh/solver 必被咬住
        val injected = codeOf(files[0]) + "\nval solver = Mesh()\n"
        assertTrue("注入 mesh/solver 后闸必须咬中", gateHits(injected).isNotEmpty())
    }

    // ── 判据⑧ 原七条保留：r 单调、分区不同、姿态/压迫标签、缺高度场回退、同源、总述 ≤40、缺表拒绝 ──

    @Test
    fun `判据八_原一条_r随C单调_同C不同分区可不同`() {
        val sorted = FabricSpec.ALL.sortedBy { it.bendingLengthCm }
        for (posture in SilhouettePosture.entries) {
            for (pressure in ExternalPressure.entries) {
                for (zone in expectedZones) {
                    var prevRank = Int.MAX_VALUE
                    for (f in sorted) {
                        val z = zoneOf(table(f.name, posture, pressure), zone)
                        assertTrue("C 升不得升档：${f.name}·$zone", z.tier.rank <= prevRank)
                        prevRank = z.tier.rank
                    }
                }
            }
        }
        for (fabric in listOf("雪纺/真丝薄料", "针织内裤(棉)", "10oz斜纹")) {
            val tiers = table(fabric).zones.map { it.tier }.toSet()
            assertTrue("$fabric 同 C 不同分区应可不同：$tiers", tiers.size >= 2)
        }
        // H 增不得退档（逐档扫）
        val zone = SilhouettePosition.CROTCH
        val sweep = MutableSweep()
        var previous = Int.MIN_VALUE
        var h = 0.0
        while (h <= 8.0) {
            sweep.current = h
            val rank = zoneOf(table("10oz斜纹", field = sweep), zone).tier.rank
            assertTrue("H=$h 出现退档：$previous → $rank", rank >= previous)
            previous = rank
            h += 0.1
        }
    }

    @Test
    fun `判据八_原二_缺高度场回退与同源断言`() {
        // 缺 660 高度场：夹具照跑五分区
        val verdict = FabricVisibility.grade(SilhouetteWire.FIXTURE, "10oz斜纹", SilhouettePosture.STAND)
        assertTrue(verdict is FabricVisibilityVerdict.Graded)
        val t = (verdict as FabricVisibilityVerdict.Graded).table
        assertEquals(expectedZones, t.zones.map { it.zone })
        // 同源：站姿 H 档为 1.00..1.00，r 必须逐位等于 660 同源 H / C（666 夹具读数）
        for (z in t.zones) {
            val h = SilhouetteWire.FIXTURE.bumpHeightCm(z.zone)
            assertEquals(h / 4.4, z.ratioHigh, 0.0)
            assertEquals(Silhouette.tierOfRatio(h / 4.4), z.tier)
            assertEquals(z.ratioHigh, z.ratioLow, 0.0)
        }
        assertEquals(
            SilhouetteWire.FIXTURE.bumpHeightCm(SilhouettePosition.CHEST),
            FabricVisibilityWire.FIXTURE.bumpHeightCm(SilhouettePosition.CHEST),
            0.0,
        )
        // 666 原接线读数不被破坏
        val old = SilhouetteWire.grade(SilhouetteWire.FIXTURE, "10oz斜纹", SilhouettePosition.CROTCH, SilhouettePosture.STAND)
        assertEquals(SilhouetteTier.FAINT, (old as SilhouetteVerdict.Graded).tier)
    }

    @Test
    fun `判据八_原三_总述四十字内_无模糊词_无具体尺寸`() {
        for (fabric in FabricSpec.ALL) {
            for (posture in SilhouettePosture.entries) {
                for (pressure in ExternalPressure.entries) {
                    for (color in ColorDepth.entries) {
                        for (wet in 0..3) {
                            val t = table(fabric.name, posture, pressure, color, wet)
                            assertTrue("超 40 字（${t.summary.length}）：${t.summary}", t.summary.length <= 40)
                            for (bad in listOf("大概", "可能", "也许")) {
                                assertTrue("出现模糊词「$bad」：${t.summary}", bad !in t.summary)
                            }
                            assertTrue("默认不给具体尺寸：${t.summary}", "mm" !in t.summary && "cm" !in t.summary)
                            for (z in t.zones) assertTrue("总述缺分区：${t.summary}", t.summary.contains(z.zone.label))
                        }
                    }
                }
            }
        }
        val t = table("10oz斜纹")
        assertThrows(IllegalArgumentException::class.java) {
            t.copy(summary = "腰线隐藏，裆缝隐约，大腿根隐约，胸前隐藏，肩背隐藏，腰线隐藏，裆缝隐约，大腿根隐约，胸前隐藏")
        }
        assertThrows(IllegalArgumentException::class.java) { t.copy(summary = "大概" + t.summary.drop(2)) }
    }

    @Test
    fun `判据八_原四_阈值缺失687也fail_closed`() {
        val broken = SilhouetteThresholds(Double.NaN, 1.2, 2.0)
        val verdict = FabricVisibility.grade(fixture, "10oz斜纹", SilhouettePosture.STAND, thresholds = broken)
        assertEquals(SilhouetteState.REFUSED_NO_THRESHOLD, verdict.state)
        assertTrue(verdict.sentence.contains("拒绝判读"))
        assertTrue(verdict.sentence.length <= 40)
    }

    // ── 源码断言工具（照 FormSourceAssertTest 口径）──

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(rel: String): String = stripComments(source(rel))

    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "/*" -> { depth++; out.append("  "); i += 2 }
                two == "*/" -> { depth--; out.append("  "); i += 2 }
                else -> { out.append(if (src[i] == '\n') '\n' else ' '); i++ }
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 1
        out.append('"')
        while (i < src.length) {
            val c = src[i]
            out.append(c)
            if (c == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2 }
            else if (c == '"') return i + 1
            else i++
        }
        return i
    }
}

/** 可变的夹具高度场（H 逐档扫用）；测试内单线程使用。 */
private class MutableSweep : HeightFieldSource {
    var current: Double = 0.0
    override fun bumpHeightCm(position: SilhouettePosition): Double = current
}
