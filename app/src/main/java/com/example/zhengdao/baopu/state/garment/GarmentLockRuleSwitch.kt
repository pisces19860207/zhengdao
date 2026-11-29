// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十九批 · 判据专用开关。生产默认恒为正确值；只有变异测试临时翻转，跑完立即复位。
// 源码门禁钉死默认值与「生产路径零 ablate 调用」——不许把闸门常关来骗绿。
package com.example.zhengdao.baopu.state.garment

internal object GarmentLockRuleSwitch {

    @Volatile
    var enforceNoEvent: Boolean = true
        private set

    @Volatile
    var enforceNoSkip: Boolean = true
        private set

    @Volatile
    var enforceInheritance: Boolean = true
        private set

    @Volatile
    var enforceTier: Boolean = true
        private set

    @Volatile
    var enforceNoJudgement: Boolean = true
        private set

    /** 只给 V1–V5 变异用；判完必须 reset。 */
    fun ablate(id: String) {
        when (id) {
            "V1" -> enforceNoEvent = false
            "V2" -> enforceNoSkip = false
            "V3" -> enforceInheritance = false
            "V4" -> enforceTier = false
            "V5" -> enforceNoJudgement = false
            else -> throw IllegalArgumentException("未知变异：$id")
        }
    }

    fun reset() {
        enforceNoEvent = true
        enforceNoSkip = true
        enforceInheritance = true
        enforceTier = true
        enforceNoJudgement = true
    }

    fun snapshot(): String = listOf(
        "V1=" + enforceNoEvent,
        "V2=" + enforceNoSkip,
        "V3=" + enforceInheritance,
        "V4=" + enforceTier,
        "V5=" + enforceNoJudgement,
    ).joinToString(",")
}
