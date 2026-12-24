// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第八百一十六批 · 同场差异下限：同场 ≥2 主要角色五官 ≥2 项形状不同（按六组数，不按字段数）。
// 顺带对账 816 约束②：≥3 男性角色 faceShape×hairLength×front 组合至少 2 处不同；
// 多角色雷同（≥2 项相同且无说明）⇒ 提示，并点名雷同项。
package com.example.zhengdao.baopu.state.face

import com.example.zhengdao.baopu.state.bodyparts.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceDiffTest {

    private fun scene(vararg claims: FaceClaim): List<FaceFinding> = FaceChecks.scene(claims.toList())

    private fun sceneDeny(claims: List<FaceClaim>, code: String): FaceFinding? =
        FaceChecks.scene(claims).firstOrNull { it.code == code && it.verdict == Verdict.DENY }

    private fun sceneHint(claims: List<FaceClaim>, code: String): FaceFinding? =
        FaceChecks.scene(claims).firstOrNull { it.code == code && it.verdict == Verdict.NEED_CHECK }

    @Test
    fun 同场两人六组五官形状全同即红且换配件另提示() {
        val a = FaceFixtures.base("甲")
        val b = FaceFixtures.base("乙")
        val same = scene(a, b)
        assertTrue("六组全同必红", same.any { it.code == FaceChecks.SHAPE_ALL_SAME && it.verdict == Verdict.DENY })
        assertFalse("配件没换就没有换配件提示", same.any { it.code == FaceChecks.HINT_ACCESSORY })

        val bWithGlasses = b.copy(glasses = FaceFixtures.glasses(GlassesFrame.THICK))
        val changed = scene(a, bWithGlasses)
        assertTrue(changed.any { it.code == FaceChecks.SHAPE_ALL_SAME && it.verdict == Verdict.DENY })
        assertTrue("只换眼镜不算换脸，给提示", changed.any { it.code == FaceChecks.HINT_ACCESSORY })
    }

    @Test
    fun 只差一组五官形状不足两顶红() {
        val a = FaceFixtures.base("甲")
        val oneGroup = a.copy(
            roleId = "乙",
            eyes = FaceFixtures.eyes(shape = EyeShape.ROUND, lid = LidType.PARALLEL),
        )
        val findings = scene(a, oneGroup)
        assertTrue("同组里改两项只算 1 项形状不同", findings.any { it.code == FaceChecks.SHAPE_DIFF && it.verdict == Verdict.DENY })

        val twoGroups = oneGroup.copy(nose = FaceFixtures.nose().copy(tip = NoseTip.POINTED))
        val pass = scene(a, twoGroups)
        assertFalse("两组形状不同达标", pass.any { it.code == FaceChecks.SHAPE_DIFF || it.code == FaceChecks.SHAPE_ALL_SAME })
    }

    @Test
    fun 只靠配件差异化提示且能区分主次角色() {
        val a = FaceFixtures.base("甲")
        val b = FaceFixtures.base("乙").copy(
            eyes = FaceFixtures.eyes(shape = EyeShape.ROUND, lid = LidType.INNER),
            glasses = FaceFixtures.glasses(GlassesFrame.THICK),
        )
        val findings = scene(a, b)
        assertTrue(findings.any { it.code == FaceChecks.SHAPE_DIFF && it.verdict == Verdict.DENY })
        assertTrue("形状差 1 组且换了配件，给只靠配件提示", findings.any { it.code == FaceChecks.HINT_ACCESSORY })

        val extra = FaceFixtures.base("丙").copy(main = false)
        val extraFindings = scene(a, extra)
        assertFalse(
            "非主要角色不进五官形状差异下限",
            extraFindings.any { it.code == FaceChecks.SHAPE_DIFF || it.code == FaceChecks.SHAPE_ALL_SAME },
        )
        assertTrue(
            "原单②多角色雷同不限主要角色：非主要角色仍参与雷同提示",
            extraFindings.any { it.code == FaceChecks.S2_REPEAT },
        )
    }

    @Test
    fun 三人同场组合至少两处不同() {
        val a = FaceFixtures.base("甲")
        val b = FaceFixtures.base("乙")
        val c = FaceFixtures.base("丙")
        val allSame = scene(a, b, c)
        val comboHint = allSame.firstOrNull { it.code == FaceChecks.S2_SCENE_COMBO }
        assertTrue("三人组合全同必提示", comboHint != null && comboHint.verdict == Verdict.NEED_CHECK)
        assertTrue("提示里要列出雷同项", comboHint!!.why.contains("雷同项"))

        val cBone = c.copy(bone = FaceFixtures.bone(faceShape = FaceShape.ROUND))
        val oneDiff = scene(a, b, cBone)
        assertTrue("三处只有脸型不同，不足两处也提示", oneDiff.any { it.code == FaceChecks.S2_SCENE_COMBO })

        val cTwo = cBone.copy(hair = FaceFixtures.hair(length = HairLength.MEDIUM))
        val twoDiff = scene(a, b, cTwo)
        assertFalse("脸型与发长两处不同，达标", twoDiff.any { it.code == FaceChecks.S2_SCENE_COMBO })
    }

    @Test
    fun 多角色雷同两项以上且无说明给提示有说明放行() {
        val a = FaceFixtures.base("甲")
        val b = FaceFixtures.base("乙").copy(hair = FaceFixtures.hair(length = HairLength.SHORT))
        val repeat = FaceChecks.scene(listOf(a, b)).firstOrNull { it.code == FaceChecks.S2_REPEAT }
        assertTrue("脸型／发长／前额三项全同给雷同提示", repeat != null && repeat.verdict == Verdict.NEED_CHECK)
        assertTrue("雷同提示点名雷同项", repeat!!.why.contains("脸型=") && repeat.why.contains("发长="))

        val explained = b.copy(duplicateNote = "同卵双生，设定如此")
        assertFalse("有说明就放行", FaceChecks.scene(listOf(a, explained)).any { it.code == FaceChecks.S2_REPEAT })
    }

    @Test
    fun 同一场重复判定结果确定且出口无阿拉伯数字() {
        val claims = listOf(FaceFixtures.base("甲"), FaceFixtures.base("乙"), FaceFixtures.defaultHandsome("丙"))
        val first = FaceChecks.sceneLine(claims)
        val second = FaceChecks.sceneLine(claims)
        assertEquals("同一场重复判定逐字一致", first, second)
        assertEquals(-1, FaceGuard.digitAt(first.lineSequence().first()))
        assertFalse("出口不许出现数值单位", first.contains("厘" + "米"))
        assertTrue("出口带三态前缀", first.contains("[红]") && first.contains("[须核]"))
        assertTrue("出口带汇总行", first.startsWith("过 "))
    }

    @Test
    fun 唇组按lipShape三档口径_上唇厚下唇薄属厚() {
        assertEquals("上唇厚下唇薄按上唇取厚", LipShape.FULL, MouthShape.UPPER_FULL_LOWER_THIN.lipShape)
        assertEquals(LipShape.THIN, MouthShape.UPPER_THIN_LOWER_FULL.lipShape)
        val a = FaceFixtures.base("甲")
        val b = a.copy(
            roleId = "乙",
            eyes = FaceFixtures.eyes(shape = EyeShape.ROUND),
            mouth = FaceFixtures.mouth(shape = MouthShape.THIN),
        )
        assertTrue(
            "薄唇与上薄下厚同属薄唇类，唇组不算一项差异；只差眼一组应不足两顶红",
            scene(a, b).any { it.code == FaceChecks.SHAPE_DIFF && it.verdict == Verdict.DENY },
        )
    }

    @Test
    fun 三人组合与非主要角色雷同提示仍生效() {
        val a = FaceFixtures.base("甲")
        val b = FaceFixtures.base("乙")
        val c = FaceFixtures.base("丙").copy(main = false)
        val findings = scene(a, b, c)
        assertTrue("三人组合检查不因第三人是非主要角色被跳过", findings.any { it.code == FaceChecks.S2_SCENE_COMBO })
        assertTrue("非主要角色仍参与两两雷同提示", findings.any { it.code == FaceChecks.S2_REPEAT })
    }
}
