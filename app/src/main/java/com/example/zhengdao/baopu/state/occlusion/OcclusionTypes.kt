// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十一批 · 遮挡判定的档位与读数类型。
//
// 三条铁律写进类型，不靠调用方自觉：
//   ① 禁重写几何——坐标/形状/向量全部借 655 内核（Vec3 / ConvexShape），本包零几何算法；
//   ② "部分可见"必须说清露哪侧——VisibilityVerdict 的构造守卫让"缺侧的 PARTIAL"构造不出来；
//   ③ 三档就够——VisibilityTier 恰好三个值，不设第四档、不给连续量当档。
//
// 硬规七：本包全部顶层声明 internal ⇒ 公开面零变化，无需登记入口覆盖账。
package com.example.zhengdao.baopu.state.occlusion

import com.example.zhengdao.baopu.state.geometry.ConvexShape
import com.example.zhengdao.baopu.state.geometry.Vec3

/** 露出的方向——只四侧，不给斜向、不给角度量。 */
internal enum class ExposedSide(val label: String) {
    LEFT("左"),
    RIGHT("右"),
    UP("上"),
    DOWN("下"),
}

/** 可见三档——三档就够（R2）。档位顺序即"看得见程度"递减。 */
internal enum class VisibilityTier(val label: String) {
    VISIBLE("可见"),
    PARTIAL("部分可见"),
    HIDDEN("不可见"),
}

/**
 * 一个遮挡者：稳定 id ＋ 借自 655 的凸形状。
 *
 * 形状只从 655 的 ConvexShape 家族取（Sphere/Box/Capsule/Ellipsoid/ConvexHull）——
 * 本包不定义新形状、不写新相交算法（R4）。
 */
internal data class Occluder(val id: String, val shape: ConvexShape) {
    init {
        require(id.isNotBlank()) { "遮挡者缺 id" }
    }
}

/**
 * 目标上的一个采样部位。
 *
 * [side] 为 null 表示这个部位不归属左右上下（例如"脸"本身是个正面，不是一条边）——
 * 也正因为如此，当"只有脸可见、其余全被挡"时说不出露哪侧，按 R2 不许返回"部分可见"。
 */
internal data class SamplePoint(
    val label: String,
    val side: ExposedSide?,
    val point: Vec3,
) {
    init {
        require(label.isNotBlank()) { "采样部位缺 label" }
    }
}

/** 取景目标：稳定 id ＋ 若干采样部位（非空）。 */
internal data class OcclusionTarget(val id: String, val samples: List<SamplePoint>) {
    init {
        require(id.isNotBlank()) { "目标缺 id" }
        require(samples.isNotEmpty()) { "目标至少要有一个采样部位" }
        require(samples.map { it.label }.distinct().size == samples.size) { "采样部位 label 重复" }
    }

    /** 脸这一部位（若夹具给了）：R5「树后的人（脸不可见）」直接读它。 */
    internal val face: SamplePoint? get() = samples.firstOrNull { it.label == FACE_LABEL }

    internal companion object {
        const val FACE_LABEL: String = "脸"
    }
}

/**
 * 一个视点：眼睛位置 ＋ 该视点视野里的候选遮挡物。
 *
 * 把候选遮挡物挂在视点上，是为了贴合 occluderOf(target, viewpoint) 的两参签名——
 * "谁挡住了它"永远是"从这个位置看"才有意义。
 */
internal data class OcclusionViewpoint(
    val eye: Vec3,
    val candidates: List<Occluder>,
)

/** 单个遮挡者的遮挡读数：挡住的采样数 / 总采样数，供按遮挡比例排序。 */
internal data class OccluderShare(
    val occluder: Occluder,
    val blockedSamples: Int,
    val totalSamples: Int,
) {
    // 310：判据结论类型禁携带浮点 ⇒ 比率用千分比整数（`shareMilli`），排序/百分比都由它算。
    val shareMilli: Int get() = (blockedSamples * 1000L / totalSamples).toInt()

    /** 整数百分比（四舍五入；由千分比取整），不使用 String.format —— 后者受 locale 影响，非确定性。 */
    private val percent: Int get() = (shareMilli + 5) / 10

    fun line(): String = "${occluder.id}|挡$blockedSamples/$totalSamples|比例=$percent%"
}

/**
 * 剪影边界：部分可见时，露区与挡区的分界。
 *
 * [from] = 可见采样质心，[to] = 被挡采样质心（均为 655 Vec3）。
 * 只做"取质心 + 连线"的算术，不引入线段-物体求交这种第二套几何（R4）。
 */
internal data class SilhouetteEdge(
    val exposedSide: ExposedSide,
    val from: Vec3,
    val to: Vec3,
    val visibleSamples: Int,
    val hiddenSamples: Int,
) {
    fun line(): String = "剪影|露${exposedSide.label}|可见$visibleSamples/挡$hiddenSamples"
}

/**
 * 可见读数。构造守卫把三条不可变量钉死：
 *  - PARTIAL 必须有露侧（R2：缺侧不许返回"部分可见"）；
 *  - PARTIAL 必须有剪影（R3：部分可见给剪影）；
 *  - 非 PARTIAL 不许带露侧/剪影（VISIBLE 是全露，HIDDEN 是全挡，都不存在"哪一侧"）。
 *
 * 想造一个"部分可见但说不出露哪侧"的读数 ⇒ 构造当场抛异常，F2 变异必红。
 */
internal data class VisibilityVerdict(
    val tier: VisibilityTier,
    val exposedSide: ExposedSide?,
    val silhouette: SilhouetteEdge?,
) {
    init {
        require(tier != VisibilityTier.PARTIAL || exposedSide != null) {
            "部分可见必须说清露哪侧（左/右/上/下）；缺侧不许返回部分可见"
        }
        require(tier != VisibilityTier.PARTIAL || silhouette != null) {
            "部分可见必须给剪影边界"
        }
        require(tier == VisibilityTier.PARTIAL || exposedSide == null) {
            "只有部分可见才有露侧；可见/不可见不许带侧"
        }
        require(tier == VisibilityTier.PARTIAL || silhouette == null) {
            "只有部分可见才有剪影边界"
        }
    }

    fun line(): String = buildString {
        append(tier.label)
        if (exposedSide != null) append("|露").append(exposedSide.label)
        if (silhouette != null) append('|').append(silhouette.line())
    }
}
