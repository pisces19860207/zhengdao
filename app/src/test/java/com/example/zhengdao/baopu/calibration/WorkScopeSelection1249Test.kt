// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百四十九批 · 当前作品写入点判据（R1–R5）＋ 夹具（F1／F2）＋ 重启保持。
//
// 纪律：源码闸一律先剥注释再扫（注释里写「写入点」不算写入点），每条都配坏例子；
// 行为闸一律用真文件现读（卡、身体、需要读数都真落盘），不拿内存假件顶。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.need.NeedCardSource
import com.example.zhengdao.baopu.state.need.NeedInject
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WorkScopeSelection1249Test {

    private val selPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/WorkScopeSelection.kt"
    private val asmPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val uiPath = "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuWorkScopeSection.kt"
    private val pagePath = "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuSettingsScreen.kt"
    private val pathsPath = "app/src/main/java/com/example/zhengdao/baopu/state/workscope/WorkScopePaths.kt"
    private val scopeDir = "app/src/main/java/com/example/zhengdao/baopu/state/workscope"

    private lateinit var ws: File
    private lateinit var ledger: File

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.workScopeSlug = null
        BaopuRuntime.currentRoleId = null
        ws = File(System.getProperty("java.io.tmpdir"), "zd1249-" + UUID.randomUUID().toString().replace("-", ""))
        val facts = File(ws, "docs/facts").also { it.mkdirs() }
        File(FormFixtures.repoRoot(), "docs/facts").listFiles()?.filter { it.extension == "json" }?.forEach { src ->
            src.copyTo(File(facts, src.name), overwrite = true)
        }
        ledger = File(ws, "ledger.jsonl")
        // 与生产 install 同一条路：作品/角色两根缝都读运行时变量，不由测试另给固定值。
        CalibrationAssembly.wire(
            { ws },
            { ledger },
            { BaopuRuntime.workScopeSlug },
            { BaopuRuntime.currentRoleId },
        )
    }

    @After
    fun tearDown() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.workScopeSlug = null
        BaopuRuntime.currentRoleId = null
        ws.deleteRecursively()
    }

    // ── R1 / F1：生产端唯一写入点 ─────────────────────────────────────────

    @Test
    fun `R1_F1_生产端有且只有一处写入`() {
        val sites = writeSites(mainSources())
        assertEquals("生产端必须恰好一处写 workScopeSlug：$sites", 1, sites.size)
        assertTrue("写入点须在 WorkScopeSelection.kt：$sites", sites[0].first.endsWith("WorkScopeSelection.kt"))
        assertTrue("写入的必须是运行时缝：${sites[0].second}", sites[0].second.contains("BaopuRuntime.workScopeSlug"))
        assertTrue(
            "声明行（internal var workScopeSlug: String? = null）不算写入",
            writeSites(mapOf("D.kt" to "internal var workScopeSlug: String? = null")).isEmpty(),
        )
        assertTrue(
            "注释里提到不算写入",
            writeSites(mapOf("C.kt" to "// 全仓 workScopeSlug = 零写入点\nval a = 1")).isEmpty(),
        )
        // F1：把那一行赋值抹掉，判据必须当场红（否则本闸恒真）。
        val poisoned = mainSources().mapValues { (name, text) ->
            if (name.endsWith("WorkScopeSelection.kt")) text.replace("BaopuRuntime.workScopeSlug = valid", "// 抹掉")
            else text
        }
        assertTrue("F1：无写入点必须判红", writeSites(poisoned).isEmpty())
    }

    // ── R2 / F2：两作品各读各的卡（真文件、真选择、真读数）────────────────

    @Test
    fun `R2_F2_两作品各读各的卡`() {
        writeCard("书丙", "hero", 176.0)
        writeNeed("书丙", "hero", 2)
        writeCard("书丁", "hero", 181.0)
        writeNeed("书丁", "hero", 3)

        WorkScopeSelection.apply(null, ws, null)
        val none = readings()
        println("[1249读数·未选作品] ${none.feedLine}")
        assertTrue("未选作品时不许冒出卡来源：${none.feedLine}", !none.feedLine.contains("来源=card"))

        WorkScopeSelection.pick("书丙")
        val a = readings()
        println("[1249读数·书丙] 来源行=${a.feedLine}｜需要=${a.needLine}｜卡身高=${a.cardHeight}｜入册=${a.roles}")

        WorkScopeSelection.pick("书丁")
        val b = readings()
        println("[1249读数·书丁] 来源行=${b.feedLine}｜需要=${b.needLine}｜卡身高=${b.cardHeight}｜入册=${b.roles}")

        assertEquals("书丙入册 hero", listOf("hero"), a.roles)
        assertEquals("书丁入册 hero", listOf("hero"), b.roles)
        assertTrue("书丙读的是自己的卡：${a.feedLine}", a.feedLine.contains("来源=card") && a.feedLine.contains("书丙"))
        assertTrue("书丁读的是自己的卡：${b.feedLine}", b.feedLine.contains("来源=card") && b.feedLine.contains("书丁"))
        assertFalse("书丁不许读到书丙的卡：${b.feedLine}", b.feedLine.contains("书丙"))
        assertEquals("书丙的卡身高", 176.0, a.cardHeight, 0.0001)
        assertEquals("书丁的卡身高", 181.0, b.cardHeight, 0.0001)
        // 只核「饿档=」那一段：「歇回=很饿→饿」里也有「很饿」，整行扫会把歇回档当成饿档（假红）。
        assertTrue("书丙的饿档取自己的：${a.needLine}", a.needLine.contains("饿档=很饿"))
        assertTrue("书丁的饿档取自己的：${b.needLine}", b.needLine.contains("饿档=极饿"))
        assertTrue("书丁的饿档不许串成书丙：${b.needLine}", !b.needLine.contains("饿档=很饿"))

        // F2：把作用域缝固定成书丙（模拟「选择被忽略」的坏接线），选书丁必须读串 ⇒ 判据咬住。
        // 角色缝仍读运行时值（1255 的 pick 已显式选中 hero），只让作品选择失效。
        CalibrationAssembly.wire({ ws }, { ledger }, { "书丙" }, { BaopuRuntime.currentRoleId })
        WorkScopeSelection.apply("书丁", ws, null)
        val crossed = readings()
        assertTrue("F2：坏接线必须真的读串：${crossed.feedLine}", crossed.feedLine.contains("书丙"))
        assertTrue("F2：串书必须被判红", crossRead(selected = "书丁", feedLine = crossed.feedLine))
        assertFalse("正例：好接线不判红", crossRead(selected = "书丁", feedLine = b.feedLine))
    }

    @Test
    fun `R2_两作品各读各的身体`() {
        writeBody("书甲", "hero", 176.0)
        writeBody("书乙", "hero", 181.0)

        WorkScopeSelection.pick("书甲")
        val a = readings()
        WorkScopeSelection.pick("书乙")
        val b = readings()
        println("[1249读数·书甲] ${a.feedLine}｜不变量=${a.invariant}")
        println("[1249读数·书乙] ${b.feedLine}｜不变量=${b.invariant}")

        assertTrue("书甲的不变量行须是 176：${a.invariant}", a.invariant.contains("176cm"))
        assertTrue("书乙的不变量行须是 181：${b.invariant}", b.invariant.contains("181cm"))
        assertFalse("书乙不许读到书甲的数：${b.invariant}", b.invariant.contains("176cm"))
        assertTrue("书甲落点须在书甲域内：${a.feedLine}", a.feedLine.contains("书甲"))
        assertTrue("书乙落点须在书乙域内：${b.feedLine}", b.feedLine.contains("书乙"))
    }

    // ── R3：无作品 ⇒ legacy，且读数里标 source=legacy ─────────────────────

    @Test
    fun `R3_无作品走legacy并标source`() {
        writeLegacyBody(176.0)
        WorkScopeSelection.apply(null, ws, null)
        val legacy = readings()
        println("[1249读数·未归作品] ${legacy.feedLine}｜不变量=${legacy.invariant}")
        assertTrue("无作品必须走 legacy：${legacy.feedLine}", legacy.feedLine.contains("来源=legacy"))
        assertTrue("旧路径的数仍出 [身体] 行：${legacy.invariant}", legacy.invariant.contains("176cm"))

        // 负例：旧文件删掉 ⇒ 只能报 none，不许继续假装 legacy。
        File(ws, "抱朴记忆/校准/身体.json").delete()
        CalibrationAssembly.rebuild()
        val gone = readings()
        assertTrue("缺文件必须降级成 none：${gone.feedLine}", gone.feedLine.contains("来源=none"))
        assertFalse("缺文件不许再标 legacy：${gone.feedLine}", gone.feedLine.contains("来源=legacy"))
    }

    // ── R4：1167 目录结构零改 ────────────────────────────────────────────

    @Test
    fun `R4_1167目录结构与路径常量零改`() {
        val p = code(pathsPath)
        listOf(
            "const val WORK_ROOT = \"抱朴记忆/作品\"",
            "const val ROLE_DIR = \"角色\"",
            "const val SPEC_NAME = \"外观描述.json\"",
            "const val BODY_NAME = \"身体.json\"",
            "const val INDEX_NAME = \"_index.json\"",
            "LEGACY_SPEC = \"抱朴记忆/校准/外观描述.json\"",
        ).forEach { assertTrue("1167 路径常量必须原样：$it", p.contains(it)) }

        val names = SrcRoots.find("$scopeDir/WorkScopePaths.kt").parentFile?.listFiles()
            ?.filter { it.extension == "kt" }?.map { it.name }?.sorted().orEmpty()
        assertEquals(
            "1167 包仍是那四个文件（不多不少）",
            listOf("WorkScopeGate.kt", "WorkScopeIndex.kt", "WorkScopePaths.kt", "WorkScopeStore.kt"),
            names,
        )
        assertEquals("负例：多一个文件必须被数到", 5, (names + "X.kt").size)

        val sel = code(selPath)
        assertTrue("新文件必须复用 1167 的作品根", sel.contains("WorkScopePaths.WORK_ROOT"))
        assertFalse("不许自己重写作品根字面量", sel.contains("\"抱朴记忆/作品\""))
    }

    // ── R5：硬规七（新增声明全 internal，公开面零变化）──────────────────

    @Test
    fun `R5_新增声明全internal`() {
        listOf(selPath, uiPath).forEach { rel ->
            val c = code(rel)
            listOf("public ", "public\t").forEach { tok ->
                assertFalse("$rel 不得有公开声明 $tok", c.contains(tok))
            }
        }
        assertTrue("选择壳须是 internal object", code(selPath).contains("internal object WorkScopeSelection"))
        assertTrue("设置页一节须是 internal fun", code(uiPath).contains("internal fun BaopuWorkScopeSection("))
        assertTrue("负例：public 必须被这条判据咬住", "public object X".contains("public "))
    }

    // ── ④ 重启后保持 ─────────────────────────────────────────────────────

    @Test
    fun `R6_重启后保持且可清空`() {
        var stored: String? = "未写"
        WorkScopeSelection.apply("书丙", ws) { stored = it }
        assertEquals("选择须落盘", "书丙", stored)

        // 模拟进程重启：运行时缝清空，再从持久值恢复。
        BaopuRuntime.workScopeSlug = null
        assertEquals("重启后须恢复", "书丙", WorkScopeSelection.apply(stored, null, null))
        assertEquals("运行时缝须回到书丙", "书丙", WorkScopeSelection.current())

        // 清空也要落盘（否则重启又冒出来）。
        WorkScopeSelection.apply(null, ws) { stored = it }
        assertNull("清空须落盘为 null", stored)
        assertNull("运行时缝须清空", BaopuRuntime.workScopeSlug)

        // 坏值不折成怪名字，直接当未归作品。
        assertEquals("非法 slug 须归一成 null", null, WorkScopeSelection.apply("../etc", ws) { stored = it })
        assertNull("非法值不落盘", stored)
    }

    @Test
    fun `R7_install恢复且设置页真调用`() {
        val asm = code(asmPath)
        assertTrue("install 必须恢复持久化的作品", installBody(asm).contains("WorkScopeSelection.restore("))
        assertTrue("作用域缝仍读运行时变量", asm.contains("BaopuRuntime.workScopeSlug"))
        assertTrue("设置页须真有这一节", code(pagePath).contains("BaopuWorkScopeSection()"))
        assertTrue("这一节须真调选择壳", code(uiPath).contains("WorkScopeSelection.select("))
        // 负例：删掉恢复调用，判据必须红。
        assertFalse("负例：删掉恢复必须被咬住",
            installBody(asm.replace("WorkScopeSelection.restore(app)", "")).contains("WorkScopeSelection.restore("))
    }

    // ── 夹具与工具 ──────────────────────────────────────────────────────

    /**
     * 只给测试用的选择入口：生产签名要 Context，JVM 里用同一个 `apply`（生产 select 也走它）。
     * 1255：need 取数改为显式 roleId 后，这里同步选一个角色——本单仍只验「作品各读各的」，
     * 不借 1230 的单角色兜底（那条兜底已按 R1 删除）。
     */
    private fun WorkScopeSelection.pick(selectSlug: String?) {
        apply(selectSlug, ws, null)
        applyRole("hero", null)
    }

    private data class Readings(
        val feedLine: String,
        val invariant: String,
        val needLine: String,
        val cardHeight: Double,
        val roles: List<String>,
    )

    private fun readings(): Readings {
        val slug = WorkScopeSelection.current()
        val rid = slug?.let { WorkScopeStore.roleIdsFromIndex(ws, it).firstOrNull() }
        val feed = CalibrationBodySource.feed(ws, slug, rid)
        val need = CalibrationPhysiology.needProvider?.invoke()
        return Readings(
            feedLine = CalibrationAssembly.bodyFeedLine(),
            invariant = CalibrationAssembly.lines().invariant,
            needLine = need?.let { NeedInject.receipt(it) }.orEmpty(),
            cardHeight = feed.setting?.spec?.heightCm ?: -1.0,
            roles = slug?.let { WorkScopeStore.roleIdsFromIndex(ws, it) } ?: emptyList(),
        )
    }

    /** 「选择的」与「读到的」不是同一个作品 ⇒ 判红。 */
    private fun crossRead(selected: String, feedLine: String): Boolean = !feedLine.contains(selected)

    private fun writeBody(slug: String, roleId: String, height: Double) {
        val dir = File(File(ws, WorkScopePaths.workDir(slug)), WorkScopePaths.ROLE_DIR + "/" + roleId).also { it.mkdirs() }
        File(dir, WorkScopePaths.BODY_NAME).writeText(body(height), Charsets.UTF_8)
    }

    private fun writeLegacyBody(height: Double) {
        val dir = File(ws, "抱朴记忆/校准").also { it.mkdirs() }
        File(dir, "身体.json").writeText(body(height), Charsets.UTF_8)
    }

    private fun writeCard(slug: String, roleId: String, height: Double) {
        val rel = CardSheetTemplate.cardRelPath(slug, roleId)
        val file = File(ws, rel).also { it.parentFile.mkdirs() }
        val json = CardSheetTemplate.emptyCardJson(slug, roleId).replace(
            "\"body\": {\"state\": \"absent\"}",
            "\"body\": {\"state\": \"set\", \"heightCm\": $height, \"weightKg\": 70.5, \"bodyFatPct\": 25}",
        )
        file.writeText(json, Charsets.UTF_8)
    }

    private fun writeNeed(slug: String, roleId: String, hunger: Int) {
        val dir = File(ws, WorkScopePaths.roleDir(slug, roleId)).also { it.mkdirs() }
        File(dir, NeedCardSource.READING_NAME).writeText(
            """{"work":"$slug","roleId":"$roleId","hunger":$hunger,"rest":1,"thermal":4,""" +
                """"source":"1249 单测","asOf":"2026-12-08"}""",
            Charsets.UTF_8,
        )
    }

    private fun body(height: Double): String = buildString {
        append("{\"heightCm\":$height,\"weightKg\":70.5,\"bodyFatPct\":25.0,\"muscleGrade\":3,")
        append("\"skin\":{\"zoneColors\":{")
        append(listOf(
            "radix", "shaft", "raphe", "glans", "corona", "sulcus", "frenulum",
            "meatus", "prepuce", "scrotum", "testis", "cord", "mons",
        ).joinToString(",") { "\"$it\":{\"hex\":\"#c89a7a\",\"source\":\"1249 单测\",\"asOf\":\"2026-12-08\"}" })
        append("}},\"source\":\"1249 单测\",\"asOf\":\"2026-12-08\"}")
    }

    private fun mainSources(): Map<String, String> {
        val root = SrcRoots.javaRoots().firstOrNull {
            it.isDirectory && File(it, "com/example/zhengdao/baopu/BaopuRuntime.kt").isFile
        } ?: throw AssertionError("找不到主源码根：${SrcRoots.javaRoots().map { it.absolutePath }}")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .associate { it.name to it.readText(Charsets.UTF_8) }
    }

    /** 剥注释后仍含 `workScopeSlug =` 的行（声明行不算：中间隔着类型）。 */
    private fun writeSites(files: Map<String, String>): List<Pair<String, String>> =
        files.flatMap { (name, text) ->
            stripComments(text).lines()
                .filter { Regex("workScopeSlug\\s*=").containsMatchIn(it) }
                .map { name to it.trim() }
        }.sortedBy { it.first }

    private fun code(rel: String): String = stripComments(SrcRoots.find(rel).readText(Charsets.UTF_8))

    private fun installBody(src: String): String {
        val at = src.indexOf("fun install(").takeIf { it >= 0 } ?: return ""
        val open = src.indexOf('{', at).takeIf { it > at } ?: return ""
        var depth = 0
        for (i in open until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return src.substring(open, i)
            }
        }
        return ""
    }

    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
}
