// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零九十七批 · G2／G4：容量结论的范围限缩四问（C7）。
// ① 覆盖哪些目标域 ② 是否缩小 ③ 缩到哪 ④ 为什么缩——每条都钉「改前没有／改后有」的区分。
package com.example.zhengdao.baopu.state.capacity

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapacityScopeLimitedTest {

    private fun claim(scope: Set<Place>?): CapacityClaim = CapacityClaim(
        quantity = "三人",
        allocation = "一人一间",
        scope = scope,
        period = "那一夜",
    )

    private fun anchored(token: String): SourceAnchor = SourceAnchor("原文写有「$token」", token)

    /** 规格原话「只算房间」的直译：范围只写了房间 ⇒ 另外五个去处必须被点名标成未判。 */
    @Test
    fun `C7_只算房间必须显式标出覆盖域与掉掉的去处`() {
        val result = CapacityRule.judge(claim(setOf(Place.ROOM)))

        // ① 本次判定覆盖哪些目标域
        assertEquals("覆盖域只剩房间", listOf("房间"), result.scopeCovered)
        // ② 是否缩小了范围
        assertTrue("只算房间＝范围被缩", result.scopeNarrowed)
        // ③ 缩小到什么范围：覆盖只剩房间，其余五个去处掉在外面
        assertEquals(
            "掉掉的正是另外五个去处",
            Place.entries.filter { it != Place.ROOM }.map { it.label },
            result.scopeDropped,
        )
        assertFalse("掉掉的域不许还算覆盖", "房间" in result.scopeDropped)
        // ④ 为什么缩
        assertTrue("原因必须写清未覆盖谁：${result.scopeLimitedReason}", result.scopeLimitedReason.contains("未覆盖"))
        assertTrue("原因必须点名只写了房间", result.scopeLimitedReason.contains("只写了房间"))

        // G4 出口：限缩必须在整行里带出来，否则输出层还是「默默限缩」
        assertTrue("出口缺限缩段：${result.line()}", result.line().contains("|限缩=覆盖房间／未判"))
        assertTrue("出口缺原因：${result.line()}", result.line().contains("|原因=" + result.scopeLimitedReason))
    }

    /** 六个去处全写齐 ⇒ 没缩，出口一个字都不许加（否则「限缩」二字会变成噪声）。 */
    @Test
    fun `C7_六处全写不算限缩且出口一个字不加`() {
        val result = CapacityRule.judge(claim(Place.entries.toSet()))

        assertFalse("全量写齐不算缩", result.scopeNarrowed)
        assertTrue("没缩就没有掉掉的域", result.scopeDropped.isEmpty())
        assertEquals("没缩就不许写原因", "", result.scopeLimitedReason)
        assertFalse("没缩就不许出现限缩段：${result.line()}", result.line().contains("限缩="))
    }

    /** 改前／改后能分开：同一个对象，四参构造（改前的形状）不带限缩段，补上三格（改后）立刻带出。 */
    @Test
    fun `C7_改前改后分开_四参构造仍是未限缩`() {
        // 改前：结论只有四格，构造点全用位置参数——现在照样编译，且不带限缩段。
        val legacy = CapacityResult(CapacityVerdict.UNKNOWN, emptyList(), emptyList(), "未给容量断言")
        assertFalse("四参构造＝未限缩", legacy.scopeNarrowed)
        assertFalse("四参构造的出口不许有限缩段：${legacy.line()}", legacy.line().contains("限缩="))

        // 改后：同一结论补上限缩三格，出口立刻多一段——两种输出分得开。
        val annotated = legacy.copy(
            scopeCovered = listOf("房间"),
            scopeDropped = listOf("客厅"),
            scopeLimitedReason = "只算房间",
        )
        assertTrue(annotated.scopeNarrowed)
        assertTrue(
            "改后出口必须带限缩段：${annotated.line()}",
            annotated.line().contains("|限缩=覆盖房间／未判客厅|原因=只算房间"),
        )
        assertTrue("改前改后两行必须不同", annotated.line() != legacy.line())
    }

    /** 三态里判矛盾／判支持两条主干也走同一处判定——不是只有「未知」才标。 */
    @Test
    fun `C7_矛盾与支持分支同样带限缩`() {
        val contradiction = CapacityRule.judge(
            claim(setOf(Place.ROOM)).copy(alternatives = listOf(ExcludedAlternative("一人一间", anchored("满")))),
        )
        assertEquals(CapacityVerdict.CONTRADICTION, contradiction.verdict)
        assertTrue("矛盾态也要标限缩", contradiction.scopeNarrowed)
        assertTrue(contradiction.line().contains("限缩="))

        val support = CapacityRule.judge(claim(setOf(Place.ROOM)).copy(confirmations = listOf(anchored("满"))))
        assertEquals(CapacityVerdict.SUPPORT, support.verdict)
        assertTrue("支持态也要标限缩", support.scopeNarrowed)
        assertTrue(support.line().contains("限缩="))
    }

    /** 四要素缺范围＝缺要素（判未知），不是「范围被缩小」，两件事不许混。 */
    @Test
    fun `C7_范围缺项走四要素缺_不算限缩`() {
        val result = CapacityRule.judge(claim(null))
        assertEquals(CapacityVerdict.UNKNOWN, result.verdict)
        assertEquals(listOf(CapacityFactor.SCOPE), result.missing)
        assertFalse("缺范围不等于范围被缩", result.scopeNarrowed)
        assertFalse(result.line().contains("限缩="))
    }

    /** 负例：缩了不给原因、没缩却写原因，两种都必须当场拒（C7「与原因」是硬条件）。 */
    @Test
    fun `C7_限缩与原因必须同进同出_否则构造即抛`() {
        val noReason = runCatching {
            CapacityResult(
                CapacityVerdict.UNKNOWN, emptyList(), emptyList(), "x",
                scopeDropped = listOf("客厅"),
            )
        }.exceptionOrNull()
        assertTrue("缩了没原因必须当场拒：$noReason", noReason is IllegalArgumentException)

        val reasonOnly = runCatching {
            CapacityResult(
                CapacityVerdict.UNKNOWN, emptyList(), emptyList(), "x",
                scopeLimitedReason = "随便写个原因",
            )
        }.exceptionOrNull()
        assertTrue("没缩却写原因必须当场拒：$reasonOnly", reasonOnly is IllegalArgumentException)

        val overlap = runCatching {
            CapacityResult(
                CapacityVerdict.UNKNOWN, emptyList(), emptyList(), "x",
                scopeCovered = listOf("房间"),
                scopeDropped = listOf("房间"),
                scopeLimitedReason = "同域既算覆盖又算掉",
            )
        }.exceptionOrNull()
        assertTrue("同域不许既覆盖又掉：$overlap", overlap is IllegalArgumentException)
    }
}
