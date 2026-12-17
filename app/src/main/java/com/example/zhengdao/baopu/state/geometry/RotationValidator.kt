// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十六批 · G-1 空间坐标与变换契约 ⑤：旋转诊断（默认不静默修复）。
// ⚠️ 与 865 的 `state/frame/`（骨点目录／骨性标志）无关。
//
// 判据⑤：单位/正交/右手系/行列式判定全部委托既有 Rot3.isOrthonormal / determinant，
//        容差引用既有唯一真相源 Rot3.ORTHO_TOL，不新增阈值；
// 判据⑥：轴角入口委托 915 那条 Rot3.fromAxisAngle，本文件不复制零轴/NaN/Inf 阈值。
package com.example.zhengdao.baopu.state.geometry

import kotlin.math.abs

/**
 * 旋转诊断。默认路径（[inspect]）只返回这份读数，**不改动**传入的旋转；
 * 调用方若要修复，须显式调用 [orthonormalized] 并自己决定用不用结果。
 */
data class RotationDiagnostics(
    val finite: Boolean,
    val unitColumns: Boolean,
    val orthogonal: Boolean,
    val rightHanded: Boolean,
    val determinant: Double,
    /** 漂移量：正交性偏差的实测残差（列范数偏差与列间点积的最大值）。 */
    val drift: Double,
) {
    /** Overall 判定：分项全过才算通过。 */
    val ok: Boolean get() = finite && unitColumns && orthogonal && rightHanded
}

/** 旋转诊断器：只读优先，修复显式。 */
object RotationValidator {

    /**
     * 只读诊断：给定旋转，逐项报告单位性/正交性/右手系/行列式/漂移。
     * 不修复、不抛异常、不写日志——返回读数即止。
     * 分项布尔全部用既有 [Rot3.isOrthonormal]（默认档 Rot3.ORTHO_TOL）与
     * [Rot3.determinant] 判定；漂移量是实测值不是阈值。
     */
    fun inspect(r: Rot3): RotationDiagnostics {
        val finite = vec3IsFinite(r.ax) && vec3IsFinite(r.ay) && vec3IsFinite(r.az)
        if (!finite) {
            return RotationDiagnostics(
                finite = false, unitColumns = false, orthogonal = false,
                rightHanded = false, determinant = r.determinant(), drift = Double.NaN,
            )
        }
        val det = r.determinant()
        val rightHanded = det > 0.0
        // 单位性：列范数平方偏差须在既有唯一真相源 Rot3.ORTHO_TOL 内（不新建阈值）。
        val tol = Rot3.ORTHO_TOL
        val unitColumns = abs(r.ax.normSq() - 1.0) <= tol &&
            abs(r.ay.normSq() - 1.0) <= tol &&
            abs(r.az.normSq() - 1.0) <= tol
        val orthogonal = r.isOrthonormal()
        val drift = maxOf(
            abs(r.ax.normSq() - 1.0), abs(r.ay.normSq() - 1.0), abs(r.az.normSq() - 1.0),
            abs(r.ax.dot(r.ay)), abs(r.ay.dot(r.az)), abs(r.az.dot(r.ax)),
        )
        return RotationDiagnostics(finite, unitColumns, orthogonal, rightHanded, det, drift)
    }

    /**
     * 显式正交化（Gram-Schmidt）：调用方自己决定用不用返回值。
     * 用 [Rot3.isOrthonormal] 的默认口径作收敛确认；退化（零轴）返回 null。
     * 不改原旋转（Rot3 不可变）。
     */
    fun orthonormalized(r: Rot3): Rot3? {
        if (!vec3IsFinite(r.ax) || !vec3IsFinite(r.ay) || !vec3IsFinite(r.az)) return null
        val a = r.ax.normalized()
        if (a == Vec3.ZERO) return null
        val bRaw = r.ay - a * a.dot(r.ay)
        if (bRaw.normSq() == 0.0) return null
        val b = bRaw.normalized()
        val c = a.cross(b).normalized()
        val rebuild = Rot3(a, b, c)
        return if (rebuild.isOrthonormal()) rebuild else null
    }

    /**
     * 轴角旋转入口——零轴/近零轴/NaN/Inf 一律拒绝，返回 null（诊断式，不抛）。
     * 这是 915 那条实现的薄封装：判定全在 Rot3.fromAxisAngle，本单不复制阈值。
     */
    fun fromAxisAngle(axis: Vec3, rad: Double): Rot3? = Rot3.fromAxisAngle(axis, rad)

    /** 正交判定是否成立——委托既有 Rot3 默认档（Rot3.ORTHO_TOL）。 */
    fun isOrthonormal(r: Rot3): Boolean = r.isOrthonormal()
}
