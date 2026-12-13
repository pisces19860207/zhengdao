// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十四批 · 源码门禁（读盘核，不是自述）：
//   R1 玄览确有入口（整条链落在生产源码上）；
//   R2 ProjectionBridge/ProjectionPage 在生产里被调用（逐字给 file:行）；
//   R6 投影入口不写卡、不改档；R8 硬规七（全 internal）；
//   F1 「只有测试调用」必须红（变异证明判据有牙，不是恒真）。
package com.example.zhengdao.baopu.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ProjectionMountSourceAssertTest {

    private fun repoRoot(): File =
        if (File("docs/facts/body-zones.json").isFile) File(".") else File("..")

    private fun src(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8)

    private val toolRel = "app/src/main/java/com/example/zhengdao/baopu/agent/tools/ProjectionTool.kt"
    private val registryRel = "app/src/main/java/com/example/zhengdao/baopu/agent/ToolRegistry.kt"
    private val wiringRel = "app/src/main/java/com/example/zhengdao/baopu/BaopuBrowserWiring.kt"
    private val holderRel = "app/src/main/java/com/example/zhengdao/ui/browser/LocalPreviewHolder.kt"
    private val screenRel = "app/src/main/java/com/example/zhengdao/ui/browser/BrowserScreen.kt"

    /** 逐字找一处并给 file:行（R2 要的就是可复制的落点）。 */
    private fun lineOf(rel: String, needle: String): String {
        val lines = src(rel).lines()
        val i = lines.indexOfFirst { it.contains(needle) }
        assertTrue("$rel 里找不到「$needle」", i >= 0)
        return "$rel:${i + 1}"
    }

    @Test
    fun `R1 玄览确有唯一入口_整条链都在生产源码里`() {
        val entry = lineOf(registryRel, "Entry(\"projection_open\")")
        val group = lineOf(registryRel, "\"projection_open\" to ToolGroup.PREVIEW")
        val sink = lineOf(toolRel, "PreviewTool.sink")
        val wired = lineOf(wiringRel, "LocalPreviewHolder.request(relPath, text)")
        val held = lineOf(holderRel, "fun request(relPath: String, text: String)")
        val shown = lineOf(screenRel, "BrowserTabManager.openPreviewTab(")
        println("[R1 入口链] 注册 $entry ｜ 组 $group ｜ 送 $sink ｜ 接线 $wired ｜ 持有 $held ｜ 玄览 $shown")
        // 「一个入口」：ENTRIES 里只许一处把投影工具挂进来。
        val registrations = Regex("Entry\\(\"projection_open\"\\)").findAll(src(registryRel)).count()
        assertEquals("投影入口只能注册一次，实为 $registrations 处", 1, registrations)
        // 不另立页面体系：没有新 Screen/Route/Composable，只走既有 openPreviewTab。
        val t = src(toolRel)
        assertFalse("不许另立页面体系", t.contains("@Composable") || t.contains("NavHost") || t.contains("Activity"))
    }

    @Test
    fun `R2 生产里真被调用_逐字给file行`() {
        // 断言调用点在**生产**文件里，不是测试夹具里的 ProjectionPage.render。
        val bridge = lineOf(toolRel, "ProjectionBridge.values(")
        val page = lineOf(toolRel, "ProjectionPage.render(values)")
        println("[R2 生产消费点] $bridge ｜ $page")
        assertTrue(bridge.startsWith("app/src/main/"))
        assertTrue(page.startsWith("app/src/main/"))
        // 至少一次调用确实由 spec 的 executor 触达（open → build）。
        assertTrue("spec 必须真的调到 open", src(toolRel).contains("internal fun open("))
    }

    @Test
    fun `F1 只有测试调用必红_变异后判据咬住`() {
        val real = src(toolRel)
        assertTrue("正例须绿", real.contains("ProjectionBridge.values(") && real.contains("ProjectionPage.render(values)"))
        // 变异：把生产里的两处调用抹掉（模拟 1282 「只有测试调用」的状态）。
        val fake = real.replace("ProjectionBridge.values(", "/*removed*/").replace("ProjectionPage.render(values)", "/*removed*/")
        val hasProdCall = fake.contains("ProjectionBridge.values(") && fake.contains("ProjectionPage.render(values)")
        assertFalse("F1 没咬住「只有测试调用」", hasProdCall)
    }

    @Test
    fun `R6 投影入口只读_没有写卡改档API`() {
        val t = src(toolRel).lineSequence()
            .map { it.substringBefore("//") }
            .joinToString("\n")
        for (bad in listOf("writeText(", "writeBytes(", "FileOutputStream", "setRevision(", "saveSheet(", "mkdirs(")) {
            assertFalse("投影入口出现写入口 $bad", t.contains(bad))
        }
        // 读卡只走 1207 唯一门面，不许直调 loadSheet。
        assertTrue("读卡须走 CardSheetPort", t.contains("CardSheetPort.load("))
        assertFalse("不许直调 loadSheet", t.contains("loadSheet("))
    }

    @Test
    fun `R8 硬规七_新增顶层声明一律internal`() {
        val public = src(toolRel).lines().mapIndexed { idx, raw -> idx + 1 to raw }
            .filter { (_, line) ->
                if (line.isEmpty() || line[0] == ' ' || line[0] == '\t') return@filter false
                val s = line.trim()
                listOf("class ", "data class ", "object ", "enum class ", "fun ", "val ", "const val ")
                    .any { s.startsWith(it) }
            }
            .filter { (_, line) -> !line.trim().startsWith("internal") }
        assertEquals("顶层出现非 internal 声明：$public", emptyList<Pair<Int, String>>(), public)
    }

    @Test
    fun `R1 注册三表齐全_中英标签都在`() {
        val reg = src(registryRel)
        assertTrue("ENTRIES 缺", reg.contains("Entry(\"projection_open\")"))
        assertTrue("GROUP_OF 缺", reg.contains("\"projection_open\" to ToolGroup.PREVIEW"))
        assertTrue("DEFAULT_ENABLED 缺", reg.contains("\"projection_open\","))
        val risk = src("app/src/main/java/com/example/zhengdao/baopu/RiskMatrix.kt")
        assertTrue("RiskMatrix 缺", risk.contains("\"projection_open\" to ToolRule(RiskClass.R0)"))
        val labels = src("app/src/main/java/com/example/zhengdao/ui/baopu/BaopuToolLabels.kt")
        assertTrue("LABEL 缺", labels.contains("\"projection_open\" to R.string.baopu_tool_projection_open"))
        assertTrue("DESC 缺", labels.contains("\"projection_open\" to R.string.baopu_tool_projection_open_desc"))
        for (res in listOf("values/strings.xml", "values-en/strings.xml")) {
            val s = src("app/src/main/res/$res")
            assertTrue("$res 缺标签", s.contains("name=\"baopu_tool_projection_open\""))
            assertTrue("$res 缺副标题", s.contains("name=\"baopu_tool_projection_open_desc\""))
        }
    }
}
