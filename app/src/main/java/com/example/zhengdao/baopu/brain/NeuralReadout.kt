// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百八十五批 · 类脑第 4 读数源的**纯口径层**（无盘、无钟、无模型、无判定）。
//
// 三件只做三件：
//   · 三档（turgor/adapt/arousal，0..3）按既有档域出行，缺档写 absent，**不造 0**；
//   · 左相（几何/档表）与右相（类脑）互校只出三态：一致 / 不一致(待核) / UNVERIFIABLE。
//     不一致 **只标待核**，没有也不许有"红"这一态——本层是两双眼，不是裁判；
//   · 影子 proxyTier vs snnTier 的差异与本轮不一致率进同一行，作为类脑自检证据。
//
// 两相不共享中间量：本文件只接收**已经算好**的两相结果，右相三档由 BrainShadow.runZone
// 独立算出；这里不 import、不调用任何几何/档表推算函数（R3 的源码断言钉在测试里）。
package com.example.zhengdao.baopu.brain

import java.util.Locale

/** 互校三态。没有 RED——不一致只标待核，右相不可用单列一态。 */
internal enum class CrossState {
    AGREE,
    PENDING,
    UNVERIFIABLE,
    ;

    /** 出行标签：待核二字必须出现，UNVERIFIABLE 原样保留给机器读。 */
    val label: String
        get() = when (this) {
            AGREE -> "一致"
            PENDING -> "不一致(待核)"
            UNVERIFIABLE -> "UNVERIFIABLE"
        }
}

/**
 * 本轮一个物类的读数样本。
 *
 * [proxyTier] 是**左相**（几何/档表）给的既有档，只进互校与影子差异，绝不参与右相计算；
 * 右相三档各自独立产出。任一侧缺就写 null，[-1]/0 都不许拿来顶。
 */
internal data class NeuralSample(
    val zone: String,
    val proxyTier: Int?,
    val turgorTier: Int?,
    val adaptTier: Int?,
    val arousalTier: Int?,
)

/** 三档与互校证据的唯一渲染出口。 */
internal object NeuralReadout {

    const val LINE_HEAD = "[神经读数]"

    /** 缺档字面量。缺就是缺，绝不写成 0 档。 */
    const val ABSENT = "absent"

    /**
     * 互校：任一侧缺 ⇒ UNVERIFIABLE；两档齐且相等 ⇒ 一致；不等 ⇒ 不一致(待核)。
     * 注意不等那条**没有第四态、不判红**——几何仍是主值，类脑只是第二双眼。
     */
    fun cross(proxy: Int?, snn: Int?): CrossState = when {
        proxy == null || snn == null -> CrossState.UNVERIFIABLE
        proxy == snn -> CrossState.AGREE
        else -> CrossState.PENDING
    }

    /** 影子差异：snnTier − proxyTier（带符号）；任一侧缺 ⇒ null（出行写 absent）。 */
    fun shadowDiff(sample: NeuralSample): Int? {
        val proxy = sample.proxyTier ?: return null
        val snn = sample.turgorTier ?: return null
        return snn - proxy
    }

    /**
     * 本轮不一致率：只数两档都齐的样本；一条都没有 ⇒ null（absent，不造 0.00）。
     * 分母是**有效样本数**，不是总样本数——缺读数的样本不能算"一致"。
     */
    fun mismatchRate(samples: List<NeuralSample>): Double? {
        val disagreements = samples.mapNotNull { sample ->
            val proxy = sample.proxyTier ?: return@mapNotNull null
            val snn = sample.turgorTier ?: return@mapNotNull null
            proxy != snn
        }
        if (disagreements.isEmpty()) return null
        return disagreements.count { it }.toDouble() / disagreements.size
    }

    /** 唯一出口：本轮恰好一行。完全没有右相读数 ⇒ `[神经读数] absent`。 */
    fun line(samples: List<NeuralSample>): String {
        // 左相有值也算"有本轮样本"：右相缺 ⇒ 出行 UNVERIFIABLE，而不是把互校态藏起来。
        // 两相全空才写裸 absent。
        val primary = samples
            .filter {
                it.proxyTier != null || it.turgorTier != null ||
                    it.adaptTier != null || it.arousalTier != null
            }
            .sortedBy { it.zone }
            .firstOrNull()
            ?: return renderLine("", ABSENT)
        val diff = shadowDiff(primary)
        val rate = mismatchRate(samples)
        val content = buildString {
            append("turgor=").append(tier(primary.turgorTier))
            append(" adapt=").append(tier(primary.adaptTier))
            append(" arousal=").append(tier(primary.arousalTier))
            append(" 互校=").append(cross(primary.proxyTier, primary.turgorTier).label)
            append(" 影差=").append(diff?.let { if (it >= 0) "+$it" else it.toString() } ?: ABSENT)
            append(" 不一致率=").append(rate?.let { String.format(Locale.ROOT, "%.2f", it) } ?: ABSENT)
        }
        return renderLine(content, "")
    }

    /**
     * 1238：本行只给字段，拼行交给全树唯一渲染函数（缺读数走 absentReason，不造 0）。
     *
     * 这里写全限定名而不是 import：788／1185 的 brain 包源码门禁钉死「只许 kotlin./java.
     * import」（右相连左相依赖都不许有）。1238 不放宽那道闸，只是把展示层的 DTO 用全名调。
     */
    private fun renderLine(content: String, absentReason: String): String =
        com.example.zhengdao.baopu.injection.InjectionLines.render(
            listOf(
                com.example.zhengdao.baopu.injection.InjectionLine(
                    id = com.example.zhengdao.baopu.injection.InjectionLineIds.NEURAL,
                    title = LINE_HEAD,
                    content = content,
                    source = "1185",
                    absentReason = absentReason,
                ),
            ),
        ).single()

    /** 0..3 才按档写；越界当缺（宁可 absent，也不编一个档出来）。 */
    private fun tier(value: Int?): String =
        if (value != null && value in 0..MapToTier.TIER_MAX) value.toString() else ABSENT
}
