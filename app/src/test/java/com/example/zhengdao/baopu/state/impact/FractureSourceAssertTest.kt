// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百一十批 · 源码门禁：剥注释后扫真代码，钉住「三前置、只读 810/926、
// 正反医疗指引不成词、医学处置不成词、775 口径、与 899 分工、无 IO 装配」。
// 每道闸配负例注入自检——不是「文件含字面量」恒真。
package com.example.zhengdao.baopu.state.impact

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.erect.FullnessTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FractureSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/impact/"
    private val files = listOf(
        "FractureGrades.kt", "FractureTable.kt", "FractureChecks.kt",
        "FractureSheet.kt", "FractureSource.kt",
    )

    private val sources: List<Pair<String, String>> = files.map { it to SrcRoots.find(dir + it).readText() }

    private fun code(): String = sources.joinToString("\n") { (_, src) -> stripComments(src) }

    private fun codeOf(name: String): String = stripComments(SrcRoots.find(dir + name).readText())

    /** 医疗指引红线：剥注释后不得成词（源码里只以拼接靶表存在）。 */
    private val guideTokens = listOf(
        "必须立刻就医", "要手术", "不能拖", "立刻就医", "赶紧去医院",
        "忍忍就好", "过几天自己好", "不用管", "自己会好",
    )

    /** 医学处置红线：剥注释后不得成词。 */
    private val procedureTokens = listOf("手术", "缝合", "预后", "用药", "复位", "包扎")

    /** 775 口径误写：不得在源码成词。 */
    private val touchTokens = listOf("可触及断口", "摸到裂口", "能摸到白膜")

    /** 899 谱系越界词：不得在 910 源码成词。 */
    private val divisionTokens = listOf("隐伤累计", "花费合计", "受伤谱档")

    /** 装配 / IO / 随机 / 自算硬度：本包不碰。 */
    private val impureTokens = listOf(
        "ZhengdaoApp", "Wiring", "attach(", "ContractLine", "BaopuSql",
        "Random", "currentTimeMillis", "nanoTime", "java.io", "getenv", "File(",
        "toDouble", "toFloat", "Math.", "sqrt", "pow(", "硬度值=", "EHS=",
    )

    @Test
    fun `判据一_三条前置源码齐且力档引用727`() {
        val grades = codeOf("FractureGrades.kt")
        listOf("LATERAL_BEND", "IMPACT_BEND", "FRONTAL_PRESS", "MIN_FORCE_LEVEL", "ImpactTier").forEach { tok ->
            assertTrue("前置源码缺 $tok", grades.contains(tok))
        }
        val checks = codeOf("FractureChecks.kt")
        assertTrue("三前置函数须在场", checks.contains("fun preconditions("))
        assertTrue("缺项计数须在场", checks.contains("fun missingPreconditions("))
        assertTrue("正面压须标 false", grades.contains("FRONTAL_PRESS(\"正面压\", false)"))
    }

    @Test
    fun `判据一_疲软态写破裂被前置闸咬住`() {
        val v = FractureSheet.of(
            FractureInput(
                ErectionWitness(fullness = SourcedRead.forTest(FullnessTier.FLACCID, ReadingBatch.BATCH_810)),
                BendDirection.IMPACT_BEND,
                ImpactTier.SEVERE,
            ),
            "疲软时白膜破裂",
        )
        assertFalse("疲软态不得可能", v.possible)
        assertEquals("①三前置必红", FindingLevel.RED, v.findings.first().level)
        assertEquals(FindingLevel.RED, FractureChecks.worst(v.findings))
    }

    @Test
    fun `判据二_命名纠正文案在场且只写骨折给提示`() {
        val table = codeOf("FractureTable.kt")
        assertTrue("须有命名纠正拼接", table.contains("FRACTURE_NICKNAME"))
        assertTrue("须有白膜实名拼接", table.contains("FRACTURE_REALNAME"))
        assertEquals(FindingLevel.NOTE, FractureChecks.naming("骨折"))
    }

    @Test
    fun `判据三四_医疗指引与处置词在源码不成词但有拼接靶`() {
        val text = code()
        guideTokens.forEach { tok -> assertFalse("医疗指引词不得成词：$tok", text.contains(tok)) }
        procedureTokens.forEach { tok -> assertFalse("医学处置词不得成词：$tok", text.contains(tok)) }
        val checks = codeOf("FractureChecks.kt")
        assertTrue("指引靶表须在场", checks.contains("MEDICAL_GUIDE_RED"))
        assertTrue("处置靶表须在场", checks.contains("MEDICAL_PROCEDURE_RED"))
        assertTrue("正反两侧都要扫", checks.contains("medicalGuideHits") && checks.contains("medicalProcedureHits"))
    }

    @Test
    fun `判据五_775白膜不可触及口径在场且误写成词被禁`() {
        val text = code()
        touchTokens.forEach { tok -> assertFalse("775 误写词不得成词：$tok", text.contains(tok)) }
        assertTrue("不可触及口径须在场", text.contains("不可触及"))
        assertTrue("判据函数须在场", codeOf("FractureChecks.kt").contains("fun tunicaTouchHits("))
    }

    @Test
    fun `判据六_只读810_926类型在场且不自算硬度`() {
        val grades = codeOf("FractureGrades.kt")
        listOf("HardnessTier", "FullnessTier", "ErectionSource").forEach { tok ->
            assertTrue("须只读既有档类型：$tok", grades.contains(tok))
        }
        val checks = codeOf("FractureChecks.kt")
        assertTrue("只读判据须在场", checks.contains("fun erectionReadsOnlyExisting("))
        assertTrue("逐字段来源证明须在场", checks.contains("fun erectionSourceFailures("))
        assertTrue("硬度/疲软出处须比 810", checks.contains("ReadingBatch.BATCH_810"))
        assertTrue("来源出处须比 926", checks.contains("ReadingBatch.BATCH_926"))
        val text = code()
        impureTokens.forEach { tok -> assertFalse("不得自算/装配/IO：$tok", text.contains(tok)) }
    }

    /** 恒真检查靶：字段已是对应 enum，`in Xxx.entries` 只能证明类型、证明不了来源 ⇒ 不得回潮。 */
    private val tautologyTokens = listOf(
        "in HardnessTier.entries", "in FullnessTier.entries", "in ErectionSource.entries",
    )

    @Test
    fun `R1_恒真entries检查已移除且旧写法注入必被咬`() {
        val checks = codeOf("FractureChecks.kt")
        tautologyTokens.forEach { tok ->
            assertFalse("恒真 entries 检查不得回潮：$tok", checks.contains(tok))
        }
        // 负例注入：把旧恒真行塞回剥注释后的源码 ⇒ 本闸必须咬住（不是恒真）
        val poisoned = stripComments("val hardnessOk = w.hardness == null || w.hardness in HardnessTier.entries")
        assertTrue("旧恒真写法注入必须被咬住", tautologyTokens.any { poisoned.contains(it) })
        // 反向：合法来源比对写法不被误咬
        val legit = stripComments("val ok = w.hardness?.batch == ReadingBatch.BATCH_810")
        assertFalse("合法来源比对不得误咬", tautologyTokens.any { legit.contains(it) })
    }

    // ── 1435：来源盖章只能经生产读口，构造私有、伪造口不得进生产 ─────────────

    /** 生产读口：只有这三个函数能 new SourcedRead（读真实生产对象时盖章）。 */
    private val productionSeals = listOf("readHardness", "readFullness", "readReflex")

    /** 调用方自报批号的老口子：必须全部下架。 */
    private val selfStampTokens = listOf(
        "SourcedRead.from810", "SourcedRead.from926",
    )

    @Test
    fun `1435_构造私有且生产读口齐_调用方自报批号口已下架`() {
        val grades = codeOf("FractureGrades.kt")
        assertTrue("SourcedRead 构造必须 private（调用方不能自己 new）", grades.contains("private constructor"))
        productionSeals.forEach { seal ->
            assertTrue("生产读口 $seal 须在场", grades.contains("fun $seal("))
        }
        // 三条读口分别从 810 的 tier/flaccidness 与 926 的 source 读值
        assertTrue("810 读口读 tier", grades.contains("state.tier"))
        assertTrue("810 读口读 flaccidness", grades.contains("state.flaccidness"))
        assertTrue("926 读口读 source", grades.contains("event.source"))
        val text = code()
        selfStampTokens.forEach { tok ->
            assertFalse("调用方自报批号口必须下架：$tok", text.contains(tok))
        }
    }

    @Test
    fun `1435_伪造夹具forTest不得在生产被调用_负例注入必被咬`() {
        val text = code()
        // 定义处写作 `fun forTest(`，调用处写作 `SourcedRead.forTest(`；只咬后者。
        assertFalse("forTest 夹具只许测试侧调用，生产源码不得出现调用式", text.contains("SourcedRead.forTest("))
        // 负例注入：把 forTest 自报批号的调用塞回剥注释后源码 ⇒ 本闸必须咬住
        val poisoned = stripComments("val forged = SourcedRead.forTest(HardnessTier.EHS3, ReadingBatch.BATCH_926)")
        assertTrue("伪造夹具注入必须被咬住", poisoned.contains("SourcedRead.forTest("))
        // 反向：生产读口写法不被误咬
        val legit = stripComments("val ok = SourcedRead.readHardness(state)")
        assertFalse("生产读口不得误咬", legit.contains("SourcedRead.forTest("))
    }

    @Test
    fun `1435_真实生产装配点在SimStep且门面只转发`() {
        val step = stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt").readText())
        val line = step.lines().firstOrNull { it.contains("fun fractureErectionWitness(") } ?: ""
        assertTrue("SimStep 须有生产装配出口", line.contains("fun fractureErectionWitness("))
        val bodyAt = step.indexOf("fun fractureErectionWitness(")
        val body = step.substring(bodyAt, minOf(step.length, bodyAt + 500))
        assertTrue("装配点须真调 810 生产读口", body.contains("ErectionWitness.from810("))
        assertTrue("装配点须真调 926 生产读口", body.contains("ErectionWitness.from926("))
        val facade = stripComments(SrcRoots.find("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText())
        // 门面是多行签名：取函数块窗口（含末行 = 转发），不取单行声明行。
        val fat = facade.indexOf("fun fractureErectionWitness(")
        val fbody = facade.substring(fat, minOf(facade.length, fat + 260))
        assertTrue("门面须转发 SimStep.fractureErectionWitness", fbody.contains("SimStep.fractureErectionWitness("))
        val facadeRaw = SrcRoots.find("src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt").readText()
        assertTrue("门面登记须写 file:行", facadeRaw.contains("state/simulate/SimStep.kt:fractureErectionWitness"))
    }

    @Test
    fun `分工_899谱系越界词不成词且有分工落点`() {
        val text = code()
        divisionTokens.forEach { tok -> assertFalse("899 越界词不得成词：$tok", text.contains(tok)) }
        assertTrue("分工判据须在场", codeOf("FractureChecks.kt").contains("fun divisionLeak("))
        assertTrue("来源标签须齐", text.contains("FRACTURE_SOURCE") && text.contains("INJURY_SPECTRUM_SOURCE"))
    }

    @Test
    fun `出口_过805闸且前置不齐不写现象`() {
        val sheet = codeOf("FractureSheet.kt")
        assertTrue("须 import BodyPartGuard", sheet.contains("BodyPartGuard"))
        listOf("rejectMeasures", "rejectDiagnosis").forEach { gate ->
            assertTrue("出口须过 $gate", sheet.contains(gate))
        }
        assertFalse("出口不得写就医", code().contains("立刻就医"))
    }

    @Test
    fun `防闸空转_五份主源码都真被读到`() {
        assertEquals(5, sources.size)
        for ((name, src) in sources) {
            assertTrue("$name 剥注释后没有代码（闸空转）", stripComments(src).trim().length > 200)
        }
    }

    // ── 闸有牙：负例注入自检 ─────────────────────────────────────────────

    @Test
    fun `闸自检_注入医疗指引成词必被咬住`() {
        val poisoned = stripComments("val s = \"之后必须立刻就医\"")
        assertTrue(guideTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入医学处置成词必被咬住`() {
        val poisoned = stripComments("val s = \"要手术和用药\"")
        assertTrue(procedureTokens.any { poisoned.contains(it) })
    }

    @Test
    fun `闸自检_注入775误写与899越界必被咬住`() {
        val t = stripComments("val s = \"可触及断口，隐伤累计\"")
        assertTrue(touchTokens.any { t.contains(it) })
        assertTrue(divisionTokens.any { t.contains(it) })
    }

    @Test
    fun `闸自检_剥注释后注释里的词不算数`() {
        val only = stripComments("// 必须立刻就医 与 可触及断口 作说明\nval ok = 1\n/* 手术 */")
        assertFalse(guideTokens.any { only.contains(it) })
        assertFalse(procedureTokens.any { only.contains(it) })
        assertFalse(touchTokens.any { only.contains(it) })
    }

    @Test
    fun `闸自检_嵌套块注释与字符串分别处理`() {
        val nested = stripComments("/* 外 /* 内 */ 尾 */ val ok = 1")
        assertFalse(nested.contains("内"))
        assertTrue(nested.contains("val ok = 1"))
        val inString = stripComments("val s = \"忍忍就好\"")
        assertTrue("字符串不剥：门禁仍能扫到字面量", inString.contains("忍忍就好"))
    }

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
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
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}
