// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百零二批 · 形轨.可达性前置：源码断言（R1 前置／R5 正交／R6 不改 790／R7 硬规七）。
// 剥注释口径与 790 同构；每条判据都配负例夹具，闸自身有牙（恒绿判据不算判据）。
package com.example.zhengdao.baopu.state.reachguard

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReachGuardSourceAssertTest {

    private fun sources(): List<Pair<String, String>> {
        val dir = File("src/main/java/com/example/zhengdao/baopu/state/reachguard")
        val fallback = File("../app/src/main/java/com/example/zhengdao/baopu/state/reachguard")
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
                if (three) { inRaw = false; out.append("\"\"\""); i += 3; continue }
                out.append(src[i]); i++; continue
            }
            if (inLine) {
                if (src[i] == '\n') { inLine = false; out.append('\n') } else out.append(' ')
                i++; continue
            }
            if (inBlock) {
                if (src.startsWith("*/", i)) { inBlock = false; out.append("  "); i += 2; continue }
                out.append(if (src[i] == '\n') '\n' else ' '); i++; continue
            }
            if (inStr) {
                if (src[i] == '\\' && i + 1 < src.length) { out.append(src.substring(i, i + 2)); i += 2; continue }
                if (src[i] == '"') inStr = false
                out.append(src[i]); i++; continue
            }
            if (three) { inRaw = true; out.append("\"\"\""); i += 3; continue }
            if (src[i] == '"') { inStr = true; out.append('"'); i++; continue }
            if (src.startsWith("//", i)) { inLine = true; i += 2; continue }
            if (src.startsWith("/*", i)) { inBlock = true; i += 2; continue }
            out.append(src[i]); i++
        }
        return out.toString()
    }

    private fun codeOf(name: String): String = stripComments(sources().first { it.first == name }.second)

    private fun code(): String = sources().joinToString("\n") { stripComments(it.second) }

    // ── R1：接触判定之前必须有 790 前置（纯函数判据＋负例） ───────────────────

    /** 空＝过：790 调用在、闸入口在，且接触判定不排在 790 之前。 */
    fun precheckViolations(code: String): List<String> {
        val out = ArrayList<String>()
        val reach = "BearingReach.judge("
        val contact = "determine()"
        if (!code.contains(reach)) out.add("缺 790 前置调用")
        if (!code.contains("precheck(")) out.add("缺前置闸入口")
        if (code.contains(contact) && code.contains(reach) && code.indexOf(contact) < code.indexOf(reach)) {
            out.add("接触判定跑在 790 之前")
        }
        return out
    }

    @Test
    fun R1_接触前有790前置_源码断言() {
        assertTrue("790 前置闸被碰：${precheckViolations(codeOf("ReachGuard.kt"))}", precheckViolations(codeOf("ReachGuard.kt")).isEmpty())
    }

    @Test
    fun F1反例_绕过790必被咬住() {
        val forged = """
            internal object Forged {
                fun <T> through(determine: () -> T): String {
                    return determine().toString()
                }
            }
        """.trimIndent()
        val hits = precheckViolations(forged)
        assertTrue("绕过 790 没被咬：$hits", hits.any { it.contains("缺 790 前置调用") })
        assertTrue("连闸入口也没有却没被咬：$hits", hits.any { it.contains("缺前置闸入口") })
    }

    @Test
    fun F1反例_接触判定排在790之前必被咬住() {
        val forged = """
            internal object Forged {
                fun <T> through(determine: () -> T): String {
                    val v = determine().toString()
                    BearingReach.judge(body, env, zoneId = "glans")
                    return v
                }
            }
        """.trimIndent()
        val hits = precheckViolations(forged)
        assertTrue("判定排在 790 前没被咬：$hits", hits.any { it.contains("接触判定跑在 790 之前") })
    }

    @Test
    fun F1正例_干净夹具不许假红() {
        val clean = """
            internal object Clean {
                fun precheck() { BearingReach.judge(body, env, zoneId = "glans") }
                fun <T> through(determine: () -> T): T {
                    precheck(); return determine()
                }
            }
        """.trimIndent()
        assertTrue("干净夹具被假红＝闸恒红：${precheckViolations(clean)}", precheckViolations(clean).isEmpty())
    }

    // ── R5：与 901 正交——本包没有第二处 selfCollisions ──────────────────────

    private val PENETRATION_TOKENS = listOf("selfCollisions", "PoseOutputGate", "penetration", "Penetration")

    fun orthogonalityViolations(code: String): List<String> =
        PENETRATION_TOKENS.filter { code.contains(it) }.map { "越界判穿模：$it" }

    @Test
    fun R5_与901正交_本包无第二处selfCollisions() {
        val hits = orthogonalityViolations(code())
        assertTrue("本包碰了 901 的穿模判据：$hits", hits.isEmpty())
        val javaRoot = SrcRoots.javaRoots().first()
        val bearing = stripComments(File(javaRoot, "com/example/zhengdao/baopu/state/bearing/BearingSampler.kt").readText())
        val pose = stripComments(File(javaRoot, "com/example/zhengdao/baopu/state/geometry/PoseValidity.kt").readText())
        assertEquals("790 的 selfCollisions 定义被改", 1, if (bearing.contains("private fun selfCollisions(")) 1 else 0)
        assertEquals("655 的 selfCollisions 定义被改", 1, if (pose.contains("private fun selfCollisions(")) 1 else 0)
    }

    @Test
    fun F3反例_顺手又判穿模必被咬住() {
        val forged = "internal object Forged { fun selfCollisions() = 1 }"
        val hits = orthogonalityViolations(forged)
        assertTrue("第二处 selfCollisions 没被咬：$hits", hits.any { it.contains("selfCollisions") })
    }

    @Test
    fun F3正例_只谈可达不越界() {
        assertTrue("只谈可达的干净夹具被假红", orthogonalityViolations("internal object Clean { fun precheck() = 1 }").isEmpty())
    }

    // ── R6：不改 790 算法——锚点逐字仍在（用全仓唯一 ContentAnchor） ───────────

    private val BEARING_ANCHORS = listOf(
        "src/main/java/com/example/zhengdao/baopu/state/bearing/BearingReach.kt" to "Reachability.ofChain(",
        "src/main/java/com/example/zhengdao/baopu/state/bearing/BearingReach.kt" to "BearingSampler.evaluate(",
        "src/main/java/com/example/zhengdao/baopu/state/bearing/BearingGeometry.kt" to "fun dirOf(",
        "src/main/java/com/example/zhengdao/baopu/state/bearing/BearingGeometry.kt" to "Bearing6.BACK -> -Vec3.UNIT_Z",
        "src/main/java/com/example/zhengdao/baopu/state/bearing/BearingSampler.kt" to "private fun selfCollisions(",
    )

    @Test
    fun R6_不改790算法_五处锚点逐字唯一命中() {
        for ((path, anchor) in BEARING_ANCHORS) {
            val bad = ContentAnchor.violationsOf(path, anchor)
            assertTrue("790 锚点 $path「$anchor」被改：${bad.joinToString()}", bad.isEmpty())
        }
    }

    @Test
    fun F4反例_把790的BACK方向改掉必被咬住() {
        val mutated = """
            internal fun dirOf(bearing: Bearing6): Vec3 = when (bearing) {
                Bearing6.FRONT -> Vec3.UNIT_Z
                Bearing6.BACK -> Vec3.UNIT_Z
            }
        """.trimIndent()
        val bad = ContentAnchor.violations(mutated, "Bearing6.BACK -> -Vec3.UNIT_Z")
        assertTrue("790 算法被改没被咬：$bad", bad.isNotEmpty())
    }

    // ── R7：硬规七——新增顶层声明全 internal ─────────────────────────────────

    private val TOP_DECL = Regex(
        "^(?:(?:public)\\s+)?(?:(?:sealed|abstract|open|data|annotation|enum|value|fun)\\s+)*" +
            "(?:class|object|interface|fun|val|var)\\s+[A-Za-z_]",
    )

    fun publicSurfaceViolations(code: String): List<String> =
        code.lines().filter { TOP_DECL.containsMatchIn(it) }.map { "公开顶层声明：${it.trim()}" }

    @Test
    fun R7_包内顶层声明全internal_公开面零变化() {
        for ((name, src) in sources()) {
            val bad = publicSurfaceViolations(stripComments(src))
            assertTrue("$name 出现公开顶层声明：${bad.joinToString()}", bad.isEmpty())
        }
    }

    @Test
    fun R7反例_漏写internal必被咬住() {
        val forged = "package x\nclass Leaked\nobject AlsoLeaked\nfun leaked() = 1\ninternal class Fine\n"
        val hits = publicSurfaceViolations(forged)
        assertEquals("三条公开声明必须全部被咬住：$hits", 3, hits.size)
        assertTrue("internal 声明确实被放过", publicSurfaceViolations("internal data class Ok(val a: Int)\n").isEmpty())
    }

    // ── 仓库既有纪律：确定性／无积分／零装配／不另造几何 ───────────────────────

    @Test
    fun 断言_包内零随机零时钟零联网零写盘() {
        val banned = listOf(
            "kotlin.random", "Random(", "currentTimeMillis", "nanoTime", "Instant",
            "LocalDateTime", "Thread.sleep", "OkHttpClient", "java.net", "File(",
            "writeText", "outputStream", "System.getenv",
        )
        val hits = banned.filter { code().contains(it) }.map { "含『$it』" }
        assertTrue("确定性四闸被碰：$hits", hits.isEmpty())
    }

    @Test
    fun 断言_无积分器无步进() {
        val banned = listOf("integrator", "integrate(", "timestep", "time_step", "deltatime", "fun step(", "simulate(")
        val hits = banned.filter { code().contains(it) }
        assertTrue("无积分器闸被碰：$hits", hits.isEmpty())
    }

    @Test
    fun 断言_零装配_不碰App与状态机() {
        val banned = listOf("ZhengdaoApp", "StateSummaryWiring", "CharacterTrack", "attach(", "SceneState", "Context")
        val hits = banned.filter { code().contains(it) }
        assertTrue("零装配闸被碰：$hits", hits.isEmpty())
    }

    @Test
    fun 断言_消费790不另造几何原语() {
        val banned = listOf(
            "object Gjk", "class Gjk", "object Epa", "class Epa", "data class Capsule",
            "data class Sphere", "class JointChain", "object Reachability", "object PoseValidity",
        )
        val hits = banned.filter { code().contains(it) }
        assertTrue("另造几何原语：$hits", hits.isEmpty())
    }

    @Test
    fun 防闸空转_四份主源都真被读到且剥注释后仍有代码() {
        val files = sources().map { it.first }
        for (expected in listOf("ReachGuardTypes.kt", "TopologyForbidden.kt", "ReachImpossibility.kt", "ReachGuard.kt")) {
            assertTrue("缺主源 $expected", files.contains(expected))
        }
        for ((name, src) in sources()) {
            assertTrue("$name 剥注释后没代码＝闸空转", stripComments(src).lines().any { it.isNotBlank() })
        }
    }
}
