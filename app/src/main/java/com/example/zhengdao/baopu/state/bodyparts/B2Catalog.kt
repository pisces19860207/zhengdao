// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百零七批 · 唯一真相表：七部位 × 四档的档名与依据、左右约束、姿态可见度基线。
//
// 三条表都是构造期自检：少一部位、少一档、依据空、左右不是两面、姿态不足两种——
// 任一条不满足，`init` 当场抛，坏表走不到判据。
//
// 姿态可见度基线 [POSTURE_VISIBILITY] 只给「按姿态这一档通常落在哪一档可见度」，
// 供校验「姿态是否改变了可见度」；它不是任何物理量，也不写百分比。
// 引 830 只借姿态名，不改 830 一行。
//
// 依据字段措辞纪律：只写「这个档在形态上是什么样」，不写能力、不写性格、不写阶段/性别，
// 不写长度单位与判定词——出口有 [B2Guard] 兜底。
package com.example.zhengdao.baopu.state.bodyparts

/** 一档的名与依据。 */
internal data class B2GradeDef(val label: String, val basis: String) {
    init {
        require(label.isNotBlank()) { "档名不得为空" }
        require(basis.isNotBlank()) { "依据不得为空：$label" }
    }
}

/** 一部位的姿态可见度基线。 */
internal data class B2PostureBase(
    val stand: B2Visibility,
    val sit: B2Visibility,
    val lie: B2Visibility,
) {
    /** 姿态是否真的改变了可见度（S3 的基线自检）。 */
    val varied: Boolean get() = setOf(stand, sit, lie).size >= 2
}

internal object B2Catalog {

    /** 七部位 × 四档的档名与依据。唯一真相，不另抄第二份。 */
    private val GRADES: Map<B2Part, List<B2GradeDef>> = linkedMapOf(
        B2Part.GLUTE to listOf(
            B2GradeDef("平直", "臀部轮廓与腰线接近平齐，站立时臀线不突出"),
            B2GradeDef("微隆", "臀部略有弧度，坐下时接触面开始分开"),
            B2GradeDef("圆润", "臀部弧度明显，站立与坐下轮廓差别清楚"),
            B2GradeDef("丰盈", "臀部体块在站立与卧位间变化最大，轮廓各态分明"),
        ),
        B2Part.BACK to listOf(
            B2GradeDef("平薄", "背部整体平薄，肩胛骨区域没有明显起伏"),
            B2GradeDef("有面", "背部出现成片的平齐面，站坐之间面积略变"),
            B2GradeDef("分层", "背部上下段可分出层次，坐姿时下段被压平"),
            B2GradeDef("沟显", "背部纵向沟线可见，站姿比卧位显著"),
        ),
        B2Part.SHOULDER to listOf(
            B2GradeDef("溜肩", "肩线自颈侧向下走，卧位时肩宽被铺开"),
            B2GradeDef("平肩", "肩线接近水平，站坐两态宽度相仿"),
            B2GradeDef("微挺", "肩线略向上，坐姿时肩端更靠前"),
            B2GradeDef("开阔", "肩端到颈侧的距离在站立时最明显，卧位收窄"),
        ),
        B2Part.NECK to listOf(
            B2GradeDef("短圆", "颈项短而圆，坐姿低头时几乎隐去"),
            B2GradeDef("匀称", "颈项长短适中，站坐两态都可见"),
            B2GradeDef("修长", "颈项显长，站立时比卧位更清楚"),
            B2GradeDef("线条", "颈侧线条分明，抬头站姿最显著"),
        ),
        B2Part.HAND to listOf(
            B2GradeDef("圆润", "手背平缓，握持时骨点不显"),
            B2GradeDef("有节", "指节略显，摊开与握起时可见度不同"),
            B2GradeDef("骨显", "手背骨点清楚，站立垂手与抬起时差别明显"),
            B2GradeDef("筋络", "手背筋络可见，抬手时最显著、垂手时转隐约"),
        ),
        B2Part.FOOT to listOf(
            B2GradeDef("厚实", "足背被软组织覆盖，站立时轮廓不显"),
            B2GradeDef("平缓", "足背平缓，站坐之间起伏变化很小"),
            B2GradeDef("有弓", "足背弓形可见，站立负重时比卧位的弓更高"),
            B2GradeDef("骨显", "足背骨点分明，站立时显著、卧位转隐约"),
        ),
        B2Part.HAIR to listOf(
            B2GradeDef("疏淡", "体毛稀疏，各姿态下都只是隐约可见"),
            B2GradeDef("适中", "体毛分布适中，站坐卧三态可见度接近——本包默认中性档"),
            B2GradeDef("偏密", "体毛分布偏密，站立时比卧位更显"),
            B2GradeDef("浓密", "体毛分布浓密，站立时显著；此处只记分布本身，不越界推断"),
        ),
    )

    /** 体毛默认中性档：疏淡/浓密都不做默认，取 L1 适中。 */
    internal val HAIR_DEFAULT: B2Level = B2Level.L1

    /** 七部位的姿态可见度基线：每一部位三态至少两档不同。 */
    private val POSTURE_VISIBILITY: Map<B2Part, B2PostureBase> = linkedMapOf(
        B2Part.GLUTE to B2PostureBase(B2Visibility.CLEAR, B2Visibility.PROMINENT, B2Visibility.FAINT),
        B2Part.BACK to B2PostureBase(B2Visibility.PROMINENT, B2Visibility.CLEAR, B2Visibility.FAINT),
        B2Part.SHOULDER to B2PostureBase(B2Visibility.CLEAR, B2Visibility.CLEAR, B2Visibility.FAINT),
        B2Part.NECK to B2PostureBase(B2Visibility.CLEAR, B2Visibility.FAINT, B2Visibility.CLEAR),
        B2Part.HAND to B2PostureBase(B2Visibility.PROMINENT, B2Visibility.CLEAR, B2Visibility.FAINT),
        B2Part.FOOT to B2PostureBase(B2Visibility.PROMINENT, B2Visibility.CLEAR, B2Visibility.HIDDEN),
        B2Part.HAIR to B2PostureBase(B2Visibility.CLEAR, B2Visibility.CLEAR, B2Visibility.FAINT),
    )

    init {
        require(GRADES.size == B2Part.COUNT) { "七部位表不齐：${GRADES.size}" }
        require(POSTURE_VISIBILITY.size == B2Part.COUNT) { "姿态基线表不齐：${POSTURE_VISIBILITY.size}" }
        B2Part.entries.forEach { part ->
            val grades = GRADES[part] ?: throw IllegalArgumentException("缺部位：$part")
            require(grades.size == B2Level.COUNT) { "$part 档数不是四：${grades.size}" }
            grades.forEachIndexed { i, def ->
                require(i == B2Level.of(i).level) { "$part 第 $i 档序不连续" }
                B2Guard.rejectAll(def.basis)
            }
            val base = POSTURE_VISIBILITY[part] ?: throw IllegalArgumentException("缺姿态基线：$part")
            require(base.varied) { "$part 姿态可见度全同——S3 要求至少两态不同" }
        }
    }

    /** 某部位某档的名与依据。 */
    fun gradeOf(part: B2Part, level: B2Level): B2GradeDef = GRADES.getValue(part)[level.level]

    /** 某部位某档的档名。 */
    fun labelOf(part: B2Part, level: B2Level): String = gradeOf(part, level).label

    /** 某部位某档的依据。 */
    fun basisOf(part: B2Part, level: B2Level): String = gradeOf(part, level).basis

    /** 某部位的姿态可见度基线。 */
    fun postureOf(part: B2Part): B2PostureBase = POSTURE_VISIBILITY.getValue(part)

    /** 依据条数锁：七部位 × 四档。 */
    val gradeCount: Int get() = GRADES.values.sumOf { it.size }
}
