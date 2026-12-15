// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百批 · 骨架档位词汇表：点—线—关节三层只说档，不说量。
//
// 为什么要有这一批：865 只有十四个骨点，穿模检测拿它当基准时「手肘有没有插进躯干」
// 只能碰运气——两点之间缺一段、段与段之间缺一个关节。本单补的是**线与关节**，
// 点直接复用 865 的 FramePoint（不改它），关节名与限位引用 655 的 JointNames/JointChain（不另建）。
//
// 五条边界（机器可判）：
// ① 三层齐：点（865 的 FramePoint）＋段（本单 BoneSegment）＋关节（本单 Joint）；
// ② 限位只引用 655：本包零 min/max 数值、零独立限位表，只存 655 关节名字符串；
// ③ 禁数值：全包只有档枚举，不出现长度单位、角度单位、比例；
// ④ 距离档可判：手肘在躯干侧面＝邻档，插进躯干＝贴档——可判定、有正负例；
// ⑤ 零装配：不产工具、不进闸、不写库、不改 865/655/686/901。
package com.example.zhengdao.baopu.state.frame

/** 本单唯一来源口径。对外每条结论都引用它。 */
internal const val SKELETON_SOURCE: String =
    "派工单-2026-12-15-第九百批（骨架·点线关节）＋本项目工程假设"

/** 口径成形日。 */
internal const val SKELETON_AS_OF: String = "2026-12-15"

/**
 * 段长档：一段骨架线相对另一段是短、中、长。
 *
 * 这是**相对档**，不是厘米、不是比例。下游只许比较档序，不许换算成尺寸。
 */
internal enum class LengthTier(val label: String, val rank: Int) {
    SHORT("短", 0),
    MID("中", 1),
    LONG("长", 2),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/**
 * 段粗档：一段骨架线是细、中、粗。
 *
 * 同样是相对档，不写直径、周长或任何量纲。
 */
internal enum class RadiusTier(val label: String, val rank: Int) {
    THIN("细", 0),
    MID("中", 1),
    THICK("粗", 2),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/**
 * 两段最近距离档：贴／邻／分。
 *
 * [rank] 越大越近（0 远、2 近）；取最近时用 rank，不靠声明次序。
 * 这是**离散档**，由两端点所在位置群与八向档推导，不是几何距离测量值。
 */
internal enum class ProximityTier(val label: String, val rank: Int) {
    APART("分", 0),
    NEIGHBOR("邻", 1),
    TOUCH("贴", 2),
    ;

    companion object {
        const val COUNT: Int = 3

        fun nearest(a: ProximityTier, b: ProximityTier): ProximityTier =
            if (a.rank >= b.rank) a else b
    }
}

/** 三态判定，口径与 865 的 FrameVerdict 一致（severity 越大越严）。 */
internal enum class SkeletonVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    HINT("提示", 1),
    DENY("红", 2),
    ;

    companion object {
        fun worst(a: SkeletonVerdict, b: SkeletonVerdict): SkeletonVerdict =
            if (a.severity >= b.severity) a else b
    }
}
