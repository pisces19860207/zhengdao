// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百五十六批 · 五族凭据**消费侧**身份闸的装配缝判据（R2 四步端到端 + R3 即时 + R4 负例）。
//
// 病根：1244 把五族「签发成功」投行进绑定表，但五族实际使用仍走各自原判断路径 ⇒
// 身份撤销与凭据失效之间没有生产执行链。本文件走**真实签发点 + 真实使用点**：
//   · 签发：TaskGrantWire.openGrant（JVM 可跑的唯一一族，1244 已证明）；
//   · 使用：TaskGrantWire.decide（六步闸之前新增的「用前查身份」）。
// 四步之间**不重启、不换 filesDir、不重装** ⇒ 撤销当刻即被拒才成立。
package com.example.zhengdao.baopu.consequence

import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.RiskClass
import com.example.zhengdao.baopu.RiskDecision
import com.example.zhengdao.baopu.RiskVerdict
import com.example.zhengdao.baopu.agent.ToolCall
import com.example.zhengdao.baopu.authz.AuthzFixtures
import com.example.zhengdao.baopu.authz.GrantOffer
import com.example.zhengdao.baopu.authz.GrantWiring
import com.example.zhengdao.baopu.authz.ProcessEpoch
import com.example.zhengdao.baopu.authz.ShadowSignal
import com.example.zhengdao.baopu.authz.TaskGrantBoard
import com.example.zhengdao.baopu.authz.TaskGrantRuntime
import com.example.zhengdao.baopu.authz.TaskGrantWire
import com.example.zhengdao.baopu.authz.WiringDisposition
import com.example.zhengdao.baopu.authz.WiringResult
import com.example.zhengdao.baopu.inspect.ShadowVerdict
import com.example.zhengdao.baopu.plan.PlanContract
import com.example.zhengdao.baopu.plan.PlanStep
import java.io.File
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CredentialConsumeWiringTest {

    private val now = 1_760_000_000_000L
    private val entropy = "3f2504e0-4f89-11d3-9a0c-0305e82c3301"
    private val idA = "zdx-$entropy"
    private val wiring: GrantWiring = TaskGrantWire

    private lateinit var files: File
    private lateinit var ws: File
    private lateinit var ledgerRoot: File

    @Before
    fun setUp() {
        files = Files.createTempDirectory("zd1256-consume").toFile()
        ws = Files.createTempDirectory("zd1256-ws").toFile()
        ledgerRoot = Files.createTempDirectory("zd1256-ledger").toFile()
        DecisionLedger.install(ledgerRoot)
        ConsequenceWiring.install(files, now) { entropy }
        TaskGrantRuntime.resetForTest()
        TaskGrantBoard.resetForTest()
        File(ws, "notes/a.md").apply { parentFile?.mkdirs(); writeText("初稿") }
    }

    @After
    fun tearDown() {
        TaskGrantRuntime.resetForTest()
        TaskGrantBoard.resetForTest()
        ConsequenceWiring.uninstallForTest()
        DecisionLedger.uninstallForTest()
        listOf(files, ws, ledgerRoot).forEach { it.deleteRecursively() }
    }

    /** 走真实签发点开一张单，返回投行时用的 handle（grantId）。 */
    private fun openGrant(): String {
        val contract = PlanContract(
            goal = "整理稿子",
            steps = listOf(PlanStep(1, "写第一稿", listOf("notes/a.md"), RiskClass.R2)),
            touches = listOf("notes/a.md"),
            readonly = emptyList(),
            expectedAsks = 0,
            stopIf = emptyList(),
        )
        val epoch = ProcessEpoch.current
        val mono = TaskGrantWire.monoMs()
        val offer: GrantOffer = TaskGrantWire.buildOffer(contract, ws, 7L, epoch, mono, now).first
            ?: throw AssertionError("这一轮没生成候选单，开不了")
        val result = TaskGrantWire.openGrant(
            offer, AuthzFixtures.fullSelection(offer.facts), ws, epoch, mono, now,
        )
        assertTrue("开单没成：${result.reason}", result.installed)
        return result.grantId
    }

    /** 走真实使用点：注入 CONSISTENT 影子让六步闸本来会放行，以便单独看身份闸的拦截。 */
    private fun use(opId: String): WiringResult = wiring.decide(
        call = ToolCall(
            opId,
            "write_file",
            JSONObject().put("path", "notes/a.md").put("content", "新稿子"),
        ),
        targets = listOf(File(ws, "notes/a.md")),
        verdict = RiskVerdict(risk = RiskClass.R2, decision = RiskDecision.PROCEED),
        root = ws,
        isWrite = true,
        nowMonoMs = TaskGrantWire.monoMs(),
        epoch = ProcessEpoch.current,
        shadow = ShadowSignal.Rehearsed(ShadowVerdict.CONSISTENT),
    )

    private fun revoke() {
        val outcome = ConsequenceWiring.mutateIdentity(
            IdentityMutation(actor = IdentityRules.ACTOR_USER, op = IdentityRules.OP_REVOKE),
            now + 1,
        )
        assertTrue("撤销必须成功：$outcome", outcome.startsWith("已改"))
    }

    // ── R2：四步端到端（签发 → 使用通过 → 撤销 → 再使用被拒） ────────────────

    @Test
    fun `R2_签发_使用通过_撤销_再使用被拒`() {
        // ① 签发（1244 的投行侧）：绑定表出现这一族这一 handle。
        val grantId = openGrant()
        val row = CredentialStore.load(files).firstOrNull {
            it.kind == CredentialKind.TASK_GRANT && it.handle == grantId
        }
        assertNotNull("签发成功的 grantId 必须在绑定表按 handle 查得到", row)
        assertEquals(idA, row!!.owner)

        // ② 使用通过（1256 的消费侧）：同一条真实 decide 链，六步闸给 ALLOW。
        val first = use("op-before")
        assertEquals(
            "签发后在用身份下使用必须通过（否则消费闸误伤正常路径）：${first.note}",
            WiringDisposition.ALLOW,
            first.disposition,
        )
        assertEquals(6, first.decision!!.steps.count { it.passed == true })

        // ③ 撤销（只改身份表状态，不删凭据行、不重启）。
        revoke()
        assertEquals("撤销后在用 id 为空", "", ConsequenceWiring.executorId())

        // ④ 再使用被拒：同进程、同一 filesDir、中间没有 install()/uninstallForTest()。
        val second = use("op-after")
        assertEquals("撤销后必须被拒——放行即病根未除", WiringDisposition.UNAUTHORIZED, second.disposition)
        assertNull("必须从身份闸就返回，没走到六步闸（decision 为空）", second.decision)
        assertTrue("拒因必须点名身份，不能糊成六步读数：${second.note}", second.note!!.contains("身份已失效"))

        // 失效 ≠ 删除：绑定行必须还在，撤销只改身份表。
        assertNotNull(
            "撤销后凭据行不许删（历史账要查得到是谁在什么时候放行的）",
            CredentialStore.load(files).firstOrNull { it.handle == grantId },
        )
    }

    // ── R3：撤销后立即失效（不是下次启动） ─────────────────────────────────

    @Test
    fun `R3_撤销当刻即拒_中间不重启不重装`() {
        val grantId = openGrant()
        assertEquals("撤销前必须放行", WiringDisposition.ALLOW, use("op-1").disposition)

        revoke()
        // 刻意不调用 install()/uninstallForTest()——若实现靠"下次启动读盘"这里必红。
        val denied = use("op-2")
        assertEquals("撤销当刻、不重启就必须被拒", WiringDisposition.UNAUTHORIZED, denied.disposition)
        assertTrue(denied.note!!.contains("身份已失效"))

        // 盘上确认：凭据 owner 仍是那个 id，但身份表里它已是 REVOKED ⇒ 闸口读盘即变。
        val row = CredentialStore.load(files).first { it.handle == grantId }
        assertEquals(idA, row.owner)
        assertTrue("身份表必须已是撤销态", IdentityStore.load(files).none { it.state == IdentityState.ACTIVE })
        assertFalse("此刻该 handle 已不在闸口放行集里", ConsequenceWiring.credentialPermitted(row.kind, row.handle, now))
    }

    // ── R4：未持身份的凭据仍被拒（负例，不许为通过而放宽） ──────────────────

    @Test
    fun `R4_未持身份和未投行的凭据仍被拒`() {
        val unbound = "task:unbound@1"
        assertTrue(
            "夹具得先落盘",
            ConsequenceWiring.bankCredential(
                Credential(CredentialKind.TASK_GRANT, unbound, CredentialBinding.UNBOUND, now),
            ),
        )
        assertFalse(
            "owner=UNBOUND 且未进迁移期 ⇒ NeedsHuman ⇒ 仍拒",
            ConsequenceWiring.credentialPermitted(CredentialKind.TASK_GRANT, unbound, now),
        )
        assertFalse(
            "绑定表里根本没有的 handle ⇒ fail-closed 仍拒",
            ConsequenceWiring.credentialPermitted(CredentialKind.TASK_GRANT, "task:never@9", now),
        )
        // 正例对照：证明闸不是恒 false（否则负例绿得没有意义）。
        val grantId = openGrant()
        assertTrue(
            "同族挂了在用身份的凭据必须仍放行",
            ConsequenceWiring.credentialPermitted(CredentialKind.TASK_GRANT, grantId, now),
        )
    }
}
