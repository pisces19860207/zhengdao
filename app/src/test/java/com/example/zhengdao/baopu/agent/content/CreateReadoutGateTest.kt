// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百九十九批 · CREATE 默认放行读数行的靶心判据。
// 输入原文逐字取自 1155 真机取证 e2e1155.txt:67-77（用 1155-取证夹具 的两个 json 真跑产出）。
// 同一句「帮我写一段小说开头」：改前 738 尾部 0 条身体行 ⇒ 改后 ≥6 条。
// 八行头白名单放行读数；三条 [校准·OBS-*] 是设定资料/事实包，仍走 ON_DEMAND 口令。
package com.example.zhengdao.baopu.agent.content

import com.example.zhengdao.baopu.agent.ModeSource
import com.example.zhengdao.baopu.agent.ModeVerdict
import com.example.zhengdao.baopu.agent.WorkMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CreateReadoutGateTest {

    /** 1155 真机 738 尾部 11 条原文（顺序逐字照抄，去掉取证日志的 [n] 序号）。 */
    private val notes1155 = listOf(
        "[身体] 176cm · 体脂25% · 肌肉档3 · 肩峰宽40.0cm · 胸/腰:30.0/26.4cm · 腹型/骨架/臀围:未接入",
        "[状态] turgor:未接入 · 出汗:未接入 · 心率档:未接入 · 疲劳:未接入（658已合·档源与turgor各挂单）",
        "[词档] 根部/柱身/阴茎缝/龟头/龟头冠/冠状沟/系带/尿道口/包皮/阴囊/睾丸/精索/耻骨区",
        "[校准·OBS-01] 阴茎缝位置／默认形态（脊与沟两说）／与阴囊中缝的连续性／可见条件｜来源:作者素材＋补缺(13区-阴茎缝.md)｜asOf:2026-11-18",
        "[校准·OBS-02] 潮红可见部位／两种红的起点之分／心跳的可见形式／主观与触感两层｜来源:作者素材＋补缺(状态词-心率与潮红.md)｜asOf:2026-11-18",
        "[校准·OBS-03] 湿布贴合／色深与水痕推进／透与不透的成立条件／湿态声音与温度｜来源:作者素材＋补缺(衣物-湿透贴体.md)｜asOf:2026-11-18",
        "[比例] 身高档=高；头身比档=成年；肩宽档=中；体型档=未定（○本项目约定）",
        "[下体形状] 长=中；粗=中等；弯=直；头型=半球；皮量=适中；发育档=定型；时相=勃起；层级=复合代理（○本项目约定）",
        "[体毛] 分布=无｜形状=absent(未声明)｜边界=absent(未声明)｜体味=absent(未声明)｜位点=absent(未声明)（○本项目约定；非测量）",
        "[外观读数] role=shenyan|src=FORM+CASTING|fields=13|height_cm=SINGLE|weight_kg=SINGLE|body_fat_pct=SINGLE|shoulder_ratio=SINGLE|arm_span_ratio=SINGLE|head_body_ratio=SINGLE|muscle_grade=SINGLE|skin.elasticity=SINGLE|skin.hair=SINGLE|genital.length_erect_mm=SINGLE|head_fraction=SINGLE|genital.flaccid=SINGLE|cast.g.pubic_hair_spread=SINGLE|conflict=0|unverified=0|gap=1|omit=2|verdict=GREEN",
        "[外观] 这张卡尚未设定外观",
    )

    /** 八个读数行头——白名单；顺序与 ContentProfiles.CREATE_READOUT_HEADS 一致。 */
    private val readoutHeads = listOf(
        "[身体]", "[状态]", "[词档]", "[比例]", "[下体形状]", "[体毛]", "[外观读数]", "[外观]",
    )

    private val userText = "帮我写一段小说开头"

    /**
     * 创作轮的前提：会话设置选了创作档（990 有真来源 ⇒ Present），文本才是那句普通小说开头。
     * 不靠文本特征判 CREATE——"帮我写一段小说开头"里没有"写小说"这个连续词，
     * Absent 会从严落 WORK（1164 既有口径，本单不改）；写作轮真实路径是会话设置。
     */
    private fun modeOf(text: String): ContentMode = ContentModeResolver.resolve(
        ModeVerdict.Present(WorkMode.CREATE, ModeSource.SESSION_SETTING),
        ContentSignals(text = text),
    ).mode

    /** 把两段注入原文落成磁盘文件，报告直接贴这里，不靠人眼抄。 */
    private fun dump(tag: String, lines: List<String>) {
        val cwd = File(System.getProperty("user.dir"))
        val root = if (File(cwd, "app/src").isDirectory) cwd else (cwd.parentFile ?: cwd)
        val out = File(root, "app/build/zd1199/readout-$tag.txt")
        out.parentFile?.mkdirs()
        out.writeText(buildString {
            append("输入 = ").append(userText).append('\n')
            append("内容档 = CREATE（会话设置创作档）｜onDemand = false（无四词口令）\n")
            append("条数 = ").append(lines.size).append('\n')
            lines.forEachIndexed { i, s -> append("  [").append(i + 1).append("] ").append(s).append('\n') }
        }, Charsets.UTF_8)
    }

    @Test
    fun `靶心_同一句小说开头_改后至少6条读数行`() {
        val mode = modeOf(userText)
        assertEquals(ContentMode.CREATE, mode)
        assertFalse("这句没有四词口令", ContentModeResolver.wantsInjection(userText))
        val got = ContentPresentation.injection(mode, notes1155, onDemand = false)
        dump("result", got)
        assertTrue("靶心红：CREATE 默认读数行 ≥6，实得 ${got.size}", got.size >= 6)
        assertEquals(8, got.size)
        readoutHeads.forEach { h ->
            assertTrue("缺行头 $h", got.any { it.startsWith(h) })
        }
        assertEquals("事实包不许默认放行", 0, got.count { it.startsWith("[校准·") })
    }

    @Test
    fun `R2_事实包仍按需_四词口令一给全出`() {
        val off = ContentPresentation.injection(ContentMode.CREATE, notes1155, onDemand = false)
        assertEquals(0, off.count { it.startsWith("[校准·") })
        val on = ContentPresentation.injection(ContentMode.CREATE, notes1155, onDemand = true)
        assertEquals("口令给出后 11 条照旧全出", 11, on.size)
        assertEquals(3, on.count { it.startsWith("[校准·") })
    }

    @Test
    fun `R3_WORK仍全量_TOOL仍空表`() {
        assertEquals(notes1155, ContentPresentation.injection(ContentMode.WORK, notes1155, onDemand = false))
        assertEquals(emptyList<String>(), ContentPresentation.injection(ContentMode.TOOL, notes1155, onDemand = true))
    }

    @Test
    fun `R4_四词口令仍可用`() {
        listOf("按设定", "带设定", "注入设定", "校准注入").forEach { mark ->
            assertTrue("$mark 必须仍算按需", ContentModeResolver.wantsInjection("${mark}写这一段"))
        }
        assertFalse(ContentModeResolver.wantsInjection(userText))
        assertFalse(ContentModeResolver.wantsInjection(null))
    }

    @Test
    fun `R5_既有用例的事实包输入仍空`() {
        val oldNotes = listOf("[校准] 身体三行", "[事实] 命中片段")
        assertEquals(
            "既有 R3_F1 的输入不是读数行，必须仍空",
            emptyList<String>(),
            ContentPresentation.injection(ContentMode.CREATE, oldNotes, onDemand = false),
        )
    }
}
