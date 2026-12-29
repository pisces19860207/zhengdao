// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第五百一十六批 · 许愿接线 ②三类取数 IO 接进沙盒。判据一句不改——本件只把
// WishPorts 的六个口接到既有真零件上（只留 SKILL／CONTENT／NOVEL 三类产物）：
//   · CONTENT：技能取数读 `assets/baopu/skills/微头条流程`（读件由装配层注入），写只落
//     `许愿/<wishId>/草稿/`，`产物/` 只读（台账查重＋前后 hash）；
//   · NOVEL：项目副本＝军师 stage 进副本的那份，草稿章写进**副本**的 `正文/`，
//     真书目录只读（前后 hash）；旧章字节不变在副本里逐个对。
// 沙盒复用 RehearsalSandbox（358 批），不另造第二套；自检读数交 WishSelfCheck 的纯判据。
//
// 为什么在 `agent/` 不在 `wish/`：510 的 WishSideEffectGateTest 按源码钉死「许愿包除技能
// 写口外没有任何生产写口」——本件是那道闸之后**登记进来的**新写口（L6 白名单
// `agent/WishIOWiring.kt`，理由见那一格），照 296/358 的做法把碰盘的活儿留在被扫的域里。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.ArtifactDeleteRules
import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.cards.Citation
import com.example.zhengdao.baopu.cards.CitationHitCache
import com.example.zhengdao.baopu.cards.CitationKind
import com.example.zhengdao.baopu.cards.CitationMessages
import com.example.zhengdao.baopu.cards.CitationRefs
import com.example.zhengdao.baopu.cards.CitationSourceDoc
import com.example.zhengdao.baopu.cards.CitationSourceView
import com.example.zhengdao.baopu.cards.CitationVerdict
import com.example.zhengdao.baopu.cards.OutputCitationGate
import com.example.zhengdao.baopu.cards.OutputCitationSources
import com.example.zhengdao.baopu.science.time.RealClock
import com.example.zhengdao.core.scan.ScanTolerance
import com.example.zhengdao.baopu.wish.ContentCheckReading
import com.example.zhengdao.baopu.wish.NovelCheckReading
import com.example.zhengdao.baopu.wish.RehearsalReading
import com.example.zhengdao.baopu.wish.SelfCheckVerdict
import com.example.zhengdao.baopu.wish.SkillTrialReading
import com.example.zhengdao.baopu.wish.WishContext
import com.example.zhengdao.baopu.wish.WishLedger
import com.example.zhengdao.baopu.wish.WishPorts
import com.example.zhengdao.baopu.wish.WishProduct
import com.example.zhengdao.baopu.wish.WishPromoteReceipt
import com.example.zhengdao.baopu.wish.WishPromoteTx
import com.example.zhengdao.baopu.wish.WishReceiptRead
import com.example.zhengdao.baopu.wish.WishSelfCheck
import com.example.zhengdao.baopu.wish.WishWiring
import com.example.zhengdao.ui.baopu.BaopuLongformPolicy
import com.example.zhengdao.ui.baopu.BaopuLongformStore
import java.io.File
import java.security.MessageDigest
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/** 1525 · 工作区级对账读数（不依赖内存状态机的启动/人工对账入口用）。 */
internal data class WishReconcileReport(
    val fixed: Int,
    val already: Int,
    val notPromoted: Int,
    val blocked: Int,
    val failed: Int,
    val damagedFiles: List<String>,
)

/** 三类取数 IO 的沙盒接线（判据在 WishSelfCheck/WishRedLine；这里只有 IO 与读数提取）。 */
internal object WishIOWiring {

    /** 草稿落点：`许愿/<wishId>/草稿/`（跟工作区走；转正才离开这里）。 */
    fun draftDir(workspace: File, wishId: String): File =
        File(File(workspace, WishLedger.DIR_NAME), "$wishId/草稿")

    /** 各类草稿的固定名（重试覆盖同一份：账上有版本，盘上只有当前稿）。 */
    private const val CONTENT_DRAFT = "草稿卡.md"
    private const val NOVEL_DRAFT = "草稿章.md"

    /** 内容稿字数区间（机械自检的读数口径；骨架稿按它生成）。 */
    private const val CONTENT_MIN_WORDS = 50
    private const val CONTENT_MAX_WORDS = 2000

    /** 草稿章字数下限（上限照 book.json 的 chapterTargetWords 两倍宽）。 */
    private const val NOVEL_MIN_WORDS = 200

    /** 试跑读数的暂存（rehearse 提取、collect 消费；wishId ⇒ WishSelfCheck 的读数件）。 */
    private val readings = ConcurrentHashMap<String, Any>()

    /** 试跑过程备注（collect 的 evidence 用）。 */
    private val notes = ConcurrentHashMap<String, String>()

    /** writeDraft 与 rehearse 之间的正文交接（同进程内存；账上另有 evidence）。 */
    private val bodies = ConcurrentHashMap<String, String>()

    /**
     * 全套真端口（装配层一次成形）。[readSkillAsset] 给「技能名 ⇒ 正文」：
     * 生产接 `Context.assets`，测试接仓库文件——本件不认识 Context。
     *
     * 1501：[citationSourceView] 给 465 的真实来源视图（默认按工作区／人设／本轮搜索现建），
     * [citationMessages] 给 strings.xml 的闸文案；内容草稿的依据行与依据核验共用这一份真源。
     */
    fun ports(
        workspace: File,
        persona: PersonaFiles,
        cacheRoot: File,
        readSkillAsset: (String) -> String?,
        stamp: () -> String,
        citationMessages: CitationMessages,
        citationSourceView: () -> CitationSourceView = { citationSourceView(workspace, persona) },
        faultAt: ((String) -> Unit)? = null,
    ): WishPorts {
        val skillDraft = WishWiring.skillWriteDraft(
            workspace, skillGlobalRoot(persona, workspace), persona, stamp(),
        )
        return WishPorts(
            generateBody = { ctx -> generateBody(ctx, citationSourceView()) },
            writeDraft = { ctx, body -> writeDraft(workspace, persona, skillDraft, ctx, body) },
            runRehearsal = { ctx ->
                rehearse(workspace, cacheRoot, readSkillAsset, citationSourceView(), citationMessages, ctx)
            },
            collectCheck = { ctx -> collect(ctx) },
            doPromote = { ctx -> promote(workspace, persona, ctx, stamp(), faultAt) },
            doRollback = { ctx, reason -> rollback(workspace, persona, ctx, reason, stamp()) },
        )
    }

    /**
     * 465 的真实来源视图（与 `BaopuChatController.citationView` 同口径；台账只查重、绝不进依据）。
     * 人设取项目层优先、全局层次之；知识库只认 `知识库/整理|原始` 下登记过的 md；
     * 搜索取本轮 [CitationHitCache] 生产域快照。
     */
    internal fun citationSourceView(workspace: File, persona: PersonaFiles): CitationSourceView {
        val docs = ArrayList<CitationSourceDoc>(4)
        val project = persona.projectFile()
        val global = persona.globalFile()
        var personaRel: String? = null
        if (project.isFile) {
            personaRel = "抱朴记忆/人设-本项目.md"
            docs += CitationSourceDoc(personaRel, project)
        } else if (global.isFile) {
            personaRel = "抱朴记忆/全局/人设.md"
            docs += CitationSourceDoc(personaRel, global)
        }
        val kbRoot = File(workspace, "知识库")
        listOf("整理", "原始").forEach { sub ->
            val dir = File(kbRoot, sub)
            ScanTolerance.listTolerant(dir).entries
                .filter { it.isFile && it.name.endsWith(".md") }
                .sortedBy { it.name }
                .forEach { f -> docs += CitationSourceDoc("知识库/$sub/${f.name}", f) }
        }
        return CitationSourceView(docs, personaRel, CitationHitCache.snapshot())
    }

    /** 技能全局根：与 SkillTools 同一条推导（人设全局文件的父目录；退回工作区根）。 */
    private fun skillGlobalRoot(persona: PersonaFiles, workspace: File): File =
        File(persona.globalFile().parentFile ?: workspace, "")

    // ── ③ 草稿生成（确定性骨架；内容质量不在本批判据内，报告里写明） ─────────

    private fun generateBody(ctx: WishContext, view: CitationSourceView): String = when (ctx.product) {
        WishProduct.SKILL -> skillBody(ctx)
        WishProduct.CONTENT -> contentDraft(ctx, view)
        WishProduct.NOVEL -> novelChapter(ctx)
    }

    private fun goalOf(ctx: WishContext): String =
        ctx.spec?.goal?.trim().orEmpty().ifEmpty { ctx.wishText.trim() }

    /** 技能骨架：纯自然语言步骤（SkillWritePolicy 的免批尺：无代码块/外链/禁用词，≤2KB）。 */
    private fun skillBody(ctx: WishContext): String =
        "目标：${goalOf(ctx)}\n" +
            "步骤：\n" +
            "1. 收齐与目标有关的材料，缺什么先记下来再动手。\n" +
            "2. 按既定格式整理成稿，一次只改一处，改前留备份。\n" +
            "3. 写完重读一遍，与目标对上了才算完；对不上就回上一步。\n"

    /** 内容草稿卡骨架：依据行只从真实来源取（无真源则留空由 465 闸如实拒）＋字数落在区间内。 */
    private fun contentDraft(ctx: WishContext, view: CitationSourceView): String {
        val goal = goalOf(ctx)
        val first = OutputCitationSources.collect(view).firstOrNull()
        val citationLine = if (first == null) "依据：" else OutputCitationGate.line(listOf(first), "依据：")
        val base = "标题：许愿草稿-${WishWiring.skillName(goal) ?: "无题"}\n" +
            "$citationLine\n" +
            "$goal\n\n" +
            "（许愿草稿卡：灰度期只落草稿。开头一句点题；中段给做法；结尾一句收束。）\n"
        return padTo(base, CONTENT_MIN_WORDS) { "本段为骨架占位，按微头条流程的口径补写。$goal。" }
    }

    /** 草稿章骨架：只提设定表既有人物，不用引号（不造新名），字数过下限。 */
    private fun novelChapter(ctx: WishContext): String {
        val goal = goalOf(ctx)
        val base = "（许愿草稿章 v${ctx.draftVersion + 1}）本章按设定表既有人物推进，不引入新角色。$goal\n"
        return padTo(base, NOVEL_MIN_WORDS) { "本段为骨架占位：按大纲推进一小步，收在可以续写的地方。" }
    }

    /** 骨架不够长就按句补（确定性：同一输入同一长度）。 */
    private fun padTo(base: String, minWords: Int, filler: () -> String): String {
        val out = StringBuilder(base)
        while (NovelProjectStore.wordCount(out.toString()) < minWords) out.append(filler())
        return out.toString()
    }

    // ── ③ 落草稿（写只进许愿自己的草稿目录） ─────────────────────────────

    private fun writeDraft(
        workspace: File,
        persona: PersonaFiles,
        skillDraft: (WishContext, String) -> Boolean,
        ctx: WishContext,
        body: String,
    ): Boolean {
        bodies[ctx.wishId] = body
        return when (ctx.product) {
            WishProduct.SKILL -> skillDraft(ctx, body)
            WishProduct.CONTENT -> writeDraftFile(workspace, ctx, CONTENT_DRAFT, body)
            WishProduct.NOVEL -> writeDraftFile(workspace, ctx, NOVEL_DRAFT, body)
        }
    }

    private fun writeDraftFile(workspace: File, ctx: WishContext, name: String, body: String): Boolean =
        runCatching {
            val f = File(draftDir(workspace, ctx.wishId), name)
            f.parentFile?.mkdirs()
            f.writeText(body, Charsets.UTF_8)
            true
        }.getOrDefault(false)

    // ── ④ 试跑（沙盒；真文件前后各称一次 hash） ──────────────────────────

    private fun rehearse(
        workspace: File,
        cacheRoot: File,
        readSkillAsset: (String) -> String?,
        view: CitationSourceView,
        messages: CitationMessages,
        ctx: WishContext,
    ): RehearsalReading = when (ctx.product) {
        WishProduct.SKILL -> rehearseSkill(workspace, ctx)
        WishProduct.CONTENT -> rehearseContent(workspace, readSkillAsset, view, messages, ctx)
        WishProduct.NOVEL -> rehearseNovel(workspace, cacheRoot, ctx)
    }

    private fun quotaOf(cacheRoot: File): Long =
        RehearsalRules.quotaBytes(
            // 蓝总管验收接管（2026-11-07）：原来用 File.usableSpace，lint 的 UsableSpace 规则新增 1 条告警（闸红）。
            // 改用 StatFs.availableBytes——与 RehearsalWorker.kt:193 同一把尺（本仓既有先例）。
            // 为什么还要再兜一层：JVM 单测里 android.os.StatFs 是空壳（方法返回 0，不抛异常），
            // 直接用它会让「配额 0 B」把 NOVEL 的试跑用例整片推红（我第一版就踩了）。
            runCatching { android.os.StatFs(cacheRoot.absolutePath).availableBytes }
                .getOrDefault(0L)
                .takeIf { it > 0L }
                ?: (64L * 1024 * 1024),
        )

    /** 技能试跑：只读草稿，不写盘；真盘=技能目录前后 hash。 */
    private fun rehearseSkill(workspace: File, ctx: WishContext): RehearsalReading {
        val name = WishWiring.skillName(ctx.wishText)
            ?: return stash(ctx, RehearsalReading(false, true, "许愿原话凑不出合法技能名"))
        val skillDir = SkillRules.projectSkillDir(workspace)
        val before = hashTree(skillDir)
        val file = File(skillDir, "$name/${SkillRules.SKILL_FILE}")
        if (!file.isFile) return stash(ctx, RehearsalReading(false, true, "草稿没落盘：$name"))
        val text = file.readText()
        val body = bodies[ctx.wishId].orEmpty()
        val sample = body.take(40).isNotEmpty() && text.contains(body.trim().take(40))
        val after = hashTree(skillDir)
        val untouched = before == after
        readings[ctx.wishId] = SkillTrialReading(
            allStepsOk = SkillStore.statusOf(text) == "draft",
            realUntouched = untouched,
            sampleMatch = sample,
        )
        return stash(ctx, RehearsalReading(sample && untouched, untouched, "技能草稿试读：$name"))
    }

    /**
     * 内容试跑：技能取数读资产；`产物/` 只读（查重＋前后 hash）；稿只认草稿目录那份。
     * 1501：依据按 465 引用契约解析后交真实 [OutputCitationGate.check]，读数与自检共用同一份真源。
     */
    private fun rehearseContent(
        workspace: File,
        readSkillAsset: (String) -> String?,
        view: CitationSourceView,
        messages: CitationMessages,
        ctx: WishContext,
    ): RehearsalReading {
        val draft = File(draftDir(workspace, ctx.wishId), CONTENT_DRAFT)
        if (!draft.isFile) return stash(ctx, RehearsalReading(false, true, "草稿卡不存在"))
        val skill = readSkillAsset(SKILL_ASSET_NAME)
            ?: return stash(ctx, RehearsalReading(false, true, "技能资产读不到：$SKILL_ASSET_NAME"))
        val text = draft.readText()
        val real = productDir(workspace)
        val before = hashTree(real)
        val citations = parseCitations(text, view)
        val exists = OutputCitationSources.exists(view)
        val gate = OutputCitationGate.check(citations, exists, messages)
        val words = NovelProjectStore.wordCount(text)
        val dups = ledgerDuplicates(workspace, text)
        val after = hashTree(real)
        readings[ctx.wishId] = ContentCheckReading(
            citations = citations, exists = exists, messages = messages,
            wordCount = words, minWords = CONTENT_MIN_WORDS, maxWords = CONTENT_MAX_WORDS,
            duplicateCount = dups,
        )
        val untouched = before == after
        val gateNote = when (gate) {
            is CitationVerdict.Pass -> "依据核验过 ${citations.size} 条"
            is CitationVerdict.Reject -> "依据核验拒 ${gate.reason}：${gate.detail}"
        }
        val ok = skill.isNotBlank() && gate is CitationVerdict.Pass &&
            words in CONTENT_MIN_WORDS..CONTENT_MAX_WORDS && dups == 0
        return stash(
            ctx,
            RehearsalReading(
                ok, untouched,
                "技能 ${skill.length} 字；$gateNote；字数 $words；台账查重命中 $dups",
            ),
        )
    }

    /** 小说试跑：项目副本＝军师 stage 的那份；草稿章写进副本的 `正文/`；真书目录只读。 */
    private fun rehearseNovel(workspace: File, cacheRoot: File, ctx: WishContext): RehearsalReading {
        val book = NovelProjectStore.listProjects(workspace).firstOrNull()
            ?: return stash(ctx, RehearsalReading(false, true, "还没有小说项目：先建一个"))
        val draft = File(draftDir(workspace, ctx.wishId), NOVEL_DRAFT)
        if (!draft.isFile) return stash(ctx, RehearsalReading(false, true, "草稿章不存在"))
        val loaded = NovelProjectStore.load(workspace, "$NOVEL_ROOT_DIR/${book.name}")
            ?: return stash(ctx, RehearsalReading(false, true, "项目读不了：${book.name}"))
        val before = hashTree(book)
        val sandbox = RehearsalSandbox(cacheRoot, quotaOf(cacheRoot))
        val reading = runCatching {
            trialNovel(sandbox, ctx.wishId, workspace, book, loaded.second, draft.readText())
        }.getOrElse { RehearsalReading(false, true, "试跑异常：${it.message}") }
        sandbox.cleanup()
        return stash(ctx, reading.copy(realUntouched = reading.realUntouched && before == hashTree(book)))
    }

    /** 副本内落草稿章＋四格读数（三级齐／人物名／旧章不变／字数与目录合规）。 */
    private fun trialNovel(
        sandbox: RehearsalSandbox,
        wishId: String,
        workspace: File,
        book: File,
        meta: NovelMeta,
        chapter: String,
    ): RehearsalReading {
        val open = sandbox.open(wishId)
        if (open != null) return RehearsalReading(false, true, "副本开不起来：$open")
        val rel = "$NOVEL_ROOT_DIR/${book.name}"
        val staged = sandbox.stage(workspace, rel)
        if (staged.stage != RehearsalSandbox.Stage.COPIED) {
            return RehearsalReading(false, true, "副本没搬成：${staged.note}")
        }
        val copy = File(sandbox.copyRoot(), rel)
        val bodyDir = File(copy, NOVEL_BODY_DIR)
        val newChapter = File(bodyDir, "许愿草稿章.md")
        newChapter.parentFile?.mkdirs()
        newChapter.writeText(chapter, Charsets.UTF_8)
        val oldChanged = oldChaptersChanged(File(book, NOVEL_BODY_DIR), bodyDir)
        val newNames = quotedNames(chapter).filter { q -> meta.characters.none { it.first == q } }
        val words = NovelProjectStore.wordCount(chapter)
        val maxWords = (meta.chapterTargetWords * 2).coerceAtLeast(NOVEL_MIN_WORDS * 2)
        val conventions = File(copy, NOVEL_META_FILE).isFile && bodyDir.isDirectory
        readings[wishId] = NovelCheckReading(
            hasOutline = meta.outline.isNotBlank(),
            hasChapters = NovelProjectStore.chapters(copy).isNotEmpty(),
            hasBody = words > 0,
            newCharacterNames = newNames,
            oldChapterChanged = oldChanged,
            chapterWordsInRange = words in NOVEL_MIN_WORDS..maxWords,
            dirConventionsOk = conventions,
        )
        val ok = !oldChanged && newNames.isEmpty() && conventions && words in NOVEL_MIN_WORDS..maxWords
        return RehearsalReading(ok, true, "副本落章：${newChapter.name}；字数 $words；新人物 ${newNames.size}")
    }

    /** 旧章只许追加：真书每章在副本里都要找得到、字节一致。 */
    private fun oldChaptersChanged(realBody: File, copyBody: File): Boolean =
        realBody.listFiles { f -> f.isFile }.orEmpty().any { real ->
            val inCopy = File(copyBody, real.name)
            !inCopy.isFile || sha256(inCopy) != sha256(real)
        }

    // ── ⑤ 机械自检（读数从试跑暂存取；纯判据在 WishSelfCheck） ─────────────

    private fun collect(ctx: WishContext): SelfCheckVerdict {
        val note = notes[ctx.wishId] ?: ""
        return when (val r = readings[ctx.wishId]) {
            is SkillTrialReading -> WishSelfCheck.check(WishProduct.SKILL, skill = r)
            is ContentCheckReading -> WishSelfCheck.check(WishProduct.CONTENT, content = r)
            is NovelCheckReading -> WishSelfCheck.check(WishProduct.NOVEL, novel = r)
            else -> SelfCheckVerdict.Fail("试跑读数缺失（$note）")
        }
    }

    // ── ⑥ 转正／回滚 ────────────────────────────────────────────────────

    /**
     * 1499 · 转正事务的盘上端（正式文件＋业务账）；1525 起正式文件原子写＋坏凭据不重算落点。
     * 三类产物都在 [WishPromoteTx] 的稳定事件键下先冻落点、再逐步落盘、逐步记凭据；
     * 任一步失败都返回 false（不许吞），重试只读同一份凭据续跑，不产生重复正式文件。
     * 机器账 PROMOTED 一行由 WishPipeline 在三步都确认后才落（两处台账由此配对）。
     */
    private fun promote(
        workspace: File,
        persona: PersonaFiles,
        ctx: WishContext,
        stamp: String,
        faultAt: ((String) -> Unit)?,
    ): Boolean = runCatching {
        when (ctx.product) {
            WishProduct.SKILL -> WishWiring.skillPromote(workspace, persona, stamp)(ctx)
            WishProduct.CONTENT -> promoteContentTx(workspace, ctx, faultAt)
            WishProduct.NOVEL -> promoteNovelTx(workspace, ctx, faultAt)
        }
    }.getOrDefault(false)

    /**
     * 认已冻落点；首次才由 [freshTarget] 算出并写进 INTENT 凭据。
     * 1524：凭据非法／路径不安全一律 fail-closed；1525：损坏/半写同样拒绝，
     * 绝不把坏凭据当缺失后静默重算目标。
     */
    private fun beginTx(workspace: File, ctx: WishContext, freshTarget: () -> String?): WishPromoteReceipt? {
        val key = WishPromoteTx.keyOf(ctx.wishId)
        return when (val state = WishPromoteTx.readState(workspace, key)) {
            is WishReceiptRead.Invalid, is WishReceiptRead.Damaged -> null
            is WishReceiptRead.Valid -> {
                val existing = state.receipt
                if (existing.wishId != ctx.wishId || existing.product != ctx.product.name) return null
                if (!targetAllowed(workspace, ctx, existing.target)) return null
                WishPromoteTx.begin(
                    workspace, key, ctx.wishId, ctx.product, existing.target, RealClock.nowMillis(),
                )
            }
            WishReceiptRead.Missing -> {
                val target = freshTarget() ?: return null
                if (!targetAllowed(workspace, ctx, target)) return null
                WishPromoteTx.begin(workspace, key, ctx.wishId, ctx.product, target, RealClock.nowMillis())
            }
        }
    }

    /** 目标是否落在当前产品允许的落点内（路径边界＋产品规则；小说另验真书元数据存在）。 */
    private fun targetAllowed(workspace: File, ctx: WishContext, target: String): Boolean =
        WishPromoteTx.safeTargetFile(workspace, ctx.product, target) != null

    /**
     * 内容转正：稿进 `产物/`（179 命名＋序号，落点由事务凭据冻结）＋业务台账一行
     * （appendLedger 的多写者协议，按文件名去重）；失败不报成功，重试不换名。
     * 1524：正式文件落点每次经 [WishPromoteTx.safeTargetFile] 复核；凭据非法直接拒绝。
     */
    private fun promoteContentTx(workspace: File, ctx: WishContext, faultAt: ((String) -> Unit)?): Boolean {
        val draft = File(draftDir(workspace, ctx.wishId), CONTENT_DRAFT)
        if (!draft.isFile) return false
        val text = runCatching { draft.readText(Charsets.UTF_8) }.getOrElse { return false }
        var receipt = beginTx(workspace, ctx) {
            val dir = productDir(workspace)
            val name = deliveredFileName(dir, Calendar.getInstance(), titleOf(text))
            "$PRODUCT_DIR/$name"
        } ?: return false
        val formal = WishPromoteTx.safeTargetFile(workspace, ctx.product, receipt.target) ?: return false
        if (!receipt.formalDone || !contentMatches(workspace, ctx.product, receipt.target, text)) {
            if (!writeContentFormal(workspace, ctx.product, receipt.target, text, faultAt)) return false
            receipt = receipt.copy(formalDone = true)
            if (!WishPromoteTx.write(workspace, receipt)) return false
        }
        if (!receipt.ledgerDone) {
            if (!appendBusinessLedger(workspace, formal.name, text)) return false
            receipt = receipt.copy(ledgerDone = true)
            if (!WishPromoteTx.write(workspace, receipt)) return false
        }
        return contentMatches(workspace, ctx.product, receipt.target, text) &&
            ledgerHasFile(workspace, formal.name)
    }

    private fun writeContentFormal(
        workspace: File,
        product: WishProduct,
        target: String,
        text: String,
        faultAt: ((String) -> Unit)?,
    ): Boolean {
        if (contentMatches(workspace, product, target, text)) return true
        val formal = WishPromoteTx.safeTargetFile(workspace, product, target) ?: return false
        if (formal.exists()) return false
        return WishPromoteTx.writeTargetText(
            workspace, product, target, text, overwrite = false,
            faultAt = faultAt, stagePrefix = "formal-",
        ) && contentMatches(workspace, product, target, text)
    }

    private fun appendBusinessLedger(workspace: File, fileName: String, text: String): Boolean {
        if (ledgerHasFile(workspace, fileName)) return true
        val ledgerMsg = BaopuLongformStore.appendLedger(
            root = BaopuLongformStore.vaultRootUnder(workspace),
            productDir = productDir(workspace), now = Calendar.getInstance(),
            files = listOf(fileName to NovelProjectStore.wordCount(text)),
        )
        return ledgerMsg == null
    }

    private fun contentMatches(workspace: File, product: WishProduct, target: String, text: String): Boolean =
        WishPromoteTx.readTargetText(workspace, product, target) == text

    /** 业务台账按正式文件名精确去重（凭据更新失败也不至于重复追加一行）。 */
    private fun ledgerHasFile(workspace: File, name: String): Boolean {
        val ledger = BaopuLongformPolicy.pickLedger(
            BaopuLongformStore.vaultRootUnder(workspace), productDir(workspace),
        )
        val text = runCatching { ledger.readText(Charsets.UTF_8) }.getOrNull() ?: return false
        return ArtifactDeleteRules.parseRows(text).any { it.second.name == name }
    }

    /** 179 命名：`YYYYMMDD_许愿_N_slug.md`（赛道＝许愿；序号照当日已有文件数）。 */
    private fun deliveredFileName(dir: File, cal: Calendar, title: String): String {
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val existing = dir.listFiles { f -> f.isFile }.orEmpty().map { it.name }.toSet()
        val base = BaopuLongformPolicy.trackFileName(y, m, d, TRACK, BaopuLongformPolicy.nextSeq(existing, y, m, d, TRACK), title, "md")
        return BaopuLongformPolicy.nextFileName(existing, base)
    }

    /** 小说转正：草稿章进真书目录的 `正文/`（落点冻结、同名异内容即拒——续写只追加；1525 原子写）。 */
    private fun promoteNovelTx(workspace: File, ctx: WishContext, faultAt: ((String) -> Unit)?): Boolean {
        val book = NovelProjectStore.listProjects(workspace).firstOrNull() ?: return false
        val draft = File(draftDir(workspace, ctx.wishId), NOVEL_DRAFT)
        if (!draft.isFile) return false
        val text = runCatching { draft.readText(Charsets.UTF_8) }.getOrElse { return false }
        var receipt = beginTx(workspace, ctx) {
            val bodyDir = File(NovelProjectStore.projectDir(workspace, book.name), NOVEL_BODY_DIR)
            val seq = "%03d".format(bodyDir.listFiles { f -> f.isFile }.orEmpty().size + 1)
            "$NOVEL_ROOT_DIR/${book.name}/$NOVEL_BODY_DIR/第${seq}章-许愿.md"
        } ?: return false
        val formal = WishPromoteTx.safeTargetFile(workspace, ctx.product, receipt.target) ?: return false
        if (!receipt.formalDone || !contentMatches(workspace, ctx.product, receipt.target, text)) {
            if (!contentMatches(workspace, ctx.product, receipt.target, text)) {
                if (formal.exists()) return false
                if (!WishPromoteTx.writeTargetText(
                        workspace, ctx.product, receipt.target, text, overwrite = false,
                        faultAt = faultAt, stagePrefix = "novel-formal-",
                    )
                ) {
                    return false
                }
                if (!contentMatches(workspace, ctx.product, receipt.target, text)) return false
            }
            // 小说没有独立业务台账（只与机器账配对），正文落成就等价于交付账完成。
            receipt = receipt.copy(formalDone = true, ledgerDone = true)
            if (!WishPromoteTx.write(workspace, receipt)) return false
        }
        return contentMatches(workspace, ctx.product, receipt.target, text)
    }

    // ── ⑧ 对账核验（1525：只读；不写盘、不凭内存记忆） ─────────────────────

    /**
     * 核对凭据指向的正式文件与业务账确实完整（不认凭据标记，认盘上事实）。
     * 正式落点必须留在工作区内；产物类必须是冻结落点那一份且内容与草稿一致、业务台账有同一文件名。
     */
    internal fun verifyPromote(workspace: File, receipt: WishPromoteReceipt): Boolean {
        val product = WishProduct.entries.firstOrNull { it.name == receipt.product } ?: return false
        val formal = WishPromoteTx.safeTargetFile(workspace, product, receipt.target) ?: return false
        return when (product) {
            WishProduct.SKILL -> WishWiring.skillDeliverablesPresent(workspace, receipt)
            WishProduct.CONTENT -> verifyContentDeliverables(workspace, product, formal, receipt)
            WishProduct.NOVEL -> verifyNovelDeliverables(workspace, product, formal, receipt)
            else -> false
        }
    }

    private fun verifyContentDeliverables(
        workspace: File,
        product: WishProduct,
        formal: File,
        receipt: WishPromoteReceipt,
    ): Boolean {
        if (formal.parentFile?.canonicalFile != productDir(workspace).canonicalFile) return false
        val draft = File(draftDir(workspace, receipt.wishId), CONTENT_DRAFT)
        val text = runCatching { draft.readText(Charsets.UTF_8) }.getOrNull() ?: return false
        return contentMatches(workspace, product, receipt.target, text) && ledgerHasFile(workspace, formal.name)
    }

    private fun verifyNovelDeliverables(
        workspace: File,
        product: WishProduct,
        formal: File,
        receipt: WishPromoteReceipt,
    ): Boolean {
        val draft = File(draftDir(workspace, receipt.wishId), NOVEL_DRAFT)
        val text = runCatching { draft.readText(Charsets.UTF_8) }.getOrNull() ?: return false
        return contentMatches(workspace, product, receipt.target, text)
    }

    /**
     * 1525 · 工作区级对账入口（不依赖 contexts/grays 内存；可作启动/人工对账）：
     * 扫描全部凭据，只处理机器账已有同事件键 PROMOTED 行的：核验完整才补写 machineDone=true；
     * 无法确认的计入 blocked 且不写凭据；已提交的不再写盘。损坏凭据文件按名计入 blocked，不猜内容。
     */
    internal fun reconcilePendingPromotions(workspace: File): WishReconcileReport {
        val scan = WishPromoteTx.scan(workspace)
        var fixed = 0
        var already = 0
        var notPromoted = 0
        var blocked = scan.damagedFiles.size
        var failed = 0
        for (receipt in scan.receipts) {
            if (!WishLedger.hasPromotedKey(workspace, receipt.eventKey)) {
                notPromoted++
                continue
            }
            if (!verifyPromote(workspace, receipt)) {
                blocked++
                continue
            }
            if (receipt.committed) {
                already++
                continue
            }
            val committed = receipt.copy(formalDone = true, ledgerDone = true, machineDone = true)
            if (WishPromoteTx.write(workspace, committed)) fixed++ else failed++
        }
        return WishReconcileReport(fixed, already, notPromoted, blocked, failed, scan.damagedFiles)
    }

    /** 回滚：技能走 510 的撤销口；内容／小说把草稿改名 `.deleted-<stamp>`（归档不真删）。 */
    private fun rollback(
        workspace: File,
        persona: PersonaFiles,
        ctx: WishContext,
        reason: String,
        stamp: String,
    ): Boolean {
        if (ctx.product == WishProduct.SKILL) {
            return WishWiring.skillRollback(workspace, persona, stamp)(ctx, reason)
        }
        val dir = draftDir(workspace, ctx.wishId)
        if (!dir.isDirectory) return true
        val drafts = listOf(CONTENT_DRAFT, NOVEL_DRAFT).map { File(dir, it) }
            .filter { it.isFile }
        if (drafts.isEmpty()) return true
        return drafts.all { runCatching { it.renameTo(File(dir, "${it.name}.deleted-$stamp")) }.getOrDefault(false) }
    }

    // ── 小件 ────────────────────────────────────────────────────────────

    private const val SKILL_ASSET_NAME = "微头条流程"
    private const val TRACK = "许愿"
    private const val PRODUCT_DIR = "产物"

    /** 产物目录（`<工作区>/产物`；与 GenerateImage.artifactDir 同一处真源的字面）。 */
    private fun productDir(workspace: File): File = File(workspace, PRODUCT_DIR)

    private fun stash(ctx: WishContext, r: RehearsalReading): RehearsalReading {
        notes[ctx.wishId] = r.note
        return r
    }

    private fun titleOf(text: String): String =
        text.lineSequence().firstOrNull { it.startsWith("标题：") }
            ?.removePrefix("标题：")?.trim().orEmpty().ifEmpty { "许愿稿" }

    /**
     * 按 465 引用契约解析草稿「依据：」行（`依据：a、b、c` ⇒ 引用列表；缺行 ⇒ 空表）。
     * · `文件:行`／`URL 日期` 直接成引用：形状与存在性交给 465 闸；
     * · 卡面短标签按 [OutputCitationSources.collect] 反查到真引用（带真实 ref/excerpt）；
     * · 反查不到者（含固定占位「待补」等）原样入表，由 465 闸按 BAD_REF／LEDGER_SOURCE 拒，
     *   不做占位符白名单，也不拿格式计数顶替核验。
     */
    internal fun parseCitations(text: String, view: CitationSourceView): List<Citation> {
        val raw = text.lineSequence().firstOrNull { it.startsWith("依据：") }
            ?.removePrefix("依据：") ?: return emptyList()
        val collected = OutputCitationSources.collect(view)
        return raw.split("、", "，", ",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { resolveCitation(it, collected, view.personaRel) }
    }

    private fun resolveCitation(
        item: String,
        collected: List<Citation>,
        personaRel: String?,
    ): Citation {
        val direct = CitationRefs.fileLine(item)?.let { (rel, _) ->
            if (rel == personaRel) CitationKind.PERSONA else CitationKind.KNOWLEDGE
        } ?: CitationRefs.webRef(item)?.let { CitationKind.WEB }
        if (direct != null) return Citation(direct, item, item)
        return collected.firstOrNull { it.display == item || it.ref == item }
            ?: Citation(CitationKind.PERSONA, item, item)
    }

    /** 台账查重：草稿标题的 slug 在既有台账行名里出现几次。 */
    private fun ledgerDuplicates(workspace: File, draft: String): Int {
        val productDir = productDir(workspace)
        val ledger = BaopuLongformPolicy.pickLedger(BaopuLongformStore.vaultRootUnder(workspace), productDir)
        val rows = ArtifactDeleteRules.parseRows(runCatching { ledger.readText() }.getOrNull())
        val slug = BaopuLongformPolicy.slug(titleOf(draft))
        if (slug.isEmpty()) return 0
        return rows.count { it.second.name.contains(slug) }
    }

    /** 引号人名提取（「X」；草稿章骨架不用引号 ⇒ 空表）。 */
    private fun quotedNames(text: String): List<String> =
        Regex("「([^」]{1,12})」").findAll(text).map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }.distinct().toList()

    internal fun sha256(f: File): String = runCatching {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { ins ->
            val buf = ByteArray(8192)
            while (true) {
                val n = ins.read(buf)
                if (n <= 0) break
                d.update(buf, 0, n)
            }
        }
        d.digest().joinToString("") { "%02x".format(it) }
    }.getOrDefault("")

    /** 目录指纹（相对路径＋摘要；目录不存在给「absent」——存在性与内容一起进 hash）。 */
    internal fun hashTree(dir: File): String {
        if (!dir.exists()) return "absent"
        val root = dir.absoluteFile
        val text = dir.walkTopDown().filter { it.isFile }
            .sortedBy { it.absolutePath }
            .joinToString("|") { f -> "${f.toRelativeString(root)}:${f.length()}:${sha256(f)}" }
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
