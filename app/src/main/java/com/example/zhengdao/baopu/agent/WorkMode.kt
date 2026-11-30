// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第九百九十批 · 工作/创作双模式的**真实判定**（979 §四 #16 折中 → 接线收口）。
//
// 缺陷形状（979 查出）：`AnswerGate.check:64` 只有半个布尔口，调用方硬传
// `workMode=true` ⇒ 创作模式永远不生效，口径形同虚设。本文件把"这个布尔从哪来"
// 立成一处**可测的判定**，调用方只换输入、不改判据（判据本体照
// `docs/抱朴-现行架构-2026-10-24.md` §4.2c:145-160，一个字不新造）。
//
// 模式来源优先级（派工单②，三档从高到低）：
//   ① 会话级设置 —— `session.work_mode` 列（v26 迁移；'' = 没设过）；
//   ② 卡片声明   —— 会话所用卡片/赛道自报的领域，按 §4.2c 表的两列领域字面映射
//                    （[CardModeRules]，表里没有的领域 ⇒ null，不猜）；
//   ③ 默认 work  —— 前两档都没数 ⇒ [ModeVerdict.Absent]，**从严走工作模式**
//                    （§4.2c:160「判不出按工作模式」；派工单④「不许猜创作」）。
//
// 纪律：本文件零 Android/IO——判定是纯函数，落库与读库在 BaopuDb/PatrolSources 那侧；
// 两模式都不改 R3/原件区/真删的硬拦（§4.2c:160 原口径，这里不新增豁免）。
package com.example.zhengdao.baopu.agent

/** 两种模式（§4.2c 表的两列；档位只决定"标准松紧"，判据本体在 AnswerGate 不动）。 */
internal enum class WorkMode(val wire: String, val cn: String) {
    /** 工作模式：物流查单/对账/报表/客户/涉钱涉货——严谨、可核对、不许猜。 */
    WORK("work", "工作模式"),

    /** 创作模式：小说/微头条/角色卡/风月制卡——放开玩，允许模糊表述。 */
    CREATE("create", "创作模式"),
    ;

    companion object {
        /** 认不出就 null（照 `Rollback.ofWire` 的解析纪律：自造值不静默当别的档）。 */
        fun ofWire(wire: String): WorkMode? = entries.firstOrNull { it.wire == wire }
    }
}

/** 模式来源（枚举序＝优先级：会话级设置 > 卡片声明 > 默认 work）。 */
internal enum class ModeSource(val cn: String) {
    SESSION_SETTING("会话级设置"),
    CARD_DECLARATION("卡片声明"),
    ;
}

/**
 * 一次模式判定的结果。
 *
 * 两格形状（不是裸布尔）：有真来源给 [Present]，没数给 [Absent]——
 * [Absent] 必须带理由（事后复看时"为什么这轮按工作口径"要有话可指），
 * 且它的落点永远是 [WorkMode.WORK]（从严，不许猜创作）。
 */
internal sealed class ModeVerdict {

    abstract val mode: WorkMode

    /** 来源名（Absent 给"默认 work（从严）"，日志里一眼能分）。 */
    abstract val sourceCn: String

    /** 喂给 `AnswerGate.check` 的那个布尔——调用方只许从这里取，不许自带字面量。 */
    val workMode: Boolean get() = mode == WorkMode.WORK

    /** 有真来源（①会话级设置 或 ②卡片声明）。 */
    data class Present(override val mode: WorkMode, val source: ModeSource) : ModeVerdict() {
        override val sourceCn: String get() = source.cn
    }

    /** 缺模式信息 ⇒ 保守走工作模式；[reason] 说清缺在哪一档。 */
    data class Absent(val reason: String) : ModeVerdict() {
        init {
            require(reason.isNotBlank()) { "absent 必须带理由（缺模式走 work 也要说清缺在哪）" }
        }

        override val mode: WorkMode get() = WorkMode.WORK
        override val sourceCn: String get() = "默认 work（$reason）"
    }
}

/** 优先级判定本体（纯函数：两档输入，三档落点）。 */
internal object WorkModeRules {

    /**
     * 按优先级出判定：① 会话级设置 > ② 卡片声明 > ③ 默认 work。
     *
     * 前两档任一为 null＝那一档没数（不是"该档选了 work"——work 也要显式说）；
     * 都为 null ⇒ [ModeVerdict.Absent]，理由点名"两档都缺"，落点 work。
     */
    fun resolve(sessionSetting: WorkMode?, cardDeclaration: WorkMode?): ModeVerdict = when {
        sessionSetting != null -> ModeVerdict.Present(sessionSetting, ModeSource.SESSION_SETTING)
        cardDeclaration != null -> ModeVerdict.Present(cardDeclaration, ModeSource.CARD_DECLARATION)
        else -> ModeVerdict.Absent("会话级设置与卡片声明都没数 ⇒ 判不出，按工作模式从严（§4.2c:160）")
    }

    /**
     * 库里的原始串 → 模式（''/NULL/认不出 ⇒ null＝"没设过"，不静默当任何档）。
     *
     * 为什么认不出也给 null 而不是 work：脏值当"没设"还能被下一档救；
     * 脏值静默当 work 会把"用户明明设了创作"吃进默认档，排查时无迹可循。
     */
    fun parse(raw: String?): WorkMode? = raw?.trim()?.takeIf { it.isNotEmpty() }?.let(WorkMode::ofWire)
}

/**
 * ② 卡片声明档（纯映射，领域字面**照抄 §4.2c 表头两列**，不新增领域、不改口径）：
 *
 * - 创作列：小说 / 微头条 / 角色卡 / 风月制卡 ⇒ [WorkMode.CREATE]；
 * - 工作列：物流查单 / 对账 / 报表 / 客户 / 涉钱涉货 ⇒ [WorkMode.WORK]；
 * - 表里没有的领域 ⇒ null（＝这一档没数，落③默认 work——**不许猜创作**）。
 */
internal object CardModeRules {

    /** §4.2c 创作模式列的领域字面（表头原词，不扩表）。 */
    val CREATIVE_DOMAINS: Set<String> = setOf("小说", "微头条", "角色卡", "风月制卡")

    /** §4.2c 工作模式列的领域字面（表头原词，不扩表）。 */
    val WORK_DOMAINS: Set<String> = setOf("物流查单", "对账", "报表", "客户", "涉钱涉货")

    /** 卡片自报的领域 → 模式；认不出 ⇒ null（不猜）。 */
    fun declared(domain: String?): WorkMode? {
        val key = domain?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            key in CREATIVE_DOMAINS -> WorkMode.CREATE
            key in WORK_DOMAINS -> WorkMode.WORK
            else -> null
        }
    }
}

/**
 * 本轮的模式判定（房型逐字照 `ToolRegistry.currentSessionId`：引擎是进程级单例、
 * 一轮只跑一个会话，由引擎在**每轮入口**喂一次；工具层拿不到 sessionId 签名，
 * 只能吃这一格）。
 *
 * 没喂过（单测、装配期、NO_SESSION）⇒ [ModeVerdict.Absent] 走 work——
 * holder 的缺省与 [WorkModeRules] 的③档同一条纪律，双保险都不许偏向创作。
 */
internal object RoundWorkMode {

    @Volatile
    private var verdict: ModeVerdict = ModeVerdict.Absent("本轮未喂模式（引擎没接线或无会话上下文）")

    /** 引擎每轮入口写一次（与 `registry.currentSessionId = sessionId` 同一处）。 */
    fun set(v: ModeVerdict) {
        verdict = v
    }

    /** 本轮读数（调用方唯一取口——D1"硬编码归零"钉的就是这里）。 */
    fun get(): ModeVerdict = verdict

    /** 复位到"没喂过"（轮收尾/单测用；复位后走 absent→work）。 */
    fun clear() {
        verdict = ModeVerdict.Absent("本轮未喂模式（引擎没接线或无会话上下文）")
    }
}
