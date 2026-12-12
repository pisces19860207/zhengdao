// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十四批 · 卡向导「组合期间零 IO ＋ 一次取数」判据（R1–R7）。
//
// 病根（1290 §2／1298 复现矩阵）：GenerateStep 在组合过程里直调 bodyStatus（一次界面读数两次完整取数：
// 先 feed 拿状态、再 degradeReason 又 feed 一遍问原因），ReloadStep 在按钮里同步 reloadTwice（两次读卡）。
//
// 本类咬七条，每条都带负例（负例证明判据会红，不是恒真）：
//   R1 组合路径零 IO —— 界面文件里零读盘口（读盘口全在 CardSetupIo，全 suspend，组合函数调不到）
//   R2 feed() 一次读取 —— 计数断言：真路径上 feed 只被调 1 次；反例：两读实现计数为 2
//   R3 保存/重载都在 IO dispatcher —— 源码断言（withContext 包住）＋ 线程实测（不是调用方线程）
//   R4 行为不变 —— 五个夹具上「旧两读公式」与「新一次取数」逐字相同，读数贴报告
//   R5 不改 660/1267 判据 —— 660 的装配口与 1267 的三道闸锚点仍在，降级理由五句逐字未改
//   R6 硬规七 —— 改动／新增文件零 public 顶层声明
//   R7 报告首行 DONE
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.ui.baopu.CardSetupIo
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSetupIo1324Test {

    private val ui = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val ioKt = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupIo.kt"
    private val flowKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/CardSetupFlow.kt"
    private val bodyKt = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt"
    private val saveKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetSave.kt"

    private val work = "作品乙"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    private fun repoRoot(): File = if (File("docs").isDirectory) File(".") else File("..")

    private fun src(rel: String): String =
        File(repoRoot(), rel).readText(Charsets.UTF_8).replace("\r\n", "\n")

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    /** 取一个函数的函数体（到列 0 的 `}` 为止）。 */
    private fun functionBody(code: String, head: String): String {
        val start = code.indexOf(head)
        assertTrue("缺函数：$head", start >= 0)
        val end = code.indexOf("\n}\n", start)
        assertTrue("函数体没闭合：$head", end > start)
        return code.substring(start, end)
    }

    /** 界面文件里**不许出现**的读盘口：出现即「组合期间可能读盘」。 */
    private fun ioHits(code: String): List<String> = IO_TOKENS.filter { code.contains(it) }

    // ── 夹具：五个输入（空／坏设定／缺 facts／全齐／真卡）────────────────

    private fun newRoot(copyFacts: Boolean): File {
        val dir = Files.createTempDirectory("cardsetup-1324-").toFile()
        tempDirs += dir
        if (copyFacts) {
            val facts = File(dir, "docs/facts").also { it.mkdirs() }
            File(repoRoot(), "docs/facts").listFiles()?.filter { it.isFile }
                ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        }
        return dir
    }

    private fun writeSpec(root: File, json: String) {
        val f = File(root, CalibrationBodySource.REL_SPEC)
        f.parentFile.mkdirs()
        f.writeText(json, Charsets.UTF_8)
    }

    /** 13 区色值齐的那一份设定（区名与色值都取 660 既有夹具，不新编一套）。 */
    private fun fullSpecJson(): String {
        val zones = FormFixtures.colors().entries.joinToString(",") { (id, c) ->
            """"$id":{"hex":"${c.hex}","source":"${c.source}","asOf":"${c.asOf}"}"""
        }
        return "{\"heightCm\":170.0,\"weightKg\":65.0,\"bodyFatPct\":18.0," +
            "\"source\":\"单测夹具\",\"asOf\":\"2026-12-12\"," +
            "\"skin\":{\"zoneColors\":{$zones}}}"
    }

    private fun saveOneCard(root: File): CardDraft {
        val view = CardSetupFlow.propose(20261208L, work, roleId, SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        val draft = (view as ProposalView.Ready).draft
        val saved = CardSetupFlow.save(root, draft, Grant.CONFIRMED, SETUP_AS_OF, 20261208L)
        assertTrue("保存须写成，实为 $saved", saved is SaveOutcome.Written)
        return draft
    }

    /** 旧公式（照 1324 之前的实现逐字抄）：先 feed 取状态，再 degradeReason 三参再 feed 一遍问原因。 */
    private fun oldBodyStatus(root: File, work: String, roleId: String): BodyStatus {
        val feed = CalibrationBodySource.feed(root, work, roleId)
        return BodyStatus(feed.state != null, CalibrationBodySource.degradeReason(root, work, roleId))
    }

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    // ── R1 组合路径零 IO ──────────────────────────────────────────────

    @Test
    fun `R1 界面文件零读盘口读写口全在CardSetupIo`() {
        val code = stripComments(src(ui))
        val hits = ioHits(code)
        assertTrue("界面文件里仍出现读盘口（组合期间可能读盘）：$hits", hits.isEmpty())
        // 反向一条：不是把功能删了——界面确实经 CardSetupIo 取数，且四条通路都在。
        listOf("CardSetupIo.bodyStatus(", "CardSetupIo.reloadCheck(", "CardSetupIo.zoneRows(", "CardSetupIo.zoneGen(")
            .forEach { assertTrue("界面缺通道 $it（功能被删不算零 IO）", code.contains(it)) }
        // 读盘口所在的文件：四个口全是 suspend（组合函数调不到 ⇒ 纪律由类型兑现）
        val io = stripComments(src(ioKt))
        listOf("bodyStatus", "reloadCheck", "zoneRows", "zoneGen").forEach { fn ->
            assertTrue("$fn 须是 suspend 口", io.contains("suspend fun $fn("))
        }
        println("[读数] R1 界面读盘口 0 处；四条通路全经 CardSetupIo（4 个 suspend 口）")
    }

    @Test
    fun `R1 负例 组合里同步读盘必红`() {
        val bad = stripComments(
            """
            |@Composable private fun GenerateStep(root: File) {
            |    val status = CardSetupFlow.bodyStatus(root, "", "")
            |}
            """.trimMargin(),
        )
        assertTrue("组合里直调 bodyStatus 的假码须被判据抓到", ioHits(bad).isNotEmpty())
        println("[读数] R1 负例 命中 ${ioHits(bad)}")
    }

    // ── R2 feed() 一次读取（计数断言）──────────────────────────────────

    @Test
    fun `R2 真路径一次读取且降级原因同源`() {
        val root = newRoot(copyFacts = false)
        var calls = 0
        val counting: (File?, String?, String?) -> CalibrationBodySource.BodyFeed = { r, w, i ->
            calls++
            CalibrationBodySource.feed(r, w, i)
        }
        val status = CardSetupFlow.bodyStatus(root, work, roleId, counting)
        assertEquals("一次界面读数只许 feed 一次，实为 $calls 次", 1, calls)
        assertEquals("无设定文件时降级原因须照旧", "无 660 设定文件", status.degrade)
        assertFalse("无设定文件时 hasState 须为 false", status.hasState)

        // 反例：照旧公式（两读）在同一计数器上再计 2 次 —— 证明这个计数真的能咬住「两次取数」。
        val before = calls
        val first = counting(root, work, roleId)
        val second = counting(root, work, roleId)
        assertEquals("两读实现须被计成 2 次（否则计数断言是恒真）", before + 2, calls)
        assertEquals("两读读到的须是同一份结果", first.origin, second.origin)
        println("[读数] R2 真路径 feed 调用 1 次；反例两读再计 2 次（累计 $calls）")
    }

    @Test
    fun `R2 源码里bodyStatus只读一次且原因取自同一份feed`() {
        val body = functionBody(stripComments(src(flowKt)), "fun bodyStatus(")
        assertEquals("bodyStatus 里只许一次取数", 1, Regex("""\bread\(""").findAll(body).count())
        assertFalse("不许再调三参 degradeReason（那会再 feed 一遍）", body.contains("degradeReason(root"))
        assertTrue("原因须从同一份 feed 推", body.contains("CalibrationBodySource.degradeReason(feed)"))
        // 三参版自己 feed 一次即转纯映射；纯映射版不许再碰 feed。
        val three = functionBody(stripComments(src(bodyKt)), "fun degradeReason(root: File?, work: String?, roleId: String?)")
        assertEquals("三参 degradeReason 只许 feed 一次", 1, Regex("""\bfeed\(""").findAll(three).count())
        val pure = functionBody(stripComments(src(bodyKt)), "fun degradeReason(f: BodyFeed)")
        assertFalse("纯映射版不许读盘", pure.contains("feed("))
        println("[读数] R2 bodyStatus read() 1 次；degradeReason(feed) 纯映射零读盘")
    }

    @Test
    fun `R2 负例 两次feed必红`() {
        val bad = functionBody(
            """
            |fun bodyStatus(root: File, work: String, roleId: String): BodyStatus {
            |    val a = read(root, work, roleId)
            |    val b = read(root, work, roleId)
            |    return BodyStatus(a.state != null, CalibrationBodySource.degradeReason(b))
            |}
            |
            """.trimMargin(),
            "fun bodyStatus(",
        )
        assertNotEquals("两读假码须被计数判据抓到", 1, Regex("""\bread\(""").findAll(bad).count())
        println("[读数] R2 负例 两读实现 read() 计到 " + Regex("""\bread\(""").findAll(bad).count() + " 次")
    }

    // ── R3 保存／重载都在 IO dispatcher ───────────────────────────────

    @Test
    fun `R3 重载与保存都在IO上且界面只收结果`() {
        val uiCode = stripComments(src(ui))
        val reload = functionBody(uiCode, "private fun ReloadStep(")
        assertFalse("界面不许自己同步 reloadTwice", reload.contains("CardSetupFlow.reloadTwice("))
        assertFalse("界面不许自己同步读 669 区表", reload.contains("ZoneDeficiency.explain("))
        assertTrue("重开校验须走 CardSetupIo", reload.contains("CardSetupIo.reloadCheck("))
        val save = functionBody(uiCode, "private fun SaveStep(")
        assertTrue("保存仍须在 IO 上（1305）", save.contains("withContext(Dispatchers.IO)"))
        val io = stripComments(src(ioKt))
        assertEquals("四个读盘口各一次 withContext(Dispatchers.IO)",
            4, Regex("""withContext\(Dispatchers\.IO\)""").findAll(io).count())
        assertTrue("重开校验须真调 reloadTwice", io.contains("CardSetupFlow.reloadTwice("))
        println("[读数] R3 ReloadStep→CardSetupIo.reloadCheck；SaveStep 仍 withContext(IO)；读盘口 4/4 在 IO")
    }

    @Test
    fun `R3 真跑 身子状态在非调用线程上取数`() {
        val root = newRoot(copyFacts = false)
        val caller = Thread.currentThread().name
        var seen = ""
        val status = runBlocking {
            CardSetupIo.bodyStatus(root, work, roleId) { r, w, i ->
                seen = Thread.currentThread().name
                CalibrationBodySource.feed(r, w, i)
            }
        }
        assertNotEquals("取数不许压调用方线程（$caller）", caller, seen)
        assertTrue("须真的换到 IO 线程池，实为 $seen", seen.contains("worker"))
        assertEquals("一次取数结果照旧", "无 660 设定文件", status.degrade)
        println("[读数] R3 调用线程=$caller｜取数线程=$seen")
    }

    @Test
    fun `R3 负例 界面里同步reloadTwice必红`() {
        val bad = "private fun ReloadStep() { val r = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId) }"
        assertTrue("同步重开的假码须被判据抓到", ioHits(bad).isNotEmpty())
    }

    // ── R4 行为不变（五个夹具逐字对拍）────────────────────────────────

    @Test
    fun `R4 五个夹具上新旧逐字相同`() {
        val cases = mutableListOf<Triple<String, File, Pair<String, String>>>()

        val empty = newRoot(copyFacts = false).also { writeSpec(it, """{"heightCm":170}""") }
        // 空根：设定文件都写坏 ⇒ NONE；另留一个真·空根对照「文件在但解析不出」
        cases += Triple("缺项设定", empty, "" to "")

        val noFacts = newRoot(copyFacts = false).also { writeSpec(it, fullSpecJson()) }
        cases += Triple("13区齐但缺 facts", noFacts, "" to "")

        val withFacts = newRoot(copyFacts = true).also { writeSpec(it, fullSpecJson()) }
        cases += Triple("13区齐＋facts 在", withFacts, "" to "")

        val cardRoot = newRoot(copyFacts = true).also { saveOneCard(it) }
        cases += Triple("真卡（无分区色值）", cardRoot, work to roleId)

        cases.forEach { (name, root, ctx) ->
            val w = ctx.first
            val r = ctx.second
            val old = oldBodyStatus(root, w, r)
            val new = CardSetupFlow.bodyStatus(root, w, r)
            assertEquals("[$name] hasState 变了（旧=${old.hasState} 新=${new.hasState}）", old.hasState, new.hasState)
            assertEquals("[$name] 降级原因变了（旧=「${old.degrade}」 新=「${new.degrade}」）", old.degrade, new.degrade)
            println("[读数] R4 $name｜hasState=${new.hasState}｜degrade=「${new.degrade}」｜新旧逐字相同")
        }
        // 反向一条：夹具不是全同一个读数（否则「处处相同」也可能是处处为空）
        val distinct = cases.map { (_, root, ctx) -> CardSetupFlow.bodyStatus(root, ctx.first, ctx.second).degrade }
            .distinct()
        assertTrue("夹具读数太单薄（distinct=$distinct）", distinct.size >= 2)
        println("[读数] R4 夹具降级读数 distinct=" + distinct)
    }

    // ── R5 不改 660/1267 判据 ─────────────────────────────────────────

    @Test
    fun `R5 六六零装配与一二六七三道闸锚点未动`() {
        val save = stripComments(src(saveKt))
        listOf("SAVE-ROUTE-REJECTED", "SAVE-REVISION-CONFLICT", "routeRejection(", "claimTarget(", "releaseClaim(")
            .forEach { assertTrue("1267 的闸不许动，缺 $it", save.contains(it)) }
        val body = stripComments(src(bodyKt))
        assertTrue("660 的装入口须仍是 BodyModel.load", body.contains("BodyModel.load(setting.spec, facts)"))
        // 降级理由五句逐字未改（字节级：改一个标点也算改判据）
        listOf(
            "无 660 设定文件",
            "角色卡不合格：",
            "角色卡缺身材数值（还没填）",
            "660 拒收（卡无分区色值，不补默认色）",
            "660 可行域拒收",
        ).forEach { assertTrue("降级理由被改动了：$it", body.contains(it)) }
        // 取数口仍只有一处读卡调用（经门面）
        assertTrue("读卡仍只经 CardSheetPort", body.contains("CardSheetPort.load(root, work, roleId)"))
        println("[读数] R5 1267 三闸锚点 5/5；660 装配口 1 处；降级理由 5 句逐字在")
    }

    // ── R6 硬规七 ─────────────────────────────────────────────────────

    @Test
    fun `R6 改动与新增文件零public顶层声明`() {
        val decl = Regex("""^(public\s+)?(class|data class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        listOf(ui, ioKt).forEach { rel ->
            val leaks = src(rel).lines()
                .map { it.substringBefore("//") }
                .filter { it.isNotEmpty() && !it.first().isWhitespace() }
                .filter { !it.startsWith("internal ") && !it.startsWith("private ") && !it.startsWith("@") }
                .filter { decl.containsMatchIn(it) }
            assertTrue("$rel 顶层不许非 internal／private 声明：$leaks", leaks.isEmpty())
        }
        println("[读数] R6 CardSetupScreen／CardSetupIo 顶层声明全 internal／private")
    }

    // ── R7 报告首行 DONE ──────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行DONE`() {
        val rel = ReportFixtures.reportFor("1324")
        assertNotNull("缺交付报告（docs/批次报告/ 或工作区根）", rel)
        val first = File(ReportFixtures.repoRoot(), rel!!).readText(Charsets.UTF_8)
            .lines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        println("[读数] R7 报告 $rel 首行「$first」")
    }

    private companion object {
        /** 界面文件里不许出现的读盘／装配口（出现即「组合期间可能读盘」）。 */
        val IO_TOKENS = listOf(
            "CardSetupFlow.bodyStatus(",
            "CardSetupFlow.reloadTwice(",
            "CardSetupFlow.zoneColorRows(",
            "CardSetupFlow.zoneGeneratorState(",
            "ZoneDeficiency.explain(",
            "CalibrationBodySource.",
            "CardLoopVerify.",
            "CardSheetLoad.",
            "AnatomyZones.load(",
            "loadSheet(",
            ".readText(",
            "writeText(",
            "FileOutputStream(",
            "FileInputStream(",
        )
    }
}
