// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十五批 · 类脑第 4 读数源的**装配层**：只做一件事——
// 把 [NeuralReadout] 的一行经 738 那条多贡献者出口（CalibrationWiring.addBodyLine）带进
// 本轮上下文。**不另开缝**：注册动作在 TriggerWiring 里复用同一条 addBodyLine。
//
// 取值三条（与 1125 外观读数同款）：
//   · 未装配 ⇒ 没有这一行，与"没有本单"逐字节一致；
//   · 读源抛错 ⇒ 当这一轮没有 ⇒ `[神经读数] absent`，不把异常带进主链；
//   · 有读数 ⇒ 恰好一行，逐字来自 [NeuralReadout.line]，本层不重算、不改判。
//
// 默认读源＝[BrainShadow.latestSamples]（影子轮末在内存留下的本轮样本，零 IO）。
package com.example.zhengdao.baopu.brain

import java.util.concurrent.ConcurrentLinkedDeque

/** 类脑读数在写作链上的唯一出口。 */
internal object BrainReadoutRuntime {

    /** 回执行标签——端到端判据要在回执里 grep 到的就是它。 */
    const val TRACE_TAG = "[brain-read]"

    private const val TRACE_KEEP = 64

    /** 读源缝。null ⇒ 未装配 ⇒ 不出行；默认取影子轮末留在内存的本轮样本。 */
    @Volatile
    private var source: (() -> List<NeuralSample>)? = null

    /** 回执出口：装配方可接到日志；null ⇒ 只留内存回执。 */
    @Volatile
    var traceSink: ((String) -> Unit)? = null

    /**
     * 738 尾部要的 0..1 行贡献者。存成字段而不是每次现取函数引用：
     * 摘缝要按同一性把它从表里去掉，bound callable reference 每次求值都是新对象。
     */
    val contributor: () -> List<String> = { lines() }

    private val receipts = ConcurrentLinkedDeque<String>()

    /** 一次装配：不改既有缝，只往那条多贡献者表注册一个贡献者。 */
    fun install(
        samples: (() -> List<NeuralSample>)? = null,
        trace: ((String) -> Unit)? = null,
    ) {
        source = samples ?: { latestSamples }
        traceSink = trace
    }

    /** 回滚位：摘缝由装配层调 removeBodyLine；这里只把源与回执清掉。 */
    fun detach() {
        source = null
        traceSink = null
        receipts.clear()
    }

    fun resetForTest() = detach()

    /** 本轮读数：读源抛错当没有，仍出 absent 行——绝不把异常带进 738。 */
    fun samples(): List<NeuralSample> =
        runCatching { source?.invoke() ?: emptyList() }.getOrDefault(emptyList())

    /**
     * 唯一出口：未装配 ⇒ **空表**（与没有本单逐字节一致）；已装配 ⇒ 恰好一行，
     * 缺读数那一行写 absent，不造 0 档。
     */
    fun lines(): List<String> {
        if (source == null) return emptyList()
        val out = listOf(NeuralReadout.line(samples()))
        out.forEach { trace(it) }
        return out
    }

    fun receiptLines(): List<String> = receipts.toList()

    private fun trace(line: String) {
        receipts.addLast(line)
        while (receipts.size > TRACE_KEEP) receipts.pollFirst()
        runCatching { traceSink?.invoke(line) }
    }
}
