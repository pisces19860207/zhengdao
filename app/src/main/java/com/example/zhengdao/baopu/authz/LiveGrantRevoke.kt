// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零八十一批（2026-12-02）· **撤销授权/租约的接线**（派工单 G-8）。
//
// ## 为什么要有这一层
// `ConfirmFlow.revokeGrants`（第 456 行）在 1078 的对账里被点成「全仓只有定义处」——
// 撤销链早就写好了，界面没有第二个调用点 ⇒ 典型的**假按钮**。本批只补这一步：
// 记录页「生效中的授权」那一栏的一颗钮 → 撤销链 → **停掉那一刻正在跑的执行** → 落账。
//
// ## 三件事的顺序是法条（不许调换）
// 1. **先真撤**：范围授权走 `revokeGrants`（171/1007 的链），租约走 `LeaseStore.revoke`
//    （467/1047 的链，`revokeGrants(null)` 内部也是这一口）。撤不动（已过期/已撤/会话已清）
//    ⇒ 直接回 [LiveRevokeOutcome.Nothing]，**不叫停、不落账**——没撤成却停一趟活，
//    那是拿一个人的动作去停另一个人没干的事。
// 2. **再叫停**：撤成了就**现在**叫停那一趟（[RunStopPort]）。「下次启动不跑」不算数
//    （派工单 V2 的靶心）：租约是这一趟的通行证，证被收回的那一刻，正在跑的执行必须停。
//    叫停实现就是用户按「停止」那一条既有的闸（`RunEngine.stop`：置位＋砍流＋废确认＋清队），
//    本批**不另造**停止语义。
// 3. **最后落账**：撤成之后补一行 208（[DecisionKind.TOOL_GRANT]，`reversible=false`——
//    撤销没有反方向，标可回滚就是骗人）。四格必齐：谁撤（`actor`，固定 `USER`）／何时
//    （`atMs`）／撤了哪张（`evidence=grant_revoke:<ref>`，`rollbackRef=ref`）／原因（`reason`）。
//    账没写进去 ⇒ 撤销照完成（它已经发生了），但**要说出「没落上账」**，不许静默吞掉。
//
// ## 为什么不新造 kind
// 派工单 ③ 的原话是「落 `TOOL_GRANT`/审计账」。`DecisionKind` 是闭集（`ofWire` 认不出就
// 不渲染），208 那张「点名的十类」`REQUIRED` 也不该为这一格开口子；276 的「撤销本单」同样
// 复用了既有 kind 而不是自造一个 `tool_grant_revoke`。所以这里只借 `TOOL_GRANT` 这一格，
// 用 `evidence` 前缀 `grant_revoke:` 把「授予」与「收回」分得开（抽检按前缀筛得出）。
package com.example.zhengdao.baopu.authz

import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionDraft
import com.example.zhengdao.baopu.DecisionKind
import com.example.zhengdao.baopu.DecisionLedger
import java.io.File

/** 撤销的是哪一路（两本账、两条链：171 的范围授权 / 467 的租约）。 */
internal enum class LiveGrantKind(val wire: String) {
    /** 租约（按类目＋范围，可撤单张）。 */
    LEASE("lease"),

    /** 范围授权（按「工具＋全部参数」精确匹配的 key）。 */
    SCOPE("scope"),
    ;

    companion object {
        fun ofWire(wire: String): LiveGrantKind? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * 一行「生效中的授权」的**事实格**（标题/副标题由界面从资源拼；这一层不碰 Context）。
 *
 * @param ref 撤销链认的那一格：`LEASE` ⇒ 租约 id（`ls-…`）；`SCOPE` ⇒ decision key
 * @param label 人话（日志与账行用；空串＝调用方没给）
 */
internal data class LiveGrantTarget(
    val kind: LiveGrantKind,
    val sessionId: Long,
    val ref: String,
    val label: String = "",
)

/**
 * 「现在就停」的口（生产实现＝用户按停止那条闸；测试给假口数调用次数）。
 *
 * 为什么是函数口而不是直接调 `RunEngine`：这一层在 `baopu/authz`，引擎在 `agent/`，
 * 反过来依赖就是双向耦合；且判据（撤成没成、停没停）要能在 JVM 里直测。
 */
internal fun interface RunStopPort {
    /** @return true＝那一刻**确实有一趟在跑**并被叫停（false＝本来就空闲，不算停过） */
    fun stopNow(sessionId: Long): Boolean
}

/** 一次撤销的结论（界面按这三态选话，不按文字猜）。 */
internal sealed interface LiveRevokeOutcome {

    /**
     * 撤成了。
     *
     * @param count 真撤掉几张（租约／授权各算一张）
     * @param stopped 撤销那一刻有执行在跑、已叫停（false＝本来就空闲）
     * @param accounted 这一笔落进 208 了没（没落上要**说出来**）
     */
    data class Revoked(val count: Int, val stopped: Boolean, val accounted: Boolean) : LiveRevokeOutcome

    /** 没有可撤的（已过期／已撤过／会话已清）——R5：界面必须明说，不许静默。 */
    data object Nothing : LiveRevokeOutcome

    /** 撤销链自己抛了（盘/锁异常）：如实报一句，不吞。 */
    data class Failed(val note: String) : LiveRevokeOutcome
}

/**
 * 撤销一颗（唯一实现；记录页的钮、以后的探针都走这里，免得出现第二个撤销口径）。
 *
 * @param revokeGrants 生产传 `ConfirmFlow::revokeGrants`（`RunEngine.revokeGrants` 转发）；
 *   测试可传真的那一个实例的方法引用，**不 mock 撤销链**
 * @param stop 叫停口（null ⇒ 只撤不停，仅测试/无引擎场景用）
 * @param root 208 的落点目录（null ⇒ 撤成但不落账，界面会说「没落上」）
 * @param reason 账行上那句原因（界面给的是「你在决策中心撤了这条授权」这类人话）
 */
internal object LiveGrantRevoke {

    /** 账上那格前缀（与「授予」分得开；抽检按它筛得出「收回」这一路）。 */
    const val EVIDENCE_PREFIX = "grant_revoke:"

    /** 记录页行的 id 前缀（`live:scope:<key>` / `live:lease:<id>`）。 */
    const val ROW_ID_PREFIX = "live:"

    /** 租约账上 `why` 那一格（`LeaseLedger` 的既有词表：`user`＝人撤）。 */
    const val WHY_USER = "user"

    /** 行 id（界面 ↔ 控制器只传这一格；ref 里的 `:`／`|` 不影响解析——只按第一个分隔切）。 */
    fun rowIdOf(kind: LiveGrantKind, ref: String): String = ROW_ID_PREFIX + kind.wire + ":" + ref

    fun rowIdOf(target: LiveGrantTarget): String = rowIdOf(target.kind, target.ref)

    /** 行 id ⇒ 撤销目标（认不出／不是本栏的行 ⇒ null，界面按 null 当没点）。 */
    fun targetOfRowId(id: String, sessionId: Long): LiveGrantTarget? {
        if (!id.startsWith(ROW_ID_PREFIX)) return null
        val rest = id.removePrefix(ROW_ID_PREFIX)
        val kind = LiveGrantKind.ofWire(rest.substringBefore(':')) ?: return null
        val ref = rest.substringAfter(':', "")
        if (ref.isBlank()) return null
        return LiveGrantTarget(kind = kind, sessionId = sessionId, ref = ref)
    }

    fun revoke(
        target: LiveGrantTarget,
        revokeGrants: (sessionId: Long, key: String?) -> Int,
        stop: RunStopPort? = null,
        nowMs: Long = System.currentTimeMillis(),
        root: File? = null,
        reason: String = "",
        actor: DecisionActor = DecisionActor.USER,
    ): LiveRevokeOutcome {
        val count = runCatching {
            when (target.kind) {
                // 171 的范围授权：撤这一个 key（key 为空才是「全撤」——这是 467 的口径，
                // 单行撤销永远不许落到全撤那一支上）。
                LiveGrantKind.SCOPE -> revokeGrants(target.sessionId, target.ref)
                // 467 的租约：按 id 撤单张（`revokeGrants(null)` 内部也是这一口）。
                LiveGrantKind.LEASE -> LeaseStore.revoke(target.sessionId, target.ref, WHY_USER, nowMs)
            }
        }.getOrElse { return LiveRevokeOutcome.Failed(it.javaClass.simpleName) }

        if (count <= 0) return LiveRevokeOutcome.Nothing

        // 撤成了 ⇒ **现在**叫停（这一趟的通行证已经收回，没有理由让它跑完）。
        val stopped = stop?.stopNow(target.sessionId) ?: false

        val accounted = account(target, nowMs, root, reason, actor)
        return LiveRevokeOutcome.Revoked(count = count, stopped = stopped, accounted = accounted)
    }

    /** 撤销本身进 208（四格：谁撤／何时／撤哪张／原因）。@return 落上了没 */
    private fun account(
        target: LiveGrantTarget,
        nowMs: Long,
        root: File?,
        reason: String,
        actor: DecisionActor,
    ): Boolean {
        if (root == null) return false
        val what = target.label.ifBlank { target.ref }
        val row = DecisionLedger.recordTo(
            root,
            DecisionDraft(
                kind = DecisionKind.TOOL_GRANT,
                // 谁撤：人按的钮。写成 AUTO/系统就是把「谁收回了授权」这一格抹掉（V3 靶心）。
                actor = actor,
                reason = reason.ifBlank { "撤销授权：$what" },
                evidence = EVIDENCE_PREFIX + target.ref,
                before = "生效中（这一单免问）",
                after = "已撤销（照旧逐次问）",
                atMs = nowMs,
                sessionId = target.sessionId,
                rollbackRef = target.ref,
                // 撤销不可再撤销：这两格自己就是收回。
                reversible = false,
            ),
        )
        return row != null
    }
}
