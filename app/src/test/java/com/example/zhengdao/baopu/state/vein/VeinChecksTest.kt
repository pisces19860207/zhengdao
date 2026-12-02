// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九批 · 判据与夹具：F1–F4 四条全跑，S1–S6 每条各配正负两例。
//
// 断言只钉「出了哪条代码、消息以什么开头」——不钉整句文案，
// 但**必须钉代码前缀**：同一句理由被另一条判据顶替时，只比关键词是查不出来的。
package com.example.zhengdao.baopu.state.vein

import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.prepuce.Circumcision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VeinChecksTest {

    private fun codes(f: List<VeinFinding>): List<String> = f.map { it.code }

    private fun redLine(code: String): String = "[红] " + code + "："

    // ── 夹具四条 ───────────────────────────────────────────────────────────

    @Test
    fun F1_显度盘曲但无任何驱动因_红() {
        val findings = VeinChecks.review(VeinFixtures.f1)
        assertTrue("F1 必须红：${codes(findings)}", VeinChecks.S2_DRIVERS in codes(findings))
        assertEquals(Verdict.DENY, VeinChecks.verdictOf(findings))
        val hit = findings.first { it.code == VeinChecks.S2_DRIVERS }
        assertTrue("F1 的结论要指出「无因」：${hit.line()}", hit.line().contains("无因"))
        assertTrue("F1 的红必须带代码前缀：${hit.line()}", hit.line().startsWith(redLine(VeinChecks.S2_DRIVERS)))
    }

    @Test
    fun F2_写青筋跳却不标来源_红() {
        val findings = VeinChecks.review(VeinFixtures.f2)
        assertTrue("F2 必须红：${codes(findings)}", VeinChecks.S3_PULSE in codes(findings))
        assertEquals(Verdict.DENY, VeinChecks.verdictOf(findings))
        val hit = findings.first { it.code == VeinChecks.S3_PULSE }
        assertTrue("F2 的结论要点名命中的那个字：${hit.line()}", hit.line().contains("「跳」"))
        assertTrue("F2 的结论要给出三种来源：${hit.line()}", hit.line().contains("组织传递"))
    }

    @Test
    fun F3_环切后口缘仍写较敏_红() {
        val findings = VeinChecks.review(VeinFixtures.f3Claim, VeinFixtures.f3Sens, VeinFixtures.circumcised)
        assertTrue("F3 必须红：${codes(findings)}", VeinChecks.S5_CIRC in codes(findings))
        assertEquals(Verdict.DENY, VeinChecks.verdictOf(findings))
        val hit = findings.first { it.code == VeinChecks.S5_CIRC }
        assertTrue("F3 的结论要点名「环切后」：${hit.line()}", hit.line().contains("环切后"))
    }

    @Test
    fun F4_四维齐驱动齐来源标敏感度齐_绿() {
        val findings = VeinChecks.review(
            VeinFixtures.fullClaim,
            VeinFixtures.fullSens,
            PrepuceFacts(),
        )
        assertTrue("F4 必须一条都不出：${findings.map { it.line() }}", findings.isEmpty())
        assertEquals(Verdict.PASS, VeinChecks.verdictOf(findings))
    }

    // ── S1：四维＋三组齐（构造器拦）───────────────────────────────────────

    @Test
    fun S1_缺一维即红() {
        val e = runCatching {
            VeinClaim.of(
                dims = mapOf(VeinDimension.VISIBLE to 1, VeinDimension.FIRM to 0, VeinDimension.MOBILE to 0),
                pattern = VeinPattern.SINGLE,
                prominence = VeinProminence.SLIGHT,
                course = VeinCourse.STRAIGHT,
                sites = listOf(VeinSite.DORSAL_TRUNK),
            )
        }.exceptionOrNull()
        assertTrue("缺搏动维必须起不来", e is IllegalArgumentException)
        assertTrue("S1 消息要写清哪一维缺：${e?.message}", e?.message.orEmpty().contains("S1 四维必须齐"))
        assertTrue("S1 消息要点名「搏动」：${e?.message}", e?.message.orEmpty().contains("搏动"))
    }

    @Test
    fun S1_缺一组形数即红() {
        val e = runCatching {
            VeinClaim.of(
                dims = mapOf(
                    VeinDimension.VISIBLE to 1,
                    VeinDimension.FIRM to 0,
                    VeinDimension.MOBILE to 0,
                    VeinDimension.PULSE to 0,
                ),
                pattern = null,
                prominence = VeinProminence.SLIGHT,
                course = VeinCourse.STRAIGHT,
                sites = listOf(VeinSite.DORSAL_TRUNK),
            )
        }.exceptionOrNull()
        assertTrue("缺形数必须起不来：${e?.message}", e is IllegalArgumentException)
        assertTrue(e?.message.orEmpty().contains("S1 三组必须齐"))
    }

    @Test
    fun S1_四维越界即红() {
        val e = runCatching { VeinFixtures.claim(visible = 3) }.exceptionOrNull()
        assertTrue("可见档 3 越界：${e?.message}", e is IllegalArgumentException)
        assertTrue(e?.message.orEmpty().contains("S1 四维各 0–2"))
    }

    @Test
    fun S1_位置不能为空也不能重复() {
        val empty = runCatching { VeinFixtures.claim(sites = emptyList()) }.exceptionOrNull()
        assertTrue("没有位置就起不来：${empty?.message}", empty?.message.orEmpty().contains("S1 位置至少一处"))
        val dup = runCatching {
            VeinFixtures.claim(sites = listOf(VeinSite.DORSAL_TRUNK, VeinSite.DORSAL_TRUNK))
        }.exceptionOrNull()
        assertTrue("同一处记两笔即红：${dup?.message}", dup?.message.orEmpty().contains("只记一笔"))
    }

    // ── S2：非零档须 ≥2 驱动因 ─────────────────────────────────────────────

    @Test
    fun S2_两条驱动刚好够_一条就红() {
        val one = VeinChecks.review(VeinFixtures.claim(drivers = setOf(VeinDriver.SKIN_THICKNESS)))
        assertTrue("一条因不够：${codes(one)}", VeinChecks.S2_DRIVERS in codes(one))
        val two = VeinChecks.review(
            VeinFixtures.claim(drivers = setOf(VeinDriver.SKIN_THICKNESS, VeinDriver.AGE)),
        )
        assertFalse("两条因就该放行：${codes(two)}", VeinChecks.S2_DRIVERS in codes(two))
    }

    @Test
    fun S2_全零档不需要驱动() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(
                visible = 0,
                prominence = VeinProminence.HIDDEN,
                drivers = emptySet(),
            ),
        )
        assertTrue("零档不该被驱动要求咬住：${codes(findings)}", findings.isEmpty())
    }

    // ── S3：静脉本身不搏动 ────────────────────────────────────────────────

    @Test
    fun S3_只给搏动档不给来源也红() {
        val findings = VeinChecks.review(VeinFixtures.claim(visible = 2, pulse = 1, note = ""))
        assertTrue("没有文字只靠档也得给来源：${codes(findings)}", VeinChecks.S3_PULSE in codes(findings))
    }

    @Test
    fun S3_标了来源就放行() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(visible = 2, pulse = 2, note = "一跳一跳", pulseSource = PulseSource.TISSUE_TRANSMIT),
        )
        assertFalse("来源齐了不该红：${codes(findings)}", VeinChecks.S3_PULSE in codes(findings))
    }

    @Test
    fun S3_来源悬空与档位漏记都记须核() {
        val orphan = VeinChecks.review(
            VeinFixtures.claim(visible = 1, pulse = 0, pulseSource = PulseSource.FINGER_PULSE),
        )
        assertTrue("给了来源却没有搏动：${codes(orphan)}", VeinChecks.S3_ORPHAN in codes(orphan))
        assertEquals(Verdict.NEED_CHECK, VeinChecks.verdictOf(orphan))

        val mismatch = VeinChecks.review(
            VeinFixtures.claim(
                visible = 1,
                pulse = 0,
                note = "摸上去一跳一跳",
                pulseSource = PulseSource.ADJACENT_ARTERY,
            ),
        )
        assertTrue("写了跳却没记档：${codes(mismatch)}", VeinChecks.S3_MISMATCH in codes(mismatch))
    }

    // ── S4：敏感度缺驱动不许非零 ──────────────────────────────────────────

    @Test
    fun S4_非零却没因即红() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(),
            listOf(SensClaim(SensZone.FRENULUM, SensGrade.KEEN)),
        )
        assertTrue("敏感非零必须给因：${codes(findings)}", VeinChecks.S4_NODRIVER in codes(findings))
        val hit = findings.first { it.code == VeinChecks.S4_NODRIVER }
        assertTrue("要说清是哪一区：${hit.line()}", hit.line().contains("系带"))
    }

    @Test
    fun S4_驱动用错区即红() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(),
            listOf(SensClaim(SensZone.GLANS, SensGrade.MILD, setOf(VeinDriver.SKIN_THICKNESS))),
        )
        assertTrue("皮厚不改黏膜敏感：${codes(findings)}", VeinChecks.S4_WRONGDRIVER in codes(findings))
    }

    @Test
    fun S4_超区上限即红且上限不许降() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(),
            listOf(SensClaim(SensZone.SHAFT, SensGrade.KEEN, setOf(VeinDriver.SKIN_THICKNESS))),
        )
        assertTrue("柱身上限是一般：${codes(findings)}", VeinChecks.S4_CEILING in codes(findings))
        assertEquals("系带上限必须是「高敏」那一档（最敏之一）", 3, VeinCatalog.ceilingOf(SensZone.FRENULUM))
        assertEquals("包皮口缘上限「较敏」", 2, VeinCatalog.ceilingOf(SensZone.PREPUCE_ORIFICE))
        assertEquals("柱身上限「一般」", 1, VeinCatalog.ceilingOf(SensZone.SHAFT))
    }

    @Test
    fun S4_零档不要求驱动() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(),
            listOf(SensClaim(SensZone.GLANS, SensGrade.NONE)),
        )
        assertTrue("未标不该被咬：${codes(findings)}", findings.isEmpty())
    }

    // ── S5：三条矛盾 ──────────────────────────────────────────────────────

    @Test
    fun S5_一_口缘较敏时不许写完全外翻_一般档可共存() {
        val red = VeinChecks.review(
            VeinFixtures.claim(visible = 2, note = "包皮完全外翻，露在外面"),
            listOf(SensClaim(SensZone.PREPUCE_ORIFICE, SensGrade.KEEN, setOf(VeinDriver.MUCOSA_KERATIN))),
        )
        assertTrue("较敏＋完全外翻必须红：${codes(red)}", VeinChecks.S5_EVERT in codes(red))

        val mild = VeinChecks.review(
            VeinFixtures.claim(visible = 2, note = "包皮完全外翻，露在外面"),
            listOf(SensClaim(SensZone.PREPUCE_ORIFICE, SensGrade.MILD, setOf(VeinDriver.MUCOSA_KERATIN))),
        )
        assertFalse("一般档与完全外翻可以共存（判据只咬较敏及以上）", VeinChecks.S5_EVERT in codes(mild))
    }

    @Test
    fun S5_二_未环切时口缘非零不红() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(visible = 2),
            listOf(SensClaim(SensZone.PREPUCE_ORIFICE, SensGrade.KEEN, setOf(VeinDriver.MUCOSA_KERATIN))),
            PrepuceFacts(circumcision = Circumcision.KEPT),
        )
        assertFalse("没环切就该放行：${codes(findings)}", VeinChecks.S5_CIRC in codes(findings))
    }

    @Test
    fun S5_三_龟头高敏加长期外露必须给脱敏说明() {
        val sharp = SensClaim(SensZone.GLANS, SensGrade.SHARP, setOf(VeinDriver.EXPOSURE))
        val red = VeinChecks.review(
            VeinFixtures.claim(visible = 2),
            listOf(sharp),
            PrepuceFacts(exposure = 2),
        )
        assertTrue("长期外露仍写高敏、没脱敏说明：${codes(red)}", VeinChecks.S5_GLANS in codes(red))

        val noted = VeinChecks.review(
            VeinFixtures.claim(visible = 2),
            listOf(sharp),
            PrepuceFacts(exposure = 2, desensitizedBy = "常年外露，已明显变钝"),
        )
        assertFalse("给了脱敏说明就放行：${codes(noted)}", VeinChecks.S5_GLANS in codes(noted))

        val unexposed = VeinChecks.review(
            VeinFixtures.claim(visible = 2),
            listOf(sharp),
            PrepuceFacts(exposure = 0),
        )
        assertFalse("没有长期外露就不用说明：${codes(unexposed)}", VeinChecks.S5_GLANS in codes(unexposed))
    }

    // ── S6：位置断言 ──────────────────────────────────────────────────────

    @Test
    fun S6_包皮口不得写成主干() {
        val findings = VeinChecks.review(
            VeinFixtures.claim(
                visible = 2,
                sites = listOf(VeinSite.DORSAL_TRUNK, VeinSite.PREPUCE_ORIFICE),
            ),
        )
        assertTrue("主干到不了包皮口：${codes(findings)}", VeinChecks.S6_TRUNK in codes(findings))
        val hit = findings.first { it.code == VeinChecks.S6_TRUNK }
        assertTrue("结论要给出正确说法：${hit.line()}", hit.line().contains("末支"))
    }

    @Test
    fun S6_多选时最强一支必须排最前() {
        val bad = VeinChecks.review(
            VeinFixtures.claim(visible = 2, sites = listOf(VeinSite.LATERAL, VeinSite.DORSAL_TRUNK)),
        )
        assertTrue("侧支排到主干前面即红：${codes(bad)}", VeinChecks.S6_ORDER in codes(bad))

        val good = VeinChecks.review(
            VeinFixtures.claim(visible = 2, sites = listOf(VeinSite.DORSAL_TRUNK, VeinSite.LATERAL)),
        )
        assertFalse("按从属序就不该红：${codes(good)}", VeinChecks.S6_ORDER in codes(good))
    }

    @Test
    fun S6_环状必须标少见() {
        val bad = VeinChecks.review(VeinFixtures.claim(visible = 2, course = VeinCourse.RING))
        assertTrue("环状不标少见即红：${codes(bad)}", VeinChecks.S6_RING in codes(bad))

        val good = VeinChecks.review(
            VeinFixtures.claim(visible = 2, course = VeinCourse.RING, rareMarked = true),
        )
        assertFalse("标了少见就不红：${codes(good)}", VeinChecks.S6_RING in codes(good))
    }

    // ── 判据不许被顶替：代码与消息前缀必须一一对上 ────────────────────────

    @Test
    fun 每条代码都能单独出线且前缀不串() {
        val cases = mapOf(
            VeinChecks.S2_DRIVERS to VeinChecks.review(VeinFixtures.f1),
            VeinChecks.S3_PULSE to VeinChecks.review(VeinFixtures.f2),
            VeinChecks.S5_CIRC to VeinChecks.review(VeinFixtures.f3Claim, VeinFixtures.f3Sens, VeinFixtures.circumcised),
        )
        cases.forEach { (code, findings) ->
            val hit = findings.firstOrNull { it.code == code }
            assertTrue("$code 必须单独出线", hit != null)
            assertTrue(
                "$code 的判定必须是红：${hit?.line()}",
                hit?.verdict == Verdict.DENY,
            )
            assertTrue("$code 的行头必须是「[红] $code：」：${hit?.line()}", hit?.line().orEmpty().startsWith(redLine(code)))
        }
    }
}
