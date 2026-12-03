// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千零九十七批 · G3／G4：方位可达结论的范围限缩四问（C7）。
// ① 覆盖哪些目标域 ② 是否缩小 ③ 缩到哪 ④ 为什么缩——每条都钉「改前没有／改后有」。
package com.example.zhengdao.baopu.state.bearing

import com.example.zhengdao.baopu.state.form.BodyState
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.geometry.Environment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BearingScopeLimitedTest {

    private val body: BodyState by lazy { FormFixtures.state() }

    private val zone = "glans"

    private fun judged(subzone: String?): BearingVerdict {
        val out = BearingReach.judge(body, Environment(0.0, 0.0), zone, subzone, Bearing6.FRONT, DistanceTier.CONTACT)
        assertTrue("期望已判（七项齐），得 incomplete：$out", out is BearingOutcome.Judged)
        return (out as BearingOutcome.Judged).verdict
    }

    /** 请求子区、几何只判到区级 ⇒ 子区级整层没判，必须显式标出来（与 granularityReason 并列）。 */
    @Test
    fun `C7_请求子区但只判到区级必须标出未判的子区`() {
        val subzones = SubzoneSource.of(zone)
        assertTrue("夹具前提：$zone 必须有登记子区", subzones.isNotEmpty())
        val verdict = judged(subzones.first())

        // ① 本次判定覆盖哪些目标域
        assertEquals("覆盖域只有区级一格", listOf("$zone（区级）"), verdict.scopeCovered)
        // ② 是否缩小了范围
        assertTrue("请求子区却只判到区级＝范围被缩", verdict.scopeNarrowed)
        // ③ 缩小到什么范围：该区每个子区都没判到
        assertEquals("掉掉的正是该区全部子区", subzones, verdict.scopeDropped)
        // ④ 为什么缩
        assertTrue("原因须点名请求的子区：${verdict.scopeLimitedReason}", verdict.scopeLimitedReason.contains(subzones.first()))
        assertTrue("原因须说明只判到区级", verdict.scopeLimitedReason.contains("只判到区级"))

        // 并列不顶替：granularityReason 仍在，也没被改写
        assertTrue("granularityReason 必须照旧在场", verdict.granularityReason.contains("子区级几何不在本单"))
        assertTrue("granularityReason 不许被限缩原因顶掉", verdict.granularityReason != verdict.scopeLimitedReason)

        // G4 出口：本包结论没有整行快照，限缩回显单列一条，未缩时为空串
        val line = verdict.scopeLimitedLine()
        assertTrue("出口缺限缩段：$line", line.startsWith("限缩=覆盖$zone（区级）／未判"))
        assertTrue("出口缺原因：$line", line.contains("|原因=" + verdict.scopeLimitedReason))
    }

    /** 没请求子区 ⇒ 区级就是这一轴的全量，不算限缩，出口必须是空串。 */
    @Test
    fun `C7_没请求子区不算限缩_出口空串`() {
        val verdict = judged(null)

        assertFalse("区级判定已判完这一轴", verdict.scopeNarrowed)
        assertTrue(verdict.scopeDropped.isEmpty())
        assertEquals("没缩就不许写原因", "", verdict.scopeLimitedReason)
        assertEquals("没缩时出口一个字都不加", "", verdict.scopeLimitedLine())
    }

    /** 改前／改后能分开：同一条结论，补上限缩三格后出口从空串变成一段。 */
    @Test
    fun `C7_改前改后分开_补三格前后出口不同`() {
        val before = judged(null)
        val after = before.copy(
            scopeCovered = listOf("$zone（区级）"),
            scopeDropped = SubzoneSource.of(zone),
            scopeLimitedReason = "请求子区，但几何只判到区级",
        )

        assertEquals("改前出口为空", "", before.scopeLimitedLine())
        assertFalse("改前出口不含限缩", before.scopeLimitedLine().contains("限缩="))
        assertTrue("改后出口有内容", after.scopeLimitedLine().isNotEmpty())
        assertTrue("改后出口含限缩段", after.scopeLimitedLine().startsWith("限缩=覆盖"))
    }

    /** 负例：缩了不给原因、没缩却写原因，两种都必须当场拒。 */
    @Test
    fun `C7_限缩与原因必须同进同出_否则构造即抛`() {
        val base = judged(null)

        val noReason = runCatching { base.copy(scopeDropped = listOf("apex")) }.exceptionOrNull()
        assertTrue("缩了没原因必须当场拒：$noReason", noReason is IllegalArgumentException)

        val reasonOnly = runCatching { base.copy(scopeLimitedReason = "随便写个原因") }.exceptionOrNull()
        assertTrue("没缩却写原因必须当场拒：$reasonOnly", reasonOnly is IllegalArgumentException)
    }
}
