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

/**
 * 1527：一次冲突御批的结果状态。
 *
 * `COMPLETE`＝御批权威账、950 反馈、208 记录都已完成；
 * `AUTHORITY_EFFECTIVE_PENDING`＝权威账已生效，950 反馈或 208 记录至少一项待补（重试只补缺项，不重写权威账、不重发已成功反馈）；
 * `AUTHORITY_FAILED`＝权威账没落上（未写 208、未通知 950，可重试）。
 */
internal enum class RoyalConflictStatus {
    COMPLETE,
    AUTHORITY_EFFECTIVE_PENDING,
    AUTHORITY_FAILED,
}

/**
 * 1527：冲突御案一次用户决定的返回语义（替代原来只有「成功记录／null」二分的返回）。
 *
 * @param record 208 决策记录（完整成功或 208 已补齐时有值；208 待补时为空）
 * @param decision 御批权威账的裁定行（权威已生效时必有值；权威写失败时为空）
 * @param eventKey 稳定事件键（`conflict:<冲突 id>:<裁定 wire>:<决定时刻>`）
 * @param missing208 208 决策记录是否仍待补
 * @param missing950 950 反馈是否仍待补（部分写或写失败）
 * @param reason 给 UI 的可见原因（完整成功为空）
 */
internal data class RoyalConflictResult(
    val status: RoyalConflictStatus,
    val record: DecisionRecord? = null,
    val decision: RoyalDecision? = null,
    val eventKey: String = "",
    val missing208: Boolean = false,
    val missing950: Boolean = false,
    val reason: String = "",
) {
    val complete: Boolean get() = status == RoyalConflictStatus.COMPLETE
    val authorityEffective: Boolean get() = status != RoyalConflictStatus.AUTHORITY_FAILED

    companion object {
        fun failed(reason: String): RoyalConflictResult =
            RoyalConflictResult(RoyalConflictStatus.AUTHORITY_FAILED, reason = reason)

        fun complete(record: DecisionRecord, decision: RoyalDecision, eventKey: String): RoyalConflictResult =
            RoyalConflictResult(
                status = RoyalConflictStatus.COMPLETE,
                record = record,
                decision = decision,
                eventKey = eventKey,
            )

        fun pending(
            decision: RoyalDecision,
            record: DecisionRecord?,
            eventKey: String,
            missing208: Boolean,
            missing950: Boolean,
            reason: String,
        ): RoyalConflictResult = RoyalConflictResult(
            status = RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING,
            record = record,
            decision = decision,
            eventKey = eventKey,
            missing208 = missing208,
            missing950 = missing950,
            reason = reason,
        )
    }
}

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
     * 裁一次冲突：御批账一行（压制重复上卡）＋ 950 反馈 ＋ 208 一行（决策中心可查）。
     *
     * 1527 稳定事件键：`conflict:<冲突 id>:<裁定 wire>:<决定时刻>`。同一冲突、同一裁定、同一本地自然日
     * 的重复点击/重试/重启/重开页面都视为同一事件——复用当日首次裁定的 `atMs`，不追加第二条御批权威账、
     * 不重复触发 950；隔日再裁（如搁置到期后再裁）或改裁为另一裁定则是新事件，正常落新行。
     * 208 走 [DecisionLedger.recordOnce] 幂等写入（与 1504 的 `reconcileEventKeyOf` 同键；旧格式
     * `conflict:<id>` 行识别为已记、不改写历史行）。
     *
     * 御批账是权威账：先落盘成功（并触发唯一 950 反馈入口），再记 208；权威账写失败 ⇒ 不写 208、不通知 950。
     * 权威已生效但 950 或 208 未完成 ⇒ 返回 [RoyalConflictStatus.AUTHORITY_EFFECTIVE_PENDING]，
     * 调用方据此显示「已生效、待补」，重试只补缺项。
     *
     * 1504：与 [reconcile] 同锁（`@Synchronized` 同一监视器），避免正常御批与对账竞态双写。
     */
    @Synchronized
    fun record(
        conflict: OpinionConflict,
        verdict: RoyalVerdict,
        now: Long = System.currentTimeMillis(),
    ): RoyalConflictResult {
        // 1472：950 反馈只由御批账落盘后的唯一入口触发；这里只把建议原文交给御批账，不再重复回调。
        val suggestion = "${conflict.a.gist}／${conflict.b.gist}"
        val eventAt = sameDayEventAtOrNow(conflict.id, verdict, now)
        val royal = recordRoyal(conflict, verdict, eventAt, suggestion)
            ?: return RoyalConflictResult.failed(RoyalDecisionLedger.lastError ?: "御批账没落上")
        val eventKey = reconcileEventKeyOf(royal)
        val feedbackOk = RoyalDecisionLedger.feedbackSettled(royal, suggestion)
        val record208 = ensureDecision208(conflict, verdict, royal, eventKey)
        if (feedbackOk && record208 != null) {
            return RoyalConflictResult.complete(record208, royal, eventKey)
        }
        return RoyalConflictResult.pending(
            decision = royal,
            record = record208,
            eventKey = eventKey,
            missing208 = record208 == null,
            missing950 = !feedbackOk,
            reason = pendingReason(record208 == null, !feedbackOk),
        )
    }

    /** 同一冲突＋同一裁定＋同一本地自然日复用当日事件时刻（重试不换键）；否则用本次 `now` 开新事件。 */
    private fun sameDayEventAtOrNow(conflictId: String, verdict: RoyalVerdict, now: Long): Long {
        val today = RoyalDecisionLedger.dayOf(now)
        return RoyalDecisionLedger.replay()
            .filter {
                it.opinionId == conflictId && it.verdict == verdict &&
                    RoyalDecisionLedger.dayOf(it.atMs) == today
            }
            .maxByOrNull { it.atMs }
            ?.atMs ?: now
    }

    /** 御批权威账落盘入口（1472/1498 边界：唯一调用点保留原签名与建议参数）。 */
    private fun recordRoyal(
        conflict: OpinionConflict,
        verdict: RoyalVerdict,
        now: Long,
        suggestion: String,
    ): RoyalDecision? {
        val row = RoyalDecisionLedger.record(conflict.id, verdict, now, suggestion = suggestion) ?: return null
        return row
    }

    /** 208 幂等补齐：新键命中 / 旧格式 `conflict:<id>` 认领 ⇒ 不重复写；缺失按稳定事件键 `recordOnce`。 */
    private fun ensureDecision208(
        conflict: OpinionConflict,
        verdict: RoyalVerdict,
        royal: RoyalDecision,
        eventKey: String,
    ): DecisionRecord? {
        val root = DecisionLedger.installedRoot() ?: return null
        val existing = DecisionLedger.readAllStrict(root) ?: return null
        existing.firstOrNull { it.evidence == eventKey }?.let { return it }
        existing.firstOrNull { isLegacy208For(it, conflict, royal) }?.let { return it }
        val draft = normalDraft(conflict, verdict, royal.atMs, eventKey)
        return when (DecisionLedger.recordOnce(root, eventKey, draft)) {
            DecisionAppend.APPENDED -> DecisionLedger.readAllStrict(root)?.firstOrNull { it.evidence == eventKey }
            DecisionAppend.DUPLICATE -> DecisionLedger.readAllStrict(root)?.firstOrNull { it.evidence == eventKey }
            DecisionAppend.FAILED -> null
        }
    }

    /** 旧格式 208 行（537 历史行）是否已覆盖这次裁定：三要素全同才算，避免吞掉后一次裁定。 */
    private fun isLegacy208For(row: DecisionRecord, conflict: OpinionConflict, d: RoyalDecision): Boolean =
        row.kind == DecisionKind.ADVISOR_OPINION &&
            row.evidence == legacyEventKeyOf(conflict) &&
            row.atMs == d.atMs &&
            row.after == d.verdict.cn

    /** 537 历史 208 行的事件键字面式（旧行兼容识别，不追改历史行）。 */
    private fun legacyEventKeyOf(conflict: OpinionConflict): String = "conflict:${conflict.id}"

    /** 正常路径 208 草稿：字段形状与 537 一致，只有 evidence 改为稳定事件键。 */
    private fun normalDraft(
        conflict: OpinionConflict,
        verdict: RoyalVerdict,
        atMs: Long,
        eventKey: String,
    ): DecisionDraft = DecisionDraft(
        kind = DecisionKind.ADVISOR_OPINION,
        actor = DecisionActor.USER,
        reason = "御案冲突裁决（${verdict.cn}）：${conflict.a.gist}／${conflict.b.gist}",
        evidence = eventKey,
        before = "${conflict.a.source.name}:${conflict.a.gist} ／ ${conflict.b.source.name}:${conflict.b.gist}",
        after = verdict.cn,
        atMs = atMs,
        // 意见没有反方向：裁完就是把这一页翻过去，不在决策中心开"撤销裁决"的口子
        reversible = false,
    )

    /** 部分成功的用户可见原因：明确区分「已生效、缺项待补」与权威账失败。 */
    private fun pendingReason(missing208: Boolean, missing950: Boolean): String {
        val missing = listOfNotNull(
            if (missing950) "950 反馈待补" else null,
            if (missing208) "208 待补" else null,
        ).joinToString("、")
        val detail = if (missing208) DecisionLedger.lastError?.takeIf { it.isNotBlank() } else null
        val suffix = detail?.let { "（$it）" } ?: ""
        return "御批已生效，$missing，请再点一次补齐$suffix"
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
