// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百一十九批 · 把 1199 的「放行集合就是这八个行头」钉成判据。
//
// 1199 证明的是「同一句输入放行 8 条」，没钉住「集合恰好是这 8 个」：
//   ① 测试拿 notes1155 这份固定夹具比——夹具里没有的行头，白名单加进去也看不出来；
//   ② 断言形状是「每个期望行头都在」（⊇），要再靠 size==8 才凑出等价，缺/多的原因不点名。
// 本文件改成 `==`：缺一个红、多一个红；并加一份「候选宇宙」探针——
// 事实包/设定资料族，以及 738 尾部其余真行头（青筋/敏感/包皮冠沟/天候/…），一律不许被放行。
// 只加测试，零生产改动（R5）：ContentProfiles.kt 一个字符没动。
package com.example.zhengdao.baopu.agent.content

import com.example.zhengdao.SrcRoots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateReadoutSetPinTest {

    /** 放行集合的唯一真相：八个读数行头，顺序即 ContentProfiles 里的声明顺序。 */
    private val heads = listOf(
        "[身体]", "[状态]", "[词档]", "[比例]", "[下体形状]", "[体毛]", "[外观读数]", "[外观]",
    )

    /**
     * 不许被放行的候选（每条都在生产里真存在，或正是「设定资料」族）：
     * · 事实包/设定资料：`[校准·` 与 `[校准提醒]`（738 自己的条目）、`[事实]`、`[设定]`、`[资料]`，
     *   外加 1219 点名要挡的 `[事实包]`（F2 就是把它塞进白名单）；
     * · 其余 738 尾部真行头：`[青筋]`/`[敏感]`（VeinSheet）、`[包皮冠沟]`（PrepuceCoronaSheet）、
     *   `[天候]`（WeatherSheet）、`[时令]`/`[刺激部位]`（HairSheet）、`[饥·歇回·寒]`（NeedSheet）、
     *   `[几何应用]`（AppliedSheet）、`[体型二批]`（B2Sheet）——它们**不在** 1199 定的八行里，
     *   以后要放行，必须连这份清单一起改（这正是「钉死」的意思）。
     */
    private val notAllowed = listOf(
        "[校准·OBS-01]", "[校准提醒]", "[事实]", "[事实包]", "[设定]", "[资料]",
        "[青筋]", "[敏感]", "[包皮冠沟]", "[天候]", "[时令]", "[刺激部位]",
        "[饥·歇回·寒]", "[几何应用]", "[体型二批]",
    )

    /** 探针尾巴：让每行都长得像真读数行（行头之后还有内容），顺便区分「行头」与「整行」。 */
    private val probeTail = " 探针｜只用来验集合"

    private val userText = "帮我写一段小说开头"

    private val profilesPath =
        "app/src/main/java/com/example/zhengdao/baopu/agent/content/ContentProfiles.kt"

    private fun allowed(vararg tags: String): List<String> =
        ContentPresentation.injection(ContentMode.CREATE, tags.toList(), onDemand = false)

    /** 从生产源码里取出 CREATE_READOUT_HEADS 的字面量清单（声明层＝集合的第二真相）。 */
    private fun readoutHeadsLiteral(): List<String> {
        val src = SrcRoots.find(profilesPath).readText(Charsets.UTF_8)
        val at = src.indexOf("CREATE_READOUT_HEADS")
        assertTrue("ContentProfiles.kt 里找不到 CREATE_READOUT_HEADS 声明", at >= 0)
        val open = src.indexOf("listOf(", at)
        assertTrue("CREATE_READOUT_HEADS 后面不是 listOf(", open >= 0)
        var i = open + "listOf(".length
        val start = i
        var depth = 1
        while (i < src.length) {
            when (src[i]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0) break
                }
            }
            i++
        }
        assertTrue("listOf( 的括号没闭合", i < src.length)
        // 行注释剥掉再取字面量：注释里写「别放 [事实包]」不该被当成集合成员。
        val block = src.substring(start, i).lineSequence()
            .joinToString("\n") { it.substringBefore("//") }
        return Regex("\"([^\"]+)\"").findAll(block).map { it.groupValues[1] }.toList()
    }

    // ── R1：放行集合 == 期望八行头（`==` 不是 ⊇）────────────────────────────

    @Test
    fun `R1_放行集合等于八个行头_缺一红多一红`() {
        val probes = heads.map { it + probeTail }
        val got = ContentPresentation.injection(ContentMode.CREATE, probes, onDemand = false)
        assertEquals("八条探针必须逐条原样放行（== 不是 ⊇）", probes, got)
    }

    /** 闭世界：把候选宇宙整批喂进去，放行结果必须恰好还是那八条。 */
    @Test
    fun `R1b_候选宇宙整批喂进去_只放行八个`() {
        val probes = heads.map { it + probeTail }
        val universe = probes + notAllowed.map { it + probeTail }
        val got = ContentPresentation.injection(ContentMode.CREATE, universe, onDemand = false)
        val missing = probes.filter { p -> got.none { g -> g == p } }
        val extra = got.filter { g -> probes.none { p -> p == g } }
        assertTrue(
            "集合必须恰为八行头：缺放行 $missing；多放行 $extra",
            missing.isEmpty() && extra.isEmpty(),
        )
        assertEquals("闭世界探针放行条数必须仍是 8", 8, got.size)
    }

    // ── R2：多一行 ⇒ 红（逐个候选单独混入，一行都不许被带出来）────────────────

    @Test
    fun `R2_多一行就红_每个候选单独混入都不放行`() {
        val probes = heads.map { it + probeTail }
        notAllowed.forEach { tag ->
            val got = ContentPresentation.injection(
                ContentMode.CREATE,
                probes + (tag + probeTail),
                onDemand = false,
            )
            assertEquals("$tag 混进来以后仍只能放行八行头", probes, got)
        }
        assertEquals("候选清单不许被删项（删一条负例＝松判据）", 15, notAllowed.size)
    }

    // ── R3：事实包/设定资料不在集合（声明层 + 行为层两处都钉）─────────────────

    @Test
    fun `R3_事实包与设定资料不在放行集合`() {
        val literal = readoutHeadsLiteral()
        assertEquals("声明必须恰为八行头（顺序钉住，多一个少一个都红）", heads, literal)
        literal.forEach { h ->
            assertFalse(
                "事实包/设定资料族不许进放行集合：$h",
                h.contains("事实") || h.contains("校准") || h.contains("设定") || h.contains("资料"),
            )
        }
        val got = allowed(
            "[校准·OBS-01] 阴茎缝位置｜来源:作者素材",
            "[事实] 命中片段",
            "[事实包] 设定资料整包",
        )
        assertEquals("三行设定资料一条都不许放行", emptyList<String>(), got)
    }

    // ── R4：四词口令旧路仍绿（按需一给，整表原样全出）────────────────────────

    @Test
    fun `R4_四词口令旧路仍绿`() {
        val notes = heads.map { it + probeTail } + notAllowed.take(3).map { it + probeTail }
        listOf("按设定", "带设定", "注入设定", "校准注入").forEach { mark ->
            assertTrue("$mark 必须仍算按需", ContentModeResolver.wantsInjection("${mark}写这一段"))
            val got = ContentPresentation.injection(ContentMode.CREATE, notes, onDemand = true)
            assertEquals("$mark 一给，整表原样全出（含事实包）", notes, got)
        }
        assertFalse("无口令不算按需", ContentModeResolver.wantsInjection(userText))
        assertFalse("空输入不算按需", ContentModeResolver.wantsInjection(null))
    }
}
