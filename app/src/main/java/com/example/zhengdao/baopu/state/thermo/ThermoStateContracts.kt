// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P0 · 外层状态契约：只含档位 0–3 与方向，不含内部定点。
// ExposureResult / StateSnapshot 是并行新契约输出；旧路径默认不经过这里。
package com.example.zhengdao.baopu.state.thermo

/** 一维的对外状态：档位 0–3 + 方向（升/降/平），不含任何连续量。 */
internal data class StateDelta(
    val grade: Int,
    val direction: Direction,
) {
    init {
        require(grade in ThermoModelConfig.GRADE_MIN..ThermoModelConfig.GRADE_MAX) {
            "档位越界: $grade"
        }
    }
}

/** 一条机制贡献：机制 id + 输出维度 + 方向 + 可读依据；不含数值。 */
internal data class Contribution(
    val mechanismId: String,
    val dim: OutDim,
    val direction: Direction,
    val reason: String,
) {
    init {
        require(mechanismId.isNotBlank()) { "mechanismId 不能为空" }
        require(reason.isNotBlank()) { "reason 不能为空" }
    }
}

/**
 * 观测完整度四档（封闭枚举，不用 0–1 浮点）；语义只是“本次已知观测的完整度”，
 * **不是**模型内部确定性，也不表示推断结论正确概率。
 *
 * - [HIGH]：本次提交了完整观测（无 Unknown 缺失）；初始基线态亦为 HIGH。
 * - 本次 ADVANCE 拿到新环境观测并经评估后，按 Unknown 缺失项数重算（可降可升）。
 * - [NotApplicable] 属 Absent（明确不适用），不算 Unknown 缺失；失败/读不到必须留在
 *   [Unknown] 并计为缺失，不得伪装成空成功。
 * - RECOVER 不请求、不产生新环境观测：沿用推进前 [Confidence] 原值，不得因缺失列表
 *   为空自动回到 [HIGH]；只有带新观测的 ADVANCE 通过评估后才可提升。
 */
internal enum class Confidence(val level: Int, val label: String) {
    UNKNOWN(0, "未知"),
    LOW(1, "低"),
    MEDIUM(2, "中"),
    HIGH(3, "高"),
    ;

    companion object {
        const val COUNT = 4
    }
}

/** 一次暴露的目标结果：八维档位 + 置信度 + 缺失输入 + 贡献。 */
internal data class ExposureResult(
    val target: Map<OutDim, StateDelta>,
    val confidence: Confidence,
    val missingInputs: List<String>,
    val contributions: List<Contribution>,
) {
    init {
        require(target.keys == OutDim.entries.toSet()) { "目标态必须恰含八维" }
        require(target.getValue(OutDim.VESSEL_VISIBLE).grade <= ThermoModelConfig.SURFACE_VESSEL_MAX) {
            "血管可见档越界"
        }
    }
}

/**
 * 对外状态快照：只含档位化状态与元信息，不含内部定点/毫档/秒。
 * `states` 恰含八维；surface 三维用 [wetFilm]/[colorShift]/[vesselVisible] 读取。
 */
internal data class StateSnapshot(
    val stepIndex: Int,
    val trendWindow: Int,
    val states: Map<OutDim, StateDelta>,
    val contributions: List<Contribution>,
    val missingInputs: List<String>,
    val modelVersion: String,
    /** 观测完整度置信度（见 [Confidence] 契约）；不代表模型内部确定性。 */
    val confidence: Confidence,
) {
    init {
        require(stepIndex >= ThermoModelConfig.STEP_INDEX_MIN) { "stepIndex 越界" }
        require(trendWindow in ThermoModelConfig.INDEX_MIN..ThermoModelConfig.SUBSTEP_LIMIT) {
            "trendWindow 越界"
        }
        require(states.keys == OutDim.entries.toSet()) { "快照必须恰含八维" }
        require(states.getValue(OutDim.VESSEL_VISIBLE).grade <= ThermoModelConfig.SURFACE_VESSEL_MAX) {
            "血管可见档越界"
        }
        require(modelVersion.isNotBlank()) { "modelVersion 不能为空" }
    }

    val volume: StateDelta get() = states.getValue(OutDim.VOLUME)
    val hang: StateDelta get() = states.getValue(OutDim.HANG)
    val rugosity: StateDelta get() = states.getValue(OutDim.RUGOSITY)
    val cling: StateDelta get() = states.getValue(OutDim.CLING)
    val cremasteric: StateDelta get() = states.getValue(OutDim.CREMASTERIC)
    val wetFilm: StateDelta get() = states.getValue(OutDim.WET_FILM)
    val colorShift: StateDelta get() = states.getValue(OutDim.COLOR_SHIFT)
    val vesselVisible: StateDelta get() = states.getValue(OutDim.VESSEL_VISIBLE)

    fun gradeOf(dim: OutDim): Int = states.getValue(dim).grade
}
