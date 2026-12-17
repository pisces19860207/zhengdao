// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约：四类查询的事实结构。
//
// 事实只写几何结论，不含任何诊断字段（status/quality/algorithm/iterations/
// toleranceCm/assumptions 一律住在 QueryDiagnostics）。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.Vec3

/** 点引用：帧标签（默认 world）＋点坐标（cm）。 */
data class PointRef(
    val frameId: String,
    val point: Vec3,
) {
    companion object {
        /** 世界系点引用（655 内核无帧身份，缺省按 world）。 */
        fun world(point: Vec3): PointRef = PointRef("world", point)
    }
}

/**
 * 距离事实。
 *
 * 法向语义固定 **A→B**：单位向量，从 A 上的见证点指向 B 上的见证点；
 * 相交/接触（distanceCm=0）时无分离方向，normal=null。
 * 注意：distanceCm=0 本身不是「相交」的判据，相交布尔只由 [OverlapFacts.overlap] 给出。
 */
data class DistanceFacts(
    val distanceCm: Double,
    val witnessA: PointRef?,
    val witnessB: PointRef?,
    val normal: Vec3?,
)

/**
 * 穿透事实：直接引用 EPA 读数语义（normal＝A 穿入 B 的方向，
 * 把 A 沿 −normal 平移 depthCm 即恰好分离）。
 */
data class PenetrationFacts(
    val depthCm: Double,
    val normal: Vec3,
)

/** 相交事实：overlap 布尔是唯一相交判据；穿透档无有效深度体时为 null。 */
data class OverlapFacts(
    val overlap: Boolean,
    val penetration: PenetrationFacts?,
)

/**
 * 最近点事实：凸体闭集上距查询点最近的点与距离。
 * 查询点在体内时最近点即查询点本身、距离为 0。
 */
data class ClosestPointFacts(
    val point: PointRef,
    val distanceCm: Double,
)

/** 点在凸体上的三态落点。 */
enum class ContainmentRegion {
    INSIDE,
    OUTSIDE,
    BOUNDARY,
}

/** 包容事实：只给落点三态，不夹带距离/诊断。 */
data class ContainmentFacts(
    val region: ContainmentRegion,
)