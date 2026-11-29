// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 声学层档位：五维闭集枚举。
//
// 口径：声音在环境里怎么传、怎么被听到——与 819（这个人说话什么样）正交。
// 所有 `steps` 都是**档序步数**（0/1/2），不是分贝、不是米、不是频率；
// 它们只参与「可闻度表」的一次性生成，运行期只做查表，不做任何声学计算。
package com.example.zhengdao.baopu.state.acoustic

internal const val ACOUSTIC_SOURCE =
    "派工单-2026-11-28-第九百五十九批（声学层）＋制卡总纲 00-07 声学触发器"
internal const val ACOUSTIC_AS_OF = "2026-11-28"
internal const val ACOUSTIC_DISCLAIMER = "非声学仿真·非诊断·仅档位"

/** ① 声源档（四类）。只分类，不参与可闻度加权——把人声判得「更响」是声学仿真的入口。 */
internal enum class SourceTier(val label: String) {
    VOICE("人声"),
    FRICTION("摩擦"),
    LIQUID("液体"),
    AMBIENT("环境"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** ① 距离档。`steps` 为档序步数，非长度。 */
internal enum class DistanceTier(val label: String, val steps: Int) {
    NEAR("近", 0),
    MID("中", 1),
    FAR("远", 2),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** ① 遮挡档。`steps` 为档序步数；隔墙必须压到「听不到」，见可闻度不变量。 */
internal enum class OcclusionTier(val label: String, val steps: Int) {
    NONE("无遮挡", 0),
    DOOR("隔门", 1),
    WALL("隔墙", 2),
    ;

    companion object {
        const val COUNT = 3
    }
}

/**
 * ② 混响档。依据 836 分层场景图（本仓以 860 的 `SceneLayer` 代理，未自造空间尺寸）。
 * `steps` 表可辨度的档序步数：明显混响把字句拖模糊，归「隐约」一档。
 */
internal enum class ReverbTier(val label: String, val steps: Int, val basis: String) {
    DRY("干", 0, "无回声空间"),
    LIGHT("略混响", 0, "小室·近硬面"),
    HEAVY("明显混响", 1, "大空间·多硬面"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** ③ 掩蔽档。`steps` 为档序步数；其他声源（风/水/机器，口径引 866/834）是掩蔽来源。 */
internal enum class MaskTier(val label: String, val steps: Int) {
    NONE("无", 0),
    PARTIAL("部分", 1),
    FULL("完全", 2),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** ④ 可闻度三态。`level` 与枚举下标一致：0 听不到 / 1 隐约 / 2 听得到。 */
internal enum class Audibility(val label: String, val level: Int) {
    INAUDIBLE("听不到", 0),
    FAINT("隐约", 1),
    AUDIBLE("听得到", 2),
    ;

    companion object {
        const val COUNT = 3

        fun of(level: Int): Audibility = entries[level.coerceIn(0, 2)]
    }
}
