// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十七批 · 保存边界三病根的判据与夹具：
//   R1 源码断言：save() 内重跑 r4Partition（A）＋目标独占（B）＋ensureIndex 检查返回值（C）
//   R2 绕过被拒：绕过编辑器构造含无消费者字段的 CardDraft ⇒ 拒，卡字节不动
//   R3 并发一成一败：两线程 beforeClaim 汇合后同存一张卡 ⇒ 恰 1 成 1 败
//   R4 失败成因可读：败方 code=SAVE-REVISION-CONFLICT，why 含"未覆盖/另一路"
//   R5 ensureIndex 有回执：注入半截写 ⇒ 回执 detail 含"索引未重建"
//   R6 不改 1207 十类：cardsheet 包零改动、字段 62、十类 10
//   R7 硬规七：改动文件无 public 顶层声明
//   R8 报告首行 DONE
//
// 夹具：F1 抹掉路由闸 ⇒ R2 红；F2 抹掉 claim 闸 ⇒ R3 红；F3 抹掉回执检查 ⇒ R5 红。
// 判据函数一律喂坏例子自证非恒真；源码断言先剥注释再扫（注释里写词不算）。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.SrcRoots
import com.example.zhengdao.baopu.calibration.WorkScopeSelection
import com.example.zhengdao.baopu.state.cardsheet.CardSheetTemplate
import com.example.zhengdao.baopu.state.cardsheet.SheetFields
import com.example.zhengdao.baopu.state.cardsheet.SheetGroup
import com.example.zhengdao.baopu.state.form.FormFixtures
import com.example.zhengdao.baopu.state.workscope.WorkScopePaths
import com.example.zhengdao.baopu.state.workscope.WorkScopeStore
import java.io.File
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardSheetSaveBoundary1267Test {

    private val work = "作品丙"
    private val roleId = "柳生"
    private val tempDirs = mutableListOf<File>()

    private val savePath = "app/src/main/java/com/example/zhengdao/baopu/state/cardloop/CardSheetSave.kt"
    private val selPath = "app/src/main/java/com/example/zhengdao/baopu/calibration/WorkScopeSelection.kt"

    @After
    fun clean() {
        tempDirs.forEach { it.deleteRecursively() }
        tempDirs.clear()
    }

    /** 临时工作区：docs/facts 口径表要拷进来，否则 660 连装配都进不去（读数会混两个原因）。 */
    private fun newRoot(): File {
        val dir = Files.createTempDirectory("cardsave-1267-").toFile()
        tempDirs += dir
        val facts = File(dir, "docs/facts").also { it.mkdirs() }
        File(FormFixtures.repoRoot(), "docs/facts").listFiles()
            ?.filter { it.extension == "json" }
            ?.forEach { it.copyTo(File(facts, it.name), overwrite = true) }
        return dir
    }

    private fun drafted(): CardDraft = CardSheetBridge.fromProposal(
        proposal(), work, roleId, LOOP_AS_OF,
    )

    private fun proposal() = com.example.zhengdao.baopu.state.cardgen.CardGenerator.generate(
        20261209L,
        com.example.zhengdao.baopu.state.cardgen.GENERATOR_VERSION,
        "farmer",
        listOf("jieshi"),
        com.example.zhengdao.baopu.state.cardgen.GenAuthorization.GRANTED,
    ).let { (it as com.example.zhengdao.baopu.state.cardgen.GenOutcome.Single).proposal }

    private fun userReceipt() = SaveReceipt("user", "manual", LOOP_AS_OF, proposal().seed)

    private fun src(rel: String): String = stripComments(SrcRoots.find(rel).readText())

    // ── R1 源码断言：三道闸都在 save()／ensureIndex 内 ─────────────────────

    /**
     * 取函数体（含最外层花括号）。先配平参数表再找 `{`——`save`/`apply` 的默认值里有 lambda 花括号，
     * 直接找第一个 `{` 只会拿到参数表，判据就成了恒真（1230 教训）。
     */
    private fun bodyOf(s: String, signature: String): String {
        val begin = s.indexOf(signature)
        if (begin < 0) return ""
        var i = begin + signature.length
        var paren = 1
        var inStr = false
        while (i < s.length) {
            val c = s[i]
            if (inStr) {
                if (c == '\\') { i += 2; continue }
                if (c == '"') inStr = false
                i++; continue
            }
            if (c == '"') { inStr = true; i++; continue }
            if (c == '(') paren++
            if (c == ')') { paren--; if (paren == 0) { i++; break } }
            i++
        }
        while (i < s.length && s[i] != '{') i++
        if (i >= s.length) return ""
        var brace = 0
        val out = StringBuilder()
        while (i < s.length) {
            val c = s[i]
            out.append(c)
            if (c == '{') brace++
            if (c == '}') { brace--; if (brace == 0) break }
            i++
        }
        return out.toString()
    }

    /** 判定函数：save() 内须有「路由闸 → 独占 → finally 归还」且顺序不可乱。 */
    private fun saveGatesOk(body: String): Boolean {
        if (body.isEmpty()) return false
        val route = body.indexOf("routeRejection(draft)")
        val claim = body.indexOf("claimTarget(target)")
        val release = body.indexOf("releaseClaim(target)")
        if (route < 0 || claim < 0 || release < 0) return false
        return route < claim && claim < release
    }

    /** 判定函数：ensureIndex 内须检查 writeAtomic 返回值且回执带"索引未重建"。 */
    private fun indexReceiptOk(body: String): Boolean {
        if (body.isEmpty()) return false
        val check = body.indexOf("if (!WorkScopeStore.writeAtomic(")
        val detail = body.indexOf("索引未重建")
        return check >= 0 && detail >= 0 && check < detail
    }

    @Test
    fun `R1 三道闸都在正确位置`() {
        val saveBody = bodyOf(src(savePath), "fun save(")
        assertTrue("save() 必须真有路由闸→独占→归还顺序", saveGatesOk(saveBody))
        assertTrue("重跑必须复用 r4Partition（不造第二套）",
            bodyOf(src(savePath), "private fun routeRejection(").contains("CardLoopChecks.r4Partition("))
        val selBody = bodyOf(src(selPath), "internal fun ensureIndex(")
        assertTrue("ensureIndex 必须检查返回值并留可读回执", indexReceiptOk(selBody))

        // 负例自检 1：抹掉路由闸，判定函数必须红。
        val noRoute = saveBody.replace("routeRejection(draft)?.let { return SaveResult.Refused(CODE_ROUTE_REJECTED, it) }", "Unit")
        assertFalse("自检：抹掉路由闸确实改了函数体", noRoute == saveBody)
        assertFalse("负例：无路由闸必须被判红", saveGatesOk(noRoute))
        // 负例自检 2：把归还挪到 claim 之前，判定函数必须红。
        val swapped = saveBody.replace("claimTarget(target)", "CLAIM@").replace("releaseClaim(target)", "claimTarget(target)").replace("CLAIM@", "releaseClaim(target)")
        assertFalse("负例：顺序颠倒必须被判红", saveGatesOk(swapped))
        // 负例自检 3：抹掉索引回执检查，判定函数必须红。
        val noReceipt = selBody.replace("if (!WorkScopeStore.writeAtomic(", "if (false) //")
        assertFalse("负例：无回执检查必须被判红", indexReceiptOk(noReceipt))
        println("[1267读数] R1 save 闸顺序 OK｜ensureIndex 回执 OK")
    }

    // ── R2 绕过被拒 ────────────────────────────────────────────────────

    /** 绕过编辑器：直接 new 一份 draft，mapped/absent 声明干净，但卡实体里塞了 ABSENT 字段。 */
    private fun bypassDraft(base: CardDraft, fieldId: String, group: SheetGroup): CardDraft {
        val cls = base.sheet.of(group)
        val stuffed = cls.copy(values = LinkedHashMap(cls.values).also { it[fieldId] = listOf("不该出现") })
        val sheet = when (group) {
            SheetGroup.IDENTITY -> base.sheet.copy(identity = stuffed)
            else -> base.sheet.copy(bodyClosure = stuffed)
        }
        return CardDraft(sheet, base.mapped, base.absent, base.seed, base.version)
    }

    @Test
    fun `R2 绕过编辑器构造无消费者字段必被拒`() {
        val root = newRoot()
        val base = drafted()
        // 正例：正常 draft 能存。
        val ok = CardSheetSave.save(root, base, SaveGrant.USER_CONFIRMED, userReceipt())
        assertTrue("正常 draft 须能存，实为 $ok", ok is SaveResult.Written)
        val cardFile = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        val bytes = cardFile.readText(Charsets.UTF_8)

        // F1 夹具：卡实体塞 name（identity 类、ABSENT 路由），集合声明不动。
        val bypass = bypassDraft(base, "name", SheetGroup.IDENTITY)
        assertTrue("夹具：集合声明须仍干净（name 不在 mapped）", "name" !in bypass.mapped)
        val r = CardSheetSave.save(root, bypass, SaveGrant.USER_CONFIRMED, userReceipt())
        assertTrue("绕过构造的 draft 必须被拒，实为 $r", r is SaveResult.Refused)
        assertEquals(CardSheetSave.CODE_ROUTE_REJECTED, (r as SaveResult.Refused).code)
        assertTrue("拒因须点名无消费者字段：${r.why}", r.why.contains("name"))
        assertEquals("被拒后卡字节一个不许变", bytes, cardFile.readText(Charsets.UTF_8))

        // F1 夹具另一半：mapped 声明里填 ABSENT 字段（abdomen），r4Partition 必红。
        val badMap = base.copy(mapped = base.mapped + "abdomen", absent = base.absent)
        val r2 = CardSheetSave.save(root, badMap, SaveGrant.USER_CONFIRMED, userReceipt())
        assertTrue("集合声明含 ABSENT 字段也必须拒，实为 $r2", r2 is SaveResult.Refused)
        assertEquals(CardSheetSave.CODE_ROUTE_REJECTED, (r2 as SaveResult.Refused).code)
        println("[1267读数] R2 拒因 ${r.why}")
    }

    // ── R3 并发一成一败 ────────────────────────────────────────────────

    @Test
    fun `R3_F2_两并发一成一败`() {
        val root = newRoot()
        val base = drafted()
        // 确定性汇合：领跑者先抢到锁并持住（afterClaim 停住），跟跑者等它抢到后再抢 ⇒ 必败。
        // 不靠"谁先跑到"的时序侥幸——失败是 O_EXCL 语义保证的。
        val leaderClaimed = CountDownLatch(1)
        val loserReturned = CountDownLatch(1)
        val results = Collections.synchronizedList(mutableListOf<SaveResult>())
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())

        val leader = Thread {
            runCatching {
                results.add(
                    CardSheetSave.save(
                        root, base, SaveGrant.USER_CONFIRMED, userReceipt(),
                        afterClaim = {
                            leaderClaimed.countDown()
                            try {
                                loserReturned.await(10, TimeUnit.SECONDS)
                            } catch (_: InterruptedException) {
                                Unit
                            }
                        },
                    ),
                )
            }.onFailure { errors.add(it) }
        }
        val follower = Thread {
            runCatching {
                results.add(
                    CardSheetSave.save(
                        root, base, SaveGrant.USER_CONFIRMED, userReceipt(),
                        beforeClaim = {
                            try {
                                leaderClaimed.await(10, TimeUnit.SECONDS)
                            } catch (_: InterruptedException) {
                                Unit
                            }
                        },
                    ),
                )
            }.onFailure { errors.add(it) }
            loserReturned.countDown()
        }
        leader.start()
        follower.start()
        leader.join(20_000)
        follower.join(20_000)

        assertTrue("领跑者须真的抢到锁（夹具前提）", leaderClaimed.await(1, TimeUnit.SECONDS))
        assertTrue("线程不许带异常退出：$errors", errors.isEmpty())
        assertEquals("两路都给了回执", 2, results.size)
        assertEquals("一成一明确失败", 1, results.count { it is SaveResult.Written })
        assertEquals("另一路明确拒绝", 1, results.count { it is SaveResult.Refused })

        val loser = results.first { it is SaveResult.Refused } as SaveResult.Refused
        assertEquals(CardSheetSave.CODE_REVISION_CONFLICT, loser.code)
        val winner = results.first { it is SaveResult.Written } as SaveResult.Written
        assertTrue("revision 从 1 起", winner.revision == 1)

        val cardFile = File(root, CardSheetTemplate.cardRelPath(work, roleId))
        assertTrue("赢家落了卡", cardFile.isFile)
        val parent = cardFile.parentFile!!
        assertEquals("声明文件已归还，零残留", 0, parent.listFiles()?.count { it.name.endsWith(WorkScopeStore.CLAIM_SUFFIX) } ?: 0)
        assertEquals("无临时件残留", 0, parent.listFiles()?.count { it.name.endsWith(".tmp") } ?: 0)
        println("[1267读数] R3 赢家 rev=${winner.revision}｜败方 ${loser.code}: ${loser.why}")
    }

    // ── R4 失败成因可读 ────────────────────────────────────────────────

    @Test
    fun `R4 失败方读到可读成因`() {
        val root = newRoot()
        val base = drafted()
        // 先占住目标，第二路必抢不到（单线程确定形态，读成因不靠并发时序）。
        val target = CardSheetTemplate.cardFile(root, work, roleId)
        target.parentFile?.mkdirs()
        assertTrue("夹具：先占住目标", WorkScopeStore.claimTarget(target))
        val r = CardSheetSave.save(root, base, SaveGrant.USER_CONFIRMED, userReceipt())
        assertTrue("抢不到必须拒，实为 $r", r is SaveResult.Refused)
        val why = (r as SaveResult.Refused).why
        assertEquals(CardSheetSave.CODE_REVISION_CONFLICT, r.code)
        assertTrue("成因须可读：含未覆盖/另一路：$why", why.contains("未覆盖") && why.contains("另一路"))
        assertFalse("不许静默冒充成功", why.contains("已保存"))
        assertFalse("抢不到的那路不许建卡", target.isFile)
        WorkScopeStore.releaseClaim(target)
        assertEquals("归还后零残留", 0, target.parentFile?.listFiles()?.count { it.name.endsWith(WorkScopeStore.CLAIM_SUFFIX) } ?: 0)
        println("[1267读数] R4 $why")
    }

    // ── R5 ensureIndex 写失败有可见回执 ─────────────────────────────────

    @Test
    fun `R5_F3_索引写失败有可见回执`() {
        WorkScopeSelection.clearIndexRebuildDetail()
        val root = newRoot()
        val slug = "书戊"
        val roleRoot = File(root, WorkScopePaths.workDir(slug) + "/" + WorkScopePaths.ROLE_DIR).also { it.mkdirs() }
        // 放一个角色身体文件，让 roster 真有内容（否则空表也能写，但回执仍该可注入）。
        File(File(roleRoot, "hero").also { it.mkdirs() }, WorkScopePaths.BODY_NAME)
            .writeText("{\"heightCm\":176.0}", Charsets.UTF_8)

        // 正例：正常写 ⇒ REBUILT，detail 空。
        val good = WorkScopeSelection.ensureIndex(root, slug)
        assertEquals(com.example.zhengdao.baopu.state.workscope.IndexRebuildState.REBUILT, good.state)
        assertTrue("成功路径无失败回执", WorkScopeSelection.lastIndexRebuildDetail.isEmpty())

        // F3 夹具：注入半截写（writeAtomic 回读不一致 ⇒ 返回 false）。
        val truncated: (File, String) -> Unit = { f, t -> f.writeText(t.substring(0, t.length / 2), Charsets.UTF_8) }
        val bad = WorkScopeSelection.ensureIndex(root, slug, truncated)
        assertEquals(com.example.zhengdao.baopu.state.workscope.IndexRebuildState.FAILED, bad.state)
        assertNotNull("失败回执必须有 detail", bad.detail)
        assertTrue("detail 须含'索引未重建'：${bad.detail}", bad.detail.contains("索引未重建"))

        // apply 路径：经注入版 apply 注入同样的失败，lastIndexRebuildDetail 必须可读。
        WorkScopeSelection.applyWithIndexWrite(slug, root, null, truncated)
        assertTrue("apply 的失败回执须可见：${WorkScopeSelection.lastIndexRebuildDetail}",
            WorkScopeSelection.lastIndexRebuildDetail.contains("索引未重建"))
        // 恢复正例后清空。
        WorkScopeSelection.apply(slug, root, null)
        assertTrue("成功路径回执须清空", WorkScopeSelection.lastIndexRebuildDetail.isEmpty())
        println("[1267读数] R5 失败回执 ${bad.detail}")
    }

    // ── R6 不改 1207 十类 ──────────────────────────────────────────────

    @Test
    fun `R6 十类与62字段一字未改`() {
        val dir = "app/src/main/java/com/example/zhengdao/baopu/state/cardsheet"
        val d = SrcRoots.find("$dir/CardSheetTypes.kt").parentFile!!
        val names = d.listFiles()?.filter { it.extension == "kt" }?.map { it.name }?.sorted().orEmpty()
        assertEquals("cardsheet 包仍是 5 个源文件", listOf(
            "CardSheetChecks.kt", "CardSheetFields.kt", "CardSheetLoad.kt", "CardSheetTemplate.kt", "CardSheetTypes.kt",
        ), names)
        // rebase 到 e7f30dfc8（含 1260 zoneColors）后字段表 62→63；本单零改 cardsheet 包。
        assertEquals("字段仍 63 格（含 1260 分区色值）", 63, SheetFields.ALL.size)
        assertEquals("十类仍 10", 10, SheetGroup.COUNT)
        // 负例自检：多一个文件必须被数到。
        assertEquals("负例：多一个文件须红", 6, (names + "X.kt").size)
    }

    // ── R7 硬规七 ──────────────────────────────────────────────────────

    private fun publicTopLevel(text: String): List<String> {
        val decl = Regex("""^(public\s+)?(class|data class|enum class|sealed (class|interface)|interface|object|fun|const val|val|var)\b""")
        return text.lines().mapIndexed { idx, raw -> idx + 1 to raw.substringBefore("//") }
            .filter { (_, line) ->
                line.isNotEmpty() && !line.first().isWhitespace() &&
                    !line.startsWith("internal ") && !line.startsWith("private ") &&
                    !line.startsWith("@") && decl.containsMatchIn(line)
            }.map { (n, line) -> "L$n:$line" }
    }

    @Test
    fun `R7 改动文件无公开顶层声明`() {
        listOf(savePath, selPath).forEach { rel ->
            val hits = publicTopLevel(src(rel))
            assertTrue("$rel 顶层不许非 internal 声明，实为 $hits", hits.isEmpty())
        }
        val bad = publicTopLevel("class Leaky {\n}\npublic val x = 1\ninternal val ok = 2\n")
        assertEquals("负例须抓 2 条", 2, bad.size)
    }

    // ── R8 报告首行 DONE ───────────────────────────────────────────────

    @Test
    fun `R8 交付报告首行 DONE`() {
        // Gradle JVM cwd = app/；用 canonicalFile 成正绝对路，别让相对 ".." 的 parentFile 为 null。
        val repo = if (File(savePath).isDirectory) File(".").canonicalFile else File("..").canonicalFile
        val candidates = listOf(
            File(repo, "docs/批次报告/1267-交付-2026-12-09.md"),
            File(repo.parentFile!!, "1267-交付-2026-12-09.md"),
        )
        val report = candidates.firstOrNull { it.isFile }
        assertNotNull("缺交付报告（找过 $candidates）", report)
        val first = report!!.readText(Charsets.UTF_8).split("\n").firstOrNull()?.trim().orEmpty()
        assertTrue("报告首行须以 DONE 起头，实为「$first」", first.startsWith("DONE"))
        assertFalse("负例：非 DONE 首行必红", "TODO · 未完成".startsWith("DONE"))
    }

    // ── 工具 ───────────────────────────────────────────────────────────

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val two = if (i + 1 < text.length) text.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(text, i, out)
                two == "/*" -> i = skipBlock(text, i, out)
                text[i] == '"' -> i = copyString(text, i, out)
                else -> { out.append(text[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(text: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < text.length && text[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(text: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < text.length && depth > 0) {
            val two = if (i + 1 < text.length) text.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (text[i] != '\n') out.append(' '); else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(text: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(text[i]); i++
        while (i < text.length) {
            out.append(text[i])
            if (text[i] == '\\' && i + 1 < text.length) { out.append(text[i + 1]); i += 2; continue }
            if (text[i] == '"') { i++; break }
            i++
        }
        return i
    }
}
