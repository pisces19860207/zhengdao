// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第八百六十八批 · 判据 D1–D6：夹具 F1／F1b／F2／F2b／F3／F3b 必须红在指定判据上，F4 必须全绿。
// 判决函数一律喂坏例子——只写正例的判据等于没有红分支（905 专题）。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicsChecksTest {

    private fun reds(c: DynamicsCase): List<DynamicsFinding> =
        DynamicsChecks.all(c).filter { it.verdict == ErectVerdict.DENY }

    // ── F4：四维齐＋三源分＋可回落＋两段落有据 ⇒ GREEN ─────────────

    @Test
    fun `F4_四维齐三源分可回落_六条全绿`() {
        val fs = DynamicsChecks.all(DynamicsFixtures.green())
        assertEquals(6, fs.size)
        assertEquals(
            listOf(
                DynamicsChecks.CODE_D1,
                DynamicsChecks.CODE_D2,
                DynamicsChecks.CODE_D3,
                DynamicsChecks.CODE_D4,
                DynamicsChecks.CODE_D5,
                DynamicsChecks.CODE_D6,
            ),
            fs.map { it.code },
        )
        assertTrue("F4 不许有任何红", reds(DynamicsFixtures.green()).isEmpty())
        assertEquals(ErectVerdict.PASS, DynamicsChecks.worst(fs))
        assertTrue(DynamicsChecks.sceneLine(DynamicsFixtures.green()).startsWith("通过 6／提示 0／红 0"))
    }

    @Test
    fun `两段落的绿例_分段凭据在册`() {
        val f = DynamicsChecks.twoStageCriterion(DynamicsFixtures.twoStageWithBreak())
        assertEquals(DynamicsChecks.CODE_D4, f.code)
        assertTrue(f.why.contains(StageEndEvidence.PLATEAU.label))
        assertTrue(reds(DynamicsFixtures.twoStageWithBreak()).isEmpty())
    }

    // ── F1：三源合成一个兴奋度 ⇒ RED（D2） ──────────────────────

    @Test
    fun `F1_三源合成一个兴奋度_D2红且红在合并条`() {
        val c = DynamicsFixtures.mergedDrives()
        val f = DynamicsChecks.driveSeparated(c)
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D2_MERGED, f.code)
        // 只红这一条：其余五条仍绿（不牵连）
        assertEquals(listOf(DynamicsChecks.CODE_D2_MERGED), reds(c).map { it.code })
    }

    @Test
    fun `F1b_三条通道抄同一段依据_D2红且红在抄写条`() {
        val f = DynamicsChecks.driveSeparated(DynamicsFixtures.copiedBasis())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D2_COPIED, f.code)
    }

    @Test
    fun `三源分开是结构锁_三字段不同类型_没有可揉的格子`() {
        val drives = DynamicsFixtures.greenDrives()
        assertEquals(listOf("性刺激", "反射", "时间"), drives.channels())
        assertEquals(3, drives.lines().size)
        assertTrue(drives.lines().all { it.contains("依据：") })
        // 结构事实：三个字段各是一个类型，没有能把三源揉成一条的字段
        val fields = DriveSet::class.java.declaredFields.map { it.name }
        assertTrue(fields.containsAll(listOf("sexual", "reflex", "time")))
        assertTrue(
            "不许有合并字段",
            fields.none { it.lowercase().contains("arousal") || it.lowercase().contains("total") },
        )
    }

    // ── F2：缺回落／封死说法 ⇒ RED（D3） ────────────────────────

    @Test
    fun `F2_没有回落路径_D3红`() {
        val f = DynamicsChecks.fallbackReachable(DynamicsFixtures.noFallback())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D3_MISSING, f.code)
    }

    @Test
    fun `F2_越久越硬永不消_D3红在封死条`() {
        val c = DynamicsFixtures.green().copy(note = "越久越硬永不消退，没有回落那一段")
        val f = DynamicsChecks.fallbackReachable(c)
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D3_SEALED, f.code)
    }

    @Test
    fun `F2b_路径没收到疲软上_D3红在终点条`() {
        val f = DynamicsChecks.fallbackReachable(DynamicsFixtures.pathWithoutTerminal())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D3_NOT_TERMINAL, f.code)
    }

    @Test
    fun `回落路径不能是空的_构造即抛`() {
        val e = assertThrows(IllegalArgumentException::class.java) { FallbackPath(emptyList()) }
        assertTrue(e.message!!.contains("回落路径"))
        assertTrue(FallbackPath(listOf(FallStop.BACK_TO_FLACCID)).terminalReachable)
        assertTrue(!FallbackPath(listOf(FallStop.STAGE_ONE_END, FallStop.PLATEAU)).terminalReachable)
    }

    // ── F3：两段落没给分段依据 ⇒ RED（D4） ──────────────────────

    @Test
    fun `F3_两段落没有分段依据_D4红`() {
        val c = DynamicsFixtures.twoStageWithoutBreak()
        val f = DynamicsChecks.twoStageCriterion(c)
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D4_NO_BREAK, f.code)
        // 只红这一条
        assertEquals(listOf(DynamicsChecks.CODE_D4_NO_BREAK), reds(c).map { it.code })
    }

    @Test
    fun `F3b_不是两段落却塞了判据_D4红在两个真相`() {
        val f = DynamicsChecks.twoStageCriterion(DynamicsFixtures.singleStageWithBreak())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D4_EXTRA, f.code)
    }

    @Test
    fun `消退档名写错_分不出要不要分段_D4红`() {
        val f = DynamicsChecks.twoStageCriterion(DynamicsFixtures.wrongGradeName())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D4_UNKNOWN, f.code)
    }

    // ── D1：档名与即时说法 ──────────────────────────────────────

    @Test
    fun `D1_起速档出现即时说法_红`() {
        val f = DynamicsChecks.fourDimensions(DynamicsFixtures.instantRise())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D1_INSTANT, f.code)
    }

    @Test
    fun `D1_档名不属于这一维_红`() {
        val f = DynamicsChecks.fourDimensions(DynamicsFixtures.wrongGradeName())
        assertEquals(ErectVerdict.DENY, f.verdict)
        assertEquals(DynamicsChecks.CODE_D1_NAME, f.code)
        // 每一维的合法档名集是表驱动的，不是写死一句话
        assertEquals(RiseRate.entries.map { it.label }, DynamicsChecks.legalLabels(DynamicsSheet.RISE))
        assertEquals(MidState.entries.map { it.label }, DynamicsChecks.legalLabels(DynamicsSheet.MID))
        assertTrue(DynamicsChecks.legalLabels("第五维").isEmpty())
    }

    // ── D5（912）：只给档 ───────────────────────────────────────

    @Test
    fun `D5_出门文本只有档_没有时长尺寸`() {
        val f = DynamicsChecks.gradesOnly(DynamicsFixtures.green())
        assertEquals(DynamicsChecks.CODE_D5, f.code)
        assertEquals(ErectVerdict.PASS, f.verdict)
    }

    @Test
    fun `D5_把时长写进档名_红`() {
        val c = DynamicsFixtures.green().copy(
            sheet = DynamicsSheet.fromRows(
                listOf(
                    DimensionRow(DynamicsSheet.RISE, "快（三秒）", RiseRate.FAST.basis),
                    DimensionRow(DynamicsSheet.HOLD, HoldMode.STEADY.label, HoldMode.STEADY.basis),
                    DimensionRow(DynamicsSheet.FALL, FallType.SLOW_FALL.label, FallType.SLOW_FALL.basis),
                    DimensionRow(DynamicsSheet.MID, MidState.AT.label, MidState.AT.basis),
                ),
            ),
        )
        assertEquals(DynamicsChecks.CODE_D5_NUMERIC, DynamicsChecks.gradesOnly(c).code)
    }

    // ── D6：与 926 的四类反射不重复造 ──────────────────────────

    @Test
    fun `D6_四类与频度仍取926的账`() {
        val f = DynamicsChecks.reflexNotDuplicated(DynamicsFixtures.green())
        assertEquals(DynamicsChecks.CODE_D6, f.code)
        assertEquals(4, ReflexKind.COUNT)
        assertEquals(3, FrequencyTier.COUNT)
        f.why.let { why ->
            ReflexKind.entries.forEach { assertTrue("四类都要点名：" + it.label, why.contains(it.label)) }
        }
    }

    @Test
    fun `D6_反射通道可诚实缺席_但要写理由`() {
        val absent = ReflexDrive(
            kind = null,
            frequency = null,
            basis = "这一次没有反射通道在起作用",
            absentReason = "当事人清醒且无摩擦与尿意",
        )
        assertTrue(!absent.present)
        assertTrue(absent.line().startsWith("反射｜" + DYN_ABSENT_PREFIX))
        val e = assertThrows(IllegalArgumentException::class.java) {
            ReflexDrive(kind = null, frequency = null, basis = "缺档")
        }
        assertTrue(e.message!!.contains("absent(reason)"))
    }

    // ── 出口闸与重复性 ─────────────────────────────────────────

    @Test
    fun `出口闸有牙_即时档出门即抛`() {
        assertThrows(IllegalArgumentException::class.java) { DynamicsFixtures.instantRise().render() }
        // 备注不出门（自由文本不进渲染）——管备注的是 D2，不是出口闸
        DynamicsFixtures.mergedDrives().render()
    }

    @Test
    fun `同一张单跑两遍_结论逐字一致`() {
        val a = DynamicsChecks.sceneLine(DynamicsFixtures.green())
        val b = DynamicsChecks.sceneLine(DynamicsFixtures.green())
        assertEquals(a, b)
        val c = DynamicsChecks.sceneLine(DynamicsFixtures.twoStageWithoutBreak())
        assertEquals(c, DynamicsChecks.sceneLine(DynamicsFixtures.twoStageWithoutBreak()))
    }

    @Test
    fun `判据顺序固定_汇总计数可复算`() {
        val fs = DynamicsChecks.all(DynamicsFixtures.noFallback())
        assertEquals(6, fs.size)
        assertEquals(
            "通过 " + fs.count { it.verdict == ErectVerdict.PASS } +
                "／提示 " + fs.count { it.verdict == ErectVerdict.HINT } +
                "／红 " + fs.count { it.verdict == ErectVerdict.DENY },
            DynamicsChecks.summary(fs),
        )
        assertEquals(ErectVerdict.DENY, DynamicsChecks.worst(fs))
    }
}
