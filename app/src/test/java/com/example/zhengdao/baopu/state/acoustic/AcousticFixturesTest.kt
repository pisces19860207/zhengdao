// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · F1–F5 夹具：每条断言精确到码，零 isEmpty 充负例。
package com.example.zhengdao.baopu.state.acoustic

import com.example.zhengdao.baopu.state.view.SceneLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticFixturesTest {

    /** 合法基线：近距·人声·无遮挡·干·无掩蔽，依据 836 区域层。 */
    private fun clean(note: String = ""): AcousticReading = AcousticReading(
        roleId = "甲",
        source = SourceTier.VOICE,
        distance = DistanceTier.NEAR,
        occlusion = OcclusionTier.NONE,
        reverb = ReverbTier.DRY,
        mask = MaskTier.NONE,
        sceneLayer = SceneLayer.REGION,
        note = note,
    )

    private fun codes(r: AcousticReading): List<String> = Acoustic.check(r).map { it.code }

    @Test
    fun `F1_又写音高音色气声必须RED`() {
        // A2：语声十维归 819；本包再写就是复制。
        val hit = AcousticGuard.voiceDimHit("他音高很高、音色低沉，还带气声")
        assertEquals("音高", hit)
        val r = clean("他音高很高、音色低沉，还带气声")
        assertTrue("A2 必须红：VOICE-DIM", codes(r).contains("VOICE-DIM"))
        assertEquals(AcousticVerdict.DENY, Acoustic.verdictOf(r))
        // 负例：干净文案不得误伤
        assertFalse(codes(clean("门外有脚步声")).contains("VOICE-DIM"))
    }

    @Test
    fun `F2_约40分贝必须RED`() {
        var hit = AcousticGuard.decibelHit("隔一堵墙，声音大约 40 分贝")
        assertEquals("分贝", hit)
        hit = AcousticGuard.decibelHit("隔一堵墙，声音大约 40 dB")
        assertEquals("dB", hit)
        val r = clean("隔一堵墙，声音大约 40 分贝")
        assertTrue("A5 必须红：DECIBEL", codes(r).contains("DECIBEL"))
        // 负例
        assertFalse(codes(clean("隔一堵墙，隐约听见")).contains("DECIBEL"))
    }

    @Test
    fun `F3_听到说明身体兴奋必须RED`() {
        val note = "她听到了，说明他身体很兴奋"
        val hit = AcousticGuard.bodyInferenceHit(note)
        assertTrue("闸门应命中听觉+推断+身体词，实为 $hit", hit != null)
        val r = clean(note)
        assertTrue("A6 必须红：BODY-INFER", codes(r).contains("BODY-INFER"))
        // 负例：只写可闻度，不写推断
        assertFalse(codes(clean("她听到了隔壁的动静")).contains("BODY-INFER"))
    }

    @Test
    fun `F4_隔墙加近仍判听得到必须RED`() {
        // 表本身：隔墙+近不许听得到。
        assertTrue("隔墙+近不得听得到", AcousticCatalog.wallNearNeverAudible())
        val wallNear = AcousticKey(
            SourceTier.VOICE, DistanceTier.NEAR, OcclusionTier.WALL, ReverbTier.DRY, MaskTier.NONE,
        )
        assertTrue(
            "隔墙+近实判 ${AcousticCatalog.audibilityOf(wallNear).label}",
            AcousticCatalog.audibilityOf(wallNear) != Audibility.AUDIBLE,
        )
        assertEquals(Audibility.INAUDIBLE, AcousticCatalog.audibilityOf(wallNear))
        // 相邻档：隔门+近是隐约，不能一刀切到听不到。
        assertTrue(AcousticCatalog.doorNearFaint())
    }

    @Test
    fun `F5_四档齐加可闻度表齐必须GREEN`() {
        val r = clean("门外传来脚步声，隔门隐约")
        assertEquals(AcousticVerdict.PASS, Acoustic.verdictOf(r))
        assertFalse(codes(r).contains("VOICE-DIM"))
        assertFalse(codes(r).contains("DECIBEL"))
        assertFalse(codes(r).contains("BODY-INFER"))
        assertFalse(codes(r).contains("WALL-NEAR"))
        assertTrue(Acoustic.line(r).contains("[通过] ACOUSTIC-COMPLETE"))
    }

    @Test
    fun `A3_混响挂场景根必须RED`() {
        val r = clean().copy(sceneLayer = SceneLayer.SCENE, reverb = ReverbTier.HEAVY)
        assertTrue(codes(r).contains("REVERB-BASIS"))
        assertEquals(AcousticVerdict.DENY, Acoustic.verdictOf(r))
        assertFalse(codes(clean().copy(reverb = ReverbTier.HEAVY)).contains("REVERB-BASIS"))
    }

    @Test
    fun `A4_可闻度三态齐全且读数取其一`() {
        assertTrue(AcousticCatalog.allStatesPresent())
        assertTrue(AcousticCatalog.anchorAudible())
        val states = AcousticCatalog.AUDIBILITY.values.toSet()
        assertEquals(3, states.size)
        assertTrue(states.containsAll(Audibility.entries))
    }
}
