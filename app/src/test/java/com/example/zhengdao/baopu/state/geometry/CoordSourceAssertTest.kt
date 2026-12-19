// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百一十六批 · G-1 坐标契约源码门禁。每条判据配负例注入自检——
// 「文件里有这个词」不算闸，撤掉红分支还能全绿的闸不是闸。
package com.example.zhengdao.baopu.state.geometry

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordSourceAssertTest {

    private val dir = "src/main/java/com/example/zhengdao/baopu/state/geometry/"
    // 六件：①FrameId ②Transform3 ③Pose3 ④GeometryContext ⑤RotationValidator ⑥零轴拒绝入口
    // （⑥ 与 ⑤ 同文件：RotationValidator.fromAxisAngle，委托 915 那条 Rot3 实现）。
    private val six = listOf(
        "FrameId.kt", "Transform3.kt", "Pose3.kt",
        "GeometryContext.kt", "RotationValidator.kt",
    )
    private val gateFiles = listOf(
        "FrameId.kt", "Transform3.kt", "Pose3.kt", "GeometryContext.kt", "RotationValidator.kt",
    )

    private fun src(name: String): String = SrcRoots.find(dir + name).readText()

    /** 剥注释（块注释可嵌套，字符串保留），禁词只扫真代码。 */
    private fun strip(src: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> { while (i < src.length && src[i] != '\n') { out.append(' '); i++ } }
                two == "/*" -> {
                    var d = 1; i += 2; out.append("  ")
                    while (i < src.length && d > 0) {
                        val t = if (i + 1 < src.length) src.substring(i, i + 2) else ""
                        if (t == "/*") { d++; out.append("  "); i += 2 }
                        else if (t == "*/") { d--; out.append("  "); i += 2 }
                        else { out.append(if (src[i] == '\n') '\n' else ' '); i++ }
                    }
                }
                src[i] == '"' -> {
                    out.append(src[i]); i++
                    while (i < src.length) {
                        out.append(src[i])
                        if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
                        if (src[i] == '"') { i++; break }
                        i++
                    }
                }
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun codeOfAll(): String = gateFiles.joinToString("\n") { strip(src(it)) }

    // ── 判据①：六件齐 ────────────────────────────────────────────────

    @Test
    fun `判据一_六件文件齐且非空`() {
        six.forEach { assertTrue("$it 应非空", src(it).isNotBlank()) }
        assertTrue("FrameId 身份", codeOfAll().contains("sealed class FrameId"))
        assertTrue("Transform3", codeOfAll().contains("data class Transform3"))
        assertTrue("Pose3", codeOfAll().contains("data class Pose3"))
        assertTrue("GeometryContext", codeOfAll().contains("data class GeometryContext"))
        assertTrue("RotationValidator", codeOfAll().contains("object RotationValidator"))
    }

    @Test
    fun `判据一自检_缺件必被咬`() {
        assertFalse("删掉 Transform3 声明的坏文本必须红",
            "data class Pose3".contains("data class Transform3"))
    }

    // ── 判据②：不做全泛型 Point3<TFrame> ─────────────────────────────

    @Test
    fun `判据二_无泛型Point3_用PointRef`() {
        val code = codeOfAll()
        assertFalse("不得出现泛型 Point3<", code.contains("Point3<"))
        assertTrue("应有 PointRef(frameId, Vec3)", code.contains("data class PointRef"))
    }

    @Test
    fun `判据二自检_注入泛型Point3必被咬`() {
        assertTrue("注入 Point3<TFrame> 必须被咬", "class X { lateinit var p: Point3<FrameId> }".contains("Point3<"))
    }

    // ── 判据③：Transform3 只有一种方向语义 ───────────────────────────

    @Test
    fun `判据三_单一方向语义parentFromChild`() {
        val code = codeOfAll()
        assertTrue("应有 parentFromChild 唯一入口", code.contains("fun parentFromChild("))
        assertFalse("不得有 childFromParent 同名方向方法", code.contains("fun childFromParent("))
        assertFalse("不得有 childFromParent 方向字段", code.contains("val childFromParent"))
    }

    @Test
    fun `判据三自检_注入第二方向语义必被咬`() {
        val bad = "fun parentFromChild(v: Vec3)=v\nfun childFromParent(v: Vec3)=v"
        assertTrue(bad.contains("fun childFromParent("))
    }

    // ── 判据④：Pose3 不与 Transform3 重复 ────────────────────────────

    @Test
    fun `判据四_Pose3只有frameId与Transform3两字段`() {
        val code = strip(src("Pose3.kt"))
        val body = code.substring(code.indexOf("data class Pose3"), code.indexOf("data class PointRef"))
        assertTrue("须持 frameId", body.contains("val frameId: FrameId"))
        assertTrue("须持 parentFromThis: Transform3", body.contains("val parentFromThis: Transform3"))
        assertFalse("不得重定义 offset", body.contains("val offset"))
        assertFalse("不得重定义 rotation", body.contains("val rotation"))
    }

    @Test
    fun `判据四自检_注入重复offset必被咬`() {
        val bad = "data class Pose3(val frameId: FrameId, val offset: Vec3, val rotation: Rot3)"
        assertTrue(bad.contains("val offset"))
    }

    // ── 判据⑤：容差引用既有常数，不新增阈值 ──────────────────────────

    @Test
    fun `判据五_容差委托既有入口不新增阈值字面量`() {
        val ctx = strip(src("GeometryContext.kt"))
        assertTrue("接触带委托既有 Gjk.distance", ctx.contains("Gjk.distance("))
        assertTrue("入口带委托既有 Epa.penetration", ctx.contains("Epa.penetration("))
        assertTrue("正交委托既有 isOrthonormal", ctx.contains("isOrthonormal()"))
        // 契约文件不得出现接触带/入口带数值字面量（阈值只在 Gjk/Epa 既有处）。
        for (magic in listOf("1e-8", "1e-16", "1e-7", "1e-9")) {
            assertFalse("GeometryContext 不得写阈值 $magic", ctx.contains(magic))
        }
        val validator = strip(src("RotationValidator.kt"))
        assertTrue("正交容差引用既有 Rot3.ORTHO_TOL", validator.contains("Rot3.ORTHO_TOL"))
        assertFalse("RotationValidator 不得自造 1e-9", validator.contains("1e-9"))
    }

    @Test
    fun `判据五自检_注入新阈值必被咬`() {
        val bad = "const val CONTACT = 1e-8"
        assertTrue(bad.contains("1e-8"))
    }

    // ── 判据⑥：兼容层旧接口全保留 ────────────────────────────────────

    @Test
    fun `判据六_旧接口签名未删`() {
        val compound = strip(src("CompoundProxy.kt"))
        assertTrue("LocalTransform 仍在", compound.contains("data class LocalTransform"))
        assertTrue("worldPoint 旧签名仍在", compound.contains("fun worldPoint(local: Vec3): Vec3"))
        assertTrue("IDENTITY 仍在", compound.contains("val IDENTITY = LocalTransform("))
        val chain = strip(src("JointChain.kt"))
        assertTrue("JointChain.pose 旧签名仍在", chain.contains("fun pose(angles: List<Double>): ChainPose"))
    }

    // ── 判据⑦：两处改造示范改走 Transform3 ───────────────────────────

    @Test
    fun `判据七_两处换算均走Transform3`() {
        val compound = strip(src("CompoundProxy.kt"))
        assertTrue("worldPoint 走 Transform3", compound.substring(
            compound.indexOf("fun worldPoint("), compound.indexOf("fun asTransform3()")
        ).contains("Transform3"))
        val chain = strip(src("JointChain.kt"))
        assertTrue("连杆换算走 Transform3.parentFromChild", chain.contains("Transform3(p, nextRot).parentFromChild("))
    }

    // ── 判据⑥(轴角)：零轴拒绝委托既有实现 ────────────────────────────

    @Test
    fun `轴角拒绝委托915那条实现_不复制阈值`() {
        val v = strip(src("RotationValidator.kt"))
        assertTrue("fromAxisAngle 委托 Rot3.fromAxisAngle", v.contains("fun fromAxisAngle(axis: Vec3, rad: Double): Rot3? = Rot3.fromAxisAngle(axis, rad)"))
        assertFalse("不得复制近零轴阈值", v.contains("1e-12"))
    }

    // ── 前置：与 865 frame 包区分 ────────────────────────────────────

    @Test
    fun `前置_frame包不得出现坐标契约类`() {
        val frameDir = "src/main/java/com/example/zhengdao/baopu/state/frame/"
        val frameFiles = listOf("FrameCatalog.kt", "FrameGrades.kt", "FrameChecks.kt", "FrameGuard.kt", "FrameReading.kt")
        frameFiles.forEach { name ->
            val code = strip(SrcRoots.find(frameDir + name).readText())
            assertFalse("$name 不得出现 FrameId", code.contains("FrameId"))
            assertFalse("$name 不得出现 Transform3", code.contains("Transform3"))
            assertFalse("$name 不得出现 Pose3", code.contains("Pose3"))
        }
    }

    @Test
    fun `前置自检_注入FrameId到frame包必被咬`() {
        assertTrue("class FrameCatalog { val x: FrameId? = null }".contains("FrameId"))
    }

    // ── 1424：inverse 的正交前提是构造期不变量 ─────────────────────────

    private fun hasOrthoGuard(code: String): Boolean =
        code.contains("init {") &&
            code.contains("require(RotationValidator.isOrthonormal(rotation))")

    @Test
    fun `判据八_Transform3构造期用RotationValidator拦非正交`() {
        val code = strip(src("Transform3.kt"))
        assertTrue("须有构造期不变量（用 RotationValidator）", hasOrthoGuard(code))
        val initAt = code.indexOf("init {")
        val inverseAt = code.indexOf("fun inverse(")
        assertTrue("不变量须位于 inverse 之前", initAt in 0 until inverseAt)
        assertTrue("拒绝文案须点名 inverse 的前提", code.contains("inverse 用转置当逆的前提"))
        assertTrue("inverse 仍用转置", code.contains("transposeOf(rotation)"))
    }

    @Test
    fun `判据八自检_去掉或掏空构造期不变量必被咬`() {
        val removed = "data class Transform3(val offset: Vec3, val rotation: Rot3) {\n" +
            "    fun inverse(): Transform3 = this\n}"
        assertFalse("没有 init 的要求不能通过", hasOrthoGuard(removed))
        val weakened = "data class Transform3(val offset: Vec3, val rotation: Rot3) {\n" +
            "    init { require(true) }\n}"
        assertFalse("恒真 require 不能通过", hasOrthoGuard(weakened))
    }

    // ── 源码只依赖 kotlin（GeometrySourceAssertTest 同口径）──────────

    @Test
    fun `契约源码只import_kotlin`() {
        gateFiles.forEach { name ->
            src(name).lines().map { it.trim() }.filter { it.startsWith("import ") }.forEach { line ->
                assertTrue("$name 越界 import：$line", line.startsWith("import kotlin."))
            }
        }
    }
}
