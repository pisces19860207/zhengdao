// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十九批 · 冲突受伤谱出口：把一条结论/全谱渲染成可读文本（一行版＋全表版）。
// 出口文本只写部位/显伤/隐伤档/后果（后续麻烦）/危险方向/事后三态；
// 不出现金额、不出现医学诊断分级或处置建议、不出现行为指导。
package com.example.zhengdao.baopu.state.impact

internal object ConflictInjurySheet {

    /** 一行出口：部位（冲突强度）｜显伤｜隐伤档｜后果（后续麻烦）｜危险方向｜事后。 */
    fun line(r: ConflictResult): String = buildString {
        append("冲突受伤谱(899)｜")
        append("部位=").append(r.strikeZone.label).append("（").append(r.strikeZone.detail).append("）")
        append("｜冲突强度=").append(r.intensity.tier).append("档（").append(r.intensity.label).append("）")
        append("｜显伤=").append(r.visibleSign.label)
        append("｜隐伤=").append(r.hiddenSign.line())
        append("｜后果=").append(r.costTier.label).append("（").append(r.costTier.trouble).append("）")
        append("｜危险方向=").append(r.lethalDirection.label).append("｜").append(r.lethalNote)
        append("｜事后=").append(r.aftermath.line())
    }

    /** 全表出口：六件逐行＋判定顺序。 */
    fun render(r: ConflictResult): String = buildString {
        appendLine("冲突受伤谱（899 · 有意图冲突｜只写现象与后果）")
        appendLine(
            "部位：${r.strikeZone.label}（${r.strikeZone.detail}）｜" +
                "冲突强度：${r.intensity.tier} 档（${r.intensity.label}）",
        )
        appendLine("显伤：${r.visibleSign.label}")
        appendLine("隐伤档：${r.hiddenSign.line()}")
        appendLine("后果（后续麻烦）：${r.costTier.label}｜${r.costTier.trouble}")
        appendLine("危险方向：${r.lethalDirection.label}｜${r.lethalNote}")
        appendLine("事后：${r.aftermath.line()}")
        appendLine("判定顺序：" + r.order.joinToString(" → "))
    }

    /** 全谱出口：逐条一行版＋全谱提示（表不齐/少写一类只提示）。 */
    fun renderSpectrum(rs: List<ConflictResult>): String = buildString {
        appendLine("冲突受伤谱全谱（899 · 有意图冲突｜8 类代表部位 × 3 档冲突强度）")
        rs.forEach { appendLine(line(it)) }
        ConflictInjuryChecks.spectrumFindings(rs).forEach { f ->
            appendLine("[${f.level.label}] ${f.code}：${f.why}")
        }
    }
}