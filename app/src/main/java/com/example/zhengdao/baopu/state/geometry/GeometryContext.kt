// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十六批 · G-1 空间坐标与变换契约 ④：量纲／尺度／容差语境。
// ⚠️ 与 865 的 `state/frame/`（骨点目录／骨性标志）无关。
//
// 判据⑤：容差**引用既有口径，不新增阈值**。三条既有口径（file:行，geometry.semantics.v1）：
//   接触带 838 → Gjk.kt:67 ZERO_NORM_SQ（线性 1e-8 cm，判定行 Gjk.kt:118）
//   入口带 839 → Epa.kt:79 CONTACT_DIST（1e-7 cm，判定行 Epa.kt:95）
//   正交容差   → Rot3.kt:24 isOrthonormal 默认档（既有 isOrthonormal()）
// 本文件不含任何阈值数值字面量；判定一律委托既有入口函数。
package com.example.zhengdao.baopu.state.geometry

/** 长度单位：唯一 cm（几何内核唯一口径，docs/geometry-semantics.md）。 */
enum class LengthUnit {
    CM,
}

/**
 * 尺度档：只作标签，具体数值走既有相对量口径（822 pairScaleLen/dupTolSq，
 * 地板 SCALE_FLOOR_CM），本契约不复制数值、不新造阈值。
 */
enum class ScaleTier {
    SMALL,
    MEDIUM,
    LARGE,
}

/**
 * 容差策略：三个语义档，各指向一条既有判据入口；本类不持有数值。
 * - [CONTACT] 838 接触带：委托 [Gjk.distance] 的 intersecting；
 * - [ENTRY]   839 入口带：委托 [Epa.penetration] 的非空与否；
 * - [ORTHO]   旋转正交：委托 [Rot3.isOrthonormal] 的既有默认档。
 */
enum class TolerancePolicy {
    CONTACT,
    ENTRY,
    ORTHO,
}

/**
 * 几何语境：单位（唯一 cm）＋ 尺度档 ＋ 容差策略。
 * 热点路径可直接传 [GeometryContext] 而不包 `Point3<TFrame>`（判据②）。
 */
data class GeometryContext(
    val unit: LengthUnit = LengthUnit.CM,
    val scaleTier: ScaleTier = ScaleTier.MEDIUM,
    val tolerance: TolerancePolicy = TolerancePolicy.CONTACT,
) {
    init {
        require(unit == LengthUnit.CM) { "几何内核唯一长度单位是 cm" }
    }

    /** 838 接触带判定：完全委托既有 GJK 入口，不复制阈值。 */
    fun inContact(a: ConvexShape, b: ConvexShape): Boolean = Gjk.distance(a, b).intersecting

    /** 839 入口带判定：完全委托既有 EPA 入口，不复制阈值。 */
    fun hasPenetration(a: ConvexShape, b: ConvexShape): Boolean = Epa.penetration(a, b) != null

    /** 正交判定：完全委托既有 Rot3 默认档，不复制阈值。 */
    fun rotationValid(r: Rot3): Boolean = r.isOrthonormal()

    companion object {
        /** 缺省语境：cm + 中档 + 838 接触带口径。 */
        val DEFAULT = GeometryContext()
    }
}
