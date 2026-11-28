// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百二十六批 · 七套枚举：闭集、档序连续、label 逐字、反查、默认方向。
package com.example.zhengdao.baopu.state.erect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReflexGradesTest {

    @Test
    fun `四类闭集_档序连续_label逐字`() {
        assertEquals(4, ReflexKind.COUNT)
        assertEquals(listOf("夜勃", "晨勃", "尿勃", "摩擦"), ReflexKind.entries.map { it.label })
        assertEquals((0..3).toList(), ReflexKind.entries.map { it.level })
        assertEquals(ReflexKind.BLADDER, ReflexKind.of(2))
        assertThrows(IllegalArgumentException::class.java) { ReflexKind.of(4) }
    }

    @Test
    fun `三档齐_频度时长察觉各闭集档序连续`() {
        assertEquals(listOf("少见", "时有", "常见"), FrequencyTier.entries.map { it.label })
        assertEquals(listOf("短暂", "中等", "较长"), DurationTier.entries.map { it.label })
        assertEquals(5, NoticedTier.COUNT)
        assertEquals((0..4).toList(), NoticedTier.entries.map { it.level })
        assertThrows(IllegalArgumentException::class.java) { DurationTier.of(3) }
    }

    @Test
    fun `消退三档闭集_尿勃排尿后消退在册`() {
        assertEquals(listOf("自行消退", "活动后消退", "排尿后消退"), ResolutionTier.entries.map { it.label })
        assertEquals(ResolutionTier.AFTER_VOID, ResolutionTier.of(2))
        assertThrows(IllegalArgumentException::class.java) { ResolutionTier.of(3) }
    }

    @Test
    fun `来源六值_缺来源按反射_只有性欲不算反射`() {
        assertEquals(6, ErectionSource.COUNT)
        assertEquals(
            listOf("性欲", "夜勃", "晨勃", "尿勃", "摩擦", "未指明"),
            ErectionSource.entries.map { it.label },
        )
        assertFalse(ErectionSource.SEXUAL.isReflexive())
        assertTrue(ErectionSource.UNSPECIFIED.isReflexive())
        ReflexKind.entries.forEach { k ->
            assertTrue(k.name + " 来源算反射", sourceOf(k).isReflexive())
        }
    }

    @Test
    fun `libido默认未证明_档序最小_不是有`() {
        assertEquals(4, LibidoTier.COUNT)
        assertEquals(0, LibidoTier.UNKNOWN.level)
        assertEquals("未证明", LibidoTier.UNKNOWN.label)
        assertEquals("未证明", LIBIDO_DEFAULT_LABEL)
        // 缺省不是「有」：默认档的 label 与 PRESENT 的 label 不同
        assertFalse(LibidoTier.UNKNOWN.label == LibidoTier.PRESENT.label)
        assertEquals(LibidoTier.UNKNOWN, LibidoTier.of(0))
        assertThrows(IllegalArgumentException::class.java) { LibidoTier.of(4) }
    }

    private fun sourceOf(kind: ReflexKind): ErectionSource = when (kind) {
        ReflexKind.NOCTURNAL -> ErectionSource.NOCTURNAL
        ReflexKind.MORNING -> ErectionSource.MORNING
        ReflexKind.BLADDER -> ErectionSource.BLADDER
        ReflexKind.FRICTION -> ErectionSource.FRICTION
    }
}
