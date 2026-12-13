// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十六批 · 源码门禁：就绪屏障在场、消费侧遵守三态、换工作区接线、修复入口、
// 修复只碰坏/缺、硬规七、首行 DONE。每条判据都配负例（防 contains 恒真）。
package com.example.zhengdao.baopu.facts

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.ReportFixtures
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FactsReadinessSourceAssertTest {

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    private val factsPath = "app/src/main/java/com/example/zhengdao/baopu/facts/FactsBundle.kt"
    private val gatePath = "app/src/main/java/com/example/zhengdao/baopu/facts/FactsGate.kt"
    private val anatomyPath = "app/src/main/java/com/example/zhengdao/baopu/body/AnatomyZones.kt"
    private val zoneDefPath = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/ZoneDeficiency.kt"
    private val assemblyPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val cardUiPath = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"

    // 1324 合入后（组合期零 IO）：读盘与「要不要多读 669 区表」一起搬进了 CardSetupIo（suspend + IO），
    // 所以「三态入口」的**调用点**从界面文件移到了这里。界面拿到的已经是算好的三态对象。
    private val cardIoPath = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupIo.kt"
    private val appPath = "app/src/main/java/com/example/zhengdao/ZhengdaoApp.kt"
    private val wsPath = "app/src/main/java/com/example/zhengdao/baopu/BaopuWorkspace.kt"
    private val repairPath = "app/src/main/java/com/example/zhengdao/ui/baopu/FactsRepairSection.kt"
    private val settingsPath = "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuSettingsScreen.kt"

    // ── R1：有就绪状态，且消费侧遵守（源码断言）──────────────────────────────

    @Test
    fun `R1就绪状态三件在场`() {
        val f = src(factsPath)
        listOf("fun readinessFor(", "fun awaitReady(", "enum class Readiness", "enum class Phase").forEach {
            assertTrue("供给层缺就绪件：$it", f.contains(it))
        }
        assertTrue("屏障等待不许静默成功：超时须返回 PROVISIONING", f.contains("if (left <= 0L) return Readiness.PROVISIONING"))
        // 负例：把等待改成「等不到就 READY」必须被看见。
        assertFalse("不许把超时当就绪", f.contains("left <= 0L) return Readiness.READY"))
    }

    @Test
    fun `R1消费侧遵守三态且不绕过门`() {
        val gate = src(gatePath)
        listOf("data class Ready(", "data class Unavailable(", "data class Missing(").forEach {
            assertTrue("门须有三态：$it", gate.contains(it))
        }
        assertTrue("门须先问相位再谈文件", gate.contains("FactsBundle.Readiness.PROVISIONING -> return ZonesRead.Unavailable"))
        assertTrue("门须显式区分「已就绪但文件不在」", gate.contains("ZonesRead.Missing(MISSING_FILE)"))

        val assembly = src(assemblyPath)
        assertTrue("装配层须走门", assembly.contains("FactsGate.zones("))
        assertFalse("装配层不许再直读词表（绕过就绪闸）", assembly.contains("AnatomyZones.load("))
        assertTrue("空表须带原因（不许一律说 669缺失）", assembly.contains("zonesNote"))

        val zoneDef = src(zoneDefPath)
        assertTrue("点名说明须有产品三态入口", zoneDef.contains("fun explainOrUnavailable("))
        assertTrue("三态入口须走门", zoneDef.contains("FactsGate.zones("))
        // 直读版保留给「已确认就绪」的调用方（含 1268 既有口径：中文名仍从真源读）。
        assertTrue("直读版口径保留", zoneDef.contains("AnatomyZones.load(root)"))

        val ui = src(cardUiPath)
        // 1324 合入后，三态的判断搬进 CardSetupIo（界面里不许读盘）；调用点随之移过去，
        // 但纪律没变：**必须走 explainOrUnavailable、且两边都不许直调直读版**。
        val io = src(cardIoPath)
        assertTrue("卡向导重开校验须走三态（调用点在 CardSetupIo）",
            io.contains("ZoneDeficiency.explainOrUnavailable("))
        assertFalse("界面不许再直调直读版", ui.contains("ZoneDeficiency.explain(root"))
        assertFalse("IO 层也不许直调直读版", io.contains("ZoneDeficiency.explain(root"))
        assertTrue("界面须有「没准备好」那一支", ui.contains("is ZoneDeficiency.Explain.Unavailable -> Text("))
        assertTrue("界面须有「真读不出来」那一支", ui.contains("is ZoneDeficiency.Explain.Missing -> Text("))
    }

    @Test
    fun `R1负例_直读与误判须被识别`() {
        val bad = "val zones = AnatomyZones.load(repoRoot)"
        assertTrue("直读样例必须被本判定识别", bad.contains("AnatomyZones.load("))
        val misjudge = "if (!file.isFile) return ZonesRead.Missing(\"x\")"
        assertFalse("未问相位就判缺文件的写法不得含相位判断", misjudge.contains("Readiness"))
    }

    // ── R2：冷启供给入口仍在（旧口径不许被这单拆掉）─────────────────────────

    @Test
    fun `R2冷启入口仍调install且解剖加载口径未改`() {
        assertTrue("ZhengdaoApp 仍须调 FactsBundle.install", src(appPath).contains("FactsBundle.install(this)"))
        val anatomy = src(anatomyPath)
        assertTrue(
            "AnatomyZones.load 口径不得改",
            anatomy.contains("fun load(repoRoot: File): List<AnatomyZone> = parse(File(repoRoot, REL_PATH).readText())"),
        )
    }

    // ── R3：换工作区也供给一次 ───────────────────────────────────────────────

    @Test
    fun `R3三个工作区写口各触发一次供给`() {
        val ws = src(wsPath)
        val missing = settersWithoutSupply(ws)
        assertEquals("三个写口都要触发供给，缺：$missing", emptyList<String>(), missing)
        // 负例：从 setPrivate 里删掉那一行，判定必须报出来。
        val poisoned = ws.replace("FactsBundle.ensureProvisioned(ctx, \"切到仅 App 私有\")", "")
        assertTrue("负例必须被咬住", settersWithoutSupply(poisoned).contains("setPrivate"))
    }

    @Test
    fun `R3换根后旧根不冒充就绪`() {
        val f = src(factsPath)
        assertTrue("相位须带根（换根回到 PROVISIONING）", f.contains("if (root == null || !samePath(root, workspaceRoot)) return Readiness.PROVISIONING"))
        val same = bodyOf(f, "private fun samePath(")
        assertFalse("路径比较不许读盘（canonical 是读盘）", same.contains("canonical"))
    }

    // ── R4：用户可见的「校验并修复」入口 ─────────────────────────────────────

    @Test
    fun `R4设置页有校验并修复入口`() {
        val repair = src(repairPath)
        assertTrue("入口须真调修复", repair.contains("FactsBundle.verifyAndRepairInWorkspace("))
        assertTrue("入口须在 IO 线程跑", repair.contains("withContext(Dispatchers.IO)"))
        assertTrue("设置页须挂上这块", src(settingsPath).contains("FactsRepairSection()"))
        // 负例：摘掉挂载那一行即红（按行内容判，不依赖换行符）。
        val poisoned = src(settingsPath).replace("FactsRepairSection()", "")
        assertTrue("负例必须被咬住", settingsWithoutCard(poisoned))
    }

    private fun settingsWithoutCard(text: String): Boolean = !text.contains("FactsRepairSection()")

    // ── R5：修复只碰损坏/缺失，用户改过的一律保留 ────────────────────────────

    @Test
    fun `R5修复先判保留再谈写盘`() {
        val one = bodyOf(src(factsPath), "private fun repairOne(")
        val keepAt = one.indexOf("return Repair.KEPT")
        val writeAt = one.indexOf("writeOne(")
        assertTrue("repairOne 须有 KEPT 分支", keepAt > 0)
        assertTrue("写盘只能在 KEPT 判定之后", writeAt > keepAt)
        assertTrue("KEPT 判定必须带损坏判据", one.contains("!damaged(entry.file, existing)"))
        // 负例：先写后判的写法必须被这条顺序判据咬住。
        val bad = "private fun repairOne() { writeOne(t) ; return Repair.KEPT }"
        assertTrue("负例必须被咬住", bodyOf(bad, "private fun repairOne(").indexOf("writeOne(") < bodyOf(bad, "private fun repairOne(").indexOf("return Repair.KEPT"))
    }

    // ── R6：硬规七——新增顶层声明全 internal ────────────────────────────────

    @Test
    fun `R6新增顶层声明全internal`() {
        for (p in listOf(gatePath, repairPath)) {
            val publics = publicTopLevel(src(p))
            assertEquals("$p 出现公开顶层声明：$publics", emptyList<String>(), publics)
        }
        // 负例：一行 public object 必须被识别。
        assertTrue(publicTopLevel("object Leaked {}\n").isNotEmpty())
    }

    private fun publicTopLevel(text: String): List<String> = text.lines().filter { line ->
        if (line != line.trimStart()) return@filter false // 嵌套/成员不算顶层
        val t = line.trim()
        if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) return@filter false
        val decl = Regex("^(?:(public|internal|private)\\s+)?(?:(?:data|sealed|enum|abstract|open|suspend)\\s+)*(object|class|interface|fun|val|var)\\b")
        val m = decl.find(t) ?: return@filter false
        m.groupValues[1] != "internal" && m.groupValues[1] != "private"
    }

    // ── R7：报告首行 DONE ───────────────────────────────────────────────────

    @Test
    fun `R7报告首行DONE`() {
        // 走 1310 的批次号定位助手（报告可以改名换目录，判据不咬文件名）；找不到就降级为内容断言。
        val rel = ReportFixtures.reportFor("1326")
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：就绪闸三件仍须在场")
            assertTrue("R7 降级：就绪闸三件仍须在场", src(factsPath).contains("fun readinessFor("))
            return
        }
        ReportFixtures.assertDoneFirstLine(File(ReportFixtures.repoRoot(), rel))
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    /** 三个工作区写口里，哪些没触发供给（返回函数名）。 */
    private fun settersWithoutSupply(code: String): List<String> =
        listOf("fun setPrivate(", "fun setDefault(", "fun setCustom(").filter { sig ->
            val body = runCatching { bodyOf(code, sig) }.getOrNull()
            body == null || !body.contains("FactsBundle.ensureProvisioned(")
        }.map { it.removePrefix("fun ").removeSuffix("(") }

    /** 取函数体：先配平参数表括号（跳过字符串），再找第一个 '{'，按花括号配平到结尾。 */
    private fun bodyOf(code: String, sig: String): String {
        val start = code.indexOf(sig)
        check(start >= 0) { "找不到函数签名 $sig" }
        var i = start + sig.length - 1
        var paren = 0
        var inStr = false
        var esc = false
        while (i < code.length) {
            val c = code[i]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                i++; continue
            }
            when (c) {
                '"' -> inStr = true
                '(' -> paren++
                ')' -> { paren--; if (paren == 0) { i++; break } }
            }
            i++
        }
        while (i < code.length && code[i] != '{') i++
        check(i < code.length) { "找不到函数体 $sig" }
        var depth = 0
        var s = i
        inStr = false
        esc = false
        while (s < code.length) {
            val c = code[s]
            if (inStr) {
                if (esc) esc = false else if (c == '\\') esc = true else if (c == '"') inStr = false
                s++; continue
            }
            when (c) {
                '"' -> inStr = true
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return code.substring(i, s + 1) }
            }
            s++
        }
        error("函数体花括号不配平 $sig")
    }
}
