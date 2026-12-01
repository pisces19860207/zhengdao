// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十七批 · 判据：纯函数，只回答四件事。
// · [checkBasis]：五组档是不是档档有依据（S1）；
// · [checkCombos]：这条读数是不是撞上互斥组合（S2／S3）；
// · [checkTransition]：三态之间是不是跳着走、或走个不停（S4）；
// · [checkLevel]：是不是越到三级几何去了（S5）。
//
// 判据不读时钟、不读盘、不调模型。同一份输入跑两遍，结论逐字一致。
// 「判不出就不判」：缺项、表里没有的组合，一律少判，不拿默认档凑一条结论出来。
//
// 结论的理由里不许出现长度、百分比、判词与三级几何词——所以本文件找不到那几个字面量，
// 它们只在 [GenitalShapeGuard] 的禁词表里（拼接写）。
package com.example.zhengdao.baopu.state.bodyparts

/**
 * 一条判定。构造即过三闸：理由里不许有长度单位、判词与三级几何词
 * （数字可以——判据读数本来就要报数；档里才不许有数字）。
 */
internal data class GenitalShapeFinding(
    val verdict: Verdict,
    val code: String,
    val why: String,
    val source: String = GENITAL_SHAPE_SOURCE,
    val asOf: String = GENITAL_SHAPE_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码：$code" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        GenitalShapeGuard.rejectMeasure(why)
        GenitalShapeGuard.rejectDiagnosis(why)
        GenitalShapeGuard.rejectSurface(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

internal object GenitalShapeJudge {

    /** 一档没依据：`GSHAPE-BASIS-<轴>-<档>`。 */
    const val CODE_BASIS_PREFIX: String = "GSHAPE-BASIS-"
    const val CODE_COMBO_PREFIX: String = "GSHAPE-COMBO-"
    const val CODE_PHASE_JUMP: String = "GSHAPE-PHASE-JUMP"
    const val CODE_PHASE_LOOP: String = "GSHAPE-PHASE-LOOP"
    const val CODE_PHASE_ORDER: String = "GSHAPE-PHASE-ORDER"
    const val CODE_OVER_L2: String = "GSHAPE-OVER-L2"

    const val WHY_BASIS_MISSING: String = "这一档没有依据：档名说得出、出处说不出，就不能拿去写"
    const val WHY_PHASE_JUMP: String = "三态之间跨着走了：中间那一态不许跳过去"
    const val WHY_PHASE_TOO_MANY: String = "中间态超过一档：再切细就不是这三态，是无休止的中间态"
    const val WHY_PHASE_BACK: String = "三态来回走：这不是过渡，是原地反复"
    const val WHY_PHASE_ORDER: String = "疲软档不低于勃起档：三态反着写，等于没变过"
    const val WHY_OVER_L2: String = "层级到了三级几何：本层只到复合代理，再往上是另一条产线"

    /**
     * S1：五组档档档有依据。表可注入，夹具据此喂坏表（F1）；
     * 不传就用唯一真相表——这样"生产里缺一行"与"夹具里缺一行"走同一条判据。
     */
    fun checkBasis(table: Map<ShapeSlot, String> = GenitalShapeCatalog.BASIS): List<GenitalShapeFinding> {
        val out = ArrayList<GenitalShapeFinding>(2)
        ShapeAxis.FIVE.forEach { axis ->
            (0 until axis.tierCount).forEach { level ->
                val basis = table[ShapeSlot(axis, level)]
                if (basis.isNullOrBlank()) out += basisMissing(axis, level)
            }
        }
        return out
    }

    private fun basisMissing(axis: ShapeAxis, level: Int): GenitalShapeFinding = GenitalShapeFinding(
        Verdict.DENY,
        CODE_BASIS_PREFIX + axis.name + "-" + level,
        "「" + axis.label + "」第 " + level + " 档：" + WHY_BASIS_MISSING,
    )

    /**
     * S2／S3：撞上的互斥组合逐条出红。只报互斥，不报合法组合——
     * 合法组合写进表是为了能被遍历，不是为了每次都说一遍"这个可以"。
     */
    fun checkCombos(block: GenitalShapeBlock): List<GenitalShapeFinding> =
        GenitalShapeCatalog.COMBOS
            .filter { it.verdict == Verdict.DENY && it.matches(block::levelOf) }
            .map { combo ->
                GenitalShapeFinding(
                    Verdict.DENY,
                    CODE_COMBO_PREFIX + combo.id,
                    "撞上互斥组合 " + combo.id + "：" + combo.why,
                )
            }

    /**
     * S5：三级几何（曲面／网格那一层）在本层永不合法。
     * 理由里**不回显那一层的档名**——回显就等于把三级几何词写进了结论行，
     * 结论行的文字闸当场会把这条判定自己打回（越级判定先于越级用词）。
     */
    fun checkLevel(block: GenitalShapeBlock): List<GenitalShapeFinding> =
        if (block.level.allowed) {
            emptyList()
        } else {
            listOf(
                GenitalShapeFinding(
                    Verdict.DENY,
                    CODE_OVER_L2,
                    WHY_OVER_L2 + "（本次越了一级）",
                ),
            )
        }

    /** 生成前总判：层级 → 互斥组合。次序固定，同一份读数两次跑结论逐字一致。 */
    fun check(block: GenitalShapeBlock): List<GenitalShapeFinding> =
        checkLevel(block) + checkCombos(block)

    /**
     * S4：一段时相序列。三条硬规矩：跨着走（差两档）红、帧数超上限红、来回走红。
     * 只出一条（第一条命中的），不叠着报同一件事；legal 的序列一条不出。
     */
    fun checkTransition(frames: List<PhaseTier>): List<GenitalShapeFinding> {
        if (frames.isEmpty()) return emptyList()
        if (frames.size > GenitalShapeCatalog.MAX_FRAMES) return listOf(phaseTooMany())
        val diffs = frames.zipWithNext { a, b -> b.level - a.level }
        if (diffs.any { it != 1 && it != -1 }) return listOf(phaseJump())
        if (diffs.any { it > 0 } && diffs.any { it < 0 }) return listOf(phaseBack())
        return emptyList()
    }

    private fun phaseTooMany(): GenitalShapeFinding = GenitalShapeFinding(
        Verdict.DENY,
        CODE_PHASE_LOOP,
        WHY_PHASE_TOO_MANY + "（一次最多" + GenitalShapeCatalog.MAX_FRAMES + "帧）",
    )

    private fun phaseJump(): GenitalShapeFinding =
        GenitalShapeFinding(Verdict.DENY, CODE_PHASE_JUMP, WHY_PHASE_JUMP)

    private fun phaseBack(): GenitalShapeFinding =
        GenitalShapeFinding(Verdict.DENY, CODE_PHASE_LOOP, WHY_PHASE_BACK)

    /**
     * S3 的另一半：同一个人疲软与勃起两读，尺寸不许反过来。
     * 只比长与粗两条（弯／头型／皮量不随时相反向，反了也不构成"没变"）。
     */
    fun checkPhaseOrder(flaccid: GenitalShapeBlock, erect: GenitalShapeBlock): List<GenitalShapeFinding> {
        val lengthBack = flaccid.length.level >= erect.length.level
        val girthBack = flaccid.girth.level >= erect.girth.level
        if (!lengthBack && !girthBack) return emptyList()
        val which = when {
            lengthBack && girthBack -> "长与粗两条"
            lengthBack -> "长这一条"
            else -> "粗这一条"
        }
        return listOf(
            GenitalShapeFinding(Verdict.DENY, CODE_PHASE_ORDER, WHY_PHASE_ORDER + "（" + which + "）"),
        )
    }

    /** 一行汇总：过／须核／红 各几条。 */
    fun summary(findings: List<GenitalShapeFinding>): String {
        val pass = findings.count { it.verdict == Verdict.PASS }
        val check = findings.count { it.verdict == Verdict.NEED_CHECK }
        val deny = findings.count { it.verdict == Verdict.DENY }
        return "汇总：过 " + pass + "／须核 " + check + "／红 " + deny
    }
}
