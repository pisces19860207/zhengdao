// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百六十八批 · H1 红线回归：GJK 收敛判据/求解尺度归一。
// 984 §四 B10·P2：门框 1e-3 cm × 斜放杆 1000 cm（比值 3e5–1e6，宣称支持域内）
// 曾因长细单纯形被误判奇异、正确四点特征丢弃而在 3–6 轮提前 stuck，
// 把真实穿越读成 1.18e-4–3.54e-4 cm 分离。修后四框盒全部判相交（读数为 0）。
package com.example.zhengdao.baopu.state.geometry

import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GjkScaleNormalization1368Test {

    private fun frame(g: Double): List<Box> {
        val bar = max(g, g)
        return listOf(
            Box(Vec3(g / 2 + bar / 2, 0.0, 0.0), Vec3(bar / 2, g / 2 + bar, g / 2)),
            Box(Vec3(-(g / 2 + bar / 2), 0.0, 0.0), Vec3(bar / 2, g / 2 + bar, g / 2)),
            Box(Vec3(0.0, g / 2 + bar / 2, 0.0), Vec3(g / 2, bar / 2, g / 2)),
            Box(Vec3(0.0, -(g / 2 + bar / 2), 0.0), Vec3(g / 2, bar / 2, g / 2)),
        )
    }

    private fun obliquePole(g: Double, len: Double): Capsule {
        val dir = Vec3(g, g, 0.0).normalized()
        val half = len / 2
        return Capsule(dir * (-half), dir * half, 0.0)
    }

    private fun assertAllBarsHit(label: String, g: Double, len: Double) {
        val pole = obliquePole(g, len)
        for ((i, bar) in frame(g).withIndex()) {
            val r = Gjk.distance(pole, bar)
            assertTrue("[$label] bar$i 斜放杆与门框盒真实穿越必须判相交：$r", r.intersecting)
            assertEquals("[$label] bar$i 相交读数归零", 0.0, r.distanceCm, 0.0)
            assertEquals("[$label] bar$i 确定性", r, Gjk.distance(pole, bar))
            assertTrue("[$label] bar$i 迭代不超上限", r.iterations <= 64)
        }
    }

    @Test
    fun B10_3e5斜放杆四框盒全部判相交_不再漏检() {
        assertAllBarsHit("B10", 0.001, 1000.0)
    }

    @Test
    fun 比值扫描_1e5到1e6四档全部判相交() {
        for (ratio in listOf(1e5, 2e5, 5e5, 1e6)) {
            assertAllBarsHit("ratio=$ratio", 1000.0 / ratio, 1000.0)
        }
    }

    @Test
    fun 绝对尺度扫描_k0点01到100同构型判定一致且漏检量归零() {
        for (k in listOf(0.01, 0.1, 1.0, 10.0, 100.0)) {
            assertAllBarsHit("k=$k", 0.001 * k, 1000.0 * k)
        }
    }
}