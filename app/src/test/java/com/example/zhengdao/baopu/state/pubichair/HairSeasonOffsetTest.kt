// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百零五批 · 季节时段逐格一致性：角色交上来的三十二格必须原样出行。
// 1105 病根：SeasonTimeClaim.line() 读目录基准（HairCatalog.offsetOf），不是自己的 offsets
// ⇒ 提交的三十二格全被扔掉，输出永远等于底稿。本文件把「读的是自己那份」逐格钉住：
// · R1 出声的档＝本份断言收到的档——整表反转一遍，读目录当场现形；源码闸咬「类里不许再出现目录读口」；
// · R2 改一格只动这一格——三十二格逐个验，不是抽查；
// · R3 改多格逐格对应——八格跨四季、跨昼夜、跨四项；
// · R4 三十二格校验仍在——缺一格起不来；
// · R5 改过档之后出口仍不写度数（HairGuard 一个字没动，这里也钉住它还在）。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.season.Season
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HairSeasonOffsetTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/pubichair/"
    private val keys: List<OffsetKey> = HairCatalog.ALL_KEYS

    /** 一格在出行文本里的写法：季＋昼＋项。**测试侧自己拼**，不借 line() 的拼法。 */
    private fun cellLabel(key: OffsetKey): String =
        key.season.label + key.day.label + key.item.label

    /** 期望的一行：序按目录（季→昼→项），档取给定那份表。 */
    private fun expectedLine(offsets: Map<OffsetKey, Offset>): String =
        keys.joinToString("｜") { cellLabel(it) + "=" + offsets.getValue(it).label }

    /** 把出行文本拆回「格标签 → 档名」，并自检拆得干净：三十二格齐、格式对、标签不重名。 */
    private fun parse(line: String): Map<String, String> {
        val cells = line.split("｜")
        assertEquals("出行必须是三十二格：$cells", keys.size, cells.size)
        val labels = cells.map { cell ->
            val cut = cell.lastIndexOf('=')
            assertTrue("每格必须写成 格=档：$cell", cut > 0)
            cell.substring(0, cut).also {
                assertTrue("档名不许为空：$cell", cell.substring(cut + 1).isNotEmpty())
            }
        }
        assertEquals("格标签不许重名（重名＝拆分口径坏了，判据会跟着失真）", keys.size, labels.toSet().size)
        return cells.associate { cell ->
            val cut = cell.lastIndexOf('=')
            cell.substring(0, cut) to cell.substring(cut + 1)
        }
    }

    private fun claimOf(overrides: Map<OffsetKey, Offset>): SeasonTimeClaim =
        SeasonTimeClaim(HairCatalog.BASE_OFFSETS + overrides)

    /** 与给定档不同的另一档：只用来造「真改过」的格，不去猜档序。 */
    private fun otherThan(base: Offset): Offset = Offset.entries.first { it != base }

    private fun inverted(): Map<OffsetKey, Offset> =
        keys.associateWith { otherThan(HairCatalog.offsetOf(it)) }

    // ── R1：读的是自己那份 ────────────────────────────────────────────

    @Test
    fun R1_整表反转_出声的档是本份断言的档() {
        val want = inverted()
        val line = claimOf(want).line()
        assertEquals("三十二格必须逐格取本份断言收到的档：$line", expectedLine(want), line)
        assertNotEquals(
            "整表都改了还等于目录基准 ⇒ line() 读的是目录，不是提交的格",
            expectedLine(HairCatalog.BASE_OFFSETS),
            line,
        )
    }

    @Test
    fun R1_出口行原样带出提交的档() {
        val want = inverted()
        val sheet = HairSheet.seasonLine(HairFixtures.claim(seasonTime = Decl.of(claimOf(want))))
        assertTrue("时令行要有身份标记：$sheet", sheet.startsWith(HairSheet.SEASON_HEAD))
        assertTrue("出口必须原样带出提交的格：$sheet", sheet.contains(expectedLine(want)))
    }

    @Test
    fun R1源码_SeasonTimeClaim只读自身offsets() {
        val text = stripComments(SrcRoots.find(dir + "HairClaim.kt").readText())
        val block = seasonBlock(text)
        assertTrue("必须真扫到 line()：$block", block.contains("fun line()"))
        assertTrue("line() 必须读本份断言的 offsets（源码闸咬的是这个）：$block", readsOwnOffsets(block))

        // 负例自检：把 1105 的病根塞回去，同一判据必须咬住。
        val poisoned = block.replace("offsets.getValue(key).label", "HairCatalog.offsetOf(key).label")
            .replace("offsets[key]!!.label", "HairCatalog.offsetOf(key).label")
        assertNotEquals("负例自检得真改到文本，否则这条自检是恒真", block, poisoned)
        assertFalse("负例自检：塞回目录读口必须判红", readsOwnOffsets(poisoned))
        assertTrue("负例自检得真塞进目录读口，否则上一条是恒真", poisoned.contains("HairCatalog.offsetOf"))
    }

    /** line() 的读源判据：读自身 offsets，且整段里不许出现目录读口。 */
    private fun readsOwnOffsets(block: String): Boolean =
        (block.contains("offsets.getValue(key)") || block.contains("offsets[key]")) &&
            !block.contains("HairCatalog.offsetOf")

    // ── R2：改一格只动这一格 ──────────────────────────────────────────

    @Test
    fun R2_改一格只动这一格_三十二格逐个验() {
        val base = parse(claimOf(emptyMap()).line())
        assertEquals("未改一格时出行必须等于目录底稿（目录值不许被动过）", expectedLine(HairCatalog.BASE_OFFSETS), claimOf(emptyMap()).line())

        keys.forEach { key ->
            val bumped = otherThan(HairCatalog.offsetOf(key))
            val cells = parse(claimOf(mapOf(key to bumped)).line())
            val moved = cells.filter { (label, word) -> base[label] != word }.keys
            assertEquals(
                "改一格 ${cellLabel(key)} 只该动这一格，实测动了 $moved",
                setOf(cellLabel(key)),
                moved,
            )
            assertEquals("改过的这一格要写新档：${cellLabel(key)}", bumped.label, cells[cellLabel(key)])
            // 其余三十一格逐格核「仍是原值」，不只核「没变」
            keys.filter { it != key }.forEach { other ->
                assertEquals(
                    "没改的格必须与原值逐字相同：${cellLabel(other)}",
                    HairCatalog.offsetOf(other).label,
                    cells[cellLabel(other)],
                )
            }
        }
    }

    // ── R3：改多格逐格对应 ────────────────────────────────────────────

    @Test
    fun R3_改多格逐格对应_八格跨季跨昼夜跨项() {
        val picks = listOf(
            OffsetKey(PhysioItem.HAIR, Season.SPRING, DayPart.DAY),
            OffsetKey(PhysioItem.SWEAT, Season.SPRING, DayPart.NIGHT),
            OffsetKey(PhysioItem.TEMP, Season.SUMMER, DayPart.DAY),
            OffsetKey(PhysioItem.LIBIDO, Season.SUMMER, DayPart.NIGHT),
            OffsetKey(PhysioItem.HAIR, Season.AUTUMN, DayPart.NIGHT),
            OffsetKey(PhysioItem.SWEAT, Season.AUTUMN, DayPart.DAY),
            OffsetKey(PhysioItem.TEMP, Season.WINTER, DayPart.NIGHT),
            OffsetKey(PhysioItem.LIBIDO, Season.WINTER, DayPart.DAY),
        )
        assertEquals("八格必须真跨四季", 4, picks.map { it.season }.toSet().size)
        assertEquals("八格必须真跨昼夜", 2, picks.map { it.day }.toSet().size)
        assertEquals("八格必须真跨四项", 4, picks.map { it.item }.toSet().size)

        val overrides = picks.associateWith { otherThan(HairCatalog.offsetOf(it)) }
        val base = parse(claimOf(emptyMap()).line())
        val cells = parse(claimOf(overrides).line())

        overrides.forEach { (key, want) ->
            assertEquals("改过的格要逐格对应：${cellLabel(key)}", want.label, cells[cellLabel(key)])
            assertNotEquals("改过的格不许还是基准：${cellLabel(key)}", base[cellLabel(key)], cells[cellLabel(key)])
        }
        val moved = cells.keys.filter { cells[it] != base[it] }.toSet()
        assertEquals("只该动这八格", picks.map { cellLabel(it) }.toSet(), moved)
        keys.filter { it !in overrides }.forEach { other ->
            assertEquals("没改的二十四格仍是基准：${cellLabel(other)}", base[cellLabel(other)], cells[cellLabel(other)])
        }
    }

    // ── R4：三十二格校验仍在 ──────────────────────────────────────────

    @Test
    fun R4_缺一格起不来_三十二格齐才能构造() {
        val missing = HairCatalog.BASE_OFFSETS - keys.first()
        val err = runCatching { SeasonTimeClaim(missing) }.exceptionOrNull()
        assertTrue("缺一格必须起不来，实测：$err", err is IllegalArgumentException)
        assertTrue("理由要点明「三十二格齐」：${err?.message}", err?.message?.contains("三十二格") == true)

        val empty = runCatching { SeasonTimeClaim(emptyMap()) }.exceptionOrNull()
        assertTrue("空格表同样起不来，实测：$empty", empty is IllegalArgumentException)

        val full = runCatching { SeasonTimeClaim(HairCatalog.BASE_OFFSETS) }
        assertTrue("三十二格齐必须能构造：${full.exceptionOrNull()}", full.isSuccess)
    }

    // ── R5：改过档之后仍不写度数 ──────────────────────────────────────

    @Test
    fun R5_改过档出口仍只有上下档_不写度数() {
        val sheet = HairSheet.seasonLine(HairFixtures.claim(seasonTime = Decl.of(claimOf(inverted()))))
        assertEquals("出口不许出现阿拉伯数字：$sheet", -1, HairGuard.digitAt(sheet))
        assertNull("出口不许有度数：$sheet", HairGuard.degreeHit(sheet))

        val body = sheet.removePrefix(HairSheet.SEASON_HEAD + " ").removeSuffix(HairSheet.TAIL)
        val allowed = Offset.entries.map { it.label }.toSet()
        parse(body).values.forEach { word ->
            assertTrue("档名只许三档汉字之一，实测「$word」：$sheet", word in allowed)
        }

        val guard = SrcRoots.find(dir + "HairGuard.kt").readText()
        assertTrue("HairGuard 的数字闸必须还在", guard.contains("fun rejectDigits"))
        assertTrue("HairGuard 的度数闸必须还在", guard.contains("fun degreeHit"))
    }

    // ── 源码闸的零件（带负例自检的同一判据） ──────────────────────────

    /** 从 `data class SeasonTimeClaim` 起按花括号配平切出整块，只在这块里查读源。 */
    private fun seasonBlock(text: String): String {
        val start = text.indexOf("data class SeasonTimeClaim")
        assertTrue("找不到 SeasonTimeClaim：源码闸自己瞎了", start >= 0)
        var depth = 0
        var opened = false
        var i = start
        while (i < text.length) {
            when (text[i]) {
                '{' -> {
                    depth++
                    opened = true
                }
                '}' -> {
                    depth--
                    if (opened && depth == 0) return text.substring(start, i + 1)
                }
            }
            i++
        }
        error("SeasonTimeClaim 的块没闭合")
    }

    /** 注释整段换空格（保留换行）；字符串原样。够本文件用，不做嵌套块注释。 */
    private fun stripComments(src: String): String =
        src.replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
            .replace(Regex("//[^\n]*"), " ")
}
