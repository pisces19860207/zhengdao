// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零四十二批 · 形轨.外观统一读数：入口行为测试（判据 R2／R4 与夹具 F1／F3／F4）。
//
// 夹具口径：形态侧用 815 自己的单测夹具（FormFixtures，真跑 660 全链，不假造 BodyState）；
// 立绘与卡是**输入形状**，直接构造真实类型（PortraitRead / CastingCard），
// 且几何自洽——全身取景的头高占比必 ≤0.20（597 extentOf 的判据），冲突夹具也守这条。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.agent.PaletteColor
import com.example.zhengdao.baopu.portrait.Extent
import com.example.zhengdao.baopu.portrait.PortraitRead
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.PartsSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceReadingTest {

    // ── 夹具 ────────────────────────────────────────────────────────────────

    /** 815 全链只跑一次（docs/facts 两张表解析不便宜）。 */
    private val body: BodyState by lazy { FormFixtures.state(FormFixtures.spec(parts = PartsSpec(absBlocks = 6))) }

    /** 形态侧的头高占比（＝1/头身比，815 自己算的那个数）。 */
    private fun formHeadFraction(): Double = body.frame.ratios.headHeightFrac

    private fun portrait(
        headFraction: Double,
        extent: Extent = Extent.FULL,
        eye: String? = "#3b2a20",
    ): PortraitRead = PortraitRead(
        width = 800,
        height = 1200,
        aspect = "2:3",
        extent = extent,
        headFraction = headFraction,
        box = null,
        hair = listOf(PaletteColor("#241a14", 0.62)),
        eyes = if (eye == null) emptyList() else listOf(PaletteColor(eye, 0.55)),
        clothing = listOf(PaletteColor("#2f4a6b", 0.48)),
    )

    private fun card(
        roleId: String = "alice",
        pupil: String? = "深棕",
        flaccid: String? = "疲软中等",
        empty: Boolean = false,
    ): CastingCard {
        val values = LinkedHashMap<String, List<String>>()
        if (!empty) {
            values["body.frame"] = listOf("中")
            if (pupil != null) values["face.pupil"] = listOf(pupil)
            if (flaccid != null) values["prepuce.size"] = listOf(flaccid)
        }
        return CastingCard(roleId = roleId, profileId = "p1", isMain = true, values = values)
    }

    private fun supplies(
        bodyState: SourceSupply<BodyState> = SourceSupply.Miss("形态缺（本用例不供）"),
        casting: SourceSupply<CastingCard> = SourceSupply.Miss("卡缺（本用例不供）"),
        portraitRead: SourceSupply<PortraitRead> = SourceSupply.Miss("立绘缺（本用例不供）"),
    ): AppearanceSupplies = AppearanceSupplies(
        FormSupply { bodyState },
        CastingSupply { casting },
        PortraitSupply { portraitRead },
    )

    private fun present(supplies: AppearanceSupplies, roleId: String = "alice"): AppearanceReading.Present {
        val reading = appearanceReadingOf(roleId, supplies)
        assertTrue("本用例应出读数，实际是 $reading", reading is AppearanceReading.Present)
        return reading as AppearanceReading.Present
    }

    // ── F4：三源供稿齐＋无冲突 ⇒ GREEN ──────────────────────────────────────

    @Test
    fun F4_三源齐无冲突_判GREEN且字段齐() {
        val reading = present(
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Hit(card(pupil = null, flaccid = null)),
                SourceSupply.Hit(portrait(formHeadFraction() + 0.004)),
            ),
        )
        assertEquals("有冲突/跨口径就不该是 GREEN：${reading.line()}", AppearanceVerdict.GREEN, reading.verdict)
        assertTrue("三源都到了，缺源清单必须为空：${reading.gaps}", reading.gaps.isEmpty())
        assertEquals("三源都到了", 3, reading.sources.size)

        // 三源各自的代表字段都在
        assertEquals(AppearanceSource.FORM, reading.of("height_cm")?.chosen?.source)
        assertEquals(AppearanceSource.PORTRAIT, reading.of("portrait.extent")?.chosen?.source)
        assertEquals(AppearanceSource.CASTING, reading.of("cast.body.frame")?.chosen?.source)
        assertEquals("头高占比必须两源都供（一致）", FieldStatus.AGREED, reading.of("head_fraction")?.status)
        assertTrue("无冲突", reading.conflicts.isEmpty())
        assertTrue("无跨口径", reading.unverified.isEmpty())
    }

    // ── F1／R2：两源冲突 ⇒ 判红，且给两侧 file:行 ────────────────────────────

    @Test
    fun F1_两源冲突_判红且不给取值() {
        val hf = minOf(formHeadFraction() + 0.06, 0.20)
        assertTrue("夹具必须仍落在 597 的全身档（≤0.20），否则不自洽", hf <= 0.20)
        val reading = present(
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Miss("卡缺（本用例不关心）"),
                SourceSupply.Hit(portrait(hf)),
            ),
        )
        val f = reading.of("head_fraction")!!
        assertEquals("冲突必须判红", FieldStatus.CONFLICT, f.status)
        assertNull("冲突不许静默取一（chosen 必须为 null）", f.chosen)
        assertEquals(AppearanceVerdict.RED, reading.verdict)
        assertTrue("冲突必须进需人裁清单", reading.needsHuman.contains("head_fraction"))

        assertTrue("冲突理由必须带形态侧 file:行：${f.reason}", f.reason.contains("BodyFrame.kt:"))
        assertTrue("冲突理由必须带立绘侧 file:行：${f.reason}", f.reason.contains("PortraitFeatures.kt:"))
        assertEquals("两侧读数都留在 entries 里", 2, f.entries.size)

        // 判红时其他字段照给（红不等于整份作废）
        assertEquals(AppearanceSource.FORM, reading.of("height_cm")?.chosen?.source)
    }

    @Test
    fun R2_两源一致_取记录最细的那源() {
        val hf = formHeadFraction()
        val reading = present(
            supplies(SourceSupply.Hit(body), SourceSupply.Miss("卡缺"), SourceSupply.Hit(portrait(hf + 0.004))),
        )
        val f = reading.of("head_fraction")!!
        assertEquals(FieldStatus.AGREED, f.status)
        assertEquals("形态的记录更细（带 source＋asOf）", AppearanceSource.FORM, f.chosen?.source)
        assertEquals("取到的就是 815 算的那个数", hf, (f.chosen!!.value as AppearanceValue.Num).value, 0.0)
        assertTrue("粗细序：形态 > 立绘", AppearanceSource.FORM.granularity > AppearanceSource.PORTRAIT.granularity)
        assertEquals(AppearanceVerdict.GREEN, reading.verdict)
    }

    @Test
    fun R2_两源都有但口径不同_不选边也不判红() {
        val reading = present(
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Hit(card()),
                SourceSupply.Hit(portrait(formHeadFraction() + 0.004)),
            ),
        )
        val eye = reading.of("eye_color")!!
        assertEquals(FieldStatus.UNVERIFIED, eye.status)
        assertNull("口径不同不许选边", eye.chosen)
        assertEquals("两个值都要留着", 2, eye.entries.size)
        assertEquals(ValueKind.COLOR, eye.entries.first { it.source == AppearanceSource.PORTRAIT }.value.kind)
        assertEquals(ValueKind.WORD, eye.entries.first { it.source == AppearanceSource.CASTING }.value.kind)
        assertTrue("跨口径必须进需人裁清单", reading.needsHuman.contains("eye_color"))

        val flaccid = reading.of("genital.flaccid")!!
        assertEquals(FieldStatus.UNVERIFIED, flaccid.status)
        assertNull(flaccid.chosen)

        assertEquals("有跨口径但不是冲突 ⇒ 需人裁，不是判红", AppearanceVerdict.HUMAN, reading.verdict)
        assertTrue("跨口径不进冲突清单", reading.conflicts.isEmpty())
    }

    // ── F3／R4：缺源 ⇒ absent(reason)，不许返回空默认 ────────────────────────

    @Test
    fun F3_三源皆缺_返回absent并逐源写明理由() {
        val reading = appearanceReadingOf("alice")
        assertTrue("缺源不许返回空默认的 Present，实际是 $reading", reading is AppearanceReading.Absent)
        val absent = reading as AppearanceReading.Absent
        assertTrue("理由必须指名形态源：${absent.reason}", absent.reason.contains("形态源未接线"))
        assertTrue("理由必须指名卡源：${absent.reason}", absent.reason.contains("外观卡源未接线"))
        assertTrue("理由必须指名立绘源：${absent.reason}", absent.reason.contains("立绘源未接线"))
        assertEquals(AppearanceVerdict.RED, absent.verdict)
        assertTrue("absent 的快照必须自报缺席", absent.line().contains("|absent|"))
    }

    @Test
    fun R4_源到了但零读数_也是absent不是空Present() {
        val reading = appearanceReadingOf(
            "alice",
            supplies(
                SourceSupply.Miss("形态缺"),
                SourceSupply.Hit(card(empty = true)),
                SourceSupply.Miss("立绘缺"),
            ),
        )
        assertTrue("有源却零读数必须走 absent", reading is AppearanceReading.Absent)
        val reason = (reading as AppearanceReading.Absent).reason
        assertTrue("要说清是哪个源到了却零读数：$reason", reason.contains("外观卡"))
        assertTrue("要带留痕：$reason", reason.contains("一条可填字段都没设定"))
    }

    @Test
    fun R4_半身立绘不给头高占比_形态侧照给并留痕() {
        val reading = present(
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Miss("卡缺"),
                SourceSupply.Hit(portrait(0.33, Extent.HALF)),
            ),
        )
        val f = reading.of("head_fraction")!!
        assertEquals("半身图不参与互校 ⇒ 只剩形态单源", FieldStatus.SINGLE, f.status)
        assertEquals(AppearanceSource.FORM, f.chosen?.source)
        assertTrue(
            "必须留痕说明立绘为何不供：${reading.omissions}",
            reading.omissions.any { it.contains("立绘判为「半身」") },
        )
    }

    @Test
    fun R4_立绘判不出_照抄判不出且不拿哨兵当读数() {
        val reading = present(
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Miss("卡缺"),
                SourceSupply.Hit(portrait(1.0, Extent.UNKNOWN)),
            ),
        )
        assertEquals("取景照抄「判不出」", "判不出", (reading.value("portrait.extent") as AppearanceValue.Word).text)
        assertTrue(
            "必须说明不拿哨兵当读数：${reading.omissions}",
            reading.omissions.any { it.contains("哨兵") },
        )
        assertEquals("立绘没供头高占比 ⇒ 单源", FieldStatus.SINGLE, reading.of("head_fraction")?.status)
    }

    // ── 源归属与入参边界 ────────────────────────────────────────────────────

    @Test
    fun 卡拿错角色_算缺源并说清() {
        val reading = present(
            supplies(SourceSupply.Hit(body), SourceSupply.Hit(card(roleId = "bob")), SourceSupply.Miss("立绘缺")),
        )
        val gap = reading.gaps.firstOrNull { it.source == AppearanceSource.CASTING }
        assertTrue("拿错角色的卡必须算缺源", gap != null)
        assertTrue("理由必须点明归属不符：${gap?.reason}", gap!!.reason.contains("归属不符"))
        assertFalse("不许把别人的卡当自己的", reading.fields.any { it.spec.id == "cast.body.frame" })
    }

    @Test(expected = IllegalArgumentException::class)
    fun 空roleId必须拒() {
        appearanceReadingOf("   ")
    }

    // ── 快照与确定性 ────────────────────────────────────────────────────────

    @Test
    fun 快照只出id与计数_不出值也不出颜色() {
        val reading = present(
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Hit(card()),
                SourceSupply.Hit(portrait(formHeadFraction() + 0.004)),
            ),
        )
        val line = reading.line()
        assertTrue("快照必须能看出角色与来源：$line", line.startsWith("role=alice|src=FORM+CASTING+PORTRAIT"))
        assertFalse("快照不许带色值：$line", line.contains("#"))
        assertFalse("快照不许带数值单位：$line", line.contains(" cm") || line.contains(" mm"))
        assertTrue("快照必须自报结论：$line", line.contains("verdict="))
    }

    @Test
    fun 双跑逐字一致() {
        fun build() = appearanceReadingOf(
            "alice",
            supplies(
                SourceSupply.Hit(body),
                SourceSupply.Hit(card()),
                SourceSupply.Hit(portrait(formHeadFraction() + 0.004)),
            ),
        ).line()
        assertEquals(build(), build())
    }
}
