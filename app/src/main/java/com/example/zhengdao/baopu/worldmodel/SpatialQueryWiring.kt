// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约的可读接线：
// 收进世界模型门面（经 WorldModel.spatial）与推演引擎（SimStep stagePose 留痕）。
// 只读、不落维、不改档、不重写 892 的调度；查询本体仍在 state/geometry/query/。
package com.example.zhengdao.baopu.worldmodel

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.query.SpatialQuery

/**
 * 空间查询契约只读读数。纯函数：同输入必得同输出，不含时钟、随机。
 * 所有判定委托 [SpatialQuery] 四件，不重写算法。
 */
internal object SpatialQueryWiring {

    /** 契约身份行：四件 + status/quality 两维 + cm 唯一单位。 */
    fun identityLine(): String =
        "空间查询契约[917]:queries=distance/overlap/closestPoint/containment,status=6,quality=3,unit=cm"

    /** file:行登记（测试逐行核验指向真实符号行）。 */
    fun defaultLine(): String =
        "空间查询契约[917]:distance=state/geometry/query/DistanceQuery.kt:23," +
            "overlap=state/geometry/query/OverlapQuery.kt:26," +
            "closest=state/geometry/query/ClosestPointQuery.kt:18," +
            "containment=state/geometry/query/ContainmentQuery.kt:23"

    /** 距离只读回显：非 Success 时不回显数值（调用方据 status/quality 拒绝结论）。 */
    fun distanceLine(a: ConvexShape, b: ConvexShape): String {
        val result = SpatialQuery.distance(a, b)
        val facts = result.facts
        return if (result.hasConclusion && facts != null) {
            "空间查询[917]:distanceCm=" + facts.distanceCm +
                ",status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        } else {
            "空间查询[917]:refused,status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        }
    }

    /** 相交只读回显：overlap 布尔只取 facts.overlap，不从距离 0 猜。 */
    fun overlapLine(a: ConvexShape, b: ConvexShape): String {
        val result = SpatialQuery.overlap(a, b)
        val facts = result.facts
        return if (result.hasConclusion && facts != null) {
            "空间查询[917]:overlap=" + facts.overlap +
                ",penetration=" + (facts.penetration != null) +
                ",status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        } else {
            "空间查询[917]:refused,status=" + result.diagnostics.status +
                ",quality=" + result.diagnostics.quality
        }
    }

    /**
     * 1423 · EPA 异常语义契约行：五态分类 + 执行异常→NonConverged 失败态的映射。
     * 纯串、确定性，只描述契约不跑内核；消费者据此区分数值求解失败与几何接触。
     */
    fun epaLine(): String =
        "空间查询EPA[1423]:outcomes=" +
            "validPenetration/noValidPenetration/degenerate/unsupported/executionError," +
            "executionFailureStatus=NonConverged," +
            "executionFailureFacts=none," +
            "classify=GjkEpaAdapter.kt:155," +
            "enum=QueryContract.kt:37"

    /**
     * 1423 · 相交 EPA 态只读回显：执行异常（NonConverged）与几何接触（Success）分列，
     * 故障原因写在 cause 段，绝不把求解失败伪装成 overlap 接触档。
     */
    fun overlapEpaLine(a: ConvexShape, b: ConvexShape): String {
        val result = SpatialQuery.overlap(a, b)
        val diag = result.diagnostics
        val facts = result.facts
        return if (result.hasConclusion && facts != null) {
            "空间查询EPA[1423]:overlap=" + facts.overlap +
                ",penetration=" + (facts.penetration != null) +
                ",status=" + diag.status + ",quality=" + diag.quality
        } else {
            "空间查询EPA[1423]:refused,status=" + diag.status +
                ",quality=" + diag.quality +
                ",cause=" + (diag.assumptions.firstOrNull { it.contains("EPA") } ?: "无")
        }
    }
}