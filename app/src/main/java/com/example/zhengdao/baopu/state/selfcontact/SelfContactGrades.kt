// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：面积档与压强档（表驱动，表自检）。
// 判据（派工单 §三②）：面积↓而压强不升 ⇒ 红（压强定义错）。
// 四档压强×三步面积，**任何**映射都会在两端饱和，所以本表把判据落成两条可机检的单调性：
//   · 力档↑ ⇒ 压强不降；· 面积档↓ ⇒ 压强不降；
// 并在 SATURATION_NOTE 里写明「严格上升在档位两端不可能成立」——不许拿一句话盖过去。
package com.example.zhengdao.baopu.state.selfcontact

/** 面积档与压强档的唯一表。查表是纯函数，同输入同结论。 */
internal object SelfContactGrades {

    /** 表的出身：档位口径是本单工程约定，不是事实底盘、不是临床值域（判据⑥同 790 的做法）。 */
    const val TABLE_SOURCE: String =
        "工程假设○：压强＝力档÷面积档的档位化查表（四力档×三面积档），非事实底盘、非临床压强值域"

    /** 饱和说明：判据「面积↓压强必升」在档位两端不可能严格成立，这里如实记账，不偷偷放宽。 */
    const val SATURATION_NOTE: String =
        "宽度四档×面积三步：轻力+面/大面与中力+大面同落「无压」（贴大面不疼，这是疼不疼口径），重力+点已封顶「重压」；" +
            "两端饱和是档位本身的性质，不是定义错。表自检因此只要求「不许降」（力↑不降、面积↓不降），" +
            "并额外钉死中/重力两行的面积三步严格上升——判据②要在档位允许的地方真的长牙"

    /** 力档×面积档 → 压强档。面积 NONE 一律无压；力 NONE 一律无压。 */
    val CELLS: Map<Pair<ForceTier, AreaTier>, PressureTier> = buildMap {
        for (f in ForceTier.entries) {
            for (a in AreaTier.entries) put(f to a, cellOf(f, a))
        }
    }

    private fun cellOf(force: ForceTier, area: AreaTier): PressureTier = when {
        force == ForceTier.NONE || area == AreaTier.NONE -> PressureTier.NONE
        force == ForceTier.LIGHT && area == AreaTier.POINT -> PressureTier.LIGHT
        force == ForceTier.LIGHT && area == AreaTier.SURFACE -> PressureTier.NONE
        force == ForceTier.LIGHT && area == AreaTier.LARGE -> PressureTier.NONE
        force == ForceTier.MEDIUM && area == AreaTier.POINT -> PressureTier.MEDIUM
        force == ForceTier.MEDIUM && area == AreaTier.SURFACE -> PressureTier.LIGHT
        force == ForceTier.MEDIUM && area == AreaTier.LARGE -> PressureTier.NONE
        force == ForceTier.HEAVY && area == AreaTier.POINT -> PressureTier.HEAVY
        force == ForceTier.HEAVY && area == AreaTier.SURFACE -> PressureTier.MEDIUM
        force == ForceTier.HEAVY && area == AreaTier.LARGE -> PressureTier.LIGHT
        else -> PressureTier.NONE
    }

    init {
        require(check(CELLS).isEmpty()) { "压强表自检不过：${check(CELLS)}" }
    }

    fun pressureOf(force: ForceTier, area: AreaTier): PressureTier =
        CELLS[force to area] ?: throw IllegalArgumentException("压强表漏格：$force×$area")

    /** 实际面积档＝目标包围尺寸档与接触方式上限取小（序数小者）。 */
    fun areaOf(mode: ContactMode, targetExtent: AreaTier): AreaTier =
        if (mode.ceiling.ordinal <= targetExtent.ordinal) mode.ceiling else targetExtent

    /**
     * 表自检（纯函数，供夹具喂坏表）：返回违规清单，空＝过。
     * ① 力档↑ 压强不降；② 面积档↓ 压强不降；③ 中/重力两行的面积三步严格上升；
     * ④ 力或面积为 NONE 时必须落无压（不许「没接触也有压」）。
     */
    fun check(cells: Map<Pair<ForceTier, AreaTier>, PressureTier>): List<String> {
        val missing = missingCells(cells)
        if (missing.isNotEmpty()) return missing
        val out = ArrayList<String>()
        out += forceMonotonicity(cells)
        out += areaMonotonicity(cells)
        out += strictRows(cells)
        out += zeroCells(cells)
        return out
    }

    private fun missingCells(cells: Map<Pair<ForceTier, AreaTier>, PressureTier>): List<String> =
        ForceTier.entries.flatMap { f ->
            AreaTier.entries.filter { (f to it) !in cells }.map { "漏格：${f.name}×${it.name}" }
        }

    /** 面积阶梯（不含「无接触面」哨兵）：序数越大面积越大。函数形态避免属性初始化次序坑。 */
    private fun areaLadder(): List<AreaTier> = listOf(AreaTier.POINT, AreaTier.SURFACE, AreaTier.LARGE)

    /** ① 力档↑ ⇒ 压强不降。 */
    private fun forceMonotonicity(cells: Map<Pair<ForceTier, AreaTier>, PressureTier>): List<String> =
        AreaTier.entries.flatMap { a ->
            (1 until ForceTier.entries.size).mapNotNull { i ->
                val lo = cells.getValue(ForceTier.entries[i - 1] to a)
                val hi = cells.getValue(ForceTier.entries[i] to a)
                if (hi.ordinal < lo.ordinal) {
                    "力档↑而压强降：${ForceTier.entries[i - 1].name}→${ForceTier.entries[i].name}@${a.name}"
                } else {
                    null
                }
            }
        }

    /** ② 面积档↓ ⇒ 压强不降（面积 NONE 是「无接触面」哨兵，不参与面积阶梯比较）。 */
    private fun areaMonotonicity(cells: Map<Pair<ForceTier, AreaTier>, PressureTier>): List<String> =
        ForceTier.entries.flatMap { f ->
            (1 until areaLadder().size).mapNotNull { i ->
                val smaller = areaLadder()[i - 1]
                val bigger = areaLadder()[i]
                if (cells.getValue(f to bigger).ordinal > cells.getValue(f to smaller).ordinal) {
                    "面积↓而压强降：${bigger.name}→${smaller.name}@${f.name}"
                } else {
                    null
                }
            }
        }

    /** ③ 中/重力两行的面积三步必须严格上升（档位允许的范围内，判据②要真的有牙）。 */
    private fun strictRows(cells: Map<Pair<ForceTier, AreaTier>, PressureTier>): List<String> =
        listOf(ForceTier.MEDIUM, ForceTier.HEAVY).mapNotNull { f ->
            val row = listOf(AreaTier.LARGE, AreaTier.SURFACE, AreaTier.POINT).map { cells.getValue(f to it) }
            val strict = row[0].ordinal < row[1].ordinal && row[1].ordinal < row[2].ordinal
            if (strict) null else "${f.name} 力档的面积三步未严格上升：$row"
        }

    /** ④ 力或面积为 NONE 时必须落无压。 */
    private fun zeroCells(cells: Map<Pair<ForceTier, AreaTier>, PressureTier>): List<String> {
        val byArea = ForceTier.entries.filter { it != ForceTier.NONE }.mapNotNull { f ->
            val p = cells.getValue(f to AreaTier.NONE)
            if (p == PressureTier.NONE) null else "面积为 NONE 却给压强 ${p.name}@${f.name}"
        }
        val byForce = AreaTier.entries.filter { it != AreaTier.NONE }.mapNotNull { a ->
            val p = cells.getValue(ForceTier.NONE to a)
            if (p == PressureTier.NONE) null else "力为 NONE 却给压强 ${p.name}@${a.name}"
        }
        return byArea + byForce
    }

    /** 面积/力档组合的自洽判据（判据§三②前半）：有力无面 ⇒ 红。 */
    fun consistency(force: ForceTier, area: AreaTier): List<String> {
        val out = ArrayList<String>()
        if (force != ForceTier.NONE && area == AreaTier.NONE) out.add("有力度却没有接触面（${force.name}×NONE）")
        return out
    }
}
