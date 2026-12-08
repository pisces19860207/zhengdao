// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu

/**
 * 1245 · 换通道前置闸（Context-free 纯判据，JVM 直接测）。
 *
 * ## 病根（629 §六遗留、617 引入）
 * [BaopuRuntime.switchChannel] 结尾无条件 `engine(appCtx)`。安全模式下引擎实例已被置空，
 * 这一次重建会撞上 617 首启那条 `Reading a state created after the snapshot` 栈；通道未配置
 * （[Provider.UNCONFIGURED_ID]）时同样不该在点击回调里同步装配。症状：设置页点「选模型／启用
 * 此通道」保存即崩。
 *
 * ## 为什么是纯函数
 * 判定只吃两个布尔（是否安全模式／是否未配置），不碰 Context、SP、引擎，
 * 所以 JVM 单测能把「安全模式 + 未配置」这一现场原样造出来，验证「不触达引擎 + 改走失败页」
 * 而不依赖 Robolectric 或真机。薄壳（switchChannel）只负责取真值与执行效应。
 *
 * ## 与 617 的关系（判据 R4）
 * 本闸**不改** 617 的换通道语义：正常情形（非安全模式且已配置）照样走同步 `engine(appCtx)`
 * 重建，617 那条判据（置空后同步重建）逐字保留。闸只在两档异常态下把这一次重建换成失败页。
 */
internal object SafeModeSwitchGuard {

    /**
     * 是否跳过引擎重建，改走 629 装配失败页。
     *
     * - [safeMode]：`StartupGate.state is StartupState.SafeMode`（装配失败后用户选了安全模式继续）
     * - [unconfigured]：解析后的通道 id 为 [Provider.UNCONFIGURED_ID]（1208 口径：没配就是没配）
     *
     * 两档任一为真 ⇒ 跳过。正常态两者皆假 ⇒ 照 617 同步重建，行为一字不变。
     */
    internal fun skipEngine(safeMode: Boolean, unconfigured: Boolean): Boolean =
        safeMode || unconfigured

    /**
     * 给失败页的一行人话说明（进 [com.example.zhengdao.startup.StartupFailure] 的 message）。
     * 不泄漏 Key，只说档位——判据 F2 靠它区分「改走失败页」与「静默吞」。
     */
    internal fun reason(safeMode: Boolean, unconfigured: Boolean): String = when {
        safeMode && unconfigured -> "安全模式且通道未配置：换通道未生效"
        safeMode -> "安全模式下不允许换通道"
        unconfigured -> "通道未配置：换通道未生效"
        else -> ""
    }
}
