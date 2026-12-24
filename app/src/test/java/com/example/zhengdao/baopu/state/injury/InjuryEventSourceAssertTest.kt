// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百四十八批 · 源码门禁：禁词零命中（剥注释后扫全部 injury 生产源码）、
// 免责常量字面、单出口、纯函数零 IO/零随机/零时钟、并行边界不碰共享总装。
package com.example.zhengdao.baopu.state.injury

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class InjuryEventSourceAssertTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/injury/"
    private val newFiles = listOf(
        "InjuryMechanism.kt", "InjuryTable.kt", "InjuryProfile.kt",
        "InjurySheet.kt", "InjuryRoutine.kt", "InjuryChecks.kt",
    )

    /** 禁词靶子：只在门禁清单里当靶，不进生产源码（含注释）与任何输出。 */
    private val banned = listOf("骨折", "内出血", "感染", "坏死", "用药", "治疗", "手术", "预后")
    private val extraBanned = listOf("缝合", "就医", "医院", "概率")

    private fun stripped(text: String): String =
        text.replace(Regex("/\\*[\\s\\S]*?\\*/"), "").replace(Regex("//[^\\n]*"), "")

    private fun source(rel: String): String = SrcRoots.find(rel).readText()

    private fun codeOf(rel: String): String = stripped(source(rel))

    private fun allProductionFiles(): List<String> {
        val anchor = SrcRoots.find(dir + "InjuryMechanism.kt").absoluteFile
        val folder = anchor.parentFile
        val names = folder.listFiles { f -> f.isFile && f.name.endsWith(".kt") }
            ?.map { it.name }?.sorted() ?: emptyList()
        return names.map { dir + it }
    }

    @Test
    fun `防闸空转_全部injury生产源码都真被读到且剥注释后非空`() {
        val files = allProductionFiles()
        assertTrue("injury 生产源码至少 9 份，实为 ${files.size}", files.size >= 9)
        assertTrue("新增 6 份必须在列", files.containsAll(newFiles.map { dir + it }))
        for (rel in files) {
            val code = codeOf(rel)
            assertTrue("$rel 剥注释后不得为空", code.length > 100)
            assertTrue("$rel 须真是 injury 包源码", "package com.example.zhengdao.baopu.state.injury" in code)
        }
    }

    @Test
    fun `判据四_全部injury生产源码剥注释后禁词零命中`() {
        val code = allProductionFiles().joinToString("\n") { codeOf(it) }
        for (word in banned + extraBanned) {
            assertFalse("生产源码含禁词 $word", word in code)
        }
    }

    @Test
    fun `判据四_注入禁词必被咬住_闸有牙自检`() {
        val sample = codeOf(dir + "InjuryTable.kt")
        for (word in listOf("骨折", "预后", "概率")) {
            val injected = sample + "\nval probe = \"$word\"\n"
            assertTrue("注入 $word 后闸必须咬中", (banned + extraBanned).any { it in injected })
        }
    }

    @Test
    fun `判据五_免责常量字面钉死且唯一出口统一附加`() {
        val all = allProductionFiles().joinToString("\n") { source(it) }
        assertTrue("免责字面须钉死为非医疗判断", "DISCLAIMER = \"非医疗判断\"" in all)
        val sheet = source(dir + "InjurySheet.kt")
        assertTrue("须有统一附加函数", "withDisclaimer" in sheet)
        assertTrue("渲染行须走统一出口", "return withDisclaimer(body)" in sheet)
        assertTrue("须保留 render 入口", "fun render(input: InjuryInput): String = line(evaluate(input))" in sheet)
        val renderCount = Regex("fun render\\(").findAll(stripped(sheet)).count()
        assertEquals("渲染入口只留一个", 1, renderCount)
    }

    @Test
    fun `纯函数_新增源码无IO无随机无时钟`() {
        val code = newFiles.joinToString("\n") { codeOf(dir + it) }
        for (token in listOf("java.io", "Random", "currentTimeMillis", "nanoTime", "readText", "writeText", "File(")) {
            assertFalse("新增生产源码不得含 $token", token in code)
        }
    }

    @Test
    fun `并行边界_新增源码不引用共享总装与Evo决策屏`() {
        val code = newFiles.joinToString("\n") { codeOf(dir + it) }
        for (token in listOf(
            "WorldModel", "SimStep", "LoopService", "ZhengdaoApp", "DecisionCenterScreen", "Evo",
        )) {
            assertFalse("不得碰共享总装 $token（接线待 1469 合入后另接）", token in code)
        }
    }

    @Test
    fun `依据常量与口径日期真在源码里`() {
        val code = source(dir + "InjuryMechanism.kt")
        assertTrue("须有 748 来源常量", "INJURY_EVENT_SOURCE" in code)
        assertTrue("须有口径日期", "INJURY_EVENT_AS_OF" in code)
        assertTrue("口径日期须含 2026-11-24", "2026-11-24" in code)
        assertTrue("来源须点明第七百四十八批", "第七百四十八批" in code)
    }
}
