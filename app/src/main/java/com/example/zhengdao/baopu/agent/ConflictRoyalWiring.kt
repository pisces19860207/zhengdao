// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第五百三十七批（冲突入御案 · 裁决落账）：冲突卡上的 批/驳/搁置 与普通御案卡走**同一条**
// 御批账（[RoyalDecisionLedger]）；另外按派工单补一行 208（[DecisionLedger]），
// **复用既有 kind**（[DecisionKind.ADVISOR_OPINION]）——不新造 kind、不给 208 加字段。
//
// 为什么另写一个口而不是塞进 `RoyalDecisionLedger`：御批账记「对哪条意见怎么裁」，
// 208 记「这件事发生过」；两本账各记各的，混在一本会让抽检分母算错（278 分家的理由）。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionAppend
import com.example.zhengdao.baopu.DecisionDraft
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import com.example.zhengdao.baopu.DecisionRecord
import com.example.zhengdao.baopu.inspect.OpinionConflict
import com.example.zhengdao.core.RunLog
import java.io.File

/**
 * 第一千五百零四批：御批账→208 对账一次运行的结果（只计数，不改任何账行）。
 *
 * @param scanned 御批账上应有 208 的冲突裁定数（op 以 `cf:` 开头且时刻合法）
 * @param appended 这次真补写进 208 的行数
 * @param legacyHit 已由旧格式 `conflict:<id>` 行认领、跳过不补的条数
 * @param duplicate 新事件键已在 208 里、按幂等跳过的条数
 * @param failed 208 追加失败的条数（遇失败即停；0 或 1）
 * @param aborted 208 读不动／有坏行／账本根没装配 ⇒ 整次不写
 * @param reason 中止原因（成功或无事可做时为空串）
 */
internal data class Royal208ReconcileResult(
    val scanned: Int = 0,
    val appended: Int = 0,
    val legacyHit: Int = 0,
    val duplicate: Int = 0,
    val failed: Int = 0,
    val aborted: Boolean = false,
    val reason: String = "",
)

/** 1504：单条御批对账后的落点（循环里只做计数／遇失败即停）。 */
private enum class ReconcileOutcome { APPENDED, DUPLICATE, LEGACY, FAILED }

internal object ConflictRoyalWiring {

    /** 537 正常路径写进 208 的旧 evidence 前缀（`conflict:<conflict.id>`）；历史行一个字节不改。 */
    private const val LEGACY_EVIDENCE_PREFIX = "conflict:"

    /** 只有冲突御案才应有 208：冲突 id 固定 `cf:` 开头，普通御案意见 id 是 `op:` 开头。 */
    private const val CONFLICT_ID_PREFIX = "cf:"

    /**
     * 补偿行的稳定事件键（1504）：御批行身份＝意见 id（冲突御案即冲突卡键）＋裁定＋时刻。
     *
     * 为什么不与旧行 evidence 逐字相同：旧键 `conflict:<id>` 不含裁定与时刻，同一冲突先后被
     * 批/驳/搁置（或次日搁置到期再裁）会共用一键，`recordOnce` 会把后一次裁定当 DUPLICATE 吞掉；
     * 加上 `verdict.wire:atMs` 后每条御批行各自一键，重复对账仍只补一次。
     */
    internal fun reconcileEventKeyOf(decision: RoyalDecision): String =
        "$LEGACY_EVIDENCE_PREFIX${decision.opinionId}:${decision.verdict.wire}:${decision.atMs}"

    /** 回放里只留应有 208 的冲突御批，并按时刻升序补写。 */
    private fun conflictDecisions(): List<RoyalDecision> =
        RoyalDecisionLedger.replay()
            .filter { it.opinionId.startsWith(CONFLICT_ID_PREFIX) && it.atMs > 0L }
            .sortedBy { it.atMs }

    /**
     * 裁一次冲突：御批账一行（压制重复上卡）＋ 208 一行（决策中心可查）。
     *
     * 御批账是权威账：先落盘成功（并触发唯一 950 反馈入口），再记 208；御批账写失败 ⇒ null、不写 208。
     *
     * 1504：与 [reconcile] 同锁（`@Synchronized` 同一监视器）——正常御批写旧格式行走完后对账才看盘，
     * 对账补写新键行走完后正常御批才落盘，避免「旧行 + 新键行」同一条御批的竞态双写。
     *
     * @return 208 的那一行；没装配落点/御批账写失败 ⇒ null
     */
    @Synchronized
    fun record(
        conflict: OpinionConflict,
        verdict: RoyalVerdict,
        now: Long = System.currentTimeMillis(),
    ): DecisionRecord? {
        // 1472：950 反馈只由御批账落盘成功后的唯一入口触发；这里只把建议原文交给御批账，不再重复回调。
        val suggestion = "${conflict.a.gist}／${conflict.b.gist}"
        RoyalDecisionLedger.record(conflict.id, verdict, now, suggestion = suggestion) ?: return null
        val a = conflict.a
        val b = conflict.b
        return DecisionLedger.record(
            DecisionDraft(
                kind = DecisionKind.ADVISOR_OPINION,
                actor = DecisionActor.USER,
                reason = "御案冲突裁决（${verdict.cn}）：${a.gist}／${b.gist}",
                evidence = "conflict:${conflict.id}",
                before = "${a.source.name}:${a.gist} ／ ${b.source.name}:${b.gist}",
                after = verdict.cn,
                atMs = now,
                // 意见没有反方向：裁完就是把这一页翻过去，不在决策中心开"撤销裁决"的口子
                reversible = false,
            ),
        )
    }

    /**
     * 第一千五百零四批：**御批权威账 → 208 决策记录的幂等补偿（对账）入口**。
     *
     * 补偿窗口：`record` 的顺序是「写御批账 → 通知 950 → 写 208」。前两步成功后 208 写失败时，
     * 御批已永久生效、冲突卡被压制，但 208 没有那一行；本入口从御批账回放补齐，绝不回退御批、
     * 绝不重新触发 950 通知（只写 208）。
     *
     * 幂等与判重（与旧行兼容）：
     * - 只处理冲突御案的御批行（`op` 以 `cf:` 开头且 `at > 0`）；普通御案（`op:`）从来只落御批账，不补 208；
     * - 逐条按（意见 id＋裁定＋时刻）判重：旧格式 208 行（evidence=`conflict:<op>`、at 相同、
     *   after=verdict.cn）视为**已记账**，跳过且不改写历史行；新格式行（[reconcileEventKeyOf]）已存在也跳过；
     * - 缺失时走 [DecisionLedger.recordOnce]（方法锁内查重＋追加）：重启、重复运行、并发重放都只补一条；
     * - 208 读不动／有坏行／不是普通文件 ⇒ 整次不写（fail-safe、可重试）；单条写失败即停，下次重试；
     * - 补记行保持 208 既有字段形状与 [DecisionKind.ADVISOR_OPINION] 语义，只带御批账确有的
     *   （op／裁定／时刻），不编造冲突双方的 gist 或来源，也不修改御批账格式。
     *
     * 生产触发点：`BaopuRuntime` 装配收尾（`DecisionLedger.install` 与判决经验回灌之后）
     * 与 `TriggerWiring.onRunSettled` 收工同步链（两个账本根都已装配之后）。
     */
    @Synchronized
    fun reconcile(): Royal208ReconcileResult {
        val root = DecisionLedger.installedRoot()
            ?: return Royal208ReconcileResult(aborted = true, reason = "账本根未装配")
        val decisions = conflictDecisions()
        if (decisions.isEmpty()) return Royal208ReconcileResult()
        // 208 读盘失败／坏行：整次不写（也不往读不出来的账后硬追加），保留可重试状态。
        val existing = DecisionLedger.readAllStrict(root)
            ?: return Royal208ReconcileResult(
                scanned = decisions.size,
                aborted = true,
                reason = DecisionLedger.lastError ?: "决策记录读失败或碰到坏行",
            )
        var appended = 0
        var legacyHit = 0
        var duplicate = 0
        var failed = 0
        for (d in decisions) {
            when (reconcileOne(root, existing, d)) {
                ReconcileOutcome.APPENDED -> appended++
                ReconcileOutcome.LEGACY -> legacyHit++
                ReconcileOutcome.DUPLICATE -> duplicate++
                ReconcileOutcome.FAILED -> {
                    failed++
                    break
                }
            }
        }
        val result = Royal208ReconcileResult(decisions.size, appended, legacyHit, duplicate, failed)
        if (appended > 0 || failed > 0) {
            RunLog.log(
                "抱朴御批：208 回放对账｜应记=${result.scanned} 补记=$appended " +
                    "旧行已记=$legacyHit 幂等跳过=$duplicate 失败=$failed",
            )
        }
        return result
    }

    /** 单条御批对账：旧行认领 → 新键命中 → 走 [DecisionLedger.recordOnce] 补写。 */
    private fun reconcileOne(
        root: File,
        existing: List<DecisionRecord>,
        decision: RoyalDecision,
    ): ReconcileOutcome {
        if (hasLegacyRow(existing, decision)) return ReconcileOutcome.LEGACY
        val key = reconcileEventKeyOf(decision)
        if (existing.any { it.evidence == key }) return ReconcileOutcome.DUPLICATE
        return when (DecisionLedger.recordOnce(root, key, backfillDraft(decision))) {
            DecisionAppend.APPENDED -> ReconcileOutcome.APPENDED
            DecisionAppend.DUPLICATE -> ReconcileOutcome.DUPLICATE
            DecisionAppend.FAILED -> ReconcileOutcome.FAILED
        }
    }

    /** 旧格式 208 行（537 正常路径）是否已覆盖这条御批：三要素全同才算同一条，避免吞掉后一次裁定。 */
    private fun hasLegacyRow(rows: List<DecisionRecord>, d: RoyalDecision): Boolean =
        rows.any { row ->
            row.kind == DecisionKind.ADVISOR_OPINION &&
                row.evidence == "$LEGACY_EVIDENCE_PREFIX${d.opinionId}" &&
                row.atMs == d.atMs &&
                row.after == d.verdict.cn
        }

    /** 补偿补写的一行：字段形状同 208 既有行、kind 复用 ADVISOR_OPINION；只写御批账确有的信息。 */
    private fun backfillDraft(d: RoyalDecision): DecisionDraft = DecisionDraft(
        kind = DecisionKind.ADVISOR_OPINION,
        actor = DecisionActor.USER,
        reason = "御案冲突裁决（${d.verdict.cn}）：${d.opinionId}",
        evidence = reconcileEventKeyOf(d),
        before = "御批账回放补偿：${d.opinionId}",
        after = d.verdict.cn,
        atMs = d.atMs,
        reversible = false,
    )
}
