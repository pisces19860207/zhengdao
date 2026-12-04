// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第一千零七十六批（正文写入口收口）③「路径映射只留一处」。
//
// 为什么要有这个文件（1064 交付里如实登记的待确认项）
//   1063 把大纲／章纲的真源定在 `作品/`（`docs/大纲落点.md` §一），而仓里已有的九个
//   novel_* 工具全按 `小说/<书名>/` 取文件（`NovelProjectTool.kt:22`）。两套根并存
//   ⇒ 同一份事实有两个可写处，必然漂。本文件是**唯一一张映射表**：真源在 `作品/`，
//   `小说/<书名>/` 是对应的**只读镜像**；除了这张表，任何地方都不许再写一遍路径规则
//   （源码门禁 `NovelChapterWriteTest.映射表只有一处` 会扫字面量抓「第二个根」）。
//
// 映射一律是「同书名、同资产、换根」：
//   `作品/<书名>/<资产>`（真源，可写） ⇄ `小说/<书名>/<资产>`（镜像，只读投影）
//   资产闭集见 [Asset]：大纲.md ／ 章纲/NNN.md ／ 正文/NNN.md。
//   `book.json`、`角色/`、`关系/`、`时间线/`、`批注/` 只在 `小说/` 一份，**不是镜像**
//   （它们不从 `作品/` 派生，所以谈不上「两处并存」）。
//
// 写口只有两个：
//   1. 正文 → 只许 `novel_chapter_write`（它写前过 579 门禁，见 `NovelChapterGate`）；
//   2. 章纲／大纲 → 人写或后续 `novel_outline_patch`（1077）；通用 `write_file` 可以写
//      真源那一侧，但写**镜像**那一侧一律拒（镜像只读）。
//   ⇒ 通用写工具碰不到任何一条能绕开门禁的路：写正文（真源或镜像）都被 [writeBlocked] 挡下。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.FilePaths
import com.example.zhengdao.baopu.PersonaGuard
import com.example.zhengdao.core.scan.ScanTolerance
import java.io.File
import java.net.InetAddress
import java.time.Instant
import java.util.UUID

internal object NovelPaths {

    /** 真源根目录名（1063 · A 方案）。字面量只许出现在本文件（源码门禁会抓）。 */
    const val SOURCE_ROOT = "作品"

    /** 镜像根目录名（= 155 批的 `小说/`）。 */
    const val MIRROR_ROOT = NOVEL_ROOT_DIR

    /** 有真源的三类资产（闭集：加一类就在这张表里加一行，别在别处再写一遍路径）。 */
    enum class Asset(val dirName: String, val fileOnly: Boolean) {
        /** 卷-章索引：`大纲.md`。 */
        OUTLINE("大纲.md", true),

        /** 一章一文件的章纲目录：`章纲/007.md`。 */
        CHAPTER_OUTLINE("章纲", false),

        /** 一章一个文件的正文目录：`正文/007.md`。 */
        BODY(NOVEL_BODY_DIR, false),
    }

    /** 通用写工具撞上「正文」时的固定话术（一字不差，判据按前缀比对）。 */
    const val BODY_REJECT_PREFIX = "小说正文只能走 novel_chapter_write（写前过 579 门禁），工具不许直写："

    /** 通用写工具撞上「镜像」时的固定话术（镜像只读：写真源再投影）。 */
    const val MIRROR_REJECT_PREFIX = "小说/<书名>/ 是 作品/<书名>/ 的只读镜像（要改写真源再投影），工具不许写镜像："

    /** 章号 → 文件名（三位数字，`7` ⇒ `007.md`；不依赖 Locale 的数字形）。 */
    fun chapterName(chapterNo: Int): String = chapterNo.toString().padStart(3, '0') + ".md"

    /**
     * 给人看的根标签（话术／工具描述里一律用它，别在别处再写一遍「作品/」字面量——
     * 源码门禁 `NovelChapterWriteTest.映射表只有一处` 会把第二处抓出来）。
     */
    fun sourceLabel(): String = "$SOURCE_ROOT/<书名>"

    /** 镜像侧的同款标签。 */
    fun mirrorLabel(): String = "$MIRROR_ROOT/<书名>"

    /** 真源目录：`作品/<书名>/`。 */
    fun sourceDir(root: File, book: String): File = File(File(root, SOURCE_ROOT), book)

    /** 镜像目录：`小说/<书名>/`。 */
    fun mirrorDir(root: File, book: String): File = File(File(root, MIRROR_ROOT), book)

    /** 真源文件（目录型资产要带章号；文件型资产不收章号）。 */
    fun sourceFile(root: File, book: String, asset: Asset, chapterNo: Int? = null): File =
        assetFile(sourceDir(root, book), asset, chapterNo)

    /** 镜像文件（与真源同形）。 */
    fun mirrorFile(root: File, book: String, asset: Asset, chapterNo: Int? = null): File =
        assetFile(mirrorDir(root, book), asset, chapterNo)

    /** 展示用相对路径（回执／拒绝话术里给人看的那个）。 */
    fun rel(book: String, asset: Asset, chapterNo: Int? = null, mirror: Boolean): String {
        val head = (if (mirror) MIRROR_ROOT else SOURCE_ROOT) + "/" + book + "/"
        return head + when {
            asset.fileOnly -> asset.dirName
            chapterNo == null -> asset.dirName + "/"
            else -> asset.dirName + "/" + chapterName(chapterNo)
        }
    }

    private fun assetFile(dir: File, asset: Asset, chapterNo: Int?): File = when {
        asset.fileOnly -> File(dir, asset.dirName)
        chapterNo == null -> File(dir, asset.dirName)
        else -> File(File(dir, asset.dirName), chapterName(chapterNo))
    }

    /**
     * 1108：claim 的持有者三件套 —— pid ＋ 进程启动时刻 ＋ 主机名。
     * 启动时刻为什么必须记：pid 会被复用，只看 pid 会把「换了人的同号进程」当活 owner。
     */
    data class ClaimOwner(val pid: Long, val startedAtMs: Long, val host: String)

    /** 1108：三态。UNKNOWN（跨主机／读不出来）绝不按「死」处理，只能走时间兜底。 */
    enum class OwnerState { ALIVE, GONE, UNKNOWN }

    /** 1108：concurrent 的统一话术 —— 只提示，绝不自动删。 */
    const val CLAIM_GC_HINT =
        "可能残留（进程崩溃会留下占位）：确认无人写入后可用 novel_claim_gc() 清理，本路不自动删。"

    /** 1108：读不出 owner 时的默认宽限期（10 分钟）；可经系统属性或工具参数覆盖。 */
    const val DEFAULT_CLAIM_GC_MAX_AGE_MS = 600_000L
    const val CLAIM_GC_PROPERTY = "zhengdao.novel.claim.gc.max.age.ms"

    private fun hostName(): String = runCatching {
        InetAddress.getLocalHost().hostName.takeIf { it.isNotBlank() }
    }.getOrNull()
        ?: listOf("HOSTNAME", "COMPUTERNAME")
            .firstNotNullOfOrNull { runCatching { System.getenv(it) }.getOrNull()?.takeIf { it.isNotBlank() } }
        ?: "unknown-host"

    /**
     * 当前进程的 owner 三件套。
     *
     * **JVM（开发机/单测）走 `ProcessHandle`，Android 走 `/proc`**：`java.lang.ProcessHandle`
     * 是 Java 9 API，Android 运行时没有（R8 release 会报 Missing class，见 build #2482）。
     * 所以这里先用 `runCatching` 试 ProcessHandle，拿不到就退到
     * `android.os.Process.myPid()` ＋ `/proc/<pid>/stat` 的启动 token；两条都能拿到正的启动标记。
     */
    fun currentClaimOwner(): ClaimOwner {
        val viaJvm = runCatching {
            val handle = ProcessHandle.current()
            val started = runCatching {
                handle.info().startInstant().map { it.toEpochMilli() }.orElse(0L)
            }.getOrDefault(0L)
            ClaimOwner(handle.pid(), started, hostName())
        }.getOrNull()
        if (viaJvm != null) return viaJvm
        val pid = android.os.Process.myPid().toLong()
        return ClaimOwner(pid, procStartToken(pid) ?: 0L, hostName())
    }

    /**
     * `/proc/<pid>/stat` 的启动时间（第 22 列 starttime，单位 clock ticks）。
     *
     * 只做**同一台机器内的相等比较**用（判 pid 是否被复用），不换算成人类时间；
     * 读不到（非 Linux、进程已退出、SELinux 限制）⇒ null，由调用方按保守策略处理。
     */
    private fun procStartToken(pid: Long): Long? = runCatching {
        val stat = File("/proc/$pid/stat").readText(Charsets.UTF_8)
        val rest = stat.substring(stat.lastIndexOf(')') + 2)
        rest.split(' ').getOrNull(19)?.toLongOrNull()
    }.getOrNull()

    /** 把 owner 写进占位文件本体；写失败保留占位，gc 用 mtime 兜底（不擅自删）。 */
    fun writeClaimOwner(claim: File, owner: ClaimOwner = currentClaimOwner()): Boolean = runCatching {
        claim.writeText("pid=${owner.pid}\nstartedAtMs=${owner.startedAtMs}\nhost=${owner.host}\n", Charsets.UTF_8)
        true
    }.getOrDefault(false)

    /** 读 owner；格式不对／字段越界一律 null（当作 UNKNOWN，不再当「确认过期」）。 */
    fun readClaimOwner(claim: File): ClaimOwner? = runCatching {
        val fields = claim.readLines(Charsets.UTF_8).mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
        }.toMap()
        val pid = fields["pid"]?.toLong() ?: error("claim 无 pid")
        val started = fields["startedAtMs"]?.toLong() ?: error("claim 无启动时刻")
        val host = fields["host"]?.takeIf { it.isNotBlank() } ?: error("claim 无主机名")
        if (pid <= 0 || started < 0) error("claim owner 字段越界") else ClaimOwner(pid, started, host)
    }.getOrNull()

    /**
     * 1108 核心：活／死／未知三态。
     * - 主机名不同 ⇒ UNKNOWN（可能是另一台机器上的活进程，不许判死）；
     * - 同主机但 pid 不存在，或 pid 在但启动时刻对不上（pid 复用）⇒ GONE；
     * - 进程在但读不到启动时刻 ⇒ 保守当 ALIVE（宁可留残留，也不误删活 claim）。
     */
    fun claimOwnerState(owner: ClaimOwner): OwnerState {
        if (owner.pid <= 0 || owner.host.isBlank() || hostName() != owner.host) return OwnerState.UNKNOWN
        return claimOwnerStateViaJvm(owner) ?: claimOwnerStateViaProc(owner)
    }

    /** JVM（开发机/单测）：ProcessHandle 判活＋启动时刻比对；拿不到类 ⇒ null（交给 /proc 兜底）。 */
    private fun claimOwnerStateViaJvm(owner: ClaimOwner): OwnerState? = runCatching {
        val handle = ProcessHandle.of(owner.pid).orElse(null)
            ?: return@runCatching OwnerState.GONE
        val runningStart = runCatching {
            handle.info().startInstant().map { it.toEpochMilli() }.orElse(-1L)
        }.getOrDefault(-1L)
        when {
            owner.startedAtMs <= 0L || runningStart < 0L -> OwnerState.ALIVE
            runningStart == owner.startedAtMs -> OwnerState.ALIVE
            else -> OwnerState.GONE
        }
    }.getOrNull()

    /** Android：没有 ProcessHandle，用 /proc 判活；启动 token 对不上 ⇒ pid 已被复用 ⇒ GONE。 */
    private fun claimOwnerStateViaProc(owner: ClaimOwner): OwnerState {
        if (!File("/proc").isDirectory) return OwnerState.UNKNOWN
        if (!File("/proc/${owner.pid}").exists()) return OwnerState.GONE
        val runningToken = procStartToken(owner.pid) ?: return OwnerState.ALIVE
        return when {
            owner.startedAtMs <= 0L -> OwnerState.ALIVE
            owner.startedAtMs == runningToken -> OwnerState.ALIVE
            else -> OwnerState.GONE
        }
    }

    /** 阈值来源优先级：显式参数 ＞ 系统属性 ＞ 默认 10 分钟。 */
    fun claimGcMaxAgeMs(explicitMs: Long?): Long =
        explicitMs ?: (runCatching { System.getProperty(CLAIM_GC_PROPERTY)?.toLong() }.getOrNull()
            ?: DEFAULT_CLAIM_GC_MAX_AGE_MS)

    /**
     * 1108 过期判定：活 owner 永不删；owner 已退出（或 pid 被复用）才判过期；
     * 无 owner／跨主机只看 mtime 超没超 [maxAgeMs]（可配）。判据反向也成立：
     * 刚写的活 claim 即使 mtime 很旧也不删（R4）。
     */
    fun claimExpired(
        claim: File,
        maxAgeMs: Long = DEFAULT_CLAIM_GC_MAX_AGE_MS,
        nowMs: Long = Instant.now().toEpochMilli(),
    ): Boolean {
        if (!claim.isFile) return false
        val owner = readClaimOwner(claim)
        return when (owner?.let { claimOwnerState(it) } ?: OwnerState.UNKNOWN) {
            OwnerState.ALIVE -> false
            OwnerState.GONE -> true
            OwnerState.UNKNOWN -> maxAgeMs > 0 && nowMs - claim.lastModified() >= maxAgeMs
        }
    }

    /**
     * 同一章的**独占占位**路径（点号开头 ⇒ `novel_project.chapters` 不会把它当成一章）。
     *
     * 1094：写正文与补投影都先 `createNewFile()` 抢这一个文件，**抢到才动手**。
     * 这是「独占创建」，不是「先 `exists` 再写」——后者在两次调用之间有窗口，
     * 两路会同时认为自己抢到，最后互相覆盖。抢不到的那一路一律 `Rejected(concurrent)`。
     */
    fun claimFile(target: File): File = File(target.parentFile, ".${target.name}.novel-claim")

    /**
     * 唯一临时名：**单调时间戳（nanoTime）＋随机（UUID 前 12 位）＋进程号（pid）**。
     *
     * pid 取 **`android.os.Process.myPid()`**，不是 `java.lang.ProcessHandle`：
     * 后者 Android 里没有这个类，R8 在 release 收缩时直接报
     * 「Missing class java.lang.ProcessHandle」（build #2471/#2472 真因）；
     * 本仓单元测试开了 `unitTests.isReturnDefaultValues`，JVM 里 myPid() 返回 0（仍匹配
     * NovelWriteAtomicTest 的 `-\d+` 名形断言），真机返回真实 pid。
     *
     * 1094：旧名 `<章>.novel-tmp` 是固定的，两路（写真源／补镜像／两进程）会写同一个
     * tmp 互相截断；三样凑齐才算同一目录里不会撞。点号开头＋`.tmp` 结尾，
     * `novel_project.chapters` 两道过滤都把它排除（残留也不冒充章节）。
     */
    fun uniqueTmp(target: File): File {
        val stamp = System.nanoTime()
        val random = UUID.randomUUID().toString().replace("-", "").take(12)
        val pid = runCatching { android.os.Process.myPid() }.getOrDefault(0)
        return File(target.parentFile, ".${target.name}.novel-tmp-$stamp-$random-$pid.tmp")
    }

    /** 两个文件字节完全相同？（补投影幂等判定：一样就一个字节都不动。） */
    fun sameBytes(a: File, b: File): Boolean = runCatching {
        if (!a.isFile || !b.isFile) return false
        a.readBytes().contentEquals(b.readBytes())
    }.getOrDefault(false)

    /**
     * 真源 → 镜像的**投影**（唯一实现：只在真源落盘成功之后调一次）。
     *
     * 为什么是复制而不是「让镜像读真源」：`小说/<书名>/正文/` 是既有小说工具
     * （`novel_project` / `novel_continue`）唯一认的位置，它们不认 `作品/`；映射表若只写在
     * 本文件却让读者各自去猜，等于把「一处映射」变成「一处映射＋三处解释」。
     * 所以：写一次真源，投影一次镜像，读者照旧读镜像。
     *
     * 投影失败**不吞**：返回 false，调用方在回执里说清楚（正文已落真源、镜像没落）。
     * 1094：tmp 走 [uniqueTmp]，失败也清自己那件（不把半截残片留给下一次）。
     */
    fun project(source: File, mirror: File): Boolean {
        val tmp = uniqueTmp(mirror)
        return try {
            mirror.parentFile?.mkdirs()
            source.copyTo(tmp, overwrite = true)
            if (!tmp.renameTo(mirror)) {
                tmp.copyTo(mirror, overwrite = true)
            }
            true
        } catch (t: Throwable) {
            false
        } finally {
            runCatching { tmp.delete() }
        }
    }

    /**
     * 通用写工具（`write_file` / `edit_file`）的**拒写判定**（纯函数、零 IO，JVM 直测）。
     *
     * 三种命中：
     * 1. `小说/<书名>/正文/<章>.md` 与 `作品/<书名>/正文/<章>.md` ⇒ [BODY_REJECT_PREFIX]（正文只许专用入口，
     *    真源那一侧同样拒 —— 不然「绕过门禁写真源」就是一条比镜像更近的后门）；
     * 2. `小说/<书名>/大纲.md`、`小说/<书名>/章纲/<章>.md` ⇒ [MIRROR_REJECT_PREFIX]（镜像只读）；
     * 3. 其余（`book.json`、`角色/`、`关系/`、`时间线/`、`批注/`、`作品/<书名>/章纲/<章>.md`）放行。
     *
     * 判据口径与 [PersonaGuard] 一致：先归一成段序列再**逐段精确比对**，不用字符串前缀
     * （`小说2/`、`./作品/`、`a/../`、反斜杠、绝对路径这些变体都要判得一样）。
     */
    fun writeBlocked(root: File, relPath: String): String? {
        val hit = locate(root, relPath) ?: return null
        return when {
            // 正文两头都拒：真源侧是「绕过门禁」，镜像侧是「写镜像」。
            hit.asset == Asset.BODY -> BODY_REJECT_PREFIX + hit.shown
            hit.isSource -> null
            else -> MIRROR_REJECT_PREFIX + hit.shown
        }
    }

    // ── 1091：move_path / delete_path / copy_path 的正文封口 ──────────────────
    //  1076 只拦了 write_file/edit_file ⇒ 删、改名、复制仍能绕过 579 门禁动正文。
    //  三件判定与写侧共用同一张映射表（[locate]），不另写第二套路径规则；
    //  话术与写侧分开（删除最危险，拒时指设置页/显式确认）。判定返回非 null ⇒ 工具回
    //  ToolOutcome.Rejected ⇒ 管线自动记一笔工具失败审计（与 1076 同一记账通道）。

    /** move_path 撞正文的话术：源或目标任一命中都算（搬走＝章节序被毁，搬进＝绕门禁写）。 */
    const val BODY_MOVE_PREFIX =
        "小说正文不许搬动或改名（搬走＝按文件名排序的章节序被毁，搬进＝绕过 novel_chapter_write 门禁的写入）："

    /** delete_path 撞正文的话术：删除最危险 ⇒ 拒时指设置页/显式确认（派工单口径原句）。 */
    const val BODY_DELETE_PREFIX = "正文删除请走设置页/显式确认，工具不删小说正文："

    /** copy_path 复制**进**正文的话术；复制**出**正文（导出备份）不拦——见 [copyBlocked]。 */
    const val BODY_COPY_IN_PREFIX = "不许把文件复制进小说正文（复制进正文＝绕过 novel_chapter_write 门禁的写入）："

    /** move_path 的拒写判定：from 与 to **任一**命中正文 ⇒ 拒（批量入口逐项调单件，自动覆盖）。 */
    fun moveBlocked(root: File, relPath: String): String? =
        locate(root, relPath)?.takeIf { it.asset == Asset.BODY }?.let { BODY_MOVE_PREFIX + it.shown }

    /** delete_path 的拒写判定：命中正文 ⇒ 拒（正文删除不许走工具）。 */
    fun deleteBlocked(root: File, relPath: String): String? =
        locate(root, relPath)?.takeIf { it.asset == Asset.BODY }?.let { BODY_DELETE_PREFIX + it.shown }

    /**
     * copy_path 的拒写判定：**只看目标这一条路径**——目标命中正文 ⇒ 拒。
     *
     * 为什么源不参与判定：复制出正文（把 `正文/001.md` 复制到 `导出/`）是导出备份，
     * 源原地不动、正文一个字节没变，拦它等于把「备份自己的书」堵死（V2 变异专抓）。
     * 「复制整本书目录」同理放行——目标不在正文下，落点在正文之外。
     */
    fun copyBlocked(root: File, relPath: String): String? =
        locate(root, relPath)?.takeIf { it.asset == Asset.BODY }?.let { BODY_COPY_IN_PREFIX + it.shown }

    /** [locate] 的结论：是否真源侧、给人看的工作区相对路径、认出的资产。 */
    private data class Hit(val isSource: Boolean, val shown: String, val asset: Asset)

    /**
     * 归一一条路径在映射表上的落点；不在 `小说/`、`作品/` 下，或认不出资产段 ⇒ null。
     * 与 [PersonaGuard] 同口径：先归一成段序列再**逐段精确比对**（`./`、`a/../`、反斜杠、
     * 绝对路径这些变体判得一样）。
     */
    private fun locate(root: File, relPath: String): Hit? {
        val raw = relPath.trim()
        if (raw.isEmpty()) return null
        val segs = PersonaGuard.normalize(raw) ?: return null
        if (segs.isEmpty()) return null
        val rootAt = segs.indexOfFirst { it == MIRROR_ROOT || it == SOURCE_ROOT }
        if (rootAt < 0) return null
        val after = segs.subList(rootAt + 1, segs.size)
        val asset = assetAt(after) ?: return null
        // 话术里给**工作区相对路径**：管线的 path 已被解析成绝对路径，直接印出去会顶满
        // 工具失败审计的 160 字上限（`ERROR_EVIDENCE_CHARS`），把「哪个路径」截掉一半。
        val shown = FilePaths.display(root, if (File(raw).isAbsolute) File(raw) else File(root, raw))
        return Hit(segs[rootAt] == SOURCE_ROOT, shown, asset.second)
    }

    /** 在 `<书名>/…` 或省略书名的 `…` 里认出资产段；返回（位置，资产）。 */
    private fun assetAt(after: List<String>): Pair<Int, Asset>? {
        if (after.isEmpty()) return null
        for (i in 0..minOf(1, after.lastIndex)) {
            val asset = Asset.entries.firstOrNull { it.dirName == after[i] } ?: continue
            return i to asset
        }
        return null
    }

    /** 正文文件名的规范形：三位章号 ＋ `.md`（唯一生成处是 [chapterName]）。 */
    private val CANONICAL_BODY_NAME = Regex("""^\d{3}\.md$""")

    /**
     * 1091③：旧命名正文的**只读迁移清单**（`第001章-标题.md` 等非规范形）。
     *
     * 硬规矩：**只扫描、只列出，不执行**——改名/搬动由人拍板；模型「顺手迁移」就是
     * V3 变异，判据红（调用方 `novel_project` 的判据会核对清单里的文件调用后原样还在）。
     * 扫描范围：真源 `作品/<书名>/正文/` 与镜像 `小说/<书名>/正文/`（都不存在 ⇒ 空清单）；
     * 顺序稳定（真源在前、按文件名排序）；隐藏与临时文件不进清单。
     */
    fun legacyBodyList(root: File, book: String): List<String> {
        val out = mutableListOf<String>()
        for (dir in listOf(sourceDir(root, book), mirrorDir(root, book))) {
            val body = File(dir, Asset.BODY.dirName)
            if (!body.isDirectory) continue
            // 765：列举换单条目容错——坏名/属性失败条目跳过，清单照出（不因一个坏文件全挂）。
            ScanTolerance.listTolerant(body).entries
                .filter { f -> f.isFile && !f.name.startsWith(".") && !f.name.endsWith(".tmp") }
                .filter { f -> !CANONICAL_BODY_NAME.matches(f.name) }
                .mapNotNull { f -> FilePaths.display(root, f) }
                .forEach { out += it }
        }
        return out
    }
}
