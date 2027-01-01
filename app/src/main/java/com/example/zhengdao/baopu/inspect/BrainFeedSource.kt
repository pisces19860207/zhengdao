// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十批 · SNN 影子生产给源（BrainShadow 的 ShadowFeed 生产构造点）。
//
// 由来：829 接线时 root/round/feeds 三个 provider 全是 `{ null }`，开关默认关；一打开也是
// `[shadow] outcome=degraded missing=[round, feeds]`。本件把三样都从**真实账/读数**接出来：
//   · 账根  ＝ [PatrolSources.memoryRoot]（208 装配好的抱朴记忆根，与 EvolutionShadowLog 同根）；
//   · 轮次  ＝ 本会话 `message` 表里 role='user' 的条数（UI 按用户消息切轮，与 769 同口径）；
//   · 时长  ＝ `nowMs` − 本轮最后一条用户消息的 `created_at`（本轮真实耗时，0 不兜底）；
//   · 物类  ＝ 731 十三区部位状态读数（660 BodyState ＋ 669 词表 ＋ 660 分区表经
//              [ZoneStateQuery.of] 现算）的既有档——**经 969 唯一生产者**
//              WorldModel.shadowProxyTier（→ SimStep.shadowProxyTier → ProxyTierProducer.fromZone
//              → 731 `ZoneState.shape.radius` 0–3），本件不重算、不造第二档；
//              1487：730 真读数（最近一次真走完的世界推演终态 ThermoReading，体级、经 731 按区适配）
//              在场 ⇒ 动态物类代理档优先；缺源/无效/读失败 ⇒ 回退 969 静态 shape.radius；
//              仍缺 ⇒ 该区不出行（absent）。727 受击在生产无真输入，本件不接、不硬造。
//   · 刺激档＝ 本轮《生理读数.json》六维真档（1369；带 source＋asOf）里「活动档」与「情绪档」
//              的较高档（0–3）：这是本轮现存唯一的逐场档位真读数。
// 缺任一项（无会话号/无用户轮/无身体读数/无生理读数）⇒ null（ShadowWiring 记降级），
// 不造默认档、不拿常量充读数。
// 旁路：默认关；开关不开时 ShadowWiring 在调用这三个 provider 之前就返回，零读零写。
//
// 第一千四百八十六批 · 真实事件级驱动给源（默认关，显式开关 brain_shadow_real_events）：
//   · 开关开 ⇒ 从真实 776 事件账（<wsRoot>/记忆/智能闭环/事件账.jsonl，LoopLedger 同一本）
//     取最近两轮 ROUND_SETTLED 界定的本轮活动事件，逐条翻译成 RealEventPoint 交
//     RealEventEncode 编出 ShadowEvent 列车，随 ShadowFeed.realEvents 进 BrainShadow；
//   · 开关关 ⇒ 原样走 1440 生理读数刺激档 + EventEncode 写死表（旧路一字不动）；
//   · 缺账/读失败/坏行/窗口边界不足 ⇒ ABSENT ⇒ 本给源返回 null（ShadowWiring 记 degraded，不落假账）；
//     合法空事件（窗口有效、本轮零活动行）⇒ EMPTY ⇒ 安静轮（空事件表，不补 1 档、不查刺激档表）。
//   · 强度只取账本行真字段：WORLD_STATE ← simCalled/simBeats 分桶（复用 1448 worldTierOf）；
//     ESCALATION ← unresolved 分桶；CONFLICT/其它 ← 0 档（账行无强度字段，按无驱动，不编造）。
package com.example.zhengdao.baopu.inspect

import android.content.Context
import com.example.zhengdao.baopu.BaopuDb
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.body.AnatomyZone
import com.example.zhengdao.baopu.body.AnatomyZones
import com.example.zhengdao.baopu.brain.RealEventEncode
import com.example.zhengdao.baopu.brain.RealEventPoint
import com.example.zhengdao.baopu.brain.RealEventTrain
import com.example.zhengdao.baopu.brain.RealTrainStatus
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.brain.ShadowEvent
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.calibration.CalibrationPhysiology
import com.example.zhengdao.baopu.calibration.PhysioScene
import com.example.zhengdao.baopu.loop.LedgerFiles
import com.example.zhengdao.baopu.loop.LoopEvent
import com.example.zhengdao.baopu.loop.LoopEventKind
import com.example.zhengdao.baopu.loop.LoopLedger
import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormTables
import com.example.zhengdao.baopu.state.form.ZoneTable
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.thermo.ThermoReading
import com.example.zhengdao.baopu.state.zone.ZoneStateQuery
import com.example.zhengdao.baopu.worldmodel.WorldModel
import com.example.zhengdao.baopu.worldmodel.WorldSimRuntime
import java.io.File

/** 一个物类的既有档读数（来自 731 ZoneState.shape.radius，0–3）。 */
internal data class ZoneTierReading(val zoneId: String, val proxyTier: Int)

/** 一轮的真实读数摘要（轮次/时长/驱动档/物类档）；纯数据，无行为。 */
internal data class BrainRoundReading(
    val round: Long,
    val elapsedMs: Long,
    val driveTier: Int,
    val zones: List<ZoneTierReading>,
)

/** 会话轮次读数（用户轮计数 ＋ 本轮耗时）。 */
internal data class RoundBasics(val round: Long, val elapsedMs: Long)

/** SNN 影子生产给源：唯一 ShadowFeed 生产构造点。 */
internal object BrainFeedSource {

    /** 1486：真实事件级驱动开关的偏好文件与键（默认关；与脑影总闸 brain_shadow 同在）。 */
    const val REAL_PREFS = "zhengdao-brain-shadow"
    const val REAL_KEY = "brain_shadow_real_events"

    /** 真实事件级驱动开关：显式开才走 776 账逐条事件；默认关 ⇒ 旧刺激档表编码原样。 */
    fun realEventsEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(REAL_PREFS, Context.MODE_PRIVATE).getBoolean(REAL_KEY, false)

    /** 账根＝208 已装配的抱朴记忆根（与 EvolutionShadowLog 同一个根）。 */
    fun memoryRoot(): File? = PatrolSources.memoryRoot()

    /** 轮次＝本会话用户消息条数（≤0 ⇒ null：没有轮就如实降级）。 */
    fun roundOf(ctx: Context, sessionId: Long?): Long? {
        val sid = sessionId ?: return null
        return runCatching { userRounds(BaopuRuntime.db(ctx), sid) }.getOrNull()?.takeIf { it > 0 }
    }

    /** 本轮 ShadowFeed 列表；缺任一项读数 ⇒ null（缺项不造档）。 */
    fun feedsOf(ctx: Context, sessionId: Long?, nowMs: Long): List<ShadowFeed>? {
        val sid = sessionId ?: return null
        val db = BaopuRuntime.db(ctx)
        val basics = runCatching { roundBasics(db, sid, nowMs) }.getOrNull() ?: return null
        val drive = runCatching { driveTier() }.getOrNull() ?: return null
        val zones = runCatching { zoneTiers() }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val reading = BrainRoundReading(basics.round, basics.elapsedMs, drive, zones)
        if (!realEventsEnabled(ctx)) return feedsFrom(reading)
        val train = runCatching {
            realEventsFrom(BaopuRuntime.workspaceRoot(ctx), RealEventEncode.nominalStepsOf(basics.elapsedMs))
        }.getOrNull() ?: return null
        if (train.status == RealTrainStatus.ABSENT) return null
        return feedsFrom(reading, train.events)
    }

    /**
     * R1 生产构造点：真实轮次/物类读数 → [ShadowFeed] 列表。
     * 本文件是全生产唯一构造 `ShadowFeed(` 的地方；每物类一行，档位/时长逐字搬运不改写。
     * 1486：[realEvents] 非 null（真实事件级驱动开）⇒ 整轮物类共用同一列真实事件列车；
     * null（默认）⇒ 旧刺激档表编码。开关判断只在 [feedsOf]，本函数不读偏好、不造事件。
     */
    fun feedsFrom(
        reading: BrainRoundReading,
        realEvents: List<ShadowEvent>? = null,
    ): List<ShadowFeed> =
        reading.zones.map { zone ->
            ShadowFeed(
                zoneId = zone.zoneId,
                proxyTier = zone.proxyTier,
                stimulusTier = reading.driveTier,
                elapsedMs = reading.elapsedMs,
                realEvents = realEvents,
            )
        }

    /**
     * 1486 R2 真实事件源（只读 776 事件账，不写盘、不造事件）：
     *   · 账本文件 <wsRoot>/记忆/智能闭环/事件账.jsonl 缺失 ⇒ ABSENT(no_ledger)；
     *   · 读失败/解析异常 ⇒ ABSENT(unreadable_ledger)；非空行数≠解析行数（含坏行）⇒ ABSENT(corrupt_ledger)；
     *   · ROUND_SETTLED 锚不足两轮（无上一轮边界）⇒ ABSENT(window_insufficient)；
     *   · 窗口＝[上一轮 ROUND_SETTLED 的 validTimeMs, 本轮 ROUND_SETTLED 的 validTimeMs]，
     *     活动事件＝本轮锚之后、非 ROUND_SETTLED 的逐行（顺序＝账本行序）；
     *   · 合法空事件（窗口有效但零活动行）⇒ EMPTY，空列表安全返回；
     *   · 其它越界/乱序/越档/超容量由 [RealEventEncode.encode] 判 ABSENT。
     */
    fun realEventsFrom(wsRoot: File, nominalSteps: Int): RealEventTrain {
        val file = File(LedgerFiles.dirOf(wsRoot), LedgerFiles.EVENTS)
        if (!file.isFile) return absentTrain("no_ledger", nominalSteps)
        val raw = runCatching { file.readLines(Charsets.UTF_8) }.getOrNull()
            ?: return absentTrain("unreadable_ledger", nominalSteps)
        val rows = runCatching { LoopLedger(wsRoot).events() }.getOrNull()
            ?: return absentTrain("unreadable_ledger", nominalSteps)
        if (rows.size != raw.count { it.isNotBlank() }) return absentTrain("corrupt_ledger", nominalSteps)
        val anchors = rows.indices.filter { rows[it].kind == LoopEventKind.ROUND_SETTLED }
        if (anchors.size < 2) return absentTrain("window_insufficient", nominalSteps)
        val start = rows[anchors[anchors.size - 2]].time.validTimeMs
        val end = rows[anchors[anchors.size - 1]].time.validTimeMs
        val first = anchors[anchors.size - 1] + 1
        val points = (first until rows.size)
            .filter { rows[it].kind != LoopEventKind.ROUND_SETTLED }
            .map { i -> rows[i].let { RealEventPoint(it.id, it.time.validTimeMs, intensityTierOf(it)) } }
        return RealEventEncode.encode(points, start, end, nominalSteps)
    }

    /** 逐行真实强度档：WORLD_STATE←simCalled/simBeats 分桶（复用 1448）；ESCALATION←unresolved 分桶；其它 0。 */
    fun intensityTierOf(row: LoopEvent): Int = when (row.kind) {
        LoopEventKind.WORLD_STATE -> ReservoirEventSource.worldTierOf(row)
        LoopEventKind.ESCALATION ->
            ReservoirEventSource.bucketOf(ReservoirEventSource.intOf(row.fields["unresolved"]))
        else -> 0
    }

    private fun absentTrain(reason: String, nominalSteps: Int): RealEventTrain =
        RealEventTrain(RealTrainStatus.ABSENT, nominalSteps = nominalSteps, absentReason = reason)

    /** 本会话用户消息条数（只读，参数绑定）。 */
    fun userRounds(db: BaopuDb, sessionId: Long): Long = db.read { d ->
        d.rawQuery(
            "SELECT COUNT(*) FROM message WHERE session_id = ? AND role = 'user'",
            arrayOf(sessionId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
    }

    /** 轮次＋本轮耗时；没有用户轮/无时间戳 ⇒ null。 */
    fun roundBasics(db: BaopuDb, sessionId: Long, nowMs: Long): RoundBasics? = db.read { d ->
        val count = d.rawQuery(
            "SELECT COUNT(*) FROM message WHERE session_id = ? AND role = 'user'",
            arrayOf(sessionId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
        val lastAt = d.rawQuery(
            "SELECT created_at FROM message WHERE session_id = ? AND role = 'user' " +
                "ORDER BY seq DESC, id DESC LIMIT 1",
            arrayOf(sessionId.toString()),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        if (count <= 0 || lastAt == null) null else RoundBasics(count, elapsedOf(nowMs, lastAt))
    }

    /** 本轮耗时（毫秒）：结算时刻 − 本轮最后一条用户消息时刻；负值按 0（不造负时长）。 */
    fun elapsedOf(nowMs: Long, lastUserAtMs: Long): Long = (nowMs - lastUserAtMs).coerceAtLeast(0L)

    /** 本轮刺激档：取本轮生理读数的活动档/情绪档较高者；无真源 ⇒ null。 */
    fun driveTier(): Int? = CalibrationPhysiology.sceneProvider?.invoke()?.let(::driveTierOf)

    /** 固定映射：刺激档 = max(活动档, 情绪档)，两者都是 1369 真读数的 0–3 档序。 */
    fun driveTierOf(scene: PhysioScene): Int =
        maxOf(scene.inputs.activity.level, scene.inputs.emotion.level)

    /** 本轮 730 真读数：最近一次真走完的世界推演终态 ThermoReading（体级，经 731 按区适配）；缺/未跑 ⇒ null。 */
    fun worldThermo(): ThermoReading? =
        runCatching { WorldSimRuntime.lastTerminalState()?.thermo }.getOrNull()

    /** 731 十三区读数：真源现读（660 BodyState ＋ 669 词表 ＋ 660 分区表）；缺源 ⇒ null。 */
    fun zoneTiers(): List<ZoneTierReading>? {
        val root = CalibrationAssembly.workspaceProvider?.invoke() ?: return null
        val anatomy = runCatching { AnatomyZones.load(root) }.getOrNull() ?: return null
        val zones = runCatching { FormTables.loadZones(root) }.getOrNull() ?: return null
        val body = runCatching {
            CalibrationBodySource.feed(root, CalibrationAssembly.scopeSlug(), CalibrationAssembly.roleId()).state
        }.getOrNull() ?: return null
        return runCatching { zoneTiersFrom(body, anatomy, zones, worldThermo()) }.getOrNull()
    }

    /**
     * 十三区代理档：逐区经 969 唯一读口 `WorldModel.shadowProxyTier`（→ SimStep →
     * ProxyTierProducer.fromZone：动态 730 区级档优先、缺源回退 731 `shape.radius` 0–3）读。
     * 本件不重算半径、不造第二档；727 缺席按 731 口径记 pending（传 impact=null，不补默认）。
     * 环境取既有默认 [Environment](0, 0)（与 BearingReach 默认一致；不影响代理档）。
     *
     * [thermo] 是真 730 读数（`WorldSimRuntime.lastTerminalState()?.thermo`）：在场则 731 把
     * 730 的温湿区级档落进各区 ZoneState；缺省 null 与旧行为逐值相同（纯静态 969）。
     * 730 读数在场但 731 拒收（越界/结构不合法）⇒ 读失败回退 thermo=null 的静态结果（不缺行、不抛）。
     */
    fun zoneTiersFrom(
        body: BodyState,
        anatomy: List<AnatomyZone>,
        zones: ZoneTable,
        thermo: ThermoReading? = null,
    ): List<ZoneTierReading> {
        if (thermo == null) return zoneTiersWith(body, anatomy, zones, null)
        return runCatching { zoneTiersWith(body, anatomy, zones, thermo) }.getOrNull()
            ?: zoneTiersWith(body, anatomy, zones, null)
    }

    private fun zoneTiersWith(
        body: BodyState,
        anatomy: List<AnatomyZone>,
        zones: ZoneTable,
        thermo: ThermoReading?,
    ): List<ZoneTierReading> {
        val query = ZoneStateQuery.of(
            body = body,
            anatomy = anatomy,
            zones = zones,
            environment = Environment(0.0, 0.0),
            thermo = thermo,
            impact = null,
            prepuce = null,
        )
        return anatomy.mapNotNull { zone ->
            val proxyTier = WorldModel.shadowProxyTier(query.getZoneState(zone.zoneId)) ?: return@mapNotNull null
            ZoneTierReading(zone.zoneId, proxyTier)
        }
    }
}
