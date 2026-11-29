// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十五批 · 比例块装配：块源与回执只挂缝；生成前由 738 尾部取，生成后由 597 工具取。
//
// 房型照 870 [TorsoRuntime]：install 挂缝、detach 即回滚、resetForTest 与 detach 同效。
// 两处消费同一个 [currentBlock]——「生成前注入的那一块」与「生成后拿来比的那一块」必须是
// 同一块，否则等于拿 A 的档去查 B 的图。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.calibration.CalibrationWiring
import java.util.concurrent.ConcurrentLinkedDeque

internal object ProportionRuntime {

    const val TRACE_TAG = "[proportion]"
    private const val TRACE_KEEP = 64

    /** 块源缝：null／未装配 ⇒ 空表（与没有本单逐字节一致）。 */
    @Volatile
    var blockSource: (() -> ProportionBlock?)? = null

    /** 回执出口：装配方可接到日志；null ⇒ 只留内存回执。 */
    @Volatile
    var traceSink: ((String) -> Unit)? = null

    private val receipts = ConcurrentLinkedDeque<String>()

    /**
     * 一次装配：把 995 的缝挂进 738 尾部（纯追加，不动 722 三行与 L1/L2 预算）。
     * [blocks] 缺省＝未绑块源 ⇒ 738 那条 provider 返回空表 ⇒ 主链输出与"没有本单"逐字节一致。
     */
    fun install(blocks: (() -> ProportionBlock?)? = null, trace: ((String) -> Unit)? = null) {
        blockSource = blocks
        traceSink = trace
        CalibrationWiring.ratioProvider = { oneLine() }
    }

    /** 回滚位：与没有本单逐字节一致（判据②的另一半）。 */
    fun detach() {
        CalibrationWiring.ratioProvider = null
        blockSource = null
        traceSink = null
        receipts.clear()
    }

    /** 测试复位：与 detach 同效。 */
    fun resetForTest() = detach()

    /** 当前块：块源抛错也当"没有"（不把异常带进主链）。 */
    fun currentBlock(): ProportionBlock? = runCatching { blockSource?.invoke() }.getOrNull()

    /** 生成前的一行（738 要的形状：0 或 1 条）。块为空 ⇒ 空表，不注空行。 */
    fun oneLine(): List<String> {
        val block = currentBlock() ?: return emptyList()
        val line = block.line()
        trace("写前 " + line)
        return listOf(line)
    }

    /** 内存回执（最近的在前一条都不丢，只截尾 [TRACE_KEEP] 条）。 */
    fun receiptLines(): List<String> = receipts.toList()

    private fun trace(body: String) {
        val line = "$TRACE_TAG $body"
        receipts.addLast(line)
        while (receipts.size > TRACE_KEEP) receipts.pollFirst()
        runCatching { traceSink?.invoke(line) }
    }
}
