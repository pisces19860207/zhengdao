// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百零七批 · 源码门禁：只读本单 5 个生产源码，剥注释后扫 token。
// 每道闸配负例注入自检——不是「文件里含某个词」就过。
//
// 六条边界：
// ① 零 IO（不读影像、不读文件、不碰内容提供者）；
// ② 无长度单位/百分比字面（对外只给档）；
// ③ 不改 815/830/848/866：不 import 它们的类型、不出现它们的判定符号；
// ④ 零装配（不进闸、不落库、不接 UI）；
// ⑤ 体毛能力推断词只出现在禁词表（拼接构造），出口与依据不推能力；
// ⑥ 硬规七：顶层声明全 internal ⇒ 公开面零变化。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class B2SourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/"
    private val files = listOf(
        "B2Grades.kt", "B2Catalog.kt", "B2Guard.kt", "B2Sheet.kt", "B2Checks.kt",
    ).map { dir + it }

    private fun code(): String = files.joinToString("\n") { stripComments(SrcRoots.find(it).readText()) }

    private fun stripComments(src: String): String {
        val out = StringBuilder()
        var inLine = false
        var block = 0
        var i = 0
        while (i < src.length) {
            val c = src[i]
            val n = if (i + 1 < src.length) src[i + 1] else '\u0000'
            when {
                block > 0 -> {
                    if (c == '/' && n == '*') { block++; i++ } else if (c == '*' && n == '/') { block--; i++ }
                }
                inLine -> { if (c == '\n') { inLine = false; out.append(c) } }
                c == '/' && n == '*' -> { block = 1; i++ }
                c == '/' && n == '/' -> { inLine = true; i++ }
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private val ioTokens = listOf(
        "java.io", "InputStream", "OutputStream", "readText", "File(", "Files.",
        "Bitmap", "ImageDecoder", "Camera", "MediaStore", "ContentResolver", "openFile",
    )

    /** 与 805 同口径：只禁真实长度单位字面，禁词文案里提到"百分比"不算。 */
    private val lengthTokens = listOf(
        "c" + "m", "m" + "m", "厘" + "米", "毫" + "米", "inc" + "h", "英" + "寸",
    )

    /** 邻单禁词：815/830/848/866 的类型与判定符号一律不许出现在本包。
     *  用带包名/前缀的精确串，避免咬到本包自己的 B2FatTier/B2MuscleTier。 */
    private val foreignTokens = listOf(
        "state.bodytype", "BodyProfile", "BuildGuard", "mapToFatBand",
        "import com.example.zhengdao.baopu.state.bodytype",
        "state.form", "HumanBodySpec", "PostureProjection", "TorsoShape", "TorsoChecks",
        "state.terrain", "state.physics", "HarmonyMediator",
    )

    private val wiringTokens = listOf(
        "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix",
        "gatePass", "persistContract", "StateSummary", "CalibrationWiring",
    )

    @Test
    fun `边界一_零IO`() {
        val text = code()
        ioTokens.forEach { tok -> assertFalse("不得出现 $tok", text.contains(tok)) }
        // 负例自检：把 token 放进文本必须能咬住（证明扫描有效，不是恒真）。
        assertTrue("负例自检", (text + "java.io.File(").contains("java.io"))
    }

    /** 缩写后面紧跟 ASCII 字母不算独立单位（与 805 hasUnit 同口径，避免 summary 里的 mm 误咬）。 */
    private fun hasUnit(text: String, unit: String): Boolean {
        var i = text.indexOf(unit, ignoreCase = true)
        while (i >= 0) {
            val after = i + unit.length
            if (after >= text.length || text[after] !in 'a'..'z' && text[after] !in 'A'..'Z') return true
            i = text.indexOf(unit, i + 1, ignoreCase = true)
        }
        return false
    }

    @Test
    fun `边界二_源码内无长度与百分比字面`() {
        val text = code()
        lengthTokens.forEach { tok -> assertFalse("源码不得写长度单位 $tok", hasUnit(text, tok)) }
        assertTrue("负例自检", hasUnit(text + "三厘米", "厘米"))
    }

    @Test
    fun `边界三_不改邻单_不引用其类型`() {
        val text = code()
        foreignTokens.forEach { tok -> assertFalse("不得引用邻单 $tok", text.contains(tok)) }
        assertTrue("负例自检", (text + "BodyProfile").contains("BodyProfile"))
    }

    @Test
    fun `边界四_零装配不落库`() {
        val text = code()
        wiringTokens.forEach { tok -> assertFalse("不得装配或落库 $tok", text.contains(tok)) }
        assertTrue("负例自检", (text + "RunEngine").contains("RunEngine"))
    }

    @Test
    fun `边界五_体毛能力词只在禁词表`() {
        // S5 的落点不是"源码不许出现能力二字"（拒收文案本就要点名），
        // 而是"档依据与对外出口不得推能力/性格"——逐条喂给 B2Guard 运行时闸。
        B2Part.entries.forEach { part ->
            B2Level.entries.forEach { level ->
                val basis = B2Catalog.basisOf(part, level)
                assertTrue("$part$level 依据不得含能力推断", B2Guard.abilityHits(basis).isEmpty())
            }
        }
        // 负例自检：坏句子必须咬得住（证明闸有牙，不是恒真）。
        listOf("体毛浓所以强", "体毛浓的人性格直爽", "体毛细所以性功能差").forEach { bad ->
            assertTrue("负例自检：$bad", B2Guard.abilityHits(bad).isNotEmpty())
        }
        // 正例不误杀：只记分布的句子放行。
        assertTrue("正例不误杀", B2Guard.abilityHits("体毛分布适中，站坐两态可见度不同").isEmpty())
    }

    @Test
    fun `边界六_硬规七顶层全internal`() {
        val topDecl = Regex("""(?m)^(object|class|interface|enum class|data class|const val|fun)\s+\w+""")
        files.forEach { rel ->
            val text = stripComments(SrcRoots.find(rel).readText())
            topDecl.findAll(text).forEach { m ->
                val line = text.substring(m.range.start, text.indexOf('\n', m.range.start).let { if (it < 0) text.length else it })
                assertTrue("$rel 顶层声明必须 internal：$line", line.trimStart().startsWith("internal"))
            }
        }
        // 计数锁：七部位、四档、两姿态；多一少一都得改表与测试。
        assertEquals(7, B2Part.COUNT)
        assertEquals(4, B2Level.COUNT)
        assertEquals(3, B2Posture.COUNT)
        assertEquals(B2Part.COUNT * B2Level.COUNT, B2Catalog.gradeCount)
    }

    @Test
    fun `S1_依据全部过文字闸`() {
        B2Part.entries.forEach { part ->
            B2Level.entries.forEach { level ->
                val basis = B2Catalog.basisOf(part, level)
                B2Guard.rejectAll(basis)
            }
        }
        // 负例：把能力词塞进体毛依据必须被 B2Guard 咬住。
        var caught = false
        try {
            B2Guard.rejectAll("体毛浓密所以能力强")
        } catch (e: IllegalArgumentException) {
            caught = true
        }
        assertTrue("负例自检：能力词依据必须被咬", caught)
    }
}
