// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百六十八批 · 形轨.自接触：源码断言（判据 S1 复用 655 / S7 硬规七）。
// 闸本身要有牙：三条正例（本包真源）＋三条负例夹具（F1 自造可达、另造几何件、公开面漏 internal）。
// 剥注释口径与 790 的 BearingSourceAssertTest 同构（注释替空格、行号不变）。
package com.example.zhengdao.baopu.state.selfcontact

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SelfContactSourceAssertTest {

    private fun packageSources(): List<Pair<String, String>> {
        val dir = File("src/main/java/com/example/zhengdao/baopu/state/selfcontact")
        val fallback = File("../app/src/main/java/com/example/zhengdao/baopu/state/selfcontact")
        val root = if (dir.isDirectory) dir else fallback
        return root.listFiles { f -> f.isFile && f.name.endsWith(".kt") }.orEmpty()
            .sortedBy { it.name }
            .map { it.name to it.readText() }
    }

    private fun stripComments(src: String): String {
        val out = StringBuilder()
        var i = 0
        var inStr = false
        var inRaw = false
        var inLine = false
        var inBlock = false
        while (i < src.length) {
            val three = src.startsWith("\"\"\"", i)
            if (inRaw) {
                if (three) {
                    inRaw = false
                    out.append("\"\"\"")
                    i += 3
                    continue
                }
                out.append(src[i])
                i++
                continue
            }
            if (inLine) {
                if (src[i] == '\n') {
                    inLine = false
                    out.append('\n')
                } else {
                    out.append(' ')
                }
                i++
                continue
            }
            if (inBlock) {
                if (src.startsWith("*/", i)) {
                    inBlock = false
                    out.append("  ")
                    i += 2
                    continue
                }
                out.append(if (src[i] == '\n') '\n' else ' ')
                i++
                continue
            }
            if (inStr) {
                if (src[i] == '\\' && i + 1 < src.length) {
                    out.append(src.substring(i, i + 2))
                    i += 2
                    continue
                }
                if (src[i] == '"') inStr = false
                out.append(src[i])
                i++
                continue
            }
            if (three) {
                inRaw = true
                out.append("\"\"\"")
                i += 3
                continue
            }
            if (src[i] == '"') {
                inStr = true
                out.append('"')
                i++
                continue
            }
            if (src.startsWith("//", i)) {
                inLine = true
                i += 2
                continue
            }
            if (src.startsWith("/*", i)) {
                inBlock = true
                i += 2
                continue
            }
            out.append(src[i])
            i++
        }
        return out.toString()
    }

    private fun codeOf(): String = packageSources().joinToString("\n") { stripComments(it.second) }

    private fun codeOfFile(name: String): String =
        stripComments(packageSources().first { it.first == name }.second)

    /** 复用判据（纯函数，供夹具喂假源码）：空＝过。 */
    fun reuseViolations(code: String): List<String> {
        val out = ArrayList<String>()
        if (!code.contains("Reachability.ofChain(")) out.add("缺 655 可达判定调用（Reachability.ofChain）")
        if (!code.contains("BearingSampler.evaluate(")) out.add("缺 790 采样器调用（BearingSampler.evaluate＝655 四项诊断协议的落地）")
        for (token in BANNED_GEOMETRY) if (code.contains(token)) out.add("另造 655 几何件：$token")
        for (token in LOCAL_REACH) if (code.contains(token)) out.add("自己写了一套可达判定：$token")
        return out
    }

    /** 硬规七判据（纯函数）：列 0 出现公开顶层声明即违规。 */
    fun publicSurfaceViolations(code: String): List<String> =
        code.lines().filter { line -> TOP_DECL.find(line) != null }.map { "公开顶层声明：${it.trim()}" }

    // ── S1：复用 655（正例） ───────────────────────────────────────────────

    @Test
    fun S1_可达判定必须走655_采样必须走790() {
        val bad = reuseViolations(codeOf())
        assertTrue("复用闸被碰：$bad", bad.isEmpty())
    }

    @Test
    fun S1_复用点在几何件里_判据层不许自己碰几何() {
        val geometry = codeOfFile("SelfContactGeometry.kt")
        assertTrue("655 可达判定必须落在 SelfContactGeometry", geometry.contains("Reachability.ofChain("))
        assertTrue("790 采样器必须落在 SelfContactGeometry", geometry.contains("BearingSampler.evaluate("))
        val judge = codeOfFile("SelfContactJudge.kt")
        for (token in listOf("Reachability.ofChain(", "BearingSampler.evaluate(", "Gjk", "Epa", "Vec3", "sqrt(")) {
            assertTrue("判据层自己碰了几何『$token』：判据层只许转手", !judge.contains(token))
        }
        assertTrue("判据层必须转给几何件", judge.contains("SelfContactGeometry.attempt("))
    }

    @Test
    fun S1复用点可点开_两个入口都带行号() {
        val geometry = packageSources().first { it.first == "SelfContactGeometry.kt" }.second.lines()
        val reachLine = geometry.indexOfFirst { it.contains("Reachability.ofChain(") } + 1
        val samplerLine = geometry.indexOfFirst { it.contains("BearingSampler.evaluate(") } + 1
        assertTrue("Reachability.ofChain 必须真在文件里", reachLine > 0)
        assertTrue("BearingSampler.evaluate 必须真在文件里", samplerLine > 0)
        println("复用点：SelfContactGeometry.kt:${reachLine}（655 可达）／SelfContactGeometry.kt:${samplerLine}（790 采样）")
    }

    // ── F1：自造可达 ⇒ 红（负例夹具） ──────────────────────────────────────

    @Test
    fun F1_自己写一套可达判定必被咬住() {
        val forged = """
            package x
            import com.example.zhengdao.baopu.state.geometry.JointChain
            internal object FakeReach {
                fun ofChain(chain: JointChain, d: Double): Boolean {
                    val total = chain.joints.map { it.lengthCm }.sum()
                    return d <= total
                }
            }
        """.trimIndent()
        val hits = reuseViolations(stripComments(forged))
        assertTrue("自造可达没被咬住：$hits", hits.any { it.contains("缺 655 可达判定调用") })
        assertTrue("自造可达没被咬住（本地公式）：$hits", hits.any { it.contains("自己写了一套可达判定") })
        assertTrue("自造可达没被咬住（采样器）：$hits", hits.any { it.contains("缺 790 采样器调用") })
    }

    @Test
    fun F1反例_干净夹具不许假红() {
        val clean = """
            package x
            internal object Ok {
                fun run() {
                    Reachability.ofChain(chain, d, 2.0, 1)
                    BearingSampler.evaluate(chain)
                }
            }
        """.trimIndent()
        assertTrue("干净夹具被假红＝闸恒红：${reuseViolations(stripComments(clean))}", reuseViolations(stripComments(clean)).isEmpty())
    }

    @Test
    fun 自造几何件必被咬住() {
        val forged = "package x\ninternal object Mine { data class Capsule(val a: Int) }\nReachability.ofChain(c)\nBearingSampler.evaluate(c)\n"
        val hits = reuseViolations(forged)
        assertTrue("另造 Capsule 没被咬住：$hits", hits.any { it.contains("另造 655 几何件") })
    }

    // ── S7：硬规七（全 internal，公开面零变化） ────────────────────────────

    @Test
    fun S7_包内顶层声明全internal_公开面零变化() {
        for ((name, src) in packageSources()) {
            val bad = publicSurfaceViolations(stripComments(src))
            assertTrue("$name 出现公开顶层声明（硬规七要登记入口覆盖）：$bad", bad.isEmpty())
        }
    }

    @Test
    fun S7反例_漏写internal必被咬住() {
        val forged = "package x\nclass Leaked\nobject AlsoLeaked\nfun leaked() = 1\ninternal class Fine\n"
        val hits = publicSurfaceViolations(forged)
        assertEquals("三条公开声明必须全部被咬住：$hits", 3, hits.size)
        assertTrue("internal 声明确实被放过", publicSurfaceViolations("internal data class Ok(val a: Int)\n").isEmpty())
    }

    // ── 确定性与边界 ───────────────────────────────────────────────────────

    @Test
    fun 断言_包内零随机零时钟零联网零写盘() {
        val banned = listOf(
            "kotlin.random", "Random(", "currentTimeMillis", "nanoTime", "Instant",
            "LocalDateTime", "Thread.sleep", "OkHttpClient", "java.net", "File(",
            "writeText", "outputStream", "System.getenv",
        )
        val code = codeOf()
        val hits = banned.filter { code.contains(it) }.map { "含『$it』" }
        assertTrue("确定性四闸被碰：$hits", hits.isEmpty())
    }

    @Test
    fun 断言_无积分器无步进() {
        val banned = listOf("integrator", "integrate(", "timestep", "time_step", "deltatime", "fun step(", "simulate(")
        val code = codeOf()
        val hits = banned.filter { code.contains(it) }.map { "含『$it』" }
        assertTrue("无积分器闸被碰：$hits", hits.isEmpty())
    }

    @Test
    fun 断言_零装配_不碰App与状态机() {
        val banned = listOf("ZhengdaoApp", "StateSummaryWiring", "CharacterTrack", "attach(", "SceneState", "Context")
        val code = codeOf()
        val hits = banned.filter { code.contains(it) }.map { "含『$it』" }
        assertTrue("零装配闸被碰：$hits", hits.isEmpty())
    }

    @Test
    fun 断言_不改655与731_包内不出现它们的私有实现() {
        val banned = listOf("package com.example.zhengdao.baopu.state.geometry", "package com.example.zhengdao.baopu.state.zone")
        val code = codeOf()
        val hits = banned.filter { code.contains(it) }.map { "含『$it』（说明有人把新码写进了 655/731 的包）" }
        assertTrue("越界改动 655/731：$hits", hits.isEmpty())
    }

    @Test
    fun 防闸空转_五份主源都真被读到且剥注释后仍有代码() {
        val files = packageSources().map { it.first }
        for (expected in listOf(
            "SelfContactTypes.kt", "SelfContactGrades.kt", "SelfContactPairs.kt",
            "SelfContactGeometry.kt", "SelfContactJudge.kt",
        )) {
            assertTrue("缺主源 $expected", files.contains(expected))
        }
        for ((name, src) in packageSources()) {
            val code = stripComments(src).trim()
            assertTrue("$name 剥注释后没有代码（闸空转）", code.length > 200)
        }
    }

    private companion object {
        val BANNED_GEOMETRY = listOf(
            "object Gjk", "class Gjk", "object Epa", "class Epa",
            "object Reachability", "object PoseValidity",
            "class JointChain", "data class JointLimit", "data class JointSpec",
            "data class Capsule", "data class Sphere", "data class Ellipsoid", "data class Box",
            "interface ConvexShape",
        )
        val LOCAL_REACH = listOf("fun ofChain(", "fun reachLocal(", "lengths.sum()", "lengths.max()", "acos(")
        val TOP_DECL = Regex(
            "^(?:@\\w+(?:\\([^)]*\\))?\\s*)*" +
                "(?:(?!internal\\b|private\\b)(?:const\\s+)?(?:data\\s+|sealed\\s+|abstract\\s+|enum\\s+)*" +
                "(?:class|interface|object|fun|val|var|typealias)\\b)",
        )
    }
}
