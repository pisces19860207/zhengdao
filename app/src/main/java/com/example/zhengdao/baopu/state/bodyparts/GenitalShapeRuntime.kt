// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百零三批 · 下体形状接进写作上下文（867 的「另立接线批」）。
//
// 867 交付时把话写在明处：五个生产文件是**纯口径层**，`GenitalShapeJudge` 包外零调用，
// 「接线要另立批」（867 报告 §十一·2）。本文件就是那一刀，只做三件事：
//   · 挂缝：`install(blocks)` 把一条"读出一行"的贡献者注册进 738 尾部（[CalibrationWiring.addBodyLine]）；
//   · 取块：`currentBlock()` 现取一次块——块源抛错也当"没有"，不把异常带进主链（与 995 同口径）；
//   · 出行：`lines()` 是唯一出口。**有结论只出结论，没有结论才出形状行**。
//
// 为什么有红就不出形状行：形状行是"照着写"的输入，结论是"这条不能写"的拦截。
// 两者同时进上下文，等于把一具不可能的身子交给模型照着写（正是 867 S3 要拦的那种身子）。
//
// 房型照 995 [ProportionRuntime]：install 挂缝、detach 即回滚、resetForTest 与 detach 同效；
// 未装配 ⇒ 738 那条 provider 返回空表 ⇒ 主链输出与"没有本单"逐字节一致。
// 本文件不读盘、不读时钟、不调模型：块从缝里来，出门只有一行（或几条结论）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.calibration.CalibrationWiring
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * 867 的下体形状在写作链上的唯一接口。
 *
 * 为什么不自己造一个"默认身子"：867 的 `GenitalShapeBlock` 七个字段全必填、没有默认值，
 * 938／939 的口径是「不许替人预设发育档」——本层照抄这条：**拿不到块就不出声**，
 * 不拿默认档凑一行出来（判据：未绑块源 ⇒ 0 行，与没有本单逐字节一致）。
 */
internal object GenitalShapeRuntime {

    const val TRACE_TAG = "[genital-shape]"

    /** 回执只留最近这些条（与 852／995 同口径；本层不写盘，落盘归装配方给的 traceSink）。 */
    private const val TRACE_KEEP = 64

    /** 块源缝：null／未装配 ⇒ 空表（与没有本单逐字节一致）。 */
    @Volatile
    var blockSource: (() -> GenitalShapeBlock?)? = null

    /** 回执出口：装配方可接到日志；null ⇒ 只留内存回执。 */
    @Volatile
    var traceSink: ((String) -> Unit)? = null

    /**
     * 738 尾部要的那个 0..n 行贡献者。
     * **存成字段而不是每次现取函数引用**：`detach()` 要按同一性把它从缝里摘掉，
     * 而 bound callable reference 每次求值都是新对象（995 没这个问题，它只有一根缝）。
     */
    val provider: () -> List<String> = { lines() }

    private val receipts = ConcurrentLinkedDeque<String>()

    /**
     * 一次装配：把 867 的结论挂进 738 尾部（纯追加，不动 722 三行与 L1/L2 预算）。
     * [blocks] 缺省＝未绑块源 ⇒ 738 那条 provider 返回空表 ⇒ 与"没有本单"逐字节一致。
     */
    fun install(blocks: (() -> GenitalShapeBlock?)? = null, trace: ((String) -> Unit)? = null) {
        blockSource = blocks
        traceSink = trace
        CalibrationWiring.addBodyLine(provider)
    }

    /** 回滚位：与没有本单逐字节一致。 */
    fun detach() {
        CalibrationWiring.removeBodyLine(provider)
        blockSource = null
        traceSink = null
        receipts.clear()
    }

    /** 测试复位：与 detach 同效。 */
    fun resetForTest() = detach()

    /** 当前块：块源抛错也当"没有"（不把异常带进主链）。 */
    fun currentBlock(): GenitalShapeBlock? = runCatching { blockSource?.invoke() }.getOrNull()

    /**
     * 738 尾部的一行（或几条结论）。
     *
     * 三档行为，一条一条写清：
     * · 没有块 ⇒ 空表（不注空行、不注"未设定"这种话——738 的尾部只放内容）；
     * · 有块、判据一条不出 ⇒ `block.line()`（867 的唯一机读出口，本层一个字不改）；
     * · 有块、判据出了结论 ⇒ 只出结论行（`GenitalShapeFinding.line()`），不出形状行。
     */
    fun lines(): List<String> {
        val block = currentBlock() ?: return emptyList()
        val findings = GenitalShapeJudge.check(block)
        if (findings.isNotEmpty()) {
            val out = findings.map { it.line() }
            out.forEach { trace("写前 拦下 " + it) }
            return out
        }
        val line = block.line()
        trace("写前 " + line)
        return listOf(line)
    }

    /** 内存回执（最近的一条都不丢，只截尾 [TRACE_KEEP] 条）。 */
    fun receiptLines(): List<String> = receipts.toList()

    private fun trace(body: String) {
        val line = "$TRACE_TAG $body"
        receipts.addLast(line)
        while (receipts.size > TRACE_KEEP) receipts.pollFirst()
        runCatching { traceSink?.invoke(line) }
    }
}
