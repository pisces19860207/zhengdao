// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.wording

import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 文字口径闸迁址后的行为锁（1144 打回选项①）。
 *
 * 三道闸从 `state/bodyparts/BodyPartGuard` 提到本包，**判据一条不改**：
 * 这里逐条喂正例与负例（只写正例的判据把红分支删掉照样全绿，等于没判），
 * 并钉住「部位侧的转发与闸本体同源」——改闸，转发跟着改，不是两份表。
 */
class WordingGateTest {

    // ── 判据③ 长度／面积／百分比 ────────────────────────────────────────────

    @Test
    fun `度量_干净措辞不咬`() {
        listOf("肩胛骨内侧缘清晰", "浅于肤色", "雨停后土路发白", "板车走不了").forEach { ok ->
            assertNull("不该咬：$ok", WordingGate.measureHit(ok))
        }
    }

    @Test
    fun `度量_长度与比例都咬`() {
        listOf("约三厘米宽", "7cm", "12mm", "1 inch", "三十五百分比", "占三成平方").forEach { bad ->
            assertTrue("该咬：$bad", WordingGate.measureHit(bad) != null)
        }
    }

    @Test
    fun `度量_英文单词里的mm不算单位`() {
        // 805 的老坑：Symmetry 里的 mm 曾被误判成毫米，一次假红。
        assertNull("Symmetry 不是单位", WordingGate.measureHit("Symmetry"))
        assertTrue("跟着数字的才算", WordingGate.measureHit("约7mm宽") != null)
    }

    @Test
    fun `度量_拒绝函数抛且报的是本条闸`() {
        val e = runCatching { WordingGate.rejectMeasures("约三厘米宽") }.exceptionOrNull()
        assertTrue("必须抛", e is IllegalArgumentException)
        assertTrue("消息须以度量闸开头：${e?.message}", e!!.message!!.startsWith(WordingGate.MEASURE_REJECT))
        assertTrue("消息须点名命中词", e.message!!.contains("命中"))
        // 负例：干净文本不抛。
        WordingGate.rejectMeasures("肩胛骨内侧缘清晰")
    }

    // ── 判据④ 绝对色号 ──────────────────────────────────────────────────────

    @Test
    fun `色号_三位以上十六进制才算`() {
        assertTrue(WordingGate.hasColorHex("肤色 #A1B2C3"))
        assertTrue(WordingGate.hasColorHex("#abc"))
        assertFalse("两位不算色号", WordingGate.hasColorHex("#ab"))
        assertFalse("相对色不算绝对色号", WordingGate.hasColorHex("浅于肤色"))
    }

    @Test
    fun `色号_拒绝函数抛且报的是本条闸`() {
        val e = runCatching { WordingGate.rejectAbsoluteColor("肤色 #A1B2C3") }.exceptionOrNull()
        assertTrue("必须抛", e is IllegalArgumentException)
        assertTrue(e!!.message!!.startsWith(WordingGate.COLOR_REJECT))
        WordingGate.rejectAbsoluteColor("浅于肤色")
    }

    // ── 边界③ 诊断词 ────────────────────────────────────────────────────────

    @Test
    fun `诊断词_逐个点名且干净文本为空`() {
        assertEquals(listOf("异常"), WordingGate.diagnosisHits("疑似异常"))
        assertTrue(WordingGate.diagnosisHits("建议就医").contains("就医"))
        assertEquals(emptyList<String>(), WordingGate.diagnosisHits("肩胛骨内侧缘清晰"))
    }

    @Test
    fun `诊断词_拒绝函数抛且报的是本条闸`() {
        val e = runCatching { WordingGate.rejectDiagnosis("疑似异常") }.exceptionOrNull()
        assertTrue("必须抛", e is IllegalArgumentException)
        assertTrue(e!!.message!!.startsWith(WordingGate.DIAGNOSIS_REJECT))
        assertTrue("消息须点名命中词", e.message!!.contains("异常"))
        WordingGate.rejectDiagnosis("肩胛骨内侧缘清晰")
    }

    // ── 部位侧转发与本体同源 ────────────────────────────────────────────────

    @Test
    fun `转发层_与闸本体同源不是第二份`() {
        assertEquals(WordingGate.MEASURE_REJECT, BodyPartGuard.MEASURE_REJECT)
        assertEquals(WordingGate.COLOR_REJECT, BodyPartGuard.COLOR_REJECT)
        assertEquals(WordingGate.DIAGNOSIS_REJECT, BodyPartGuard.DIAGNOSIS_REJECT)
        assertEquals(WordingGate.measureHit("7cm"), BodyPartGuard.measureHit("7cm"))
        assertEquals(WordingGate.hasColorHex("#abc"), BodyPartGuard.hasColorHex("#abc"))
        assertEquals(WordingGate.diagnosisHits("疑似异常"), BodyPartGuard.diagnosisHits("疑似异常"))
    }
}
