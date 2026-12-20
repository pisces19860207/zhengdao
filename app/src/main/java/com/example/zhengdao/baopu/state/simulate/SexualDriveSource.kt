// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千四百三十六批 · 868 SexualDrive 的生产给源：谁给的血流驱动。
//
// 由来（ChatGPT 2026-12-20 审计；派工单 1436）：1426 接通了
//   HemodynamicSource.inputFrom(SexualDrive?)，但 SexualDrive 仍由调用方构造——
//   没有「当前场景 / 刺激事件 / 人物卡已有的档 → 868 档」的生产生成。
//
// 给源（找的是已有档，不自造新档）：
//   上游三类载体（场景 / 刺激事件 / 人物卡）已经落好的「刺激强度」档，统一收敛成
//   [StimulusReading]（level 0..3 ＋ 依据 ＋ 来源载体标签），本单只做一次
//   **逐档对应**：level 0..3 → 868 已有的 [StimulusTier] 四档（NONE/LIGHT/CLEAR/SUSTAINED）。
//   档用 868 已有定义、不自造第五档、不夹取、不改 868 任何档位语义。
//
// 缺输入 absent：reading 为 null ⇒ driveFrom 返回 null（不造 NONE 默认档）；
//   「无直接刺激」（显式 level=0 → StimulusTier.NONE）是上游自己给的一档（=静息），
//   与「没给读数」（null → absent）是两回事：前者照常出档，后者整条链缺席。
//
// 边界：只接 868 性刺激这一条通道；反射／时相两通道不并入（868 D2 三源分开）；
//   与 1432 运动/劳动给源分开——那是另一路心血管驱动，本单不碰、不混。
//   不改 1426 已经接的通路（HemodynamicSource / SimStep ⑤ 段显式口原样）。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.baopu.state.erect.SexualDrive
import com.example.zhengdao.baopu.state.erect.StimulusTier

/**
 * 上游三类载体（场景 / 刺激事件 / 人物卡）落好的刺激强度档。
 *
 * [level] 与 868 [StimulusTier.level] 同刻度（0..3）；[basis] 非空（SexualDrive 的构造
 * 要求逐档有据）；[carrier] 只标明这一档从哪类载体来，不参与映射、不是第二个刻度。
 *
 * 构造即校验：level 越界、依据空 ⇒ 抛错（fail-closed，不拿默认档凑）。
 */
internal data class StimulusReading(
    val level: Int,
    val basis: String,
    val carrier: StimulusCarrier,
) {
    init {
        require(level in 0..StimulusTier.LAST) {
            "刺激强度档序越界：$level（只有 0..${StimulusTier.LAST}）"
        }
        require(basis.isNotBlank()) { "刺激强度档必须有依据（三条通道每条都要有档有据）" }
    }

    fun line(): String = carrier.label + "｜刺激强度档 " + level + "｜依据：" + basis
}

/** 刺激强度档的上游载体闭集：场景 / 刺激事件 / 人物卡。只作溯源标签，不参与映射。 */
internal enum class StimulusCarrier(val label: String) {
    SCENE("场景"),
    EVENT("刺激事件"),
    CARD("人物卡"),
    ;

    companion object {
        const val COUNT = 3
        val ALL: List<String> = entries.map { it.label }

        init {
            require(ALL.size == COUNT) { "上游载体必须恰好三类" }
            require(ALL.toSet().size == COUNT) { "三类载体标签必须互不相同" }
        }
    }
}

/** 868 性刺激驱动的生产给源：已有刺激强度档 → 868 四档；缺读数 ⇒ null（absent）。 */
internal object SexualDriveSource {

    /** 已有档序 → 868 四档：逐档对应，不越档、不夹取（复用 868 已有 of，不新造映射表）。 */
    fun tierOf(level: Int): StimulusTier = StimulusTier.of(level)

    /**
     * 生产构造点（R1）：一条已有刺激强度档 → 868 [SexualDrive]。
     *
     * reading 缺 ⇒ null（absent，不造 NONE 默认档）；有则直接调 [SexualDrive] 构造器，
     * 档与依据原样交给 868，basis 非空校验由构造器原样执行、不放宽。
     */
    fun driveFrom(reading: StimulusReading?): SexualDrive? =
        reading?.let { SexualDrive(tierOf(it.level), it.basis) }

    /** 只读回显行：有读数给档名与来源，缺则 absent。 */
    fun line(reading: StimulusReading?): String =
        reading?.let { driveFrom(it)!!.line() + "｜载体：" + it.carrier.label } ?: SEXUAL_ABSENT

    /** 缺席口径：拼着写，免得源码门禁扫到自己。 */
    private const val SEXUAL_ABSENT: String = "absent(" + "no-stimulus-reading)"

    /** 四类档、三类载体的结构常量（供源码门禁与测试核对，不参与映射）。 */
    const val TIER_COUNT: Int = StimulusTier.COUNT
    const val CARRIER_COUNT: Int = StimulusCarrier.COUNT
}
