import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JavaToolchainService

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// P0-1（2026-10-19 质量门禁点灯）：单测覆盖率。
// 只出报告、不设门槛；用 Gradle 自带的 jacoco 插件，不新增第三方依赖。
apply(plugin = "jacoco")

// 版本号单点定义：defaultConfig 与输出文件名共用（GitHub Actions 产物带版本，用户可辨新旧）
// v2.0.0（2026-10-09）：**里子工程 + 环境信任链**——第一个真正换「引擎」的主版本。
//   Rust 核心收口（sha256 / rootfs 解压 / 增量补丁解压 / Ed25519 验签全部进单个
//   libzhengdao_core.so；native 不可用时自动回退 Java，且回退本身可观测）；
//   环境包索引 Ed25519 签名上线（先验签后解析，Rust 与平台实现对拍，不一致按拒绝处理）；
//   增量更新（差分补丁）落地；环境包瘦身（剔除 GPU 软件渲染栈，落盘 −118 MB）；
//   本地包校验值改为**以签名索引为准** + 过期 `.sha256` 边车自愈（E-053）；
//   入库 `.so` 门禁（16 KB 页对齐 + JNI 入口符号）；抱朴 Tab 可用性三修。
// v1.3.0（2026-10-07）：**可靠性清债 + CI 止血**——无新增功能面。
//   启动链路三修（~/.local/bin 进 PATH / 启动幂等 / 已装误判成未装）；opencode 启动事故
//   （截断文件冒充已安装）+「进终端唯一入口静默失败」；终端页唯一化；E2 storageGranted
//   单一判定源；B2 移除终端 npm 版 opencode；CI 补 assembleRelease + 统一签名密钥。
// v1.2.0（2026-10-07）：**终端环境优化**——不修 UI、不加功能，只动终端里的环境本身。
//   卸载终端 npm 版 opencode；修复抱朴配置路径（v1.1.1 曾误指终端 taiji 的 guest 死路径）；
//   网络四项与 IP 钉住的尝试及撤除；工作区 .ignore；资源监控与体检三态。
// 版本序列：v1.0.0(12) → v1.1 → v1.1.1(13) → v1.2.0(14) → v1.3.0(15) → v2.0.0(16)
// ⚠️ v2.0.0 是**主版本**：换的是引擎与信任根（解压/校验/验签主路径进 Rust、索引签名成为
//    唯一信任锚、本地包校验值优先级改变），不是靠新功能面撑版本号（用户 2026-10-09 拍板）。
// ⚠️ 14 的归属曾有过争议：v1.1.1 裁决④一度把 14/1.2.0 划给 ChatGPT 线，
//    该线已归档，14 归还本计划（2026-10-07 用户拍板）。
// ⚠️ v1.3.0 是**可靠性清债版**：启动链路三修 + OpenCode 启动事故 + 终端页唯一化 +
//    E2 单一判定源 + B2 移除终端 npm 版 opencode + CI 止血（assembleRelease / 签名统一）。
//    没有新增功能面，故 versionName 只进 patch 级的语义在这里体现为 1.2.0 → 1.3.0
//    （用户 2026-10-07 拍板用 1.3.0 而非 1.2.1）。
// ⚠️ 2.0.1（2026-10-09，ERRATA E-056）：修的是自家 2.0 带出的回归 —— uv 的缓存被挂到
//    共享存储（FUSE）上，FUSE 既建不了软链也拿不到 flock，于是 hermes 依赖装不上。
//    只动挂载表与一条日志文案，无新功能面，故进 patch 级。
// ⚠️ 2.0.2（2026-10-09，ERRATA E-059 / E-060）：盯着「用户不会卸载 App、只会一直点重试」
//    这一个场景 —— 缓存的安装脚本自检（HTML 错误页 / 门户页 / 半截文件一律判废重下）、
//    残锁清面（`index.lock` 之外还清 `*.lock`）、已装 Agent 的 ⋮ 里多一个「重新安装」；
//    另外「安装中」卡片提前说明可能停在 Agent 自己的配置提问上（按 ESC 跳过，别按 Ctrl+C）。
//    仍无新功能面，故继续进 patch 级。
// ⚠️ 2.0.3（2026-10-09，ERRATA E-061 / E-062 / E-063 / E-064）：第一个**带新功能面**的 2.0.x ——
//    「资料库」（知识库集成）：把资料丢进 `/sdcard/Download/证道/资料库/原始/`，App 自动生成
//    `整理/00-目录.md` 并给终端里的 AI 指路（`/root/AGENTS.md`）；P2 借抱朴的免费模型给长文档补摘要
//    （`.docx` 也能读，P3a）。只加功能、不动既有链路，故仍进 patch 级。
// ⚠️ 2.0.4（2026-10-09，ERRATA E-065）：用户问「会不会被别人拿去卖」之后的**署名与出处** ——
//    关于页写清作者（小信多多）/ 版本来源（官方发布 ✓ / ⚠️ 非官方（被重新打包过））/ 许可证 GPL-3.0 /
//    联系作者；安装包签名自检（官方证书 SHA-256 与运行时装包签名对比，**只提醒不拦功能** ——
//    GPL 明确允许别人改代码自己签名，拦了会误伤自己编译自己用的用户）；README 写明转载与
//    二次打包的态度。仍无破坏性改动，故进 patch 级。
// ⚠️ 2.0.5（2026-10-09，ERRATA E-058）：抱朴与设置页的提示条（「已复制到剪贴板」等）从**屏幕顶部**
//    搬回屏幕底部 —— 根因是宿主节点写在 `Modifier.fillMaxSize()` 里的 Box 中，fillMaxSize 会把固定
//    最小约束一起传给子节点，SnackbarHost 因此被量成整屏（实测 1312×2425），`align(BottomCenter)`
//    只管摆放、救不回被撑大的宿主，于是落到了宿主左上角；修法是给宿主加
//    `wrapContentHeight(Alignment.Bottom)`（抱朴页与设置页各一处）。另附开放 Issue #6 的存储结论
//    （hermes 是 git 安装 ⇒ `.git` 不能剥离，改做 cache/installs 清理），不改任何逻辑，故进 patch 级。
// ⚠️ 2.0.6（2026-10-09，ERRATA E-066 ~ E-068）：三件事一起进 —— ①「怡然两个红叉」的真因修复
//    （hermes 的 `facts.json` 记录的依赖环境是 **guest 视角**路径，App 却按宿主视角判读写 ⇒
//    既误报 ✗、又会把记录改写成 hermes 找不到的路径；E-066）；②缓存清理新增「清理 Agent
//    缓存包」按钮（真机一次释放 437MB，不碰 `tools`/`installs`/`uv.lock`）+ 抱朴人设 v2
//    （不再谎称自己跑在 Debian 里 —— 它的 shell 就是安卓宿主 mksh；E-067）；③Release 正文
//    机制修正（`body_path` 此前钉死 `release-notes.md`，导致 v2.0.1~v2.0.5 五份正文一模一样；
//    E-068）。仍无破坏性改动，故进 patch 级。
// ⚠️ 2.0.7（2026-10-09，ERRATA E-069）：抱朴与终端**彻底分开**（用户拍板）—— 抱朴的工作区从
//    共享的 `Download/证道` 换成 App 私有的 `files/oc/workspace`，安装包缓存从
//    `Download/证道/opencode` 搬到 `files/oc/pkg`（旧的自动搬家并清掉），抱朴的预置（人设 +
//    `opencode.json` 字段）从「终端启动」这条路径搬进抱朴自己拉 serve 之前，人设升 v3。
//    终端的共享工作区 / 资料库 / 日志一律不动。旧装机升级即自动搬家，无需用户操作。
// ⚠️ 2.0.8（2026-10-09，ERRATA E-072~E-076）：一轮「维护与优化」批次，六件事：
//    ①#1 存储读取回归——真机读写 `/sdcard` 的仪器冒烟用例 5 例（`StorageReadWriteSmokeTest`）
//      + JVM 静态防复发守卫（`StoragePermissionGuardTest`，进 CI）；②#2 输入回归页
//      （`ui/ImeRegressionActivity`：三场景脚本自检 + 页面手工走查，终端改动后 30 秒回归 IME，
//      E-074）；③#3 存储提示与自动清理——启动检测可清理 >500MB、安装进程在跑就跳过、
//      完成后静默通知；④#4 全 App 错误提示——「最近问题」清单（`core/IssueCenter.kt`），
//      30+ 处只写日志的失败变成界面上可重试/可修复/可反馈的卡片（E-070）；⑤#5 后台被杀留档
//      （`keepalive/KeepaliveArchive.kt` + `KeepaliveWatcher.kt`，被杀前后 logcat 可查，E-071）；
//      ⑥#8 存储优化——hermes 旧依赖代自动清理（保留当前代 + 最新一代）、可选工具
//      （chromium/ffmpeg/cua-driver/agent-browser）按需清理、公共区安装包只留「当前 + 上一个」、
//      体检面板「存储占用」区块 + 明细/一键清理（E-073、E-075）。
//      ⚠️ 同时修掉一个**静默了整代**的缺陷：安卓 13+ 的 `POST_NOTIFICATIONS` 既没声明也没请求
//      ⇒ 所有通知（含 #3 的静默清理提示）被系统丢掉；现已在清单声明并在冷启动按需请求（E-076）。
//      仍无破坏性改动，故进 patch 级。
// ⚠️ 2.0.9（2026-10-10，ERRATA E-081~E-085）：一天里连着五批收口，全部有真机取证：
//    ①E-081 Hermes 退出「恢复上次装过的 Agent」候选（它的官方安装器在受限网络下必然失败，
//      依赖链又重；只关恢复入口，安装卡片照旧）；②E-082 信任边界三条（P3-2 公共区安装脚本
//      改为**执行私有副本**、P3-5 解包防路径穿越、P3-6 缺校验值拒绝安装）；③E-083 rootfs
//      审计的两条真 BUG（Rust 解压不认「0 条目」、termux-proot 每次开会话重算 313,648 B
//      哈希 ⇒ 新增「戳」记忆）；④E-084 FIX-F：提问时把本机找到的「资料库线索」附在这句话
//      后面一起送进终端（App 自己不再把内容发出去）；⑤E-085 审计工作表第一批五条（软链
//      linkname 越界、resolv.conf 权限不还原、路径前缀判断、增量空间预检、zz 脚本按内容
//      比对）。仍无破坏性改动，故进 patch 级。
// ⚠️ 2.0.10（2026-10-10，终端视觉升级；三个分支一次性合并落地）：
//    ①配色——新增 Catppuccin Mocha 并设为**出厂默认**（16 个 ANSI 色一次给全，明暗不靠
//      「亮一档」区分），含选区色；设置页「配色」仍可切回经典黑白 / 琥珀 / 复古绿 / 浅色；
//    ②字体——正文换成 JetBrains Maple Mono（Nerd Font 版）并**按 GB2312 常用集子集化**
//      （6,763 汉字 + 终端必备符号 + NF 图标区，工具 `tools/subset-terminal-font.py`）：
//      字体 17.94 MB → 6.46 MB、APK 13.53 MB → 7.82 MB、首次加载 72–73 ms → 27 ms；
//      子集化后 2:1 中英对齐逐像素复核**仍是 0 px 偏差**（验收页
//      docs/acceptance/terminal-font-subset-spacing-2026-10-10.md）；
//    ③间距——新增「舒适」档：行高 1.15×、画布上下各留 4dp、功能键条 48dp；设置页
//      「终端外观 → 行距」可选舒适/紧凑（紧凑＝旧版观感，只改行盒高度、不动列宽换算）。
//      仍无破坏性改动，故进 patch 级。
// ⚠️ 2.0.11（2026-10-11，ERRATA E-089~E-090）：两条修复 + 一条文档，全部无破坏性改动：
//    ①E-090 opencode 装不上（**v2.0.9 起 100% 失败**的回归）——E-082 在 `OcManager.extract()` 里
//      把 `substringAfter("files/usr/")` 改成 `removePrefix("files/usr/")`，而归档条目名以
//      `data/data/com.termux/` 开头 ⇒ 一个字都没剥掉、整包落到 `files/oc/usr/data/…` 错位，
//      `installed()` 判否 ⇒ 报「释放后二进制缺失（包不完整？）」。现改为前缀常量
//      `PKG_ENTRY_PREFIX` + `relPathOf()`（准入判断与剥前缀共用同一前缀），并顺手清掉旧版
//      错位残留（真机回收 275 MB）、给这条失败补一行日志。真机验收：清理 275 MB 残留 →
//      `OpenCode 2.0.22 释放完成（2 个文件）` → 抱朴 ● 已连接（SSE HTTP 200）；
//      `OcExtractPathTest` 13 例全绿（全套 63 suite / 563 例 / 0 失败）。
//    ②E-089 资料库扫描不再静默截断：清单自己写一行「只列了前 2000 个」，设置页状态带
//      「（已达扫描上限，可能未列全）」；`资料库/说明.md`「各种格式都行」改准。
//      ⚠️ 这条只有代码复核 + 单测，未做真机复现（触发需要 `资料库/原始/` 下 > 2000 个文件）。
//    ③README / README.en 把系统要求（Android 16+ / arm64）提到第一屏。
//    仍无破坏性改动，故进 patch 级。
// ⚠️ 2.0.12（2026-10-11）：三批修复攒在一起发，均无破坏性改动：
//    ①抱朴连接保活（用户报「每次重进抱朴都会重新连接」）：网络实例与轮询/SSE 改挂进程级
//      `OcRuntime`（原先挂在页面上，切 Tab 即销毁），`OcRepository.open()` 按纯函数
//      `shouldReopenConnection()` 判断"连接还活着就复用"。真机验收：切到终端再回抱朴，
//      日志为 `open 复用现有连接：会话 ses_…（切 Tab / 返回不重连）`，期间 SSE 事件照收
//      （docs/acceptance/taiji-keepalive-2026-10-11.md）。附 E-093：换包后首次进抱朴可能
//      因 serve.log「listening 先、password 后」的落盘竞态拿到 null 密码 → 401，
//      已给孤儿 serve 分支补有界等待。
//    ②E-092 缓存口径：ffmpeg 是 hermes **必需**包（`pm/install.py` 的 drift 里 optional
//      才跳过），原先被「可选工具清理」当可清项删掉 ⇒ hermes 每次启动报
//      `install out of sync (ffmpeg: …)` 且不会自愈；现归入保留，并新增「hermes 自检」组
//      列出「已注册但目录不在」的包。另：终端外观卡的 字号/画布留白/配色 改为只读默认
//      （只有行距可选）、快捷键条 `⌫` 改发 Delete（CSI `3~`）、公共区安装脚本可单独清。
//    ③UI/UX 审计 10 条 P0/P1（台账 §A #21）：首页按钮折行、顶栏副行溢出、抱朴关闭/删除
//      防误触与文案、终端选词时左缘右滑不再误关、权限抽屉 remember 跨请求残留、
//      抽屉底部被键盘/手势条遮挡、存储卡「统计中…」等。
//    仍无破坏性改动，故进 patch 级。
// 2.0.13（2026-10-11）：git 提速与加固（镜像包装器 + push 直连，E-096）、仅私有模式判据修好（E-094）、
//    网络预检改横幅不再往会话里打字（E-095）、资料库 .docx 指引补可照抄命令（E-080）、
//    文档补「PRoot 不提供安全隔离」与 Debian rootfs 许可段（E-097/E-098）、
//    **正式包改用独立 release keystore**（E-099）、顶栏标题改短并加 autoSize（另一会话产出，蓝总管验收）。
//    ⚠️ 换签名钥匙 = 装这一版前必须先卸载旧版（README、CI 正文、E-099 三处都写明）。
//    【2026-11-05 更正】当时写"卸载＝整个 Debian 环境重下"已**过时**：终端整仓已拆到
//    `zhengdao-term`（2.2.x 起），本 App **没有 Debian/rootfs/proot**。卸载的真实代价改为
//    "丢 App 私有数据（账本/人设/记忆/技能/设置）"；工作区在共享存储、卸载不受影响。
// 2.0.14（2026-10-11）：三处用户点名的界面改动 ——
//    ①首启权限引导合并成一个**权限页**（原来是一次弹一个系统对话框，用户说「有点晃眼也不符合
//      使用习惯」）：一屏列全、逐条点授权，记「已引导过」不再反复弹；
//    ②终端长按「更多」删掉「重载字号」一项（字号已有双指缩放 + 设置页「终端外观」可看），
//      并把「搜索选中文字」从写死 bing 的 URL 改成 `ACTION_WEB_SEARCH`（交给手机自己的默认
//      搜索 / 浏览器，只有设备没有可用 App 时才回落到浏览器打开搜索 URL）；
//    ③设置页「保活记录（被杀留档）」由内联大卡改成一行入口，内容搬进独立页面。
//    仍无破坏性改动，故进 patch 级。
// 2.0.15（2026-10-11）：三处真机反馈到的卡顿 / 路径问题 ——
//    ①清理「Agent 缓存包」时界面卡住（原来在 Compose 的 onClick 里同步删目录）：改成丢到 IO 线程，
//      按钮就地显示「清理中…」，并且**同一次遍历**里把文件数 / 目录数 / 真实字节数一起数出来
//      （不再「先量后删」两趟走）；
//    ②换工作区后资料库跟着换、旧那份像丢了：换之前先问一句，可以选「复制过去并切换」或
//      「只切换，资料留在原地」；当前资料库还没挂载而别处有一份带资料的，会指出来并给一键复制；
//    ③在 App 外面往「原始」文件夹放东西、App 里没反应：回到设置页（ON_RESUME）即自动重新整理，
//      不需要先进终端。
//    另附渲染层两处（台账 §B-补-47）：选词拖动时不再跟着滚终端；「显示列 → 合法游标列」的判据
//    收敛成单一第一方实现，并修掉「行内出现零宽字符就把手柄列夹回去」的毛病（有 JVM 单测）。
//    仍无破坏性改动，故进 patch 级。
// 2.0.16（2026-10-11）：许可边界与信息架构收尾 ——
//    ①**第一方代码自本版起改为「保留所有权利」**（用户拍板；依据 = 全历史 710 提交无外部人类贡献者）：
//      根 `LICENSE` 换成第一方声明，原 GPL-3.0 全文**逐字节**移入 `licenses/GPL-3.0.txt`，
//      **≤ v2.0.15 的已发布版本仍按 GPL-3.0 分发**（GPL 不可撤回）。随包正文因此变成**九份** .txt
//      （第一方声明在包内名 `LICENSE-zhengdao.txt`）；设置页「关于 → 许可证」与「开源许可」页
//      同步改口径。新增 `CONTRIBUTING.md` / `CLA.md`（外部贡献须先签 CLA，且必须早于第一个外部 PR）。
//    ②设置页信息架构重排：入口页 + 六个二级页（另一会话产出，蓝总管验收）——终端外观 / 工作区 /
//      资料库 / 保活记录 / 运行日志 / 帮助；首页「去设置看记录」「看日志」的通知按钮**接到对应二级页**
//      （台账 §B 顺序 11 = 原 §B-补-42；此前两处都只是打开设置首页）。
//    仍无破坏性改动，故进 patch 级。
//    2.0.17（2026-10-11 深夜，用户「今天就彻底结束了」那一轮）：
//    ① 进终端不再自动重放上次 Agent 的启动命令（ERRATA E-113）；② 首页体检「Hermes 依赖环境」
//      红叉误报修掉（E-114）；③ hermes 自己装的扩展——浏览器工具 agent-browser/chromium 与桌面
//      自动化 cua-driver——一律保留、不给任何清理入口（E-115）。三条都是修正既有行为，仍 patch 级。
//    2.0.18（2026-10-13，前端线与「扫 bug / 死代码」两批合并后收口）：
//    ①界面双语化 + 深色主题（另一会话产出，蓝总管本机验收后合并）：全部用户可见文案进
//      `res/values-en/`（743 键与中文一一对应、占位符零差异）＋ `res/xml/locales_config.xml`
//      ＋ manifest `localeConfig`；设置页「外观」可切跟随系统 / 浅色 / 深色；体检改并行流式
//      上屏（TCP 探测 1.2s→0.6s）、首页 Toast→Snackbar、「上次值」缓存接住数字位点；顺带
//      修掉 3 处「按中文文案判分支」——切英文后必然失效的真 bug。终端页标题
//      「证道 - Debian 13.7」按用户点名豁免、不翻。
//    ②明文放行收窄（审计）：`usesCleartextTraffic="true"` → `network_security_config`
//      白名单，只放行回环。曾把 `deb.debian.org` 也加进去，后**撤掉**：明文策略只在平台
//      网络栈生效（AOSP NetworkSecurityPolicy），不拦 bionic 的 `connect()`，guest 里的
//      apt 是 glibc + GnuTLS 原生程序 ⇒ 与 NSC 无关（真机实测 `apt-get update` 照常）。
//    ③E-097 收口（用户拍板「随包分发」）：镜像构建时把 348 个 Debian 包的 `copyright` 收成
//      `/usr/share/zhengdao-copyright.tar.zst`（4.78 MiB → 0.49 MiB；份数 < 300 即 `exit 1`），
//      并作为独立资产随 Release 分发（v2.0.13~v2.0.17 的旧镜像已回补挂上）。
//    ④「扫 bug 与死代码」一批（审计）：安装锁罩住会话启动（`withPrepareLock`）、备份规则由
//      AGP 空模板改成逐条 exclude、serve 停服判据收窄到 `/oc/usr/bin/opencode`、
//      `BackgroundOnly` 把「别在主线程量内存」变成会抛的断言、越界判据统一到 `PathGuard`、
//      硬件退格在粘滞 Ctrl 下也镜像行缓冲（`HardwareKeyBufferGuardTest` 钉住）、删 3 个零引用类型。
//    ⑤本版新增两道「不许静默退化」的关卡：本地打 release 包若没设 `ZHENGDAO_KEYSTORE_FILE`
//      直接失败（见下方发版签名断言）；CI 增加许可证正文门禁 `tools/check-licenses.py`
//      （E-105 实测过 AGP 会剥掉构件里的 `META-INF/LICENSE*`，所以「随构件分发」不能当承诺）。
//    仍无破坏性改动，故进 patch 级。
// ⚠️ 2.1.1（2026-10-13）：patch 级 —— 修 **E-123「抱朴页切到历史会话后页面不重载」**。
//    现象（用户 2026-10-13 真机报障，逐字：「我刚刚在抱朴页切换会话的时候就有个出错，然后关闭 APP
//    重进了才没问题的。是那种切换回旧聊天会话的时候」）：切会话后页面停在空列表、看着像卡死/出错，
//    杀进程重进才恢复。根因：`OcRepository.switchSession()` 先把 `sessionId` 预置成目标 id，再去调
//    `open()`；而 `open()` 的连接复用判据（v2.0.12 / §A #22 引入）看到 `requested == current` 就
//    整段 `return`（只打「open 复用现有连接」，不 `loadAll`、不重建轮询与 SSE）⇒ 换会话等于没换。
//    修法：把「清残留状态」抽成 `BaopuState.afterSessionSwitchStarted()`，**刻意不动 sessionId**，
//    让判据照旧判「换会话」；`switchSession()` 只负责清状态 + 调 `open()`。两条 JVM 回归用例钉住
//    （`OcConnectionPolicyTest`：「预置状态绝不动 sessionId」「预置后 + 判据 ⇒ 必须重开」）。
//    另附一处顺带澄清：`startNewSession()` 走同一条路，一并修好。
//    无破坏性改动：与 v2.0.13~v2.1.0 同一把发布钥匙，**直接覆盖安装、数据全在**。
// ⚠️ 2.1.0（2026-10-13）：本版是**新功能面**，故进 minor 级（2.0.x 那几版都走 patch 级）。
//    ①Agents 页新增 **Codex CLI 卡**：npm 全局安装 `@openai/codex`，启动命令 `codex --no-daemon`
//      （`--no-daemon` 必须是**顶层**标志，写到子命令后面 Codex 会报未知参数 —— §A #69 的坑一）；
//      这张卡只做安装 / 启动 / 卸载三件事，**不预置** `~/.codex/config.toml`、**不预置**
//      `models.json`、App 内**不收**密钥（用户 2026-10-13 拍板：国外用户走官方登录；
//      想换基底——比如 DeepSeek——的人自己在 guest 里配，卸载时 `~/.codex` 保留）。
//    ②终端 **WakeLock 空闲策略**：保活锁不再跟「会话存不存在」走，改为跟「终端有没有活动」走 ——
//      每 30s 汇总本 UID 全部进程的 CPU jiffies，连续 20 轮（10 分钟）单轮 < 2 jiffy 且累计
//      < 15 jiffy 才释放；释放期间活动回来立即重取；通知文案两态（会话运行中 ⇄ 空闲休眠）。
//      判据一律偏保守：**宁可多持锁，不误判为空闲**（用户逐字）。
//    ③抱朴 **401 自治愈**（E-093 的另一半）：收到 401 就用**重新解析到**的 serve 密码重试一次
//      （OkHttp 原生 `Authenticator`，最多重试一次、SSE 不碰）；密码解析改为「收集候选口令
//      （最多 3 个、新→旧）+ `GET /api/session` 探针定案」，不再只看日志最后一行。
//    三处都无破坏性改动：与 v2.0.13~v2.0.18 同一把发布钥匙，**直接覆盖安装、数据全在**。
// ⚠️ 2.1.2（2026-10-16）：patch 级 —— 本版只把 `main` 上攒着的批次收进正式版（**无破坏性改动**：
//    `minSdk` 仍是 36、安装门槛没抬；与 v2.0.13~v2.1.1 同一把发布钥匙，覆盖安装即数据全在）。
//    用户 2026-10-16 逐字：「**先发版这些，然后要有个预告。免得跨越太多，后面乱套。**」⇒ 正文
//    `.github/release-notes/v2.1.2.md` 除本版条目外，**新增「接下来 · 抱朴」预告段**（改的是抱朴
//    一页、三条边界、先零件后组装、发布节奏不变），台账 §E 同记一条预告，两边口径一致。
//    ①**四 Tab 改名 ＋ 四枚底栏图标**（抱朴 / 逍遥 / 玄览 / 怡然；`Taiji*`→`Baopu*`、目录
//      `ui/taiji/`→`ui/baopu/`、图标 `CaveIcon`→`XiaoYaoIcon` 等，中英 locale 与门禁同步）。
//    ②**玄览（浏览器）整条线**：阶段 0/1/1.5/2/3 —— 起始页、多标签隔离（上限 20）、地址栏
//      搜索与前进后退、底栏浮动胶囊、切 Tab 记得上一页、终端 OSC 8 与裸 URL 转 App 内打开、
//      标签条「导出给 agent」的眼睛（页面快照三文件）；**首载死锁 E-142** 一并修掉（引擎投递
//      改走主 Looper Handler）。
//    ③**浏览器桥**（`bridge/` 四文件 ＋ 设置页二级页）：11 条命令、口令 token、默认关闭、
//      只监听 `127.0.0.1:14080`；`tabId` 精确路由、title 脱敏、`execJS` 改脚本级包装、
//      请求体按 Content-Length 字节数读（中文不再空回）、异常必回 JSON。
//    ④**安全两处**（第51刀 N6 / N7）：敏感键值后的内容不再被吃掉（`SensitiveRedactor` /
//      `PageSnapshot` 四处值类补 `&`）；非法协议提示不再不可达（`BrowserUrlPolicy.shouldReject`
//      提到归一化之前，`intent://` `javascript:` `file://` 终于走 `browser_blocked_scheme`）。
//    ⑤**抱朴页改判**：oc 二进制版结案（E-140），页面留失败卡与「重试」直到抱朴线重做；
//      见 §E 抱朴线（刀 0 未开工）。
//    ⑥一批手感 / 无障碍 / 性能修：字号阶梯落表、首页大标题随滚动收缩、冷启动最多一个系统框、
//      触摸目标 48dp、对比度复算（错误红字 5.4:1、粘滞键 5.06:1）、弱网横幅改活体探针、
//      怡然下拉刷新、日志落私有目录 ＋ 导出日志（SAF ＋ 整篇脱敏）、备份规则排凭据。
//    ⑦底子：`targetSdk` 28 → 36（E-134 证伪「必须 ≤28」；PRoot 四件套迁 `jniLibs`）、终端
//      一批修复（光标脏区 / 纵向换算 / DCS 超限 / OSC 52 / 滚轮 / 功能键配色）。
//    ⑧单测：发布时 **1244 例 / 173 suite**（0 失败 0 错误、9 例按环境条件跳过）。
val appVersionName = "2.3.0"

// ── 签名钥匙：由环境变量**显式钉死**，不再依赖 AGP 自己猜目录（docs/ERRATA.md E-014 §7）──
// 背景（2026-10-07 深夜实测）：CI 把本机那把 debug keystore 还原到 $HOME/.android/debug.keystore，
//   keytool 读出来的指纹**就是**存量用户那把 key（44e2fe86…a3be18）——可打出来的 release 包
//   却是**另一把随机 key** 签的（连着两次各不同：18e5268a… / 9409433d…）。
//   ⇒ runner 上 AGP 解析到的 store 并不是我们写进去的那一份；原因尚未定论
//     （`:app:signingReport` 已进 CI 日志常驻诊断）。
// 因此：CI 里设 ZHENGDAO_KEYSTORE_FILE=<keystore 绝对路径>，这里把 AGP 内建「debug」签名配置的
//   storeFile 直接钉到该路径。本地不设这个变量 ⇒ 行为与从前一字不差（仍用 ~/.android/debug.keystore）。
val zdKeystorePath: String? = System.getenv("ZHENGDAO_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

// ── 发版签名断言（2026-10-13）──────────────────────────────────────────────────
// 为什么需要：release 变体用的是 AGP 内建「debug」签名配置（见下面 buildTypes 里的说明），
//   本机没设 ZHENGDAO_KEYSTORE_FILE 时它会**静默回退**到 `~/.android/debug.keystore` ——
//   打出来的「正式包」与存量用户机上那把签名不一致，用户只能卸载重装（卸载会清掉 App 私有
//   目录 = 整个 Debian 环境重下，E-014 / E-099 的旧伤）。CI 侧本来就有两道关卡（build.yml
//   还原钥匙时对指纹、assembleRelease 之后 apksigner 验产物），唯独「在本机打正式包」这条路
//   没有任何提示，所以补这一道**配置期**断言：要跑 release 任务而钥匙没设 ⇒ 直接失败。
// 只对名字里带 Release 的任务生效 ⇒ debug 包、单测、Lint、IDE 同步都不受影响。
// CI 的 R8 冒烟（.github/workflows/ci.yml）不带这个变量、产物也刻意不发布，故显式传
//   -PallowDebugSignedRelease 放行（它只验「混淆与资源收缩会不会炸」）。
val releaseTaskNames = gradle.startParameter.taskNames.filter { it.contains("Release") }
if (releaseTaskNames.isNotEmpty() && zdKeystorePath == null &&
    !project.hasProperty("allowDebugSignedRelease")
) {
    throw GradleException(
        "拒绝在没有发版钥匙的情况下打正式包：本次任务 ${releaseTaskNames.joinToString(" ")}，" +
            "但环境变量 ZHENGDAO_KEYSTORE_FILE 未设置 ⇒ 产物会用 ~/.android/debug.keystore 签，" +
            "存量用户无法覆盖安装、只能卸载重装（详见 docs/ERRATA.md E-014 / E-099）。" +
            "请先设置 ZHENGDAO_KEYSTORE_FILE / ZHENGDAO_KEY_ALIAS / ZHENGDAO_KEYSTORE_PASSWORD / " +
            "ZHENGDAO_KEY_PASSWORD；确实只想验证混淆与资源收缩（产物不发布）时，加 " +
            "-PallowDebugSignedRelease 放行。"
    )
}

// ── 构建身份（561，2026-11-09）：commit 短号＋dirty 后缀＋构建时刻＋ABI ──────────
// 为什么在 gradle 里做：BuildConfig 是唯一进包的构建事实源；关于页与开发核对包
// （BuildAuditPack）都只读它，三处（关于页 · build.gitSha · Release 说明）才对得上同一号。
//
// 短号优先级（派工单 561 追加段）：
//   ① `-Pzhengdao.gitSha=<值>`：显式覆盖。负例测试（`-Pzhengdao.gitSha=local` ⇒ release
//      构建必须红）与事故复现用；也给"从 tarball 构建、没有 git"的场合一个手工报名号的路。
//   ② 环境变量 GITHUB_SHA（CI 检出即有）——取前 8 位。
//   ③ 本机 `git rev-parse HEAD`——工作树/分支都随本树 HEAD，取前 8 位。
//   ④ 都取不到 ⇒ `local`：**release 闸直接拒**（见下），debug 照常（能跑，只是没号）。
//
// dirty 后缀：`git status --porcelain` 非空 ⇒ 号后追加 `-dirty`。CI 检出天然干净，本机
// 改着代码构建是常态——号必须诚实到「这份产物对应这份工作区」，-dirty 就是那句实话。
// 规矩（用户 2026-11-09）：**带 -dirty 的包不许对外发布**；CI 在 release job 加闸。
val zdAbiFilters = listOf("arm64-v8a")

// 短号的唯一实现：ValueSource。为什么必须是 ValueSource 而不是配置期直接算或执行期 Provider：
//   · 本仓开了 configuration-cache——DefaultConfig/BuildConfigField 的值都是配置期定死的 String，
//     缓存复用会搬旧号；而 ValueSource 的值参与缓存漂移检测：提交变化/脏区变化 ⇒ 值变 ⇒
//     缓存自动失效重算 ⇒ 号永远对得上「这份产物对应这份工作区」（配置期 .get() 即注册漂移追踪）。
//   · AGP 9.4 的 BuildConfigField.value 只收 Serializable（Provider 重载已删）⇒ 执行期求值
//     在 BuildConfig 这条路上没有落点，ValueSource 是唯一兼顾"新鲜"与"缓存正确"的口。
interface ZdBuildShaParams : ValueSourceParameters {
    /** 仓库根（工作树根）：git 在这里跑，工作树/分支随本树 HEAD。 */
    val dir: DirectoryProperty

    /** `-Pzhengdao.gitSha=…` 显式覆盖（561 负例测试与事故复现用）；空串＝无覆盖。 */
    val shaOverride: org.gradle.api.provider.Property<String>
}

abstract class ZdBuildShaSource : ValueSource<String, ZdBuildShaParams> {
    override fun obtain(): String {
        val dir = parameters.dir.get().asFile
        val override = parameters.shaOverride.orNull?.trim()?.takeIf { it.isNotEmpty() }
        val head = override
            ?: System.getenv("GITHUB_SHA")?.trim()?.takeIf { it.length >= 8 }
            ?: gitLine(dir, "rev-parse", "HEAD")?.takeIf { it.length >= 8 }
            ?: return "local"
        // local（git 不可用/负例覆盖）不带 dirty 后缀：没有号就谈不上"脏"，闸按 == "local" 拦它
        if (head == "local") return "local"
        val dirty = gitLine(dir, "status", "--porcelain")?.isNotBlank() == true
        return head.take(8) + if (dirty) "-dirty" else ""
    }

    private fun gitLine(dir: File, vararg args: String): String? = ZdGit.line(dir, *args)
}

/**
 * 跑一条 git 只读命令；git 不在 PATH／不在仓库里 ⇒ null（调用方兜底）。
 *
 * ⚠️ 为什么是 `object` 而不是脚本顶层函数（683 实测踩过）：Kotlin 脚本里的顶层函数是**脚本类的成员**，
 * ValueSource 这类由 Gradle 反射实例化的类一旦引用它，就会捕获脚本实例 ⇒ 编译成
 * `non-static inner class` ⇒ `Could not create an instance of type … is a non-static inner class`
 * （第一次跑 :app:zdPrintVersionIdentity 就红在这）。`object` 的成员是静态可达的，不会有这层绑定。
 */
object ZdGit {
    fun line(dir: File, vararg args: String): String? = runCatching {
        val proc = ProcessBuilder("git", *args)
            .directory(dir)
            .redirectErrorStream(true)
            .start()
        val out = proc.inputStream.bufferedReader().readText().trim()
        proc.waitFor()
        out.takeIf { proc.exitValue() == 0 }
    }.getOrNull()
}

val zdBuildSha = providers.of(ZdBuildShaSource::class) {
    parameters.dir.set(rootDir)
    parameters.shaOverride.set((findProperty("zhengdao.gitSha") as String?) ?: "")
}

// ── versionCode 派生（683，2026-11-16）────────────────────────────────────────
// 病（673 第⑫项）：同一台手机装包前后，`dumpsys package` 里 versionCode 44、versionName 2.2.6
//   **一模一样**，「装的是不是新包」只能靠 lastUpdateTime + codePath + 包内 GIT_SHA 反推。
//   ⇒ 号必须由构建派生，写死一个数就等于「所有构建都是同一个版本」。
//
// 口径：versionCode = 提交总数 × 1000 + 短号指纹（HEAD 短号前 7 位十六进制 ÷ 1000 的余数）。
//   · 同支线上每多一条提交 ⇒ 提交数 +1 ⇒ 号至少 +1（后三位最多吃掉 999）⇒ **递增**，
//     adb install -r 不会掉进 INSTALL_FAILED_VERSION_DOWNGRADE；
//   · 只由「提交数、短号」两个 git 事实决定 ⇒ **同 commit 幂等**；不掺工作区脏不脏、
//     不掺构建时刻 ⇒ 本机脏树与 CI 干净检出**同 commit 必同号**（683 判据②④）；
//   · 跨支线可能撞见同一个提交数（分叉点各走各的），后三位指纹负责把这种撞车拆开
//     —— 1/1000 才会再撞，那时「关于页的 sha7」还能分辨（单一数字口径本就不可能绝对无撞）。
// 为什么不用提交时间戳：本仓有同一秒内的多条提交（rebase/批处理提交），`%ct` 会给出同值。
// 为什么不用 `rev-list --count` 单值：不同支线正好同数时又回到「新旧不分」。
// 上限：2147483647 / 1000 ⇒ 约 2,147,483 条提交（本仓 ~80 条/天也算足够宽）。
interface ZdVersionCodeParams : ValueSourceParameters {
    /** 仓库根：git 在这里跑。 */
    val dir: DirectoryProperty

    /** `-Pzhengdao.versionCode=<十进制数>` 显式覆盖（负例/复现/无 git 环境用）；空串＝无覆盖。 */
    val override: org.gradle.api.provider.Property<String>
}

abstract class ZdVersionCodeSource : ValueSource<String, ZdVersionCodeParams> {
    override fun obtain(): String {
        parameters.override.orNull?.trim()?.takeIf { it.isNotEmpty() }?.let { o ->
            require(Regex("\\d{1,9}").matches(o)) {
                "-Pzhengdao.versionCode=$o 不是十进制数（只收 1–9 位数字，683）"
            }
            return o
        }
        val dir = parameters.dir.get().asFile
        // 浅克隆里 `rev-list --count` 只会数到检出深度 ⇒ 号会小得离谱且与 CI 对不上。
        // 直接红，并指名修法；CI 两处 checkout 都已是 fetch-depth: 0。
        check(ZdGit.line(dir, "rev-parse", "--is-shallow-repository") != "true") {
            "浅克隆数不出提交总数（git rev-list --count 只数得到检出深度）⇒ versionCode 会算错。" +
                "请 `git fetch --unshallow`（CI 上 actions/checkout 需 fetch-depth: 0），" +
                "或 -Pzhengdao.versionCode=<十进制数> 显式指定（683）。"
        }
        val count = ZdGit.line(dir, "rev-list", "--count", "HEAD")?.toLongOrNull()
        val sha = ZdGit.line(dir, "rev-parse", "HEAD")?.takeIf { it.length >= 7 }
        check(count != null && count > 0 && sha != null) {
            "推导不出 versionCode（git 不可用 / 不在仓库里）⇒ 请从 git 检出构建，" +
                "或 -Pzhengdao.versionCode=<十进制数> 显式指定（683）。"
        }
        val fingerprint = sha!!.take(7).toLong(16) % 1000
        return (count!! * 1000 + fingerprint).toString()
    }
}

val zdVersionCode = providers.of(ZdVersionCodeSource::class) {
    parameters.dir.set(rootDir)
    parameters.override.set((findProperty("zhengdao.versionCode") as String?) ?: "")
}

/** versionNameSuffix 与关于页共用的短号：**7 位**（派工单口径 sha7）；`local` 原样返回。 */
val zdSha7: String get() = zdBuildSha.get().trim().take(7)

// 发版闸（561）：正式包必须带真短号。本机没 git／没有 CI 号 ⇒ GIT_SHA 只能是 local，
// 这种包对不上仓库里的任何提交，打出去就是"对不上号的包"——直接失败，不是警告。
// 两道（各管一半场合）：
//   ① 配置期断言（这里）：缓存未命中/CI 全新检出时先红，失败发生在一分钱编译之前；
//   ② 执行期闸任务 zdReleaseIdentityGate（挂到 assembleRelease/bundleRelease 的依赖上）：
//      配置缓存**复用**时脚本顶层代码不再执行 ⇒ ①会静默跳过，②保证每次真构建都过闸。
// 负例验收（561 追加判据①）：`gradlew :app:assembleRelease -Pzhengdao.gitSha=local` 必须红。
val zdReleaseTaskNames = gradle.startParameter.taskNames.filter { it.contains("Release") }
if (zdReleaseTaskNames.isNotEmpty() && zdBuildSha.get() == "local") {
    throw GradleException(
        "拒绝打没有 commit 号的正式包：本次任务 ${zdReleaseTaskNames.joinToString(" ")}，" +
            "但 GIT_SHA 只能算出 local（没有 GITHUB_SHA、git 也不可用/未覆盖）。" +
            "local 的包对不上仓库里的任何提交，不允许发版（561 追加判据①）。" +
            "请从 git 检出（工作树/CI）构建，或用 -Pzhengdao.gitSha=<8位短号> 显式报名号。"
    )
}

android {
    namespace = "com.example.zhengdao"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.zhengdao"
        // 打包口径（2026-10-15 第㉕刀，依据 docs/ERRATA.md E-134）：
        //
        // 旧口径（已废）：「targetSdk 必须钉死 28 —— Android 10 起 W^X 禁止 targetSdk≥29 的
        // 应用从可写数据目录 exec，而 rootfs 跑在数据目录里 ⇒ 不可上调的架构级禁令」。
        //
        // E-134 证伪的是「**必须 ≤28**」这条必然性：真机原型（荣耀 PGT-AN10 / Android 16 /
        // targetSdk 36）把 Termux 四件套打进 jniLibs（nativeLibraryDir 只读且可执行）＋
        // PROOT_LOADER 显式指向后四判据全过。关键机制：guest 二进制由 proot loader **mmap
        // 进内存**加载（原型 ProotRunner.kt 原话「Android 从不直接 execve rootfs 里的任何
        // 文件」）⇒ 数据目录不可 exec 的限制根本不作用到它们。第⑳刀已把四件套全量迁入
        // jniLibs，故本刀抬到 36。
        //
        // ⚠️ 28 是**旧打包方式**（assets → files/termux-proot/ 可写目录再 exec）的前提，
        // 不是架构铁律。谁把四件套改回「释放到可写目录再 exec」的老路，29+ 确实过不去，
        // 必须重新评估此值 —— 别以为抬过一次就能永远抬着。
        //
        // ⚠️⚠️ oc 直启 opencode（ProcessBuilder(filesDir/oc/usr/bin/opencode)，不经 loader）
        // 的真机实测（第㉕刀，荣耀 PGT-AN10 / Android 16）：抬 36 后**首次启动**曾
        // 「error=13, Permission denied」⇒ 抱朴 serve 起不来；但杀进程重启 / App 重启后
        // **两次复验均成功**（/proc/<pid>/exe 实证数据目录二进制在跑、SSE 正常）。
        // ⇒ 「36 必被 W^X 拦」的预告在本机**未复现**，error=13 属偶发（疑安装后首启的
        // 厂商 freezer 瞬态，与「上次退出：厂商后台清理」同源）。单设备实证，别当普适
        // 结论：换机 / 换 ROM 必须重验；若真遇必拦，修法 = 给 opencode 也做「⑳刀式」
        // jniLibs 迁移或走 proot loader 加载（属 oc 业务代码，红线不碰）。
        targetSdk = 36
        // 最低安装门槛：安卓 16（API 36）。实测环境为荣耀 Magic 5 Pro
        // （PGT-AN10 / MagicOS 10.0.0.175 CHNC00E175R208P6 / Android 16）；
        // Android 15 及以下未适配未验证（README 有明确声明），直接拒绝安装。
        // ⚠️ 2026-10-07 更正：原注释写「MagicOS 11」，实测 build 号对不上——MagicOS 10
        //    才基于 Android 16（MagicOS 11 对应 Android 17），记录见 docs/acceptance/v1.1-2026-10-07.md。
        minSdk = 36
        // 683（2026-11-16）：由构建派生（提交数 × 1000 + 短号指纹，见文件「versionCode 派生」段）。
        // 旧口径是一个写死的常量（到 2.2.6 为止是 44）：任何两次构建在包里都是同一个号，
        // 「手机里装的是不是新包」只能靠 dumpsys 的时间戳反推（673 第⑫项）。
        // ⚠️ 别把这里改回数字：门禁会红（ReleaseSigningGateTest / LocalLifecycleOwnerGuardTest）。
        versionCode = zdVersionCode.get().toInt()
        // 2026-10-27：桌面名分版（用户：「debug 包叫开发版/预览版，正式版还是正式版，
        // 这样我能分清手机上装的是哪个版本」「预览版也有版本号那种」）。
        // 做法：manifest 的 android:label 用占位符 ${appLabel}——
        //   · 默认（release/正式版）→ 仍走 @string/app_name，中英各一份，不破坏本地化；
        //   · debug（开发版）→ 直接在桌面名里带版本号与短 sha，装两个包也能一眼分清。
        // 为什么不改 string 资源：资源不能插版本号；为什么不加 resValue：会与 main 的 app_name 撞名。
        manifestPlaceholders["appLabel"] = "证道"

        versionName = appVersionName
        // 构建指纹（2026-10-23 建，561 批 2026-11-09 改）：同一天多次构建 versionName 全同名，
        // 这一族字段用来分辨「手机里装的是哪一次构建」——只进 BuildConfig，不进日志/上报。
        //
        // 561 为什么改：原来 GIT_SHA = GITHUB_SHA?.take(8) ?: "local"——
        //   ① 本机构建永远写 local，关于页与核对包对不上号（用户 2026-11-09：
        //      「要核对手机里的 apk 和 github 上的代码」⇒ 号必须是真的）；
        //   ② 工作区脏（有未提交改动）时 SHA 仍指向已提交的号，但产物里含未提交改动
        //      ⇒ 「带编号」不等于「编号对应产物」，必须让 dirty 显形。
        // 现口径（zdBuildSha 的优先级，见文件「构建身份」段）：
        //   -Pzhengdao.gitSha=…（复现/负例用）＞ GITHUB_SHA（CI）＞ `git rev-parse HEAD`（本机）＞ local
        //   且 git 干净检查不过时给 GIT_SHA 追加 `-dirty` 后缀。
        // 落点：GIT_SHA/BUILD_TIME 走执行期求值，必须经文件尾 androidComponents.onVariants 的
        //   `variant.buildConfigFields`（Provider 重载在那边）——本仓开了 configuration-cache，
        //   DefaultConfig.buildConfigField(String) 是配置期定死，缓存复用会变「陈旧假号」。
        //   ABI 是常量，配置期定死没有陈旧问题，放这里。
        // 构建时刻（561）：ISO-8601 带时区偏移；ABI：与 ndk.abiFilters 单点同源（zdAbiFilters）。
        // 常量与注释统一挂到文件尾的 androidComponents.onVariants（561 段）——
        // DefaultConfig.buildConfigField 只收 String（配置期定死），执行期字段必须走 Variant API。
        buildConfigField("String", "ABI", "\"" + zdAbiFilters.joinToString("|") + "\"")

        ndk {
            // 只编真机 arm64 单架构（2026-10-06 用户定案，见设计文档 §4）：
            // 定位是手机 / 平板，不做 x86_64 模拟器支持。
            // 收益：① APK 体积少一份 libzstd-jni（约 690KB）；② 16KB 对齐只需验一套，不用 ×2；
            //      ③ 将来若引 Rust（cargo-ndk）只需交叉编译一个目标，工作量减半。
            // 注意：删的是 APK 的 x86_64 ABI，与 CI 构建机架构（ubuntu-latest）无关——
            //      .github/workflows/build.yml 里的 x86_64 指的是 qemu 交叉编译 rootfs 的 runner。
            // 561（2026-11-09）：清单从字面改成单点 zdAbiFilters——BuildConfig.ABI 与它共用，
            //      不然「关于页/核对包报的 ABI」与「实际打包的 ABI」是两处各写各的。
            abiFilters += zdAbiFilters
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    base {
        archivesName.set("zhengdao-$appVersionName")
    }

    // ── 许可证正文随 APK 分发（2026-10-11）──────────────────────────────────────────
    // 义务来源：Apache-2.0 §4(a)（要给接收者许可证副本）、GPL-3.0 §4、LGPL-3.0 §2（libtalloc 并入
    // GPL-3.0）、BSD-3-Clause（二进制分发须复现声明）。此前正文只在仓库里 ⇒ 只拿到 APK 的人取不到，
    // §4(a) 在分发物层面没落实（docs/ERRATA.md E-104）。
    // ⚠️ **git 里只存一份正文**：源 = 仓库根 `licenses/`（八份 .txt + README）与根 `LICENSE`
    //    （第一方代码声明，随包更名为 `LICENSE-zhengdao.txt`），构建期由
    //    `stageLicenseAssets` 原样复制进 assets。之所以复制而不各存一份，是为了让
    //    「licenses/README.md 记的 SHA256」永远等于「随包的那一份」——两份一旦漂移，
    //    README 的校验命令就成了一句空话。
    // 入口：设置页「关于」→「开源许可」页（OpenSourceLicensesActivity）。
    // ⚠️ 资源目录不在这里挂：AGP 9 明确不允许 sourceSets API 接收 Provider（`srcDir(Any)` 也已弃用），
    //    改用本文件末尾的 Variant API 装配（`androidComponents { onVariants { … } }`）——
    //    顺带由它带上「装配任务 → 资源合并」的任务依赖，不靠 preBuild 兜。

    // 显式覆盖 AGP 内建「debug」签名配置的 storeFile（见文件顶部 zdKeystorePath 的说明）。
    // ⚠️ 只覆盖 storeFile，不新建签名配置：debug / release / benchmark 三个变体本来就都指
    //    这一份（:82、:95），覆盖一处即三处同时生效。
    if (zdKeystorePath != null) {
        signingConfigs {
            getByName("debug") {
                storeFile = file(zdKeystorePath)
                System.getenv("ZHENGDAO_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }?.let { storePassword = it }
                System.getenv("ZHENGDAO_KEY_ALIAS")?.takeIf { it.isNotBlank() }?.let { keyAlias = it }
                System.getenv("ZHENGDAO_KEY_PASSWORD")?.takeIf { it.isNotBlank() }?.let { keyPassword = it }
            }
        }
    }

    buildTypes {
        // 2026-10-27：开发版桌面名带版本号（用户：「预览版也有版本号那种」）——
        // 桌面上直接显示 `证道·开发版 v2.2.1 (a1b2c3d4)`；正式版不受影响（走 @string/app_name）。
        // 561：短号不再各写一份（原来又是 GITHUB_SHA ?: local 的重复），统一走 zdBuildSha——
        //      关于页/核对包/桌面名四处同号；dirty 后缀也一起显形（本地改着代码构建是常态）。
        debug {
            manifestPlaceholders["appLabel"] =
                "证道·开发版 v$appVersionName (" + zdBuildSha.get() + ")"
            // 683：开发版 versionName 带构建身份 —— 2.2.6 → 2.2.6-debug+9501f76。
            // 正式版不带后缀（versionName 保持人工语义版本，对外仍是一个干净的三段号）；
            // 「换没换包」在正式版上由 versionCode 说话，在开发版上后缀＋号一起说话。
            versionNameSuffix = "-debug+" + zdSha7
        }
        release {
            optimization {
                enable = true
                // ⚠️ packageScope（跨包重命名收拢）已在 v1.0 移除：mikepenz 0.38.1（v1.1
                //    引入）的 AAR 内含自家 r8 重映射类（如 kotlin.sequences 扩展 kh1），
                //    packageScope 对 kotlin.** 的重命名会与它撞名——真机 release 启动即
                //    IllegalAccessError（debug 未混淆看不出）。保留普通 R8 优化与混淆。
            }
            // R8 字节码优化 + 资源收缩（用户第四批后追加）：显著减小体积与内存占用。
            // JNI / JS 桥的 keep 规则见 proguard-rules.pro。
            // 2026-10-12（§B 顺序 21 ③）：`isShrinkResources` 之前**没开**，资源侧
            //   一直只有代码侧在被 R8 缩；审计点出后补上（AGP 9.4 的 BuildType 上
            //   仍是这个属性名，已核对 gradle-api-9.4.0.jar 的 DSL 接口）。
            //   只影响未引用资源（模板色、旧 drawable），不动 JNI/JS 桥的 keep。
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 个人分发渠道：release 也用 debug 签名，保证产物可直接安装
            signingConfig = signingConfigs.getByName("debug")
        }
        // 供 :macrobenchmark 测量的变体：与 release 同配置（R8 + 资源收缩），只改三处 ——
        // ① 不可调试（Macrobenchmark 拒绝测 debuggable 构建）；
        // ② 同用 debug 签名：这样 install -r 能直接覆盖用户机上已有的包，**不丢 Debian 环境**；
        // ③ profileable：AGP **不会**自动注入（已核对合并清单确认），而 Macrobenchmark 的
        //    FrameTimingMetric 要靠 perfetto 采帧，release 类构建不声明它就会采不到帧数据。
        // 它不参与任何分发，只为产出"贴近 release 的可测体"。
        create("benchmark") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            isDebuggable = false
            isProfileable = true
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    // lint 检查：ExpiredTargetSdkVersion 是 Google Play 的上架要求（targetSdk≥33）。
    // 第㉕刀（2026-10-15）targetSdk 已抬到 36（依据 ERRATA E-134，见上面 targetSdk 处注释），
    // 该检查的触发条件（targetSdk<33）已不成立；且本项目走 GitHub Releases 直发、从不上 Play。
    // disable 项**保留不删**：谁把 targetSdk 调回 <33，它会立刻重新生效 —— 那正是想要的。
    testOptions {
        // EnvSelfHeal 等纯逻辑单测会触达 android.util.Log——未 mock 的调用返回默认值
        // （仅 unit test 生效；真机行为不变）
        unitTests.isReturnDefaultValues = true
    }

    lint {
        disable += "ExpiredTargetSdkVersion"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // 原生库落盘为真实文件：jniLibs 里的 proot 需要被复制+chmod+execve，
    // 原生库落盘为真实文件：jniLibs 里的 .so 需要被复制+chmod+execve（终端已搬出，保留通用行为）
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    // 第二百四十一批（终端解耦第二刀）：伪终端 JNI（src/main/cpp/）与 jniLibs 里的 proot
    // 四件套随终端代码搬进了 :terminal-core，NDK 版本锁定与 externalNativeBuild 也一起搬走
    // ——主 APP 现在不编任何 C 代码，只通过 :terminal-core 的 AAR 拿到那些 .so。
}

// ── Detekt（P1-3，2026-10-19；第二百六十六批 2026-10-28 上闸）─────────────────
// 只开 LongMethod / CyclomaticComplexMethod 两条。
//
// **2026-10-28 起进 CI 并上闸**：`detektReport`（出 html/xml）＋ `tools/check-detekt-budget.py`
//   （比 `config/detekt/issue-budget.json`，多了就红）在 `.github/workflows/ci.yml` 的 verify job
//   里跑，报告作 artifact。为什么用预算闸而不是 baseline 闸，见下面那段实测说明。
//   之前的状态是「有配置、有 baseline，但流水线里一次没跑」—— 用户 2026-10-28 点出来的
//   「静态分析处理好了吗」就是指这个：不跑的静态分析等于没有。
//
// 为什么走 CLI 而不是 Gradle 插件：Detekt 1.23.8 内置的 Kotlin 编译器不认 JDK 25
//（`JavaVersion.parse("25.0.3")` 直接抛），而本仓 Gradle daemon 钉的是 JDK 25。
// 插件任务与 daemon 同 JVM，绕不开；这里改用 `JavaExec` + Java 21 toolchain 起子进程，
// 既保留 Detekt 本体，也不影响主构建的 JDK 25。
//
// 首跑（2026-10-19）的 171 条违规曾写进 `config/detekt/baseline.xml` 冻结。
// **324（2026-10-31）账目修正**：baseline 文件与「指到它」的参数整条删除——那 171 条里
// 156 条早已因签名漂移失效，仍有 15 条被压在账外（12 条在 UI 冻结区），删掉才是如实记账；
// 判红由预算闸＋硬墙完成（见下），原文证据存 `证道设计报告/324-baseline原文存档-2026-10-31.xml`。
val detektCli = configurations.create("detektCli") {
    isCanBeConsumed = false
    isCanBeResolved = true
}

val detektLauncher = extensions.getByType<JavaToolchainService>().launcherFor {
    languageVersion.set(JavaLanguageVersion.of(21))
}

val detektCommonArgs = listOf(
    "--input", "src/main/java",
    "--config", rootProject.file("config/detekt/detekt.yml").absolutePath,
    "--jvm-target", "17",
)

/*
 * 352（2026-11-01）：**观察档**——把 detekt 的视野扩到 :policy 与 :core（主 lane 仍只扫 app）。
 *
 * 实测存量：policy 5 ＋ core 3 = 8 条（HarmonyMediator.observe 长方法＋复杂度、decay/decode、
 * PatienceProfile.decode；DocxTextExtractor.unescapeXml、KnowledgeBaseSummaries.kindOf/keywords）。
 * 预算 402 一个字不动（那是 354/359 的账）⇒ 不把这三处并进 detektCommonArgs（否则硬墙
 * 402 对 410 直接红），单开本任务：
 *   · 只扫 ../policy ＋ ../core（路径相对 app 模块目录；逗号分隔跨平台）；
 *   · report-only（isIgnoreExitValue = true）——「先看得见，不让 main 变红」；
 *   · 「只增即红」由 tools/check-detekt-modules-observe.py 把守（上限=352 实测读数）。
 * 时序（用户 2026-11-01 定）：359 清完这 8 条、复跑归 0 后，把 detektCommonArgs 的
 * --input 切到全模块（strict，同一棵树同一份输入只改松→紧一个开关），本任务退役。
 * CI 接线见 .github/workflows/ci.yml「detekt 观察档」步骤（前置 test -d 防呆 +
 * toolchain 零下载断言同样扫它的日志）。
 */
tasks.register<JavaExec>("detektModulesReport") {
    group = "verification"
    description = "Detekt 观察档（:policy/:core 视野，report-only；359 清债后切 strict 并退役）"
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    workingDir = projectDir
    args = listOf(
        "--input", "../policy/src/main/java,../core/src/main/java",
        "--config", rootProject.file("config/detekt/detekt.yml").absolutePath,
        "--jvm-target", "17",
        "--report", "html:build/reports/detekt/detekt-modules.html",
        "--report", "xml:build/reports/detekt/detekt-modules.xml",
    )
    // report-only：发现问题也不让构建红（观察档的本意）。
    isIgnoreExitValue = true
}

tasks.register<JavaExec>("detektReport") {
    group = "verification"
    description = "Detekt 报告（只跑 LongMethod / CyclomaticComplexMethod，report-only）"
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    workingDir = projectDir
    args = detektCommonArgs + listOf(
        "--report", "html:build/reports/detekt/detekt.html",
        "--report", "xml:build/reports/detekt/detekt.xml",
    )
    // report-only：发现问题也不让构建红。
    isIgnoreExitValue = true
}

/*
 * 276a D1（2026-10-29）：**硬墙**——与 detektReport 跑同一份分析，唯一差别是超上限就让构建红。
 *
 * 为什么单开一个任务：detektReport 是 report-only（`isIgnoreExitValue = true`），
 * 而「只降不升」若只靠 `tools/check-detekt-budget.py`，那脚本被跳过 / 从 CI 里被删掉就没有第二道闸。
 * 本任务把上限交给 **detekt 自己**（CLI `--max-issues`，官方 1.23.8 文档：
 * 「return exit code 0 only when found issues count does not exceed specified issues count」），
 * 超一条就非 0 退出 ⇒ 不依赖脚本。
 *
 * 上限值的唯一真源是 `config/detekt/detekt-wall.yml` 里那行 `# maxIssues: N`（人读＋本任务解析）；
 * `check-detekt-budget.py` 另有互锁校验它必须等于 `issue-budget.json` 的 total。
 * 557（2026-11-10）：硬墙只开 CyclomaticComplexMethod（detekt-wall.yml）——LongMethod 降为
 * 提示（报告档照测、预算闸只印 notice）；547 那种「59/60 行逼着并一行」不再发生。
 */
tasks.register<JavaExec>("detektWall") {
    group = "verification"
    description = "Detekt 硬墙（复杂度条数 > maxIssues 即失败；上限读 config/detekt/detekt-wall.yml）"
    classpath = detektCli
    mainClass.set("io.gitlab.arturbosch.detekt.cli.Main")
    javaLauncher.set(detektLauncher)
    workingDir = projectDir

    // 上限在**配置期**读：doFirst 里改 args 会破 configuration cache（实测报
    // "cannot serialize Gradle script object references"），那会把这道闸变成假红/假绿。
    val wallCfg = rootProject.file("config/detekt/detekt-wall.yml")
    val limit = Regex("(?m)^#\\s*maxIssues:\\s*(\\d+)\\s*$").find(wallCfg.readText(Charsets.UTF_8))
        ?.groupValues?.get(1)
        ?: throw GradleException(
            "config/detekt/detekt-wall.yml 里找不到 `# maxIssues: N` —— 硬墙没有上限就等于没有墙（276a D1）",
        )
    // 分析配置也必须用墙那份（只开复杂度）：拿报告档跑墙会把 LongMethod 条数算进复杂度上限。
    args = listOf(
        "--input", "src/main/java",
        "--config", wallCfg.absolutePath,
        "--jvm-target", "17",
        "--max-issues", limit,
        "--report", "xml:build/reports/detekt/detekt-wall.xml",
    )
    // 硬墙：超上限就让构建红（这一行就是「第二道闸」）。
    isIgnoreExitValue = false
}

/*
 * 第二百六十六批（2026-10-28）实测发现：**`config/detekt/baseline.xml` 已经失效**。
 *
 *   266 当时把带 baseline 文件参数的跑法与无参数跑法对比：仍报 330 条
 *  （LongMethod 148 / CyclomaticComplexMethod 182），而 baseline 里只有 171 条 ——
 *   说明大部分冻结条目**匹配不上了**。原因是 detekt 的 baseline ID 是
 *  「规则:文件名$完整签名」的**精确字符串**：2026-10-19 冻结之后，262 / 264
 *   等批改过大量函数签名（参数名、尾逗号、KDoc），ID 一变就不再匹配。
 *   换句话说：这份 baseline 从冻结那天起就没人跑过（旧注释里写着「CI 不接这一步」），
 *   所以「它已经对不上代码」这件事一直没被发现。
 *
 * ⇒ 266 处置：当时选择「不动 baseline.xml」（派工单 §3 负例 2 明令禁止「为了让 detekt
 *   通过去改 baseline」），改用仓库已有的「预算闸」模式（`tools/check-lint-budget.py`
 *   同款）：把当前读数的指纹存进 `config/detekt/issue-budget.json`，CI 跑 `detektReport`
 *   后由 `tools/check-detekt-budget.py` 比对 —— **多了就红，少了只提示**。
 *
 * ⇒ **324（2026-10-31）修正**：逐条比对证实 171 条里 156 条失效、**15 条仍活且被压着**
 *  （12 条在 UI 冻结区、3 条在引擎区）——旧账 334 漏了 15 条。本次把 baseline 文件与
 *   指到它的参数**整条删除**，用无参数的真读数重记两本账；`raised_reason` 写明
 *  「口径修正，非放宽」。只降不升从新数起算。
 *
 *   `detektBaselineUpdate` 任务一并删除：baseline 文件没了以后，这个任务一跑就会把
 *   当前全部违规重新冻成新 baseline（等于把账本撕了重写），留它就是留后门。
 *   门禁 `tools/check-detekt-no-baseline.py` 盯着 build 脚本与 config：字面量再现即红。
 */

dependencies {
    // 第二百四十批（终端解耦第一刀）：共享件模块。方向单向 —— :app → :core。
    implementation(project(":core"))
    // 第二百九十三批（宰相抽模块）：宰相的白名单匣。方向单向 —— :app → :policy → :core。
    // :policy 只装判据与 208 的行词汇（含 LedgerPort 接口）；调度、读账、写账留在本模块。
    implementation(project(":policy"))
    // 第二百四十一批（终端解耦第二刀）：终端内核模块（PTY/rootfs/proot/会话/体检依赖类）。
    // 方向单向 —— :app → :terminal-core → :core；终端页/设置页仍在 :app，只是改成向下依赖。
    // Rust 核（Ed25519 清单校验 / dirSize / 解压验签）与终端无关，单独成模块：
    implementation(project(":native-core"))
    // 单测也要直接引用 :core 的类（internal 之外的公开面），显式声明不依赖"恰好能看见"。
    testImplementation(project(":core"))
    // 第二百九十三批：宰相搬进 :policy 后，扫它源码的门禁与调它的用例都在本模块单测里，
    // 同一口径显式声明。
    testImplementation(project(":policy"))
    // Detekt CLI（P1-3）：只在 detektReport / detektBaselineUpdate 两个任务里用，不进 APK。
    add("detektCli", libs.detekt.cli)
    // HTTP：OkHttp（zstd-jni 随终端搬走后已删，2026-10-27；commons-compress 第二百六十六批删）
    implementation(libs.okhttp)
    // 第二百六十六批（2026-10-28）：commons-lang3 已删。它的历史身份是「为了修
    // CVE-2025-48924（GHSA-j288-q9x7-2f5v）把 commons-compress 传递进来的 3.14.0 抬到 3.18.0」
    // —— commons-compress 本身在源码里零引用、先一步删掉之后，lang3 就没有引入方了。
    // 多源回退逻辑测试：本地环回假服务器，真实走 OkHttp 栈（零外网依赖）
    testImplementation(libs.mockwebserver)

    // 第二百六十六批（2026-10-28）：tukaani:xz 已删（源码零引用；它原本是 commons-compress 的
    // XZ 后端，用于释放 .pkg.tar.xz，那条流水线已随终端搬去 zhengdao-term）。

    // 第四百二十二批 · 旧版 Excel（.xls / BIFF）只读转换：F9 物流系统的导出只肯出 .xls，
    // 抱朴的表格通道只认 xlsx / csv / tsv ⇒ 扫到 .xls 先转成 UTF-8 CSV 再走既有 CSV 通道。
    //
    // 换库（252 的 jxl → 422 的 POI）：jxl 是随包依赖里唯一的 **LGPL-2.1**（弱传染，随附正文 +
    // 源码可得性是硬义务），POI 是 **Apache-2.0**。功能面一个字不改 —— 判据是「同一夹具换前换后
    // 逐格一致」，取证见 `422-JXL换POI-交付`（两份真表的 CSV 换前/换后 SHA-256 逐字节相同）。
    //
    // ⚠️ **只 HSSF，不引 poi-ooxml / xmlbeans**：.xlsx 走自研 `LogisticsXlsx`，那条路一行不碰；
    //    引了 ooxml 等于为一条不走的分支拖进 10MB+ 的 XML 栈（xmlbeans + poi-ooxml-full）。
    // ⚠️ **排除 log4j-core**：POI 的 POM 只声明 `log4j-api`（5.5.1 实测，`mvn dependency:tree` 口径
    //    见交付报告 §1），core 不是它的传递依赖；这里仍然写死一条 exclude —— 理由是「防以后」：
    //    log4j 1.x 已 EOL 且带 CVE-2019-17571/CVE-2021-4104，2.x 的 core 又有 JNDI 那一串历史，
    //    一个只用来记日志的库没有任何理由跟着进 APK。exclude 是零成本，所以留着。
    implementation(libs.poi) {
        exclude(group = "org.apache.logging.log4j", module = "log4j-core")
    }

    // 2026-11-28 · 安全修复（OSV GHSA-qv9r-c865-cp47 / CVE-2026-49844）：POI 5.5.1 的 POM
    // 传进来的 log4j-api 是 2.24.3，落在受影响区间 [2.13.1, 2.25.5)；官方修复版 2.25.5。
    // 这里只把**传递进来的 api** 显式钉到已修版本 —— 「不引 log4j-core」的结论不变（上面 exclude 照旧）。
    implementation(libs.log4j.api)

    implementation(libs.androidx.navigation.compose)
    // 746 折叠感知：FoldingFeature → FoldState 映射（唯一依赖 androidx.window 的文件）。
    implementation(libs.androidx.window)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    // 第一百六十七批 定时任务 v1：主调度用 WorkManager（系统 JobScheduler 后端，非精确兜底、跨重启由系统恢复）。
    // 精确闹钟不在这里——那是平台 API（AlarmManager），有 SCHEDULE_EXACT_ALARM 才走，不额外引库。
    // 依据 docs/抱朴-现行架构-2026-10-24.md §「现成方案优先」：定时任务 = WorkManager＋按需精确闹钟，不常驻。
    implementation(libs.androidx.work.runtime)
    // P4-7（issue #17）：LocalLifecycleOwner 官方迁移载体（见 libs.versions.toml 注释）
    implementation(libs.androidx.lifecycle.runtime.compose)

    // ⚠️ 仅 benchmark 变体（绝不进 release）：Macrobenchmark 在每轮之间要广播
    //    DROP_SHADER_CACHE 清掉 GPU shader 缓存，否则第一轮之后的启动数据会被缓存"美化"，
    //    测出来的是缓存热启动而不是冷启动。该广播的接收器来自本库，缺了它 Macrobenchmark
    //    会直接抛 IllegalStateException 拒绝开测（真机已复现）。
    //    只在 benchmark 变体引入 —— release 不背这个依赖，产物零变化。
    // 用 add("<name>") 而非 Kotlin DSL 访问器：AGP 9 不为脚本里 create() 出来的 buildType
    // 生成 benchmarkImplementation 访问器（已实测报 Unresolved reference）。
    add("benchmarkImplementation", "androidx.profileinstaller:profileinstaller:1.4.1")

    // Markdown 渲染（v1.1 第四阶段）：纯 Compose 实现，覆盖最终回答的 Markdown 排版 +
    // 代码块独立背景/等宽/横向滚动/复制按钮/语法高亮。锁 0.38.1（Kotlin 同线，见 libs.versions.toml）。
    // 仅用于渲染层（BaopuMessageList.FinalAnswerText），不触碰会话/网络层（架构冻结红线）。
    implementation(libs.mikepenz.markdown)
    implementation(libs.mikepenz.markdown.m3)
    implementation(libs.mikepenz.markdown.code)
    // 第六百九十三批 · 内置离线 ASR 引擎：sherpa-onnx 2.0.4（Apache-2.0，官方 Android AAR）。
    // 本地 AAR 走 files(...)（许可政策门禁按「模块内依赖」处理，第三方义务仍逐条登记在
    // THIRD-PARTY-LICENSES.md / licenses/ASSETS.md 与 App 开源许可页）。abiFilters 只留 arm64-v8a，
    // 包内 4 个 .so 的 PT_LOAD p_align 全为 0x4000（16KB 页对齐，过 check-native-so.py --artifact）。
    implementation(files("libs/sherpa-onnx-2.0.4.aar"))
    testImplementation(libs.junit)
    // 单元测试里的 org.json 真实实现（PluginManager 读写 opencode.json 用的就是它）：
    // Android 的 android.jar 只是 mockable stub，方法调用一律抛 "not mocked"，
    // 只有补上真实实现，配置读写的单测才有意义。仅作用于 test classpath，不进 APK。
    testImplementation(libs.json)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// ─────────────────────────────────────────────────────────────────────────────
// 构建期公钥断言（M3 红线，2026-10-07 落地）
//
// `AgentManifest.PUBLIC_KEY_B64` 是 Agent 清单（manifest）Ed25519 验签的**信任根**：
// 它固化在 APK 里，验签不过 = 整份清单被拒。原先只有运行时兜底断言（长度 / 非占位符），
// 而那发生在用户设备上——改错了照样出包，装上去才炸。这里把它挪到构建期钉死。
//
// 断言四件事（任一不满足 → 构建立即失败）：
//   ① 源码里确实存在 PUBLIC_KEY_B64 赋值（防被误删 / 改名）；
//   ② 值非空、非占位符（xxx / TODO / placeholder / replace…）；
//   ③ base64 解码后恰好 32 字节（Ed25519 raw 公钥长度）；
//   ④ 与下面 expectedAgentPubKeyB64 逐字相同（防有人悄悄换钥匙）。
//
// ④ 才是核心：只校验格式的话，换一把攻击者可控的公钥照样能通过。
// 若确为有意轮换公钥：先改本文件的 expectedAgentPubKeyB64，再改 AgentManifest.kt 的值，
// 并同步 tools/sign-agents-manifest.py 配套的私钥（私钥在仓库外 ~/.zhengdao-keys/）。
// ─────────────────────────────────────────────────────────────────────────────
val expectedAgentPubKeyB64 = "LW7JtVXGiZGrFBFl8x1wlyPBtBez7tNNWzz4AhSI54Q="

// 第二百四十八批（第四刀）：`assertAgentPublicKey` 随 AgentManifest 一起搬到 zhengdao-term。
// 它校验的是「Agent 清单验签公钥」，属于终端侧（agent 装在终端的 rootfs 里）；
// 主仓不再有清单、也就没有这条信任根要固化。新仓若要恢复，把这 40 行连同 expectedAgentPubKeyB64 搬过去。

// ─────────────────────────────────────────────────────────────────────────────
// 许可证正文装配（2026-10-11；同日随「第一方代码换许可」调整）：仓库根 licenses/*.txt + 根 LICENSE → assets/licenses/
//   · licenses/ 里每份 .txt（Apache-2.0 / BSD-2-Clause / BSD-3-Clause / BSD-3-Clause-zstd /
//     GPL-2.0 / GPL-3.0 / LGPL-3.0 / NOTICES）与 README.md 内容一字不改，换行归一成 LF
//   · 根 LICENSE 更名为 LICENSE-zhengdao.txt（**第一方代码声明**；GPL-3.0 正文自本版起在 licenses/GPL-3.0.txt）
// 末尾断言九份 .txt 必须落到实处：漏一份就等于 APK 里缺一份正文，
// 而这正是 E-104 记的「台账写了、文件里没有」的同款错误 —— 宁可构建失败。
// 校验随包结果（不必装包）：
//   .\gradlew.bat :app:assembleDebug
//   powershell -c "Add-Type -A System.IO.Compression.FileSystem; $z=[IO.Compression.ZipFile]::OpenRead('<apk>'); $z.Entries | ? FullName -like 'assets/licenses/*' | %% { \"{0}  {1}\" -f $_.Length, $_.FullName }; $z.Dispose()"
// ─────────────────────────────────────────────────────────────────────────────
/**
 * 许可证正文装配：把仓库根 `licenses/`（八份 .txt 正文 + NOTICE 汇总 + README）与根 `LICENSE`
 * （第一方代码声明，更名 LICENSE-zhengdao.txt）原样复制进一个受 AGP 管辖的「生成资源目录」，
 * 由变体资源合并随 APK 打包。
 *
 * 为什么不直接 `sourceSets.assets.srcDir(<仓库根 licenses>)`：
 *   · 根 `LICENSE` 在仓库根目录下，没法只挑一个文件加进 assets 源集（挂目录会把整个仓库根带进去）；
 *   · AGP 9 明确禁止 sourceSets API 接收 Provider，并要求改用 Variant API。
 * 复制而不是在 assets 里再存一份：见 `android {}` 里的说明（免两份漂移）。
 */
abstract class StageLicenseAssetsTask : DefaultTask() {

    @get:InputDirectory
    abstract val licensesDir: DirectoryProperty

    @get:InputFile
    abstract val rootLicense: RegularFileProperty

    /** 由 `addGeneratedSourceDirectory` 指定（build/generated/…/assets/licenses），不手工设置。 */
    @get:OutputDirectory
    abstract val outDir: DirectoryProperty

    /**
     * CRLF（以及裸 CR）→ LF。许可证正文的权威形态是 LF（`licenses/README.md` 记的字节数与 SHA256 都是它），
     * 构建期统一，免得随包正文的哈希随本机检出状态（`core.autocrlf`）漂移。
     *
     * ⚠️ 必须写成**类内**方法：脚本（`.kts`）里声明的顶层函数是**脚本类的成员**，
     * 任务类一旦调用它，Kotlin 就会把这个类编成「非静态内部类」，Gradle 建任务时直接报
     * `Class Build_gradle.StageLicenseAssetsTask is a non-static inner class.`（本次实测踩到）。
     */
    private fun normalizeToLf(bytes: ByteArray): ByteArray =
        String(bytes, Charsets.UTF_8).replace("\r\n", "\n").replace('\r', '\n').toByteArray(Charsets.UTF_8)

    companion object {
        /**
         * **随包**的许可证正文（唯一真源，2026-10-28 第二百六十六批重定）。
         *
         * 判据只有一条：**当前 APK 里有这个组件吗**？有 ⇒ 必须随包；没有 ⇒ 不随包但留档。
         *   · Apache-2.0 —— Compose / OkHttp / AndroidX / kotlinx / **POI** 等一大片；
         *   · MIT —— `libzhengdao_core.so` 里静态链接的 31 个 Rust crate（33 条里除 zstd-safe /
         *     zstd-sys 之外的全部；含 `MIT OR Apache-2.0` 双许可取 MIT 分支的那批）。
         *     2026-11-04 第四百二十一批补：此前只登记了 zstd 本体（C），其余 32 条一字未提；
         *   · BSD-3-Clause-generic —— 同一 `.so` 里的两个 zstd 包装层 `zstd-safe` v7.3.0、
         *     `zstd-sys` v2.1.0+zstd.1.5.7（两个包的 `LICENSE` 原文里写的都是「Copyright (c) 2026,
         *     Alexandre Bury」，zstd-sys 另带一行 Meta Platforms 的 C 本体声明 ⇒ 署名见 NOTICES）。
         *     ⚠️ 不能用下面 `ARCHIVED` 里
         *     那份 `BSD-3-Clause.txt`（libandroid-shmem 上游原文，版权人不同），也不能用
         *     `BSD-3-Clause-zstd.txt`（zstd C 本体原文，版权人是 Meta Platforms）；
         *   · BSD-3-Clause-zstd —— `libzhengdao_core.so` 里**静态编进了 zstd 本体**
         *     （实测 .so 内含 `zstd-safe-7.3.0/src/lib.rs` 路径串、`ZSTD_trace_decompress_*` 符号、
         *     "bad error message from zstd" 错误串 ⇒ 不是"可能"，是真的在里面）；
                 *   · NOTICES —— Apache-2.0 §4(d) 的归属声明（okhttp 内置 Public Suffix List 的 MPL-2.0 数据）
         *     ＋ 上面 Rust crate 的版权行（MIT / BSD-3 正文里的 `<year> <owner>` 是占位符，
         *     真正的署名靠这份清单复现）；
         *   · README.md —— 上列每一份的来源 URL / 字节数 / SHA256 记录（用户自己可核）；
         *   · LICENSE-zhengdao.txt（来自仓库根 LICENSE）—— 第一方声明，见下方 `need`。
         *
         * ⚠️ 第四百二十二批：`LGPL-2.1.txt` 从这份清单**移到 ARCHIVED** —— 它唯一的对象是 jxl，
         * 而 jxl 已换成 Apache-2.0 的 POI（422 批）。当前包内已无任何 LGPL 组件。
         */
        val PACKAGED = listOf(
            "Apache-2.0.txt",
            "BSD-3-Clause-generic.txt",
            "BSD-3-Clause-zstd.txt",
            "MIT.txt",
            "NOTICES.txt",
            "README.md",
        )

        /**
         * **仅历史留档**、**不再随包**的正文。
         *
         * 这几份服务的组件都已经不在当前 APK 里：
         *   · GPL-2.0 —— proot（Termux fork）：proot 与整个终端已搬去 `zhengdao-term`，
         *     `app/src/main/assets/` 现在只有 `baopu/`，没有任何 proot 二进制；
         *   · LGPL-3.0 —— libtalloc：同上，在 proot 进程内动态加载，proot 走了它也就走了；
         *   · BSD-3-Clause —— libandroid-shmem：同上；
         *   · BSD-2-Clause —— zstd-jni（Java 包装）：2026-10-27 随终端搬走时删掉了依赖，
         *     剩下的 zstd 本体（C）走 BSD-3-Clause-zstd.txt 那一份；
         *   · GPL-3.0 —— ① 第一方历史版本（≤ v2.0.15）自身的许可声明；② 曾是满足 libtalloc 的
         *     LGPL-3.0 第 2 条「并入 GPL-3.0」所需。两件都已是历史：当前包内**没有任何 GPL 组件**，
         *     而拿到旧版本的人已从**那个版本的包**里得到正文（GPL 授权不可撤回，但也不是
         *     "每个新包都得再带一遍"）。
         *   · **LGPL-2.1（422 批移入）** —— jxl（JExcelApi 2.6.12）：2026-11-03 换成 Apache-2.0 的
         *     POI，当前包内已无 LGPL 组件。但 ≤ v2.2.2 的包**确实带着 jxl**，那些版本的 LGPL 义务
         *     不因为新版本换库而消失 ⇒ 正文留档、不随新包（`tools/check-licenses.py` 会断言包里没有它）。
         *
         * ⚠️ **正文文件必须留在仓库里**：旧版本还在 GitHub Releases 可下载（≤ v2.2.1 的包内
         * 带着 proot/talloc/shmem，≤ v2.2.2 带着 jxl），合规义务不因为"新版本不再分发"而消失。
         * 它们只是**不随新包**（`tools/check-licenses.py` 会断言包里没有它们，多一份都红）。
         *
         * ⚠️⚠️ **2026-11-03 用户裁定（422 批，原文）**：「不许为了『看起来干净』删掉仍在履行的
         * 义务文件」。当时的问题是「`LGPL-2.1.txt` 换库后还用不用得着」，裁定三条：
         *   ① 留档、不随包（≤ v2.2.2 的包仍带 jxl 且仍可下载，义务不撤）；
         *   ② 本清单里那一项**保留**（它记的是"曾随包、现已不随包"这段事实）；
         *   ③ **留档份数不减**。
         * ⇒ 于是 `licenses/` 下**仍是 9 份 `.txt`**（随包 3 ＋ 留档 6），总数没有因为换库而变。
         * 谁要是看到"包里只有 3 份"就想把仓库也删到 3 份，先读这段：**这两件事不是一回事**。
         * `check-licenses.py` 验的是「APK `assets/licenses/` ↔ 本清单的 PACKAGED」，
         * 留档多出来的那几份**不算不一致**——它的作用是让旧版本的接收者还能拿到正文。
         */
        val ARCHIVED = listOf(
            "BSD-2-Clause.txt",
            "BSD-3-Clause.txt",
            "GPL-2.0.txt",
            "GPL-3.0.txt",
            "LGPL-2.1.txt",
            "LGPL-3.0.txt",
        )
    }

    @TaskAction
    fun stage() {
        val outRoot = outDir.get().asFile
        if (outRoot.exists() && !outRoot.deleteRecursively()) {
            error("[stageLicenseAssets] 清不掉旧输出目录：$outRoot")
        }
        // ⚠️ AGP 把这个目录当作 assets 的**根**：正文必须落在它以下的 licenses/ 子目录里，
        //    包内路径才会是 assets/licenses/<正文>（否则会摊平到 assets/<正文>）。
        val out = File(outRoot, "licenses")
        check(out.mkdirs() || out.isDirectory) { "[stageLicenseAssets] 建不出输出目录：$out" }

        // ── 分类账必须平（2026-10-28）──────────────────────────────────────────
        // 仓库里每份 .txt 要么随包、要么明确登记为"仅历史留档"。两边都不在 ⇒ 有人加了正文
        // 却忘了分类 ⇒ 当场红（这正是 E-104 那种"文档说有、包里没有"的缺口源头）。
        // 两份清单不许重叠 —— 同一份既随包又"不随包"是自相矛盾的账。
        check(PACKAGED.intersect(ARCHIVED.toSet()).isEmpty()) {
            "[stageLicenseAssets] 分类账冲突，同时出现在随包与留档两份清单里：" +
                PACKAGED.intersect(ARCHIVED.toSet())
        }
        val onDisk = licensesDir.get().asFile.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()
        val unclassified = onDisk - (PACKAGED + ARCHIVED).toSet()
        check(unclassified.isEmpty()) {
            "[stageLicenseAssets] licenses/ 下这些正文没有分类（既不在 PACKAGED 也不在 ARCHIVED）：" +
                "$unclassified —— 先判「当前 APK 里有没有这个组件」，再登记进对应清单" +
                "（licenses/README.md 两张表要同步）"
        }
        val missingFromDisk = (PACKAGED + ARCHIVED).filter { it.endsWith(".txt") && it !in onDisk }
        check(missingFromDisk.isEmpty()) {
            "[stageLicenseAssets] 清单里登记了但仓库里没有这些正文：$missingFromDisk"
        }

        // ⚠️ 一律归一成 LF 再落盘。仓库形态（git blob）本就是 LF，但 `core.autocrlf=true` 的**老检出**
        //    工作区里可能是 CRLF（本机主工作树就是），直接 copy 会把 CRLF 版本装进 APK ⇒
        //    随包正文的哈希随「在哪台机器上构建」变，`licenses/README.md` 记的 SHA256 就不再是
        //    「随包那一份」的摘要。归一之后：随包正文恒等于官方原文（LF）、与上表逐字节一致。
        //
        //    ⚠️ 2026-10-28 起**按 PACKAGED 白名单装配**（原来是把 licenses/ 整个目录拷进去）：
        //    历史留档那几份必须留在仓库、但**不许进包**，靠"整目录拷贝 + 事后删除"太脆。
        val copies: List<Pair<File, String>> =
            PACKAGED.map { name -> File(licensesDir.get().asFile, name) to name } +
                (rootLicense.get().asFile to "LICENSE-zhengdao.txt")
        copies.forEach { (src, name) ->
            check(src.isFile) { "[stageLicenseAssets] 找不到正文：$src" }
            val canonical = normalizeToLf(src.readBytes())
            File(out, name).writeBytes(canonical)
            if (canonical.size.toLong() != src.length()) {
                logger.lifecycle(
                    "[stageLicenseAssets] $name：CRLF → LF 归一（${src.length()} → ${canonical.size} B）",
                )
            }
        }

        // 兜底：装配结果里不许再留 CR —— 留着就说明归一没生效，随包哈希会与 README 对不上。
        val withCr = out.listFiles().orEmpty()
            .filter { it.isFile && it.readBytes().any { b -> b == 0x0D.toByte() } }
            .map { it.name }
        check(withCr.isEmpty()) { "[stageLicenseAssets] 正文里仍有 CR（未归一成 LF）：$withCr" }

        // 反向断言：历史留档一份都不许被装配进去（"多带一份"也从这里开始红）。
        val leaked = out.listFiles().orEmpty().map { it.name }.filter { it in ARCHIVED }
        check(leaked.isEmpty()) {
            "[stageLicenseAssets] 历史留档的正文进了随包目录（$leaked）—— 当前 APK 已不含 proot/talloc/shmem，" +
                "带进包等于给自己挂一份没对象的义务"
        }

        val txts = out.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()
        // 缺一份就红（原有口径）。多一份由上面的 leaked 断言与本任务的白名单双重看住。
        val need = PACKAGED.filter { it.endsWith(".txt") } + "LICENSE-zhengdao.txt"
        check(txts == need.sorted()) {
            "[stageLicenseAssets] 随包正文与清单不一致：应有 ${need.sorted()}，实际 $txts ——" +
                "APK 将不带正文或带多了（见 docs/ERRATA.md E-104 与 licenses/README.md）"
        }
        logger.lifecycle("[stageLicenseAssets] OK：已装配 ${txts.size} 份许可证正文 → ${out.absolutePath}")
    }
}

val stageLicenseAssets = tasks.register<StageLicenseAssetsTask>("stageLicenseAssets") {
    description = "把仓库根 licenses/ 与 LICENSE 复制进 assets/licenses/（随 APK 分发的许可证正文）"
    group = "build"
    licensesDir.set(rootProject.layout.projectDirectory.dir("licenses"))
    rootLicense.set(rootProject.layout.projectDirectory.file("LICENSE"))
    // 复制 + 列目录 + 比文件名极廉价，不做增量跳过 —— 免得「跳过」看起来像「通过」。
    outputs.upToDateWhen { false }
}

// ── 951（2026-11-28）红骨架落位 R3：独立源集不得混进 testDebugUnitTest ─────────────
// 规范：docs/红骨架落位.md。默认落位①（@Ignore）用不着独立源集；谁按②上 src/testRed/ 时
// 只许独立 task 跑，不许用 srcDir 把它接进 test 源集——那等于混进全量，铁律「全量必须绿」
// 的口径从此不清。静态腿在 RedSkeletonPlacementGateTest（随全量单测跑），这里是语义腿。
// 口径注记：configuration cache 不许任务动作引用脚本对象，故目录读放在 afterEvaluate
// （配置期收口，能看到本脚本里所有 android{} 块，含文件尾追加的），把普通 List 捕获进动作。
val redSkeletonSourceSetGuard = tasks.register("redSkeletonSourceSetGuard") {
    group = "verification"
    description = "951-R3：test 源集 srcDirs 只许标准目录（src/test/java|kotlin），多接的独立源集视为混入全量，红"
}

afterEvaluate {
    // AGP 9 起 AndroidSourceDirectorySet 读端是 directories: Set<String>（相对路径）
    val dirs = android.sourceSets.getByName("test").java.directories
        .map { d -> d.replace('\\', '/') }
        .toList()
    redSkeletonSourceSetGuard.configure {
        doLast {
            val canon = listOf("src/test/java", "src/test/kotlin")
            val bad = dirs.filter { d -> d !in canon && canon.none { c -> d.endsWith("/" + c) } }
            if (bad.isNotEmpty()) {
                throw GradleException(
                    "[951-R3] test 源集混入非标准目录：$bad ——独立源集必须独立 task 跑，" +
                        "不许并入 testDebugUnitTest（见 docs/红骨架落位.md）",
                )
            }
            println("[951-R3] test 源集 srcDirs 干净：${dirs.joinToString()}")
        }
    }
}

// 全量单测带上这面闸：谁把 testRed 之类接进 test 源集，跑 testDebugUnitTest 当场红。
tasks.matching { it.name == "testDebugUnitTest" }.configureEach {
    dependsOn(redSkeletonSourceSetGuard)
}

// 每个变体（debug / release / benchmark）的 assets 里都生成一份，任务依赖由 AGP 负责携带。
androidComponents {
    onVariants { variant ->
        // ── 构建身份字段（561，2026-11-09）────────────────────────────────────
        // GIT_SHA：ValueSource 的值在这里 .get()——配置期取值＋注册缓存漂移追踪：
        //   提交/脏区变化 ⇒ 值变 ⇒ 缓存失效重算 ⇒ 字段永远对得上当前工作区（见文件头 561 段）。
        // BUILD_TIME：配置期时刻（缓存复用期间不变——同一条目的产物本就是同一份内容；
        //   CI 全新配置必然新鲜）。核对以 GIT_SHA 为准，这一行只是"哪一刻构建的"的参照。
        // ABI 是常量，已在 defaultConfig 用 String 落。
        // AGP 9.4 形状：buildConfigFields 是 MapProperty<String, BuildConfigField<out Serializable>>?，
        // BuildConfigField.value 只收 Serializable 本体（Provider 重载已删）⇒ 配置期 String。
        variant.buildConfigFields?.put(
            "GIT_SHA",
            com.android.build.api.variant.BuildConfigField(
                "String",
                "\"" + zdBuildSha.get() + "\"",
                "commit 短号；-dirty=工作区有未提交改动（561）",
            ),
        )
        variant.buildConfigFields?.put(
            "BUILD_TIME",
            com.android.build.api.variant.BuildConfigField(
                "String",
                "\"" + OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME) + "\"",
                "构建时刻（配置期；同缓存条目复用期间不变）",
            ),
        )
        // assets 源集在 AGP 里声明为可空 → 用安全调用。真漏挂的兜底不是这里的编译期，
        // 而是「解包 APK 逐份核 SHA256」那一步（装配目录照样生成，但不进包会被当场看见）。
        variant.sources.assets?.addGeneratedSourceDirectory(
            stageLicenseAssets,
            StageLicenseAssetsTask::outDir,
        )
        // 第五十批：评测集与基线随 APK 分发（`eval/` 是唯一真源，仓库里不再有第二份）
        variant.sources.assets?.addGeneratedSourceDirectory(
            stageEvalAssets,
            StageEvalAssetsTask::outDir,
        )
    }
}

// 执行期发版闸（561，2026-11-09）：每次 release 构建**真跑**的一道闸——
// 配置缓存复用时脚本顶层的配置期断言（文件头「构建身份」段）不会重新执行，
// 这道闸挂进 assembleRelease/bundleRelease 的依赖图，逃不掉。GIT_SHA=local ⇒ 红。
// ⚠️ 必须是独立任务类＋Property 注入：doLast 闭包里直接引用脚本对象（zdBuildSha/logger）
//    会被 configuration-cache 拒收（"cannot serialize Gradle script object references"，
//    2026-11-10 负例测试实测红过一次）——抽象类由 Gradle 自己序列化，Property.set(Provider)
//    把 ValueSource 的求值推迟到执行期。
abstract class ZdReleaseIdentityGateTask : DefaultTask() {
    /** GIT_SHA（ValueSource provider 注入，执行期求值）。 */
    @get:org.gradle.api.tasks.Input
    abstract val gitSha: org.gradle.api.provider.Property<String>

    @org.gradle.api.tasks.TaskAction
    fun check() {
        val sha = gitSha.get()
        check(sha != "local") {
            "正式包 GIT_SHA=local：对不上仓库里的任何提交，不允许发版（561 追加判据①）。" +
                "请从 git 检出构建，或 -Pzhengdao.gitSha=<8位短号> 显式报名号。"
        }
        logger.lifecycle("[zdReleaseIdentityGate] GIT_SHA=$sha")
    }
}

val zdReleaseIdentityGate = tasks.register<ZdReleaseIdentityGateTask>("zdReleaseIdentityGate") {
    group = "verification"
    description = "561：正式包必须带真 commit 短号（GIT_SHA=local ⇒ 失败）"
    gitSha.set(zdBuildSha)
}

// ── 683：把构建身份打出来（不编译、不回读产物，配置完就能跑）─────────────────────
// 用途：① 人工核对「这个 commit 的号是多少」；② 判据①/②的取证
//   （换两个 commit 各跑一次 ⇒ 号必不同；同一 commit 跑两次 ⇒ 号必相同）。
//   ./gradlew :app:zdPrintVersionIdentity
// ⚠️ 值一律走 Property 注入，不在 doLast 里引用脚本对象（configuration-cache 会拒收脚本引用，
//    561 那次负例测试实测红过一次，见上面 ZdReleaseIdentityGateTask 的注释）。
abstract class ZdPrintVersionIdentityTask : DefaultTask() {
    @get:org.gradle.api.tasks.Input
    abstract val versionCode: org.gradle.api.provider.Property<String>

    @get:org.gradle.api.tasks.Input
    abstract val versionName: org.gradle.api.provider.Property<String>

    @get:org.gradle.api.tasks.Input
    abstract val gitSha: org.gradle.api.provider.Property<String>

    @org.gradle.api.tasks.TaskAction
    fun print() {
        val sha = gitSha.get()
        logger.lifecycle(
            "[zdVersionIdentity] versionCode=${versionCode.get()} versionName=${versionName.get()} " +
                "gitSha=$sha sha7=${sha.take(7)}"
        )
    }
}

val zdPrintVersionIdentity = tasks.register<ZdPrintVersionIdentityTask>("zdPrintVersionIdentity") {
    group = "verification"
    description = "683：打印派生的 versionCode / versionName / 短号（判据取证用）"
    versionCode.set(zdVersionCode)
    versionName.set(appVersionName)
    gitSha.set(zdBuildSha)
}
listOf("assembleRelease", "bundleRelease").forEach { name ->
    tasks.matching { it.name == name }.configureEach { dependsOn(zdReleaseIdentityGate) }
}

// ─────────────────────────────────────────────────────────────────────────────
// 评测集/基线进包（2026-10-19 第五十批）：仓库根 `eval/cases.json` ＋ `eval/baseline.json`
//   → `assets/eval/`。App 运行时读不到仓库里的文件，要自检就得把用例带进包。
//   第三百零四批追加 `eval/evolution/{cases,fake-policy}.json`（事件触发的离线机械评测随包）。
//
// 为什么必须构建期复制、而不是在 `app/src/main/assets/` 里再存一份：
//   两份东西放在两个地方，早晚会漂移——那时随包那份就成了假真源。复制 + 逐字节回读断言
//   保证「包里的那份就是 eval/ 的那份」，仓库 `eval/` 保持唯一真源。
//
// 校验随包结果：
//   .\gradlew.bat :app:assembleDebug
//   powershell -c "Add-Type -A System.IO.Compression.FileSystem; $z=[IO.Compression.ZipFile]::OpenRead('<apk>'); $z.Entries | ? FullName -like 'assets/eval/*' | %% { \"{0}  {1}\" -f $_.Length, $_.FullName }; $z.Dispose()"
// ─────────────────────────────────────────────────────────────────────────────
abstract class StageEvalAssetsTask : DefaultTask() {

    @get:InputDirectory
    abstract val evalDir: DirectoryProperty

    /** 由 `addGeneratedSourceDirectory` 指定（build/generated/…/assets/eval），不手工设置。 */
    @get:OutputDirectory
    abstract val outDir: DirectoryProperty

    companion object {
        /** 第九十九批：最近一次发版 eval 结果文件进包后的固定名（运行时 `EvalResultFile` 只认它）。 */
        const val EVAL_RESULT_NAME = "eval-result.json"
    }

    @TaskAction
    fun stage() {
        val outRoot = outDir.get().asFile
        if (outRoot.exists() && !outRoot.deleteRecursively()) {
            error("[stageEvalAssets] 清不掉旧输出目录：$outRoot")
        }
        // 与许可证装配同一个坑：AGP 把这个目录当 assets 的**根**，正文必须落在 eval/ 子目录下
        val out = File(outRoot, "eval")
        check(out.mkdirs() || out.isDirectory) { "[stageEvalAssets] 建不出输出目录：$out" }

        // 第三百零四批起带 evolution/ 子目录：事件触发的自动评测要在 App 内跑 163 批的
        // 离线机械评测，13 场景＋假决策表必须随包（真源仍是仓库 eval/evolution/ 这一份）。
        val names = listOf("cases.json", "baseline.json", "evolution/cases.json", "evolution/fake-policy.json")
        for (name in names) {
            val src = File(evalDir.get().asFile, name)
            check(src.isFile) {
                "[stageEvalAssets] 缺 $name（$src）——仓库 eval/ 是唯一真源，缺了就是漏交付"
            }
            val dst = File(out, name)
            dst.parentFile?.mkdirs()
            val bytes = src.readBytes()
            dst.writeBytes(bytes)
            // 防漂移断言：回读与源逐字节一致（复制即校验，成本可忽略）
            val copy = dst.readBytes()
            check(copy.contentEquals(bytes)) {
                "[stageEvalAssets] $name 副本与 eval/ 逐字节不一致（漂移）——中止，别把假用例装进 APK"
            }
        }
        // 第九十九批 §1.5.2：最近一次发版 eval 的**结果文件**也进包（eval 证据的唯一来源）。
        // 挑文件名时间戳最大那份 report-*.json，落成固定名字 eval-result.json——「哪次算最近」
        // 在构建期定死，运行时只认固定名字（运行时自己挑文件＝读数随设备状态变）。
        // 没有报告就不装：App 读不到 ⇒ eval=null ⇒ 政策判 DEFER，**不许默认过线**。
        val report = evalDir.get().asFile.listFiles { f ->
            f.isFile && f.name.startsWith("report-") && f.name.endsWith(".json")
        }?.maxByOrNull { f ->
            f.name.removePrefix("report-").removeSuffix(".json").toLongOrNull() ?: Long.MIN_VALUE
        }
        if (report != null) {
            File(out, EVAL_RESULT_NAME).writeBytes(report.readBytes())
            logger.lifecycle("[stageEvalAssets] eval 结果：${report.name} → $EVAL_RESULT_NAME")
        }
        // 只许已知的这几份：多出一份就是有人在 assets 里手存了第二真源
        val extra = out.listFiles().orEmpty()
            .filter { it.isFile }
            .map { it.name }
            .filterNot { it in names || it == EVAL_RESULT_NAME }
        check(extra.isEmpty()) { "[stageEvalAssets] assets/eval 里多出不认识的产物：$extra" }

        logger.lifecycle("[stageEvalAssets] OK：${(names + listOfNotNull(EVAL_RESULT_NAME.takeIf { report != null })).joinToString(" + ")} → ${out.absolutePath}")
    }
}

val stageEvalAssets = tasks.register<StageEvalAssetsTask>("stageEvalAssets") {
    description = "把仓库根 eval/ 的评测集与基线复制进 assets/eval/（随 APK 分发的唯一副本）"
    group = "build"
    evalDir.set(rootProject.layout.projectDirectory.dir("eval"))
    // 廉价且不做增量跳过：「跳过」看起来像「通过」
    outputs.upToDateWhen { false }
}

// ─────────────────────────────────────────────────────────────────────────────
// P0-1（2026-10-19）：单测覆盖率报告（JaCoCo，**只出报告、不设门槛**）
//   产物：app/build/reports/jacoco/jacocoUnitTestReport/html/index.html
//   用法：./gradlew :app:jacocoUnitTestReport
//   纪律：不设阈值、不阻塞 CI；先让「哪些代码没被跑到」变成看得见的数字。
// ─────────────────────────────────────────────────────────────────────────────
tasks.withType<Test>().configureEach {
    extensions.configure<org.gradle.testing.jacoco.plugins.JacocoTaskExtension> {
        // Kotlin inline / 反射类没有行号信息，不排掉会刷 "No source file" 噪音
        isIncludeNoLocationClasses = true
        excludes = listOf("jdk.internal.*")
    }

    // 564（2026-11-09）：把测试 JVM 的 java.io.tmpdir **钉进构建目录**。
    //
    // 不钉的后果（本机实测）：`Files.createTempDirectory` / `createTempFile` 全落到系统临时目录
    // （Windows `%TEMP%`），单测跑完不删的那些每轮留一堆——2026-11-09 清理时那里攒了
    // **9 万多个**目录（都是 `baopu-*`／`zd-*`／`opinion-*` 这类本仓测试前缀），磁盘被吃到 0 字节；
    // 而 CI 只看 `app/build`，一个都数不到 ⇒ 「临时目录闸」等于没装。
    //
    // 钉了以后：临时目录全部落在 `app/build/tmp/testDebugUnitTest`，由
    // `tools/check-test-temp.py` 数得到（607 起只数测试建的沙盒根：超「实测基线 + 20」在 CI 判红，
    // 本地只提示），`./gradlew clean` 也能一次收干净。
    // 这不是"把问题挪个地方"：配 `testkit/TempSandbox` 用{} 收口，增量才会真的降到 0；
    // 闸只负责让"没降"这件事看得见。
    val testTmpDir = layout.buildDirectory.dir("tmp/testDebugUnitTest").get().asFile
    doFirst {
        // 每轮开跑前先清掉自己上一轮的残留：让「目录数」代表**一轮**的量，而不是本地连跑 N 轮的累加。
        // 不清的后果很具体：连跑三轮会从 2,590 涨到 3,434，闸红了却只会教人去 `clean`，
        // 教不出「把测试迁到 TempSandbox」这件事——闸的读数得是干净的、可比的。
        testTmpDir.deleteRecursively()
        testTmpDir.mkdirs()
    }
    systemProperty("java.io.tmpdir", testTmpDir.absolutePath)
}

tasks.register<org.gradle.testing.jacoco.tasks.JacocoReport>("jacocoUnitTestReport") {
    group = "verification"
    description = "生成单测覆盖率报告（只出报告，不设门槛）"
    dependsOn("testDebugUnitTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }

    val buildDir = layout.buildDirectory
    classDirectories.setFrom(
        files(
            // AGP 9.4 + built-in Kotlin 编译器的真实落点（2026-10-19 实测）：
            //   app/build/intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes
            // 老路径保留兼容（tmp/kotlin-classes 是 KGP 旧布局；javac 给 Java 源集）。
            buildDir.map { it.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes") },
            buildDir.map { it.dir("tmp/kotlin-classes/debug") },
            buildDir.map { it.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes") },
            buildDir.map { it.dir("intermediates/javac/debug") },
        ).asFileTree.matching {
            // 生成物与壳类不参与统计（R/BuildConfig/Manifest 不是我们的逻辑）
            exclude("**/R.class", "**/R\$*.class", "**/BuildConfig.class", "**/Manifest*")
        },
    )
    sourceDirectories.setFrom(files("src/main/java", "src/main/kotlin"))
    executionData.setFrom(buildDir.map { it.file("jacoco/testDebugUnitTest.exec") })
}
