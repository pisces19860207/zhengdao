// 独立开发声明：本文件为本项目原创，不含第三方源码拷贝。
//
// 第五百一十一批 · **事件驱动**的那一截（判据④：不做常驻轮询）。
//
// 入口只有一处：[com.example.zhengdao.ui.baopu.BaopuChatController] 的收工家族
// （`EngineEvent.Settled` —— 单活跃门已释放、`run_log` 已落库，是"这一轮真结束了"的
// 唯一权威信号，432/428 收尾触发都用它）。
//
// 为什么在这里问负载：累计任务数／工具调用数都写在 `run_trace`／`run_log` 里，
// 收工时正是"刚写完一批"的时刻；判据层自己不看时钟也不读库（[Opportunistic] 只收数）。
//
// 两条纪律：
// 1. **顺序问、不并发**：先暗卫（轻）后巡按（重），两件各自抢 [HeavyWork] 的锁；
//    巡按还有"30 分钟无自动动作"这一条，跑完暗卫它就自己让开（判据层的事，不在本文件）。
// 2. **崩了只记一行**：收尾trigger 不许把会话收尾带下去（65/89 口径）。
//    调用方要把它放到 IO 上（巡按是重活），这里同步跑完就返回。
package com.example.zhengdao.baopu.inspect

import com.example.zhengdao.baopu.science.time.RealClock
import android.content.Context
import com.example.zhengdao.baopu.brain.BrainReadoutRuntime
import com.example.zhengdao.baopu.brain.BrainShadow
import com.example.zhengdao.baopu.habit.habitOnRunSettled
import com.example.zhengdao.baopu.insula.insulaOnRunSettled
import com.example.zhengdao.baopu.subconscious.subconsciousOnRunSettled
import com.example.zhengdao.core.RunLog

/** 收工事件的后台维护入口（暗卫＋巡按＋676 回响＋521 岛叶/纹状体＋714 六体读数；前两件共用一套触发判据，其余自带闸）。 */
internal object TriggerWiring {

    /**
     * 一轮会话收工 ⇒ 问一次"负载够不够、机会齐不齐"。
     *
     * @param sessionId 刚收尾那轮的会话号（可空：调用方没有就不做会话级读数）——
     *   只喂给 714 的六体读数发射器，其余五件不认它
     * @return 这一趟真跑了几件（0 是最常见的结果：条件不齐或负载没到阈）——给门禁与日志用
     */
    fun onRunSettled(ctx: Context, nowMs: Long = RealClock.nowMillis(), sessionId: Long? = null): Int {
        var ran = 0
        if (safe("暗卫") { NocturnalAuto.runDue(ctx, nowMs, AskSource.EVENT) } != null) ran++
        if (safe("巡按") { PatrolAuto.runDue(ctx, nowMs, AskSource.EVENT) } != null) ran++
        // 第六百七十六批：下意识回响——收工即一次机会（「每 N 轮或空闲时」那一格），
        // 节奏由它自带的天闸（≤1 次/天）与左相（免打扰窗口内延后）管，这里只递钟点与账根。
        // 模型不可用 ⇒ 它内部退回规则版（不崩、不空转），本行一个字都不用知道。
        if (safe("回响") { subconsciousOnRunSettled(ctx, nowMs) } != null) ran++
        // 第五百二十一批：岛叶自调——先读体征调四参数（并发度/批量/重试间隔/延后重活），
        // 纹状体那一行消费它的现值；岛叶不可用 ⇒ 纹状体按出厂默认走（逐字节兜底口径）。
        if (safe("岛叶自调") { insulaOnRunSettled(ctx, nowMs) } != null) ran++
        // 第五百二十一批：纹状体固化——收工即一次机会：本轮轨迹刚落库，正是看
        // "同一流程是否又成了 N 次"的时刻；只出建议卡，采纳走既有许愿流水线。
        if (safe("纹状体固化") { habitOnRunSettled(ctx, nowMs) } != null) ran++
        // 第七百一十四批：六体读数接线（708 §五·B）——海马键/杏仁核/丘脑/前额叶四件
        // 各出 BioLog 一行；只读、只 log、不参与判定，读数即弃。任一件抛异常 ⇒
        // 内部逐件兜底、本行整段再被 safe 吞掉：收工链与"没有它"逐字节一致（判据③）。
        // 不计入 ran：读数不是"跑了一件活"，ran 的口径（给门禁与日志）一字不动。
        safe("六体读数") { BioReadoutWiring.onRunSettled(ctx, sessionId) }
        // 第八百二十九批：影子是旁路，不参与产出计数。开关由装配层注入，默认关；
        // 偏好读取异常由外层 safe 统一记录；账根路径解析不归本单；
        // 第一千四百四十批：补齐轮次/物类/时长生产给源（BrainFeedSource）——账根＝抱朴记忆根，
        // 轮次＝本会话用户轮计数，物类＝731 十三区读数，刺激档＝本轮生理读数活动和情绪取高档，
        // 时长＝本轮真实耗时。影子仍默认关：关着时这三个 provider 一次都不调，与"没有本单"逐字节一致。
        // 第一千四百七十批：把本轮的墙钟 nowMs 原样传给脑影（brain 包不读时钟），用于状态 TTL 过期清理；
        // 默认关时仍一步都不进（onRoundEnd 先判 enabled，再碰盘）。
        safe("脑影") {
            ShadowWiring.onRunSettled(
                enabledProvider = {
                    ctx.getSharedPreferences("zhengdao-brain-shadow", Context.MODE_PRIVATE)
                        .getBoolean("brain_shadow", false)
                },
                root = { BrainFeedSource.memoryRoot() },
                round = { BrainFeedSource.roundOf(ctx, sessionId) },
                feeds = { BrainFeedSource.feedsOf(ctx, sessionId, nowMs) },
                run = { root, round, feeds ->
                    BrainShadow.onRoundEnd(root, round, feeds, enabled = true, nowMs = nowMs)
                },
            )
        }
        // 第一千一百八十五批：类脑三档是第 4 个读数源。只往 738 尾部那条多贡献者出口注册，
        // **不另开缝**；注册本身也是旁路，不参与 ran 计数，取不到读数时由读数层写 absent。
        // 放在脑影守卫之后：829 的守卫锚点、实参顺序与"顶层"位置一个字都不动。
        safe("神经读数") {
            BrainReadoutRuntime.install()
            com.example.zhengdao.baopu.calibration.CalibrationWiring.addBodyLine(
                BrainReadoutRuntime.contributor,
            )
        }
        // 第一千三百六十七批 · WorldModel 生产接线（simulate 一条）：世界模型门面第一次有了
        // 运行期调用者。收工即装配一次，**复用 738 那条多贡献者出口**（与神经读数同一条缝，
        // 不另开）——simulate 读一拍、出一行 [世界推演]，trace 同时写审计账。旁路、不参与 ran
        // 计数；读源抛错由 WorldSimRuntime 自己吞成 absent，本行整段再被 safe 兜一层。
        // 第一千四百零二批：scene 源显式接真源 WorldSimSceneSource——角色卡《生理读数.json》
        // 六维档经 1369 的 sceneProvider 进来，**不再是 1367 写死的 defaultScene**；无角色/缺档
        // ⇒ 真源 null ⇒ absent，不冒充 SIM-OK、不造 joint=3/com=3 假姿态。
        safe("世界推演") {
            com.example.zhengdao.baopu.worldmodel.WorldSimRuntime.install(
                // 1480：连续场景入口——上一轮真走完有终态就经 sceneNext→sceneFrom 接上一拍终态，
                // 首拍/Reset（lastTerminalState 为 null）才回落到 scene()（空起点）。
                scene = {
                    com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource.sceneNext(
                        com.example.zhengdao.baopu.worldmodel.WorldSimRuntime.lastTerminalState(),
                    ) ?: com.example.zhengdao.baopu.worldmodel.WorldSimSceneSource.scene()
                },
                trace = { line -> RunLog.log(line) },
            )
            com.example.zhengdao.baopu.calibration.CalibrationWiring.addBodyLine(
                com.example.zhengdao.baopu.worldmodel.WorldSimRuntime.contributor,
            )
        }
        // 第七百七十六批 · 智能闭环段A：收工即把本轮关键事件落账（事件/世界状态只读/推演冲突
        // 判定/错题与缺口两队列/上浮门槛），零新增入口、不走 ran 计数；失败由本行 safe 与内部
        // runCatching 兜住，收工链与"没有它"一致。
        safe("智能闭环") {
            com.example.zhengdao.baopu.loop.LoopWiring.onRunSettled(ctx, nowMs, sessionId)
        }
        // 第一千四百四十八批 · 1444 SNN 时序 reservoir 影子喂入：紧随 776 智能闭环入账之后，
        // 读它刚落的真实事件账 → TemporalEvent → 按会话边界推进 carry；默认关时零取数零状态，
        // 进程内只 install 一次，旁路、不参与 ran 计数（与脑影/神经读数/世界推演同口径）。
        // 第一千四百七十七批：传本轮墙钟 nowMs 供 reservoir 状态持久化做 TTL 过期清理（-1 才不判，这里必传）。
        safe("时序 reservoir") {
            ReservoirWiring.onRunSettled(sessionId, nowMs)
        }
        // 第一千四百四十九批 · 950 拟真用户真反馈闭环（周/月触发等价＝每轮收工一跳）：
        // 扫真实用户显式理由 → 同步真实御批（回看命中/误否、漏否、异见）→ 为上浮卡记预测 →
        // 周抽高置信求证 / 月重放异见（送当前判定链对照）＋三率校准（<70% 记词表修订建议）。旁路、不计 ran；
        // 无数据 ⇒ 零写入（冷启动中立）；失败由本行 safe 兜住，收工链与没有它一致。
        safe("拟真用户") {
            com.example.zhengdao.baopu.userprofile.SimulatedUserWiring.onRunSettled(ctx, nowMs, sessionId)
        }
        // 第一千四百五十批 · 931 用户画像真实表达采集（自述 / 回话 → 落盘 → 门面可读）：
        // 收工即读真实用户消息（会话库 role='user'），只抽显式带原话的表达合并落盘；
        // 八轴缺一 absent、时刻取消息 created_at，非用户来源/无原话不认。旁路、不计 ran；
        // 失败只记一行日志（safe 兜底），收工链与"没有它"一致。
        safe("用户画像") {
            com.example.zhengdao.baopu.userprofile.UserValuesWiring.onRunSettled(ctx, sessionId)
        }
        // 第一千五百零四批 · 御批账 → 208 决策记录补偿（收工对账点，沿用现成的周期同步链路）：
        // 御批成功但 208 写失败留下的缺行，在收工后再扫一遍御批账幂等补齐（不改御批、不重发 950）；
        // 两个账本根已在装配期装好；旁路、不计 ran，异常由 safe 兜住只记一行日志。
        safe("御批208补偿") {
            com.example.zhengdao.baopu.agent.ConflictRoyalWiring.reconcile()
        }
        // 第一千四百零五批 · SNN 排序可塑性影子路（默认关、离线、只学排序）：
        // 开启时消费 1440 BrainFeedSource 的真读数，在 brain 包内离线学排序权重并追加影子账；
        // 旁路、不参与产出计数，异常由 safe 兜底；默认关时只查一次偏好，零取数零写盘。
        safe("SNN可塑性") {
            if (ctx.getSharedPreferences("zhengdao-brain-plasticity", Context.MODE_PRIVATE)
                    .getBoolean("snn_plasticity", false)
            ) {
                val plasticRoot = BrainFeedSource.memoryRoot()
                val plasticRound = BrainFeedSource.roundOf(ctx, sessionId)
                val plasticFeeds = if (plasticRoot != null && plasticRound != null) {
                    BrainFeedSource.feedsOf(ctx, sessionId, nowMs)
                } else {
                    null
                }
                if (plasticRoot != null && plasticRound != null && plasticFeeds != null) {
                    com.example.zhengdao.baopu.brain.SnnPlasticityWiring.onRunSettled(
                        plasticRoot, plasticRound, plasticFeeds, enabled = true,
                    )
                    // 第一千四百零六批 · SNN 排序候选进 776 官方自进化链（闭集已扩、786 排序判分已覆盖）：
                    // 学习链真实环节＝影子路同一确定性回放；无提升/无真实反例不产候选；
                    // 只产 PENDING_HUMAN，双审任一否即停，绝不自动生效；默认关时本行不执行。
                    // 旁路、不计 ran；提交失败由外层 safe 兜底只记一行日志。
                    com.example.zhengdao.baopu.loop.evo.EvoPlasticityCandidate.submitForReview(
                        com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(ctx),
                        plasticRound,
                        plasticFeeds,
                        nowMs,
                    )
                }
            }
        }
        return ran
    }

    private inline fun <T> safe(job: String, block: () -> T?): T? = runCatching(block).onFailure {
        RunLog.log("后台维护：$job 那一件抛出 ${it.javaClass.simpleName}: ${it.message}")
    }.getOrNull()
}
