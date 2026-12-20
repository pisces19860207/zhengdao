// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百七十六批 · 智能闭环段C · 放水提醒：连续 N 次全批（默认 5）必须给出「你在放水」提示；
// 中间只要有一次人驳即清零；N 本身是可被提案调整的阈值参数（人批后生效）。
package com.example.zhengdao.baopu.loop.evo

internal object LeniencyReminder {

    const val DEFAULT_LIMIT = 5

    fun message(limit: Int): String = "你在放水：连续 $limit 次全批，请停一停复核反例与影响面"

    /** 入参按时间顺序的审批结果（true=人批）；尾部连续 limit 个 true 才提示。 */
    fun of(approvalFlags: List<Boolean>, limit: Int = DEFAULT_LIMIT): String? {
        if (limit <= 0) return null
        val tail = approvalFlags.takeLast(limit)
        return if (tail.size == limit && tail.all { it }) message(limit) else null
    }
}