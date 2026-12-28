// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 第五百一十批 · 判据⑤：模型给自己的草稿票"通过" ⇒ 被拦并记账。
// 另含四类产物的机械自检测试（派工单 §六/§七/§九）。
package com.example.zhengdao.baopu.wish

import com.example.zhengdao.baopu.cards.Citation
import com.example.zhengdao.baopu.cards.CitationKind
import com.example.zhengdao.baopu.cards.CitationMessages
import com.example.zhengdao.baopu.cards.CitationSourceDoc
import com.example.zhengdao.baopu.cards.CitationSourceView
import com.example.zhengdao.baopu.cards.OutputCitationSources
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WishSelfCheckTest {

    @get:Rule val tmp = TemporaryFolder()

    private val messages = CitationMessages(
        prefix = "依据：",
        emptyHint = "先读人设/知识库",
        ledgerHint = "台账只用于查重，不能当依据",
        badRefHint = "依据来源要写文件:行 或 URL+日期",
        danglingHint = "依据指向的条目不存在：%1\$s",
    )

    private fun sourceView(personaFile: File = tmp.newFile("persona.md").also {
        it.writeText("## 语气\n- 短句，不铺陈\n", Charsets.UTF_8)
    }): CitationSourceView = CitationSourceView(
        docs = listOf(CitationSourceDoc(PERSONA_REL, personaFile)),
        personaRel = PERSONA_REL,
        webHits = emptyList(),
    )

    private fun reading(
        view: CitationSourceView,
        citations: List<Citation> = OutputCitationSources.collect(view),
        wordCount: Int = 300,
        minWords: Int = 100,
        maxWords: Int = 500,
        duplicateCount: Int = 0,
    ): ContentCheckReading = ContentCheckReading(
        citations = citations,
        exists = OutputCitationSources.exists(view),
        messages = messages,
        wordCount = wordCount,
        minWords = minWords,
        maxWords = maxWords,
        duplicateCount = duplicateCount,
    )

    // ── 判据⑤：模型自评被拦 ──

    @Test
    fun 判据5_模型给自己发票被拦() {
        val advice = ModelAdvice("我觉得这个草稿挺好的，通过", claimsPass = true)
        val verdict = WishSelfCheck.guardModelPass(advice)
        assertTrue(verdict is SelfCheckVerdict.ModelPassBlocked)
        assertEquals("我觉得这个草稿挺好的，通过", (verdict as SelfCheckVerdict.ModelPassBlocked).modelClaim)
    }

    @Test
    fun 模型只参谋不发票则放行() {
        val advice = ModelAdvice("建议检查边界条件", claimsPass = false)
        assertNull(WishSelfCheck.guardModelPass(advice))
    }

    @Test
    fun 无模型意见也放行() {
        assertNull(WishSelfCheck.guardModelPass(null))
    }

    // ── 技能自检（§七①） ──

    @Test
    fun 技能_全通() {
        val r = SkillTrialReading(allStepsOk = true, realUntouched = true, sampleMatch = true)
        assertTrue(WishSelfCheck.checkSkill(r) is SelfCheckVerdict.Pass)
    }

    @Test
    fun 技能_步骤失败() {
        val r = SkillTrialReading(allStepsOk = false, realUntouched = true, sampleMatch = true)
        assertTrue(WishSelfCheck.checkSkill(r) is SelfCheckVerdict.Fail)
    }

    @Test
    fun 技能_真文件被改() {
        val r = SkillTrialReading(allStepsOk = true, realUntouched = false, sampleMatch = true)
        val v = WishSelfCheck.checkSkill(r)
        assertTrue(v is SelfCheckVerdict.Fail)
        assertTrue((v as SelfCheckVerdict.Fail).reason.contains("hash"))
    }

    @Test
    fun 技能_样例不一致() {
        val r = SkillTrialReading(allStepsOk = true, realUntouched = true, sampleMatch = false)
        assertTrue(WishSelfCheck.checkSkill(r) is SelfCheckVerdict.Fail)
    }

    // ── 内容自检（§七③；1501 接入 465 依据闸与真实来源） ──

    @Test
    fun 内容_全通() {
        val v = sourceView()
        assertTrue(WishSelfCheck.checkContent(reading(v)) is SelfCheckVerdict.Pass)
    }

    @Test
    fun 内容_依据为空拒() {
        val r = reading(sourceView(), citations = emptyList())
        val v = WishSelfCheck.checkContent(r)
        assertTrue(v is SelfCheckVerdict.Fail)
        assertTrue((v as SelfCheckVerdict.Fail).reason.contains("依据为空"))
    }

    @Test
    fun 内容_台账重复拒() {
        val r = reading(sourceView(), duplicateCount = 2)
        assertTrue(WishSelfCheck.checkContent(r) is SelfCheckVerdict.Fail)
    }

    @Test
    fun 内容_字数越界拒() {
        val r = reading(sourceView(), wordCount = 50)
        assertTrue(WishSelfCheck.checkContent(r) is SelfCheckVerdict.Fail)
    }

    @Test
    fun 内容_固定占位依据拒() {
        val view = sourceView()
        val placeholders = listOf(
            "待补",
            "人设第 1 条（许愿流水线试跑样例，转正前不进台账）",
            "仅占位",
        )
        placeholders.forEach { text ->
            val r = reading(view, citations = listOf(Citation(CitationKind.PERSONA, text, text)))
            val v = WishSelfCheck.checkContent(r)
            assertTrue("固定占位「$text」不得通过：$v", v is SelfCheckVerdict.Fail)
            assertTrue((v as SelfCheckVerdict.Fail).reason.contains("465 闸"))
        }
    }

    @Test
    fun 内容_不存在来源拒() {
        val view = sourceView()
        val r = reading(
            view,
            citations = listOf(Citation(CitationKind.PERSONA, "$PERSONA_REL:999", "人设第 99 条")),
        )
        val v = WishSelfCheck.checkContent(r)
        assertTrue("悬空来源不得通过：$v", v is SelfCheckVerdict.Fail)
        assertTrue((v as SelfCheckVerdict.Fail).reason.contains("DANGLING"))
    }

    @Test
    fun 内容_真实来源删文件后由通过变拒() {
        val persona = tmp.newFile("persona-live.md").also {
            it.writeText("## 语气\n- 短句，不铺陈\n", Charsets.UTF_8)
        }
        val view = sourceView(persona)
        val citations = OutputCitationSources.collect(view)
        assertTrue(WishSelfCheck.checkContent(reading(view, citations)) is SelfCheckVerdict.Pass)
        assertTrue("测试要真的把来源文件删掉", persona.delete())
        val v = WishSelfCheck.checkContent(reading(view, citations))
        assertTrue("来源被删后必须拒：$v", v is SelfCheckVerdict.Fail)
        assertTrue((v as SelfCheckVerdict.Fail).reason.contains("DANGLING"))
    }

    // ── 小说自检（§九） ──

    @Test
    fun 小说_全通() {
        val r = NovelCheckReading(hasOutline = true, hasChapters = true, hasBody = true, newCharacterNames = emptyList(), oldChapterChanged = false, chapterWordsInRange = true, dirConventionsOk = true)
        assertTrue(WishSelfCheck.checkNovel(r) is SelfCheckVerdict.Pass)
    }

    @Test
    fun 小说_新造人物名拒() {
        val r = NovelCheckReading(hasOutline = true, hasChapters = true, hasBody = true, newCharacterNames = listOf("张三丰"), oldChapterChanged = false, chapterWordsInRange = true, dirConventionsOk = true)
        val v = WishSelfCheck.checkNovel(r)
        assertTrue(v is SelfCheckVerdict.Fail)
        assertTrue((v as SelfCheckVerdict.Fail).reason.contains("张三丰"))
    }

    @Test
    fun 小说_旧章被改拒() {
        val r = NovelCheckReading(hasOutline = true, hasChapters = true, hasBody = true, newCharacterNames = emptyList(), oldChapterChanged = true, chapterWordsInRange = true, dirConventionsOk = true)
        assertTrue(WishSelfCheck.checkNovel(r) is SelfCheckVerdict.Fail)
    }

    @Test
    fun 小说_三级不齐拒() {
        val r = NovelCheckReading(hasOutline = true, hasChapters = false, hasBody = true, newCharacterNames = emptyList(), oldChapterChanged = false, chapterWordsInRange = true, dirConventionsOk = true)
        assertTrue(WishSelfCheck.checkNovel(r) is SelfCheckVerdict.Fail)
    }

    @Test
    fun 小说_目录不合既有规范拒() {
        // §九⑤：book.json／正文目录约定由既有 novel_project 判，读数不合规 ⇒ 拒（不自动进正文）。
        val r = NovelCheckReading(hasOutline = true, hasChapters = true, hasBody = true, newCharacterNames = emptyList(), oldChapterChanged = false, chapterWordsInRange = true, dirConventionsOk = false)
        val v = WishSelfCheck.checkNovel(r)
        assertTrue(v is SelfCheckVerdict.Fail)
        assertTrue((v as SelfCheckVerdict.Fail).reason.contains("目录"))
    }

    // ── 路由 ──

    @Test
    fun 按产物路由到对应判定() {
        val skill = SkillTrialReading(true, true, true)
        assertTrue(WishSelfCheck.check(WishProduct.SKILL, skill = skill) is SelfCheckVerdict.Pass)
        assertTrue(WishSelfCheck.check(WishProduct.CONTENT) is SelfCheckVerdict.Fail)
    }

    private companion object {
        const val PERSONA_REL = "抱朴记忆/人设-本项目.md"
    }
}