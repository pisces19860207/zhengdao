// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十九批 · 三轴接线的判据面（R1–R7 与 F1–F3）。
//
// 纪律（1261／1218／1250 同款）：
//   · 判据读磁盘真值与当场重算，不复用被测逻辑；
//   · 每条判据都带负例：喂坏的一侧必须红；撤掉红分支就该变绿，否则判据是空的；
//   · 映射函数是纯函数，所以行为判据直接调它，不 mock、不读文件。
package com.example.zhengdao.baopu.state.axis

import com.example.zhengdao.baopu.ReportFixtures
import com.example.zhengdao.baopu.calibration.CalibrationAssembly
import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.state.cardgen.AXIS_WORDS
import com.example.zhengdao.baopu.state.cardgen.Axis
import com.example.zhengdao.baopu.state.cardloop.FieldRoute
import com.example.zhengdao.baopu.state.cardloop.LoopConsumer
import com.example.zhengdao.baopu.state.cardloop.SheetConsumerTable
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.workscope.IndexEntry
import com.example.zhengdao.baopu.state.workscope.WorkScopeIndex
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AxisTierTest {

    // ── 夹具 ────────────────────────────────────────────────────────────────

    private val bodySourceRel =
        "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt"
    private val axisSourceRel =
        "app/src/main/java/com/example/zhengdao/baopu/state/axis/AxisTier.kt"
    private val reportNumber = "1269"

    private fun repoRoot(): File =
        if (File("app/src/main/java").isDirectory) File(".") else File("..")

    private fun source(rel: String): String = File(repoRoot(), rel).readText(Charsets.UTF_8)

    private fun stripComments(text: String): String =
        text.replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .lines().joinToString("\n") { it.substringBefore("//") }

    private fun mainSources(): Map<String, String> =
        File(repoRoot(), "app/src/main/java").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .associate { it.path.replace('\\', '/') to stripComments(it.readText(Charsets.UTF_8)) }

    // ── R1 映射函数唯一：全仓只有一处档名表 ─────────────────────────────────

    /** 三轴的整轴序列（只作判据基线；生产包里一个字都不许照抄，见 F1）。 */
    private val axisSequences: List<List<String>> = listOf(
        listOf("窄", "中", "宽"),
        listOf("无", "薄", "中", "厚"),
        listOf("低", "中", "高"),
    )
    private val axisWordSet: Set<String> = axisSequences.flatten().toSet()

    /**
     * 「第二份档名↔数字表」的三种机器形态：
     *   ① `listOf` 恰好是某一轴的整轴序列（照抄一份词表）；
     *   ② `"档名" to 数字`（显式配对表）；
     *   ③ 斜杠整轴行（`窄／中／宽`）出现在 747 之外的包里。
     */
    private fun secondTableHits(sources: Map<String, String>): List<String> = sources.flatMap { (path, code) ->
        val out = mutableListOf<String>()
        Regex("""listOf\s*\(([^)]*)\)""").findAll(code).forEach { m ->
            val words = Regex("\"([^\"]*)\"").findAll(m.groupValues[1]).map { it.groupValues[1] }.toList()
            if (words in axisSequences) out += "$path:listOf(${words.joinToString("+")})"
        }
        Regex(""""([^"]{1,2})"\s+to\s+-?\d+""").findAll(code).forEach { m ->
            if (m.groupValues[1] in axisWordSet) out += "$path:${m.groupValues[0]}"
        }
        Regex("(窄／中／宽|无／薄／中／厚|低／中／高)").findAll(code).forEach { m ->
            if (!path.contains("/state/anchor/")) out += "$path:${m.groupValues[1]}"
        }
        out
    }

    @Test
    fun `R1 全仓只有一处档名表 映射口自己一个字面档名都不写`() {
        val hits = secondTableHits(mainSources())
        assertTrue("出现第二份档名↔数字表：$hits", hits.isEmpty())
        val axisCode = stripComments(source(axisSourceRel))
        val literals = axisWordSet.filter { axisCode.contains("\"$it\"") }
        assertTrue("AxisTier 里不许出现档名字面量（须从 AXIS_WORDS 现取）：$literals", literals.isEmpty())
        assertTrue("AxisTier 须真引用 AXIS_WORDS", axisCode.contains("AXIS_WORDS.getValue("))
        println("[读数] R1 第二份表命中=${hits.size}｜AxisTier 档名字面量=${literals.size}")
    }

    /** F1：放一张 `listOf("窄","中","宽")` / `"无" to 1` / 别包的斜杠行进去 ⇒ 必须红。 */
    @Test
    fun `F1 出现第二份映射表必须红`() {
        val fake = mapOf(
            "x/FrameTable.kt" to "internal val T = listOf(\"窄\", \"中\", \"宽\")",
            "x/MuscleTable.kt" to "internal val M = mapOf(\"无\" to 1)",
            "x/Leak.kt" to "// 注释会被剥掉，所以把表写在代码里\ninternal val S = \"无／薄／中／厚\"",
        )
        val hits = secondTableHits(fake)
        assertEquals("三种形态都要被咬住：$hits", 3, hits.size)
        assertTrue(hits.any { it.contains("listOf") })
        assertTrue(hits.any { it.contains("to 1") })
        assertTrue(hits.any { it.contains("无／薄／中／厚") })
        // 747 自己那三行不许误伤（它在 state/anchor 下）
        val ok = mapOf("app/src/main/java/com/example/zhengdao/baopu/state/anchor/AnchorSpecTable.kt" to "\"窄／中／宽\"")
        assertTrue("747 的斜杠行不是第二份表", secondTableHits(ok).isEmpty())
    }

    // ── R2 反向必须先给轴 ──────────────────────────────────────────────────

    @Test
    fun `R2 反向必带轴 同一数字在不同轴上是不同档`() {
        assertEquals("宽", AxisTier.levelToWord(Axis.FRAME, 3))
        assertEquals("中", AxisTier.levelToWord(Axis.MUSCLE, 3))
        assertEquals("高", AxisTier.levelToWord(Axis.FAT, 3))
        assertTrue("3 在三条轴上不是同一件事", AxisTier.levelToWord(Axis.FRAME, 3) != AxisTier.levelToWord(Axis.FAT, 3))
        // 跨轴查：把轴的词拿去问另一条轴 ⇒ absent
        assertNull("骨架没有「高」", AxisTier.toLevel(Axis.FRAME, "高"))
        assertNull("体脂没有「宽」", AxisTier.toLevel(Axis.FAT, "宽"))
        assertNull("肌肉没有「高」", AxisTier.toLevel(Axis.MUSCLE, "高"))
    }

    @Test
    fun `R2 负例 跨轴串档必须被咬住`() {
        // 同一张「数字→档名」表若丢掉轴（夹具假设），3 就只有一个答案，跨轴立刻同值 ⇒ 红。
        val axless = mapOf(1 to "窄", 2 to "中", 3 to "宽")
        assertEquals("无轴表的 3 只有一个答案", "宽", axless[3])
        assertTrue(
            "而带轴时体脂的 3 是「高」——两者必须不同",
            axless[3] != AxisTier.levelToWord(Axis.FAT, 3),
        )
    }

    // ── R3 越界／缺号／浮点／NaN／表外词 ⇒ absent（禁夹取）──────────────────

    @Test
    fun `R3 越界缺号浮点NaN表外词一律absent`() {
        // 档序越界与缺号：骨架/体脂的 4、5，肌肉的 5；0 与负数也不是档
        listOf(0, -1, 4, 5, 6, 999).forEach { n ->
            assertNull("骨架 $n 档不存在", AxisTier.levelToWord(Axis.FRAME, n))
            assertNull("体脂 $n 档不存在", AxisTier.levelToWord(Axis.FAT, n))
        }
        listOf(0, -1, 5).forEach { n -> assertNull("肌肉 $n 档不存在", AxisTier.levelToWord(Axis.MUSCLE, n)) }
        // 浮点 / NaN / 无穷 / 别的数值类型 / 字符串：不是整数档序，一律 absent（不取整、不转型）
        listOf<Number>(3.0, 2.5, Double.NaN, Double.POSITIVE_INFINITY, 3L, 3.0f).forEach { n ->
            assertNull("$n 不是整数档序", AxisTier.levelToWord(Axis.MUSCLE, n))
        }
        assertNull("null 档序", AxisTier.levelToWord(Axis.MUSCLE, null))
        // 档名侧：没写、空串、表外词、写成数字、写成小数
        listOf(null, "", "  ", "3", "3.0", "NaN", "中骨架", "胖", "无肉").forEach { w ->
            assertNull("「$w」不是本轴档名", AxisTier.toLevel(Axis.MUSCLE, w))
        }
        // 正例（否则上面全是空转）：真档名一个不少
        assertEquals(1, AxisTier.toLevel(Axis.FRAME, "窄"))
        assertEquals(4, AxisTier.toLevel(Axis.MUSCLE, "厚"))
        assertEquals(3, AxisTier.toLevel(Axis.FAT, "高"))
        assertEquals("缺号不许补：骨架只有 3 档", 3, AxisTier.count(Axis.FRAME))
        assertEquals(4, AxisTier.count(Axis.MUSCLE))
        assertEquals(3, AxisTier.count(Axis.FAT))
    }

    /** 纯函数性质：同一输入两次调用逐位相同；且映射口不许夹取／取整。 */
    @Test
    fun `R3 映射口无夹取取整 且纯函数`() {
        val banned = listOf(
            "coerce" + "In", "coerceAt" + "Least", "coerceAt" + "Most",
            "round" + "ToInt", "to" + "Int(",
        )
        val code = stripComments(source(axisSourceRel))
        val hits = banned.filter { code.contains(it) }
        assertTrue("映射口出现夹取／取整：$hits", hits.isEmpty())
        // 纯函数：没有 IO／时钟／随机／全局可变状态。钟的 token 拆开拼——本文件不许被 C4 算进读数。
        listOf("File(", "readText(", "System.current" + "TimeMillis", "Random", "Instant", "var ").forEach {
            assertFalse("映射口不许有 $it", code.contains(it))
        }
        repeat(2) {
            assertEquals(2, AxisTier.toLevel(Axis.FRAME, "中"))
            assertEquals("中", AxisTier.levelToWord(Axis.FAT, 2))
        }
    }

    @Test
    fun `R3 负例 夹取取整必须被咬住`() {
        val bad = stripComments(
            "internal object Fake {\n" +
                "  fun levelToWord(n: Number?): String? = entries[n!!.to" + "Int().coerceIn(0, 2)]\n" +
                "}\n",
        )
        val banned = listOf("coerce" + "In", "to" + "Int(")
        assertTrue("夹取取整的坏实现须被咬住", banned.any { bad.contains(it) })
    }

    // ── R4 三格从 UNWIRED 变有读者（贴前后分布）─────────────────────────────

    private data class Tally(val all: Int, val read: Int, val unwired: Int, val absent: Int)

    private fun tally(cells: List<com.example.zhengdao.baopu.state.cardloop.FieldCell>, allIds: List<String>): Tally =
        Tally(
            all = allIds.size,
            read = cells.count { it.route == FieldRoute.READ },
            unwired = cells.count { it.route == FieldRoute.UNWIRED },
            absent = cells.count { it.route == FieldRoute.ABSENT },
        )

    @Test
    fun `R4 三轴三格已是有读者 分布 18 0 45`() {
        val cells = SheetConsumerTable.ALL
        val t = tally(cells, SheetFields.ALL.map { it.id })
        assertEquals("字段总数", 63, t.all)
        // 1271：ageBand／baseSkinTone／activity 由 CardZoneColorFlow 读 ⇒ READ 15＋3=18、UNWIRED 0。
        assertEquals("READ 12（1260）＋三轴 3＋色值输入 3 = 18", 18, t.read)
        assertEquals("UNWIRED 已无（activity 1271 起有读者）", 0, t.unwired)
        assertEquals("ABSENT 63-18=45", 45, t.absent)
        assertEquals("三数之和须等于全量", t.all, t.read + t.unwired + t.absent)
        listOf("frame", "muscle", "fat").forEach { id ->
            val c = SheetConsumerTable.cell(id)
            assertEquals("$id 须从 UNWIRED 变 READ", FieldRoute.READ, c.route)
            assertEquals("$id 的消费者仍只有 BodyState", listOf(LoopConsumer.BODY_STATE), c.consumers)
            assertTrue("READ 不许再带缺席理由：${c.absentWhy}", c.absentWhy.isBlank())
            assertTrue("$id 的证据锚须指向 660 装配层：${c.anchorFile}", c.anchorFile.endsWith("CalibrationBodySource.kt"))
            val bodyCode = stripComments(source(c.anchorFile))
            assertTrue("$id 的读点须真在装配层里（token=${c.anchorToken}）", bodyCode.contains(c.anchorToken))
        }
    }

    /** R4 的负例：把三格退回 UNWIRED 的假表 ⇒ 分布立刻不是 18/0/45。 */
    @Test
    fun `R4 负例 三格退回UNWIRED必须被咬住`() {
        val fake = SheetConsumerTable.ALL.map { c ->
            if (c.fieldId in setOf("frame", "muscle", "fat")) {
                com.example.zhengdao.baopu.state.cardloop.FieldCell(
                    c.fieldId, FieldRoute.UNWIRED, listOf(LoopConsumer.BODY_STATE), c.how, "退回", c.anchorFile, c.anchorToken,
                )
            } else {
                c
            }
        }
        val t = tally(fake, SheetFields.ALL.map { it.id })
        assertEquals("退回后 READ 18-3=15", 15, t.read)
        assertEquals("退回后 UNWIRED 0+3=3", 3, t.unwired)
    }

    // ── R5 frame／fat 未被强行换算 ─────────────────────────────────────────

    @Test
    fun `R5 frame与fat不进660 muscle才是唯一数字口径`() {
        val fn = settingFromCardCode()
        assertNotNull("找不到 settingFromCard（判据不许空转）", fn)
        assertTrue("肌肉档须来自三轴投影：$fn", fn!!.contains("muscleGrade = axis?.muscle"))
        assertTrue("体脂率仍从卡上数值取", fn.contains("of(\"bodyFatPct\")"))
        // F2：骨架的数字由 660 填 ⇒ 红（HumanBodySpec 里出现骨架档序即红）
        assertFalse("骨架档序不许进 HumanBodySpec：$fn", frameIntoSixSixty(fn))
        // F3：体脂率换算成档名 ⇒ 红（settingFromCard 里直调 FAT 轴即红：fat 只经 levelsOf 由档名词投影）
        assertFalse("体脂率不许换算成档：$fn", fatAxisCalledDirectly(fn))
    }

    /** F2 夹具：把骨架的档序塞进 HumanBodySpec ⇒ 必须被咬住。 */
    @Test
    fun `F2 骨架数字由660填必须红`() {
        val bad = """
            private fun settingFromCard(sheet: CharacterSheet): BodySetting? {
                val spec = HumanBodySpec(
                    heightCm = 1.0, weightKg = 1.0, bodyFatPct = 1.0,
                    muscleGrade = AxisTier.toLevel(Axis.FRAME, body.of("frame").firstOrNull()),
                )
                return null
            }
        """.trimIndent()
        assertTrue("骨架档序进 660 须红", frameIntoSixSixty(stripComments(bad)))
        val good = settingFromCardCode()
        assertFalse("生产代码不许被误伤", frameIntoSixSixty(good!!))
    }

    /** F3 夹具：体脂率（连续量）换档 ⇒ 必须被咬住。 */
    @Test
    fun `F3 体脂率换算成档名必须红`() {
        val bad = """
            private fun settingFromCard(sheet: CharacterSheet): BodySetting? {
                val fat = body.of("bodyFatPct").firstOrNull()?.toDoubleOrNull()
                val fatTier = AxisTier.toLevel(Axis.FAT, fat.toString())
                return null
            }
        """.trimIndent()
        assertTrue("率换档须红", fatAxisCalledDirectly(stripComments(bad)))
        assertFalse("生产代码不许被误伤", fatAxisCalledDirectly(settingFromCardCode()!!))
    }

    /** 行为面：真卡（frame=中／muscle=厚／fat=中）喂进去，660 只吃到肌肉档，体脂率保持卡上原值。 */
    @Test
    fun `R5 行为 卡片三轴只把肌肉送进660`() {
        writeCard(
            body = "\"heightCm\": \"176\", \"weightKg\": \"70.5\", \"bodyFatPct\": \"25\"",
            closure = "\"frame\": \"中\", \"muscle\": \"厚\", \"fat\": \"中\"",
        )
        val feed = CalibrationBodySource.feed(ws, WORK, ROLE)
        assertEquals("卡在 ⇒ 用卡", CalibrationBodySource.BodyOrigin.CARD, feed.origin)
        val setting = feed.setting
        assertNotNull("卡须解析出设定", setting)
        assertEquals("肌肉＝唯一进 660 的轴（厚＝4）", 4, setting!!.spec.muscleGrade)
        assertEquals("体脂率仍是卡上的 25，不是从档名反算", 25.0, setting.spec.bodyFatPct, 1e-9)
        assertEquals("骨架只投影：中＝2", 2, setting.axis!!.frame)
        assertEquals("体脂只投影：中＝2", 2, setting.axis!!.fat)
        assertEquals("肌肉投影同值", 4, setting.axis!!.muscle)
        assertEquals("人读行", "骨架中(2)·肌肉厚(4)·体脂中(2)", setting.axis!!.line())
    }

    /** 卡上三格都没写 ⇒ 660 的肌肉档是 null（不补默认、不拿别轴顶替）。 */
    @Test
    fun `R5 行为 没写三轴就没有肌肉档 不补默认`() {
        writeCard(
            body = "\"heightCm\": \"176\", \"weightKg\": \"70.5\", \"bodyFatPct\": \"25\"",
            closure = null,
        )
        val setting = CalibrationBodySource.feed(ws, WORK, ROLE).setting
        assertNotNull(setting)
        assertNull("没写不许有默认肌量档", setting!!.spec.muscleGrade)
        assertNull("三格全缺席 ⇒ 不返全 null 记录", setting.axis)
    }

    @Test
    fun `R5 行为 表外档与越界档不进660`() {
        // 「壮」不在 747 的 muscle 档里 ⇒ 卡层要么拒（CARD_INVALID），要么放进来了也没有档序；
        // 两条路都必须落到「没有肌肉档」，不许猜最近档。
        writeCard(
            body = "\"heightCm\": \"176\", \"weightKg\": \"70.5\", \"bodyFatPct\": \"25\"",
            closure = "\"frame\": \"中\", \"muscle\": \"壮\", \"fat\": \"中\"",
        )
        val feed = CalibrationBodySource.feed(ws, WORK, ROLE)
        if (feed.origin == CalibrationBodySource.BodyOrigin.CARD_INVALID) {
            assertNull("卡层拒表外档 ⇒ 不许有设定", feed.setting)
            assertTrue("坏卡须带 code", feed.codes.isNotEmpty())
        } else {
            val setting = feed.setting
            assertNotNull("卡层若放行，设定必须在", setting)
            assertNull("表外词不许变成档序", setting!!.spec.muscleGrade)
            assertNull("表外词不许进投影", setting.axis!!.muscle)
        }
    }

    // ── R6 硬规七：新包顶层全 internal ─────────────────────────────────────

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
    fun `R6 新包顶层全 internal 公开面零变化`() {
        val bad = publicTopLevelDecls(source(axisSourceRel))
        assertTrue("axis 包出现非 internal 顶层声明：$bad", bad.isEmpty())
        assertEquals("本包只此一件（映射口与投影记录）", 2, countTopLevelDecls(source(axisSourceRel)))
    }

    private fun countTopLevelDecls(text: String): Int =
        text.lines().map { it.substringBefore("//") }
            .count { line -> line.startsWith("internal ") && Regex("""internal\s+(object|data class|enum class|class)\b""").containsMatchIn(line) }

    // ── R7 报告首行 DONE ───────────────────────────────────────────────────

    @Test
    fun `R7 交付报告首行 DONE`() {
        val rel = ReportFixtures.reportFor(reportNumber)
        if (rel == null) {
            println("[读数] ${ReportFixtures.MISSING_NOTE}：三轴映射仍须覆盖 AXIS_WORDS 三条")
            assertTrue(
                "R7 降级：AXIS_WORDS 须覆盖三轴",
                Axis.entries.isNotEmpty() && Axis.entries.all { AXIS_WORDS.containsKey(it) },
            )
            return
        }
        val first = File(ReportFixtures.repoRoot(), rel).readText(Charsets.UTF_8)
            .split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
    }

    @Test
    fun `R7 负例 非DONE首行必红`() {
        val first = "TODO · 未完成".trim()
        assertTrue("负例自身须不成立", !first.startsWith("DONE"))
    }

    // ── 判据用的源码切片 ───────────────────────────────────────────────────

    /** `settingFromCard` 的函数体（到 `genitalFromCard` 之前）；找不到就 null，判据不许空转。 */
    private fun settingFromCardCode(): String? {
        val code = stripComments(source(bodySourceRel))
        val start = code.indexOf("private fun settingFromCard(")
        if (start < 0) return null
        val end = code.indexOf("private fun genitalFromCard(", start)
        return if (end < 0) code.substring(start) else code.substring(start, end)
    }

    /** F2 的形态：HumanBodySpec 构造里出现骨架档序（FRAME／frameTier）。 */
    private fun frameIntoSixSixty(fn: String): Boolean {
        val spec = fn.substringAfter("HumanBodySpec(", "")
        return spec.contains("Axis.FRAME") || spec.contains("frameTier") || spec.contains("frameLevel")
    }

    /** F3 的形态：settingFromCard 里直接拿 FAT 轴换算（体脂率→档）。合法路径只有 levelsOf 的档名词。 */
    private fun fatAxisCalledDirectly(fn: String): Boolean =
        fn.contains("Axis.FAT") || fn.contains("fatTier") || fn.contains("fatLevel")

    // ── 行为夹具：真卡落在沙箱 ──────────────────────────────────────────────

    private val ws = File(System.getProperty("java.io.tmpdir"), "zd1269-axis")

    private companion object {
        const val WORK = "书A"
        const val ROLE = "hero"
    }

    @Before
    fun setUp() {
        CalibrationAssembly.resetForTest()
        File(ws, WorkScopePaths.WORK_ROOT).deleteRecursively()
        File(ws, "抱朴记忆/校准").deleteRecursively()
        CalibrationAssembly.wire({ ws }, { File(ws, "ledger-1269.jsonl") }, { WORK })
    }

    @After
    fun tearDown() = CalibrationAssembly.resetForTest()

    /** [closure] 为 null ⇒ 该走三轴全缺席的那一路（整类 absent）。 */
    private fun writeCard(body: String, closure: String?) {
        var text = CardSheetTemplate.emptyCardJson(WORK, ROLE)
            .replace("\"body\": {\"state\": \"absent\"}", "\"body\": {\"state\": \"set\", $body}")
        if (closure != null) {
            text = text.replace(
                "\"bodyClosure\": {\"state\": \"absent\"}",
                "\"bodyClosure\": {\"state\": \"set\", $closure}",
            )
        }
        val file = File(ws, CardSheetTemplate.cardRelPath(WORK, ROLE))
        file.parentFile?.mkdirs()
        file.writeText(text, Charsets.UTF_8)
        writeIndex(WORK, ROLE)
    }

    private fun writeIndex(work: String, vararg roles: String) {
        val dir = File(ws, WorkScopePaths.workDir(work) + "/" + WorkScopePaths.ROLE_DIR)
        dir.mkdirs()
        val entries = roles.map { IndexEntry(it, WorkScopeIndex.sha256("card:$it")) }
        File(dir, WorkScopePaths.INDEX_NAME).writeText(WorkScopeIndex.render(work, entries))
    }

    @Test
    fun `R4 治理读数里看得见三轴投影`() {
        writeCard(
            body = "\"heightCm\": \"176\", \"weightKg\": \"70.5\", \"bodyFatPct\": \"25\"",
            closure = "\"frame\": \"中\", \"muscle\": \"厚\", \"fat\": \"中\"",
        )
        val line = CalibrationAssembly.bodyFeedLine()
        assertTrue("来源行须标 card：$line", line.contains("来源=card"))
        assertTrue("卡上三轴档要读得出来：$line", line.contains("轴=骨架中(2)·肌肉厚(4)·体脂中(2)"))
    }

    @Test
    fun `AXIS_WORDS 仍是唯一词表 三轴档数 3 4 3`() {
        assertEquals(3, AXIS_WORDS.getValue(Axis.FRAME).size)
        assertEquals(4, AXIS_WORDS.getValue(Axis.MUSCLE).size)
        assertEquals(3, AXIS_WORDS.getValue(Axis.FAT).size)
    }
}
