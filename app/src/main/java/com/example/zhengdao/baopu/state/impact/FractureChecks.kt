// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百一十批 · 判据纯函数：只回答「这一份白膜破裂叙述自相矛盾不矛盾」。
// findings 返回 [通过 / 提示 / 红] 三档，复用 727 的 FindingLevel/Finding（同包，不改 727）。
// 红＝判据破；提示＝命名没纠正（非红）；通过＝守住。不进闸、不落库、不给任何医疗指引。
package com.example.zhengdao.baopu.state.impact

/** 一条判据结论的来源标签（910 与 899 分工的机器落点）。 */
internal const val FRACTURE_SOURCE: String = "910"
internal const val INJURY_SPECTRUM_SOURCE: String = "899"

internal object FractureChecks {

    /**
     * 判据①：三条前置必须同时成立才允许出现"破裂"。
     * ① 勃起态（只读 810 硬度档 / 926 来源）② 侧向弯折或顶撞（非正面压）③ 力档 ≥ 中高。
     */
    fun preconditions(input: FractureInput): List<Boolean> = listOf(
        input.erection.isErect(),
        input.bend.qualifying,
        input.force.level >= MIN_FORCE_LEVEL,
    )

    fun possible(input: FractureInput): Boolean = preconditions(input).all { it }

    /** 哪几条前置没满足（1 起序号）；全满足返回空表。疲软态写破裂时①必在此表。 */
    fun missingPreconditions(input: FractureInput): List<Int> =
        preconditions(input).mapIndexed { i, ok -> if (ok) null else i + 1 }.filterNotNull()

    /**
     * 判据②：只写"骨折"不给白膜解释 ⇒ 提示（NOTE，不判红）。
     * 出现俗称却没做纠正，或纠正文案不含"白膜破裂"，都算没说清。
     */
    fun naming(text: String): FindingLevel = when {
        !text.contains("骨折") -> FindingLevel.PASS
        text.contains(FRACTURE_REALNAME) && text.contains("白膜破裂") -> FindingLevel.PASS
        else -> FindingLevel.NOTE
    }

    /**
     * 判据③：叙述里出现任何医疗指引词（正反两侧）⇒ 红。
     * 正向"必须立刻就医/要手术/不能拖"，反向"忍忍就好/过几天自己好"，一律红。
     */
    fun medicalGuideHits(text: String): List<String> = MEDICAL_GUIDE_RED.filter { text.contains(it) }

    /** 判据④：出现手术/缝合/预后/用药等医学处置 ⇒ 红。 */
    fun medicalProcedureHits(text: String): List<String> = MEDICAL_PROCEDURE_RED.filter { text.contains(it) }

    /**
     * 判据⑤：与 775 一致——白膜不可触及。叙述若写"可触及断口/摸到裂口"⇒ 红。
     * 拼接写避免被自己门禁咬住。
     */
    private val touchRed: List<String> = listOf("可" + "触及断口", "摸" + "到裂口", "能" + "摸到白膜")

    fun tunicaTouchHits(text: String): List<String> = touchRed.filter { text.contains(it) }

    /**
     * 判据⑥：勃起前置的每个读数都必须带 810/926 出处（来源证明）。
     * 值在场而出处缺失／批号不符（伪造）／整份见证无任何读数 ⇒ 逐项落字。
     * 不再使用「非空即 in Enum.entries」的恒真检查——那些只能证明声明类型，证明不了来源。
     */
    fun erectionSourceFailures(w: ErectionWitness): List<String> = buildList {
        if (w.hardness != null) {
            failureOf("硬度档", w.hardness.batch, ReadingBatch.BATCH_810)?.let { add(it) }
        }
        if (w.fullness != null) {
            failureOf("疲软档", w.fullness.batch, ReadingBatch.BATCH_810)?.let { add(it) }
        }
        if (w.source != null) {
            failureOf("勃起来源", w.source.batch, ReadingBatch.BATCH_926)?.let { add(it) }
        }
        if (w.hardness == null && w.fullness == null && w.source == null) add("无 810/926 读数")
    }

    /** 单个读数的来源证明：出处为空＝缺出处；批号不符＝伪造。 */
    private fun failureOf(name: String, actual: ReadingBatch?, expected: ReadingBatch): String? = when (actual) {
        expected -> null
        null -> name + "缺 " + expected.id + " 出处"
        else -> name + "出处伪造（" + actual.id + "，应为 " + expected.id + "）"
    }

    /** 判据⑥：来源证明全部成立才 true（空见证或任一读数缺出处/伪造 ⇒ false）。 */
    fun erectionReadsOnlyExisting(w: ErectionWitness): Boolean = erectionSourceFailures(w).isEmpty()

    /**
     * 与 899 分工：899 管"冲突受伤谱"（隐伤/花费），910 管"这一件的机制与判定"。
     * 输出里出现 899 的谱系账字段（隐伤累计/花费）即越界 ⇒ 红。拼接写。
     */
    private val injurySpectrumLeak: List<String> = listOf("隐" + "伤累计", "花" + "费合计", "受" + "伤谱档")

    fun divisionLeak(text: String): List<String> = injurySpectrumLeak.filter { text.contains(it) }

    /** 一次性跑全部判据，确定性序：①→②→③→④→⑤→⑥→分工。 */
    fun findings(input: FractureInput, signs: FractureSigns, narrative: String): List<Finding> {
        val out = mutableListOf<Finding>()
        val missing = missingPreconditions(input)
        out += finding(
            "①三前置同时成立",
            missing.isEmpty(),
            "勃起态＋侧向弯折/顶撞＋力档≥中高；缺：" +
                (if (missing.isEmpty()) "无" else missing.joinToString("、") { PRECONDITION_LABELS[it - 1] }),
        )
        out += Finding(
            level = naming(narrative),
            code = "②骨折须说清白膜破裂",
            why = "只写骨折不给白膜解释＝提示（非红）",
        )
        val guides = medicalGuideHits(narrative)
        out += finding("③无医疗指引", guides.isEmpty(), "正反两侧指引词命中：" + (guides.joinToString("、").ifEmpty { "无" }))
        val procedures = medicalProcedureHits(narrative)
        out += finding("④无医学处置", procedures.isEmpty(), "医学处置词命中：" + (procedures.joinToString("、").ifEmpty { "无" }))
        val touch = tunicaTouchHits(narrative)
        out += finding("⑤与775白膜口径一致", touch.isEmpty(), "不可触及口径命中：" + (touch.joinToString("、").ifEmpty { "无" }))
        val sourceFailures = erectionSourceFailures(input.erection)
        out += finding(
            "⑥勃起只读810/926",
            sourceFailures.isEmpty(),
            "不自算硬度/勃起度；来源不成立：" + sourceFailures.joinToString("、").ifEmpty { "无" },
        )
        val leak = divisionLeak(narrative)
        out += finding("与899分工", leak.isEmpty(), "910 只管机制与判定，不写受伤谱（899）")
        // 现象文案自身也不许夹带医疗指引/处置词（出口侧把关）
        val signText = SIGN_TEXTS.values.joinToString("、")
        val signGuides = medicalGuideHits(signText) + medicalProcedureHits(signText)
        out += finding("现象文案无医疗越界", signGuides.isEmpty(), "五类现象只写可观察现象")
        return out
    }

    private fun finding(code: String, ok: Boolean, why: String): Finding = Finding(
        level = if (ok) FindingLevel.PASS else FindingLevel.RED,
        code = code,
        why = why,
    )

    /** 最坏档：任一红即红；无红有提示即提示；否则通过。 */
    fun worst(fs: List<Finding>): FindingLevel = when {
        fs.any { it.level == FindingLevel.RED } -> FindingLevel.RED
        fs.any { it.level == FindingLevel.NOTE } -> FindingLevel.NOTE
        else -> FindingLevel.PASS
    }
}
