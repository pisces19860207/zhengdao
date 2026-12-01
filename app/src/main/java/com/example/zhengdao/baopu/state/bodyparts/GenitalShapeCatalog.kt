// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十七批 · 唯一真相表：五组档各四档的依据、合法组合二十组、过渡态中间态表，全在这。
//
// 三张表各自有构造即校验的规模锁（表坏了不该等到判据才发现）：
// · [BASIS] 五组 × 四档 ＝ 二十行，一行一条依据，缺一行起不来（S1）；
// · [COMBOS] 二十组，含四组互斥；互斥少于三组起不来（S2／S3）；
// · [MIDDLE] 六个有向对的中间态；疲软与勃起之间必须隔着半勃，起不来就是 S4 破了。
//
// 依据一律「引上位出处」而不是自己再讲一遍道理：长／粗引 920，骨点引 848／866，
// 皮量引 810，发育档引 939。凡本仓此前确实没有档的（弯／头型），逐行标 ○ 本项目约定，
// 不冒充实测，也不把 810 已有的「廓形变化」借过来当静态弯曲（那是两件事）。
//
// 顶层声明一律 internal，公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.SkinAmount

/** 一格：某轴的某一档。组合表与依据表共用它，免得两处各写一套定位法。 */
internal data class ShapeSlot(val axis: ShapeAxis, val level: Int) {
    init {
        require(level >= 0 && level < axis.tierCount) {
            "「" + axis.label + "」只有 " + axis.tierCount + " 档，收到第 " + level + " 档"
        }
    }
}

/**
 * 一组合法／互斥组合。只列**要判的那些轴**，没列的轴不受这一组约束
 * （所以组合表是「子集规则」，不是七轴全写满的快照）。
 */
internal data class ShapeCombo(
    val id: String,
    val slots: List<ShapeSlot>,
    val verdict: Verdict,
    val why: String,
) {
    init {
        require(id.isNotBlank()) { "组合缺编号" }
        require(slots.isNotEmpty()) { "组合 " + id + " 一个条件都没有" }
        require(slots.map { it.axis }.toSet().size == slots.size) { "组合 " + id + " 同一轴写了两档" }
        require(why.isNotBlank()) { "组合 " + id + " 缺理由" }
    }

    /** 这一组的条件是否全部落在给定读数上。 */
    fun matches(read: (ShapeAxis) -> Int): Boolean = slots.all { read(it.axis) == it.level }
}

internal object GenitalShapeCatalog {

    const val BASIS_REJECT: String = "五组形态档必须组组四档、档档有依据，缺一格就起不来"
    const val BASIS_ORIGIN_REJECT: String = "每一档的依据必须引上位出处（920／848／866／810／939 之一）"
    const val COMBO_REJECT: String = "合法组合表少于二十组，或互斥少于三组：表不成立"
    const val COMBO_DUPE_REJECT: String = "组合编号不许重复"
    const val SKIN_TABLE_REJECT: String = "810 皮量三档必须档档有细分指回来，缺一档就是漏了一档"
    const val PHASE_TABLE_REJECT: String = "时相六个有向对必须都有中间态，疲软与勃起之间必须隔着半勃"

    /** 依据表要引的出处字样：每行至少命中一个。 */
    private val ORIGIN_MARKS: List<String> = listOf("920", "848", "866", "810", "939")

    /** 过渡态一次最多几帧：疲软 → 半勃 → 勃起＝三帧。多一帧就是「无休止的中间态」。 */
    const val MAX_FRAMES: Int = 3

    /** 五组形态档的依据（二十行）。 */
    private val BASIS_SOURCE: Map<ShapeSlot, String> = mapOf(
        ShapeSlot(ShapeAxis.LENGTH, 0) to
            "920 短档；848 躯干的耻骨位是可见长度的起点，起点高低不改档",
        ShapeSlot(ShapeAxis.LENGTH, 1) to
            "920 偏短档；与短档只差一档，判据按档序不按量",
        ShapeSlot(ShapeAxis.LENGTH, 2) to
            "920 中性档（中）；默认不额外声称偏离，805 边界②只给档",
        ShapeSlot(ShapeAxis.LENGTH, 3) to
            "920 长档；与中档相邻，848 耻骨位不动档序",
        ShapeSlot(ShapeAxis.GIRTH, 0) to
            "920 细档；与偏细相邻，只按档序判",
        ShapeSlot(ShapeAxis.GIRTH, 1) to
            "920 偏细档；与细档、中等档各差一档",
        ShapeSlot(ShapeAxis.GIRTH, 2) to
            "920 中性档（中等）；与 805 Girth 同一套档名，不另立第二套",
        ShapeSlot(ShapeAxis.GIRTH, 3) to
            "920 粗档（顶档）；再往上没有第五档，加档要同时改 920",
        ShapeSlot(ShapeAxis.CURVE, 0) to
            "○ 本项目约定；866 骨点的中轴对齐取直为基准，810 的廓形变化另有账",
        ShapeSlot(ShapeAxis.CURVE, 1) to
            "866 骨点的中轴对齐是基准；○ 本项目约定：微弯是弯的起始档，与直档只差一档",
        ShapeSlot(ShapeAxis.CURVE, 2) to
            "○ 本项目约定；明显弯仍可画成复合代理，不借 810 的廓形变化档",
        ShapeSlot(ShapeAxis.CURVE, 3) to
            "○ 本项目约定；大弯是弯的顶档，再弯就走 810 的方向账，不加第五档",
        ShapeSlot(ShapeAxis.GLANS, 0) to
            "○ 本项目约定；920 GlansTier 只给相对大小，形状档在此立，660 的 g.glansTip 是字段位",
        ShapeSlot(ShapeAxis.GLANS, 1) to
            "○ 本项目约定；半球是圆钝与锥顶之间的一档，大小仍读 920",
        ShapeSlot(ShapeAxis.GLANS, 2) to
            "920 GlansTier 的相对大小另有档；○ 本项目约定：锥顶只描述形状",
        ShapeSlot(ShapeAxis.GLANS, 3) to
            "○ 本项目约定；偏扁是形状顶档，与 920 的相对大小档各记各的",
        ShapeSlot(ShapeAxis.SKIN, 0) to
            "810 皮量不足档（SkinAmount.SPARSE）的细分：包不住粗档时取这一档",
        ShapeSlot(ShapeAxis.SKIN, 1) to
            "810 皮量不足档（SkinAmount.SPARSE）的细分：够盖不紧，比紧档松一档",
        ShapeSlot(ShapeAxis.SKIN, 2) to
            "810 皮量适中档（SkinAmount.MODERATE）原档",
        ShapeSlot(ShapeAxis.SKIN, 3) to
            "810 皮量富余档（SkinAmount.AMPLE）原档",
    )

    /**
     * 合法组合二十组：四组互斥（X0X）＋十六组合法（CXX）。
     *
     * 互斥四组各有出处：
     * · X01 极短极粗＋未发育（派工单原例）；
     * · X02 发育未起却已到勃起时相（939 的红线：未成年不进性场景，档位上也不许先成勃起态）；
     * · X03 粗到顶档而皮量不足（810 皮量包不住）；
     * · X04 疲软态已顶长与粗上限（S3 那条例：疲软尺寸不小于勃起尺寸，先在这里拦一半）。
     *
     * C08 与 X01 只差发育一档、C11 与 X02 只差发育一档——两组对照就是为了证明判据咬的是
     * 「哪一档组合」，不是「短」或「粗」本身。
     */
    private val COMBO_SOURCE: List<ShapeCombo> = listOf(
        combo(
            "X01", Verdict.DENY, "极短极粗＋发育未起：两个顶档不可能同时长在还没起的人身上",
            ShapeSlot(ShapeAxis.LENGTH, 0), ShapeSlot(ShapeAxis.GIRTH, 3), ShapeSlot(ShapeAxis.PUBERTY, 0),
        ),
        combo(
            "X02", Verdict.DENY, "发育未起却已到勃起时相：时相是成人三态循环，未起档不进这三态",
            ShapeSlot(ShapeAxis.PUBERTY, 0), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "X03", Verdict.DENY, "粗到顶档而皮量不足：810 的皮量包不住这个粗度，画出来是皮被撑开",
            ShapeSlot(ShapeAxis.GIRTH, 3), ShapeSlot(ShapeAxis.SKIN, 0),
        ),
        combo(
            "X04", Verdict.DENY, "疲软态已顶长与粗两档：再勃起无从增大，等于把三态反着写",
            ShapeSlot(ShapeAxis.PHASE, 0), ShapeSlot(ShapeAxis.LENGTH, 3), ShapeSlot(ShapeAxis.GIRTH, 3),
        ),
        combo(
            "C01", Verdict.PASS, "成年常规：中长中等直、半球、皮量适中、已定型、勃起",
            ShapeSlot(ShapeAxis.LENGTH, 2), ShapeSlot(ShapeAxis.GIRTH, 2), ShapeSlot(ShapeAxis.CURVE, 0),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.SKIN, 2),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C02", Verdict.PASS, "偏短偏细微弯、圆钝、皮量富余、已定型、疲软",
            ShapeSlot(ShapeAxis.LENGTH, 1), ShapeSlot(ShapeAxis.GIRTH, 1), ShapeSlot(ShapeAxis.CURVE, 1),
            ShapeSlot(ShapeAxis.GLANS, 0), ShapeSlot(ShapeAxis.SKIN, 3),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 0),
        ),
        combo(
            "C03", Verdict.PASS, "长中等微弯、半球、皮量适中、已定型、勃起",
            ShapeSlot(ShapeAxis.LENGTH, 3), ShapeSlot(ShapeAxis.GIRTH, 2), ShapeSlot(ShapeAxis.CURVE, 1),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.SKIN, 2),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C04", Verdict.PASS, "初起阶段：短细直、圆钝、偏紧、疲软——发育早期该有的样子",
            ShapeSlot(ShapeAxis.LENGTH, 0), ShapeSlot(ShapeAxis.GIRTH, 0), ShapeSlot(ShapeAxis.CURVE, 0),
            ShapeSlot(ShapeAxis.GLANS, 0), ShapeSlot(ShapeAxis.SKIN, 1),
            ShapeSlot(ShapeAxis.PUBERTY, 1), ShapeSlot(ShapeAxis.PHASE, 0),
        ),
        combo(
            "C05", Verdict.PASS, "中长粗、明显弯、偏扁、皮量富余、已定型、勃起",
            ShapeSlot(ShapeAxis.LENGTH, 2), ShapeSlot(ShapeAxis.GIRTH, 3), ShapeSlot(ShapeAxis.CURVE, 2),
            ShapeSlot(ShapeAxis.GLANS, 3), ShapeSlot(ShapeAxis.SKIN, 3),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C06", Verdict.PASS, "偏短中等、大弯、半球、皮量适中、已定型、半勃",
            ShapeSlot(ShapeAxis.LENGTH, 1), ShapeSlot(ShapeAxis.GIRTH, 2), ShapeSlot(ShapeAxis.CURVE, 3),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.SKIN, 2),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 1),
        ),
        combo(
            "C07", Verdict.PASS, "长粗直、锥顶、皮量适中、已定型、勃起",
            ShapeSlot(ShapeAxis.LENGTH, 3), ShapeSlot(ShapeAxis.GIRTH, 3), ShapeSlot(ShapeAxis.CURVE, 0),
            ShapeSlot(ShapeAxis.GLANS, 2), ShapeSlot(ShapeAxis.SKIN, 2),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C08", Verdict.PASS, "极短极粗但已渐显：与 X01 只差发育一档，这一组合法",
            ShapeSlot(ShapeAxis.LENGTH, 0), ShapeSlot(ShapeAxis.GIRTH, 3), ShapeSlot(ShapeAxis.SKIN, 1),
            ShapeSlot(ShapeAxis.PUBERTY, 2), ShapeSlot(ShapeAxis.PHASE, 0),
        ),
        combo(
            "C09", Verdict.PASS, "中长中等直、半球、皮量紧、渐显、半勃",
            ShapeSlot(ShapeAxis.LENGTH, 2), ShapeSlot(ShapeAxis.GIRTH, 2), ShapeSlot(ShapeAxis.CURVE, 0),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.SKIN, 0),
            ShapeSlot(ShapeAxis.PUBERTY, 2), ShapeSlot(ShapeAxis.PHASE, 1),
        ),
        combo(
            "C10", Verdict.PASS, "中长偏细明显弯、圆钝、皮量富余、已定型、疲软",
            ShapeSlot(ShapeAxis.LENGTH, 2), ShapeSlot(ShapeAxis.GIRTH, 1), ShapeSlot(ShapeAxis.CURVE, 2),
            ShapeSlot(ShapeAxis.GLANS, 0), ShapeSlot(ShapeAxis.SKIN, 3),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 0),
        ),
        combo(
            "C11", Verdict.PASS, "初起却已勃起：与 X02 只差发育一档，这一组合法",
            ShapeSlot(ShapeAxis.LENGTH, 1), ShapeSlot(ShapeAxis.GIRTH, 1), ShapeSlot(ShapeAxis.CURVE, 0),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.PUBERTY, 1), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C12", Verdict.PASS, "长偏细微弯、半球、偏紧、已定型、半勃",
            ShapeSlot(ShapeAxis.LENGTH, 3), ShapeSlot(ShapeAxis.GIRTH, 1), ShapeSlot(ShapeAxis.CURVE, 1),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.SKIN, 1),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 1),
        ),
        combo(
            "C13", Verdict.PASS, "短偏细直、圆钝、皮量适中、渐显、勃起——短也能勃起，不入互斥",
            ShapeSlot(ShapeAxis.LENGTH, 0), ShapeSlot(ShapeAxis.GIRTH, 1), ShapeSlot(ShapeAxis.CURVE, 0),
            ShapeSlot(ShapeAxis.GLANS, 0), ShapeSlot(ShapeAxis.SKIN, 2),
            ShapeSlot(ShapeAxis.PUBERTY, 2), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C14", Verdict.PASS, "中长粗大弯、偏扁、富余、已定型、半勃",
            ShapeSlot(ShapeAxis.LENGTH, 2), ShapeSlot(ShapeAxis.GIRTH, 3), ShapeSlot(ShapeAxis.CURVE, 3),
            ShapeSlot(ShapeAxis.GLANS, 3), ShapeSlot(ShapeAxis.SKIN, 3),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 1),
        ),
        combo(
            "C15", Verdict.PASS, "偏短中等微弯、锥顶、皮量紧、已定型、勃起",
            ShapeSlot(ShapeAxis.LENGTH, 1), ShapeSlot(ShapeAxis.GIRTH, 2), ShapeSlot(ShapeAxis.CURVE, 1),
            ShapeSlot(ShapeAxis.GLANS, 2), ShapeSlot(ShapeAxis.SKIN, 0),
            ShapeSlot(ShapeAxis.PUBERTY, 3), ShapeSlot(ShapeAxis.PHASE, 2),
        ),
        combo(
            "C16", Verdict.PASS, "长中等明显弯、半球、皮量适中、渐显、疲软",
            ShapeSlot(ShapeAxis.LENGTH, 3), ShapeSlot(ShapeAxis.GIRTH, 2), ShapeSlot(ShapeAxis.CURVE, 2),
            ShapeSlot(ShapeAxis.GLANS, 1), ShapeSlot(ShapeAxis.SKIN, 2),
            ShapeSlot(ShapeAxis.PUBERTY, 2), ShapeSlot(ShapeAxis.PHASE, 0),
        ),
    )

    /**
     * 过渡态：六个有向对的**允许中间态**。
     * 相邻两态之间没有中间态（空表就是空的，不许塞半档）；跨越两档必须经过半勃。
     */
    private val MIDDLE_SOURCE: Map<Pair<PhaseTier, PhaseTier>, List<PhaseTier>> = mapOf(
        PhaseTier.FLACCID to PhaseTier.SEMI to emptyList(),
        PhaseTier.SEMI to PhaseTier.ERECT to emptyList(),
        PhaseTier.ERECT to PhaseTier.SEMI to emptyList(),
        PhaseTier.SEMI to PhaseTier.FLACCID to emptyList(),
        PhaseTier.FLACCID to PhaseTier.ERECT to listOf(PhaseTier.SEMI),
        PhaseTier.ERECT to PhaseTier.FLACCID to listOf(PhaseTier.SEMI),
    )

    init {
        require(BASIS_SOURCE.size == ShapeAxis.FIVE.sumOf { it.tierCount }) { BASIS_REJECT }
        ShapeAxis.FIVE.forEach { axis ->
            (0 until axis.tierCount).forEach { level ->
                val basis = BASIS_SOURCE[ShapeSlot(axis, level)] ?: throw IllegalArgumentException(
                    BASIS_REJECT + "（缺「" + axis.label + "」第 " + level + " 档）",
                )
                require(ORIGIN_MARKS.any { basis.contains(it) }) { BASIS_ORIGIN_REJECT }
            }
        }
        require(COMBO_SOURCE.size >= MIN_COMBOS) { COMBO_REJECT }
        require(COMBO_SOURCE.count { it.verdict == Verdict.DENY } >= MIN_DENY) { COMBO_REJECT }
        require(COMBO_SOURCE.map { it.id }.toSet().size == COMBO_SOURCE.size) { COMBO_DUPE_REJECT }
        require(SkinAmount.entries.all { amount -> SkinTier.entries.any { it.skin == amount } }) {
            SKIN_TABLE_REJECT
        }
        require(MIDDLE_SOURCE.size == 6) { PHASE_TABLE_REJECT }
        require(MIDDLE_SOURCE.getValue(PhaseTier.FLACCID to PhaseTier.ERECT) == listOf(PhaseTier.SEMI)) {
            PHASE_TABLE_REJECT
        }
        require(MAX_FRAMES == PhaseTier.entries.size) { PHASE_TABLE_REJECT }
    }

    /** 组合表的规模下限（S2：二十组、互斥三组起）。 */
    const val MIN_COMBOS: Int = 20
    const val MIN_DENY: Int = 3

    /** 五组形态档的依据（只读）。 */
    val BASIS: Map<ShapeSlot, String> get() = BASIS_SOURCE

    /** 合法组合表（只读）。 */
    val COMBOS: List<ShapeCombo> get() = COMBO_SOURCE

    /** 某轴的某档有没有依据。越界档一律 false——查表不该因为"问了一个不存在的档"就抛。 */
    fun hasBasis(axis: ShapeAxis, level: Int): Boolean =
        level in 0 until axis.tierCount && BASIS_SOURCE.containsKey(ShapeSlot(axis, level))

    /** 某轴某档的依据原文；缺了或越界都返回 null（判据据此出红，不编一句补上）。 */
    fun basisOf(axis: ShapeAxis, level: Int): String? =
        if (level in 0 until axis.tierCount) BASIS_SOURCE[ShapeSlot(axis, level)] else null

    /** 两个时相之间的允许中间态；不读表就返回 null（不许猜）。 */
    fun middleOf(from: PhaseTier, to: PhaseTier): List<PhaseTier>? = MIDDLE_SOURCE[from to to]

    /** 单看一组组合是否合法。 */
    fun isLegal(combo: ShapeCombo): Boolean = combo.verdict != Verdict.DENY

    private fun combo(id: String, verdict: Verdict, why: String, vararg slots: ShapeSlot): ShapeCombo =
        ShapeCombo(id, slots.toList(), verdict, why)
}
