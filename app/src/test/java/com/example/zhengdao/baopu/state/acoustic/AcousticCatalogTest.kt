// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 可闻度表结构测试：全组合覆盖、三态齐、遮挡优先、纯查表确定性。
package com.example.zhengdao.baopu.state.acoustic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticCatalogTest {

    @Test
    fun `表_324项全覆盖无缺键`() {
        val expected = SourceTier.COUNT * DistanceTier.COUNT * OcclusionTier.COUNT *
            ReverbTier.COUNT * MaskTier.COUNT
        assertEquals(324, expected)
        assertEquals(expected, AcousticCatalog.size)
        assertEquals(expected, AcousticCatalog.AUDIBILITY.keys.toSet().size)
        // 穷举五维，一个键都不许缺
        for (s in AcousticCatalog.SOURCES) {
            for (d in AcousticCatalog.DISTANCES) {
                for (o in AcousticCatalog.OCCLUSIONS) {
                    for (rv in AcousticCatalog.REVERBS) {
                        for (m in AcousticCatalog.MASKS) {
                            assertTrue(
                                AcousticKey(s, d, o, rv, m).line(),
                                AcousticCatalog.AUDIBILITY.containsKey(AcousticKey(s, d, o, rv, m)),
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `表_三态都在且分布合理`() {
        val states = AcousticCatalog.AUDIBILITY.values
        // 三态必须真的各有实例：任一态的计数为 0 就红。
        assertEquals(3, states.toSet().size)
        assertEquals(true, states.any { it == Audibility.AUDIBLE })
        assertTrue(states.count { it == Audibility.AUDIBLE } > 0)
        assertTrue(states.any { it == Audibility.FAINT })
        assertTrue(states.any { it == Audibility.INAUDIBLE })
        assertTrue(AcousticCatalog.anchorAudible())
    }

    @Test
    fun `表_遮挡优先于距离_隔墙全近距不听到`() {
        // F4 的表级锁：把遮挡维度拿掉/改坏，这条必红。
        assertTrue(AcousticCatalog.wallNearNeverAudible())
        for (s in AcousticCatalog.SOURCES) {
            for (rv in AcousticCatalog.REVERBS) {
                for (m in AcousticCatalog.MASKS) {
                    val got = AcousticCatalog.audibilityOf(
                        AcousticKey(s, DistanceTier.NEAR, OcclusionTier.WALL, rv, m),
                    )
                    assertFalse("隔墙近距不得听得到：$s/$rv/$m 实为 ${got.label}", got == Audibility.AUDIBLE)
                }
            }
        }
    }

    @Test
    fun `表_隔门近距隐约_无遮挡远距不听到`() {
        assertTrue(AcousticCatalog.doorNearFaint())
        for (s in AcousticCatalog.SOURCES) {
            assertEquals(
                Audibility.FAINT,
                AcousticCatalog.audibilityOf(
                    AcousticKey(s, DistanceTier.NEAR, OcclusionTier.DOOR, ReverbTier.DRY, MaskTier.NONE),
                ),
            )
            assertEquals(
                Audibility.INAUDIBLE,
                AcousticCatalog.audibilityOf(
                    AcousticKey(s, DistanceTier.FAR, OcclusionTier.NONE, ReverbTier.DRY, MaskTier.NONE),
                ),
            )
        }
    }

    @Test
    fun `表_纯查表确定性_同键两读逐字一致`() {
        val key = AcousticKey(
            SourceTier.LIQUID, DistanceTier.MID, OcclusionTier.DOOR, ReverbTier.DRY, MaskTier.PARTIAL,
        )
        val a = AcousticCatalog.audibilityOf(key)
        val b = AcousticCatalog.audibilityOf(key)
        assertEquals(a, b)
        assertEquals(a, AcousticCatalog.AUDIBILITY[key])
    }

    @Test
    fun `表_声源不加权_四类声源同条件可闻度一致`() {
        // A2/A5：声源只分类不加权——把人声判得更响就是声学仿真入口。
        val base = AcousticCatalog.audibilityOf(
            AcousticKey(SourceTier.VOICE, DistanceTier.MID, OcclusionTier.NONE, ReverbTier.DRY, MaskTier.NONE),
        )
        for (s in AcousticCatalog.SOURCES) {
            assertEquals(
                "声源 $s 不应改变可闻度",
                base,
                AcousticCatalog.audibilityOf(
                    AcousticKey(s, DistanceTier.MID, OcclusionTier.NONE, ReverbTier.DRY, MaskTier.NONE),
                ),
            )
        }
    }
}
