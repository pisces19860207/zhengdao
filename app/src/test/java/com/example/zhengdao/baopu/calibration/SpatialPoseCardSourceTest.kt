// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百五十二批 · 《空间姿态.json》取数口判据：
//   R1 真读数逐字翻译（位姿/凸体/出处）；R3 缺项/坏值一律 null + 诊断码（带负例自检）；
//   R6 硬规七（全 internal）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.geometry.Box
import com.example.zhengdao.baopu.state.geometry.Capsule
import com.example.zhengdao.baopu.state.geometry.FrameId
import com.example.zhengdao.baopu.state.geometry.Sphere
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class SpatialPoseCardSourceTest {

    private val work = "测试作品"
    private val role = "男主甲"
    private lateinit var ws: File

    private fun good(): String = """
        {"work":"$work","roleId":"$role",
         "poses":{
           "part:pelvis":{"offset":[1,2,3],"rot":[1,0,0,0,1,0,0,0,1]},
           "part:glans":{"offset":[4,5,6],"rot":[0,-1,0,1,0,0,0,0,1]}
         },
         "a":{"frame":"part:pelvis","shape":{"kind":"sphere","center":[0,0,0],"radius":2}},
         "b":{"frame":"part:glans","shape":{"kind":"capsule","a":[0,0,0],"b":[0,3,0],"radius":1}},
         "source":"作者本轮设定","asOf":"2026-12-22"}
    """.trimIndent()

    @Before
    fun setUp() {
        ws = File(System.getProperty("java.io.tmpdir"), "zd1452card-${UUID.randomUUID()}")
        ws.mkdirs()
    }

    @After
    fun tearDown() {
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    private fun writeCard() {
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME).writeText(CardSheetTemplate.emptyCardJson(work, role))
    }

    private fun writeReading(text: String) {
        roleDir().mkdirs()
        File(roleDir(), SpatialPoseCardSource.READING_NAME).writeText(text, Charsets.UTF_8)
    }

    // ── R1：真读数逐字翻译 ──────────────────────────────────────────────

    @Test
    fun `R1_真读数翻译_位姿凸体出处逐字`() {
        val r = SpatialPoseCardSource.parse(good(), work, role) ?: error("好读数须解析成功")
        assertEquals(2, r.parentFromThis.size)
        assertEquals("出处逐字", "作者本轮设定", r.source)
        assertEquals("时点逐字", "2026-12-22", r.asOf)
        assertEquals(FrameId.PART("pelvis"), r.frameA)
        assertEquals(FrameId.PART("glans"), r.frameB)
        assertEquals(1.0, r.parentFromThis.getValue(FrameId.PART("pelvis")).offset.x, 1e-9)
        assertTrue("A 是球", r.shapeA is Sphere)
        assertEquals(2.0, (r.shapeA as Sphere).radius, 1e-9)
        assertTrue("B 是胶囊", r.shapeB is Capsule)
    }

    @Test
    fun `R1_四类凸体都认_负半径拒绝`() {
        fun withShape(kind: String): String = good().replace(
            "\"shape\":{\"kind\":\"capsule\",\"a\":[0,0,0],\"b\":[0,3,0],\"radius\":1}",
            "\"shape\":{\"kind\":\"$kind\",\"center\":[0,0,0],\"half\":[1,2,3],\"radii\":[1,2,3],\"radius\":1}",
        )
        assertTrue("box 必认", (SpatialPoseCardSource.parse(withShape("box"), work, role)?.shapeB is Box))
        assertTrue("ellipsoid 必认", SpatialPoseCardSource.parse(withShape("ellipsoid"), work, role) != null)
        assertNull("未知 kind 必拒", SpatialPoseCardSource.parse(withShape("torus"), work, role))
        val negative = good().replace("\"radius\":2", "\"radius\":-2")
        assertNull("负半径必拒", SpatialPoseCardSource.parse(negative, work, role))
    }

    @Test
    fun `R1_file行取数口_读卡真源`() {
        writeCard()
        writeReading(good())
        val r = SpatialPoseCardSource.reading(ws, work, role)
        assertNotNull("经文件读到真读数", r)
        assertEquals("作者本轮设定", r!!.source)
        // 负例：无文件
        assertNull("无读数文件 ⇒ null", SpatialPoseCardSource.reading(ws, work, "另一个角色"))
    }

    // ── R3：缺项/坏值 null + 诊断码 ──────────────────────────────────────

    @Test
    fun `R3_缺项坏值一律null且诊断码可点名`() {
        val cases = listOf(
            "{" to SpatialPoseCardSource.CODE_BAD_JSON,
            good().replace("\"work\":\"$work\"", "\"work\":\"别人的作品\"") to SpatialPoseCardSource.CODE_CROSS_SCOPE,
            good().replace("\"source\":\"作者本轮设定\"", "\"source\":\"\"") to SpatialPoseCardSource.CODE_NO_PROVENANCE,
            good().replace("\"asOf\":\"2026-12-22\"", "\"asOf\":\"\"") to SpatialPoseCardSource.CODE_NO_PROVENANCE,
            good().replace("\"poses\":{", "\"poses\":{}//").replace("\"part:pelvis\"", "x\"part:pelvis") to SpatialPoseCardSource.CODE_BAD_JSON,
            good().replace("\"offset\":[1,2,3]", "\"offset\":[1,2]") to SpatialPoseCardSource.CODE_BAD_POSE,
            good().replace("\"radius\":2", "\"radius\":NaN".replace("NaN", "-1")) to SpatialPoseCardSource.CODE_BAD_SHAPE,
        )
        cases.forEach { (text, expected) ->
            assertEquals("坏例须给 $expected：$text", expected,
                SpatialPoseCardSource.code(text, work, role))
            assertNull("坏例须 null：$text", SpatialPoseCardSource.parse(text, work, role))
        }
        // 负例自检：好读数不许给任何坏码
        assertFalse("好读数不该是 BAD_JSON",
            SpatialPoseCardSource.code(good(), work, role) == SpatialPoseCardSource.CODE_BAD_JSON)
        assertTrue("好读数诊断码为空", SpatialPoseCardSource.code(good(), work, role).isEmpty())
    }

    @Test
    fun `R3_无作用域无卡_取数口null`() {
        assertNull("无 root", SpatialPoseCardSource.reading(null, work, role))
        assertNull("无作品", SpatialPoseCardSource.reading(ws, null, role))
        // 有读数但无卡 ⇒ 拒绝（卡是归属锚点）
        writeReading(good())
        assertNull("无卡 ⇒ null", SpatialPoseCardSource.reading(ws, work, role))
        writeCard()
        assertNotNull("有卡有读数 ⇒ 成功", SpatialPoseCardSource.reading(ws, work, role))
    }

    @Test
    fun `R6_全internal`() {
        val code = SrcRoots.find("app/src/main/java/com/example/zhengdao/baopu/calibration/SpatialPoseCardSource.kt").readText()
        assertTrue(code.contains("internal object SpatialPoseCardSource"))
        assertFalse(Regex("^\\s*public\\s+(object|class|fun|val|var)").containsMatchIn(code))
    }
}
