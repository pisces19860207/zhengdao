// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百零七批 · 五条判据的夹具测试。判定函数的测试必须喂坏例子——
// 只写 assertTrue(empty) 的正例，撤掉红分支照样全绿；这里 F1–F4 全是坏例子。
package com.example.zhengdao.baopu.state.bodyparts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class B2ChecksTest {

    /** 某码在 findings 里出现几次。 */
    private fun countOf(findings: List<B2Finding>, code: String): Int =
        findings.count { it.code == code }

    /** 某码的 finding 必存在且为红。 */
    private fun assertRed(findings: List<B2Finding>, code: String) {
        val hit = findings.filter { it.code == code }
        assertTrue("应出红码 $code，实得：${B2Checks.summary(findings)}", hit.isNotEmpty())
        assertTrue("$code 必须判红", hit.all { it.verdict == B2Verdict.RED })
    }

    // ---------- S1 七部位齐＋每档有依据 ----------

    @Test
    fun `S1_七部位表齐且每档有依据`() {
        assertEquals("七部位", B2Part.COUNT, B2Part.entries.size)
        assertEquals("四档", B2Level.COUNT, B2Level.entries.size)
        assertEquals("七部位×四档依据条数锁", B2Part.COUNT * B2Level.COUNT, B2Catalog.gradeCount)
        // 表驱动真相：逐部位逐档依据非空且过文字闸（B2Catalog.init 构造期已 require，这里读回）。
        B2Part.entries.forEach { part ->
            B2Level.entries.forEach { level ->
                assertTrue("$part$level 依据非空", B2Catalog.basisOf(part, level).isNotBlank())
            }
        }
    }

    @Test
    fun `S1_空块缺部位判红`() {
        val findings = B2Checks.checkParts(B2Fixtures.empty())
        assertEquals("七部位全缺", B2Part.COUNT, countOf(findings, B2Checks.CODE_PART_MISSING))
        assertRed(findings, B2Checks.CODE_PART_MISSING)
    }

    // ---------- S2 左右分开 ----------

    @Test
    fun `F1_手部只给一个值判红`() {
        val findings = B2Checks.checkSides(B2Fixtures.f1HandOneSide())
        assertEquals("只手一处缺侧（B2-SIDE-SINGLE）", 1, countOf(findings, B2Checks.CODE_SIDE_SINGLE))
        assertRed(findings, B2Checks.CODE_SIDE_SINGLE)
        assertTrue("红里点名手", findings.first().why.contains("手"))
        // 同一夹具在绿块左右齐全时不出 S2 红。
        assertEquals("绿块无缺侧", 0, countOf(B2Checks.checkSides(B2Fixtures.green()), B2Checks.CODE_SIDE_SINGLE))
    }

    // ---------- S3 姿态影响可见度 ----------

    @Test
    fun `F2_站坐可见度相同判红`() {
        val findings = B2Checks.checkPosture(B2Fixtures.f2StandSitSame())
        assertEquals("十四笔全红（B2-POSTURE-SAME）", B2Part.COUNT * B2Side.COUNT, countOf(findings, B2Checks.CODE_POSTURE_SAME))
        assertRed(findings, B2Checks.CODE_POSTURE_SAME)
        // 绿块站/坐可见度不同，不出 S3 红。
        assertEquals("绿块姿态有变化", 0, countOf(B2Checks.checkPosture(B2Fixtures.green()), B2Checks.CODE_POSTURE_SAME))
    }

    @Test
    fun `S3_只记一种姿态也判红`() {
        val one = B2SideRead(B2Part.HAND, B2Side.LEFT, B2Level.L1,
            mapOf(B2Posture.STAND to B2Visibility.CLEAR))
        val findings = B2Checks.checkPosture(B2Block(listOf(one)))
        assertRed(findings, B2Checks.CODE_POSTURE_SAME)
    }

    // ---------- S4 与 815 五维一致 ----------

    @Test
    fun `F3_体脂高但线条极明显判红`() {
        val findings = B2Checks.checkConsistency(B2Fixtures.f3HighFatCutLines(), B2Fixtures.f3Build())
        assertEquals("肩两侧两条红", 2, countOf(findings, B2Checks.CODE_FAT_HIGH_LINES))
        assertRed(findings, B2Checks.CODE_FAT_HIGH_LINES)
        // 体脂中＋同块：不判红（体脂端口真起作用，不是恒红）。
        assertEquals("中体脂不红", 0,
            countOf(B2Checks.checkConsistency(B2Fixtures.f3HighFatCutLines(), B2Fixtures.greenBuild()),
                B2Checks.CODE_FAT_HIGH_LINES))
        // 绿块＋高体脂：L0–L2 档不触极显，也不红。
        assertEquals("低档不红", 0,
            countOf(B2Checks.checkConsistency(B2Fixtures.green(), B2Fixtures.f3Build()),
                B2Checks.CODE_FAT_HIGH_LINES))
    }

    @Test
    fun `S4_端口全缺时跳过不猜`() {
        val findings = B2Checks.checkConsistency(B2Fixtures.f3HighFatCutLines(), B2BuildPort())
        assertEquals("缺端口不出 S4 条目", 0, findings.size)
    }

    // ---------- S5 体毛不推能力/性格 ----------

    @Test
    fun `F4_体毛浓所以强判红`() {
        val findings = B2Checks.checkHair(B2Fixtures.green(), B2Fixtures.F4_HAIR_CLAIM)
        assertRed(findings, B2Checks.CODE_HAIR_ABILITY)
        assertTrue("体毛默认中性档存在", B2Fixtures.HAIR_NEUTRAL_LEVEL == B2Level.L1)
        // 中性叙述不红。
        assertEquals("只记分布不红", 0,
            B2Checks.checkHair(B2Fixtures.green(), "体毛分布适中").size)
    }

    @Test
    fun `S5_性格推断也判红`() {
        val findings = B2Checks.checkHair(B2Fixtures.green(), "体毛浓的人性格直爽")
        assertRed(findings, B2Checks.CODE_HAIR_ABILITY)
    }

    // ---------- F5 五件齐绿 ----------

    @Test
    fun `F5_七部位左右姿态一致全绿`() {
        val findings = B2Checks.checkAll(
            B2Fixtures.f5AllGreen(),
            B2Fixtures.greenBuild(),
            "体毛分布适中，站坐两态可见度不同",
        )
        assertEquals("全绿零 finding", 0, findings.size)
        assertTrue("汇总口径", B2Checks.summary(findings).contains("红=0"))
        // 出口一行过文字闸。
        val line = B2Fixtures.f5AllGreen().line()
        assertTrue("出口带七部位", B2Part.entries.all { line.contains(it.label) })
    }

    // ---------- 结论对象与计数 ----------

    @Test
    fun `结论出口逐字带码与来源`() {
        val finding = B2Checks.checkParts(B2Fixtures.empty()).first()
        val line = finding.line()
        assertTrue(line.startsWith("[红] "))
        assertTrue(line.contains(B2Checks.CODE_PART_MISSING))
        assertTrue(line.contains(B2_SOURCE))
        assertTrue(line.contains(B2_AS_OF))
    }

    @Test
    fun `枚举规模锁`() {
        assertEquals(7, B2Part.COUNT)
        assertEquals(2, B2Side.COUNT)
        assertEquals(3, B2Posture.COUNT)
        assertEquals(4, B2Level.COUNT)
        assertEquals(4, B2Visibility.COUNT)
        assertEquals(4, B2FatTier.COUNT)
        assertEquals(3, B2MuscleTier.COUNT)
        assertEquals(3, B2Verdict.entries.size)
    }
}
