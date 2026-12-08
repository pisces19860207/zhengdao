// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百四十四批 · 五族凭据写侧投行的**装配缝判据**（R2 端到端 + R3 负例）。
//
// 病根：`CredentialBinding.issue` 定义在 consequence 包、全仓零调用 ⇒ 绑定表永远空 ⇒
// 消费侧按 kind+handle 查不到 ⇒ fail-closed 全拒。本文件钉两件事：
//   · R2：走**真实签发点** TaskGrantWire.openGrant（JVM 可跑，见 TaskGrantWireBehaviorTest）
//         开一张单 ⇒ 投行 ⇒ 从盘读回绑定表 ⇒ CredentialStore.permitted 放行；
//   · R3：同一张表上**没投行**的 handle 照旧拒——fail-closed 不许因为本批被放宽。
//
// 为什么端到端选 TASK_GRANT：五族里只有它整条签发链在 JVM 单测可跑（无 SP/Keystore/Context）；
// 其余四族的 issue 调用点由 R1 的 file:行门禁逐族钉住，报告逐一给调用点。
package com.example.zhengdao.baopu.consequence

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.RiskClass
import com.example.zhengdao.baopu.RiskDecision
import com.example.zhengdao.baopu.RiskVerdict
import com.example.zhengdao.baopu.authz.AuthzFixtures
import com.example.zhengdao.baopu.authz.GrantOffer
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CredentialIssueWiringTest {

    private val now = 1_760_000_000_000L
    private val entropy = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"
    private val idA = "zdx-$entropy"

    private lateinit var files: File
    private lateinit var ws: File
    private lateinit var ledgerRoot: File

    @Before
    fun setUp() {
        files = Files.createTempDirectory("zd1244-creds").toFile()
        ws = Files.createTempDirectory("zd1244-ws").toFile()
        ledgerRoot = Files.createTempDirectory("zd1244-ledger").toFile()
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
    private fun openGrant(): Pair<String, Long> {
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
        val wall = now
        val offer: GrantOffer = TaskGrantWire.buildOffer(contract, ws, 7L, epoch, mono, wall).first
            ?: throw AssertionError("这一轮没生成候选单，开不了")
        val result = TaskGrantWire.openGrant(
            offer, AuthzFixtures.fullSelection(offer.facts), ws, epoch, mono, wall,
        )
        assertTrue("开单没成：${result.reason}", result.installed)
        return result.grantId to wall
    }

    // ── R2：签发 → 投行 → allows 通过 ───────────────────────────────────────

    @Test
    fun `R2_真实签发出一单后绑定表查得到_handle被放行`() {
        val (grantId, wall) = openGrant()

        // 1. 表已落盘（签发点调用 issue + bankCredential 的结果）。
        val creds = CredentialStore.load(files)
        assertNotNull("绑定表文件必须在签发成功后出现", credFileExists())
        assertTrue("绑定表里应有一张 TASK_GRANT", creds.any { it.kind == CredentialKind.TASK_GRANT })

        // 2. 按 handle 查得到，且 owner 就是当前在用身份。
        val row = creds.firstOrNull { it.kind == CredentialKind.TASK_GRANT && it.handle == grantId }
        assertNotNull("签发出的 grantId 必须能在绑定表按 handle 查到", row)
        assertEquals(idA, row!!.owner)
        assertEquals(wall, row.issuedAtMs)

        // 3. 端到端闸口放行（消费侧按 kind+handle 取回这条 → 问闸口）。
        assertTrue(
            "签发→投行后这条 handle 必须被闸口放行（否则病根仍在）",
            CredentialStore.permitted(files, row, wall),
        )
    }

    // ── R3：没投行的 handle 仍被拒（不许放宽 fail-closed） ─────────────────────
    //
    // 口径（与 ConsequenceStore.kt:232 的注释同义）：`CredentialStore.permitted` 只判
    // 「传进来这条的 owner 在不在用」，它**不查绑定表**——这是 R4 不许改的既有语义。
    // 所以"未投行的 handle 被拒"落在**消费侧**：先按 kind+handle 从绑定表查，查不到就没有
    // 可判的凭据 ⇒ 拒。这里用一个消费侧 helper 表达它（不新增生产代码，只测语义）。

    /** 消费侧：按 kind+handle 查绑定表，查不到就拒；查到再问闸口。 */
    private fun consumed(kind: CredentialKind, handle: String, atMs: Long): Boolean {
        val row = CredentialStore.load(files).firstOrNull { it.kind == kind && it.handle == handle }
            ?: return false
        return CredentialStore.permitted(files, row, atMs)
    }

    @Test
    fun `R3_没有投行的handle消费侧查不到_仍被拒`() {
        val (grantId, wall) = openGrant() // 表里只有这一张单

        // 已投行的这条：消费侧查得到 → 放行（正面对照，证明"投行"确实管用）。
        assertTrue("已投行的 handle 应被消费侧放行", consumed(CredentialKind.TASK_GRANT, grantId, wall))

        // 未投行的 handle：绑定表里根本没有这条 ⇒ 消费侧拒（fail-closed，不因本批被放宽）。
        val neverIssued = "task:never-issued@9"
        assertNull(
            "未投行的 handle 不该出现在绑定表里",
            CredentialStore.load(files).firstOrNull { it.handle == neverIssued },
        )
        assertFalse(
            "未投行的 handle 必须被拒——放宽这条等于把病根换成假绿",
            consumed(CredentialKind.TASK_GRANT, neverIssued, wall),
        )
    }

    private fun credFileExists(): File? =
        ConsequenceDirs.credentialFile(files).takeIf { it.isFile }
}
