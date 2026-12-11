// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 唯一机读出口：体毛一行、时令一行、刺激部位一行。
// 对外只给档（912），一行里没有阿拉伯数字、没有度数、没有日期与判词。
// 缺席逐字写 absent(未声明)／absent(表外)，出口不替调用方补档、不排序、不纠正——
// 自己掰正就看不到错了（错由 HairChecks 咬）。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.injection.InjectionLine
import com.example.zhengdao.baopu.injection.InjectionLineIds
import com.example.zhengdao.baopu.injection.InjectionLines

internal object HairSheet {

    const val LINE_HEAD: String = "[体毛]"
    const val SEASON_HEAD: String = "[时令]"
    const val TRIGGER_HEAD: String = "[刺激部位]"
    const val TAIL: String = "（○本项目约定；非测量）"

    /** 体毛一行：分布／边界两轴**分列**，位点逐处写出，不合并成「形态」。 */
    fun line(claim: HairClaim): String {
        val content = listOf(
            claim.declLabels(),
            "位点=" + claim.siteLabels(),
        ).joinToString("｜") + TAIL
        val text = InjectionLines.render(
            listOf(
                InjectionLine(
                    id = InjectionLineIds.HAIR,
                    title = LINE_HEAD,
                    content = content,
                    source = "1010",
                ),
            ),
        ).single()
        HairGuard.rejectDigits(text)
        return text
    }

    /** 时令一行：四季×昼夜×四项，逐格只给 ±1 档，不写度数。 */
    fun seasonLine(claim: HairClaim): String {
        val text = SEASON_HEAD + " " + claim.seasonTime.word { it.line() } + TAIL
        HairGuard.rejectDigits(text)
        return text
    }

    /** 刺激部位一行：刺激强弱序原样给出，不按 sens 排序改写。 */
    fun triggerLine(claim: HairClaim): String {
        val text = TRIGGER_HEAD + " " + claim.trigger.word { it.labels() } + TAIL
        HairGuard.rejectDigits(text)
        return text
    }
}
