// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百三十四批 · 常态位与 747 闭集对齐（R1–R7）。
//
// 病根（逐行核过）：CardSheetTypes 三格 normalWord 写了「中／适中」，而 747 五官三行的闭集
// 里没有这两个词（眉 浓／淡／平／剑／弯／断；鼻 高挺／塌／鹰钩／小翘／鼻头肉；唇 薄／厚／…）
// ⇒ 常态位是虚构档；真卡写「适中」会被 accepts 拒（CardSheetChecks:200／CardSheetEdit:149）。
// 本单三件：① 三格改 null ② init 护栏（越界即初始化红）③ 越界用例（不等真卡被拒）。
//
// 判据必须喂坏例子：只写 `assertTrue(护栏存在)` 会是恒真；这里真造越界对象，断言 init 就抛。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.ReportFixtures

import com.example.zhengdao.baopu.state.anchor.AnchorFields
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NormalWord1334Test {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet"
    private val reportRel = "1334-交付-2026-12-13.md"

    private fun repoRoot(): File = if (File(pkgDir).isDirectory) File(".") else File("..")

    private fun entry(id: String): RecEntry = Recognizable.ALL.first { it.id == id }

    /** 剥注释后看代码（注释里提到不算在册）。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    // ── R1 三个常态位为 null ────────────────────────────────────────────

    @Test
    fun `R1 五官三格常态位已撤`() {
        listOf("face.brows", "face.nose", "face.lips").forEach { id ->
            assertEquals("$id 的常态位须为空集（normalWord = null）", emptySet<String>(), entry(id).normalWords)
        }
        assertEquals("四组十一条目一个常态词都不许登记", emptySet<String>(), RecognitionRules.NORMAL_WORDS)
        // 反向：撤的是「常态位」，不是整格——鼻仍能收 747 真档。
        assertTrue("鼻仍须可收 747 真档：${entry("face.nose").words}", entry("face.nose").words.contains("高挺"))
        println("[读数] R1 三格常态位=${listOf("face.brows", "face.nose", "face.lips").map { it to entry(it).normalWords }}｜NORMAL_WORDS=${RecognitionRules.NORMAL_WORDS}")
    }

    // ── R2 护栏：越界常态词 ⇒ 初始化即红 ──────────────────────────────────

    @Test
    fun `R2 越界常态词初始化即红`() {
        val ex = assertThrows(IllegalArgumentException::class.java) {
            Recognizable.present(
                RecGroup.FACE, "face.nose", "nose", "鼻", "AnchorSpecTable.kt:60（1212 §一 鼻梁）",
                normalWord = "适中",
            )
        }
        assertTrue("红在常态词越界：${ex.message}",
            ex.message.orEmpty().startsWith("条目 face.nose 的常态档"))

        // 反向 1：闭集内的常态词不抛 —— 护栏不是恒红（否则等于把机制焊死）。
        val ok = Recognizable.present(
            RecGroup.FACE, "face.nose", "nose", "鼻", "AnchorSpecTable.kt:60（1212 §一 鼻梁）",
            normalWord = "高挺",
        )
        assertEquals("合法常态词须真被收下", setOf("高挺"), ok.normalWords)

        // 反向 2：不经过 present、直接构造 RecEntry 也拦得住（护栏在 init 里，不在工厂里）。
        assertThrows(IllegalArgumentException::class.java) {
            RecEntry(
                id = "face.lips", group = RecGroup.FACE, fieldId = "lips", cn = "唇",
                caliber = "AnchorSpecTable.kt:61", normalWords = setOf("适中"),
                wordsOf = { listOf("薄", "厚") },
            )
        }

        // 反向 3：未落码格（words 恒空）更不许挂常态词。
        assertThrows(IllegalArgumentException::class.java) {
            RecEntry(
                id = "voice.pitch", group = RecGroup.VOICE, fieldId = "pitch", cn = "音高",
                caliber = "CardSheetFields.kt:188", absentReason = "规格未落码", normalWords = setOf("中"),
            )
        }
        println("[读数] R2 越界 message=「${ex.message}」｜合法常态词 收下=高挺")
    }

    // ── R3 accepts 未改（卡层仍是表外即拒）──────────────────────────────

    @Test
    fun `R3 accepts 未改 表外值仍拒`() {
        assertEquals("鼻闭集须逐字仍是 747 那五个",
            listOf("高挺", "塌", "鹰钩", "小翘", "鼻头肉"), SheetFields.field("nose").words())
        assertFalse("鼻不收「适中」", SheetFields.field("nose").accepts("适中"))
        assertFalse("唇不收「适中」", SheetFields.field("lips").accepts("适中"))
        assertFalse("眉不收「中」", SheetFields.field("brows").accepts("中"))
        assertTrue("鼻仍收真档", SheetFields.field("nose").accepts("高挺"))
        assertFalse("空串仍拒", SheetFields.field("nose").accepts(""))

        // 源码门禁：accepts 的三段（非空＋有闭集＋词在表内）一个都不许少（放宽就是 F2 变异）。
        val code = stripComments(File(repoRoot(), "$pkgDir/CardSheetTypes.kt").readText())
        val acceptsLine = code.lines().firstOrNull { it.contains("fun accepts(") }.orEmpty()
        assertTrue("accepts 签名须仍在：$acceptsLine", acceptsLine.isNotEmpty())
        listOf("isNotBlank()", "hasClosedSet", "in words()").forEach { token ->
            assertTrue("accepts 须仍含「$token」：$acceptsLine", acceptsLine.contains(token))
        }
        // 负例自检：放宽成「有值就收」的写法不许被这条判据放过。
        assertFalse("负例须被抓", "fun accepts(value: String): Boolean = value.isNotBlank()".contains("in words()"))
        println("[读数] R3 $acceptsLine")
    }

    // ── R4 747 档表零改动（三行闭集逐字在册）────────────────────────────

    @Test
    fun `R4 747 五官三行闭集逐字在册`() {
        assertEquals("眉行", listOf("浓", "淡", "平", "剑", "弯", "断"), AnchorFields.spec("face.brows").words)
        assertEquals("鼻行", listOf("高挺", "塌", "鹰钩", "小翘", "鼻头肉"), AnchorFields.spec("face.nose").words)
        assertEquals("唇行", listOf("薄", "厚", "上薄下厚", "唇色深", "唇色浅", "嘴角上扬", "嘴角下垂"),
            AnchorFields.spec("face.lips").words)
        // 反向：真给 747 补一个常态词（顺手补档＝F3 变异）⇒ 这里当场红，常态位的 null 才有意义。
        listOf("face.brows" to "中", "face.nose" to "适中", "face.lips" to "适中").forEach { (id, w) ->
            assertFalse("$id 不许有常态词「$w」", AnchorFields.spec(id).words.contains(w))
        }
        println("[读数] R4 眉=${AnchorFields.spec("face.brows").words}｜鼻=${AnchorFields.spec("face.nose").words}")
    }

    // ── R6 硬规七（cardsheet 包仍 5 文件、顶层全 internal）────────────────

    @Test
    fun `R6 硬规七 公开面零变化`() {
        val files = File(repoRoot(), pkgDir).walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.name to it.readText() }
        assertEquals("cardsheet 包仍恰好 5 个源文件（本单不新开生产文件）", 5, files.size)

        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        val violations = files.flatMap { (name, text) ->
            text.lines().mapIndexed { i, raw -> i + 1 to raw.substringBefore("//") }
                .filter { (_, line) ->
                    line.isNotEmpty() && !line.first().isWhitespace() &&
                        !line.startsWith("internal ") && !line.startsWith("private ") &&
                        !line.startsWith("@") && decl.containsMatchIn(line)
                }
                .map { (n, line) -> "$name:L$n:$line" }
        }
        assertTrue("顶层不许非 internal 声明，实为 $violations", violations.isEmpty())
        // 负例自检：public 类必须被数到（否则本判据恒真）。
        assertTrue("负例须被抓", decl.containsMatchIn("class Leaky {"))
        println("[读数] R6 文件 ${files.keys.sorted()}｜公开顶层 0")
    }

    // ── R7 交付报告首行 DONE ───────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        val root = repoRoot().canonicalFile
        val report = listOf(
            File(root, "docs/批次报告/$reportRel"),
            File(root, reportRel),
            File(root.parentFile ?: root, reportRel),
        ).firstOrNull { it.isFile }
        assertTrue("缺交付报告（树内或工作区根）：$reportRel", report != null)
        // 1340：改走同一条生产断言（只认 DONE + 空格），返回值就是 trim 后的首行。
        val first = ReportFixtures.assertDoneFirstLine(report!!)
        println("[读数] R7 首行 $first")
    }
}
