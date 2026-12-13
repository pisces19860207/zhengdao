// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百零一批 · 穿模防线：源码闸（R1 出口唯一且必经检查、R3 容差钉死、R4 895 行为不变）。
// 判据全部读**生产源码文本**（剥注释），并各带一条负例自检——只断言"真源码里恰好一处"而不喂
// 坏例子，撤掉红分支照样全绿（730/905 的教训）。
package com.example.zhengdao.baopu.state.geometry

import com.example.zhengdao.SrcRoots
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoseOutputGateSourceAssertTest {

    private fun prod(path: String): String = SrcRoots.find(path).readText()

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("//[^\\n]*"), "")

    private fun count(code: String, token: String): Int =
        Regex(Regex.escape(token)).findAll(code).count()

    private val gatePath = "src/main/java/com/example/zhengdao/baopu/state/geometry/PoseOutputGate.kt"
    private val poseValidityPath = "src/main/java/com/example/zhengdao/baopu/state/geometry/PoseValidity.kt"
    private val compoundPairsPath = "src/main/java/com/example/zhengdao/baopu/state/geometry/CompoundPairs.kt"
    private val keyframesPath = "src/main/java/com/example/zhengdao/baopu/state/motion/MotionKeyframes.kt"
    private val frameEvalPath = "src/main/java/com/example/zhengdao/baopu/state/motion/FrameCheckEval.kt"

    /** 生产源码全体（剥注释后的 文件名→文本）。 */
    private val prodSources: List<Pair<String, String>> by lazy {
        val cwd = File(".").canonicalFile
        val root = listOf(
            File(cwd, "src/main/java/com/example/zhengdao"),
            File(cwd, "app/src/main/java/com/example/zhengdao"),
        ).firstOrNull { it.isDirectory } ?: error("找不到主源码根")
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.name to stripped(it.readText()) }.toList()
    }

    // ── R1：姿态出口唯一 ─────────────────────────────────────────────
    /** 纯判据：造 KeyPose 的站点数（排除 MotionGrades.kt 里的 data class 声明）。 */
    private fun constructionCount(sources: List<Pair<String, String>>): Int =
        sources.filter { it.first != "MotionGrades.kt" }.sumOf { count(it.second, "KeyPose(") }

    /** 纯判据：造 KeyPose 的文件（给失败信息用）。 */
    private fun constructionSites(sources: List<Pair<String, String>>): List<String> =
        sources.filter { (name, code) -> name != "MotionGrades.kt" && count(code, "KeyPose(") > 0 }
            .map { it.first }

    @Test
    fun R1_生产里造KeyPose的地方只有MotionKeyframes一处() {
        val sites = constructionSites(prodSources)
        assertEquals("姿态出口必须唯一，实际：$sites", listOf("MotionKeyframes.kt"), sites)
        assertEquals(
            "出口站点只许一处：**同一文件里**再加第二处 KeyPose 构造也要红（只数文件名会漏掉它）",
            1,
            constructionCount(prodSources),
        )
        val grades = stripped(prod("src/main/java/com/example/zhengdao/baopu/state/motion/MotionGrades.kt"))
        assertEquals("KeyPose 的类型声明只许在 MotionGrades.kt 一次", 1, count(grades, "data class KeyPose("))
    }

    @Test
    fun R1_负例_再开一处出口必须被同一判据咬住() {
        val real = prodSources.map { it.first to it.second }
        assertEquals(1, constructionCount(real))
        val injected = real + (
            "LeakPose.kt" to
                "internal object Leak { fun leak(): KeyPose = KeyPose(action = MotionAction.WALK, keyIndex = 0, " +
                "label = \"x\", phase = GaitPhase.SUPPORT, support = null, swing = null, " +
                "jointLeft = JointAngleGrade.L1, jointRight = JointAngleGrade.L1, spine = JointAngleGrade.L1, " +
                "comHeight = ComHeightGrade.L1, demotedFrom = null, checks = FrameChecks(true, true, true, true)) }"
            )
        assertEquals("注入第二处出口（绕过闸）⇒ 站点数必须变 2", 2, constructionCount(injected))
        assertEquals(
            "注入第二处出口（绕过闸）⇒ 判据必须红",
            listOf("LeakPose.kt", "MotionKeyframes.kt"),
            constructionSites(injected).sorted(),
        )
    }

    // ── R1：必经检查（出口→四项→闸→655→selfCollisions 一条链）─────────
    @Test
    fun R1_出姿态前先算四项且未过即拦() {
        val kf = stripped(prod(keyframesPath))
        val evalAt = kf.indexOf("val checks = FrameCheckEval.evaluate(")
        val guardAt = kf.indexOf("require(checks.allOk)")
        val exitAt = kf.indexOf("return KeyPose(")
        assertTrue("出口没有先算四项", evalAt >= 0)
        assertTrue("四项必须在出姿态之前", evalAt < exitAt)
        assertTrue("未过必须拦（require）", guardAt in (evalAt + 1) until exitAt)
    }

    @Test
    fun R1_动作包不许绕过闸直调655() {
        val fe = stripped(prod(frameEvalPath))
        assertEquals("四项判定只许走闸一次", 1, count(fe, "PoseOutputGate.emit("))
        assertEquals("绕过路径：动作包不许直调 655", 0, count(fe, "PoseValidity.check("))
    }

    @Test
    fun R1_闸内先检查再构造读数且没有早退口子() {
        val gate = stripped(prod(gatePath))
        val head = gate.indexOf("fun emit(scene: PoseGateScene): PoseGateReading {")
        val check = gate.indexOf("val verdict = PoseValidity.check(")
        assertTrue("定位 emit 失败", head >= 0)
        assertTrue("检查必须在读数构造之前", check > head)
        assertFalse("检查之前不许有 return 早退", gate.substring(head, check).contains("return"))
        assertEquals("闸内只许一次 655 调用", 1, count(gate, "PoseValidity.check("))
        assertEquals("出口读数只在闸内造一次", 1, count(gate, "return PoseGateReading("))
    }

    @Test
    fun R1_闸到selfCollisions的这条链逐字钉住() {
        val pv = stripped(prod(poseValidityPath))
        assertEquals(
            "655 的 check 必须调 selfCollisions（口径唯一）",
            1,
            count(pv, "violations += selfCollisions(segments, adjacent, contactTolCm, compounds)"),
        )
        assertEquals("selfCollisions 定义唯一", 1, count(pv, "private fun selfCollisions("))
        val gate = stripped(prod(gatePath))
        assertTrue(
            "unknown 的识别与 655 的写法成对（那边改字这边就红）",
            pv.contains("detail = \"段间几何不可判：") && gate.contains("\"段间几何不可判\""),
        )
    }

    @Test
    fun R1_655直调点登记表_新开一处就红() {
        val sites = prodSources
            .filter { (_, code) -> count(code, "PoseValidity.check(") > 0 }
            .map { it.first }
            .sorted()
        assertEquals(
            "655 直调点只许这三个：闸（本单）＋686/741 两处既有合法性读数（901 边界：不改它们的判定算法）。" +
                "新增一处 = 新的绕过口子，必须先决定走不走闸。",
            listOf("PoseOutputGate.kt", "ProxyLegality.kt", "StanceLegality.kt"),
            sites,
        )
    }

    // ── R3：容差只许钉死 ────────────────────────────────────────────
    @Test
    fun R3_容差钉成常量并显式传给655_没有第二个实参() {
        val gate = stripped(prod(gatePath))
        assertEquals(1, count(gate, "const val CONTACT_TOL_CM: Double = 0.0"))
        assertEquals(1, count(gate, "contactTolCm = CONTACT_TOL_CM"))
        assertEquals("只许一个容差实参（不许就地写别的值）", 1, count(gate, "contactTolCm ="))
        assertTrue("必须写清依据", gate.contains("const val TOL_BASIS"))
        val pv = stripped(prod(poseValidityPath))
        assertTrue("655 自己的默认容差一个字节没动", pv.contains("contactTolCm: Double = 0.0"))
    }

    // ── R4：895 的复合判定行为不变（源码侧锚点）────────────────────────
    @Test
    fun R4_895引入的复合判定四锚点原样在场() {
        val pv = stripped(prod(poseValidityPath))
        assertEquals(1, count(pv, "CompoundPairs.read(a, b, compounds)"))
        assertEquals(1, count(pv, "Gjk.distance(a.shape, b.shape)"))
        assertEquals(1, count(pv, "Epa.penetration(a.shape, b.shape)"))
        val pairs = stripped(prod(compoundPairsPath))
        assertEquals(1, Regex("\\.anyHit\\(").findAll(pairs).count())
        assertEquals(1, Regex("\\.minDistance\\(").findAll(pairs).count())
    }
}
