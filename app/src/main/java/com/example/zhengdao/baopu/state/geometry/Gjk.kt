// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第六百五十五批 · 形轨.几何判定：GJK 最近距离。
// 算法出处（公开文献的标准算法，实现为自研）：Gilbert, Johnson, Keerthi (1988)
// "A fast procedure for computing the distance between complex objects in
// three-dimensional space"。距离子算法用单纯形子集枚举（≤4 点 ⇒ ≤15 个子集，
// 每个子集解一个小 Gram 线性组），不依赖第三方物理库。
// 第八百一十二批加固（790 实跑咬出）：单纯形恒不超四点（全四点特征＝浮点近并列窗口，
// 按收敛处理）；Gram 求解按相对奇异阈值判退化（尺度归一，不随形状大小漂）；
// solve 分派对 >3 元系统显式拒绝（防御纵深）。未改公开语义：距离/相交判定同口径。
// 第八百二十二批（epsilon 量纲与尺度归一）：DUP_NORM_SQ/WEIGHT_EPS 的绝对量纲退役——
// 重复点阈值与负权重窗口改由形体标尺 L（两形体包围盒对角线之和，1 cm 兜底）推出；
// 权重窗口另随 Gram 各向异性比 κ̂ 抬升噪声地板（混合尺度对不再把同一特征判成两个）。
// 边界：只求静态最近距离/是否相交；不做时间积分、不做接触流形。
// 第一千三百六十八批（H1 红线）：收敛判据与 Gram 求解尺度归一——
// ① 进度判据按形体标尺 L 封顶（gap=progress/‖p‖ ≤ REL_EPS×min(‖p‖,L)），不再让杠杆臂 ‖p‖ 独自当标度；
// ② 近奇异子集改走主元相对 maxEntry 的部分主元消去（消除显式行列式在长细单纯形上的
//    灾难性抵消），四点特征权重全非负即原点在单纯形内返回精确原点；3e5–1e6 尺度比斜放杆不再漏检。
//    常态输入仍走 812 原路径，逐位不变；公开语义（接触带等）不变。
package com.example.zhengdao.baopu.state.geometry

/** Minkowski 差 A−B 上的一个支撑点，保留两形状上的原像（见证点用）。 */
data class MinkPoint(val a: Vec3, val b: Vec3) {
    val w: Vec3 = a - b
}

/** 单纯形上距原点最近的特征：最近点＋重心权重＋所用顶点下标。 */
internal data class Feature(val point: Vec3, val weights: List<Double>, val indices: List<Int>)

private data class Projection(val point: Vec3, val weights: List<Double>)

/** GJK 读数。distanceCm=0 且 intersecting=true 表示相交或接触。 */
data class GjkResult(
    val distanceCm: Double,
    val witnessA: Vec3,
    val witnessB: Vec3,
    val iterations: Int,
    val intersecting: Boolean,
    val assumption: String = GJK_ASSUMPTION,
    val note: String = GeometryNotes.NOT_MEASUREMENT,
    internal val simplex: List<MinkPoint> = emptyList(),
    val status: KernelStatus = KernelStatus.Success,
    val reason: String? = null,
    // 第八百四十三批：GJK 命中时最近一次支撑方向（仅作 EPA 相切短路法向的只读诊断，不改收敛）。
    internal val lastSupportDir: Vec3 = Vec3.UNIT_X,
) {
    override fun toString(): String =
        "GjkResult(distanceCm=$distanceCm, witnessA=$witnessA, witnessB=$witnessB, " +
            "iterations=$iterations, intersecting=$intersecting, assumption=$assumption, " +
            "note=$note, simplex=$simplex" +
            if (status == KernelStatus.Success && reason == null) ")" else ", status=$status, reason=$reason)"
}

private const val GJK_ASSUMPTION =
    "GJK 最近距离：凸体支撑函数＋单纯形迭代，相对收敛容差 1e-12，上限 64 轮；" +
        "近退化（共点/共线/共面）子集按相对奇异阈值剔除，单纯形恒不超四点（812 加固）；" +
        "重复点与权重阈值随形体标尺 L 归一（822 标定）；" +
        "相交判定为物理口径：绝对间隙 ≤ 1e-8 cm（1 埃）一律报接触（655 确立，838 定性）"

// ── 容差常量表（822 集中登记，source=engineering；标定方法与三档读数见交付报告）──────
// MAX_ITER：性能参数（迭代轮数上限，无量纲），不随形体尺度变。
// source=engineering——非物理口径、非数值容差，调整只需性能证据，不动语义（839 定性）。
private const val MAX_ITER = 64         // 迭代上限（轮数，无量纲）
// EPA_MAX_ITER：性能参数（EPA 迭代轮数上限，无量纲），不随形体尺度变。
// source=engineering——非物理口径、非数值容差，调整只需性能证据，不动语义（839 定性、849 补登记入 822 集中表）。
internal const val EPA_MAX_ITER = 96
private const val REL_EPS = 1e-12       // 进度判据：progress ≤ REL_EPS × L × ‖p‖（相对形体标尺 L，1368 尺度归一）
// ZERO_NORM_SQ：相交判定阈（平方口径，cm²）。线性 = 1e-8 cm = 1 埃。
// 性质＝物理口径（838 定性）：公开承诺「两形体表面绝对间隙 ≤ 1 埃一律报
// intersecting=true 且 distanceCm=0」。判定只依赖绝对间隙，不随形体标尺 L、
// 坐标量级、构型大小变——这是它与 REL_EPS/DUP_REL/WEIGHT_REL/REL_SINGULAR
// （四个数值容差，相对量，812/822）的本质分界：两类常量各司其职，禁止合并、
// 禁止互算、禁止把本常量相对化。数值噪声吸收不由本常量承担（域内阈高出
// 噪声地板 ≥3 个数量级，7.5 km 尺度才追平）。改值＝破坏公开语义（声明见
// docs/geometry-semantics.md 与几何包 README），必须另立单＋版本标记。
private const val ZERO_NORM_SQ = 1e-16  // 相交判定：原点命中阈（绝对，物理接触口径，655 原样）

/** 838 接触带线性值（cm）＝√ZERO_NORM_SQ＝1e-8 cm（1 埃）；供 849 EPA 收敛地板硬互锁引用，不复制数值。 */
internal fun contactBandLinearCm(): Double = Math.sqrt(ZERO_NORM_SQ)

private const val REL_SINGULAR = 1e-12  // 奇异判据：消去主元 < REL_SINGULAR × maxEntry（相对，1368 主元尺度归一）
// 1368：Gram 归一化行列式 |det|/maxEntry^m 低于此值时改走主元归一消去——近共线/
// 近共面的长细子集上显式 Cramer 的权重误差会被放大；常态输入仍走 812 原路径，逐位不变。
private const val STABLE_DET_REL = 1e-6
// 822 相对量纲：标尺 L = 形体A包围盒对角线＋形体B包围盒对角线（支撑函数 ±三轴探针＝凸体精确
// AABB），下限 SCALE_FLOOR_CM——L<1 cm 按 1 cm 兜底，相对阈值不随退化形体放大到无意义。
// SCALE_FLOOR_CM：相对阈的绝对地板（工程口径，822 双阈机制件，839 定性）。
// L<1 cm 按 1 cm 计——防退化形体的相对阈消失；是地板不是对外承诺，
// 与 CONTACT_DIST/ZERO_NORM_SQ 两类公开口径禁止混用。
private const val SCALE_FLOOR_CM = 1.0
// DUP_REL：重复支撑点线性阈值 = DUP_REL × L（平方后比较；GJK stuck 与 EPA 扩张同源同标定）。
// 标定：支撑点坐标噪声 ≲ 60 次舍入 × eps × L ≈ 1.5e-14·L，两点差 ≤ 2 倍 ⇒ ~3e-14·L，
// 取 ~33× 余量 ⇒ 1e-12。连续性：旧绝对 1e-10 cm 在 cm 工作尺度（L≈30）等效 3.3e-12，
// 取紧的一侧防误合（stuck 晚触发由进度判据兜底，至多 +1 轮）；米级档（L=100 cm）线性阈
// 1e-10 cm 与旧绝对值恰好等值。
private const val DUP_REL = 1e-12
// WEIGHT_REL：负权重窗口 = max(WEIGHT_REL, DBL_EPS × κ̂)，κ̂ = Gram 对角比（affineClosest 内算）。
// 标定：重心权重无量纲（Σw=1），其舍入噪声 ≤ eps × 条件数；良态子集取基础窗 1e-9
// （连续性＝旧绝对窗在权重 O(1) 时的等效值；空间语义＝允许 witness 出包 ≤ WEIGHT_REL × L）；
// κ̂ ≳ 4.5e6（长细比 ≳2000 的混合尺度对）时窗口随噪声地板抬升，数值零权不再被误判成出包。
private const val WEIGHT_REL = 1e-9
private val DBL_EPS = Math.ulp(1.0)     // IEEE754 双精度机器舍入 2^-52（κ̂ 噪声地板系数）

/** GJK 距离求解（纯函数，无状态）。 */
object Gjk {

    fun distance(a: ConvexShape, b: ConvexShape): GjkResult = try {
        val boundary = kernelBoundary(a, b)
        if (boundary.status == KernelStatus.Unsupported) {
            unsupported(boundary.reason ?: "输入超出支持域")
        } else {
            val result = distanceCore(a, b)
            if (!vec3IsFinite(result.witnessA) || !vec3IsFinite(result.witnessB) ||
                !result.distanceCm.isFinite() || result.simplex.any { !vec3IsFinite(it.w) }
            ) {
                unsupported("GJK 数值结果非有限数")
            } else {
                result.copy(status = boundary.status, reason = boundary.reason)
            }
        }
    } catch (e: Exception) {
        unsupported("GJK 边界异常：${e.javaClass.simpleName}")
    }

    private fun distanceCore(a: ConvexShape, b: ConvexShape): GjkResult {
        val scaleLen = pairScaleLen(a, b) // 822/1368：形体标尺 L（收敛判据与重复点阈值共用）
        val dupTol = DUP_REL * DUP_REL * scaleLen * scaleLen
        var simplex = listOf(minkSupport(a, b, Vec3.UNIT_X))
        var last = bestFeature(simplex)
        var lastDir = Vec3.UNIT_X
        var iter = 0
        while (iter < MAX_ITER) {
            iter++
            val f = bestFeature(simplex)
            last = f
            if (f.point.normSq() <= ZERO_NORM_SQ) return finish(f, simplex, iter, true, lastDir)
            // 812 加固：全四点特征在精确算术下只在原点位于单纯形内时严格胜出（1368 起
            // affineClosest 对该情形返回原点，由上一行 hit 收口）；此处保留为单纯形不超
            // 四点的防御闸，不再喂新支撑点（>4 点正是越界崩溃的路径）。
            if (simplex.size == 4 && f.indices.size == 4) return finish(f, simplex, iter, false, lastDir)
            val dir = -f.point
            lastDir = dir
            val m = minkSupport(a, b, dir)
            val progress = f.point.normSq() - f.point.dot(m.w)
            val stuck = simplex.any { (it.w - m.w).normSq() < dupTol }
            // 1368 收敛判据尺度归一：progress/‖p‖＝距离上界与支撑面下界之差（cm），
            // 归一到 min(‖p‖, L)：‖p‖>L 时以形体标尺 L 封顶，不再让杠杆臂 ‖p‖ 独自当标度。
            val pNormSq = f.point.normSq()
            val progressTol = if (pNormSq <= scaleLen * scaleLen) {
                REL_EPS * pNormSq
            } else {
                REL_EPS * scaleLen * f.point.norm()
            }
            if (progress <= progressTol || stuck) return finish(f, simplex, iter, false, lastDir)
            simplex = f.indices.map { simplex[it] } + m
        }
        return finish(last, simplex, iter, false, lastDir)
    }

    private fun unsupported(reason: String): GjkResult = GjkResult(
        Double.POSITIVE_INFINITY,
        Vec3.ZERO,
        Vec3.ZERO,
        0,
        false,
        status = KernelStatus.Unsupported,
        reason = reason,
    )

    private fun finish(
        f: Feature,
        simplex: List<MinkPoint>,
        iter: Int,
        hit: Boolean,
        lastDir: Vec3,
    ): GjkResult {
        var wa = Vec3.ZERO
        var wb = Vec3.ZERO
        for (k in f.indices.indices) {
            val p = simplex[f.indices[k]]
            wa += p.a * f.weights[k]
            wb += p.b * f.weights[k]
        }
        val d = if (hit) 0.0 else f.point.norm()
        return GjkResult(d, wa, wb, iter, hit, simplex = simplex, lastSupportDir = lastDir)
    }
}

/** Minkowski 差支撑：A 沿 dir 最远点 − B 沿 −dir 最远点。 */
internal fun minkSupport(a: ConvexShape, b: ConvexShape, dir: Vec3) =
    MinkPoint(a.support(dir), b.support(-dir))

/** 包围盒对角线：±三轴支撑探针给出凸体的精确 AABB，返回其对角线长。 */
internal fun shapeScaleLen(s: ConvexShape): Double {
    val ex = s.support(Vec3.UNIT_X).x - s.support(-Vec3.UNIT_X).x
    val ey = s.support(Vec3.UNIT_Y).y - s.support(-Vec3.UNIT_Y).y
    val ez = s.support(Vec3.UNIT_Z).z - s.support(-Vec3.UNIT_Z).z
    if (!ex.isFinite() || !ey.isFinite() || !ez.isFinite() || ex < 0.0 || ey < 0.0 || ez < 0.0) {
        return Double.NaN
    }
    return Math.sqrt(ex * ex + ey * ey + ez * ez)
}

/** 822 形体标尺 L：两形体包围盒对角线之和，下限 SCALE_FLOOR_CM 兜底（判据③退化保护）。 */
internal fun pairScaleLen(a: ConvexShape, b: ConvexShape): Double {
    val l = shapeScaleLen(a) + shapeScaleLen(b)
    return if (l < SCALE_FLOOR_CM) SCALE_FLOOR_CM else l
}

/** 822 重复点判据（平方阈值）＝DUP_REL² × L²：GJK stuck 与 EPA 扩张同源同标定。 */
internal fun dupTolSq(a: ConvexShape, b: ConvexShape): Double {
    val l = pairScaleLen(a, b)
    return DUP_REL * DUP_REL * l * l
}

/** 枚举单纯形的全部非空子集，取「仿射包上距原点最近且重心权重非负」者。 */
private fun bestFeature(simplex: List<MinkPoint>): Feature {
    var best: Feature? = null
    for (mask in 1 until (1 shl simplex.size)) {
        val idx = simplex.indices.filter { mask and (1 shl it) != 0 }
        val proj = affineClosest(idx.map { simplex[it].w }) ?: continue
        if (best == null || proj.point.normSq() < best.point.normSq()) {
            best = Feature(proj.point, proj.weights, idx)
        }
    }
    return best ?: Feature(simplex[0].w, listOf(1.0), listOf(0))
}

/** 点集仿射包上距原点最近的点（重心权重全非负才算有效特征）。 */
private fun affineClosest(pts: List<Vec3>): Projection? {
    if (pts.size == 1) return Projection(pts[0], listOf(1.0))
    val p0 = pts[0]
    val edges = pts.drop(1).map { it - p0 }
    val m = edges.size
    val gram = Array(m) { i -> DoubleArray(m) { j -> edges[i].dot(edges[j]) } }
    // 812 尺度归一：奇异阈值随 Gram 量纲走（det ~ maxEntry^m），不随形状大小漂移；
    // 全同支撑点（maxEntry=0）＝点退化子集，直接剔除。
    // 1368：先走 812 原路径（常态输入逐位不变）；归一化行列式低于 STABLE_DET_REL 的长细
    // 子集、或显式路径被拒/解出负权者，再走主元尺度归一（pivot < REL_SINGULAR×maxEntry）
    // 的部分主元消去兜底。
    val maxEntry = gram.maxOf { row -> row.maxOf { kotlin.math.abs(it) } }
    if (maxEntry <= 0.0) return null
    val singular = REL_SINGULAR * Math.pow(maxEntry, m.toDouble())
    val pivotSingular = REL_SINGULAR * maxEntry
    val rhs = DoubleArray(m) { i -> -p0.dot(edges[i]) }
    // 822 尺度归一：负权重窗口随解的噪声地板走。κ̂ = Gram 对角比（走到此处必满秩 ⇒ 对角全 >0）：
    // 良态子集取基础窗 WEIGHT_REL；各向异性大（混合尺度对）按 eps×κ̂ 抬升——
    // 数值零权不再被误判成「重心出包」，同一特征不再被拆成两个。
    val (maxDiag, minDiag) = diagRange(gram)
    val kappa = maxDiag / minDiag
    val weightTol = maxOf(WEIGHT_REL, DBL_EPS * kappa)
    fun weightsOf(t: DoubleArray?): List<Double>? {
        if (t == null) return null
        val w = listOf(1.0 - t.sum()) + t.toList()
        return if (w.all { it >= -weightTol }) w else null
    }
    // 常态（归一化行列式 ≥ STABLE_DET_REL）走 812 显式行列式路径，逐位保持既有行为；
    // 近奇异子集（长细/近共线/近共面）上显式 det 误差放大，改走主元归一消去。
    val detRel = kotlin.math.abs(gramDet(gram)) / Math.pow(maxEntry, m.toDouble())
    val oldSol = if (detRel >= STABLE_DET_REL) solve(gram, rhs, singular) else null
    val oldW = weightsOf(oldSol)
    val weights: List<Double>
    val t: DoubleArray
    if (oldW != null) {
        weights = oldW
        t = oldSol!!
    } else {
        // 812 显式行列式在长细单纯形上会灾难性抵消（解出垃圾权重被负权窗拒）；
        // 1368 主元归一消去兜底（主元 < REL_SINGULAR×maxEntry 才判奇异）。
        val st = solveStable(gram, rhs, pivotSingular) ?: return null
        weights = weightsOf(st) ?: return null
        t = st
    }
    // 1368：四点仿射无关 ⇒ 仿射包为全空间 R³，距原点最近点恒为原点（权重非负已证原点在
    // 单纯形内）。直接返回精确原点，避免 t 的舍入经长边放大后把真实穿越读成微小正距离。
    if (m == 3) return Projection(Vec3.ZERO, weights)
    var q = p0
    for (i in 0 until m) q += edges[i] * t[i]
    return Projection(q, weights)
}

/** 1368 抽取：Gram 对角线最大/最小值（κ̂ 的分子分母），供收敛窗计算。 */
private fun diagRange(gram: Array<DoubleArray>): Pair<Double, Double> {
    var maxDiag = gram[0][0]
    var minDiag = gram[0][0]
    for (i in 1 until gram.size) {
        val d = gram[i][i]
        if (d > maxDiag) maxDiag = d
        if (d < minDiag) minDiag = d
    }
    return maxDiag to minDiag
}

/** 812 加固：>3 元系统显式拒绝（单纯形恒 ≤4 点后此支不可达，防御纵深，绝不错解）。 */
private fun solve(g: Array<DoubleArray>, b: DoubleArray, singular: Double): DoubleArray? = when (b.size) {
    1 -> solve1(g, b, singular)
    2 -> solve2(g, b, singular)
    3 -> solve3(g, b, singular)
    else -> null
}

private fun solve1(g: Array<DoubleArray>, b: DoubleArray, singular: Double): DoubleArray? {
    if (kotlin.math.abs(g[0][0]) < singular) return null
    return doubleArrayOf(b[0] / g[0][0])
}

private fun solve2(g: Array<DoubleArray>, b: DoubleArray, singular: Double): DoubleArray? {
    val det = g[0][0] * g[1][1] - g[0][1] * g[1][0]
    if (kotlin.math.abs(det) < singular) return null
    return doubleArrayOf(
        (b[0] * g[1][1] - g[0][1] * b[1]) / det,
        (g[0][0] * b[1] - b[0] * g[1][0]) / det,
    )
}

private fun solve3(g: Array<DoubleArray>, b: DoubleArray, singular: Double): DoubleArray? {
    val det = det3(g)
    if (kotlin.math.abs(det) < singular) return null
    return DoubleArray(3) { i -> det3(withColumn(g, i, b)) / det }
}

/**
 * 1368：小 Gram 线性组兜底求解（部分主元高斯消去，1–3 元）。
 * 812 的显式 det/Cramer 在长细单纯形上先算 det 再相除会灾难性抵消（如长边 1e3、
 * 厚 1e-3 的四面体：Gram 元素 ~1e6、det ~2e-5），权重出垃圾 → 正确子集被丢弃。
 * 主元阈值 singular = REL_SINGULAR×maxEntry 与矩阵元素同量纲，随形体尺度归一。
 * >3 元系统显式拒绝（812 防御纵深，单纯形恒 ≤4 点时不可达）。
 */
private fun solveStable(g: Array<DoubleArray>, b: DoubleArray, singular: Double): DoubleArray? {
    val n = b.size
    if (n < 1 || n > 3) return null
    val a = Array(n) { g[it].copyOf() }
    val x = b.copyOf()
    for (col in 0 until n) {
        var piv = col
        for (r in col + 1 until n) {
            if (kotlin.math.abs(a[r][col]) > kotlin.math.abs(a[piv][col])) piv = r
        }
        if (kotlin.math.abs(a[piv][col]) < singular) return null
        if (piv != col) {
            val tr = a[piv]; a[piv] = a[col]; a[col] = tr
            val tb = x[piv]; x[piv] = x[col]; x[col] = tb
        }
        for (r in col + 1 until n) {
            val factor = a[r][col] / a[col][col]
            for (c in col until n) a[r][c] -= factor * a[col][c]
            x[r] -= factor * x[col]
        }
    }
    val out = DoubleArray(n)
    for (i in n - 1 downTo 0) {
        var s = x[i]
        for (c in i + 1 until n) s -= a[i][c] * out[c]
        out[i] = s / a[i][i]
    }
    return out
}

private fun gramDet(g: Array<DoubleArray>): Double = when (g.size) {
    1 -> g[0][0]
    2 -> g[0][0] * g[1][1] - g[0][1] * g[1][0]
    3 -> det3(g)
    else -> 0.0
}

private fun det3(g: Array<DoubleArray>): Double =
    g[0][0] * (g[1][1] * g[2][2] - g[1][2] * g[2][1]) -
        g[0][1] * (g[1][0] * g[2][2] - g[1][2] * g[2][0]) +
        g[0][2] * (g[1][0] * g[2][1] - g[1][1] * g[2][0])

private fun withColumn(g: Array<DoubleArray>, col: Int, b: DoubleArray): Array<DoubleArray> =
    Array(3) { r -> DoubleArray(3) { c -> if (c == col) b[r] else g[r][c] } }