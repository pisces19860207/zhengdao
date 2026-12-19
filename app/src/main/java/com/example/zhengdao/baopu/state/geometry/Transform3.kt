// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十六批 · G-1 空间坐标与变换契约 ②：刚体变换。
// ⚠️ 与 865 的 `state/frame/`（骨点目录／骨性标志）无关。
// 方向语义**固定唯一**：parentFromChild（父系 ← 子系）。全仓不许出现第二套写法。
package com.example.zhengdao.baopu.state.geometry

/**
 * 刚体变换（平移 + 旋转，无缩放）。
 *
 * 唯一方向约定：`parentFromChild` —— 把一个"子系坐标"的点搬到"父系"：
 * ```
 *   parentPoint = offset + rotation × childPoint
 * ```
 * [rotation] 的列向量是子系坐标轴在父系下的方向（与 [Rot3] 既有语义一致）。
 * 不含第二套反向字段；需要反向时用 [inverse]，它返回的仍是一个 parentFromChild
 * 变换（只不过父/子角色互换），不是第二套方向语义。
 *
 * 与旧接口 `LocalTransform` 数值同构：offset ↔ offset、rotation ↔ rotation，
 * 换算逐位一致（同为 `offset + rotation.times(point)`，见契约行为测试）。
 */
data class Transform3(val offset: Vec3, val rotation: Rot3) {

    /**
     * 构造期不变量（1424）：[rotation] 必须是右手正交旋转。
     *
     * [inverse] 用转置当逆，只在正交旋转下成立；这里用 [RotationValidator.isOrthonormal]
     * （委托 [Rot3.isOrthonormal] 的既有默认档）在构造期拦住非正交/反射/非有限旋转，
     * 让它不能无声进入需要逆变换的计算链。拒绝方式：IllegalArgumentException（不静默修复）。
     */
    init {
        require(RotationValidator.isOrthonormal(rotation)) {
            val d = RotationValidator.inspect(rotation)
            "Transform3.rotation 须为右手正交旋转（inverse 用转置当逆的前提）：" +
                "finite=" + d.finite + ",unitColumns=" + d.unitColumns +
                ",orthogonal=" + d.orthogonal + ",rightHanded=" + d.rightHanded +
                ",drift=" + d.drift
        }
    }

    /** 唯一的方向语义入口：把子系点 [childPoint] 搬到父系。 */
    fun parentFromChild(childPoint: Vec3): Vec3 = offset + rotation.times(childPoint)

    /**
     * 逆变换：返回一个新的 parentFromChild 变换 T⁻¹，使得
     * `T⁻¹.parentFromChild(T.parentFromChild(p)) ≈ p`（往返，误差在容差内）。
     * 正交旋转的逆＝转置；平移反向为 `−Rᵀ·offset`。
     * 前提（1424）：[rotation] 正交由构造期不变量保证，非正交转置不是逆。
     */
    fun inverse(): Transform3 {
        val rt = transposeOf(rotation)
        return Transform3(rt.times(-offset), rt)
    }

    /**
     * 串联：this = P←C，[childToGrandchild] = C←G，返回 P←G。
     * 方向仍单一：offset = this.offset + this.rotation·other.offset；rot = this.rotation·other.rotation。
     */
    fun then(childToGrandchild: Transform3): Transform3 = Transform3(
        parentFromChild(childToGrandchild.offset),
        rotation * childToGrandchild.rotation,
    )

    companion object {
        val IDENTITY = Transform3(Vec3.ZERO, Rot3.IDENTITY)

        /** 由旧接口的两参数构造，逐位搬运（不重算、不改数值）。 */
        fun fromLocal(offset: Vec3, rotation: Rot3): Transform3 = Transform3(offset, rotation)

        /**
         * 旋转矩阵的转置（列向量 ↔ 行向量）。正交矩阵 Rᵀ·v 等价于既有
         * [Rot3.transposeTimes]，这里构造一个 Rot3 实例供 [inverse] 复用，
         * 不改 [Rot3] 旧接口。
         */
        private fun transposeOf(r: Rot3): Rot3 = Rot3(
            Vec3(r.ax.x, r.ay.x, r.az.x),
            Vec3(r.ax.y, r.ay.y, r.az.y),
            Vec3(r.ax.z, r.ay.z, r.az.z),
        )
    }
}
