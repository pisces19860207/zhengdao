// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百九十九批 · 成年人肢体冲突受伤谱主口：先部位、再显伤/隐伤、最后后果。
//
// 判定顺序（写在结果 order 里，不许跳步）：
//   ① 部位（strikeZone）→ ② 显伤（visibleSign）→ ③ 隐伤档（hiddenSign：无/可能有/明确有）
//   → ④ 后果（costTier 后续麻烦：复诊次数/住院，不写金额）
//   → ⑤ 危险方向（lethalDirection：朝这个方向去了/必须送医）
//   → ⑥ 事后三态（aftermath：当场失能/事后才发作（隐伤）/看着没事但疼很多天）。
//
// 边界：有意图冲突语境（可到 3 档，但不写致命操作）；不写怎么打、不写怎么让伤查不出/规避鉴定；
// 不做医学诊断/分级；不做器械/武器；不做防身教学；不改 727/748/898。
package com.example.zhengdao.baopu.state.impact

internal object ConflictInjury {

    /** 唯一判定口：部位 × 冲突强度档 → 受伤谱一条（六件齐，按固定顺序）。 */
    fun evaluate(input: ConflictInput): ConflictResult =
        ConflictInjuryTable.resultOf(input.strikeZone, input.intensity)

    /** 全谱：8 类代表部位 × 3 档冲突强度（每条都过同一查表口，顺序确定）。 */
    fun spectrum(): List<ConflictResult> = StrikeZone.entries.flatMap { zone ->
        ConflictIntensity.entries.map { intensity -> evaluate(ConflictInput(zone, intensity)) }
    }

    /** 全谱可读文本（一行一条＋覆盖情况提示）。 */
    fun spectrumSheet(): String = ConflictInjurySheet.renderSpectrum(spectrum())
}