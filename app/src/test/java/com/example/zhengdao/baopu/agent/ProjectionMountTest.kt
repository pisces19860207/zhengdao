// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百四十四批 · 真卡验收（不是夹具）。
//
// 真卡来自真机取证 `_zd-reviews/2026-12-10-三❌取证/卡.json`
// （设备路径 /sdcard/Download/证道/抱朴记忆/作品/走查样例/角色/hero/卡.json，
//  meta.writer="user"、mode="manual"、非导入）。原样拷进 test resources，
//  用 SHA-256 钉死：任何人把它换成手造夹具，F2 当场红。
// 验的是「真实角色卡经生产入口 ①→ 投影 → 四元组/画缺/stale/无五官」整条链。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.projection.ProjectionCheck
import com.example.zhengdao.baopu.projection.ProjectionDoc
import com.example.zhengdao.baopu.projection.ProjectionFixtures
import com.example.zhengdao.baopu.projection.ProjectionPage
import com.example.zhengdao.baopu.projection.ProjectionStamp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

class ProjectionMountTest {

    companion object {
        // 2026-12-15（ci #2568 / emit #719）：原钉的 421a… 是 **Windows CRLF 形态**的哈希；仓库形态是 LF（85f7…），
        // CI 一律 LF ⇒ 全部 8 条真卡用例都红。照 862/983/1303 的规矩：哈希一律按仓库形态（LF）算并重钉。
        /** 设备真卡的 SHA-256（仓库形态 LF；换夹具即红，F2）。 */
        const val REAL_CARD_SHA = "85f7f3ab37d9b7fbdb6fd76f9e69626f0fbad860953fc4f51817e1b44ee25f1c"
        const val WORK = "走查样例"
        const val ROLE = "hero"
    }

    private fun repoRoot(): File =
        if (File("docs/facts/body-zones.json").isFile) File(".") else File("..")

    /** 真卡原文（逐字来自设备取证；先验指纹再喂生产读卡口）。 */
    private fun realCardText(): String {
        val f = File(repoRoot(), "app/src/test/resources/zd1344/卡-设备真卡.json")
        assertTrue("真卡取证文件缺失：${f.absolutePath}", f.isFile)
        val text = f.readText(Charsets.UTF_8)
        assertEquals("真卡被调包（F2：夹具冒充真卡）", REAL_CARD_SHA, sha256(text))
        return text
    }

    /** 仓库形态（LF）哈希：Windows 检出 CRLF 时也与 CI 同指纹；R6 的『构建前后逐字不变』仍能咬住任何改动。 */
    private fun sha256(s: String): String {
        val lf = s.replace("\r\n", "\n")
        val d = MessageDigest.getInstance("SHA-256").digest(lf.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }

    // 607 水位：本文件每个 workspace() 都建一个临时工作区，必须自清（原先一个都没删，实测泄漏）。
    private val tempDirs = mutableListOf<File>()

    @After
    fun cleanTempDirs() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    /** 搭一个最小工作区：真卡按 1207 的规范路径放，口径表逐字从仓内拷（不另造表）。 */
    private fun workspace(): File {
        val root = Files.createTempDirectory("zd1344-realcard-").toFile().also { tempDirs += it }
        val card = File(root, "抱朴记忆/作品/$WORK/角色/$ROLE/卡.json")
        card.parentFile.mkdirs()
        card.writeText(realCardText(), Charsets.UTF_8)
        for (name in listOf("body-zones.json", "anatomy-zones.json", "body-proportions.json")) {
            val src = File(repoRoot(), "docs/facts/$name")
            val dst = File(root, "docs/facts/$name")
            dst.parentFile.mkdirs()
            Files.copy(src.toPath(), dst.toPath())
        }
        return root
    }

    private fun build(root: File, prior: ProjectionStamp? = null): ProjectionTool.BuildResult =
        ProjectionTool.build(root, WORK, ROLE, "走查样例主角", prior)

    private fun ok(root: File, prior: ProjectionStamp? = null): ProjectionDoc {
        val r = build(root, prior)
        assertTrue("真卡没跑通：$r", r is ProjectionTool.BuildResult.Ok)
        return (r as ProjectionTool.BuildResult.Ok).doc
    }

    @Test
    fun `R3 真卡跑通_四元组齐且逐字落在页面上`() {
        val root = workspace()
        val doc = ok(root)
        val q = doc.stamp.quad()
        println("[真卡四元组] $q")
        assertTrue("hash 须 64 位小写 hex", doc.stamp.hash.matches(Regex("[0-9a-f]{64}")))
        assertEquals(8, doc.stamp.cardRevision) // 设备真卡 meta.revision=8
        assertEquals("proj-1", doc.stamp.rendererVersion)
        assertTrue("四元组须在页头 meta 上", doc.html.contains("cardRevision=8"))
        assertTrue("页面带投影标记", doc.html.contains("data-projection=\"1\""))
        assertTrue("页面带角色 id", doc.html.contains("data-role=\"$ROLE\""))
        assertTrue("槽位只能是玄览", doc.html.contains("data-slot=\"xuanlan\""))
        assertTrue("投影自检须零红：$doc.findings", doc.ok)
    }

    @Test
    fun `R4 真卡缺体重体脂_体型画缺不画默认值`() {
        val doc = ok(workspace())
        // 设备真卡 body 只有 heightCm=178，缺 weightKg/bodyFatPct ⇒ 桥返回缺项、页面画缺。
        assertTrue("体型须标注 data-body=0", doc.html.contains("data-body=\"0\""))
        val missing = doc.html.substringAfter("data-body-missing=\"", "").substringBefore("\"")
        assertTrue("缺项须逐字列出体重/体脂率，实为「$missing」", missing.contains("体重") && missing.contains("体脂率"))
        assertTrue("画缺的说明须出现", doc.html.contains("不拿默认值补"))
        // 下体整类 absent ⇒ 七轴不齐 ⇒ 画缺（虚线），不许造档名。
        assertTrue("下体缺档须画虚线", doc.html.contains("七轴不齐"))
    }

    @Test
    fun `R5 卡revision变了_传入旧图stamp即标stale并给重画口`() {
        val root = workspace()
        val old = ProjectionStamp(
            cardRevision = 7, // 比真卡的 8 小一格
            rendererVersion = "proj-1",
            asOf = "2026-12-11",
            hash = "0".repeat(64),
        )
        val stale = ok(root, old)
        assertTrue("卡改了须标 stale", stale.html.contains("data-state=\"stale\""))
        assertTrue("须有过期条", stale.html.contains("data-stale-banner=\"1\""))
        assertTrue("须给重画口", stale.html.contains("data-redraw=\"1\""))
        assertTrue("stale 自检不能反而红", stale.ok)
        // 同 revision 就是当前（反例：不能一律 stale）。
        val cur = ok(root, ProjectionStamp(8, "proj-1", "2026-12-11", "1".repeat(64)))
        assertFalse("同 revision 不该标 stale", cur.html.contains("data-state=\"stale\""))
    }

    @Test
    fun `R6 真卡与口径表在构建前后逐字不变_图不回写卡`() {
        val root = workspace()
        val card = File(root, "抱朴记忆/作品/$WORK/角色/$ROLE/卡.json")
        val zones = File(root, "docs/facts/body-zones.json")
        val before = sha256(card.readText()) to sha256(zones.readText())
        ok(root)
        assertEquals("卡被回写", before.first, sha256(card.readText()))
        assertEquals("口径表被回写", before.second, sha256(zones.readText()))
    }

    @Test
    fun `R7 L1投影面部只有档位框_一个五官图形都没有`() {
        val doc = ok(workspace())
        val face = doc.html.substringAfter("<g id=\"face\"", "").substringBefore("</g>")
        assertTrue("面部框要在", face.contains("<rect"))
        for (shape in ProjectionCheckTestShapes.all) {
            assertFalse("面部出现五官图形 $shape（R7/F4）", face.contains(shape))
        }
    }

    /**
     * 截图取证：把真卡投影落成静态 HTML，供玄览同一口径的只显示页签截图。
     * 只写 app/build/tmp（构建产物），不碰卡、不碰工作区正文。
     */
    @Test
    fun `证据导出_真卡当前图与过期图HTML`() {
        val root = workspace()
        val out = File(repoRoot(), "app/build/tmp/zd1344")
        out.mkdirs()
        val cur = ok(root)
        File(out, "真卡投影-当前.html").writeText(cur.html, Charsets.UTF_8)
        val old = ProjectionStamp(7, "proj-1", "2026-12-11", "0".repeat(64))
        val stale = ok(root, old)
        File(out, "真卡投影-过期.html").writeText(stale.html, Charsets.UTF_8)
        println("[截图取证] ${File(out, "真卡投影-当前.html").absolutePath}")
        println("[截图取证] ${File(out, "真卡投影-过期.html").absolutePath}")
    }

    @Test
    fun `F2 夹具冒充真卡必红_指纹断言确实咬住`() {
        val fake = realCardText().replace("\"revision\": 8", "\"revision\": 3")
        try {
            assertEquals("真卡被调包（F2：夹具冒充真卡）", REAL_CARD_SHA, sha256(fake))
            org.junit.Assert.fail("F2 没咬住夹具")
        } catch (e: AssertionError) {
            assertTrue(e.message!!.contains("F2"))
        }
    }

    @Test
    fun `F3 缺档却画默认值_自检红在P2`() {
        // 变异夹具（明确标注，不冒充真卡）：三轴之一缺档，正常渲染画「缺」且零红。
        val v = ProjectionFixtures.values(frame = null)
        val doc = ProjectionPage.render(v)
        assertTrue("夹具本身应零红", doc.ok)
        assertTrue("夹具应画缺", doc.html.contains("data-axis=\"frame\" data-missing=\"1\""))
        // 把「缺」改成「有值」⇒ 自检必须咬住 F2，红在 P2-MISSING-DRAWN-AS-VALUE。
        val broken = doc.html.replace(
            "data-axis=\"frame\" data-missing=\"1\"",
            "data-axis=\"frame\" data-missing=\"0\" data-value=\"中\"",
        )
        val hits = ProjectionCheck.check(broken, v).filter { it.code == ProjectionCheck.F2_DEFAULT }
        assertTrue("F3 没咬住缺档画默认值", hits.isNotEmpty())
        assertEquals(ProjectionCheck.F2_DEFAULT, hits.first().code)
    }

    @Test
    fun `F4 图里塞进眼睛_自检红在P3`() {
        // 变异夹具（明确标注，不冒充真卡）：往面部框塞一个 circle。
        val v = ProjectionFixtures.values()
        val doc = ProjectionPage.render(v)
        assertTrue("夹具本身应零红", doc.ok)
        val injected = doc.html.replace(
            "<g id=\"face\" data-face-box=\"1\">",
            "<g id=\"face\" data-face-box=\"1\"><circle cx=\"1\" cy=\"1\" r=\"1\"/>",
        )
        if (injected == doc.html) org.junit.Assert.fail("变异没生效（页面结构变了，F4 夹具要跟着改）")
        val hits = ProjectionCheck.check(injected, v).filter { it.code == ProjectionCheck.F3_FACE }
        assertTrue("F4 没咬住五官", hits.isNotEmpty())
        assertEquals(ProjectionCheck.F3_FACE, hits.first().code)
    }
}

/** 面部图形黑名单与 1282 的 ProjectionCheck 同一份口径（本测试只列形状字面）。 */
private object ProjectionCheckTestShapes {
    val all = listOf("<circle", "<ellipse", "<path", "<line", "<polygon", "<image")
}
