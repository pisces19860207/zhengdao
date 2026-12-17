// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十七批 · G-3 统一 SpatialQuery 契约：点探针与输入边界翻译。
// 点探针（零体积 ConvexShape）是点查询的表示法；形状自身是否退化由
// 655 的 shapeBoundary 先判，不把探针的零体积标记误当输入退化。
package com.example.zhengdao.baopu.state.geometry.query

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.GeometryNotes
import com.example.zhengdao.baopu.state.geometry.KernelStatus
import com.example.zhengdao.baopu.state.geometry.Vec3
import com.example.zhengdao.baopu.state.geometry.shapeBoundary
import com.example.zhengdao.baopu.state.geometry.vec3IsFinite

/** 零体积点探针：支撑函数恒返回查询点，交给 655 GJK 求见证点。 */
internal class PointProbe(val point: Vec3) : ConvexShape {
    override fun support(dir: Vec3): Vec3 = point
}

/** 点查询前置校验：点须有限、形状自身须为 Success。 */
internal fun pointQueryInputFailure(
    shape: ConvexShape,
    point: Vec3,
    algorithm: String,
    toleranceCm: Double,
): QueryDiagnostics? {
    if (!vec3IsFinite(point)) return QueryKernelAdapter.invalidInput("查询点坐标非有限数")
    val boundary = shapeBoundary(shape)
    return when (boundary.status) {
        KernelStatus.Success -> null
        KernelStatus.Degenerate -> QueryDiagnostics(
            status = QueryStatus.Degenerate,
            quality = QueryQuality.Degenerate,
            algorithm = algorithm,
            iterations = 0,
            toleranceCm = toleranceCm,
            assumptions = listOf(boundary.reason ?: "输入形状退化", "点查询；退化形状不发布结论",
                GeometryNotes.NOT_MEASUREMENT),
        )
        KernelStatus.Unsupported -> QueryDiagnostics(
            status = QueryStatus.Unsupported,
            quality = null,
            algorithm = algorithm,
            iterations = 0,
            toleranceCm = toleranceCm,
            assumptions = listOf(boundary.reason ?: "输入形状超出支持域", GeometryNotes.NOT_MEASUREMENT),
        )
    }
}