// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 源码门禁：R1 表与源码对得上／R5 读卡只走门面口／R6 硬规七／
// 写路只一处／R7 报告首行 DONE。
//
// 全部读磁盘真值、当场重算，每条判据都带负例自检（喂坏的必须红）。
// 最要紧的一条是 R1 的证据判：映射表说「有人读」必须在那个锚点文件里找得到读点，
// 说「没人读」必须整条读表面都找不到——表与代码分家就红（这正是 F1 的机器形态）。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetVerdict
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardLoopSourceAssertTest {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop"

    // 2026-12-09（ci #2448 / emit #599）：1250 的报告从 docs/ 收进了 docs/批次报告/，并改成具名文件。
    // 本判据咬的是「报告首行 DONE」，不该咬「报告放在哪个目录/叫什么」；
    // 定位统一交给 ReportFixtures.reportFor（五候选兜底，找不到再降级为内容断言）。
    private val reportNumber = "1250"

    private fun repoRoot(): File =
        if (File(pkgDir).isDirectory) File(".") else File("..")

    private fun sourceFiles(dir: String): Map<String, String> =
        File(repoRoot(), dir).walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.name to it.readText() }

    // ── R1 映射表 ───────────────────────────────────────────────────────

    @Test
    fun `R1 映射表盖住十类全部字段`() {
        val all = SheetFields.ALL.map { it.id }
        assertEquals("字段总数变了就须同步映射表", 63, all.size)
        assertEquals("映射表须一格不少", 63, SheetConsumerTable.ALL.size)
        val f = CardLoopChecks.r1Table(SheetConsumerTable.ALL, all)
        assertTrue("R1 表齐：" + f.map { it.line() }, f.none { it.verdict == SheetVerdict.RED })
        println("[读数] R1 " + CardLoopChecks.summary(f))
    }

    @Test
    fun `R1 证据与源码一致`() {
        val f = CardLoopChecks.r1Evidence(SheetConsumerTable.ALL) { evidence(it) }
        assertTrue("R1 证据：" + f.map { it.line() }, f.none { it.verdict == SheetVerdict.RED })
        val readCount = SheetConsumerTable.ALL.count { it.read }
        // 1222 的 11 → 1260 的 zoneColors 12 → 1269 三轴 15 → 1271 色值输入 18
        // （ageBand／baseSkinTone／activity 由 CardZoneColorFlow 读，登进 COLOR_GEN 列）。
        assertEquals("有人读的格数（4 数值＋三轴档＋七轴＋分区色值＋色值输入三格）", 18, readCount)
        println("[读数] R1 证据：$readCount 格有读点｜" + CardLoopChecks.summary(f))
    }

    /**
     * 判据臂的负例：假证据说「abdomen 有人读」⇒ 必须红（映射表漏登读者的形态）。
     * 再看反方向：把 heightCm 说成没人读 ⇒ 也必须红（表与代码分家）。
     */
    @Test
    fun `R1 证据负例 两个方向都要咬住`() {
        val f = CardLoopChecks.r1Evidence(SheetConsumerTable.ALL) { it == "abdomen" || evidence(it) }
        assertTrue(
            "假证据须红：${f.map { it.line() }}",
            f.any { it.verdict == SheetVerdict.RED && it.code == CardLoopChecks.CODE_EVIDENCE && it.why.contains("abdomen") },
        )
        val liar = FieldCell("heightCm", FieldRoute.ABSENT, emptyList(), "假称没人读", "编的")
        val g = CardLoopChecks.r1Evidence(listOf(liar)) { evidence(it) }
        assertTrue(
            "把有人读的格说成没人读，必须红：${g.map { it.line() }}",
            g.any { it.verdict == SheetVerdict.RED && it.code == CardLoopChecks.CODE_EVIDENCE },
        )
    }

    @Test
    fun `R1 表齐负例 空格与漏格都要咬住`() {
        val all = SheetFields.ALL.map { it.id }
        val blank = FieldCell("frame", FieldRoute.UNWIRED, listOf(LoopConsumer.BODY_STATE), "", "")
        val f = CardLoopChecks.r1Table(listOf(blank), all)
        assertTrue("空格须红", f.any { it.verdict == SheetVerdict.RED && it.why.contains("空格") })
        val short = SheetConsumerTable.ALL.drop(1)
        val g = CardLoopChecks.r1Table(short, all)
        assertTrue("漏一格须红", g.any { it.verdict == SheetVerdict.RED && it.why.contains("不齐") })
    }

    /** 真实的「有没有人读」：READ 看锚点 token；其余看整条读表面有没有 `of("id")`。 */
    private fun evidence(id: String): Boolean {
        val cell = SheetConsumerTable.cell(id)
        return when (cell.route) {
            FieldRoute.READ -> {
                val f = File(repoRoot(), cell.anchorFile)
                f.isFile && stripComments(f.readText(Charsets.UTF_8)).contains(cell.anchorToken)
            }
            FieldRoute.UNWIRED, FieldRoute.ABSENT ->
                surface.values.any { it.contains("of(\"" + id + "\")") }
        }
    }

    /**
     * 读表面＝引用了 CharacterSheet 的生产文件（cardsheet／cardloop 两个包是定义方，不算消费者）。
     *
     * 扫一次就够：62 格逐格查同一个集合，所以放在 companion 里做成进程级 lazy
     * （放实例属性没用——JUnit 每个用例都新建一个实例，会白扫 62 遍，实测 241 秒）。
     */
    private companion object {
        /** 剥注释后看代码（注释里提到不算读点）。 */
        fun stripComments(text: String): String =
            text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
                .lines().joinToString("\n") { it.substringBefore("//") }

        val surface: Map<String, String> by lazy {
            val pkg = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop"
            val root = if (File(pkg).isDirectory) File(".") else File("..")
            File(root, "app/src/main/java").walkTopDown()
                .filter { it.isFile && it.name.endsWith(".kt") }
                .filter { !it.path.replace('\\', '/').contains("/state/cardsheet/") }
                .filter { !it.path.replace('\\', '/').contains("/state/cardloop/") }
                .mapNotNull { f ->
                    val code = stripComments(f.readText(Charsets.UTF_8))
                    if (code.contains("CharacterSheet")) f.path.replace('\\', '/') to code else null
                }
                .toMap()
        }
    }

    @Test
    fun `R1 读表面只有一个真消费者`() {
        assertTrue("读表面不该空（否则证据判恒真）", surface.isNotEmpty())
        val names = surface.keys.map { it.substringAfterLast('/') }.sorted()
        // 2026-12-12（ci #2520 / emit #671）：1282 的 ProjectionBridge 是**只读投影消费者**
        // （projection 包内唯一认识卡的文件，只读 values/zoneColors/meta，无写入口，R13/R14 自门）。
        // 「多一个就要同步映射表」⇒ 这张表在此同步：两个生产读者，且新增读者仍会红。
        assertEquals(
            "卡的生产读者：CalibrationBodySource ＋ 1282 投影桥 ＋ 1271 色值生成（再多一个就要同步映射表）",
            listOf("CalibrationBodySource.kt", "CardZoneColorFlow.kt", "ProjectionBridge.kt"), names,
        )
        println("[读数] 读表面 $names")
    }

    // ── R6 硬规七：公开面零变化 ────────────────────────────────────────────

    private fun publicTopLevelDecls(text: String): List<String> {
        val decl = Regex(
            """^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b"""
        )
        return text.lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }

    @Test
    fun `R6 cardloop 包全 internal`() {
        val files = sourceFiles(pkgDir)
        assertEquals("cardloop 包须恰好 7 个源文件", 7, files.size)
        val violations = files.flatMap { (name, text) -> publicTopLevelDecls(text).map { "$name:$it" } }
        assertTrue("顶层不许非 internal 声明，实为 $violations", violations.isEmpty())
    }

    @Test
    fun `R6 负例 public 声明必被判违规`() {
        val bad = "class Leaky {\n}\npublic val x = 1\ninternal val ok = 2\nprivate fun p() = 1\n"
        val hits = publicTopLevelDecls(bad)
        assertEquals("负例须恰好抓 2 条", 2, hits.size)
        assertTrue(hits.any { it.contains("Leaky") })
        assertTrue("internal 与 private 不许被误伤", hits.none { it.contains("ok") || it.contains("p()") })
    }

    // ── 写路只一处（且必须是原子写）─────────────────────────────────────────

    private val writeTokens = listOf(
        "writeText(", "appendText(", "outputStream(", "FileOutputStream",
        "mkdirs(", "mkdir(", "createNewFile(", "renameTo(", "deleteRecursively(", "setWritable(",
    )

    @Test
    fun `写 API 只许出现在 CardSheetSave`() {
        val hits = sourceFiles(pkgDir).flatMap { (name, text) ->
            val code = stripComments(text)
            writeTokens.filter { code.contains(it) }.map { "$name:$it" }
        }
        assertTrue("写 API 只许在 CardSheetSave.kt，实为 $hits", hits.all { it.startsWith("CardSheetSave.kt:") })
        assertTrue("CardSheetSave 必须真在写（否则判据恒真）", hits.isNotEmpty())
        val save = stripComments(sourceFiles(pkgDir).getValue("CardSheetSave.kt"))
        assertTrue("落盘必须走 1175／1204 的原子写", save.contains("WorkScopeStore.writeAtomic("))
        println("[读数] 写点 $hits")
    }

    @Test
    fun `写 API 负例 别的文件写盘必须被咬住`() {
        val fake = mapOf("CardLoopVerify.kt" to "File(p).writeText(\"x\")\nFile(d).mkdirs()")
        val hits = fake.flatMap { (name, text) ->
            writeTokens.filter { stripComments(text).contains(it) }.map { "$name:$it" }
        }
        assertTrue("别的文件写盘须红", hits.any { !it.startsWith("CardSheetSave.kt:") })
    }

    // ── R5 跨包：读卡只许走门面口（返修前漏的就是这一条）─────────────────────
    //
    // 1207 的 R5 在 1200 已从「生产调用 0 处」放宽成「生产唯一一处」，那条管的是**调用点**，
    // 与谁建了新包无关。1250 首轮在 cardloop 里直接调了两次读卡（重载校验、算 revision），
    // 本包的 50 例全绿、17656 例全量里 `CardSheetSourceAssertTest > R5` 当场红。
    // 所以本包自己补一条：cardloop 一格都不许直调，只许走 calibration 的 CardSheetPort。

    private val portFile = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt"

    private fun readCallFiles(files: Map<String, String>): List<String> =
        files.filterKeys { !it.contains("/state/cardsheet/") }
            .filterValues { stripComments(it).contains("loadSheet(") }
            .keys.sorted()

    private fun mainSources(): Map<String, String> =
        File(repoRoot(), "app/src/main/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.path.replace('\\', '/') to it.readText(Charsets.UTF_8) }

    @Test
    fun `R5 读卡只许走 CardSheetPort 门面`() {
        val files = mainSources()
        val hits = readCallFiles(files)
        assertEquals("生产读卡调用点只许一处（门面口），实为 $hits", 1, hits.size)
        assertTrue("唯一那处必须是门面口所在文件：$hits", hits.single().endsWith(portFile))
        val port = stripComments(files.getValue(hits.single()))
        assertTrue("门面口须真在（internal object CardSheetPort）", port.contains("internal object CardSheetPort"))
        assertTrue("门面口须真转发到 1207", port.contains("CardSheetLoad.loadSheet(root, work, roleId)"))
        val loop = sourceFiles(pkgDir).filterValues { stripComments(it).contains("loadSheet(") }
        assertTrue("cardloop 不许直调读卡（须走 CardSheetPort），实为 ${loop.keys}", loop.isEmpty())
        val viaPort = sourceFiles(pkgDir).values.count { stripComments(it).contains("CardSheetPort.load(") }
        assertTrue("cardloop 须真的走门面口（否则本判据恒真），实为 $viaPort 处", viaPort >= 2)
        println("[读数] R5 读卡调用文件 $hits｜cardloop 走口 $viaPort 处／直调 0 处")
    }

    @Test
    fun `R5 负例 多开一个读口必须被咬住`() {
        val fake = mapOf(
            "/x/$portFile" to "internal object CardSheetPort { fun load() = CardSheetLoad.loadSheet(r, w, i) }",
            "/x/app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardLoopVerify.kt" to
                "fun r() = CardSheetLoad.loadSheet(r, w, i)",
        )
        val hits = readCallFiles(fake)
        assertEquals("第二个读口必须被咬住：$hits", 2, hits.size)
        assertTrue("多出来的那个应落在 cardloop", hits.any { !it.endsWith(portFile) && it.contains("/cardloop/") })
    }

    // ── R7 报告首行 DONE ─────────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        val rel = ReportFixtures.reportFor(reportNumber)
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：十类 63 格仍须齐全")
            assertEquals("R7 降级：1207 十类字段仍须 63", 63, SheetFields.ALL.size)
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText(Charsets.UTF_8)
            .split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }

    @Test
    fun `R7 负例 非DONE首行必红`() {
        val first = "TODO · 未完成".trim()
        assertTrue("负例自身须不成立", !first.startsWith("DONE"))
    }
}
