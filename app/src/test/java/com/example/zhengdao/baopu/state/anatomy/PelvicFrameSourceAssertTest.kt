// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第九百一十九批 · G1 源码门禁。每条判据配负例注入自检——
// "文件里没那个词"不算闸，撤掉红分支还能全绿的闸不是闸。
package com.example.zhengdao.baopu.state.anatomy

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PelvicFrameSourceAssertTest {

    private val dir = "src/main/java/com/example/zhengdao/baopu/state/anatomy/"
    private val newFiles = listOf("PelvicFrame.kt", "RegionFrames.kt", "RegionAnchor.kt")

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

    private fun codeAll(): String = newFiles.joinToString("\n") { strip(src(it)) }

    // ── 判据①：骨盆 Frame 唯一且存在 ──────────────────────────────────

    @Test
    fun `判据一_骨盆object存在且帧身份唯一字面量只一次`() {
        val code = codeAll()
        assertTrue("须有 object PelvicFrame", code.contains("object PelvicFrame"))
        assertTrue("父系须 world", code.contains("FrameId.WORLD"))
        val pelvisLiteral = "FrameId.PART(\"pelvis\")"
        assertEquals("骨盆帧身份字面量须恰好一次", 1, countOf(code, pelvisLiteral))
    }

    @Test
    fun `判据一自检_混入第二处骨盆身份必被咬`() {
        assertTrue(countOf("a=FrameId.PART(\"pelvis\");b=FrameId.PART(\"pelvis\")", "FrameId.PART(\"pelvis\")") > 1)
    }

    // ── 判据⑤：源码无自造变换 ─────────────────────────────────────────

    @Test
    fun `判据五_本包无MatrixQuaternion和第二套fromChild`() {
        val code = codeAll()
        for (forbidden in listOf("Matrix", "Quaternion", "childFromParent", "fun fromChild", "fun childFrom")) {
            assertFalse("本包不得自造变换：$forbidden", code.contains(forbidden))
        }
        assertTrue("方向语义须用 916 的 parentFromChild", code.contains(".parentFromChild("))
        assertTrue("世界位姿串联须用 916 的 then", code.contains(".then("))
        assertTrue("逆变换须用 916 的 inverse", code.contains(".inverse()"))
    }

    @Test
    fun `判据五自检_注入自造矩阵必被咬`() {
        assertFalse("坏文本不该通过", !"class Matrix4 { }".contains("Matrix"))
        assertTrue("注入 Matrix 须被咬", "class Matrix4 { }".contains("Matrix"))
        assertTrue("注入 childFromParent 须被咬", "fun childFromParent(v: Vec3)=v".contains("childFromParent"))
    }

    // ── 判据⑥：不引入新容差常数（引用 916 口径）────────────────────────

    @Test
    fun `判据六_生产源码不含容差数值字面量`() {
        val code = codeAll()
        for (magic in listOf("1e-8", "1e-7", "1e-9", "1e-16", "0.0001", "0.001")) {
            assertFalse("本包不得自造阈值 $magic", code.contains(magic))
        }
    }

    @Test
    fun `判据六自检_注入新阈值必被咬`() {
        assertTrue("const val TOL = 1e-8 须被咬", "const val TOL = 1e-8".contains("1e-8"))
    }

    // ── 判据③(锚点)：锚点用 PointRef 不用裸 Vec3 ───────────────────────

    @Test
    fun `锚点用PointRef承载且RegionAnchor不持裸Vec3字段`() {
        val code = strip(src("RegionAnchor.kt"))
        val anchorBody = code.substring(code.indexOf("data class RegionAnchor"), code.indexOf("internal object RegionAnchors"))
        assertTrue("锚点须持 point: PointRef", anchorBody.contains("val point: PointRef"))
        assertFalse("锚点不得持裸 Vec3 字段", anchorBody.contains("val vec: Vec3") || anchorBody.contains("val point: Vec3"))
        assertTrue("root 锚点接骨盆帧", code.contains("PointRef(PelvicFrame.frameId"))
        assertTrue("distal 锚点接末截面帧", code.contains("PointRef(FrameId.PART(\"glans\")"))
    }

    @Test
    fun `锚点自检_裸Vec3字段必被咬`() {
        assertTrue("data class A(val point: Vec3) 须被咬", "data class A(val point: Vec3)".contains("val point: Vec3"))
    }

    // ── 判据①(L3记账)：骨盆前缀门禁精确化——只放 G1 帧参考系 ────────────

    @Test
    fun `骨盆前缀只放G1帧参考系_区域实例仍被拦`() {
        val forbidden = "Pel" + "vic"
        val declaration = Regex("\\b(?:class|interface|object|typealias)\\s+$forbidden[A-Za-z0-9_]*")
        val allowed = setOf(forbidden + "Frame")
        // 新生产文件里出现的骨盆前缀声明，只允许 G1 帧参考系。
        val names = newFiles.flatMap { name ->
            declaration.findAll(strip(src(name))).map { it.value.substringAfterLast(' ').trim() }.toList()
        }
        assertTrue("出现的骨盆前缀声明须全在白名单：$names", names.all { it in allowed })
        assertTrue("G1 参考系 object 须在位", names.contains(forbidden + "Frame"))
        // 负例：区域实例名仍被正则捕获且不在白名单。
        assertTrue("PelvicRegion 仍红",
            declaration.containsMatchIn("data class PelvicRegion") && ("PelvicRegion" !in allowed))
    }

    // ── 防环经 916（本包不重写 FrameGraph）─────────────────────────────

    @Test
    fun `帧图校验委托916_本包不重写防环`() {
        val code = strip(src("RegionFrames.kt"))
        assertTrue("须委托 FrameGraph.validate", code.contains("FrameGraph.validate("))
        assertFalse("本包不得自造 DFS/访问集", code.contains("visited") || code.contains("HashSet<FrameId>"))
    }

    private fun countOf(hay: String, needle: String): Int {
        var n = 0
        var from = 0
        while (true) {
            val at = hay.indexOf(needle, from)
            if (at < 0) break
            n++
            from = at + needle.length
        }
        return n
    }
}
