// 2026-12-06（ci #2336 / #2388）：Maven Central 对 GitHub runner 的共享 IP 频繁回
// `429 Too Many Requests`，一次拉不到就整步失败（Gradle 把仓库标成 disabled）。
// Google 官方托管在 GCS 上的 Maven Central 镜像作为**首选**，mavenCentral() 留作兜底：
// 镜像命中 ⇒ 不打 Central；个别镜像尚未同步的坐标 ⇒ 自动落到下一仓库。
// 镜像地址来源：Google Cloud 文档的 maven-central 镜像口径
// https://maven-central.storage-download.googleapis.com/maven2
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // 先镜像后 Central（见文件头：429 的兜底口径）
        maven {
            name = "MavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // 先镜像后 Central（见文件头：429 的兜底口径）
        maven {
            name = "MavenCentralMirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
    }
}

rootProject.name = "zhengdao"
include(":app")
// :core —— 证道与终端将来共用、且**不含任何终端/rootfs 代码**的一层（第二百四十批）。
// 只放「两边都要用」的东西：存储授权判定、目录真源、运行日志、时间格式、知识库、docx 解析、通知渠道。
// 依赖方向单向：:app → :core；:core 不许 import com.termux.** / com.example.zhengdao.terminal.** /
// com.example.zhengdao.baopu.**（门禁 `:core:testDebugUnitTest` 里的 CoreBoundaryGateTest）。
include(":core")
// :terminal-core —— 终端内核（第二百四十一批）。PTY/View、rootfs 安装器、proot 启动、
// 会话与体检依赖类、伪终端 JNI 与 proot 四件套 .so。
// 依赖方向单向：:app → :terminal-core → :core；:terminal-core 不许 import
// com.example.zhengdao.baopu.** / com.example.zhengdao.ui.** / :app 的 R 与 MainActivity
// （门禁 `:terminal-core:testDebugUnitTest` 里的 TerminalCoreBoundaryGateTest）。
include(":native-core")
// Macrobenchmark：独立的 com.android.test 模块（Compose 性能测试的标准载体）。
// 它不进 APK —— 只产出测试 APK，通过 targetProjectPath 指向 :app 并驱动真机跑基准。
include(":macrobenchmark")
// :policy —— 宰相（调解器）的**白名单匣**（第二百九十三批）。
// 只装「判」：HarmonyMediator／MediatorJudge／ReframeFilter／PatienceProfile，
// 外加 208 的行词汇与账本接口 `LedgerPort`（本批只切这一刀，其余账本不抽）。
// 依赖方向单向：:app → :policy → :core；:policy 的依赖白名单只有 :core 与 Kotlin stdlib，
// 禁 okhttp／openai／android.*／java.net／baopu.kb.*／baopu.inspect.*／baopu.agent.*／具体存储实现
// （门禁 `PolicyBoundaryGateTest`：源码 import 与 policy/build.gradle.kts 的依赖声明两头都扫）。
include(":policy")
