// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百三十批 P0 · 旧版开关：默认走旧路径（与现版逐字节一致）；新契约并行可选。
package com.example.zhengdao.baopu.state.thermo

/** 两条并行路径：LEGACY = 旧 730 行为；CONTRACT = P0 新契约快照（仍调用旧机制求值）。 */
internal enum class ThermoPath {
    LEGACY,
    CONTRACT,
    /** 1518 P2：真实七机制＋834 消费链；默认永不选中。 */
    REAL_SEVEN,
}

internal object LegacySwitch {
    /** 旧版开关：默认开（旧行为）；传 false 才走新契约路径。 */
    fun path(legacyEnabled: Boolean = ThermoModelConfig.LEGACY_ENABLED_DEFAULT): ThermoPath =
        if (legacyEnabled) ThermoPath.LEGACY else ThermoPath.CONTRACT

    /** 新契约开关：默认关；与 [path] 互为正反，便于按新口径调用。 */
    fun pathForNewContract(enabled: Boolean = ThermoModelConfig.NEW_CONTRACT_ENABLED_DEFAULT): ThermoPath =
        if (enabled) ThermoPath.CONTRACT else ThermoPath.LEGACY

    /** 1518 P2 真实七机制开关：默认关；沿用 Config 口径，不另造默认开启。 */
    fun pathForRealSeven(enabled: Boolean = ThermoModelConfig.REAL_SEVEN_ENABLED_DEFAULT): ThermoPath =
        if (enabled) ThermoPath.REAL_SEVEN else ThermoPath.LEGACY

    /** 生产运行期 P2 开关：默认关；只允许装配/测试显式打开，关时旧路径逐字节不变。 */
    @Volatile
    var realSevenEnabled: Boolean = ThermoModelConfig.REAL_SEVEN_ENABLED_DEFAULT
        private set

    fun setRealSevenEnabled(enabled: Boolean) {
        realSevenEnabled = enabled
    }

    fun resetRealSevenEnabled() {
        realSevenEnabled = ThermoModelConfig.REAL_SEVEN_ENABLED_DEFAULT
    }
}
