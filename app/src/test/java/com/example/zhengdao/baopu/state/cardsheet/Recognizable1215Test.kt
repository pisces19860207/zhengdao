// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百一十五批 · 辨识四组与 `[角色卡]` 摘要的判据 R1–R7 ＋ 夹具 F1–F4。
// 判据必须喂坏例子（新造档名／三行摘要／常态档／未落码编值），否则撤掉红分支照样全绿。
package com.example.zhengdao.baopu.state.cardsheet

import com.example.zhengdao.baopu.state.anchor.AnchorFields
import com.example.zhengdao.baopu.state.casting.CastingRefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class Recognizable1215Test {

    private val pkgDir = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet"
    private val reportRel = "1215-交付-2026-12-11.md"
    private val doc1212Rel = "docs/档表-角色身份特征.md"

    private fun repoRoot(): File = if (File(pkgDir).isDirectory) File(".") else File("..")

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

    private fun upstreamOf(entry: RecEntry): List<String> =
        if (entry.id == "trace.mark") {
            CastingRefs.field("mark.skin").words()
        } else {
            SheetFields.field(entry.fieldId).words()
        }

    private fun redCodes(findings: List<SheetFinding>): List<String> =
        findings.filter { it.verdict == SheetVerdict.RED }.map { it.code }

    // ── R1 四组齐、档名来自既有档、出处带 file:行 ──────────────────────────

    @Test
    fun `R1 四组各格都在既有字段上`() {
        assertEquals("辨识四组", 4, RecGroup.COUNT)
        assertEquals("条目共 11 格", 11, Recognizable.ALL.size)

        val byGroup = Recognizable.ALL.groupBy { it.group }.mapValues { entry -> entry.value.map { it.fieldId } }
        assertEquals("脸：脸型／眉眼／鼻口", listOf("faceShape", "eyes", "brows", "nose", "lips"), byGroup[RecGroup.FACE])
        assertEquals("痕迹：疤痣斑＋纹身", listOf("surfaceMarks", "tattoo"), byGroup[RecGroup.TRACE])
        assertEquals("声音：音高／音色／语速", listOf("pitch", "timbre", "speechRate"), byGroup[RecGroup.VOICE])
        assertEquals("小动作：习惯动作", listOf("gestures"), byGroup[RecGroup.GESTURE])

        Recognizable.ALL.forEach { entry ->
            assertTrue("字段 ${entry.fieldId} 须是 1207 既有字段", SheetFields.known(entry.fieldId))
            assertEquals("字段 ${entry.fieldId} 须落在「${entry.group.cn}」对应的类",
                entry.group.sheetGroup, SheetFields.field(entry.fieldId).group)
            assertTrue("条目 ${entry.id} 缺出处 file:行：${entry.caliber}", Regex(""":\d+""").containsMatchIn(entry.caliber))
        }
        println("[读数] R1 四组 $byGroup")
    }

    @Test
    fun `R1 档名逐字来自上游表 不新造`() {
        val findings = RecognitionRules.validateEntries(Recognizable.ALL) { upstreamOf(it) }
        assertTrue("真表不许有红：${redCodes(findings)}", redCodes(findings).isEmpty())

        // 有闭集的必须真有词；未落码的必须一个词都没有。
        Recognizable.ALL.filter { !it.absent }.forEach { assertTrue("${it.id} 须有闭集词", it.words.isNotEmpty()) }
        Recognizable.ALL.filter { it.absent }.forEach { assertTrue("${it.id} 未落码，词须为空", it.words.isEmpty()) }

        // 1197 M1：痕迹走 852 的 mark 口径，且与 1207 surfaceMarks 逐字相同（不是第二份词表）。
        assertTrue("852 mark.skin 非空（否则本判据恒真）", CastingRefs.field("mark.skin").words().isNotEmpty())
        assertEquals("痕迹词须逐字等于 852 mark.skin",
            CastingRefs.field("mark.skin").words(), Recognizable.ALL.first { it.id == "trace.mark" }.words)
        assertEquals("痕迹词须逐字等于 1207 surfaceMarks",
            SheetFields.field("surfaceMarks").words(), Recognizable.ALL.first { it.id == "trace.mark" }.words)

        // 脸五格逐字等于 747 五官行（源头重算，不读被测的取词函数）。
        assertEquals(AnchorFields.spec("face.shape").words, SheetFields.field("faceShape").words())
        assertEquals(AnchorFields.spec("face.brows").words, SheetFields.field("brows").words())
        assertEquals(AnchorFields.spec("face.eyes").words, SheetFields.field("eyes").words())
        assertEquals(AnchorFields.spec("face.nose").words, SheetFields.field("nose").words())
        assertEquals(AnchorFields.spec("face.lips").words, SheetFields.field("lips").words())
        println("[读数] R1 痕迹 ${Recognizable.ALL.first { it.id == "trace.mark" }.words}｜脸型 ${SheetFields.field("faceShape").words()}")
    }

    @Test
    fun `R1 常态词在1212表里确有出处 1334起为零`() {
        val doc = File(repoRoot(), doc1212Rel)
        assertTrue("缺 1212 档表：$doc1212Rel", doc.isFile)
        val text = doc.readText()
        // 1212 仍写着三个常态档的**写作口径**（在册，一个字没删）……
        assertTrue("1212 须写「眉中」是常态", text.contains("不重不淡"))
        assertTrue("1212 须写「鼻梁适中」是常态", text.contains("梁线不高不塌"))
        assertTrue("1212 须写「唇适中」是常态", text.contains("上下唇厚度平常"))
        // ……但 747 卡闭集里根本没有这些词（1334 病根）：写作口径 ≠ 卡档 ⇒ 常态位一个都不许登记。
        assertEquals("常态词须为空集（747 闭集内无常态词）", emptySet<String>(), RecognitionRules.NORMAL_WORDS)
        listOf("face.brows" to "中", "face.nose" to "适中", "face.lips" to "适中").forEach { (id, word) ->
            val words = AnchorFields.spec(id).words
            assertTrue("$id 的 747 闭集须非空（否则本判据恒真）", words.isNotEmpty())
            assertFalse("$id 的 747 闭集里不许出现常态词「$word」：$words", words.contains(word))
        }
        println("[读数] R1 常态词 ${RecognitionRules.NORMAL_WORDS}｜747 三行闭集逐行核过")
    }

    // ── R2 摘要 ≤2 行 ───────────────────────────────────────────────────

    @Test
    fun `R2 摘要最多两行 且样例逐字`() {
        val full = sheet(
            SheetClass.set(
                SheetGroup.FACE_HEAD,
                mapOf(
                    "faceShape" to listOf("方"),
                    "eyes" to listOf("圆眼"),
                    "brows" to listOf("浓"),
                    "nose" to listOf("高挺"),
                    "lips" to listOf("薄"),
                ),
            ),
            SheetClass.set(SheetGroup.SKIN_SURFACE, mapOf("surfaceMarks" to listOf("疤", "痣"))),
        )
        val lines = full.recognizableLines()
        assertEquals("摘要行数", 1, lines.size)
        assertEquals("样例须逐字", "[角色卡] 脸型=方｜眼=圆眼｜痕迹=疤、痣", lines[0])
        assertTrue("行头须是 [角色卡]", lines.all { it.startsWith("[角色卡] ") })
        // 每组最多挑 2 格：5 个脸格只出 2 个（脸型、眼），眉鼻唇不上摘要。
        assertFalse("摘要不是打勾表", lines[0].contains("唇="))
        assertTrue("上限恒 ≤2", lines.size <= REC_MAX_LINES)
        println("[样例] " + lines.joinToString("\n"))
    }

    // ── R3 常态档不进摘要 ───────────────────────────────────────────────

    @Test
    fun `R3 常态档不进摘要 1334起三格无常态位`() {
        // 1334：三格的 747 闭集里没有「中／适中」⇒ 没有常态档可登记。真卡写这两个词，
        // 装载层第一道闸（CardSheetChecks／CardSheetEdit 的 accepts）当场拒，卡根本读不进来。
        listOf("brows" to "中", "nose" to "适中", "lips" to "适中").forEach { (id, word) ->
            assertFalse("字段 $id 不许收表外值「$word」", SheetFields.field(id).accepts(word))
        }
        // 摘要层：没有常态位 ⇒ 只出卡上真有的 747 档（真档不是默认值，照常进摘要）。
        val real = sheet(SheetClass.set(SheetGroup.FACE_HEAD, mapOf("nose" to listOf("高挺"))))
        assertEquals("真档须照常进摘要", listOf("[角色卡] 鼻=高挺"), real.recognizableLines())
        // 空卡：默认值不是特征 ⇒ 无摘要行（不是「普通脸、正常声」）。
        assertTrue("空卡摘要须为空", sheet().recognizableLines().isEmpty())
        // 未填的格也不出行：眉／唇都没填，摘要里不许冒出「眉=」「唇=」。
        assertTrue("未填格不许凭空出值",
            real.recognizableLines().none { it.contains("眉=") || it.contains("唇=") })
        println("[读数] R3 真档=${real.recognizableLines()}｜空卡=${sheet().recognizableLines()}")
    }

    // ── R4 未落码规格标 absent(原因) ─────────────────────────────────────

    @Test
    fun `R4 未落码的音高音色语速小动作只许 absent`() {
        val rec = sheet().recognizable
        val voice = rec.of(RecGroup.VOICE)
        assertEquals("声音三格", listOf("pitch", "timbre", "speechRate"), voice.map { it.entry.fieldId })
        voice.forEach { slot ->
            assertEquals("${slot.entry.cn} 须 absent", RecState.ABSENT, slot.state)
            assertTrue("${slot.entry.cn} 须带原因", slot.reason.contains("规格未落码"))
            assertTrue("${slot.entry.cn} 不许带值", slot.values.isEmpty())
            assertTrue("${slot.entry.cn} 不许有词", slot.entry.words.isEmpty())
        }
        val gesture = rec.of(RecGroup.GESTURE).first()
        assertEquals("习惯动作须 absent", RecState.ABSENT, gesture.state)
        assertTrue("习惯动作须带原因", gesture.reason.contains("规格未落码"))
        // 未落码的组不在摘要里出现（不编「音高低」「摸后颈」）。
        assertTrue("摘要不许出现声音组", rec.lines.none { it.contains("音高") || it.contains("音色") || it.contains("语速") })
        assertTrue("摘要不许出现小动作组", rec.lines.none { it.contains("习惯动作") })
        // 纹身是 852 的 NONE 源，同样不编值。
        val tattoo = rec.of(RecGroup.TRACE).first { it.entry.fieldId == "tattoo" }
        assertEquals(RecState.ABSENT, tattoo.state)
        assertTrue("纹身须说明无闭集：${tattoo.reason}", tattoo.reason.contains("无既有闭集"))
        println("[读数] R4 声音 ${voice.map { it.reason }}｜动作 ${gesture.reason}")
    }

    // ── R5 不改 1207 十类定义 ────────────────────────────────────────────

    @Test
    fun `R5 十类与63字段一字未改 只增派生`() {
        assertEquals("十类仍 10", 10, SheetGroup.COUNT)
        assertEquals("字段仍 63 格", 63, SheetFields.ALL.size)
        assertEquals(
            "类键与次序都不许动",
            listOf("identity", "faceHead", "skinSurface", "body", "bodyClosure", "genital", "bodyHair", "clothing", "voice", "habits"),
            SheetGroup.KEYS,
        )
        // 四组只是引用：每个 fieldId 都必须在十类表里，条目本身不进 SheetFields。
        Recognizable.ALL.forEach { entry ->
            assertTrue("条目 ${entry.id} 不许新造字段", SheetFields.BY_ID.containsKey(entry.fieldId))
            assertFalse("辨识条目不是十类字段", SheetFields.BY_ID.containsKey(entry.id))
        }
        println("[读数] R5 十类=10｜字段=${SheetFields.ALL.size}｜四组引用 ${Recognizable.ALL.size} 格")
    }

    // ── R6 硬规七（全 internal、仍是五个源文件）────────────────────────────

    private fun publicTopLevelDecls(text: String): List<String> {
        val decl = Regex(
            """^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b"""
        )
        return text.lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }

    @Test
    fun `R6 硬规七 公开面零变化`() {
        val dir = File(repoRoot(), pkgDir)
        val files = dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.associate { it.name to it.readText() }
        assertEquals("cardsheet 包仍 5 个源文件（本批不新开文件）", 5, files.size)
        val violations = files.flatMap { (name, text) -> publicTopLevelDecls(text).map { "$name:$it" } }
        assertTrue("顶层不许非 internal 声明，实为 $violations", violations.isEmpty())
        assertTrue("1215 的派生须落在 CardSheetTypes.kt",
            files.getValue("CardSheetTypes.kt").contains("internal object Recognizable"))
        // 负例自检：public 类必须被数到（否则本判据恒真）。
        assertTrue("负例须被抓", publicTopLevelDecls("class Leaky {\n}\n").isNotEmpty())
        println("[读数] R6 文件 ${files.keys.sorted()}｜公开顶层 0")
    }

    // ── R7 报告首行 DONE ───────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        // 交付报告：仓内 docs/批次报告（入库，换树也能验）＋工作区根（本次交付的人读位置）都认。
        // 相对路径 File("..").parentFile 为 null，必须先 canonicalFile（1267 的教训）。
        val root = repoRoot().canonicalFile
        val report = listOf(
            File(root, "docs/批次报告/$reportRel"),
            File(root, "docs/$reportRel"),
            File(root, reportRel),
            File(root.parentFile ?: root, reportRel),
        ).firstOrNull { it.isFile }
        assertTrue("缺交付报告（树根或工作区根）：$reportRel", report != null)
        val first = report!!.readText().lineSequence().firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        println("[读数] R7 首行 $first")
    }

    // ── 夹具 F1–F4（每条都喂坏例子，并配一条负例证明判据非恒真）────────────

    @Test
    fun `F1 新造了既有表没有的档名 必须红`() {
        val fake = Recognizable.present(
            RecGroup.FACE, "face.fake", "faceShape", "脸型", "AnchorSpecTable.kt:55",
            words = { listOf("棱角") },
        )
        val findings = RecognitionRules.validateEntries(listOf(fake)) { upstreamOf(it) }
        assertTrue("新造档名须红：${redCodes(findings)}", redCodes(findings).contains(RecognitionRules.CODE_INVENTED))
        // 1212 的别名（瓜子）也不是卡档：它是「识别用别名」，落卡要映射到 心形／鹅蛋（1212 §四）。
        val alias = Recognizable.present(
            RecGroup.FACE, "face.alias", "faceShape", "脸型", "AnchorSpecTable.kt:55",
            words = { listOf("瓜子") },
        )
        val aliasFindings = RecognitionRules.validateEntries(listOf(alias)) { upstreamOf(it) }
        assertTrue("别名当卡档须红：${redCodes(aliasFindings)}",
            redCodes(aliasFindings).contains(RecognitionRules.CODE_INVENTED))
        // 控制组：真表必须绿（判据不是恒红）。
        assertTrue("真表须绿", redCodes(RecognitionRules.validateEntries(Recognizable.ALL) { upstreamOf(it) }).isEmpty())
        println("[夹具] F1 $findings｜alias=$aliasFindings")
    }

    @Test
    fun `F2 摘要写了三行 必须红`() {
        val three = listOf("[角色卡] 脸型=方", "[角色卡] 眼=圆眼", "[角色卡] 痕迹=疤")
        val findings = RecognitionRules.validateLines(three)
        assertTrue("3 行须红：${redCodes(findings)}", redCodes(findings).contains(RecognitionRules.CODE_TOO_MANY_LINES))
        // 控制组：2 行合法。
        assertTrue("2 行须绿", redCodes(RecognitionRules.validateLines(three.take(2))).isEmpty())
        println("[夹具] F2 $findings")
    }

    @Test
    fun `F3 常态档判据休眠 但分支仍在册`() {
        // 1334：常态词成了空集 ⇒「常态档进摘要」这条红分支当前**无数据可触发**（休眠，不是删掉）。
        assertTrue("常态词须为空集", RecognitionRules.NORMAL_WORDS.isEmpty())
        assertTrue("休眠期同一行不红（记录休眠事实，不假装咬得住）",
            redCodes(RecognitionRules.validateLines(listOf("[角色卡] 鼻=适中｜唇=适中"))).isEmpty())
        // 分支必须在册：谁把 `in NORMAL_WORDS` 删掉，这里就红（剥注释后核 token，注释里提到不算）。
        val code = File(repoRoot(), "$pkgDir/CardSheetTypes.kt").readText()
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }
        assertTrue("REC-F3 判据须仍在册", code.contains("REC-F3-NORMAL-TIER"))
        assertTrue("常态档过滤分支须仍在册", code.contains("in NORMAL_WORDS"))
        // 负例自检：不含 token 的代码不许被判在册（否则本判据恒真）。
        assertFalse("负例须被抓", "fun x() = 1\n".contains("in NORMAL_WORDS"))
        println("[夹具] F3 休眠：NORMAL_WORDS=${RecognitionRules.NORMAL_WORDS}")
    }

    @Test
    fun `F4 未落码规格编了个值 必须红`() {
        val fake = RecEntry(
            id = "voice.fake", group = RecGroup.VOICE, fieldId = "pitch", cn = "音高",
            caliber = "CardSheetFields.kt:188",
            absentReason = "规格未落码",
            wordsOf = { listOf("低") },
        )
        val entries = RecognitionRules.validateEntries(listOf(fake)) { upstreamOf(it) }
        assertTrue("未落码编值须红：${redCodes(entries)}", redCodes(entries).contains(RecognitionRules.CODE_ABSENT_VALUE))
        val lines = RecognitionRules.validateLines(listOf("[角色卡] 音高=低"))
        assertTrue("未落码组进行须红：${redCodes(lines)}", redCodes(lines).contains(RecognitionRules.CODE_ABSENT_VALUE))
        // 控制组：真的未落码条目（词恒空）必须绿。
        assertTrue("真未落码须绿", redCodes(
            RecognitionRules.validateEntries(Recognizable.ALL.filter { it.absent }) { upstreamOf(it) },
        ).isEmpty())
        println("[夹具] F4 entries=$entries lines=$lines")
    }
}
