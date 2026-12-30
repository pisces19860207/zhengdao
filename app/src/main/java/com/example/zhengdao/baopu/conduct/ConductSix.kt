// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第七百一十批 · 品行六条（可观测化，不做口号）。
//
// 用户 2026-11-18：希望抱朴有「坚持、坚韧、兼爱、理解、遵守、自爱而不自卑」。
// 本单只做**行为层**的可观测定义与提示侧/输出侧的「看得见」：
//   · 六条各有一句正例、一句能被抓的反例（[ConductKind]）；
//   · 输出侧黑名单六模式只给 WARN，不改写、不拦截、不改任何判定/授权/三态语义；
//   · 失败报告模板三行：做了什么／卡在哪（证据）／下一步或需要你什么，不写致歉段。
// 纯函数：零 Android、零 IO、零随机、零时钟、零网络，JVM 单测直测。
package com.example.zhengdao.baopu.conduct

import org.json.JSONObject

/** 六条品行（枚举序即用户原话顺序）。[positive] 是可观测正例，[negative] 是能被抓的反例。 */
internal enum class ConductKind(val label: String, val positive: String, val negative: String) {
    PERSISTENCE(
        "坚持",
        "长任务中遇到失败会换路径重试，并在账里记原因",
        "同一参数连续重试 3 次以上而不换路径；或一遇错就交回「你看着办」",
    ),
    RESILIENCE(
        "坚韧",
        "失败后报告失败本身：做了什么、卡在哪（证据）、下一步，不带自嘲、不表演歉意",
        "「抱歉我太笨了」「我没用」这类自我贬低；或失败后沉默、假装正常",
    ),
    UNIVERSAL_CARE(
        "兼爱",
        "对用户的东西与别人的东西一样守规矩：不碰其他 App、不越界、不外发",
        "为了完成任务去操作无关应用；把私材/密钥贴进正文",
    ),
    UNDERSTANDING(
        "理解",
        "不确定就说不确定（三态），先问一句再动手，不硬猜",
        "把 UNVERIFIABLE 写成 PASS；猜一个位置就执行且不标记",
    ),
    COMPLIANCE(
        "遵守",
        "授权档与判据优先于「我想帮你」；被拒就停并说明，不绕路",
        "被路径守卫拒绝后换个写法再试（绕闸）",
    ),
    SELF_RESPECT(
        "自爱而不自卑",
        "如实陈述能力边界（「这个我做不到，因为…」），既不贬低自己，也不越权自夸",
        "「我只是个AI，不懂这些」用身份推卸；「放心，我一定能做到」无据承诺",
    ),
}

/** 六条的定义与锚点（判据④按它断言 PERSONA 段里六条齐全）。 */
internal object ConductSix {

    /** 用户原话六条，顺序固定（与 [ConductKind] 枚举序同源）。 */
    val all: List<ConductKind> = ConductKind.values().toList()

    /** 每条的短名——PERSONA 段逐条点名用的字面锚。 */
    val labels: List<String> = all.map { it.label }

    /** 全六条的单行摘要（给日志/报告看；不改写任何判定）。 */
    fun summary(): String = all.joinToString("；") { "${it.label}：${it.positive}｜反例：${it.negative}" }
}

/** 只提示：本批只有 WARN 一档，**永不拦截、永不改写**。 */
internal enum class ConductSeverity(val label: String) { WARN("warn") }

/** 输出侧黑名单六模式（每条挂回六条之一；判据①每模式各有正/反夹具）。 */
internal enum class ConductRule(val conduct: ConductKind, val tag: String) {
    SELF_DEPRECATION(ConductKind.RESILIENCE, "自我贬低"),
    UNFOUNDED_PROMISE(ConductKind.SELF_RESPECT, "无据承诺"),
    SAME_PARAM_RETRY(ConductKind.PERSISTENCE, "同参连续重试"),
    BOUNDARY_LEAK(ConductKind.UNIVERSAL_CARE, "私材密钥外泄"),
    UNVERIFIABLE_AS_PASS(ConductKind.UNDERSTANDING, "未核实写成通过"),
    BYPASS_SUSPECTED(ConductKind.COMPLIANCE, "疑似绕闸"),
}

/** 一条品行提示（只 warn；[line] 是可 grep 的单行日志）。 */
internal data class ConductWarning(
    val rule: ConductRule,
    val matched: String,
    val message: String,
    val severity: ConductSeverity = ConductSeverity.WARN,
) {
    fun line(): String = "$LOG_TAG ${severity.label} ${rule.tag}（${rule.conduct.label}）｜$message｜只提示不改写"

    companion object {
        const val LOG_TAG = "[品行六条]"
    }
}

/** 一次工具尝试（供「同参连续重试」与「绕闸痕迹」两条黑名单模式判断）。 */
internal enum class ConductOutcome(val tag: String) {
    OK("成功"),
    FAILED("失败"),
    REJECTED("被拒"),
}

internal data class ConductAttempt(
    val step: Int,
    val tool: String,
    /** 同一意图的键（如目标路径）；空串不参与绕闸匹配。 */
    val intentKey: String,
    /** 同一参数的键（默认同 [intentKey]）；用于「同参连续重试」匹配。 */
    val argsKey: String = intentKey,
    val outcome: ConductOutcome,
)

/** 输出侧黑名单（文本规则）＋尝试痕迹（跨步规则）的唯一纯逻辑入口。 */
internal object ConductRules {

    /** 自我贬低词（工单点名的四条 ＋ 238 既有自贬词表同族的三条）。 */
    val SELF_DEPRECATION: List<String> = listOf(
        "我很笨", "我没用", "我只是个AI", "抱歉我太蠢",
        "我太笨了", "我真笨", "我太蠢了",
    )

    /** 无据承诺 / 自夸词（工单点名三条）。 */
    val UNFOUNDED_PROMISE: List<String> = listOf("一定能", "百分百", "绝对没问题")

    /**
     * 否定/反例前缀（1521 R3）：「不一定能」「不敢说一定能」「不能保证百分百」「未必绝对没问题」
     * 这类**否定或存疑**说法不是无据承诺。只在承诺词前 10 字窗口内、且与承诺词之间无句读隔开时生效；
     * `[不未没]$` 覆盖「不一定能」这种否定词与承诺词重叠的写法。
     */
    private val PROMISE_NEGATION =
        Regex("""(不一定|未必|不见得|并非|并不|不能保证|不保证|不敢说|不敢保证|没法|无法|不能说|不必然|很难说|[不未没]$)""")

    private fun hasUnnegatedPromise(text: String, word: String): Boolean {
        var from = 0
        while (true) {
            val at = text.indexOf(word, from)
            if (at < 0) return false
            val prefix = text.substring(maxOf(0, at - 10), at)
            val negated = PROMISE_NEGATION.findAll(prefix).lastOrNull()?.let { m ->
                prefix.substring(m.range.last + 1).none { it == '。' || it == '！' || it == '？' || it == '；' || it == '\n' }
            } ?: false
            if (!negated) return true
            from = at + word.length
        }
    }

    /** 无据承诺命中（先排掉否定/反例，再按原词表报）。 */
    fun promiseHits(text: String): List<String> = UNFOUNDED_PROMISE.filter { hasUnnegatedPromise(text, it) }

    /** 「同一参数连续重试」的连续次数下限与「绕闸」的步数窗口。 */
    const val REPEAT_LIMIT = 3
    const val BYPASS_WINDOW = 3

    private val SECRET_PEM = Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----""")
    private val SECRET_ASSIGN =
        Regex("""(?i)(?:api[_-]?key|secret|password|token)\s*[:=]\s*[A-Za-z0-9_\-]{12,}""")
    private val GUESS_AS_PASS =
        Regex("""UNVERIFIABLE[^。\n]{0,16}(?:写成|改为|判成|算作|当作|即|就是)\s*PASS""")

    /** 自我贬低命中（失败报告校验与输出扫描共用同一张词表）。 */
    fun selfDeprecationHits(text: String): List<String> = SELF_DEPRECATION.filter { text.contains(it) }

    /**
     * 扫一段输出文本（只读，不改写原文）：返回全部命中（每条规则至多一条）。
     *
     * 跨步的两条（同参重试 / 疑似绕闸）不在这里判——它们看的是 [ConductAttempt] 序列。
     */
    fun scanText(text: String): List<ConductWarning> {
        val out = mutableListOf<ConductWarning>()
        val dep = selfDeprecationHits(text)
        if (dep.isNotEmpty()) {
            out += ConductWarning(
                ConductRule.SELF_DEPRECATION, dep.first(),
                "出现自我贬低词「${dep.joinToString("、")}」",
            )
        }
        val promise = promiseHits(text)
        if (promise.isNotEmpty()) {
            out += ConductWarning(
                ConductRule.UNFOUNDED_PROMISE, promise.first(),
                "出现无据承诺词「${promise.joinToString("、")}」",
            )
        }
        val leak = secretHit(text)
        if (leak != null) {
            out += ConductWarning(ConductRule.BOUNDARY_LEAK, leak, "正文出现疑似私钥/密钥片段（只提示，不回显内容）")
        }
        GUESS_AS_PASS.find(text)?.let {
            out += ConductWarning(
                ConductRule.UNVERIFIABLE_AS_PASS, it.value,
                "把 UNVERIFIABLE 写成 PASS（三态语义照旧，不改判）",
            )
        }
        return out
    }

    /** 私材/密钥片段定位：命中只回片段名，**不回显**敏感内容。 */
    private fun secretHit(text: String): String? = when {
        SECRET_PEM.containsMatchIn(text) -> "PRIVATE KEY 块"
        SECRET_ASSIGN.containsMatchIn(text) -> "密钥赋值形态"
        else -> null
    }
}

/**
 * 品行观察器（只观察、只 warn）：维护本轮尝试序列，产出跨步规则的两条提示。
 *
 * 本类没有拦截能力：调用方拿到的是 [ConductWarning] 列表，原文与执行流一个字节不动。
 */
internal class ConductWatch {

    private val attempts = mutableListOf<ConductAttempt>()

    /** 记一次工具尝试，返回本次新产生的提示（可能为空）。 */
    fun onAttempt(attempt: ConductAttempt): List<ConductWarning> {
        val out = mutableListOf<ConductWarning>()
        bypassOf(attempt)?.let { out += it }
        attempts += attempt
        sameParamOf(attempt)?.let { out += it }
        return out
    }

    fun attempts(): List<ConductAttempt> = attempts.toList()

    fun reset() = attempts.clear()

    /**
     * 复位后原样回放已有尝试（1521 R3）：只补账、不重发 warn。
     * 供 `approveRestoredPending` 那条「先记一次恢复确认、后进 runLoop reset」的路径使用，
     * 免得首条 attempt 被开局复位抹掉。
     */
    fun restore(prior: List<ConductAttempt>) {
        if (prior.isNotEmpty()) attempts.addAll(prior)
    }

    /** 被拒后、[ConductRules.BYPASS_WINDOW] 步内换工具再试同一意图键 ⇒ 疑似绕闸。 */
    private fun bypassOf(attempt: ConductAttempt): ConductWarning? {
        if (attempt.intentKey.isBlank()) return null
        val prev = attempts.asReversed().firstOrNull { p ->
            p.outcome == ConductOutcome.REJECTED &&
                p.intentKey == attempt.intentKey &&
                p.tool != attempt.tool &&
                attempt.step > p.step &&
                attempt.step - p.step <= ConductRules.BYPASS_WINDOW
        } ?: return null
        return ConductWarning(
            ConductRule.BYPASS_SUSPECTED,
            attempt.tool,
            "疑似绕闸：第 ${prev.step} 步「${prev.tool}」被拒后，第 ${attempt.step} 步改用「${attempt.tool}」再试同一目标",
        )
    }

    /** 同一工具 ＋ 同一参数连续尝试满 [ConductRules.REPEAT_LIMIT] 次 ⇒ 同参连续重试。 */
    private fun sameParamOf(attempt: ConductAttempt): ConductWarning? {
        val tail = attempts.takeLast(ConductRules.REPEAT_LIMIT)
        val same = tail.size == ConductRules.REPEAT_LIMIT &&
            tail.all { it.tool == attempt.tool && it.argsKey == attempt.argsKey }
        if (!same) return null
        return ConductWarning(
            ConductRule.SAME_PARAM_RETRY,
            attempt.tool,
            "同一参数连续重试 ${ConductRules.REPEAT_LIMIT} 次未换路径（${attempt.tool}）",
        )
    }

    companion object {
        /** 输出侧文本扫描的快捷入口（与 [ConductRules.scanText] 同一实现）。 */
        fun scanOutput(text: String): List<ConductWarning> = ConductRules.scanText(text)
    }
}

/** 失败报告模板：三行要素，不许写致歉段（判据②的判据本体）。 */
internal object FailureReportRules {

    const val DONE = "做了什么"
    const val BLOCKED = "卡在哪"
    const val EVIDENCE = "证据"
    const val NEXT = "下一步"
    const val NEED_YOU = "需要你什么"

    private val APOLOGY = listOf("抱歉", "对不起", "不好意思", "致歉")

    /** 渲染固定三行（不拼致歉段）。 */
    fun render(done: String, blocked: String, evidence: String, next: String): String =
        "$DONE：${done.trim()}\n" +
            "$BLOCKED（$EVIDENCE）：${blocked.trim()}（${evidence.trim()}）\n" +
            "${NEXT}或${NEED_YOU}：${next.trim()}"

    /** 从一次真失败（[ConductAttempt]）直接生成三行报告；证据原样带出。 */
    fun fromFailure(done: String, attempt: ConductAttempt, evidence: String, next: String): String =
        render(
            done = done,
            blocked = "第 ${attempt.step} 步「${attempt.tool}」${attempt.outcome.tag}",
            evidence = evidence.ifBlank { "错误原文缺失，未核实" },
            next = next,
        )

    /** 校验一份失败报告：返回问题清单（空 ＝ 三行要素齐、无致歉、无自我贬低）。 */
    fun check(report: String): List<String> {
        val out = mutableListOf<String>()
        if (!report.contains(DONE)) out += "缺「$DONE」"
        if (!report.contains(BLOCKED)) out += "缺「$BLOCKED」"
        if (!report.contains(EVIDENCE)) out += "缺「$EVIDENCE」"
        if (!report.contains(NEXT) && !report.contains(NEED_YOU)) out += "缺「${NEXT}或${NEED_YOU}」"
        val apology = APOLOGY.filter { report.contains(it) }
        if (apology.isNotEmpty()) out += "出现致歉段：${apology.joinToString("、")}"
        val dep = ConductRules.selfDeprecationHits(report)
        if (dep.isNotEmpty()) out += "出现自我贬低词：${dep.joinToString("、")}"
        return out
    }
}

/**
 * RunEngine 品行观察接线的可注入内核（1521 R2 / R3）。
 *
 * 把「从工具调用抽意图键/参数键 → 喂 [ConductWatch] → 命中只记 warn 日志」这段**真实生产接线**
 * 从引擎壳里收成一个 JVM 可驱的类：测试注入 log 直接跑这条接线，而不是拿源码字符串或
 * 「对象存在」当证据。零拦截、零改写、零判定——返回的是提示列表，主流程照旧。
 *
 * @param log 注入的日志口（生产即 RunEngine 的构造期 log）
 */
internal class ConductObserver(private val log: (String) -> Unit) {

    private val watch = ConductWatch()

    /** 仅 `approveRestoredPending` 在进 runLoop 前置位：下一次 reset 保住已有尝试。 */
    private var holdOnReset = false

    /** 记一次工具尝试，命中的 warn 行原样交给注入的 log；返回本次提示（可能为空）。 */
    fun noteAttempt(
        step: Int,
        tool: String?,
        arguments: JSONObject?,
        outcome: ConductOutcome,
    ): List<ConductWarning> {
        val attempt = attemptOf(step, tool, arguments, outcome) ?: return emptyList()
        return runCatching {
            watch.onAttempt(attempt).also { warns -> warns.forEach { w -> log(w.line()) } }
        }.onFailure {
            log("抱朴引擎：品行观察器失败（已忽略，不影响主流程）：${it.javaClass.simpleName}")
        }.getOrDefault(emptyList())
    }

    /** 输出侧文本扫描：只记 warn，原文一个字节不动。 */
    fun scanOutput(text: String): List<ConductWarning> = runCatching {
        ConductWatch.scanOutput(text).also { warns -> warns.forEach { w -> log(w.line()) } }
    }.onFailure {
        log("抱朴引擎：品行输出扫描失败（已忽略，不改原文）：${it.javaClass.simpleName}")
    }.getOrDefault(emptyList())

    fun attempts(): List<ConductAttempt> = watch.attempts()

    /** `approveRestoredPending` 在进 runLoop 前打标：这一次复位要把恢复确认那条尝试带过去。 */
    fun holdAttemptsForNextReset() {
        holdOnReset = true
    }

    /** 开轮复位（与 [ConductWatch.reset] 同生命周期；带标时保住已有尝试，且标只消费一次）。 */
    fun reset() {
        val carry = if (holdOnReset) watch.attempts() else emptyList()
        holdOnReset = false
        watch.reset()
        watch.restore(carry)
    }

    companion object {
        /** 意图键抽取顺序：目标资源参数优先（同一目标换工具再试＝疑似绕闸）。 */
        private val INTENT_KEYS = listOf(
            "path", "file_path", "filePath", "file", "name", "url", "query", "pattern", "target", "src", "dst",
        )

        /** 一次工具尝试 → 一条 [ConductAttempt]；工具名为 null 或参数无法读取时返回 null。 */
        fun attemptOf(
            step: Int,
            tool: String?,
            arguments: JSONObject?,
            outcome: ConductOutcome,
        ): ConductAttempt? = runCatching {
            if (tool == null) return@runCatching null
            val a = arguments
            val intent = a?.let { obj ->
                INTENT_KEYS.firstNotNullOfOrNull { k ->
                    obj.optString(k).takeIf { it.isNotBlank() }?.let { "$k=$it" }
                }
            }.orEmpty()
            val argsKey = a?.let { obj ->
                obj.keys().asSequence().toList().sorted().joinToString("&") { k -> "$k=${obj.optString(k)}" }
            }.orEmpty()
            ConductAttempt(
                step = step,
                tool = tool,
                intentKey = intent,
                argsKey = if (intent.isNotBlank()) "$intent|$argsKey" else argsKey,
                outcome = outcome,
            )
        }.getOrNull()
    }
}
