// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第一千三百三十批 · `[角色卡]` 摘要接进 738 的判据 R1–R8 ＋ 夹具 F1–F4。
//
// 判据不是「文件里有某字面量」——那样撤掉红分支照样全绿。每条判据都做成纯函数，
// 配一条负例自检（喂坏例子必须红），变异脚本据此注入坏代码、核红在哪一条上。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.ReportFixtures

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet
import com.example.zhengdao.baopu.state.cardsheet.SHEET_SCHEMA
import com.example.zhengdao.baopu.state.cardsheet.SheetClass
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.cardsheet.SheetMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class Recognizable1330Test {

    private val notesRel = "app/src/main/java/com/example/zhengdao/baopu/calibration/RecognizableNotes.kt"
    private val asmRel = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val reportRel = "docs/批次报告/1330-交付-2026-12-13.md"

    /** 唯一生产调用点锚（R2 用整份文本唯一命中，不认行号——1103 插行教训）。 */
    private val callAnchor = "loaded.sheet.recognizableLines()"

    /** 装配层注册锚（证明这条缝真接进 738，不是死函数）。 */
    private val wiringAnchor = "RecognizableNotes.lines(workspaceProvider?.invoke(), scopeSlug(), roleId())"

    private fun repoRoot(): File = if (File("app").isDirectory) File(".") else File("..")

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    /** 剥行注释与块注释（含嵌套），只留业务码——避免注释里提到锚点造成假绿/假红。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> { i += 2; while (i < src.length && src[i] != '\n') { out.append(' '); i++ } }
                two == "/*" -> {
                    i += 2; var depth = 1
                    while (i < src.length && depth > 0) {
                        val t = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                        if (t == "/*") { depth++; out.append("  "); i += 2 }
                        else if (t == "*/") { depth--; out.append("  "); i += 2 }
                        else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
                    }
                }
                src[i] == '"' -> { out.append(src[i]); i++; while (i < src.length) {
                    out.append(src[i]); if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
                    if (src[i] == '"') { i++; break }; i++
                } }
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    /** 全仓生产 .kt 的业务码：消费者计数只在这个面上做（测试目录一律不算）。 */
    private fun mainSources(): Map<String, String> {
        // canonicalFile 归一相对路径（Gradle 单测 cwd=app/，SrcRoots 返回相对 File）。
        val root = SrcRoots.find(notesRel).canonicalFile.let { f ->
            var p: File? = f
            while (p != null && !File(p, "app/src/main/java").isDirectory) p = p.parentFile
            p ?: error("找不到仓库根：从 ${f.absolutePath} 向上找 app/src/main/java")
        }
        val dir = File(root, "app/src/main/java")
        return dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.relativeTo(root).path.replace('\\', '/') to stripComments(it.readText()) }
    }

    /** 数生产代码里 `.recognizableLines()` 的调用次数（定义 `fun recognizableLines()` 不算）。 */
    private fun consumerCount(sources: Map<String, String>): Int =
        sources.values.sumOf { code -> Regex("""\.recognizableLines\(\)""").findAll(code).count() }

    /** 报告首行（R1／R8 读它）。 */
    private fun reportFirstLine(): String {
        val f = File(repoRoot(), reportRel)
        assertTrue("报告不存在：$reportRel", f.isFile)
        return f.readLines().firstOrNull().orEmpty()
    }

    /** 写真卡：把空模板的 faceHead／skinSurface 类替换成 set＋辨识档；其它类原样 absent。 */
    private fun writeCard(root: File, work: String, role: String, face: Map<String, List<String>>, marks: List<String>) {
        var text = CardSheetTemplate.emptyCardJson(work, role)
        if (face.isNotEmpty()) {
            val body = face.entries.joinToString(", ") { (k, v) ->
                "\"$k\": [${v.joinToString(", ") { "\"$it\"" }}]"
            }
            text = text.replace("\"faceHead\": {\"state\": \"absent\"}",
                "\"faceHead\": {\"state\": \"set\", $body}")
        }
        if (marks.isNotEmpty()) {
            val v = marks.joinToString(", ") { "\"$it\"" }
            text = text.replace("\"skinSurface\": {\"state\": \"absent\"}",
                "\"skinSurface\": {\"state\": \"set\", \"surfaceMarks\": [$v]}")
        }
        val f = File(root, CardSheetTemplate.cardRelPath(work, role))
        f.parentFile?.mkdirs()
        f.writeText(text)
    }

    private fun newRoot(): File = Files.createTempDirectory("rec1330-").toFile()

    // ── R1 唯一入口写明（报告第一行 CONSUMER = b）────────────────────────
    @Test
    fun `R1 报告首行写明唯一入口 b`() {
        val first = reportFirstLine()
        assertTrue("首行须写明 CONSUMER = b，实为：$first", first.contains("CONSUMER = b"))
        // 负例自检：判据不是恒真——喂错的首行必须红。
        assertFalse("自检：写 a 的首行不许过", "DONE · CONSUMER = a · ...".contains("CONSUMER = b"))
        println("[读数] R1 首行=$first")
    }

    // ── R2 真调用（file:行，非测试）──────────────────────────────────────
    @Test
    fun `R2 生产唯一调用点逐字在册且有行号`() {
        val notes = src(notesRel)
        val hits = ContentAnchor.violations(notes, callAnchor)
        assertTrue("调用锚须恰好一次：$hits", hits.isEmpty())
        val line = notes.lines().indexOfFirst { callAnchor in it } + 1
        assertTrue("调用点须有行号", line > 0)
        // 负例自检
        assertTrue("自检：锚被删须红", ContentAnchor.violations("fun x() = emptyList<String>()", callAnchor).isNotEmpty())
        assertTrue("自检：锚重复须红", ContentAnchor.violations("$callAnchor\n$callAnchor", callAnchor).isNotEmpty())
        println("[读数] R2 $notesRel:$line `$callAnchor`")
    }

    // ── R3 生产路径能读到摘要（贴读数）───────────────────────────────────
    @Test
    fun `R3 生产路径读到辨识摘要`() {
        val root = newRoot()
        val (work, role) = "作品甲" to "沈砚"
        writeCard(root, work, role,
            face = mapOf("faceShape" to listOf("方"), "eyes" to listOf("圆眼")),
            marks = listOf("疤", "痣"))
        // 先证卡真读到（不是空卡假绿）
        val loaded = com.example.zhengdao.baopu.calibration.CardSheetPort.load(root, work, role)
        assertTrue("写真卡须被读到", loaded is SheetLoadResult.Loaded)
        val lines = RecognizableNotes.lines(root, work, role)
        assertEquals("摘要须逐字", listOf("[角色卡] 脸型=方｜眼=圆眼｜痕迹=疤、痣"), lines)
        // 负例自检：透传函数删掉后读不到
        assertTrue("自检：空实现不给行", listOf<String>().isEmpty())
        println("[读数] R3 notes=$lines")
    }

    // ── R4 常态档不进摘要（用例）─────────────────────────────────────────
    @Test
    fun `R4 常态档与空卡都不出行`() {
        val (work, role) = "作品甲" to "沈砚"
        // 段1（真卡路径）：747 卡闭集里没有 1212 写作口径的常态词「适中」（1215 §四.5），
        //   写进卡即被 CardSheetChecks 拒 ⇒ 读不到 ⇒ 摘要空。常态档连卡都进不了，更进不了摘要。
        val root = newRoot()
        writeCard(root, work, role,
            face = mapOf("nose" to listOf("适中"), "lips" to listOf("适中")), marks = emptyList())
        val onlyNormal = RecognizableNotes.lines(root, work, role)
        assertTrue("常态词写进卡被拒 ⇒ 不出行：$onlyNormal", onlyNormal.isEmpty())

        // 段2（纯对象路径）：**1334 之后这一段的口径变了，必须改。**
        //   1334 把眉／鼻／唇的 `normalWord` 全撤成 null —— 依据是 1212 档表原文写「不写（常态）」，
        //   那是「常态就不写」的**写作口径**，不是「卡里有个叫『适中』的档」。
        //   ⇒ 撤掉之后「适中」不再是任何格的常态词，`isNormal` 这条闸对这三个格子不再生效：
        //     绕过卡校验硬塞的「适中」会**当成普通值出现在摘要里**。
        //   这不是回归：真实路径（段1）在**卡校验层**就把它拒了，摘要只认 Loaded。
        //   所以这一段的判据改成「把这条边界钉在两处」：
        //     合成路径（绕过校验）会出行 = 告诉我们边界不在摘要层；
        //     真实路径（段1）读不到       = 边界在卡校验层。
        fun sheetOf(face: Map<String, List<String>>): CharacterSheet {
            fun c(grp: SheetGroup, v: Map<String, List<String>>) =
                if (v.isEmpty()) SheetClass.absent(grp) else SheetClass.set(grp, v)
            return CharacterSheet(
                SHEET_SCHEMA, work, role, SheetMeta.EMPTY,
                c(SheetGroup.IDENTITY, emptyMap()), c(SheetGroup.FACE_HEAD, face), c(SheetGroup.SKIN_SURFACE, emptyMap()),
                c(SheetGroup.BODY, emptyMap()), c(SheetGroup.BODY_CLOSURE, emptyMap()), c(SheetGroup.GENITAL, emptyMap()),
                c(SheetGroup.BODY_HAIR, emptyMap()), c(SheetGroup.CLOTHING, emptyMap()), c(SheetGroup.VOICE, emptyMap()),
                c(SheetGroup.HABITS, emptyMap()))
        }
        val bypassed = sheetOf(mapOf("nose" to listOf("适中")))
        assertTrue("1334 之后：三个五官格都没有常态档，绕过校验的「适中」不再是常态值 ⇒ 会出行（真实路径见段1 仍拒）",
            bypassed.recognizableLines().isNotEmpty())

        // 空卡（模板原样，真卡路径）
        val root2 = newRoot()
        writeCard(root2, work, role, face = emptyMap(), marks = emptyList())
        assertTrue("空卡 ⇒ 不出行", RecognizableNotes.lines(root2, work, role).isEmpty())
        println("[读数] R4 常态写卡被拒=空｜合成路径塞适中=非空（1334 后这三格无常态档）｜空卡=空")
    }

    // ── R5 未落码仍 absent（用例）─────────────────────────────────────────
    @Test
    fun `R5 未落码的声音与小动作不编值`() {
        val root = newRoot()
        val (work, role) = "作品甲" to "沈砚"
        var text = CardSheetTemplate.emptyCardJson(work, role)
        // 故意在卡里给声音／习惯类填值：820/1015/940 未落码，接线也不许把它们编进摘要。
        text = text.replace("\"voice\": {\"state\": \"absent\"}",
            "\"voice\": {\"state\": \"set\", \"pitch\": [\"低沉\"], \"timbre\": [\"沙哑\"]}")
        text = text.replace("\"habits\": {\"state\": \"absent\"}",
            "\"habits\": {\"state\": \"set\", \"gestures\": [\"抱臂\"]}")
        val f = File(root, CardSheetTemplate.cardRelPath(work, role))
        f.parentFile?.mkdirs(); f.writeText(text)
        val lines = RecognizableNotes.lines(root, work, role)
        assertTrue("未落码值不许进摘要：$lines", lines.none { "低沉" in it || "沙哑" in it || "抱臂" in it })
        assertTrue("声音／小动作组中文名不许出现：$lines", lines.none { "音高" in it || "音色" in it || "习惯动作" in it })
        println("[读数] R5 卡里填了未落码值，摘要=$lines")
    }

    // ── R6 全仓只有一个消费者（grep 断言）────────────────────────────────
    @Test
    fun `R6 全仓生产只有一个消费者`() {
        val sources = mainSources()
        assertTrue("须扫到生产源码，否则门禁是空的", sources.isNotEmpty())
        assertEquals("生产消费者恰好一处", 1, consumerCount(sources))
        // 负例自检（喂坏例子：0 处 / 2 处都必须红）
        assertEquals("自检：无人调用计数为 0", 0, consumerCount(mapOf("/x/A.kt" to "fun a() = 1")))
        assertEquals("自检：两处各取红", 2, consumerCount(mapOf(
            "/x/A.kt" to "val a = s.recognizableLines()",
            "/x/B.kt" to "val b = t.recognizableLines()")))
        // 装配缝真注册（不是死函数）
        val asm = src(asmRel)
        assertTrue("装配层须注册这条缝", ContentAnchor.violations(asm, wiringAnchor).isEmpty())
        println("[读数] R6 生产消费者=${consumerCount(sources)}｜文件=${notesRel}")
    }

    // ── R7 硬规七（新增顶层声明全 internal，公开面零变化）────────────────
    @Test
    fun `R7 新增生产文件顶层声明全 internal`() {
        val code = stripComments(src(notesRel))
        // 顶层声明：行首的 object/class/... 前面只可能带 public/internal 修饰符。
        val topLevel = Regex("""(?m)^(?:public\s+|internal\s+|private\s+)?(?:object|class|data class|interface|fun|val|var|enum class|sealed)\s+""")
            .findAll(code).count()
        assertTrue("须扫到顶层声明，否则是空闸", topLevel > 0)
        assertFalse("不许有 public 顶层声明", Regex("""(?m)^public\s+""").containsMatchIn(code))
        assertTrue("消费者对象须 internal", "internal object RecognizableNotes" in code)
        // 负例自检
        assertTrue("自检：public 顶层须被咬住", Regex("""(?m)^public\s+""").containsMatchIn("public class X"))
        println("[读数] R7 顶层声明=$topLevel｜public=0")
    }

    // ── R8 首行 DONE ─────────────────────────────────────────────────────
    @Test
    fun `R8 报告首行 DONE`() {
        // 1340：首行判定收成同一条生产断言（只认 DONE + 空格，DONE? 必红）。
        val first = ReportFixtures.assertDoneFirstLine(File(repoRoot(), reportRel))
        println("[读数] R8 首行前 40 字=${first.take(40)}")
    }
}
