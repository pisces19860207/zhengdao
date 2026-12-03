// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百零六批 · 体毛进生产链：把 1010 已经判出来的结论送出去，判据本体一个字不改。
//
// 入口选择（对比见 docs/1106-入口选择-体毛.md）：选 1042 外观读数这一条口径链（候选 A），
// 落点放在它的**下游唯一活出口**——738 校准注入管道尾部（`[外观]` 同族块位，995 比例块的房型；
// `RunEngine.kt:2449` 每轮取一次）。为什么不接 1095：体毛不是"外观三源"里的一种源，
// 它是判定输出；塞进 1042 的供稿口＝改 1042 的判定表，塞进 1095 的 supplies＝改它的三段索引，
// 两条都踩本单边界（不改 1010/1042/1095）。
//
// 声明源：只认 852 外观卡里**作者已声明**的阴毛词（键 `g.pubicHairSpread`，747 锚定词表）。
// 只认 1010 四档的**逐字档名**；表外写法一律 absent(表外)（S11）——747 §九 明写"两套档名是否
// 共用 ○ 待核"，本单不猜、不建第二张对应表；815 的 `hairGrade` 是裸整数（无档名、无阈值表），
// 747 明令不猜阈值，本单不用。
//
// 出口纪律：上下文里只给档名行（912：对外只给档、一行无阿拉伯数字）；判据结论（代码＋理由）
// 只进只读回执与 [findingsOf]，不灌进正文上下文。这一条与 983 解剖回执同形。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.calibration.CalibrationWiring
import com.example.zhengdao.baopu.state.bodyparts.Verdict
import java.util.concurrent.ConcurrentLinkedDeque

internal object HairRuntime {

    /** 回执行标签——判据① 要在测试输出里 grep 到的就是它。 */
    const val TRACE_TAG: String = "[hair]"

    /** 747 锚定词表里唯一"阴毛"字段 id；卡上按这个键存的是作者写过的词。 */
    const val SPREAD_FIELD: String = "g.pubicHairSpread"

    /** 内存回执只留最近这些条。 */
    private const val TRACE_KEEP = 32

    /** 断言源缝：roleId→断言。null／未装配 ⇒ 空表 ⇒ 与没有本单逐字节一致。 */
    @Volatile
    private var claimSource: (() -> List<Pair<String, HairClaim>>)? = null

    /** 回执出口：装配方可接到日志；null ⇒ 只留内存回执。 */
    @Volatile
    var traceSink: ((String) -> Unit)? = null

    private val receipts = ConcurrentLinkedDeque<String>()
    private val lock = Any()
    private val lastFindings = LinkedHashMap<String, List<HairFinding>>()
    private val lastVerdicts = LinkedHashMap<String, Verdict>()

    /**
     * 1103（处置甲）：738 尾部只留一条出口 `bodyLineProviders`，体毛改成注册成其中一个贡献者。
     * **必须是稳定实例** —— [CalibrationWiring.removeBodyLine] 按同一性（`!==`）摘除，
     * 每次现造一个 lambda 就摘不掉，detach 后体毛会永远留在链上。
     */
    private val hairLine: () -> List<String> = { notes() }

    /**
     * 一次装配：挂断言源缝，并把它接到 738 尾部（纯追加，不动 722 三行与 L1/L2 预算）。
     * [claims] 缺省＝未绑源 ⇒ 738 那条 provider 返回空表 ⇒ 主链输出与"没有本单"逐字节一致。
     */
    fun install(claims: (() -> List<Pair<String, HairClaim>>)? = null, trace: ((String) -> Unit)? = null) {
        claimSource = claims
        traceSink = trace
        // 1103（多贡献者表）：体毛不再占私有字段，改成注册成这条追加段的一个贡献者。
        CalibrationWiring.addBodyLine(hairLine)
    }

    /** 回滚位：与没有本单逐字节一致（判据② 的另一半）。 */
    fun detach() {
        CalibrationWiring.removeBodyLine(hairLine)
        claimSource = null
        traceSink = null
        receipts.clear()
        synchronized(lock) {
            lastFindings.clear()
            lastVerdicts.clear()
        }
    }

    /** 测试复位：与 detach 同效。 */
    fun resetForTest() = detach()

    /**
     * 卡上已声明的词 → 一条断言。**只做逐字认档**，不做同义改写：
     * 词表里没有的写法（浓密／适中／倒三角…）一律 absent(表外)，由 1010 的 S11 报出来。
     * 一条词都没声明 ⇒ 返回 null（缺口就报缺，不拿默认档凑 S1）。
     */
    fun claimFrom(roleId: String, words: List<String>): Pair<String, HairClaim>? {
        val id = roleId.trim()
        if (id.isEmpty() || words.isEmpty()) return null
        val density = if (words.size == 1) densityOf(words[0]) else null
        return id to HairClaim.of(density = density ?: Decl.offTable())
    }

    /** 逐字认档：只认 1010 四档的原档名（无／稀／中／密），不认任何别名。 */
    private fun densityOf(word: String): Decl<DensityGrade>? =
        DensityGrade.entries.firstOrNull { it.label == word.trim() }?.let { Decl.of(it) }

    /** 738 要的形状：每个有断言的角色的档名行（0 条＝不注块）。 */
    fun notes(): List<String> {
        val claims = runCatching { claimSource?.invoke() }.getOrDefault(emptyList()).orEmpty()
        if (claims.isEmpty()) return emptyList()
        val out = ArrayList<String>(claims.size * 3)
        claims.forEach { (roleId, claim) -> out += linesOf(roleId, claim) }
        return out
    }

    /** 一人的块：体毛一行必出；时令／刺激部位只在**声明过**时出（缺席不注空行）。 */
    private fun linesOf(roleId: String, claim: HairClaim): List<String> {
        val findings = HairChecks.review(claim)
        val verdict = HairChecks.verdictOf(findings)
        remember(roleId, findings, verdict)
        val lines = ArrayList<String>(3)
        lines += HairSheet.line(claim)
        if (!claim.seasonTime.isAbsent) lines += HairSheet.seasonLine(claim)
        if (!claim.trigger.isAbsent) lines += HairSheet.triggerLine(claim)
        trace("写前 role=$roleId 三态=" + verdict.label + " 条数=" + findings.size)
        return lines
    }

    private fun remember(roleId: String, findings: List<HairFinding>, verdict: Verdict) {
        synchronized(lock) {
            lastFindings[roleId] = findings
            lastVerdicts[roleId] = verdict
        }
    }

    /** 只读回执：1010 的结论（代码＋理由）在这里，供面板与单测逐条对号。 */
    fun findingsOf(roleId: String): List<HairFinding> = synchronized(lock) { lastFindings[roleId].orEmpty() }

    /** 只读回执：三态合成（一红顶万绿，口径归 [HairChecks.verdictOf]）。 */
    fun verdictOf(roleId: String): Verdict? = synchronized(lock) { lastVerdicts[roleId] }

    /** 内存回执（最近的在前一条都不丢，只截尾 [TRACE_KEEP] 条）。 */
    fun receiptLines(): List<String> = receipts.toList()

    private fun trace(body: String) {
        val line = "$TRACE_TAG $body"
        receipts.addLast(line)
        while (receipts.size > TRACE_KEEP) receipts.pollFirst()
        runCatching { traceSink?.invoke(line) }
    }
}
