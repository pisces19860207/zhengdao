// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百四十四批 · SNN 时序 reservoir v0 的定稿常量（单一真源）。
//
// 定位：独立共享的稀疏 reservoir，**不与 64 的 ShadowNet 混**。
// 规模：默认 1024（最小可行）；窄域可试 512；2048 留余量；4096 只当上限/基准。
// 结构：每个神经元固定 fan-in 16 ⇒ 1024 时 16k 突触；步长 5 ms 沿用既有口径。
// 事件驱动：只有活跃事件才步进（每事件 4 步），安静轮零步进；跨轮只留压缩后的有界 carry。
// 有界：每个窗口至多 1200 步；到顶先压缩一半状态再翻窗，状态永远有界。
package com.example.zhengdao.baopu.reservoir

internal object ReservoirParams {

    /** 窄域试验档。 */
    const val N_NARROW = 512

    /** 默认：最小可行 1024。 */
    const val N_DEFAULT = 1024

    /** 推荐留余量档（本单不当默认）。 */
    const val N_RESERVE = 2048

    /** 上限／基准档（本单不当默认）。 */
    const val N_CEIL = 4096

    /** 独立 seed（与 64 影子的 0x5eed 无关）。 */
    const val SEED = 0x1444L

    /** 每神经元固定入边数 ⇒ 1024 时 16k 突触。 */
    const val FAN_IN = 16

    /** 兴奋性比例 4/5（与 64 的 48/64 同比例，不共用网络）。 */
    const val EXC_NUM = 4
    const val EXC_DEN = 5

    /** 输入事件流通道数：世界模型事件 / 档位变化 / 工具成败 / 缺席差代理 / 延迟 / 异常 / 待升级代理 / 上下文。 */
    const val CHANNELS = 8

    /** 每个输入通道固定投射到的神经元数。 */
    const val INPUT_FAN_IN = 16

    /** 低维 readout 的特征维数（全群按块池化；候选只读这 16 维）。 */
    const val FEATURE_DIM = 16

    /** 每个活跃事件推进的内部步数（事件驱动）。 */
    const val STEPS_PER_EVENT = 4

    /** 每窗口步数上限（沿用 1200 步/窗口口径）；跨轮 carry 只记窗口内已用步数。 */
    const val MAX_STEPS_PER_WINDOW = 1200

    /** 逻辑步长（ms），与既有影子口径一致。 */
    const val DT_MS = 5.0

    /** 漏电积分器参数（固定，不做在线学习）。 */
    const val LEAK = 0.88f
    const val THETA = 1.0f
    const val V_RESET = -0.15f
    const val REFRAC_STEPS = 2
    const val TRACE_DECAY = 0.86f
    const val TRACE_CAP = 4.0f

    /** 压缩 carry 的量化幅值（膜电位 ±4；迹 0..4 映射到 0..127）。 */
    const val CARRY_SCALE = 4.0f
    const val CARRY_HEADER_BYTES = 24

    /** 合法规模闭集：只收 512/1024/2048/4096，不静默夹取。 */
    fun support(n: Int): Boolean =
        n == N_NARROW || n == N_DEFAULT || n == N_RESERVE || n == N_CEIL

    /** 兴奋性神经元数（前 excCount 个为兴奋性）。 */
    fun excitatory(n: Int): Int = n * EXC_NUM / EXC_DEN

    /** 突触数（1024 ⇒ 16384）。 */
    fun synapses(n: Int): Int = n * FAN_IN

    /** 低维特征每块神经元数（1024/16 = 64）。 */
    fun blockSize(n: Int): Int = n / FEATURE_DIM

    /** 1024 规模的结构内存粗估（不含 JVM 对象头）：权重/索引/状态/迹/carry。 */
    fun bytesEstimate(n: Int): Int {
        val syn = synapses(n) + CHANNELS * INPUT_FAN_IN
        return syn * 6 + n * 18 + 2 * n + CARRY_HEADER_BYTES
    }
}