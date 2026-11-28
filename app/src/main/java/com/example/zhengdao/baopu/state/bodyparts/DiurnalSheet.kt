// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十五批 · 唯一机读出口：一条当日浮动快照，一行读完。
// 出口只有 [DiurnalSheet.line]：构造时就过四道闸，写坏的话根本造不出来。
package com.example.zhengdao.baopu.state.bodyparts

/**
 * 一条当日快照。三档齐、三部位齐；[note] 是可选记述，过 noteHit 才留。
 * 这里没有任何时刻数值、没有任何单位——时点只有晨/晚两个枚举。
 */
data class DiurnalSheet(
    val moment: DayMoment,
    val stature: StatureShift,
    val weight: WeightShift,
    val swelling: Map<SwellingSite, SwellingTier>,
    val note: String? = null,
) {
    init {
        require(swelling.size == SwellingSite.COUNT && SwellingSite.entries.all { it in swelling }) {
            DiurnalReading.SWELLING_COMPLETE_REJECT
        }
        note?.let { require(DiurnalGuard.noteHit(it) == null) { DIURNAL_NOTE_REJECT } }
    }

    /** 唯一出口：时点／三档／三处浮肿，末尾附来源日期。全行过闸。 */
    fun line(): String {
        val text = "时点=" + moment.label +
            "；身高档=" + stature.label +
            "；体重档=" + weight.label +
            "；浮肿=" + SwellingSite.entries.joinToString("／") { site ->
                site.label + DiurnalGuard.tierLine(site, swelling.getValue(site))
            } +
            (note?.let { "；记=" + it } ?: "")
        DiurnalGuard.rejectAll(text)
        return text + "（" + DIURNAL_SOURCE + " " + DIURNAL_AS_OF + "）"
    }

    companion object {
        const val DIURNAL_NOTE_REJECT: String = "记述里不许有单位、脏器推断、超限部位或回写长期档"

        /** 从一条记录转快照：不重算，只换壳。 */
        fun of(reading: DiurnalReading, note: String? = null): DiurnalSheet = DiurnalSheet(
            moment = reading.moment,
            stature = reading.stature,
            weight = reading.weight,
            swelling = reading.swelling,
            note = note,
        )
    }
}
