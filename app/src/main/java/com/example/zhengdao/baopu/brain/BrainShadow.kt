// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百八十八批 · 段 B ⑥：轮末接线——**只读上下文，不回写任何状态**。
// 依据：定稿 §五（隔离三条缺一不可）§六（为什么只做影子）。
//
// 一条轮末的完整动作：读一行既有读数 → 影子自己跑一轮 → 追加一行对照账 → 返回写了几个字。
// **没有**第二件事：不改上下文、不改档位、不写库、不触发任何后续动作、不返回值给判定链
// （返回值只是"这轮真写了几行账"，给日志与测试用）。
//
// 静默开关：默认开（定稿 §五③），关掉时**一个字节都不写**、不碰盘、不留空文件。
//
// 1470：轮末收工时把本账根的跨轮状态落盘（有活跃步才写一次，安静轮跳过），
// 重启后首次触碰该账根懒恢复；nowMs 由接线层传入（brain 包不读墙钟）。
//
// 挂线（属装配单，本单按落点约束不动机既有文件）：在 `TriggerWiring.onRunSettled` 末尾
// 加一行，形状与 714 六体读数同款——
//     safe("脑影") { BrainShadow.onRoundEnd(账根, 轮号, 只读上下文) }
// 账根＝抱朴记忆根（`EvolutionShadowLog.under` 同一个根），上下文＝每物类一行的
// [ShadowFeed]。挂线不需要改本文件一个字符。
package com.example.zhengdao.baopu.brain

import java.io.File

/**
 * 第一千一百八十五批：轮末在内存留下的**本轮样本**，供第 4 读数源现取（零 IO、不读账本）。
 *
 * 每轮开跑先清空，只装这一轮真写成的那些物类；读源抛错/没跑影子 ⇒ 空表 ⇒ 出行 absent。
 * 这里只留"已经算好的两相结果"，右相仍是 [runZone] 独立算的——不碰左相的推算函数。
 */
@Volatile
internal var latestSamples: List<NeuralSample> = emptyList()

/**
 * 喂给影子的一行"只读上下文"：物类 id、既有档、刺激档、本轮时长。
 *
 * 这四个字段全部来自调用方**已经算好**的读数——影子不自己推导代理档（否则就成了
 * 第二套代理模型，判据⑤红）。[elapsedMs] 只用来定步数，不参与任何档位判定。
 */
internal data class ShadowFeed(
    val zoneId: String,
    /** 既有档（0–3）：只用来记 agree，不参与影子的任何计算。 */
    val proxyTier: Int,
    /** 刺激档（0–3）：编码成输入电流。 */
    val stimulusTier: Int,
    /** 本轮时长（毫秒）；步数＝时长/5，夹在 20..1200。 */
    val elapsedMs: Long = LifParams.MAX_STEPS * LifParams.DT_MS.toLong(),
    /**
     * 1486：真实事件列车（null＝旧刺激档表编码，默认；非 null＝真实事件级驱动，
     * 空表＝合法安静轮）。由生产给源在显式开关打开时填入，影子本层不造事件。
     */
    val realEvents: List<ShadowEvent>? = null,
)

/**
 * 一个物类跑完的影子读数（中间量，不外传）。
 * 三档都在这里，但**只有 turgor 那一对进账本**（定稿 §七的 7 个键里只有一对档）：
 * 适应/兴奋度两套映射先在段 B 内跑通并逐例验证，等段 C 的对照实验再决定要不要落账。
 */
internal data class ZoneShadow(
    val turgorTier: Int,
    val adaptTier: Int,
    val arousalTier: Int,
    val spikeRate: Double,
    val steps: Int,
    val frame: String,
    /** 1440：本轮真正步进的步数（事件编码后 0 或 120/180/240；安静轮 0）。 */
    val activeSteps: Int = 0,
    /** 1440：本轮活跃事件个数（安静轮 0）。 */
    val eventCount: Int = 0,
)

/** 影子接线件：轮末调用，只写日志。 */
internal object BrainShadow {

    /** 静默开关的出厂值：开（定稿 §五③）。开＝只写账，不是进主链。 */
    const val ENABLED_DEFAULT = true

    /** 1440：只读回显行头与缺席行（默认关/未跑 ⇒ absent）。 */
    const val SNAPSHOT_HEAD = "[SNN影子]"
    const val ABSENT = "[SNN影子] absent"

    /** 最近一次收工轮的真实读数摘要（只给 WorldModel/SimStep 只读口，不参与任何判定）。 */
    @Volatile
    private var snapshot: String = ABSENT

    /** 1440：门面只读出口（未跑/关 ⇒ `[SNN影子] absent`）。 */
    fun snapshotLine(): String = snapshot

    /** 1470：跨进程承载状态只读出口（未触碰/已清 ⇒ `[SNN跨进程] absent`）。 */
    fun carryStateLine(): String = ShadowCarry.statusLine()

    /** 测试收尾：清读数与跨轮状态（生产不调）。 */
    fun resetForTest() {
        snapshot = ABSENT
        latestSamples = emptyList()
        ShadowCarry.resetForTest()
    }

    /**
     * 轮末入口。[enabled] 为假 ⇒ 立刻返回 0，**不建目录、不碰盘**。
     * 返回值为本轮成功追加的账行数（0..feeds.size）；任一行失败只跳过该行并返回少一行，
     * 绝不把异常抛给收工链（65/89 口径：收尾不许被后台活带下去）。
     * 1440：同一账根同一物类跨轮复用 [ShadowCarry] 的网（状态延续，见 ShadowCarry 注释）。
     * 1470：[nowMs] 是接线层给的墙钟（缺省 -1＝不判过期）；本轮有活跃步或刚从 v0 迁移时
     * 落盘一次（原子写），写失败不影响本轮回账。
     */
    fun onRoundEnd(
        globalRoot: File,
        round: Long,
        feeds: List<ShadowFeed>,
        enabled: Boolean = ENABLED_DEFAULT,
        nowMs: Long = ShadowCarry.NO_TIME,
    ): Int {
        snapshot = ABSENT
        if (!enabled) return 0
        // 1185：本轮样本只装这一轮真写成的物类；上一轮的不许串到这一轮的读数里。
        // 先清空再判 feeds —— 本轮一个物类都没跑，读数层就该看见"缺"，而不是上一轮的残值。
        latestSamples = emptyList()
        if (feeds.isEmpty()) return 0
        ShadowCarry.pruneExpired(nowMs)
        val recorder = ShadowRecorder.under(globalRoot)
        var wrote = 0
        var active = 0
        var quiet = 0
        for (feed in feeds) {
            val shadow = runCatching { recordOne(recorder, globalRoot, round, feed, nowMs) }.getOrNull() ?: continue
            wrote++
            active += shadow.activeSteps
            if (shadow.eventCount == 0) quiet++
        }
        val persist = if (active > 0 || ShadowCarry.pendingUpgrade(globalRoot)) {
            if (ShadowCarry.save(globalRoot, nowMs)) "已存" else "失败"
        } else {
            "跳过"
        }
        snapshot = "$SNAPSHOT_HEAD 轮=$round｜写=$wrote｜活跃步=$active｜安静跳过=$quiet" +
            "｜跨轮=${ShadowCarry.heldZones(globalRoot)}｜落盘=$persist"
        return wrote
    }

    /**
     * 纯计算入口（无盘、无 IO）：跑一个物类的一轮影子，给三档与帧快照。
     * 测试直接打这里；接线层只经 [onRoundEnd]。
     *
     * 828 追加（2026-11-22）：兴奋度档**当前无实现**——原「群体平均膜电位」映射在 LIF 下
     * 非单调（reason=nonmonotonic_under_LIF），已下线；此处不再调用 MapToTier.arousal，
     * arousalTier 恒为 0（0 档＝静息/无驱动哨兵，不是一次兴奋度测量）。帧快照仍保留
     * meanPotential 字段（v=...）供历史复现，但那只是中间量，不进任何兴奋度判定。
     */
    fun runZone(feed: ShadowFeed): ZoneShadow = runOn(ShadowNet(feed.zoneId), feed)

    /** 1440：在给定网上跑一轮事件编码；纯计算入口用新网，轮末入口用跨轮网。 */
    private fun runOn(net: ShadowNet, feed: ShadowFeed): ZoneShadow {
        val steps = stepsOf(feed.elapsedMs)
        // 1486：真实事件列车优先（由生产给源按显式开关提供）；null 才走 1440 旧刺激档表。
        val events = feed.realEvents ?: EventEncode.encode(feed.stimulusTier, steps)
        val round = net.runEvents(events)
        return ZoneShadow(
            turgorTier = MapToTier.turgor(round.spikeRate),
            adaptTier = MapToTier.adaptation(round.adaptSlope),
            arousalTier = AROUSAL_NOT_IMPLEMENTED,
            spikeRate = round.spikeRate,
            steps = steps,
            frame = round.frame(),
            activeSteps = events.sumOf { it.steps },
            eventCount = events.size,
        )
    }

    /** 828：兴奋度档当前无实现的哨兵值（0 档＝静息/无驱动，非测量值）。 */
    private const val AROUSAL_NOT_IMPLEMENTED = 0

    /** 时长 ⇒ 步数：夹在「至少一窗 20 步」与「定稿上限 1200 步」之间。 */
    fun stepsOf(elapsedMs: Long): Int {
        val raw = (elapsedMs / LifParams.DT_MS.toLong()).toInt()
        return raw.coerceIn(LifParams.STEPS_PER_WINDOW, LifParams.MAX_STEPS)
    }

    /** 写一行账并返回这一轮影子读数；写失败抛出由外层逐行兜底。 */
    private fun recordOne(
        recorder: ShadowRecorder,
        globalRoot: File,
        round: Long,
        feed: ShadowFeed,
        nowMs: Long,
    ): ZoneShadow {
        val shadow = runOn(ShadowCarry.netFor(globalRoot, feed.zoneId, nowMs), feed)
        recorder.record(
            round = round,
            zone = feed.zoneId,
            proxyTier = feed.proxyTier,
            snnTier = shadow.turgorTier,
            spikeRate = shadow.spikeRate,
        )
        // 1185：账写成之后才留样本——读源只看见真落过账的轮次，缺一项就缺一项。
        latestSamples = latestSamples + NeuralSample(
            zone = feed.zoneId,
            proxyTier = feed.proxyTier,
            turgorTier = shadow.turgorTier,
            adaptTier = shadow.adaptTier,
            arousalTier = shadow.arousalTier,
        )
        return shadow
    }
}
