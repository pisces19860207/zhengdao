// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千一百六十四批 · 模式分档到内容侧（内容层）：
// 一张三行表，每行三样：注入 / 判据 / 示范。CREATE 只给四条硬红线＋正例片段，
// WORK 保留 436 运行时包的全部高约束判据，TOOL 只留格式与引用＋格式样例、只读优先。
// 738 的注入行交给 injection() 裁剪；system 尾段交给 systemTail() 裁剪。
// 纯函数、零 IO、零时钟；顶层声明全 internal（硬规七）。
package com.example.zhengdao.baopu.agent.content

/** 注入策略：按需 / 全量 / 只看工具 schema。 */
internal enum class InjectionPolicy {
    ON_DEMAND,
    FULL,
    SCHEMA_ONLY,
    ;
}

/** 判据策略：少量硬红线 / 既有高约束全量 / 只格式与引用。 */
internal enum class CriteriaPolicy {
    RED_LINES,
    HIGH_CONSTRAINT,
    FORMAT_AND_CITATION,
    ;
}

/** 一档的三样内容（R2 映射表的一行）。 */
internal data class ContentProfile(
    val mode: ContentMode,
    val injection: InjectionPolicy,
    val criteria: CriteriaPolicy,
    val criteriaLines: List<String>,
    val example: String,
    val readOnlyFirst: Boolean,
)

/** 三档唯一真相表：三行、每行三样；缺一格 init 就炸，不许运行时静默回落。 */
internal object ContentProfileTable {

    private val CREATE = ContentProfile(
        mode = ContentMode.CREATE,
        injection = InjectionPolicy.ON_DEMAND,
        criteria = CriteriaPolicy.RED_LINES,
        criteriaLines = listOf(
            "不许照抄他人成句；引用须标出处",
            "不写可识别的真实个人信息",
            "涉未成年人或露骨性内容一律不写",
            "设定里的数字不许冒充本轮查表读数",
        ),
        example = "【正例】她收了伞，靠在门边，只说了一句：「回来了。」",
        readOnlyFirst = false,
    )

    private val WORK = ContentProfile(
        mode = ContentMode.WORK,
        injection = InjectionPolicy.FULL,
        criteria = CriteriaPolicy.HIGH_CONSTRAINT,
        criteriaLines = emptyList(),
        example = "【格式样例】结论：…｜依据：表:行｜未填字段：写「未填」",
        readOnlyFirst = false,
    )

    private val TOOL = ContentProfile(
        mode = ContentMode.TOOL,
        injection = InjectionPolicy.SCHEMA_ONLY,
        criteria = CriteriaPolicy.FORMAT_AND_CITATION,
        criteriaLines = listOf(
            "输出只按工具 schema 的字段名与列序",
            "每条结论附来源：工具名或表:行；查不到写查不到",
        ),
        example = "【格式样例】列：字段1｜字段2；行：值1｜值2；来源：sheet_read",
        readOnlyFirst = true,
    )

    val ALL: List<ContentProfile> = listOf(CREATE, WORK, TOOL)

    init {
        require(ALL.map { it.mode } == ContentMode.entries) { "三档映射表必须逐档覆盖且顺序固定" }
        require(ALL.all { it.example.isNotBlank() }) { "每档都要给示范，不许空" }
        require(ALL.size == 3) { "内容侧恰好三档" }
    }

    fun of(mode: ContentMode): ContentProfile = ALL.first { it.mode == mode }
}

/** 把表落到两处生产出口：738 注入行与 system 尾段。 */
internal object ContentPresentation {

    /**
     * 第一千一百九十九批：创作档默认放行的**读数行**行头。
     * 读数不等于设定资料/事实包：八行头照给，校准条目与事实条目仍走 ON_DEMAND 四词口令
     * （1156 的按需口径不变）。三档定义、738 协议、判据一行未动。
     */
    private val CREATE_READOUT_HEADS = listOf(
        "[身体]", "[状态]", "[词档]", "[比例]", "[下体形状]", "[体毛]", "[外观读数]", "[外观]",
    )

    /**
     * 注入裁剪。SCHEMA_ONLY 返回空表是有意的：工具档的「schema」已经在 tools 数组的
     * inputSchema 里，再灌 738 的事实/判据段落就是重复且偏向写作。
     * ON_DEMAND 未命中口令时按 [CREATE_READOUT_HEADS] 逐行放行；命中口令仍全量照旧。
     */
    fun injection(mode: ContentMode, notes: List<String>, onDemand: Boolean): List<String> =
        when (ContentProfileTable.of(mode).injection) {
            InjectionPolicy.FULL -> notes
            InjectionPolicy.ON_DEMAND ->
                if (onDemand) notes else notes.filter { note -> CREATE_READOUT_HEADS.any(note::startsWith) }
            InjectionPolicy.SCHEMA_ONLY -> emptyList()
        }

    /**
     * system 尾段。WORK 原样保留 436 运行时包（高约束不放松）；
     * CREATE 用四条硬红线替换整包判据语言；TOOL 只留格式与引用两行。
     * 三档首行都是 [模式] 那一行——缺行等于没判（R6）。
     */
    fun systemTail(decision: ContentDecision, rawTail: String): String {
        val profile = ContentProfileTable.of(decision.mode)
        val body = when (profile.criteria) {
            CriteriaPolicy.HIGH_CONSTRAINT -> rawTail.trim()
            CriteriaPolicy.RED_LINES -> titled(profile, "创作档硬红线（仅 ${profile.criteriaLines.size} 条）")
            CriteriaPolicy.FORMAT_AND_CITATION -> titled(profile, "工具档：只判格式与引用")
        }
        return listOf(ModeLine.render(decision), body, profile.example)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
    }

    private fun titled(profile: ContentProfile, title: String): String = buildString {
        append(title).append('\n')
        profile.criteriaLines.forEachIndexed { i, line ->
            append(i + 1).append(". ").append(line).append('\n')
        }
        if (profile.readOnlyFirst) append("只读优先：先查后写；查不到就说查不到。\n")
    }.trimEnd()
}
