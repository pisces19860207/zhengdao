// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十一批 · 变异开关（只在测试里翻；生产默认恒为安全值）。
//
// 为什么要有：V1–V5 五条变异必须真把生产函数推坏，才能证明夹具不是恒真。
// 开关翻的是**生产决策函数读的那一个布尔**，不是测试里的假分支——
// 比如 V1 打开后 [RightChancellorBridge] 真的会写出「否决」，W2 判据真的会咬住。
//
// 纪律（源码门禁钉死）：
//   · 五个默认值一个字都不许改（快照串比对）；
//   · `ablate(` 只许出现在测试里，生产文件零调用；
//   · [reset] 必须回到默认快照。
package com.example.zhengdao.baopu.state.profile

internal object ProfileRuleSwitch {

    /** V1：允许右相因价值观否决（安全值 false＝只提示）。 */
    var allowValueVeto: Boolean = false
        private set

    /** V2：允许调解器只给一个选项（安全值 false＝读后仍须 ≥2）。 */
    var allowSingleOption: Boolean = false
        private set

    /** V3：允许左相读画像（安全值 false＝左相输入形状里没有画像字段）。 */
    var leftReadsValues: Boolean = false
        private set

    /** V4：去掉画像 TTL（安全值 false＝40 天旧画像必须标 stale）。 */
    var dropTtl: Boolean = false
        private set

    /** V5：允许黑箱综合评分（安全值 false＝why 只许指到显式权重项）。 */
    var blackboxScore: Boolean = false
        private set

    fun ablate(id: String) {
        when (id) {
            "V1" -> allowValueVeto = true
            "V2" -> allowSingleOption = true
            "V3" -> leftReadsValues = true
            "V4" -> dropTtl = true
            "V5" -> blackboxScore = true
            else -> throw IllegalArgumentException("未知变异：$id")
        }
    }

    fun reset() {
        allowValueVeto = false
        allowSingleOption = false
        leftReadsValues = false
        dropTtl = false
        blackboxScore = false
    }

    /** 默认快照（门禁逐字比对，防「把开关默认改成坏值」）。 */
    fun snapshot(): String = "V1=$allowValueVeto,V2=$allowSingleOption,V3=$leftReadsValues," +
        "V4=$dropTtl,V5=$blackboxScore"
}
