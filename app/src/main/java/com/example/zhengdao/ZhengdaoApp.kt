// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
package com.example.zhengdao

import android.app.Application
import android.os.StrictMode
import com.example.zhengdao.baopu.KeyMigrationReport
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.core.ZhengdaoDirs

/**
 * 应用入口。
 *
 * 存在的**唯一理由**：保证 [RunLog] 在**任何入口**都被初始化。
 *
 * ## 历史教训（2026-10-06）
 *
 * `RunLog.init()` 原先只在 `TerminalActivity` 里调用。WebView 时代用户必然先进
 * 终端页，所以日志一直有；换到 Compose 原生 UI 之后用户**根本不进终端**
 * → `appContext == null` → `RunLog.log()` 把日志**静默丢掉**，跨多轮构建零输出，
 * SSE 断连原因完全无法定位（当时还被误判成"异常分支没触发"）。
 *
 * 放在 Application 里初始化，生命周期覆盖所有 Activity 与进程入口，
 * **以后新增任何入口都不必再记得调 init**——这是根治，不是打补丁。
 */
class ZhengdaoApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // 第二百六十四批：debug 包装 StrictMode 主线程读盘探针（见 [installMainThreadDiskReadProbe]）。
        // 必须**最先**装：它要覆盖下面 RunLog.init 与各 install 里的每一处主线程读盘。
        installMainThreadDiskReadProbe()
        // 第二百四十批：RunLog 的「公共区老日志目录」与「单文件搬家」两件事改成注入
        // （先断环：RunLog 原先直接调 Store，而 Store 又调 RunLog，两者互为依赖）。
        RunLog.init(
            this,
            legacyLogsDir = { ZhengdaoDirs.logsDir(it) },
            adoptFile = ZhengdaoDirs::adoptFile,
        )
        // 第一千三百零三批：facts 随包供给——首启把 assets/facts/ 的 14 件补进工作根 docs/facts/。
        // 必须早于任何 AnatomyZones.load 消费者；只补缺失、已存在不覆盖；解析工作根与导出都在
        // 后台线程（264 主线程读盘探针）；失败只记日志，缺文件的降级＋提示归 1292。
        com.example.zhengdao.baopu.facts.FactsBundle.install(this)
        // 第一千三百零四批（返修）：首启把**所有**明文 Key 格迁到密文文件——不只「被读到的那个
        // 通道」。1306 实测同一 Key 存在 user_keys_deepseek 与 user_keys_custom 两处；只迁被
        // 读到的那个 ⇒ 另一个明文永远留在 zhengdao-baopu-provider.xml（复验 grep -c 'sk-' 会红）。
        // 扫全部键名（不是硬编码通道清单）；后台线程（264 主线程零读盘）；整段 runCatching，
        // 失败只记一行日志（不含 Key 原文）、不抛、不阻断启动。
        Thread {
            runCatching {
                val report = com.example.zhengdao.baopu.ProviderPrefs.migrateAllPlaintextKeys(applicationContext)
                logKeyMigration(report)
            }.onFailure {
                RunLog.log("Key 加密迁移失败（不影响使用，下次启动再试）：${it.javaClass.simpleName}")
            }
        }.apply { isDaemon = true; name = "zhengdao-key-migrate" }.start()
        // 第一百六十九批 §3：完成通知只在后台发 ⇒ 这里装前台探针（只数 started，不做别的）。
        AppForeground.install(this)
        // 第六百八十五批：产物类型表自检——「台账准入 ⊆ 打开映射」这条不变式冷启断言一次。
        // 为什么要有：681 的事故是「台账收了 jpg/webp，点开却说打不开」，根因是准入与打开
        // 各维护一份名单。现在只有 ArtifactKinds.TABLE 一张表，自检把「两边对得上」写成
        // 可执行断言（加了一行没给 mime、族与 mime 不一致都会在这里现形）。
        // 只记日志、不阻断启动：表错了不该让用户进不了 App，但必须在日志里留痕。
        com.example.zhengdao.baopu.ArtifactKinds.selfCheck().forEach {
            RunLog.log("产物类型表自检失败｜$it")
        }
        // 第一百八十二批：知识库自动刷新（启动/回前台增量 ＋ MediaStore 可选加速 ＋ 前台周期兜底）。
        com.example.zhengdao.baopu.KnowledgeRefresh.install(this)
        // 第二百九十一批（第二刀）：御医体检的月位——一个月一次、非精确、只在充电时跑。
        // 这里只**排**（KEEP 幂等，重复开 App 不会把周期清零）；跑不跑由 Worker 里的月位闸判。
        com.example.zhengdao.baopu.inspect.HealthScheduler.ensureScheduled(this)
        // 第四百三十二批：暗卫自动档；第五百一十一批把触发换成机会式（手动／负载／7 天下限，
        // 与巡按共用一套条件与各自 6h 冷却）。这里只**排**周期位（KEEP 幂等）：它只是
        // 7 天下限的兜底——醒来先看账，条件不齐一句话都不做；负载那一截由收工事件驱动。
        com.example.zhengdao.baopu.inspect.NocturnalAuto.ensureScheduled(this)
        // 第五百一十一批：巡按自动档（478 的落点）——同款周期位，六项判据与三行报告一字未改，
        // 改的只是"什么时候跑"。放在暗卫后面：先轻后重，两件共用一把重活锁（判据⑦）。
        com.example.zhengdao.baopu.inspect.PatrolAuto.ensureScheduled(this)
        // 第四百五十五批：记忆收编接线——451 交付的唯一入口 FreeTextMemoryStore.importFromFiles
        // 从此有生产调用方。冷启首读：上次导入早于今天 ⇒ 后台静默扫运行时目录一次；
        // 失败只落日志，不弹卡、不阻断（内部再隔 2 秒起跑，不跟冷启动抢 IO）。
        // 可执行入口＝同包 MemoryImportReceiver（DUMP 权限保护的广播），UI 归 U 批。
        com.example.zhengdao.baopu.memoryimport.FreeTextMemoryWiring.install(this)
        // 第二百九十批：斥候——首启/版本变化/回前台（权限变更）后台探一遍"本机能干什么"，
        // 产 `Opinion(source=SCOUT)` ＋ 一页能力清单（`<工作区>/记忆/能力清单.md`）。
        // 必须**在 AppForeground.install 之后**：它要挂前/后台边沿监听（回前台＝用户可能刚改过权限）。
        com.example.zhengdao.baopu.scout.Scout.install(this)
        // 第三百二十八批：金吾卫喂入口通电——装配过程监控观测层（313 巡查逻辑的生产接线）。
        // 必须**在 AppForeground.install 之后**（沿 Scout 的装配次序纪律）；装配失败 ⇒
        // wiring 账记 unavailable（「没巡查」和「巡查没问题」分得清），观测层不挡业务。
        com.example.zhengdao.baopu.agent.JinwuObserve.attach(this)
        // 第四百九十一批（设计修订）：备份收件箱——启动时扫一眼 `Download/证道/导入/`，
        // 发现 zip 就校验并提示一句（**不自动合并**：最保守档；499 授权档落地后改那一处分支）。
        com.example.zhengdao.backup.BackupWiring.install(this)
        // 第五百零二批：MCP 自配通道——五件模型工具（mcp_list/add_server/connect/disconnect/
        // set_token）＋自动 A 启动自动连（守护线程 3s 后试一次，失败一行诊断、机会式重试）
        // ＋自动 B 授权回调后台兜底。必须**在 AppForeground.install 之后**（要挂前台边沿监听）。
        com.example.zhengdao.baopu.mcp.McpSelfServiceWiring.install(this)
        // 第三百八十八单：离场值守——状态仓（SP＋KeyguardManager）与看门狗。
        // 必须在 RunEngine 装配之前：引擎的 awayLocked 闭包读它的问口，装配晚了
        // 第一批卡就问不到"锁着没"。看门狗 KEEP 幂等（重复开 App 不重置周期）。
        com.example.zhengdao.unattended.UnattendedStatus.install(this)
        com.example.zhengdao.unattended.UnattendedWatchdog.ensureScheduled(this)
        // 第五百零四单（安全三件）：停机闸＋通知开关＋生产装配（回滚保险箱落点）。
        // 必须在 RunEngine 装配之前：管线第一条工具调用就要问"停机没"，装配晚了
        // 第一批动作就漏监——与 UnattendedStatus 同一条次序纪律。
        com.example.zhengdao.baopu.safety.HaltGate.install(this)
        com.example.zhengdao.baopu.safety.SafetyPrefs.install(this)
        com.example.zhengdao.baopu.safety.SafetyWiring.install(this)
        // 第五百二十二批（678 海马重放）：**机会式**灭屏触发——只挂一个事件接收器
        // （ACTION_SCREEN_OFF），不轮询、不定时（判据⑤：没有第二个调度器；判据②的
        // 空闲窗口闸在 subconscious 纯层，这里只是把「灭屏」这个时机递过去）。
        // 跑不跑由窗口闸定（夜间/灭屏/无任务），一天 ≤1 次还有天闸兜底。
        // goAsync＋自带线程：接收器 onReceive 在主线程，装配层不许在主线程读盘（264 探针）。
        registerReceiver(
            ReplayScreenOffReceiver(),
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
        )
        // 第七百五十二批（记忆修剪）：同款**机会式**灭屏触发——只挂事件接收器，不轮询
        // 不定时（判据⑤沿用 676/678 的空闲窗口闸；跑不跑由纯层定，天闸 ≤1 次/天兜底）。
        // goAsync＋自带线程：onReceive 在主线程，装配层读记忆文件不许在主线程（264 探针）。
        registerReceiver(
            PruneScreenOffReceiver(),
            android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF),
        )
        // 262六格验收后补：玄览 WebView 远程调试（仅 debug 包）
        // 没有这一行，chrome://inspect 看不到 App 内任何 WebView；
        // 正式包 BuildConfig.DEBUG=false，行为逐字节不变。
        if (BuildConfig.DEBUG) {
            android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        }
        initWebViewDataDirectory()
        logSignature()
        keepalive()
        // v2.2.6 P0（冷启闪退·第二修）：引擎在**主组合之前**建好（Application 里是主线程、全局快照）。
        // 详见 MainActivity 同段注释：引擎的十几个 mutableStateOf 一旦在 Scaffold 的 measure 子组合里
        // 被首次创建，快照 id 就比主组合晚，主组合读它即崩。
        //
        // 629：这里不再是 `runCatching { engine(this) }.onFailure { 退回懒建 }`。那条兜底把
        // 「装配失败」变成一行日志 + 一次静默降级，下一次取用落到组合期照样炸（617 的栈）。
        // 现在装配统一走 [StartupGate]：成功 ⇒ 主界面；失败 ⇒ 记下现场、自动落诊断、
        // 由 `StartupRoot` 画错误页（判据①）。**任何路径都不许绕过这道闸去直接 engine()**。
        com.example.zhengdao.startup.StartupGate.install(this)
        // 第五百八十四单：App 内 MCP 服务端总闸——默认只绑 127.0.0.1:8765（判据⑤）；
        // 471 停机闸联动（判据④：停机 ⇒ 看门狗秒级关端口）；开关默认关，安全台那张卡开。
        // install 只装零件与提交线程池（主线程零套接字——判据⑥），绑定/启停全在 zd-mcp-* 线程。
        // 必须在引擎预建之后：审计账的落点（抱朴记忆/）由引擎装配安装。
        com.example.zhengdao.baopu.mcp.server.McpServerController.install(this, BuildConfig.VERSION_NAME)
        // 第六百二十四批：学习板块观察中枢——落 `filesDir/抱朴记忆/观察/`；开关默认开（判据①），
        // 时间/收割通道可注入（判据④）。install 顺带跑一次 24h 自清；文案走资源（E 卡模板）。
        // 必须**在引擎预建之后**：不碰引擎，但目录真源（MemoryLayout）随运行时口径走。
        com.example.zhengdao.baopu.learn.ObserveCenter.install(
            this,
            com.example.zhengdao.ui.baopu.learnCardTexts(this),
        )
        // 第六百八十九批：状态摘要（653 的 M1）的**账本读取口**——本层只装闭包，不读盘、
        // 不算摘要：真读发生在 `update_plan` 的 ack 尾巴（工具线程），主线程零 IO。
        // 三本账都是既有只读口（起居注 readAll／未办成单 load／未学会清单的 StateFlow），
        // 这里一个写口都没有；神轨实例（670）目前没有生产产生方 ⇒ 缺省恒 null（不插那一行）。
        com.example.zhengdao.baopu.state.summary.StateSummaryWiring.attach(
            diary = { com.example.zhengdao.baopu.safety.SupervisionDiary.readAll(applicationContext) },
            ledger = {
                com.example.zhengdao.baopu.scout.UnfinishedLedger(
                    com.example.zhengdao.baopu.scout.ScoutDirs.ledgerDirs(applicationContext),
                ).load()
            },
            unlearned = {
                com.example.zhengdao.baopu.learn.ObserveCenter.notLearned.value.items.map { it.question }
            },
        )
        // 第七百二十一批：常驻二原语——启动时用既有调度器重排唤醒预约，并在后台续跑
        // 本地库里残留的 pending 事件（主线程零 IO；只落库/续跑，不新建调度器）。
        com.example.zhengdao.alwayson.AlwaysOnWiring.install(this)
        // 第一千四百六十九批：776 审批事务启动恢复——不再只等下一次收工；后台线程幂等补写，
        // 只认已落盘的批准/人驳记录，不代人行批、不阻断启动。
        com.example.zhengdao.baopu.loop.evo.EvoStartupRecovery.install(this)
    }

    // 2026-10-16 旧抱朴线清场：原先这里还有 registerOcShutdownOnFinish()
    // （第⑲刀 issue #14 P1-6 方案③：主页 Activity 结束时收 oc serve）。serve 本身已整条删除
    // （docs/ERRATA.md E-140），收它自然无从谈起 ⇒ 回调一并删除。这里留一行说明，免得以后
    // 有人翻到「App 退出要收什么」时重新发明一遍。

    /**
     * WebView 数据目录后缀（第⑨刀 B · 玄览阶段 2）——**进程初始化处统一设**。
     *
     * 为什么在这里：`WebView.setDataDirectorySuffix` 是**静态、每进程一次性**，必须在
     * 任何 WebView 创建前调用（② AOSP `WebView.java`："This API must be called before any
     * instances of WebView are created in this process and before any other methods in the
     * android.webkit package are called by this process"，迟了抛 IllegalStateException）。
     * `Application.onCreate` 是全进程最早的代码点。
     *
     * 后缀取值 `xuanlan`：把玄览的 WebView 数据（cookie/cache/localStorage）收进
     * `app_webview_xuanlan/` 独立目录——命名归属清晰，且将来若有第二个用 WebView 的
     * 进程不会撞默认目录。
     *
     * ⚠️ **单进程内多标签不可能各有数据目录**（同 API 的进程级语义决定）：标签间
     * cookie/storage 共享，与桌面浏览器普通标签一致；每标签隔离的是 WebView 实例本身
     * （历史栈/页面状态/JS 上下文/渲染优先级），见 BrowserTabManager 的 KDoc。
     *
     * 失败不致命：个别 WebView provider 不支持时 runCatching 兜住（日志留痕），
     * 浏览器功能本身不依赖这个后缀。
     */
    private fun initWebViewDataDirectory() {
        runCatching {
            android.webkit.WebView.setDataDirectorySuffix("xuanlan")
            RunLog.log("WebView 数据目录后缀 = xuanlan（进程级，玄览阶段 2）")
        }.onFailure { e ->
            RunLog.log("⚠️ WebView setDataDirectorySuffix 失败（不影响浏览器功能）：${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /**
     * 保活留档（#5，2026-10-09）。
     *
     * 分两半，**同步 / 异步的界线是有意的**：
     * - [com.example.zhengdao.keepalive.KeepaliveWatcher.install] 同步跑（注册生命周期回调、
     *   `onTrimMemory`、未捕获异常处理器、巡检线程）——它不读磁盘也不起进程，必须赶在
     *   第一个 Activity 之前装好，否则"用户刚进界面就被杀"这一档会漏；
     * - [com.example.zhengdao.keepalive.KeepaliveArchive.onStartup] 丢后台线程——它要
     *   `logcat -d`（起一个进程）并读写若干文件，放在 `onCreate` 里会拖着冷启动。
     *   顺序上它**必须在 RunLog 之后**：归档出来的结论本身也要进日志。
     */
    private fun keepalive() {
        runCatching {
            com.example.zhengdao.keepalive.KeepaliveWatcher.install(this)
            Thread {
                runCatching {
                    com.example.zhengdao.keepalive.KeepaliveArchive.onStartup(this)
                    com.example.zhengdao.keepalive.KeepaliveWatcher.heartbeat(this, "进程启动（归档完成）")
                }
            }.apply { isDaemon = true; name = "zhengdao-keepalive-archive" }.start()
        }
    }

    /**
     * 启动签名自检（2026-10-09，ERRATA E-065）。
     *
     * 只落一行日志 —— 用户看得见的那份提示在 `MainActivity`（非官方包启动时弹一次）
     * 与设置页「关于」（常驻一行来源）。放这里是因为 [RunLog] 刚 init 完，
     * 日志是任何入口（含终端独立 Activity）都会有的共同出口。
     */
    private fun logSignature() {
        runCatching {
            when (com.example.zhengdao.util.SigningCheck.check(this)) {
                com.example.zhengdao.util.SigningCheck.Result.OFFICIAL ->
                    RunLog.log("启动自检：安装包签名 = 官方 ✓")
                com.example.zhengdao.util.SigningCheck.Result.UNOFFICIAL ->
                    RunLog.log("⚠️ 启动自检：安装包签名不是官方的 —— 这个包被重新签过名（重打包）。如果你不是从作者 GitHub 下载的，建议换回官方包。")
                com.example.zhengdao.util.SigningCheck.Result.UNKNOWN ->
                    RunLog.log("启动自检：读不到安装包签名（已跳过）")
            }
        }
    }

    // 第二百四十八批（第四刀）：`autoCleanJunk()`（缓存清理 + 旧代迁移 + 通知）随终端一起搬到
    // zhengdao-term —— 它清的是 rootfs/agent 缓存，主仓已经没有那些目录了。
    // 第二百四十八批（第四刀）：`autoCleanJunk()`（缓存清理 + 旧代迁移 + 通知）随终端一起搬到
    // zhengdao-term —— 它清的是 rootfs/agent 缓存，主仓已经没有那些目录了。

    /**
     * DEBUG 包的**主线程读盘探针**（第二百六十四批的证据装置，release 不装）。
     *
     * 为什么要有：判据是「StrictMode `detectDiskReads` 不再报」，而这句话只有在真机上带
     * 日志才验得了。`penaltyLog` 会把每一处违规打成一行，形如
     * `StrictMode policy violation; ~duration=12 ms: android.os.StrictMode$StrictModeDiskReadViolation`，
     * 其中 `~duration` 就是这一处读盘在主线程上真正耗掉的时间——改动前后拿它做读数。
     *
     * 只开 `detectDiskReads`（本批只治读盘）：写盘不在这一批的判据里，全开会把日志淹掉。
     * `StrictMode.setThreadPolicy` 只作用于**调用它的线程**（这里就是主线程），恰好是我们要的。
     * release 不装：StrictMode 有运行时开销，且 logcat 是外送面（N-4 的收窄口径）。
     */
    private fun installMainThreadDiskReadProbe() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .penaltyLog()
                .build(),
        )
    }
}

/**
 * 522/678 海马重放的**机会式**灭屏触发（事件接收器，不是调度器：零轮询、零定时，
 * 判据⑤「没有第二个调度器」的边界——跑不跑由 subconscious 纯层的空闲窗口闸定）。
 *
 * goAsync ＋ 自带线程：`onReceive` 在主线程，而装配层要读记忆/消息库——
 * 主线程零读盘（264 探针纪律）。接收器随进程活；进程死了错过灭屏就等下一个时机
 * （页签打开那一路还在），不补偿、不补跑。
 */
private class ReplayScreenOffReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
        if (intent.action != android.content.Intent.ACTION_SCREEN_OFF) return
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                com.example.zhengdao.baopu.subconscious.replayOnScreenOff(app)
            } finally {
                pending.finish()
            }
        }.apply { name = "zhengdao-replay-screen-off" }.start()
    }
}

/**
 * 第七百五十二批（记忆修剪）的灭屏触发接收器（房型照 [ReplayScreenOffReceiver]；
 * 判据⑤「没有第二个调度器」的边界——跑不跑由 memoryprune 纯层的空闲窗口闸定）。
 * 第七百五十八批起走**前置门**：总开关／周期／频率门全在 pruneOnScreenOffGated
 * （门槛拦下＝零写零账零耗天闸）；接收器本体照旧只管灭屏事件。
 * goAsync ＋ 自带线程：`onReceive` 在主线程，装配层要读记忆文件——主线程零读盘
 * （264 探针纪律）。随进程活；进程死了错过灭屏就等下一个时机，不补偿、不补跑。
 */
private class PruneScreenOffReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
        if (intent.action != android.content.Intent.ACTION_SCREEN_OFF) return
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                com.example.zhengdao.baopu.memoryprune.pruneOnScreenOffGated(app)
            } finally {
                pending.finish()
            }
        }.apply { name = "zhengdao-prune-screen-off" }.start()
    }
}

/**
 * 1329：把「Key 加密迁移计数」记成一行日志。
 *
 * 从 [ZhengdaoApp.onCreate] 的后台 Thread 里单独抽出来，是为了让 `migrateAllPlaintextKeys(...)`
 * 调用点到 `.start()` 之间保持紧凑（既有源码闸按字符窗口钉住这段结构，见 ProviderKeySourceGateTest）。
 *
 * 只记数量与档位：成功 / 跳过 / 失败 + 是否续跑未完成迁移；失败明细只含 slot 名（如
 * `user_keys_deepseek`）与失败类型枚举，**绝不含 Key 原文**——与 1304 的日志纪律一致。
 */
private fun logKeyMigration(report: KeyMigrationReport) {
    RunLog.log(
        "Key 加密迁移计数｜成功 ${report.tally.migrated}／跳过 ${report.tally.skipped}／" +
            "失败 ${report.tally.failed}${if (report.resumedIncomplete) "｜续跑未完成迁移" else ""}" +
            // 1341③：账本两处 commitPut 任一没确认就明说「账本未落成」，不再当成「账本已记」。
            "${if (!report.ledgerCommitted) "｜账本未落成" else ""}" +
            report.failures.joinToString("") { f -> "｜${f.slot}:${f.kind}" },
    )
}
