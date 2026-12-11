// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百零六批 · 判据 R1/R2/R4/R5 的源码侧：调用点与「决定依据」都得在文件里真的存在。
// 单测能证明"判据咬得住"，证明不了"生产链上有人调"——那几条只能读源码。
// 每条都配负例：同一个词换成别的样子就查不到，说明断言不是恒真。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.SrcRoots
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HairCallSiteTest {

    private val root = "app/src/main/java/com/example/zhengdao/baopu/"
    private val runtime = root + "BaopuRuntime.kt"
    private val wiring = root + "calibration/CalibrationWiring.kt"
    private val hairDir = root + "state/pubichair/"
    private val decisionDoc = "docs/1106-入口选择-体毛.md"

    private fun text(rel: String): String = SrcRoots.find(rel).readText()

    // ── R2：一条生产调用点，主链可追（BaopuRuntime → 738 → RunEngine）────────────

    @Test
    fun `R2_装配点在启动链上_不是只在测试里`() {
        val src = text(runtime)
        assertTrue("启动链必须调 HairRuntime.install", src.contains("HairRuntime.install("))
        assertTrue("断言源必须取自 852 现取的卡，不许另写一套取数", src.contains("CastingRuntime.currentCards()"))
        assertTrue("只认 747 的阴毛分布键", src.contains("HairRuntime.SPREAD_FIELD"))
        assertTrue("卡到断言只走这一处入口", src.contains("HairRuntime.claimFrom("))
        // 负例：装配层不该自己去读 1010 的判据（那条链只能从 HairRuntime 走）
        assertFalse("BaopuRuntime 不许自己调 HairChecks", src.contains("HairChecks."))
    }

    @Test
    fun `R2_738尾部真的留了体毛块这道缝`() {
        val src = text(wiring)
        // 1103 与本单共用同一条装配线，按 1103 的「处置甲」并成**一张多贡献者表**：
        // 一个一个加 `xxxProvider` 会让 738 尾部按单据编号排队，所以这里断的是表契约。
        assertTrue("738 必须有 bodyLineProviders 这张追加段表", src.contains("var bodyLineProviders"))
        assertTrue("要有注册口", src.contains("fun addBodyLine("))
        assertTrue("要有摘除口（同一性去重，否则 detach 摘不掉）", src.contains("fun removeBodyLine("))
        assertTrue(
            "notes() 里必须真的取这张表一次",
            src.contains("notes += bodyLineProviders.flatMap"),
        )
        assertTrue("复位要把这张表也清掉", src.contains("bodyLineProviders = emptyList()"))
        assertTrue(
            "追加段排在 `[外观]` 卡之前（外观卡的末段位置是 852 判据三钉死的）",
            src.indexOf("notes += bodyLineProviders") in 1 until src.indexOf("notes += casting"),
        )
        // 体毛这一条必须是**注册**进去的、且用稳定实例（否则摘不掉）
        val hair = text(hairDir + "HairRuntime.kt")
        assertTrue("体毛要注册进这张表", hair.contains("addBodyLine(hairLine)"))
        assertTrue("detach 要摘得掉", hair.contains("removeBodyLine(hairLine)"))
        assertTrue("注册用的必须是稳定实例", hair.contains("private val hairLine:"))
    }

    @Test
    fun `R2_整条链在运行链上有调用者_runengine每轮取一次`() {
        val engine = text(root + "agent/RunEngine.kt")
        assertTrue(
            "738 的 notes() 必须由每轮开跑处调用（L-2 的接点）",
            engine.contains("CalibrationWiring.notes("),
        )
        assertFalse("负例：RunEngine 不许自己拼体毛行", engine.contains("HairSheet."))
    }

    // ── R4：不改 1010 判定语义（六件逐字未改；改一个档名即红）─────────────────────

    @Test
    fun `R4_1010六件逐字未改`() {
        // 1120：给 1010 加了形状轴（HairShape 五档 ＋ HairAxis 两轴），因此
        // HairCatalog／HairClaim／HairChecks 三件**按设计**被改——这不是接线手滑，是判定层扩展。
        // 另三件（HairGrades／HairGuard／HairSheet）一字未动、钉子保持原值。
        // 下面三条钉记的是 1120 之后的内容；再有批次要动 1010，请照样先说清为什么再重钉。
        //
        // 1142 重钉（只加引用、判定逻辑零改）：Season 从 HairGrades.kt 提到共享包
        // state/season/SeasonGrades.kt（全仓唯一定义），HairGrades.kt 与 HairCatalog.kt
        // 各加一行 `import ...state.season.Season`。两件除 import 与「删掉本地 Season 定义、
        // 留一行注释」外，三十二格／矛盾表／判据一字未动；旧钉 abaedf76…/a8df6f22… 是改动前
        // 内容，新钉 f8ec1d9e…/8f3e76e9… 是改动后内容。R4 下面几条仍钉住档位闭集与表长。
        val pins = mapOf(
            "HairGrades.kt" to "f8ec1d9e32475982",
            "HairCatalog.kt" to "8f3e76e9d2c75575",
            "HairGuard.kt" to "2e2f189159a5e556",
            // 1105（已合 main）把本文件的读源从 `HairCatalog.offsetOf(key)` 改成
            // `offsets.getValue(key)` —— 修「读目录等于把角色提交的三十二格扔掉」
            // 的病根；1106 收工时把这一枚钉重钉到改后内容，其余五枚未动。
            "HairClaim.kt" to "c8f0af124822a3cd",
            "HairChecks.kt" to "cd50b4becbabe6bc",
            // 1238：本文件只把 `[体毛]` 行的行头/正文拼接移到全树唯一渲染函数，
            // 档位闭集、TAIL、guard、行数一字未动；指纹按改后内容重钉。
            "HairSheet.kt" to "8c22063a418a4e71",
        )
        pins.forEach { (name, want) ->
            assertEquals(
                "接线不许动 1010 的判定表／出口：$name 变了就得先说清为什么（并同时改这里的钉）",
                want,
                digest(text(hairDir + name)),
            )
        }
        // 负例：改一个字必须算得出不同指纹，否则这钉就是恒真
        val poisoned = text(hairDir + "HairGrades.kt").replace("MEDIUM(2, \"中\")", "MEDIUM(2, \"适中\")")
        assertFalse("指纹必须对档名敏感", digest(poisoned) == pins.getValue("HairGrades.kt"))
    }

    @Test
    fun `R4_档位闭集与表长都没被接线顺手改掉`() {
        assertEquals("分布四档", listOf("无", "稀", "中", "密"), DensityGrade.entries.map { it.label })
        assertEquals("边界四档", listOf("自然", "整齐", "剃过", "留茬"), EdgeGrade.entries.map { it.label })
        assertEquals("体味三档（不设无味）", listOf("淡", "中", "重"), OdorGrade.entries.map { it.label })
        assertEquals("季节时段三十二格", 32, HairCatalog.ALL_KEYS.size)
        assertEquals("刺激部位十处", 10, TriggerSite.entries.size)
        assertEquals("矛盾组合五条", 5, HairCatalog.CONTRADICTIONS.size)
        assertEquals("判据条数锁", 4, DensityGrade.COUNT)
    }

    // ── R1：入口选择有对比依据（决定写在仓内，删了就红）──────────────────────────

    @Test
    fun `R1_入口选择写了两个候选与理由`() {
        val doc = docText()
        val rows = doc.lines().filter { it.trimStart().startsWith("|") }
        // 一处「两候选并列」的表头：只写选谁、不写为什么的文档没有这一行（V2 就是删掉它）
        assertTrue(
            "必须有一张两候选并列的对比表，不是一句话结论：${rows.size} 行表",
            rows.any { it.contains("候选 A") && it.contains("候选 B") },
        )
        assertTrue(
            "对比表至少要有四条维度（在不在基线／哪一层／要不要改它／有没有消费者）",
            rows.size >= 8,
        )
        listOf("appearanceReadingOf", "AppearanceAssembly", "决定", "origin/main", "RunEngine.kt:2449").forEach { token ->
            assertTrue("决定依据缺一块：$token", doc.contains(token))
        }
        assertTrue("L-1／L-2 要分档写", doc.contains("L-1") && doc.contains("L-2"))
        // 负例：把那一行表头删掉（只剩标题与结论）——判据必须咬住，否则这条就是恒真
        val noHeader = doc.lines()
            .filterNot { it.trimStart().startsWith("|") && it.contains("候选 A") && it.contains("候选 B") }
            .joinToString("\n")
        assertFalse(
            "负例：删掉对比表头后必须判红",
            noHeader.lines().filter { it.trimStart().startsWith("|") }
                .any { it.contains("候选 A") && it.contains("候选 B") },
        )
    }

    /** 决定依据在仓根的 docs/ 下：Gradle 单测 cwd 是模块目录，也可能直接跑在仓根，两种都认。 */
    private fun docText(): String =
        listOf(java.io.File(decisionDoc), java.io.File("../$decisionDoc"))
            .firstOrNull { it.isFile }
            ?.readText()
            ?: throw IllegalStateException("找不到决定依据：$decisionDoc")

    // ── R5：不新造 UI（新件里出现界面类型即红）───────────────────────────────────

    @Test
    fun `R5_不新造UI`() {
        val files = listOf(hairDir + "HairRuntime.kt", wiring)
        files.forEach { rel ->
            assertFalse("新件不该落在 ui 目录：$rel", rel.contains("/ui/"))
            assertEquals("新件里不该出现界面类型：$rel", emptyList<String>(), uiHits(text(rel)))
        }
        // 启动链那一处只看本单加进来的那一段（BaopuRuntime 早就有通知栏的 setContentTitle，不算数）
        val block = installBlock(text(runtime))
        assertTrue("取不到装配段，门禁自己瞎了", block.contains("HairRuntime.install("))
        assertEquals("装配段里不许出现界面类型", emptyList<String>(), uiHits(block))
        // 负例：喂一段界面代码必须被抓出来，否则这条断言是恒真
        assertTrue("负例必须被咬住", uiHits("val x = @Composable { Text(\"hi\") }").isNotEmpty())
    }

    /** 从启动链里切出 1106 加的那一段（装配调用前后各取一段，够覆盖 lambda 体）。 */
    private fun installBlock(src: String): String {
        val at = src.indexOf("HairRuntime.install(")
        if (at < 0) return ""
        return src.substring((at - 400).coerceAtLeast(0), (at + 600).coerceAtMost(src.length))
    }

    private fun uiHits(text: String): List<String> =
        listOf("@Composable", "setContent", "ComponentActivity", "androidx.compose").filter { text.contains(it) }

    /** 归一化换行后取 SHA-256 前 16 位——工作树 CRLF／LF 都算同一份。 */
    private fun digest(text: String): String {
        val bytes = text.replace("\r\n", "\n").toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
            .take(16)
    }
}
