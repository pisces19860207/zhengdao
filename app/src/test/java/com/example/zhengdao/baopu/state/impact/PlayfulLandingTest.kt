// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十八批 · 玩闹落点与后果估计的判据测试：
//   判据① 落点集合（集合＋概率方向，无点值无百分比；含下体六项）
//   判据② 后果档是范围不是单值（默认 ≤2 档；3 档需 高处＋硬着地＋无缓冲 且能量到顶，标罕见）
//   判据③ 不确定 ≥2 项；判据④ 护住档存在且默认多数会被护住
//   判据⑤ 能量到顶才允许上探；判据⑥ 调 727 三段映射、不改 727、无连续仿真
//   追加：forceControl 三档（默认不得有控制）/ awareness（只影响事后）/ aftermath 两端 /
//         cushion 四项先减档后判、薄区低于厚区 / 下体落点 / 家庭玩闹上限 / 非格斗语境 /
//         接入 WorldModel 门面可读＋SimStep 可达。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.bodytype.BodyFatTier
import com.example.zhengdao.baopu.state.bodytype.MuscleTier
import com.example.zhengdao.baopu.state.bodytype.SkeletonTier
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

internal class PlayfulLandingTest {

    private val mainRoot = "app/src/main/java/com/example/zhengdao/baopu/"
    private val newFiles = listOf(
        "PlayfulLandingGrades.kt", "PlayfulLandingTable.kt", "PlayfulLanding.kt",
        "PlayfulLandingChecks.kt", "PlayfulLandingSheet.kt",
    )

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(text: String): String {
        val noBlock = text.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
        return noBlock.lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }
    }

    private fun input(
        origin: JumpOrigin = JumpOrigin.BED_EDGE,
        height: JumpHeight = JumpHeight.MID,
        takeoff: TakeoffForce = TakeoffForce.SELF_JUMP,
        mass: ChildMass = ChildMass.MID,
        posture: Posture = Posture.SUPINE,
        facing: Facing = Facing.UP,
        legs: LegsPosition = LegsPosition.TOGETHER,
        area: ContactArea = ContactArea.KNEE,
        build: ParentBuild = ParentBuild(BodyFatTier.MID, MuscleTier.MID),
        cushion: CushionProfile = CushionProfile(1, 1, 1, 1),
        control: ForceControl = ForceControl.HALF_LOST,
        awareness: Awareness = Awareness.UNAWARE,
        basis: String? = null,
    ): PlayfulInput = PlayfulInput(
        jumpOrigin = origin,
        jumpHeight = height,
        takeoffForce = takeoff,
        childMass = mass,
        posture = posture,
        facing = facing,
        legs = legs,
        contactArea = area,
        parentBuild = build,
        cushion = cushion,
        forceControl = control,
        awareness = awareness,
        controlBasis = basis,
    )

    private fun sweepInputs(): List<PlayfulInput> = buildList {
        for (origin in JumpOrigin.entries) {
            for (height in JumpHeight.entries) {
                for (takeoff in TakeoffForce.entries) {
                    for (mass in ChildMass.entries) {
                        for (area in ContactArea.entries) {
                            for (posture in Posture.entries) {
                                for (control in ForceControl.entries) {
                                    val basis = if (control == ForceControl.CONTROLLED) "扫描夹具：有控制依据" else null
                                    add(input(origin, height, takeoff, mass, posture, Facing.UP, LegsPosition.TOGETHER, area, control = control, awareness = Awareness.UNAWARE, basis = basis))
                                    add(input(origin, height, takeoff, mass, posture, Facing.SIDE, LegsPosition.APART, area, control = control, awareness = Awareness.UNAWARE, basis = basis))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun worstCase(): PlayfulInput = input(
        origin = JumpOrigin.BED_HEAD,
        height = JumpHeight.HIGH,
        takeoff = TakeoffForce.RUN_UP,
        mass = ChildMass.HEAVY,
        area = ContactArea.KNEE,
        cushion = CushionProfile(0, 0, 0, 0),
    )

    // ── 判据一：落点集合＋概率方向 ───────────────────────────────────

    @Test
    fun `判据一_落点集合是集合加方向_无点值无百分比`() {
        val i = input()
        val r = PlayfulLanding.evaluate(i)
        assertEquals(LandingZone.entries.size, r.likelyZones.size)
        LandingZone.entries.forEach { z -> assertNotNull("落点集合缺 $z", r.directionOf(z)) }
        val sheet = r.sheet()
        assertFalse("出口不得有百分比符号", sheet.contains('%') || sheet.contains('％'))
        assertTrue("出口不得带「百分之」", !sheet.contains("百分" + "之"))
        assertTrue("点值落点（正好砸在…）必红", PlayfulGuard.red("正" + "好砸在" + "脾" + "脏"))
        assertTrue("单值后果（必重伤）必红", PlayfulGuard.red("必" + "重伤"))
        assertTrue("干净出口不误报", PlayfulLandingChecks.textClean(r))
        assertTrue(PlayfulLandingChecks.findings(i, r).all { it.level == FindingLevel.PASS })
    }

    // ── 判据二：后果档永远是范围 ────────────────────────────────────

    @Test
    fun `判据二_后果档永远是范围不是单值_全量扫档`() {
        val results = sweepInputs().map { PlayfulLanding.evaluate(it) }
        assertTrue(results.isNotEmpty())
        results.forEach { r ->
            assertTrue("low 必须小于 high：${r.impactTier}", r.impactTier.low < r.impactTier.high)
            assertTrue("范围标签形如 1–2 档", r.impactTier.label.contains("–") && r.impactTier.label.endsWith("档"))
        }
        assertEquals(TierRange(1, 2), TierRange.of(1, 1))
        assertEquals(TierRange(0, 1), TierRange.of(0, 0))
        assertEquals(TierRange(1, 2), TierRange.of(2, 2))
        assertEquals(TierRange(2, 3), TierRange.of(3, 3))
        assertThrows(IllegalArgumentException::class.java) { TierRange(1, 1) }
    }

    // ── 判据三：不确定性 ────────────────────────────────────────────

    @Test
    fun `判据三_不确定性至少两项且写到出口`() {
        val r = PlayfulLanding.evaluate(input())
        assertTrue(r.uncertainty.size >= 2)
        assertTrue(r.uncertainty.all { it.isNotBlank() })
        assertTrue(r.uncertainty.any { it.contains("角度") })
        assertTrue(r.uncertainty.any { it.contains("弹跳") })
        assertTrue(r.uncertainty.any { it.contains("护住") })
        assertTrue(r.sheet().contains("不确定性"))
    }

    // ── 判据四：护住档 ──────────────────────────────────────────────

    @Test
    fun `判据四_护住动作必有且默认多数被护住_不写成必中`() {
        sweepInputs().forEach { i ->
            val r = PlayfulLanding.evaluate(i)
            assertEquals(ZoneDirection.MORE_LIKELY, r.guardAction.protect)
            assertTrue(PlayfulLandingChecks.guardDefaultProtected(r))
        }
        val r = PlayfulLanding.evaluate(input())
        assertTrue(r.sheet().contains("护住=更可能"))
        assertTrue(r.sheet().contains("多数会被护住"))
        assertTrue("一定砸中必红", PlayfulGuard.red("一" + "定砸中"))
        assertFalse("正常句「多数会被护住」不误报", PlayfulGuard.red("真实里多数会被护住"))
        assertThrows(IllegalArgumentException::class.java) {
            GuardAction(protect = ZoneDirection.RARE, catchOdds = ZoneDirection.POSSIBLE, dodgeOdds = ZoneDirection.RARE)
        }
    }

    // ── 判据五：3 档只在最坏条件且标罕见 ─────────────────────────────

    @Test
    fun `判据五_3档只在高处硬着地无缓冲且能量到顶_并给依据`() {
        val worst = worstCase()
        val r = PlayfulLanding.evaluate(worst)
        assertTrue("最坏组合须命中罕见闸", r.rare)
        assertEquals(3, r.impactTier.high)
        assertEquals(2, r.impactTier.low)
        assertEquals("2–3 档", r.impactTier.label)
        assertTrue(r.sheet().contains("罕见"))
        assertTrue(r.tierBasis.size >= 3)
        assertTrue(r.tierBasis.any { it.contains("高处") })
        assertTrue(r.tierBasis.any { it.contains("硬着地") })
        assertTrue(r.tierBasis.any { it.contains("无缓冲") })
        assertTrue(PlayfulLandingChecks.capOk(r))

        val downgrades = listOf(
            worst.copy(cushion = CushionProfile(1, 0, 0, 0)),
            worst.copy(takeoffForce = TakeoffForce.SELF_JUMP),
            worst.copy(childMass = ChildMass.LIGHT),
            worst.copy(contactArea = ContactArea.BUTT),
            worst.copy(jumpHeight = JumpHeight.MID),
            worst.copy(jumpOrigin = JumpOrigin.FLOOR),
        )
        downgrades.forEach { v ->
            val rv = PlayfulLanding.evaluate(v)
            assertFalse("缺一依据不得上探 3 档：$v", rv.rare)
            assertTrue("缺一依据上限 ≤2：${rv.impactTier}", rv.impactTier.high <= 2)
            assertFalse("非罕见不得标罕见", rv.sheet().contains("｜罕见"))
        }
    }

    // ── 判据六：调 727 三段映射、不改 727、无连续仿真 ──────────────────

    @Test
    fun `判据六_调727三段映射_不改727_无连续仿真`() {
        val landing = codeOf(source(mainRoot + "state/impact/PlayfulLanding.kt"))
        assertTrue("必须调用 727 ImpactTable.impact", landing.contains("ImpactTable.impact(speed, mass, input.contactArea.areaTier)"))

        val formulaTokens = listOf(
            "toDouble", "toFloat", "Math.", "sqrt(", "pow(", "sin(", "cos(", "exp(",
            "integrat", "time_step", "deltaTime", "Random", "currentTimeMillis", "nanoTime", "readText", "File(",
        )
        newFiles.forEach { name ->
            val code = codeOf(source(mainRoot + "state/impact/$name"))
            formulaTokens.forEach { tok -> assertFalse("$name 不得出现连续仿真/数值/IO 记号：$tok", code.contains(tok)) }
        }

        // 独立期望（按 727 现表逐段手查）：ENERGY[4][2]=7 → DIVIDED[7][0]=7 → TIER_OF[7]=3
        assertEquals(7, ENERGY[SpeedTier.RUSH.level][MassTier.HEAVY.level])
        assertEquals(7, DIVIDED[7][SPREAD[AreaTier.POINT.level] - 1])
        assertEquals(3, TIER_OF[7])
        val worst = PlayfulLanding.evaluate(worstCase())
        assertEquals(3, worst.energyTier)
        assertEquals(ImpactTable.impact(SpeedTier.RUSH, MassTier.HEAVY, AreaTier.POINT).level, worst.energyTier)
        assertEquals(ImpactTier.of(3), ImpactTable.impact(SpeedTier.RUSH, MassTier.HEAVY, AreaTier.POINT))

        // 独立期望：沙发+中+自跳+中+脚+有控制 → 速度中(2)×质量中(1)÷小面(1)：能量 2 → 商 1 → 档 0
        val mid = PlayfulLanding.evaluate(
            input(
                origin = JumpOrigin.SOFA, height = JumpHeight.MID, takeoff = TakeoffForce.SELF_JUMP,
                mass = ChildMass.MID, area = ContactArea.FOOT,
                control = ForceControl.CONTROLLED, basis = "夹具：轻轻落脚",
            ),
        )
        assertEquals(0, mid.energyTier)
        assertEquals(ImpactTable.impact(SpeedTier.MEDIUM, MassTier.MEDIUM, AreaTier.SMALL).level, mid.energyTier)
    }

    // ── 追加一：没轻没重三件 ────────────────────────────────────────

    @Test
    fun `追加一_forceControl三档齐_默认不得是有控制`() {
        assertEquals(3, ForceControl.entries.size)
        assertEquals(listOf("有控制", "半失控", "完全失控"), ForceControl.entries.map { it.label })
        assertEquals(ForceControl.HALF_LOST, input().forceControl)
        assertTrue("默认不是有控制", input().forceControl != ForceControl.CONTROLLED)

        assertThrows(IllegalArgumentException::class.java) { input(control = ForceControl.CONTROLLED) }
        assertThrows(IllegalArgumentException::class.java) { input(control = ForceControl.CONTROLLED, basis = "  ") }
        val ok = PlayfulLanding.evaluate(input(control = ForceControl.CONTROLLED, basis = "孩子被叮嘱后轻轻跳"))
        assertTrue(ok.distortionNotes.any { it.contains("孩子被叮嘱后轻轻跳") })
        assertTrue(ok.distortionNotes.any { it.contains("有控制档依据") })

        val controlled = PlayfulLanding.evaluate(input(control = ForceControl.CONTROLLED, basis = "夹具"))
        val half = PlayfulLanding.evaluate(input(control = ForceControl.HALF_LOST))
        assertTrue("半失控比有控制能量档上调一档", half.speed.level > controlled.speed.level)
        val halfHigh = PlayfulLanding.evaluate(input(height = JumpHeight.HIGH, control = ForceControl.HALF_LOST))
        val fullHigh = PlayfulLanding.evaluate(input(height = JumpHeight.HIGH, control = ForceControl.FULL_LOST))
        assertTrue(fullHigh.speed.level > halfHigh.speed.level)
    }

    @Test
    fun `追加二_awareness必给且只影响事后不影响后果档`() {
        assertEquals(listOf("理解", "模糊", "完全没意识到"), Awareness.entries.map { it.label })
        val base = input()
        assertEquals(Awareness.UNAWARE, base.awareness)
        val unaware = PlayfulLanding.evaluate(base.copy(awareness = Awareness.UNAWARE))
        val vague = PlayfulLanding.evaluate(base.copy(awareness = Awareness.VAGUE))
        val knows = PlayfulLanding.evaluate(base.copy(awareness = Awareness.UNDERSTANDS))
        assertEquals(unaware.impactTier, vague.impactTier)
        assertEquals(unaware.impactTier, knows.impactTier)
        assertEquals(unaware.energyTier, knows.energyTier)
        assertFalse(unaware.aftermath.childSide == knows.aftermath.childSide)
        assertTrue(knows.distortionNotes.any { it.contains("失真提示") })
        assertTrue(PlayfulGuard.distortionViolations("孩子" + "知道会伤多重").isNotEmpty())
        assertTrue(
            PlayfulLandingChecks.findings(base.copy(awareness = Awareness.UNDERSTANDS), knows)
                .all { it.level == FindingLevel.PASS },
        )
    }

    @Test
    fun `追加三_aftermath两端都要有_缺一端构造即拒`() {
        sweepInputs().forEach { i ->
            val r = PlayfulLanding.evaluate(i)
            assertTrue(r.aftermath.childSide.isNotBlank())
            assertTrue(r.aftermath.adultSide.isNotBlank())
            assertTrue("撞人者侧是「觉得是玩」", r.aftermath.childSide.startsWith("觉得是玩"))
            assertTrue("被撞者侧有疼感描述", r.aftermath.adultSide.contains("疼"))
            assertTrue(PlayfulLandingChecks.aftermathBothEnds(r))
        }
        assertThrows(IllegalArgumentException::class.java) { Aftermath(childSide = "", adultSide = "疼但忍着") }
        assertThrows(IllegalArgumentException::class.java) { Aftermath(childSide = "觉得是玩", adultSide = "  ") }

        assertTrue(PlayfulLanding.evaluate(worstCase()).aftermath.adultSide.startsWith("真疼"))
        val mild = PlayfulLanding.evaluate(
            input(
                origin = JumpOrigin.FLOOR, height = JumpHeight.LOW, takeoff = TakeoffForce.LIGHT_PUSH,
                mass = ChildMass.LIGHT, area = ContactArea.BUTT,
                control = ForceControl.CONTROLLED, basis = "孩子被叮嘱后轻轻试探",
                cushion = CushionProfile(2, 2, 2, 2),
            ),
        )
        assertTrue(mild.impactTier.high <= 1)
        assertTrue(mild.aftermath.adultSide.contains("疼但忍着"))
    }

    // ── 追加二：缓冲层＋下体落点＋不是打架 ──────────────────────────

    @Test
    fun `追加四_cushion四项齐且先减档后判_跳步必红`() {
        assertThrows(IllegalArgumentException::class.java) { CushionProfile(3, 0, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { CushionProfile(0, -1, 0, 0) }
        assertThrows(IllegalArgumentException::class.java) { CushionProfile(0, 0, 0, 3) }
        val c = CushionProfile(fat = 1, muscle = 2, clothing = 1, hair = 2)
        assertEquals(6, c.total)
        assertTrue(c.line().contains("皮下脂肪=1"))
        assertTrue(c.line().contains("肌肉=2"))
        assertTrue(c.line().contains("衣物=1"))
        assertTrue(c.line().contains("毛发=2"))
        assertTrue(c.line().contains("合计=6"))

        val r = PlayfulLanding.evaluate(input(cushion = c))
        assertEquals(6, r.cushionTotal)
        assertTrue(PlayfulLandingChecks.cushionBeforeConsequence(r))
        assertEquals(listOf("①", "②", "③", "④", "⑤"), r.order.map { it.substring(0, 1) })
        assertTrue(r.sheet().contains("缓冲层（先减档后判后果）"))

        val broken = r.copy(order = listOf("① 落点集合", "③ 能量档", "④ 后果档范围"))
        assertFalse("缺 ② 缓冲先减档 ⇒ 判据必红", PlayfulLandingChecks.cushionBeforeConsequence(broken))
        assertTrue(
            PlayfulLandingChecks.findings(input(cushion = c), broken)
                .any { it.level == FindingLevel.RED && it.code.contains("先减档后判") },
        )

        // 同能量下缓冲更多 ⇒ 上限不升
        val bare = PlayfulLanding.evaluate(input(cushion = CushionProfile(0, 0, 0, 0)))
        val padded = PlayfulLanding.evaluate(input(cushion = CushionProfile(2, 2, 2, 2)))
        assertTrue(padded.impactTier.high <= bare.impactTier.high)
    }

    @Test
    fun `追加五_落点集合必须含下体六项_仰卧坐不得少见`() {
        sweepInputs().forEach { i ->
            val r = PlayfulLanding.evaluate(i)
            LOWER_BODY_ZONES.forEach { z -> assertNotNull("落点集合缺下体区：$z", r.directionOf(z)) }
            assertTrue(PlayfulLandingChecks.lowerBodyPresent(r))
            if (i.posture == Posture.SUPINE || i.posture == Posture.SIT) {
                assertTrue(PlayfulLandingChecks.lowerBodyNotRareFor(i, r))
                LOWER_BODY_ZONES.forEach { z ->
                    assertTrue("仰卧/坐下体区不得少见：$z", r.directionOf(z) != ZoneDirection.RARE)
                }
            }
        }
        val i = input()
        val r = PlayfulLanding.evaluate(i)
        val stripped = r.copy(likelyZones = r.likelyZones.filter { it.zone !in LOWER_BODY_ZONES })
        assertFalse(PlayfulLandingChecks.lowerBodyPresent(stripped))
        assertTrue(
            PlayfulLandingChecks.findings(i, stripped)
                .any { it.level == FindingLevel.RED && it.code.contains("落点集合") },
        )
        val together = PlayfulLanding.evaluate(input(legs = LegsPosition.TOGETHER, area = ContactArea.BUTT)).directionOf(LandingZone.PERINEUM)!!.level
        val apart = PlayfulLanding.evaluate(input(legs = LegsPosition.APART, area = ContactArea.BUTT)).directionOf(LandingZone.PERINEUM)!!.level
        assertTrue("腿分开抬高会阴方向", apart > together)
    }

    @Test
    fun `追加六_耻骨睾丸肋缘缓冲档必须低于腹部臀部_815联动`() {
        assertTrue(PlayfulLandingChecks.thinHarshnessOrdered())
        val profiles = listOf(
            CushionProfile(1, 1, 1, 1),
            CushionProfile(2, 2, 2, 2),
            CushionProfile.from815(ParentBuild(BodyFatTier.LOW, MuscleTier.MID), clothing = 1, hair = 1),
            CushionProfile.from815(ParentBuild(BodyFatTier.VERY_HIGH, MuscleTier.AMPLE), clothing = 2, hair = 1),
        )
        profiles.forEach { c ->
            assertTrue(c.total > 0)
            assertTrue(PlayfulLandingChecks.thinLowerThanThick(c))
            THIN_CUSHION_ZONES.forEach { thin ->
                assertTrue(
                    "薄区缓冲必须低于腹部：$thin",
                    PlayfulLandingTable.zoneCushion(thin, c) < PlayfulLandingTable.zoneCushion(LandingZone.ABDOMEN, c),
                )
                assertTrue(
                    "薄区缓冲不得高于大腿(臀部同档)：$thin",
                    PlayfulLandingTable.zoneCushion(thin, c) <= PlayfulLandingTable.zoneCushion(LandingZone.THIGH, c),
                )
            }
        }
        // 反例（必写）：低体脂下同能量，耻骨/肋缘/睾丸后果高于腹部
        val lowFat = CushionProfile.from815(ParentBuild(BodyFatTier.LOW, MuscleTier.MID), clothing = 1, hair = 1)
        assertEquals(0, lowFat.fat)
        val energy = 2
        val abdomen = (energy - PlayfulLandingTable.zoneCushion(LandingZone.ABDOMEN, lowFat)).coerceAtLeast(0)
        THIN_CUSHION_ZONES.forEach { thin ->
            val t = (energy - PlayfulLandingTable.zoneCushion(thin, lowFat)).coerceAtLeast(0)
            assertTrue("同样能量薄区后果应高一档：$thin", t > abdomen)
        }
        assertEquals(0, CushionProfile.fatFrom815(BodyFatTier.LOW))
        assertEquals(1, CushionProfile.fatFrom815(BodyFatTier.MID))
        assertEquals(2, CushionProfile.fatFrom815(BodyFatTier.HIGH))
        assertEquals(2, CushionProfile.fatFrom815(BodyFatTier.VERY_HIGH))
        assertEquals(
            CushionProfile(0, 2, 1, 0),
            CushionProfile.from815(ParentBuild(BodyFatTier.LOW, MuscleTier.AMPLE), clothing = 1, hair = 0),
        )
        assertEquals(0, ParentBuild(BodyFatTier.LOW, MuscleTier.MID).abdominalThickness)
        assertEquals(2, ParentBuild(BodyFatTier.MID, MuscleTier.MID, SkeletonTier.WIDE).ribFlare)
    }

    @Test
    fun `追加七_impactTier默认不超2档_3档须三依据`() {
        sweepInputs().forEach { i ->
            val r = PlayfulLanding.evaluate(i)
            if (!r.rare) assertTrue("默认上限 ≤2：${r.impactTier}", r.impactTier.high <= 2)
            if (r.impactTier.high == 3) {
                assertTrue(r.rare)
                assertTrue(r.tierBasis.size >= 3)
                assertTrue(r.tierBasis.any { it.contains("高处") })
                assertTrue(r.tierBasis.any { it.contains("硬着地") })
                assertTrue(r.tierBasis.any { it.contains("无缓冲") })
            }
        }
        val i = input()
        val r = PlayfulLanding.evaluate(i)
        val forged = r.copy(impactTier = TierRange(2, 3), rare = false)
        assertFalse(PlayfulLandingChecks.capOk(forged))
        assertTrue(
            PlayfulLandingChecks.findings(i, forged)
                .any { it.level == FindingLevel.RED && it.code.contains("后果档") },
        )
    }

    @Test
    fun `追加八_格斗器械连续殴打语境必红_家庭玩闹出口干净`() {
        assertTrue(PlayfulGuard.wrongTicket("格" + "斗"))
        assertTrue(PlayfulGuard.red("器" + "械"))
        assertTrue(PlayfulGuard.red("连续" + "殴打"))
        assertTrue(PlayfulGuard.red("钝" + "器"))
        assertTrue(PlayfulGuard.redViolations("格" + "斗").any { it.contains("跑错单") })
        assertFalse(PlayfulGuard.red("家庭玩闹：孩子从床头往父亲身上跳"))
        sweepInputs().forEach { i ->
            val r = PlayfulLanding.evaluate(i)
            assertFalse(PlayfulGuard.wrongTicket(r.sheet()))
            assertTrue(PlayfulGuard.redViolations(r.sheet()).isEmpty())
        }
    }

    // ── 接入：WorldModel 门面可读＋SimStep 可达 ──────────────────────

    @Test
    fun `接入_WorldModel门面可读_SimStep可达_缺输入absent`() {
        val i = input()
        val direct = PlayfulLanding.evaluate(i)
        assertEquals(direct, SimStep.playfulLanding(i))
        assertEquals(direct, WorldModel.playfulLanding(i))
        assertNull(SimStep.playfulLanding(null))
        assertNull(WorldModel.playfulLanding(null))

        val step = codeOf(source(mainRoot + "state/simulate/SimStep.kt"))
        assertTrue(step.contains("fun playfulLanding(input: PlayfulInput?): PlayfulResult?"))
        assertTrue(step.contains("PlayfulLanding.evaluate(it)"))
        val wm = codeOf(source(mainRoot + "worldmodel/WorldModel.kt"))
        assertTrue(wm.contains("fun playfulLanding(input: PlayfulInput?): PlayfulResult? = SimStep.playfulLanding(input)"))
        val landing = codeOf(source(mainRoot + "state/impact/PlayfulLanding.kt"))
        assertTrue(landing.contains("fun evaluate(input: PlayfulInput): PlayfulResult"))
    }

    @Test
    fun `确定性_同输入重复评估一致_方向排序稳定`() {
        val i = input(legs = LegsPosition.APART, facing = Facing.SIDE)
        val a = PlayfulLanding.evaluate(i)
        val b = PlayfulLanding.evaluate(i)
        assertEquals(a, b)
        val levels = a.likelyZones.map { it.direction.level }
        assertEquals(levels, levels.sortedDescending())
        assertEquals(LandingZone.entries.size, a.likelyZones.map { it.zone }.toSet().size)
    }

    @Test
    fun `全判据_典型与极端场景全通过_负例逐个咬住`() {
        val cases = listOf(
            input(),
            input(posture = Posture.SIT, legs = LegsPosition.APART, facing = Facing.TOWARD),
            input(posture = Posture.STAND, facing = Facing.TOWARD),
            input(posture = Posture.HALF_RECLINED, facing = Facing.SIDE),
            worstCase(),
        )
        cases.forEach { i ->
            val r = PlayfulLanding.evaluate(i)
            val reds = PlayfulLandingChecks.findings(i, r).filter { it.level != FindingLevel.PASS }
            assertTrue("应全通过：${reds.map { it.code + '|' + it.why }}", reds.isEmpty())
        }
        val i = input()
        val r = PlayfulLanding.evaluate(i)
        assertTrue(PlayfulLandingChecks.findings(i, r.copy(uncertainty = listOf("只有一项"))).any { it.level == FindingLevel.RED })
        assertTrue(PlayfulLandingChecks.findings(i, r.copy(distortionNotes = emptyList(), awareness = Awareness.UNDERSTANDS)).any { it.level == FindingLevel.RED })
        assertTrue(PlayfulLandingChecks.findings(i, r.copy(likelyZones = r.likelyZones.filter { it.zone != LandingZone.SCROTUM_TESTIS })).any { it.level == FindingLevel.RED })
    }
}