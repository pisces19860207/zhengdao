// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 承 1022 射精前兆三征：三征各自独立三值（存在／未见／未知）。
// 三条写死：
//   · 未知不等于没有（不得把未知当未见）；
//   · 三征全无合法（软着射、梦遗、反射性可三征全无）；
//   · 有征象只表示临近，不推出「确定射精」结论（本包只回三态的不定）。
package com.example.zhengdao.baopu.state.ejaculation

/** 单征三值：存在／未见／未知。未知＝没描述，不许当「没有」。 */
internal enum class SignState(val label: String) {
    PRESENT("存在"),
    ABSENT("未见"),
    UNKNOWN("未知"),
}

/** 三征各自独立：呼吸乱／肌肉绷／渗液。默认全未知（缺省方向反）。 */
internal data class TriadSigns(
    val breath: SignState = SignState.UNKNOWN,
    val tension: SignState = SignState.UNKNOWN,
    val seep: SignState = SignState.UNKNOWN,
) {
    fun allAbsent(): Boolean =
        breath == SignState.ABSENT && tension == SignState.ABSENT && seep == SignState.ABSENT

    fun anyUnknown(): Boolean =
        breath == SignState.UNKNOWN || tension == SignState.UNKNOWN || seep == SignState.UNKNOWN

    fun anyPresent(): Boolean =
        breath == SignState.PRESENT || tension == SignState.PRESENT || seep == SignState.PRESENT
}

/** 三征推出的结论只允许三态里的「不定」，且永不带确定射精主张。 */
internal data class TriadInference(val signs: TriadSigns, val state: ThreeState, val note: String) {
    /** 永不成立：征象不能推出确定结论（源码与夹具双钉）。 */
    val imminentClaim: Boolean get() = false
}

/** 三征推断口：只给征象读数与人话边界，不给概率、不给确定结论。 */
internal object EjaculationTriad {

    const val NOTE_PRESENT: String = "征象存在：只表示临近，不构成确定结论（承 1022）"
    const val NOTE_ABSENT: String = "三征未见不等于不会射精：软着射/梦遗可三征全无（承 1022）"
    const val NOTE_UNKNOWN: String = "条件不足：未知不当未见（承 1022）"

    fun infer(signs: TriadSigns): TriadInference {
        val note = when {
            signs.anyPresent() -> NOTE_PRESENT
            signs.anyUnknown() -> NOTE_UNKNOWN
            else -> NOTE_ABSENT
        }
        return TriadInference(signs, ThreeState.UNCERTAIN, note)
    }
}