// 956 补充门禁（蓝总管验收时加）：惯性查表逐格钉死
//
// 为什么要加：我做变异把 INERTIA_TABLE[0][0] 从 LOW 改成 HIGH，**全套测试仍全绿** ——
// 全仓没有任何测试调用 PhysicsCatalog.inertia(mass, volume)，而它是 956「惯性 3 档
// （质量×体积只读查表）」的唯一实现（唯一生产消费点 PhysicsReading.kt:43）。
// 一格可以静默改掉，就是「表驱动」没被钉住。
//
// 本文件只做一件事：把 4×4 全部 16 格逐格写成期望值 —— 任何一格被改，本用例必红。
package com.example.zhengdao.baopu.state.physics

import com.example.zhengdao.baopu.state.impact.MassTier
import org.junit.Assert.assertEquals
import org.junit.Test

class PhysicsInertiaTablePinned956Test {

    private class Vol(override val level: Int, override val label: String) : VolumePort

    private fun vol(level: Int): VolumePort = Vol(level, "体积档$level")

    /** 4 个质量档 × 4 个体积档 = 16 格，逐格期望（照 PhysicsCatalog.INERTIA_TABLE 原文抄写）。 */
    private val expected: Map<MassTier, List<InertiaTier>> = mapOf(
        MassTier.LIGHT to listOf(InertiaTier.LOW, InertiaTier.LOW, InertiaTier.MEDIUM, InertiaTier.MEDIUM),
        MassTier.MEDIUM to listOf(InertiaTier.LOW, InertiaTier.MEDIUM, InertiaTier.MEDIUM, InertiaTier.HIGH),
        MassTier.HEAVY to listOf(InertiaTier.MEDIUM, InertiaTier.MEDIUM, InertiaTier.HIGH, InertiaTier.HIGH),
        MassTier.OBJECT to listOf(InertiaTier.MEDIUM, InertiaTier.HIGH, InertiaTier.HIGH, InertiaTier.HIGH),
    )

    @Test
    fun `惯性查表_16 格逐格钉死`() {
        assertEquals("质量档应恰 4 档", 4, MassTier.entries.size)
        for (mass in MassTier.entries) {
            val row = expected.getValue(mass)
            assertEquals("体积档应恰 4 档", 4, row.size)
            for (level in 0..3) {
                assertEquals(
                    "质量=${mass.label}(level=${mass.level}) × 体积档$level 的惯性档被改动",
                    row[level],
                    PhysicsCatalog.inertia(mass, vol(level)),
                )
            }
        }
    }

    /** 表格的单调性：质量或体积任一变大，惯性档不许降低（只验单调，不验数值）。 */
    @Test
    fun `惯性查表_质量或体积变大时档位不降`() {
        for (mass in MassTier.entries) {
            for (level in 0..2) {
                assertEquals(
                    "同一质量下体积变大，惯性档不许降：mass=${mass.label} vol=$level→${level + 1}",
                    true,
                    PhysicsCatalog.inertia(mass, vol(level + 1)).level >=
                        PhysicsCatalog.inertia(mass, vol(level)).level,
                )
            }
        }
        val masses = MassTier.entries
        for (i in 0 until masses.size - 1) {
            for (level in 0..3) {
                assertEquals(
                    "质量变大时惯性档不许降：mass=${masses[i].label}→${masses[i + 1].label} vol=$level",
                    true,
                    PhysicsCatalog.inertia(masses[i + 1], vol(level)).level >=
                        PhysicsCatalog.inertia(masses[i], vol(level)).level,
                )
            }
        }
    }

    /** 体积档越界必须抛（表宽只有 4 格）。 */
    @Test
    fun `惯性查表_体积档越界必须拒`() {
        val thrown = runCatching { PhysicsCatalog.inertia(MassTier.LIGHT, vol(4)) }.exceptionOrNull()
        assertEquals(
            "体积档越界必须抛 IllegalArgumentException",
            true,
            thrown is IllegalArgumentException,
        )
    }
}
