// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百六十八批 · 默认场景输入卡真源判据（R1 真源 / R3 缺项不造 / 负例自检）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.prostate.ExpulsionKind
import com.example.zhengdao.baopu.state.prostate.ProstateSensation
import com.example.zhengdao.baopu.state.prostate.TriggerClass
import com.example.zhengdao.baopu.state.simulate.PenileState
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.zone.ZoneDimensions
import java.io.File
import java.time.LocalDate
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class SceneInputCardSourceTest {

    private val work = "测试作品"
    private val role = "男主甲"
    private lateinit var ws: File

    @Before
    fun setUp() {
        // 1480：155 夹具日期 2026-12-23 为有效基准日（pin 时钟，避免墙钟漂移把夹具熬过期）。
        SceneInputFreshness.installClock { LocalDate.of(2026, 12, 23) }
        ws = File(System.getProperty("java.io.tmpdir"), "zd1468-card-${UUID.randomUUID()}")
        ws.mkdirs()
        writeCard()
        val facts = File(ws, "docs/facts")
        facts.mkdirs()
        val zones = listOf(File("docs/facts/anatomy-zones.json"), File("../docs/facts/anatomy-zones.json"))
            .firstOrNull { it.isFile } ?: error("找不到 669 词表 docs/facts/anatomy-zones.json")
        zones.copyTo(File(facts, "anatomy-zones.json"))
    }

    @After
    fun tearDown() {
        SceneInputFreshness.resetClock()
        ws.deleteRecursively()
    }

    private fun roleDir(): File = File(ws, WorkScopePaths.roleDir(work, role))

    private fun writeCard() {
        roleDir().mkdirs()
        File(roleDir(), CardSheetTemplate.CARD_NAME).writeText(CardSheetTemplate.emptyCardJson(work, role))
    }

    private fun writeReading(text: String = goodJson()) {
        roleDir().mkdirs()
        File(roleDir(), SceneInputCardSource.READING_NAME).writeText(text, Charsets.UTF_8)
    }

    private fun goodJson(): String = """
        {"work":"$work","roleId":"$role",
         "penile":{"state":"ERECT","zone":{"zoneId":"shaft","radius":3}},
         "prostate":{"sensation":"DEEP_PRESS","trigger":"EXTERNAL",
                     "kind":"EMISSION","emissionCondition":"有节律，搏动由强到弱"},
         "source":"作者本轮设定","asOf":"2026-12-23"}
    """.trimIndent()

    // ── R1：真源逐字来自人写档 ─────────────────────────────────────────────

    @Test
    fun `R1_卡真源逐字给出penile与prostate_带出处`() {
        val text = goodJson()
        writeReading(text)
        val got = SceneInputCardSource.reading(ws, work, role)
        assertNotNull("卡与读数齐必须出读数", got)
        assertEquals("作者本轮设定", got!!.source)
        assertEquals("2026-12-23", got.asOf)
        val penile = requireNotNull(got.penile) { "penile 应按卡给出" }
        assertEquals(PenileState.ERECT, penile.state)
        assertEquals("区名逐字取自 669 词表", "shaft", penile.zone!!.zone.id)
        assertEquals("区级充血半径档逐字来自卡", 3, penile.zone.shape.radius)
        assertNull("810 硬度表未给，不造", penile.erect)
        assertNull("926 反射未给，不造", penile.reflex)
        assertNull("734 敏感未给，不造", penile.sensitivity)
        assertNull("1009 青筋未给，不造", penile.vein)
        val prostate = requireNotNull(got.prostate) { "prostate 应按卡给出" }
        assertEquals(ProstateSensation.DEEP_PRESS, prostate.sensation)
        assertEquals(TriggerClass.EXTERNAL, prostate.trigger)
        assertEquals(ExpulsionKind.EMISSION, prostate.kind)
        assertEquals("有节律，搏动由强到弱", prostate.emissionCondition)
        assertFalse("unverified 默认关", prostate.allowUnverified)
    }

    @Test
    fun `R1_纯解析口与落盘口等价`() {
        val text = goodJson()
        writeReading(text)
        assertEquals(SceneInputCardSource.parse(text, work, role, ws), SceneInputCardSource.reading(ws, work, role))
        assertEquals("", SceneInputCardSource.code(text, work, role))
    }

    // ── R3：缺项各管各的、不造默认档 ────────────────────────────────────────

    @Test
    fun `R3_缺penile键只penile缺席_prostate照在场`() {
        val text = goodJson().replace(Regex("\"penile\":\\{[^}]*\\{[^}]*\\}\\},"), "")
        writeReading(text)
        val got = SceneInputCardSource.reading(ws, work, role)
        assertNotNull(got)
        assertNull("缺 penile 不造疲软档", got!!.penile)
        assertNotNull("prostate 独立在场", got.prostate)
    }

    @Test
    fun `R3_缺prostate键只prostate缺席_penile照在场`() {
        val text = goodJson().replace(Regex("\"prostate\":\\{[^}]*\\},"), "")
        writeReading(text)
        val got = SceneInputCardSource.reading(ws, work, role)
        assertNotNull(got)
        assertNotNull("penile 独立在场", got!!.penile)
        assertNull("缺 prostate 不造默认触发", got.prostate)
    }

    @Test
    fun `R3_仅radius落ZoneState_其余维一律absent不补零`() {
        writeReading()
        val zone = requireNotNull(SceneInputCardSource.reading(ws, work, role)!!.penile!!.zone)
        assertEquals(ZoneDimensions.ALL.size, zone.evidence.size)
        assertEquals("zone 与 radius 两维在场", 2, zone.evidence.count { it.absent == null })
        assertEquals("其余 17 维全缺席（含 pubicStyle）", 17, zone.evidence.count { it.absent != null })
        assertEquals("半径之外全 null，不补零", 17, zone.values().count { it.value == null })
        assertEquals("pubicStyle 固定 723 入口未核", "入口未核",
            zone.evidence.first { it.dim == "pubicStyle" }.absent!!.reason)
    }

    @Test
    fun `R3_无出处_坏JSON_跨作品_无卡_一律null并给诊断码`() {
        val noSource = goodJson().replace("\"source\":\"作者本轮设定\"", "\"source\":\"\"")
        assertEquals(SceneInputCardSource.CODE_NO_PROVENANCE, SceneInputCardSource.code(noSource, work, role))
        assertNull(SceneInputCardSource.parse(noSource, work, role))
        assertEquals(SceneInputCardSource.CODE_BAD_JSON, SceneInputCardSource.code("{bad", work, role))
        assertNull(SceneInputCardSource.parse("{bad", work, role))
        val cross = goodJson().replace("\"roleId\":\"$role\"", "\"roleId\":\"别人\"")
        assertEquals(SceneInputCardSource.CODE_CROSS_SCOPE, SceneInputCardSource.code(cross, work, role))
        assertNull(SceneInputCardSource.parse(cross, work, role))
        assertNull("无卡 ⇒ null", SceneInputCardSource.reading(null, work, role))
        assertNull("无作用域 ⇒ null", SceneInputCardSource.reading(ws, null, role))
        writeReading()
        val file = File(roleDir(), SceneInputCardSource.READING_NAME)
        assertTrue("先确认读数文件真实存在", file.isFile)
        assertTrue(file.delete())
        assertNull("读不到文件 ⇒ null", SceneInputCardSource.reading(ws, work, role))
    }

    @Test
    fun `R3_坏档序_坏枚举_区外名一律failclosed`() {
        val badRadius = listOf(
            goodJson().replace("\"radius\":3", "\"radius\":4"),
            goodJson().replace("\"radius\":3", "\"radius\":-1"),
            goodJson().replace("\"radius\":3", "\"radius\":\"3\""),
            goodJson().replace("\"state\":\"ERECT\"", "\"state\":\"UNKNOWN\""),
            goodJson().replace("\"zoneId\":\"shaft\"", "\"zoneId\":\"not-in-669\""),
        )
        badRadius.forEach { text ->
            assertNull("坏 penile 输入须拒：$text", SceneInputCardSource.parse(text, work, role)!!.penile)
        }
        val badProstate = listOf(
            goodJson().replace("\"sensation\":\"DEEP_PRESS\"", "\"sensation\":\"UNKNOWN\""),
            goodJson().replace("\"trigger\":\"EXTERNAL\"", "\"trigger\":\"UNKNOWN\""),
            goodJson().replace("\"kind\":\"EMISSION\"", "\"kind\":\"UNKNOWN\""),
            goodJson().replace("\"kind\":\"EMISSION\",\"emissionCondition\":\"有节律，搏动由强到弱\"",
                "\"kind\":\"OUTFLOW\",\"outflowVolume\":\"BAD\""),
        )
        badProstate.forEach { text ->
            assertNull("坏 prostate 输入须拒：$text", SceneInputCardSource.parse(text, work, role)!!.prostate)
        }
    }

    @Test
    fun `负例自检_出处闸与档序闸确有牙`() {
        val poisoned = goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"\"")
        assertFalse("出处闸须咬住空 asOf", SceneInputCardSource.code(poisoned, work, role).isEmpty())
        val badRadius = goodJson().replace("\"radius\":3", "\"radius\":9")
        assertNull("档序闸须咬住越界半径", SceneInputCardSource.parse(badRadius, work, role)!!.penile)
    }

    // ── 1480：asOf 解析/有效期（统一规则，时钟 pin 在 2026-12-23）──────────────

    @Test
    fun `R1_1480_有效asOf通过_读数可追source_asOf与有效期`() {
        writeReading()
        val got = requireNotNull(SceneInputCardSource.reading(ws, work, role)) { "有效 asOf 必须出读数" }
        assertEquals("作者本轮设定", got.source)
        assertEquals("2026-12-23", got.asOf)
        assertTrue("有效期内 usable", got.usable)
        assertEquals("fresh", got.freshness)
        assertEquals("", SceneInputCardSource.code(goodJson(), work, role))
    }

    @Test
    fun `R1_1480_缺失空串坏格式未来过期一律拒绝并点名诊断码`() {
        val noKey = goodJson().replace(",\"asOf\":\"2026-12-23\"", "")
        val cases = listOf(
            noKey to SceneInputCardSource.CODE_NO_PROVENANCE,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"\"") to SceneInputCardSource.CODE_NO_PROVENANCE,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"   \"") to SceneInputCardSource.CODE_NO_PROVENANCE,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"2026/12/23\"") to SceneInputCardSource.CODE_BAD_ASOF,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"2026-02-30\"") to SceneInputCardSource.CODE_BAD_ASOF,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"2026-12-23T00:00:00\"") to SceneInputCardSource.CODE_BAD_ASOF,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"2026-12-25\"") to SceneInputCardSource.CODE_FUTURE_ASOF,
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"2026-11-22\"") to SceneInputCardSource.CODE_EXPIRED_ASOF,
        )
        cases.forEach { (text, expected) ->
            assertEquals("须点名 $expected", expected, SceneInputCardSource.code(text, work, role))
            assertNull("坏/过期 asOf 不得出读数：$text", SceneInputCardSource.parse(text, work, role))
        }
        // 落盘口同口径：过期文件也返回 null。
        writeReading(goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"2026-11-22\""))
        assertNull("过期读数文件 ⇒ 取数口 null", SceneInputCardSource.reading(ws, work, role))
    }

    @Test
    fun `R1_1480_有效期边界_30天与未来1天有效_31天与未来2天拒`() {
        fun withAsOf(date: String): String =
            goodJson().replace("\"asOf\":\"2026-12-23\"", "\"asOf\":\"$date\"")
        // 基准 2026-12-23：−30 天=2026-11-23 有效；−31 天=2026-11-22 过期。
        assertNotNull("30 天前仍有效", SceneInputCardSource.parse(withAsOf("2026-11-23"), work, role))
        assertEquals(SceneInputCardSource.CODE_EXPIRED_ASOF,
            SceneInputCardSource.code(withAsOf("2026-11-22"), work, role))
        // +1 天=2026-12-24 容忍；+2 天=2026-12-25 拒。
        assertNotNull("未来 1 天容忍", SceneInputCardSource.parse(withAsOf("2026-12-24"), work, role))
        assertEquals(SceneInputCardSource.CODE_FUTURE_ASOF,
            SceneInputCardSource.code(withAsOf("2026-12-25"), work, role))
    }

    @Test
    fun `R1_1480_asOf改旧后usable变false_下游不得当当前`() {
        val fresh = requireNotNull(SceneInputCardSource.parse(goodJson(), work, role))
        assertTrue("基准日有效", fresh.usable)
        val stale = fresh.copy(asOf = "2026-01-01")
        assertFalse("改旧后 usable 必须 false", stale.usable)
        assertEquals("expired", stale.freshness)
        assertFalse("坏格式同样不可用", fresh.copy(asOf = "not-a-date").usable)
        assertFalse("缺失同样不可用", fresh.copy(asOf = "").usable)
        // 时钟前进 31 天：同一读数转过期（不变量依赖时钟缝）。
        SceneInputFreshness.installClock { LocalDate.of(2027, 1, 23) }
        assertFalse("时钟前进后原读数过期", fresh.usable)
        assertEquals("expired", fresh.freshness)
    }
}
