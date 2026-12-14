// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十五批 · 上下文压缩三件（compaction）· 开关真相源。
//
// 为什么单独一个文件：本单三条路径（① 摘要 ② 图片卸载 ③ 工具结果剪枝）各自要能
// **独立**开关（R1）。开关只放纯布尔，装配层读配置后注入——引擎与判据不摸存储，
// 与 `harness/HarnessSwitches` 同一房型。
//
// 默认值口径：三件全 **关**。理由只有一条 —— 三条路径都会改变送进模型的正文，
// 默认关 ⇒ 与本单存在之前逐字节一致（老单的判据不用跟着改）；要变瘦必须显式打开。
package com.example.zhengdao.baopu.compact

/**
 * 三条压缩路径各自的开关（互相独立，没有「总闸」）。
 *
 * 「独立」是可验收的口径：只开 [summary] 时，图片与工具结果**一个字节都不动**；
 * 只开 [toolPrune] 时，历史轮次不折叠、图片照发。八种组合由
 * `Compaction1335Test.R1` 逐组真跑。
 */
internal data class CompactionSwitches(
    /** ① 摘要压缩：超阈值 ⇒ 把较早轮次压成摘要块（保留三类硬事实）。 */
    val summary: Boolean = false,
    /** ② 图片卸载：图片不进正文，只留「图 N：一句话说明」＋指针。 */
    val imageOffload: Boolean = false,
    /** ③ 工具结果剪枝：长输出只留头尾各 K 行，中段省略＋可回溯指针。 */
    val toolPrune: Boolean = false,
) {
    /** 三件全关（默认）⇒ 调用方可以据此完全跳过压缩层。 */
    val any: Boolean get() = summary || imageOffload || toolPrune

    companion object {
        /** 全关（默认值；给调用方当默认参数用，避免每处 new 一个）。 */
        val OFF = CompactionSwitches()

        /** 配置键（装配层照这三个键读；**不许**把三件塞进一个键）。 */
        const val KEY_SUMMARY = "compaction.summary.enabled"
        const val KEY_IMAGE_OFFLOAD = "compaction.image.offload.enabled"
        const val KEY_TOOL_PRUNE = "compaction.tool.prune.enabled"

        /** 从配置读三个键（缺省一律 false；读失败按关处理，不把异常带进主链）。 */
        fun fromConfig(read: (String) -> Boolean): CompactionSwitches = CompactionSwitches(
            summary = runCatching { read(KEY_SUMMARY) }.getOrDefault(false),
            imageOffload = runCatching { read(KEY_IMAGE_OFFLOAD) }.getOrDefault(false),
            toolPrune = runCatching { read(KEY_TOOL_PRUNE) }.getOrDefault(false),
        )
    }
}