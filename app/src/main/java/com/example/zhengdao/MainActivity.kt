// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
package com.example.zhengdao

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.keepalive.CoroutineCrashHandler
import kotlinx.coroutines.launch
import com.example.zhengdao.ui.SettingsScreen
import com.example.zhengdao.ui.WelcomeScreen

/** App 自更新检查端点（GitHub Releases 最新发布）。 */
private const val APP_RELEASES_API = "https://api.github.com/repos/pisces19860207/zhengdao/releases/latest"

// 冷启动可恢复白名单与两条路由判据（起始页 / 恢复页）见 MainRouteRules（第七十六批抽出，KDoc 同迁）。

/** 外部 Intent 的单次消费门（进程级；同一投递不因配置变更/Activity 重建而重复处理）。 */
private val incomingIntentSingleShot = IntentSingleShot()

/**
 * 应用入口：Compose Navigation 承载 欢迎页 → 首页（抱朴 / 玄览 / 律令 三 Tab）。
 * 第二百五十批起底栏只留三 Tab：逍遥（终端）与怡然（Agent 管理）已随终端拆出主 APP。
 */
class MainActivity : ComponentActivity() {

    /**
     * 长按图标快捷方式（刀 2 D 段第 1 条）与外部入口（第八十三批：系统分享 / 深链）的
     * intent 分发口。
     *
     * 为什么走进程级单例（[com.example.zhengdao.ui.baopu.BaopuIntents]）而不是在这里
     * 直接开对话框：对话框画在抱朴页里，而入口可能落在「App 已经在跑、终端页压在
     * 主页之上」的场景——那时候连主页都没在前台，直接开对话框会开在错误的栈顶上。
     * 请求挂单例、由抱朴页组合时消费，冷/热启动与收栈三条路都通。
     */
    private fun handleBaopuShortcut(
        intent: android.content.Intent?,
        // onCreate 在配置变更/进程恢复时会再拿到同一份 launch intent；那时**不重放**
        // 外部请求（Compose 的 rememberSaveable 已恢复输入框，重放会把同一段正文再合并
        // 一次）。onNewIntent 是真·新投递，走默认值 true。
        allowIncoming: Boolean = true,
    ) {
        if (intent?.action == com.example.zhengdao.ui.baopu.BaopuIntents.ACTION_BACKUP) {
            com.example.zhengdao.ui.baopu.BaopuIntents.requestBackup()
        }
        // 第一百六十九批 §3：完成通知点击 ⇒ 带上会话 id 回抱朴。
        // 仍走 allowIncoming 单次门：转屏/进程恢复会重拿同一份 launch intent，
        // 重放会把用户已手动切走的会话再拽回来。
        if (allowIncoming) {
            intent?.getLongExtra(com.example.zhengdao.ui.baopu.BaopuIntents.EXTRA_SESSION, -1L)
                ?.takeIf { it > 0 }?.let {
                    com.example.zhengdao.core.RunLog.log("完成通知：请求打开会话 #$it")
                    com.example.zhengdao.ui.baopu.BaopuIntents.requestSession(it)
                }
        }
        // 第八十三批（§B 88）：系统分享 / zhengdao:// 深链与快捷方式共用这一个分发口。
        // onCreate（含 !isTaskRoot 收栈分支）与 onNewIntent 都只调这里；判据全在纯函数
        // [routeIncomingIntent]，两条生命周期路径不会各长一套。
        if (allowIncoming) dispatchIncomingIntent(intent)
    }

    /**
     * 把外部 Intent 拍平成 [IncomingIntent]、过单次消费门、按 [routeIncomingIntent] 分发。
     *
     * 安全口径（派工单 §1③）：外部 Intent 只当**不可信数据**——
     *   · ClipData 只取 `text` / `htmlText`，**绝不 coerceToText**（那会把 file://、
     *     content:// 真的读出来，等于接收本地文件）；
     *   · 被拒的只落 RunLog（界面不弹任何东西），拒绝原因见 [RejectReason]。
     */
    private fun dispatchIncomingIntent(intent: android.content.Intent?) {
        if (intent == null) return
        // EXTRA_TEXT 的类型不受本 App 控制：第三方可以塞非 CharSequence。取不到就当没有，
        // 绝不让一个畸形分享把主界面崩掉。
        val extraText = runCatching {
            intent.getCharSequenceExtra(android.content.Intent.EXTRA_TEXT)?.toString()
        }.getOrNull()
        val clipItem = intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)
        // 第一百八十一批 #4：分享进来的图片（EXTRA_STREAM，单个或多选）。只数个数进路由，
        // Uri 本体留在 Activity 手里，路由层保持 JVM 纯函数（IncomingIntentRouter 的纪律）。
        val streamUris = runCatching {
            @Suppress("DEPRECATION") val many =
                intent.getParcelableArrayListExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
            @Suppress("DEPRECATION") val one =
                intent.getParcelableExtra<android.net.Uri>(android.content.Intent.EXTRA_STREAM)
            many ?: one?.let { arrayListOf(it) }
        }.getOrNull().orEmpty()
        val request = IncomingIntent(
            action = intent.action,
            scheme = intent.data?.scheme,
            host = intent.data?.host,
            path = intent.data?.path,
            rawQuery = intent.data?.encodedQuery,
            isHierarchical = intent.data?.isHierarchical ?: true,
            hasUserInfo = intent.data?.userInfo != null,
            port = intent.data?.port ?: -1,
            type = intent.type,
            text = extraText,
            clipText = clipItem?.text?.toString() ?: clipItem?.htmlText,
            imageCount = streamUris.size,
            token = incomingIntentToken(
                System.identityHashCode(intent),
                intent.action,
                intent.dataString,
                extraText,
            ),
        )
        // 单次消费：同一 Intent 对象（例如转屏后 Activity 重建又拿到同一份 launch intent）
        // 只处理一次；两次独立分享即使正文一模一样也会分别处理（token 含对象身份）。
        if (!incomingIntentSingleShot.shouldHandle(request.token)) {
            com.example.zhengdao.core.RunLog.log("外部 Intent：同一次投递已处理，跳过")
            return
        }
        when (val route = routeIncomingIntent(request)) {
            is IncomingRoute.ShareToBaopu -> {
                // 只记来源与长度，不记正文（分享内容可能是用户的私事）。
                com.example.zhengdao.core.RunLog.log(
                    "外部分享：预填抱朴 ${route.text.length} 字（截断=${route.truncated}）"
                )
                com.example.zhengdao.ui.baopu.BaopuIntents.requestPrompt(route.text, route.truncated)
            }
            is IncomingRoute.ShareImagesToBaopu -> {
                // 只记张数，不记 Uri（路径可能带别的 App 的目录结构）。
                com.example.zhengdao.core.RunLog.log(
                    "外部分享：收图 ${route.count} 张进抱朴附件条（只预填，不自动发送）"
                )
                com.example.zhengdao.ui.baopu.BaopuIntents.requestImages(streamUris)
            }
            is IncomingRoute.AskBaopu -> {
                com.example.zhengdao.core.RunLog.log(
                    "深链提问：预填抱朴 ${route.text.length} 字（截断=${route.truncated}）"
                )
                com.example.zhengdao.ui.baopu.BaopuIntents.requestPrompt(route.text, route.truncated)
            }
            is IncomingRoute.PrefillTerminal -> {
                // 第二百四十八批（第四刀）：终端搬走了，"把命令预填进终端"这条深链在本仓没有落点。
                // 保留分支（路由表不动）但只记一行账，不再拉起任何页面 —— 免得点进来是一片空白。
                com.example.zhengdao.core.RunLog.log(
                    "深链终端：收到预填命令 ${route.command.length} 字，但终端已独立（zhengdao-term），本仓不处理"
                )
            }
            is IncomingRoute.McpOAuthCallback -> {
                // 第二百一十六批：授权回调只投递给收件箱（换 token 在面板的 IO 线程里做）。
                // 日志只记"收到一条回调"，**不记 code/state**（一次性凭据，落日志等于泄漏）。
                com.example.zhengdao.core.RunLog.log("MCP 授权回调：已投递（不记录 code/state）")
                com.example.zhengdao.ui.baopu.McpAuthInbox.deliver(route.callback)
            }
            is IncomingRoute.OpenUnattended -> {
                // 第三百八十八单：值守深链（四类通知点按直达的落点）。
                com.example.zhengdao.core.RunLog.log("深链值守：打开离场页")
                startActivity(
                    android.content.Intent(this, com.example.zhengdao.unattended.UnattendedActivity::class.java),
                )
            }
            is IncomingRoute.OpenSafety -> {
                // 第五百零四单：安全台深链（关键动作通知点按直达的落点）。
                com.example.zhengdao.core.RunLog.log("深链安全台：打开安全页")
                startActivity(
                    android.content.Intent(this, com.example.zhengdao.baopu.safety.SafetyActivity::class.java),
                )
            }
            is IncomingRoute.Rejected -> {
                // 未知/畸形 URI 丢弃并记日志：不记正文，只记形态与长度，够定位即可。
                com.example.zhengdao.core.RunLog.log(
                    "外部 Intent 被拒：${route.reason.label}" +
                        "（action=${request.action.orEmpty()}" +
                        " scheme=${request.scheme.orEmpty()}" +
                        " host=${request.host.orEmpty()}" +
                        " data长度=${intent.dataString?.length ?: 0}）"
                )
            }
            IncomingRoute.Ignore -> Unit
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 主界面全程保持屏幕常亮（2026-10-18 用户逐字：「打开APP手机应该是常亮的才对啊，
        // 昨天我看好像跟着手机设置的熄屏时间差不多，手机就熄屏了」）。
        // 口径：**只要主界面在前台就常亮**（三个 Tab 都算），退出/进后台时窗口标志随 Activity
        // 生命周期自然失效，不需要手动清——`FLAG_KEEP_SCREEN_ON` 是窗口级标志，不是 WakeLock。
        // 与 TerminalActivity 同一行写法（终端页早就加了，主界面一直漏着）。
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // 第三百八十八单：值守补起——开着值守而前台服务不在（进程被杀后冷启等）⇒
        // 回前台这一刻补起（前台起 FGS 不受 12+ 后台限制）；服务还在就什么都不做。
        if (com.example.zhengdao.unattended.UnattendedStatus.armed() &&
            !com.example.zhengdao.unattended.UnattendedDutyService.alive
        ) {
            com.example.zhengdao.unattended.UnattendedDutyService.start(this)
        }

        // 玄览保活（第一百七十二批 S4）：给整个 App 挂前台跟踪 —— 判据是「还有没有 Activity
        // started」，不是本页的 ON_RESUME/ON_PAUSE（跳终端时本页也会 PAUSE，那是误判）。
        // 幂等：Activity 重建不会重复注册。
        com.example.zhengdao.ui.browser.BrowserHolder.attachAppForegroundTracking(application)

        // 边到边渲染（v1.1 第三阶段「输入框与手机体验」）：
        // 必须与 ComposerBar 的 Modifier.imePadding() 配套，键盘弹出时输入框才不被顶掉
        // ——非 edge-to-edge 时系统自行 resize window，Compose 读不到 IME inset，imePadding 形同虚设。
        // 系统栏遮挡由各页面自行补偿：home 走 Scaffold（已处理）；settings 加 statusBarsPadding；
        // welcome 内容居中且有内边距，天然安全。
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        // ⚠️ RunLog 此前**只在 TerminalActivity 里 init**：WebView 时代用户必然进终端页，
        //    所以日志一直有；Compose 原生 UI 流程**根本不进终端** → appContext == null
        //    → RunLog.log() 开头的 `appContext ?: return` 把所有日志**静默丢掉**。
        //    后果：跨多轮分支构建 RunLog 零输出，SSE 断连原因完全无法定位。
        //    「失败可见」的前提是日志能落盘，故必须在 App 入口无条件初始化。
        //
        // 第一百一十八批 §2 T3：这行 `RunLog.init(applicationContext)` 删掉了——**不是删 init，
        // 是删第二次 init**。同一个 `RunLog.init()` 在 [ZhengdaoApp.onCreate] 已经跑过，而
        // `Application.onCreate` 恒早于任何 Activity（清单里 `android:name="com.example.zhengdao.ZhengdaoApp"` 已钉死、
        // 且全 App 只有单进程），所以"日志必须落盘"这条判据由 App 入口那份**独立成立**。
        // 为什么要删：`init()` 每次调用都会跑 `migrateLegacy()` —— 里面是**公共区目录枚举**
        // (`Download/证道/logs/` 的 listFiles) + 逐文件 `isFile/length` 判定，全在冷启动主线程上；
        // 一次冷启动跑两遍 = 同样的活干两次（`resolvedDir`/`settled` 只兜住了 mkdirs 与归档，
        // 没兜住迁移）。TerminalActivity 那份**保留**（红线：本批不碰终端），它多出来的那一次
        // 记在未做项里。
        // 复现核对：`grep -rn "RunLog.init(" app/src/main/java` ⇒ 期望 2 处（ZhengdaoApp、TerminalActivity）。

        // 系统版本兜底门槛（用户第四批）：minSdk=36 已在安装层拦住 <36 的设备，
        // 原 `SDK_INT < 36` 的不可取消 AlertDialog 是死分支（lint ObsoleteSdkInt），
        // 134 批删除；旁加载也装不进来，兜底框一并退役。

        // 签名自检（2026-10-09，ERRATA E-065）：被重新打包、重新签名的包在这里被认出来，
        // 只**提醒**一次，不禁用任何功能 —— GPL 允许别人改代码自己签名，
        // 但用户有权知道手里这个包是不是作者发的。常驻显示在设置页「关于」。
        warnIfUnofficialSignature()

        // App 自更新（用户第四批）：启动后台查 releases，网络失败静默忽略，不打断用户。
        //
        // 第二百一十批（入口与权限归位）：首启权限机制整体退役——原来这里先判
        // 「要不要叠首启权限页」（PermissionSetup.shouldGuide），再在「不叠」的冷启动里
        // 给通知权限补一次系统框（shouldAutoRequest 一次性闸门）。用户 2026-10-25 口径：
        // 「欢迎页不用放权限申请」＋申请入口唯一化 ⇒ **冷启动不再发起任何权限请求**，
        // 要授权走设置页「申请权限」卡（全 App 唯一入口，源码门禁 PermissionEntryGateTest）。
        // 连带效果：自更新检查不再需要与权限框互斥（同一次冷启动没有系统框可撞了），
        // 恢复无条件发起；「最多跳过一个冷启动」的取舍随权限框一起退役。
        checkAppUpdateInBackground()

        // 存储主路径引导（E-005 修订 / P1，2026-10-06）：MANAGE_EXTERNAL_STORAGE 升为正式主路径。
        // **2026-10-11 起这里那个「开启完整存储访问」AlertDialog 撤掉**，改由设置页的
        // 「所有文件访问」行替代（同一件事、同一个系统页，只是不再单独弹窗抢在前面）；
        // 第二百一十批后那行在 Hub 顶部「申请权限」卡里（申请入口唯一化）。
        // 连带效果：prefs 键 `manage_prompted` 全仓只剩这条注释，不再写也不再读（老装机残留，无代码读取）。
        // ⚠️ 第㉕刀（2026-10-15，targetSdk 28 → 36）：旧注释说「该开关只对 target≥30 的 App
        // 存在、本 App 恒为 false」—— 抬到 36 后该前提消失，开关现在**可达且就是共享存储的
        // 唯一通道**（READ/WRITE 运行时权限在 30+ 已 inert）。「所有文件访问」的必需项判定
        // 经 EnvironmentScope.hasAllFilesAccess 双通道路由到它，不再有"永远完不成"的页面。

        // 第二百五十批：不再读旧包的跳转 extra（终端已拆走），冷启动一律落主页。
        // 第二百六十一批：通知栏直达终端的旧开关已删（恒 false 的死参数，接收方一并删除）。

        // 快捷方式收栈（刀 2 D 段）：本 Activity 不是 task 根 ⇒ 栈里已经有一份主页
        // （典型：终端独立 Activity 压在主页之上时，快捷方式又拉起一个主页副本）。
        // 副本直接收掉，请求挂进程级单例后由既有主页在 ON_RESUME 时切 Tab 消费——
        // 不让用户面对「备份页 → 返回 → 又回终端」这种错乱栈。
        if (!isTaskRoot) {
            // 恢复出来的副本同样不重放外部请求（真正的宿主是栈里那份主页）。
            handleBaopuShortcut(intent, allowIncoming = savedInstanceState == null)
            finish()
            return
        }
        // 正常路径：把快捷方式请求挂上（抱朴页组合时消费，见 BaopuIntents）。
        // ⚠️ 外部 Intent（分享/深链）只在**全新启动**时路由一次：config change 与
        // 进程恢复会带着同一份 launch intent 再进 onCreate，重放等于同一段正文合并两遍。
        handleBaopuShortcut(intent, allowIncoming = savedInstanceState == null)

        // 记住上次页面（用户反馈：上滑切走再回来不该回首页）。
        // 欢迎页只在首次安装展示；之后冷启动直达上次位置。
        val prefs = getSharedPreferences("zhengdao-ui", MODE_PRIVATE)
        val lastRoute = prefs.getString("last_route", null)

        // 第二百四十八批（第四刀）：**环境安装状态随终端搬走** —— 主仓不再有 rootfs，
        // 也就没有"装没装"要同步；导航直落主页（欢迎页/安装引导在证道终端里）。

        // 617（586 第二修收口）：预建必须在**正常冷启路径**上、且在 setContent 之前。
        // v2.2.6 把这段放进了 `if (!isTaskRoot) { ... finish(); return }` —— 那是「栈里已有主页、
        // 又拉起一个副本」的提前返回分支，正常冷启（isTaskRoot = true）根本走不到，
        // 注释里写的「MainActivity 也预建一次」实际从未生效（只有 Application 那处生效）。
        // 引擎里十几个 mutableStateOf 在**构造那一刻**绑定快照 id；Scaffold 的 SubcomposeLayout
        // 会在 measure 阶段起子组合，若引擎在那层被首次取用，快照 id 就比主组合晚 ⇒ 抛
        // `Reading a state that was created after the snapshot was taken`。
        // 这里与 ZhengdaoApp.onCreate 各调一次（engine() 是 double-check 幂等），
        // 保证「引擎的任何构造点都在主组合之前的全局快照里」——不吞异常、不靠降级掩盖。
        // 629：装配统一走 [StartupGate]（失败 ⇒ 记现场 + 落诊断 + 错误页），不再裸调 engine()。
        com.example.zhengdao.startup.StartupGate.ensure(this)
        com.example.zhengdao.core.RunLog.log("启动：引擎在主组合之前预建（617 正常冷启路径）")

        setContent {
            com.example.zhengdao.ui.theme.ZhengdaoTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    // 629：进组合之前多一道分叉。装配失败时这里画的是错误页，
                    // 主界面（含抱朴页）根本没有被组合的机会 —— 「不静默降级」的落点。
                    // 正常路径（Ready）与历史行为逐字一致：Surface { ZhengdaoApp(lastRoute) }。
                    com.example.zhengdao.ui.startup.StartupRoot(lastRoute = lastRoute)
                }
            }
        }
    }

    /**
     * 非官方签名时弹一次提示（2026-10-09，ERRATA E-065）。
     *
     * 只在 [com.example.zhengdao.util.SigningCheck.Result.UNOFFICIAL] 时出现 ——
     * 官方包、以及读不到签名的情况都**安静通过**（宁可漏报，不误报：
     * 把官方包说成"被改过"会让用户白白怀疑自己下的东西）。
     */
    private fun warnIfUnofficialSignature() {
        val result = runCatching {
            com.example.zhengdao.util.SigningCheck.check(this)
        }.getOrNull() ?: return
        if (result != com.example.zhengdao.util.SigningCheck.Result.UNOFFICIAL) return
        runCatching {
            android.widget.Toast.makeText(
                this,
                getString(R.string.main_unofficial_build),
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    /** 后台检查 GitHub 最新发布，比当前 versionName 新则弹非阻断提示（去下载 = 打开浏览器）。 */
    private fun checkAppUpdateInBackground() {
        Thread {
            try {
                val c = java.net.URL(APP_RELEASES_API).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 15000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                val body = c.inputStream.bufferedReader().readText()
                val tag = AppUpdateRules.parseLatestTag(body) ?: return@Thread
                if (!AppUpdateRules.isNewer(tag, BuildConfig.VERSION_NAME)) return@Thread
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    android.app.AlertDialog.Builder(this)
                        .setTitle(getString(R.string.main_update_title))
                        .setMessage(
                            getString(
                                R.string.main_update_msg,
                                tag.removePrefix("v"),
                                BuildConfig.VERSION_NAME,
                            )
                        )
                        .setPositiveButton(getString(R.string.main_update_go)) { _, _ ->
                            startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    "https://github.com/pisces19860207/zhengdao/releases".toUri()
                                )
                            )
                        }
                        .setNegativeButton(getString(R.string.main_update_ignore), null)
                        .show()
                }
            } catch (_: Throwable) {
                // 静默：更新检查失败绝不打扰用户
            }
        }.apply { isDaemon = true; name = "zd-update-check" }.start()
    }

    // 语义化版本比较已移至 AppUpdateRules.isNewer（第七十六批抽出；JVM 用例见 AppUpdateRulesTest）。

    /** 内存看护（用户指定）：退后台时释放空闲连接等非必要资源，降低被系统清理的概率。 */
    /**
     * 热启动的快捷方式 intent（App 已在栈里，singleTop 语义下走到这里）。
     *
     * 不 `setIntent` 也无妨——请求只认 action 一次，挂进 [com.example.zhengdao.ui.baopu.BaopuIntents]
     * 就由抱朴页消费；这里重复设一次 intent 是为了让后续对 intent extra 的读取不被旧 intent
     * 误导（本类目前 onCreate 已不读任何跳转 extra，保守起见照样同步）。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleBaopuShortcut(intent)
        // 第二百五十批：通知栏不再有「回到终端」这类入口（终端已拆走），
        // 旧包留下的跳转 extra 直接忽略 —— 主 APP 不检测、不跳转。
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
        }
        // D-4（第⑱刀）：内存压力下回收玄览 WebView（仅 COMPLETE 档且玄览离线时才真回收）。
        com.example.zhengdao.ui.browser.BrowserHolder.onTrimMemory(level)
    }
}

/**
 * 主界面（抱朴 / 玄览 / 律令 三 Tab 的宿主）。
 *
 * 第二百五十批：原先挂在这里的「进终端的唯一 Intent 构造器」KDoc 已随那个函数一起删掉 ——
 * 终端搬到 zhengdao-term 之后，本类不再构造任何跨 App 的 Intent，也不再读跳转 extra。
 *
 * 第二百六十一批：恒 false 的冷启动直达开关参数已删（接收方判据同步收紧）。
 *
 * @param lastRoute 上次停留的路由，按白名单恢复（见 MainRouteRules.restoreRoute）
 */
@Composable
fun ZhengdaoApp(
    lastRoute: String? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val nav = rememberNavController()
    // 第二百四十八批：主仓没有"环境"这个概念了（rootfs 随终端搬走）。保留这个常量只为
    // 不改动下面路由判据的形状：恒 true ⇒ 永远直落主页，欢迎/安装引导不再出现。
    val installed = true
    val routePrefs = context.getSharedPreferences("zhengdao-ui", android.content.Context.MODE_PRIVATE)

    // 路由决策：有上次页面 ⇒ home，否则欢迎页（欢迎页只在首次安装出现）
    // ⚠️ 恢复页不能当 startDestination——起始页底下没有返回栈，popBackStack
    // 无处可退（用户实测：冷启动直落设置页后返回键和右滑全失效）。改为永远
    // 落 home，恢复页叠加其上。
    val startRoute = MainRouteRules.startRoute(lastRoute)

    // 恢复上次页面：叠在 home 之上（返回键退回首页，不再有死返回）
    //
    // 2026-10-08 加固：真机上出现过"从设置页返回后整页纯白"（当次 2/2，随后 9 次导航 0 复现），
    // 纯白时 uiautomator 一个节点都读不到、logcat 也没有异常，日志里没有任何路由痕迹 ⇒ 无法归因。
    // 这里做两件事：① 只在确实站在起始页时才叠加恢复页，避免在任何中间态下再造一次
    // "栈里只剩恢复页"的局面（那正是 2026-10-06 c7e59dc7 修过的死返回）；② 记一行路由面包屑，
    // 万一再复现，日志里至少能看到最后到达/来自哪个页面、栈是不是退空了。
    androidx.compose.runtime.LaunchedEffect(lastRoute) {
        val cur = nav.currentBackStackEntry?.destination?.route
        // B-补-15（2026-10-16）：白名单化 —— 只有确实还在 NavHost 里的路由才恢复，
        // 老版本残留的死值（如已删除的 "plugins"）按「无可恢复页面」处理。
        // 判定主体在 MainRouteRules.restoreRoute（第七十六批抽出；白名单与 KDoc 同迁）。
        val restore = MainRouteRules.restoreRoute(lastRoute, cur)
        if (restore != null) {
            nav.navigate(restore) { launchSingleTop = true }
        }
    }

    // 外部分享/深链（第八十三批 §B 88）：请求挂在进程级单例上，抱朴页不一定在屏上。
    // 冷启动落在欢迎页、或恢复态是设置页时，这里先回首页（launchSingleTop：已在 home 不动）。
    // 本效果写在恢复效果**之后**：同一帧里恢复先导航，这里再把它盖回 home。
    val incomingPrompt by com.example.zhengdao.ui.baopu.BaopuIntents.promptRequestedState
    androidx.compose.runtime.LaunchedEffect(incomingPrompt) {
        if (incomingPrompt == null) return@LaunchedEffect
        nav.navigate("home") { launchSingleTop = true }
    }

    // 记录当前页面（供冷启动恢复；terminal 是独立 Activity，见下）
    androidx.compose.runtime.LaunchedEffect(nav) {
        nav.currentBackStackEntryFlow.collect { entry ->
            routePrefs.edit { putString("last_route", entry.destination.route) }
            // 路由面包屑（白屏排查用，见上）：一次导航一行，正常使用一天也就几行。
            runCatching {
                com.example.zhengdao.core.RunLog.log(
                    "路由 → ${entry.destination.route}" +
                        "（来自 ${nav.previousBackStackEntry?.destination?.route ?: "无"}）"
                )
            }
        }
    }

    // 第二百六十一批：进终端的空壳 lambda 与它向下的参数已删（终端独立成 zhengdao-term，
    // 本仓不再有任何进终端入口；此前它只打一行日志，用户点了没有任何反应）。

    // ── 全图转场（B-补-26，2026-10-15）────────────────────────────────────
    // Compose Navigation 默认是**瞬间切换**：点「设置」整页凭空换成设置页、返回又凭空换回来。
    // 本项目是 iOS 浅色主题、层级约定（根页大标题 / 二级页导航栏标题）也是照 iOS 的分层抄的，
    // 分层却没有过渡动画＝"页面是贴上去的"。这里给全图统一补上 iOS push/pop 那套转场：
    //   推入（enter/exit）  ：新页从右滑入 25% ＋ 淡入，旧页向左退 25% ＋ 淡出
    //   返回（popEnter/popExit）：整套反向
    // 25% 而非 100%：100% 是全屏平移，长页面（设置页 2000+ 行）滑起来像拉帘；25% 是
    // iOS `UINavigationController` 的实际取值量级，配 220ms 手感最接近"推入"而非"滑动"。
    // 时长取 220ms 的依据：iOS push 约 300ms，但 Compose 的 AnimatedContent 起停各有一帧
    // 开销，220ms 实测既不拖沓也不会让人看不清过渡。
    //
    // ⚠️ 不覆盖每个 composable 自己的转场：这里设的是**全图默认值**，个别页若要特殊转场
    // （如欢迎页首次安装想用纯淡入）可在 composable(...) 里单独覆盖，不必回来改这里。
    //
    // ⚠️ 本刀只做 **NavHost 内**的 Compose 转场。派工单原文同时提了 `overridePendingTransition`
    // （Activity 级转场，如 TerminalActivity 整屏推入），那要动两个 Activity 的启动处，
    // 而 TerminalActivity 属在跑区域（第⑯刀占着错误文案区）⇒ 本刀不碰，留给独立一刀。
    // 注意 slide 系的 animationSpec 是 IntOffset 型、fade 系是 Float 型 —— 两个不能共用
    // 一个 spec（Kotlin 泛型不匹配，编译期就报错），故分别建。
    val navSlideSpec = tween<IntOffset>(durationMillis = 220, easing = FastOutSlowInEasing)
    val navFadeSpec = tween<Float>(durationMillis = 220, easing = FastOutSlowInEasing)
    NavHost(
        navController = nav,
        startDestination = startRoute,
        enterTransition = {
            slideInHorizontally(initialOffsetX = { it / 4 }, animationSpec = navSlideSpec) +
                fadeIn(animationSpec = navFadeSpec)
        },
        exitTransition = {
            slideOutHorizontally(targetOffsetX = { -it / 4 }, animationSpec = navSlideSpec) +
                fadeOut(animationSpec = navFadeSpec)
        },
        popEnterTransition = {
            slideInHorizontally(initialOffsetX = { -it / 4 }, animationSpec = navSlideSpec) +
                fadeIn(animationSpec = navFadeSpec)
        },
        popExitTransition = {
            slideOutHorizontally(targetOffsetX = { it / 4 }, animationSpec = navSlideSpec) +
                fadeOut(animationSpec = navFadeSpec)
        },
    ) {
        composable("welcome") {
            WelcomeScreen(
                environmentInstalled = installed,
                onStart = { envInstalled ->
                    // 第二百五十批：不再有"环境装没装"这个概念，直接进主页。
                    nav.navigate("home") { launchSingleTop = true }
                },
                // 跳过环境安装直进主界面：**抱朴不依赖 Debian**（宿主 bionic serve，
                // 从不进 PRoot），新用户可以先体验主打功能，想要终端再回来装。
                onSkip = { nav.navigate("home") { launchSingleTop = true } },
            )
        }
        composable("home") {
            // 746：外面套一层自适应壳——只加铰链避让 padding + 经 LocalLayoutConfig 暴露档位，
            // 不改变 HomeTabs 内部任何状态持有者的身份/顺序 ⇒ 旋转/折叠/分屏后 rememberSaveable 照常恢复。
            com.example.zhengdao.ui.adaptive.AdaptiveShell { HomeTabs() }
        }
        // ⚠️ 第二百八十六批：**本路由只服务冷启动恢复，正常请走「律令」Tab**。
        // 「律令」Tab（`TabIndex.SETTINGS`）渲染的就是同一个 `SettingsScreen()`——设置的本体在那里，
        // 顶栏是底栏 Tab 的形态（无返回栏）；这里的形态是「‹ 返回 + 居中标题」的二级页，
        // 只在 `MainRouteRules.restoreRoute` 命中白名单（`last_route == "settings"`）时叠加出来，
        // 让老装机冷启动能回到上次那一页、且返回键能退回 home。
        // 除恢复路径外**没有任何入口**会 navigate 到这里，这是刻意的（不是漏接线）：
        // 以前从「怡然」页的齿轮进来，怡然已在第二百五十批随终端拆走后入口就没了；若再补一个入口，
        // 就等于同一个 SettingsScreen 有两套顶栏、两个进法——别接，接了要再删一遍。
        composable("settings") {
            // 设置页（二级页）：顶栏＝「‹ 返回 + 居中标题」，内容区不再重复写一遍标题
            //（旧版外层"设置"与页内大字"设置"上下叠着，是最扎眼的重复）。
            // 层级约定：根页（底栏三 Tab：抱朴 / 玄览 / 律令）用大标题，二级页用导航栏标题——与 iOS 的分层一致。
            // edge-to-edge 下必须自行避让系统栏，否则返回栏会被状态栏压住、末项被导航栏遮挡。
            Column(Modifier.statusBarsPadding().navigationBarsPadding()) {
                // B-补-8（2026-10-16）：顶栏不再是写死高度，理由见 SettingsCommon.SettingsTopBar。
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp),
                ) {
                    TextButton(
                        // popBackStack 返回 false = 栈里已经没有可退的页面（历史死返回）。
                        // 此时若什么都不做，NavHost 就没有内容可画 → 整页纯白
                        //（2026-10-08 真机现象：设置页返回后整窗纯白、零可读节点）。
                        // 兜底：显式回 home 并清栈重建，保证任何时候都有页面在显示。
                        onClick = {
                            if (!nav.popBackStack()) {
                                runCatching {
                                    com.example.zhengdao.core.RunLog.log(
                                        "路由：设置页返回时栈已空，兜底回 home（白屏防御）"
                                    )
                                }
                                nav.navigate("home") {
                                    popUpTo(nav.graph.id) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 4.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BackChevron(tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.common_back), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Text(
                        text = stringResource(R.string.common_settings),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                SettingsScreen()
            }
        }
    }
}

/**
 * 底栏三个 Tab 的索引 —— **唯一真相源**（§B 顺序 33，2026-10-14）。
 *
 * 现状（第二百五十批）：顺序：抱朴 / 玄览 / 律令（BAOPU=0 / BROWSER=1 / SETTINGS=2）。
 * 第二百五十批底栏从四 Tab 收到三 Tab —— 逍遥（终端）与怡然（Agent 管理）都随终端拆走，
 * 位置给了设置「律令」；旧四 Tab 顺序（抱朴 / 逍遥 / 玄览 / 怡然，玄览与怡然交换过 2/3）
 * 仅作历史，不再是现状。
 *
 * 为什么要抽常量：这次交换暴露了隐患 —— 全文件原有 **20 处硬编码索引**
 * （`when (tab)` 分支、底栏 selected/onClick/图标、`animateToTop`、ON_RESUME 切 Tab、
 * 抱朴页的 onExit —— 旧线清场后一度是占位页 BaopuRebuilding（第六十二批已删除），
 * 刀 1 起是真页面 BaopuScreen），
 * 漏改任何一处都会**静默错位**。历史上最隐蔽的一处是初始值
 * `mutableIntStateOf(2)`：2 原本是怡然、交换后变成玄览，不跟着换常量的话，
 * 启动页会无声无息地从"怡然"漂到"玄览"（现已直接使用 `TabIndex.BAOPU`）。改顺序时只动这里。
 */
internal object TabIndex {
    /** 抱朴（真实）：Compose 原生对话。 */
    const val BAOPU = 0

    /** 玄览（期望）：浏览器。 */
    const val BROWSER = 1

    /**
     * 律令（规矩）：设置。
     *
     * 第二百五十批：底栏从四 Tab 收到三 Tab —— 逍遥（终端）与怡然（Agent 管理）都随终端拆走，
     * 腾出来的位置给设置：它是每天都可能进的页面，比"回程落点"值得占一格。
     */
    const val SETTINGS = 2
}

/** 首页骨架：抱朴 / 玄览 / 律令 三 Tab。 */
@Composable
fun HomeTabs() {
    // P2-1（§B 顺序 2，2026-10-14）：必须是 **rememberSaveable**，不能是 remember。
    // `remember` 不跨**配置变更**（旋转屏幕 / 切深浅色 / 改字体大小）保留 ⇒ 转一次屏，
    // tab 就被打回初始值——人正停在玄览或律令，一转屏被甩回抱朴。
    // rememberSaveable 把值写进 Bundle，配置变更后原样恢复（同文件下面两个
    // listState 走 rememberSaveable 也是这个道理，见 :559 那段注释）。
    // 初始值：首次进 App 落抱朴（`TabIndex.BAOPU`）。
    var tab by androidx.compose.runtime.saveable.rememberSaveable {
        mutableIntStateOf(TabIndex.BAOPU)
    }

    // ── 第六百二十三批：主会话控制器**上提到这一层**（定稿 §4.2）─────────────────
    // 玄览的教学浮层要读同一条会话（同一实例、同一份 messages/busy），所以控制器不能只活在
    // 抱朴页里。存储仍是进程级一份（BaopuRuntime.db/engine/memoryStore），这里只是把「同一个
    // 实例」摆到两页的共同父组合上。旋屏会重建 Activity（MainActivity 未声明 configChanges），
    // 那属于同一条会话的另一个实例，不是第二份存储（定稿 §4.4）。
    val homeContext = androidx.compose.ui.platform.LocalContext.current
    var channelEpoch by remember { mutableIntStateOf(0) }
    val chatController = remember(channelEpoch) {
        com.example.zhengdao.ui.baopu.BaopuChatController(homeContext)
    }
    // 玄览胶囊那行「去决策中心」的唯一出口：在本页改 Tab ＋ 一个请求位，
    // 不新造路由、不建进程级槽（点击就发生在 HomeTabs 的组合范围内）。
    var openDecisionOnBaopu by remember { mutableStateOf(false) }

    // 160：同一页里点「注册」/预览也要立刻切玄览——观察请求版本号，组合期消费。
    val tabReqVersion = com.example.zhengdao.ui.browser.BrowserHolder.tabRequestVersion
    androidx.compose.runtime.LaunchedEffect(tabReqVersion) {
        if (tabReqVersion > 0 && com.example.zhengdao.ui.browser.BrowserHolder.consumeTabRequest()) {
            // 262：目标读旁路（老请求恒是玄览；程序化切屏的恢复可能指向别的页签）。
            tab = com.example.zhengdao.ui.browser.BrowserHolder.requestedTabTarget()
        }
    }

    // 624 阶段一：「就教这一步」的武装请求（治理中心或未学会胶囊件点出）——
    // armed 是唯一真相源（ObserveCenter.requestTeachStep 设）；此处只负责把人带到玄览，
    // 导航到条目页与单步补录由 BrowserScreen 的 armed LaunchedEffect 与收割循环接手。
    val armedTeach by com.example.zhengdao.baopu.learn.ObserveCenter.armed.collectAsState()
    androidx.compose.runtime.LaunchedEffect(armedTeach?.itemId) {
        if (armedTeach != null && tab != TabIndex.BROWSER) tab = TabIndex.BROWSER
    }

    // 671：**回放一开始就把人带到玄览**（判据①）。状态源是 baopu/ReplayState（唯一真相源，
    // 由回放执行器写）：这里只做「playing 翻真就切页」这一件事，不改状态、不消费请求——
    // 回放是从抱朴那条链（teach_run 工具）起跑的，人在抱朴页上，不切过来就等于看不见它在动。
    // 用户随后手动切走不再抢（本 effect 只在 playing 变化时跑一次）。
    val replayPlaying = com.example.zhengdao.baopu.ReplayState.playing
    androidx.compose.runtime.LaunchedEffect(replayPlaying) {
        if (replayPlaying && tab != TabIndex.BROWSER) tab = TabIndex.BROWSER
    }

    // 262：页签变化上报（程序化切屏的「用户手动切走就不抢」判定面读它）。
    // tab 的写入点分散（底栏/ON_RESUME/退出抱朴），逐点上报漏一处判定面就失真；
    // 这里组合后统一报，初始值也覆盖。
    androidx.compose.runtime.LaunchedEffect(tab) {
        com.example.zhengdao.ui.browser.BrowserHolder.appTab = tab
    }

    // 切 Tab 保留滚动位置（K2）——把两个 tab 的 LazyListState 提到 HomeTabs 顶层。
    //
    // 之前 listState 在各 tab 内部用 rememberLazyListState() 创建：切走 tab 时整个 tab
    // 的 Composable 退出 Composition，state 跟着 destroy；切回时拿到的是"出厂态"。
    // （旧四 Tab 时期）用户实感：怡然翻到第 8 个 Agent，切抱朴再切回，又被甩到顶。
    // 注：怡然已在第二百五十批随终端拆走，这里只留作当年列表定位问题的由来。
    //
    // 提到外层后 state 跟 HomeTabs 同寿命；rememberLazyListState() 内部用 saver 走
    // rememberSaveable，顺带覆盖了"配置变更（旋转、深浅色）"也要保留位置。
    //
    // K1 双击滚顶：把这两个 state 通过 onTabDoubleTap lambda 注入底栏，双击触发
    // animateScrollToItem(0)。判定用的是"300ms 内再点同一个 Tab"（见
    // [lastTabClickAt] 与下面 NavigationBarItem 的 onClick），所以**只有点当前 Tab
    // 才会滚顶**；点别的 Tab 只是切 Tab，不动列表。
    val homeListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val baopuListState = androidx.compose.foundation.lazy.rememberLazyListState()

    // 玄览：外部打开请求的切 Tab 消费（§4.6，2026-10-14 第 ② 刀接线）。
    // TerminalActivity 点链接时置请求 + finish() 回主页；这里 ON_RESUME 时切到玄览，
    // pendingUrl 由 BrowserHolder 持有、BrowserScreen 组合时消费（不经过此层状态）。
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    // 玄览多标签：回前台的「恢复」不再挂在这里 —— 第一百七十二批 S4 起，
                    // 前台判据取**整个 App**（有任一 Activity started 即前台），
                    // 由 BrowserHolder.attachAppForegroundTracking 统一驱动 pauseAll/resumeAll。
                    // 原因：跳终端（独立 Activity）时本页也会 ON_PAUSE，改前那里无条件 pauseAll
                    // ⇒ 一进终端玄览所有标签当场降 WAIVED（L2「在终端/抱朴时页面要活着」破功）。
                    if (com.example.zhengdao.ui.browser.BrowserHolder.consumeTabRequest()
                    ) {
                        // 262：目标读旁路（同上——恢复请求可能指向玄览以外的页签）。
                        tab = com.example.zhengdao.ui.browser.BrowserHolder.requestedTabTarget()
                    }
                    // 抱朴快捷方式（刀 2 D 段第 1 条）：长按图标「备份原件」⇒ 回前台切到抱朴，
                    // 对话框由抱朴页组合时消费（请求是进程级的，冷/热启动都丢不了）。
                    // 这里只**看**不消费——真消费在 BaopuScreen（它才知道对话框该不该弹）。
                    if (com.example.zhengdao.ui.baopu.BaopuIntents.peekBackup()) {
                        tab = TabIndex.BAOPU
                    }
                    // 外部分享/深链（第八十三批 §B 88）：分屏/终端压在主页上时，系统分享
                    // 可能新建一个 !isTaskRoot 的主页副本再 finish()；请求由进程级单例带回来，
                    // 旧主页在这里恢复。同样只**看**不消费。
                    if (com.example.zhengdao.ui.baopu.BaopuIntents.peekPrompt() != null) {
                        tab = TabIndex.BAOPU
                    }
                    // 完成通知（第一百六十九批 §3）：点通知回到已存在的主页时只切 Tab，
                    // 真正的会话切换由抱朴页消费后调 controller.requestOpenSession。
                    if (com.example.zhengdao.ui.baopu.BaopuIntents.peekSession() != null) {
                        tab = TabIndex.BAOPU
                    }
                }
                // 退后台的「暂停/降级」不再挂在这里（第一百七十二批 S4）：
                // 本页 ON_PAUSE 既可能是真退后台、也可能是被终端独立 Activity 盖住，
                // 在这里判不出区别。改由 BrowserHolder 按「整个 App 还有没有 Activity started」
                // 统一决定 —— 只有真的一个都不剩（或只剩后台）时才 pauseAll。
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 外部分享/深链（第八十三批 §B 88）：热启动时 onNewIntent 落在**已在前台**的
    // MainActivity 上，不会触发 ON_RESUME ⇒ 必须直接观察进程级请求状态来切 Tab。
    // 只切 Tab，不消费：真消费在输入框（BaopuComposer），它才知道怎么合并草稿。
    val incomingPrompt by com.example.zhengdao.ui.baopu.BaopuIntents.promptRequestedState
    androidx.compose.runtime.LaunchedEffect(incomingPrompt) {
        if (incomingPrompt != null) tab = TabIndex.BAOPU
    }

    // 完成通知同理：热启动落在已在前台的主页上不触发 ON_RESUME ⇒ 直接观察请求状态。
    val incomingSession by com.example.zhengdao.ui.baopu.BaopuIntents.sessionRequestedState
    androidx.compose.runtime.LaunchedEffect(incomingSession) {
        if (incomingSession != null) tab = TabIndex.BAOPU
    }

    // 历史会话库（第二百八十六批）：律令 Tab 的「抱朴设置」里点「历史会话」时挂的请求。
    // 这一页必须切到抱朴才会被消费（Dialog 状态在抱朴页里），与上面两条同一套路。
    val incomingSessionLibrary by com.example.zhengdao.ui.baopu.BaopuIntents.sessionLibraryRequestedState
    androidx.compose.runtime.LaunchedEffect(incomingSessionLibrary) {
        if (incomingSessionLibrary) tab = TabIndex.BAOPU
    }

    // K2 的另外两个伴随量（baopuFollow / baopuPositionedSession）2026-10-16 随旧抱朴页
    // 一并退役：旧 UI 壳已删，刀 1 的新页面自己管「是否跟随最新」与「定位过哪个会话」。
    val scope = androidx.compose.runtime.rememberCoroutineScope { CoroutineCrashHandler }

    // 746：读自适应壳暴露的档位，仅用于给编辑器加宽度上限（expanded 更宽）；不参与任何业务状态。
    val adaptiveCfg = com.example.zhengdao.ui.adaptive.LocalLayoutConfig.current
    val editorMax = adaptiveCfg.editorMaxWidthDp.dp

    // K1（双击 Tab 滚顶）：在 HomeTabs 顶层记"上一次点同一个 Tab 的时间"。
    // 300ms 内再次点同一 Tab → 视为双击 → animateScrollToItem(0)。
    // 玄览 / 律令没 listState（页面区不是列表 / 设置页），双击分支对它 no-op。
    //
    // 为什么不在 Composable 内做手势检测（detectTapGestures onDoubleTap）：
    //   NavigationBarItem 已自带 onClick 包了 clickable，叠加 pointerInput 会与 clickable
    //   抢事件，得自己处理 tap/doubleTap 互斥。这里走"时间窗口判定"逻辑等价（300ms
    //   是 Material Design 文档里 Tap-Double 区分的推荐值），代码少一半。
    // 2026-10-10 改：iOS Tab 标签 = 10sp Medium（iOS HIG 文档值）。
    // 不走 MaterialTheme.typography.labelSmall：PluginsScreen.kt:133 把它当 13sp
    // 副标题用，全局改会破坏既有视觉。本次只在 HomeTabs 局部用。
    val tabLabelStyle = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.12.sp,
    )

    val lastTabClickAt = androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    val now = { android.os.SystemClock.uptimeMillis() }

    fun animateToTop(target: Int) {
        when (target) {
            TabIndex.BAOPU -> scope.launch { baopuListState.animateScrollToItem(0) }
            // 玄览：页面区不是列表，同样 no-op；律令：设置页不是列表，同样 no-op。
            // （逍遥已在第二百五十批随终端拆走，不再是底栏 Tab。）
        }
    }

    fun onTabClicked(target: Int) {
        if (TabClickRules.isDoubleTap(tab, target, now(), lastTabClickAt.longValue)) {
            animateToTop(target)
            lastTabClickAt.longValue = 0L
            return
        }
        lastTabClickAt.longValue = now()
        when (target) {
            TabIndex.BAOPU -> { tab = TabIndex.BAOPU }
            TabIndex.SETTINGS -> { tab = TabIndex.SETTINGS }
            TabIndex.BROWSER -> { tab = TabIndex.BROWSER }
        }
    }

    Scaffold(
        bottomBar = {
            // 746：compact 用底栏；宽屏收起底栏，改由内容区左侧 rail 承载（双栏）。
            // 导航本身不持有用户状态（tab 在顶部 rememberSaveable）⇒ 档位切换不丢状态。
            if (adaptiveCfg.navigation == com.example.zhengdao.ui.adaptive.NavigationStyle.BOTTOM) {
                HomeBottomBar(tab = tab, onTabClicked = ::onTabClicked, tabLabelStyle = tabLabelStyle)
            }
        },
    ) { padding ->
        androidx.compose.foundation.layout.Row {
            // 746：宽屏（medium/expanded）左侧 rail 与内容并排＝双栏；compact 无 rail＝单栏。
            if (adaptiveCfg.navigation == com.example.zhengdao.ui.adaptive.NavigationStyle.RAIL) {
                com.example.zhengdao.ui.adaptive.AdaptiveHomeRail(
                    selectedTab = tab,
                    onTabClick = ::onTabClicked,
                    baoPuTab = TabIndex.BAOPU,
                    browserTab = TabIndex.BROWSER,
                    settingsTab = TabIndex.SETTINGS,
                )
            }
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                // Scaffold **不消费** window insets —— 见 material3 Scaffold.kt 的 KDoc：
                //   "The lambda receives a PaddingValues that should be applied to the content root
                //    via Modifier.padding and Modifier.consumeWindowInsets"。
                // 只 padding 不 consume 的后果：内部任何 statusBarsPadding() / navigationBarsPadding()
                // 都会把状态栏 / 导航条再垫一次（顶层内容整体下移、底部多出一条空档）。
                // 抱朴 Tab 的固定顶栏与输入框正是这种情况，故在此声明「系统栏内边距已由本层应用」。
                // ⚠️ IME inset 不在 contentWindowInsets 内，imePadding() 不受影响，键盘避让照常。
                .consumeWindowInsets(padding),
            color = MaterialTheme.colorScheme.background,
        ) {
            // 分支按 TabIndex 语义（抱朴 / 玄览 / 律令）。
            when (tab) {
                // 抱朴：刀 1 起是真页面（自研 agent：状态机 + 守卫管线 + 两个读工具）。
                // 旧线（opencode serve）史见 docs/ERRATA.md E-140；占位页 BaopuRebuilding 已于第六十二批删除。
                // 第二百八十六批：`onExit` 形参已删 —— 它自始没有调用点（抱朴页从不主动切 Tab），
                // 原注释「onExit 仍落怡然」也跟着删了：怡然已在第二百五十批随终端拆走，这句早已不成立。
                TabIndex.BAOPU -> com.example.zhengdao.ui.baopu.BaopuScreen(
                    controller = chatController,
                    channelEpoch = channelEpoch,
                    onChannelChanged = { channelEpoch++ },
                    openDecisionCenter = openDecisionOnBaopu,
                    onDecisionCenterOpened = { openDecisionOnBaopu = false },
                    // 746：compact 用原 Modifier（手机布局零变化）；宽屏给编辑器上限并居中，
                    // 避免行宽过长。只改外层 widthIn，不碰 BaopuScreen 内部任何状态。
                    modifier = if (adaptiveCfg.widthClass == com.example.zhengdao.ui.adaptive.WidthSizeClass.COMPACT) {
                        Modifier
                    } else {
                        Modifier.widthIn(max = editorMax).wrapContentWidth(Alignment.CenterHorizontally)
                    },
                )
                // 律令（第二百五十批）：设置页。逍遥原在这里的终端回程落点已随终端拆走。
                TabIndex.SETTINGS -> com.example.zhengdao.ui.SettingsScreen()
                // 玄览：浏览器（用户模式 MVP，阶段 1）。WebView 实例由 BrowserHolder
                // 跨 Tab 保活；外部打开入口（终端链接点击等）走 BrowserHolder.pendingUrl
                // + 上面 ON_RESUME 的切 Tab 消费（§4.6，第 ② 刀接线）。
                TabIndex.BROWSER -> com.example.zhengdao.ui.browser.BrowserScreen(
                    controller = chatController,
                    // 623：胶囊里那行「去决策中心」——先切 Tab，抱朴页读到请求就开屏（不新造路由）。
                    onOpenDecisionCenter = {
                        openDecisionOnBaopu = true
                        tab = TabIndex.BAOPU
                    },
                )
                else -> {}
            }
        }
        }
    }
}


/** 746：compact 档底栏导航（从 HomeTabs 原样提取；不含任何状态）。 */
@Composable
private fun HomeBottomBar(
    tab: Int,
    onTabClicked: (Int) -> Unit,
    tabLabelStyle: TextStyle,
) {
        Column {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            NavigationBar(
                modifier = Modifier.height(56.dp),
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                // 选中＝systemBlue 图标/文字 + 淡蓝胶囊；未选中＝次要文字色
                val tabColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                NavigationBarItem(
                    selected = tab == TabIndex.BAOPU,
                    // 抱朴 = Compose 原生对话页（旧的内嵌终端视图已随第四刀删除）
                    //（不经过 PRoot；XDG 独立 = /data/data/证道/files/taiji/）
                    // K1：双击 = 滚顶（见 HomeTabs 顶部的 lastTabClickAt 注释）。
                    onClick = { onTabClicked(TabIndex.BAOPU) },
                    icon = { BaoPuIcon(tab == TabIndex.BAOPU) },
                    label = { Text(stringResource(R.string.nav_taiji), style = tabLabelStyle) },
                    colors = tabColors,
                )
                NavigationBarItem(
                    selected = tab == TabIndex.BROWSER,
                    // 玄览（期望）：浏览器。现居第 2 位（第二百五十批三 Tab：抱朴 / 玄览 / 律令）。
                    // 页面区不是列表，双击滚顶 no-op（animateToTop 的 when 不含它）。
                    onClick = { onTabClicked(TabIndex.BROWSER) },
                    icon = { XuanLanIcon(tab == TabIndex.BROWSER) },
                    label = { Text(stringResource(R.string.nav_browser), style = tabLabelStyle) },
                    colors = tabColors,
                )
                NavigationBarItem(
                    selected = tab == TabIndex.SETTINGS,
                    // 律令（第二百五十批）：设置进底栏。以前设置是首页右上角的一个按钮，
                    // 首页随终端删掉之后，设置需要一个固定入口。
                    onClick = { onTabClicked(TabIndex.SETTINGS) },
                    icon = { SettingsIcon(tint = tabIconColor(tab == TabIndex.SETTINGS)) },
                    label = { Text(stringResource(R.string.nav_settings), style = tabLabelStyle) },
                    colors = tabColors,
                )
            }
        }
}

// 第二百五十批：`openZhengdaoTerminal` 一并删除 —— 主 APP 不给终端任何入口（不提、不跳、不检测）。

// 第二百五十批：`TerminalTabEmptyState`（逍遥 Tab 的空态/入口页）随三 Tab 改造删除 ——
// 底栏已经没有逍遥这一格，本仓也不再提终端。

// ── 底部 Tab 自绘图标：四枚一套（Compose Path，零第三方素材）──
//
// 为什么整组重绘（2026-10-16，与四 Tab 改名同批）：
//   旧四枚是给旧 Tab 名画的（抱朴 / 逍遥 / 怡然 / 玄览），四 Tab 时期的 Tab 名已定稿为祝福名
//   （抱朴 / 逍遥 / 玄览 / 怡然），图形跟着改名，一套旧稿整组退役
//   （注：第二百五十批已收三 Tab，逍遥 / 怡然已随终端拆走，两枚图标仅留作历史设计）：
//   · 旧抱朴在真机上是一片"叶子/旗子"——根因是 S 分界用 close() 直线拉回形成月牙；
//   · 旧月洞门（逍遥）、圆腹鼎（怡然）随旧 Tab 名退出；
//   · 旧杏眼在 26dp 下读成"鱼"（上下弧太尖），换成明潭（环 + 偏心瞳）。
//   旧稿全文留痕在 `证道设计报告/`（三件：AI 提示词 / 新设计.kt / 新设计稿.html）。
//
// 四枚（四 Tab 时期的设计；现底栏只用抱朴 / 玄览 / 律令三枚）的剪影分工
// （一眼分得开，才有资格占底栏）：竖（芽）/ 横（流云）/ 圆（明潭）/ 舟（扁舟）。
// 全套设计语言（四枚必须像同一个人画的）：
//   · 画布 26dp，光学框 20dp（四边各留 ~3dp 呼吸，Tab 图标不做满框）
//   · 描边 1.9f + 圆头 + 圆角连接（StrokeCap.Round / StrokeJoin.Round），四枚共用 tabStroke()
//   · 每枚 ≤ 3 笔（旧版 4~7 笔，26dp 里挤成一团）
//   · 只在"点睛"处用实心（芽的叶、明潭的瞳），其余一律描边——26dp 下不糊
/** 图标画布边长（dp）。 */
private const val TAB_ICON_DP = 26

/** 统一描边宽度（px）。26dp @560dpi ≈ 91px，1.9f 约等于 2dp，不粗不细。 */
private const val TAB_STROKE = 1.9f

/** 统一取色：选中＝主色（systemBlue），未选中＝次要文字色。 */
@Composable
private fun tabIconColor(selected: Boolean) =
    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

/**
 * 2026-10-11 加：Tab 图标的选中态弹动（iOS SF Symbols 变体切换的观感）。
 *
 * 选中＝弹到 1.0，未选中＝收在 0.86 —— 切换时 spring 过渡，
 * 缩略比里插一段 overshoot（≈8%），像"啪地弹到位"。
 *
 * ⚠️ 为什么改 scale 而不是改 Canvas 内的几何：
 *   26dp 图标里任何几何改动都要重算 Path；scale 是**整块缩放**，
 *   四个图标的绘制代码一行不动，也不破坏 TAB_ICON_DP 的光学框契约
 *   （呼吸留白等比缩放，视觉上仍是同一套设计语言）。
 *
 * ⚠️ 为什么不做「页面内容 Crossfade 转场」：
 *   淡出需要新旧两页在过渡期**同时存在**，而 tab=0 的抱朴页（清场前是 `BaopuScreen`）
 *   会在 LaunchedEffect 里开一条 SSE 长连接 —— 重叠 160ms 就是**同时两条连接**，
 *   且滚动/会话定位状态在过渡中途会被读两次。图标动效没有这个副作用。
 */
@Composable
private fun tabIconScale(selected: Boolean): Float {
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (selected) 1f else 0.86f,
        animationSpec = androidx.compose.animation.core.spring<Float>(
            dampingRatio = 0.55f,
            stiffness = 420f,
        ),
        label = "tab-icon-scale",
    )
    return scale
}

/** 统一描边样式（圆头圆角）——四个图标共用，保证线感一致。 */
private fun tabStroke() = Stroke(
    width = TAB_STROKE,
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
)

/**
 * 一片叶子（实心梭形）：叶柄在 [ax, ay]，叶尖在 [tx, ty]，[b] 是鼓度（法向偏移，符号决定往哪边鼓）。
 *
 * 两段三次贝塞尔首尾相接：去程往 +法向鼓 b，回程往 −法向鼓 b，闭合后是一条对称梭形。
 * 控制点取在 0.33 / 0.67 —— 根部钝、尖端利，比正圆更像叶子（26dp 下这一口气很关键）。
 * 法向 = 叶轴转 90°，所以同一组参数翻个符号就是镜像叶。
 */
private fun leafPath(w: Float, h: Float, ax: Float, ay: Float, tx: Float, ty: Float, b: Float): Path {
    val dx = tx - ax
    val dy = ty - ay
    val len = kotlin.math.sqrt(dx * dx + dy * dy)
    val nx = -dy / len
    val ny = dx / len
    val off = b * w
    return Path().apply {
        moveTo(w * ax, h * ay)
        cubicTo(
            w * (ax + dx * 0.33f) + nx * off, h * (ay + dy * 0.33f) + ny * off,
            w * (ax + dx * 0.67f) + nx * off, h * (ay + dy * 0.67f) + ny * off,
            w * tx, h * ty,
        )
        cubicTo(
            w * (ax + dx * 0.67f) - nx * off, h * (ay + dy * 0.67f) - ny * off,
            w * (ax + dx * 0.33f) - nx * off, h * (ay + dy * 0.33f) - ny * off,
            w * ax, h * ay,
        )
        close()
    }
}

/**
 * 抱朴：一株破土的芽（茎 = 生长，两片实心叶 = 未雕之朴）。
 *
 * 2026-10-16 定稿（用户逐枚拍板，S1「错开」）：四枚图标里唯一的**竖向**剪影 ——
 * 与逍遥的横流云、玄览的圆、怡然的舟互不撞车（逍遥 / 怡然已在第二百五十批随终端拆走）。叶走**实心**（26dp 下描边叶
 * 会读成蜻蜓），茎仍用统一描边 tabStroke()，与其余三枚是同一支笔。
 */
@Composable
fun BaoPuIcon(selected: Boolean) {
    val color = tabIconColor(selected)
    val scale = tabIconScale(selected)
    Canvas(modifier = Modifier.size(TAB_ICON_DP.dp).graphicsLayer { this.scaleX = scale; scaleY = scale }) {
        val stroke = tabStroke()
        val w = size.width
        val h = size.height

        // 叶先画（茎随后压上去，接缝干净）
        drawPath(leafPath(w, h, 0.50f, 0.62f, 0.18f, 0.32f, 0.095f), color)
        drawPath(leafPath(w, h, 0.50f, 0.46f, 0.82f, 0.16f, -0.095f), color)

        // 茎：一道微弯的有机曲线（先左倾再回正，避免读成"旗杆"）
        val stem = Path().apply {
            moveTo(w * 0.50f, h * 0.95f)
            cubicTo(w * 0.44f, h * 0.74f, w * 0.56f, h * 0.56f, w * 0.50f, h * 0.30f)
        }
        drawPath(stem, color, style = stroke)
    }
}

/**
 * 逍遥：一笔流云（主流云 + 上方一短横远云）。
 * 第二百五十批已收三 Tab：逍遥随终端拆走，现底栏不再使用此图标（代码仅留作历史）。
 *
 * 《逍遥游》"乘云气，御飞龙"。长身微弧一笔，右端向上卷成云头；
 * 全套图标里唯一的**横向流动**形，与抱朴的"竖静"相对。2 笔。
 * 云头 = 圆心 (0.78, 0.48)、r 0.13 的圆弧，从下端起逆时针 300°，
 * 开口朝左下 —— 缺口的角度是这朵云好不好认的关键，别随手改。
 */
@Composable
fun XiaoYaoIcon(selected: Boolean) {
    val color = tabIconColor(selected)
    val scale = tabIconScale(selected)
    Canvas(modifier = Modifier.size(TAB_ICON_DP.dp).graphicsLayer { this.scaleX = scale; scaleY = scale }) {
        val stroke = tabStroke()
        val w = size.width
        val h = size.height

        val cloud = Path().apply {
            moveTo(w * 0.12f, h * 0.64f)
            cubicTo(w * 0.32f, h * 0.59f, w * 0.56f, h * 0.67f, w * 0.78f, h * 0.61f)
            arcTo(
                Rect(w * 0.65f, h * 0.35f, w * 0.91f, h * 0.61f),
                startAngleDegrees = 90f,
                sweepAngleDegrees = -300f,
                forceMoveTo = false,
            )
        }
        drawPath(cloud, color, style = stroke)

        // 远云（一短横，拉开层次）
        drawLine(color, Offset(w * 0.26f, h * 0.34f), Offset(w * 0.54f, h * 0.34f), stroke.width, StrokeCap.Round)
    }
}

/**
 * 怡然：一叶扁舟（船体一笔 + 桅杆 + 三角帆）。
 * 第二百五十批已收三 Tab：怡然随终端拆走，现底栏不再使用此图标（代码仅留作历史）。
 *
 * 《赤壁赋》"驾一叶之扁舟，举匏樽以相属"——怡然自得之形。
 * 船底一笔（左舷起、底部鼓、右舷收、回起点闭合＝甲板一条直线），
 * 桅杆穿过帆压到船体，帆是三角（竖直左缘与桅杆同线）。3 笔，
 * 四枚里唯一的"载具"剪影。用户 2026-10-16 定稿（Y2 一叶扁舟）。
 */
@Composable
fun YiRanIcon(selected: Boolean) {
    val color = tabIconColor(selected)
    val scale = tabIconScale(selected)
    Canvas(modifier = Modifier.size(TAB_ICON_DP.dp).graphicsLayer { this.scaleX = scale; scaleY = scale }) {
        val stroke = tabStroke()
        val w = size.width
        val h = size.height

        // 船体（闭合 = 甲板）
        val hull = Path().apply {
            moveTo(w * 0.08f, h * 0.64f)
            cubicTo(w * 0.26f, h * 0.90f, w * 0.74f, h * 0.90f, w * 0.92f, h * 0.64f)
            close()
        }
        drawPath(hull, color, style = stroke)

        // 桅杆（从帆顶压进船体）
        drawLine(color, Offset(w * 0.33f, h * 0.12f), Offset(w * 0.33f, h * 0.78f), stroke.width, StrokeCap.Round)

        // 帆（三角）
        val sail = Path().apply {
            moveTo(w * 0.33f, h * 0.14f)
            lineTo(w * 0.76f, h * 0.58f)
            lineTo(w * 0.33f, h * 0.58f)
            close()
        }
        drawPath(sail, color, style = stroke)
    }
}

/**
 * 玄览：明潭（描边环 + 偏心实心瞳）。
 *
 * "涤除玄览"——玄览即深观。旧的杏眼在 26dp 下读成"鱼"（上下弧太尖）；
 * 改为偏心瞳落在环里：偏心给出"注视的方向"，环给出"潭"的静。2 笔。
 * 用户 2026-10-16 在 6 个候选里拍板本方案（团镜/提梁镜/竖瞳均因小尺寸
 * 误读被否，见设计报告）。函数名未变，是"换体不换名"。
 */
@Composable
fun XuanLanIcon(selected: Boolean) {
    val color = tabIconColor(selected)
    val scale = tabIconScale(selected)
    Canvas(modifier = Modifier.size(TAB_ICON_DP.dp).graphicsLayer { this.scaleX = scale; scaleY = scale }) {
        val w = size.width
        val h = size.height

        // 环（潭）
        drawCircle(color = color, radius = w * 0.335f, center = Offset(w * 0.50f, h * 0.50f), style = tabStroke())
        // 瞳（偏心 = 有神）
        drawCircle(color = color, radius = w * 0.115f, center = Offset(w * 0.44f, h * 0.44f))
    }
}

/**
 * 返回箭头（‹）：设置页顶栏用。与底部 Tab 图标同一套笔（圆头圆角 + 1.9f 描边）。
 * 取代原先的"←"文本箭头——字符箭头在 16sp 下是一根细长斜线，与自绘图标不同路。
 */
@Composable
fun BackChevron(tint: Color, side: Dp = 13.dp) {
    Canvas(modifier = Modifier.size(side)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.66f, h * 0.12f)
            lineTo(w * 0.28f, h * 0.50f)
            lineTo(w * 0.66f, h * 0.88f)
        }
        drawPath(
            path,
            tint,
            style = Stroke(width = TAB_STROKE * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * 右箭头（›）：设置行行尾用。与 [BackChevron] 同一套笔（圆头圆角 + 1.9f 描边）。
 * 2026-10-12 取代设置行里的 "›" 文本字符——字符箭头各机型字体渲染不一
 * （胖瘦高低没个准），与全套自绘图标不同路（走查报告 §五）。
 */
@Composable
fun ChevronRight(tint: Color, side: Dp = 13.dp) {
    Canvas(modifier = Modifier.size(side)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.34f, h * 0.12f)
            lineTo(w * 0.72f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.88f)
        }
        drawPath(
            path,
            tint,
            style = Stroke(width = TAB_STROKE * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * 设置入口图标（滑杆，sliders/tune）：三条横轨 + 各一个圆点。
 *
 * 为什么不是齿轮：17dp 的尺寸下，齿轮只能画成"细圆 + 一圈放射线"，
 * 真机截图里无论齿长齿短都读成太阳／花（试过两版参数都一样），
 * 而"设置"两个字就在旁边，不需要一个会被误读的图形去抢戏。
 * 滑杆是通用的设置符号，横向线条也与底部三个道家图标同一套笔法。
 */
@Composable
fun SettingsIcon(tint: Color, side: Dp = 17.dp) {
    Canvas(modifier = Modifier.size(side)) {
        val w = size.width
        val h = size.height
        val rail = Stroke(width = TAB_STROKE * 0.85f, cap = StrokeCap.Round)
        // 三条轨道 + 圆点错位分布，一眼能看出是"可调的"
        val rails = listOf(
            h * 0.24f to w * 0.68f,
            h * 0.50f to w * 0.34f,
            h * 0.76f to w * 0.58f,
        )
        rails.forEach { (y, knobX) ->
            drawLine(
                color = tint,
                start = Offset(w * 0.12f, y),
                end = Offset(w * 0.88f, y),
                strokeWidth = rail.width,
                cap = StrokeCap.Round,
            )
            drawCircle(color = tint, radius = w * 0.09f, center = Offset(knobX, y))
        }
    }
}
