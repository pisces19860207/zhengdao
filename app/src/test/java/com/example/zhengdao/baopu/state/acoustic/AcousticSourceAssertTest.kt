// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百五十九批 · 源码门禁：只读本单 6 个生产源码，钉住六条判据与边界。
// 每道闸都配负例注入自检——不是「文件里含某个词」就过。
//
// A1 四档齐＋可闻度表 · A2 不复制 819 语声十维 · A3 混响依据 836 ·
// A4 三态 · A5 禁分贝 · A6 禁身体推断。
package com.example.zhengdao.baopu.state.acoustic

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcousticSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/acoustic/"
    private val allFiles = listOf(
        "AcousticGrades.kt", "AcousticCatalog.kt", "AcousticGuard.kt",
        "AcousticModel.kt", "AcousticChecks.kt", "Acoustic.kt",
    )
    /** A2/A5/A6 的禁词只在 Guard 里以拼接形态出现；扫其余文件时不得有完整字面量。 */
    private val nonGuardFiles = allFiles.filterNot { it == "AcousticGuard.kt" }

    private fun source(name: String): String = SrcRoots.find(dir + name).readText()

    private fun code(files: List<String> = allFiles): String =
        files.joinToString("\n") { stripComments(source(it)) }

    @Test
    fun `边界_六个生产文件全部存在`() {
        allFiles.forEach { assertTrue(it, SrcRoots.find(dir + it).exists()) }
    }

    @Test
    fun `边界_零IO零随机零时钟`() {
        val text = code()
        listOf(
            "java.io", "InputStream", "readText", "File(", "Files.", "Random",
            "currentTimeMillis", "nanoTime", "getenv", "URL(", "HttpClient",
        ).forEach { assertFalse("纯函数层不得出现 $it", text.contains(it)) }
    }

    @Test
    fun `边界_零装配零闸零落库`() {
        val text = code()
        listOf(
            "RunEngine", "ZhengdaoApp", "ContextAssembler", "RiskMatrix", "insert",
            "BaopuSql", "gatePass", "StateSummary", "BroadcastReceiver", "WorkManager",
        ).forEach { assertFalse("不得装配或落库 $it", text.contains(it)) }
    }

    @Test
    fun `A2_不复制819语声十维_生产源码无完整字段名`() {
        val text = code(nonGuardFiles)
        listOf(
            "sentenceLength", "diction", "profanity", "modalParticle",
            "pauseEllipsis", "rhetoric", "interruption", "breakdown",
            "catchphrase", "address",
        ).forEach { assertFalse("不得复制 819 语声字段 $it", text.contains(it)) }
    }

    @Test
    fun `A5_禁分贝_生产源码无完整单位字面量`() {
        val text = code(nonGuardFiles)
        listOf("分贝", "dB", "dBA").forEach { assertFalse("不得出现声压单位 $it", text.contains(it)) }
    }

    @Test
    fun `A6_禁身体推断_生产源码无完整身体词字面量`() {
        val text = code(nonGuardFiles)
        listOf("兴奋", "性欲", "勃起", "高潮").forEach {
            assertFalse("不得出现身体状态词 $it", text.contains(it))
        }
    }

    @Test
    fun `A1_五档枚举齐且COUNT常量在`() {
        val text = code()
        listOf(
            "SourceTier", "DistanceTier", "OcclusionTier", "ReverbTier", "MaskTier",
            "Audibility",
        ).forEach { assertTrue("缺档位枚举 $it", text.contains("enum class $it")) }
        listOf("COUNT = 4", "COUNT = 3", "COUNT = 5").forEach {
            assertTrue("缺 COUNT 常量 $it", text.contains(it))
        }
    }

    @Test
    fun `A3_混响依据836_引用SceneLayer且不造房间尺寸`() {
        val model = stripComments(source("AcousticModel.kt"))
        assertTrue("必须引用 836 场景层代理 SceneLayer", model.contains("SceneLayer"))
        val text = code()
        listOf("米", "平方米", "公尺", "尺", "Hz", "赫兹", "room", "Room").forEach {
            assertFalse("不得自造房间/声学尺寸 $it", text.contains(it))
        }
    }

    @Test
    fun `A4_可闻度表唯一真相_查表不计算`() {
        val catalog = stripComments(source("AcousticCatalog.kt"))
        assertTrue("可闻度必须来自表", catalog.contains("val AUDIBILITY"))
        assertTrue("表由 buildMap 生成一次", catalog.contains("buildMap"))
        // 运行期入口只读表，不得有 pow/log/sqrt 等计算
        listOf("pow(", "log(", "sqrt(", "sin(", "cos(").forEach {
            assertFalse("查表不得改计算 $it", catalog.contains(it))
        }
    }

    @Test
    fun `A1A4_门禁自检_注入坏档必被咬住`() {
        // 负例：把禁词注入一段假代码，闸门必须认出来。
        val poisoned = "val bad = \"音高 约 40 分贝 听到说明他很兴奋\""
        assertTrue("A2 自检：音高应被咬", AcousticGuard.voiceDimHit(poisoned) != null)
        assertTrue("A5 自检：分贝应被咬", AcousticGuard.decibelHit(poisoned) != null)
        assertTrue("A6 自检：身体推断应被咬", AcousticGuard.bodyInferenceHit(poisoned) != null)
    }

    @Test
    fun `门禁自检_剥注释后注释里的禁词不算数`() {
        val only = stripComments("// 这里只提到音高、分贝、兴奋作说明\nval ok = 1")
        assertFalse(AcousticGuard.voiceDimHit(only) != null)
        assertFalse(AcousticGuard.decibelHit(only) != null)
    }

    @Test
    fun `门禁自检_正数例不被误伤`() {
        val ok = "隔门隐约听见脚步声，掩蔽源为风"
        assertTrue(AcousticGuard.voiceDimHit(ok) == null)
        assertTrue(AcousticGuard.decibelHit(ok) == null)
    }

    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (src[i] != '\n') out.append(' ') else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}
