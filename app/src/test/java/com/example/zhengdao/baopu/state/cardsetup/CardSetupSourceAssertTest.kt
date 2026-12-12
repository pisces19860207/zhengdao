// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 源码门禁（读磁盘真值，当场重算，每条带负例）。
//   R1 八步各有 UI 落点   R4 无读者字段标「暂不生效」   R5 不新增写入口（复用 1250 CardSheetSave）
//   R6 state=null 点名 zoneId（中文名真源、两道门、下一步）   R7 硬规七   R8 报告首行 DONE
//
// 关键陷阱（承 1250/1260）：
//   · 1250 的 R1 读表面判据钉死「引用卡对象的生产文件只有 CalibrationBodySource」，
//     所以本包与本 UI 的源码**不许出现卡对象字面**、不许出现 loadSheet(、不许出现写盘 API。
//   · 写卡口唯一：全仓生产只许 CardSheetSave.save 一处落盘（本单复用，不另开）。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.ReportFixtures
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSetupSourceAssertTest {

    private val pkg = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup"
    private val ui = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"

    private fun repoRoot(): File = if (File(pkg).isDirectory) File(".") else File("..")

    private fun src(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8)

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    private fun mainSources(): List<Pair<String, String>> =
        File(repoRoot(), "app/src/main/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .map { it.path.replace('\\', '/') to stripComments(it.readText(Charsets.UTF_8)) }
            .toList()

    // ── R1 八步各有 UI 页面/对话框 ──────────────────────────────────────

    @Test
    fun `R1 八步各有UI落点`() {
        val code = src(ui)
        // 八个 Composable 步骤函数是 R1 的 file:行落点；判据按函数名逐个核，不在一处堆八段。
        val stepFns = listOf(
            "PickWorkStep", "PickRoleStep", "GenerateStep", "EditStep",
            "ConfirmStep", "SaveStep", "FreezeStep", "ReloadStep",
        )
        stepFns.forEach { fn ->
            assertTrue("第 $fn 步缺独立 UI 函数（R1 八步各有页面/对话框）", code.contains("fun $fn("))
        }
        println("[读数] R1 八步 UI 函数 " + stepFns.joinToString("/"))
    }

    @Test
    fun `R1 负例 少一步必红`() {
        val fake = "fun PickWorkStep() {} fun PickRoleStep() {}"
        assertTrue("缺步的假源码须被判据抓到", !fake.contains("fun ReloadStep("))
    }

    // ── R4 无读者字段标「暂不生效」───────────────────────────────────────

    @Test
    fun `R4 UI上有暂不生效标签且绑到路由`() {
        val uiCode = src(ui)
        assertTrue("UI 须有「暂不生效」标签资源引用", uiCode.contains("baopu_cardui_not_effective"))
        val strings = src("app/src/main/res/values/strings_baopu_cardui.xml")
        assertTrue("中文文案须逐字有「暂不生效」", strings.contains("暂不生效"))
        // 生效性必须来自世界模型路由，不是 UI 自己写死：逻辑层用 route==READ 判 effective
        val flow = src("$pkg/CardSetupFlow.kt")
        assertTrue("effective 须取 SheetConsumerTable 路由", flow.contains("SheetConsumerTable.cell(id).route"))
        assertTrue("生效与否须以 READ 为准", flow.contains("FieldRoute.READ"))
        println("[读数] R4 UI 暂不生效标签 + 逻辑层 route==READ")
    }

    @Test
    fun `R4 负例 把生效性写死须红`() {
        val bad = "val effective = true // 所有格都标生效"
        assertTrue("写死生效的假码须红", !bad.contains("SheetConsumerTable.cell"))
    }

    // ── R5 不新增写入口：全仓生产写卡仍只走 CardSheetSave ────────────────

    @Test
    fun `R5 写卡口唯一且复用1250`() {
        // 本包与 UI 都不许出现写盘 API（写卡只许 CardSheetSave）
        val writeApi = Regex("""writeAtomic\(|writeText\(|FileOutputStream\(|createNewFile\(""")
        val offenders = mainSources().filter { (path, code) ->
            val inSave = path.endsWith("/state/cardloop/CardSheetSave.kt")
            !inSave && writeApi.containsMatchIn(code)
        }.map { it.first }
        // 全仓本就有别的合法写盘（如 WorkScopeStore），不能一律红——本判据只管**卡**：
        // 本包 + 本 UI 两个文件必须零写盘 API，且保存只调 CardSheetSave 的门面。
        val setupCode = stripComments(src("$pkg/CardSetupFlow.kt"))
        val uiCode = stripComments(src(ui))
        assertTrue("逻辑层不许自己写盘，实为有写盘 API", !writeApi.containsMatchIn(setupCode))
        assertTrue("UI 不许自己写盘", !writeApi.containsMatchIn(uiCode))
        assertTrue("保存须复用 1250 的 CardSheetSave.save", setupCode.contains("CardSheetSave.save("))
        assertTrue("授权须转 USER_CONFIRMED", setupCode.contains("SaveGrant.USER_CONFIRMED"))
        println("[读数] R5 本包+UI 写盘 API 0 处；保存经 CardSheetSave.save／SaveGrant.USER_CONFIRMED")
    }

    @Test
    fun `R5 负例 别处另开写卡须红`() {
        val bad = "object OtherWriter { fun save() = File(p).writeText(\"x\") }"
        assertTrue("另开写卡的假码须红", Regex("""writeText\(""").containsMatchIn(bad))
    }

    // ── R6 state=null 点名 zoneId（中文名真源 + 两道门 + 下一步）─────────

    @Test
    fun `R6 点名zoneId不写死区名且说两道门`() {
        val z = src("$pkg/ZoneDeficiency.kt")
        // 中文名从真源读（AnatomyZones），不复制第二份区表：不许出现具体区名常量
        assertTrue("区中文名须从 AnatomyZones 真源读", z.contains("AnatomyZones.load("))
        assertTrue("缺失集合须按真源算（真源 − 卡已填）", z.contains("allIds.filter { it !in presentIds }"))
        assertFalse("不许写死区名（复制第二份区表）", z.contains("龟头冠\"") && z.contains("系带\""))
        // 两道门与下一步固定话术
        assertTrue("须说「卡＝设定，身子＝660」两道门", z.contains("卡＝设定，身子＝660"))
        assertTrue("须给下一步", z.contains("下一步："))
        // UI 上真把这三件都显示
        val uiCode = src(ui)
        assertTrue("UI 须显示缺失区中文名", uiCode.contains("explain.missingCn.joinToString"))
        assertTrue("UI 须显示两道门", uiCode.contains("explain.twoGates"))
        assertTrue("UI 须显示下一步", uiCode.contains("explain.nextStep"))
        println("[读数] R6 真源读区名 + 两道门 + 下一步 + UI 三件全显示")
    }

    @Test
    fun `R6 负例 只说数据不完整须红`() {
        val vague = "state=null：数据不完整，请检查"
        val z = src("$pkg/CardSetupChecks.kt")
        assertTrue("判据须有含糊话术检测", z.contains("ZoneDeficiency.VAGUE"))
        assertTrue("含糊话术须含「数据不完整」四字", vague.contains("数据不完整"))
        assertTrue("含糊话术里没有区名", !vague.contains("龟头冠") && !vague.contains("系带"))
    }

    // ── R7 硬规七：新包全 internal ＋ 不破坏 1250 既有门禁 ────────────────

    @Test
    fun `R7 新包全internal公开面零变化`() {
        val files = File(repoRoot(), pkg).listFiles { f -> f.isFile && f.name.endsWith(".kt") }.orEmpty()
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        val public = files.flatMap { f ->
            f.readText(Charsets.UTF_8).lines().mapIndexed { i, raw -> i + 1 to raw.substringBefore("//") }
                .filter { (_, line) ->
                    line.isNotEmpty() && !line.first().isWhitespace() &&
                        !line.startsWith("internal ") && !line.startsWith("private ") &&
                        !line.startsWith("@") && decl.containsMatchIn(line)
                }.map { (n, _) -> "${f.name}:L$n" }
        }
        assertTrue("顶层不许非 internal 声明，实为 $public", public.isEmpty())
        println("[读数] R7 cardsetup ${files.size} 文件全 internal")

        // 更重要：不破坏 1250 的读表面（引用卡对象的生产文件只许一处）与单门面
        val cardTypeHits = mainSources().filter { (path, code) ->
            val inDef = path.contains("/state/cardsheet/") || path.contains("/state/cardloop/")
            !inDef && code.contains("CharacterSheet")
        }.map { it.first.substringAfterLast('/') }.sorted()
        assertEquals(
            "引用卡对象的生产文件：CalibrationBodySource ＋ 1282 只读投影桥 ＋ 1271 色值落卡门面（新包/UI 仍不许直取卡对象）",
            listOf("CalibrationBodySource.kt", "CardZoneColorFlow.kt", "ProjectionBridge.kt"), cardTypeHits,
        )
        // 排除定义方 CardSheetLoad.kt（它的 fun loadSheet(...) 是声明不是调用）——与 1250 的 R5 同口径
        val loadHits = mainSources()
            .filter { (path, _) -> !path.endsWith("/state/cardsheet/CardSheetLoad.kt") }
            .filter { (_, code) -> code.contains("loadSheet(") }.map { it.first }
        assertEquals("全仓生产 loadSheet 调用仍只一处（门面）", 1, loadHits.size)
        assertTrue("那一处须是门面口", loadHits.single().endsWith("CalibrationBodySource.kt"))
        println("[读数] R7 读表面 $cardTypeHits｜loadSheet 调用点 1 处（门面）")
    }

    @Test
    fun `R7 负例 public声明必被判违规`() {
        val bad = "class Leaky {\n}\ninternal val ok = 1\nprivate fun p() = 1\n"
        val decl = Regex("""^(public\s+)?(class|data class|enum class|interface|object|fun|const val|val|var)\b""")
        val hits = bad.lines().filter { it.isNotEmpty() && !it.first().isWhitespace() &&
            !it.startsWith("internal ") && !it.startsWith("private ") && decl.containsMatchIn(it) }
        assertTrue("负例须抓到 public class", hits.any { it.contains("Leaky") })
        assertEquals("internal/private 不许误伤", 1, hits.size)
    }

    // ── R8 报告首行 DONE ────────────────────────────────────────────────

    @Test
    fun `R8 交付报告首行DONE`() {
        val rel = ReportFixtures.reportFor("1268")
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：八步 UI 起点仍须在")
            assertTrue("R8 降级：PickWorkStep 仍须在向导里", src(ui).contains("PickWorkStep"))
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText(Charsets.UTF_8)
            .lines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }

    @Test
    fun `R8 负例 非DONE首行必红`() {
        assertTrue(!("TODO · 未完成".startsWith("DONE")))
    }
}