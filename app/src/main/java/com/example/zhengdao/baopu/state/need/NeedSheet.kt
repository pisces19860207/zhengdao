// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十五批 · 对外出口：一条判定（[NeedFinding]）与一行档位（[NeedSnapshot]）。
//
// 两条出口都过闸：805 的 [BodyPartGuard]（长度／面积／百分比／色号／判定词）＋ 本包的
// 零数值闸（[NeedGuard.rejectNumeric]）。档位行里**不含来源与日期**——那两项是出处元数据，
// 若混进档位行，「零数值」就会被批号与日期顶掉，R3 也就没法整行扫了。
package com.example.zhengdao.baopu.state.need

/** 一条判定：三态＋代码＋理由＋出处。理由过文字闸（805 那把尺子）。 */
internal data class NeedFinding(
    val verdict: NeedVerdict,
    val code: String,
    val why: String,
    val source: String = NEED_SOURCE,
    val asOf: String = NEED_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        NeedGuard.rejectShape(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/**
 * 一行三维读数。三个字段都是闭集枚举，构造即合法；对外只有 [line]。
 * 语义读法：饿到哪一档 → 歇多久回到哪一档 → 身上是什么反应。
 */
internal data class NeedSnapshot(
    val hunger: HungerTier,
    val rest: RecoverySpanTier,
    val thermal: ThermalResponse,
    val source: String = NEED_SOURCE,
    val asOf: String = NEED_AS_OF,
) {
    /** 当前饿档的现象（取自唯一真相表）。 */
    fun signs(): List<String> = NeedCatalog.signsOf(hunger)

    /** 当前歇回档的那一行：从哪一档、歇多久、回到哪一档。 */
    fun restStep(): NeedCatalog.RestStep = NeedCatalog.stepOf(rest)

    /** 对外唯一出口：一行三维档名＋现象。过 805 与零数值两道闸。 */
    fun line(): String {
        val step = restStep()
        val thermalPart = if (thermal.danger) {
            thermal.label + "（" + NeedCatalog.DANGER_NOTE + "）"
        } else {
            thermal.label
        }
        val text = LINE_HEAD +
            "饿档=" + hunger.label + "（" + signs().joinToString("、") + "）" +
            "；歇回=" + step.from.label + "→" + step.to.label + " 要" + rest.label +
            "；寒反应=" + thermalPart +
            TAIL
        NeedGuard.rejectShape(text)
        NeedGuard.rejectNumeric(text)
        return text
    }

    companion object {
        const val LINE_HEAD: String = "[饥·歇回·寒]"
        const val TAIL: String = "（○本项目约定）"

        /** 最低档：饱／一刻钟／打寒战。装配层拿不到读数时给的就是它（不补现象、不加结论）。 */
        val CALM: NeedSnapshot = NeedSnapshot(
            hunger = HungerTier.FULL,
            rest = RecoverySpanTier.QUARTER,
            thermal = ThermalResponse.SHIVER,
        )
    }
}
