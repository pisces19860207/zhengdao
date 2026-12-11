// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
package com.example.zhengdao.ui

import com.example.zhengdao.core.TimeFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 1314（1307 真机走查三期「体检一次点了 3 次零反应」）的**反馈门禁**。
 *
 * 现场（真机 PGT-AN10 / 2.3.0-debug+b84229c，未配置态）：点下去**体检真跑了**
 * （RunLog 有「御医体检：…｜手动｜已落账｜已进队列」，体检账 5→6 行），但那一行
 * **逐像素不变**（行矩形 590,400 像素 0 差异）——用户看到的就是"点了没反应"。
 *
 * 病根不在通道未配置（体检这条链一个字都不读 provider），而在**这一行的反馈**：
 *   ① 只在跑完之后才说话 ⇒ 点下去到跑完之间一个字都不变；
 *   ② 跑完说的那句是**确定性**的 headline ⇒ 连跑两趟一字不差，看不出"又跑了一趟"。
 *
 * 所以本门禁只钉两件事（都是 UI 反馈，体检判据/落账/队列/通道流程一个字不动）：
 *   ① 跑着的时候必须有一档「正在体检…」；
 *   ② 跑完的反馈必须带这一趟的**时刻**。
 *
 * 为什么用文本门禁而不是 Compose UI 测试：与 [StateLifetimeGateTest] 同一条理由——
 * 本项目 Compose UI 测试为 0，门禁证明的是"没人把修法退回去"，真机手感归真机复验。
 */
class HealthRowFeedbackGateTest {

    private fun src(rel: String): String {
        val f = File(rel).let { if (it.exists()) it else File("app/$rel") }
        assertTrue("找不到 $rel：${f.path}", f.isFile)
        return f.readText()
    }

    /** 剥掉注释后的源码（防"注释里写一句就绿"——照 R-24 的既有做法）。 */
    private fun code(rel: String): String =
        src(rel)
            .replace(Regex("""/\*[\s\S]*?\*/"""), " ")
            .replace(Regex("""(?m)//.*$"""), " ")

    private val screen = "src/main/java/com/example/zhengdao/ui/SettingsScreen.kt"

    // ── ① 点下去当场要有反应 ────────────────────────────────────────────────

    @Test
    fun `体检行跑着的时候必须给出一档_不许点完到跑完之间一个字都不变`() {
        val s = code(screen)
        assertTrue(
            "体检行必须在 healthBusy 时改说「正在体检…」（原来只有跑完才说话 ⇒ 点了像没点）",
            s.contains("if (healthBusy)") && s.contains("R.string.settings_health_running"),
        )
        assertFalse(
            "不许退回修前那句 `value = healthNote ?: stringResource(R.string.settings_health_run_desc)`",
            s.contains("value = healthNote ?: stringResource(R.string.settings_health_run_desc)"),
        )
    }

    // ── ② 跑完的反馈必须带时刻 ──────────────────────────────────────────────

    @Test
    fun `跑完的反馈必须带这一趟的时刻_否则连跑两趟一字不差`() {
        val s = code(screen)
        assertTrue(
            "跑完那句要把时刻递给 settings_health_done（headline 是确定性的，没有时刻分不出跑没跑）",
            s.contains("TimeFormats.logStamp(at)"),
        )
        // 时刻只许走唯一真源（主源码不许自己 new SimpleDateFormat，B-补-24）
        assertFalse("不许自己建 SimpleDateFormat", s.contains("SimpleDateFormat"))
    }

    @Test
    fun `两趟相隔一秒_反馈必须不同_只靠 headline 一定相同`() {
        val t1 = 1_795_000_000_000L
        val t2 = t1 + 1_000L
        val headline = "体检：1 处没接线、9 处未取样" // 真机读数原文（确定性）

        // 反例（修前现场）：只有 headline ⇒ 连跑两趟一字不差 ⇒ 屏幕逐像素不变。
        val before1 = "上次$headline"
        val before2 = "上次$headline"
        assertEquals("修前那一档就是这样：两趟读起来完全一样", before1, before2)

        // 修后：带时刻 ⇒ 两趟读得出来。
        val after1 = "上次$headline（${TimeFormats.logStamp(t1)}）"
        val after2 = "上次$headline（${TimeFormats.logStamp(t2)}）"
        assertNotEquals("带时刻之后两趟必须读得出区别", after1, after2)
    }

    // ── ③ 中英两本 strings 一一对应（新键两边都得有）────────────────────────

    @Test
    fun `中英两本都要有跑着那一档与时刻参数`() {
        val zh = src("src/main/res/values/strings_health.xml")
        val en = src("src/main/res/values-en/strings_health.xml")
        assertTrue("中文侧缺「正在体检」那一档", zh.contains("settings_health_running"))
        assertTrue("英文侧缺「正在体检」那一档", en.contains("settings_health_running"))
        assertTrue("中文侧 done 没带时刻参数", zh.contains("上次%1\$s（%2\$s）"))
        assertTrue("英文侧 done 没带时刻参数", en.contains("Last: %1\$s (%2\$s)"))
    }
}
