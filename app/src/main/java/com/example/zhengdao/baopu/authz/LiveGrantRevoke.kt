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
//
// ## 第一千一百零七批（2026-12-03）· **「已停止」要有依据**
// 1081 留下一个洞：`stop` 是 `scope.launch { engine.stop() }` —— **异步调度**。而
// `RunEngine.stop()` 只做四件事（置位 `stopRequested`／砍流 `activeCall.cancel()`／
// 废确认 `confirmFlow.abandon()`／清队 `clearQueue`），**它返回时执行线程还在跑**：
// 真正的收尾要等步循环跑到下一个检查点、由 `settle()` 落终态。所以 1081 的
// `stopped = stopNow(...)` 只代表「**请求已发出**」，UI 那句「那一趟已经叫停」说早了。
//
// 这一批只做三件事，一件都不越界：
// 1. **给可观测依据**：引擎已有权威信号 `RunEngine.state`，终态由 `settle()` 里
//    `_state.value = state` 写下（`RunEngine.kt:4059`）。新口 [StopAwaitPort] 就是
//    「等到它离开在跑集合」，**不新造执行语义、不碰循环本体**；
// 2. **返回值二分**：[StopReceipt] 把「已请求」（[StopReceipt.Stopping]）与
//    「已确认终止」（[StopReceipt.Stopped]）分开，另有一格「本来就没跑」
//    （[StopReceipt.NotRunning]）——撤空闲会话不是「停掉了什么」；
// 3. **超时如实说**：窗口 3 秒（[STOP_CONFIRM_TIMEOUT_MS]）还没到终态 ⇒
//    `Stopping(timedOut = true)`，界面必须说「停止中／没等到确认」，不许说「已停止」。
//
// **顺序不变（R4）**：仍是 撤 → 停 → 落账。等待回执是「停」这一步内部的事，
// 它发生在撤销**之后**（[revoke] 里那个位置就是法条）。
package com.example.zhengdao.baopu.authz

import com.example.zhengdao.baopu.DecisionActor
import com.example.zhengdao.baopu.DecisionAppend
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
    /**
     * 发起叫停。
     *
     * ⚠️ 第一千一百零七批的要点：true **只表示「那一刻有一趟在跑、请求已经发出」**，
     * 不表示执行线程已经终止——`RunEngine.stop()` 只置位/砍流/废确认/清队，真正的
     * 收尾要等步循环跑到下一个检查点、由 `settle()` 落终态。想拿到「真的停了」，
     * 必须再经 [StopAwaitPort] 等回执（[StopReceipt] 就是这件事的两种结果）。
     *
     * @return true＝那一刻**确实有一趟在跑**且已发起叫停（false＝本来就空闲，不算停过）
     */
    fun stopNow(sessionId: Long): Boolean
}

/**
 * 「等到执行真的终止」的口（第一千一百零七批）。
 *
 * 为什么另开一个口而不是塞进 [RunStopPort]：一个是**动作**（发起），一个是**观察**（等终态）。
 * 合成一个口会让「只撤不停」的测试场景必须造一个假的等待器；分开之后，
 * 缺省不传＝只发请求（旧行为逐字保留），传了就多一道回执。
 *
 * 生产实现看的是引擎已有的权威信号（`RunEngine.state`，`settle()` 里那行
 * `_state.value = state`），**不新造任何执行语义**。
 */
internal fun interface StopAwaitPort {
    /**
     * @param timeoutMs 最多等多久
     * @return true＝窗口内看到引擎落到终态（ABORTED／DONE／IDLE，即不再「在跑」）
     */
    fun awaitStopped(timeoutMs: Long): Boolean
}

/**
 * 停的**回执**（第一千一百零七批：派工单 ②「返回值语义二分」）。
 *
 * 三种形态各有各的话，界面不许把它们说成同一句：
 * - [NotRunning]：撤的是空闲会话，没有要停的东西（不是「停了」）；
 * - [Stopped]：**有可观测依据**的终止（引擎已在终态）；
 * - [Stopping]：请求已发出、**没拿到确认**（这才是 1081 那个洞的形状）。
 */
internal sealed interface StopReceipt {

    /** 本来就没活（`stopNow` 回 false）：没有要停的东西。 */
    data object NotRunning : StopReceipt

    /** 已确认终止：窗口内看到引擎落到终态。 */
    data object Stopped : StopReceipt

    /**
     * 请求已发、没拿到确认。
     *
     * @param timedOut true＝等满了窗口还没到终态（可能卡在不可中断的工具调用里）；
     *   false＝调用方没给回执口，只能说「请求已发出」（测试/无引擎场景）
     */
    data class Stopping(val timedOut: Boolean) : StopReceipt
}

/** 一次撤销的结论（界面按这三态选话，不按文字猜）。 */
internal sealed interface LiveRevokeOutcome {

    /**
     * 撤成了。
     *
     * @param count 真撤掉几张（租约／授权各算一张）
     * @param stop 停的**回执**（第一千一百零七批：区分「已请求」与「已确认终止」）
     * @param accounted 这一笔落进 208 了没（没落上要**说出来**）
     */
    data class Revoked(val count: Int, val stop: StopReceipt, val accounted: Boolean) : LiveRevokeOutcome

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
 * @param awaitStop 回执口（第一千一百零七批；null ⇒ 只报到「请求已发出」，报不出「已停止」）
 * @param stopTimeoutMs 等回执的窗口（缺省 [STOP_CONFIRM_TIMEOUT_MS]）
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

    /**
     * 等「真的停了」的窗口（第一千一百零七批；默认值钉在这里，不散在界面里）。
     *
     * 为什么是 3 秒：引擎的停止检查点在**步边界与工具批之间**，且流式 Call 已被
     * `activeCall.cancel()` 砍掉（`RunEngine.stop` 的 P2-5）。一次正常收尾是毫秒级；
     * 3 秒还没到终态，几乎只可能是卡在一次不可中断的工具调用里——这时候
     * 如实说「没等到确认」比假装停了有用。宁可报「停止中」，不许谎报「已停止」。
     */
    const val STOP_CONFIRM_TIMEOUT_MS: Long = 3_000L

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
        awaitStop: StopAwaitPort? = null,
        stopTimeoutMs: Long = STOP_CONFIRM_TIMEOUT_MS,
        nowMs: Long,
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
        // ⚠️ 顺序是法条（R4）：**先撤再停**。停口在这里被调用时，上面那一步已经落定——
        // 判据 R4b 就是靠「停口被叫到的那一刻，授权已经不在覆盖里」来咬 V3 的。
        val receipt = stopAndConfirm(target.sessionId, stop, awaitStop, stopTimeoutMs)

        val accounted = account(target, nowMs, root, reason, actor)
        return LiveRevokeOutcome.Revoked(count = count, stop = receipt, accounted = accounted)
    }

    /**
     * 叫停 + 等回执（第一千一百零七批的核心）。
     *
     * 三步各自有明确的话，不许合并：
     * 1. 没活（`stopNow` 回 false）⇒ [StopReceipt.NotRunning]，不是「停了」；
     * 2. 有活 ⇒ 请求已发，**再**等窗口（有口就等，没口就只能报到请求已发）；
     * 3. 等到终态 ⇒ [StopReceipt.Stopped]；等满没到 ⇒ [StopReceipt.Stopping]。
     */
    private fun stopAndConfirm(
        sessionId: Long,
        stop: RunStopPort?,
        awaitStop: StopAwaitPort?,
        timeoutMs: Long,
    ): StopReceipt {
        val requested = stop?.stopNow(sessionId) ?: false
        if (!requested) return StopReceipt.NotRunning
        if (awaitStop == null) return StopReceipt.Stopping(timedOut = false)
        return if (awaitStop.awaitStopped(timeoutMs)) {
            StopReceipt.Stopped
        } else {
            StopReceipt.Stopping(timedOut = true)
        }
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

// ── 第一千一百零四批（2026-12-03）· 会话级收口 ──────────────────────────────
//
// 977 只在 `RunEngine.settle()` 收了 THIS_RUN/THIS_SKILL（第 4071 行），`ConfirmFlow.endSession`
// 虽有定义（第 447 行）却全仓零调用 ⇒ THIS_SESSION 授权（和 467 的租约）能一直活到进程退出。
// 这一刀只补**会话结束那一个时刻**的收口，run 收尾那一行一个字不动。
//
// 为什么复用 `revokeGrants(sessionId, null)` 而不是另造第二套清法：
//   · 这一口是 171/467/1007/1081 已定死的「全撤」语义（范围授权＋租约一起撤），
//     本批只**多一个调用点**，不碰撤销链本体；
//   · 单张撤销仍走上面的 [LiveGrantRevoke.revoke]（1081 那颗钮的 actor 是 USER），
//     会话收口是系统自动做的，账上 actor 记 AUTO——两种「谁收」不许混成一格。

/**
 * 一次会话收口的事实（**三态互斥**，第一千一百四十六批）。
 *
 * 1146 的病根就是把「撤销链抛异常」与「本来没有授权」挤进同一个 `count = 0`：
 * 调用方从此分不出「没得撤」和「撤失败了」。三态各自说各自的话，不许合并。
 */
internal sealed interface SessionRevokeOutcome {

    /**
     * 真撤成功。
     *
     * @param count 真撤掉的张数（范围授权＋租约各算一张）
     * @param accounted 这一笔落进 208 了没（没落上要说得出来）
     */
    data class Ok(val count: Int, val accounted: Boolean) : SessionRevokeOutcome

    /**
     * 撤销链自己抛了（盘/锁/并发异常）。**失败绝不许说成「没授权」**。
     *
     * @param reason 异常类名＋消息（日志与账上都要能追到），不许只写「失败」两个字
     * @param accounted 这一笔失败落进 208 了没（没落上也要说得出来）
     */
    data class Failed(val reason: String, val accounted: Boolean) : SessionRevokeOutcome

    /** 真撤返回 0——本来就没有／幂等重入。不写账，也不冒充失败。 */
    data object NothingToRevoke : SessionRevokeOutcome
}

/**
 * 会话结束/切换/删除时的授权收口（1104）。
 *
 * 顺序与 1081 一样是法条：先真撤 → 撤成了才落账。第二次进来时真撤返回 0，
 * 于是**不报错、也不写第二行**——幂等不是靠一句「已处理」的标记，
 * 而是靠账本事实本身（没有可撤的就没有可记的）。
 */
internal object SessionGrantRevoke {

    /** 账上看得出这是「会话收口」而不是人按的那颗撤销钮（1081 用 `grant_revoke:`）。 */
    const val EVIDENCE_PREFIX = "session_revoke:"

    /**
     * 失败行单独一个前缀（1146）。
     *
     * 与成功行分开筛：`session_revoke:` 数的是「真收回几张」，`session_revoke_failed:`
     * 数的是「没收回、授权可能还生效」。共用一串会让老判据把失败账当成功账，
     * 也让「失败被报成没授权」这种事在账上查不出来。
     */
    const val FAILED_EVIDENCE_PREFIX = "session_revoke_failed:"

    /** 事件键：同一会话同一时刻只有一行（账本 `recordOnce` 按 evidence 逐字查重）。 */
    fun eventKeyOf(sessionId: Long, nowMs: Long): String = "$EVIDENCE_PREFIX$sessionId:$nowMs"

    /** 失败事件键：同刻重入也按 `recordOnce` 去重，不补第二条失败账。 */
    fun failedEventKeyOf(sessionId: Long, nowMs: Long): String = "$FAILED_EVIDENCE_PREFIX$sessionId:$nowMs"

    fun revoke(
        sessionId: Long,
        /** 生产传 `ConfirmFlow::revokeGrants`（经 `RunEngine.revokeGrants` 转发）。 */
        revokeGrants: (sessionId: Long, key: String?) -> Int,
        nowMs: Long,
        /** 208 的落点目录（与 1081 同一处；null ⇒ 撤成但不落账，调用方要说出来）。 */
        root: File?,
    ): SessionRevokeOutcome {
        if (sessionId <= 0L) return SessionRevokeOutcome.NothingToRevoke

        // 1146 病根：原来把撤销链的异常吞成 0，于是「抛异常」与「本来没有」同格，
        // 失败被报成「无授权」。异常现在只走 Failed，一条返回路径都不许落到 0。
        val count = try {
            revokeGrants(sessionId, null)
        } catch (t: Exception) {
            val reason = "${t.javaClass.simpleName}: ${t.message.orEmpty()}"
            return SessionRevokeOutcome.Failed(
                reason = reason,
                accounted = accountFailure(sessionId, nowMs, root, reason),
            )
        }

        // 幂等靶心：重入时根本没得撤，既不抛错也不补第二条账。
        if (count <= 0) return SessionRevokeOutcome.NothingToRevoke
        val dir = root ?: return SessionRevokeOutcome.Ok(count = count, accounted = false)
        val key = eventKeyOf(sessionId, nowMs)
        val append = DecisionLedger.recordOnce(
            dir,
            key,
            DecisionDraft(
                kind = DecisionKind.TOOL_GRANT,
                // 谁收：会话收尾的自动动作，不是人按撤销钮（那一路记 USER，见 1081）。
                actor = DecisionActor.AUTO,
                reason = "会话结束自动收回会话级授权：$count 张",
                evidence = key,
                before = "生效中 $count 张（范围授权/租约）",
                after = "已收回（照旧逐次问）",
                atMs = nowMs,
                sessionId = sessionId,
                // 收回没有反方向；决策中心那颗通用撤销钮不许把它当可回滚行。
                reversible = false,
            ),
        )
        return SessionRevokeOutcome.Ok(
            count = count,
            accounted = append == DecisionAppend.APPENDED || append == DecisionAppend.DUPLICATE,
        )
    }

    /**
     * 撤销失败也落一行 208（1146 R3）——账上有痕才算「不许静默」。
     *
     * 与成功行分开：`before/after` 明写「未确认收回（授权可能仍生效）」，
     * `reason` 带异常类名＋消息；`actor` 仍是 AUTO（会话自动收口），
     * `reversible=false`（失败没有反方向）。盘坏写不进去 ⇒ 返回 false，
     * 调用方还要在界面上把这句话说出来。
     */
    private fun accountFailure(
        sessionId: Long,
        nowMs: Long,
        root: File?,
        reason: String,
    ): Boolean {
        val dir = root ?: return false
        val key = failedEventKeyOf(sessionId, nowMs)
        val append = DecisionLedger.recordOnce(
            dir,
            key,
            DecisionDraft(
                kind = DecisionKind.TOOL_GRANT,
                actor = DecisionActor.AUTO,
                reason = "会话收口撤销失败（授权可能仍生效）：$reason",
                evidence = key,
                before = "会话级授权未确认收回",
                after = "撤销失败，授权可能仍生效——需人工核",
                atMs = nowMs,
                sessionId = sessionId,
                reversible = false,
            ),
        )
        return append == DecisionAppend.APPENDED || append == DecisionAppend.DUPLICATE
    }
}
