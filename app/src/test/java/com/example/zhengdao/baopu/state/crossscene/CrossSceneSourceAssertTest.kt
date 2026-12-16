// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十六批 · 源码门禁：R1 输入签名、R3 检测路径零写卡、R4 不另立账、R6 硬规七。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
package com.example.zhengdao.baopu.state.crossscene

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrossSceneSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/crossscene/"
    private val files = listOf(
        "CrossSceneTypes.kt", "CrossSceneScanner.kt", "CrossSceneDetector.kt", "CrossScenePending.kt",
    )
    private val pureFiles = listOf("CrossSceneTypes.kt", "CrossSceneScanner.kt", "CrossSceneDetector.kt")

    private fun source(name: String): String = SrcRoots.find(dir + name).readText()

    private fun codeOf(name: String): String = stripComments(source(name))

    private fun allCode(): String = files.joinToString("\n") { codeOf(it) }

    private val topDecl = Regex(
        "^(?:public\\s+|internal\\s+|private\\s+|protected\\s+)?" +
            "(?:(?:sealed|abstract|open|data|annotation|enum|value|inline|suspend|const|external|" +
            "operator|infix|tailrec|lateinit)\\s+)*(class|object|interface|fun|val|var)\\b",
    )

    /** 检测路径（Types/Scanner/Detector）必须零 IO、零时钟、零随机、零 android。 */
    private val detectorIoTokens = listOf(
        "java.io", "File(", "readText", "writeText", "writeBytes", "Files.", "currentTimeMillis",
        "nanoTime", "Random", "android.", "SharedPreferences", "Context",
    )

    /** 不论哪个文件，都不许出现写卡调用或卡文件路径。 */
    private val cardWriteTokens = listOf(
        "CardSheetSave", "CardSheetEdit", "CardSheetBridge", "CardSheetTemplate", "SaveGrant",
        "SaveReceipt", "CardDraft", "卡.json", "writeText", "writeBytes", "WorkScopeStore",
    )

    private fun cardWriteHits(text: String): List<String> = cardWriteTokens.filter { it in text }

    private fun detectorIoHits(text: String): List<String> = detectorIoTokens.filter { it in text }

    @Test
    fun R1_检测器输入是余量与本场() {
        val detector = codeOf("CrossSceneDetector.kt")
        assertTrue(
            "检测器签名必须同时收余量与本场",
            detector.contains("fun detect(prev: CarryoverLedger?, scene: SceneInput): List<Conflict>"),
        )
        assertTrue("逐项读上一场余量", detector.contains("prev.slot(item)"))
        assertTrue("逐项读本场信号", detector.contains("CrossSceneScanner.scan(scene)"))
        assertTrue("本场输入类型在 Types", codeOf("CrossSceneTypes.kt").contains("data class SceneInput"))
        assertTrue("扫描器只收本场", codeOf("CrossSceneScanner.kt").contains("fun scan(scene: SceneInput)"))
        println("R1 检测器签名：detect(prev: CarryoverLedger?, scene: SceneInput): List<Conflict>")
    }

    @Test
    fun R2_三类典型判据码与枚举齐() {
        val detector = codeOf("CrossSceneDetector.kt")
        listOf(
            "XS-INJURY-VANISH", "XS-LEVEL-JUMP", "XS-UNFINISHED-DROPPED",
        ).forEach { code -> assertTrue("缺判据码：$code", detector.contains(code)) }
        assertEquals(3, ConflictClass.entries.size)
        assertEquals(ConflictClass.COUNT, ConflictClass.entries.size)
        assertEquals(
            listOf(ConflictClass.INJURY_VANISH, ConflictClass.LEVEL_JUMP, ConflictClass.UNFINISHED_DROPPED),
            ConflictClass.entries.toList(),
        )
    }

    @Test
    fun R3_源码断言_检测路径零写卡() {
        files.forEach { name ->
            val hits = cardWriteHits(codeOf(name))
            assertTrue("$name 出现写卡痕迹（R3）：$hits", hits.isEmpty())
        }
        pureFiles.forEach { name ->
            val hits = detectorIoHits(codeOf(name))
            assertTrue("$name 检测路径不许有 IO/时钟/随机：$hits", hits.isEmpty())
        }
        val pending = codeOf("CrossScenePending.kt")
        assertTrue("待核通道只能走既有账本 load", pending.contains("ChatCardLedger.load"))
        assertTrue("待核通道只能走既有账本 save", pending.contains("ChatCardLedger.save"))
        assertTrue("不另立账：账本路径只用既有 rel", pending.contains("ChatCardLedger.rel"))
        assertTrue("无矛盾零写要先判空", pending.contains("if (conflicts.isEmpty())"))
    }

    @Test
    fun F1_检测到矛盾就自动改卡_注入写卡即红() {
        val clean = codeOf("CrossSceneDetector.kt")
        assertTrue("干净源码必须过闸", cardWriteHits(clean).isEmpty())
        val poisoned = clean + "\ninternal fun autoRewriteCard() = CardSheetSave.save(root, draft, grant, receipt)\n"
        val hits = cardWriteHits(poisoned)
        assertTrue("F1：检测路径一旦出现写卡调用，R3 闸必须立刻红", hits.isNotEmpty())
        assertTrue("F1 咬在 CardSheetSave", "CardSheetSave" in hits)
        val pendingPoison = codeOf("CrossScenePending.kt") + "\n// 注入\ninternal fun p() = CardSheetEdit.set(draft, id, value)\n"
        assertTrue("待核通道夹带改卡也必须红", cardWriteHits(pendingPoison).isNotEmpty())
        println("F1 注入写卡 ⇒ RED 命中=" + hits)
    }

    @Test
    fun R4_源码断言_只入既有待核不另立账() {
        val pending = codeOf("CrossScenePending.kt")
        assertTrue("必须是既有待核状态 PENDING", pending.contains("ChatEntryStatus.PENDING"))
        assertTrue("必须走账本层不落卡", pending.contains("FactTier.LEDGER"))
        assertTrue("必须复用既有出处格式", pending.contains("ChatCardFlow.sourceOf"))
        assertFalse("不许自己开新账本文件名", pending.contains("LEDGER_NAME"))
        assertFalse("不许自己建文件路径", pending.contains("File("))
        assertFalse("不许自己写盘", pending.contains("writeAtomic"))
        files.forEach { name ->
            assertFalse("$name 不许出现新 schema/新账本名", codeOf(name).contains("zd-crossscene"))
        }
        println("R4 源码：只调 ChatCardLedger.load/save/rel，零新文件名、零 File(、零 writeAtomic")
    }

    @Test
    fun R6_硬规七_顶层声明一律internal() {
        val decls = allCode().lines()
            .filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }
        assertTrue("顶层声明至少要扫到 8 条：$decls", decls.size >= 8)
        decls.forEach { line ->
            assertTrue("硬规七：顶层声明必须 internal 或 private：$line", line.startsWith("internal ") || line.startsWith("private "))
        }
        assertFalse("不许出现 public 关键字", allCode().contains("public "))
        assertEquals("四个生产文件", 4, files.size)
        assertEquals("三个对象", 3, Regex("^internal object ", RegexOption.MULTILINE).findAll(allCode()).count())
    }

    @Test
    fun 闸自检_注入公开声明必须被咬住() {
        val poisoned = stripComments(
            "class OpenThing\nobject OpenObj\nfun openFun(): Int = 1\ninternal object Closed",
        )
        val decls = poisoned.lines().filter { it.isNotEmpty() && !it[0].isWhitespace() && topDecl.containsMatchIn(it) }
        assertEquals("四条声明都要被认出来", 4, decls.size)
        assertEquals("只有最后一条合规", 1, decls.count { it.startsWith("internal ") || it.startsWith("private ") })
    }

    @Test
    fun 闸自检_注入IO与时钟必被咬住() {
        assertTrue(detectorIoHits("val bad = File(\"x\").readText()").isNotEmpty())
        assertTrue(detectorIoHits("val t = System.current" + "TimeMillis()").isNotEmpty())
        assertTrue(detectorIoHits("val n = Random().nextInt()").isNotEmpty())
    }

    @Test
    fun 闸自检_注释里的词不算数_字符串里的照算() {
        val onlyComment = stripComments("// 这里提到 CardSheetSave 与 File( 都不算\ninternal object X")
        assertFalse(cardWriteHits(onlyComment).isNotEmpty())
        val poisoned = stripComments("internal val leak = \"CardSheetSave\"")
        assertTrue(cardWriteHits(poisoned).isNotEmpty())
    }

    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> {
                    out.append(src[i]); i++
                }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') {
            out.append(' '); i++
        }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") {
                depth++; out.append("  "); i += 2
            } else if (two == "*/") {
                depth--; out.append("  "); i += 2
            } else {
                out.append(if (src[i] == '\n') '\n' else ' '); i++
            }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) {
                out.append(src[i + 1]); i += 2; continue
            }
            if (src[i] == '"') {
                i++; break
            }
            i++
        }
        return i
    }
}