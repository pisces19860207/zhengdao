// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.baopu.state.geometry

import java.io.File
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * 984 · M6 真数基准回放：docs/geometry/m6-analytic-benchmark-984.json 逐组喂 GJK/EPA。
 *
 * 基准是唯一真相源：期望值来自解析几何手算（source 列），容差造表时钉死（tol 列），
 * 跑后不许放宽（963 §2②/§6.3）。每组一个 JUnit 参数化用例 ⇒ testDebugUnitTest 的
 * XML 里逐组留名，读数可点验。
 */
@RunWith(Parameterized::class)
class M6AnalyticBenchmarkTest(
    private val id: String,
    private val case: JSONObject,
) {

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> = root().getJSONArray("cases").let { arr ->
            (0 until arr.length()).map { arrayOf(arr.getJSONObject(it).getString("id"), arr.getJSONObject(it)) }
        }

        private fun root(): JSONObject {
            val candidates = listOf(
                File("../docs/geometry/m6-analytic-benchmark-984.json"), // cwd = app/
                File("docs/geometry/m6-analytic-benchmark-984.json"),    // cwd = 仓根
            )
            val f = candidates.firstOrNull { it.isFile }
                ?: error("找不到 M6 基准 JSON（试过：${candidates.joinToString { it.path }}）")
            return JSONObject(f.readText(Charsets.UTF_8))
        }
    }

    private fun vec(a: org.json.JSONArray) = Vec3(a.getDouble(0), a.getDouble(1), a.getDouble(2))

    private fun shape(o: JSONObject): ConvexShape = when (o.getString("type")) {
        "sphere" -> Sphere(vec(o.getJSONArray("center")), o.getDouble("radius"))
        "capsule" -> Capsule(vec(o.getJSONArray("a")), vec(o.getJSONArray("b")), o.getDouble("radius"))
        "box" -> Box(vec(o.getJSONArray("center")), vec(o.getJSONArray("half")))
        "ellipsoid" -> Ellipsoid(vec(o.getJSONArray("center")), vec(o.getJSONArray("radii")))
        else -> error("$id 未知形状 ${o.getString("type")}")
    }

    private fun checkNum(field: String, got: Double, want: Double, tol: Double) {
        assertTrue(
            "$id.$field 期望=$want 实得=$got 差=${abs(got - want)} 容差=$tol（事前钉死）",
            abs(got - want) <= tol,
        )
    }

    @Test
    fun `M6基准_逐组回放`() {
        val src = case.getString("source")
        assertTrue("$id 期望值必须标注来源（解析公式/构造契约）", Regex("解析|契约|公式").containsMatchIn(src))
        val exp = case.getJSONObject("expect")
        val tol = case.getDouble("tol")
        when (case.getString("query")) {
            "construct" -> {
                var thrown = false
                try {
                    Gjk.distance(shape(case.getJSONObject("a")), shape(case.getJSONObject("b")))
                } catch (e: IllegalArgumentException) {
                    thrown = true
                }
                assertEquals("$id 非法形体必须被构造契约拒绝", exp.getString("status") == "Rejected", thrown)
            }
            "distance" -> {
                val r = Gjk.distance(shape(case.getJSONObject("a")), shape(case.getJSONObject("b")))
                assertEquals("$id.intersecting", exp.getBoolean("intersecting"), r.intersecting)
                assertEquals("$id.status", exp.getString("status"), r.status.name)
                checkNum("distanceCm", r.distanceCm, exp.getDouble("distanceCm"), tol)
            }
            "penetration" -> {
                val e = Epa.penetration(shape(case.getJSONObject("a")), shape(case.getJSONObject("b")))
                assertNotNull("$id 应给出穿透读数", e)
                val eNonNull = checkNotNull(e)
                assertEquals("$id.status", exp.getString("status"), eNonNull.status.name)
                checkNum("depthCm", eNonNull.depthCm, exp.getDouble("depthCm"), tol)
                if (exp.has("normal")) {
                    val ntol = if (case.has("normalTol")) case.getDouble("normalTol") else tol
                    val n = exp.getJSONArray("normal")
                    val got = eNonNull.normal
                    assertTrue(
                        "$id.normal 期望=[${n.getDouble(0)},${n.getDouble(1)},${n.getDouble(2)}] " +
                            "实得=$got 容差=$ntol（角误差口径，单列）",
                        abs(got.x - n.getDouble(0)) <= ntol &&
                            abs(got.y - n.getDouble(1)) <= ntol &&
                            abs(got.z - n.getDouble(2)) <= ntol,
                    )
                }
            }
            else -> error("$id 未知 query ${case.getString("query")}")
        }
    }
}
