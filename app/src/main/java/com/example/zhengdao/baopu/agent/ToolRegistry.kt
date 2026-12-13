// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：抱朴-Agent设计-程枢版 §5（守卫管线：注册表是唯一真相；每个工具 = 名称 +
// JSON Schema + 权限级 + 超时 + Kotlin 执行器）+ §9 模块划分（agent/ToolRegistry.kt）
// ＋ 刀 2 追加包「工具集表＋开关」：表在 [BaopuToolCatalog]，开关在 [ToolPrefs]，
// 引擎不再写死工具清单。
package com.example.zhengdao.baopu.agent

import com.example.zhengdao.baopu.agent.multiagent.SubTaskTool
import com.example.zhengdao.baopu.mcp.McpSelfService
import com.example.zhengdao.baopu.calc.CalcTool
import com.example.zhengdao.baopu.peer.EnvoyExamTool
import com.example.zhengdao.baopu.peer.EnvoyTool
import com.example.zhengdao.baopu.ledger.LedgerAddTool
import com.example.zhengdao.baopu.ledger.LedgerListTool
import com.example.zhengdao.baopu.ledger.LedgerStatusTool
import com.example.zhengdao.baopu.todo.TodoAddTool
import com.example.zhengdao.baopu.todo.TodoListTool
import com.example.zhengdao.baopu.todo.TodoMarkDoneTool
import com.example.zhengdao.trigger.TriggerTool
import com.example.zhengdao.baopu.policy.PolicyRuntime
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 工具权限级（程枢版 §5 管线第 ③ 段）。
 *
 * 刀 2 追加包起内置五个工具：read_file / list_dir / search_in_files / file_info
 * 是 [FREE]；write_file 是 [CONFIRM]（每次写都走单步确认，RunEngine 现有
 * AwaitConfirm 骨架；确认后的执行链归下一刀）。
 */
enum class ToolPermission {
    /** 免确认直行。 */
    FREE,

    /** 需确认：整批进 AwaitConfirm（PCE 三段式归刀 2，本刀只留状态与迁移骨架）。 */
    CONFIRM,
}

/**
 * 工具**能力组**（第五十九批 §1.1）——渐进披露的单位。
 *
 * 三条口径（派工单原话级）：
 * 1. **分组表只有一份，就放在本文件**（[ToolGroupTable]）：UI 从这里读、`tools` 数组
 *    从这里算、`capabilities` 的名册也从这里出——不许出现第二张组表；
 * 2. 组控制的是**可见性**，不是权限：[DEFAULT_VISIBLE] 之外的组默认**不进 tools 数组**
 *    （模型根本看不见它），不是「看得见但调用报错」——那是 §4 打回的第一条；
 * 3. 组与 [ToolPermission] 是两件独立的事：解锁只让工具**出现**，CONFIRM 工具解锁后
 *    仍然每次一张确认卡（[GuardPipeline] 的权限语义一个字没动）。
 *
 * 组的划分按**默认可见性 + 用途**，不按工具名前缀：§6 要求默认可见集合覆盖
 * 「读/写/改/列/搜/浏览器读页/ask_user/update_plan/图片改写/card」，而 §2 又硬卡
 * 「默认 tools ≤ 12（core+edit+capabilities）」——两条同时成立只有一个办法：把 §6 点名
 * 的那十件事放进 CORE / EDIT 两组（所以 browser_open / browser_snapshot / image_ops /
 * card_build 在 core/edit，而网页的**交互**四件在 browser）。交付报告里逐字记了这条取法。
 */
enum class ToolGroup(val key: String, val oneLine: String, val dynamic: Boolean = false) {
    /** 默认就看得见：抱朴干活的最小闭环（§6 点名项）＋ 502 的 MCP 自配五件。 */
    CORE("core", "核心：读文件、列目录、搜内容、问用户、列计划、打开网页读它，以及配置外部 MCP 服务器"),

    /** 默认就看得见：写产物的最小闭环（§6 点名项）。 */
    EDIT("edit", "写与改：写文件、改文件、处理图片、写卡"),

    /** 网页交互（会改页面状态），默认不可见。 */
    BROWSER("browser", "网页操作：点击、输入、滚动、截图"),

    /** 文件管理（改名/移动/删除/转码），默认不可见。 */
    FILES("files", "文件管理：文件详情、按名字找、移动改名、转编码、删除"),

    /** 资料库，默认不可见。 */
    LIBRARY("library", "资料库：列清单、整理归位、书的大纲"),

    /**
     * 文生图（第一百五十八批）：默认不可见——它会烧 Gemini 额度，模型看不见就不会
     * 在闲聊里随口画图；要用时由 `capabilities` 解锁。默认**启用**（解锁后立即可用）。
     */
    IMAGE("image", "文生图：按一句话画图，或照着工作区里的图改（会烧 Gemini 额度，每次一张确认卡）"),

    /**
     * 画板/表格（第一百八十六批）：HTML/SVG 沙箱出图＋柱状/折线图＋表格，**本地渲染**——
     * 不调生图模型、不联网、不跑 JS，所以不烧额度。默认不可见（同 IMAGE：画板属于
     * 「偶尔要」的能力，模型看不见就不会在闲聊里随手画），由 `capabilities` 解锁；
     * 默认**启用**，解锁后立即可用。
     */
    DRAW("draw", "画板与表格：HTML/SVG 沙箱出图、柱状/折线图、表格，本地渲染（不烧生图额度、不联网、不跑脚本）"),

    /** 格式层的体检与导出（写卡本体在 EDIT，理由见上面的第 3 条）。 */
    CARD("card", "卡片格式：体检角色卡、导出酒馆 PNG"),

    /** 技能与人设自写，默认不可见。 */
    SKILL("skill", "技能与人设：把学到的东西写成 SKILL.md、给自己的条款追加一份"),

    /** 玄览本地预览（只显示、默认断网禁 JS），默认不可见。 */
    PREVIEW("preview", "本地预览：在玄览只显示工作区里的网页/源码，不执行、出不了网"),

    /**
     * 外部 MCP server 的工具（第一百二十三批），默认不可见，**动态组**。
     *
     * 为什么 `dynamic=true`：其它组的成员在 [ToolGroupTable] 里静态列着，设置页与
     * capabilities 名册按枚举逐个画；本组的成员要等用户显式连接某个 server 才存在，
     * 且 v1 没有「添加 server」界面 ⇒ 固定枚举里画它只会得到一个空组。所以设置页、
     * capabilities 名册与 enable 名单都跳过动态组（[STATIC]）；`connect` 成功仍会把
     * 本组标成「用户已同意」，工具照常出现在 tools 数组里。用户若已关掉本组，
     * 连接逻辑也不覆盖（工具隐藏，抱朴自己也解不开）。
     */
    MCP(
        "mcp",
        "外部工具（MCP）：用户手动连接的外部服务器；首次使用要你确认，写操作每次都问",
        dynamic = true,
    ),

    /**
     * 多 Agent 协作（第一百二十七批）：父 Agent 拆子任务、子 Agent 只读研究。
     * 默认不可见——渐进披露：模型先调 `capabilities` 看见这一组再解锁。
     * （默认可见工具数被 ProgressiveToolsTest 硬钉 12，本组不占默认面。）
     */
    AGENT("agent", "多 Agent 协作：把大任务拆成子任务并行或串行跑，收回汇总结果"),

    /** 第二百一十八批：读表（xlsx/csv → 结构化；只读）。默认不可见，capabilities 解锁。 */
    DATA("data", "读表：把工作区里的 xlsx/csv 读成结构化行（只读）。看不到就先 capabilities 解锁"),

    /** 第二百一十八批：联网检索（只读，白名单+禁内网，日志只记检索词哈希）。默认不可见。 */
    WEBSEARCH("websearch", "联网检索：搜公开网页拿标题/链接/摘要（只抓白名单站点，禁内网）。看不到就先 capabilities 解锁"),

    /** 第二百一十八批：定时任务（建/改/停——会产生无人值守的自己，必过确认卡）。默认不可见。 */
    SCHEDULE("schedule", "定时任务：建、改、暂停、删除到点自动跑的事（每次改动都要你确认）。看不到就先 capabilities 解锁"),

    /** 第二百一十八批：递到手上的三件（剪贴板/本地通知/拨号盘只开不呼）。默认不可见。 */
    DEVICE("device", "递到手上的事：写剪贴板、发本地通知、打开拨号盘填号（只开盘不外呼）。看不到就先 capabilities 解锁"),

    /**
     * 物流查询（第一百九十五批，用户 2026-10-25 裁定原文照录）：查当日导入的发货表，**只读**。
     *
     * 默认**不可见**、**不塞 CORE**（裁定原话：「不塞 CORE，按仓库既有规矩走」）——
     * 默认可见 12 条是上下文硬卡（ProgressiveToolsTest B1），本组只在 `capabilities(enable="logistics")`
     * 解锁后露面；解锁后立即可用（同 IMAGE/DRAW/AGENT 口径，进 [BaopuToolCatalog.DEFAULT_ENABLED]）。
     * 这一组查的是本机 `filesDir/物流/logistics.db`，不联网、不调模型，所以没有烧额度的风险，
     * 但它读的是她的单据 ⇒ 归「按需解锁」而不是「一上来就给模型看见」。
     */
    LOGISTICS("logistics", "物流查询：查当日发货表（方向/车牌/单号/件数/装没装），只读"),

    /**
     * 内容创作资料包（649 批一）：按主题取片，**默认关**。
     *
     * 与其它"按需解锁"的组不同：它不是靠 `capabilities` 解锁，而是靠**设置页开关
     * ＋ 本轮 L1 命中**两件事同时成立才露头（[setPackMount]）。理由：包里的东西是
     * 私人文稿，用户要的是"我要用才读"，不是"模型觉得该用就读"。
     * 关着 ⇒ 组不可见 ＋ 执行器第一行拒绝 ⇒ **零磁盘读**。
     */
    PACK("pack", "内容创作资料包：按主题取片（默认关；设置里开了且本轮话题命中主题时才出现）"),

    /**
     * **墓碑（第二百四十八批，第四刀）**：免费通道的 `read` / `bash` 兼容条目已退役。
     *
     * 为什么枚举值还留着、而不是整条删掉：`policy/Policy.kt`、`CapabilitiesTool`、
     * `ToolFallback`、`BaopuSettingsRules` 都在按"组"做可见性/文案判断，删枚举值等于
     * 让它们全部改签名（本刀是搬家，不是重构）。保留一个**没有任何工具归属**的空组，
     * 语义上等于"这个组存在但永远为空"，与"删掉"对用户可见的效果一致。
     *
     * 判据（门禁 `CompatToolsRetiredTest`）钉的是：**没有工具属于这个组**、且
     * `BaopuRuntime` 不再注册 `read` / `bash` 两条。
     */
    COMPAT("compat", "已退役：原免费通道占位（read / bash），本组不再有任何工具"),
    ;

    companion object {
        /**
         * 默认可见的组（§1.2：core 与 edit 默认可见，其余组默认**不可见**）。
         * 新会话、没解锁 ⇒ 只有这几组的工具进 tools 数组。
         *
         * ⚠️ [COMPAT] 也在默认可见里，这不是手滑：`read` / `bash` 两条是**免费通道**
         * 的兼容占位（② 台账：免费档要求 tools 数组里含这两个名字，否则服务端 403
         * FreeTierError，见 [com.example.zhengdao.baopu.BaopuRuntime.registry]）。它们
         * 只在 `provider.builtinFree` 时才注册——没注册就不存在"默认可见"这回事，
         * 注册了就必须让模型看见，否则整条免费通道第一次请求就废。
         *
         * 于是 §2 那条「默认 tools ≤ 12（core+edit+capabilities）」的正确读法是：
         * 普通通道 = CORE 8 + EDIT 4 = **12**；免费通道在同一张表上多两条通道自带的
         * 兼容条目 ⇒ **14**（实测读数与这条取法都写进交付报告，留给蓝总管裁定）。
         */
        val DEFAULT_VISIBLE: Set<ToolGroup>
            get() = PolicyRuntime.current().toolGroups.defaultVisible

        /**
         * 157：**工具级**默认可见名单（读策略；组仍锁，名单内工具一上来就看得见）。
         *
         * 用户口径「资料库默认可见」：`library_list` / `kb_search` 两个只读件进默认面，
         * 写类三件（`library_organize` / `book_outline` / `kb_index`）照旧按需解锁。
         * fail closed 由 [register] 保证：名单内工具必须 `readOnly`，否则装配期直接抛。
         */
        val DEFAULT_VISIBLE_TOOLS: Set<String>
            get() = PolicyRuntime.current().toolGroups.defaultVisibleTools

        /**
         * 第五百四十二批：**免解锁、也不进 capabilities 名册**的工具名单（唯一定义处）。
         *
         * 用户 2026-11-08 原话：「`board_read`/`board_write` 免解锁、默认可用；**不在
         * `capabilities` 工具组清单里显示**」＋「`governance_state` 等自治理中心工具同样处理」。
         *
         * 为什么必须单开一条，而不是塞进上一条 [DEFAULT_VISIBLE_TOOLS]：
         * - 那条是**读策略**的，且被 [register] 的 fail-closed 只读闸钉死（写类进去装配期就抛）
         *   —— `board_write` 是写，塞进去当场炸；
         * - 塞进 [DEFAULT_VISIBLE] 的某个组（如 CORE）又会破「默认可见 ≤12」那张硬卡，且会让
         *   名册把这三件念成 CORE 的成员（判据④要的正好相反）。
         *
         * 语义只有一句：**这三件永远在手边，所以没有「要不要开」可谈**——
         * 1. 可见性上**不受组级解锁门槛约束**（组仍锁着也看得见、调得动）；
         * 2. 名册与清单上**不出现**：`capabilities` 的组清单／「当前可见工具」两处不念名字，
         *    设置页那张工具组清单也不出现（走 [ToolGroupTable.displayNamesOf]）。
         *
         * 三条**没有**因此松掉：
         * - 用户的两道开关照旧压得住它（[ToolUserSettings.disabledNames] / `disabledGroups`）：
         *   用户在设置里关掉 FILES 组，这三件一起消失——「用户开关优先」一个字没改；
         * - 注册仍在 FILES 组、`RiskMatrix` 两行照留（抽检/统计看得见这两件动作）；
         * - 写盘仍只落在 `<工作区>/产物/.board.md` 一件上（`BoardStore` 是唯一碰盘处）。
         *
         * 判据（`BoardUnlockTest` 五例）：冷启首轮 board_write 真写成功 ／ tools 数组里有它 ／
         * 名册两处都没有 `board_*` 与 `governance_state` ／ 关掉 FILES 组后一起消失 ／
         * 名单里的名字必须真注册（写错名字＝静默失效，装配期直接抛）。
         *
         * ── 第五百四十一批：待办中心三件同样处理（用户 2026-11-09 派工单「入口净增 0」）──
         * `todo_add` / `todo_list` / `todo_mark_done` 是模型自己的手账，与小黑板同一房型：
         * 免解锁、不进名册。`todo_confirm` **不在这张名单里，也不在任何一张表里**——
         * 它根本不是工具（只由界面调 `TodoStore.confirm(actor = USER)`），这是「模型不可自删」
         * 的结构保证（门禁 `TodoCenterTest` 用注册表真查，见该测试判据⑤）。
         */
        val UNLOCK_FREE_SILENT: Set<String> = setOf(
            "board_read", "board_write", "governance_state",
            "todo_add", "todo_list", "todo_mark_done",
            // 544：项目账本三件同理（用户 2026-11-09 派工单「三工具免解锁、不在 capabilities 清单」）
            "ledger_add", "ledger_status", "ledger_list",
            // 988：精确计算——纯函数 R0、零副作用，冷启即可调用；系统提示那句
            // 「需要算数必须调 calc」必须配一个首屏就看得见的执行体，否则等于没写。
            "calc",
        )

        /**
         * 成员在 [ToolGroupTable] 里有静态名单的组（设置页 / capabilities 名册 /
         * enable 名单的枚举口径）。
         *
         * 为什么要有这一层：MCP 是动态组（成员由连接动作写入），固定枚举里没有它的
         * 工具名；把它画进设置页会得到一个永远空着的组，写进 enable 名单则会让模型
         * 申请一个「解锁了也没东西」的组。组本身仍参与可见性判定——只是不上这几张
         * 静态名单。COMPAT 仍在 [STATIC] 里，由调用方按「没有开关」再摘。
         */
        val STATIC: List<ToolGroup> = values().filter { !it.dynamic }

        /** 按 key 找组（`capabilities` 的 enable 参数走这里；找不到就是没这个组）。 */
        fun fromKey(raw: String): ToolGroup? = values().firstOrNull { it.key == raw.trim().lowercase() }
    }
}

/**
 * name → group 的**唯一一张分组表**（§1.1「分组表只有一份」）。
 *
 * 为什么不把 group 写进 [BaopuToolCatalog.Entry]：`write_skill`（23 批）与
 * `append_persona`（58 批）要 personaFiles、免费通道的 `read` / `bash` 要按通道分支，
 * 这四条都由 [com.example.zhengdao.baopu.BaopuRuntime] 单独注册——不进 ENTRIES——
 * 组若挂在 Entry 上，这四条就得再开第二张表。一张表按名字覆盖**所有会注册进去的工具**，
 * [ToolRegistry.register] 注册时按它盖章，装配层与表内谁先谁后都不影响结果。
 *
 * 🛑 §6「孤儿工具直接红」：这张表的键集与「ENTRIES ∪ 运行时那四条」**双向相等**，
 * 初始化时就核（[checkCoverage]）。加新工具忘了分组 ⇒ 加载即抛 ⇒ 全量单测直接红，
 * 不需要等某人去点那个工具。
 */
internal object ToolGroupTable {

    /** 由装配层（BaopuRuntime）单独注册的名字——注释里写明为什么它们不在 ENTRIES。 */
    // 第二百四十八批（第四刀）：`read` / `bash` 已随 COMPAT 组退役（见 ToolGroup.COMPAT 的墓碑注释），
    // 这里同步去掉 —— 否则下面的 checkCoverage() 会判"分组表缺条目"、类初始化直接抛，整个 agent 起不来。
    val RUNTIME_REGISTERED: Set<String> = setOf("write_skill", "append_persona")

    val GROUP_OF: Map<String, ToolGroup> = mapOf(
        // ── CORE：§6 点名的最小闭环（读 / 列 / 搜 / 问人 / 计划 / 浏览器读页）＋ capabilities 本体
        "capabilities" to ToolGroup.CORE,
        "read_file" to ToolGroup.CORE,
        "list_dir" to ToolGroup.CORE,
        "search_in_files" to ToolGroup.CORE,
        "ask_user" to ToolGroup.CORE,
        "update_plan" to ToolGroup.CORE,
        "browser_open" to ToolGroup.CORE,
        "browser_snapshot" to ToolGroup.CORE,
        // 262 批：证据快照归 BROWSER 组（默认不可见，capabilities 解锁——默认可见 12 条
        // 的上下文硬卡不许破，ProgressiveToolsTest B1；取证是巡按/纠察场景，用到再解锁）
        "browser_evidence" to ToolGroup.BROWSER,
        // ── EDIT：写产物的最小闭环（写 / 改 / 图片 / 写卡）
        "write_file" to ToolGroup.EDIT,
        "edit_file" to ToolGroup.EDIT,
        "image_ops" to ToolGroup.EDIT,
        "card_build" to ToolGroup.EDIT,
        // 小说工程三件（第一百五十五批）：随 LIBRARY 组——**不许进默认可见组**：
        // ProgressiveToolsTest B1 钉死「默认 tools ≤ 12」（§2 硬卡，上下文预算），
        // novel 三件走 capabilities 解锁（与 kb/card 同款；DEFAULT_ENABLED 仍默认启用）
        "novel_create" to ToolGroup.LIBRARY,
        "novel_project" to ToolGroup.LIBRARY,
        "novel_continue" to ToolGroup.LIBRARY,
        // 第六百零九批：小说资产六件（读四件 R0 ＋ 写两件 R1 必问）。同归 LIBRARY：
        // 读四件另进 toolGroups.defaultVisibleTools（默认可见，判据⑥「自动可被模型调用」）；
        // 写两件另进 DEFAULT_DISABLED（默认关，设置里显式开）。
        "novel_roster" to ToolGroup.LIBRARY,
        "novel_relations" to ToolGroup.LIBRARY,
        "novel_timeline" to ToolGroup.LIBRARY,
        "novel_annotations" to ToolGroup.LIBRARY,
        "novel_timeline_append" to ToolGroup.LIBRARY,
        "novel_annotation_reply" to ToolGroup.LIBRARY,
        // 1076：正文写入口（唯一一件能落正文的）——同归 LIBRARY；写类 ⇒ DEFAULT_DISABLED 默认关
        // （与 609 的两件写同一房型：默认关，设置里显式开才可用）。
        "novel_chapter_write" to ToolGroup.LIBRARY,
        // 1094：单章补投影（镜像自愈）——同归 LIBRARY；写类 ⇒ 同 DEFAULT_DISABLED 默认关。
        "novel_chapter_reproject" to ToolGroup.LIBRARY,
        // 1108：claim 残留清理——删的是占位文件，写类口径同 1076/1094，默认关。
        "novel_claim_gc" to ToolGroup.LIBRARY,
        // 1109：镜像批量补投影两件——同归 LIBRARY；体检只读，补投影写类 ⇒ DEFAULT_DISABLED 默认关。
        "novel_mirror_audit" to ToolGroup.LIBRARY,
        "novel_mirror_sync" to ToolGroup.LIBRARY,
        // 649 批一：内容创作资料包检索（组默认关，靠设置开关＋本轮 L1 命中挂载）
        "pack_search" to ToolGroup.PACK,
        // 988：精确计算（纯函数 R0）。归 DATA 组（默认不可见），但进 UNLOCK_FREE_SILENT
        // ——冷启首屏就能被模型调用：系统提示写了「算数必须调 calc」，工具若藏在锁着的组里，
        // 那句话就是空话。走免解锁名单不占「默认可见 12 条」的组名额（542/544 同房型）。
        "calc" to ToolGroup.DATA,
        // ── 以下默认不可见，要 capabilities 解锁
        "browser_click" to ToolGroup.BROWSER,
        "browser_type" to ToolGroup.BROWSER,
        "browser_scroll" to ToolGroup.BROWSER,
        "browser_screenshot" to ToolGroup.BROWSER,
        // 第一百七十七批：坐标四件＋等待。同样归 BROWSER（默认不可见，capabilities 解锁）
        // ——默认可见 12 条的上下文硬卡不许破（ProgressiveToolsTest B1）
        "browser_tap" to ToolGroup.BROWSER,
        "browser_swipe" to ToolGroup.BROWSER,
        "browser_long_press" to ToolGroup.BROWSER,
        "browser_key" to ToolGroup.BROWSER,
        "browser_wait" to ToolGroup.BROWSER,
        // 228 批 B 片九件：同样归 BROWSER（默认不可见，capabilities 解锁——默认可见
        // 12 条的上下文硬卡不许破，ProgressiveToolsTest B1）
        "browser_back" to ToolGroup.BROWSER,
        "browser_forward" to ToolGroup.BROWSER,
        "browser_reload" to ToolGroup.BROWSER,
        "browser_select" to ToolGroup.BROWSER,
        "browser_hover" to ToolGroup.BROWSER,
        "browser_scroll_into_view" to ToolGroup.BROWSER,
        "browser_tabs_list" to ToolGroup.BROWSER,
        "browser_tabs_switch" to ToolGroup.BROWSER,
        "browser_tabs_close" to ToolGroup.BROWSER,
        "file_info" to ToolGroup.FILES,
        "find_files" to ToolGroup.FILES,
        // 第四百九十一批：备份/还原两件（写盘，CONFIRM；FILES 组默认不可见，capabilities 解锁）
        "export_data" to ToolGroup.FILES,
        "import_data" to ToolGroup.FILES,
        // 492 B②：索引浏览/检索归 FILES（默认不可见，capabilities 解锁——B1 硬卡不破）。
        "index_browse" to ToolGroup.FILES,
        "index_search" to ToolGroup.FILES,
        // 第三百二十二批：模型小黑板两件（`产物/.board.md` 的读写）。归 FILES——
        // 它动的就是工作区里的一件文本。默认**不可见**（B1「默认可见 ≤12」的硬卡不许破；
        // 策略层 ALLOWED 只放 CORE/EDIT/COMPAT，FILES 进不了默认面），默认**启用**（解锁即用）。
        "board_read" to ToolGroup.FILES,
        "board_write" to ToolGroup.FILES,
        // 527：治理出口（governance_state，只读 R0）——读的是本机自己的账本（与索引两件
        // 「读 search.db 的账」同一房型），归 FILES 默认不可见（B1「默认可见 ≤12」硬卡不破）。
        "governance_state" to ToolGroup.FILES,
        // 541：待办中心三件（`产物/.todo.jsonl` 的手账）——同 FILES、同「免解锁不进名册」
        // 口径（见 ToolGroup.UNLOCK_FREE_SILENT）。
        // ⚠️ `todo_confirm` **故意两处都不登记**（ENTRIES 与这张表）：它不是工具，只由界面调
        // `TodoStore.confirm(actor = USER)`。哪天有人把它当工具加进来，`TodoCenterTest` 的
        // 判据⑤（拿真注册表查这个）当场红——「模型不可自删」不靠注释守。
        "todo_add" to ToolGroup.FILES,
        "todo_list" to ToolGroup.FILES,
        "todo_mark_done" to ToolGroup.FILES,
        // 544：项目账本三件（`.zd-ledger.jsonl` 的工作账）——同 FILES、同「免解锁不进名册」口径。
        // ⚠️ `ledger_archive` **故意两处都不登记**（ENTRIES 与这张表）：它不是工具，只由界面调
        // `LedgerStore.archive(actor = USER)`。哪天有人把它当工具加进来，`LedgerCenterTest`
        // 那条「注册表里没有 ledger_archive」当场红——「归档只有用户能点」不靠注释守。
        "ledger_add" to ToolGroup.FILES,
        "ledger_status" to ToolGroup.FILES,
        "ledger_list" to ToolGroup.FILES,
        "move_path" to ToolGroup.FILES,
        "convert_encoding" to ToolGroup.FILES,
        "delete_path" to ToolGroup.FILES,
        // 第二百六十九批：打包/解包归 FILES（默认不可见，capabilities 解锁——B1「默认可见 ≤12」硬卡不破）
        "archive_pack" to ToolGroup.FILES,
        "archive_extract" to ToolGroup.FILES,
        // 第二百八十八批：复制/批量/整理五件归 FILES（默认不可见，capabilities 解锁——B1 硬卡不破）。
        // organize_preview 是 FREE 只读，但同组同口径进同一名单（分组表只有一张）。
        "copy_path" to ToolGroup.FILES,
        "bulk_move" to ToolGroup.FILES,
        "bulk_copy" to ToolGroup.FILES,
        "organize" to ToolGroup.FILES,
        "organize_preview" to ToolGroup.FILES,
        "book_outline" to ToolGroup.LIBRARY,
        "library_list" to ToolGroup.LIBRARY,
        "library_organize" to ToolGroup.LIBRARY,
        // 知识库 v2 两件套（第一百二十八批）：同资料库组，默认不可见（要 capabilities 解锁）
        "kb_index" to ToolGroup.LIBRARY,
        "kb_search" to ToolGroup.LIBRARY,
        // ── 621：剧本五件（原创＋小说改编），同归 LIBRARY ──────────────────
        // 为什么不新开一个 SCRIPT 组：组只决定**可见性**，剧本与小说工程是同一类"作品工程"，
        // 同组同口径（默认不可见、capabilities 解锁、默认启用）最省一次枚举+文案+名册改动；
        // 新组的唯一收益是设置页多一行标题，代价是四处表与名册都要跟着加一层。
        "script_outline" to ToolGroup.LIBRARY,
        "script_approve" to ToolGroup.LIBRARY,
        "script_write" to ToolGroup.LIBRARY,
        "script_export" to ToolGroup.LIBRARY,
        "script_trace" to ToolGroup.LIBRARY,
        // 第一百五十八批：文生图（Gemini 原生生图；默认不可见，capabilities 解锁）
        "generate_image" to ToolGroup.IMAGE,
        // 第一百八十六批：确定性绘图/表格（本地排 SVG/HTML；默认不可见，capabilities 解锁）
        "render_artifact" to ToolGroup.DRAW,
        "draw_chart" to ToolGroup.DRAW,
        "draw_table" to ToolGroup.DRAW,
        "card_inspect" to ToolGroup.CARD,
        "card_export" to ToolGroup.CARD,
        // 597：立绘外貌两件（portrait_look 本地特征＋一致性只读；portrait_appearance
        // 草稿/视觉描述/进卡）——归 CARD（默认不可见，capabilities 解锁——B1 硬卡不破）
        "portrait_look" to ToolGroup.CARD,
        "portrait_appearance" to ToolGroup.CARD,
        // 610：通读两件——novel_readthrough 预检（FREE 只读，预算/编码/切分异常逐条报）；
        // novel_readthrough_run 真开跑（CONFIRM：会多次调模型＋写 jsonl）。
        // 归 LIBRARY（默认不可见，capabilities 解锁——B1 硬卡不破）
        "novel_readthrough" to ToolGroup.LIBRARY,
        "novel_readthrough_run" to ToolGroup.LIBRARY,
        // 58 批 C 层「追加-only」人设通道：与 write_skill 同属自写类，同一组、同样默认不可见
        // （合流时补的分组——补不上 checkCoverage 直接抛，这是 §6「孤儿工具直接红」在跑）
        "write_skill" to ToolGroup.SKILL,
        "append_persona" to ToolGroup.SKILL,
        // 654：模型提交口两件——与 write_skill 同组（「把学到的东西写下来」这一族）：
        // learn_draft_submit 只进草稿区（不转正）、learn_trace_summary 只读轨迹摘要。
        "learn_draft_submit" to ToolGroup.SKILL,
        "learn_trace_summary" to ToolGroup.SKILL,
        "preview_local_file" to ToolGroup.PREVIEW,
        // 1344：与 preview_local_file 同组、同一条显示通道（玄览本地预览页签）。
        "projection_open" to ToolGroup.PREVIEW,
        // 第一百二十七批：多 Agent 协作（run_subtasks）。默认不可见——大任务才用得到，
        // 小任务模型看不见它就不会瞎拆（渐进披露，见 ToolGroup.AGENT 注释）。
        "run_subtasks" to ToolGroup.AGENT,
        // 614（549 遗留的配套三行之二）：外部 A2A 委派同归 AGENT——默认不可见（解锁才露面），
        // 破不了 B1「默认可见 ≤12」那张硬卡；派到外部 agent 的活也是「协作」，不是本地工具的一个分支。
        "delegate_peer_task" to ToolGroup.AGENT,
        // 648（G-572-4）：准入考试的独立入口同归 AGENT——它与 delegate_peer_task 是同一件事的
        // 两半（一个摸底、一个派活），分组的理由一个字不少；默认不可见，破不了 B1 那张硬卡。
        "exam_peer_agent" to ToolGroup.AGENT,
        // 第一百九十五批：查询只读工具（LOGISTICS 组，默认不可见，capabilities 解锁）。
        // 不进 CORE ⇒ 默认可见 12 条的硬卡不破。
        "logistics_query" to ToolGroup.LOGISTICS,
        // ── 第二百一十八批：工具补齐 v1（六件；四档档位在各 spec 的 riskTier，
        //    等 219 合入对上。默认全部不可见——B1 的「默认可见 ≤12」硬卡不许破。）
        "sheet_read" to ToolGroup.DATA,       // R0 只读
        // 第二百三十二批：通用表格问答（同样只读用户的表 ⇒ 归 DATA；默认不可见，B1 硬卡不破）
        "table_query" to ToolGroup.DATA,
        "search_web" to ToolGroup.WEBSEARCH,  // R0 只读（走网络，日志只记哈希）
        "schedule_task" to ToolGroup.SCHEDULE, // R2 无人值守必确认
        "event_trigger" to ToolGroup.SCHEDULE, // R2 无人值守必确认（399 事件触发源）
        "clipboard_write" to ToolGroup.DEVICE, // R1
        "notify" to ToolGroup.DEVICE,          // R1
        "phone_dial" to ToolGroup.DEVICE,      // R1 只开拨号盘
        // ── 第二百二十四批：表单填写（只填不提交；按钮人点）──────────────
        // 归 BROWSER 组：它改的是玄览里的页面状态，和 browser_type 同一类风险面。
        // 默认不可见（要 capabilities 解锁）⇒ B1「默认可见 ≤12」的硬卡不破。
        "form_fill" to ToolGroup.BROWSER,      // R2
        // ── 228 批 C 片：示教/回放五件（同 BROWSER：动的都是玄览页面＋信任名单）──
        // 默认不可见（capabilities 解锁）⇒ B1 硬卡不破。
        "teach_record_start" to ToolGroup.BROWSER,   // R0＋信任闸
        "teach_correct_apply" to ToolGroup.BROWSER,  // 624C：纠正编辑（R1 写技能库）
        "teach_correct_resume" to ToolGroup.BROWSER, // 624C：从第 N 步重跑（R2 页面动作）
        "teach_record_stop" to ToolGroup.BROWSER,    // R0
        "teach_skill_save" to ToolGroup.BROWSER,     // R1 写技能库
        "browser_replay_skill" to ToolGroup.BROWSER, // R2 自动执行＋拒点提交
        "teach_site_trust" to ToolGroup.BROWSER,     // R1 授权类
        // ── 622：动作脚本导出/导入两件（同 BROWSER；写产物区/写技能库，闸在交换层）──
        "teach_skill_export" to ToolGroup.BROWSER,   // R1 写 产物/玄览脚本/
        "teach_skill_import" to ToolGroup.BROWSER,   // R1 写技能库（schema/凭证/不可逆/入库四道闸）
        // ── 502：MCP 自配五件（CORE，默认可见）——「零新增 UI 入口」的本体。
        // 不放 MCP 动态组的原因：动态组要等第一台连上才可见，模型拿不到 mcp_add_server
        // 就是死锁；写类进 defaultVisibleTools 又被 register() 的 fail-closed 只读闸拦死。
        "mcp_list" to ToolGroup.CORE,           // R0 只读
        "mcp_add_server" to ToolGroup.CORE,     // R3 对外连接（必问一次）
        "mcp_connect" to ToolGroup.CORE,        // R1 对外动作
        "mcp_disconnect" to ToolGroup.CORE,     // R1 清令牌
        "mcp_set_token" to ToolGroup.CORE,      // R3 账号语义
        // ── 第六百三十二批：轻办公两件（docx/xlsx 写出）──
        // 归 FILES：默认不可见（capabilities 解锁），但**只写工作区 产物/**——
        // 不动用户既有文件、不联网，所以矩阵 R1；两件都 CONFIRM（每次一张卡）。
        "docx_write" to ToolGroup.FILES,        // R1 生成 Word
        "xlsx_write" to ToolGroup.FILES,        // R1 生成 Excel
        // ── 第六百四十二批：轻办公二期（模板替换）──
        // 与 docx_write 同组同档：读用户模板、只写 产物/，不动原件、不联网 ⇒ R1＋CONFIRM。
        "docx_template" to ToolGroup.FILES,
    )

    /**
     * **可开关工具名**（第四百一十三批）——设置页文案表与「目录 ↔ 标签表不漂移」门禁的
     * 唯一目录源。
     *
     * 为什么是这一句而不是 `ToolRegistry.all()`：`all()` 是**运行期实例**的方法（要装配层、
     * 要 Context），设置页按第五十九批的裁定不造注册表（造了会把全局 `CapabilitiesTool.sink`
     * 指到页面临时实例上）。静态口径的等价物就是本表：`ENTRIES` 的表序 ＋ 运行时单独注册
     * 的那两条（`write_skill` / `append_persona`）——与 [checkCoverage] 用的是同一个集合，
     * 所以「表齐全」与「文案齐全」两件事不会各算一套。
     *
     * 不含 MCP 动态工具：它们的名字要等用户连上某个 server 才存在，静态表里没有，
     * 也就没有固定的文案可补（[ToolGroup.MCP] 的 `dynamic` 语义）。
     */
    fun switchableNames(): List<String> =
        BaopuToolCatalog.ENTRIES.map { it.name } + RUNTIME_REGISTERED.sorted()

    /** 该组里的工具名（保持 ENTRIES 的表序，稳定 ⇒ tools 数组顺序不乱、缓存友好）。 */
    fun namesOf(group: ToolGroup): List<String> =
        BaopuToolCatalog.ENTRIES.map { it.name }
            .filter { GROUP_OF[it] == group }
            .plus(RUNTIME_REGISTERED.filter { GROUP_OF[it] == group }.sorted())

    /**
     * **给人看的那份组内名单**（542）——[namesOf] 去掉免解锁那几件。
     *
     * 用户口径（2026-11-08）：「设置页工具组里**移掉** `board_read`/`board_write` 两行
     * （工具组不出现；注册和 `RiskMatrix` 行保留）」。
     *
     * 为什么要单开一个函数、而不是直接把 [namesOf] 过滤掉：那张是**组成员表**，注册、
     * 可见性、`ToolFallback` 的"换一个同组工具"、风险矩阵分档都按它算真值——把名字从
     * [namesOf] 里删掉，等于让"这件的组是谁"变成另一套口径。这里只在**展示口径**上少念名：
     * 「设置页那张工具组清单里看不见它」，但它仍是 FILES 的成员、仍注册、矩阵仍有它的行。
     *
     * 谁在用：设置页（`BaopuSettingsScreen` 的 `toolMembersOf`）。`capabilities` 名册不用它——
     * 那边是另一处过滤（同样按 [ToolGroup.UNLOCK_FREE_SILENT] 摘），两处各自只影响自己的文案。
     */
    fun displayNamesOf(group: ToolGroup): List<String> =
        namesOf(group).filter { it !in ToolGroup.UNLOCK_FREE_SILENT }

    /**
     * 覆盖率自检（§6 孤儿工具直接红）：表里列的名字必须**恰好**等于
     * 「ENTRIES 全部」∪「[RUNTIME_REGISTERED] 四条」——少一个（漏分组）与多一个
     * （分组表里躺着个已删的工具）都算红。
     */
    fun checkCoverage(): String? {
        val declared = BaopuToolCatalog.ENTRIES.map { it.name }.toSet() + RUNTIME_REGISTERED
        val missing = declared - GROUP_OF.keys
        val stale = GROUP_OF.keys - declared
        // 542：免解锁名单里的名字必须真在这一张分组表里——写错一个字母就是「静默失效」
        // （那件工具既不会默认可见、也不会报错），所以在这一处 fail closed。
        val ghost = ToolGroup.UNLOCK_FREE_SILENT - GROUP_OF.keys
        return when {
            missing.isNotEmpty() -> "这些工具没有分组（孤儿工具）：${missing.sorted()}"
            stale.isNotEmpty() -> "分组表里这些名字根本没注册（过期条目）：${stale.sorted()}"
            ghost.isNotEmpty() -> "免解锁名单里的名字没有分组（写错了？）：${ghost.sorted()}"
            else -> null
        }
    }

    init {
        checkCoverage()?.let { error("ToolGroupTable 分组表不完整：$it") }
    }
}

/**
 * 用户侧开关的**快照**（§1.6：组开关与单工具开关并存）。
 *
 * 两种开关、一条链：可见性只由 [visibleTools] 一处算，这里就是它的「用户开关」入参——
 * 组关掉了 ⇒ 组里每个工具都不可见，且 `capabilities` 也解不开（§1.4）；
 * 单工具关掉了 ⇒ 只有那个工具不可见，同组其余照常。
 */
internal data class ToolUserSettings(
    val disabledNames: Set<String> = emptySet(),
    val disabledGroups: Set<ToolGroup> = emptySet(),
    /**
     * 用户**长期同意开启**的组（第九十七批：御批卡选「一直」的落点，设置页组开关同步）。
     *
     * 与 [disabledGroups] 是两件事：approved = 「我允许它用」，disabled = 「我不许它用」；
     * 两者都空 ⇒ 高频组之外的组就是「已锁」（默认不发给模型，抱朴要用时会弹卡申请）。
     */
    val approvedGroups: Set<ToolGroup> = emptySet(),
)

/**
 * 会话解锁存储（§1.4：解锁状态**按会话**，新会话回默认）。
 *
 * 为什么是接口而不是直接 SharedPreferences：注册表零 Android 依赖（JVM 直测），
 * Context 只能出现在装配层 ⇒ Android 实现（`BaopuToolUnlocks`）在
 * [com.example.zhengdao.baopu.BaopuRuntime]，与 [ToolPrefs] 的 `BaopuToolPrefs` 同房。
 *
 * 🛑 §4 打回第三条：**不许全局共享**（那会串会话）。key 就是 sessionId。
 */
internal interface GroupUnlockStore {
    /** 本会话已解锁的组（默认可见组不在这里——那是 [ToolGroup.DEFAULT_VISIBLE]）。 */
    fun unlocked(sessionId: Long): Set<ToolGroup>

    /** 解锁（只增不减：解锁是累加的，用户没有「重新收起」的入口，下一会话自然回默认）。 */
    fun unlock(sessionId: Long, groups: Collection<ToolGroup>)

    /** 清掉一个会话的解锁（会话删除时顺带清，不留垃圾）。 */
    fun clear(sessionId: Long)

    /**
     * 把某几个组**从所有会话**的解锁格里撤掉（第九十七批 §3.5：设置页手动关组 ⇒
     * 「会话内已解锁的一并失效」）。
     *
     * 默认实现什么都不做：老实现与测试假件不必改；生产实现（`BaopuToolUnlocks`）
     * 按 `session:` 前缀扫一遍 SP 键。
     */
    fun relockAll(groups: Collection<ToolGroup>) {}
}

/** 内存实现（单测与无 Context 环境用；进程内生效，不持久）。 */
internal class InMemoryGroupUnlocks(
    initial: Map<Long, Set<ToolGroup>> = emptyMap(),
) : GroupUnlockStore {
    private val bySession = initial.toMutableMap()

    override fun unlocked(sessionId: Long): Set<ToolGroup> = bySession[sessionId] ?: emptySet()

    override fun unlock(sessionId: Long, groups: Collection<ToolGroup>) {
        if (groups.isEmpty()) return
        bySession[sessionId] = unlocked(sessionId) + groups
    }

    override fun clear(sessionId: Long) {
        bySession.remove(sessionId)
    }

    override fun relockAll(groups: Collection<ToolGroup>) {
        if (groups.isEmpty()) return
        val drop = groups.toSet()
        bySession.keys.toList().forEach { sid ->
            val cur = bySession[sid] ?: return@forEach
            bySession[sid] = cur - drop
        }
    }

    /** 只看快照（门禁与单测用：证明解锁确实按 sessionId 分格，不是一格共用）。 */
    fun snapshot(): Map<Long, Set<ToolGroup>> = bySession.toMap()
}

/**
 * **唯一一条工具可见性计算链**（§2 源码门禁的靶心）。
 *
 * 可见 = 组没被用户关掉 ∧ 工具没被用户关掉 ∧（组默认可见 ∪ 组已在本会话解锁）。
 *
 * 542：第四条通路是**工具级免解锁**（[ToolGroup.UNLOCK_FREE_SILENT]：小黑板两件与治理出口）——
 * 它们不靠组解锁、也不进名册，所以那条并集一个字没动，只在最后多一个 `||`。
 * 用户两道开关排在它**前面**判：关掉 FILES 组，免解锁这几件也一起消失（用户开关优先）。
 *
 * 纯函数：吃三样输入（表、用户开关、本会话解锁），零 Android、零 IO ⇒ JVM 直测
 * §2 要求的三组用例（默认 / 解锁 / 用户关闭）。
 *
 * ⚠️ 三个出口都必须走它——[ToolRegistry.toolsJsonOpenAi] / [ToolRegistry.toolsJsonAnthropic]
 * （请求侧）与 [ToolRegistry.find]（执行侧的「未解锁就明说」）。谁再另写一遍 filter，
 * 就是 §4 打回第四条「另起第二条工具过滤链」。判据本体是 [isVisibleTool]，
 * [visibleTools] 只是它的整表版本——两者永远同进同退。
 */
internal fun isVisibleTool(
    spec: ToolSpec,
    settings: ToolUserSettings,
    unlockedGroups: Set<ToolGroup>,
): Boolean {
    // 第九十七批：可见 = 默认可见 ∪ 长期同意 ∪ 本会话已解锁（三种授权同一档）；
    // 组开关与单工具开关仍各自能否决——那两条判据在下面两行，一个字没动。
    // 157：再加**工具级默认可见**第三条件（library_list/kb_search；组仍锁）。
    // 542：再加**工具级免解锁**第四条件（board_read/board_write/governance_state）。
    // 用户的两道开关照旧压得住它：disabledNames / disabledGroups 先判。
    val visibleGroups = ToolGroup.DEFAULT_VISIBLE + settings.approvedGroups + unlockedGroups
    return spec.name !in settings.disabledNames &&
        spec.group !in settings.disabledGroups &&
        (
            spec.group in visibleGroups ||
                spec.name in ToolGroup.DEFAULT_VISIBLE_TOOLS ||
                spec.name in ToolGroup.UNLOCK_FREE_SILENT
            )
}

/** 整表版（[isVisibleTool] 的 filter；tools 数组由它产出，顺序 = 表顺序）。 */
internal fun visibleTools(
    catalog: List<ToolSpec>,
    settings: ToolUserSettings,
    unlockedGroups: Set<ToolGroup>,
): List<ToolSpec> = catalog.filter { isVisibleTool(it, settings, unlockedGroups) }

/**
 * 这个工具**为什么没进 tools 数组**（第一百八十八批 §1.7：运行期快照的 filtered 列）。
 *
 * 与 [isVisibleTool] 是**同一个判据的两面**：可见 ⇔ 原因为空。写成 when 的
 * 三个臂就是可见性公式的三个否条件（用户开关优先：被明确关掉的不该被指路成
 * 「解锁一下就能用」——与 [ToolRegistry.find] 的两条拒绝同序）。
 *
 * ⚠️ 不许在这里另写一套过滤条件：谁改可见性公式，必须同改两边（一致性有
 * 单测钉：`FilteredReasonConsistencyTest` 对全表断言 可见 ⇔ 原因为空）。
 */
internal fun filteredReasonOf(
    spec: ToolSpec,
    settings: ToolUserSettings,
    unlockedGroups: Set<ToolGroup>,
): String? = when {
    spec.name in settings.disabledNames -> "用户关闭"
    spec.group in settings.disabledGroups -> "组被用户关闭"
    spec.group !in (
        ToolGroup.DEFAULT_VISIBLE + settings.approvedGroups + unlockedGroups
        ) &&
        spec.name !in ToolGroup.DEFAULT_VISIBLE_TOOLS &&
        spec.name !in ToolGroup.UNLOCK_FREE_SILENT -> "组未解锁"

    else -> null
}

/**
 * 工具执行结果（执行器的唯一出口形状）。
 *
 * 三种结局分开是因为**处理方式完全不同**：
 * - [Ok] 正常回灌（走围栏 wrap）；
 * - [Failed] 可重试×1（错误原文回灌让模型换路，程枢版 §8）；
 * - [Rejected] 越界/权限被拒 ⇒ **终止本轮**（程枢版 §8：路径越界终止本轮并 RunLog），
 *   与"失败重试"混在一起会让模型反复撞同一堵墙。
 */
sealed interface ToolOutcome {
    /**
     * 成功（第一百七十七批加了 [imageRelPaths]）。
     *
     * [imageRelPaths] 是**引擎要读进模型的图片**（工作区/截屏目录相对路径）：
     * `browser_screenshot` 截完把路径放这里，RunEngine 的 Done 分支据此把像素塞进
     * `turnImages`。默认空 ⇒ 本参数出现之前的所有调用点行为**逐字不变**。
     */
    data class Ok(
        val text: String,
        val imageRelPaths: List<String> = emptyList(),
    ) : ToolOutcome
    data class Failed(val error: String) : ToolOutcome
    data class Rejected(val reason: String) : ToolOutcome
}

/** 工具超时口径（程枢版 §2 刹车数值：文件类 5s / 浏览器类 20s）。 */
object ToolTimeout {
    const val FILE_MS = 5_000L
    const val BROWSER_MS = 20_000L

    /**
     * 生图（第一百五十八批）：一次请求常见 10–60 秒。
     *
     * 不能用 [FILE_MS]（5 秒）：它会把正常生成判成超时，且模型会以为「工具坏了」去重试——
     * 重试一次就是再烧一张的额度。180 秒覆盖慢网下的长尾，也不至于把单线程工具池占太久。
     */
    const val IMAGE_MS = 180_000L

    /**
     * 画板/图表/表格（第一百八十六批）：本地排版＋可选 PNG 栅格。
     *
     * 为什么不复用 [FILE_MS]（5 秒）：`png=true` 时要在无头 WebView 沙箱里加载并截一张
     * 1080 宽的位图（最高 6000 px）再编码 PNG，慢机上单这一项就可能吃掉几秒；判成超时
     * 会让模型以为工具坏了去重画（白画一遍）。也不升到 [IMAGE_MS]：这里没有任何网络等待。
     * 20 秒留给沙箱的 15 秒上限＋落盘/预览的余量。
     */
    const val DRAW_MS = 20_000L

    /**
     * 示教回放（第二百二十八批 C 片）：一次回放是「N 步 ×（定位＋动作＋expect 轮询）」。
     *
     * 不能用 [BROWSER_MS]（20 秒）：单步就可能吃掉几秒（expect 轮询上限 3 秒＋每步取证），
     * 多步技能正常也要几十秒。120 秒封顶的另一半理由：单线程工具池被占太久会拖住
     * 其它工具轮次——更长的技能该拆成几次回放，而不是把超时调大。
     */
    const val REPLAY_MS = 120_000L

    /**
     * 打包/解包（第二百六十九批）：一次要把几百 MB 从盘上读一遍、再写一遍。
     *
     * 为什么不能复用 [FILE_MS]（5 秒）：5 秒连一个 500 MB 的 mp4 都拷不完，会被判「工具坏了」；
     * 为什么封顶 120 秒：手机闪存顺序读写约 300–800 MB/s，2 GB 的包也在 30 秒内；再慢就是
     * 「这个包不该在手机上处理」，让它如实超时，而不是把单线程工具池占死十分钟。
     */
    const val ARCHIVE_MS = 120_000L

    /**
     * 复制/批量/整理（第二百八十八批）：一次要把几百 MB 到 1 GB 从盘上读一遍、再写一遍。
     *
     * 为什么不能复用 [FILE_MS]（5 秒）：5 秒连一个 1 GB 的视频都拷不完（判据①点名
     * 「复制 1GB 不崩」），会被判「工具坏了」引来无意义的重试；为什么与 [ARCHIVE_MS]
     * 同取 120 秒：手机闪存顺序读写约 300–800 MB/s，1 GB 在 5 秒量级、慢盘也有几十秒
     * 余量；批量是「每文件一次系统调用」，几百个小文件的开销也在这个量级内。
     */
    const val COPY_MS = 120_000L

    /**
     * **等用户**的回答上限（第四十八批 P0-1）：确认超时 + 5 秒余量。
     *
     * 为什么单独一条：`ask_user` 的超时不是「工具执行超时」，而是「用户响应时限」——
     * 引擎自己最多等 [RunRules.CONFIRM_TIMEOUT_MS]（15 分钟）后返回 null，工具必须
     * 比它多留 5 秒把「没人回答」如实回灌。复用 [FILE_MS]（5 秒）会让每次点卡都先
     * 被判「执行超时」，且单线程工具池被占死 15 分钟、后续工具逐个 5 秒排队超时
     * （2026-10-19 全量审计 §一 P0-1）。
     */
    const val CONFIRM_MS = RunRules.CONFIRM_TIMEOUT_MS + 5_000L
}

/**
 * 一个工具的完整描述（程枢版 §5：名称 ＋ Schema ＋ 权限级 ＋ 超时 ＋ 执行器）。
 *
 * [description] 是**写进系统提示的提示词**（评估补录：外部工具描述是注入面）——
 * 内置工具的描述由本仓自己写，长度仍受 ≤500 字符自律上限约束（见 [MAX_DESC]）。
 */
data class ToolSpec(
    val name: String,
    val description: String,
    val inputSchema: JSONObject,
    val permission: ToolPermission = ToolPermission.FREE,
    val timeoutMs: Long = ToolTimeout.FILE_MS,
    /**
     * 能力组（第五十九批 §1.1）。
     *
     * 默认值是 [ToolGroup.CORE] 只为让工具实现文件不改动也能编译（红线：本批不碰工具
     * 实现）；真正的组**由注册表在 [ToolRegistry.register] 时按 [ToolGroupTable] 盖章覆盖**，
     * 所以没有任何工具会带着这个默认值进入运行态——漏分组由
     * [ToolGroupTable.checkCoverage] 在类加载时就抛，不等运行。
     */
    val group: ToolGroup = ToolGroup.CORE,
    /**
     * **只读分类**（第九十二批 §1）：这个工具会不会改盘。
     *
     * 默认 `false` ＝ **按写处理**（保守）——一个工具登记时忘了标，只会让它更安全
     * （独占、不和别的工具并行），不会让写工具混进读并行里去。
     *
     * 口径是「改不改盘」，不是「改不改状态」：
     * - `write_file` / `edit_file` / `move_path` / `delete_path` / `image_ops` /
     *   `convert_encoding` / `library_organize` / `card_export` / `card_build` ⇒ false（缺省）；
     * - `read_file` / `list_dir` / `search_in_files` / `find_files` / `book_outline` /
     *   `file_info` / `card_inspect` / `library_list` ⇒ true；
     * - **会改内存/界面状态但不动盘**的（`browser_*` 改页面、`preview_local_file` 切页签、
     *   `capabilities` 改会话解锁、`update_plan` 改计划卡、`ask_user` 弹卡等人）也标 true
     *   —— 它们是「只读盘」，但**不许并行**（见 [parallelSafe]）。
     */
    /**
     * 四档风险档（第二百一十八批 · 协作注意 #1）：**只在本仓的工具注册处标注**，供
     * 219 风险矩阵合入时对上（R0 只读／R1 递到手上有痕迹／R2 无人值守必确认／R3 有真实世界后果）。
     * 空串＝本批之前的存量工具（矩阵归 173/219 管，本批不回填）。**未分类按 R2 必问**（fail-closed）
     * 的判定逻辑在 219，不在这——这里只是标签。
     */
    val riskTier: String = "",
    val readOnly: Boolean = false,
    /**
     * **可并行标记**（第九十二批 §1）：能不能和别的读工具**同时**跑。
     *
     * 默认 `false` ＝ 不并行（保守）。只有「纯文件读」这几个标了 true：
     * 它们之间没有共享可变状态，两个 `read_file` 同时开不会互相踩。
     *
     * ⚠️ 为什么不能只凭 [readOnly] 判并行：`browser_snapshot` / `browser_screenshot`
     * 都只读，但它们抢**同一个 WebView**；`preview_local_file` 要切玄览页签；
     * `ask_user` 会阻塞等人十五分钟——把它们塞进并行段就是拿「读」当万能许可。
     * 两条标记的**依赖关系**由 `ToolScheduling.classificationErrors` 机检：
     * `parallelSafe = true` 而 `readOnly = false`，或并行标记落在 CONFIRM 工具上 ⇒ 直接红。
     */
    val parallelSafe: Boolean = false,
    /**
     * 用户在**确认卡**上批准之后、执行器开跑之前调一次（第一百二十三批）。
     *
     * 为什么要有它：MCP 外部工具的「授权」发生在现有 `ConfirmFlow` 里，但执行器
     * 自己也要有一道闸（防绕过 Guard 直调）。`GuardPipeline.executeApproved` 是
     * **唯一**会调本钩子的入口——`execute` 遇到 CONFIRM 只回 NeedsConfirm、不执行；
     * 直接调 `executor` 也不会经过这里。默认 null ⇒ 既有工具一个字都不用改。
     */
    val onUserApproved: (() -> Unit)? = null,
    val executor: (JSONObject) -> ToolOutcome,
) {
    companion object {
        /** 单工具描述长度上限（评估补录：防超长描述吃掉上下文预算）。 */
        const val MAX_DESC = 500
    }
}

/**
 * JSON Schema 最小校验器（**纯函数**，无 Android/OkHttp，JVM 直测）。
 *
 * 手写不引库的理由：零新增依赖是红线；且校验语义必须与协议 B 兜底共用一张表
 * （协议 B 的 JSON 块过的是同一个校验器）。覆盖：
 * - `type`：object / string / integer / number / boolean / array；
 * - `required`：缺字段即错（错误原文里点名缺哪个）；
 * - `properties` 逐个类型校验 + `enum`  membership + `minimum`/`maximum`；
 * - `additionalProperties: false` ⇒ **未知参数一律拒绝**（模型幻觉出的参数名不能直通，
 *   否则它会以为参数生效了——负例演练①的靶子就是这个分支）。
 */
internal object SchemaCheck {

    /** @return null = 通过；非 null = 错误原文（回灌给模型，人话 + 哪个参数错在哪）。 */
    fun validate(schema: JSONObject, args: JSONObject): String? {
        if (!schema.optString("type").equals("object", ignoreCase = true)) {
            return "工具 schema 的顶层 type 必须是 object（注册表配置错误，不是模型错）"
        }
        // 329 拆分：三段校验顺序与原内联版一致，错误原文逐字相同。
        requiredProblem(schema, args)?.let { return it }
        unknownParamProblem(schema, args)?.let { return it }
        typeProblems(schema, args)?.let { return it }
        return null
    }

    /** 329 拆出：required 检查（缺字段即错，错误原文点名缺哪个）。 */
    private fun requiredProblem(schema: JSONObject, args: JSONObject): String? {
        val required = schema.optJSONArray("required")
        if (required != null) {
            for (i in 0 until required.length()) {
                val key = required.optString(i)
                if (key.isNotEmpty() && !args.has(key)) {
                    return "缺少必填参数「$key」"
                }
            }
        }
        return null
    }

    /** 329 拆出：additionalProperties=false 时的未知参数拒绝（模型幻觉参数不能直通）。 */
    private fun unknownParamProblem(schema: JSONObject, args: JSONObject): String? {
        if (schema.optBoolean("additionalProperties", true)) return null
        val props = schema.optJSONObject("properties") ?: JSONObject()
        for (key in args.keys()) {
            if (!props.has(key)) {
                return "未知参数「$key」（本工具不接受这个参数；可用参数：${props.keys().asSequence().joinToString("、")}）"
            }
        }
        return null
    }

    /** 329 拆出：逐参数类型/取值校验（typeMismatch 单参数口径不变）。 */
    private fun typeProblems(schema: JSONObject, args: JSONObject): String? {
        val props = schema.optJSONObject("properties") ?: JSONObject()
        for (key in props.keys()) {
            if (!args.has(key)) continue
            val ps = props.optJSONObject(key) ?: continue
            val v = args.opt(key) ?: continue
            typeMismatch(key, ps, v)?.let { return it }
        }
        return null
    }

    /** 单参数类型/取值校验；通过返回 null。 */
    private fun typeMismatch(key: String, ps: JSONObject, v: Any): String? {
        val t = ps.optString("type")
        val bad = fun(expect: String): String = "参数「$key」类型不对：期望 $expect，实到 ${describe(v)}"
        when (t) {
            "string" -> if (v !is String) return bad("字符串")
            "integer" -> if (v !is Int && v !is Long) return bad("整数")
            "number" -> if (v !is Number) return bad("数字")
            "boolean" -> if (v !is Boolean) return bad("布尔值")
            "array" -> if (v !is JSONArray) return bad("数组")
            "object" -> if (v !is JSONObject) return bad("对象")
        }
        // enum
        ps.optJSONArray("enum")?.let { en ->
            if (v is String && (0 until en.length()).none { en.optString(it) == v }) {
                return "参数「$key」取值不在允许范围（${(0 until en.length()).joinToString("、") { en.optString(it) }}）"
            }
        }
        // integer 范围
        if ((t == "integer" || t == "number") && v is Number) {
            ps.optDouble("minimum", Double.NaN).let { if (!it.isNaN() && v.toDouble() < it) return "参数「$key」不能小于 ${fmt(it)}" }
            ps.optDouble("maximum", Double.NaN).let { if (!it.isNaN() && v.toDouble() > it) return "参数「$key」不能大于 ${fmt(it)}" }
        }
        return null
    }

    private fun describe(v: Any): String = when (v) {
        is String -> "字符串"
        is Int, is Long -> "整数"
        is Double, is Float -> "小数"
        is Boolean -> "布尔值"
        is JSONArray -> "数组"
        is JSONObject -> "对象"
        else -> v.javaClass.simpleName
    }

    private fun fmt(d: Double): String = if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else d.toString()
}

/**
 * 工具开关存储（刀 2 追加包：工具集「表＋开关」的存储侧）。
 *
 * 为什么抽接口：注册表本身零 Android 依赖（JVM 直测），SharedPreferences
 * 不能进到这里 ⇒ 接口留在本文件，Android 侧实现（`BaopuToolPrefs`）在
 * [com.example.zhengdao.baopu.BaopuRuntime]——装配层才有 Context。
 *
 * 语义：存的是「被用户关掉的工具名」集合（关是显式动作，开是默认）。
 */
internal interface ToolPrefs {
    fun isDisabled(name: String): Boolean
    fun setDisabled(name: String, disabled: Boolean)
    fun disabledNames(): Set<String>

    /**
     * 被用户**整组**关掉的组（第五十九批 §1.6：设置页组开关的落点）。
     *
     * 语义与单工具开关同一条链（见 [visibleTools]）：组关 ⇒ 组内工具一律不可见，
     * 且 `capabilities` 也解不开（§1.4「用户既有开关仍然优先」）。
     * 默认实现返回空集 = 组开关全开（刀 2 时代没有组开关，存量实现不必改）。
     */
    fun disabledGroups(): Set<ToolGroup> = emptySet()

    /** 改组开关（热改，与单工具开关同一时机生效：下一轮请求）。 */
    fun setGroupDisabled(group: ToolGroup, disabled: Boolean) {}

    /**
     * 用户**长期同意**开启的组（第九十七批：御批卡「一直」与设置页组开关的落点）。
     *
     * 默认实现返回空集 = 没有任何组被长期授权（高组一律「已锁」）——刀 2/59 批时代的
     * 存量实现不必改就能编译，语义也正是新口径的默认值。
     */
    fun approvedGroups(): Set<ToolGroup> = emptySet()

    /** 写长期同意（热改；设置页与御批卡共用这一处）。 */
    fun setGroupApproved(group: ToolGroup, approved: Boolean) {}
}

/** 内存实现（单测与无 Context 环境用；进程内生效，不持久）。 */
internal class InMemoryToolPrefs(
    initial: Set<String> = emptySet(),
    initialGroups: Set<ToolGroup> = emptySet(),
    initialApproved: Set<ToolGroup> = emptySet(),
    /** 609：用户**显式开过**的名字（只对 DEFAULT_DISABLED 里的默认关件有意义）。 */
    initialEnabled: Set<String> = emptySet(),
) : ToolPrefs {
    private val disabled = initial.toMutableSet()
    private val enabled = initialEnabled.toMutableSet()
    private val disabledGroups = initialGroups.toMutableSet()
    private val approvedGroups = initialApproved.toMutableSet()

    // 609 三态：显式关 > 显式开 > 默认（DEFAULT_DISABLED 里的默认关，其余默认开）
    override fun isDisabled(name: String): Boolean =
        name in disabled || (name in BaopuToolCatalog.DEFAULT_DISABLED && name !in enabled)

    override fun setDisabled(name: String, disabled: Boolean) {
        if (disabled) {
            this.disabled.add(name)
            enabled.remove(name)
        } else {
            this.disabled.remove(name)
            if (name in BaopuToolCatalog.DEFAULT_DISABLED) enabled.add(name)
        }
    }

    override fun disabledNames(): Set<String> = disabled + (BaopuToolCatalog.DEFAULT_DISABLED - enabled)

    override fun disabledGroups(): Set<ToolGroup> = disabledGroups.toSet()

    override fun setGroupDisabled(group: ToolGroup, disabled: Boolean) {
        if (disabled) disabledGroups.add(group) else disabledGroups.remove(group)
    }

    override fun approvedGroups(): Set<ToolGroup> = approvedGroups.toSet()

    override fun setGroupApproved(group: ToolGroup, approved: Boolean) {
        if (approved) approvedGroups.add(group) else approvedGroups.remove(group)
    }
}

/**
 * 工具注册表（**唯一真相**，程枢版 §5）。
 *
 * 协议 A（原生 function calling）与协议 B（文本协议，刀 3–5 之间）都只是
 * 「把模型的话翻译成注册表条目」的解码器——执行永远走这里 + [GuardPipeline]。
 *
 * 刀 2 追加包（表＋开关）：本类只认「表里有什么、开关是什么」——
 * 表由 [BaopuToolCatalog] 提供，开关由 [prefs] 持有。**被关掉的工具仍然注册**
 * （[find] 取到时现换成桩形态：同 Schema、免确认、执行一律回「该工具已被用户关闭」），
 * 但**不进 `tools` 数组**（模型根本看不见）；模型若幻觉调用，拿到的是
 * 这条拒绝（不自动打开）。
 *
 * 第五十九批（渐进披露）在此之上加**第二层**「组可见性」，仍是一张表、一条链：
 * - 组由 [ToolGroupTable] 在 [register] 时盖章（工具实现文件不写组，见 [ToolSpec.group]）；
 * - 默认可见只有 [ToolGroup.DEFAULT_VISIBLE] 两组，其余要 `capabilities` 按会话解锁
 *   （[unlocks]）；
 * - **请求侧与执行侧共用 [visibleTools] 这一条链**：`tools` 数组由它算，[find] 遇到
 *   未解锁组回的是同一条判据（§4 打回第四条禁止另起第二条）。
 */
internal class ToolRegistry(
    private val prefs: ToolPrefs = InMemoryToolPrefs(),
    private val unlocks: GroupUnlockStore = InMemoryGroupUnlocks(),
    /**
     * 组启用的限流闸（第九十七批）：每个注册表一份。默认 [ToolGroupGate.DEFAULT_THRESHOLD]＝3；
     * 单测传更小的值即可直接验「连续 N 次」。
     */
    private val gate: ToolGroupGate = ToolGroupGate(),
    /**
     * 弹卡并等用户点（第九十七批的御批闸）。
     *
     * 默认取 `AskUserTool.sink`（装配层在 `BaopuRuntime.build` 里接到 `engine.askUser`）——
     * 形制与 `ask_user` 完全一样：**阻塞当前工具线程**、有界（15 分钟）、没人听就回 null。
     * 单测注入确定性回答，不必起界面。
     */
    private val ask: ((AskUserRequest) -> AskUserOption?)? = { AskUserTool.sink?.invoke(it) },
    /**
     * 可见集合**变化**时的留痕口（第一百零三批 A 段）。
     *
     * 为什么加（TOOLS-D1 现场）：真机上「刚拨开技能组、同进程里模型仍说没有 append_persona」
     * 这件事，在代码层复现不出来（[visibleSpecs] 每次现算、`BaopuToolPrefs` 每次现读 SP，
     * 没有任何缓存——判据 8 例已钉死）。下一次真机复测要能**直接读出**那一刻的 tools 数组，
     * 所以这里在集合变化时吐一行 `[tools] 可见 N 个：…`（不变不吐，正常一轮 0–2 行）。
     * 只观察、不参与判定：判据仍是 [isVisibleTool] 一处。
     */
    private val onVisibleChanged: ((String) -> Unit)? = null,
) : CapabilitiesSink {

    private val specs = LinkedHashMap<String, ToolSpec>()

    /**
     * 注册时逐个工具的 **schema 体检账**（第一百一十九批）。
     *
     * 谁在读：门禁测试 `ToolSchemaGateTest`（要求真注册表全空）＋ `ToolSchemaTest`
     * 的「坏 schema 会被记账」负例（证明这份账不是空转）。运行期只记账、不抛异常——
     * 理由见 [ToolSchemaRules] 的类注释（装配期崩溃比一个工具用不了更糟，
     * 红的落点在 CI 门禁，与派工单 §2 原文一致）。
     *
     * 值为空列表的工具不记账（同名覆盖成合规 schema 时会把旧账抹掉）。
     */
    private val issues = LinkedHashMap<String, List<String>>()

    /** 上一次吐给 [onVisibleChanged] 的可见名册（只在变化时吐，见该参数的 KDoc）。 */
    @Volatile
    private var lastEmitted: List<String> = emptyList()

    /**
     * 第六百三十单：本轮 MCP 预算装配名单（wireName 集）；null ＝ 未启用装配。
     *
     * 每步由装配器重算重写；引擎的单线程步循环是唯一写者，读侧（请求侧三出口）
     * 只读快照 ⇒ @Volatile 足够，不加锁。
     */
    @Volatile
    private var mcpLoadedNames: Set<String>? = null

    /**
     * 本轮属于哪个会话（第五十九批 §1.4 的「按会话」落点）。
     *
     * 形制照 [RunEngine] 里的 `planSessionId`：引擎是进程级单例、一轮只跑一个会话，
     * 由 [runLoop] 在**组装 tools 数组那一处**写入；[NO_SESSION] = 没有会话上下文
     * （单测、装配期探测）⇒ 只按默认可见组算，行为等于「新会话」。
     */
    @Volatile
    var currentSessionId: Long = NO_SESSION

    /**
     * 649 批一：本轮**要不要把内容创作资料包挂上去**（逐轮算，不跨轮、不落盘）。
     *
     * 为什么不做成"会话解锁"：`GroupUnlockStore.unlock` 按设计是**只增不减**的
     * （解锁一次，本会话后续每轮都还看得见）。资料包不行——派工单要的是
     * 「开着**且 L1 命中**才挂」，下一轮话题换了就该收回去。所以它不写解锁格，
     * 只在本轮 [settings] 里临时把 PACK 组算成"用户同意"，下一轮重算即失效。
     *
     * 判据本体仍是 [isVisibleTool] 那一条链：这里只喂输入，不另开判据。
     */
    @Volatile
    private var packMountOn: Boolean = false

    /** 写本轮挂载位（引擎在组装 tools 数组之前写；关着就写 false，**不是不动**）。 */
    fun setPackMount(on: Boolean) {
        packMountOn = on
    }

    /** 本轮资料包是否已挂（诊断/门禁用）。 */
    fun isPackMountOn(): Boolean = packMountOn

    /** 注册（同名覆盖：工具集演化时后注册的赢，调用方显式覆盖而非默默双注册）。 */
    fun register(spec: ToolSpec) {
        // 组按那张唯一的表盖章：装配层（BaopuRuntime 的 write_skill / read / bash）与
        // ENTRIES 走同一条路，谁都不用自己记得带组（记得的组也会被表覆盖）。
        val stamped = spec.copy(group = ToolGroupTable.GROUP_OF[spec.name] ?: spec.group)
        // 157: 默认可见工具必须只读（fail closed——写类永远进不了默认面）。
        // 装配期直接抛：配错表/配错名单要在第一次注册就炸，别等模型看见写类工具。
        if (stamped.name in ToolGroup.DEFAULT_VISIBLE_TOOLS) {
            require(stamped.readOnly) {
                "默认可见工具必须只读：${stamped.name}（readOnly=false 却写进了 " +
                    "toolGroups.defaultVisibleTools）"
            }
        }
        specs[spec.name] = stamped
        // 第一百一十九批：注册即体检（规则本体在 ToolSchemaRules，这里只记账——
        // 运行期不抛，红在门禁测试那一侧，理由见 ToolSchemaRules 的类注释）。
        val found = ToolSchemaRules.audit(stamped.name, stamped.inputSchema, stamped.description)
        if (found.isEmpty()) {
            issues.remove(stamped.name)
        } else {
            issues[stamped.name] = found.map { it.toString() }
        }
    }

    /**
     * 已注册工具的 schema 体检账（空 map ＝ 全部合规）。
     *
     * 只给门禁与单测读：真注册表（[BaopuToolCatalog] + 运行时四条）必须为空，
     * 写一个缺 required / 忘关 additionalProperties 的新工具 ⇒ 门禁红。
     */
    fun schemaIssues(): Map<String, List<String>> = issues.toMap()

    /**
     * 注销（第一百二十三批：MCP 断连的对称出口）。
     *
     * 只删内存里的注册；用户开关/解锁格不动——那些是用户数据，重连时按原名覆盖回来。
     * 静默删不存在的名字也不炸：断连是幂等的，重复调用不该把界面卡在错误态。
     * schema 体检账一并删：第一百一十九批的账按工具名索引，注销后留旧账会让
     * [schemaIssues] 报一个已不存在的工具（断连—重连之间名册与账必须同进同退）。
     */
    fun unregister(name: String) {
        specs.remove(name)
        issues.remove(name)
    }

    /**
     * 取一个工具的**当前形态**（刀 2 追加包：开关是**调用时**判的，不是加载时；
     * 第五十九批：组解锁同样是调用时判）。
     *
     * 为什么不在 [loadInto] 时装桩：注册表是进程级单例，设置页改开关时它已经建好了——
     * 加载时判定的话，加载后才被关的工具仍以真身注册着（CONFIRM 权限 + 真执行器），
     * 模型幻觉调用它照样弹确认框、照样真写文件（2026-10-17 单测实测出来的洞）。
     * 这里每次取都现查：被关 ⇒ 回桩（免确认 + 执行一律 Rejected）；
     * 组未解锁 ⇒ 回另一种桩（免确认 + 执行一律 Rejected，并告诉模型先调 capabilities）。
     *
     * 两条拒绝的**先后**：用户开关优先（§1.4），所以先判被关、再判未解锁——
     * 用户明确关掉的东西不该被指路成「解锁一下就能用」。
     */
    fun find(name: String): ToolSpec? {
        val spec = specs[name] ?: return null
        return when {
            prefs.isDisabled(name) -> BaopuToolCatalog.disabledStub(spec)
            !isVisible(spec, currentSessionId) -> BaopuToolCatalog.groupLockedStub(spec)
            else -> spec
        }
    }

    fun names(): List<String> = specs.keys.toList()

    fun all(): List<ToolSpec> = specs.values.toList()

    /** 该工具当前是否启用（开关热改：引擎/管线持同一实例，下一轮请求即生效）。 */
    fun isEnabled(name: String): Boolean = !prefs.isDisabled(name)

    /** 改开关（热改；设置页落点）。被关的工具保持已注册的桩，不进 tools 数组。 */
    fun setDisabled(name: String, disabled: Boolean) {
        prefs.setDisabled(name, disabled)
    }

    /** 组级开关（§1.6 设置页落点；与单工具开关并存，同一条链）。 */
    fun setGroupDisabled(group: ToolGroup, disabled: Boolean) {
        prefs.setGroupDisabled(group, disabled)
    }

    fun disabledGroups(): Set<ToolGroup> = prefs.disabledGroups()

    /** 长期同意开启的组（御批卡「一直」与设置页组开关的落点）。 */
    fun approvedGroups(): Set<ToolGroup> = prefs.approvedGroups()

    /** 写长期同意（热改；设置页与御批卡共用这一处）。 */
    fun setGroupApproved(group: ToolGroup, approved: Boolean) {
        prefs.setGroupApproved(group, approved)
    }

    /** 本会话已解锁的组（默认可见组不在其中）。 */
    fun unlockedGroups(sessionId: Long = currentSessionId): Set<ToolGroup> = unlocks.unlocked(sessionId)

    /** 会话解锁存储（[com.example.zhengdao.baopu.BaopuRuntime] 注入持久实现）。 */
    fun unlockStore(): GroupUnlockStore = unlocks

    /** 本会话生效的用户开关快照（[visibleTools] 的第二路输入）。 */
    fun settings(): ToolUserSettings = ToolUserSettings(
        disabledNames = prefs.disabledNames(),
        disabledGroups = prefs.disabledGroups(),
        // 649：本轮资料包挂载位在这里并入"用户同意"——见 [setPackMount] 的 KDoc
        approvedGroups = prefs.approvedGroups() +
            if (packMountOn) setOf(ToolGroup.PACK) else emptySet(),
    )

    /**
     * 此刻该模型看见的工具（**唯一一条链的调用点**；顺序 = 表顺序，稳定缓存友好）。
     *
     * 第六百三十单追加第五条判据：**MCP 全局预算的装载名单**（[setMcpLoadedNames]）。
     * 名单非空时，MCP 组里不在名单上的工具整具不进 tools 数组（内置照旧全带）——
     * 这是「预算挤出」的可见性后果，不是第五条过滤链：判据本体仍是 [isVisibleTool]，
     * 名单由装配器每步算好写进来，null ＝ 未启用装配（行为与从前逐字节一致）。
     *
     * @param sessionId 本轮会话；默认可见组 ∪ 本会话解锁组，再 ∩ 用户两种开关 ∩ 预算名单。
     */
    fun visibleSpecs(sessionId: Long = currentSessionId): List<ToolSpec> {
        val visible = visibleTools(all(), settings(), unlockedGroups(sessionId))
        val loaded = mcpLoadedNames
        val visible2 = if (loaded == null) {
            visible
        } else {
            val (mcp, rest) = visible.partition { it.group == ToolGroup.MCP }
            rest + mcp.filter { it.name in loaded }
        }
        // 第一百零三批：集合变了才留痕（下一轮真机复测靠这行读「那一刻模型到底看得见什么」）
        emitIfChanged(visible2.map { it.name })
        return visible2
    }

    /**
     * MCP 组的**未过闸**可见清单（第六百三十单：装配器的候选池）。
     *
     * 装配每步都要从「全部可见 MCP」重新排——上一轮被挤出的工具这一轮（用户 pin 了、
     * 意图对上了）要能回来，所以这里必须绕开装载名单、只走用户开关那一段判据。
     * 顺序 = 注册顺序（= 连接序 + server 内注册序），装配器拿它当兜底排序。
     */
    fun mcpVisibleSpecs(sessionId: Long = currentSessionId): List<ToolSpec> =
        visibleTools(all(), settings(), unlockedGroups(sessionId))
            .filter { it.group == ToolGroup.MCP }

    /**
     * 第六百三十单：本轮 MCP 装配名单（wireName 集）；null ＝ 未启用装配。
     *
     * 只许装配器（[com.example.zhengdao.baopu.mcp.McpBudgetWiring]）写；名单由
     * [com.example.zhengdao.baopu.mcp.McpToolAssembly.plan] 算出——「挤出」只发生在
     * 可见性上，工具本体仍注册着（名字还能被校验，执行侧守卫管线照旧）。
     */
    fun setMcpLoadedNames(names: Set<String>?) {
        mcpLoadedNames = names
    }

    /** 面板读数 {loadedCount} 的对面（null ＝ 未启用装配，读数方按全量算）。 */
    fun loadedMcpNames(): Set<String>? = mcpLoadedNames

    /** 见 [onVisibleChanged]：只做观察，异常自己吞掉（留痕不许影响请求）。 */
    private fun emitIfChanged(names: List<String>) {
        val sink = onVisibleChanged ?: return
        val last = lastEmitted
        if (names == last) return
        synchronized(this) {
            if (names == lastEmitted) return
            lastEmitted = names
            runCatching { sink("[tools] 可见 ${names.size} 个：${names.joinToString(",")}") }
        }
    }

    /** 单个工具此刻是否可见（与 [visibleSpecs] 同一判据本体 [isVisibleTool]，不重写一遍）。 */
    fun isVisible(spec: ToolSpec, sessionId: Long = currentSessionId): Boolean =
        isVisibleTool(spec, settings(), unlockedGroups(sessionId))

    /**
     * 被挡在 tools 数组外的工具 ＋ 原因（第一百八十八批 §1.7：快照的 filtered 列）。
     *
     * 判据与 [isVisibleTool] 同源（[filteredReasonOf]），不第二套过滤链；
     * 顺序 = 表顺序（与 [visibleSpecs] 同一张表的正反两面）。
     */
    fun filteredReasons(sessionId: Long = currentSessionId): List<Pair<String, String>> {
        val s = settings()
        val unlocked = unlockedGroups(sessionId)
        return all().mapNotNull { spec ->
            filteredReasonOf(spec, s, unlocked)?.let { spec.name to it }
        }
    }

    /** 快照日志用的单行版（一条没有 ⇒ `none`）。 */
    fun filteredLine(sessionId: Long = currentSessionId): String {
        val reasons = filteredReasons(sessionId)
        return if (reasons.isEmpty()) "none" else reasons.joinToString(";") { (name, reason) -> "$name=$reason" }
    }

    /** 启用中的工具名（设置页对照用；注意这是「用户没关」，不等于「模型看得见」）。 */
    fun enabledNames(): List<String> = specs.keys.filter { isEnabled(it) }

    /**
     * 第 ① 段：注册表校验（名字存在？参数合 Schema？）。
     * @return null = 过；非 null = 错误原文（协议 A/B 共用，回灌让模型重试）。
     */
    fun validateCall(name: String, args: JSONObject): String? {
        val spec = specs[name] ?: return "未知工具「$name」（已注册：${specs.keys.joinToString("、")}）"
        return SchemaCheck.validate(spec.inputSchema, args)
    }

    /**
     * OpenAI 兼容 `tools` 数组（协议 A 请求侧；**只含此刻可见的**——
     * 被用户关掉的、以及组还没解锁的，模型都看不见）。
     */
    fun toolsJsonOpenAi(sessionId: Long = currentSessionId): JSONArray = JSONArray().also { arr ->
        visibleSpecs(sessionId).forEach { s ->
            arr.put(
                JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", s.name)
                            .put("description", s.description)
                            .put("parameters", s.inputSchema),
                    ),
            )
        }
    }

    /** Anthropic `tools` 数组（形状不同：schema 直接铺平；同样只含此刻可见的）。 */
    fun toolsJsonAnthropic(sessionId: Long = currentSessionId): JSONArray = JSONArray().also { arr ->
        visibleSpecs(sessionId).forEach { s ->
            arr.put(
                JSONObject()
                    .put("name", s.name)
                    .put("description", s.description)
                    .put("input_schema", s.inputSchema),
            )
        }
    }

    /**
     * `capabilities` 的落点（[CapabilitiesSink]；照 [PlanSink] / ask_user 的接线房型）。
     *
     * 注册表本来就同时握着三样输入（表、用户开关、会话解锁），所以名册与授权动作
     * 都在这里算——工具文件只负责 Schema 与「没接线就明说」，不再自己拼一份判据。
     *
     * 第九十七批起「解锁」不再是自解锁：`enable` 走 [askAndGrant] 弹御批卡，
     * 用户点同意才落授权（59 批 FREE 自解锁口径作废，见 [ToolGroupGate] 文件头）。
     */
    override fun handle(args: JSONObject): ToolOutcome {
        val sessionId = currentSessionId
        val want = args.optJSONArray(CapabilitiesTool.ARG_ENABLE)
        val settings = settings()
        // 名册按组走（表序），每组：状态 + 组内工具名 + 「这一组被用户关了」如实标。
        val sb = StringBuilder()
        if (want != null && want.length() > 0) {
            val unknown = mutableListOf<String>()
            val asked = mutableListOf<ToolGroup>()
            for (i in 0 until want.length()) {
                val key = want.optString(i)
                val group = ToolGroup.fromKey(key)
                if (group == null) unknown += key else if (group !in asked) asked += group
            }
            val already = unlockedGroups(sessionId)
            sb.append("启用申请结果（用户御批；同意后下一轮生效）：\n")
            if (asked.isEmpty()) sb.append("（enable 里没给出可解锁的组）\n")
            // 逐个组走同一条判定，先后次序本身就是判据（E3「用户开关优先」）：
            // 默认可见 → 用户关掉 → 已长期同意 → 本会话已解锁 → 弹卡申请。别调换。
            asked.forEach { group ->
                when {
                    group in ToolGroup.DEFAULT_VISIBLE ->
                        sb.append("- 本来就默认可见，不需要申请：${group.key}\n")
                    group in settings.disabledGroups -> sb.append(
                        "- 解不开：${group.key} —— 这一组被你用户在设置里关掉了，" +
                            "capabilities 不能替用户打开它（要用的话请用户去 抱朴 → 抽屉「抱朴设置」→ 抱朴工具）\n",
                    )
                    group in settings.approvedGroups ->
                        sb.append("- 用户已经长期同意过，不用再申请：${group.key}\n")
                    group in already ->
                        sb.append("- 本会话此前已解锁过：${group.key}\n")
                    else -> sb.append(askAndGrant(group, sessionId))
                }
            }
            unknown.forEach { sb.append("- 没有这个组：$it\n") }
            sb.append("可解锁的组名：")
                .append(ToolGroup.STATIC.filter { it != ToolGroup.COMPAT }
                    .joinToString("、") { it.key })
                .append("\n")
        }
        // 542：免解锁那几件**不念名字**（判据④）——它们在手边，报出来只会让模型以为
        // "这是解锁拿到的"，下一轮去精简/申请一个根本不必申请的组。
        val visible = visibleSpecs(sessionId).map { it.name }
            .filter { it !in ToolGroup.UNLOCK_FREE_SILENT }
            .toSet()
        sb.append("当前可见工具（").append(visible.size).append(" 个）：")
            .append(visible.joinToString("、")).append("\n")
        sb.append("全量名册（组 → 状态 → 组内工具）：\n")
        // 动态组（MCP）不在静态名册里：它的成员要连接 server 后才存在，固定枚举只会
        // 画出一个空组（见 ToolGroup.STATIC）。
        ToolGroup.STATIC.forEach { group ->
            val names = ToolGroupTable.namesOf(group)
            if (names.isEmpty()) return@forEach
            // 名册列的是**此刻真注册着的**工具（[ToolGroupTable] 是分组表，不是注册表）：
            // COMPAT 那两条只有免费通道会注册，普通通道列出来就是骗模型「解锁了就能用」。
            // 这不是第二条过滤链——可见性判据仍只有 [visibleTools] 一处，这里只影响名册文案。
            // 542：组内名单里也摘掉免解锁那几件（判据④：`capabilities` 输出不含 `board_*`／
            // `governance_state`）。这不是第二条可见性判据——可见与否仍只有 [visibleTools] 一处，
            // 这里只决定"念不念名字"。
            val registered = names.filter { specs.containsKey(it) && it !in ToolGroup.UNLOCK_FREE_SILENT }
            val state = when {
                group in settings.disabledGroups -> "已被用户关闭（解不开）"
                group in ToolGroup.DEFAULT_VISIBLE -> "默认可见"
                group in settings.approvedGroups -> "用户已同意长期开启"
                group in unlockedGroups(sessionId) -> "本会话已解锁"
                // 保留「未解锁」三个字：C2 的既有判据钉着它（59 批口径，本批只补后缀）。
                else -> "未解锁（要用时先向你申请，你同意才开）"
            }
            sb.append("- ${group.key}（$state）：${group.oneLine}\n")
            if (registered.isEmpty()) {
                sb.append("  本通道没有注册这组的工具（表里备着：${names.joinToString("、")}），解锁也不会有东西出现\n")
            } else {
                sb.append("  工具：${registered.joinToString("、")}\n")
            }
        }
        return ToolOutcome.Ok(sb.toString().trimEnd())
    }

    /**
     * 御批闸（本批核心）：弹一张卡，按用户的选择落授权。
     *
     * 四条边界：
     * - **没同意就不授权**：取消 / 无人应答 / 没有界面三条路都只记账，不动解锁与开关；
     * - **用户开关优先**：调用方已先判过 `disabledGroups`，这里不再碰（关掉的组连卡都不弹）；
     * - **不改 `ToolPermission`**：`capabilities` 仍是 FREE 档——它自己不改可见性，只发起申请；
     *   真正决定可见性的仍是 [isVisibleTool] 那一处；
     * - **限流靠 [gate]**：拒绝后要再攒 N 次申请才弹下一张（§2「连续 N 次」）。
     */
    private fun askAndGrant(group: ToolGroup, sessionId: Long): String {
        when (val decision = gate.decide(sessionId, group)) {
            is GroupGateDecision.Suppress ->
                return "- 这次不弹卡：${decision.reason}（${group.key}）\n"
            is GroupGateDecision.Ask -> Unit
        }
        val picked = ask?.invoke(GroupApprovalCard.request(group))
        return when (picked?.id) {
            GroupGrantScope.SESSION.key -> {
                unlocks.unlock(sessionId, listOf(group))
                gate.noteApproved(sessionId, group)
                ToolGroupAudit.grant(group, "本次会话")
                "- 已解锁：${group.key}（${group.oneLine}）—— 本次会话有效，下一轮就能用\n"
            }
            GroupGrantScope.ALWAYS.key -> {
                prefs.setGroupApproved(group, true)
                prefs.setGroupDisabled(group, false)
                unlocks.unlock(sessionId, listOf(group))
                gate.noteApproved(sessionId, group)
                ToolGroupAudit.grant(group, "长期")
                "- 已解锁：${group.key}（${group.oneLine}）—— 用户同意长期开启，下一轮就能用\n"
            }
            null -> {
                gate.noteAbandoned(sessionId, group)
                ToolGroupAudit.deny(group, "卡片-无人应答")
                "- 没有解锁：${group.key} —— 用户没有回应（超时或当前没有界面能弹卡）。" +
                    "先用现有工具做，别反复申请\n"
            }
            else -> {
                gate.noteDeclined(sessionId, group)
                ToolGroupAudit.deny(group, "卡片")
                "- 没有解锁：${group.key} —— 用户这次没同意。先用现有工具做；不要反复要同一组\n"
            }
        }
    }

    companion object {
        /** 没有会话上下文时的哨兵值（单测/装配期探测；效果 = 只按默认可见组算）。 */
        const val NO_SESSION = -1L
    }
}

/**
 * 工具集**一张表**（刀 2 追加包：spec＋permission＋factory 全在这里，
 * 不许再在引擎里写死哪几个工具）。
 *
 * factory 统一收 `workspaceRoot: () -> File`：大多数工具不需要根（守卫在
 * 管线第 ② 段按 path 参数名做），但 write_file 的备份目录、search_in_files /
 * file_info 的相对路径渲染都要它——签名统一，加工具时不用想「这个要不要根」。
 *
 * 零 Android 依赖：本文件与工具实现同在 `com.example.zhengdao.baopu.agent` 包，
 * 不需要 import；JVM 单测可直接加载整张表。
 */
internal object BaopuToolCatalog {

    /** 表的一条。 */
    data class Entry(
        val name: String,
        val factory: (workspaceRoot: () -> File) -> ToolSpec,
    )

    /**
     * 默认启用集合。
     *
     * 全部默认开：读类（read_file / list_dir / search_in_files / find_files / book_outline /
     * file_info）只读不改；写类（write_file / edit_file / move_path / convert_encoding）全是
     * CONFIRM，够不着「静默动手」——真要防，用户自己在设置里关。
     */
    val DEFAULT_ENABLED: Set<String> = setOf(
        // 988：精确计算默认启用（组归 DATA、免解锁名单里，冷启即可调用）
        "calc",
        // 649 批一：内容创作资料包检索。**必须在表里**，否则挂载了也看不见
        // （"注册了但默认关"是这一族的经典翻车点）。可见性另由 PACK 组挂载位控制。
        "pack_search",
        // 第二百一十八批：六件默认「启用」（组仍默认不可见——解锁即用，与 IMAGE/DRAW 同款口径）
        "sheet_read", "search_web", "schedule_task", "event_trigger", "clipboard_write", "notify", "phone_dial",
        // 第二百三十二批：通用表格问答默认「启用」（组仍默认不可见——解锁即用，同上口径）
        "table_query",
        "read_file",
        "list_dir",
        "search_in_files",
        "find_files",
        // 第四百九十一批：备份/还原默认「启用」（组归 FILES 仍默认不可见——解锁即用，同 find_files 口径）。
        // 默认开≠能静默动手：两件都是 CONFIRM，每次一张卡。
        "export_data",
        "import_data",
        // 492 B②：索引两件默认「启用」（组归 FILES 仍默认不可见——解锁即用，同 find_files 口径）
        "index_browse",
        "index_search",
        // 527：治理出口默认「启用」（组归 FILES 仍默认不可见——解锁即用，同索引两件口径；
        // FREE 只读，读的是本机自己的账本，漏了这行 ⇒ 注册了但默认关，模型永远看不见）
        "governance_state",
        // 322：模型小黑板两件默认「启用」（组归 FILES 仍默认不可见——解锁即用，同上口径）。
        // 读 FREE、写 R1（便签：每次一张确认卡会把"记一笔"变成打扰）；漏了这两行 ⇒ 模型永远看不见便签。
        "board_read",
        "board_write",
        // 541：待办中心三件默认「启用」（组归 FILES；同 542 小黑板口径——免解锁、锁着也可调）。
        // 同组的 `write_skill` / `append_persona` 也在这张表里，所以本批不破坏
        // ToolRegistrySwitchTest 的「ENTRIES.size + 2」那条对账。
        "todo_add",
        "todo_list",
        "todo_mark_done",
        // 544：项目账本三件默认「启用」（组归 FILES；同 541 口径——免解锁、锁着也可调）。
        // 漏了这三行 ⇒ 注册了但默认关，模型永远看不见账本。
        "ledger_add",
        "ledger_status",
        "ledger_list",
        "book_outline",
        "file_info",
        "write_file",
        "edit_file",
        "move_path",
        "convert_encoding",
        // 第二百六十九批：打包/解包两件——都写盘，都是 CONFIRM（同 move_path 口径：
        // 默认开不等于能静默动手，每次一张确认卡）。组归 FILES（默认不可见，capabilities 解锁）。
        "archive_pack",
        "archive_extract",
        // 第二百八十八批：复制/批量/整理五件——预览 FREE 只读；其余 CONFIRM（每次一张卡），
        // 且「先预览再执行」写进了工具描述。默认开不等于能静默动手。
        "copy_path",
        "bulk_move",
        "bulk_copy",
        "organize",
        "organize_preview",
        // 小说工程三件（第一百五十五批 · W1/W2）：建项目 CONFIRM；看项目/续写简报 FREE 只读。
        // **1076 起正文不再走 write_file/edit_file**：正文只有一个入口 novel_chapter_write
        // （它写前过 579 门禁，见 NovelChapterGate）；通用写工具撞上 正文/ 一律拒并记账
        // （NovelPaths.writeBlocked）。本组仍只是项目层骨架与简报。
        "novel_create",
        "novel_project",
        "novel_continue",
        // 第六百零九批：小说资产读四件默认「启用」＋默认可见（defaultVisibleTools）；
        // 写两件**不在这里**——它们在 DEFAULT_DISABLED（默认关，判据④负例）
        "novel_roster",
        "novel_relations",
        "novel_timeline",
        "novel_annotations",
        // 610：通读两件（LIBRARY 组，默认不可见但默认启用；预检只读、run CONFIRM）
        "novel_readthrough",
        "novel_readthrough_run",
        // 1109：镜像只读体检默认「启用」（LIBRARY 组，默认不可见）；批量补投影 novel_mirror_sync
        // 会写镜像，**不在这里**——它在 DEFAULT_DISABLED（默认关）
        "novel_mirror_audit",
        // 浏览器六件（玄览）：读类免确认、写类 CONFIRM；网关没注入时统一回「玄览还没打开」
        "browser_open",
        "browser_snapshot",
        // 262 批：DOM/AX 证据快照——只读（readOnly=true，不碰页面），默认开；漏了这行
        // ⇒ 注册了但默认关，模型永远看不见（ToolRegistrySwitchTest 表数门禁会红）
        "browser_evidence",
        "browser_click",
        "browser_type",
        "browser_scroll",
        "browser_screenshot",
        "browser_tap",
        "browser_swipe",
        "browser_long_press",
        "browser_key",
        "browser_wait",
        // 228 批 B 片九件：默认「启用」（组仍默认不可见——解锁即用，与上面坐标件同款口径）。
        // 漏了这九行 ⇒ 工具注册了但默认被关，模型永远看不见（开关门禁会红）
        "browser_back",
        "browser_forward",
        "browser_reload",
        "browser_select",
        "browser_hover",
        "browser_scroll_into_view",
        "browser_tabs_list",
        "browser_tabs_switch",
        "browser_tabs_close",
        // 工作计划卡（第十七批）：默认开——关了它，抱朴就不再「先列计划再干活」
        "update_plan",
        // 技能自写（第二十三批 A 段追加）：默认开，但写盘走 CONFIRM ⇒ 不会静默动手
        // （它由 BaopuRuntime 单独注册——要 personaFiles，ENTRIES 的工厂只吃 workspaceRoot）
        "write_skill",
        "append_persona",
        // 654：模型提交口两件（组归 SKILL，默认不可见＝capabilities 解锁即用）。
        // **必须在表里**——漏了就是「注册了但默认关」，模型永远看不见提交口（这一族已翻车多次）。
        "learn_draft_submit",
        "learn_trace_summary",
        // 资料库两件套（第三十一批）：list 只读；organize 三个动作一律 CONFIRM，够不着「静默动手」
        "library_list",
        "library_organize",
        // 知识库 v2 两件套（第一百二十八批）：index 只写 App 私有索引缓存（CONFIRM）；
        // search 只读索引文件（FREE）
        "kb_index",
        "kb_search",
        // 删除（2026-10-18 用户点名「删除工具没加啊？」）：默认开，但**每次一张确认卡**，
        // 且默认只进回收站（.回收站/），permanent=true 才是不可恢复的真删。
        "delete_path",
        // 图片处理（2026-10-18 用户逐字「落」）：默认开，但**每次一张确认卡**，且永不覆盖原图
        "image_ops",
        // 文生图（第一百五十八批）：默认开、默认不可见（IMAGE 组）——同 run_subtasks 口径：
        // 解锁后立即可用；但每次一张卡，且调模型前先让人看到「这一张要烧额度」。
        "generate_image",
        // 确定性绘图/表格（第一百八十六批）：默认开、默认不可见（DRAW 组）——同 generate_image
        // 口径：解锁后立即可用；只写 App 自己排出来的 SVG/HTML，不碰用户的既有文件。
        "render_artifact",
        "draw_chart",
        "draw_table",
        // 选项卡（2026-10-19）：不写盘、只问人，默认开；没有界面时回人话而不是干等
        "ask_user",
        // 格式层（第三十九批 B）：inspect 只读；export 写 PNG 但**绝不覆盖**，且每次一张确认卡
        "card_inspect",
        "card_export",
        "card_build",
        // 立绘外貌两件（597）：look FREE 只读图＋落一行账；appearance CONFIRM（描述=唯一外发、
        // merge 不覆盖）。默认开、默认不可见（CARD 组）——同 generate_image 口径，解锁即用。
        "portrait_look",
        "portrait_appearance",
        // 渐进披露（第五十九批 §1.3）：capabilities 是「按需解锁低频组」的入口，默认开
        "capabilities",
        // 玄览本地预览（第五十九批 §5）：只显示、默认断网禁 JS，不执行任何东西
        "preview_local_file",
        // 1344：真卡投影入口，同 PREVIEW 组、只显示、不写盘。
        "projection_open",
        // 多 Agent 协作（第一百二十七批）：默认**开着**但默认不可见（AGENT 组）——
        // capabilities 解锁后立即可用，不必先去设置页找开关；小任务模型看不见它就不会瞎拆。
        "run_subtasks",
        // 614（549 遗留的配套三行之三）：外部 A2A 委派同 run_subtasks 口径——默认**开着**但
        // 默认不可见（AGENT 组）：漏这一行就是「注册了却永远看不见」那一族经典翻车点。
        // 开着≠静默动手：RiskMatrix 把它点名成「必问」，每一次派活都要用户在卡上批（549 的闸）。
        "delegate_peer_task",
        // 648（G-572-4）：准入考试入口同 delegate_peer_task 口径——默认开着、默认不可见；
        // 开着≠静默动手：每次出题都要用户在卡上批（外发即租约，考卷也是字节）。
        "exam_peer_agent",
        // 物流查询（第一百九十五批）：默认**开着**但默认不可见（LOGISTICS 组）——
        // 与 run_subtasks/generate_image 同口径：capabilities 解锁后立即可用，不必先去设置页翻开关。
        // 它是 readOnly + FREE（只读，弹卡等于每问一次装没装就打断一次用户）。
        "logistics_query",
        // 表单填写（第二百二十四批）：默认**开着**但默认不可见（BROWSER 组）——
        // 与 browser_* 同口径：capabilities 解锁后立即可用，不必先去设置页找开关。
        "form_fill",
        // 示教/回放五件（228 批 C 片）：默认**开着**但默认不可见（BROWSER 组）——
        // 全部 CONFIRM（record_stop 除外：只结束录制、不写盘）且信任名单默认空＝全拒，
        // 「默认开着」不等于「默认能自动动页面」。
        "teach_record_start",
        "teach_record_stop",
        "teach_skill_save",
        "browser_replay_skill",
        "teach_site_trust",
        // 622：动作脚本导出/导入——同一条能力线（教一遍→存→导出→装回→回放），同组同口径
        "teach_skill_export",
        "teach_skill_import",
        // 624C：纠正两件——同一条能力线（回放→暂停→纠正→续跑），同组同口径（apply R1；
        // resume R2 必问）。改脚本必须先确认（CONFIRM 卡），续跑弹卡。
        "teach_correct_apply",
        "teach_correct_resume",
        // 第五百零二批：MCP 自配五件——默认开、默认可见（CORE 组）。这是「零新增 UI 入口」
        // 的本体：模型自己配 MCP 服务器，不加设置页不加按钮。list 只读 FREE；
        // add/connect/disconnect/set_token 全 CONFIRM，add 是对外连接（矩阵 R3）必问一次。
        "mcp_list",
        "mcp_add_server",
        "mcp_connect",
        "mcp_disconnect",
        "mcp_set_token",
        // 632：轻办公两件——默认「启用」（组仍默认不可见，解锁即用，同 copy_path/archive_pack 口径）。
        // 默认开≠能静默动手：两件都是 CONFIRM，每次一张卡。
        "docx_write",
        "xlsx_write",
        // 642：套模板——同样默认「启用」（组归 FILES 仍默认不可见，解锁即用）。
        // 漏了这行 ⇒ 注册了但默认关，模型永远看不见它（632 那两件就是栽在这条上）。
        "docx_template",
        // 621：剧本五件——组归 LIBRARY（默认不可见），默认「启用」：解锁即用，同 novel 三件口径。
        // 漏一行 ⇒ 注册了但默认关，模型永远看不见剧本能力（这条门禁已经拦过两次）。
        "script_outline",
        "script_approve",
        "script_write",
        "script_export",
        "script_trace",
    )

    /**
     * 第六百零九批：**默认关**集合（判据④「写两件默认不可见」）。
     *
     * 与 [DEFAULT_ENABLED] 的关系：那张表是「默认开」的清单（文档/对账用），
     * 这张表是「默认关」的清单（**真生效**——prefs 的 isDisabled/disabledNames
     * 都认它：名字在这里且用户没显式开过 ⇒ 关）。用户在设置里打开 ⇒ 记进
     * 「显式开」集合（BaopuToolPrefs 的 KEY_ENABLED / InMemoryToolPrefs 的 enabled），
     * 之后与常规工具同口径；再关 ⇒ 回到默认关。
     *
     * 为什么写两件要默认关而 novel_create 不用：那两件是 609 派工单点名
     * 「默认关，需在设置里显式开」的追加写口；novel_create 是 155 批的既有口径，不动。
     */
    val DEFAULT_DISABLED: Set<String> = setOf(
        "novel_timeline_append",
        "novel_annotation_reply",
        // 1076：正文写入口默认关（写类口径同 609 两件；门禁在工具内部，关着更不会误触）
        "novel_chapter_write",
        // 1094：补投影会改镜像，写类同口径默认关（真源一个字节不动，但仍要人显式开）。
        "novel_chapter_reproject",
        // 1108：显式清理占位，默认关（不自动删）。
        "novel_claim_gc",
        // 1109：批量补投影会改镜像（1094 单章补投影的批量版），写类同口径默认关；
        // 只读体检 novel_mirror_audit 不在此列（不改盘）。
        "novel_mirror_sync",
    )

    /** 一张表（顺序即 tools 数组顺序——稳定，缓存友好；读类在前，写类在后）。 */
    val ENTRIES: List<Entry> = listOf(
        // 第九百八十八批 · 精确计算（纯函数，真解析器＋有理数；两栏输出）
        Entry("calc") { CalcTool.spec() },
        // 第二百一十八批 · 工具补齐 v1（六件；riskTier：R0/R0/R2/R1/R1/R1，协作注意 #1）
        Entry("sheet_read") { SheetReadTool.spec(it) },
        // 第二百三十二批：通用表格问答（一句话/结构化两种入口；PDF 明确不支持）。
        // 与 sheet_read 的分工：sheet_read 是「把表读成行」的低层工具，本件在它之上做表模型与问答。
        Entry("table_query") { TableQueryTool.spec(it) },
        Entry("search_web") { SearchWebTool.spec() },
        Entry("schedule_task") { ScheduleTaskTool.spec() },
        // 第三百九十九批：事件触发源（定时/日程）；必过确认卡，与 schedule_task 同组同风险档。
        Entry("event_trigger") { TriggerTool.spec() },
        Entry("clipboard_write") { ClipboardWriteTool.spec() },
        Entry("notify") { NotifyTool.spec() },
        Entry("phone_dial") { PhoneDialTool.spec() },
        Entry("read_file") { ReadFileTool.spec() },
        Entry("list_dir") { ListDirTool.spec(it) },
        Entry("search_in_files") { SearchInFilesTool.spec(it) },
        Entry("find_files") { FindFilesTool.spec(it) },
        // 第四百九十一批（设计修订）：备份/还原的**模型入口**——用户把 zip 丢进手机后说一句话，
        // 抱朴自己定位、自己导。UI 那一块（设置页）只是第三入口。
        Entry("export_data") { BackupTools.exportSpec() },
        Entry("import_data") { BackupTools.importSpec() },
        // 492 B②：索引浏览/检索两件（读 search.db 的账，FREE 只读；FILES 组默认不可见，
        // capabilities 解锁——默认可见 ≤12 的硬卡不破）。index_search 复用既有检索。
        Entry("index_browse") { IndexTools.browseSpec(it) },
        Entry("index_search") { IndexTools.searchSpec(it) },
        // 527：治理出口（只读 R0，一把出六段 JSON：四率/弹卡三数/灰度/冲突队列/执行体/未闭环）。
        // 口径唯一真相在 docs/metrics-registry.md；运行环境由 BaopuRuntime 注入（GovernanceStateTool.env）。
        Entry("governance_state") { GovernanceStateTool.spec(it) },
        // 322（原 538）：模型小黑板两件——`产物/.board.md` 的读与整篇替换（4KB/20 行硬上限）。
        // 便签不是产物（点号开头不计入"产物 N 件"，512 口径）、不进记忆、不参与判定；
        // 落账只记长度与行数，不记正文。治理中心只做只读镜像（GovernanceCenterScreen）。
        Entry("board_read") { BoardReadTool.spec(it) },
        Entry("board_write") { BoardWriteTool.spec(it) },
        // 541：待办中心三件（`产物/.todo.jsonl`；点号开头 ⇒ 不计入「产物 N 件」，同 322 口径）。
        // 四态（待做/已做/已完成/已确认删除）与"标注≠完成"的闸都在 todo 包：
        // 标已做即送右相（TodoVerify），PASS 才进已完成；删除只由界面调 TodoStore.confirm 追加一行。
        Entry("todo_add") { TodoAddTool.spec(it) },
        Entry("todo_list") { TodoListTool.spec(it) },
        Entry("todo_mark_done") { TodoMarkDoneTool.spec(it) },
        // 544：项目账本三件（`<工作区>/.zd-ledger.jsonl`；点号开头 ⇒ 不计入「产物 N 件」，同 512/541 口径）。
        // 五态（在飞/待验收/已收/冻结/撤）与"已收只认右相 PASS"的闸都在 ledger 包：
        // 标「已收」即送右相（LedgerVerify），PASS 才落已收；归档只由界面调 LedgerStore.archive 追加一行。
        Entry("ledger_add") { LedgerAddTool.spec(it) },
        Entry("ledger_status") { LedgerStatusTool.spec(it) },
        Entry("ledger_list") { LedgerListTool.spec(it) },
        Entry("book_outline") { BookOutlineTool.spec(it) },
        Entry("file_info") { FileInfoTool.spec(it) },
        Entry("write_file") { WriteFileTool.spec(it) },
        Entry("edit_file") { EditFileTool.spec(it) },
        Entry("move_path") { MovePathTool.spec(it) },
        Entry("convert_encoding") { ConvertEncodingTool.spec(it) },
        // 第二百六十九批：打包（只做 zip，java.util.zip 零依赖）／解包（zip 走 Java，
        // tar 家族走 Rust）。两件都写盘 ⇒ CONFIRM；FILES 组（默认不可见，capabilities 解锁）。
        Entry("archive_pack") { ArchiveTools.packSpec(it) },
        Entry("archive_extract") { ArchiveTools.extractSpec(it) },
        // 第二百八十八批：复制/批量/整理五件（预览 FREE 只读；其余 CONFIRM，都写盘）。
        // 计划函数只有一份（PathCopyCore）⇒「预览与实际一致」是结构保证，不靠两处对齐。
        Entry("copy_path") { CopyPathTool.spec(it) },
        Entry("bulk_move") { BulkPathTools.moveSpec(it) },
        Entry("bulk_copy") { BulkPathTools.copySpec(it) },
        Entry("organize") { OrganizeTool.spec(it) },
        Entry("organize_preview") { OrganizeTool.previewSpec(it) },
        // 小说工程三件（第一百五十五批 · W1/W2）：novel_create 是唯一写盘入口（CONFIRM，
        // 只建骨架）；novel_project 看总览、novel_continue 拿续写简报，都 FREE 只读。
        // LIBRARY 组（默认不可见，capabilities 解锁）——默认可见 12 条的 §2 硬卡不许破
        Entry("novel_create") { NovelCreateTool.spec(it) },
        Entry("novel_project") { NovelProjectTool.spec(it) },
        Entry("novel_continue") { NovelContinueTool.spec(it) },
        // 第六百零九批：小说资产六件——读四件 FREE 只读（R0，默认可见）；
        // 写两件 CONFIRM（R1 必问，DEFAULT_DISABLED 默认关）。解析/围栏在
        // NovelJson5/NovelFence/NovelAssets，六件共用，不另写第二套。
        Entry("novel_roster") { NovelRosterTool.spec(it) },
        Entry("novel_relations") { NovelRelationsTool.spec(it) },
        Entry("novel_timeline") { NovelTimelineTool.spec(it) },
        Entry("novel_annotations") { NovelAnnotationsTool.spec(it) },
        Entry("novel_timeline_append") { NovelTimelineAppendTool.spec(it) },
        Entry("novel_annotation_reply") { NovelAnnotationReplyTool.spec(it) },
        // 1076：正文写入口（1064 器 5 的落地件）——写前过 579 门禁、落真源再投影镜像；
        // 通用 write_file/edit_file 从此写不进 正文/（NovelPaths.writeBlocked 拒并记账）。
        Entry("novel_chapter_write") { NovelChapterWriteTool.spec(it) },
        // 1094：单章补投影——真源→镜像单向、幂等可重试；镜像缺章/落后时自愈，别章不碰。
        Entry("novel_chapter_reproject") { NovelChapterReprojectTool.spec(it) },
        // 1108：novel_claim_gc——只删确认过期的占位，幂等；与写入口共用 NovelPaths 判定。
        Entry("novel_claim_gc") { NovelChapterWriteTool.claimGcSpec(it) },
        // 1109：镜像批量补投影两件——体检只读出缺章清单；补投影只真源→镜像、幂等、分批。
        Entry("novel_mirror_audit") { NovelMirrorTool.auditSpec(it) },
        Entry("novel_mirror_sync") { NovelMirrorTool.syncSpec(it) },
        // 610：通读两件（读章用既有 book_outline/read_file 的 machinery——同一套行号口径；
        // 预检 FREE 先报预算，开跑 CONFIRM 再闸一遍：超额不启动、断点续跑）。
        Entry("novel_readthrough") { NovelReadthroughTool.planSpec(it) },
        Entry("novel_readthrough_run") { NovelReadthroughTool.runSpec(it) },
        // 浏览器六件不需要 workspaceRoot（守卫走 URL/scheme，不走路径）
        Entry("browser_open") { BrowserTools.openSpec() },
        Entry("browser_snapshot") { BrowserTools.snapshotSpec() },
        // 262 批：证据快照（FREE 只读、不依赖前台可见——DOM/属性读取，离屏标签也能取）
        Entry("browser_evidence") { BrowserTools.evidenceSpec() },
        Entry("browser_click") { BrowserTools.clickSpec() },
        Entry("browser_type") { BrowserTools.typeSpec() },
        Entry("browser_scroll") { BrowserTools.scrollSpec() },
        Entry("browser_screenshot") { BrowserTools.screenshotSpec() },
        // 第一百七十七批：坐标四件＋等待（都不需要 workspaceRoot；网关没注入时统一回同一句话）
        Entry("browser_tap") { BrowserTools.tapSpec() },
        Entry("browser_swipe") { BrowserTools.swipeSpec() },
        Entry("browser_long_press") { BrowserTools.longPressSpec() },
        Entry("browser_key") { BrowserTools.keySpec() },
        Entry("browser_wait") { BrowserTools.waitSpec() },
        // 228 批 B 片九件（B2 导航三件 / B3 动作三件 / B4 标签三件；同样不需要 workspaceRoot）
        Entry("browser_back") { BrowserTools.backSpec() },
        Entry("browser_forward") { BrowserTools.forwardSpec() },
        Entry("browser_reload") { BrowserTools.reloadSpec() },
        Entry("browser_select") { BrowserTools.selectSpec() },
        Entry("browser_hover") { BrowserTools.hoverSpec() },
        Entry("browser_scroll_into_view") { BrowserTools.scrollIntoViewSpec() },
        Entry("browser_tabs_list") { BrowserTools.tabsListSpec() },
        Entry("browser_tabs_switch") { BrowserTools.tabsSwitchSpec() },
        Entry("browser_tabs_close") { BrowserTools.tabsCloseSpec() },
        // 工作计划卡（第十七批）：落点在引擎（PlanTool.sink），表里只放 spec
        Entry("update_plan") { PlanTool.spec() },
        // 资料库两件套（第三十一批）：library_list 只读清单；library_organize 写落地（CONFIRM）
        Entry("library_list") { LibraryTools.listSpec(it) },
        Entry("library_organize") { LibraryTools.organizeSpec(it) },
        // 知识库 v2 两件套（第一百二十八批）：kb_index 建/增量索引（CONFIRM，只写 App 私有索引文件）；
        // kb_search 关键词检索带来源引用（FREE 只读）
        Entry("kb_index") { KbTools.indexSpec(it) },
        Entry("kb_search") { KbTools.searchSpec(it) },
        // 649 批一：内容创作资料包检索（只读；默认关，设置开关＋本轮 L1 命中才挂）
        Entry("pack_search") { com.example.zhengdao.baopu.pack.PackTools.spec() },
        // 删除（2026-10-18）：默认进回收站，permanent 才真删；禁区一律拒
        Entry("delete_path") { DeletePathTool.spec(it) },
        // 图片处理（2026-10-18）：缩放/裁剪/转格式/取主色/生成图标各档
        Entry("image_ops") { ImageOpsTool.spec(it) },
        // 文生图（第一百五十八批）：原生 Gemini 生图（模型每次从 /models 清单挑；CONFIRM，跑一次烧一张额度）
        Entry("generate_image") { GenerateImageTool.spec(it) },
        // 画板/图表/表格（第一百八十六批）：纯本地排版（不调模型、不联网、不跑 JS），落 图片/ 与 产物/表格/
        Entry("render_artifact") { RenderArtifactTool.spec(it) },
        Entry("draw_chart") { DrawChartTool.spec(it) },
        Entry("draw_table") { DrawTableTool.spec(it) },
        // 选项卡（2026-10-19）：落点在引擎（AskUserTool.sink），表里只放 spec
        Entry("ask_user") { AskUserTool.spec() },
        // 格式层（第三十九批 B）：认脸＋体检（只读）／导出酒馆 PNG（不覆盖）
        Entry("card_inspect") { CardTools.inspectSpec() },
        Entry("card_export") { CardTools.exportSpec(it) },
        // 写卡（第四十五批）：母档 → 三套产物（CONFIRM，不覆盖）
        Entry("card_build") { CardTools.buildSpec(it) },
        // 立绘外貌两件（597）：本地特征＋一致性（FREE 只读图，账落 .appearance.jsonl）／
        // 草稿・视觉描述（唯一外发动作）・进卡（CONFIRM，不覆盖已有外貌）
        Entry("portrait_look") { PortraitAppearanceTool.lookSpec(it) },
        Entry("portrait_appearance") { PortraitAppearanceTool.appearanceSpec(it) },
        // 渐进披露（第五十九批 §1.3）：列出组与解锁状态 / 本会话内解锁某组。
        // FREE：它只改「模型本轮能看见哪些工具」，不碰用户任何文件（与 update_plan 同理，
        // 逼它走确认卡等于每问一次「我有什么工具」就弹一次框）。
        Entry("capabilities") { CapabilitiesTool.spec() },
        // 玄览本地预览（第五十九批 §5.2）：读工作区内一个文件 → 交给玄览「本地预览」页签
        // 只显示。FREE + 只读：不写盘、不发网络请求（断网与禁 JS 在页签那一侧硬拦，§5.2）。
        Entry("preview_local_file") { PreviewTool.spec(it) },
        // 1344：真卡 → 投影 → 玄览本地预览页签（唯一入口）。走 PreviewTool.sink 那一条
        // 已有的显示通道，不另立页面体系；R2 的生产消费点在 ProjectionTool.build。
        Entry("projection_open") { ProjectionTool.spec(it) },
        // 多 Agent 协作（第一百二十七批）：落点在协调器（SubTaskTool.sink），
        // 表里只放 spec。默认不可见（AGENT 组，渐进披露）但**默认启用**——
        // 「看得见」与「开着」是两件事：解锁后立即可用，不必先去设置页找开关。
        Entry("run_subtasks") { SubTaskTool.spec() },
        // 第五百四十九批的遗留两行之一（614 接线批）：把外部的活派给 A2A agent（使臣团）。
        // 落点在 BaopuRuntime（EnvoyTool.sink → EnvoyDeliver），表里只放 spec——同 run_subtasks 房型。
        // 默认不可见（AGENT 组，渐进披露）但默认启用；解锁后每次调用仍必过授权卡（RiskMatrix 点名必问）。
        Entry("delegate_peer_task") { EnvoyTool.spec() },
        // 第六百四十八批 ②（G-572-4）：给一台对端单独出一场准入考（不必等首次委派）。
        // 落点同样在 BaopuRuntime（EnvoyExamTool.sink → EnvoyDeliver.exam → EnvoyAdmission.retest），
        // 表里只放 spec；表序紧跟 delegate_peer_task——摸底与派活是同一件事的两半，读表的人该连着看。
        Entry("exam_peer_agent") { EnvoyExamTool.spec() },
        // 物流查询（第一百九十五批）：只读查本机当日发货表（零网络、零模型调用）。
        // 不要 workspaceRoot：查的是 App 私有 `filesDir/物流/logistics.db`，与工作区无关
        // （inbox 只是她放导出文件的入口，读它的是导入那一步）。
        Entry("logistics_query") { LogisticsQueryTool.spec() },
        // 表单填写（第二百二十四批）：201 的 TeachForm 接进生产的一个工具面——
        // 只填点名的字段、拒填密码/验证码、**永不点提交**（按钮交给人）。
        // 第二百零一批 ① 起要 workspaceRoot：批量分支把每张卡的逐字段回读落 `产物/填表/`；
        // 单发的 fields 分支仍旧只改页面不写盘（拿不到工作区时只有批量会明确拒绝）。
        Entry("form_fill") { root -> FormFillTool.spec(workspace = root) },
        // 不需要 workspaceRoot：它只改玄览里的页面，不写盘（证据随回执返回给模型）。
        // 示教/回放五件（228 批 C 片）：录制/保存/回放/信任名单——页面动作全部复用
        // 196/200/226 的执行链（TeachRecorder/TeachLearner/TeachExecutor），本表只放 spec。
        // 不需要 workspaceRoot：真身网关在 BaopuBrowserWiring（与浏览器件同一条接线）。
        Entry("teach_record_start") { TeachTools.recordStartSpec() },
        Entry("teach_record_stop") { TeachTools.recordStopSpec() },
        Entry("teach_skill_save") { TeachTools.skillSaveSpec() },
        Entry("browser_replay_skill") { TeachTools.replaySpec() },
        Entry("teach_site_trust") { TeachTools.siteTrustSpec() },
        // 622：动作脚本导出/导入（A②）——闸在 TeachScriptExchange，本表只放 spec
        Entry("teach_skill_export") { TeachTools.skillExportSpec() },
        Entry("teach_skill_import") { TeachTools.skillImportSpec() },
        // 624C：纠正两件（边看边纠）——apply＝人批确认闸＋备份留痕；resume＝从第 N 步重跑
        Entry("teach_correct_apply") { TeachTools.correctApplySpec() },
        Entry("teach_correct_resume") { TeachTools.correctResumeSpec() },
        // 第五百零二批：MCP 自配五件（CORE 组，默认可见）——「零新增 UI 入口」的本体：
        // 模型自己列/登记/连/断/写令牌。运行环境由 BaopuRuntime 注入（McpSelfService.env）。
        Entry("mcp_list") { McpSelfService.listSpec() },
        Entry("mcp_add_server") { McpSelfService.addSpec() },
        Entry("mcp_connect") { McpSelfService.connectSpec() },
        Entry("mcp_disconnect") { McpSelfService.disconnectSpec() },
        Entry("mcp_set_token") { McpSelfService.setTokenSpec() },
        // 第六百三十二批：轻办公两件（自研 OOXML 拼装，零新增依赖）。
        // 落点固定 `产物/<名>-<时间>.<ext>`（同名不覆盖，加序号），写成功落一行账。
        // 只写值不写公式；docx 的样式是固定一套（不做样式编辑）。
        Entry("docx_write") { DocxWriteTool.spec(it) },
        Entry("xlsx_write") { XlsxWriteTool.spec(it) },
        // 第六百四十二批：套模板（只换 {{占位符}} 的字，不改版；缺字段整次失败）。
        Entry("docx_template") { DocxTemplateTool.spec(it) },
        // ── 第六百二十一批：剧本五件（原创＋小说改编）────────────────────────
        // 真源 `剧本/<片名>/场次.jsonl`（一行一场）；导出 Fountain ＋ 中文标准剧本，不碰 .fdx / 不做 PDF。
        // 人批链：script_outline（草稿）→ script_approve（**用户在卡上点批准**）→ script_write（一场一次）。
        // script_approve 的弹卡口默认取 AskUserTool.sink（同 AppendPersonaTool 房型），
        // 单测可注入假卡，运行期不许绕过。
        Entry("script_outline") { ScriptOutlineTool.spec(it) },
        Entry("script_approve") { ScriptApproveTool.spec(it) },
        Entry("script_write") { ScriptWriteTool.spec(it) },
        Entry("script_export") { ScriptExportTool.spec(it) },
        Entry("script_trace") { ScriptTraceTool.spec(it) },
        // ── 第六百五十四批：模型提交口两件（学习板块）──────────────────────────
        // 624 阶段二留下的挂账：脚本侧归纳（DraftInducer）有了，模型侧没有提交通道。
        // learn_draft_submit 只到草稿区（人批才转正，与 643 一致）；learn_trace_summary 只读。
        // 两件都不要 workspaceRoot：数据在 App 私有目录（抱朴记忆/观察/），由 ObserveCenter 持有。
        Entry("learn_draft_submit") { LearnTools.draftSubmitSpec() },
        Entry("learn_trace_summary") { LearnTools.traceSummarySpec() },
    )

    /**
     * 把整张表装进注册表（**只装真身**；被关的形态由 [ToolRegistry.find] 在调用时判）。
     *
     * 为什么不在加载时分流：见 [ToolRegistry.find] 的 KDoc——注册表进程级长寿，
     * 开关随时会变，加载时判定等于把「当时的状态」钉死。
     */
    fun loadInto(registry: ToolRegistry, workspaceRoot: () -> File) {
        ENTRIES.forEach { entry ->
            registry.register(entry.factory(workspaceRoot))
        }
        // capabilities 的落点就是注册表本身（名册与解锁都要同时看三样输入：表、用户开关、
        // 会话解锁）。形制照 PlanTool.sink / AskUserTool.sink 的运行时接线房型——
        // spec 注册时拿不到 registry，所以在这里挂。JVM 单测走同一条路，不注假件。
        CapabilitiesTool.sink = registry
    }

    /**
     * 被关工具的桩（Schema 不变：幻觉调用也要先过 SchemaCheck，再拿这条拒绝）。
     *
     * 权限改 FREE 的理由：它根本不执行，没有「可确认的东西」——若保留 CONFIRM，
     * 用户会先看到一个确认框，点完才被告知「这工具被关了」（确认框是纯骚扰）。
     */
    fun disabledStub(spec: ToolSpec): ToolSpec = spec.copy(
        permission = ToolPermission.FREE, // 免确认——它根本不执行，没有可确认的东西
        executor = { _ ->
            ToolOutcome.Rejected(
                "该工具已被用户关闭（在 抱朴 → 抽屉「抱朴设置」→ 抱朴工具 里打开）。" +
                    "本轮不自动打开，也不改写成别的工具。",
            )
        },
    )

    /**
     * 未解锁组的桩（第五十九批 §1.5「诚实」；第九十七批改指路文案）。
     *
     * 组默认不可见 = **不进 tools 数组**（模型看不见），不是「看得见但报错」——那是 §4
     * 打回第一条。但模型仍可能凭旧上下文或幻觉直接调用（协议 B 尤其如此），
     * 这一支保证它拿到的是**明说**：这个组还没解锁，先调 capabilities 申请。
     * 绝不静默。
     *
     * 与 [disabledStub] 的区别要说清：被用户关了的东西 capabilities 也解不开（§1.4），
     * 而未解锁的组是**能**申请解锁的（要用户点同意）——所以两条拒绝的文案不同，
     * 且 [ToolRegistry.find] 里先判「被关」（用户开关优先）。
     */
    fun groupLockedStub(spec: ToolSpec): ToolSpec = spec.copy(
        permission = ToolPermission.FREE, // 同上：不执行，没有可确认的东西
        executor = { _ ->
            ToolOutcome.Rejected(
                "该工具组未解锁：先调 capabilities（无参数可看全量名册，" +
                    "带 enable=[\"${spec.group.key}\"] 会向用户申请启用——用户同意后下一轮才能用）。" +
                    "本轮不解锁、不代调，也不改写成别的工具。",
            )
        },
    )
}

/** JSON 构造辅助（工具 Schema 的字面量写法用；org.json 无 Kotlin DSL，包一层少写 boilerplate）。 */
internal fun jsonObjectOf(vararg pairs: Pair<String, Any?>): JSONObject = JSONObject().also { j ->
    pairs.forEach { (k, v) ->
        when (v) {
            null -> j.put(k, JSONObject.NULL)
            is JSONObject -> j.put(k, v)
            is JSONArray -> j.put(k, v)
            else -> j.put(k, v)
        }
    }
}

/** JSON 数组构造辅助。 */
internal fun jsonArrayOf(vararg items: Any?): JSONArray = JSONArray().also { a ->
    items.forEach { a.put(it) }
}
