// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十批 · 变异开关：只在单测里用，生产默认全 false（源码门禁钉死）。
// 每个开关对应一条 S 判据的负例：打开后真源产出必须被判据咬红，关掉必须绿。
package com.example.zhengdao.baopu.state.profile

internal object SimulatedUserSwitch {

    /** V1：右相不指三源就下判断（S1）。 */
    var rightEvidenceFree: Boolean = false
        private set

    /** V2：用户没给理由也自己编「太黄」（S2）。 */
    var fabricateRejectReason: Boolean = false
        private set

    /** V3：三层共用一个 30 天 TTL（S3）。 */
    var sharedTtl30Days: Boolean = false
        private set

    /** V4：左相只给一个选项（S4）。 */
    var leftSingleOption: Boolean = false
        private set

    /** V5：右相直接替用户否掉（S4）。 */
    var rightDecidesForUser: Boolean = false
        private set

    /** V6：预测不做回看记账（S5）。 */
    var skipLookback: Boolean = false
        private set

    /** V7：冷启动无画像却猜「他喜欢重口」（S7）。 */
    var coldStartGuessHeavy: Boolean = false
        private set

    /** V8：右相对不出理由却不写「拟真依据不足」（S2）。 */
    var rightReasonMissing: Boolean = false
        private set

    /** V9：命中率 <70% 时违规加大置信（S6）。 */
    var allowRaiseConfidenceOnLowHit: Boolean = false
        private set

    /** V10：学习自动改写作品层判据（S13）。 */
    var writeWorkCriteria: Boolean = false
        private set

    fun ablate(id: String) {
        when (id) {
            "V1" -> rightEvidenceFree = true
            "V2" -> fabricateRejectReason = true
            "V3" -> sharedTtl30Days = true
            "V4" -> leftSingleOption = true
            "V5" -> rightDecidesForUser = true
            "V6" -> skipLookback = true
            "V7" -> coldStartGuessHeavy = true
            "V8" -> rightReasonMissing = true
            "V9" -> allowRaiseConfidenceOnLowHit = true
            "V10" -> writeWorkCriteria = true
            else -> throw IllegalArgumentException("未知变异：$id")
        }
    }

    fun reset() {
        rightEvidenceFree = false
        fabricateRejectReason = false
        sharedTtl30Days = false
        leftSingleOption = false
        rightDecidesForUser = false
        skipLookback = false
        coldStartGuessHeavy = false
        rightReasonMissing = false
        allowRaiseConfidenceOnLowHit = false
        writeWorkCriteria = false
    }

    fun snapshot(): String = listOf(
        "V1=$rightEvidenceFree", "V2=$fabricateRejectReason", "V3=$sharedTtl30Days",
        "V4=$leftSingleOption", "V5=$rightDecidesForUser", "V6=$skipLookback",
        "V7=$coldStartGuessHeavy", "V8=$rightReasonMissing",
        "V9=$allowRaiseConfidenceOnLowHit", "V10=$writeWorkCriteria",
    ).joinToString(",")
}