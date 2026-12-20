// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十四批 · 判据纯函数：只回答「这一份重量/质量/体积叙述齐不齐、越不越界」。
// findings 返回 [通过 / 提示 / 红] 三档，复用 727 的 FindingLevel/Finding（同模块，不改 727）。
// 红＝判据破；通过＝守住。不进闸、不落库、不给数值、不做医学判断。
//
// 判据②的"互不推导"不在本文件里做成恒真句子：它由两层可证伪的机器判据承担——
//   行为层：组合夹具（小体积×沉 / 大体积×轻 / 同质量立位高坠与卧位无坠）＋本文件的两条证据判定函数；
//   源码层：WeightMassSourceAssertTest 剥注释扫生产源码不出现推导函数/赋值边；
//   变异层：注入 massTier=f(volumeTier) 或 pendulousLoad=f(massTier) 必须让行为测试变红。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.impact.Finding
import com.example.zhengdao.baopu.state.impact.FindingLevel

/** 一条判据结论的来源标签（924 与 866/815 分工的机器落点）。 */
internal const val WEIGHT_MASS_SOURCE: String = "924"
internal const val SOURCE_866: String = "866"
internal const val SOURCE_815: String = "815"

internal object WeightMassChecks {

    /** 推导叙述靶（把三件说成函数关系的措辞）：拼接写，源码里不成词。 */
    private val derivationRed: List<String> = listOf(
        "由" + "体积" + "推" + "质量",
        "质" + "量" + "等" + "于" + "体" + "积",
        "坠" + "感" + "由" + "质" + "量" + "决" + "定",
    )

    /**
     * 判据①：体积/质量/坠感三档＋密度档四件必须同时显式给出。
     * 缺哪件逐条落字（1=体积 2=质量 3=坠感 4=密度），全齐返回空表。
     */
    fun missing(input: WeightMassInput): List<Int> = listOfNotNull(
        if (input.volumeTier == null) 1 else null,
        if (input.massTier == null) 2 else null,
        if (input.pendulousLoad == null) 3 else null,
        if (input.densityTier == null) 4 else null,
    )

    fun complete(input: WeightMassInput): Boolean = missing(input).isEmpty()

    /** 四件的可写标签（1–4，与 [missing] 的序号一一对应）。 */
    internal val PIECE_LABELS: List<String> = listOf("体积档", "质量档", "重量感档", "密度档")

    /** 组合回显：只逐字回显显式输入，不计算任何档。缺的字段不写。 */
    fun combination(input: WeightMassInput): String = buildList {
        input.volumeTier?.let { add("体积=" + it.label) }
        input.massTier?.let { add("质量=" + it.label) }
        input.pendulousLoad?.let { add("坠感=" + it.label) }
        input.densityTier?.let { add("密度=" + it.label) }
        add("体位=" + input.posture.label)
        add("支撑=" + input.support.label)
    }.joinToString("｜")

    /**
     * 判据②证据判定：同体积、不同质量 ⇒ 构成"质量不随体积推导"的反例。
     * 证伪逻辑：若质量是体积的确定函数 M=f(V)，则 V1=V2 必 M1=M2；因此"同体积异质量"
     * 才能证伪该命题。"体积不同且质量不同"只是 f 在不同输入处取不同值，不能证伪。
     * 四件缺任一（null）⇒ false：证据不完整，不构成反例。
     */
    fun massNotFromVolume(a: WeightMassInput, b: WeightMassInput): Boolean =
        a.volumeTier != null && b.volumeTier != null &&
            a.massTier != null && b.massTier != null &&
            a.densityTier != null && b.densityTier != null &&
            a.volumeTier == b.volumeTier && a.massTier != b.massTier

    /**
     * 判据②证据判定：同质量、不同体位、坠感不同 ⇒ 构成"坠感不随质量推导"的反例。
     * 体位相同不算证据（那只是在重复同一语境，不能证伪硬映射）。
     */
    fun loadNotFromMass(a: WeightMassInput, b: WeightMassInput): Boolean =
        a.massTier != null && b.massTier != null && a.massTier == b.massTier &&
            a.posture != b.posture &&
            a.pendulousLoad != null && b.pendulousLoad != null &&
            a.pendulousLoad != b.pendulousLoad

    /** 叙述里把三件说成函数关系 ⇒ 红。 */
    fun derivationLeak(text: String): List<String> = derivationRed.filter { text.contains(it) }

    /** 判据⑤：866 的厚度/凸凹、815 的三轴成为本单档名 ⇒ 红。 */
    fun divisionLeak(text: String): List<String> = WM_DIVISION_RED.filter { text.contains(it) }

    /** 判据⑥：医学判断词 ⇒ 红。 */
    fun medicalLeak(text: String): List<String> = WM_MEDICAL_RED.filter { text.contains(it) }

    /** 规范⑤：克/毫升/牛顿/单位换算 ⇒ 红。 */
    fun measureLeak(text: String): List<String> = WM_MEASURE_RED.filter { text.contains(it) }

    /** 充血口径：本单自算"充血后重多少" ⇒ 红。 */
    fun congestionLeak(text: String): List<String> = WM_CONGESTION_RED.filter { text.contains(it) }

    /** 一次性跑全部判据，确定性序：①→②→⑤→⑥医学→⑥计量→充血。 */
    fun findings(input: WeightMassInput, narrative: String = ""): List<Finding> {
        val out = mutableListOf<Finding>()
        val missing = missing(input)
        out += finding(
            "①三档与密度齐",
            missing.isEmpty(),
            "缺：" + (if (missing.isEmpty()) "无" else missing.joinToString("、") { PIECE_LABELS[it - 1] }),
        )
        val deriv = derivationLeak(narrative)
        out += finding("②三件互不推导", deriv.isEmpty(), "推导叙述命中：" + (deriv.joinToString("、").ifEmpty { "无" }))
        val division = divisionLeak(narrative)
        out += finding("⑤与866/815分工", division.isEmpty(), "邻单越界词命中：" + (division.joinToString("、").ifEmpty { "无" }))
        val medical = medicalLeak(narrative)
        out += finding("⑥不做医学判断", medical.isEmpty(), "医学词命中：" + (medical.joinToString("、").ifEmpty { "无" }))
        val measure = measureLeak(narrative)
        out += finding("⑥禁数值单位", measure.isEmpty(), "计量词命中：" + (measure.joinToString("、").ifEmpty { "无" }))
        val congestion = congestionLeak(narrative)
        out += finding("④充血只经810/730", congestion.isEmpty(), "自算充血后质量命中：" + (congestion.joinToString("、").ifEmpty { "无" }))
        return out
    }

    private fun finding(code: String, ok: Boolean, why: String): Finding = Finding(
        level = if (ok) FindingLevel.PASS else FindingLevel.RED,
        code = code,
        why = why,
    )

    /** 最坏档：任一红即红；否则通过（本单不产提示档）。 */
    fun worst(fs: List<Finding>): FindingLevel =
        if (fs.any { it.level == FindingLevel.RED }) FindingLevel.RED else FindingLevel.PASS
}
