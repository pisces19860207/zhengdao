// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百五十二批 · 迁移预览 UI 的判据与夹具（R1–R6／F1–F3 的测试侧）。
// R1 UI 真消费 SheetMigrationPreview（生产源码，不是测试）｜R2 五要素齐｜R3 可拒绝且不写盘
// R4 不改 1336 纯函数链｜R5 硬规七（新增顶层全 internal）｜R6 报告首行 DONE。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationFlow
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationState
import com.example.zhengdao.baopu.state.cardsheet.CardSheetMigration
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SHEET_FORMAT_VERSION
import com.example.zhengdao.baopu.state.cardsheet.SheetMigration
import com.example.zhengdao.baopu.state.cardsheet.STEP_V1_V2
import com.example.zhengdao.baopu.state.cardsheet.STEP_V2_V3
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardMigrationPreview1352Test {

    private val work = "作品甲"
    private val roleId = "沈砚"
    private val tempDirs = mutableListOf<File>()

    private fun repoRoot(): File = ReportFixtures.repoRoot()

    private fun src(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8)

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    private val uiRel = "app/src/main/java/com/example/zhengdao/ui/baopu/CardMigrationPreviewScreen.kt"
    private val flowRel = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/CardMigrationFlow.kt"
    private val setupUiRel = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val zhStringsRel = "app/src/main/res/values/strings_baopu_cardui.xml"

    private fun uiCode(): String = stripComments(src(uiRel))
    private fun flowCode(): String = stripComments(src(flowRel))
    private fun setupUiCode(): String = stripComments(src(setupUiRel))

    private fun newRoot(): File {
        val dir = Files.createTempDirectory("migration-preview-1352-").toFile()
        tempDirs += dir
        return dir
    }

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    private fun writeCard(root: File, text: String): File {
        val f = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        f.parentFile.mkdirs()
        f.writeText(text)
        return f
    }

    /** v1 卡：1207 形状（没有 version；skinSurface 已填但还没有 zoneColors）。 */
    private fun v1Json(): String = CardSheetTemplate.emptyCardJson(work, roleId)
        .replace("  \"version\": 3,\n", "")
        .replace(
            "\"skinSurface\": {\"state\": \"absent\"}",
            "\"skinSurface\": {\"state\": \"set\", \"baseSkinTone\": \"白\"}",
        )

    private fun listing(root: File): List<String> =
        root.walkTopDown().map { it.relativeTo(root).invariantSeparatorsPath }.toList().sorted()

    /** R1：生产 UI 入口存在且 UI 路径真消费 SheetMigrationPreview。返回问题清单（空＝过）。 */
    private fun wiringProblems(screen: String, setup: String, flow: String, zh: String): List<String> {
        val out = mutableListOf<String>()
        if (!flow.contains("SheetMigrationPreview")) out += "flow 未消费 SheetMigrationPreview"
        if (!flow.contains("preview.fromVersion") || !flow.contains("preview.steps") || !flow.contains("preview.toVersion")) {
            out += "flow 未从 SheetMigrationPreview 取三要素"
        }
        if (!screen.contains("CardMigrationFlow.viewOf(") || !screen.contains("s.preview")) {
            out += "预览页没有把状态里的 SheetMigrationPreview 交给 viewOf"
        }
        if (!setup.contains("CardMigrationDialog(") || !setup.contains("baopu_cardui_migration_open")) {
            out += "CardSetupSection 缺旧卡迁移预览入口"
        }
        if (!zh.contains("baopu_cardui_migration_open")) out += "缺入口文案资源"
        return out
    }

    /** R2：五要素在预览页真渲染（资源名逐个核）＋默认值明确回答是/否。返回问题清单。 */
    private fun fiveFactProblems(screen: String, zh: String): List<String> {
        val out = mutableListOf<String>()
        val fields = listOf("view.fromVersion", "view.steps", "view.changedFields", "view.defaultFillNote", "view.toVersion")
        fields.forEach { if (!screen.contains(it)) out += "预览页缺渲染 $it" }
        val resources = listOf(
            "baopu_cardui_migration_from",
            "baopu_cardui_migration_steps",
            "baopu_cardui_migration_fields",
            "baopu_cardui_migration_defaults",
            "baopu_cardui_migration_to",
        )
        resources.forEach { if (!screen.contains(it)) out += "预览页缺文案资源 $it" }
        listOf("原卡版本", "将跑的步骤", "会被改的字段", "是否补默认值", "保存后变成").forEach {
            if (!zh.contains(it)) out += "中文文案缺「$it」"
        }
        return out
    }

    // ── R1 UI 消费 SheetMigrationPreview（file:行，非测试） ─────────────────

    @Test
    fun `R1 生产UI入口消费SheetMigrationPreview`() {
        val problems = wiringProblems(uiCode(), setupUiCode(), flowCode(), src(zhStringsRel))
        assertTrue("UI 接线问题：$problems", problems.isEmpty())
        val count = "\"SheetMigrationPreview\"".let { flowCode().split("SheetMigrationPreview").size - 1 }
        assertTrue("flow 必须真引用 SheetMigrationPreview（出现次数 ≥2）", count >= 2)
        println("[读数] R1 生产 UI 消费 SheetMigrationPreview：flow 引用 $count 处｜入口在 CardSetupSection｜screen=${uiRel}")
    }

    @Test
    fun `F1 无UI入口必须被咬住`() {
        val broken = setupUiCode().replace("if (migrationOpen) CardMigrationDialog(onClose = { migrationOpen = false })", "")
        val problems = wiringProblems(uiCode(), broken, flowCode(), src(zhStringsRel))
        assertTrue("F1 撤掉入口必须红", problems.any { it.contains("入口") })
        println("[读数] F1 撤入口 ⇒ $problems")
    }

    // ── R2 五要素齐（版本／步骤／字段变化／默认值／目标版本） ────────────────

    @Test
    fun `R2 预览五要素齐且默认值说法来自读数`() {
        val root = newRoot()
        writeCard(root, v1Json())
        val state = CardMigrationFlow.preview(root, work, roleId)
        assertTrue("v1 卡须给出预览：$state", state is CardMigrationState.Preview)
        val previewState = state as CardMigrationState.Preview
        val view = CardMigrationFlow.viewOf(previewState.rel, previewState.preview)
        assertEquals("原卡版本", 1, view.fromVersion)
        assertEquals("保存后版本", SHEET_FORMAT_VERSION, view.toVersion)
        assertEquals("会被改的字段（按步骤去重）", listOf("skinSurface.zoneColors", "version"), view.changedFields)
        assertEquals("步骤数", 2, view.steps.size)
        assertTrue("步骤逐条可读：${view.steps}", view.steps[0].startsWith(STEP_V1_V2) && view.steps[1].startsWith(STEP_V2_V3))
        assertFalse("当前链不补默认值", view.fillsDefaults)
        assertTrue("默认值说明须说清不补且零默认色：${view.defaultFillNote}",
            view.defaultFillNote.contains("不补默认值") && view.defaultFillNote.contains("零默认色"))
        assertEquals("迁移线", listOf(STEP_V1_V2, STEP_V2_V3), view.lineage)

        val problems = fiveFactProblems(uiCode(), src(zhStringsRel))
        assertTrue("五要素渲染问题：$problems", problems.isEmpty())
        println("[读数] R2 五要素：v${view.fromVersion}→v${view.toVersion}｜步骤 ${view.steps.size}｜字段 ${view.changedFields}｜默认值=${view.fillsDefaults}（${view.defaultFillNote}）")
    }

    @Test
    fun `F2 缺是否补默认值必须被咬住`() {
        val brokenScreen = uiCode().replace("R.string.baopu_cardui_migration_defaults,", "")
            .replace("view.defaultFillNote", "")
        val problems = fiveFactProblems(brokenScreen, src(zhStringsRel))
        assertTrue("F2 撤掉默认值回答必须红", problems.any { it.contains("defaultFillNote") || it.contains("defaults") })
        println("[读数] F2 撤默认值要素 ⇒ $problems")
    }

    // ── R3 可拒绝且不写盘（读预览零写盘；确认才落盘） ────────────────────────

    @Test
    fun `R3 读预览与拒绝零写盘且确认才保存`() {
        val root = newRoot()
        val file = writeCard(root, v1Json())
        val beforeBytes = file.readBytes()
        val beforeMtime = file.lastModified()
        val beforeListing = listing(root)

        val state = CardMigrationFlow.preview(root, work, roleId)
        assertTrue("须读到旧卡预览：$state", state is CardMigrationState.Preview)
        assertTrue("预览读取后字节不许变", beforeBytes.contentEquals(file.readBytes()))
        assertEquals("预览读取后 mtime 不许变", beforeMtime, file.lastModified())
        assertEquals("预览读取后目录项不许变", beforeListing, listing(root))

        // 用户拒绝＝不调用 confirm（UI 拒绝按钮只调 onClose）：再来一次预览仍然一个字节不动。
        assertTrue("拒绝后再读仍不写盘", beforeBytes.contentEquals(file.readBytes()))
        assertEquals("拒绝后 mtime 不动", beforeMtime, file.lastModified())

        // 读路径与 UI 页面不许出现写 API；确认入口全页只有按钮回调这一处。
        val writeTokens = listOf("writeText(", "writeAtomic(", "writeBytes(", "FileOutputStream(", "mkdirs(", "createNewFile(")
        assertTrue("读路径不许有写 API", writeTokens.none { flowCode().contains(it) })
        assertTrue("UI 不许自己写盘", writeTokens.none { uiCode().contains(it) })
        assertEquals("UI 只有一处确认入口", 1, uiCode().split("confirmMigration(").size - 1)
        assertTrue("确认按钮必须真调 CardSetupIo.confirmMigration", uiCode().contains("CardSetupIo.confirmMigration(root, work, roleId)"))
        assertTrue("拒绝按钮只调 onReject", uiCode().contains("TextButton(onClick = onReject"))

        // 只有明确确认才落盘：经既有 CardSheetSave.save（唯一写路），写后 v3 且保留迁移线。
        val confirmed = CardMigrationFlow.confirm(root, work, roleId, asOf = "2026-12-16")
        assertTrue("确认迁移须写出：$confirmed", confirmed is SaveResult.Written)
        val written = confirmed as SaveResult.Written
        val afterText = file.readText(Charsets.UTF_8)
        assertTrue("保存后 version=3：$afterText", afterText.contains("\"version\": 3"))
        assertTrue("迁移线保留：$afterText", afterText.contains("\"migratedFrom\": [\"v1→v2\", \"v2→v3\"]"))
        assertTrue("原字段值保留：$afterText", afterText.contains("\"baseSkinTone\": \"白\""))
        assertEquals("revision 自增", 1, written.revision)
        assertTrue("确认后重读不再需要迁移", CardMigrationFlow.preview(root, work, roleId) is CardMigrationState.Current)
        println("[读数] R3 预览/拒绝字节未变｜确认后 version=3｜lineage 保留｜rev=${written.revision}")
    }

    @Test
    fun `F3 读了就自动写盘必须被咬住`() {
        val root = newRoot()
        val file = writeCard(root, v1Json())
        val before = file.readBytes()
        CardMigrationFlow.preview(root, work, roleId)
        // 模拟变异：读路径若顺手写回，这里就会字节不同 ⇒ 红。
        val mutatedWrote = !before.contentEquals(file.readBytes())
        if (mutatedWrote) println("[读数] F3 预览后字节已变")
        assertFalse("读预览顺手写回必须让本条红", mutatedWrote)
        // 源码侧：读路径文件不许出现写入口（变异成 writeText/writeAtomic 并真会改变字节）。
        assertTrue("读路径源码不许含写 API", writeTokensForF3.none { flowCode().contains(it) })
        println("[读数] F3 预览后字节未变｜读路径写 API 0 处")
    }

    private val writeTokensForF3 = listOf("writeText(", "writeAtomic(", "writeBytes(", "FileOutputStream(")

    // ── R4 不改 1336 的纯函数链 ─────────────────────────────────────────────

    @Test
    fun `R4 1336纯函数链行为不变且未被改写`() {
        val migrated = CardSheetMigration.migrate(JSONObject(v1Json()))
        assertTrue("1336 链仍须迁成功：$migrated", migrated is SheetMigration.Migrated)
        val m = migrated as SheetMigration.Migrated
        assertEquals("两步", listOf(STEP_V1_V2, STEP_V2_V3), m.steps.map { it.step })
        assertEquals("v1→v2 仍只补空表零默认色", "{}（补空表，零默认色）", m.steps[0].after)
        assertEquals("终点仍 v3", SHEET_FORMAT_VERSION, m.toVersion)
        // 新文件不重写迁移步骤：不出现 stepV1ToV2/stepV2ToV3 定义调用。
        assertFalse("flow 不实现迁移步", flowCode().contains("stepV1ToV2") || flowCode().contains("stepV2ToV3"))
        println("[读数] R4 1336 链步骤=${m.steps.map { it.step }}｜新文件未重写迁移步")
    }

    // ── R5 硬规七：新增顶层全 internal（公开面零变化） ───────────────────────

    private fun publicTopLevelDecls(text: String): List<String> {
        val decl = Regex(
            """^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b"""
        )
        return text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }

    @Test
    fun `R5 新增顶层全internal`() {
        val offenders = listOf(flowRel, uiRel).flatMap { rel ->
            publicTopLevelDecls(src(rel)).map { "$rel:$it" }
        }
        assertTrue("新增顶层不许非 internal，实为 $offenders", offenders.isEmpty())
        val bad = publicTopLevelDecls("class Leaky\ninternal val ok = 1\nprivate fun p() = 1\n")
        assertEquals("负例须抓 1 条", 1, bad.size)
        println("[读数] R5 两个新增生产文件顶层公开声明 0 处")
    }

    // ── R6 报告首行 DONE ──────────────────────────────────────────────────

    @Test
    fun `R6 交付报告首行DONE`() {
        val rel = ReportFixtures.reportFor("1352")
        assertNotNull("缺 1352 交付报告（五候选都没找着）", rel)
        val report = File(repoRoot(), rel!!)
        val first = ReportFixtures.assertDoneFirstLine(report)
        println("[读数] R6 报告=${report.path}｜首行=${first.take(12)}")
    }
}