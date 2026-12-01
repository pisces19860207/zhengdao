// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：功能测试（三态齐、两档齐、跨距卡死、缺参记账、表自检）。
// 锚点只用两类：夹具实跑结构（三态是否出现、档是否落闭集、阻断名是否在闭集里）与纯函数表读数；
// 不把「某构型必须可达」写成硬断言——可达与否是 655 采样的结论，夹具只要求「不许冒充」。
package com.example.zhengdao.baopu.state.selfcontact

import com.example.zhengdao.baopu.state.bearing.Bearing6
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfContactJudgeTest {

    private val body get() = SelfContactFixtures.body

    // ── F4：复用既有件＋两档齐＋区态一致 ⇒ 绿 ─────────────────────────────

    @Test
    fun F4_手到龟头_至少一手可达且面积压强两档齐() {
        val outs = listOf(ContactPart.HAND_R, ContactPart.HAND_L).map {
            SelfContactFixtures.judge(
                SelfContactFixtures.req(it, SelfContactFixtures.zone("glans"), Bearing6.FRONT, ContactMode.PALM, ForceTier.MEDIUM),
                SelfContactFixtures.zoneState("glans", cling = 0, flatten = 0),
            )
        }
        val reached = outs.filterIsInstance<SelfContactOutcome.Reached>()
        assertTrue(
            "双手之于龟头前都应被判（可达或不可达），至少一手可达：${outs.map { SelfContactFixtures.describe(it) }}",
            reached.isNotEmpty(),
        )
        val r = reached.first().reading
        assertTrue("面积档必须落闭集且非「无接触面」：${r.area}", r.area != AreaTier.NONE)
        assertTrue("压强档必须落闭集且非「无压」：${r.pressure}", r.pressure != PressureTier.NONE)
        assertTrue("面积档必须至少是点：${r.area}", r.area.ordinal >= AreaTier.POINT.ordinal)
        assertTrue("面积档不得超过模式上限：${r.area} vs ${r.mode.ceiling}", r.area.ordinal <= r.mode.ceiling.ordinal)
        assertTrue("目标实例名须带区前缀：${r.targetInstance}", r.targetInstance.startsWith("glans."))
        assertTrue("采样次数必须为正：${r.samplesTried}", r.samplesTried > 0)
        assertTrue("利用率千分位须在 0..1000：${r.jointUtilPermille}", r.jointUtilPermille in 0..1000)
        assertEquals(GeometryNotes.NOT_MEASUREMENT, r.note)
        assertTrue("证据注须写明复用：${r.evidenceNote}", r.evidenceNote.contains("复用 655") && r.evidenceNote.contains("790"))
    }

    @Test
    fun 手到背与手到腰_部位对在册且不落参数类缺席() {
        val paramAbsences = setOf("部位对", "目标", "731 区态", "目标实例", "主动方侧别")
        for (id in listOf("chest", "spine")) {
            val target = SelfContactFixtures.seg(id)
            for (part in listOf(ContactPart.HAND_R, ContactPart.HAND_L)) {
                assertEquals(
                    "『$id』必须与手成对在册（十七段表里的名字）",
                    PairStatus.Supported,
                    SelfContactPairs.statusOf(part, target, body),
                )
                val out = SelfContactFixtures.judge(
                    SelfContactFixtures.req(part, target, Bearing6.BACK, ContactMode.PALM, ForceTier.LIGHT),
                )
                if (out is SelfContactOutcome.Insufficient) {
                    assertTrue(
                        "${part.label}→$id 的参数是齐的，缺席只能是「可达证据」类（655 采样语义），实测：${out.absences.map { it.what }}",
                        out.absences.none { it.what in paramAbsences },
                    )
                }
            }
        }
    }

    // ── S5：三态齐 ─────────────────────────────────────────────────────────

    @Test
    fun S5_三态齐_可达与不可达与条件不足都能出现() {
        val reachable = listOf(ContactPart.HAND_R, ContactPart.HAND_L).map {
            SelfContactFixtures.judge(
                SelfContactFixtures.req(it, SelfContactFixtures.zone("glans")),
                SelfContactFixtures.zoneState("glans", cling = 0, flatten = 0),
            )
        }
        val unreachable = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.seg("ankle_r"), Bearing6.FRONT),
        )
        val insufficient = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            zoneState = null,
        )
        assertTrue("可达态没出现：${reachable.map { SelfContactFixtures.describe(it) }}", reachable.any { it is SelfContactOutcome.Reached })
        assertTrue("不可达态没出现：${SelfContactFixtures.describe(unreachable)}", unreachable is SelfContactOutcome.Blocked)
        assertTrue("条件不足态没出现：${SelfContactFixtures.describe(insufficient)}", insufficient is SelfContactOutcome.Insufficient)
    }

    @Test
    fun S5_不可达必带阻断且阻断名在闭集里() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.seg("ankle_r")),
        )
        val b = SelfContactFixtures.blocked(out)
        assertTrue("blockedBy 不得为空", b.blockedBy.isNotEmpty())
        val closed = SelfContactBlocked.REACH_SPAN + SelfContactBlocked.RESTRICTION_BOUND +
            SelfContactBlocked.ZONE_CLUNG_TIGHT + SelfContactBlocked.ZONE_FLATTENED + SelfContactBlocked.ZONE_UNREACHABLE +
            "LIMIT_EXCEEDED" + "SELF_COLLISION" + "GROUND_PENETRATION" + "SAND_PENETRATION"
        for (name in b.blockedBy) {
            assertTrue("阻断名不在闭集里：$name", closed.contains(name))
        }
    }

    // ── 跨距卡死这条硬线 ───────────────────────────────────────────────────

    @Test
    fun 手够不到自己的脚_655跨距闭式卡死并写明来源() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.seg("ankle_r"), Bearing6.FRONT),
        )
        val b = SelfContactFixtures.blocked(out)
        assertTrue("站姿下臂长远短于肩到足的距离，必须由 655 链长三角界卡死：${b.blockedBy}", b.blockedBy.contains(SelfContactBlocked.REACH_SPAN))
        assertTrue("阻断说明必须点亮 655 与「闭式」：${b.detail}", b.detail.contains("655") && b.detail.contains("闭式"))
    }

    // ── S2：两档齐＋档间联动（判据②） ─────────────────────────────────────

    @Test
    fun S2_同力下面积越小压强越高_中重两行严格上升() {
        for (force in listOf(ForceTier.MEDIUM, ForceTier.HEAVY)) {
            val large = SelfContactGrades.pressureOf(force, AreaTier.LARGE)
            val surface = SelfContactGrades.pressureOf(force, AreaTier.SURFACE)
            val point = SelfContactGrades.pressureOf(force, AreaTier.POINT)
            assertTrue(
                "${force.label}：大面→面→点 必须严格升压，实测 $large→$surface→$point",
                large.ordinal < surface.ordinal && surface.ordinal < point.ordinal,
            )
        }
    }

    @Test
    fun S2_面积档取小_指腹碰大目标仍只算点() {
        assertEquals(AreaTier.POINT, SelfContactGrades.areaOf(ContactMode.FINGER, AreaTier.LARGE))
        assertEquals(AreaTier.SURFACE, SelfContactGrades.areaOf(ContactMode.PALM, AreaTier.LARGE))
        assertEquals(AreaTier.POINT, SelfContactGrades.areaOf(ContactMode.SQUEEZE, AreaTier.POINT))
        assertEquals(AreaTier.LARGE, SelfContactGrades.areaOf(ContactMode.SQUEEZE, AreaTier.LARGE))
    }

    @Test
    fun S2_中力以上必有压强_零力必落无压() {
        for (area in listOf(AreaTier.POINT, AreaTier.SURFACE, AreaTier.LARGE)) {
            assertEquals(
                "零力不许带压：${area.name}",
                PressureTier.NONE,
                SelfContactGrades.pressureOf(ForceTier.NONE, area),
            )
        }
        for (force in listOf(ForceTier.MEDIUM, ForceTier.HEAVY)) {
            for (area in listOf(AreaTier.POINT, AreaTier.SURFACE)) {
                assertNotEquals(
                    "中力以上在点/面上不许无压：${force.name}×${area.name}",
                    PressureTier.NONE,
                    SelfContactGrades.pressureOf(force, area),
                )
            }
        }
        assertNotEquals(
            "轻力点压不许无压",
            PressureTier.NONE,
            SelfContactGrades.pressureOf(ForceTier.LIGHT, AreaTier.POINT),
        )
        assertEquals(
            "轻力+大面＝贴着不压（疼不疼口径）：这是本表允许的「有力无压」格，如实记账",
            PressureTier.NONE,
            SelfContactGrades.pressureOf(ForceTier.LIGHT, AreaTier.LARGE),
        )
    }

    @Test
    fun 判据二_表自检咬住坏表与漏格() {
        assertTrue("干净表自检必须为空：${SelfContactGrades.check(SelfContactGrades.CELLS)}", SelfContactGrades.check(SelfContactGrades.CELLS).isEmpty())
        val inverted = SelfContactGrades.CELLS.toMutableMap()
        inverted[ForceTier.MEDIUM to AreaTier.POINT] = PressureTier.NONE
        val injected = SelfContactGrades.check(inverted)
        assertTrue("把中力点压改成无压，表自检必须咬住：$injected", injected.isNotEmpty())
        assertTrue("咬住理由须点明面积/严格上升：$injected", injected.any { it.contains("面积↓而压强降") || it.contains("严格上升") })
        val missing = SelfContactGrades.CELLS.toMutableMap()
        missing.remove(ForceTier.HEAVY to AreaTier.LARGE)
        assertTrue("漏格必须被咬住", SelfContactGrades.check(missing).any { it.startsWith("漏格") })
        assertTrue("有力无面必须被咬住", SelfContactGrades.consistency(ForceTier.LIGHT, AreaTier.NONE).isNotEmpty())
        assertTrue("有力有面不许被咬", SelfContactGrades.consistency(ForceTier.LIGHT, AreaTier.POINT).isEmpty())
    }

    // ── S6：缺参 absent（不补默认） ────────────────────────────────────────

    @Test
    fun S6_足与口当主动方_判条件不足并写明欠哪一批() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.FOOT_R, SelfContactFixtures.zone("glans")),
        )
        val ins = SelfContactFixtures.insufficient(out)
        assertEquals("部位对", ins.absences.first().what)
        assertTrue("缺席理由须写明口部/足链归后续：${ins.absences.first().reason}", ins.absences.first().reason.contains("口部子层"))
    }

    @Test
    fun S6_目标悬空_判条件不足而不是猜一个目标() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, ContactTarget(TargetKind.SEGMENT, "no_such_segment")),
        )
        val ins = SelfContactFixtures.insufficient(out)
        assertEquals("目标", ins.absences.first().what)
        assertTrue("理由须点明不在 660 十七段表：${ins.absences.first().reason}", ins.absences.first().reason.contains("660"))
    }

    @Test
    fun S6_区目标缺731区态_判条件不足而不是补零() {
        val out = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            zoneState = null,
        )
        val ins = SelfContactFixtures.insufficient(out)
        assertEquals("731 区态", ins.absences.first().what)
        assertEquals("731", ins.absences.first().pending)
        assertTrue("理由须说明不猜区态：${ins.absences.first().reason}", ins.absences.first().reason.contains("不猜"))
    }

    // ── 部位对表 ───────────────────────────────────────────────────────────

    @Test
    fun 部位对表_手对十三区全在册_同侧臂段被排除() {
        val rows = SelfContactPairs.rows(body)
        val zones = SelfContactPairs.zoneIds(body)
        assertEquals("区清单唯一来源是 660 代理体，本期 13 区", 13, zones.size)
        val handZoneRows = SelfContactPairs.supportedRows(body).filter {
            (it.part == ContactPart.HAND_L || it.part == ContactPart.HAND_R) && it.target.kind == TargetKind.ZONE
        }
        assertEquals("两手×十三区＝26 对必须全在册", 26, handZoneRows.size)
        val handSegmentRows = SelfContactPairs.supportedRows(body).filter {
            it.part == ContactPart.HAND_R && it.target.kind == TargetKind.SEGMENT
        }
        assertEquals("十七段减去同侧臂三段＝14 对", 14, handSegmentRows.size)
        val structural = rows.filter { it.part == ContactPart.HAND_R && it.target.id == "wrist_r" }
        assertTrue("同侧手段必须被排除（结构相连）", structural.isNotEmpty() && structural.none { it.supported })
    }

    @Test
    fun 部位对表_足与口当主动方全部不进本批() {
        val rows = SelfContactPairs.rows(body).filter {
            it.part == ContactPart.FOOT_L || it.part == ContactPart.FOOT_R || it.part == ContactPart.MOUTH
        }
        assertTrue("足/口当主动方的行必须都在表里（不许静默消失）", rows.isNotEmpty())
        assertTrue("足/口当主动方一律不许进本批：${rows.count { it.supported }}", rows.none { it.supported })
    }

    // ── 确定性 ─────────────────────────────────────────────────────────────

    @Test
    fun 档位常量出身声明_工程假设不当事实底盘() {
        val sources = listOf(SelfContactGrades.TABLE_SOURCE, SelfContactGeometry.EXTENT_SOURCE) +
            SelfContactRestrictions.ALL.filter { it.active }.map { it.source }
        for (source in sources) {
            assertTrue("档位来源未标工程假设○：$source", source.startsWith("工程假设○"))
            assertTrue("档位来源未声明非事实底盘：$source", source.contains("非事实底盘") || source.contains("非临床"))
        }
        assertTrue("饱和说明必须写明两端饱和不是定义错", SelfContactGrades.SATURATION_NOTE.contains("不是定义错"))
        assertTrue("接触带宽必须逐字取 790 的贴体档", SelfContactGeometry.BAND_CM == 2.0)
    }

    @Test
    fun 确定性_同输入两次独立判定逐字一致() {
        val a = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = 0, flatten = 0),
        )
        val b = SelfContactFixtures.judge(
            SelfContactFixtures.req(ContactPart.HAND_R, SelfContactFixtures.zone("glans")),
            SelfContactFixtures.zoneState("glans", cling = 0, flatten = 0),
        )
        assertEquals(SelfContactFixtures.describe(a), SelfContactFixtures.describe(b))
        assertEquals(a, b)
    }
}
