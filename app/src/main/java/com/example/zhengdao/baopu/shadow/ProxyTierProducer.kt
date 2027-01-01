// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百六十九批 · 影子旁路的「代理档」生产者。
//
// 由来（788 §七 / §四）：对照账一行是
//   {"round":…,"zone":"…","proxyTier":2,"snnTier":2,"agree":true,"spikeRate":…,"seed":24301}
// 其中 proxyTier 是「既有档 0–3」。788 段 B 的 ShadowFeed 明文规定：proxyTier 与 stimulusTier
// 都必须由调用方**已经算好**再喂进来，影子自己不推导代理档（否则就是第二套代理模型）。
// 880 交了 1000 轮跑批，但自己写明「生产侧没有代理档生产者」——它的 proxyTier 是夹具排程给的。
//
// 本件补的就是这一步：**现行主干里「既有档」唯一的生产者**是 731 区级状态的
// state/zone/ZoneAdapters.kt:50-58（shapeOf 里的
//   radiusGrade = floor(radius / body.genital.refRadiusMm * 4).toInt().coerceIn(0, 3)
// 落成 ZoneState.shape.radius 0–3）；1347 的 SimPenile.zoneOf（state/simulate/SimPenile.kt:180-198）
// 也已经把它当 turgor 现值用（SimDim.PENILE_TURGOR），并明确「不自造第二个充血档」。
// 所以本生产者的口径就是：**只读 731 已经算好的 ZoneState.shape.radius**，不重算半径、
// 不自造第二档、不回写任何状态。
//
// 第一千四百八十七批 · 动态层（动态物类代理档给源，1440 后续）：
//   969 的静态档（shape.radius）同一角色跨轮不变；本批在同一生产者内加一层**动态档**，
//   它只读 731 区状态里**来自 730 真读数（ThermoReading）**的五个区级档：
//     shape.rugosity / surface.wetFilm / surface.colorShift / surface.vesselVisible / pose.hang
//   （前四项 13 区都落；pose.hang 只落 tempLinked 区——731 既有区适配口径，本件只读不改）。
//   动态档 = 这五项在场档里的最高档（0–3）。优先级：动态档有效 ⇒ 用动态档；
//   无动态源（五项全空）/动态档越界（无效）⇒ 回退 969 静态体格档；静态也缺 ⇒ null（absent）。
//   · 不含 pose.cling（= max(686 腔隙, 730 贴合)，无 730 时也非空）与 727 字段——727 在生产
//     没有真输入（ForceHit 只有测试构造），不拿它们充当动态源；也不夹取、不造默认档。
//   · 730 的 ThermoReading 是逐拍**体级**读数（一份读数覆盖全身），经 731 ZoneAdapters 按区
//     适配后才成为区级字段；本层不把它称作逐区实测，只读 731 已经落好的区级值。
//   · 动态源同步缺席时（thermo=null，731 全记 pending）动态档为 null ⇒ 回退静态，
//     静态行为逐值不变（969 原测试零改动仍过）。
//
// 边界（G1）：本件住在影子旁路包里，**只在影子路径被读**——
//   · 主判定链（SimStep 的八阶段、SimPenile / SimEngine / 831 等）零引用；
//   · SimStep 只挂一条只读出口 shadowProxyTier（不进八阶段、不落 SimLevel）；
//   · WorldModel 门面只转发该出口给消费方与 969 跑批。
package com.example.zhengdao.baopu.shadow

import com.example.zhengdao.baopu.state.zone.ZoneState

/**
 * 代理档（788 的 proxyTier）生产者：从 731 的 ZoneState 读动态/静态既有档 0–3。
 * 全 internal，不新增对外类型。
 */
internal object ProxyTierProducer {

    /** 代理档的出处口径（写清来路，供门禁与报告对账）；969 静态体格档口径不变。 */
    const val SOURCE = "731.ZoneState.shape.radius"

    /** 1487：动态层出处口径——730 真读数经 731 区适配落到本区的那五个区级档。 */
    const val DYNAMIC_SOURCE =
        "730.ThermoReading→731.zone(shape.rugosity/surface.wetFilm/surface.colorShift/surface.vesselVisible/pose.hang)"

    const val TIER_MIN = 0
    const val TIER_MAX = 3

    /**
     * 读一个区的代理档（0–3）：**动态档优先，缺源/无效回退 969 静态体格档**。
     *
     * 动态档有效 ⇒ 动态档；否则回退 [staticOf]（缺档 null、越界当场抛）。
     * 两者都缺 ⇒ null（由调用方按「缺代理档」处理，不补 0、不补 2 档）。
     */
    fun fromZone(zone: ZoneState): Int? = dynamicOf(zone) ?: staticOf(zone)

    /**
     * 969 静态体格档：731 `shape.radius` 0–3；缺档返回 null，越界当场抛（口径一字未改）。
     */
    fun staticOf(zone: ZoneState): Int? {
        val tier = zone.shape.radius ?: return null
        require(tier in TIER_MIN..TIER_MAX) {
            "代理档只许 $TIER_MIN–$TIER_MAX，收到 $tier（区=${zone.zone.id}）"
        }
        return tier
    }

    /**
     * 1487 动态物类代理档（0–3）：只读本区 731 区状态里来自 730 真读数的区级档，
     * 取在场档里的最高档；五项全空 ⇒ null（无动态源）；任一项在场档越出 0–3 ⇒ null（无效，
     * 由 [fromZone] 回退静态档，不夹取、不造默认）。纯只读，不写任何状态。
     */
    fun dynamicOf(zone: ZoneState): Int? = dynamicTierOf(
        rugosity = zone.shape.rugosity,
        wetFilm = zone.surface.wetFilm,
        colorShift = zone.surface.colorShift,
        vesselVisible = zone.surface.vesselVisible,
        hang = zone.pose.hang,
    )

    /** 纯函数：五项 730 区级档 → 动态档 0–3；全缺/任一越界 ⇒ null。 */
    fun dynamicTierOf(
        rugosity: Int?,
        wetFilm: Int?,
        colorShift: Int?,
        vesselVisible: Int?,
        hang: Int?,
    ): Int? {
        val dims = listOfNotNull(rugosity, wetFilm, colorShift, vesselVisible, hang)
        if (dims.isEmpty()) return null
        if (dims.any { it < TIER_MIN || it > TIER_MAX }) return null
        return dims.max()
    }
}
