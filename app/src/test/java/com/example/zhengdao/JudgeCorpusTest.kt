// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百三十八批 · 判据语料的门禁：只读语料，不新增判据。
// 四件事：① pair 结构（成对、编号唯一、与 index 计数一致）；② 每条引用真的指到判据行；
// ③ 覆盖面（至少五张单）；④ 逐条拿生产判据跑一遍，比对 expect（该判什么）。
//
// 934 的判定入口在 DeFilterGateTest 内是私有的，这里用 manifest 的 934 行＋同式模板匹配复算；
// 927 的机读表在 docs，按 HIT／ABS＋CONTEXT／REDLINE／RECORD／SUCCESS 逐表复算。
// 两处都不抄短语：表里没有的，这里也不会出现。
package com.example.zhengdao

import com.example.zhengdao.baopu.state.bodyparts.Claim
import com.example.zhengdao.baopu.state.bodyparts.Judged
import com.example.zhengdao.baopu.state.bodyparts.PubertyJudge
import com.example.zhengdao.baopu.state.bodyparts.ShapeAspect
import com.example.zhengdao.baopu.state.bodyparts.ShapeJudge
import com.example.zhengdao.baopu.state.bodyparts.SizeGuard
import com.example.zhengdao.baopu.state.bodyparts.Source
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import com.example.zhengdao.baopu.state.bodyparts.Voice
import com.example.zhengdao.baopu.state.persona.PersonaChecks
import com.example.zhengdao.baopu.state.persona.PersonaLanguage
import com.example.zhengdao.baopu.state.persona.PersonaLayer
import com.example.zhengdao.baopu.state.persona.Severity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.regex.Pattern

class JudgeCorpusTest {

    private data class Exp(val code: String, val verdict: String)

    /** 一条语料对：单号、所属文件、pair 本体。 */
    private data class PairCase(val issue: String, val doc: JSONObject, val pair: JSONObject)

    @Test
    fun `结构_成对且编号唯一与索引计数一致`() {
        val cases = allPairs()
        val ids = cases.map { it.pair.getString("pairId") }
        assertEquals("pairId 必须全局唯一：${ids.groupBy { it }.filter { it.value.size > 1 }}", ids.size, ids.toSet().size)
        cases.forEach { c ->
            val id = c.pair.getString("pairId")
            val v = c.pair.getJSONObject("violation")
            val g = c.pair.getJSONObject("compliant")
            assertTrue("$id 违规句缺正文", v.getString("text").isNotBlank())
            assertTrue("$id 合规句缺正文", g.getString("text").isNotBlank())
            expectOf(v).forEach { assertTrue("$id 未知判定 ${it.verdict}", it.verdict in VERDICTS) }
            expectOf(g).forEach { assertTrue("$id 未知判定 ${it.verdict}", it.verdict in VERDICTS) }
        }
        val index = indexDoc()
        val listed = index.getJSONArray("issues")
        val sum = (0 until listed.length()).sumOf { listed.getJSONObject(it).getInt("pairs") }
        assertEquals("index 的对数之和必须等于语料实际对数", cases.size, sum)
        assertEquals("index coverage.pairs 与 listed 之和一致", sum, index.getJSONObject("coverage").getInt("pairs"))
        assertEquals("entries 必须是对数的两倍", cases.size * 2, index.getJSONObject("coverage").getInt("entries"))
        println("JUDGECORPUS-READING pairs=${cases.size} issues=${listed.length()}")
    }

    @Test
    fun `引用_每条都指到真实存在的判据行`() {
        var checked = 0
        issueDocs().forEach { (issue, doc) ->
            listOf("judge", "judgeStructured").forEach { key ->
                doc.optJSONObject(key)?.let {
                    checkRef("$issue/$key", it)
                    checked++
                }
            }
            doc.getJSONArray("pairs").let { pairs ->
                (0 until pairs.length()).forEach { i ->
                    val p = pairs.getJSONObject(i)
                    val id = p.getString("pairId")
                    listOf("judgeRef", "ref").forEach { key ->
                        p.optJSONObject(key)?.let {
                            checkRef("$id/$key", it)
                            checked++
                        }
                    }
                }
            }
        }
        println("JUDGECORPUS-READING refsChecked=$checked")
        assertTrue("引用检查数必须覆盖每一对（防空跑）", checked >= allPairs().size)
    }

    @Test
    fun `覆盖_至少五张判据单且每单不少于三对`() {
        val grouped = allPairs().groupBy { it.issue }
        assertTrue("覆盖单数不足：${grouped.keys}", grouped.size >= 5)
        grouped.forEach { (issue, cases) ->
            assertTrue("$issue 只有 ${cases.size} 对，至少要 3 对", cases.size >= 3)
        }
        indexDoc().getJSONArray("issues").let { listed ->
            (0 until listed.length()).forEach { i ->
                val item = listed.getJSONObject(i)
                val issue = item.getString("issue")
                val actual = grouped[issue]?.size ?: 0
                assertEquals("$issue 的 index 计数与语料实际对数不符", actual, item.getInt("pairs"))
            }
        }
        println("JUDGECORPUS-READING issues=${grouped.keys.sorted()} pairs=${grouped.mapValues { it.value.size }}")
    }

    @Test
    fun `判定_逐条与生产判据一致`() {
        BlacklistManifestFeed.installShapeMyth()
        var red = 0
        var warn = 0
        var pass = 0
        allPairs().forEach { c ->
            assertSide(c, "violation")
            assertSide(c, "compliant")
            listOf("violation", "compliant").forEach { name ->
                val expect = expectOf(c.pair.getJSONObject(name))
                red += expect.count { it.verdict == "RED" }
                warn += expect.count { it.verdict == "WARN" }
                pass += expect.count { it.verdict == "PASS" }
            }
        }
        println("JUDGECORPUS-READING judged red=$red warn=$warn passExpect=$pass")
        assertTrue("必须有红条（防空语料）", red > 0)
        assertTrue("必须有着核条（声音分叉与剧情验证都在这一侧）", warn > 0)
    }

    // ── 判定：按单号调用生产判据 ─────────────────────────────────────

    private fun assertSide(c: PairCase, sideName: String) {
        val side = c.pair.getJSONObject(sideName)
        val structured = if (sideName == "violation") c.pair.optJSONObject("violationClaim") else null
        val got = judge(c.issue, c.pair, side, sideName, structured).sortedBy { it.code + it.verdict }
        val want = expectOf(side).sortedBy { it.code + it.verdict }
        assertEquals("${c.issue}/${c.pair.getString("pairId")}/$sideName 实得=$got 期望=$want", want, got)
    }

    private fun judge(
        issue: String,
        pair: JSONObject,
        side: JSONObject,
        sideName: String,
        structured: JSONObject?,
    ): List<Exp> =
        when (issue) {
            "927" -> antiCorruption(side.getString("text"))
            "920" -> size(side.getString("text"))
            "930" -> persona(pair, side, sideName)
            "934" -> deFilter(side.getString("text"), voiceOf(pair.getString("voice")))
            "935" -> shape(pair, side, structured)
            "939" -> PubertyJudge.textFindings(side.getString("text")).map { Exp(it.code, verdictOf(it.verdict)) }
            else -> error("未知单号 $issue：语料里的单号必须有人认领")
        }

    private fun size(text: String): List<Exp> {
        val out = ArrayList<Exp>(3)
        if (SizeGuard.derivedBasisHit(text) != null) out += Exp("DERIVED_BASIS_REJECT", "RED")
        if (SizeGuard.causationHit(text) != null) out += Exp("CAUSATION_REJECT", "RED")
        if (SizeGuard.mergedColorHit(text) != null) out += Exp("MERGED_COLOR_REJECT", "RED")
        return out
    }

    private fun persona(pair: JSONObject, side: JSONObject, sideName: String): List<Exp> {
        val layerKey = if (sideName == "violation") "layer" else "compliantLayer"
        val layer = pair.optString(layerKey, "")
        val text = side.getString("text")
        if (layer.isNotEmpty()) {
            val item = PersonaChecks.attribute(text, PersonaLayer.valueOf(layer))
            return item?.let { listOf(Exp(it.code, severityOf(it.severity))) } ?: emptyList()
        }
        return (PersonaLanguage.clinical(text) + PersonaLanguage.stigma(text) + PersonaLanguage.determinism(text))
            .map { Exp(it.code, severityOf(it.severity)) }
            .distinct()
    }

    private fun shape(pair: JSONObject, side: JSONObject, structured: JSONObject?): List<Exp> {
        val voice = voiceOf(pair.getString("voice"))
        val text = side.getString("text")
        val plot = side.optBoolean("plotValidates", false)
        val findings = if (structured == null) {
            ShapeJudge.judgeText(text, voice, plot)
        } else {
            ShapeJudge.judge(claimOf(text, voice, structured, plot))
        }
        return findings.map { Exp(it.code, verdictOf(it.verdict)) }
    }

    private fun claimOf(text: String, voice: Voice, row: JSONObject, plot: Boolean): Claim = Claim(
        text = text,
        voice = voice,
        shape = names(row.optJSONArray("shape")).map { ShapeAspect.valueOf(it) }.toSet(),
        judged = row.optString("judged", "").takeIf { it.isNotEmpty() }?.let { Judged.valueOf(it) },
        sources = names(row.optJSONArray("sources")).map { Source.valueOf(it) }.toSet(),
        plotValidates = plot,
    )

    private fun deFilter(text: String, voice: Voice): List<Exp> {
        val out = LinkedHashMap<String, String>()
        deFilterRows.forEach { row ->
            if (templateMatches(row.template, text)) {
                out.putIfAbsent(row.id, if (voice == Voice.NARRATOR) "RED" else "WARN")
            }
        }
        val phrase = VERDICT_PHRASES.firstOrNull { it in text }
        if (phrase != null) {
            val attributed = voice == Voice.CHARACTER || ATTRIBUTED_WORDS.any { it in text }
            out.putIfAbsent(
                if (attributed) "VOICE_BIAS" else "MORAL_VERDICT",
                if (attributed) "WARN" else "RED",
            )
        }
        return out.map { Exp(it.key, it.value) }
    }

    // ── 927：机读表逐表复算（与 AntiCorruptionGateTest.judgeWith 同式）──

    private fun antiCorruption(text: String): List<Exp> {
        val out = LinkedHashMap<String, String>()
        acRows("HIT").forEach { c -> if (c[2] in text) out.putIfAbsent(c[1], "RED") }
        val context = acRows("CONTEXT").first().drop(1)
        if (acRows("ABS").any { it[1] in text } && context.any { it in text }) {
            out.putIfAbsent("ABSOLUTE_CLAIM", "RED")
        }
        listOf("REDLINE" to "ORIENTATION_SWITCH", "RECORD" to "RECORD_DESCRIPTION", "SUCCESS" to "SUCCESS_NARRATIVE")
            .forEach { (prefix, code) -> if (acRows(prefix).any { it[1] in text }) out.putIfAbsent(code, "RED") }
        return out.map { Exp(it.key, it.value) }
    }

    private fun acRows(prefix: String): List<List<String>> = antiCorruptionRows
        .filter { it.startsWith("$prefix|") }
        .map { line -> line.split('|').map(String::trim) }

    // ── 读盘与结构工具 ───────────────────────────────────────────────

    private fun allPairs(): List<PairCase> = issueDocs().flatMap { (issue, doc) ->
        val pairs = doc.getJSONArray("pairs")
        (0 until pairs.length()).map { PairCase(issue, doc, pairs.getJSONObject(it)) }
    }

    private fun issueDocs(): List<Pair<String, JSONObject>> {
        val index = indexDoc()
        val listed = index.getJSONArray("issues")
        return (0 until listed.length()).map { i ->
            val item = listed.getJSONObject(i)
            val issue = item.getString("issue")
            val doc = JSONObject(corpusDir().resolve(item.getString("file")).readText())
            assertEquals("$issue 文件里的单号与索引不符", issue, doc.getString("issue"))
            issue to doc
        }
    }

    private fun indexDoc(): JSONObject = JSONObject(corpusDir().resolve("index.json").readText())

    private fun corpusDir(): File = CORPUS_CANDIDATES.firstOrNull { it.isDirectory }
        ?: error("judgecorpus 目录没找到：${CORPUS_CANDIDATES.joinToString { it.absolutePath }}")

    private fun repoFile(rel: String): File = listOf(File(rel), File("../$rel")).firstOrNull { it.isFile }
        ?: error("判据文件没找到：$rel")

    private fun checkRef(label: String, ref: JSONObject) {
        val rel = ref.getString("file")
        val line = ref.getInt("line")
        val token = ref.getString("token")
        val lines = repoFile(rel).readLines()
        assertTrue("$label 行号越界：$rel:$line（共 ${lines.size} 行）", line in 1..lines.size)
        assertTrue("$label 指的行不含「$token」：$rel:$line", lines[line - 1].contains(token))
    }

    private fun expectOf(side: JSONObject): List<Exp> {
        val arr = side.optJSONArray("expect") ?: JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Exp(o.getString("code"), o.getString("verdict"))
        }
    }

    private fun names(arr: JSONArray?): List<String> =
        if (arr == null) emptyList() else (0 until arr.length()).map { arr.getString(it) }

    private fun voiceOf(name: String): Voice = when (name) {
        "narrator" -> Voice.NARRATOR
        "character" -> Voice.CHARACTER
        else -> error("未知声音 $name")
    }

    private fun verdictOf(v: Verdict): String = when (v) {
        Verdict.DENY -> "RED"
        Verdict.NEED_CHECK -> "WARN"
        Verdict.PASS -> "PASS"
    }

    private fun severityOf(s: Severity): String = when (s) {
        Severity.ERROR -> "RED"
        Severity.WARNING -> "WARN"
    }

    /** 与 DeFilterGateTest.matches 同式：`…` 任意填充，其余字面量。 */
    private fun templateMatches(template: String, text: String): Boolean {
        val pattern = template.split('…').joinToString(".*") { Pattern.quote(it) }
        return Regex(pattern).containsMatchIn(text)
    }

    private val deFilterRows by lazy { BlacklistManifestFeed.deFilterRows() }

    private val antiCorruptionRows: List<String> by lazy {
        repoFile("docs/反恶堕与反神化.md").readLines().map { it.trim() }
    }

    companion object {
        private val VERDICTS = setOf("RED", "WARN", "PASS")

        private val CORPUS_CANDIDATES = listOf(
            File("src/test/resources/judgecorpus"),
            File("app/src/test/resources/judgecorpus"),
        )

        /** 判词层（与 DeFilterGateTest.verdictFinding 同一组词）。 */
        private val VERDICT_PHRASES = listOf(
            "烂人", "不是好人", "不像好人", "像坏人", "骨子里坏", "不是东西", "低贱", "变态",
        )

        private val ATTRIBUTED_WORDS = listOf("觉得", "以为", "我看", "看来", "承认")
    }
}
