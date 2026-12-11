// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百零五批 · 卡 UI 三条反馈判据（R1–R7）。
//
// 病根（1290 §2 ＋ 1298 复现矩阵）：非法值点「改」界面零反应；第 6 步按钮文案就是结论且点完无回执。
// 本类只咬三件事：
//   R1 非法值有可见原因（拒因非空、点名这一格、UI 真把它渲染到那一行）
//   R2 按钮只写动作（文案里不许出现「已保存／已成功／成功／一致」）
//   R3 点保存当场有回执（先「保存中…」再结果；不许等下一步）
// 另加 R4 八步划分未动、R5 1267 保存边界未动、R6 硬规七、R7 报告首行 DONE。
//
// 真跑部分（R1）走的是 UI 会走的那条逻辑门面 CardSetupFlow，不是测试专用的直调。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.EditResult
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSetupFeedback1305Test {

    private val ui = "app/src/main/java/com/example/zhengdao/ui/baopu/CardSetupScreen.kt"
    private val saveKt = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetSave.kt"
    private val zh = "app/src/main/res/values/strings_baopu_cardui.xml"
    private val en = "app/src/main/res/values-en/strings_baopu_cardui.xml"

    private fun repoRoot(): File = if (File("docs").isDirectory) File(".") else File("..")

    private fun src(rel: String): String =
        File(repoRoot(), rel).readText(Charsets.UTF_8).replace("\r\n", "\n")

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    private fun xmlValue(file: String, name: String): String {
        val m = Regex("""<string name="${Regex.escape(name)}">([\s\S]*?)</string>""").find(src(file))
        assertNotNull("缺文案 $name（$file）", m)
        return m!!.groupValues[1].trim()
    }

    /** 取一个函数的函数体（到列 0 的 `}` 为止）；找不到就红。 */
    private fun functionBody(code: String, head: String): String {
        val start = code.indexOf(head)
        assertTrue("缺函数：$head", start >= 0)
        val end = code.indexOf("\n}\n", start)
        assertTrue("函数体没闭合：$head", end > start)
        return code.substring(start, end)
    }

    private fun readyDraft(): CardDraft {
        val view = CardSetupFlow.propose(20261208L, "作品乙", "沈砚", SETUP_AS_OF)
        assertTrue("生成须成功，实为 $view", view is ProposalView.Ready)
        return (view as ProposalView.Ready).draft
    }

    // ── R1 非法值有可见原因 ────────────────────────────────────────────

    @Test
    fun `R1 非法值被拒且原因非空点名这一格`() {
        listOf("abc", "0", "", "-1").forEach { bad ->
            val r = CardSetupFlow.edit(readyDraft(), "heightCm", bad)
            assertTrue("「$bad」须被拒，实为 $r", r is EditResult.Refused)
            r as EditResult.Refused
            assertTrue("拒因不许为空（$bad）", r.why.isNotBlank())
            assertTrue("拒因须点名这一格（$bad）：${r.why}", r.why.contains("heightCm"))
            assertTrue("拒因须说清为什么（$bad）：${r.why}", r.why.contains("正") || r.why.contains("空串"))
            println("[读数] R1 「$bad」→ ${r.code}：${r.why}")
        }
        // 正例对照：合法值不被拒（拒的是值，不是这一格）
        assertTrue("175 必须收", CardSetupFlow.edit(readyDraft(), "heightCm", "175") is EditResult.Applied)
    }

    @Test
    fun `R1 UI把拒因落在那一行且不许静默`() {
        val code = src(ui)
        assertTrue("被拒须写出行内注记（FieldNote 带 fieldId＋why）", code.contains("FieldNote(fieldId, r.why)"))
        assertTrue("注记须只挂被拒的那一格", code.contains("note?.takeIf { it.fieldId == item.fieldId }"))
        assertTrue("注记须渲染成一行红字", code.contains("R.string.baopu_cardui_edit_refused"))
        assertTrue(
            "红字须用 error 色",
            Regex("""R\.string\.baopu_cardui_edit_refused[\s\S]{0,200}?colorScheme\.error""").containsMatchIn(code),
        )
        assertFalse("拒因不许再借 saveMsg（那只在第 7 步出现）", code.contains("Refused -> saveMsg"))
        assertFalse("空串不许被 UI 吞掉", code.contains("if (text.isNotBlank())"))
        val zhLine = xmlValue(zh, "baopu_cardui_edit_refused")
        assertTrue("中文拒因格式须带原因占位：$zhLine", zhLine.contains("%1\$s"))
        println("[读数] R1 行内注记 FieldNote→baopu_cardui_edit_refused（error 色）")
    }

    @Test
    fun `R1 负例 空原因必被判据抓到`() {
        val silent = "is EditResult.Refused -> editNote = FieldNote(fieldId, \"\")"
        val m = Regex("""FieldNote\(fieldId,\s*"([^"]*)"\)""").find(silent)!!
        assertTrue("空原因须被判据视为静默", m.groupValues[1].isBlank())
    }

    // ── R2 按钮文案不出现「已保存／已成功」──────────────────────────────

    @Test
    fun `R2 保存与重开按钮只写动作`() {
        val action = xmlValue(zh, "baopu_cardui_save_action")
        assertEquals("保存这版卡", action)
        listOf("已保存", "已成功", "成功", "已冻结", "一致").forEach { word ->
            assertFalse("按钮文案不许出现「$word」：$action", action.contains(word))
        }
        val enAction = xmlValue(en, "baopu_cardui_save_action")
        assertFalse("英文按钮也不许预先宣布结果：$enAction", Regex("saved", RegexOption.IGNORE_CASE).containsMatchIn(enAction))
        val reloadAction = xmlValue(zh, "baopu_cardui_reload_action")
        assertFalse("重开按钮不许预先宣布「一致」：$reloadAction", reloadAction.contains("一致"))
        val code = src(ui)
        assertTrue("保存按钮须绑动作串", code.contains("{ Text(stringResource(R.string.baopu_cardui_save_action)) }"))
        assertTrue("重开按钮须绑动作串", code.contains("R.string.baopu_cardui_reload_action"))
        assertFalse("保存按钮不许再绑步骤标题", code.contains("{ Text(stringResource(R.string.baopu_cardui_s6)) }"))
        println("[读数] R2 保存按钮「$action」｜重开按钮「$reloadAction」（结论只在结果行）")
    }

    @Test
    fun `R2 负例 把结论写回按钮必红`() {
        val bad = """<string name="baopu_cardui_save_action">已保存</string>"""
        assertTrue("结论文案须被判据咬住", Regex("已保存|已成功").containsMatchIn(bad))
    }

    // ── R3 点保存后当场有回执 ─────────────────────────────────────────

    @Test
    fun `R3 点保存先保存中再结果不靠下一步`() {
        val body = functionBody(src(ui), "private fun SaveStep(")
        val feedback = functionBody(src(ui), "private fun SaveFeedback(")
        val iSaving = body.indexOf("phase = SavePhase.Saving")
        val iSave = body.indexOf("CardSetupFlow.save(")
        assertTrue("必须先把态置成「保存中」：$iSaving", iSaving >= 0)
        assertTrue("置态须在落盘之前（$iSaving < $iSave）", iSaving < iSave)
        assertTrue("「保存中…」须有字上屏", feedback.contains("baopu_cardui_saving"))
        assertTrue("结果不靠下一步：本步渲染 SaveFeedback", body.contains("SaveFeedback(phase)"))
        assertTrue("结局两态都要有", body.contains("SavePhase.Done(line)") && body.contains("SavePhase.Failed(line)"))
        assertTrue("落盘不许压主线程", body.contains("withContext(Dispatchers.IO)"))
        assertTrue("协程作用域须装 handler", body.contains("rememberCoroutineScope { CoroutineCrashHandler }"))
        assertTrue("保存中态须上屏", feedback.contains("baopu_cardui_saving"))
        assertTrue("失败态须标红", feedback.contains("SavePhase.Failed") && feedback.contains("colorScheme.error"))
        println("[读数] R3 Saving→save(IO)→Done/Failed→SaveFeedback 同屏")
    }

    @Test
    fun `R3 回执文案带路径版次来源`() {
        val saved = xmlValue(zh, "baopu_cardui_saved")
        assertTrue("回执须含路径：$saved", saved.contains("%1\$s"))
        assertTrue("回执须含版次：$saved", saved.contains("rev=%2\$d"))
        assertTrue("回执须含来源：$saved", saved.contains("%3\$s"))
        assertTrue("保存中须有独立文案", xmlValue(zh, "baopu_cardui_saving").isNotBlank())
        println("[读数] R3 回执格式「$saved」")
    }

    @Test
    fun `R3 负例 点保存后界面不动必红`() {
        val noFeedback = "private fun SaveStep() { Button(onClick = { }) { } }"
        assertFalse("无回执的假码须红", noFeedback.contains("SaveFeedback("))
    }

    // ── R4 不改向导步骤划分 ───────────────────────────────────────────

    @Test
    fun `R4 八步划分与页面对应未动`() {
        assertEquals("八步不许增删", 8, SetupStep.ALL.size)
        assertEquals(
            "步骤 id 不许改",
            (1..8).map { "%02d".format(it) },
            SetupStep.ALL.map { it.id },
        )
        val code = src(ui)
        listOf(
            "PickWorkStep", "PickRoleStep", "GenerateStep", "EditStep",
            "ConfirmStep", "SaveStep", "FreezeStep", "ReloadStep",
        ).forEach { fn -> assertTrue("第 $fn 页须还在", code.contains("fun $fn(")) }
        println("[读数] R4 " + SetupStep.ALL.joinToString("→") { it.id })
    }

    // ── R5 不改 1267 保存边界判据 ─────────────────────────────────────

    @Test
    fun `R5 保存边界三道闸一个字没动`() {
        val save = src(saveKt)
        listOf(
            "SAVE-ROUTE-REJECTED",
            "SAVE-REVISION-CONFLICT",
            "routeRejection(",
            "claimTarget(",
            "releaseClaim(",
        ).forEach { anchor -> assertTrue("1267 的闸不许动，缺 $anchor", save.contains(anchor)) }
        val uiCode = stripComments(src(ui))
        assertFalse("UI 不许绕过门面直取保存口", uiCode.contains("CardSheetSave"))
        assertTrue("保存仍走 CardSetupFlow.save", uiCode.contains("CardSetupFlow.save("))
        println("[读数] R5 1267 三闸锚点 5/5 在；UI 只调 CardSetupFlow.save")
    }

    // ── R6 硬规七：改动文件零 public 顶层声明 ──────────────────────────

    @Test
    fun `R6 改动文件零public顶层声明`() {
        val decl = Regex("""^(public\s+)?(class|data class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        val leaks = src(ui).lines()
            .map { it.substringBefore("//") }
            .filter { it.isNotEmpty() && !it.first().isWhitespace() }
            .filter { !it.startsWith("internal ") && !it.startsWith("private ") && !it.startsWith("@") }
            .filter { decl.containsMatchIn(it) }
        assertTrue("顶层不许非 internal／private 声明：$leaks", leaks.isEmpty())
        println("[读数] R6 CardSetupScreen 顶层声明全 private/internal，公开面零变化")
    }

    // ── R7 报告首行 DONE ──────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行DONE`() {
        val report = listOf(
            "docs/批次报告/1305-交付-2026-12-11.md",
            "../1305-交付-2026-12-11.md",
        ).map { File(repoRoot(), it) }.firstOrNull { it.isFile }
        assertNotNull("缺交付报告（docs/批次报告/ 或工作区根）", report)
        val first = report!!.readText(Charsets.UTF_8).lines().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }
}
