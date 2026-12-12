// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 1315（2026-12-11 · 真机走查三期③）：会话行两个手势的门禁。
//
// 三条判据（走查原文对着写，别改口径）：
//   R4 **长按不再是"直接删除"**：长按先出菜单；「重命名」在菜单第一、「移到回收站」在最后且红字；
//   R5 **右滑有明确行为**：右滑出同一个菜单（不是"滑了像没滑"）；
//   R6 **不改数据模型**：重命名写的是已有的 `session.title` 一列（下面有一条语句级断言）。
//
// 扫法照本仓既有源级门禁（229/536）：**正例与负例共用同一把尺**——
// 负例喂"长按回调直接设 deleteRow"的假源码，尺子不响就是这条断言假绿。
package com.example.zhengdao.ui.baopu

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRowMenuGateTest {

    // ── 定位（Gradle 单测的工作目录是 app/，同时容忍从仓库根跑）────────────────

    private fun dirOf(candidates: List<String>, what: String): File =
        candidates.map(::File).firstOrNull { it.isDirectory }
            ?: throw AssertionError("找不到 $what（工作目录 ${File(".").absolutePath}）")

    private fun dir(rel: String, what: String): File = dirOf(
        listOf(rel, "../app/$rel", "app/$rel"),
        what,
    )

    private val mainUi by lazy { dir("src/main/java/com/example/zhengdao/ui/baopu", "ui/baopu（main）") }

    /** 读源码并**归一化行尾**：库存 LF、工作树 CRLF，锚点用 `\n`（不归一化，Windows 上必假红）。 */
    private fun source(rel: String): String {
        val f = File(mainUi, rel)
        if (!f.isFile) throw AssertionError("找不到 $rel（工作目录 ${File(".").absolutePath}）")
        return f.readText(Charsets.UTF_8).replace("\r\n", "\n")
    }

    // ── 尺子（纯函数，负例直接喂串）────────────────────────────────────────────

    /** 去注释（行注释按 `//` 切、块注释整段去）：注释里提到某个 API 不算用了它。 */
    internal fun codeOnly(src: String): String =
        src.replace("\r\n", "\n")
            .split("\n")
            .joinToString("\n") { it.substringBefore("//") }
            .replace(Regex("/\\*.*?\\*/", setOf(RegexOption.DOT_MATCHES_ALL)), "")

    /** 会话行是否把长按接到了"出菜单"（而不是直接删除）：`onLongClick = { openMenu() }`。 */
    internal fun longPressOpensMenu(src: String): Boolean =
        src.contains("onLongClick = { openMenu() }") &&
            !src.contains("onLongClick = { onLongPress(")

    /** 会话行是否挂了右滑菜单手势（且没有退回那个会吃掉左滑的旧 API）。 */
    internal fun rowHasRightSwipe(src: String): Boolean {
        val code = codeOnly(src)
        return code.contains(".rightSwipeToMenu(") && !code.contains("detectHorizontalDragGestures")
    }

    /**
     * 菜单里两个动作的先后：返回 (重命名下标, 删除下标)；任一缺失 ⇒ null。
     * 判据 R4 就落在"重命名在前、删除在后"，不是落在文案上。
     */
    internal fun menuOrder(src: String): Pair<Int, Int>? {
        val rename = src.indexOf("R.string.baopu_session_menu_rename")
        val delete = src.indexOf("R.string.baopu_session_menu_delete")
        if (rename < 0 || delete < 0) return null
        return rename to delete
    }

    /**
     * 长按回调是否**绕过菜单直接删**（这是 F2 夹具的红线）：
     * 形如 `onLongClick = { onLongPress(...) }`，或长按处理块里直接 `deleteRow = row`。
     */
    internal fun longPressDeletesDirectly(src: String): Boolean {
        if (src.contains("onLongClick = { onLongPress(")) return true
        val at = src.indexOf("onSessionMenu = { row, ws ->")
        if (at < 0) return false
        val block = src.substring(at, minOf(src.length, at + 400))
        return block.contains("deleteRow = row")
    }

    // ── 判据 R4：长按不再直接删除 ──────────────────────────────────────────────

    @Test
    fun `长按先出菜单_菜单里重命名在删除之前`() {
        val drawer = source("BaopuDrawer.kt")
        assertTrue("会话行的长按必须接到 openMenu()（1315 起不再直接弹删除）", longPressOpensMenu(drawer))
        assertFalse("长按回调不许再绕过菜单直接删除（F2 夹具）", longPressDeletesDirectly(drawer))

        val menu = source("SessionRowMenu.kt")
        val order = menuOrder(menu)
        assertNotNull("菜单里必须同时有『重命名』与『移到回收站』两行", order)
        assertTrue(
            "破坏性动作不许放第一位：重命名必须在删除之前（实际下标 $order）",
            order!!.first < order.second,
        )
        val deleteAt = menu.indexOf("R.string.baopu_session_menu_delete")
        val deleteBlock = menu.substring(deleteAt, minOf(menu.length, deleteAt + 300))
        assertTrue("删除那一行必须是红字（MaterialTheme.colorScheme.error）", deleteBlock.contains("color = MaterialTheme.colorScheme.error"))
    }

    @Test
    fun `负例_长按直接设deleteRow_同一把尺必须判红`() {
        val fake = """
            .combinedClickable(
                onClick = { onOpen(row.id) },
                onLongClick = { onLongPress(row, workspaceLabel) },
            )
        """.trimIndent()
        assertFalse("负例（长按直接走旧删除回调）必须被这把尺判红", longPressOpensMenu(fake))

        val fakeScreen = """
            onSessionMenu = { row, ws ->
                deleteRow = row
                deleteRowWs = ws
            },
        """.trimIndent()
        assertTrue("负例（长按块里直接设 deleteRow）必须被这把尺判红", longPressDeletesDirectly(fakeScreen))
    }

    // ── 判据 R5：右滑有明确行为 ───────────────────────────────────────────────

    @Test
    fun `右滑出同一个菜单_且只认向右的横移`() {
        val drawer = source("BaopuDrawer.kt")
        assertTrue("会话行必须挂右滑手势", rowHasRightSwipe(drawer))

        val menu = source("SessionRowMenu.kt")
        assertTrue("右滑手势必须在过阈值后回调（不是滑完什么都不做）", menu.contains("latest.value()"))
        assertTrue("阈值必须是正数常量（0 会把轻点也当成右滑）", SESSION_SWIPE_MENU_DP > 0)
        assertTrue(
            "只认向右：向左的横移不 consume（抽屉的『左滑关掉』要留给抽屉自己）",
            menu.contains("if (dxTotal <= 0f) continue") && menu.contains("change.consume()"),
        )
        assertFalse(
            "不许用 detectHorizontalDragGestures（它过 slop 就吃事件，会把左滑关抽屉吃掉）",
            codeOnly(menu).contains("detectHorizontalDragGestures"),
        )
    }

    @Test
    fun `负例_右滑什么都不做_同一把尺必须判红`() {
        val fake = """
            .pointerInput(Unit) {
                detectHorizontalDragGestures { _, _ -> /* 滑了没滑 */ }
            }
        """.trimIndent()
        assertFalse("负例（滑完什么都不做）必须被这把尺判红", rowHasRightSwipe(fake))
    }

    // ── 判据 R6：只改交互，不改数据模型 ───────────────────────────────────────

    @Test
    fun `重命名只写已有的title列_不动updated_at`() {
        val db = File(dir("src/main/java/com/example/zhengdao/baopu", "baopu（main）"), "BaopuDb.kt")
        assertTrue("找不到 BaopuDb.kt", db.isFile)
        val src = db.readText(Charsets.UTF_8).replace("\r\n", "\n")
        val at = src.indexOf("fun renameSession(")
        assertTrue("库里必须有 renameSession 这一条语句", at >= 0)
        // 只取这一个函数体：往后 400 字会吃进隔壁 listDeletedSessions 的 SELECT（它本来就带 updated_at），
        // 那样断言会把"别人读了这列"误判成"重命名写了这列"。
        val next = src.indexOf("\n    fun ", at + 1)
        val stmt = src.substring(at, if (next < 0) src.length else next)
        assertTrue("重命名必须只 UPDATE session 的 title", stmt.contains("UPDATE session SET title = ?"))
        assertFalse("重命名不许碰 updated_at（改名不是又聊了一轮，列表顺序不该跳）", stmt.contains("updated_at"))
        assertFalse("重命名不许加列（不许 ALTER TABLE）", stmt.contains("ALTER TABLE"))
    }

    // ── 纯函数：重命名输入的归一 ──────────────────────────────────────────────

    @Test
    fun `重命名归一_去空白_压空白_截40字_空不许存`() {
        assertNull("全空白 ⇒ null（不许存空标题）", normalizedSessionTitle("   \n\t "))
        assertEquals("首尾空白去掉", "会话 A", normalizedSessionTitle("  会话 A  "))
        assertEquals("连续空白压成一个", "会话 A B", normalizedSessionTitle("会话  A\tB"))
        val long = "字".repeat(SESSION_TITLE_MAX_CHARS + 5)
        assertEquals("超长截到 40 字", SESSION_TITLE_MAX_CHARS, normalizedSessionTitle(long)!!.length)
        assertEquals("刚好 40 字不截", long.take(40), normalizedSessionTitle(long.take(40)))
    }
}
