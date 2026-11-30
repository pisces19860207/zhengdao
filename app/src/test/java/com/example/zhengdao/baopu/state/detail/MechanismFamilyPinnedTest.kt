// 962-CD 补充门禁（蓝总管验收时加）：四类条目「哪条归哪族」逐条钉死
//
// 为什么要加：我把「否认」的族从 DEFENSE 改成 COPING，`MechanismCatalogTest` 4 例仍全绿 ——
// 它只断言「四类齐＋每类非空＋同族名字不重复＋三段非空」，**没有断言任何一条的归属**。
// 也就是说 19 条机制可以被静默换族（「否认」变成 coping 也没人喊），而「四类各含什么」
// 恰恰是这张表的内容本身。
//
// 本文件只做一件事：把 4 族 19 条的名字逐条写成期望集合 —— 任何一条被换族/改名/增删，本用例必红。
package com.example.zhengdao.baopu.state.detail

import org.junit.Assert.assertEquals
import org.junit.Test

class MechanismFamilyPinnedTest {

    /** 照 PsychMechanisms.kt 的 MechanismCatalog 原文抄写的族→名映射（19 条）。 */
    private val expected: Map<MechanismFamily, Set<String>> = mapOf(
        MechanismFamily.DEFENSE to setOf("否认", "合理化", "投射", "回避", "幽默化解", "攻击性转移"),
        MechanismFamily.BIAS to setOf("首因", "近因", "确认", "沉没成本", "可得性"),
        MechanismFamily.COPING to setOf("直面", "回避", "求助", "转移", "自我伤害"),
        MechanismFamily.RELATIONAL_PATTERN to setOf("追—逃", "控制—顺从", "理想化—贬低"),
    )

    @Test
    fun `四类条目归属逐条钉死_共19条`() {
        assertEquals("族数应为 4", 4, MechanismFamily.entries.size)
        assertEquals("条目总数应为 19", 19, MechanismCatalog.entries.size)
        for (family in MechanismFamily.entries) {
            val actual = MechanismCatalog.of(family).map { it.name }.toSet()
            assertEquals(
                "族 $family 的条目集合被改动",
                expected.getValue(family),
                actual,
            )
        }
        // 反向：逐 (族, 名) 对比较 —— 注意名字可以跨族重名（「回避」在 DEFENSE 与 COPING 各有一条，
        // 语义不同：防御性回避 vs 应对式回避），所以反向必须比「对」而不是「名→族」。
        val actualPairs = MechanismCatalog.entries.map { it.family to it.name }.toSet()
        val expectedPairs = expected.flatMap { (f, ns) -> ns.map { f to it } }.toSet()
        assertEquals("族×名对集合被改动", expectedPairs, actualPairs)
    }

    @Test
    fun `族内名字不重复且族与名组合唯一`() {
        val pairs = MechanismCatalog.entries.map { it.family to it.name }
        assertEquals("族×名组合必须唯一", pairs.size, pairs.toSet().size)
    }
}
