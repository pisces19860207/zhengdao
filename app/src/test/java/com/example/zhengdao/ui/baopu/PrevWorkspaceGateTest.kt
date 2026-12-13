// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1339（1315·补 · 2026-12-13）：抽屉里「切回 <上一个工作区>」的门禁。
//
// 判据（用户派工单逐字，别改口径）：
//   R1 切 A→B 之后抽屉出现「切回 A」；
//   R3 A 目录被删掉再切 B ⇒ 显示「已不可用」**且不可点**（不给假按钮）；
//   R4 **只记一层**：再切一次就指向最近那个，不是历史栈；
//   R5 不出现「点了没反应」的按钮：能切／已不可用／没有上一个，三种状态都有可见结果。
//
// 扫法照本仓既有源级门禁（1315 的 SessionRowMenuGateTest）：**正例与负例共用同一把尺**——
// 负例喂"看着对、其实没接上"的假源码，尺子不响就是这条断言假绿。
package com.example.zhengdao.ui.baopu

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrevWorkspaceGateTest {

    // ── 定位（Gradle 单测的工作目录是 app/，同时容忍从仓库根跑）────────────────

    private fun dirOf(candidates: List<String>, what: String): File =
        candidates.map(::File).firstOrNull { it.isDirectory }
            ?: throw AssertionError("找不到 $what（工作目录 ${File(".").absolutePath}）")

    private val mainUi by lazy {
        dirOf(
            listOf(
                "src/main/java/com/example/zhengdao/ui/baopu",
                "../app/src/main/java/com/example/zhengdao/ui/baopu",
                "app/src/main/java/com/example/zhengdao/ui/baopu",
            ),
            "ui/baopu（main）",
        )
    }

    private val mainRes by lazy {
        dirOf(
            listOf("src/main/res", "../app/src/main/res", "app/src/main/res"),
            "res（main）",
        )
    }

    /** 读源码并**归一化行尾**：库存 LF、工作树 CRLF（不归一化，Windows 上必假红）。 */
    private fun source(dir: File, rel: String): String {
        val f = File(dir, rel)
        if (!f.isFile) throw AssertionError("找不到 $rel（工作目录 ${File(".").absolutePath}）")
        return f.readText(Charsets.UTF_8).replace("\r\n", "\n")
    }

    private val drawer by lazy { source(mainUi, "BaopuDrawer.kt") }
    private val screen by lazy { source(mainUi, "BaopuScreen.kt") }
    private val newSession by lazy { source(mainUi, "BaopuNewSession.kt") }
    private val tree by lazy { source(mainUi, "BaopuSessionTree.kt") }
    private val workspaceSrc by lazy {
        dirOf(
            listOf(
                "src/main/java/com/example/zhengdao/baopu",
                "../app/src/main/java/com/example/zhengdao/baopu",
                "app/src/main/java/com/example/zhengdao/baopu",
            ),
            "baopu（main）",
        ).let { source(it, "BaopuWorkspace.kt") }
    }
    private val zh by lazy { source(mainRes, "values/strings.xml") }
    private val en by lazy { source(mainRes, "values-en/strings.xml") }

    // ── 尺子（纯函数，负例直接喂串）────────────────────────────────────────────

    /** 去注释（行注释按 `//` 切、块注释整段去）：注释里提到某个 API 不算用了它。 */
    internal fun codeOnly(src: String): String =
        src.replace("\r\n", "\n")
            .split("\n")
            .joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", setOf(RegexOption.DOT_MATCHES_ALL)), "")

    /** 取锚点后的一段窗口（与 1315 门禁同一做法：不写解析器，够用且不脆）。 */
    internal fun window(src: String, anchor: String, len: Int = 700): String {
        val at = src.indexOf(anchor)
        if (at < 0) return ""
        return src.substring(at, minOf(src.length, at + len))
    }

    /** F1 尺子：抽屉真的把「切回 X」那一行挂进树里了（不是只写了组件没人调）。 */
    internal fun backRowWired(drawerSrc: String): Boolean {
        val code = codeOnly(drawerSrc)
        return code.contains("previous?.let { row -> PreviousWorkspaceRow(") &&
            code.contains("PreviousWorkspaceRow(row = row, onBack = onPreviousWorkspace)") &&
            code.contains("previous: PrevWorkspaceRow? = null")
    }

    /** F2 尺子：点「切回」走的是 434 批那个唯一入口（不是"只关抽屉"、也不是自己抄一遍切工作区）。 */
    internal fun backGoesThroughEntry(screenSrc: String): Boolean {
        val body = codeOnly(window(screenSrc, "onPreviousWorkspace = { row ->", 520))
        if (body.isEmpty()) return false
        return body.contains("openInWorkspace(") &&
            body.contains("prevWorkspaceWhere(") &&
            !body.contains("Workspace.setCustom") &&
            !body.contains("controller.newSession()")
    }

    /** F3 尺子：目录没了那一支**不挂 clickable**，并且明写「已不可用」。 */
    internal fun missingRowIsNotClickable(drawerSrc: String): Boolean {
        val body = codeOnly(window(drawerSrc, "private fun PreviousWorkspaceRow(", 4200))
        if (body.isEmpty()) return false
        val guarded = body.contains("if (available) Modifier.clickable { onBack(row) } else Modifier")
        val saysUnavailable = body.contains("R.string.baopu_prev_ws_unavailable")
        // 反例：整行无条件可点（＝"看着能点、点了没用"那颗假按钮）
        val unconditional = body.contains(".clickable { onBack(row) }") && !guarded
        return guarded && saysUnavailable && !unconditional
    }

    /** F4 尺子：只记一层——写入口恰一处、一个键、没有任何"攒历史"的形状。 */
    internal fun remembersOneLayer(entrySrc: String, workspaceSource: String): Boolean {
        val entry = codeOnly(entrySrc)
        val ws = codeOnly(workspaceSource)
        val writes = Regex("rememberPrevious\\(").findAll(entry).count()
        val keyWrites = Regex("putString\\(KEY_PREV_PATH").findAll(ws).count()
        val stackShapes = listOf("putStringSet", "JSONArray", "mutableListOf", "ArrayDeque", "addLast")
        return writes == 1 &&
            keyWrites == 1 &&
            stackShapes.none { ws.contains(it) } &&
            entry.contains("BaopuWorkspace.rememberPrevious(context, before)") &&
            entry.contains("if (after != before) {")
    }

    // ── R1 / R5：纯函数三层状态 ──────────────────────────────────────────────

    private val a = "/storage/emulated/0/Download/男性"
    private val b = "/storage/emulated/0/Download/女性"
    private val defaultWs = "/storage/emulated/0/Download/证道"
    private val privateWs = "/storage/emulated/0/Android/data/com.example.zhengdao/files/workspace"

    private fun row(
        prevPath: String?,
        exists: Boolean,
        currentPath: String = b,
    ) = previousWorkspaceRow(
        prevPath = prevPath,
        exists = exists,
        currentPath = currentPath,
        privatePath = privateWs,
        backTemplate = "切回 %1\$s",
        privateLabel = "App 私有",
    )

    @Test
    fun `R1_切走之后出现切回上一个_写成那个文件夹的名字`() {
        val r = row(a, exists = true)
        assertEquals("R1：抽屉那一行必须点名「上一个」是谁（末级名，不带整条路径）", "切回 男性", r!!.label)
        assertEquals("R1：可切状态", PrevWorkspaceState.AVAILABLE, r.state)
        assertEquals("R1：切回的目标就是上一条路径", a, r.path)
    }

    @Test
    fun `R3_上一个目录没了_状态是已不可用`() {
        val r = row(a, exists = false)
        assertEquals("R3：目录不在 ⇒ MISSING（UI 据此不挂点击）", PrevWorkspaceState.MISSING, r!!.state)
        assertEquals("R3：仍然写清是哪一个（不糊成一句「不可用」）", "切回 男性", r.label)
    }

    @Test
    fun `R5_没有上一个_整行不出现`() {
        assertNull("没记录过 ⇒ 不许出现一颗空按钮", row(null, exists = true))
        assertNull("空串（SP 被写脏）⇒ 同样不出现", row("   ", exists = true))
    }

    @Test
    fun `R5_上一个是当前这一个_不许出按钮`() {
        assertNull("记录的就是当前工作区 ⇒ 点下去屏幕不会变，纯函数先拦掉", row(a, exists = true, currentPath = a))
        assertNull("尾斜杠不算两个目录", row("$a/", exists = true, currentPath = a))
    }

    @Test
    fun `R5_上一个就是App私有_显示成App私有不显示workspace`() {
        val r = row(privateWs, exists = true)
        assertEquals("私有根的末级名（workspace）对人没有意义", "切回 App 私有", r!!.label)
    }

    // ── R4 / R5：切回走哪条腿（三条腿都回到同一个入口）─────────────────────────

    @Test
    fun `R4_切回的目标怎么切_私有_默认_自定义三分支`() {
        assertTrue(
            "私有根必须走 PrivateWorkspace（走 Folder 会被 isValidCustom 判非法 ⇒ 点了没反应）",
            prevWorkspaceWhere(privateWs, defaultWs, privateWs) is NewSessionWhere.PrivateWorkspace,
        )
        assertTrue(
            "默认目录走 DefaultWorkspace（mode=default，不是一条自定义路径）",
            prevWorkspaceWhere(defaultWs, defaultWs, privateWs) is NewSessionWhere.DefaultWorkspace,
        )
        assertTrue(
            "真文件夹走 Folder（路径原样带过去）",
            prevWorkspaceWhere(a, defaultWs, privateWs) == NewSessionWhere.Folder(a),
        )
    }

    // ── F1：抽屉真的挂上了那一行 ─────────────────────────────────────────────

    @Test
    fun `F1_抽屉必须挂上切回这一行`() {
        assertTrue("F1：抽屉里找不到「切回 X」那一行（＝点了也不会有这东西）", backRowWired(drawer))
    }

    @Test
    fun `F1负例_抽屉没挂这一行_同一把尺必须判红`() {
        val fake = """
            @Composable
            internal fun BaopuDrawer(
                modifier: Modifier = Modifier,
            ) {
                nodes.forEach { node -> WorkspaceRow(node) }
            }
        """.trimIndent()
        assertFalse("F1 负例（只画树，没有那一行）必须被这把尺判红", backRowWired(fake))
    }

    // ── F2：点了真的切回去（走唯一入口，不是只关抽屉）────────────────────────

    @Test
    fun `F2_点切回走唯一入口_不是只关抽屉`() {
        assertTrue("F2：点「切回」必须接上切换入口", backGoesThroughEntry(screen))
        // 入口仍是 434 批那一个：全仓 newSession 只在 BaopuNewSession 一处调用（本断言守"没有第二条路"）
        assertFalse(
            "F2：「切回」不许自己开新会话（只许走 openInWorkspace 那一个入口）",
            codeOnly(window(screen, "onPreviousWorkspace = { row ->", 520)).contains("controller.newSession()"),
        )
    }

    @Test
    fun `F2负例_点了只关抽屉_同一把尺必须判红`() {
        val fake = """
            onPreviousWorkspace = { row ->
                scope.launch { drawerState.close() }
            },
        """.trimIndent()
        assertFalse("F2 负例（点下去只关抽屉）必须被这把尺判红", backGoesThroughEntry(fake))
    }

    // ── F3：目录没了不许给可点按钮 ───────────────────────────────────────────

    @Test
    fun `F3_目录没了那一支不挂点击_并且明写已不可用`() {
        assertTrue("F3：MISSING 那一支必须真的不可点、并且写出「已不可用」", missingRowIsNotClickable(drawer))
    }

    @Test
    fun `F3负例_目录没了仍给可点按钮_同一把尺必须判红`() {
        val fake = """
            @Composable
            private fun PreviousWorkspaceRow(row: PrevWorkspaceRow, onBack: (PrevWorkspaceRow) -> Unit) {
                Column(modifier = Modifier.fillMaxWidth().clickable { onBack(row) }) {
                    Text(text = row.label)
                }
            }
        """.trimIndent()
        assertFalse("F3 负例（已不可用却还能按）必须被这把尺判红", missingRowIsNotClickable(fake))
    }

    // ── F4：只记一层，不是历史栈 ─────────────────────────────────────────────

    @Test
    fun `F4_只记一层_一个键_一处写`() {
        assertTrue(
            "F4：写「上一个」必须恰一处、一个键、没有 List/Set/JSON 那种攒历史的形状",
            remembersOneLayer(newSession, workspaceSrc),
        )
    }

    @Test
    fun `F4负例_做成历史栈_同一把尺必须判红`() {
        val fakeWs = """
            private const val KEY_PREV_HISTORY = "baopu_ws_prev_history"
            internal fun rememberPrevious(ctx: Context, path: String) {
                val old = AppPrefs.prefs(ctx).getStringSet(KEY_PREV_HISTORY, emptySet()) ?: emptySet()
                AppPrefs.prefs(ctx).edit { putStringSet(KEY_PREV_HISTORY, old + path) }
            }
        """.trimIndent()
        assertFalse("F4 负例（把上一个攒成集合）必须被这把尺判红", remembersOneLayer(newSession, fakeWs))
    }

    // ── R4：第二层怎么被顶掉（纯函数层面的"最近一个"，不是第一层）────────────

    @Test
    fun `R4_再切一次指向最近那个_不是最初那个`() {
        // A→B 之后：上一个＝A；接着 B→C 之后：上一个＝B（A 被顶掉，取不回来）
        assertEquals("第一次切完，上一个＝A", "切回 男性", row(a, exists = true, currentPath = b)!!.label)
        assertEquals(
            "再切一次，上一个＝B（只一层：A 已经被顶掉）",
            "切回 女性",
            row(b, exists = true, currentPath = "/storage/emulated/0/Download/新")!!.label,
        )
        assertNull("B 成了当前 ⇒ 那一行自己消失（不会留一颗指向自己的按钮）", row(b, exists = true, currentPath = b))
    }

    // ── 文案：中英各一份（R1 的三个可见结果都得有话说）────────────────────────

    @Test
    fun `文案三条中英都在`() {
        listOf("baopu_prev_ws_back", "baopu_prev_ws_unavailable", "baopu_prev_ws_gone").forEach { key ->
            assertTrue("中文缺 $key", zh.contains("name=\"$key\""))
            assertTrue("英文缺 $key", en.contains("name=\"$key\""))
        }
        assertTrue("「切回」模板必须带占位符", zh.contains("<string name=\"baopu_prev_ws_back\">切回 %1\$s</string>"))
    }

    // ── R6 硬规七：本次改动不新增顶层 public ─────────────────────────────────

    @Test
    fun `R6_硬规七_新增顶层声明一律internal`() {
        listOf("BaopuSessionTree.kt" to tree, "BaopuNewSession.kt" to newSession, "BaopuDrawer.kt" to drawer)
            .forEach { (name, src) ->
                val code = codeOnly(src)
                assertFalse("$name 出现顶层 public 声明（硬规七：公开面零变化）", Regex("^public ", RegexOption.MULTILINE).containsMatchIn(code))
            }
        assertTrue("状态枚举必须是 internal", tree.contains("internal enum class PrevWorkspaceState"))
        assertTrue("那一行的数据必须是 internal", tree.contains("internal data class PrevWorkspaceRow"))
        assertTrue("判据本体必须是 internal 纯函数", tree.contains("internal fun previousWorkspaceRow("))
        assertTrue("切回的腿必须由 internal 纯函数给", tree.contains("internal fun prevWorkspaceWhere("))
        assertTrue("私有写入器必须是 internal（object 成员，不进公开面）", workspaceSrc.contains("internal fun rememberPrevious("))
    }
}
