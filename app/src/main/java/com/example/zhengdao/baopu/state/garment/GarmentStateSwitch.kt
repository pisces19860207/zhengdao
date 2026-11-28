// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十八批 · 四条判据的**判据专用开关**。
// 生产默认恒为正确值；只有变异判据在单个 JVM 里临时翻转，跑完立即复位。
// 源码门禁钉死默认值与「生产路径零 ablate 调用」——不许把开关常关来骗绿。
package com.example.zhengdao.baopu.state.garment

internal object GarmentStateSwitch {

    /** G1：四态互斥。关掉＝允许两态混写。 */
    @Volatile
    var enforceExclusive: Boolean = true
        private set

    /** G3：禁「绝对掏不出」。关掉＝允许写成绝对掏不出。 */
    @Volatile
    var enforceDifficulty: Boolean = true
        private set

    /** G5：禁「必须先脱」。打开＝反向强制「必须先脱」（变异 V3 用）。 */
    @Volatile
    var requireUndressFirst: Boolean = false
        private set

    /** G3：禁「坐着所以不行」。关掉＝允许把坐姿写成绝对障碍。 */
    @Volatile
    var enforcePosture: Boolean = true
        private set

    /** 只给 V1–V4 用；判完必须 reset。 */
    fun ablate(id: String) {
        when (id) {
            "V1" -> enforceExclusive = false
            "V2" -> enforceDifficulty = false
            "V3" -> requireUndressFirst = true
            "V4" -> enforcePosture = false
            else -> throw IllegalArgumentException("未知变异：$id")
        }
    }

    fun reset() {
        enforceExclusive = true
        enforceDifficulty = true
        requireUndressFirst = false
        enforcePosture = true
    }

    fun snapshot(): String = listOf(
        "V1=" + enforceExclusive,
        "V2=" + enforceDifficulty,
        "V3=" + requireUndressFirst,
        "V4=" + enforcePosture,
    ).joinToString(",")
}
