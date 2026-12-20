// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百六十九批 · 影子代理档生产者单测（G1 / G2 的源码与行为断言）。
package com.example.zhengdao.baopu.shadow

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.form.GenitalInput
import com.example.zhengdao.baopu.state.geometry.Environment
import com.example.zhengdao.baopu.state.simulate.SimStep
import com.example.zhengdao.baopu.state.zone.Absent
import com.example.zhengdao.baopu.state.zone.ZoneEvidence
import com.example.zhengdao.baopu.state.zone.ZoneStateQuery
import com.example.zhengdao.baopu.worldmodel.WorldModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal class ShadowProxyTierTest {

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ").lines().joinToString("\n") { line ->
            val at = line.indexOf("//")
            if (at >= 0 && !line.substring(0, at).contains('"')) line.substring(0, at) else line
        }

    /** 从 signature 起做花括号配对，返回该函数体（含签名）。 */
    private fun bodyOf(code: String, signature: String): String? {
        val start = code.indexOf(signature)
        if (start < 0) return null
        val lineEnd = code.indexOf('\n', start).let { if (it < 0) code.length else it }
        val open = code.indexOf('{', start)
        if (open < 0 || open > lineEnd) {
            // 表达式体函数（= ...）：返回到行尾
            return code.substring(start, lineEnd).trimEnd()
        }
        var depth = 0
        for (i in open until code.length) {
            when (code[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return code.substring(start, i + 1)
            }
        }
        return null
    }

    private fun query(turgorGrade: Int): ZoneStateQuery {
        val spec = FormFixtures.spec(genital = GenitalInput(turgorGrade = turgorGrade))
        val body = FormFixtures.state(spec)
        return ZoneStateQuery.of(
            body = body,
            anatomy = FormFixtures.anatomy,
            zones = FormFixtures.zones,
            environment = Environment(0.0, 0.0),
            thermo = null,
            impact = null,
            prepuce = null,
        )
    }

    @Test
    fun `代理档来自731区级shape_radius_十三区全对且域为0到3`() {
        assertEquals("731.ZoneState.shape.radius", ProxyTierProducer.SOURCE)
        val q = query(turgorGrade = 3)
        var nonZero = 0
        for (zone in FormFixtures.anatomy) {
            val state = q.getZoneState(zone.zoneId)
            val produced = ProxyTierProducer.fromZone(state)
            assertEquals("代理档必须逐值等于 731 的 shape.radius", state.shape.radius, produced)
            assertTrue("代理档域必须 0–3，收到 $produced", produced != null && produced in 0..3)
            if (produced != 0) nonZero++
        }
        assertTrue("真 731 链路至少有一个区给出非零代理档", nonZero > 0)
    }

    @Test
    fun `同一区随731充血变化_代理档真变`() {
        val low = query(turgorGrade = 0).getZoneState("glans")
        val high = query(turgorGrade = 4).getZoneState("glans")
        assertTrue(
            "glands 的 731 半径档应随充血档升高（low=${low.shape.radius}, high=${high.shape.radius}）",
            ProxyTierProducer.fromZone(high)!! > ProxyTierProducer.fromZone(low)!!,
        )
    }

    @Test
    fun `缺档返回null不补零`() {
        val base = query(turgorGrade = 2).getZoneState("glans")
        val missing = base.copy(
            shape = base.shape.copy(radius = null),
            evidence = base.evidence.map {
                if (it.dim == "shape.radius") {
                    ZoneEvidence("shape.radius", "单测夹具", "缺档", Absent(reason = "单测缺档"))
                } else {
                    it
                }
            },
        )
        assertNull("731 缺 shape.radius 缺档 ⇒ 代理档必须 null", ProxyTierProducer.fromZone(missing))
        assertNull(SimStep.shadowProxyTier(missing))
        assertNull(WorldModel.shadowProxyTier(missing))
    }

    @Test
    fun `推演引擎只读出口与WorldModel门面同值`() {
        val state = query(turgorGrade = 2).getZoneState("glans")
        val expected = ProxyTierProducer.fromZone(state)
        assertEquals(expected, SimStep.shadowProxyTier(state))
        assertEquals(expected, WorldModel.shadowProxyTier(state))
    }

    @Test
    fun `G1_源码断言_代理档生产者只在影子路径_主判定零引用`() {
        val root = SrcRoots.javaRoots().firstOrNull {
            java.io.File(it, "com/example/zhengdao/baopu/shadow/ProxyTierProducer.kt").isFile
        } ?: error("找不到 app/src/main/java")
        val files = root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        val hits = files.filter { f ->
            Regex("\\bProxyTierProducer\\b").containsMatchIn(stripped(f.readText()))
        }.map { it.relativeTo(root).invariantSeparatorsPath }.sorted()
        assertEquals(
            "ProxyTierProducer 生产引用只许：自身声明 + SimStep 只读出口（WorldModel 只转发 SimStep）",
            listOf(
                "com/example/zhengdao/baopu/shadow/ProxyTierProducer.kt",
                "com/example/zhengdao/baopu/state/simulate/SimStep.kt",
            ),
            hits,
        )
        val wmRaw = source("app/src/main/java/com/example/zhengdao/baopu/worldmodel/WorldModel.kt")
        val wmCode = stripped(wmRaw)
        assertTrue(
            "WorldModel 门面须只转发 SimStep.shadowProxyTier",
            wmCode.contains("fun shadowProxyTier(zone: ZoneState): Int? = SimStep.shadowProxyTier(zone)"),
        )
        assertTrue("门面登记须写 file:行", wmRaw.contains("state/simulate/SimStep.kt:shadowProxyTier"))

        val stepCode = stripped(source("app/src/main/java/com/example/zhengdao/baopu/state/simulate/SimStep.kt"))
        val outlet = bodyOf(stepCode, "fun shadowProxyTier(")
        assertTrue("SimStep 必须有只读出口 shadowProxyTier", outlet != null)
        val stepUsage = stepCode.lines().filterNot { it.trimStart().startsWith("import ") }.joinToString("\n")
        val stepHits = Regex("\\bProxyTierProducer\\b").findAll(stepUsage).count()
        val outletHits = Regex("\\bProxyTierProducer\\b").findAll(outlet!!).count()
        assertEquals("SimStep 里的 ProxyTierProducer 只许出现在 shadowProxyTier 出口体内", stepHits, outletHits)
        val run = bodyOf(stepCode, "fun run(") ?: error("缺 SimStep.run")
        assertFalse("八阶段 run 不许出现 shadowProxyTier", run.contains("shadowProxyTier"))
        assertFalse("八阶段 run 不许出现 ProxyTierProducer", run.contains("ProxyTierProducer"))
        for (stage in listOf("stageEnv(", "stageThermo(", "stageFluid(", "stagePose(", "stagePenile(", "stageSurface(", "stageCausal(", "stageCarry(")) {
            val body = bodyOf(stepCode, "fun $stage") ?: continue
            assertFalse("$stage 不许引用代理档生产者（G1）", body.contains("ProxyTierProducer") || body.contains("shadowProxyTier"))
        }
        val wiring = stripped(source("app/src/main/java/com/example/zhengdao/baopu/inspect/TriggerWiring.kt"))
        assertFalse("生产影子挂线 TriggerWiring 不许出现代理档生产者", wiring.contains("ProxyTierProducer"))
        assertFalse("生产影子挂线 TriggerWiring 不许改走 shadowProxyTier", wiring.contains("shadowProxyTier"))
        assertEquals("WorldModel 代码里不直接引用 ProxyTierProducer（只转发 SimStep）", 0, Regex("\\bProxyTierProducer\\b").findAll(wmCode).count())
    }
}