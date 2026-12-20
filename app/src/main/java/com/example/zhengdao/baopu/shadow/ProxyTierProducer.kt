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
// 边界（G1）：本件住在影子旁路包里，**只在影子路径被读**——
//   · 主判定链（SimStep 的八阶段、SimPenile / SimEngine / 831 等）零引用；
//   · SimStep 只挂一条只读出口 shadowProxyTier（不进八阶段、不落 SimLevel）；
//   · WorldModel 门面只转发该出口给消费方与 969 跑批。
package com.example.zhengdao.baopu.shadow

import com.example.zhengdao.baopu.state.zone.ZoneState

/**
 * 代理档（788 的 proxyTier）生产者：从 731 的 ZoneState 读既有充血档 0–3。
 * 全 internal，不新增对外类型。
 */
internal object ProxyTierProducer {

    /** 代理档的出处口径（写清来路，供门禁与报告对账）。 */
    const val SOURCE = "731.ZoneState.shape.radius"

    const val TIER_MIN = 0
    const val TIER_MAX = 3

    /**
     * 读一个区的既有代理档（0–3）。
     *
     * 缺档（shape.radius == null）返回 null——不补 0、不兜底，由调用方按「缺代理档」处理；
     * 越界当场抛（既有档只有 0–3 四档）。
     */
    fun fromZone(zone: ZoneState): Int? {
        val tier = zone.shape.radius ?: return null
        require(tier in TIER_MIN..TIER_MAX) {
            "代理档只许 $TIER_MIN–$TIER_MAX，收到 $tier（区=${zone.zone.id}）"
        }
        return tier
    }
}