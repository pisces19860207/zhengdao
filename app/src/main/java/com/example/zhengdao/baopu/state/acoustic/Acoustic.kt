// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 本包对外唯一门面。
//
// 对外只给「档 + 可闻度三态 + 判据结论」，不给声学仿真、不给分贝、不给身体状态推断。
package com.example.zhengdao.baopu.state.acoustic

/** 声学层门面。纯函数，无副作用。与包内类型同为 internal，避免 public 暴露 internal 签名。 */
internal object Acoustic {

    /** 一条读数的可闻度三态（只查表）。 */
    fun audibilityOf(reading: AcousticReading): Audibility = reading.audibility

    /** 一条读数的全部判据结论。 */
    fun check(reading: AcousticReading): List<AcousticFinding> = AcousticChecks.all(reading)

    /** 一条读数的最终判定。 */
    fun verdictOf(reading: AcousticReading): AcousticVerdict = AcousticChecks.worst(check(reading))

    /** 唯一出口：一行可读结论。 */
    fun line(reading: AcousticReading): String = AcousticChecks.sceneLine(reading)

    /** 档位目录快照：五维档名，供 UI/报告引用（表驱动，不手抄）。 */
    fun catalogSnapshot(): String = listOf(
        "声源 " + AcousticCatalog.SOURCES.joinToString("、") { it.label },
        "距离 " + AcousticCatalog.DISTANCES.joinToString("、") { it.label },
        "遮挡 " + AcousticCatalog.OCCLUSIONS.joinToString("、") { it.label },
        "混响 " + AcousticCatalog.REVERBS.joinToString("、") { it.label },
        "掩蔽 " + AcousticCatalog.MASKS.joinToString("、") { it.label },
        "可闻度 " + Audibility.entries.joinToString("、") { it.label },
        "表项 " + AcousticCatalog.size,
    ).joinToString("\n")
}
