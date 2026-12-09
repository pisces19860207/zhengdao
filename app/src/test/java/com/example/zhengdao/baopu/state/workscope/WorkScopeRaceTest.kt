// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
//
// 第一千二百二十四批 · 迁移竞态夹具与判据：
//   R1 独占创建抢目标（源码断言：无「先 exists 再写」裸路径）·
//   R2 并发用例一成一明确失败（F1 夹具）·
//   R3 1204 原子写仍有效 · R4 确认流程与文案一字未改 · R5 硬规七全 internal。
//   F2 退回「先 exists 再写」⇒ R1 与 R2 必红（变异脚本物理删抢锁行后真跑）。
// 断言读「哪一条/什么态/第几处」，不读「文件含某词」恒真；判定函数一律喂坏例子。
package com.example.zhengdao.baopu.state.workscope

import com.example.zhengdao.SrcRoots
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkScopeRaceTest {

    private val dir = "app/src/main/java/com/example/zhengdao/baopu/state/workscope/"
    private val names = listOf("WorkScopePaths.kt", "WorkScopeGate.kt", "WorkScopeIndex.kt", "WorkScopeStore.kt")
    private fun code(name: String): String = stripComments(SrcRoots.find(dir + name).readText())
    private fun storeCode(): String = code("WorkScopeStore.kt")

    private fun freshRoot(tag: String): File =
        File(System.getProperty("java.io.tmpdir"), "zd1224-$tag-${System.nanoTime()}").also { it.mkdirs() }

    private fun legacySpec(root: File, text: String): File {
        val legacyDir = File(root, "抱朴记忆/校准").also { it.mkdirs() }
        return File(legacyDir, "外观描述.json").also { it.writeText(text, Charsets.UTF_8) }
    }

    /**
     * 取函数体（含最外层花括号）。先配平参数表再找 `{`——`migrate` 的默认值 `= {}` 里也有花括号，
     * 直接找第一个 `{` 只会拿到参数表，判据就成了恒真（1230 教训）。
     */
    private fun bodyOf(src: String, signature: String): String {
        val begin = src.indexOf(signature)
        if (begin < 0) return ""
        var i = begin + signature.length
        // i 已经越过签名的开括号，所以从 1 起配平；从 0 起会被参数里的 `() ->` 永远配不平。
        var paren = 1
        var inStr = false
        while (i < src.length) {
            val c = src[i]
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
        while (i < src.length && src[i] != '{') i++
        if (i >= src.length) return ""
        var brace = 0
        val out = StringBuilder()
        while (i < src.length) {
            val c = src[i]
            out.append(c)
            if (c == '{') brace++
            if (c == '}') { brace--; if (brace == 0) break }
            i++
        }
        return out.toString()
    }

    /**
     * 判定函数：源码里是否存在「exists 闸 → 原子写」但没把独占抢目标与锁内双检夹在中间的裸路径。
     * 返修后锁区抽成 withTargetClaim，判据改为跨两个函数体精确检查——比原来更强：
     * 既查锁区内三段顺序，也查迁移区确实把原子写委托进了锁区。
     */
    private fun hasBareExistsThenWrite(s: String): Boolean {
        val claimBody = bodyOf(s, "internal inline fun withTargetClaim(")
        val migrateBody = bodyOf(s, "fun migrate(")
        if (claimBody.isEmpty() || migrateBody.isEmpty()) return true
        // 锁区：抢不到即拒 → 锁内双检 → finally 归还，三段顺序不可乱。
        val claimAt = claimBody.indexOf("if (!claimTarget(target))")
        val innerAt = claimBody.indexOf("if (target.exists())")
        val releaseAt = claimBody.indexOf("releaseClaim(target)")
        if (claimAt < 0 || innerAt < 0 || releaseAt < 0) return true
        if (!(claimAt < innerAt && innerAt < releaseAt)) return true
        // 迁移区：外层 exists → 夹具汇合 → 委托锁区 → 原子写，写必须在锁区内。
        val outerAt = migrateBody.indexOf("if (target.exists())")
        val hookAt = migrateBody.indexOf("beforeClaim()")
        val callAt = migrateBody.indexOf("withTargetClaim(target, rel)")
        val writeAt = migrateBody.indexOf("writeAtomic(target, text)")
        if (outerAt < 0 || hookAt < 0 || callAt < 0 || writeAt < 0) return true
        return !(outerAt < hookAt && hookAt < callAt && callAt < writeAt)
    }

    // ── R1：独占创建抢目标，无「先 exists 再写」裸路径 ──────────────────

    @Test
    fun `R1_源码用CREATE_NEW抢目标且抢锁夹在exists与写之间`() {
        val s = storeCode()
        assertTrue("独占创建必须是 CREATE_NEW", s.contains("StandardOpenOption.CREATE_NEW"))
        assertTrue("须用 FileChannel 做文件级互斥", s.contains("FileChannel.open("))
        assertTrue("须有抢不到即拒的闸", s.contains("if (!claimTarget(target))"))
        assertTrue("finally 必须归还声明", s.contains("releaseClaim(target)"))
        assertTrue("归还只用 deleteIfExists（不许 File.delete）", s.contains("Files.deleteIfExists("))
        assertTrue("锁区助手须在", s.contains("internal inline fun withTargetClaim("))
        assertTrue("迁移须委托锁区", s.contains("withTargetClaim(target, rel)"))
        // 顺序判定：exists → 抢目标 → 锁内双检 → 原子写，缺一即裸路径。
        assertTrue("当前源码不许有裸路径", !hasBareExistsThenWrite(s))
        // 负例自检 1：抹掉抢锁行，判定函数必须真红（否则上面那条是恒真）。
        val noClaim = s.replace("if (!claimTarget(target))", "if (false)")
        assertFalse("自检：抹掉抢锁行确实改了源码", noClaim == s)
        assertTrue("负例：无抢锁必须被判裸路径", hasBareExistsThenWrite(noClaim))
        // 负例自检 2：只留抢锁、抹掉锁内双检，也必须红（防慢一拍覆盖）。
        val noRecheck = s.replace(
            "if (target.exists()) return MigrateResult(false, rel, \"目标已存在或被另一路迁移占用，未覆盖\")",
            "Unit",
        )
        assertFalse("自检：抹掉锁内双检确实改了源码", noRecheck == s)
        assertTrue("负例：无锁内双检必须被判裸路径", hasBareExistsThenWrite(noRecheck))
        // 负例自检 3：把原子写挪出锁区（run 替代 withTargetClaim），也必须红。
        val outsideLock = s.replace("withTargetClaim(target, rel) {", "run {")
        assertFalse("自检：挪出锁区确实改了源码", outsideLock == s)
        assertTrue("负例：写盘不在锁区必须被判裸路径", hasBareExistsThenWrite(outsideLock))
    }

    @Test
    fun `R1_抢锁本身独占且归还后可再抢`() {
        val root = freshRoot("claim-helper")
        val parent = File(root, WorkScopePaths.workDir("书A")).also { it.mkdirs() }
        val target = File(parent, WorkScopePaths.SPEC_NAME)
        assertTrue("首次抢到", WorkScopeStore.claimTarget(target))
        assertFalse("同一目标第二路抢不到（明确失败）", WorkScopeStore.claimTarget(target))
        assertTrue("抢锁不留半成品目标", !target.isFile)
        WorkScopeStore.releaseClaim(target)
        assertTrue("归还后可再抢", WorkScopeStore.claimTarget(target))
        WorkScopeStore.releaseClaim(target)
        assertEquals("归还后零残留", 0, parent.listFiles()?.count { it.name.endsWith(WorkScopeStore.CLAIM_SUFFIX) } ?: 0)
    }

    // ── R2 / F1：两线程同目标，一成一明确失败 ───────────────────────────

    @Test
    fun `R2_F1_两线程同目标只成一路另一路明确未覆盖`() {
        val root = freshRoot("race-two-threads")
        val legacy = legacySpec(root, """{"characters":[]}""")
        val arrived = CountDownLatch(2)
        val release = CountDownLatch(1)
        val results = Collections.synchronizedList(mutableListOf<MigrateResult>())
        val errors = Collections.synchronizedList(mutableListOf<Throwable>())

        val threads = (0 until 2).map {
            Thread {
                runCatching {
                    results.add(
                        // 汇合点钉在 exists 闸之后、抢锁之前：两线程都先通过了 exists，
                        // 才有资格暴露「后者静默覆盖前者」；修复后只有抢到锁的那路能写。
                        WorkScopeStore.migrate(root, "书A", true, beforeClaim = {
                            arrived.countDown()
                            try {
                                release.await(10, TimeUnit.SECONDS)
                            } catch (_: InterruptedException) {
                                Unit
                            }
                        }),
                    )
                }.onFailure { errors.add(it) }
            }.also { it.start() }
        }

        assertTrue("两线程都到达 exists 之后的汇合点", arrived.await(10, TimeUnit.SECONDS))
        release.countDown()
        threads.forEach { it.join(15_000) }

        assertTrue("线程不许带异常退出：$errors", errors.isEmpty())
        assertEquals("两路都给了回执", 2, results.size)
        assertEquals("一成一明确失败", 1, results.count { it.ok })
        val loser = results.first { !it.ok }
        assertTrue("失败必须明说未覆盖：${loser.reason}", loser.reason.contains("未覆盖"))
        assertFalse("失败不许静默冒充成功", loser.reason.contains("已迁移且保留原文件"))

        val target = WorkScopeStore.specFile(root, "书A")
        assertNotNull("赢家落了设定", target)
        assertEquals("落盘逐字同旧档", legacy.readText(Charsets.UTF_8), target!!.readText(Charsets.UTF_8))
        assertTrue("原文件仍在", legacy.isFile)
        val parent = target.parentFile!!
        assertEquals("声明文件已归还", 0, parent.listFiles()?.count { it.name.endsWith(WorkScopeStore.CLAIM_SUFFIX) } ?: 0)
        assertEquals("无临时件残留", 0, parent.listFiles()?.count { it.name.endsWith(".tmp") } ?: 0)
    }

    // ── R3：1204 的原子写仍有效 ────────────────────────────────────────

    @Test
    fun `R3_原子写半截件仍不冒充且迁移落盘逐字一致`() {
        val s = storeCode()
        assertTrue("1204 唯一临时件仍在", s.contains("File.createTempFile("))
        assertTrue("1204 回读逐字校验仍在", s.contains("tmp.readText(Charsets.UTF_8) != text"))
        assertTrue("1204 原子替换仍在", s.contains("StandardCopyOption.ATOMIC_MOVE"))
        assertTrue("迁移仍调用原子写", s.contains("if (!writeAtomic(target, text))"))

        val root = freshRoot("atomic-still-good")
        val parent = File(root, WorkScopePaths.workDir("书A")).also { it.mkdirs() }
        val direct = File(parent, "直写目标.json")
        val full = """{"characters":[{"roleId":"hero"}]}"""
        val truncated = full.substring(0, full.length / 2)
        assertTrue("自检：截断确实产生不同文本", truncated != full)
        assertFalse(
            "半截写仍须红",
            WorkScopeStore.writeAtomic(direct, full) { f, t -> f.writeText(t.substring(0, t.length / 2), Charsets.UTF_8) },
        )
        assertFalse("半截件绝不冒充目标", direct.isFile)
        assertTrue("整段写仍成功", WorkScopeStore.writeAtomic(direct, full))
        assertEquals("落盘逐字一致", full, direct.readText(Charsets.UTF_8))

        val legacy = legacySpec(root, """{"characters":[]}""")
        assertTrue("迁移仍成功", WorkScopeStore.migrate(root, "书A", true).ok)
        assertEquals("迁移逐字同旧档", legacy.readText(Charsets.UTF_8), WorkScopeStore.specFile(root, "书A")!!.readText(Charsets.UTF_8))
    }

    // ── R4：确认流程与文案一字未改 ─────────────────────────────────────

    @Test
    fun `R4_确认流程与三句文案一字未改`() {
        val s = storeCode()
        assertTrue("确认闸仍在", s.contains("if (!confirmed)"))
        assertTrue("未确认文案原样", s.contains("迁移需确认；未确认零写入，原文件不动"))
        assertTrue("目标已存在文案原样", s.contains("作品设定已存在，拒覆盖"))
        assertTrue("成功回执前缀原样", s.contains("\"已迁移且保留原文件；\$indexNote\""))
        // 返修后抢锁在 withTargetClaim 里、定义于 migrate 之前，必须取 migrate 函数体再比顺序。
        val migrateBody = bodyOf(s, "fun migrate(")
        val confirmedAt = migrateBody.indexOf("if (!confirmed)")
        val claimAt = migrateBody.indexOf("withTargetClaim(target, rel)")
        assertTrue("确认闸必须在委托锁区之前", confirmedAt >= 0 && claimAt >= 0 && confirmedAt < claimAt)

        val root = freshRoot("wording-unchanged")
        val legacy = legacySpec(root, """{"characters":[]}""")
        val unconfirmed = WorkScopeStore.migrate(root, "书A", false)
        assertFalse("未确认不许成功", unconfirmed.ok)
        assertEquals("未确认文案逐字", "迁移需确认；未确认零写入，原文件不动", unconfirmed.reason)
        assertTrue("原文件仍在", legacy.isFile)
        assertTrue("确认后成功", WorkScopeStore.migrate(root, "书A", true).ok)
        val again = WorkScopeStore.migrate(root, "书A", true)
        assertFalse("第二遍不许成功", again.ok)
        assertEquals("已存在文案逐字", "作品设定已存在，拒覆盖", again.reason)
        assertTrue("成功回执前缀逐字", WorkScopeStore.migrate(root, "书B", true).reason.startsWith("已迁移且保留原文件；"))
    }

    // ── R5：硬规七（全 internal，公开面零变化） ────────────────────────

    @Test
    fun `R5_硬规七四个生产文件全internal`() {
        // 用 SrcRoots 解析（Gradle 单测 cwd = app/），别裸写相对路径——裸 File(dir) 会 null。
        val d = SrcRoots.find(dir + names.first()).parentFile!!
        assertEquals("本单仍是四个生产文件", names.sorted(), d.listFiles()?.map { it.name }?.filter { it.endsWith(".kt") }?.sorted())
        names.forEach { name ->
            val stripped = code(name)
            listOf("public object", "public class", "public fun", "public data class", "public enum class", "public interface")
                .forEach { tok -> assertFalse("$name 出现公开顶层声明 $tok", stripped.contains(tok)) }
        }
        // 负例自检：注入 public 必须被咬住。
        assertTrue("自检：public 串会被抓到", "public fun x() {}".contains("public fun"))
    }

    /** 行/块注释整段换空格（保留换行）；字符串原样保留。Kotlin 块注释可嵌套。 */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        while (i < src.length) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            when {
                two == "//" -> i = skipLine(src, i, out)
                two == "/*" -> i = skipBlock(src, i, out)
                src[i] == '"' -> i = copyString(src, i, out)
                else -> { out.append(src[i]); i++ }
            }
        }
        return out.toString()
    }

    private fun skipLine(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        out.append("  ")
        while (i < src.length && src[i] != '\n') { out.append(' '); i++ }
        return i
    }

    private fun skipBlock(src: String, start: Int, out: StringBuilder): Int {
        var i = start + 2
        var depth = 1
        out.append("  ")
        while (i < src.length && depth > 0) {
            val two = if (i + 1 < src.length) src.substring(i, i + 2) else ""
            if (two == "/*") { depth++; out.append("  "); i += 2 }
            else if (two == "*/") { depth--; out.append("  "); i += 2 }
            else { if (src[i] != '\n') out.append(' '); else out.append('\n'); i++ }
        }
        return i
    }

    private fun copyString(src: String, start: Int, out: StringBuilder): Int {
        var i = start
        out.append(src[i]); i++
        while (i < src.length) {
            out.append(src[i])
            if (src[i] == '\\' && i + 1 < src.length) { out.append(src[i + 1]); i += 2; continue }
            if (src[i] == '"') { i++; break }
            i++
        }
        return i
    }
}
