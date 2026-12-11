// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百五十七批 · 五族凭据投行**失败回执**的判据（R2 回执样例 + R3 注入写表失败）。
//
// 病根：签发点 `issue(...)?.let { bankCredential(it) }` 把返回值丢掉 ⇒ 写表失败时
// 动作照旧成功、绑定表没有这一行、也没有任何地方留下痕迹。本文件钉两件事：
//   · R2：写表失败时必须落一条「凭据归属未记」的账，原因句可直接给人看（逐字断言，当样例）；
//   · R3：注入写表失败 ⇒ 开单照旧成功（操作继续），但账上有记录、绑定表无行、
//         消费闸仍拒（fail-closed 未放宽，1244 口径）。
//
// 为什么选 TASK_GRANT：五族里只有它整条签发链在 JVM 单测可跑（无 SP/Keystore/Context）；
// 其余四族的回执调用点由 R1 的 file:行门禁逐族钉住。
package com.example.zhengdao.baopu.consequence

import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.DecisionRecord
import com.example.zhengdao.baopu.RiskClass
import com.example.zhengdao.baopu.authz.AuthzFixtures
import com.example.zhengdao.baopu.authz.GrantOffer
import com.example.zhengdao.baopu.authz.OpenResult
import com.example.zhengdao.baopu.authz.ProcessEpoch
import com.example.zhengdao.baopu.authz.TaskGrantBoard
import com.example.zhengdao.baopu.authz.TaskGrantRuntime
import com.example.zhengdao.baopu.authz.TaskGrantWire
import com.example.zhengdao.baopu.plan.PlanContract
import com.example.zhengdao.baopu.plan.PlanStep
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CredentialReceiptWiringTest {

    private val now = 1_760_000_000_000L
    private val entropy = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"
    private val idA = "zdx-$entropy"

    private lateinit var files: File
    private lateinit var ws: File
    private lateinit var ledgerRoot: File

    @Before
    fun setUp() {
        files = Files.createTempDirectory("zd1257-creds").toFile()
        ws = Files.createTempDirectory("zd1257-ws").toFile()
        ledgerRoot = Files.createTempDirectory("zd1257-ledger").toFile()
        DecisionLedger.install(ledgerRoot)
        ConsequenceWiring.install(files, now) { entropy }
        TaskGrantRuntime.resetForTest()
        TaskGrantBoard.resetForTest()
    }

    @After
    fun tearDown() {
        TaskGrantRuntime.resetForTest()
        TaskGrantBoard.resetForTest()
        ConsequenceWiring.uninstallForTest()
        DecisionLedger.uninstallForTest()
        listOf(files, ws, ledgerRoot).forEach { it.deleteRecursively() }
    }

    /** 真开一单（与生产同一条路：候选 → 208 记批准 → 装快照 → 投行 → 板认单）。 */
    private fun openGrant(): OpenResult {
        File(ws, "docs/稿子.md").apply { parentFile?.mkdirs(); writeText("初稿") }
        val contract = PlanContract(
            goal = "整理稿子",
            steps = listOf(PlanStep(1, "写第一稿", listOf("docs/稿子.md"), RiskClass.R2)),
            touches = listOf("docs/稿子.md"),
            readonly = emptyList(),
            expectedAsks = 0,
            stopIf = emptyList(),
        )
        val epoch = ProcessEpoch.current
        val mono = TaskGrantWire.monoMs()
        val offer: GrantOffer = TaskGrantWire.buildOffer(contract, ws, 7L, epoch, mono, now).first
            ?: throw AssertionError("这一轮没生成候选单，开不了")
        return TaskGrantWire.openGrant(offer, AuthzFixtures.fullSelection(offer.facts), ws, epoch, mono, now)
    }

    /**
     * 注入「绑定表写不下去」：把 `执行体/凭据绑定.json` 先占成**非空目录**。
     * [CredentialStore.save] 的转正一步是 `delete()` 旧文件再 `renameTo()`；同名路径是非空目录时
     * `delete()` 必失败（空目录会被删掉，所以里面必须放一个占位文件）⇒ 返回 false。
     * 比只读文件跨平台更确定（Windows 上只读文件仍可能被替换）。
     */
    private fun failBanking() {
        val f = ConsequenceDirs.credentialFile(files)
        f.parentFile?.mkdirs()
        assertTrue("占位目录没建起来：$f", f.mkdirs())
        File(f, "占位").writeText("非空目录：delete() 必失败", Charsets.UTF_8)
    }

    private fun receipts(): List<DecisionRecord> =
        DecisionLedger.read(ledgerRoot).filter { it.evidence.startsWith("cred_unbanked:") }

    // ── R2：失败回执的样例（逐字断言，报告直接引用这句）──────────────────────

    @Test
    fun `R2_写表失败的回执样例_原因与handle可读`() {
        failBanking()
        val opened = openGrant()
        assertTrue("开单必须成功（动作不回滚）", opened.installed)

        val row = receipts().single()
        assertEquals(DecisionKind.IDENTITY_STATE, row.kind)
        assertEquals("cred_unbanked:task_grant:${opened.grantId}", row.evidence)
        assertEquals(now, row.atMs)
        assertEquals("回执也要带中央盖章的在用身份", idA, row.executor)
        assertEquals(
            "凭据归属未记：任务授权租约（task_grant）handle=${opened.grantId} 已签发但没写进绑定表——绑定表写失败；" +
                "消费侧按 kind+handle 查不到 ⇒ 这条凭据不会被放行（fail-closed，1244 口径）",
            row.reason,
        )
    }

    // ── R3：注入写表失败 ⇒ 操作继续 + 有记录 + 消费侧仍拒 ──────────────────────

    @Test
    fun `R3_注入写表失败_操作成功但归属未记有记录`() {
        failBanking()
        val opened = openGrant()

        // 1. 操作可以继续：这张单照旧开成（投行不改授权判定）。
        assertTrue("写表失败不许阻断开单：${opened.reason}", opened.installed)

        // 2. 归属没记：绑定表里查不到这张单（load 读不到那条，且整表不可用）。
        assertTrue(
            "写表失败时绑定表不该出现这张单",
            CredentialStore.load(files).none { it.kind == CredentialKind.TASK_GRANT && it.handle == opened.grantId },
        )

        // 3. 必须留下「归属未记」的记录（账本可读，重启后还在）。
        val row = receipts().single()
        assertTrue("回执必须点名族与 handle", row.reason.contains("task_grant") && row.reason.contains(opened.grantId))
        assertTrue("回执必须说清原因", row.reason.contains("绑定表写失败"))

        // 4. fail-closed 未放宽：消费闸按 kind+handle 查不到 ⇒ 仍拒。
        assertFalse(
            "没投行的凭据必须仍被拒——放宽这条等于把病根换成假绿",
            ConsequenceWiring.credentialPermitted(CredentialKind.TASK_GRANT, opened.grantId, now),
        )
    }

    // ── 对照：写表成功 ⇒ 表里有行、不放回执（失败回执不是每次都写）──────────────

    @Test
    fun `S1_写表成功_归属已记且不写回执`() {
        val opened = openGrant()

        assertTrue("开单必须成功", opened.installed)
        val row = CredentialStore.load(files)
            .firstOrNull { it.kind == CredentialKind.TASK_GRANT && it.handle == opened.grantId }
            ?: throw AssertionError("写表成功时绑定表必须有这一行")
        assertEquals(idA, row.owner)
        assertTrue("已投行的 handle 消费闸应放行", ConsequenceWiring.credentialPermitted(CredentialKind.TASK_GRANT, opened.grantId, now))
        assertTrue("成功路径不该写「归属未记」的回执", receipts().isEmpty())
    }
}
