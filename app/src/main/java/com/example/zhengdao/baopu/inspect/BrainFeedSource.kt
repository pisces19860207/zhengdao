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
package com.example.zhengdao.baopu.inspect

import android.content.Context
import com.example.zhengdao.baopu.BaopuDb
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.body.AnatomyZone
import com.example.zhengdao.baopu.body.AnatomyZones
import com.example.zhengdao.baopu.brain.ShadowFeed
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.calibration.CalibrationPhysiology
import com.example.zhengdao.baopu.calibration.PhysioScene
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
        return feedsFrom(BrainRoundReading(basics.round, basics.elapsedMs, drive, zones))
    }

    /**
     * R1 生产构造点：真实轮次/物类读数 → [ShadowFeed] 列表。
     * 本文件是全生产唯一构造 `ShadowFeed(` 的地方；每物类一行，档位/时长逐字搬运不改写。
     */
    fun feedsFrom(reading: BrainRoundReading): List<ShadowFeed> =
        reading.zones.map { zone ->
            ShadowFeed(
                zoneId = zone.zoneId,
                proxyTier = zone.proxyTier,
                stimulusTier = reading.driveTier,
                elapsedMs = reading.elapsedMs,
            )
        }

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
