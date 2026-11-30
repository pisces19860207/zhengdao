// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百七十八批 · harness 缺口实现（791 §六 #2/#3/#9/#13/#14/#15）。
//
// 六件新能力每件都有「可关闭」开关（H1）——本文件是开关的**唯一真相源**。
// 纪律：这里只放纯布尔默认（无 Android/IO/Context），装配层（BaopuRuntime）用
// SharedPreferences 读用户值后注入；引擎与纯判据只吃布尔，不摸存储。
//
// 默认值口径（写死在这、报告逐条贴）：
//   · #2 退避重试 / #3 token 熔断 / #14 验收硬闸 / #15 显式收工：默认 **开**
//     —— 这四件是安全护栏，默认关等于没实现（H2 红必须停 / H3 done 需证据）；
//   · #9 环境基线进 prompt / #13 追加面仲裁：默认 **开**
//     —— 两件都只改 prompt 文本、不拦流程；开才有行为可观察（H1）。
//   六件都可由装配层关掉做对照实验（关掉＝走接线前的旧行为，逐字节一致）。
package com.example.zhengdao.baopu.harness

/** 六件 harness 能力的开关默认值（纯数据，装配层读 SP 后覆盖）。 */
internal object HarnessSwitches {
    /** #2 模型端失败退避重试（次数/间隔/可放弃）。默认开。 */
    const val MODEL_RETRY_ENABLED_DEFAULT = true

    /** #3 token 口径熔断（先读数后阈值，缺参 absent）。默认开。 */
    const val TOKEN_CIRCUIT_ENABLED_DEFAULT = true

    /** #9 时间等环境基线进 prompt（≤N 字）。默认开。 */
    const val ENV_BASELINE_ENABLED_DEFAULT = true

    /** #13 追加面 token 级统一仲裁（谁多谁让）。默认开。 */
    const val APPEND_ARBITRATION_ENABLED_DEFAULT = true

    /** #14 三层验收硬闸（红必须停）。默认开。 */
    const val ACCEPTANCE_GATE_ENABLED_DEFAULT = true

    /** #15 显式收工（done 判定器需证据）。默认开。 */
    const val DONE_EVIDENCE_ENABLED_DEFAULT = true
}
