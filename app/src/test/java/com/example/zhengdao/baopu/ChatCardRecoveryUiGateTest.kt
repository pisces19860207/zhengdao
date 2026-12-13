// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十三批 · 「知道必须配能做」的界面判据。
// R1 两按钮真实可达（非测试）／R2 各走对应函数不许互换／R3 二次确认且后果先于问句／
// R4 操作后有回执（做了什么、影响几条）／R5 1325 识别与幂等未改／R6 硬规七／R7 报告首行 DONE。
// 夹具全走**内存变异**：F1 只有提示没按钮、F2 走反／同一函数、F3 点了没回执、F4 顺手改识别——
// 每条只把对应 finding 打红，其余保持绿；断言精确到 finding，不只断言「有红」。
package com.example.zhengdao.baopu

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.chatcard.RecoveryChoice
import com.example.zhengdao.ui.baopu.chatCardActionOf
import com.example.zhengdao.ui.baopu.chatCardConsequenceOf
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatCardRecoveryUiGateTest {

    private val screenRel = "src/main/java/com/example/zhengdao/ui/baopu/BaopuScreen.kt"
    private val cardRel = "src/main/java/com/example/zhengdao/ui/baopu/BaopuChatCardRecoveryCard.kt"
    private val controllerRel = "src/main/java/com/example/zhengdao/ui/baopu/BaopuChatController.kt"
    private val flowRel = "src/main/java/com/example/zhengdao/baopu/state/chatcard/ChatCardFlow.kt"
    private val zhRel = "src/main/res/values/strings_baopu_chatcard.xml"
    private val enRel = "src/main/res/values-en/strings_baopu_chatcard.xml"

    private fun src(rel: String): String = SrcRoots.find(rel).readText()

    // ── 锚点（只此一处定义；变异脚本与判据共用同一份字面量）────────────────
    private object A {
        const val SCREEN_CALL = "BaopuChatCardRecoveryCard("
        const val SCREEN_END = "// 「今天提示过了」"
        const val SCREEN_ADOPT = "onAdopt = { id -> controller.chatCardAdopt(id) },"
        const val SCREEN_ROLLBACK = "onRollback = { id -> controller.chatCardRollback(id) },"
        // R1 只认「两颗按钮都接了回调」，不认回调连到哪个函数（那是 R2 的事）。
        const val SCREEN_ADOPT_CB = "onAdopt = {"
        const val SCREEN_ROLLBACK_CB = "onRollback = {"
        const val CARD_ADOPT_BTN = "TextButton(onClick = onAdopt) { Text(stringResource(R.string.baopu_chatcard_adopt)) }"
        const val CARD_ROLLBACK_BTN = "TextButton(onClick = onRollback) { Text(stringResource(R.string.baopu_chatcard_rollback)) }"
        const val CARD_ADOPT_DISPATCH = "ChatCardRecoveryAction.ADOPT -> onAdopt(asking.batchId)"
        const val CARD_ROLLBACK_DISPATCH = "ChatCardRecoveryAction.ROLLBACK -> onRollback(asking.batchId)"
        const val CARD_DIALOG = "AlertDialog("
        const val CARD_CONSEQUENCE = "stringResource(chatCardConsequenceOf(pending.action), pending.planned)"
        const val CARD_ASK = "stringResource(R.string.baopu_chatcard_confirm_ask)"
        const val CARD_RECEIPT = "stringResource(R.string.baopu_chatcard_receipt_label) + shownReceipt"
        const val CTRL_RECEIPT = "chatCardRecoveryReceipt = out.hint"
        const val FLOW_PLANNED = ".filter { it.status == ChatEntryStatus.PLANNED }"
        const val FLOW_DEDUPE = "private fun dedupeKeyOf(role: String, text: String, asOf: String): String {"
        const val FLOW_DIGEST = "MessageDigest.getInstance(\"SHA-256\")"
        const val FLOW_ADOPT_BRANCH = "RecoveryChoice.ADOPT_CARD -> adoptPlanned("
        const val FLOW_ROLLBACK_BRANCH = "RecoveryChoice.ROLLBACK_LEDGER -> rollbackPlanned("
        // 源码里的回执串含 `$` 插值符号；这里用 `\$` 转义成字面 `$`，喂给 ContentAnchor 做逐字匹配。
        const val FLOW_ADOPT_COUNT = "共 \$size 条已追认"
        const val FLOW_ROLLBACK_COUNT = "共 \${batch.size} 条已撤销"
    }

    /** 取目标段（不整行扫）：只有片段唯一时才切，切不出 ⇒ 空串 ⇒ 对应 finding 红。 */
    private fun segment(source: String, from: String, to: String): String {
        if (ContentAnchor.violations(source, from).isNotEmpty()) return ""
        val a = source.indexOf(from)
        val b = source.indexOf(to, a + from.length)
        return if (a < 0 || b < 0) "" else source.substring(a, b)
    }

    private fun once(source: String, anchor: String): Boolean =
        ContentAnchor.violations(source, anchor).isEmpty()

    /** 全部 finding 一次算出；夹具据此断言「只红该红的那条」。 */
    internal data class Findings(
        val r1: Boolean,
        val r2: Boolean,
        val r3: Boolean,
        val r4: Boolean,
        val r5: Boolean,
    )

    internal fun probe(screen: String, card: String, controller: String, flow: String, zh: String, en: String): Findings {
        // R1：生产文件（不是测试）里恢复卡真被渲染，两颗按钮都在卡上、都接了回调（不认连到谁）。
        val r1 = segment(screen, A.SCREEN_CALL, A.SCREEN_END).let { wiring ->
            wiring.isNotEmpty() &&
                once(wiring, A.SCREEN_ADOPT_CB) && once(wiring, A.SCREEN_ROLLBACK_CB) &&
                once(card, A.CARD_ADOPT_BTN) && once(card, A.CARD_ROLLBACK_BTN)
        }

        // R2：按卡准→chatCardAdopt、按账本回滚→chatCardRollback，逐字不许互换／共用。
        // 查完整配对（含函数名）——F2 只换函数不删按钮 ⇒ R1 仍绿、R2 红。
        val wiring = segment(screen, A.SCREEN_CALL, A.SCREEN_END)
        val dispatch = segment(card, A.CARD_ADOPT_DISPATCH, "pending = null")
        val r2 = r1 && dispatch.isNotEmpty() &&
            once(dispatch, A.CARD_ADOPT_DISPATCH) && once(dispatch, A.CARD_ROLLBACK_DISPATCH) &&
            once(wiring, A.SCREEN_ADOPT) && once(wiring, A.SCREEN_ROLLBACK)

        // R3：二次确认框存在；后果文案行先于问句行；两条后果在中英文案里都落了。
        val ci = card.indexOf(A.CARD_CONSEQUENCE)
        val qi = card.indexOf(A.CARD_ASK)
        val r3 = once(card, A.CARD_DIALOG) && ci >= 0 && qi > ci &&
            zh.contains("baopu_chatcard_adopt_consequence") && zh.contains("baopu_chatcard_rollback_consequence") &&
            en.contains("baopu_chatcard_adopt_consequence") && en.contains("baopu_chatcard_rollback_consequence") &&
            zh.contains("丢弃") && zh.contains("回滚卡值")

        // R4：卡底显示回执、控制器把 out.hint 写进回执状态；回执句带条数（做了什么＋影响几条）。
        val r4 = once(card, A.CARD_RECEIPT) && once(controller, A.CTRL_RECEIPT) &&
            once(flow, A.FLOW_ADOPT_COUNT) && once(flow, A.FLOW_ROLLBACK_COUNT)

        // R5：1325 识别（planned 过滤）与幂等指纹（SHA-256）、两条 recover 分支逐字未改。
        val r5 = once(flow, A.FLOW_PLANNED) && once(flow, A.FLOW_DEDUPE) && once(flow, A.FLOW_DIGEST) &&
            once(flow, A.FLOW_ADOPT_BRANCH) && once(flow, A.FLOW_ROLLBACK_BRANCH)

        return Findings(r1, r2, r3, r4, r5)
    }

    private fun baseline(): Findings = probe(src(screenRel), src(cardRel), src(controllerRel), src(flowRel), src(zhRel), src(enRel))

    // ── R1–R4：正例 ────────────────────────────────────────────────────

    @Test
    fun r1_twoButtonsProductionReachable() {
        val f = baseline()
        assertTrue("R1 生产接线里两颗按钮须真实可达", f.r1)
        println("R1 生产接线可达：BaopuScreen 渲染恢复卡 + 卡上两颗按钮")
    }

    @Test
    fun r2_eachButtonOwnFunction() {
        val f = baseline()
        assertTrue("R2 两件事须走两个函数且不许互换", f.r2)
        println("R2 ADOPT→onAdopt→chatCardAdopt；ROLLBACK→onRollback→chatCardRollback")
    }

    @Test
    fun r3_confirmSaysConsequenceBeforeAsking() {
        val f = baseline()
        assertTrue("R3 二次确认须说清后果且后果在问句之前", f.r3)
        println("R3 后果句在问句前；中英两套后果文案齐全")
    }

    @Test
    fun r4_receiptSaysWhatAndHowMany() {
        val f = baseline()
        assertTrue("R4 操作后须有回执且含条数", f.r4)
        println("R4 卡底回执 + 控制器写回执 + 两条 recover 各带条数")
    }

    @Test
    fun r5_recognitionAndIdempotenceUntouched() {
        val f = baseline()
        assertTrue("R5 1325 识别与幂等一行不许改", f.r5)
        println("R5 planned 过滤／SHA-256 指纹／两条 recover 分支逐字未改")
    }

    /** 纯映射负例：两个 choice 必须映到两个不同动作（喂「都为 ADOPT」的假实现必红）。 */
    @Test
    fun r2_pureMappingDistinctWithNegative() {
        val adopt = chatCardActionOf(RecoveryChoice.ADOPT_CARD)
        val rollback = chatCardActionOf(RecoveryChoice.ROLLBACK_LEDGER)
        assertEquals("adopt", adopt.wire)
        assertEquals("rollback", rollback.wire)
        assertNotEquals("两个 choice 不许映到同一动作", adopt, rollback)
        assertNotEquals("两条后果不许同一句", chatCardConsequenceOf(adopt), chatCardConsequenceOf(rollback))
        println("R2 纯映射：ADOPT→adopt、ROLLBACK→rollback；后果文案两条不同")
    }

    @Test
    fun r6_newProductionFileDeclarationsInternal() {
        val file = SrcRoots.find(cardRel)
        val decl = Regex("""^(?:public|private|protected|internal|open|abstract|sealed|data|enum|annotation|class|interface|object|fun|val|var|const)\b""")
        val leaked = ArrayList<String>()
        file.readLines().forEachIndexed { i, raw ->
            val line = raw.trimEnd()
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("package") ||
                line.startsWith("import") || line.startsWith("}") || line.startsWith(" *")
            ) return@forEachIndexed
            if (decl.containsMatchIn(line) && !line.startsWith("internal ") && !line.startsWith("private ")) {
                leaked += "${file.name}:${i + 1}: $line"
            }
        }
        assertTrue("R6 新增顶层声明须全 internal/private：$leaked", leaked.isEmpty())
        println("R6 硬规七：${file.name} 顶层越界 0 条")
    }

    @Test
    fun r7_reportFirstLineDone() {
        val rel = ReportFixtures.reportFor("1343")
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：恢复卡两按钮仍须可达")
            assertTrue("R7 降级断言：生产接线仍在", baseline().r1)
            return
        }
        val first = ReportFixtures.assertDoneFirstLine(File(ReportFixtures.repoRoot(), rel))
        println("R7 报告首行：$first")
    }

    // ── 夹具 F1–F4：内存变异，逐条断言红在哪个 finding ─────────────────────

    @Test
    fun f1_hintOnlyNoButton_red() {
        val screen = src(screenRel)
        val mutated = screen.replace(A.SCREEN_ADOPT, "").replace(A.SCREEN_ROLLBACK, "")
        assertNotEquals("F1 前提：变异确实改了源码", screen, mutated)
        val f = probe(mutated, src(cardRel), src(controllerRel), src(flowRel), src(zhRel), src(enRel))
        assertFalse("F1 只有提示没按钮 ⇒ R1 必须红", f.r1)
        assertFalse("F1 按钮没了 ⇒ R2 连带红", f.r2)
        assertTrue("F1 不该牵连 R3", f.r3)
        assertTrue("F1 不该牵连 R4", f.r4)
        assertTrue("F1 不该牵连 R5", f.r5)
        println("F1 删掉两颗按钮的生产接线 ⇒ R1 红（其余绿）")
    }

    @Test
    fun f2_buttonsSwapped_red() {
        val screen = src(screenRel)
        val swapped = screen
            .replace(A.SCREEN_ADOPT, "onAdopt = { id -> controller.chatCardRollback(id) },")
            .replace(A.SCREEN_ROLLBACK, "onRollback = { id -> controller.chatCardAdopt(id) },")
        assertNotEquals("F2 前提：变异确实改了源码", screen, swapped)
        val f = probe(swapped, src(cardRel), src(controllerRel), src(flowRel), src(zhRel), src(enRel))
        assertTrue("F2 按钮还在 ⇒ R1 仍绿（两颗都渲染）", f.r1)
        assertFalse("F2 两按钮走反 ⇒ R2 必须红", f.r2)
        assertTrue("F2 不该牵连 R3", f.r3)
        assertTrue("F2 不该牵连 R4", f.r4)
        assertTrue("F2 不该牵连 R5", f.r5)
        println("F2 onAdopt↔onRollback 互换 ⇒ R2 红（其余绿）")
    }

    @Test
    fun f3_noReceipt_red() {
        val controller = src(controllerRel)
        val mutated = controller.replace(A.CTRL_RECEIPT, "chatCardRecoveryReceipt = null")
        assertNotEquals("F3 前提：变异确实改了源码", controller, mutated)
        val f = probe(src(screenRel), src(cardRel), mutated, src(flowRel), src(zhRel), src(enRel))
        assertTrue("F3 不该牵连 R1", f.r1)
        assertTrue("F3 不该牵连 R2", f.r2)
        assertTrue("F3 不该牵连 R3", f.r3)
        assertFalse("F3 点了没回执 ⇒ R4 必须红", f.r4)
        assertTrue("F3 不该牵连 R5", f.r5)
        println("F3 控制器不写回执 ⇒ R4 红（其余绿）")
    }

    @Test
    fun f4_recognitionChanged_red() {
        val flow = src(flowRel)
        val mutated = flow.replace(A.FLOW_PLANNED, ".filter { it.status == ChatEntryStatus.APPLIED }")
        assertNotEquals("F4 前提：变异确实改了源码", flow, mutated)
        val f = probe(src(screenRel), src(cardRel), src(controllerRel), mutated, src(zhRel), src(enRel))
        assertTrue("F4 不该牵连 R1", f.r1)
        assertTrue("F4 不该牵连 R2", f.r2)
        assertTrue("F4 不该牵连 R3", f.r3)
        assertTrue("F4 不该牵连 R4", f.r4)
        assertFalse("F4 顺手改识别逻辑 ⇒ R5 必须红", f.r5)
        println("F4 planned 过滤改 applied ⇒ R5 红（其余绿）")
    }
}
