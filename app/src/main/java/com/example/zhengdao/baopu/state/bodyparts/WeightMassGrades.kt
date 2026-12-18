// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十四批 · 重量·质量·体积：三件分开建模，任两件之间不许推导。
//
// 2026-11-25 用户问「下体有重量吗」，实核没有：866 给的是"厚度/凸凹"，815 给的是"三轴档"，
// 都不是质量；bodyparts 下原本没有 mass/volume 字段。本包把三件各立一档，写死三条边界：
//
//   · volumeTier 只说占空间多少（660 尺寸＋805/807 形态），≠ 质量；
//   · massTier 只说组织的"实沉"（密度＋体积两个**显式输入**），≠ 体积；
//   · pendulousLoad 只说主观"坠/沉/晃"（质量＋悬韧带＋体位＋支撑的组合语境），≠ 质量。
//
// 关键：**"依据"不是"推导"**。pendulousLoad 依据质量×体位×支撑，是把三件当作组合语境供判据
// 核对合法性，绝不等于从质量算出一个坠感值。三件全部由调用方显式给档，本包一个档都不从别的档算出来。
//
// 只给档不给量：克/毫升/牛顿一律不出现（对齐 912 内外分层口径）。充血态只经 810/730 读，
// 本包不自算"充血后重多少"。不改 815/866/660/805/807/810/730。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.impact.Finding
import com.example.zhengdao.baopu.state.impact.FindingLevel

/** 本单唯一来源口径。对外每条结论都引用它，不许出处不明。 */
internal const val WEIGHT_MASS_SOURCE_IDS: String = "660/805/807/810/730/866/815/912"

/** 口径成形日：档位定义与组合夹具都以这一天为准。 */
internal const val WEIGHT_MASS_AS_OF: String = "2026-12-19"

/**
 * 体积档 0–3（小/中/大/很大）：**只表达占位**。
 * 来源是 660 尺寸档＋805/807 形态档；与质量之间没有推导边。
 * 四档只表示占位由小到大，不是任何容积数值。
 */
internal enum class VolumeTier(val level: Int, val label: String) {
    SMALL(0, "小"),
    MID(1, "中"),
    LARGE(2, "大"),
    VERY_LARGE(3, "很大"),
    ;

    companion object {
        const val LAST = 3

        fun of(level: Int): VolumeTier = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 质量档 0–3（轻/中/沉/很沉）：**组织的"实沉"**。
 * 命题意图是"密度（脂肪者/肌实者/充血者）＋体积"共同决定，但本包**不实现这个决定过程**：
 * 密度档与体积档都是显式输入，质量档也是显式输入；只判"齐不齐、组合合不合法"，
 * 绝不写 `massTier = f(volumeTier)` 这种边。
 */
internal enum class MassTier(val level: Int, val label: String) {
    LIGHT(0, "轻"),
    MID(1, "中"),
    HEAVY(2, "沉"),
    VERY_HEAVY(3, "很沉"),
    ;

    companion object {
        const val LAST = 3

        fun of(level: Int): MassTier = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 密度档：脂肪者／肌实者／充血者。
 * 与质量档**同时给**（判据①），质量档不许缺了密度档单独出现。
 * [CONGESTED] 只是"从 810/730 读到充血态"的来源标签：本包不据此计算质量变化。
 */
internal enum class DensityTier(val label: String) {
    FATTY("脂肪者"),
    MUSCULAR("肌实者"),
    CONGESTED("充血者"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/**
 * 重量感档 0–3（无坠感/略坠/明显坠/坠得难受）：**主观"坠/沉/晃"**。
 * 依据质量＋悬韧带＋体位＋支撑这一**组合语境**，但档本身是显式输入：
 * 同质量在立位可以"明显坠"、在卧位可以"无坠感"，两者同时合法——
 * 这正是"mass→pendulousLoad 不许推导"的可证伪落点。
 */
internal enum class PendulousLoad(val level: Int, val label: String) {
    NONE(0, "无坠感"),
    SLIGHT(1, "略坠"),
    OBVIOUS(2, "明显坠"),
    SEVERE(3, "坠得难受"),
    ;

    companion object {
        const val LAST = 3

        fun of(level: Int): PendulousLoad = entries[level.coerceIn(0, LAST)]
    }
}

/**
 * 身体体位闭集：立/坐/卧。只作重量感的组合语境，不单独决定任何档。
 * 与 805 的 [com.example.zhengdao.baopu.state.bodyparts.Posture]（放松/收紧/屈曲用力，肌肉姿态）
 * 是**不同维度**：那是肌肉状态，这是身体体位；两者不复用、不互推（对齐三件分开的纪律）。
 */
internal enum class WeightPosture(val label: String) {
    STAND("立位"),
    SIT("坐位"),
    LIE("卧位"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/** 支撑闭集：内裤/衣物。只作重量感的组合语境，不单独决定任何档。 */
internal enum class Support(val label: String) {
    UNDERWEAR("内裤"),
    CLOTHING("衣物"),
    ;

    companion object {
        const val COUNT = 2
    }
}

/**
 * 判定输入：三档＋密度档**四件都显式给**（可空是为了让"缺"能被判据咬住），
 * 体位/支撑给默认值仅表示"未特别声明"，不参与任何档的推导。
 */
internal data class WeightMassInput(
    val volumeTier: VolumeTier? = null,
    val massTier: MassTier? = null,
    val pendulousLoad: PendulousLoad? = null,
    val densityTier: DensityTier? = null,
    val posture: WeightPosture = WeightPosture.STAND,
    val support: Support = Support.UNDERWEAR,
)

/** 判定输出：缺项、组合回显、判据账、可写行、最坏档。 */
internal data class WeightMassVerdict(
    val complete: Boolean,
    val missing: List<Int>,
    val combination: String,
    val findings: List<Finding>,
    val lines: List<String>,
    val worst: FindingLevel,
)
