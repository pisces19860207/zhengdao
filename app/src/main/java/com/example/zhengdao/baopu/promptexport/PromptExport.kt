// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第四百五十九批 · 提示词**导出口**（让「注入生效没有」可验）。
//
// 为什么要这一件：436-A 交付时自述「本仓没有导出提示词的运行时设施」，它的核心判据
// （注入是否生效）至今只能靠 JVM 离线渲染去猜；此后任何 prompt 层改动都没有验收手段。
// 本文件只补这个「可验性」——**只读复制**，一个字节都不改提示词内容与拼装顺序。
//
// 四条边界（派工单 §一边界）：
// 1. **只读复制**：`RunEngine` 在 system 段拼好之后把它递进来，这里只做「洗 → 截 → 写」；
//    返回 Boolean，没有任何回写通道（也不可能改 String）。
// 2. **聊天正文不导出**：函数的入参里**根本没有** user／history——正文在结构上进不来，
//    不是靠"我记得别写"这种口头约束。
// 3. **一次一份**：目录里固定两个文件（`last-system.txt` / `last-system.meta.txt`），
//    每轮覆盖写，不追加、不按时间堆文件（防爆盘）。
// 4. **开关缺省 = 构建类型**：debug 默认开、release 默认关；SP `zhengdao-inspect/prompt_export`
//    一旦被显式写过，就以 SP 为准（debug 下也能关掉，release 下也能开）。
//
// 第一千三百批 · 补 **user 段**（发版门③的前置）：459 只抄 system 段，而 1299 真机实证
// 九个注入行头（[身体]…[外观]＋[神经读数]）由 738 拼在**本轮用户消息**末尾 ⇒ 导出件结构上
// 看不到它们，被误读成「没进请求」。本批只补导出的另一半：新增 [USER_FILE]（user 段原文）与
// [STRUCTURE_FILE]（结构说明）。**三个边界一个字不动**：① 改的是导出，不是 738 拼装／请求体；
// ② 459 既有 `capture`／`captureTo`／`promptTap` 签名与行为逐字保留（既有测试锚点不破）；
// ③ 脱敏只洗 Key/token 形态，方括号注入行结构原样保留。
//
// 落盘位置用 `cacheDir/prompt-export/`：debug 包可以 `adb exec-out run-as <包名> cat …` 取；
// cacheDir 由系统在空间紧张时清理，属于「诊断产物」该待的地方（不占 filesDir 的备份配额）。
//
// 第一千三百二十七批 · **隐私边界**：诊断件里躺着用户的原话，光有「调试手段」不够——
// ① 设置页给可见开关与当前状态（开/关＋上次捕获时间），不再只能靠 adb 改 SP；
// ② 给「清除诊断件」入口，一键删掉上一轮的五份文件（并清内存缓存，防止再导出复活）；
// ③ 脱敏覆盖 deepseek / openai 兼容 / anthropic / custom 四家 Key 形态；
// ④ 默认策略照旧写明：Debug 默认开（可一键关）、Release 默认关。
// **捕获内容结构一个字不动**：五份文件、每轮覆盖、user 段九个行头原样（1300 判据继续咬）。
package com.example.zhengdao.baopu.promptexport

import android.content.Context
import androidx.core.content.edit
import com.example.zhengdao.BuildConfig
import com.example.zhengdao.baopu.CriteriaPitPack
import com.example.zhengdao.baopu.TokenEstimator
import com.example.zhengdao.core.TimeFormats
import java.io.File

/** 洗过一次的文本 ＋ 命中次数（命中次数进元信息，让「导出的不是原文」这件事可见）。 */
internal data class Scrubbed(val text: String, val hits: Int)

/** 截断结果（[truncated] 为真时 [body] 末尾带着「已截断」标记）。 */
internal data class Clipped(val body: String, val truncated: Boolean)

/** 注入包的回执（436-A 的运行时包：版本号与条数，判据②要能在元信息里看到）。 */
internal data class PackFacts(
    val version: Int,
    val criteriaCount: Int,
    val pitCount: Int,
    val criteriaVersion: String,
)

/**
 * 1327：诊断件的**当前状态**（设置页要能看见的那三件）。
 *
 * @param enabled 现该不该捕获（SP 显式值优先，没写过才落到构建类型缺省）
 * @param lastCaptureMs 诊断件最后一次落盘时间；目录空／从没捕获过为 null
 * @param files 目录里现有的诊断件份数（正常 0 或 5）
 */
internal data class ExportStatus(
    val enabled: Boolean,
    val lastCaptureMs: Long?,
    val files: Int,
)

/** 元信息的输入（纯数据，没有时钟也没有文件——时间由调用方给）。 */
internal data class ExportFacts(
    val atMs: Long,
    val modelId: String,
    val channelId: String,
    val protocol: String,
    val chars: Int,
    val outChars: Int,
    val truncated: Boolean,
    val tokens: Int,
    val scrubHits: Int,
    val pack: PackFacts,
)

/**
 * 提示词导出口（只读复制 system 段）。
 *
 * 全部判据都是纯函数（[scrub]／[clip]／[metaOf]／[enabled]），只有 [capture]／[exportLast]
 * 两处碰 Context 与磁盘——JVM 单测因此能直接验判据，不必起 Android 环境。
 */
internal object PromptExport {

    /** 落盘目录名（`cacheDir/prompt-export/`）。 */
    const val DIR_NAME = "prompt-export"

    /** system 段正文（每次请求覆盖）。 */
    const val SYSTEM_FILE = "last-system.txt"

    /** 元信息（时间／模型／token 估算／注入包版本与条数／脱敏命中）。 */
    const val META_FILE = "last-system.meta.txt"

    /** 1300：user 段正文（本轮用户消息，九个注入行头挂在这一段末尾）。 */
    const val USER_FILE = "last-user.txt"

    /** 1300：user 段元信息（字符数／脱敏命中／截断状态，与 system 元信息同口径）。 */
    const val USER_META_FILE = "last-user.meta.txt"

    /** 1300：导出件结构说明（哪段 system、哪段 user、注入行在哪段）。固定文本，一次写好。 */
    const val STRUCTURE_FILE = "STRUCTURE.txt"

    /** 开关的 SP 文件与键（项目惯例：`zhengdao-*` 一个用途一个文件）。 */
    const val SWITCH_FILE = "zhengdao-inspect"
    const val SWITCH_KEY = "prompt_export"

    /**
     * 正文上限（字符）。真实首轮 system 约 1.7 万字符（436-A 实测 16,984 B），
     * 3.2 万字符足够放下两倍还有余；超了截断并标「已截断」——导出是诊断件，
     * 不是备份，不许把磁盘写爆。
     */
    const val MAX_CHARS = 32_768

    /** 诊断件的五份文件（清除键只认这五份；顺序与结构说明一致）。 */
    val FILES: List<String> = listOf(SYSTEM_FILE, META_FILE, USER_FILE, USER_META_FILE, STRUCTURE_FILE)

    /**
     * 疑似密钥的洗法（1327 起覆盖四家通道的 Key 形态；顺序有意义：先整键、再头名、最后通用长串）。
     *
     * · **deepseek**：`sk-` ＋ 32 位十六进制/字母数字 —— 第 ① 条。
     * · **openai 兼容**：`sk-proj-…`／`sk-svcacct-…`／`sk-admin-…`／`sk-or-v1-…` —— 同第 ① 条
     *   （`-` 与 `_` 都在字符集里）。
     * · **anthropic**：`sk-ant-api03-…` —— 同第 ① 条；另有第 ③ 条 `x-api-key:` 头名兜底。
     * · **custom**：各家网关的任意长串 —— 带头名（`x-api-key`／`api_key`／`access_token`／
     *   `secret_key`／`client_secret`／`authorization`，第 ③ 条）、URL 查询参数 `?key=`（第 ④ 条）、
     *   JWT（第 ⑤ 条）、长 hex（第 ⑥ 条）、长 base64（第 ⑦ 条）各有一条。
     *
     * 为什么头名规则保留头名：`x-api-key: ***` 比孤零零一个 `***` 更能让人看出「这里原本有把 Key」，
     * 也才能让「脱敏命中了几处」这个读数说得清。替换串里的 `$1` 是分组引用（不是字面量）。
     *
     * `internal`（不是 private）**只为判据可注入**：外部变异/单测要能撤掉某一家规则，证明它会漏。
     */
    internal val RULES: List<Pair<Regex, String>> = listOf(
        // ① sk- 家族：deepseek / openai 兼容（含 sk-proj-、sk-svcacct-、sk-admin-、sk-or-v1-）/ anthropic
        Regex("""\bsk-[A-Za-z0-9_\-]{6,}""") to "***",
        // ② 标准 Bearer 头
        Regex("""(?i)\bbearer\s+[A-Za-z0-9._\-+/=]{8,}""") to "Bearer ***",
        // ③ custom：带 Key 头名的任意长串（Anthropic 的 x-api-key 也走这条兜底）
        Regex(
            """(?i)\b(x-api-key|x-goog-api-key|api[-_]?key|access[-_]?token|auth[-_]?token|""" +
                """secret[-_]?key|client[-_]?secret|authorization)\b(\s*[:=]\s*)["']?[A-Za-z0-9._\-+/=]{8,}["']?""",
        ) to "\$1\$2***",
        // ④ custom：URL 查询参数里的 key/token（网关把 Key 拼在地址上的形态）
        Regex("""(?i)([?&](?:key|api_key|apikey|token)=)[A-Za-z0-9._\-+/=]{8,}""") to "\$1***",
        // ⑤ custom：JWT（三段点分 base64url）
        Regex("""\beyJ[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}\.[A-Za-z0-9_\-]{8,}""") to "***",
        // ⑥ 通用长 hex（≥32）
        Regex("""[0-9a-fA-F]{32,}""") to "***",
        // ⑦ 通用长 base64（≥40）
        Regex("""[A-Za-z0-9+/]{40,}={0,2}""") to "***",
    )

    /** 上次捕获到的（**已洗、已截**）正文与元信息——「导出上一次」的触发拿的就是这一份。 */
    @Volatile
    private var lastBody: String? = null

    @Volatile
    private var lastMeta: String? = null

    /** 1300：上次捕获到的 user 段正文与元信息（与 system 分开缓存，互不覆盖）。 */
    @Volatile
    private var lastUserBody: String? = null

    @Volatile
    private var lastUserMeta: String? = null

    // ── 纯判据（零 Context、零磁盘、零时钟）────────────────────────────

    /**
     * 开关缺省值：只认构建类型（判据⑤「release 默认不导出」就是这一行）。
     *
     * 单独抽成函数是为了让单测能直接钉「devMode=false ⇒ 关」，不必造 Android 环境。
     */
    fun defaultOn(devMode: Boolean): Boolean = devMode

    /**
     * 现该不该导出：SP 显式写过就以 SP 为准，没写过才落到 [defaultOn]。
     *
     * 为什么不是 `devMode || prefOn`（84 批自检闸那种并联）：派工单要的是「debug 默认**开**、
     * release 默认**关**」——并联会让 release 永远关、debug 永远开，两头都拨不动。
     */
    fun enabled(devMode: Boolean, pref: Boolean?): Boolean = pref ?: defaultOn(devMode)

    /** 洗疑似密钥：只替换、不删除——命中处一律变 `***`，让人一眼看出这里被洗过。 */
    fun scrub(raw: String): Scrubbed = scrubWith(RULES, raw)

    /**
     * 1327：可注入规则的洗法（JVM 判据用：撤掉某一家规则必须能证明那一家的串会漏）。
     * 生产路径只走 [scrub]（规则表只有 [RULES] 一份）。
     *
     * 替换串按 `Regex.replace` 的分组引用语义解释：`***` 无 `$` ⇒ 字面量；`$1$2***` ⇒ 保留头名。
     */
    fun scrubWith(rules: List<Pair<Regex, String>>, raw: String): Scrubbed {
        var out = raw
        var hits = 0
        for ((re, replacement) in rules) {
            val found = re.findAll(out).count()
            if (found > 0) {
                hits += found
                out = re.replace(out, replacement)
            }
        }
        return Scrubbed(out, hits)
    }

    /** 截断到 [MAX_CHARS]；不切断代理对（surrogate pair），超了在末尾标「已截断」。 */
    fun clip(raw: String): Clipped {
        if (raw.length <= MAX_CHARS) return Clipped(raw, false)
        var end = MAX_CHARS
        if (Character.isHighSurrogate(raw[end - 1])) end -= 1
        val mark = "\n\n[已截断：原文 ${raw.length} 字符，只保留前 $end 字符]"
        return Clipped(raw.substring(0, end) + mark, true)
    }

    /** 元信息正文（KV 行；`adb pull` 下来直接看得懂，也能 grep 模型 id 与注入包版本）。 */
    fun metaOf(f: ExportFacts): String = buildString {
        appendLine("# 459 · 一次真实请求的 system 段（只读复制，不改提示词内容与拼装顺序）")
        appendLine("时间: ${TimeFormats.isoSeconds(f.atMs)}")
        appendLine("模型: ${f.modelId}")
        appendLine("通道: ${f.channelId}")
        appendLine("协议: ${f.protocol}")
        val state = if (f.truncated) "已截断" else "未截断"
        appendLine("system: ${f.chars} 字符（脱敏后）· 导出 ${f.outChars} 字符 · $state")
        appendLine("token 估算: ${f.tokens}（TokenEstimator 定版口径：中文按字、ASCII÷4，×1.15）")
        appendLine("注入包: 版本 v${f.pack.version} · ${countLine(f.pack)}")
        append("脱敏: ${f.scrubHits} 处")
    }

    /**
     * 1300：导出件结构说明（判据③）。固定文本，逐字说明哪段 system、哪段 user、
     * 九个注入行头在哪一段——让「看不到」不再被误读成「没有」。
     *
     * 九个行头照抄 1299 的十一行对照（派工单唯一真相源），顺序一致，不重排不增删：
     * [神经读数]／[身体]／[状态]／[词档]／[比例]／[下体形状]／[体毛]／[外观读数]／[外观]。
     */
    val NINE_HEADS: List<String> = listOf(
        "[神经读数]", "[身体]", "[状态]", "[词档]", "[比例]",
        "[下体形状]", "[体毛]", "[外观读数]", "[外观]",
    )

    /** 结构说明正文（纯函数、无入参、恒定文本，判据可逐行钉）。 */
    fun structureText(): String = buildString {
        appendLine("# 1300 · 提示词导出件结构说明（发版门③ 取证口）")
        appendLine("一次请求 = system 段 ＋ user 段；本目录五个文件，一次写齐、每轮覆盖：")
        appendLine("")
        appendLine("【system 段】$SYSTEM_FILE —— 拼好的 system 原文（人设/硬事实/规矩与坑账/运行时包）。")
        appendLine("             $META_FILE —— 该段的元信息（时间/模型/通道/协议/token/注入包版本条数/脱敏命中）。")
        appendLine("【user 段】  $USER_FILE —— 本轮用户消息原文；738 拼的注入行挂在这一段末尾。")
        appendLine("             $USER_META_FILE —— 该段的元信息（字符数/脱敏命中/截断状态）。")
        appendLine("")
        appendLine("【注入行在哪段】user 段（$USER_FILE），不在 system 段。九个行头（1299 十一行对照原序）：")
        NINE_HEADS.forEachIndexed { i, head ->
            appendLine("  ${i + 1}. $head —— 有则逐字抄；取不到读数按注入层口径写 absent，同样抄（不省略）。")
        }
        appendLine("")
        appendLine("【脱敏】Key/token 形态（sk-/Bearer/长 hex/长 base64）洗成 ***；方括号注入行结构原样保留。")
        appendLine("【只读】导出件是调试自证副本，不回写提示词、不改请求体、不改 738 拼装。")
    }

    /** 判据②那半句：判据条数与坑账条数（取不到时如实写「未知」，不写 0 冒充）。 */
    private fun countLine(p: PackFacts): String {
        val criteria = if (p.criteriaCount < 0) "未知" else "${p.criteriaCount} 条"
        val pits = if (p.pitCount < 0) "未知" else "${p.pitCount} 条"
        return "判据 $criteria · 坑账 $pits（判据表序：${p.criteriaVersion}）"
    }

    // ── 文件面（JVM 可测：只收 File，不收 Context）───────────────────

    /** 落盘目录（`cacheDir/prompt-export/`）。 */
    fun dirOf(ctx: Context): File = File(ctx.applicationContext.cacheDir, DIR_NAME)

    /** 现读开关；没写过（`contains` 为假）返回 null ⇒ 走 [defaultOn]。读不到也返回 null。 */
    fun prefOf(ctx: Context): Boolean? = runCatching {
        val sp = ctx.applicationContext.getSharedPreferences(SWITCH_FILE, Context.MODE_PRIVATE)
        if (sp.contains(SWITCH_KEY)) sp.getBoolean(SWITCH_KEY, false) else null
    }.getOrNull()

    /**
     * 1327：设置页的**唯一写入口**——把可见开关落到 SP（显式值，从此优先于构建类型缺省）。
     *
     * 写失败返回 false、不抛：设置页不该因为一个诊断开关把整页弄崩。
     * @return true ＝ 写进去了（设置页据此决定要不要回读）
     */
    fun setEnabled(ctx: Context, on: Boolean): Boolean = runCatching {
        ctx.applicationContext.getSharedPreferences(SWITCH_FILE, Context.MODE_PRIVATE)
            .edit { putBoolean(SWITCH_KEY, on) }
        true
    }.getOrDefault(false)

    /** 当前该不该导（生产口径：devMode 取 `BuildConfig.DEBUG`）。 */
    fun enabledNow(ctx: Context, devMode: Boolean = BuildConfig.DEBUG): Boolean =
        enabled(devMode, prefOf(ctx))

    /**
     * 1327：诊断件当前状态（设置页的「开/关＋上次捕获时间」）。
     *
     * 只认 [FILES] 这五份（与清除键同一张表）；`lastCaptureMs` 取它们的最后修改时间——
     * 捕获每轮覆盖，所以这就是「上一轮什么时候写的」。从没捕获过 ⇒ null，不编一个假时间。
     */
    fun statusOf(dir: File, devMode: Boolean, pref: Boolean?): ExportStatus {
        val present = if (dir.isDirectory) {
            dir.listFiles().orEmpty().filter { it.isFile && it.name in FILES }
        } else {
            emptyList()
        }
        val last = present.maxOfOrNull { it.lastModified() }
        return ExportStatus(enabled = enabled(devMode, pref), lastCaptureMs = last, files = present.size)
    }

    /** 生产口径的状态（devMode 缺省取 `BuildConfig.DEBUG`）。 */
    fun statusNow(ctx: Context, devMode: Boolean = BuildConfig.DEBUG): ExportStatus =
        statusOf(dirOf(ctx), devMode, prefOf(ctx))

    /**
     * 1327：清除上一轮诊断件（设置页的「清除」按钮）。返回实际删掉的份数（0–5）。
     *
     * **必须同时清内存缓存**：否则清完再点一次「导出上一次」，上一轮原话会从 [lastBody] 复活。
     * 只删 [FILES] 这五份，不递归、不碰目录里的别的东西。
     */
    @Synchronized
    fun clearTo(dir: File): Int {
        lastBody = null
        lastMeta = null
        lastUserBody = null
        lastUserMeta = null
        if (!dir.isDirectory) return 0
        return FILES.count { File(dir, it).delete() }
    }

    /** [clearTo] 的 Context 面（设置页直接调这个）。 */
    fun clear(ctx: Context): Int = clearTo(dirOf(ctx))

    /**
     * 写两份文件（覆盖）。返回 true 表示两份都写成了。
     *
     * 只收 [File] 是为了 JVM 单测能直接给临时目录——Context 只在 [capture] 那一层出现。
     */
    fun writeTo(dir: File, body: String, meta: String): Boolean = runCatching {
        if (!dir.isDirectory && !dir.mkdirs()) return false
        File(dir, SYSTEM_FILE).writeText(body, Charsets.UTF_8)
        File(dir, META_FILE).writeText(meta, Charsets.UTF_8)
        true
    }.getOrDefault(false)

    /**
     * 1300：写 user 段两份 + 结构说明（判据③）。[writeTo] 一个字不改——459 的既有语义
     * （「关着一个字节都不写」、缓存不被污染）保持原样；user 段走这条独立的文件面。
     * 结构说明是固定文本，每次随 user 段一起落，保证「有 user 段就有结构说明」。
     */
    fun writeUserTo(dir: File, body: String, meta: String): Boolean = runCatching {
        if (!dir.isDirectory && !dir.mkdirs()) return false
        File(dir, USER_FILE).writeText(body, Charsets.UTF_8)
        File(dir, USER_META_FILE).writeText(meta, Charsets.UTF_8)
        File(dir, STRUCTURE_FILE).writeText(structureText(), Charsets.UTF_8)
        true
    }.getOrDefault(false)

    /**
     * 捕获一次真实请求的 system 段（`RunEngine` 发请求前调；改不了请求，只抄一份）。
     *
     * @param systemText 已拼好的 system 段原文（调用方一个字都不许改）
     * @return true ＝ 写了盘；false ＝ 开关关着或写盘失败（失败会留日志，由调用方记）
     */
    fun capture(
        ctx: Context,
        systemText: String,
        modelId: String,
        channelId: String,
        protocol: String,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = captureTo(
        dir = dirOf(ctx),
        systemText = systemText,
        modelId = modelId,
        channelId = channelId,
        protocol = protocol,
        on = enabledNow(ctx),
        nowMs = nowMs,
    )

    /**
     * [capture] 的文件面（JVM 可测）：[on] 为假 ⇒ 一个字节都不写，也不留「上一次」缓存。
     *
     * 把开关判定收成一个布尔入参，是为了让「关着就不导」这条判据有测试能咬住——
     * 只有在 false 分支真的早退，判据⑤才不是一句口号。
     */
    @Synchronized
    fun captureTo(
        dir: File,
        systemText: String,
        modelId: String,
        channelId: String,
        protocol: String,
        on: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (!on) return false
        val (body, meta) = prepare(systemText, modelId, channelId, protocol, nowMs)
        lastBody = body
        lastMeta = meta
        return writeTo(dir, body, meta)
    }

    // ── 1300：user 段（本轮用户消息，含九个注入行头）────────────────────

    /**
     * user 段元信息（KV 行）。与 [metaOf] 同口径但不冒充：user 段没有「注入包版本」那一栏
     * （那是 system 运行时包的事），只有字符数／脱敏命中／截断状态——判据不要求它也报模型 id。
     */
    fun userMetaOf(chars: Int, outChars: Int, truncated: Boolean, scrubHits: Int): String = buildString {
        appendLine("# 1300 · 本轮 user 段（本轮用户消息；738 注入行挂在这一段末尾）")
        appendLine("user: $chars 字符（脱敏后）· 导出 $outChars 字符 · ${if (truncated) "已截断" else "未截断"}")
        append("脱敏: $scrubHits 处（Key/token 形态；方括号注入行结构不脱）")
    }

    /**
     * 1300：捕获本轮 user 段原文（与 [capture] 平行的一条路，互不覆盖缓存）。
     * @param userText 已拼好的本轮用户消息原文（调用方一个字都不许改）
     */
    fun captureUser(
        ctx: Context,
        userText: String,
        modelId: String,
        channelId: String,
        protocol: String,
    ): Boolean = captureUserTo(
        dir = dirOf(ctx),
        userText = userText,
        modelId = modelId,
        channelId = channelId,
        protocol = protocol,
        on = enabledNow(ctx),
    )

    /** [captureUser] 的文件面（JVM 可测）：[on] 为假 ⇒ 一个字节都不写。 */
    @Synchronized
    fun captureUserTo(
        dir: File,
        userText: String,
        modelId: String,
        channelId: String,
        protocol: String,
        on: Boolean,
    ): Boolean {
        if (!on) return false
        val scrubbed = scrub(userText)
        val clipped = clip(scrubbed.text)
        val meta = userMetaOf(
            chars = scrubbed.text.length,
            outChars = clipped.body.length,
            truncated = clipped.truncated,
            scrubHits = scrubbed.hits,
        )
        lastUserBody = clipped.body
        lastUserMeta = meta
        return writeUserTo(dir, clipped.body, meta)
    }

    /** 洗 → 截 → 算元信息（[capture] 与「导出上一次」共用同一份口径）。 */
    private fun prepare(
        systemText: String,
        modelId: String,
        channelId: String,
        protocol: String,
        nowMs: Long,
    ): Pair<String, String> {
        val scrubbed = scrub(systemText)
        val clipped = clip(scrubbed.text)
        val facts = ExportFacts(
            atMs = nowMs,
            modelId = modelId,
            channelId = channelId,
            protocol = protocol,
            chars = scrubbed.text.length,
            outChars = clipped.body.length,
            truncated = clipped.truncated,
            tokens = TokenEstimator.estimate(clipped.body),
            scrubHits = scrubbed.hits,
            pack = packFacts(),
        )
        return clipped.body to metaOf(facts)
    }

    /** 436-A 的运行时包回执：版本 ＋ 判据条数 ＋ 坑账条数（读盘失败如实写「未知」）。 */
    private fun packFacts(): PackFacts {
        val snap = runCatching { CriteriaPitPack.snapshot() }.getOrNull()
        return PackFacts(
            version = CriteriaPitPack.VERSION,
            criteriaCount = snap?.criteria?.size ?: -1,
            pitCount = snap?.pitTotal ?: -1,
            criteriaVersion = snap?.criteriaVersion ?: "取不到（读盘失败）",
        )
    }

    /**
     * 「导出上一次」的触发：把最近一次捕获的那份**再落一次盘**。
     *
     * 语义照实说：本进程还没跑过任何一轮请求时返回 null（没有「上一次」可导）——
     * 不许拿磁盘上的旧文件冒充新捕获。
     */
    fun exportLast(ctx: Context): String? = exportLastTo(dirOf(ctx))

    /** [exportLast] 的文件面（JVM 可测）：没有缓存 ⇒ null。 */
    @Synchronized
    fun exportLastTo(dir: File): String? {
        val body = lastBody ?: return null
        val meta = lastMeta ?: return null
        if (!writeTo(dir, body, meta)) return null
        // 1300：若本进程也捕获过 user 段，一并重落（system 路径仍是返回契约，459 不变）。
        val ub = lastUserBody
        val um = lastUserMeta
        if (ub != null && um != null) writeUserTo(dir, ub, um)
        return File(dir, SYSTEM_FILE).absolutePath
    }

    /** 测试专用：清掉「上一次」缓存（谁用谁还）。 */
    @Synchronized
    fun resetForTest() {
        lastBody = null
        lastMeta = null
        lastUserBody = null
        lastUserMeta = null
    }
}
