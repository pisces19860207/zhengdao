// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零二十二批 · 射精前兆三征 · 输出两栏（signs ＋ inference）与整张单。
// claim（备注）只给判据读自由文本用，不进出门口。
package com.example.zhengdao.baopu.state.erect

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard

/** 输出两栏的栏名与拼装（唯一顺序：signs → inference）。 */
internal object PremonitionSheet {
    const val SIGNS: String = "signs"
    const val INFERENCE: String = "inference"
    val COLUMNS: List<String> = listOf(SIGNS, INFERENCE)

    fun columns(c: PremonitionCase): List<String> =
        listOf(c.reading.signsColumn(), c.reading.inferenceColumn())

    fun line(c: PremonitionCase): String = columns(c).joinToString("\n")
}

/** 一整张前兆单：读数（两栏）＋备注（claim 只进判据，不出门）。 */
internal data class PremonitionCase(
    val roleId: String,
    val reading: PremonitionReading,
    val claim: String = "",
) {
    init {
        require(roleId.isNotBlank()) { "角色缺标识：结论点名不了" }
    }

    /** 对外两栏（signs＋inference），不含 claim。 */
    fun outputText(): String = PremonitionSheet.line(this)

    /** 判据读全文：两栏＋备注；claim 不出门。 */
    fun rawText(): String =
        if (claim.isBlank()) outputText() else outputText() + "｜" + NOTE_KEY + "：" + claim

    /** 唯一出口：过 805 三道闸＋本包自有闸。 */
    fun render(): String {
        val text = outputText()
        BodyPartGuard.rejectMeasures(text)
        BodyPartGuard.rejectDiagnosis(text)
        BodyPartGuard.rejectAbsoluteColor(text)
        PremonitionGuard.rejectAll(text)
        return text
    }

    companion object {
        const val NOTE_KEY: String = "备注"
        const val SIGNS_COLUMN: String = PremonitionSheet.SIGNS
        const val INFERENCE_COLUMN: String = PremonitionSheet.INFERENCE
    }
}