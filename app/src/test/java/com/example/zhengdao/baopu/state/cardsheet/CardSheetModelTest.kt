// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零七批 · 十类模型与判据 R1／R3 的测试。
// 判据测试必须喂坏例子（坏值、越界、缺轴），否则撤掉红分支照样全绿。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.bodyparts.CurveTier
import com.example.zhengdao.baopu.state.bodyparts.Girth
import com.example.zhengdao.baopu.state.bodyparts.GlansShapeTier
import com.example.zhengdao.baopu.state.bodyparts.LengthTier
import com.example.zhengdao.baopu.state.bodyparts.PhaseTier
import com.example.zhengdao.baopu.state.bodyparts.Posture
import com.example.zhengdao.baopu.state.bodyparts.PubertyTier
import com.example.zhengdao.baopu.state.bodyparts.SkinTier
import com.example.zhengdao.baopu.state.bodytype.AgeTier
import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardgen.Habit
import com.example.zhengdao.baopu.state.garment.InnerStyle
import com.example.zhengdao.baopu.state.geometry.applied.GlossTier
import com.example.zhengdao.baopu.state.occupation.FabricClass
import com.example.zhengdao.baopu.state.prepuce.FlaccidSize
import com.example.zhengdao.baopu.state.pubichair.DensityGrade
import com.example.zhengdao.baopu.state.pubichair.EdgeGrade
import com.example.zhengdao.baopu.state.pubichair.HairShape
import com.example.zhengdao.baopu.state.pubichair.HairSite
import com.example.zhengdao.baopu.state.pubichair.OdorGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSheetModelTest {

    private fun sheet(vararg given: SheetClass): CharacterSheet {
        val byGroup = given.associateBy { it.group }
        fun c(g: SheetGroup) = byGroup[g] ?: SheetClass.absent(g)
        return CharacterSheet(
            schema = SHEET_SCHEMA,
            work = "作品甲",
            roleId = "沈砚",
            meta = SheetMeta.EMPTY,
            identity = c(SheetGroup.IDENTITY),
            faceHead = c(SheetGroup.FACE_HEAD),
            skinSurface = c(SheetGroup.SKIN_SURFACE),
            body = c(SheetGroup.BODY),
            bodyClosure = c(SheetGroup.BODY_CLOSURE),
            genital = c(SheetGroup.GENITAL),
            bodyHair = c(SheetGroup.BODY_HAIR),
            clothing = c(SheetGroup.CLOTHING),
            voice = c(SheetGroup.VOICE),
            habits = c(SheetGroup.HABITS),
        )
    }

    private fun reds(findings: List<SheetFinding>): List<SheetFinding> =
        findings.filter { it.verdict == SheetVerdict.RED }

    // ── R1 十类齐 ────────────────────────────────────────────────────────

    @Test
    fun `R1 十类恰好十个且每类有字段`() {
        assertEquals("十类数量", 10, SheetGroup.COUNT)
        assertEquals("十类键", 10, SheetGroup.KEYS.toSet().size)
        SheetGroup.entries.forEach { g ->
            assertTrue("类 ${g.key} 至少一个字段", SheetFields.ofGroup(g).isNotEmpty())
        }
        assertEquals("字段总数", 63, SheetFields.ALL.size)
        assertEquals("有闭集的档字段", 33, SheetFields.ALL.count { it.hasClosedSet })
        assertEquals("无闭集只许 absent 的字段", 17, SheetFields.PENDING.size)
        assertEquals("数值字段", 9, SheetFields.ALL.count { it.kind == SheetFieldKind.NUMBER })
        assertEquals("文本字段", 3, SheetFields.ALL.count { it.kind == SheetFieldKind.TEXT })
        // 1260：卡 schema 增「分区色值」一格（13 区结构，不在卡层复制区清单）。
        assertEquals("分区色值字段", 1, SheetFields.ALL.count { it.kind == SheetFieldKind.ZONE_COLORS })
        assertEquals("分区色值须在基础肤色与体表类", SheetGroup.SKIN_SURFACE, SheetFields.field("zoneColors").group)
    }

    @Test
    fun `R1 十类键与卡头不齐时判红`() {
        val missingOne = SheetGroup.KEYS - "voice"
        val f = CardSheetChecks.r1TenGroups(missingOne)
        assertEquals("缺一类须红", SheetVerdict.RED, f.verdict)
        assertTrue("须点名缺哪类", f.why.contains("voice"))
        // 多一类也红（十类不是「至少十类」）
        val extra = CardSheetChecks.r1TenGroups(SheetGroup.KEYS + "extra")
        assertEquals("多一类也须红", SheetVerdict.RED, extra.verdict)
        assertTrue("齐时过", CardSheetChecks.r1TenGroups(SheetGroup.KEYS).verdict == SheetVerdict.PASS)
        // 卡头四键不是类：带上它们仍须过（否则合法卡被本判据恒红）
        val withHeader = CardSheetChecks.r1TenGroups(SheetGroup.KEYS + CardSheetChecks.HEADER_KEYS)
        assertEquals("卡头键须被摘掉：${withHeader.why}", SheetVerdict.PASS, withHeader.verdict)
    }

    @Test
    fun `R1 下体七轴与1202三轴逐个在册`() {
        assertEquals("七轴字段", listOf("length", "girth", "curve", "glans", "skin", "puberty", "phase"), SheetFields.SEVEN_AXES)
        SheetFields.SEVEN_AXES.forEach { id ->
            assertEquals("$id 须在 genital", SheetGroup.GENITAL, SheetFields.field(id).group)
            assertTrue("$id 须有闭集", SheetFields.field(id).hasClosedSet)
        }
        listOf("frame", "muscle", "fat").forEach { id ->
            assertEquals("$id 须在封闭档类", SheetGroup.BODY_CLOSURE, SheetFields.field(id).group)
        }
    }

    // ── R8 档字段全引用既有定义（同一份词，逐字对得上）──────────────────

    /** 从**源头**重算期望词表；与 SheetFields 的取词函数分开算，才是真对照。 */
    private fun expectedWords(id: String): List<String>? = when (id) {
        "ageBand" -> AgeTier.entries.map { it.label }
        "faceShape" -> AnchorFields.spec("face.shape").words
        "eyes" -> AnchorFields.spec("face.eyes").words
        "nose" -> AnchorFields.spec("face.nose").words
        "lips" -> AnchorFields.spec("face.lips").words
        "brows" -> AnchorFields.spec("face.brows").words
        "pupil" -> AnchorFields.spec("face.pupil").words
        "baseSkinTone" -> AnchorFields.spec("face.skin").words.filter { it in setOf("白", "黄", "麦色", "深") }
        "surfaceMarks" -> AnchorFields.spec("face.skin").words.filter { it in setOf("痣", "疤", "斑") }
        "baseGloss" -> GlossTier.entries.map { it.label }
        "frame" -> AXIS_WORDS.getValue(Axis.FRAME)
        "muscle" -> AXIS_WORDS.getValue(Axis.MUSCLE)
        "fat" -> AXIS_WORDS.getValue(Axis.FAT)
        "posture" -> Posture.entries.map { it.label }
        "length" -> LengthTier.entries.map { it.label }
        "girth" -> Girth.entries.map { it.label }
        "curve" -> CurveTier.entries.map { it.label }
        "glans" -> GlansShapeTier.entries.map { it.label }
        "skin" -> SkinTier.entries.map { it.label }
        "puberty" -> PubertyTier.entries.map { it.label }
        "phase", "baselinePhase" -> PhaseTier.entries.map { it.label }
        "flaccidBand" -> FlaccidSize.entries.map { it.label }
        "distribution" -> DensityGrade.entries.map { it.label }
        "shape" -> HairShape.entries.map { it.label }
        "edge" -> EdgeGrade.entries.map { it.label }
        "sites" -> HairSite.entries.map { it.label }
        "odor" -> OdorGrade.entries.map { it.label }
        "spreadGrade" -> AnchorFields.spec("g.pubicHairSpread").words
        "fabricPreference" -> FabricClass.entries.map { it.label }
        "innerStyle" -> InnerStyle.entries.map { it.label }
        "voiceLine" -> AnchorFields.spec("face.voice").words
        "activity" -> Habit.entries.map { it.label }
        else -> null
    }

    @Test
    fun `R8 每个有闭集的档字段逐字等于源头词表`() {
        var checked = 0
        SheetFields.ALL.filter { it.hasClosedSet }.forEach { f ->
            val expected = expectedWords(f.id)
            assertNotNull("字段 ${f.id} 有闭集但测试没给它挂源头，等于没核", expected)
            assertEquals("字段 ${f.id} 的词表须逐字等于源头", expected, f.words())
            checked++
        }
        assertEquals("须逐字段核满 33 个", 33, checked)
    }

    @Test
    fun `R8 负例 换一组同义词必须对不上`() {
        // 假若有人把「窄中宽」改成「细小宽」，这条断言必须能咬住
        val fake = listOf("细", "小", "宽")
        assertNotEquals("同义改写不是引用", AXIS_WORDS.getValue(Axis.FRAME), fake)
        assertEquals("既有档是窄中宽", listOf("窄", "中", "宽"), AXIS_WORDS.getValue(Axis.FRAME))
    }

    private fun assertNotEquals(msg: String, a: Any?, b: Any?) = assertFalse(msg, a == b)

    // ── R3 闭集 ──────────────────────────────────────────────────────────

    @Test
    fun `R3 闭集收表内词 拒表外自由字符串`() {
        val face = SheetFields.field("faceShape")
        assertTrue("脸型收鹅蛋", face.accepts(AnchorFields.spec("face.shape").words.first()))
        assertFalse("脸型拒自由字符串", face.accepts("一张很有故事的脸"))
        val s = sheet(SheetClass.set(SheetGroup.FACE_HEAD, mapOf("faceShape" to listOf("一张很有故事的脸"))))
        val reds = reds(CardSheetChecks.r3ClosedSet(s))
        assertTrue("表外值须红", reds.any { it.code == CardSheetChecks.CODE_NOT_IN_CLOSED })
        // 负例自检：合法档不许被误判
        val ok = sheet(SheetClass.set(SheetGroup.FACE_HEAD, mapOf("faceShape" to listOf("方"))))
        assertTrue("合法档不许红", reds(CardSheetChecks.r3ClosedSet(ok)).isEmpty())
    }

    @Test
    fun `R3 仓内无闭集的字段只许absent`() {
        val s = sheet(SheetClass.set(SheetGroup.CLOTHING, mapOf("size" to listOf("L"))))
        val reds = reds(CardSheetChecks.r3ClosedSet(s))
        assertTrue("尺码无闭集，填 L 须红", reds.any { it.code == CardSheetChecks.CODE_NO_CLOSED_SET })
        val absent = sheet()
        assertTrue("全 absent 合法", reds(CardSheetChecks.r3ClosedSet(absent)).isEmpty())
    }

    @Test
    fun `R3 数值只收有限正数`() {
        assertTrue("170 合法", reds(CardSheetChecks.r3ClosedSet(sheet(
            SheetClass.set(SheetGroup.BODY, mapOf("heightCm" to listOf("170"))),
        ))).isEmpty())
        listOf("0", "-3", "abc", "NaN", "Infinity").forEach { bad ->
            val reds = reds(CardSheetChecks.r3ClosedSet(sheet(
                SheetClass.set(SheetGroup.BODY, mapOf("heightCm" to listOf(bad))),
            )))
            assertTrue("身高 $bad 须红", reds.any { it.code == CardSheetChecks.CODE_BAD_NUMBER })
        }
    }

    @Test
    fun `R3 七轴缺一即红 全有才过`() {
        val six = SheetFields.SEVEN_AXES.dropLast(1).associateWith { listOf(SheetFields.field(it).words().first()) }
        val reds = reds(CardSheetChecks.r3ClosedSet(sheet(SheetClass.set(SheetGroup.GENITAL, six))))
        assertTrue("缺时相须红", reds.any { it.code == CardSheetChecks.CODE_SEVEN_AXES })
        val seven = SheetFields.SEVEN_AXES.associateWith { listOf(SheetFields.field(it).words().first()) }
        assertTrue("七轴齐须过", reds(CardSheetChecks.r3ClosedSet(sheet(SheetClass.set(SheetGroup.GENITAL, seven)))).isEmpty())
    }

    @Test
    fun `R3 未知字段与类槽错位都红`() {
        val unknown = sheet(SheetClass.set(SheetGroup.FACE_HEAD, mapOf("face.unknown" to listOf("方"))))
        assertTrue("表外字段须红", reds(CardSheetChecks.r3ClosedSet(unknown)).any { it.code == CardSheetChecks.CODE_UNKNOWN_FIELD })
        val wrong = sheet(SheetClass.set(SheetGroup.BODY, mapOf("faceShape" to listOf("方"))))
        assertTrue("字段写错类须红", reds(CardSheetChecks.r3ClosedSet(wrong)).any { it.code == CardSheetChecks.CODE_WRONG_GROUP })
    }

    @Test
    fun `R3 absent类带值 空值 重复 超项 都红`() {
        val absentWithValues = CharacterSheet(
            schema = SHEET_SCHEMA, work = "作品甲", roleId = "沈砚", meta = SheetMeta.EMPTY,
            identity = SheetClass(SheetGroup.IDENTITY, SheetClassState.ABSENT, mapOf("name" to listOf("沈砚"))),
            faceHead = SheetClass.absent(SheetGroup.FACE_HEAD),
            skinSurface = SheetClass.absent(SheetGroup.SKIN_SURFACE),
            body = SheetClass.absent(SheetGroup.BODY),
            bodyClosure = SheetClass.absent(SheetGroup.BODY_CLOSURE),
            genital = SheetClass.absent(SheetGroup.GENITAL),
            bodyHair = SheetClass.absent(SheetGroup.BODY_HAIR),
            clothing = SheetClass.absent(SheetGroup.CLOTHING),
            voice = SheetClass.absent(SheetGroup.VOICE),
            habits = SheetClass.absent(SheetGroup.HABITS),
        )
        assertTrue("absent 带值须红", reds(CardSheetChecks.r3ClosedSet(absentWithValues)).any { it.code == CardSheetChecks.CODE_ABSENT_WITH_VALUES })

        val dup = sheet(SheetClass.set(SheetGroup.BODY_HAIR, mapOf("sites" to listOf("阴囊", "阴囊"))))
        assertTrue("重复值须红", reds(CardSheetChecks.r3ClosedSet(dup)).any { it.code == CardSheetChecks.CODE_DUP_VALUE })

        val tooMany = sheet(SheetClass.set(SheetGroup.BODY_HAIR,
            mapOf("sites" to HairSite.entries.map { it.label } + "阴囊")))
        assertTrue("超项须红", reds(CardSheetChecks.r3ClosedSet(tooMany)).any { it.code == CardSheetChecks.CODE_TOO_MANY })

        val empty = sheet(SheetClass.set(SheetGroup.FACE_HEAD, mapOf("faceShape" to emptyList())))
        assertTrue("有键无值须红", reds(CardSheetChecks.r3ClosedSet(empty)).any { it.code == CardSheetChecks.CODE_EMPTY_VALUE })
    }

    @Test
    fun `R3 身份必填与roleId对齐`() {
        val lacking = sheet(SheetClass.set(SheetGroup.IDENTITY, mapOf("roleId" to listOf("沈砚"))))
        assertTrue("已填身份缺姓名须红", reds(CardSheetChecks.r3ClosedSet(lacking)).any { it.code == CardSheetChecks.CODE_REQUIRED_MISSING })

        val mismatch = sheet(SheetClass.set(SheetGroup.IDENTITY,
            mapOf("roleId" to listOf("别人"), "name" to listOf("沈砚"))))
        assertTrue("身份 id 与卡头不一致须红",
            reds(CardSheetChecks.r3ClosedSet(mismatch)).any { it.code == CardSheetChecks.CODE_ROLE_MISMATCH })

        val bad = sheet(SheetClass.set(SheetGroup.IDENTITY, mapOf("roleId" to listOf("_index"), "name" to listOf("沈砚"))))
        assertTrue("保留名 _index 须红", reds(CardSheetChecks.r3ClosedSet(bad)).isNotEmpty())
    }
}
