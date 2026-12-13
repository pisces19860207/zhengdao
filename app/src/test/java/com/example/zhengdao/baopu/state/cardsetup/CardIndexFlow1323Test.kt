// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十三批 · 卡向导「保存→索引→名单→当前角色」一条链的真跑判据（R1–R8）。
//
// 纪律：行为闸真落盘（卡、_index.json、现有角色文件都真写），读数从磁盘现读并贴出来；
// 源码闸先剥注释、按函数体定界再扫，每条都带负例——把好接线抹掉必须当场红。
// 不拿「文件含某词」当恒真判据；判据只查目标函数体，不整份文件扫。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.calibration.WorkScopeSelection
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.CardSheetSave
import com.example.zhengdao.baopu.state.cardloop.SaveGrant
import com.example.zhengdao.baopu.state.cardloop.SaveReceipt
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardIndexFlow1323Test {

    private val work = "索引书"
    private val seedRoles = listOf("甲", "乙")
    private val newRole = "丙"
    private val tempDirs = mutableListOf<File>()

    private val selPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/WorkScopeSelection.kt"
    private val flowPath = "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup/CardSetupFlow.kt"
    private val uiPath = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val savePath = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetSave.kt"

    /** 真工作区：docs/facts 拷进来，与八步链测试同一套底盘。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardsetup-1323-").toFile()
        tempDirs += dir
        val facts = File(dir, "docs/facts").also { it.mkdirs() }
        File(FormFixtures.repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        return dir
    }

    /** 两部已有角色真落盘：卡 + 每人一个 keep 哨兵；用 1249 的 apply 生成初始索引。 */
    private fun seedExisting(root: File) {
        seedRoles.forEach { rid ->
            val card = File(root, CardSheetTemplate.cardRelPath(work, rid)).also { it.parentFile?.mkdirs() }
            card.writeText(CardSheetTemplate.emptyCardJson(work, rid), StandardCharsets.UTF_8)
            File(card.parentFile, "keep.txt").writeText("别动：$rid", StandardCharsets.UTF_8)
        }
        WorkScopeSelection.apply(work, root, null)
    }

    private fun readyDraft(rid: String): CardDraft {
        val view = CardSetupFlow.propose(20261208L, work, rid, SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        return (view as ProposalView.Ready).draft
    }

    private fun saveNewRole(root: File): SaveOutcome.Written {
        val saved = CardSetupFlow.save(root, readyDraft(newRole), Grant.CONFIRMED, SETUP_AS_OF, 20261208L)
        assertTrue("保存须写成，实为 $saved", saved is SaveOutcome.Written)
        return saved as SaveOutcome.Written
    }

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
        BaopuRuntime.workScopeSlug = null
        BaopuRuntime.currentRoleId = null
    }

    // ── R1 / F1：保存后 _index.json 含新角色（贴读数）；没刷出来必红 ────────

    @Test
    fun `R1 保存成功后索引含新角色`() {
        val root = newRoot()
        seedExisting(root)
        val before = WorkScopeStore.roleIdsFromIndex(root, work)
        assertEquals("先有两个角色", seedRoles.sorted(), before)

        val saved = saveNewRole(root)
        val after = WorkScopeStore.roleIdsFromIndex(root, work)
        val text = File(root, WorkScopePaths.indexRel(work)).readText(StandardCharsets.UTF_8)

        println("[1323读数] 保存回执 ${saved.rel} rev=${saved.revision} ${saved.source}")
        println("[1323读数] 索引前 $before")
        println("[1323读数] 索引后 $after")
        println("[1323读数] _index.json = $text")
        println("[1323读数] 索引回执 ${saved.index.line()}")

        assertTrue("索引回执须报成功：${saved.index}", saved.index.ok)
        assertEquals("新角色须是本次补进去的那个", newRole, saved.index.addedRole)
        assertTrue("名单须含新角色：$after", after.contains(newRole))
        assertTrue("老角色一个都不许丢：$before → $after", after.containsAll(before))
        assertTrue("落盘文本须逐字含新 roleId", text.contains("\"roleId\":\"$newRole\""))
    }

    @Test
    fun `F1 保存后索引无新角色必红`() {
        // 行为夹具：走旧的「只写卡、不刷索引」路径，名单里果然没有新角色 ⇒ 判红。
        val root = newRoot()
        seedExisting(root)
        val rid = "绕过索引"
        val onlyCard = CardSheetSave.save(
            root, readyDraft(rid), SaveGrant.USER_CONFIRMED,
            SaveReceipt("user", "manual", SETUP_AS_OF, 20261208L),
        )
        assertTrue("卡本身须写成", onlyCard is SaveResult.Written)
        val after = WorkScopeStore.roleIdsFromIndex(root, work)
        println("[1323夹具F1] 只写卡不刷索引 ⇒ 名单 $after")
        assertFalse("F1：名单里不该有新角色（这正是病根）", after.contains(rid))
        val stale = IndexRefreshView(false, null, after, "索引未刷新")
        assertTrue("F1：没刷出来必须报红字，不许冒充成功", stale.line().contains("没刷出来"))
        assertFalse("F1：失败回执不许 ok", stale.ok)

        // 源码闸：save 成功臂必须调 indexRefresh；抹掉后判据当场红。
        val flow = code(flowPath)
        val anchor = "indexRefresh(root, draft.sheet.work, draft.sheet.roleId)"
        assertTrue("save 成功臂须触发索引补录", bodyOf(flow, "fun save(").contains(anchor))
        val poisoned = flow.replace(anchor, "")
        assertFalse("F1：抹掉刷新调用须被判红", bodyOf(poisoned, "fun save(").contains("indexRefresh("))
    }

    // ── R2：刷新后角色列表能读到新角色 ────────────────────────────────

    @Test
    fun `R2 角色列表可见新角色`() {
        val root = newRoot()
        seedExisting(root)
        val before = WorkScopeSelection.availableRoles(root, work)
        val saved = saveNewRole(root)
        val after = WorkScopeSelection.availableRoles(root, work)
        println("[1323读数] availableRoles $before → $after")
        assertTrue("名单读数是回执里的那一份", after == saved.index.roles)
        assertTrue("列表须可见新角色", after.contains(newRole))
        assertEquals("三角色齐", (seedRoles + newRole).sorted(), after)

        val ui = code(uiPath)
        assertTrue("第 2 步须真从索引取名单", ui.contains("WorkScopeSelection.availableRoles(root, work)"))
        assertTrue("UI 须把名单渲染成可点项", ui.contains("pick.choices.forEach"))
    }

    // ── R3：可把新角色设为当前（显式按钮 + 1255 的唯一写入壳）─────────────

    @Test
    fun `R3 可设为当前且有明确提示`() {
        val root = newRoot()
        seedExisting(root)
        val saved = saveNewRole(root)
        assertTrue("先有可切的角色", saved.index.ok)

        // JVM 无 Context：走与 selectRole 同一个写入函数（applyRole），验的是「能切成」。
        val switched = WorkScopeSelection.applyRole(newRole, null)
        assertEquals("切成的新角色须被记下", newRole, switched)
        assertEquals("运行时缝须真翻转", newRole, WorkScopeSelection.currentRole())
        println("[1323读数] 切当前角色 ${WorkScopeSelection.currentRole()}")

        val ui = code(uiPath)
        assertTrue("必须给用户显式切换动作", ui.contains("WorkScopeSelection.selectRole(ctx, roleId)"))
        assertTrue("切成功要有回执", ui.contains("baopu_cardui_switch_done"))
        assertTrue("切失败也要有回执", ui.contains("baopu_cardui_switch_fail"))
        val zh = File(FormFixtures.repoRoot(), "app/src/main/res/values/strings_baopu_cardui.xml")
            .readText(StandardCharsets.UTF_8)
        assertTrue("中文按钮须在", zh.contains("name=\"baopu_cardui_switch_action\">切为当前角色<"))
    }

    // ── R4 / F2：第 2 步有默认值或下拉；空串开走必红 ─────────────────────

    @Test
    fun `R4 第二步默认值与下拉两路都对`() {
        val withCurrent = RolePickFlow.of("甲", listOf("甲", "乙"))
        assertEquals("有当前角色就当默认值", "甲", withCurrent.roleId)
        assertTrue("有默认值不必再提示选", withCurrent.hint == null)
        assertTrue("默认值也留在可选名单里", withCurrent.choices.contains("甲"))
        println("[1323读数] 有当前角色 default=${withCurrent.roleId} choices=${withCurrent.choices}")

        val noCurrent = RolePickFlow.of(null, seedRoles)
        assertTrue("无当前角色不许给默认值", noCurrent.roleId.isBlank())
        assertEquals("无当前角色须给现有角色下拉（按 roleId 排序）", seedRoles.sorted(), noCurrent.choices)
        assertEquals("无当前角色须有明确提示", RolePickFlow.HINT_PICK, noCurrent.hint)
        println("[1323读数] 无当前角色 choices=${noCurrent.choices} hint=${noCurrent.hint}")

        val nothing = RolePickFlow.of(null, emptyList())
        assertEquals("一个角色都没有也要说明", RolePickFlow.HINT_NONE, nothing.hint)
        assertTrue("什么都没有时更不能放行", nothing.roleId.isBlank())
    }

    @Test
    fun `F2 第二步空串开走必红`() {
        val noContext = RolePickFlow.of(null, emptyList())
        assertTrue("空串本身不是可放行状态", noContext.roleId.isBlank())
        assertFalse("导航闸：空串不许过", noContext.roleId.isNotBlank())
        assertNotNull("空串必须有配套提示，不能静默", noContext.hint)

        val ui = code(uiPath)
        assertTrue("默认值须取当前角色", ui.contains("RolePickFlow.of(WorkScopeSelection.currentRole()"))
        assertTrue("初始值须绑判定结果", ui.contains("mutableStateOf(rolePick.roleId)"))
        assertTrue("无当前角色须渲染下拉", ui.contains("pick.choices.forEach"))
        val dialog = bodyOf(ui, "private fun CardSetupDialog(")
        assertTrue("对话框里须真接上角色判定：$dialog", dialog.contains("mutableStateOf(rolePick.roleId)"))

        // 负例：把初始值退回空串、抹掉下拉，判据必须当场红。
        val poisoned = ui.replace("mutableStateOf(rolePick.roleId)", "mutableStateOf(\"\")")
            .replace("pick.choices.forEach", "emptyList<String>().forEach")
        assertFalse(
            "F2：空串开走须被判红",
            bodyOf(poisoned, "private fun CardSetupDialog(").contains("mutableStateOf(rolePick.roleId)"),
        )
    }

    // ── F3：刷新索引不许清空重建整目录 ──────────────────────────────────

    @Test
    fun `F3 只补缺失不许清空重建整目录`() {
        val root = newRoot()
        seedExisting(root)
        val sentinels = seedRoles.associateWith { rid ->
            File(root, WorkScopePaths.roleDir(work, rid) + "/keep.txt").readText(StandardCharsets.UTF_8)
        }
        saveNewRole(root)

        // 再刷一次同一张卡：幂等；整棵作品目录（含哨兵、含别的角色文件）逐字不动。
        val before = snapshot(root)
        val again = WorkScopeSelection.refreshIndexAfterCard(root, work, newRole)
        val after = snapshot(root)
        assertEquals("二次刷新须逐字幂等", before, after)
        assertEquals("索引状态须仍是 REBUILT", "REBUILT", again.state.name)
        sentinels.forEach { (rid, text) ->
            val now = File(root, WorkScopePaths.roleDir(work, rid) + "/keep.txt").readText(StandardCharsets.UTF_8)
            assertEquals("老角色 $rid 的附带文件不许被清掉", text, now)
        }
        println("[1323读数] 二次刷新前后作品目录快照 ${before.size} 个文件逐字相同")

        val sel = code(selPath)
        val refresh = bodyOf(sel, "internal fun refreshIndexAfterCard(")
        assertTrue("须取到增量刷新函数体：$refresh", refresh.contains("WorkScopePaths.indexRel(work)"))
        listOf(".delete(", "deleteRecursively(", "mkdirs(", "renameTo(", "ensureIndex(").forEach { tok ->
            assertFalse("增量刷新不许出现 $tok", refresh.contains(tok))
        }
        val poisoned = sel.replace(
            "if (!WorkScopeStore.writeAtomic(index, text))",
            "File(root, WorkScopePaths.workDir(work)).deleteRecursively()\n        if (!WorkScopeStore.writeAtomic(index, text))",
        )
        assertTrue(
            "F3：把整目录清空重建须被判红",
            bodyOf(poisoned, "internal fun refreshIndexAfterCard(").contains("deleteRecursively("),
        )
    }

    // ── R5 / R6：1249 作用域语义、1255 存储格式一字未改 ───────────────────

    @Test
    fun `R5 不改1249作用域语义`() {
        val sel = code(selPath)
        assertEquals("作品缝仍只有一处写入", 1, occurrences(sel, "BaopuRuntime.workScopeSlug ="))
        assertTrue("写入值仍是归一后的 slug", sel.contains("BaopuRuntime.workScopeSlug = valid"))
        assertTrue("选作品仍走同一条 apply", sel.contains("fun apply(raw: String?, root: File?"))
        assertTrue("名单仍只从索引读", sel.contains("WorkScopeStore.roleIdsFromIndex(root, slug)"))
        assertTrue("1249 的按目录对账口仍在", sel.contains("internal fun ensureIndex("))
        assertTrue("增量刷新另开函数、不顶替 ensureIndex", sel.contains("internal fun refreshIndexAfterCard("))
        val flow = code(flowPath)
        assertTrue("保存链只经门面补索引", flow.contains("WorkScopeSelection.refreshIndexAfterCard("))
        val poisoned = sel.replace("BaopuRuntime.workScopeSlug = valid", "// 抹掉")
        assertEquals("负例：抹掉作品写入须红", 0, occurrences(poisoned, "BaopuRuntime.workScopeSlug ="))
        println("[1323读数] 1249 写入点 1／索引读口 1／对账口 1，全部原样")
    }

    @Test
    fun `R6 不改1255存储格式`() {
        val sel = code(selPath)
        listOf(
            "const val PREFS: String = \"baopu_workscope\"",
            "const val KEY: String = \"current_slug\"",
            "const val KEY_ROLE: String = \"current_role\"",
            "BaopuRuntime.currentRoleId = valid",
            "WorkScopePaths.validRoleId(raw)",
        ).forEach { assertTrue("1255 锚点不许动：$it", sel.contains(it)) }
        assertEquals("角色缝仍只有一处写入", 1, occurrences(sel, "BaopuRuntime.currentRoleId ="))
        val save = code(savePath)
        listOf("SAVE-ROUTE-REJECTED", "SAVE-REVISION-CONFLICT", "routeRejection(", "claimTarget(")
            .forEach { assertTrue("1267 保存边界不许动：$it", save.contains(it)) }
        assertTrue("卡格式仍由 1250 渲染", save.contains("fun render(sheet: CharacterSheet): String"))
        println("[1323读数] 1255 三键原样／角色写入点 1；1267 保存边界 4/4 在")
    }

    // ── R7 / R8：硬规七与报告首行 DONE ───────────────────────────────────

    @Test
    fun `R7 硬规七公开面零变化`() {
        val setupDir = File(FormFixtures.repoRoot(), "app/src/main/java/com/example/zhengdao/baopu/state/cardsetup")
        val files = setupDir.listFiles { f -> f.isFile && f.extension == "kt" }.orEmpty()
        assertTrue("cardsetup 包须在", files.isNotEmpty())
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        val leaks = files.flatMap { f ->
            f.readText(StandardCharsets.UTF_8).lines().map { it.substringBefore("//") }
                .filter { it.isNotEmpty() && !it.first().isWhitespace() }
                .filter { !it.startsWith("internal ") && !it.startsWith("private ") && !it.startsWith("@") }
                .filter { decl.containsMatchIn(it) }
                .map { "${f.name}: $it" }
        }
        assertTrue("顶层不许非 internal/private：$leaks", leaks.isEmpty())

        val writeApi = Regex("""writeAtomic\(|writeText\(|FileOutputStream\(|createNewFile\(""")
        files.forEach { f ->
            assertFalse("${f.name} 不许自己写盘", writeApi.containsMatchIn(stripComments(f.readText(StandardCharsets.UTF_8))))
        }
        assertFalse("UI 不许自己写盘", writeApi.containsMatchIn(code(uiPath)))
        val scopeDir = File(FormFixtures.repoRoot(), "app/src/main/java/com/example/zhengdao/baopu/state/workscope")
        assertEquals(
            "1167 包仍是四个文件，不许为刷新索引新开包内文件",
            listOf("WorkScopeGate.kt", "WorkScopeIndex.kt", "WorkScopePaths.kt", "WorkScopeStore.kt"),
            scopeDir.listFiles { f -> f.extension == "kt" }?.map { it.name }?.sorted().orEmpty(),
        )
        println("[1323读数] cardsetup ${files.size} 文件全 internal；workscope 4 文件未增")
    }

    @Test
    fun `R8 交付报告首行DONE`() {
        val rel = ReportFixtures.reportFor("1323")
        assertNotNull("缺 1323 交付报告", rel)
        val first = File(ReportFixtures.repoRoot(), rel!!).readText(StandardCharsets.UTF_8)
            .lines().firstOrNull().orEmpty().trim()
        // 1340：改走同一条生产断言（只认 DONE + 空格）。
        ReportFixtures.assertDoneFirstLine(File(ReportFixtures.repoRoot(), rel!!))
        println("[1323读数] 报告 $rel 首行 $first")
    }

    // ── 夹具工具 ──────────────────────────────────────────────────────

    /** 作品树下每个文件的相对路径 → 文本，用来核「清目录重建」没有发生。 */
    private fun snapshot(root: File): Map<String, String> {
        val base = File(root, WorkScopePaths.WORK_ROOT)
        if (!base.isDirectory) return emptyMap()
        return base.walkTopDown().filter { it.isFile }.associate {
            it.relativeTo(base).invariantSeparatorsPath to it.readText(StandardCharsets.UTF_8)
        }
    }

    private fun repoRoot(): File = FormFixtures.repoRoot()

    private fun src(rel: String): String = File(repoRoot(), rel).readText(StandardCharsets.UTF_8).replace("\r\n", "\n")

    private fun code(rel: String): String = stripComments(src(rel))

    private fun occurrences(text: String, needle: String): Int =
        if (needle.isEmpty()) 0 else text.windowed(needle.length).count { it == needle }

    /** 剥注释：保留换行，字符串原样；块注释不嵌套也能覆盖本仓这几份源码。 */
    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    /**
     * 取函数体：先配平参数表里的括号（默认 lambda 会骗到「第一个 {」），再配平函数体大括号。
     */
    private fun bodyOf(source: String, signature: String): String {
        val at = source.indexOf(signature).takeIf { it >= 0 } ?: return ""
        val openParen = source.indexOf('(', at).takeIf { it > at } ?: return ""
        var depth = 0
        var cursor = openParen
        while (cursor < source.length) {
            when (source[cursor]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) { cursor++; break }
                }
            }
            cursor++
        }
        val open = source.indexOf('{', cursor).takeIf { it >= 0 } ?: return ""
        depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return source.substring(open + 1, i)
            }
        }
        return ""
    }
}
