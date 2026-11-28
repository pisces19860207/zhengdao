// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百五十六批 · 判据专用开关。生产默认恒为正确值；只有变异测试临时翻转，跑完立即复位。
// 源码门禁钉死默认值与「生产路径零 ablate 调用」——不许把开关常关来骗绿。
package com.example.zhengdao.baopu.state.physics

internal object PhysicsRuleSwitch {

    @Volatile
    var enforceCoverage: Boolean = true
        private set

    @Volatile
    var enforceFormOnly: Boolean = true
        private set

    @Volatile
    var enforceNoMeasure: Boolean = true
        private set

    @Volatile
    var enforcePrecondition: Boolean = true
        private set

    /** 只给 V1–V3 与前置判据变异用；判完必须 reset。 */
    fun ablate(id: String) {
        when (id) {
            "V1" -> enforceCoverage = false
            "V2" -> enforceFormOnly = false
            "V3" -> enforceNoMeasure = false
            "V4" -> enforcePrecondition = false
            else -> throw IllegalArgumentException("未知变异：$id")
        }
    }

    fun reset() {
        enforceCoverage = true
        enforceFormOnly = true
        enforceNoMeasure = true
        enforcePrecondition = true
    }

    fun snapshot(): String = listOf(
        "V1=" + enforceCoverage,
        "V2=" + enforceFormOnly,
        "V3=" + enforceNoMeasure,
        "V4=" + enforcePrecondition,
    ).joinToString(",")
}
