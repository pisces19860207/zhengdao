// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百四十三批 · EPA 切线退化假深度（原点落在 Minkowski 边界）回归。
// 根因：相切时没有严格含原点的四面体；旧路径仍可能收下 GJK 非严格四点单纯形
// （裕度 -1e-12），EPA 随后把贴边/远侧面当最近面，吐出假深度（840 的 2.73 同源；
// 915 去掉扫描非严格兜底后，GJK_SIMPLEX 非严格分支仍可复现 >EPS 的假深度）。
// 处置（A 短路）：EPA 入口处确认无严格含原点四面体即按相切返回 depth=0＋法向，
// 法向取 GJK 最近支撑方向与终端单纯形平面法向候选中支撑值 h(n)=n·support_C(n) 最小者。
// 本文件锁：修前假深度、±1e-9/±1e-8/±1e-6 偏置扫描、横向/纵向相切、连续扫描、
// 法向 ±5°、退化线/点 812 fail-closed 契约。
package com.example.zhengdao.baopu.state.geometry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.acos

class EpaTangentTest {

    // 838 接触带（1 埃）与 EPA 入口带（10 埃）；测试侧独立常量，不复用 private 常量。
    private val epsContact = 1e-8
    private val contactDist = 1e-7

    private fun angleDeg(a: Vec3, b: Vec3): Double {
        val ua = a.normalized()
        val ub = b.normalized()
        return Math.toDegrees(acos(ua.dot(ub).coerceIn(-1.0, 1.0)))
    }

    /** 横向相切：两胶囊轴向共线 X，横向偏置 d = r1+r2 + gap（r1=r2=0.5）。 */
    private fun lateralPair(gap: Double): Pair<Capsule, Capsule> {
        val d = 1.0 + gap
        return Capsule(Vec3.ZERO, Vec3(2.0, 0.0, 0.0), 0.5) to
            Capsule(Vec3(0.0, d, 0.0), Vec3(2.0, d, 0.0), 0.5)
    }

    /** 纵向相切：两胶囊端对端共轴，端间距 = r1+r2 + gap（r1=r2=0.5）。 */
    private fun axialPair(gap: Double): Pair<Capsule, Capsule> {
        val start = 2.0 + 1.0 + gap
        return Capsule(Vec3.ZERO, Vec3(2.0, 0.0, 0.0), 0.5) to
            Capsule(Vec3(start, 0.0, 0.0), Vec3(start + 2.0, 0.0, 0.0), 0.5)
    }

    // ── 判据① 复现：修前假深度 → 修后 ≤ EPS（同一构型）────────────────────

    /**
     * 840 的 2.73 同源构型（横向偏置恰等于半径和）在 915 后走 NONE 退化，只锁零深度与法向；
     * 同源非严格 GJK 四点单纯形构型（843 扫查 idx=74）修前实测假深度 1.010269，
     * 修后必须 ≤ EPS_CONTACT 且法向与接触方向一致。
     */
    @Test
    fun 判据一_相切假深度同源构型_修后零深度且法向一致() {
        val (latA, latB) = lateralPair(0.0)
        val lat = Epa.penetration(latA, latB)
        assertNotNull("840 横向相切构型 EPA 不得返回 null", lat)
        assertTrue("横向相切深度须≤EPS_CONTACT: ${lat!!.depthCm}", lat.depthCm <= epsContact)
        assertEquals("相切是有效接触而非退化输入", KernelStatus.Success, lat.status)
        assertTrue("横向相切法向须≈+Y: ${lat.normal}", angleDeg(lat.normal, Vec3.UNIT_Y) <= 5.0)

        // 精确共线轴向/横向偏置 d=r1+r2，非对称旋转版（触发 GJK_SIMPLEX 非严格分支）
        val axis = Vec3(-0.5062945557497189, -0.5966275237347378, 0.6226567439130083)
        val perp = Vec3(-0.7019897901293227, -0.13423219898278196, -0.6994226557028564)
        val l1 = 0.15893054672002585
        val l2 = 0.896846682712484
        val r1 = 0.13731617675251265
        val r2 = 0.1976013256672565
        val shift = -0.05005019702080798
        val d = r1 + r2
        val off = perp * d
        val a = Capsule(Vec3.ZERO, axis * l1, r1)
        val b = Capsule(axis * shift + off, axis * (shift + l2) + off, r2)
        val gjk = Gjk.distance(a, b)
        val trace = Epa.initialTetraTrace(a, b)
        // 1368 合并后（GJK 收敛判据尺度归一）：该构型的 GJK 终态变了——直接判相交
        // （intersecting=true, distanceCm=0.0, iterations=23, simplex=4），initialTetra 因四面体
        // 体积不过 volumeFloor 给 NONE ⇒ 走 843 入口的**第一段**相切短路（tangentContact），
        // 不再走修前那条 GJK_SIMPLEX 非严格分支。
        assertTrue("1368 后 GJK 直接判接触", gjk.intersecting)
        assertEquals("1368 后 GJK 距离为 0", 0.0, gjk.distanceCm, 0.0)
        assertEquals(
            "1368 后该构型落在 NONE 相切短路（旧时是 GJK_SIMPLEX 非严格分支）",
            InitialTetraSource.NONE,
            trace.source,
        )
        assertTrue("NONE 短路不带初始四面体", trace.vertices.isEmpty())
        val e = Epa.penetration(a, b)
        assertNotNull("idx=74 相切构型 EPA 不得返回 null", e)
        assertTrue("修前此处为 1.010269 假深度，修后须≤EPS_CONTACT: ${e!!.depthCm}", e.depthCm <= epsContact)
        assertEquals(KernelStatus.Success, e.status)
        assertTrue("相切法向须与接触方向 ±5° 内: ${e.normal} vs $perp", angleDeg(e.normal, perp) <= 5.0)
        assertEquals("短路不改变迭代轮数口径", gjk.iterations, e.iterations)

        // 轴向相切简单构型（修前 NONE 返回 UNIT_Y，与 +X 接触方向差 90°）
        val (axA, axB) = axialPair(0.0)
        val ax = Epa.penetration(axA, axB)
        assertNotNull(ax)
        assertTrue("纵向相切深度须≤EPS_CONTACT: ${ax!!.depthCm}", ax.depthCm <= epsContact)
        assertEquals(KernelStatus.Success, ax.status)
        assertTrue("纵向相切法向须≈+X: ${ax.normal}", angleDeg(ax.normal, Vec3.UNIT_X) <= 5.0)
    }

    // ── 判据① 偏置扫描：d 取 {精确, ±1e-9, ±1e-8, ±1e-6}，横向/纵向都覆盖 ──

    @Test
    fun 判据一_相切偏置扫描_横向与纵向_深度单调且切线近零() {
        val cases: List<Triple<String, (Double) -> Pair<Capsule, Capsule>, Vec3>> = listOf(
            Triple("横向", { g: Double -> lateralPair(g) }, Vec3.UNIT_Y),
            Triple("纵向", { g: Double -> axialPair(g) }, Vec3.UNIT_X),
        )
        val gaps = listOf(1e-6, 1e-8, 1e-9, 0.0, -1e-9, -1e-8, -1e-6)
        for ((label, makePair, expectedNormal) in cases) {
            val depths = HashMap<Double, Double>()
            for (gap in gaps) {
                val (a, b) = makePair(gap)
                val r = Epa.penetration(a, b)
                if (gap > contactDist) {
                    assertNull("[$label] gap=$gap 超出入口带应判无穿透 null", r)
                    continue
                }
                assertNotNull("[$label] gap=$gap 入口带内不得返回 null", r)
                val d = r!!.depthCm
                assertTrue("[$label] gap=$gap 深度有限非负: $d", d.isFinite() && d >= 0.0)
                if (gap >= 0.0) {
                    assertTrue("[$label] gap=$gap 无穿透深度须≤EPS_CONTACT: $d", d <= epsContact)
                } else {
                    val expected = -gap
                    if (expected < epsContact) {
                        // 838 接触带内（1 埃）允许归零：纵向 -1e-9 走 NONE 相切短路 depth=0，
                        // 属接触带容差而非假深度；只要求不超过 EPS_CONTACT 且不低于零。
                        // 注意 -1e-8 的穿透量恰等于 EPS_CONTACT 边界，走下方近似断言（容差 1e-10），
                        // 否则 1.0000000045e-8 的 EPA 数值尾部会被 ≤ 边界误伤。
                        assertTrue(
                            "[$label] gap=$gap 接触带内深度应≤EPS_CONTACT: $d",
                            d >= 0.0 && d <= epsContact,
                        )
                    } else {
                        assertEquals("[$label] gap=$gap 深度≈穿透量", expected, d, maxOf(1e-10, 1e-3 * expected))
                    }
                }
                depths[gap] = d
            }
            assertTrue(
                "[$label] d<r1+r2 深度随穿透量增大: -1e-6=${depths[-1e-6]} -1e-8=${depths[-1e-8]} -1e-9=${depths[-1e-9]}",
                depths[-1e-6]!! > depths[-1e-8]!! && depths[-1e-8]!! > depths[-1e-9]!! &&
                    depths[-1e-9]!! >= depths[0.0]!!,
            )
            assertTrue("[$label] 精确相切深度≤EPS_CONTACT: ${depths[0.0]}", depths[0.0]!! <= epsContact)

            // 判据⑤：相切法向与接触方向一致（±5°）；近邻 ±1e-9 命中路径同口径
            for (g in listOf(0.0, -1e-9, 1e-9)) {
                val (a, b) = makePair(g)
                val e = Epa.penetration(a, b)
                assertNotNull("[$label] gap=$g 应给出读数", e)
                if (g == 0.0 || e!!.status == KernelStatus.Success) {
                    assertTrue(
                        "[$label] gap=$g 法向须与接触方向 ±5° 内: ${e!!.normal}",
                        angleDeg(e.normal, expectedNormal) <= 5.0,
                    )
                }
            }
        }
    }

    // ── 判据② 相切两侧连续：d 从 r1+r2-1e-8 扫到 +1e-8，深度无 >EPS 跳变 ──

    @Test
    fun 判据二_相切两侧连续扫描_深度不出现大于EPS的跳变() {
        val cases: List<Pair<String, (Double) -> Pair<Capsule, Capsule>>> = listOf(
            "横向" to { g: Double -> lateralPair(g) },
            "纵向" to { g: Double -> axialPair(g) },
        )
        for ((label, makePair) in cases) {
            var prev: Double? = null
            var prevGap = 0.0
            for (i in -20..20) {
                val gap = i * 5e-10
                val (a, b) = makePair(gap)
                val r = Epa.penetration(a, b)
                assertNotNull("[$label] 扫描 gap=$gap 入口带内不得返回 null", r)
                val d = r!!.depthCm
                assertTrue("[$label] gap=$gap 深度有限非负: $d", d.isFinite() && d >= 0.0)
                assertTrue(
                    "[$label] gap=$gap 深度不得超过解析穿透量＋EPS: $d",
                    d <= maxOf(0.0, -gap) + epsContact,
                )
                if (prev != null) {
                    assertTrue(
                        "[$label] gap $prevGap→$gap 深度跳变超过 EPS_CONTACT: $prev→$d",
                        abs(d - prev!!) <= epsContact,
                    )
                }
                prev = d
                prevGap = gap
            }
        }
    }

    // ── 判据③ 退化线/点仍符 812 fail-closed 契约 ────────────────────────────

    @Test
    fun 判据三_退化线点仍符812_fail_closed契约() {
        val plate = ConvexHull(
            listOf(
                Vec3(-1.0, -1.0, 0.0), Vec3(1.0, -1.0, 0.0),
                Vec3(1.0, 1.0, 0.0), Vec3(-1.0, 1.0, 0.0),
            ),
        )
        val cases = listOf(
            "退化点 同位" to (ConvexHull(listOf(Vec3(1.0, 1.0, 0.0))) to ConvexHull(listOf(Vec3(1.0, 1.0, 0.0)))),
            "退化线 共线重合" to (
                ConvexHull(listOf(Vec3(-1.0, 0.0, 0.0), Vec3.ZERO, Vec3(1.0, 0.0, 0.0))) to
                    ConvexHull(listOf(Vec3(-1.0, 0.0, 0.0), Vec3.ZERO, Vec3(1.0, 0.0, 0.0)))
                ),
            "共面 同平面重叠" to (plate to plate),
            "退化线 零半径胶囊交叉" to (
                Capsule(Vec3(-2.0, 0.0, 0.0), Vec3(2.0, 0.0, 0.0), 0.0) to
                    Capsule(Vec3(0.0, -2.0, 0.0), Vec3(0.0, 2.0, 0.0), 0.0)
                ),
        )
        for ((tag, p) in cases) {
            val gjk = Gjk.distance(p.first, p.second)
            val e = Epa.penetration(p.first, p.second)
            assertNotNull("[$tag] 不抛异常且显式给出读数", e)
            assertEquals("[$tag] GJK 仍判退化边界", KernelStatus.Degenerate, gjk.status)
            assertEquals("[$tag] EPA 不得被相切短路冒领为成功", KernelStatus.Degenerate, e!!.status)
            assertEquals("[$tag] 退化深度归零", 0.0, e.depthCm, 0.0)
            assertEquals("[$tag] 退化兜底法向 UNIT_Y 不变", Vec3.UNIT_Y, e.normal)
            assertEquals("[$tag] 迭代轮数沿用 GJK", gjk.iterations, e.iterations)
            assertTrue("[$tag] 退化原因须非空", e.reason?.isNotBlank() == true)
        }
    }
}