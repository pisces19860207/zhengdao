// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百七十五批 · 子区层：下游引用账（判据①）与 id 冻结（「别改名」的机器门禁）。
// 只读源码，零写盘、零临时目录（水位口径）。
//
// 1270：证据行从「文件:行 + 那一行原文」改成「文件 + 锚文，全文唯一命中」——照 1263
// 同一套，复用 1128 的 ContentAnchor；证据里的行号只当历史标签，判据一个都不读。
package com.example.zhengdao.baopu.state.subzone

import com.example.zhengdao.ContentAnchor
import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.state.bodyparts.BodyPartGuard
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubzoneRefsTest {

    // 三条按语义点名的证据锚：原来写死 ImpactMatrix.kt:107 / :174、ImpactSheet.kt:45，
    // 上游加一行注释就假红；现在只认锚文，行号一个都不读。
    private val fullTableEvidenceAnchor =
        "require(SUBZONE_SITE.keys == SubzoneId.entries.toSet()) { \"775 真 id 必须恰好映射十五个\" }"
    private val separationEvidenceAnchor = "fun sensitivitySeparated(): Boolean = ForceKind.entries.all { force ->"
    private val sheetExitEvidenceAnchor = "subzone = input.subzone,"

    // ── 判据①：每个 id 都有下游引用 ──────────────────────────────────────

    @Test
    fun 判据一_十五个id个个都有下游引用() {
        val missing = SubzoneRefs.missingRefs()
        assertTrue("有 id 没有下游引用：${missing.map { it.why }}", missing.isEmpty())
        for (id in SubzoneId.entries) {
            assertTrue("${id.label}（${id.code}）引用为空", SubzoneRefs.of(id).isNotEmpty())
        }
    }

    @Test
    fun 判据一_空账即十五个全红并点名() {
        val findings = SubzoneRefs.missingRefs(refs = emptyMap())
        assertEquals("空账必须逐条点名", SubzoneId.entries.size, findings.size)
        assertTrue("一律红", findings.all { it.verdict == Verdict.DENY })
        assertTrue("理由须带 code（下游按 code 拼字符串）", findings.all { it.why.contains(it.id!!.code) })
    }

    @Test
    fun 判据一_少一条即点名那一个() {
        val cut = SubzoneId.entries.associateWith { id ->
            if (id == SubzoneId.SULCUS) emptyList<SubzoneRef>() else SubzoneRefs.of(id)
        }
        val findings = SubzoneRefs.missingRefs(refs = cut)
        assertEquals("只报缺的那一个", listOf(SubzoneId.SULCUS), findings.map { it.id })
        assertTrue(findings.single().why.contains(SubzoneId.SULCUS.label))
    }

    @Test
    fun 三个消费方都真被用到_不是挂名() {
        val coverage = SubzoneRefs.coverageOf()
        assertEquals("三个消费方都要进账", Consumer.entries.toSet(), coverage.keys)
        for ((consumer, count) in coverage) {
            assertTrue("${consumer.orderId} 一个 id 都没引用，等于挂名", count > 0)
        }
        val total = SubzoneId.entries.sumOf { SubzoneRefs.of(it).size }
        assertTrue("引用条数应多于子区数（多数 id 有两个以上的下游）", total > SubzoneId.entries.size)
    }

    @Test
    fun 引用说明写的是用途_不写很重要三个字() {
        for (id in SubzoneId.entries) {
            for (ref in SubzoneRefs.of(id)) {
                assertTrue("${id.code}／${ref.consumer.orderId}：说明太短，没写拿它干什么", ref.note.length >= 8)
                assertTrue("说明里夹了长度单位", BodyPartGuard.measureHit(ref.note) == null)
                assertTrue("说明里夹了判定词", BodyPartGuard.diagnosisHits(ref.note).isEmpty())
            }
        }
    }

    @Test
    fun 引用账一行一id_逐字可抄() {
        val lines = SubzoneRefs.line().lines()
        assertEquals(SubzoneId.entries.size, lines.size)
        assertTrue("格式须 code→单号", lines.first().matches(Regex("^[A-Za-z]+→(804|727|867)(/(804|727|867))*$")))
    }

    // ── 第八百八十八批：code 冻结与五列下游账 ────────────────────────────

    @Test
    fun code冻结_枚举集合必须与Codes逐字相同() {
        assertEquals("冻结表只能有十五个 code（775 十四 + 1429 阴囊）", 15, SubzoneRefs.Codes.size)
        assertEquals(
            "改任一 code 字面值都必须红；新增子区先看到红，再同单更新 Codes 与账本",
            SubzoneRefs.Codes,
            SubzoneId.entries.map { it.code }.toSet(),
        )
    }

    @Test
    fun 五列账_字段齐全且状态与形式只用规定值() {
        assertEquals(
            setOf("已引用", "计划中", "已废弃"),
            ReferenceStatus.entries.map { it.label }.toSet(),
        )
        assertEquals(
            setOf("直接(.code)", "间接(名字对应)", "全表(entries.map)"),
            ReferenceForm.entries.map { it.label }.toSet(),
        )
        for ((index, ref) in SubzoneRefs.downstreamRefs.withIndex()) {
            assertTrue("第 $index 行缺引用方", ref.consumer.isNotBlank())
            assertTrue("第 $index 行缺状态", ref.status.label.isNotBlank())
            assertTrue("第 $index 行缺引用形式", ref.form.label.isNotBlank())
            assertTrue("第 $index 行缺 code/范围", ref.codes.isNotEmpty() && ref.scope.isNotBlank())
            assertTrue("第 $index 行缺证据", ref.evidence.isNotBlank())
            assertTrue(
                "第 $index 行引用了冻结表外的 code：${ref.codes - SubzoneRefs.Codes}",
                ref.codes.all { it in SubzoneRefs.Codes },
            )
        }
    }

    @Test
    fun 五列账_727与869875886各恰好一行() {
        assertEquals(
            listOf("727", "869", "875", "886"),
            SubzoneRefs.downstreamRefs.map { it.consumer },
        )
        assertEquals(4, SubzoneRefs.downstreamRefs.map { it.consumer }.toSet().size)
    }

    @Test
    fun 已引用727_十五个code逐个对应枚举名且证据行可复现() {
        val ref = SubzoneRefs.downstreamRefs.single { it.consumer == "727" }
        assertEquals(ReferenceStatus.REFERENCED, ref.status)
        assertEquals(ReferenceForm.INDIRECT, ref.form)
        assertEquals(SubzoneRefs.Codes, ref.codes)
        val mappings = listOf(
            "apex" to "ImpactSite.GLANS",
            "glansbody" to "ImpactSite.GLANS",
            "corona" to "ImpactSite.CORONA",
            "sulcus" to "ImpactSite.CORONA",
            "frenulum" to "ImpactSite.FRENULUM",
            "shaftProximal" to "ImpactSite.SHAFT",
            "shaftMid" to "ImpactSite.SHAFT",
            "shaftDistal" to "ImpactSite.SHAFT",
            "radix" to "ImpactSite.ROOT",
            "meatusRim" to "ImpactSite.MEATUS",
            "meatusSlit" to "ImpactSite.MEATUS",
            "prepuceInner" to "ImpactSite.PREPUCE_INNER",
            "prepuceOuter" to "ImpactSite.PREPUCE_OUTER",
            "prepuceOrifice" to "ImpactSite.PREPUCE_INNER",
            "scrotum" to "ImpactSite.SCROTUM",
        )
        for ((code, site) in mappings) {
            assertTrue("$code 未逐 code 指向 $site", ref.evidence.contains("$code → $site"))
        }
        assertEvidenceLines(ref.evidence, 17)
        assertTrue("全表完整性证据锚须重贴", hasEvidenceAnchor(ref.evidence, fullTableEvidenceAnchor))
        assertTrue("真 id 分离证据锚须重贴", hasEvidenceAnchor(ref.evidence, separationEvidenceAnchor))
    }

    @Test
    fun 已引用886_全表且出口保留真地址() {
        val ref = SubzoneRefs.downstreamRefs.single { it.consumer == "886" }
        assertEquals(ReferenceStatus.REFERENCED, ref.status)
        assertEquals(ReferenceForm.FULL_TABLE, ref.form)
        assertEquals(SubzoneRefs.Codes, ref.codes)
        assertEquals("全表（${SubzoneRefs.Codes.size}）", ref.scope)
        assertEvidenceLines(ref.evidence, 2)
        assertTrue("886 完整映射证据锚须在场", hasEvidenceAnchor(ref.evidence, fullTableEvidenceAnchor))
        assertTrue("886 出口真地址证据锚须在场", hasEvidenceAnchor(ref.evidence, sheetExitEvidenceAnchor))
    }

    @Test
    fun 计划中869_必须全表且写清接入时点() {
        val ref = SubzoneRefs.downstreamRefs.single { it.consumer == "869" }
        assertEquals("869 尚未接入，不许冒充已引用", ReferenceStatus.PLANNED, ref.status)
        assertEquals("869 接入时读全表", ReferenceForm.FULL_TABLE, ref.form)
        assertEquals("869 的全表范围必须跟随 Codes", SubzoneRefs.Codes, ref.codes)
        assertEquals("全表（${SubzoneRefs.Codes.size}）", ref.scope)
        assertTrue("869 必须写接入时点", ref.evidence.contains("接入时点=869 合入后：四组接入"))
    }

    @Test
    fun 已引用875_全表且证据锚指向总装真读() {
        val ref = SubzoneRefs.downstreamRefs.single { it.consumer == "875" }
        assertEquals(ReferenceStatus.REFERENCED, ref.status)
        assertEquals(ReferenceForm.FULL_TABLE, ref.form)
        assertEquals(SubzoneRefs.Codes, ref.codes)
        assertEquals("全表（${SubzoneRefs.Codes.size}）", ref.scope)
        assertEvidenceLines(ref.evidence, 2)
        assertTrue(
            "875 全表读取锚须在场",
            hasEvidenceAnchor(ref.evidence, "fun subzoneCodes(): Set<String> = SubzoneId.entries.map { it.code }.toSet()"),
        )
        assertTrue(
            "875 总装校验锚须在场",
            hasEvidenceAnchor(ref.evidence, "if (scene.subzoneCode != null && scene.subzoneCode !in subzoneCodes()) {"),
        )
    }

    /**
     * 1270：证据行只认「文件路径＋反引号里的锚文」；`:数字` 那段是账本的历史标签，
     * 既不解析也不核对——上游顶部插注释、行号整段漂，本判据照绿。
     */
    private fun evidenceAnchors(evidence: String): List<Pair<String, String>> {
        val shape = Regex("""(app/src/main/java/[^\s`:]+\.kt):[^\s`]+ `([^`]+)`$""")
        return evidence.lines().mapNotNull { raw ->
            shape.find(raw.trim())?.let { m -> m.groupValues[1] to m.groupValues[2] }
        }
    }

    private fun hasEvidenceAnchor(evidence: String, anchor: String): Boolean =
        evidenceAnchors(evidence).any { it.second == anchor }

    private fun assertEvidenceLines(evidence: String, minimum: Int) {
        val pairs = evidenceAnchors(evidence)
        assertTrue("证据锚至少 $minimum 行（实际 ${pairs.size}）", pairs.size >= minimum)
        pairs.forEach { (path, anchor) ->
            assertTrue("锚文至少 20 字才算独特：$path｜$anchor", anchor.length >= 20)
            assertTrue("锚文必须含标识符：$anchor", anchor.any { it.isLetter() })
            val source = SrcRoots.find(path).readText()
            val hitLine = source.lines().firstOrNull { anchor in it }?.trim().orEmpty()
            assertTrue("锚文不许落在注释行：$anchor", !hitLine.startsWith("//") && !hitLine.startsWith("*"))
            val bad = ContentAnchor.violationsOf(path, anchor)
            assertTrue("$path 锚文须全文唯一命中：$anchor｜${bad.joinToString("；")}", bad.isEmpty())
        }
    }

    /** 自检（负例一）：锚文改一个字就红——防止「命中」只是碰巧。 */
    @Test
    fun `R3负例_锚文改一个字就得红`() {
        val (path, anchor) = evidenceAnchors(SubzoneRefs.downstreamRefs.first().evidence).first()
        val text = SrcRoots.find(path).readText()
        assertTrue("原锚文必须唯一命中，负例才有意义", ContentAnchor.violations(text, anchor).isEmpty())
        val bad = ContentAnchor.violations(text, anchor.dropLast(1) + "！")
        assertTrue("改一个字必须判红，实际：$bad", bad.any { "没找到" in it })
    }

    /** 自检（负例二）：同一句锚文出现两次 ⇒ 也不算过（要的是唯一，不是「至少一次」）。 */
    @Test
    fun `R3负例_锚文出现两次就得红`() {
        val (path, anchor) = evidenceAnchors(SubzoneRefs.downstreamRefs.first().evidence).first()
        val text = SrcRoots.find(path).readText()
        assertTrue("原锚文必须唯一命中，负例才有意义", ContentAnchor.violations(text, anchor).isEmpty())
        val once = text.lines().first { anchor in it }
        val bad = ContentAnchor.violations(text + "\n" + once + "\n", anchor)
        assertTrue("出现两次必须判红（须报 2 次），实际：$bad", bad.any { "出现 2 次" in it })
    }

    @Test
    fun 账本自洽_计划缺时点或已引用缺行号都必须拒绝() {
        val cases: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("缺接入时点", "接入时点") {
                DownstreamReference(
                    "869", ReferenceStatus.PLANNED, ReferenceForm.FULL_TABLE, SubzoneRefs.Codes, "尚未接入",
                )
            },
            Triple("空接入时点", "接入时点") {
                DownstreamReference(
                    "869", ReferenceStatus.PLANNED, ReferenceForm.FULL_TABLE, SubzoneRefs.Codes, "接入时点= ",
                )
            },
            Triple("已引用缺行号", "文件:行") {
                DownstreamReference("727", ReferenceStatus.REFERENCED, ReferenceForm.INDIRECT, setOf("apex"), "只有单号")
            },
            Triple("已引用零行号", "文件:行") {
                DownstreamReference("727", ReferenceStatus.REFERENCED, ReferenceForm.INDIRECT, setOf("apex"), "fake.kt:0")
            },
            Triple("缺废弃原因", "废弃原因") {
                DownstreamReference("old", ReferenceStatus.DEPRECATED, ReferenceForm.DIRECT, setOf("apex"), "不用了")
            },
            Triple("空废弃原因", "废弃原因") {
                DownstreamReference("old", ReferenceStatus.DEPRECATED, ReferenceForm.DIRECT, setOf("apex"), "废弃原因= ")
            },
        )
        val accepted = mutableListOf<String>()
        for ((name, message, build) in cases) {
            try {
                build()
                accepted += name
            } catch (error: IllegalArgumentException) {
                assertTrue(
                    "$name 拒绝理由须点明 $message：${error.message}",
                    error.message.orEmpty().contains(message),
                )
            }
        }
        assertTrue("假账构造必须被拒绝：${accepted.joinToString("、")}", accepted.isEmpty())
    }

    @Test
    fun id冻结_code与label一一对应_不许重名() {
        assertEquals(SubzoneId.entries.size, SubzoneId.entries.map { it.code }.toSet().size)
        assertEquals("label 也不许重名（入文用词撞车＝两处指同一块）", SubzoneId.entries.size, SubzoneId.entries.map { it.label }.toSet().size)
    }
}
