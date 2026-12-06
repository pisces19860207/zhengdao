// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百零五批 · 部位侧入口。三道文字闸已迁 state/wording/WordingGate（1144 打回选项①）：
// 它们是**全项目输出层**的用词尺子（14 个包 141 处调用），不该住在部位包下——
// 那会让 acoustic / erect / impact / environment 等包为了三个字符串判断去 import 部位包。
//
// 本文件保留同名转发，是为了不动那 141 处调用点：判据一条不改、行为一字不改，
// 只是真源换了个更中立的地址。新代码请直接用 WordingGate。
//
// 分工（887）：本闸只管**用词**（长度／色号／判定词），不管「区／组／子区」怎么用。
// 三层归口（判定读 zoneId、呈现读 group、施力／敏感读子区 code）见 `docs/区域总表-下体.md`；
// 别把 13 区表或子区表搬进本文件——第二份清单就是第二套真相。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.wording.WordingGate

/** 部位侧的三道闸入口（转发 [WordingGate]）＋本包专属的倍数闸。 */
object BodyPartGuard {

    const val MEASURE_REJECT: String = WordingGate.MEASURE_REJECT
    const val COLOR_REJECT: String = WordingGate.COLOR_REJECT
    const val DIAGNOSIS_REJECT: String = WordingGate.DIAGNOSIS_REJECT

    /** 判据③：命中第一个长度／面积／百分比词条；无命中返回 null。 */
    fun measureHit(text: String): String? = WordingGate.measureHit(text)

    fun rejectMeasures(text: String) = WordingGate.rejectMeasures(text)

    /** 判据④：文本里有没有色号（井号后跟至少三位十六进制）。 */
    fun hasColorHex(text: String): Boolean = WordingGate.hasColorHex(text)

    fun rejectAbsoluteColor(text: String) = WordingGate.rejectAbsoluteColor(text)

    /** 边界③：命中的诊断词，逐个点名。 */
    fun diagnosisHits(text: String): List<String> = WordingGate.diagnosisHits(text)

    fun rejectDiagnosis(text: String) = WordingGate.rejectDiagnosis(text)

    /** 判据⑤的机器落点：倍数档的封口，低于两倍即抛（乳头不得大于乳晕一半）。 */
    fun requireFactorAtLeastTwo(factor: Int) {
        require(factor >= AreolaRatio.MIN_FACTOR) {
            "乳晕至少是乳头的两倍：倍数 $factor 会让乳头超过乳晕一半"
        }
    }
}
