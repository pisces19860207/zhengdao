// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第八百九十二批 · 推演引擎：蓝总管 2026-12-15 20:00 两问裁定的**落账测试**。
//
// 裁定①：④ 只收档，不调 655/686 的连续几何入口 —— 源码闸四（本节）钉住"本包不出现几何入口"。
// 裁定②：726 进六步（④ 子部件位，合入前空着）、749 不进 —— 测试钉住"每拍都标缺项、
//        缺项不算调用、拒收的拍也照标、trace 里能读出 absent(pending:726/749)"。
package com.example.zhengdao.baopu.state.simulate

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

internal class SimRulingTest {

    private val pkg = "src/main/java/com/example/zhengdao/baopu/state/simulate"

    /** 去掉注释（行注释＋块注释）：注释里写"Vec3"是说明，不是用法。 */
    private fun code(): Map<String, String> {
        val dir = SrcRoots.find(pkg)
        val files = dir.listFiles { f: File -> f.isFile && f.name.endsWith(".kt") }!!.sortedBy { it.name }
        return files.associate { f ->
            val noBlock = f.readText().replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
            f.name to noBlock.lines().joinToString("\n") { line ->
                val at = line.indexOf("//")
                if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
            }
        }
    }

    // ── 裁定① ④ 只收档，不调连续几何 ──────────────────────────────────

    @Test
    fun `裁定一_本包不出现几何入口_也不 import 几何内核`() {
        val banned = listOf("Vec3", "Vec3d", "GeometryKernel", "geometry.Vec", "DoubleArray", "Quaternion")
        code().forEach { (name, text) ->
            banned.forEach { hit ->
                assertFalse(name + " 调了连续几何入口：" + hit, text.contains(hit))
            }
        }
    }

    @Test
    fun `裁定一_第④步只从档收值_不自己解几何`() {
        val step = code().getValue("SimStep.kt")
        val start = step.indexOf("private fun stagePose(")
        val end = step.indexOf("private fun stageCausal(")
        assertTrue("找不到 ④ 的位置", start in 0 until end)
        val body = step.substring(start, end)
        // 读的是档（PoseTick 的字段），落的是档（SimLevel）；不出现"解/算/积分"这类入口
        listOf("solve", "integrate", "interpolate", "Vec", "Float", "toDouble").forEach {
            assertFalse("④ 里出现了求解动作：" + it, body.contains(it))
        }
        assertTrue("④ 该调 727 的矩阵", body.contains("SimParts.impactCell("))
    }

    // ── 裁定② 726/749 的缺项标注 ─────────────────────────────────────

    @Test
    fun `裁定二_缺项表就是裁定原文_726在④步_749不进六步`() {
        val sway = SimPending.SWAY_726
        val limit = SimPending.LIMIT_749
        assertEquals("726", sway.code)
        assertTrue("726 必须落在第④步", sway.slot.contains("第④步"))
        assertEquals("749", limit.code)
        assertTrue("749 必须写明不进六步", limit.slot.contains("不进六步"))
        assertEquals("缺项表只许有这两条（合入一件就删一行）", 2, SimPending.ALL.size)
    }

    @Test
    fun `裁定二_每一拍都标缺项_连拒绝的拍也标`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        assertEquals(3, done.trace.steps.size)
        done.trace.steps.forEach { step ->
            assertEquals("拍" + step.beat + " 少了缺项行", 2, step.pending.size)
        }
        // 超限拒收：一拍都没走，所以没有拍要标——拒收时不造假拍
        val refused = SimEngine.advance(SimScenarios.start(), List(7) { SimBeat() })
        assertTrue(refused is SimRun.Refused)
        assertEquals(0, refused.trace.steps.size)
        assertEquals("没走拍就没有缺项账", 0, refused.trace.pendingTotal())
    }

    @Test
    fun `裁定二_拍到一半判红_已走过的拍照样带缺项`() {
        val beats = listOf(
            SimBeat(env = SimScenarios.HOT_ENV, thermo = SimScenarios.thermoHot()),
            SimBeat(thermo = SimScenarios.thermoHot(steps = 3)), // 步长不为 1 ⇒ 730 判红
        )
        val run = SimEngine.advance(SimScenarios.start(), beats)
        assertTrue(run is SimRun.Refused)
        val partial = run.trace
        assertEquals("红的那一拍也要落账", 2, partial.steps.size)
        partial.steps.forEach { step -> assertEquals("拍" + step.beat + " 少了缺项行", 2, step.pending.size) }
    }

    @Test
    fun `裁定二_缺项不算调用_调件数一个不多`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        // 三拍里每拍六件真调（③ 是两件）＝ 12，缺项若不老实地算成调用，这个数会变大
        assertEquals(12, done.trace.calledTotal())
        done.trace.steps.forEach { step -> assertTrue(step.calledCount() <= 7) }
    }

    @Test
    fun `裁定二_缺项不占阶段行_726不冒充已调`() {
        val done = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        val parts = done.trace.steps.first().stages.map { it.part }
        assertFalse("726 没合，不许出现在阶段行里", parts.any { it.contains("726") })
        assertFalse("749 不进六步，更不该有阶段行", parts.any { it.contains("749") })
        // 892 时是七行（六步，③ 占两行）；1347 补第⑤段「阴茎状态」后八行，1357 补第⑥段「体表与整体状态推进」后九行（见 SimEngineTest.kt:37-38）。
        assertEquals("阶段行是九行（八段，③ 占两行）", 9, parts.size)
    }

    @Test
    fun `裁定二_trace里能读出absent记号_且两次一致`() {
        val a = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        val b = SimEngine.advance(SimScenarios.start(), SimScenarios.beats3()) as SimRun.Done
        val text = SimRenderer.renderTrace(a.trace)
        assertTrue("缺项记号缺失", text.contains("absent(pending:726)"))
        assertTrue("缺项记号缺失", text.contains("absent(pending:749)"))
        assertTrue("拍头该报缺项条数", text.contains("｜缺项 2"))
        assertEquals("同输入两次必须逐字节一致", text, SimRenderer.renderTrace(b.trace))
        // 回放不吃缺项（缺项不是写），终态照旧折得出来
        val folded = SimReplay.fold(a.trace, SimScenarios.start())
        assertEquals(SimRenderer.renderState(a.state), SimRenderer.renderState(folded))
    }
}
