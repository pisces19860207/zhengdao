// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十一批 · 档位闭集：活动频率五档、派生方向档、敏感度双方向、子区族、判据三档。
// 只给档不给次数：全文件无 Double/Float、无次数数值、无长度百分比。
package com.example.zhengdao.baopu.state.activity

/**
 * 活动频率五档（level 0..4 连续）。给档不给次数；时间窗默认"近数月"。
 * 与 907 分离：本档不推出 libido（欲望另有 826/907 的档，互不推断）。
 */
internal enum class ActivityFreq(val level: Int, val label: String) {
    ALMOST_ZERO(0, "几乎为零"),
    RARE(1, "很少"),
    OCCASIONAL(2, "偶尔"),
    REGULAR(3, "规律"),
    FREQUENT(4, "频繁"),
    ;

    companion object {
        const val COUNT = 5
        const val LAST = 4

        init {
            require(entries.size == COUNT) { "activityFreq 必须恰好五档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "activityFreq 档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): ActivityFreq =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("activityFreq 档序越界：$level（只收 0..$LAST）")
    }
}

/**
 * 派生方向档（0..3）：只描述"随频率走高时倾向哪一侧"的方向，不给次数、不给强弱评价。
 * [FLAT]＝无明显方向（不默认联动）；[HIGHER]＝倾向更高一侧；[LOWER]＝倾向更低一侧；
 * [BIDIRECTIONAL]＝两个方向都真实，须给个体差异依据。
 */
internal enum class DirectionTier(val level: Int, val label: String) {
    FLAT(0, "无明显方向"),
    LOWER(1, "偏低一侧"),
    HIGHER(2, "偏高一侧"),
    BIDIRECTIONAL(3, "两方向均可能"),
    ;
}

/** 敏感度两个方向（判据⑤：两个都在册，不许二选一当通则）。 */
internal enum class SensitivitySide(val label: String, val token: String) {
    DESENSITIZED("部分人脱敏", "脱敏"),
    MORE_SENSITIVE("部分人更敏感", "更敏感"),
    ;
}

/** 子区族：龟头系（黏膜为主）／阴茎体系（皮肤与海绵体为主）／阴囊（邻区弱相关）。 */
internal enum class SubzoneFamily(val label: String) {
    GLANS_SYSTEM("龟头系（黏膜为主）"),
    SHAFT_SYSTEM("阴茎体系（皮肤与海绵体为主）"),
    SCROTUM_WEAK("阴囊（弱相关）"),
    ;
}

/**
 * 欲望信号（仅用于 907 分离判据的输入见证，不是本单档位）：
 * 外部叙述里另有说明的欲望档——本包只把它当输入，**从不由 activityFreq 推出它**。
 */
internal enum class LibidoSignal(val label: String) {
    HIGH("高"),
    LOW("低"),
    UNKNOWN("未说明"),
    ;
}

/** 判据结论三档（本包自定义，不改 727/impact）。 */
internal enum class FindingLevel(val label: String) {
    PASS("通过"), NOTE("提示"), RED("红"),
}

internal data class Finding(val level: FindingLevel, val code: String, val why: String) {
    fun line(): String = "${level.label}|$code|$why"
}
