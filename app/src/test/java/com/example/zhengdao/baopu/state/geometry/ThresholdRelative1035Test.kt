// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零三十五批 · 体积/退化阈值相对化的 10+ 例三档对比夹具。
// 本文件只「读」判定结论（EPA status / 初始四面体来源 / 深度 raw bits），
// 不改任何生产阈值；前/后两张表由同一份代码在改前与改后各跑一次得到。
package com.example.zhengdao.baopu.state.geometry

import org.junit.Assert.assertEquals
import org.junit.Test

class ThresholdRelative1035Test {

    private data class Case(
        val id: String,
        val tier: String,
        val tag: String,
        val a: ConvexShape,
        val b: ConvexShape,
    )

    private fun spherePair(s: Double) =
        Sphere(Vec3.ZERO, s) to Sphere(Vec3(1.5 * s, 0.0, 0.0), s)

    private fun platePair(t: Double) =
        Box(Vec3.ZERO, Vec3(1.0, 1.0, t / 2.0)) to
            Box(Vec3(0.0, 0.0, t / 2.0), Vec3(1.0, 1.0, t / 2.0))

    private fun case(id: String, tier: String, tag: String, p: Pair<out ConvexShape, out ConvexShape>) =
        Case(id, tier, tag, p.first, p.second)

    /** 12 例：极小 3、正常 6、极大 3；其中两例薄板覆盖已知尺度敏感对。 */
    private val cases: List<Case> = listOf(
        case("C01", "极小", "球 s=1e-6 重叠", spherePair(1e-6)),
        case("C02", "极小", "球 s=1e-4 重叠", spherePair(1e-4)),
        case("C03", "极小", "球 s=1e-3 重叠", spherePair(1e-3)),
        case("C04", "正常", "球 s=0.1 重叠", spherePair(0.1)),
        case("C05", "正常", "球 s=1 重叠", spherePair(1.0)),
        case("C06", "正常", "球 s=10 重叠", spherePair(10.0)),
        case("C07", "正常", "球 s=30 重叠", spherePair(30.0)),
        case("C08", "正常", "薄板 t=1e-3", platePair(1e-3)),
        case("C09", "正常", "薄板 t=1e-12", platePair(1e-12)),
        case("C10", "极大", "球 s=100 重叠", spherePair(100.0)),
        case("C11", "极大", "球 s=1e3 重叠", spherePair(1e3)),
        case("C12", "极大", "球 s=1e4 重叠", spherePair(1e4)),
    )

    /** 改前（绝对 1e-12）与改后（相对 max(1e-12, VOL_REL·L³)）实测逐例相同，钉死在这里。 */
    private val pinnedStatus = mapOf(
        "C01" to "Degenerate",
        "C02" to "Degenerate",
        "C03" to "Success",
        "C04" to "Success",
        "C05" to "Success",
        "C06" to "Success",
        "C07" to "Success",
        "C08" to "Success",
        "C09" to "Degenerate",
        "C10" to "Success",
        "C11" to "Success",
        "C12" to "Success",
    )

    private fun row(c: Case): String {
        val r = Epa.penetration(c.a, c.b)
        val trace = Epa.initialTetraTrace(c.a, c.b)
        val status = r?.status?.name ?: "null"
        val depth = r?.let { it.depthCm.toRawBits().toString(16).padStart(16, '0') } ?: "null"
        return "${c.id}|${c.tier}|${c.tag}|$status|${trace.source.name}|$depth"
    }

    @Test
    fun 打印改前改后结论表() {
        println("CASE1035 id|tier|tag|epaStatus|tetra|depthBits")
        for (c in cases) println("CASE1035 ${row(c)}")
        assertEquals(12, cases.size)
    }

    @Test
    fun 结论不变_十二例逐例钉死() {
        assertEquals(12, pinnedStatus.size)
        for (c in cases) {
            val r = Epa.penetration(c.a, c.b)
            assertEquals("${c.id} ${c.tag} 退化结论不得随阈值口径改变", pinnedStatus[c.id], r?.status?.name ?: "null")
        }
    }

    /**
     * 849 按 839「退化保护沿用 1 cm 兜底、不引入第二地板」去掉 VOL_ABS_FLOOR：
     * 体积阈改为纯相对 VOL_REL·L³（VOL_REL=1e-20，实测保住 915 r=50 近贴对锚点），
     * L<1 cm 时仍由 pairScaleLen 兜底为 1 cm ⇒ 极小形体阈 1e-20；12 例结论逐例不变。
     */
    @Test
    fun 体积下限_纯相对L3无第二地板() {
        val tiny = Sphere(Vec3.ZERO, 1e-6)
        assertEquals(1.0, pairScaleLen(tiny, tiny), 0.0)
        assertEquals("极小形体：仅 1 cm 标尺兜底，无第二绝对地板", 1e-20, volumeFloor(tiny, tiny), 0.0)

        // 两枚等球，L = 4√3·r；取 r = 30/(4√3) ⇒ L=30 cm。
        val r30 = 30.0 / (4.0 * kotlin.math.sqrt(3.0))
        val s30 = Sphere(Vec3.ZERO, r30)
        assertEquals(30.0, pairScaleLen(s30, s30), 1e-9)
        assertEquals("工作尺度 L=30cm ⇒ VOL_REL·L³", 2.7e-16, volumeFloor(s30, s30), 1e-27)

        // 尺度不变性：L 放大 100 倍 ⇒ 体积阈按 L³ 放大 1e6 倍。
        val r3000 = 3000.0 / (4.0 * kotlin.math.sqrt(3.0))
        val s3000 = Sphere(Vec3.ZERO, r3000)
        assertEquals(2.7e-10, volumeFloor(s3000, s3000), 1e-20)
    }
}
