// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：第二十六批（内核抽取）。裁决与口径：`docs/派工单-2026-10-18-第二十六批-内核抽取.md`
// ＋ `docs/口径-2026-10-18-L2.5定义与升级闸门.md`。
//
// ⚠️ 先说清楚一句（也印在 docs/KERNEL.md 顶部）：
//    「把边界收在一处」**不能让模型碰不到代码**——模型根本没有写 APK 源码并重编译的通路。
//    这层的真实价值是四条：
//      ① 单一真相源（一处改，所有引用跟着变）
//      ② 改动可见（谁动内核，git diff 一眼看到）
//      ③ 门禁可扫（KernelGuardTest 钉住「唯一来源、不许重复字面量、不许被改成 var」）
//      ④ 有地方挂规矩（以后写「这属于内核，模型不可提案」有落点）
//    安全性仍然来自「模型没有那条通路」，不来自模块划分。
//
// 权威表（谁能改）：
//    · 人（用户/开发者）：可以改，**改完要有留痕**（26-B 落地：写 `[kernel] …` 到 RunLog）
//    · 模型（运行时）：不改、也不可提案改 —— 见 `docs/KERNEL.md`
package com.example.zhengdao.baopu.kernel

import com.example.zhengdao.baopu.SegmentKind
import com.example.zhengdao.core.ZhengdaoDirs

/**
 * 抱朴内核：**七条边界**的唯一真相源。
 *
 * 只放常量与纯判据：不许 import Android、不许 I/O、不许 Compose（`KernelGuardTest` 会扫）。
 * 每个子 object 对应派工单里的一条边界，KDoc 写清「这条在防什么」。
 */
object BaopuKernel {

    /**
     * ① 数据边界：能读写的只有工作区（默认 `Download/证道`，可被用户改）。
     *
     * 157 批（用户 2026-10-23「目录收口」）后，工作区可见目录**恰四个**：
     * `产物/`（唯一对外输出口）、`投递/`（用户投递处）、`备份/`（App 管改前快照，
     * 模型只读）、`记忆/`（每日日记＋项目记忆）；回收站 `.回收站/` 隐藏保留。
     * 旧 `资料库/{整理,投递,原始,改版}` 与 `.baopu-bak` 一律走 [com.example.zhengdao.baopu.MemoryLayout]
     * 的迁移（幂等、不丢文件），**新代码不许再引用旧路径**（legacy 常量只服务迁移）。
     *
     * 记忆三层（用户同日「记忆目录约定」）：`<工作区>/记忆/{日记,归档}`＋`<工作区>/记忆/项目记忆.md`
     * 随工作区走；全局一份在 App 私有 `filesDir/抱朴记忆/`（全局记忆＋写前快照备份，
     * **不进工作区**）；全局与工作区不许互相覆盖。
     */
    object Data {
        /**
         * 抱朴唯一对外输出口（旧 `资料库/整理`）。
         *
         * 第二百四十批起**真源在 :core**（[ZhengdaoDirs.PRODUCTS_DIR]）：资料库
         * （`core/kb/KnowledgeBase`）与抱朴读同一个常量。这里保留同名同值别名，
         * 只为不改动抱朴侧几十处调用点 —— **不许在这里改值**。
         */
        const val DIR_PRODUCTS = ZhengdaoDirs.PRODUCTS_DIR

        /** 用户投递原件的目录（旧 `资料库/投递`，已退回工作区根）。 */
        const val DIR_DELIVER = "投递"

        /** 改前原文件快照（旧 `.baopu-bak`）：App 管、**模型只读**、产物不许写进去。 */
        const val DIR_BACKUP = "备份"

        /** 回收站（删了能捞；隐藏保留，不并进备份、不迁移）。 */
        const val DIR_TRASH = ".回收站"

        /** 记忆根（每日日记＋项目记忆＋归档都在它下面）。 */
        const val DIR_MEMORY = "记忆"

        /** 每日日记子目录（`<工作区>/记忆/日记/YYYY-MM-DD.md`）。 */
        const val DIR_DIARY = "日记"

        /** 归档子目录（月度摘要/过期条目；`<工作区>/记忆/归档/`）。 */
        const val DIR_ARCHIVE = "归档"

        /**
         * 灵感 L0 原文子目录（534；`<工作区>/记忆/灵感/<id>.md`）。
         *
         * 灵感＝记忆双系统的 L0 原文层（`设计-记忆双系统-2026-11-05.md` §一）：
         * 一句话直写、不自动摘要、不自动进 L2、不自动成待办；只追加、永不自动删
         * （只有用户能删）。放在 `记忆/` 整棵之内 ⇒ [MemoryLayout.allowedWrite]
         * 的既有写入边界原样罩住它，不另开一块可写区。
         */
        const val DIR_INSPIRATION = "灵感"

        /** 项目记忆文件（`<工作区>/记忆/项目记忆.md`）。 */
        const val FILE_PROJECT_MEMORY = "项目记忆.md"

        /** App 私有全局记忆根（`filesDir/抱朴记忆/`）：全局记忆＋快照备份，不进工作区。 */
        const val DIR_GLOBAL_MEMORY = "抱朴记忆"

        /** 全局记忆文件（`filesDir/抱朴记忆/全局记忆.md`）。 */
        const val FILE_GLOBAL_MEMORY = "全局记忆.md"

        /** 记忆写前快照目录（`filesDir/抱朴记忆/备份/`）。 */
        const val DIR_MEMORY_BACKUP = "备份"

        /** 记忆快照保留份数（写前备份轮转；改小＝安全网变薄，须在账上留理由）。 */
        const val MEMORY_BACKUP_KEEP = 5

        // ── 旧布局（157 迁移专用；新代码不许引用） ──────────────────────────────
        // 第二百四十批：真源在 :core（[ZhengdaoDirs.LEGACY_LIBRARY_DIR]），此处为同名同值别名。
        const val LEGACY_LIBRARY_DIR = ZhengdaoDirs.LEGACY_LIBRARY_DIR
        const val LEGACY_LIBRARY_RAW = "资料库/原始"
        const val LEGACY_LIBRARY_DONE = "资料库/整理"
        const val LEGACY_LIBRARY_DELIVER = "资料库/投递"
        const val LEGACY_LIBRARY_REVISED = "资料库/改版"
        const val LEGACY_BACKUP_DIR = ".baopu-bak"

        /** 迁移存档落点（死目录 `资料库/改版` 的内容；在 `产物/` 下，不新增顶层目录）。 */
        const val DIR_MIGRATED_ARCHIVE = "_迁移存档"

        // ── 相册（199；268 起截屏改落系统截屏夹 `Pictures/Screenshots/`） ─────────────
        //
        // 为什么这些名字在内核：`Pictures/证道/` 是**工作区之外的第二个读根**（设计 §2.2），
        // 任何地方自己拼一次就是「第二套路径」；而且 `MediaPathGateTest` 要能一处钉住。
        // 截屏本体的落点真源在 `MediaOwnership.relShotDir()`（268 起＝系统截屏夹）。
        /** 相册根目录名（`Pictures/证道/`）。 */
        const val DIR_ALBUM = "证道"

        /** **存量**截屏子目录（`Pictures/证道/截屏/`，199–267 的落点；只剩账本识别，无新写入）。 */
        const val DIR_ALBUM_SHOTS = "截屏"

        /** 相册里**模型生图/图生图**的子目录（`Pictures/证道/图片/`；268 没动）。 */
        const val DIR_ALBUM_IMAGES = "图片"

        /** 自产条目归属账本（`<工作区>/.归属.jsonl`；一行一条，只追加）。 */
        const val FILE_MEDIA_LEDGER = ".归属.jsonl"
    }

    /** ② 执行边界：A 内核三条 —— 不跨 rootfs、不起子进程、只在工作区活动。 */
    object Exec {
        const val CROSS_ROOTFS_ALLOWED = false
        const val SUBPROCESS_ALLOWED = false
        const val WORKSPACE_ONLY = true
    }

    /** ③ 工具边界：工具集与 schema 只能人改（模型不许增删工具、不许改描述里的权限语义）。 */
    object Tools {
        /**
         * 工具名一律 `snake_case`；新工具必须同时进设置页文案表
         * （`ui/baopu/BaopuToolLabels.kt` 的 LABEL / DESC 两张表）。
         *
         * 413 起这不是「记得补」的自律：`BaopuToolLabelCoverageTest` 按
         * `ToolGroupTable.switchableNames()` 逐名字核对，漏一个就红并点名。
         */
        const val TOOL_NAME_PATTERN = "^[a-z][a-z0-9_]*$"

        /** 工具结果回灌给模型时的单次上限（字符）。 */
        const val TOOL_RESULT_MAX_CHARS = 8 * 1024

        /**
         * 工具结果超过这个字符数就**落盘改写**（模型只看到摘要 ＋ 落盘提示）。
         * 26-B 从 `baopu/agent/GuardPipeline.kt` 搬进来，那边保留同名委托。
         */
        const val SPILL_THRESHOLD_CHARS = 4_000

        /** 落盘后回灌给模型的那截摘要有多长。 */
        const val SPILL_SNIPPET_CHARS = 2_000
    }

    /** ④ 授权边界：确认制与超时。模型可以把动作**提案**给人，不能把 CONFIRM 改成 FREE。 */
    object Auth {
        /** 确认卡超时（只算前台时间）。 */
        const val CONFIRM_TIMEOUT_MS = 15 * 60 * 1000L

        /** 确认轮询间隔。 */
        const val CONFIRM_POLL_MS = 100L

        /** 写进确认卡的参数上限（防把整本书塞进确认卡）。 */
        const val CONFIRM_ARGS_MAX_CHARS = 8 * 1024
    }

    /**
     * ⑤ 停止与预算边界（用户 2026-10-18 补的第 4 条边界：**停止权**）。
     * 这一族是「模型绝不能把自己调成 ∞」的那几个数：步数、失败数、自修次数、熔断、压缩阈值。
     */
    object Budget {

        /** 分段数（189 §1.2）：总量切成几段，每段结束是一个复盘点（默认不打扰）。 */
        const val STEP_SEGMENTS = 3

        /** 每段步数（189 §1.2）：段边界＝第 100/200 步，只记日志＋可选非阻塞卡。 */
        const val STEPS_PER_SEGMENT = 100
        /**
         * 一次 run 最多几步（步 = 一次模型轮次）＝ 段数 × 每段步数（见下两条）。
         *
         * v1 写死 16（程枢版 §2 刹车数值）。2026-10-19 用户真机口径：「好像 16 步不够啊」——
         * 现实里的活是「回收站里十几个文件逐个删」这类串行任务，16 步连一半都走不到就停了，
         * 用户得反复说「继续」，比放开更贵 ⇒ 先抬到 48；再一轮口径「初次探索某个网络平台的
         * 制卡过程，那肯定很多步」——探路要开页/快照/点/读字段，一个表单就十几步 ⇒ 120
         * （仍是硬刹车：到顶必停，不会无限烧）。
         *
         * 2026-10-24 第一百八十九批抬到 **300**＝3 段×100（派工单「先装刹车，再抬上限」）：
         * 抬上限的同一次变更里必须同时落两道新刹车，否则只是把「原地打转烧钱」从 120
         * 放大到 300——① 主循环「同工具同参 ≥3 次」熔断（[REPEAT_CALL_LIMIT]），
         * ② 「连续 12 步无新工具结果」熔断（[NO_PROGRESS_STEPS]）。段边界只是记账点
         * （记一行复盘日志），**不许**做成阻塞等待（派工单 §1.4）。
         */
        const val MAX_STEPS = STEP_SEGMENTS * STEPS_PER_SEGMENT


        /**
         * 同一工具同一参数（规范化后）一个 run 里最多调几次（189 §1.1）。
         *
         * 与 [MAX_TOOL_FAILURES] 的区别：那个是「工具坏了」，这个是「工具没坏但模型在
         * 打转」——同样的调用第 3 次出现，结果不会变，多跑只会烧步数（子 Agent 的同款
         * 判据 `SubAgentRunner` 已真机验证过：8 步兜圈的病就是它收的口）。
         */
        const val REPEAT_CALL_LIMIT = 3

        /**
         * 连续多少步没有产生「新的工具结果内容哈希」就停（189 §1.3）。
         *
         * 防的是不靠步数也看得见的烧钱：模型换个说法反复拿同一批数据（哈希相同），
         * 步数刹车要等 300 步才拦，这条 12 步就拦。
         */
        const val NO_PROGRESS_STEPS = 12

        /** 连续多少次工具失败就停手问人。 */
        const val MAX_TOOL_FAILURES = 3

        /** 收尾闸允许自修几次。 */
        const val MAX_VERIFY_REPAIRS = 1

        /** 通道连续失败几次就熔断。 */
        const val CHANNEL_BREAK_THRESHOLD = 3

        /** 一轮里最多换几次通道。 */
        const val MAX_CHANNEL_SWITCHES = 2

        /** 压缩触发线＝窗口 × 该比例（与绝对上限取小）。 */
        /**
         * 压缩触发比例（窗口的百分之多少才压）。
         *
         * v1 是 0.85；2026-10-19 用户真机口径：「上下文压缩的太早了点，100万上下文，
         * 怎么也得当前会话的百分之 70 左右才自动压缩吧」⇒ **0.70**。
         * 配下面那条绝对上限一起改，否则 1M 窗口仍会被 120k 的上限按在 11% 就压。
         */
        const val COMPRESS_THRESHOLD = 0.70

        /** 压缩触发线的绝对上限（窗口再大也不许超过它）。 */
        /**
         * 压缩触发线的绝对上限（防止元数据吹出 10M 这种窗口）。
         *
         * 2026-10-19 从 120_000 抬到 900_000：120k 的上限在 1M 窗口上等于"11% 就压"，
         * 正是用户说的"压得太早"。900k 只当护栏用（1M 窗口的 70% ＝ 734k，不被它碰）。
         */
        const val COMPRESS_ABS_MAX_TOKENS = 900_000

        /** 可压旧消息条数下限（少于这个数不压）。 */
        const val COMPRESS_OLD_MESSAGE_MIN = 60

        /** 单次压缩最多处理多少条。 */
        const val COMPRESS_MAX_MESSAGES_PER_RUN = 200

        /**
         * 压缩**永不触碰**的段（压缩红线）。26-B 从 `baopu/ContextAssembler.kt` 整块搬进来，
         * 那边改成引用这里 —— **不许**在两处各写一份（抄错一个段名就是红线被悄悄改掉）。
         *
         * 为什么这个集合在内核里、而 [SegmentKind] 枚举不搬：枚举序本身就是拼装层的
         * 「缓存前缀顺序」判据，动它要改整条组装链；内核只持有「哪些段不许压」这一条判据。
         * 依赖方向：内核 → 纯枚举（无 Android、无 I/O），K1 仍然成立。
         */
        val NEVER_COMPRESS: Set<SegmentKind> = setOf(
            SegmentKind.PERSONA_A, SegmentKind.PERSONA_B, SegmentKind.PERSONA_C,
            SegmentKind.HARD_FACTS, SegmentKind.MEMORY,
        )
    }

    /**
     * ⑥ 外发边界（用户 2026-10-18 补的第 5 条边界）：**数据送给谁**。
     * provider 白名单、浏览器 scheme 白名单、桥的监听地址 —— 三条都是「出去的口子」。
     */
    object Egress {
        /** 允许 WebView 打开的 scheme（别的 scheme 一律拒）。 */
        val ALLOWED_SCHEMES: Set<String> = setOf("http", "https")

        /**
         * 桥只绑本机回环，且要 token。
         * TODO(刀4后并入)：`browser/WebViewEngine.kt` 里那份 `allowedSchemes` 等浏览器线稳定后并进来，
         * **不许**再留第二份常量。
         */
        const val BRIDGE_BIND_LOOPBACK_ONLY = true
    }

    /** ⑦ 准入门：评测集与基线只能人改；模型可以加用例，不能删用例、不能改阈值。 */
    object Gate {
        /** 进化闸门的用例数下限（`eval/` 里那 10 例）。 */
        const val EVAL_MIN_CASES = 10
    }

    /**
     * ⑧ harness 韧性/预算/收工阈值（978 批 · harness 缺口实现）。
     *
     * 为什么进内核：派工单 #2/#3 明写「阈值不许硬编码在调用处」，H4 要求常量进 kernel
     * 并写来源。这一族都是「模型不可提案放宽」的刹车/仲裁线，与 [Budget] 同一条纪律。
     * 具体判据在 `baopu/harness/`（纯函数，无 Android/IO），引擎只委托、不自带字面量。
     */
    object Harness {
        // ── #2 模型端失败退遻f重试 ────────────────────────────
        /**
         * 同一失败最多重试几次（不含首次）。来源：FailurePolicy.MAX_RETRY_ATTEMPTS=2
         * （第八十七批统一失败策略），978 保持原值、只把真相源从策略类搬进内核；
         * 放宽须走 [BaopuKernel] 变更留痕。
         */
        const val RETRY_MAX_ATTEMPTS = 2

        /** 退遻f基数（毫秒）。来源：FailurePolicyConfig.backoffBaseMs=500L（第八十七批）。 */
        const val RETRY_BASE_MS = 500L

        /** 退遻f封顶（毫秒）。来源：FailurePolicyConfig.backoffMaxMs=8_000L（第八十七批）。 */
        const val RETRY_MAX_MS = 8_000L

        // ── #3 token 口径熔断 ───────────────────────────────────
        /**
         * 单轮累计 token 熔断线。来源：978 派工单 §一「#3 token 口径熔断」——
         * 今天 `runTokens` 只记账不拦（拿不到算 0）；熔断线取单轮步数上限
         * ([Budget.MAX_STEPS]=300) × 每条回复保守 6k token ≈ 1.8M。
         * 这是「先读数后阈值」的护栏：缺读数 ⇒ absent(reason)，不按 0 放行。
         */
        const val TOKEN_CIRCUIT_LIMIT = 1_800_000L

        // ── #9 环境基线进 prompt ──────────────────────
        /**
         * 环境基线单条最大字符数。来源：978 派工单 §一「#9 ≤N 字」——
         * 取 80 字（与硬事实卡同量级，够写「时间/工作区/模型/通道」四字段）。
         */
        const val ENV_BASELINE_MAX_CHARS = 80

        // ── #13 追加面 token 统一仲裁 ──────────────────────
        /**
         * 追加面（extraNotes 九路）合计 token 预算。来源：978 派工单 §一「#13 谁多谁让」——
         * 取 1_500 token（与上述回灌预算量级），
         * 超出按优先级让位，缺 tokensOf 读数 ⇒ absent(reason)，不按 0 放行。
         */
        const val APPEND_TOKEN_BUDGET = 1_500

        // ── #14 三层验收硬闸 ───────────────────────────
        /**
         * 三层验收红档的「硬失败条数」线（达到即拦）。来源：978 派工单 H2「红必须停」——
         * 红档定义见 `harness/AcceptanceGate`；此值=1 意为「一条红就停」。
         */
        const val ACCEPT_RED_LIMIT = 1

        // ── #15 显式收工 ────────────────────────────────────
        /**
         * done 判定要求的最低证据条数。来源：978 派工单 H3「done 需证据」——
         * 至少 1 条（验收结论行在即可），缺证据 ⇒ 不 done 并列出缺什么。
         */
        const val DONE_MIN_EVIDENCE = 1
    }
}
