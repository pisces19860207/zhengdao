// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第 1501 批 · Wish 内容依据自检：生产路径差分测试。
// 不走 WishSelfCheckTest 的手工读数，而是真跑 WishIOWiring.ports →
// generateBody/writeDraft/runRehearsal(rehearseContent) → collectCheck(WishSelfCheck.check)。
// 差分：固定占位 FAIL／不存在来源 FAIL／真实可核来源 PASS／真源被删 FAIL。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.agent.WishIOWiring
import com.example.zhengdao.baopu.cards.CitationMessages
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WishCitationGateTest {

    private lateinit var workspace: File
    private lateinit var cacheRoot: File
    private lateinit var personaDirs: MutableList<File>
    private lateinit var personaFile: File

    private val messages = CitationMessages(
        prefix = "依据：",
        emptyHint = "先读人设/知识库",
        ledgerHint = "台账只用于查重，不能当依据",
        badRefHint = "依据来源要写文件:行 或 URL+日期",
        danglingHint = "依据指向的条目不存在：%1\$s",
    )

    @Before
    fun setUp() {
        workspace = tempDir("zd-1501-ws")
        cacheRoot = tempDir("zd-1501-cache")
        personaDirs = mutableListOf()
        val proj = tempDir("zd-1501-proj").also { personaDirs += it }
        val glob = tempDir("zd-1501-glob").also { personaDirs += it }
        personaFile = File(proj, "人设-本项目.md").also {
            it.writeText("## 语气\n- 短句，不铺陈\n", Charsets.UTF_8)
        }
        val pf = PersonaFiles(projectRoot = proj, globalRoot = glob)
        ports = WishIOWiring.ports(
            workspace = workspace,
            persona = pf,
            cacheRoot = cacheRoot,
            readSkillAsset = ::repoAsset,
            stamp = { "20261228-140000" },
            citationMessages = messages,
        )
    }

    private lateinit var ports: WishPorts

    @After
    fun tearDown() {
        workspace.deleteRecursively()
        cacheRoot.deleteRecursively()
        personaDirs.forEach { it.deleteRecursively() }
    }

    private fun tempDir(tag: String) = File.createTempFile(tag, "").let { it.delete(); it.mkdirs(); it }

    private fun repoAsset(name: String): String? {
        val rel = "src/main/assets/baopu/skills/$name/SKILL.md"
        val f = File(rel).let { if (it.isFile) it else File("app/$rel") }
        return if (f.isFile) f.readText(Charsets.UTF_8) else null
    }

    /** 真跑生产链路：生成草稿 → 落盘 → 试跑(rehearseContent) → 自检(WishSelfCheck.check)。 */
    private fun runDraft(
        wishId: String,
        rewriteCitation: (String) -> String = { it },
    ): Pair<RehearsalReading, SelfCheckVerdict> {
        val ctx = WishContext(wishId, "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        val body = rewriteCitation(ports.generateBody(ctx))
        assertTrue("草稿要落得下去", ports.writeDraft(ctx, body))
        val reading = ports.runRehearsal(ctx)
        return reading to ports.collectCheck(ctx)
    }

    private fun draftFile(wishId: String): File =
        File(WishIOWiring.draftDir(workspace, wishId), "草稿卡.md")

    private fun replaceCitationLine(body: String, replacement: String): String =
        body.replace(Regex("(?m)^依据：.*$"), replacement)

    // ── 差分 ①：真实可核来源 ⇒ PASS ──────────────────────────────────────

    @Test
    fun 真实来源_生产默认草稿经465闸核验通过() {
        val (reading, verdict) = runDraft("w-1501-real")
        assertTrue("试跑要过：${reading.note}", reading.ok)
        assertTrue("自检要过：$verdict", verdict is SelfCheckVerdict.Pass)
        assertTrue("产物目录只读未动", reading.realUntouched)
        assertTrue(
            "草稿依据行来自真实人设短标签，不是固定占位",
            draftFile("w-1501-real").readText().contains("人设第 1 条（语气）"),
        )
    }

    @Test
    fun 真实来源_显式文件行引用经存在性核验通过() {
        val ref = "抱朴记忆/人设-本项目.md:2"
        val (reading, verdict) = runDraft("w-1501-explicit") { replaceCitationLine(it, "依据：$ref") }
        assertTrue("真文件:行要过：${reading.note}", reading.ok)
        assertTrue("真文件:行自检要过：$verdict", verdict is SelfCheckVerdict.Pass)
    }

    // ── 差分 ②：固定占位依据 ⇒ FAIL ──────────────────────────────────────

    @Test
    fun 固定占位依据_待补_试跑与自检都拒() {
        val (reading, verdict) = runDraft("w-1501-todo") { replaceCitationLine(it, "依据：待补") }
        assertFalse("格式计数不得把「待补」当成有效依据", reading.ok)
        assertTrue("固定占位自检必须 FAIL：$verdict", verdict is SelfCheckVerdict.Fail)
        assertTrue((verdict as SelfCheckVerdict.Fail).reason.contains("465 闸"))
    }

    @Test
    fun 固定占位依据_旧骨架样例句_试跑与自检都拒() {
        val placeholder = "依据：人设第 1 条（许愿流水线试跑样例，转正前不进台账）"
        val (reading, verdict) = runDraft("w-1501-sample") { replaceCitationLine(it, placeholder) }
        assertFalse("旧固定占位不得过试跑：${reading.note}", reading.ok)
        assertTrue("旧固定占位自检必须 FAIL：$verdict", verdict is SelfCheckVerdict.Fail)
        assertTrue((verdict as SelfCheckVerdict.Fail).reason.contains("465 闸"))
    }

    @Test
    fun 空依据_不许当合格() {
        val (reading, verdict) = runDraft("w-1501-empty") { replaceCitationLine(it, "依据：") }
        assertFalse("0 引用不许过试跑", reading.ok)
        assertTrue("0 引用自检必须 FAIL：$verdict", verdict is SelfCheckVerdict.Fail)
    }

    // ── 差分 ③：引用来源不存在 ⇒ FAIL ────────────────────────────────────

    @Test
    fun 不存在来源_行号越界_试跑与自检都拒() {
        val (reading, verdict) = runDraft("w-1501-dangling") {
            replaceCitationLine(it, "依据：抱朴记忆/人设-本项目.md:999")
        }
        assertFalse("悬空行不许过试跑：${reading.note}", reading.ok)
        assertTrue("悬空来源自检必须 FAIL：$verdict", verdict is SelfCheckVerdict.Fail)
        assertTrue((verdict as SelfCheckVerdict.Fail).reason.contains("DANGLING"))
    }

    @Test
    fun 不存在来源_未登记文件_试跑与自检都拒() {
        val (reading, verdict) = runDraft("w-1501-unknown") {
            replaceCitationLine(it, "依据：不存在/来源.md:1")
        }
        assertFalse("未登记来源不许过试跑：${reading.note}", reading.ok)
        assertTrue("未登记来源自检必须 FAIL：$verdict", verdict is SelfCheckVerdict.Fail)
        assertTrue((verdict as SelfCheckVerdict.Fail).reason.contains("465 闸"))
    }

    @Test
    fun 真实来源被删_同一草稿由通过变拒() {
        val ctx = WishContext("w-1501-deleted", "我想要一个能把想法变成微头条的流程", WishProduct.CONTENT)
        // 用显式 文件:行 引用：真实来源存在性由 exists(view) 逐次现判（不缓存）。
        val body = replaceCitationLine(ports.generateBody(ctx), "依据：抱朴记忆/人设-本项目.md:2")
        assertTrue(ports.writeDraft(ctx, body))
        assertTrue("删前试跑要过", ports.runRehearsal(ctx).ok)
        assertTrue("删前自检要过", ports.collectCheck(ctx) is SelfCheckVerdict.Pass)

        assertTrue("测试要真的把来源文件删掉", personaFile.delete())
        val after = ports.runRehearsal(ctx)
        assertFalse("来源被删后试跑必须 FAIL：${after.note}", after.ok)
        val verdict = ports.collectCheck(ctx)
        assertTrue("来源被删后自检必须 FAIL：$verdict", verdict is SelfCheckVerdict.Fail)
        assertTrue((verdict as SelfCheckVerdict.Fail).reason.contains("DANGLING"))
    }

    // ── 生产调用点源码闸（②；防「只改测试手工读数、生产仍数顿号」） ──────────

    @Test
    fun 生产调用点_真实闸与真实来源接线都在() {
        fun src(rel: String): String = File(rel).let { if (it.isFile) it else File("app/$rel") }.readText()
        val io = src("src/main/java/com/example/zhengdao/baopu/agent/WishIOWiring.kt")
        val self = src("src/main/java/com/example/zhengdao/baopu/wish/WishSelfCheck.kt")
        val flow = src("src/main/java/com/example/zhengdao/baopu/wish/WishFlow.kt")
        assertTrue("rehearseContent 必须真调 OutputCitationGate.check", io.contains("OutputCitationGate.check("))
        assertTrue("rehearseContent 必须注入真实 OutputCitationSources.exists", io.contains("OutputCitationSources.exists(view)"))
        assertTrue("WishSelfCheck.checkContent 必须真调 OutputCitationGate.check", self.contains("OutputCitationGate.check(r.citations, r.exists, r.messages)"))
        assertTrue("WishFlow 装配必须传 strings.xml 的闸文案", flow.contains("citationMessages = citationMessages(appCtx)"))
        assertFalse("不许再用格式计数顶替核验", io.contains("citationCount("))
    }
}
