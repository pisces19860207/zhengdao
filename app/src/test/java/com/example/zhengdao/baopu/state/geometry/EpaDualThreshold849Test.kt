// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百四十九批 · 839 定性落码：收敛双阈 / 可见性相对化 / 常量登记 / CONTACT_DIST 绝对口径。
// 覆盖：地板 1e-9 < 接触带 1e-8（硬互锁，勿与入口带 1e-7 混）、VIS_REL/VOL_REL/两档 margin
// 随 pairScaleLen 归一、×0.02/×1/×50 尺度不变性、入口带三档零回归、840 DUP 收紧不回归。
package com.example.zhengdao.baopu.state.geometry

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class EpaDualThreshold849Test {

    private val geometryRel = "src/main/java/com/example/zhengdao/baopu/state/geometry/"
    private val epaSrc: String by lazy { SrcRoots.find(geometryRel + "Epa.kt").readText() }
    private val gjkSrc: String by lazy { SrcRoots.find(geometryRel + "Gjk.kt").readText() }

    private fun code(text: String): String = text
        .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
        .replace(Regex("//[^\\n]*"), "")

    /** 从源码直读常量并求值（支持 1e-12 / 30.0 这类表达式，不复制数值）。 */
    private fun constOf(text: String, name: String): Double {
        val line = text.lines().firstOrNull { Regex("const val $name =").containsMatchIn(it) }
            ?: error("源码找不到常量 $name")
        val code = line.substringBefore("//")
        val m = Regex("const val $name = (-?[0-9.eE+\\-*/() ]+)").find(code)
            ?: error("源码常量无法解析 $name：$line")
        return ExprParser(m.groupValues[1].trim()).parse()
    }

    private class ExprParser(private val s: String) {
        private var pos = 0

        fun parse(): Double {
            val v = expr()
            check(pos == s.length) { "表达式未解析完：$s" }
            return v
        }

        private fun skip() {
            while (pos < s.length && s[pos] == ' ') pos++
        }

        private fun factor(): Double {
            skip()
            if (s[pos] == '-') {
                pos++
                return -factor()
            }
            if (s[pos] == '(') {
                pos++
                val v = expr()
                skip()
                check(s[pos] == ')')
                pos++
                return v
            }
            val m = Regex("[0-9]+(?:\\.[0-9]+)?(?:[eE][-+]?[0-9]+)?").find(s, pos)
                ?: error("无法解析数字：$s @ $pos")
            pos = m.range.last + 1
            return m.value.toDouble()
        }

        private fun term(): Double {
            var v = factor()
            while (true) {
                skip()
                if (pos < s.length && (s[pos] == '*' || s[pos] == '/')) {
                    val op = s[pos++]
                    val rhs = factor()
                    v = if (op == '*') v * rhs else v / rhs
                } else return v
            }
        }

        private fun expr(): Double {
            var v = term()
            while (true) {
                skip()
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) {
                    val op = s[pos++]
                    val rhs = term()
                    v = if (op == '+') v + rhs else v - rhs
                } else return v
            }
        }
    }

    private fun strippedEpa(): String = code(epaSrc)

    private fun strippedGjk(): String = code(gjkSrc)

    private fun scales(): List<Pair<String, Double>> = listOf("0.02x" to 0.02, "1x" to 1.0, "50x" to 50.0)

    // ── ① 收敛双阈与硬互锁 ──────────────────────────────────────────────

    @Test
    fun 互锁_地板细于接触带十倍且入口带再大十倍源码直读() {
        val floor = constOf(epaSrc, "EPA_EPS_ABS")
        val rel = constOf(epaSrc, "EPA_EPS_REL")
        val zeroNormSq = constOf(gjkSrc, "ZERO_NORM_SQ")
        val entry = constOf(epaSrc, "CONTACT_DIST")
        val contactBand = sqrt(zeroNormSq)

        assertEquals("收敛绝对地板保持 1e-9 cm", 1e-9, floor, 0.0)
        assertEquals("收敛相对项保持 1e-9（无量纲）", 1e-9, rel, 0.0)
        assertEquals("838 接触带线性值 1e-8 cm", 1e-8, contactBand, 0.0)
        assertEquals("运行时接触带函数与 √ZERO_NORM_SQ 一致", contactBand, contactBandLinearCm(), 0.0)
        assertEquals("839 入口带 1e-7 cm 保持绝对", 1e-7, entry, 0.0)
        assertTrue("硬互锁：地板必须细于接触带（不得与入口带混）", floor < contactBand)
        assertEquals("地板细接触带 10×", contactBand / 10.0, floor, 0.0)
        assertEquals("入口带＝接触带×10", contactBand * 10.0, entry, 0.0)
        // 负例自检：若地板抬到接触带或入口带，互锁必须不成立
        assertFalse("地板＝接触带 ⇒ 互锁红", contactBand < contactBand)
        assertFalse("地板＝入口带 ⇒ 互锁红", entry < contactBand)
    }

    @Test
    fun 互锁_生产断言用Error族不被penetration的catch吞掉() {
        val e = strippedEpa()
        assertTrue("object Epa init 须含硬互锁", e.contains("throw AssertionError("))
        assertTrue("互锁条件须为地板 >= 接触带", e.contains("if (EPA_EPS_ABS >= band)"))
        assertTrue("互锁须引用接触带函数", e.contains("contactBandLinearCm()"))
        assertTrue("penetration 只捕 Exception", e.contains("catch (e: Exception)"))
        assertFalse("不得把互锁降级成 warn/注释", e.contains("EPA_EPS_ABS >= CONTACT_DIST"))
    }

    @Test
    fun 收敛双阈_源码为max且地板与相对项交接在dist等于1cm() {
        val e = strippedEpa()
        assertEquals("收敛判据须取 max(相对项, 绝对地板)",
            1, Regex("maxOf\\(EPA_EPS_ABS, EPA_EPS_REL \\* ok.dist\\)").findAll(e).count())
        assertEquals("不得残留加性双阈", 0, Regex("EPA_EPS_ABS \\+ EPA_EPS_REL").findAll(e).count())
        val floor = constOf(epaSrc, "EPA_EPS_ABS")
        val rel = constOf(epaSrc, "EPA_EPS_REL")
        assertEquals("face.dist→0：地板兜底", floor, maxOf(floor, rel * 0.0), 0.0)
        assertEquals("face.dist=1cm：两项交接", floor, maxOf(floor, rel * 1.0), 0.0)
        assertEquals("face.dist=100cm：相对项主导并随尺度放大", 1e-7, maxOf(floor, rel * 100.0), 1e-20)
        assertFalse("相对项不得压过宏端地板", maxOf(floor, rel * 100.0) <= floor)
    }

    // ── ② 可见性相对化 ─────────────────────────────────────────────────

    @Test
    fun 可见性相对化_三项连续性锚与无第二地板() {
        val e = strippedEpa()
        val visRel = constOf(epaSrc, "VIS_REL")
        val volRel = constOf(epaSrc, "VOL_REL")
        val strictRel = constOf(epaSrc, "MARG_STRICT_REL")
        val looseRel = constOf(epaSrc, "MARG_LOOSE_REL")

        assertEquals("VIS_REL 锚 L=30cm 等于旧绝对 1e-12", 1e-12, visRel * 30.0, 1e-24)
        assertEquals("MARG strict 锚 L=30cm 等于旧 1e-9", 1e-9, strictRel * 30.0, 1e-20)
        assertEquals("MARG 非 strict 锚 L=30cm 等于旧 -1e-12", -1e-12, looseRel * 30.0, 1e-23)
        assertEquals("strict/非 strict 带宽比保持 1000×", 1000.0, strictRel / (-looseRel), 1e-6)
        val s = Sphere(Vec3.ZERO, 0.5)
        val l = pairScaleLen(s, s)
        assertEquals("体积阈为纯相对 VOL_REL·L³", volRel * l * l * l, volumeFloor(s, s), 0.0)
        assertEquals("L<1cm 仅用 pairScaleLen 的 1cm 兜底", 1.0,
            pairScaleLen(Sphere(Vec3.ZERO, 1e-6), Sphere(Vec3.ZERO, 1e-6)), 0.0)

        assertFalse("不得残留裸 VIS_EPS", e.contains("VIS_EPS"))
        assertFalse("不得引入第二绝对地板 VOL_ABS_FLOOR", e.contains("VOL_ABS_FLOOR"))
        assertFalse("originInside 不得保留内联绝对 margin", e.contains("if (strict) 1e-9"))
        assertTrue(e.contains("VIS_REL * scaleLen"))
        assertTrue(e.contains("MARG_STRICT_REL * scaleLen"))
        assertTrue(e.contains("MARG_LOOSE_REL * scaleLen"))
        assertTrue(e.contains("VOL_REL * l * l * l"))
    }

    @Test
    fun 尺度不变性_可见性主例胶囊穿透三档按比例() {
        for ((label, s) in scales()) {
            val a = Capsule(Vec3.ZERO, Vec3(0.0, -10.0 * s, 0.0), 1.0 * s)
            val b = Capsule(Vec3(1.0 * s, -4.0 * s, 0.0), Vec3(1.0 * s, -14.0 * s, 0.0), 1.0 * s)
            val r = Epa.penetration(a, b)
            assertNotNull("[$label] 穿透对不得 null", r)
            assertEquals("[$label] 深度应按 s 严格比例", 1.0 * s, r!!.depthCm, maxOf(1e-7, 5e-4 * s))
            assertEquals("[$label] 两次调用逐字段一致", r, Epa.penetration(a, b))
            assertTrue("[$label] 迭代须在固定上限内", r.iterations in 1..96)
        }
    }

    @Test
    fun 尺度不变性_收敛盒对三档深度法向迭代一致且体积阈按L三次方() {
        var baseIter = -1
        var baseNormal: Vec3? = null
        for ((label, s) in scales()) {
            val a = Box(Vec3.ZERO, Vec3(1.0 * s, 1.0 * s, 1.0 * s))
            val b = Box(Vec3(1.5 * s, 0.0, 0.0), Vec3(1.0 * s, 1.0 * s, 1.0 * s))
            val r = Epa.penetration(a, b)
            assertNotNull("[$label] 盒对不得 null", r)
            assertEquals("[$label] 深度＝0.5s", 0.5 * s, r!!.depthCm, 0.5 * s * 1e-9 + 1e-15)
            assertEquals("[$label] 迭代一致", if (baseIter < 0) r.iterations else baseIter, r.iterations)
            baseIter = r.iterations
            if (baseNormal == null) baseNormal = r.normal
            else assertEquals("[$label] 法向一致", baseNormal!!, r.normal)
            assertEquals("[$label] 确定性", r, Epa.penetration(a, b))
        }
        // 体积阈纯相对 L³：尺度 ×2 ⇒ 阈 ×8（在 L>1 cm 兜底区）
        val small = Sphere(Vec3.ZERO, 10.0 / (4.0 * sqrt(3.0)))
        val large = Sphere(Vec3.ZERO, 20.0 / (4.0 * sqrt(3.0)))
        assertEquals(8.0, volumeFloor(large, large) / volumeFloor(small, small), 1e-9)
    }

    @Test
    fun 尺度不变性_退化剔除812触发对族三档不崩且确定() {
        val pinned = listOf(listOf(-4, 0, 1), listOf(-9, 15, 3), listOf(-7, 8, 2))
        for ((i, p) in pinned.withIndex()) {
            for ((label, s) in scales()) {
                val (a0, b0) = degeneratePair(p[0], p[1], p[2])
                val a = Capsule(a0.a * s, a0.b * s, a0.radius * s)
                val b = Capsule(b0.a * s, b0.b * s, b0.radius * s)
                val r = Epa.penetration(a, b) ?: continue
                assertFalse("#$i[$label] 深度非有限", !r.depthCm.isFinite())
                assertTrue("#$i[$label] 深度非负且迭代不超上限", r.depthCm >= 0.0 && r.iterations <= 96)
                assertEquals("#$i[$label] 确定性", r, Epa.penetration(a, b))
            }
        }
    }

    private fun degeneratePair(gapLog: Int, mix: Int, tilt: Int): Pair<Capsule, Capsule> {
        val rA = 3.475935828877006
        val rB = 1.3361375782450797
        val lenA = 18.36
        val lenB = 2.2
        val gap = Math.pow(10.0, gapLog.toDouble())
        val lat = rA + rB + gap * ((mix % 4) - 1.5)
        val ax = gap * ((mix / 4) - 1.5)
        val ang = tilt * Math.PI / 8
        return Capsule(Vec3.ZERO, Vec3(0.0, -lenA, 0.0), rA) to Capsule(
            Vec3(lat, -lenA / 2 + ax, Math.cos(ang) * lenB),
            Vec3(lat + Math.sin(ang) * lenB, -lenA / 2 + ax - lenB * Math.cos(ang),
                Math.cos(ang) * lenB + Math.sin(ang) * lenB),
            rB,
        )
    }

    // ── ③ CONTACT_DIST 绝对口径与入口带三档 ────────────────────────────

    @Test
    fun CONTACT_DIST保持绝对物理口径并在KDoc声明不相对化() {
        assertEquals("入口带原值 1e-7 cm 不改", 1e-7, constOf(epaSrc, "CONTACT_DIST"), 0.0)
        assertTrue(epaSrc.contains("物理口径"))
        assertTrue(epaSrc.contains("849 保持绝对不相对化"))
        assertEquals("入口门只与绝对间隙比较", 1, Regex("gjk\\.distanceCm > CONTACT_DIST").findAll(strippedEpa()).count())
    }

    @Test
    fun 入口带三档_固定绝对间隙跨形体尺度null与非null契约不变() {
        val gaps = listOf(0.5e-7 to "0.5x", 1.0e-7 to "1x", 2.0e-7 to "2x")
        for ((label, s) in scales()) {
            for ((gap, tag) in gaps) {
                val a = Sphere(Vec3.ZERO, 1.0 * s)
                val b = Sphere(Vec3(2.0 * s + gap, 0.0, 0.0), 1.0 * s)
                val gjk = Gjk.distance(a, b)
                val epa = Epa.penetration(a, b)
                assertEquals("[$tag,$label] null ⇔ distanceCm > 1e-7", gjk.distanceCm > 1e-7, epa == null)
                when (tag) {
                    "0.5x" -> {
                        assertNotNull("[$tag,$label] 入门必非 null", epa)
                        assertEquals("[$tag,$label] 分离近贴深度 0", 0.0, epa!!.depthCm, 0.0)
                        assertEquals("[$tag,$label] 显式退化", KernelStatus.Degenerate, epa.status)
                    }
                    "2x" -> assertNull("[$tag,$label] 超门必 null", epa)
                }
            }
        }
        // 负控制：若把入口带相对化（VIS_REL·L），微档 0.5× 入门会翻 null
        val relativizedSmall = constOf(epaSrc, "VIS_REL") * 1.0
        assertTrue("相对化入口带会小于 5e-8（故本单禁止相对化）", 5e-8 > relativizedSmall)
    }

    // ── ④ EPA_MAX_ITER 集中登记 ───────────────────────────────────────

    @Test
    fun EPA_MAX_ITER补登记822集中表且标source_engineering不随尺度变() {
        assertEquals("集中表值保持 96", 96.0, constOf(gjkSrc, "EPA_MAX_ITER"), 0.0)
        assertTrue("集中表须标 source=engineering", gjkSrc.contains("source=engineering"))
        assertEquals("Epa.kt 不得重复定义 EPA_MAX_ITER", 0, Regex("const val EPA_MAX_ITER =").findAll(strippedEpa()).count())
        assertTrue("Epa.kt 须引用集中表常量", strippedEpa().contains("while (iter < EPA_MAX_ITER)"))
        for ((label, s) in scales()) {
            val a = Box(Vec3.ZERO, Vec3(1.0 * s, 1.0 * s, 1.0 * s))
            val b = Box(Vec3(1.5 * s, 0.0, 0.0), Vec3(1.0 * s, 1.0 * s, 1.0 * s))
            val r = Epa.penetration(a, b)!!
            assertTrue("[$label] 迭代不得超过固定上限 96", r.iterations <= 96)
        }
    }

    // ── 840 DUP 收紧不回归 ────────────────────────────────────────────

    @Test
    fun 保留840_DUP相对收紧行为与读数锚点() {
        fun pairOfScale(targetL: Double): Pair<Sphere, Sphere> {
            val r = targetL / (4.0 * sqrt(3.0))
            val s = Sphere(Vec3.ZERO, r)
            return s to s
        }
        val (a10, b10) = pairOfScale(10.0)
        val (a100, b100) = pairOfScale(100.0)
        val (a1000, b1000) = pairOfScale(1000.0)
        assertEquals(1e-22, dupTolSq(a10, b10), 1e-29)
        assertEquals(1e-20, dupTolSq(a100, b100), 1e-27)
        assertEquals(1e-18, dupTolSq(a1000, b1000), 1e-25)
        assertEquals("平方律不变", 100.0, dupTolSq(a100, b100) / dupTolSq(a10, b10), 1e-6)

        val box = Box(Vec3.ZERO, Vec3(1.0, 1.0, 1.0))
        val r = Epa.penetration(box, Box(Vec3(1.5, 0.0, 0.0), Vec3(1.0, 1.0, 1.0)))!!
        assertEquals(3, r.iterations)
        assertEquals(0.5, r.depthCm, 0.0)
    }
}
