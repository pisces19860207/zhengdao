// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百五十五批 · 当前 roleId 取数判据（R1–R6）＋ 夹具 F1/F2。
//
// 纪律：源码闸先剥注释、按函数体定界再扫（整份文件里身体态仍合法用 singleOrNull，
// 整行扫＝假红）；行为闸一律真落盘（卡＋需要读数＋_index.json），走生产同一条接线，
// 不拿内存假件顶。每条闸都带坏例子自检，防 contains 恒真。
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CurrentRole1255Test {

    private val asmPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    private val selPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/WorkScopeSelection.kt"
    private val runtimePath = "app/src/main/java/com/example/zhengdao/baopu/BaopuRuntime.kt"
    private val uiPath = "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuWorkScopeSection.kt"
    private val pagePath = "app/src/main/java/com/example/zhengdao/ui/baopu/BaopuSettingsScreen.kt"

    private lateinit var ws: File
    private lateinit var ledger: File

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        BaopuRuntime.workScopeSlug = null
        BaopuRuntime.currentRoleId = null
        ws = File(
            System.getProperty("java.io.tmpdir"),
            "zd1255-" + UUID.randomUUID().toString().replace("-", ""),
        )
        val facts = File(ws, "docs/facts").also { it.mkdirs() }
        File(FormFixtures.repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { src -> src.copyTo(File(facts, src.name), overwrite = true) }
        ledger = File(ws, "ledger.jsonl")
        // 与生产 install 同一条路：作品/角色两根缝都读运行时变量，不由测试另给常量。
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

    // ── R1 / F1：取数路径不再有 singleOrNull 兜底 ─────────────────────────

    @Test
    fun `R1_F1_取数路径不再有singleOrNull兜底`() {
        val asm = code(asmPath)
        val body = bodyOf(asm, "private fun needReading()")
        assertTrue("必须取到 needReading 函数体：$body", body.contains("NeedCardSource.reading"))
        assertFalse("R1：need 取数路径不得有 singleOrNull：$body", body.contains("singleOrNull"))

        // F1：把旧兜底原样塞回去，这条闸必须当场红。
        val poisoned = asm.replace(
            "val rid = roleId()",
            "val rid = WorkScopeStore.roleIdsFromIndex(root, slug).singleOrNull()",
        )
        assertTrue(
            "F1：旧 singleOrNull 兜底必须判红",
            bodyOf(poisoned, "private fun needReading()").contains("singleOrNull"),
        )
        // 判据按函数体定界：build() 里身体态的 singleOrNull 是另一条合法路径，不许整份文件扫成假红。
        assertTrue("判据须按函数体定界，不是整份文件扫", asm.contains("states.values.singleOrNull()"))
    }

    // ── R2 / F1：显式 roleId 有生产来源且唯一 ─────────────────────────────

    @Test
    fun `R2_F1_显式roleId有生产唯一写入`() {
        val sites = roleWriteSites(mainSources())
        assertEquals("生产端必须恰好一处写 currentRoleId：$sites", 1, sites.size)
        assertTrue("写入点须在 WorkScopeSelection.kt：$sites", sites[0].first.endsWith("WorkScopeSelection.kt"))
        assertTrue("写入的必须是运行时缝：${sites[0].second}", sites[0].second.contains("BaopuRuntime.currentRoleId"))
        assertTrue("声明行不算写入", roleWriteSites(mapOf("D.kt" to "internal var currentRoleId: String? = null")).isEmpty())
        assertTrue("注释不算写入", roleWriteSites(mapOf("C.kt" to "// currentRoleId = 零写入\nval a = 1")).isEmpty())
        // F1：抹掉那一行赋值，判据必须当场红。
        val poisoned = mainSources().mapValues { (name, text) ->
            if (name.endsWith("WorkScopeSelection.kt")) {
                text.replace("BaopuRuntime.currentRoleId = valid", "// 抹掉")
            } else {
                text
            }
        }
        assertTrue("F1：无生产写入点必须判红", roleWriteSites(poisoned).isEmpty())
    }

    // ── R3：三角色作品，切到男二读男二的《需要读数.json》────────────────

    @Test
    fun `R3_三角色切换各读各的`() {
        val slug = seedThreeRoles()
        val roles = WorkScopeStore.roleIdsFromIndex(ws, slug)
        assertEquals("索引须恰好三角色：$roles", 3, roles.size)
        assertTrue("三角色须都在册：$roles", roles.containsAll(listOf("男主", "男二", "配角")))

        WorkScopeSelection.applyRole("男主", null)
        val hero = needLine()
        WorkScopeSelection.applyRole("男二", null)
        val second = needLine()
        WorkScopeSelection.applyRole("配角", null)
        val extra = needLine()

        println("[1255读数·男主] $hero")
        println("[1255读数·男二] $second")
        println("[1255读数·配角] $extra")

        assertTrue("男主读自己的：$hero", hero.contains("饿档=饱（"))
        assertTrue("男二读自己的：$second", second.contains("饿档=极饿（"))
        assertTrue("配角读自己的：$extra", extra.contains("饿档=饿（"))
        assertFalse("男二不许读到男主：$second", second.contains("饿档=饱（"))
        assertFalse("配角不许读到男二：$extra", extra.contains("饿档=极饿（"))
        assertFalse("男主不许读到配角：$hero", hero.contains("饿档=饿（"))
    }

    // ── R4 / F2：没选角色就 absent，不猜第一个 ────────────────────────────

    @Test
    fun `R4_F2_无选中角色时absent不猜第一个`() {
        val slug = seedThreeRoles()
        WorkScopeSelection.applyRole(null, null) // 显式没有选中角色
        val none = needLine()
        println("[1255读数·未选角色] $none")
        assertTrue("未选角色须显式 absent：$none", none.contains("absent"))
        assertFalse("正例：未选角色不许出档位", guessedRole())

        // F2 负例：没选却读出档位，判据必须咬住。
        assertTrue("F2 负例：没选却出档位必须判红", guessedRole(null, "[饥·歇回·寒]饿档=极饿（冒虚汗）"))

        // F2 真夹具：把角色缝退回旧的「猜索引第一个」，同一判据必须当场红。
        CalibrationAssembly.wire(
            { ws },
            { ledger },
            { slug },
            { WorkScopeStore.roleIdsFromIndex(ws, slug).firstOrNull() },
        )
        val bad = needLine()
        println("[1255夹具F2·猜第一个] $bad")
        assertTrue("F2：旧兜底确实会读出某角色：$bad", bad.contains("饿档="))
        assertTrue("F2：猜第一个必须判红", guessedRole())

        // 还原正确接线：本用例不改生产，只在这里演示旧写法为什么红。
        CalibrationAssembly.wire(
            { ws },
            { ledger },
            { BaopuRuntime.workScopeSlug },
            { BaopuRuntime.currentRoleId },
        )
    }

    // ── R5：与 1249 共用同一上下文（不另造）──────────────────────────────

    @Test
    fun `R5_与1249共用同一上下文`() {
        val sel = code(selPath)
        val asm = code(asmPath)
        assertTrue("同一份偏好文件", sel.contains("const val PREFS: String = \"baopu_workscope\""))
        assertTrue("作品键原样保留", sel.contains("const val KEY: String = \"current_slug\""))
        assertTrue("角色键写在同一份偏好", sel.contains("const val KEY_ROLE: String = \"current_role\""))

        val restore = bodyOf(sel, "fun restore(context: Context)")
        assertTrue("同一次恢复要放回作品：$restore", restore.contains("apply("))
        assertTrue("同一次恢复要放回角色：$restore", restore.contains("applyRole("))
        val install = bodyOf(asm, "fun install(context: Context)")
        assertTrue("install 仍只调一次 restore", install.contains("WorkScopeSelection.restore(app)"))
        assertTrue("install 把角色缝接到运行时变量", install.contains("{ BaopuRuntime.currentRoleId }"))

        assertTrue("设置页仍挂 1249 那一节", code(pagePath).contains("BaopuWorkScopeSection()"))
        assertTrue("同一节里真调角色写入", code(uiPath).contains("WorkScopeSelection.selectRole("))
        assertTrue("角色名单复用 1249 对账出的索引", sel.contains("WorkScopeStore.roleIdsFromIndex"))

        // 负例：抹掉恢复里的角色那一行，判据必须红。
        val poisoned = sel.replace("applyRole(prefs.getString(KEY_ROLE, null), persist = null)", "")
        assertFalse(
            "负例：抹掉角色恢复必须判红",
            bodyOf(poisoned, "fun restore(context: Context)").contains("applyRole("),
        )
    }

    // ── R6：硬规七（新增声明全 internal，公开面零变化）──────────────────

    @Test
    fun `R6_硬规七新增声明全internal`() {
        listOf(selPath, uiPath).forEach { rel ->
            val c = code(rel)
            listOf("public ", "public\t").forEach { tok ->
                assertFalse("$rel 不得有公开声明 $tok", c.contains(tok))
            }
        }
        val runtime = code(runtimePath)
        assertTrue("运行时新缝须 internal", runtime.contains("internal var currentRoleId: String? = null"))
        assertFalse("不许把角色缝开成 public", runtime.contains("public var currentRoleId"))
        assertTrue("负例自检：public 必须被这条判据咬住", "public object X".contains("public "))
    }

    // ── 夹具与工具 ──────────────────────────────────────────────────────

    /** 三角色作品：每个角色真放卡＋真放《需要读数.json》，走 1249 的 apply 生成索引。 */
    private fun seedThreeRoles(): String {
        val slug = "三角色书"
        listOf("男主" to 0, "男二" to 3, "配角" to 1).forEach { (rid, hunger) ->
            val card = File(ws, CardSheetTemplate.cardRelPath(slug, rid)).also { it.parentFile.mkdirs() }
            card.writeText(CardSheetTemplate.emptyCardJson(slug, rid), Charsets.UTF_8)
            val dir = File(ws, WorkScopePaths.roleDir(slug, rid)).also { it.mkdirs() }
            File(dir, NeedCardSource.READING_NAME).writeText(
                """{"work":"$slug","roleId":"$rid","hunger":$hunger,"rest":1,"thermal":2,""" +
                    """"source":"1255 单测","asOf":"2026-12-10"}""",
                Charsets.UTF_8,
            )
        }
        WorkScopeSelection.apply(slug, ws, null)
        return slug
    }

    private fun needLine(): String {
        val reading = CalibrationPhysiology.needProvider?.invoke()
            ?: return "[needProvider 未装配]"
        return NeedInject.receipt(reading)
    }

    /** 没选角色却读到某个角色档位 ⇒ 红（F2 判据本体）。 */
    private fun guessedRole(): Boolean = guessedRole(BaopuRuntime.currentRoleId, needLine())

    private fun guessedRole(selected: String?, needLine: String): Boolean =
        selected == null && needLine.contains("饿档=")

    private fun mainSources(): Map<String, String> {
        val root = SrcRoots.javaRoots().firstOrNull {
            it.isDirectory && File(it, "com/example/zhengdao/baopu/BaopuRuntime.kt").isFile
        } ?: throw AssertionError("找不到主源码根：${SrcRoots.javaRoots().map { it.absolutePath }}")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .associate { it.name to it.readText(Charsets.UTF_8) }
    }

    /** 剥注释后仍含 `currentRoleId =` 的行；声明行（中间隔着类型）不算。 */
    private fun roleWriteSites(files: Map<String, String>): List<Pair<String, String>> =
        files.flatMap { (name, text) ->
            stripComments(text).lines()
                .filter { Regex("currentRoleId\\s*=").containsMatchIn(it) }
                .map { name to it.trim() }
        }.sortedBy { it.first }

    private fun code(rel: String): String = stripComments(SrcRoots.find(rel).readText(Charsets.UTF_8))

    /**
     * 取函数体：先配平参数表里的括号，再配平函数体的大括号。
     * 直接找签名后第一个 `{` 会被参数默认值里的 lambda 骗到（旧教训），这里两道都配平。
     */
    private fun bodyOf(src: String, signature: String): String {
        val at = src.indexOf(signature).takeIf { it >= 0 } ?: return ""
        val openParen = src.indexOf('(', at).takeIf { it > at } ?: return ""
        var depth = 0
        var cursor = openParen
        while (cursor < src.length) {
            when (src[cursor]) {
                '(' -> depth++
                ')' -> if (--depth == 0) {
                    cursor++
                    break
                }
            }
            cursor++
        }
        val open = src.indexOf('{', cursor).takeIf { it >= 0 } ?: return ""
        depth = 0
        for (i in open until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return src.substring(open + 1, i)
            }
        }
        return ""
    }

    private fun stripComments(text: String): String =
        text.replace(Regex("(?s)/\\*.*?\\*/"), "").replace(Regex("(?m)//.*$"), "")
}
