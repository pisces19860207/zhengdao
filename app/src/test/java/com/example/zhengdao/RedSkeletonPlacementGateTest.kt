// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十一批 · 红骨架落位门禁（docs/红骨架落位.md 的牙齿）。
// 904 从账生成的「期望 RED」骨架按落位规范①默认 @Ignore 跳过；本文件看守四件事：
//   R1 app/src/test/ 下不得出现「必然红」用例——@Test 体里有 TODO( 调用而无 @Ignore 兜住；
//     谁把红骨架裸放进全量，这里当场红（红必须是信号，不许变常态）。
//   R2 凡 @Ignore("904-RED 待填 #NNN…") 必须在 docs/红骨架待填清单.md 有对应「未填」行，
//     反之每个未填行必须有注解——双向对账，缺一边即红（F2：有 @Ignore 无清单行）。
//   R4 docs/红骨架进度.md 存在、已填/总数可算、与清单和源码三方一致；两条规则行在位；
//     顺带把「连续 14 天 0 填充 ⇒ 骨头烂尾」提示打进输出（提示不拦，红留给 R1/R2）。
//   R3（静态腿）build 脚本不得把额外源集 srcDir 进 test 源集混入全量；语义腿是
//     app/build.gradle.kts 的 redSkeletonSourceSetGuard 任务（Gradle 断言）。
// 本文件只读仓内文档与源码（cwd＝app 模块目录，文档在 ../docs/），不抄第二份账：
// 账面在 docs/红骨架待填清单.md 与 docs/红骨架进度.md，状态真值在源码注解本身。
// 扫描口径：先剥注释（保留字符串），再按需压平字符串——R1 判 TODO( 只认代码形态，
// 字符串字面量里的 "TODO(548)"、注释里的 TODO 字样都不算（McpServerGateTest 548 闸靠这个活着）。
package com.example.zhengdao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

class RedSkeletonPlacementGateTest {

    // ── R1：必然红用例必须被 @Ignore 兜住 ─────────────────────────────────────

    @Test
    fun `R1_测试源集不存在无Ignore兜底的必然红用例`() {
        val offenders = mutableListOf<String>()
        val classBodies = mutableListOf<Triple<Int, Int, Boolean>>() // start, end(inclusive), ignored
        testKtFiles().forEach { f ->
            val s = blanked(f)
            classBodies.clear()
            classRe.findAll(s).forEach { cm ->
                val ann = annotationRunBackward(s, cm.range.first)
                val body = braceBodyForward(s, openBraceAfter(s, cm.range.last + 1) ?: return@forEach)
                if (body != null) classBodies += Triple(cm.range.first, body.second, ignoreRe.containsMatchIn(ann))
            }
            funRe.findAll(s).forEach { fm ->
                val ann = annotationRunBackward(s, fm.range.first)
                val body = functionBody(s, fm.range.last + 1) ?: return@forEach
                val isTest = testRe.containsMatchIn(ann)
                val hasTodo = todoCallRe.containsMatchIn(body.first)
                val ignored = ignoreRe.containsMatchIn(ann) || classBodies.any { (a, b, ig) ->
                    ig && fm.range.first in a..b
                }
                if (isTest && hasTodo && !ignored) offenders += "${f.name}#${fm.groupValues[1]}"
            }
        }
        assertTrue(
            "R1 红：必然红用例没被 @Ignore 兜住：$offenders" +
                "——落位规范①见 docs/红骨架落位.md（@Ignore(\"904-RED 待填 #NNN…\")）",
            offenders.isEmpty(),
        )
    }

    // ── R2：904 待填注解 ↔ 待填清单 双向对账 ─────────────────────────────────

    @Test
    fun `R2_每个904待填注解都有清单行且双向对账`() {
        val checklist = parseChecklist()
        val gated = mutableMapOf<String, MutableList<String>>() // id -> 所在文件（模块相对路径）
        testKtFiles().forEach { f ->
            gatedIgnoreRe.findAll(stripped(f)).forEach { m ->
                gated.getOrPut(m.groupValues[1]) { mutableListOf() }.add(f.path.replace('\\', '/'))
            }
        }
        val bad = mutableListOf<String>()
        gated.forEach { (id, files) ->
            val row = checklist[id]
            if (row == null) {
                bad += "注解 #$id 无清单行（F2：有 @Ignore 但无待填清单行）"
                return@forEach
            }
            if (row.status != "未填") bad += "注解 #$id 还在但清单行已＝${row.status}（已填必须删注解）"
            if (files.size > 1) {
                bad += "注解 #$id 出现在多个文件：$files"
            } else if (normalizePath("app/" + files[0]) != normalizePath(row.file)) {
                bad += "注解 #$id 所在文件（app/${files[0]}）与清单行文件（${row.file}）不符"
            }
        }
        checklist.forEach { (id, row) ->
            when (row.status) {
                "未填" -> if (gated.containsKey(id)) {
                    /* 注解在＋未填行在：还要文件对得上（上面已查） */
                } else bad += "清单行 #$id 未填但找不到待填注解（注解被删？）"
                "已填" -> if (gated.containsKey(id)) bad += "清单行 #$id 已填但 @Ignore 还在"
                else -> bad += "清单行 #$id 状态不是两档（未填/已填）：${row.status}"
            }
        }
        assertTrue("R2 红：注解↔清单对不上：$bad（规范 docs/红骨架落位.md）", bad.isEmpty())
    }

    // ── R4：进度表存在、可算、三方一致 ────────────────────────────────────────

    @Test
    fun `R4_进度表存在可算且与清单源码三方一致`() {
        val doc = repoFile("docs/红骨架进度.md").readText()
        val checklist = parseChecklist()
        val rows = parseProgressTable(doc)
        val m = Regex("""已填/总数：(\d+)/(\d+)""").find(doc)
            ?: throw AssertionError("进度表缺「已填/总数：X/Y」行（R4：不可算）")
        val filled = m.groupValues[1].toInt()
        val total = m.groupValues[2].toInt()
        assertEquals("总数必须等于待填清单行数", checklist.size, total)
        assertEquals("进度表行数必须等于总数", total, rows.size)
        assertEquals("进度表与清单的 id 集必须一致", checklist.keys, rows.keys)
        assertEquals("已填数必须等于表内已填行数", rows.values.count { it.status == "已填" }, filled)
        val gated = gatedIdsFromSource()
        rows.forEach { (id, row) ->
            assertEquals("进度表 #$id 与清单状态不一致", checklist.getValue(id).status, row.status)
            assertEquals(
                "进度表 #$id 与源码注解不一致（注解在＝未填）",
                if (gated.containsKey(id)) "未填" else "已填",
                row.status,
            )
            if (row.status == "已填") {
                assertTrue("已填行 #$id 缺合法填充日期：${row.date}", dateRe.matches(row.date))
            } else {
                assertEquals("未填行 #$id 填充日期应为 —", "—", row.date)
            }
        }
        // 规则行在位（V3 变异「去掉全量绿要求」咬这里）
        assertTrue("进度表缺烂尾规则行（连续 14 天 0 填充）", doc.contains("连续 14 天 0 填充"))
        assertTrue("进度表缺全量绿规则行（testDebugUnitTest 必须绿）", doc.contains("testDebugUnitTest 必须绿"))
        rotPrompt(doc, filled)
    }

    /** 14 天烂尾提醒：打印不拦——把治理欠账变成长期红，红就不再是信号（规范「烂尾提醒」节）。 */
    private fun rotPrompt(doc: String, filled: Int) {
        val lineRe = if (filled == 0) Regex("""落位日期：(\S+)""") else Regex("""最新填充日期：(\S+)""")
        val what = if (filled == 0) "落位日期" else "最新填充日期"
        val raw = lineRe.find(doc)?.groupValues?.get(1)
            ?: throw AssertionError("进度表缺「$what」行（R4：不可算）")
        val anchor = try {
            LocalDate.parse(raw)
        } catch (e: DateTimeParseException) {
            throw AssertionError("进度表「$what」不可算：「$raw」")
        }
        val days = ChronoUnit.DAYS.between(anchor, LocalDate.now())
        if (days >= 14) {
            println(
                "[951-提示] 骨头烂尾：已连续 $days 天 0 填充（锚点 $anchor，已填/总见 docs/红骨架进度.md）" +
                    "——按 docs/红骨架待填清单.md 找落点单补断言，或走「不修」流程给理由。",
            )
        }
    }

    // ── R3（静态腿）：build 脚本不得把额外源集接进 test 源集 ─────────────────

    @Test
    fun `R3_构建脚本没把额外源集接进test源集`() {
        val build = File("build.gradle.kts").readText()
        val stripped = stripComments(build)
        val blanked = blankStringsAndChars(stripped) // 与 stripped 等长对齐：块边界用压平版数括号，参数用原版取
        val bad = mutableListOf<String>()
        // 形态一：sourceSets { getByName("test") { … } }（块）或 getByName("test").java.srcDirs…（单行链）
        Regex("""getByName\s*\(\s*"test"\s*\)""").findAll(stripped).forEach { m ->
            val after = stripped.substring(m.range.last + 1)
            val nl = after.indexOf('\n')
            val lineRest = after.substring(0, if (nl < 0) after.length else nl)
            val braceInLine = lineRest.indexOf('{')
            if (braceInLine >= 0) {
                val open = m.range.last + 1 + braceInLine
                val close = matchBraceForward(blanked, open)
                    ?: throw AssertionError("build.gradle.kts 的 test 源集块括号不配对（静态腿读不了）")
                scanSrcDirStatements(stripped.substring(open, close + 1), "getByName(\"test\") 块", bad)
            } else {
                scanSrcDirStatements(lineRest, "getByName(\"test\") 单行链", bad)
            }
        }
        // 形态二：sourceSets["test"] 单行链
        Regex("""sourceSets\s*\[\s*"test"\s*\]""").findAll(stripped).forEach { m ->
            val nl = stripped.indexOf('\n', m.range.first)
            scanSrcDirStatements(
                stripped.substring(m.range.first, if (nl < 0) stripped.length else nl),
                "sourceSets[\"test\"] 单行链",
                bad,
            )
        }
        assertTrue(
            "R3 红：额外源集混进 testDebugUnitTest：$bad" +
                "——独立源集必须独立 task 跑（规范 docs/红骨架落位.md；语义闸 redSkeletonSourceSetGuard）",
            bad.isEmpty(),
        )
    }

    private val canonicalTestSrc = listOf("src/test/java", "src/test/kotlin")
    private val srcDirWordRe = Regex("""\b(?:setSrcDirs|srcDirs|srcDir)\b""")

    private fun scanSrcDirStatements(text: String, where: String, bad: MutableList<String>) {
        srcDirWordRe.findAll(text).forEach { m ->
            val nl = text.indexOf('\n', m.range.first)
            val stmt = text.substring(m.range.first, if (nl < 0) text.length else nl)
            val args = stringLiterals(stmt)
            if (args.isEmpty()) {
                bad += "$where：srcDir 语句无法识别（保守计违例）：${stmt.trim()}"
            } else {
                args.filter { it.replace('\\', '/').removePrefix("./") !in canonicalTestSrc }
                    .forEach { bad += "$where：非标准测试目录进 test 源集：$it" }
            }
        }
    }

    // ── 文档解析 ─────────────────────────────────────────────────────────────

    private data class ChecklistRow(val id: String, val file: String, val status: String)
    private data class ProgressRow(val id: String, val status: String, val date: String)

    private val checklistHeader = listOf("夹具 id", "文件", "断言要求", "落点单", "状态")
    private val progressHeader = listOf("夹具 id", "状态", "填充日期")

    private fun parseChecklist(): LinkedHashMap<String, ChecklistRow> {
        val doc = repoFile("docs/红骨架待填清单.md").readText()
        val table = markdownTable(doc, "<!-- RED-SKELETON-CHECKLIST-BEGIN -->", "<!-- RED-SKELETON-CHECKLIST-END -->")
        assertEquals("清单表头列序固定（五列）", checklistHeader, table.first())
        val out = LinkedHashMap<String, ChecklistRow>()
        table.drop(1).forEach { cols ->
            assertEquals("清单每行五列：$cols", 5, cols.size)
            assertTrue("清单 id 必须三位数字：${cols[0]}", Regex("""\d{3}""").matches(cols[0]))
            assertTrue("清单 id 重复：${cols[0]}", cols[0] !in out)
            assertTrue("清单行文件必须是 app/src/test 下的 .kt：${cols[1]}", Regex("""app/src/test/.*\.kt$""").matches(cols[1]))
            assertTrue("清单状态两档：${cols[4]}", cols[4] in listOf("未填", "已填"))
            out[cols[0]] = ChecklistRow(cols[0], cols[1], cols[4])
        }
        assertTrue("待填清单不能为空（红骨架家族存在即须有行）", out.isNotEmpty())
        return out
    }

    private fun parseProgressTable(doc: String): LinkedHashMap<String, ProgressRow> {
        val table = markdownTable(doc, "<!-- RED-SKELETON-PROGRESS-BEGIN -->", "<!-- RED-SKELETON-PROGRESS-END -->")
        assertEquals("进度表表头列序固定（三列）", progressHeader, table.first())
        val out = LinkedHashMap<String, ProgressRow>()
        table.drop(1).forEach { cols ->
            assertEquals("进度表每行三列：$cols", 3, cols.size)
            assertTrue("进度表 id 重复：${cols[0]}", cols[0] !in out)
            assertTrue("进度表状态两档：${cols[1]}", cols[1] in listOf("未填", "已填"))
            out[cols[0]] = ProgressRow(cols[0], cols[1], cols[2])
        }
        assertTrue("进度表不能为空", out.isNotEmpty())
        return out
    }

    /** 取 BEGIN/END 标记之间的 markdown 表行（跳过分隔行），每行切成列。 */
    private fun markdownTable(doc: String, begin: String, end: String): List<List<String>> {
        val a = doc.indexOf(begin)
        val b = doc.indexOf(end)
        assertTrue("文档缺标记：$begin / $end", a >= 0 && b > a)
        return doc.substring(a + begin.length, b).lines()
            .map { it.trim() }
            .filter { it.startsWith("|") }
            .map { it.trim('|').split("|").map { c -> c.trim() } }
            .filter { cols -> cols.any { !Regex("""^[-: ]*$""").matches(it) } }
    }

    // ── 源码扫描（cwd＝app 模块目录）────────────────────────────────────────

    private fun testKtFiles(): List<File> {
        val root = File("src/test/java")
        assertTrue("测试源集不存在：${root.absolutePath}", root.isDirectory)
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.toList()
    }

    private fun repoFile(rel: String): File =
        sequenceOf(File("..", rel), File(rel)).firstOrNull { it.isFile }
            ?: error("文件没找到（cwd=${File(".").absolutePath}）：$rel")

    private fun normalizePath(p: String): String = p.replace('\\', '/').removePrefix("./")

    /** 全类共享的剥注释缓存（JUnit 每方法一实例，不缓存会重扫上千文件三遍）。 */
    companion object {
        private val strippedCache = mutableMapOf<String, String>()
    }

    private fun stripped(f: File): String = strippedCache.getOrPut(f.canonicalPath) { stripComments(f.readText()) }

    private fun blanked(f: File): String = blankStringsAndChars(stripped(f))

    private fun gatedIdsFromSource(): Map<String, List<String>> {
        val out = mutableMapOf<String, MutableList<String>>()
        testKtFiles().forEach { f ->
            gatedIgnoreRe.findAll(stripped(f)).forEach { m ->
                out.getOrPut(m.groupValues[1]) { mutableListOf() }.add(f.path.replace('\\', '/'))
            }
        }
        return out
    }

    // ── Kotlin 源文本预处理（长度保持：剥注释→压字符串，两版下标一一对应）─────

    /** 行/块注释整段换空格（保留换行），字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out, ' ')
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> {
                    out.append(src[i]); i++
                }
            }
        }
        return out.toString()
    }

    /** 字符串/字符字面量整体压成等长的 S——TODO( 只认代码形态；在剥过注释的文本上跑。 */
    private fun blankStringsAndChars(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val three = if (i + 2 < src.length) src.substring(i, i + 3) else ""
            when {
                three == "\"\"\"" -> i = skipRun(src, i, 3, "\"\"\"", out)
                src[i] == '"' -> i = skipRun(src, i, 1, "\"", out)
                src[i] == '\'' -> i = skipRun(src, i, 1, "'", out)
                else -> {
                    out.append(src[i]); i++
                }
            }
        }
        return out.toString()
    }

    /** 从 quote 起吞掉整个字面量（含引号），每个字符换成 S；等长返回。 */
    private fun skipRun(src: String, start: Int, quoteLen: Int, quote: String, out: StringBuilder): Int {
        var i = start
        repeat(quoteLen) { out.append('S'); i++ } // 开引号
        while (i < src.length) {
            if (quoteLen == 3 && src.startsWith(quote, i)) { // 三引号闭合：先前瞻后消费
                repeat(quoteLen) { out.append('S'); i++ }
                return i
            }
            val c = src[i]
            out.append('S'); i++
            if (quoteLen == 1 && c == '\\' && i < src.length) {
                out.append('S'); i++ // 转义对整体吞掉
                continue
            }
            if (quoteLen == 1 && c == quote[0]) return i
        }
        return i // 未闭合：尽力而为（等长优先）
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder, blank: Char): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') {
            out.append(blank); i++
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
                if (src[i] != '\n') out.append(' ') else out.append('\n')
                i++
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

    private fun stringLiterals(stmt: String): List<String> {
        val out = mutableListOf<String>()
        var i = 0
        while (i < stmt.length) {
            val two = if (i + 1 < stmt.length) stmt.substring(i, i + 2) else ""
            when {
                two == "//" || two == "/*" -> return out // 进注释就停（外层已剥过，防御）
                stmt[i] == '"' -> {
                    val sb = StringBuilder()
                    i++
                    while (i < stmt.length && stmt[i] != '"') {
                        if (stmt[i] == '\\' && i + 1 < stmt.length) i++
                        sb.append(stmt[i]); i++
                    }
                    i++ // 收尾引号
                    out += sb.toString()
                }
                else -> i++
            }
        }
        return out
    }

    // ── 声明定位（都在压平版上跑：字符串已成 S，括号数得清）─────────────────

    private val funRe = Regex("""\bfun\s+(`[^`]+`|\w+)\s*\(\s*\)""")
    private val classRe = Regex("""\b(?:class|object)\s+\w+""")
    private val todoCallRe = Regex("""\bTODO\s*\(""")
    private val testRe = Regex("""@Test\b""")
    private val ignoreRe = Regex("""@Ignore\b""")
    private val gatedIgnoreRe = Regex("""@Ignore\s*\(\s*"904-RED 待填 #(\d{3})""")
    private val dateRe = Regex("""\d{4}-\d{2}-\d{2}""")

    /** 从声明起点向后收集连续的注解串（@Name / @Name(...)），碰到非注解就停。 */
    private fun annotationRunBackward(text: String, declStart: Int): String {
        var end = declStart
        while (true) {
            var j = end - 1
            while (j >= 0 && text[j].isWhitespace()) j--
            if (j < 0) break
            if (text[j] == ')') {
                val open = matchParenBackward(text, j) ?: break
                // 注意传「名字末字符」下标＝括号前一位（'@Ignore(' 的 e），不是括号本身
                val at = annotationNameStartBackward(text, open - 1) ?: break
                end = at
            } else if (text[j].isLetterOrDigit() || text[j] == '_' || text[j] == '.') {
                val at = annotationNameStartBackward(text, j) ?: break
                end = at
            } else {
                break
            }
        }
        return text.substring(end, declStart)
    }

    private fun matchParenBackward(text: String, close: Int): Int? {
        var depth = 0
        var i = close
        while (i >= 0) {
            when (text[i]) {
                ')' -> depth++
                '(' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i--
        }
        return null
    }

    /** 从名字末字符向后走完标识符（含点号），要求紧贴一个 '@'，返回 '@' 下标。 */
    private fun annotationNameStartBackward(text: String, nameEnd: Int): Int? {
        var k = nameEnd
        while (k >= 0 && (text[k].isLetterOrDigit() || text[k] == '_' || text[k] == '.')) k--
        k++ // 停在名字首字符
        if (k <= 0 || text[k - 1] != '@') return null
        return k - 1
    }

    /** 声明参数表之后的方法体：块体（配对花括号）或表达式体（＝到行尾）。返回 (体文本, 结束下标)。 */
    private fun functionBody(text: String, afterParams: Int): Pair<String, Int>? {
        var i = afterParams
        while (i < text.length && text[i].isWhitespace()) i++
        if (i < text.length && text[i] == ':') { // 跳「: 返回类型」（测试返回类型一般是 Unit/省略）
            i++
            while (i < text.length && text[i] != '{' && text[i] != '=' && text[i] != '\n') i++
        }
        if (i >= text.length) return null
        return when (text[i]) {
            '{' -> {
                val close = matchBraceForward(text, i) ?: return null
                text.substring(i, close + 1) to close
            }
            '=' -> {
                val eol = text.indexOf('\n', i)
                val end = if (eol < 0) text.length else eol
                text.substring(i, end) to end
            }
            else -> null
        }
    }

    /** 类/对象体的 { 下标（含主构造与继承串；压平版里字符串无花括号）。 */
    private fun openBraceAfter(text: String, from: Int): Int? {
        var i = from
        while (i < text.length && text[i] != '{' && text[i] != '\n') i++
        return if (i < text.length && text[i] == '{') i else null
    }

    private fun braceBodyForward(text: String, open: Int): Pair<String, Int>? {
        val close = matchBraceForward(text, open) ?: return null
        return text.substring(open, close + 1) to close
    }

    private fun matchBraceForward(text: String, open: Int): Int? {
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return i
                }
            }
            i++
        }
        return null
    }
}
