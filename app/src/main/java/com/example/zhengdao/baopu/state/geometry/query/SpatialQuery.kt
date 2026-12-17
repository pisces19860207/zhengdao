// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约：统一入口。
// 四件查询的唯一推荐入口；每件各自返回 facts + diagnostics 分离结构。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Vec3

/** 统一 SpatialQuery 门面（第一版四件；Raycast/Sweep 不在本批）。 */
object SpatialQuery {

    fun distance(a: ConvexShape, b: ConvexShape): SpatialQueryResult<DistanceFacts> =
        DistanceQuery.query(a, b)

    fun overlap(a: ConvexShape, b: ConvexShape): SpatialQueryResult<OverlapFacts> =
        OverlapQuery.query(a, b)

    fun closestPoint(shape: ConvexShape, point: Vec3): SpatialQueryResult<ClosestPointFacts> =
        ClosestPointQuery.query(shape, point)

    fun containment(shape: ConvexShape, point: Vec3): SpatialQueryResult<ContainmentFacts> =
        ContainmentQuery.query(shape, point)
}