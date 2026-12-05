package com.example.zhengdao.baopu.state.need

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第一千一百四十五批 · 判据对拍（R1／R3／R5）与三个夹具（F1／F2／F3）。
 *
 * 每个夹具都是「**喂坏例子 ⇒ 红**」，并各配一条**负例**（喂好例子 ⇒ 不红）：
 * 只写正例的判据，把红分支整段删掉也照样全绿 —— 这是 730／905 的教训。
 */
class NeedGuardTest {

    // ── 夹具 F1：新枚举也叫 ThermalBand ⇒ 红 ────────────────────────────────

    @Test
    fun `F1_新枚举也叫ThermalBand即红`() {
        val bad = "internal enum class ThermalBand(val level: Int, val label: String) {\n    COOL(0, \"偏凉\")\n}\n"
        val findings = NeedGuard.nameProblems(bad)
        val dup = findings.filter { it.code == NeedCodes.DUP_NAME }
        assertEquals("撞名必须恰好报一条", 1, dup.size)
        assertEquals(NeedVerdict.RED, dup.single().verdict)
        assertTrue(
            "红必须报在撞名这条码上，消息前缀逐字",
            dup.single().why.startsWith("与 730／658 已占用的维度同名"),
        )
        assertTrue(dup.single().why.contains("ThermalBand"))
    }

    @Test
    fun `F1_负例_三个新名不撞名即不红`() {
        val good = """
            internal enum class HungerTier(val level: Int, val label: String) { FULL(0, "饱") }
            internal enum class RecoverySpanTier(val level: Int, val label: String) { QUARTER(0, "一刻钟") }
            internal enum class ThermalResponse(val level: Int, val label: String, val danger: Boolean) {
                SHIVER(0, "打寒战", false)
            }
        """.trimIndent()
        val findings = NeedGuard.nameProblems(good)
        assertTrue("好例子必须一条红都不出：" + findings.map { it.code }, findings.isEmpty())
    }

    @Test
    fun `F1_撞名只在声明上判_注释里提到730不算`() {
        // 注释由调用方剥掉；这里模拟「剥完」的源码：注释里写着 ThermalBand，但没声明它。
        val stripped = "internal enum class HungerTier(val level: Int, val label: String) { FULL(0, \"饱\") }"
        assertEquals(emptyList<NeedFinding>(), NeedGuard.nameProblems(stripped).filter { it.code == NeedCodes.DUP_NAME })
        // 反向自检：解析器不是恒空 —— 把同一个名字写成声明，它必须认出来。
        assertTrue("ThermalBand" in NeedGuard.declaredNames("enum class ThermalBand(val level: Int)"))
    }

    @Test
    fun `R1_缺一维即红`() {
        val missingThermal = """
            internal enum class HungerTier(val level: Int, val label: String) { FULL(0, "饱") }
            internal enum class RecoverySpanTier(val level: Int, val label: String) { QUARTER(0, "一刻钟") }
        """.trimIndent()
        val findings = NeedGuard.nameProblems(missingThermal)
        val miss = findings.filter { it.code == NeedCodes.DIM_MISSING }
        assertEquals(1, miss.size)
        assertTrue(miss.single().why.contains("ThermalResponse"))
    }

    @Test
    fun `R1_三维齐即过码`() {
        val src = """
            internal enum class HungerTier(val level: Int, val label: String) { FULL(0, "饱") }
            internal enum class RecoverySpanTier(val level: Int, val label: String) { QUARTER(0, "一刻钟") }
            internal enum class ThermalResponse(val level: Int, val label: String, val danger: Boolean) {
                SHIVER(0, "打寒战", false)
            }
        """.trimIndent()
        val dims = NeedGuard.checkAll(src).filter { it.code == NeedCodes.OK_DIMS }
        assertEquals(1, dims.size)
        assertEquals(NeedVerdict.PASS, dims.single().verdict)
    }

    // ── 夹具 F2：饿写成「很累」⇒ 红 ─────────────────────────────────────────

    @Test
    fun `F2_饿写成很累即红`() {
        val findings = NeedGuard.hungerProblems("很累")
        val red = findings.filter { it.code == NeedCodes.HUNGER_AS_TIRED }
        assertEquals(1, red.size)
        assertTrue(red.single().why.startsWith("饿档写成了「累」族词"))
        assertTrue(red.single().why.contains("累"))
    }

    @Test
    fun `F2_负例_手抖与想吃不红`() {
        assertEquals(emptyList<NeedFinding>(), NeedGuard.hungerProblems("手抖"))
        assertEquals(emptyList<NeedFinding>(), NeedGuard.hungerProblems("冒虚汗、站不起来"))
        assertEquals(emptyList<NeedFinding>(), NeedGuard.hungerProblems("肚子空响、想吃东西"))
    }

    @Test
    fun `R5_leanOf_两个方向都能判出来`() {
        assertEquals(NeedLean.HUNGER, NeedGuard.leanOf("手抖，想吃东西"))
        assertEquals(NeedLean.TIRED, NeedGuard.leanOf("想躺一会儿"))
        // 「很累」走的是累族词，不是饿的标记。
        assertEquals(NeedLean.TIRED, NeedGuard.leanOf("很累"))
        // 都不命中 ⇒ 不明。**绝不默认成饿**：默认成饿，正是本单要防的那个错。
        assertEquals(NeedLean.UNCLEAR, NeedGuard.leanOf("肚子空响"))
        assertEquals(NeedLean.UNCLEAR, NeedGuard.leanOf("手抖，可是也想躺"))
    }

    // ── 夹具 F3：恢复写「45 分钟」⇒ 红 ──────────────────────────────────────

    @Test
    fun `F3_恢复写45分钟即红`() {
        val findings = NeedGuard.recoveryProblems("45 分钟")
        val red = findings.filter { it.code == NeedCodes.NUMERIC_LEAK }
        assertEquals(1, red.size)
        assertTrue(red.single().why.startsWith("歇回档只写「半天」「几天」这种相对说法"))
        assertTrue(red.single().why.contains("分钟"))
    }

    @Test
    fun `F3_负例_四个相对说法与档名都不红`() {
        RecoverySpanTier.entries.forEach { span ->
            assertEquals(span.label, emptyList<NeedFinding>(), NeedGuard.recoveryProblems(span.label))
        }
        // 「一刻钟」是档名不是读数：把它拦掉，判据就会误伤自己的表。
        assertEquals(emptyList<NeedFinding>(), NeedGuard.recoveryProblems("一刻钟"))
    }

    @Test
    fun `R3_读数单位与数字分头命中`() {
        assertTrue(NeedGuard.digitHits("45 分钟").isNotEmpty())
        assertTrue(NeedGuard.unitHits("45 分钟").isNotEmpty())
        assertTrue(NeedGuard.unitHits("三十七度").isEmpty())
        assertTrue(NeedGuard.unitHits("三十七摄氏度").isNotEmpty())
        assertTrue(NeedGuard.numericProblems("半天").isEmpty())
    }

    @Test
    fun `R3_所有档位行零数值_全组合`() {
        HungerTier.entries.forEach { hunger ->
            RecoverySpanTier.entries.forEach { rest ->
                ThermalResponse.entries.forEach { thermal ->
                    val line = NeedSnapshot(hunger, rest, thermal).line()
                    assertTrue("档位行出现数字：" + line, NeedGuard.digitHits(line).isEmpty())
                    assertTrue("档位行出现读数单位：" + line, NeedGuard.unitHits(line).isEmpty())
                }
            }
        }
    }

    @Test
    fun `R3_危险信号在档位行里带说明`() {
        val line = NeedSnapshot(HungerTier.STARVING, RecoverySpanTier.SEVERAL_DAYS, ThermalResponse.NO_SHIVER).line()
        assertTrue(line.contains("不抖了"))
        assertTrue(line.contains("危险信号"))
        // 非危险档不许挂这条说明，否则危险标志就形同虚设。
        val safe = NeedSnapshot(HungerTier.STARVING, RecoverySpanTier.SEVERAL_DAYS, ThermalResponse.TREMBLE).line()
        assertFalse(safe.contains("危险信号"))
    }

    @Test
    fun `R3_零数值闸真的会抛`() {
        val thrown = runCatching { NeedGuard.rejectNumeric("歇 45 分钟") }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
        assertTrue(thrown!!.message!!.startsWith("档位与现象只写档、不写读数"))
        // 805 那把尺子也真的在出口上：带长度单位的行必须被拦。
        val shape = runCatching { NeedGuard.rejectShape("手长 15 厘米") }.exceptionOrNull()
        assertTrue(shape is IllegalArgumentException)
    }

    // ── 表整体读数 ──────────────────────────────────────────────────────────

    @Test
    fun `表整体零红_且过码齐全`() {
        val findings = NeedGuard.catalogFindings()
        assertEquals(emptyList<String>(), findings.filter { it.verdict == NeedVerdict.RED }.map { it.code })
        val codes = findings.map { it.code }
        listOf(
            NeedCodes.OK_SIGNS, NeedCodes.OK_RECOVERY, NeedCodes.OK_DANGER, NeedCodes.OK_NUMERIC,
        ).forEach { assertTrue("缺过码 " + it, it in codes) }
        assertTrue(NeedGuard.summary(findings).contains("红=0"))
    }

    @Test
    fun `码册_不重复`() {
        assertEquals(NeedCodes.ALL.size, NeedCodes.ALL.toSet().size)
        assertTrue(NeedCodes.ALL.size >= 12)
    }
}
