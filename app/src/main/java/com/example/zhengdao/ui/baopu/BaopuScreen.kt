// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第九批 §4.3（BaopuScreen：真页面根——会话区＋消息流＋输入区＋状态条
// ＋中断提示；提示词小框＋右上角复制＝复用 ui/baopu/CopyBox.kt）+ §4.4
// （MainActivity 的 TabIndex.BAOPU 支由占位页改指本页）。
// 刀 1 补丁：页顶加「换通道」入口（弹 BaopuChannelSheet）；保存后重建控制器
// （控制器构造期持引擎，而 provider 是引擎的构造期注入 ⇒ 换通道必须换引擎）。
// 刀 3（2026-10-17）：顶条瘦身——「章节抽取／备份原件／换通道」三个文字按钮收进左侧抽屉
// （BaopuDrawer），首屏只留 ☰／状态／＋ 四件。口径来自用户：「不常用的设置归到抱朴的设置抽屉里，
// 满屏幕都是按钮和按键，手机本来屏幕就小」。
package com.example.zhengdao.ui.baopu

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.BaopuWorkspace
import com.example.zhengdao.baopu.ModelCatalogCache
import com.example.zhengdao.baopu.ModelLabelAssets
import com.example.zhengdao.baopu.ModelPickerRules
import com.example.zhengdao.baopu.Provider
import com.example.zhengdao.baopu.ProviderPrefs
import com.example.zhengdao.baopu.Providers
import com.example.zhengdao.baopu.TasteProfile
import com.example.zhengdao.baopu.authz.TaskGrantBoard
import com.example.zhengdao.baopu.TopBarSlot
import com.example.zhengdao.baopu.TopicFlowPhase
import com.example.zhengdao.baopu.TopicSuggest
import com.example.zhengdao.baopu.UsageCopy
import com.example.zhengdao.baopu.agent.RunState
import com.example.zhengdao.baopu.agent.startTaskGrant
import com.example.zhengdao.baopu.cards.CardLedger
import com.example.zhengdao.baopu.cards.CitationVerdict
import com.example.zhengdao.baopu.cards.OutputCards
import com.example.zhengdao.baopu.cards.OutputCitationSources
import com.example.zhengdao.baopu.cards.ResultCardBody
import com.example.zhengdao.baopu.cards.ResultCardLogistics
import com.example.zhengdao.baopu.cards.ResultCardRegistry
import com.example.zhengdao.baopu.cards.ResultCardState
import com.example.zhengdao.baopu.cards.ResultCards
import com.example.zhengdao.baopu.library.BackupRules
import com.example.zhengdao.baopu.shouldShowUsageNotice
import com.example.zhengdao.baopu.toggleTopBarExpanded
import com.example.zhengdao.baopu.topBarSlot
import com.example.zhengdao.baopu.usageNoticeBody
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.keepalive.CoroutineCrashHandler
import com.example.zhengdao.ui.WorkspaceFolderPicker
import com.example.zhengdao.ui.theme.zhengdaoErrorText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 第二百五十一批：原来这里有个 `openSettings(context)`（抽屉「资料库」行跳设置页，
// 250 之后那一路落到的是**已经没用的那个桥设置页**）。现在资料库有自己的页
// （KnowledgeLibraryScreen），这个跳转连同那个 Activity 一起退役。

/**
 * 抱朴页（刀 1 · B 段）：真身（占位页 BaopuRebuilding 已于第六十二批删除）。
 *
 * 结构（上→下）：☰ 顶条 → **通知位**（第六十三批：防丢顶条、会话头的中断＋续跑与引擎人话、
 * 自省便签、待办提示行、资料库结果一行——五条合成一条。同一时刻只显最高一档
 * （错误＞行动＞提示），其余折进「还有 N 条」，点开看全量）
 * → 提示词小框（可复制）→ 消息流（贴底跟随＋「⬇ 回到最新」浮标）→
 * **底部操作卡区（确认卡/问人卡/待过目记忆卡/记忆候选卡，第十八批-B 从列表上方挪来）**
 * → 输入区（composer）。压缩条这类纯展示行仍留在原处；
 * 卡片区与输入框之间还夹着抽屉/各类 Sheet（ModalNavigationDrawer 与弹层）。
 * 「提示词小框」的落地：展示**最近一条抱朴回复**的可复制小框（CopyBox）——
 * 用户把回复复制到别处用，是这一行设计的实际用途场景（报告里写明解释）。
 */
@Composable
internal fun BaopuScreen(
    controller: BaopuChatController,
    channelEpoch: Int,
    onChannelChanged: () -> Unit,
    openDecisionCenter: Boolean,
    onDecisionCenterOpened: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val res = LocalResources.current
    // 443：模型名表随包读一次装进纯函数层（读盘只在 ModelLabelAssets，判据层零 Android）。
    // 蓝总管验收接管（2026-11-04）：原写法 `remember(context) { install(context) }` 返回 Unit，
    // lint RememberReturnType 判 Error（全仓 lint 硬闸 0 错 0 警，本项目不许压制）。
    // 以「装好了」这个事实当返回值：语义不变（同一 context 只跑一次），lint 清。
    val labelsReady = remember(context) { ModelLabelAssets.install(context); true }
    // ── 第二百一十二批：答案浮卡（卡＝答案、正文＝详情）────────────────────────
    // 三态机与「不重查」全在 `ResultCards`／`ResultCardState`（纯函数，JVM 直测）；
    // 这一层只持有那一份内存状态，**不碰查询**。
    // 状态声明在这里而不是内容区：抽屉回调（查询面板的主入口）在抽屉作用域里，看不见内容区的变量。
    var resultCards by remember { mutableStateOf(ResultCardState()) }
    val resultCardZone = remember { java.util.TimeZone.getDefault() }
    // 模板注册表：一份缓存跟着抱朴页走；资产读法用闭包注入（Context 不进 object：lint StaticFieldLeak）
    val resultCardRegistry = remember {
        ResultCardRegistry { path ->
            runCatching {
                context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
            }.getOrNull()
        }
    }
    // 一次查询条件 → 卡 → 状态：两个入口（抽屉面板／通知位那句）共用这一段，
    // 免得「铺卡」这件事写两份、迟早两份行为。
    val pushResultCard: (com.example.zhengdao.baopu.logistics.QueryOutcome) -> Boolean = { outcome ->
        val card = ResultCardLogistics.cardOf(
            outcome = outcome,
            registry = resultCardRegistry,
            lookup = { key -> baopuCardString(key, res) },
            zone = resultCardZone,
        )
        if (card != null) {
            resultCards = ResultCards.push(resultCards, card)
            // 只记模板与行数，**不记任何字段值**（§2：姓名与手机号不进日志）
            // 547：查询卡与产出卡走同一行口径（有无依据=无 依据条数=0；尾段是 212 那行原话）。
            RunLog.log(CardLedger.line(CardLedger.Kind.QUERY, null, resultCards))
        }
        card != null
    }
    // 换通道 = 换引擎：控制器构造期持引擎（BaopuChatController），改 epoch 让它重建。
    // 第六百二十三批：控制器**上提到 MainActivity**（玄览的教学浮层要读同一条会话，同一实例），
    // 这里改为接参；epoch 与「换通道」回调也一并由宿主持有（定稿 §4.2）。
    // ── 第五百四十七批 · **产出卡**（写作／选题／做卡／小说正文等真产出）──────────
    // 产出类的唯一入场：控制器在收尾时发一条请求（本轮真写出过文本文件才有），这里
    // 经 `OutputCards.push` 过依据闸入卡区 —— 闸不过 ⇒ 一张卡都不加，只留一句人话。
    // 两类不混：查询卡（上面那条）照旧直推 ResultCards.push，不要求依据、不进这道闸。
    val produceOffer = controller.produceCardOffer
    LaunchedEffect(produceOffer) {
        val offer = produceOffer ?: return@LaunchedEffect
        controller.consumeProduceCardOffer(offer.id)
        val spec = resultCardRegistry.card(
            offer.templateId,
            offer.values,
            { key -> baopuCardString(key, res) },
            itemCount = offer.itemCount,
        )
        if (spec == null) {
            controller.noteProduceCardMissing()
            return@LaunchedEffect
        }
        val admission = OutputCards.push(
            resultCards,
            spec,
            offer.citations,
            OutputCitationSources.exists(offer.view),
            controller.citationGateMessages(),
        )
        resultCards = admission.state
        RunLog.log(CardLedger.line(CardLedger.Kind.PRODUCE, admission.verdict, resultCards))
        if (admission.verdict is CitationVerdict.Reject) {
            controller.noteProduceCardRejected(admission.verdict.detail)
        }
    }
    // 第一百三十一批：初值读进程级草稿——跳玄览会把本页整个带出组合，回来时
    // 「抽屉还在」这句话只有草稿能兑现（补充节 §三末句）。
    var showChannel by remember { mutableStateOf(ModelSheetDraft.showing) }
    // ── 第四百三十四批 · 顶栏「模型区」的两张弹层 ────────────────────────────
    // **一个值**管两张弹层（不是两个布尔）：`BaopuTopBarSheet` 里没有「都开着」这一项，
    // 所以「同一时刻只许开一个」由类型兜住——上一版截图两个同时展开，就是记成了两个布尔。
    var topSheet by remember { mutableStateOf(BaopuTopBarSheet.NONE) }
    // 徽标区点一条：只翻**当前通道选择位**，一个 Key 都不写（派工单：顶栏不许顺带改 key）。
    // apiKey 传空串＝"这把不加"（`ProviderPrefs.save` 明确空串不清池）；自定义三件原样带回，
    // 否则这一次点击就把设置页存好的 base/model 抹了（`save()` 对那两格是无条件覆盖）。
    val switchProviderFast: (String) -> Unit = { id ->
        val (customBase, customModel) = ProviderPrefs.storedCustom(context)
        BaopuRuntime.switchChannel(
            context, id, "", customBase, customModel, ProviderPrefs.storedCustomProtocol(context)
        )
        topSheet = BaopuTopBarSheet.NONE
        onChannelChanged() // 换引擎（provider 是构造期注入；旧引擎线程闲着无害）
    }
    // 模型名区点一条：预设落 `user_model_$id`（连同**那一刻清单里拿到的**元数据）；自定义落 `custom_model`。
    // 只写名字、留着**上一个模型**的窗口数＝假数据（ContextBudget 会照那个数裁上下文），
    // 所以清单里查得到就带上、查不到就 null ⇒ 上层按「未声明」走，与设置页同一口径。
    val switchModelFast: (String) -> Unit = { id ->
        val now = ProviderPrefs.current(context)
        if (now.id == ProviderPrefs.CHANNEL_CUSTOM) {
            val (customBase, _) = ProviderPrefs.storedCustom(context)
            BaopuRuntime.switchChannel(
                context, now.id, "", customBase, id, ProviderPrefs.storedCustomProtocol(context)
            )
        } else {
            val hit = ModelCatalogCache.cached(now.baseUrl, neverCache = now.builtinFree)
                .firstOrNull { entry -> entry.id == id }
            ProviderPrefs.saveModelOverride(
                context, now.id, ModelPickerRules.ModelOverride(id, hit?.contextWindow, hit?.maxOutput)
            )
        }
        topSheet = BaopuTopBarSheet.NONE
        onChannelChanged()
    }
    var showBackup by remember { mutableStateOf(false) }
    var showExtract by remember { mutableStateOf(false) }
    // 2026-10-23：小说工程的抽屉入口（之前只有工具、没有落点）。
    var showNovel by remember { mutableStateOf(false) }
    // 第二百八十六批（2026-10-30 用户裁定）：`showKnowledgeLibrary` 随「资料库」入口一起搬去律令；
    // 第六百七十四单（2026-11-16 用户裁定）：清单入口并入律令设置里那张同名卡，
    // `showMcp` 开关随抽屉入口一起删（入口搬走＝死代码，与 286 批同一口径；页面与路由都保留）。
    // 第四十批：长按用户消息 ⇒ 小菜单（编辑这条 / 复制）⇒ 编辑框。
    var menuMsg by remember { mutableStateOf<BaopuUiMessage?>(null) }
    var editMsg by remember { mutableStateOf<Pair<Long, String>?>(null) }
    // 第十八批 A 段：抽屉「抱朴设置」直达抱朴自己的设置页（页内全屏浮层，
    // 与章节抽取／备份／换通道同一模式）——不再去「终端与资料」大杂烩页。
    var showSettings by remember { mutableStateOf(false) }
    // 第二百八十六批：口味档案的 `showTaste` 随入口一起删 —— 它现在从律令「抱朴」组进
    // （SettingsScreen 原样调用 TasteSettingsScreen），抱朴页不再承载这一页。
    // 第一百零四批：决策中心（顶栏盾牌进的四页签浮层）
    var showDecisionCenter by remember { mutableStateOf(false) }
    // 623：玄览教学胶囊那行「还有 N 项等你决定 · 去决策中心」的唯一落点——
    // 宿主切到本页并置请求位，这里读到就开屏、开完清位（不新造路由，也不建进程级槽）。
    LaunchedEffect(openDecisionCenter) {
        if (openDecisionCenter) {
            showDecisionCenter = true
            onDecisionCenterOpened()
        }
    }
    // 第三百二十二批：治理中心（抽屉「定时任务」下面那一行进的只读浮层：读数／执行体／小黑板）。
    var showGovernanceCenter by remember { mutableStateOf(false) }
    // 第五百四十四批（第二段）：账本一行点「跳回原话」⇒ 记下目标，等消息刷回来再滚到那一条。
    // 为什么不在点击那一下直接滚：openSession 之后消息是异步读回来的（refresh 在协程里），
    // 此刻列表还是空的、滚不动；所以这里只记目标，滚动交给下面那个 LaunchedEffect。
    var pendingJump by remember { mutableStateOf<LedgerJump?>(null) }
    // 朗读（2026-10-18）：系统 TTS 跟着页面生命走 —— 离开抱朴页就 shutdown，不许后台接着念。
    // 引擎是异步就绪的，首次点击由 BaopuSpeaker 自己排队（见该类 KDoc 第 1 条）。
    val speaker = remember { BaopuSpeaker(context) }
    DisposableEffect(Unit) { onDispose { speaker.release() } }
    // 第二十批 §2.1.1：历史会话浮层（同一模式；抽屉「历史会话」进）。
    var showSessionLibrary by remember { mutableStateOf(false) }
    // 第二百零五批：技能列表页（抽屉「技能」进；三组＋反思器候选卡的壳）。
    var showSkillLibrary by remember { mutableStateOf(false) }
    // 1315：点文件夹行／按「圆里加号」都落到这一张「切换工作区」页上——
    // 页里写清「当前工作区 X → 切到 Y」，人按了才切（不是点一下名字就把人挪走）。
    var switchTarget by remember { mutableStateOf<DrawerWorkspaceNode?>(null) }
    // 「工作区」标题右侧的 ＋：选一个文件夹加进来（落点与设置页那张卡同一套选择器）。
    var addWorkspaceOpen by remember { mutableStateOf(false) }
    // 长按／右滑会话行 ⇒ 菜单（1315：不再是"长按＝直接删"）
    var menuRow by remember { mutableStateOf<DrawerSessionRow?>(null) }
    var menuRowWs by remember { mutableStateOf("") }
    // 菜单里选「重命名」⇒ 这一个对话框
    var renameRow by remember { mutableStateOf<DrawerSessionRow?>(null) }
    // 菜单里选「移到回收站」⇒ 原来那张删除确认卡（破坏性动作仍要二次确认）
    var deleteRow by remember { mutableStateOf<DrawerSessionRow?>(null) }
    // 2026-10-19：确认框要写清工作区名（行上不带分组键，W4）
    var deleteRowWs by remember { mutableStateOf("") }
    // 刀 3：抽屉。宽度按屏宽算（窄屏 80%，宽屏封顶 300dp），点遮罩／返回键都能关。
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    // 134 批 lint(ConfigurationScreenWidthHeight)：屏宽改从窗口容器尺寸取（LocalWindowInfo），
    // 不再读 Configuration.screenWidthDp —— 后者在多窗口/折叠屏下不随窗口变化。
    // 手机单窗口下两者数值相同，抽屉宽度不变。
    val windowWidthDp = with(LocalDensity.current) {
        (LocalWindowInfo.current.containerSize.width / density).toInt()
    }
    val drawerWidth = drawerWidthDp(windowWidthDp).dp
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    // 设置浮层开着的返回键语义：先关浮层（注册在抽屉的后面 ⇒ 两者同时可用时它优先）。
    BackHandler(enabled = showSettings) { showSettings = false }
    // 第一百零四批：决策中心浮层的返回键（Dialog 自己也会收，这里与设置同口径）。
    BackHandler(enabled = showDecisionCenter) { showDecisionCenter = false }
    // 第三百二十二批：治理中心同口径（Dialog 自己也会收，与设置浮层一致）。
    BackHandler(enabled = showGovernanceCenter) { showGovernanceCenter = false }
    // 会话库浮层同口径（第二十批）。
    BackHandler(enabled = showSessionLibrary) { showSessionLibrary = false }

    // ── 第二十九批：抽屉顶部＝工作区树 ────────────────────────────────────
    // 判据（分组、末级名、相对时间、高亮）全在 BaopuSessionTree 的纯函数里，这里只做四件事：
    // ① 开抽屉那一刻读一次会话库（与会话库浮层同一个 loadSessionLibrary，不另开口径）；
    // ② 把当前工作区（BaopuWorkspace.hostDir）与它的状态（正常／私有／未授权）交进纯函数；
    // ③ 点文件夹行的两个落点接上：临时提示（Toast，飘完就没＝A5 的"不许常驻"）＋设置页「工作区」卡；
    // ④ 点会话行走 controller.requestOpenSession——撞上单活跃门由下面那张确认卡问人（不许自动停）。
    var drawerTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(drawerState.isOpen) { if (drawerState.isOpen) drawerTick++ }
    val wsPrivateLabel = stringResource(R.string.baopu_drawer_ws_private)
    val wsUnauthorizedLabel = stringResource(R.string.baopu_drawer_ws_unauthorized)
    val wsUnknownLabel = stringResource(R.string.baopu_drawer_ws_unknown)
    val unnamedSessionLabel = stringResource(R.string.baopu_session_unnamed)
    val timeTemplates = RelativeTemplates(
        justNow = stringResource(R.string.baopu_drawer_time_just_now),
        minutes = stringResource(R.string.baopu_drawer_time_minutes),
        hours = stringResource(R.string.baopu_drawer_time_hours),
        days = stringResource(R.string.baopu_drawer_time_days),
        months = stringResource(R.string.baopu_drawer_time_months),
    )
    // drawerTick==0 ⇒ 一颗都没读：没开过抽屉就不该为它跑一条 SELECT。
    //
    // 第二百六十四批（A-P2-3 的同族，真机 StrictMode 抓到的）：这段的键是 `drawerTick`，
    // 每拉一次抽屉都要 `BaopuWorkspace.hostDir`（mkdirs＋isDirectory）＋
    // `controller.loadSessionLibrary`（一条 SELECT）——原先是组合期同步跑，
    // 真机 3 条、每条 317~436ms，全压在主线程上（抽屉"一开就卡"的另一半在这里）。
    // 现在整块挪到 IO；重读时**保留旧树**（只有第一次才是空），首帧由 `workspaceLoading`
    // 画「读取中…」，不把「还没读到」画成「没有工作区」。
    var drawerNodes by remember { mutableStateOf<List<DrawerWorkspaceNode>>(emptyList()) }
    var drawerTreeLoading by remember { mutableStateOf(false) }
    LaunchedEffect(
        drawerTick,
        controller.sessionId,
        timeTemplates,
        wsPrivateLabel,
        wsUnauthorizedLabel,
        wsUnknownLabel,
        unnamedSessionLabel,
    ) {
        if (drawerTick == 0) {
            drawerNodes = emptyList()
            drawerTreeLoading = false
        } else {
            drawerTreeLoading = true
            drawerNodes = withContext(Dispatchers.IO) {
                val host = BaopuWorkspace.hostDir(context)
                val wsState = workspaceStateOf(
                    BaopuWorkspace.storageGranted(context),
                    BaopuWorkspace.isPrivate(context),
                )
                buildWorkspaceTree(
                    entries = controller.loadSessionLibrary(),
                    currentHostPath = host.absolutePath,
                    currentLabel = workspaceFolderLabel(
                        host.absolutePath,
                        wsState,
                        wsPrivateLabel,
                        wsUnauthorizedLabel,
                    ),
                    currentState = wsState,
                    unknownLabel = wsUnknownLabel,
                    unknownPath = BaopuWorkspace.defaultDir().absolutePath,
                    currentSessionId = controller.sessionId,
                    now = System.currentTimeMillis(),
                    templates = timeTemplates,
                    fallbackTitle = unnamedSessionLabel,
                    declaredPath = BaopuWorkspace.declaredPath(context),
                )
            }
            drawerTreeLoading = false
        }
    }
    val showWorkspacePath: (String) -> Unit = { path ->
        Toast.makeText(context, path, Toast.LENGTH_SHORT).show()
    }

    // ── 1339（1315·补）：上一个工作区（「切回 X」那一行的读数）────────────────────
    // 与树同一节拍：每拉开一次抽屉重读一次（E-163 同款：抽屉内容常驻组合，不重读就永远是旧值）。
    // 目录在不在**必须在 IO 上问**（一次 stat），组合期同步 stat 会重演 264 批那条主线程卡顿。
    var prevWs by remember { mutableStateOf<PrevWorkspaceView?>(null) }
    // 私有根也在这一趟 IO 里读：它是"上一个就是 App 私有"的判据，组合期不碰 getExternalFilesDir。
    var privateRootPath by remember { mutableStateOf("") }
    LaunchedEffect(drawerTick) {
        if (drawerTick == 0) {
            prevWs = null
        } else {
            val read = withContext(Dispatchers.IO) {
                val root = BaopuWorkspace.privateDir(context).absolutePath
                val path = BaopuWorkspace.previousPath(context)
                root to if (path.isNullOrBlank()) null else PrevWorkspaceView(
                    path = path,
                    exists = java.io.File(path).isDirectory,
                )
            }
            privateRootPath = read.first
            prevWs = read.second
        }
    }
    // 判据 R1／R3／R5 的本体在纯函数里（previousWorkspaceRow）：没记录／就是当前／目录没了三种情况
    // 在这里就已经分好，抽屉只负责画（不然"该不该给按钮"会散成两处判据）。
    val prevRow = previousWorkspaceRow(
        prevPath = prevWs?.path,
        exists = prevWs?.exists == true,
        currentPath = drawerNodes.firstOrNull { it.isCurrent }?.fullPath.orEmpty(),
        privatePath = privateRootPath,
        backTemplate = stringResource(R.string.baopu_prev_ws_back),
        privateLabel = wsPrivateLabel,
    )

    // 引擎事件驱动刷新已由 controller 内部做；这里补一个前台可见时的兜底刷新
    // （进程被杀后重进：库里有中断标记，controller 构造时 refresh 已读一次）。
    LaunchedEffect(channelEpoch) { controller.refresh() }

    // 长按图标快捷方式（D 段第 1 条）：MainActivity 把请求塞进 BaopuIntents，
    // 这一页组合时消费——冷启动（捷径直接拉起 App）与热启动（App 已在栈里）都通。
    val shortcutBackup by BaopuIntents.backupRequestedState
    LaunchedEffect(shortcutBackup) {
        if (shortcutBackup) {
            showBackup = true
            BaopuIntents.consumeBackup()
        }
    }

    // 完成通知（第一百六十九批 §3）：点通知回会话。控制器已有「在跑就问问人」的
    // requestOpenSession，这里只负责把请求交给它——不新造任何切换/停止逻辑。
    val completionSession by BaopuIntents.sessionRequestedState
    LaunchedEffect(completionSession) {
        val sid = completionSession ?: return@LaunchedEffect
        if (BaopuIntents.consumeSession() == sid) controller.requestOpenSession(sid)
    }

    // 历史会话库（第二百八十六批）：律令 Tab 的「抱朴设置」浮层里点那一行时，
    // 请求挂在 BaopuIntents 上（那一页不持有控制器、够不着这里的 Dialog），本页组合时消费。
    // 先关设置页再开库——两个全屏 Dialog 叠着会互相抢返回键。
    val sessionLibraryReq by BaopuIntents.sessionLibraryRequestedState
    LaunchedEffect(sessionLibraryReq) {
        if (sessionLibraryReq) {
            showSettings = false
            showSessionLibrary = true
            BaopuIntents.consumeSessionLibrary()
        }
    }

    // 确认等待的**前台计时**（刀 3 A 段）：页面不可见时上报引擎——超时 15 分钟
    // 只算前台时间（派工单 §3.2/§2 补录），用户放下手机去干别的，回来卡还在。
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> controller.onScreenPause()
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> controller.onScreenResume()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // v2.2.5 P0：引擎状态是 StateFlow（不携带 Compose 快照 id）⇒ 组合期收一次
    val state = controller.engineState.collectAsState().value
    val lastAssistant = lastNonUserPartText(controller.messages)
    // ── 第三十八批 §8（用户 2026-10-19 追加）：顶栏那一条显示什么 ──────────────
    // 用户原话：「把那个复制功能做小点，这样点击展开就能显示更多的那些产物的内容了，
    // 也不用一定要去左侧栏翻产物区里的东西了。」
    // **这里只接线**：「有产物出产物条、没产物出回复」这条判断在纯函数 `topBarSlot`
    // 里（判据 B9 钉着，负例「无产物也硬出产物条」打的就是它）。
    // 产物源与消息列表那行**同一份**：controller.roundArtifacts（引擎筛过的文本白名单）。
    val topArtifacts = controller.roundArtifacts
    // 展开态键在产物列表上：换一轮（或同轮新增一个产物）就收回折叠，
    // 免得用户翻过的东西在下一轮还压着下面的内容（判据 B10）。
    var topBarExpanded by remember(topArtifacts) { mutableStateOf(false) }

    // 资料库结果一句话（第六十一批 §2 分档）：进度几秒就退（不占地方；要再看有导出记录在库里），
    // 错误不许自己走——判据只有一个（BaopuNote.autoClears → BaopuNotePolicy.shouldAutoClear），
    // 这里不许再抄一遍 `level == Info`（第二条判据就是下一次「改一处漏一处」的源头）。
    val libraryNote = controller.libraryNote
    LaunchedEffect(libraryNote) {
        if (libraryNote != null && libraryNote.autoClears) {
            delay(8_000)
            controller.clearLibraryNote()
        }
    }
    // 第四十九批 · 任务 B：pendingNote 的 8 秒自清**删掉了**。
    // 它装的是错误原因（BaopuChatController.kt:984 = r.reason），不是进度 —— 错误凭什么叫到 8 秒就自己走。
    // 同批当时留的话「libraryNote ／ skillNote 两个 LaunchedEffect 一行不动」到第六十一批 §2
    // 作废：那两条混着进度与错误，没分类时去掉自清会把进度钉死 ⇒ 现在按级别走，
    // Info 仍挂这同一个 8 秒定时器，Error 不挂（点 × 才清）。
    val skillNote = controller.skillNote
    LaunchedEffect(skillNote) {
        if (skillNote != null && skillNote.autoClears) {
            delay(8_000)
            controller.clearSkillNote()
        }
    }

    // ── 第四百三十四批（用户追加指令）：「新会话」的**第二处**入口＝工作区的「＋」──────
    // 三条腿（当前文件夹直接开 / 别的文件夹确认卡切过去 / 选新文件夹加进来）共用这一个函数，
    // 所以 `BaopuNewSession.open` 全仓只有两处调用：这里 ＋ 抽屉「新会话」那一行；
    // 顶栏那颗「＋」整颗删除（逻辑没丢，只是不再在第三个地方重复一遍）。
    val openInWorkspace: (NewSessionWhere) -> Unit = { where ->
        if (!BaopuNewSession.open(context, controller, where)) {
            Toast.makeText(context, res.getString(R.string.baopu_switch_ws_failed), Toast.LENGTH_SHORT).show()
        }
    }
    // ── 第一百三十一批 · UI-D4：抽屉内容先存成 lambda，等顶栏画完再挂 ────────────
    // 真机证据（qa-2026-10-21-all/02-关闭3-再点☰.png）：抽屉面板覆盖 x=0..1050 全高，
    // 把顶栏的 ☰ 整个盖住 ⇒「再点 ☰ 关」这条路径物理上不存在，点下去落在抽屉标题区。
    // 判据口径（派工单 §A）：**保留抽屉全高观感，但顶栏必须画在抽屉之上**，三条关闭路径都成立。
    // 做法＝派工单给的「可选实现 2」：抽屉降级成顶栏下方那一块的兄弟，
    // 遮罩与面板都从顶栏下缘开始，顶栏常驻可点（不是把 ☰ 复制进抽屉，那会出现两个 ☰）。
    val drawerSheet: @Composable () -> Unit = {
            ModalDrawerSheet(modifier = Modifier.width(drawerWidth)) {
                BaopuDrawer(
                    busy = controller.busy,
                    // E-163：抽屉内容常驻组合，回收站个数得靠「打开」这个信号重数一次。
                    drawerOpen = drawerState.isOpen,
                    nodes = drawerNodes,
                    workspaceLoading = drawerTreeLoading,
                    onNewSession = {
                        scope.launch { drawerState.close() }
                        // 第四百三十四批：「新会话」两处入口之一（另一处＝工作区的「＋」）。
                        BaopuNewSession.open(context, controller, NewSessionWhere.Stay)
                    },
                    // 抽屉里**不再有**「历史会话」行（会话已归到各工作区下面）；
                    // 平铺列表（含删除）改成低频入口：抱朴设置 → 会话记录。
                    // 点会话行：先关抽屉再交给控制器（控制器决定"直接切"还是"出确认卡问人"）。
                    onOpenSession = { sid ->
                        scope.launch { drawerState.close() }
                        controller.requestOpenSession(sid)
                    },
                    // 长按＝删除：先关抽屉再问人，确认才真删（走修好 compression 的 deleteSession）
                    // 2026-10-19：回收站里恢复/彻底删除会话后，让会话库重读一次（否则列表像没变）。
                    onSessionLibraryChanged = { drawerTick++ },
                    // 第一百二十一批：回收站「彻底删除」接控制器口子（purgeSession 转正）——
                    // 两击确认在面板里，硬删 SQL 只走 deleteSessionStatements 一处。
                    onPurgeSession = { controller.purgeSession(it) },
                    // 1315：长按／右滑＝出这一行的菜单（重命名在第一、移到回收站在最后）。
                    // **不关抽屉**：菜单就浮在抽屉上，改完名字列表当场重读（drawerTick++）；
                    // 只有选了「移到回收站」才关抽屉走原来那张确认卡。
                    onSessionMenu = { row, ws ->
                        menuRow = row
                        menuRowWs = ws
                    },
                    // 文件夹行右侧的「圆里加号」＝在这个工作区里干活（开新会话）。
                    // 第四百三十四批：这一支与下面两条腿（确认卡 / 选文件夹）同属**一个入口**
                    // ＝`openInWorkspace`，落点在 `BaopuNewSession`，不再各抄一遍。
                    onWorkspaceRunHere = { node ->
                        scope.launch { drawerState.close() }
                        if (node.isCurrent) {
                            openInWorkspace(NewSessionWhere.Stay)
                        } else {
                            switchTarget = node   // 别的文件夹：先问人，别默默把人挪到别处
                        }
                    },
                    // 标题右侧的 ＋＝选文件夹加进工作区。
                    onAddWorkspace = {
                        scope.launch { drawerState.close() }
                        addWorkspaceOpen = true
                    },
                    // 第二百一十批：「定时任务」行进 ScheduleTasksActivity
                    // （与设置页「后台」组那一行同一个页；本页只负责转交）。
                    onScheduleTasks = {
                        scope.launch { drawerState.close() }
                        runCatching {
                            context.startActivity(
                                android.content.Intent(
                                    context,
                                    com.example.zhengdao.schedule.ScheduleTasksActivity::class.java,
                                )
                            )
                        }
                    },
                    // 第三百二十二批：治理中心（只读一屏；与 528 决策中心分工＝这里只看、那里办事）。
                    onGovernanceCenter = {
                        scope.launch { drawerState.close() }
                        showGovernanceCenter = true
                    },
                    // 点文件夹行（1315）：不再"关抽屉＋一条 toast＋落到设置页"——
                    // 这一下就是要切工作区，所以先把「当前工作区 X → 切到 Y」写成一张页，
                    // 人按了「切过去」才真的切（切过去仍走同一个 openInWorkspace 入口）。
                    onWorkspaceTap = { path ->
                        val node = drawerNodes.firstOrNull { it.fullPath == path }
                        if (node != null) {
                            // 先关抽屉再出页：与其它「点项先关抽屉」同口径，不是把人留在半开的抽屉上。
                            scope.launch { drawerState.close() }
                            switchTarget = node
                        } else {
                            // 树里找不到这一行（极端竞态）：只提示路径，不猜、不乱切。
                            showWorkspacePath(path)
                        }
                    },
                    // 长按文件夹行＝只看路径，不跳页（派工单 §7 的「长按提示」）。
                    onWorkspaceHold = showWorkspacePath,
                    // 1339：「切回 <上一个工作区>」——**不是**第二条切工作区的路，只是唯一入口的又一次调用。
                    // 目录已经不在时不挂点击（抽屉那边就没给），所以走到这里的一定可切。
                    previous = prevRow,
                    onPreviousWorkspace = { row ->
                        scope.launch { drawerState.close() }
                        openInWorkspace(
                            prevWorkspaceWhere(
                                prevPath = row.path,
                                defaultPath = BaopuWorkspace.defaultDir().absolutePath,
                                privatePath = privateRootPath,
                            )
                        )
                    },
                    // 第二百八十六批（2026-10-30 用户裁定）：「资料库」搬去律令，清单回调曾接在这里；
                    // 第六百七十四单（2026-11-16 用户裁定）：清单入口并入律令，该实参随抽屉入口一起删。
                    // 第二百零五批：技能列表页（三组＋反思器候选卡的壳）。
                    onSkillLibrary = {
                        scope.launch { drawerState.close() }
                        showSkillLibrary = true
                    },
                    onNovel = {
                        scope.launch { drawerState.close() }
                        showNovel = true
                    },
                    onExtract = {
                        scope.launch { drawerState.close() }
                        showExtract = true
                    },
                    onBackup = {
                        scope.launch { drawerState.close() }
                        showBackup = true
                    },
                    // 预览这条回复（刀 4-B 的零件函数在这里第一次有调用方）。
                    // 没有可预览的回复 ⇒ 明说「还没有」，不装作放好了。
                    onPreviewLastReply = {
                        scope.launch { drawerState.close() }
                        val reply = lastAssistantReply(controller.messages)
                        val text = if (reply == null) {
                            PreviewNotice.NO_REPLY_YET
                        } else {
                            previewToastText(previewLastReply(reply))
                        }
                        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
                    },
                    // 清空：张数由 PreviewNotice.cleared 说话（0 张也要说，R7）。
                    onPreviewClear = {
                        scope.launch { drawerState.close() }
                        val n = clearPreviewCache()
                        Toast.makeText(context, PreviewNotice.cleared(n), Toast.LENGTH_SHORT).show()
                    },
                    // 第二百五十一批：「外部工具（MCP）」「选模型」「抱朴设置」三个入口
                    // 搬去了律令的「抱朴」组，抽屉不再转交（这里少三条 lambda）。
                    // 第二百八十六批：口味档案同理搬走 —— 抽屉与抱朴页都不再挂它，
                    // 状态 `showTaste` 一并删除（入口在律令「抱朴」组，那一页原样调用）。
                    // 第二百一十二批：抽屉里的「查询助手」是 195 面板的主入口，命中同样铺成卡。
                    // 卡浮起来时**顺手关抽屉**：抽屉盖在卡上面，不关的话用户看到的是抽屉、
                    // 不是卡（真机实测踩到：面板关了、抽屉还开着，卡在抽屉底下没人看得见）。
                    onLogisticsQueryOutcome = { outcome ->
                        val shown = pushResultCard(outcome)
                        if (shown) scope.launch { drawerState.close() }
                        shown
                    },
                )
            }
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = modifier.fillMaxSize()) {
        // 键盘遮挡（2026-10-18 真机：输入框没被键盘顶上去）：edge-to-edge 下
        // （MainActivity setDecorFitsSystemWindows(false)）窗口不 resize，必须自己消费 ime insets。
        // 放在根 Column：卡片区与输入框一起上移，卡片仍压在输入框上方（J10）。
        Column(Modifier.fillMaxSize().imePadding()) {
            // 顶条（刀 3 瘦身）：☰ 开抽屉 · 模型区 · 跑马灯 · 🛡。
            // 「章节抽取／备份原件／换通道」已进抽屉；中断提示与续跑仍由 BaopuSessionBar 承担。
            // ── 第四百三十四批对齐设计稿：顶栏**四件**（左→右）＝☰ ｜ 模型区（两段可点）｜ 跑马灯 ｜ 🛡。
            // 原来这里数的是「五件：☰·状态行·跑马灯·🛡·＋」——状态行 138 批已并进跑马灯，
            // 「＋」本批按设计稿删掉（开新会话的统一在两处入口，见 `BaopuNewSession`）；
            // 「公司名(+角标)」那第二件换成了「`[徽标] 模型名`」两段。设置入口仍不在这里（在设置页/抽屉）。
            // 高度＝48dp 图标位（☰ 与 🛡 各一颗）；底下补一条发丝线把顶栏和正文分开——
            // 旧版靠 tonalElevation 1dp，深色主题里几乎看不见。
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val openLabel = stringResource(R.string.baopu_drawer_open)
                    IconButton(
                        // 2026-10-21 真机复验（蓝总管）：131 把抽屉挪到顶栏下面之后，☰ 确实点得到了，
                        // 但这里当时仍只调 `open()` ⇒ 抽屉开着再点 ☰ 是空操作，「再点 ☰ 关」不成立。
                        // 改成**开关切换**：开着就关、关着就开（两条路都在真机复验里点过）。
                        onClick = {
                            scope.launch {
                                if (drawerState.isOpen) drawerState.close() else drawerState.open()
                            }
                        },
                        modifier = Modifier
                            .size(BAO_ICON_SLOT_DP.dp)
                            .semantics { contentDescription = openLabel },
                    ) {
                        // 本项目没引 material-icons 依赖，用字形够了（☰），不为一个图标多打一个包。
                        Text(text = "☰", style = MaterialTheme.typography.titleMedium)
                    }
                    // ── 第四百三十四批 · 顶栏第二件：模型区（**两个独立命中区、两张互斥弹层**）──────
                    // 版式＝`[徽标] 模型名`（A 案：**不重复公司名**，公司由徽标那颗字母代表；
                    // 档位必须有；内部构建号不上屏；映射表里没有 ⇒ 显 ID，绝不猜绝不编）。
                    // 点徽标 ⇒ 供应商/网关那张；点模型名 ⇒ 本家模型那张。**整块不跳「换模型/设置」页**——
                    // 第一百三十一批那一颗「公司名 + 上下文角标」到此结束：完整的选模型/Key 池仍在设置页
                    // （SettingsScreen 那一行 `baopu_channel_button`），顶栏只做快速切换，不顺带改 Key。
                    val companyProvider = remember(channelEpoch) { ProviderPrefs.current(context) }
                    val company = ModelPickerRules.companyOf(companyProvider)
                    // 「未配置」只看这一家此刻**有没有能发请求的 Key**（预设看池子、自定义看三件齐）。
                    val topConfigured = companyProvider.apiKey.isNotBlank()
                    val topModelName = BaopuTopBarRules.topBarModelName(companyProvider.model, company)
                    val providerRows = BaopuTopBarRules.providerRows(
                        all = Providers.all(),
                        currentId = companyProvider.id,
                        configuredIds = configuredProviderIds(context),
                        customName = customChannelLabel(context),
                        customId = ProviderPrefs.CHANNEL_CUSTOM,
                    )
                    val modelRows = BaopuTopBarRules.modelRows(
                        ids = topBarModelIds(companyProvider),
                        currentId = companyProvider.model,
                        company = company,
                    )
                    // 一颗命中区被点了：配好了 ⇒ 在两张之间互斥地开/收（`sheetForClick` 只回一个值）；
                    // 没配 ⇒ 派工单唯一放行的一次跳设置（去那一页填 Key，顶栏不代填）。
                    val clickTopZone: (BaopuTopBarSheet) -> Unit = { target ->
                        topSheet = BaopuTopBarRules.sheetForClick(topConfigured, topSheet, target)
                        if (!topConfigured) showSettings = true
                    }
                    BaopuModelArea(
                        letter = BaopuTopBarRules.badgeLetterOf(company),
                        modelName = topModelName,
                        configured = topConfigured,
                        open = topSheet,
                        providerRows = providerRows,
                        modelRows = modelRows,
                        onlyOneProvider = BaopuTopBarRules.onlyOneProviderHint(providerRows),
                        onBadgeClick = { clickTopZone(BaopuTopBarSheet.PROVIDER) },
                        onModelClick = { clickTopZone(BaopuTopBarSheet.MODEL) },
                        onDismiss = { topSheet = BaopuTopBarSheet.NONE },
                        onPickProvider = switchProviderFast,
                        onPickModel = switchModelFast,
                        // 443/444：模型段按权重推导落位，坐标不写死 dp。
                        modifier = Modifier.weight(BAO_TOPBAR_MODEL_WEIGHT),
                    )
                    // ── 第一百三十八批：状态行的第二出口已撤出 ──────────────────────
                    // 改前这里是「状态文案 ＋ 步号」的第二个 Text，紧挨着跑马灯 —— 同一时刻两个地方说两种话。
                    // 按设计 §5「状态单一出口」的裁决：**状态只由跑马灯说话**，那一行已删。
                    // 引擎步数仍在活动面板里（`BaopuActivityPanel` 那一行），不是被删掉。
                    // ── 第四百三十四批：「当前型号」也退出了这个池子 ────────────────────
                    // 型号属「配置」，归左边的模型区（那里还能点着换）；跑马灯只留「提醒」。
                    // 第一百三十八批那条「型号是空闲池第一项」的安排到此作废（`baopu_ticker_model_label`
                    // 这个键本批不删，删它属另一件事，见交付报告「遗留」）。
                    // 「这次学到 / 已压缩」跑马灯——顶栏中间剩余宽度全给它，没学到就整段不显示。
                    val noticeItems = buildList {
                        controller.introspectionNote?.takeIf { it.isNotBlank() }?.let {
                            add(
                                NoticeItem(
                                    stringResource(R.string.baopu_introspection_label),
                                    it,
                                    NoticeKind.NEEDS_KNOWING,
                                ),
                            )
                        }
                        controller.compressionNote?.let {
                            add(
                                NoticeItem(
                                    stringResource(R.string.baopu_notice_compressed_label),
                                    pluralStringResource(R.plurals.baopu_compressed_bar, it.count, it.count, it.summary.length) +
                                        "\n" + it.summary,
                                    NoticeKind.NEEDS_KNOWING,
                                ),
                            )
                        }
                        // 2026-10-19：玄览正在干什么（用户：别只留工具卡在消息流里）
                        // 2026-10-20：临时/ 还剩文件（抱朴自己造的垃圾），收尾时提醒
                        if (controller.scratchLeft > 0) {
                            add(
                                NoticeItem(
                                    stringResource(R.string.baopu_scratch_left_label),
                                    pluralStringResource(R.plurals.baopu_scratch_left_body, controller.scratchLeft, controller.scratchLeft),
                                    // 「临时文件还剩 N 个」要她决定清不清 ⇒ 待你拍板档，排最前。
                                    NoticeKind.NEEDS_YOU,
                                ),
                            )
                        }
                        controller.browserActivity?.let {
                            add(
                                NoticeItem(
                                    stringResource(R.string.baopu_browser_notice_label),
                                    it,
                                    NoticeKind.INFO,
                                ),
                            )
                        }
                        // 第三十八批 A 段：本轮用量。跑马灯滚的是标题（「本轮用量」），
                        // 点开 DropdownMenu 才是明细：第一行累计、往后**每步一行**
                        // （`第 3 步 · 入 12.3k · 出 2.1k · 4.2s`——排布照 run_log 那套：
                        // 步骤／入／出／耗时，用户 2026-10-19 原话「按那个展开显示就好了」）。
                        //
                        // **一条读数都没收到就不加这一条**（判据 A3：不许显示 0 假装知道）。
                        // 源头在引擎 `persistUsage`：usage 为 null 或五列全空 ⇒ 根本不回调。
                        //
                        // 步号那一项用 `context.getString`：`UsageCopy.stepLabel` 是普通
                        // lambda（纯函数文件里不能出现 @Composable），在 lambda 里调
                        // `stringResource` 编译就过不去。
                        val usage = controller.roundUsage
                        if (shouldShowUsageNotice(usage)) {
                            val usageCopy = UsageCopy(
                                stepLabel = { step -> res.getString(R.string.baopu_usage_step, step) },
                                inLabel = stringResource(R.string.baopu_usage_in),
                                outLabel = stringResource(R.string.baopu_usage_out),
                                cacheHitLabel = stringResource(R.string.baopu_usage_cache_hit),
                            )
                            add(
                                NoticeItem(
                                    stringResource(R.string.baopu_usage_label),
                                    usageNoticeBody(usage, usageCopy),
                                    NoticeKind.INFO,
                                ),
                            )
                        }
                    }
                    // 模型区与跑马灯之间 16dp（**唯一固定间距**）；两段宽度各按权重推，落点坐标不写死。
                    Spacer(Modifier.width(BAO_TOPBAR_SECTION_GAP_DP.dp))
                    // 两态的唯一开关是 state：运行中锁定只换字，空闲才逐条轮播。
                    BaopuNoticeTicker(
                        state = state,
                        items = noticeItems,
                        modifier = Modifier.weight(BAO_TOPBAR_TICKER_WEIGHT),
                    )
                    // 443：左右各 48dp 图标 + 4dp 外边距已对称；删掉多出的 4dp Spacer ⇒
                    // 两段 1:1 等宽后，中间的缝正好落在屏幕水平正中点。
                    // ── 第一百零四批：盾牌（决策中心）·第四百三十四批起是顶栏**第四件**──────
                    // 徽标＝前三页签待处理总数（记录页不计），0 不显示（顶栏全净）。
                    // 原来这里是「五件」的第四件，后面还跟着第五件「＋」；「＋」本批按设计稿删除，
                    // 盾牌因此顶到末位。设置入口仍在设置页/抽屉，不在这里。
                    val decisionBadge = controller.decisionBadge
                    val shieldDesc = if (decisionBadge > 0) {
                        pluralStringResource(R.plurals.decision_shield_badge_desc, decisionBadge, decisionBadge)
                    } else {
                        stringResource(R.string.decision_shield_desc)
                    }
                    IconButton(
                        onClick = { showDecisionCenter = true },
                        modifier = Modifier
                            .size(BAO_ICON_SLOT_DP.dp)
                            .semantics { contentDescription = shieldDesc },
                    ) {
                        // 字形盾（🛡）；徽标是右上角小丸，≥48dp 热区由 IconButton 给
                        Box(contentAlignment = Alignment.TopEnd) {
                            Text(text = "🛡", style = MaterialTheme.typography.titleMedium)
                            if (decisionBadge > 0) {
                                Box(
                                    Modifier
                                        .size(14.dp)
                                        .background(MaterialTheme.colorScheme.error, CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (decisionBadge > 9) "9+" else decisionBadge.toString(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onError,
                                    )
                                }
                            }
                        }
                    }
                    // ── 第四百三十四批：顶栏那颗「＋」整颗删除 ──────────────────────
                    // 设计稿四件里没有它（☰｜模型区｜跑马灯｜🛡）。**逻辑一行没丢**：
                    // 开新会话统一走两处入口——抽屉「新会话」那一行 ＋ 工作区的「＋」，
                    // 落点在 `BaopuNewSession`（一处实现、两处调用；原来这里有第三次）。
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            // ── 131 批 UI-D4：抽屉从这里开始（顶栏连同它自己的 Surface／发丝线已经在上面）──
            // 抽屉只吃顶栏下缘以下的区域 ⇒ 遮罩碰不到 ☰，「再点 ☰ 关」成立；
            // 观感仍是整列抽屉（面板高＝屏高−顶栏高），没有在抽屉里再塞第二个 ☰。
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = drawerSheet,
                modifier = Modifier.weight(1f),
            ) {
            Column(Modifier.fillMaxSize()) {
            // ── 第六十三批：首屏通知位（2026-10-20 定稿）────────────────────────
            // 原来这五条各占一行——防丢横幅、SessionBar（中断＋引擎人话）、pendingNote、
            // skillNote、libraryNote，最坏同屏 ≈200dp，比正文还高。现在收进**一个通知位**：
            // 同一时刻只显最高一档（错误 > 行动 > 提示），其余折成「还有 N 条」，点开看全量。
            // 这里不写优先级、不写同档先后——那些全在 BaopuNoticeSlot 的纯函数里
            // （行动 续跑>导出；错误 记忆>资料库>技能；提示 引擎人话>Info 便签>未发播报）。
            // 这一层只回答两件事：**有没有这一条**（判据原样搬过来）与**它的文案／入口**。
            val stats = controller.backupStats
            val nowMs = remember(stats) { System.currentTimeMillis() }
            val engineNotice = controller.engineNotice.value
            // ── 第一百九十五批：未发播报（§4：v1 **不做定时**，只在打开抱朴时给一句）──────
            // 读一次，不是每次重组都读库＋读偏好：闸门键在 `logisticsTick` 上。
            // 面板关掉时重数一次——她可能刚在面板里点了「读 inbox」，那一天的数就变了。
            // 判据（该不该播、播哪一句）全在 `LogisticsNotice` 的纯函数里，这里只接线。
            var logisticsTick by remember { mutableIntStateOf(0) }
            var logisticsSheetOpen by remember { mutableStateOf(false) }

            val logisticsZone = remember { java.util.TimeZone.getDefault() }
            val logisticsDay = remember { com.example.zhengdao.baopu.logistics.LogisticsAsk.dayKeyOf(nowMs, logisticsZone) }
            val logisticsNotice = remember(logisticsTick) {
                com.example.zhengdao.baopu.logistics.LogisticsNotice.forOpen(
                    context,
                    BaopuRuntime.logisticsStore(context),
                    logisticsDay,
                    logisticsZone,
                )
            }
            val noticeEntries = buildList {
                // ① 错误档：errorContainer 红底、常驻、点掉才清（清通道仍是那三个既有 clear*）
                controller.pendingNote?.let { note ->
                    add(
                        BaopuNoticeEntry(
                            source = BaopuNoticeSource.MemoryWriteError,
                            text = note,
                            label = stringResource(R.string.memory_write_failed_label),
                            onDismiss = { controller.clearPendingNote() },
                        ),
                    )
                }
                // 技能动作一句话（第十九批起有；第六十一批 §2 分档：**进度**几秒自清、**错误**常驻可点）
                controller.skillNote?.let { note ->
                    if (note.level == BaopuNoteLevel.Error) {
                        add(
                            BaopuNoticeEntry(
                                source = BaopuNoticeSource.SkillError,
                                text = note.text,
                                label = stringResource(R.string.baopu_note_skill_error_label),
                                onDismiss = { controller.clearSkillNote() },
                            ),
                        )
                    } else {
                        add(BaopuNoticeEntry(source = BaopuNoticeSource.InfoNote, text = note.text))
                    }
                }
                libraryNote?.let { note ->
                    if (note.level == BaopuNoteLevel.Error) {
                        add(
                            BaopuNoticeEntry(
                                source = BaopuNoticeSource.LibraryError,
                                text = note.text,
                                label = stringResource(R.string.baopu_note_library_error_label),
                                onDismiss = { controller.clearLibraryNote() },
                            ),
                        )
                    } else {
                        add(BaopuNoticeEntry(source = BaopuNoticeSource.InfoNote, text = note.text))
                    }
                }
                // ② 行动档：入口**直接长在条上**（保命线 3——不许藏进「+N」）。灰底，不再是红底告警。
                //    中断判据与 49 批 `sessionBarVisible` 前半句同形：interruptedStep>=0 ∧ 没在跑 ∧ 会话真开着
                //    （`controller.busy` 就是那个 `busyState` 比的那组状态，口径没另开一条）。
                if (controller.interruptedStep >= 0 && !controller.busy && controller.sessionId != null) {
                    add(
                        BaopuNoticeEntry(
                            source = BaopuNoticeSource.Resume,
                            text = stringResource(R.string.baopu_interrupted_at, controller.interruptedStep),
                            action = BaopuNoticeAction(stringResource(R.string.baopu_resume)) {
                                controller.resume()
                            },
                        ),
                    )
                }
                //    防丢（D 段第 3 条）：判据仍是纯函数 `BackupRules.isStale`（N 可配；从没导出过
                //    且库里有件 ⇒ 立刻算超期）。2026-10-20 定稿：它不再当红底告警条——跟中断同档，
                //    条尾那颗按钮就是「一键导出」；导出完成 `backupStats` 变了，这条自然消失。
                if (BackupRules.isStale(stats.lastExportAt, nowMs, stats.total)) {
                    val days = BackupRules.daysSinceExport(stats.lastExportAt, nowMs)
                    add(
                        BaopuNoticeEntry(
                            source = BaopuNoticeSource.Export,
                            text = if (days == null) {
                                stringResource(R.string.baopu_backup_stale_never)
                            } else {
                                pluralStringResource(R.plurals.baopu_backup_stale_days, if (days == 1L) 1 else 2, days)
                            },
                            action = BaopuNoticeAction(
                                // 导出中：文案换成「导出中…」并 disable——按钮还在，只是点不动
                                label = stringResource(
                                    if (controller.exportBusy) R.string.baopu_export_running else R.string.baopu_backup_go,
                                ),
                                enabled = !controller.exportBusy,
                            ) { controller.exportOriginals(false) },
                        ),
                    )
                }
                // ③ 提示档：引擎给的人话（AskUser ／ 错误号口径；不是英文 err 直出）。
                //    无按钮，也**不在这儿清**：50 批定过「不因搬位改成自动消失」，而引擎那条
                //    `_notice` 在 `baopu/agent` 那条线里既没有公开写口也没有清口（本批红线不碰它）
                //    ⇒ 维持现状由引擎自己清；定稿要的「点一下收掉」需要引擎开一条通道，交下一批。
                if (!engineNotice.isNullOrBlank()) {
                    add(BaopuNoticeEntry(source = BaopuNoticeSource.EngineNotice, text = engineNotice))
                }
                //    未发播报（195 批 §4）：提示档末位（背景状态，不是对她刚才那一下的回应）。
                //    入口**长在条上**（63 批保命线 3 的同一处置）：点「展开看」直接进查询面板，
                //    不让她读完一句还得自己去抽屉里找那一行。
                logisticsNotice?.let { line ->
                    add(
                        BaopuNoticeEntry(
                            source = BaopuNoticeSource.LogisticsUnsent,
                            text = line,
                            action = BaopuNoticeAction(stringResource(R.string.baopu_logistics_notice_open)) {
                                logisticsSheetOpen = true
                            },
                        ),
                    )
                }
            }
            BaopuNoticeSlot(noticeEntries)
            // 1343 · 「知道」必须配「能做」：1325 已在通知位给出未完成提示，这里紧挨着挂恢复卡。
            // 两件事两个回调，逐字对应控制器两个入口——判据按文件行核，不许互换／共用。
            if (controller.chatCardRecoveryBatches.isNotEmpty()) {
                BaopuChatCardRecoveryCard(
                    batches = controller.chatCardRecoveryBatches,
                    receipt = controller.chatCardRecoveryReceipt,
                    onAdopt = { id -> controller.chatCardAdopt(id) },
                    onRollback = { id -> controller.chatCardRollback(id) },
                )
            }
            // 「今天提示过了」记在这一行**已经交给通知位之后**，不在 forOpen 里顺手写：
            // 组合期写偏好＝把「也许没显示」当成「已经说过」，那样今天她就再也没机会看到这条。
            // 折进「+N」也算说过：全量列表里这句原文都在，点开就读得到（不重弹，否则成了催）。
            LaunchedEffect(logisticsNotice) {
                if (logisticsNotice != null) {
                    com.example.zhengdao.baopu.logistics.LogisticsNotice.markShown(context, logisticsDay)
                }
            }
            if (logisticsSheetOpen) {
                LogisticsSheet(
                    onDismiss = { logisticsSheetOpen = false; logisticsTick++ },
                    // 命中 ⇒ 铺成卡浮起来（面板随后自己收起：Dialog 罩着整屏，输入框要露出来）
                    onQueryOutcome = pushResultCard,
                )
            }
            // 顶栏那一条（2026-10-18 定稿「固定到现在这个位置，不用跟着正文框跑」＋
            // 38 批 §8 追加「这一栏改成产物」）：位置不变、折叠态仍是一行高（§8.3）。
            // 二选一的判断全在 topBarSlot 里，这一层不写 isEmpty()。
            when (val slot = topBarSlot(topArtifacts, lastAssistant, topBarExpanded)) {
                is TopBarSlot.Artifacts -> Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    BaopuArtifactTopBar(
                        // 查看器用的根目录与下面 `BaopuArtifactViewer` 同一取法（不另开一路）
                        root = BaopuWorkspace.hostDir(context),
                        artifacts = topArtifacts,
                        expanded = slot.expanded,
                        onToggle = { topBarExpanded = toggleTopBarExpanded(topBarExpanded) },
                        // 点文件名 = 打开 38 批 B 段那个只读查看器（两处共用同一个）
                        onOpen = { rel -> controller.openArtifact(rel) },
                    )
                }
                // 没有产物 ⇒ 退化为原 CopyBox（判据 B9 的另一半；回复为空时整条不出）
                is TopBarSlot.ReplyPreview -> if (slot.text.isNotBlank()) {
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        CopyBox(
                            text = slot.text,
                            label = stringResource(R.string.baopu_role_assistant),
                            collapsible = true,
                        )
                    }
                }
            }
            // （跑马灯已移进顶栏那一行，见上）
            // ── 贴底跟随＋「回到最新」浮标（第十八批-B §2.2）──────────────────
            // 滚动状态归屏幕层：判据是纯函数（BaopuChatScroll.shouldFollow /
            // shouldShowJump / jumpHasNewDot，JVM 直测），这里只接线。
            // 跟随态 autoScroll 只在**用户拖动松手**时按当时是否贴底刷新——
            // 程序化滚动不产生拖动交互 ⇒ 不会把跟随态误清（负例 2 的靶心）。
            val listState = rememberLazyListState()
            var autoScroll by remember { mutableStateOf(true) }
            var hasNewContent by remember { mutableStateOf(false) }
            // 544 第二段：账本「跳回原话」的落地——消息刷回来之后滚到那一条（找不到就放手）。
            // 判据（哪一条消息在第几个 item）在 LedgerBoardRules.messageItemIndex，与列表同一套分组。
            LaunchedEffect(pendingJump, controller.sessionId, controller.messages) {
                val jump = pendingJump ?: return@LaunchedEffect
                if (controller.sessionId != jump.sessionId) return@LaunchedEffect
                val idx = LedgerBoardRules.messageItemIndex(
                    messages = controller.messages,
                    steps = controller.stepRows,
                    awaitConfirmTool = controller.confirmCard?.tool,
                    messageId = jump.messageId,
                )
                if (idx >= 0) {
                    listState.scrollToItem(idx)
                    pendingJump = null
                } else if (controller.messages.isNotEmpty()) {
                    // 那一条已经不在这个会话里（被重来/删掉）⇒ 停在会话里，不再反复找
                    pendingJump = null
                }
            }
            // 2026-10-18 真机：输入框被键盘顶上去了，但**正文没有跟着**——根布局让出键盘高度后
            // 列表视口变矮、滚动位置不变 ⇒ 最下面那条被挡在键盘后面。
            // 这里盯视口高度：一变矮（键盘弹出/旋转）且用户本来就贴着底部，就把列表重新贴回底部。
            // 不依赖 WindowInsets.ime（该版本 Compose 里取不到这个扩展属性）。
            // 134 批 lint(FrequentlyChangingValue)：viewportSize 是频繁变化的值，不能在组合期
            // 读（会每帧触发重组）。改成 snapshotFlow 在协程里观察，高度变了才重新贴底；
            // 语义与原来「viewportH 变化 ⇒ 重跑贴底」一致（初值也会发一次）。
            LaunchedEffect(listState) {
                snapshotFlow { listState.layoutInfo.viewportSize.height }
                    .distinctUntilChanged()
                    .collect {
                        if (autoScroll) {
                            val last = listState.layoutInfo.totalItemsCount - 1
                            if (last >= 0) listState.scrollToItem(last)
                        }
                    }
            }
            LaunchedEffect(listState) {
                listState.interactionSource.interactions.collect { interaction ->
                    if (interaction is DragInteraction.Stop) {
                        val atBottom = listState.isAtBottom()
                        autoScroll = atBottom
                        if (atBottom) hasNewContent = false
                    }
                }
            }
            // 内容签名变化（新消息/新步骤行/忙态/操作卡增减）⇒ 贴着底部就滚到最新
            // （最新内容紧贴输入框上方）；上翻读历史时不抢，只记「有新内容」。
            val bottomCardsInput = screenBottomCardsInput(
                hasConfirmCard = controller.confirmCard != null,
                hasAskCard = controller.askCard != null,
                pendingMemoryCount = controller.pendingMemories.size,
                memoryCandidateCount = controller.memoryCandidates.size,
                skillProposalCount = controller.pendingSkillProposals.size,
                hasPruneCard = controller.pruneCardVisible,
            )
            var expandAllCards by remember { mutableStateOf(false) }
            val cardsView = bottomCards(bottomCardsInput, expandAllCards)
            // 没有可折的卡了 ⇒ 收起「全部展开」态（卡全被处理后自然清）。
            LaunchedEffect(cardsView.hiddenCount) {
                if (cardsView.hiddenCount == 0) expandAllCards = false
            }
            LaunchedEffect(
                controller.messages,
                controller.stepRows,
                controller.busy,
                cardsView.visible.size,
                cardsView.hiddenCount,
            ) {
                val total = listState.layoutInfo.totalItemsCount
                if (total == 0) return@LaunchedEffect
                if (shouldFollow(autoScroll)) {
                    listState.scrollToItem(total - 1)
                    hasNewContent = false
                } else {
                    hasNewContent = true
                }
            }
            Box(Modifier.weight(1f)) {
                // LazyColumn 自带滚动（不能再套 verticalScroll——嵌套滚动会崩）。
                // 十六批第一件：传入 run_log 活动行/在跑态/钉住态——已完成的历史轮
                // 收成一行摘要，点开看每一步；口径全在 BaopuMessageList 的纯函数里。
                BaopuMessageList(
                    messages = controller.messages,
                    steps = controller.stepRows,
                    running = controller.busy,
                    pinLastRound = controller.actionCardsPresent,
                    listState = listState,
                    onSpeak = { speaker.speak(it) },
                    // 第四十批：长按用户那条消息 ⇒ 菜单（编辑这条 / 复制）
                    onUserLongPress = { msg -> if (!controller.busy) menuMsg = msg },
                    // 第三十八批 B 段：本轮写出来的文本产物（json/txt/md…）。
                    // 数据源是引擎那份只读视图（写成功才进来），点片开只读查看器。
                    artifacts = controller.roundArtifacts,
                    onOpenArtifact = { rel -> controller.openArtifact(rel) },
                    // 第一百零六批活动面板：引擎状态/步号/正在等确认的工具——
                    // 全是现有读数，不新造事件源（v1.5 §3.12「活动类型映射」表）。
                    engineState = state,
                    engineStep = controller.engineStep.value,
                    awaitConfirmTool = controller.confirmCard?.tool,
                    // 第一百八十一批 #6：失败行「修一下」——预填修复请求，发送仍由用户点。
                    onRepairFailed = { tool, err -> controller.requestToolRepair(tool, err) },
                    // 第三百一十七批：每轮结束那一行验收结论（台账在控制器，渲染层只按轮取）
                    // ＋出路按钮的去处——**这一对必须是真接线**，门禁在 VerifyVisibleGateTest 钉。
                    verifyLines = controller.verifyLines,
                    onVerifyAction = { line, action -> controller.onVerifyAction(line, action) },
                    modifier = Modifier.fillMaxSize(),
                )
                // 计划区（第一百零六批，v1.5 §3.11）：消息区右上悬浮胶囊＋浮层面板。
                // 计划已从消息正文撤出（BaopuMessageList 不再内联计划卡），本会话所有
                // 计划按轮集中在这里；无计划 ⇒ 组件自己什么都不画（零占位）。
                // 不遮输入框由物理位置保证（本 Box 只到输入框上方）；不做自动展开。
                // 1058 修法 A：开工卡复原。契约入效只在板上挂**候选**（未授权），
                // 卡面拿它的 facts 画勾选段；只有人点「开工」才走 startTaskGrant 成交。
                // 已开过的单不再接第二次点击——不给同一件事落两条 USER 批准行。
                val grantCandidate = TaskGrantBoard.currentOffer()
                BaopuPlanArea(
                    messages = controller.messages,
                    running = controller.busy,
                    grant = grantCandidate?.facts,
                    onStart = { selection ->
                        if (TaskGrantBoard.openedGrantId().isEmpty()) {
                            TaskGrantBoard.currentOffer()?.let { offer ->
                                startTaskGrant(offer, selection, BaopuRuntime.workspaceRoot(context))
                            }
                        }
                    },
                )
                // 「⬇ 回到最新」浮标（主单 §2.4.1）：不在底部才出现，有新内容带
                // 小圆点；点一下回底并清标记。文案复用旧键 taiji_back_to_latest
                // （重建抱朴页时丢了的那个「贴心小设计」）。
                if (shouldShowJump(autoScroll, hasNewContent)) {
                    val jumpLabel = stringResource(R.string.taiji_back_to_latest)
                    val jumpDesc = stringResource(R.string.taiji_back_to_latest_desc)
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = CircleShape,
                        tonalElevation = 3.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .clickable {
                                val last = listState.layoutInfo.totalItemsCount - 1
                                if (last >= 0) {
                                    scope.launch { listState.animateScrollToItem(last) }
                                }
                                autoScroll = true
                                hasNewContent = false
                            }
                            .semantics { contentDescription = jumpDesc },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (jumpHasNewDot(autoScroll, hasNewContent)) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = jumpLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
                // ── 第二百一十二批：答案浮卡（三态：展开／小条／整组收起）──────────
                // 挂在这个 Box 里而不是 Dialog：Box 只到输入框上方 ⇒ 卡再高也压不到 composer
                // （164 判据「卡展开时输入框仍可点」靠物理位置成立，不靠算高度）。
                BaopuResultCardHost(
                    state = resultCards,
                    onCollapse = { resultCards = ResultCards.collapse(resultCards) },
                    onExpand = { index -> resultCards = ResultCards.expand(resultCards, index) },
                    onCollapseAll = { resultCards = ResultCards.collapseAll(resultCards) },
                    onRestore = { resultCards = ResultCards.restore(resultCards) },
                    onCopyAll = { RunLog.log(ResultCardBody.logLine(resultCards)) },
                    // 追问一句＝回到提问入口（结果卡自己不收任何输入、不弹提交）
                    onFollowUp = {
                        resultCards = ResultCards.collapse(resultCards)
                        logisticsSheetOpen = true
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // ── 540 模糊唤回卡（知会卡，不进「要用户动手」那套折叠账）────────
            // 要点行的「跳原文」走 544 那套既有跳转：busy 先如实说一句（不假装跳了）；
            // 切会话走 requestOpenSession 的既有门（别会话在跑 ⇒ 只出确认卡，不自动停）；
            // 滚到那条消息交给下面 pendingJump 的 LaunchedEffect，不在这儿抢。
            controller.recallCard?.let { view ->
                BaopuRecallCard(
                    view = view,
                    onJump = { sid, mid ->
                        if (controller.busy) {
                            Toast.makeText(context, R.string.recall_jump_busy, Toast.LENGTH_SHORT).show()
                        } else {
                            if (controller.sessionId != sid) controller.requestOpenSession(sid)
                            pendingJump = LedgerJump(sid, mid)
                        }
                    },
                    onDismiss = { controller.dismissRecallCard() },
                )
            }
            // ── 底部操作卡区（第十八批-B §2.1）────────────────────────────
            // 「要用户动手」的卡（确认/问人/待过目记忆/记忆候选）紧贴输入框上方：
            // 翻消息不跟着滚走（在 LazyColumn 外的 Column 里）；键盘弹出时随
            // composer 的 imePadding 一起顶上，卡片仍在输入框上方可见（J10）。
            // 多卡只展开最上面一张，其余折成「展开 ▼ ＋ N」一行，点开才全展开（J9）。
            if (cardsView.hasAny) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    cardsView.visible.forEach { kind ->
                        when (kind) {
                            BottomCardKind.CONFIRM -> controller.confirmCard?.let { card ->
                                BaopuConfirmCard(
                                    request = card,
                                    onApprove = { controller.approveConfirm() },
                                    onReject = { controller.rejectConfirm() },
                                    // 组5：标题与摘要按工作区根剥成相对路径（与引擎同一个根）
                                    projectRoot = controller.workspaceRoot,
                                    // 第二百二十批：影响提示那一行（null ⇒ 不渲染；开关关掉也走这条）
                                    impactLine = controller.confirmImpactLine,
                                )
                            }

                            BottomCardKind.ASK -> controller.askCard?.let { card ->
                                BaopuAskUserCard(
                                    card = card,
                                    onPick = { controller.answerAskCard(it) },
                                    onFreeText = { controller.answerAskCardFree(it) },
                                )
                            }

                            BottomCardKind.PENDING -> BaopuPendingMemoryCard(
                                pending = controller.pendingMemories,
                                onConfirm = { controller.confirmPendingMemory(it) },
                                onForget = { controller.forgetPendingMemory(it) },
                            )

                            BottomCardKind.CANDIDATE -> BaopuMemoryCard(
                                candidates = controller.memoryCandidates,
                                onConfirm = { controller.confirmMemory(it) },
                                onForget = { controller.forgetMemory(it) },
                            )

                            // 752：修剪读数卡（有可撤销的修剪轮才有——读数原样、一键回滚）
                            BottomCardKind.PRUNE -> BaopuPruneCard(
                                readout = controller.pruneReadout,
                                note = controller.pruneNote,
                                onUndo = { controller.undoPrune() },
                                onDismiss = { controller.dismissPruneCard() },
                            )

                            // 技能索引提案卡（第十九批 §2.2：采纳才写人设，丢弃只移除）
                            BottomCardKind.SKILL -> BaopuSkillProposalCard(
                                proposals = controller.pendingSkillProposals,
                                onConfirm = { controller.confirmSkillProposal(it) },
                                onDiscard = { controller.discardSkillProposal(it) },
                            )
                        }
                    }
                    if (cardsView.hiddenCount > 0) {
                        // 「还有 N 张」一行：展开箭头复用旧键 common_expand_arrow，
                        // 数字角标是数据不是文案——本单 strings 零新增（§3）。
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { expandAllCards = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.common_expand_arrow),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .background(MaterialTheme.colorScheme.primary, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = cardsView.hiddenCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }
            // ask_user 的选项卡：就在输入栏上方（用户 2026-10-19 点名位置）。
            // 第一百零四批：只有**普通提问**（QUESTION）还走这张卡——组授权（97）与
            // 人设提案（96）已归入上面的决策卡单卡槽（同一张 engine.choice，按 kind 分流）。
            // 第二百零三批：带 questions 的问题组走多问卡（一张卡答完、一次提交）；
            // 御批类不在此列（AskGroupRules.isGroupCard 恒 false，批准仍只认按钮）。
            controller.pendingChoice?.let { req ->
                if (com.example.zhengdao.baopu.agent.AskGroupRules.isGroupCard(req)) {
                    BaopuQuestionGroupCard(
                        request = req,
                        onSubmit = { answers -> controller.answerGroup(answers) },
                    )
                    Spacer(Modifier.height(8.dp))
                } else {
                    req.takeIf { it.kind == com.example.zhengdao.baopu.agent.AskKind.QUESTION }?.let { r ->
                        // 第二百三十七批③：求助卡（subject 锚 `help:<工具>`）走四件分区那张卡；
                        // 四件不在请求体里（放不下），从 ToolHelpPending 单槽取——对不上就退回普通选项卡。
                        val help = com.example.zhengdao.baopu.agent.ToolHelpPending
                        if (help != null && r.subject == "help:${help.tool}") {
                            BaopuHelpCard(card = help) { option -> controller.answerChoice(option.id) }
                            Spacer(Modifier.height(8.dp))
                        } else {
                            BaopuChoiceCard(request = r, onPick = { option -> controller.answerChoice(option.id) })
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
            // ── 第一百零四批：全局单卡槽（决策卡家族）──────────────────────────
            // 四类事共用一张卡；任何时刻只展示一张，其余排队（判据在 DecisionCardRules）。
            // 处理完释放、队首补位 150ms；空槽整个区不渲染。
            val decisionSpec = controller.decisionCardSpec()
            // 不抢占的登记：把「正在展示的这一件」钉住（新卡再急也排队；处理完才换）。
            // SideEffect 而不是直接写：合成期内写状态会触发额外重组，这里只要落定值。
            SideEffect { controller.noteDecisionShown(controller.decisionSlot) }
            AnimatedContent(
                targetState = decisionSpec,
                transitionSpec = {
                    fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(150))
                },
                label = "decision-slot",
            ) { spec ->
                if (spec != null) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 4.dp),
                    ) {
                        DecisionCard(
                            spec = spec,
                            onAction = { id ->
                                if (id == "tosettings") {
                                    // RETIRE 效果卡的指路钮：开设置页（屏幕层拥有开关）
                                    showSettings = true
                                } else {
                                    controller.onDecisionAction(id)
                                }
                            },
                        )
                        if (controller.decisionQueueCount > 0) {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.decision_queue_more,
                                    controller.decisionQueueCount,
                                    controller.decisionQueueCount,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
            // 「这次学到」提案卡：同一区域（输入栏上方），收尾才出、点采纳才落盘
            // （37 批学习卡，不属决策卡四变体，保持原样）
            controller.learnProposals?.let { list ->
                BaopuLearnCard(
                    proposals = list,
                    existingNames = controller.learnExistingNames,
                    onAdopt = { id -> controller.adoptLearn(id) },
                    onDismiss = { controller.dismissLearn() },
                )
                Spacer(Modifier.height(8.dp))
            }
            // 第四十批：继续说完 / 重试（只在被截断、跑挂时出现；平时不占屏幕）。
            val tailSet = tailActions(
                busy = controller.busy,
                truncated = controller.tailTruncated,
                // v2.2.5：StateFlow 不许在组合里点 .value（lint StateFlowValueCalledInComposition）；
                // 上面已经 collectAsState 收成 state，这里用它（同一次组合读到的同一个值）。
                aborted = state == RunState.ABORTED,
            )
            if (tailSet.isNotEmpty()) {
                BaopuTailActions(
                    actions = tailSet,
                    onContinue = { controller.continueTruncated() },
                    onRetry = { controller.retryLastTurn() },
                )
            }
            // 第四十批：长按用户那条消息 ⇒ 小菜单（编辑这条 / 复制）⇒ 编辑框
            menuMsg?.let { msg ->
                BaopuUserMessageMenu(
                    onEdit = {
                        controller.userMessageText(msg.id)?.let { editMsg = msg.id to it }
                        menuMsg = null
                    },
                    onCopy = {
                        controller.userMessageText(msg.id)?.let {
                            com.example.zhengdao.util.copyPlainText(context, "baopu-user-message", it)
                        }
                        menuMsg = null
                    },
                    onDismiss = { menuMsg = null },
                )
            }
            editMsg?.let { (id, seed) ->
                BaopuEditMessageDialog(
                    initial = seed,
                    onDismiss = { editMsg = null },
                    onSave = { text ->
                        controller.editUser(id, text)
                        editMsg = null
                    },
                )
            }
            // ── 题材与写法三卡（第一百九十批）──────────────────────────────
            // 紧贴输入栏上方内联展开（并 164：卡不挡输入框——本 Column 在 Composer
            // 之上，键盘弹出随 imePadding 一起顶起；不采纳也能直接打字发送）。
            // 确认前零落盘：这里的回调没有一个直接写盘，落盘只在控制器的
            // topicConfirmWrite 之后、走 179 的 BaopuLongformStore。
            // 465：依据闸拒时只留这一句人话，一张卡都不摆
            controller.topicCitationNote?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            // 547：产出卡被依据闸拦下时同样只留一句人话（判据①「不出卡并给原因」）
            controller.produceCardNote?.let { hint ->
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            controller.topicFlow?.let { flow ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 4.dp),
                ) {
                    when (flow.phase) {
                        TopicFlowPhase.SUGGEST -> BaopuTopicSuggestCard(
                            candidates = flow.candidates,
                            selected = flow.selected,
                            clashCount = flow.clashes.size,
                            exhausted = flow.batchExhausted,
                            onSelect = { controller.topicSelect(it) },
                            onChangeBatch = { controller.topicChangeBatch() },
                            onAccept = { controller.topicToStyle() },
                            onDismiss = { controller.topicDismiss() },
                            citations = controller.topicCitations,
                            citationLine = controller.topicCitationLine,
                        )

                        TopicFlowPhase.STYLE -> BaopuStyleCard(
                            styles = TopicSuggest.STYLES,
                            chosenId = flow.styleId,
                            recommendedId = controller.topicRecommendedStyleId ?: flow.styleId,
                            lastUsedId = controller.topicRecommendedStyleId,
                            onPick = { controller.topicPickStyle(it) },
                            onUseRecommended = { controller.topicUseRecommended() },
                            onShift = { controller.topicShiftStyle() },
                            onDismiss = { controller.topicDismiss() },
                        )

                        TopicFlowPhase.CONFIRM -> {
                            val topics = flow.candidates.filter { it.seed.id in flow.selected }
                            val style = TopicSuggest.styleOf(flow.styleId)
                            BaopuTopicConfirmCard(
                                topics = topics,
                                style = style,
                                dirRel = controller.topicDirRel,
                                estimate = TopicSuggest.estimate(topics.size, style),
                                onConfirm = { controller.topicConfirmWrite() },
                                onEditTopics = { controller.topicBackToSuggest() },
                                onEditStyle = { controller.topicBackToStyle() },
                                onDismiss = { controller.topicDismiss() },
                                // 第二百零二批：本轮会参考/避开哪几篇（控制器已按当前选中篇算好）
                                tasteNote = TasteProfile.cardNote(controller.tastePreview),
                                citations = controller.topicCitations,
                                citationLine = controller.topicCitationLine,
                            )
                        }

                        TopicFlowPhase.WRITING, TopicFlowPhase.DONE -> flow.writing?.let { w ->
                            BaopuTopicProgressCard(
                                writing = w,
                                onDismiss = { controller.topicDismiss() },
                                onStop = { controller.topicStopWrite() },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            BaopuComposer(
                busy = controller.busy,
                queuedCount = controller.queuedCount,
                // 第二十四批 B 段：附件随文本一起交出去（图片要落 image part）；
                // 第一百一十七批：返回值＝引擎接没接（被拒时 composer 保留原文）。
                onSend = { text, attachments -> controller.send(text, attachments) },
                onStop = { controller.stop() },
                onContinueQueue = { controller.continueQueue() },
                onClearQueue = { controller.clearQueue() },
                // 第一百七十六批：运行中插话（下一安全点生效；chip 可撤销）
                interjections = controller.interjections,
                onRevokeInterject = { controller.revokeInterject(it) },
            )
            if (showChannel) {
                val (customBase, customModel) = ProviderPrefs.storedCustom(context)
                BaopuChannelSheet(
                    currentChannelId = ProviderPrefs.currentChannelId(context),
                    customBaseUrl = customBase,
                    customModel = customModel,
                    customProtocol = ProviderPrefs.storedCustomProtocol(context),
                    onDismiss = {
                        // 取消 ⇒ 草稿作废（输入过的那串 Key 原文不留过夜），但**不改 SP**：
                        // 没点「启用」就一个字都不写，选择位还是原来那条模型。
                        ModelSheetDraft.clear()
                        showChannel = false
                    },
                    onSave = { id, key, base, model, protocol, picked ->
                        // 提交口仍然只有一个：BaopuRuntime.switchChannel ⇒ ProviderPrefs.save。
                        // 预设上点定的模型（连同那一刻的元数据）另走 saveModelOverride，
                        // 与选择位同一刻落下；自定义的模型名与协议已经在 save() 的参数里。
                        BaopuRuntime.switchChannel(context, id, key, base, model, protocol)
                        if (id != ProviderPrefs.CHANNEL_CUSTOM) {
                            ProviderPrefs.saveModelOverride(context, id, picked)
                        }
                        ModelSheetDraft.clear()
                        showChannel = false
                        onChannelChanged() // 换引擎（provider 是构造期注入；旧引擎线程闲着无害）
                    },
                )
            }
            if (showBackup) {
                BaopuBackupDialog(
                    lastExportAt = controller.backupStats.lastExportAt,
                    unexportedCount = controller.backupStats.unexported,
                    busy = controller.exportBusy,
                    onExportAll = { controller.exportOriginals(false) },
                    onExportText = { controller.exportOriginals(true) },
                    onDismiss = { showBackup = false },
                )
            }
            if (showExtract) {
                BaopuExtractSheet(onDismiss = { showExtract = false })
            }
            if (showNovel) {
                BaopuNovelSheet(
                    workspaceRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(context),
                    onDismiss = { showNovel = false },
                    onCreate = { title ->
                        showNovel = false
                        controller.send("新建小说《$title》，每章目标 3000 字；先建项目，再写第一章。")
                    },
                )
            }
            // 清单面板（曾于 286 批挂在抽屉「技能」下面）：第六百七十四单起入口并入律令，
            // 挂载点只剩 SettingsScreen 那一处——本页不再挂（两处挂载＝两套会漂的入口）。
            if (showSettings) {
                BaopuSettingsScreen(
                    onDismiss = { showSettings = false },
                    onOpenSessionLibrary = { showSettings = false; showSessionLibrary = true },
                    // 第一百九十八批 §1⑤ 回跳路径①：搜索命中→产生它的那个会话。
                    // 走 [BaopuChatController.requestOpenSession] 那条既有的门（别的会话在跑 ⇒ 只出确认卡，
                    // 不停任何东西），不在这儿另造一套切换；先关设置页，那张卡才露得出来。
                    onOpenSession = { sid -> showSettings = false; controller.requestOpenSession(sid) },
                )
            }
            // ── 第一百零四批：决策中心（顶栏盾牌；四页签）────────────────────
            if (showDecisionCenter) {
                DecisionCenterScreen(
                    controller = controller,
                    onDismiss = { showDecisionCenter = false },
                    onOpenSettings = { showDecisionCenter = false; showSettings = true },
                    // 第二百零八批：记录页里产物类那一跳——回收站在抽屉里（同一个面板），
                    // 所以「跳回原上下文」＝收决策中心、开抽屉（不新开页）。
                    onOpenTrash = {
                        showDecisionCenter = false
                        scope.launch { drawerState.open() }
                    },
                )
            }
            // ── 第三百二十二批：治理中心（抽屉入口；只读三块）──
            if (showGovernanceCenter) {
                GovernanceCenterScreen(
                    controller = controller,
                    onDismiss = { showGovernanceCenter = false },
                    // 544 第二段：收屏 → 切会话 → 记目标（滚动在消息刷回来之后做）。
                    // busy 时 openSession 会静默不动（全局单活跃门）⇒ 先如实说一句，不假装跳了。
                    onJumpToSource = { jump ->
                        if (controller.busy) {
                            Toast.makeText(
                                context,
                                R.string.gc_ledger_jump_busy,
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            showGovernanceCenter = false
                            if (controller.sessionId != jump.sessionId) controller.openSession(jump.sessionId)
                            pendingJump = jump
                        }
                    },
                )
            }
            // 高风险采纳的二次确认层（验收 #8：无确认不可采纳；完整前后对比）
            // 618：两侧正文都取 `pendingAdoptDiff`（＝写盘那份算法的输出），不再拿候选里那一段顶替「后」。
            controller.pendingAdoptConfirm?.let {
                AlertDialog(
                    onDismissRequest = { controller.dismissAdoptConfirm() },
                    title = { Text(stringResource(R.string.decision_adopt_confirm_title)) },
                    text = {
                        Column {
                            Text(
                                text = stringResource(R.string.decision_adopt_confirm_body),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = stringResource(R.string.decision_adopt_confirm_before),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = controller.pendingAdoptDiff?.before?.ifEmpty {
                                    stringResource(R.string.decision_adopt_none)
                                } ?: stringResource(R.string.decision_adopt_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.decision_adopt_confirm_after),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                // 618：这里以前直接渲染候选里那一段「要追加的正文」，
                                // 与「采纳前」的盘上全文对不上 ⇒ 现在取的是**真会写进去的那份正文**。
                                text = controller.pendingAdoptDiff?.after
                                    ?: stringResource(R.string.decision_adopt_none),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { controller.confirmAdoptSuggestion() }) {
                            Text(
                                stringResource(R.string.decision_adopt_confirm_ok),
                                color = zhengdaoErrorText(),
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { controller.dismissAdoptConfirm() }) {
                            Text(stringResource(R.string.decision_adopt_confirm_cancel))
                        }
                    },
                )
            }
            if (showSessionLibrary) {
                BaopuSessionLibraryScreen(
                    controller = controller,
                    onDismiss = { showSessionLibrary = false },
                )
            }
            // 第二百零五批：技能列表页（抽屉「技能」进；Dialog 本体在 SkillLibraryScreen.kt，
            // 与会话库同一模式——浮层各守各的文件）。
            if (showSkillLibrary) {
                SkillLibraryDialog(
                    controller = controller,
                    onDismiss = { showSkillLibrary = false },
                )
            }
            // 第三十八批 B 段：产物只读查看器（点产物片才开，**不自动开**）。
            // Dialog 本体在新文件 BaopuArtifactViewer.kt：`BaopuMessageList.kt` 有门禁
            // 钉着「整文件只应有 1 处 Dialog(」（BaopuImageGridTest G5），别处的浮层
            // 也都各自守着自己的文件——查看器同样一处。
            controller.viewingArtifact?.let { rel ->
                BaopuArtifactViewer(
                    root = BaopuWorkspace.hostDir(context),
                    relPath = rel,
                    onDismiss = { controller.closeArtifact() },
                )
            }
            // ── 会话行菜单（1315）：长按／右滑都出这一张，先给「重命名」，删除在最后 ──────
            // 判据 R4：长按不再是"直接弹删除"。这里也不关抽屉——改完名列表当场重读，人看得见。
            menuRow?.let { row ->
                SessionRowMenuDialog(
                    title = row.title,
                    onRename = {
                        menuRow = null
                        renameRow = row
                    },
                    onDelete = {
                        // 破坏性动作走原来那道确认卡：关抽屉 ⇒ 问人 ⇒ 确认才真删。
                        val ws = menuRowWs
                        menuRow = null
                        scope.launch { drawerState.close() }
                        deleteRow = row
                        deleteRowWs = ws
                    },
                    onDismiss = { menuRow = null },
                )
            }
            renameRow?.let { row ->
                SessionRenameDialog(
                    initial = row.title,
                    onSave = { title ->
                        renameRow = null
                        if (controller.renameSession(row.id, title)) {
                            // 改名成功才重读：失败时列表保持原样，配下面那条 toast（不许"看着改了"）。
                            drawerTick++
                        } else {
                            Toast.makeText(
                                context,
                                res.getString(R.string.baopu_session_rename_failed),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    onDismiss = { renameRow = null },
                )
            }
            // ── 会话删除确认卡（走修好 compression 的 deleteSession）────────────────
            deleteRow?.let { row ->
                AlertDialog(
                    onDismissRequest = { deleteRow = null },
                    title = { Text(stringResource(R.string.baopu_delete_session_title)) },
                    text = { Text(stringResource(R.string.baopu_delete_session_body_ws, row.title, deleteRowWs, row.timeText)) },
                    confirmButton = {
                        TextButton(onClick = {
                            val id = row.id
                            deleteRow = null
                            if (!controller.deleteSession(id)) {
                                Toast.makeText(context, res.getString(R.string.baopu_delete_session_failed), Toast.LENGTH_SHORT).show()
                            }
                        }) { Text(stringResource(R.string.baopu_delete_session_confirm)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { deleteRow = null }) { Text(stringResource(R.string.baopu_delete_session_cancel)) }
                    },
                )
            }
            // ── 「切换工作区」页（1315）：点文件夹名／按「圆里加号」都落到这里 ────────
            // 判据 R3：**「当前工作区 X → 切到 Y」同屏写在一起**，再给人一个明确的按钮。
            // 已是当前工作区 ⇒ 只报状态（不假装"切了一下"、也不跳设置页），按钮只有「知道了」。
            switchTarget?.let { node ->
                val currentLabel = drawerNodes.firstOrNull { it.isCurrent }?.label.orEmpty()
                AlertDialog(
                    onDismissRequest = { switchTarget = null },
                    title = {
                        Text(
                            stringResource(
                                if (node.isCurrent) {
                                    R.string.baopu_switch_ws_here_title
                                } else {
                                    R.string.baopu_switch_ws_title
                                },
                            )
                        )
                    },
                    text = {
                        Text(
                            if (node.isCurrent) {
                                stringResource(R.string.baopu_switch_ws_here_body, currentLabel, node.fullPath)
                            } else {
                                // 目标路径单起一行：两个名字都在这一句里，路径跟着目标走（别让人猜切到哪）。
                                stringResource(
                                    R.string.baopu_switch_ws_from_body,
                                    currentLabel,
                                    node.label,
                                ) + "\n" + node.fullPath
                            }
                        )
                    },
                    confirmButton = {
                        if (node.isCurrent) {
                            TextButton(onClick = { switchTarget = null }) {
                                Text(stringResource(R.string.common_got_it))
                            }
                        } else {
                            TextButton(
                                onClick = {
                                    switchTarget = null
                                    // 第四百三十四批：切工作区＋留痕＋开新会话那一串收进 `BaopuNewSession`
                                    // （默认工作区那一行不是「自定义路径」⇒ 走 mode=default，其余走 setCustom，
                                    // 两条都要留痕——原来这三行在三个地方各抄一遍）。
                                    openInWorkspace(
                                        if (node.unknown) NewSessionWhere.DefaultWorkspace
                                        else NewSessionWhere.Folder(node.fullPath)
                                    )
                                },
                            ) { Text(stringResource(R.string.baopu_switch_ws_confirm)) }
                        }
                    },
                    dismissButton = {
                        if (!node.isCurrent) {
                            TextButton(onClick = { switchTarget = null }) {
                                Text(stringResource(R.string.baopu_switch_ws_cancel))
                            }
                        }
                    },
                )
            }
            // ── 「工作区」标题右侧的 ＋：选一个文件夹加进工作区 ──────────────
            if (addWorkspaceOpen) {
                WorkspaceFolderPicker(
                    onDismiss = { addWorkspaceOpen = false },
                    onPick = { path ->
                        addWorkspaceOpen = false
                        openInWorkspace(NewSessionWhere.Folder(path))
                    },
                )
            }
            // ── 单活跃门的确认卡（第二十九批 B 段）────────────────────────
            // 另一个会话在跑时点它的会话行 ⇒ 只出这张卡，**绝不停任何东西**：
            // engine.stop() 只在 confirmButton（用户点「停掉并切过来」）里调；
            // 点「取消」或直接关掉（onDismissRequest）都只收卡。
            // 为什么用 AlertDialog 而不是底部卡：底部卡片区（BaopuConfirmCard）跟着引擎的
            // run 走，这张是壳层自己的一次性问答，不占操作卡队列、也不进 actionCardsPresent。
            controller.sessionSwitchAsk?.let { ask ->
                AlertDialog(
                    onDismissRequest = { controller.dismissSessionSwitch() },
                    title = { Text(stringResource(R.string.baopu_switch_title)) },
                    text = {
                        Text(stringResource(R.string.baopu_switch_desc, ask.runningTitle, ask.targetTitle))
                    },
                    confirmButton = {
                        TextButton(onClick = { controller.acceptSessionSwitch() }) {
                            // 「停掉」是破坏性动作 ⇒ 语义红走仓库唯一口径（ErrorTextContrastGuardTest：
                            // 文字不许直接吃 colorScheme.error，3.55:1 不达正文 AA 4.5:1）。
                            Text(
                                stringResource(R.string.baopu_switch_confirm),
                                color = zhengdaoErrorText(),
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { controller.dismissSessionSwitch() }) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                )
            }
            // ── 717：外发花费预算「预算已用尽」卡（独立宿主文件，不新增 Dialog( 字面量）──
            SpendBudgetCardHost()
                }   // 131 批 UI-D4：新增的内容 Column（顶栏下缘以下）收尾
            }       // 131 批 UI-D4：ModalNavigationDrawer 内容 lambda 收尾
        }
    }
}

/**
 * 列表是否贴底（第十八批-B）：**最后一项可见即算贴底**——露个头也算贴着，
 * 手机上好点（差一像素不算「划上去」就不弹浮标，太神经刀）。
 *
 * 读的是 Compose 布局状态 ⇒ 不是纯函数；纯判据在
 * [com.example.zhengdao.ui.baopu.BaopuChatScroll.shouldFollow]。
 */
private fun LazyListState.isAtBottom(): Boolean {
    // 2026-10-18 真机修正：原口径「最后可见项 index == 总数-1」，而抱朴的「一轮」是
    // 一条很高的 item ⇒ 用户往上翻时最后那项**仍然可见**（只是顶部露一角）⇒ 判定恒为
    // "在底部"，autoScroll 永远 true、「⬇ 回到最新」永远不出现（用户实测：上滑也没有）。
    // 改用 Compose 官方口径：还能不能继续往下滚。
    return !canScrollForward
}

/**
 * 「已压缩」细条（第十三批 §4.4）。
 *
 * 三条规定都在这一小块里：
 * 1. 文案照派工单：`已压缩 M 条早期消息 · 摘要 x 字`（走 `strings.xml`，不拼中文）；
 * 2. **点开才展开**摘要全文（`labelSmall`；[SelectionContainer] 让它可以长按选中复制——
 *    派工单要的「可复制」不靠加按钮，不加按钮就不加按钮）；
 * 3. **不给「取消压缩」「删除原始消息」**（本单不做回滚；原始消息仍在库里，
 *    用户点开这里能回看的只是摘要）。
 */
/**
 * 顶栏徽标区那张名单里，哪些家**此刻真有 Key**（第四百三十四批）。
 *
 * 预设看 Key 池（[ProviderPrefs.storedKey] 空或坏池都回 null ⇒ 就是没配）；自定义看
 * `resolve` 的那三条——base、model、Key 三件齐才算配上（缺任一件，[ProviderPrefs.current]
 * 根本不会落在 custom 上，把它列成"能切"就是骗人）。
 * 这里只读不写；Key 只在 `isNullOrBlank` 那一判里过一下，**不进任何日志、不进 state**。
 */
private fun configuredProviderIds(context: Context): Set<String> {
    val presets = Providers.all().mapNotNull { preset ->
        if (ProviderPrefs.storedKey(context, preset.id).isNullOrBlank()) null else preset.id
    }.toSet()
    val (customBase, customModel) = ProviderPrefs.storedCustom(context)
    val customReady = !ProviderPrefs.storedKey(context, ProviderPrefs.CHANNEL_CUSTOM).isNullOrBlank() &&
        !customBase.isNullOrBlank() && !customModel.isNullOrBlank()
    return if (customReady) presets + ProviderPrefs.CHANNEL_CUSTOM else presets
}

/**
 * 顶栏模型名区那张名单：**已经知道的**那些模型，一个都不联网拉。
 *
 * 两格来源＋正在用的那一条（[BaopuTopBarRules.modelRows] 里补齐并去重）：
 * 预设自带的短名单（[ModelPickerRules.presetModels]）＋ 第一百三十一批那份**进程内**清单缓存
 * （开过一次设置页的「选模型」就有，没开就是空）。
 * 顶栏不发网络请求——「顺手拉一次全量」就是把设置页搬上来，派工单明令不许；
 * 所以这张名单可能只有一条，那也是**真的**那一条，不是一条编出来的。
 */
private fun topBarModelIds(provider: Provider): List<String> {
    val cached = ModelCatalogCache.cached(provider.baseUrl, neverCache = provider.builtinFree)
        .map { entry -> entry.id }
    return ModelPickerRules.presetModels(provider) + cached
}

/**
 * 自定义网关在顶栏名单上的那一行叫什么（第四百三十四批）。
 *
 * 没填接口地址 ⇒ null ⇒ 名单里**不摆这一家**（摆一个连地址都没有的网关就是骗人）；
 * 有地址 ⇒ 走设置页同一个美化口径（`companyOfHost`：`api.deepseek.com` → DeepSeek）。
 * 顶栏不摆整串地址——那是地址，不是名字。
 */
private fun customChannelLabel(context: Context): String? {
    val base = ProviderPrefs.storedCustom(context).first?.trim().orEmpty()
    return base.takeIf { it.isNotEmpty() }?.let(ModelPickerRules::companyOfHost)
}

@Composable
internal fun BaopuCompressedBar(note: BaopuChatController.CompressionNote) {
    var expanded by remember { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = pluralStringResource(R.plurals.baopu_compressed_bar, note.count, note.count, note.summary.length),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (expanded) {
                SelectionContainer {
                    Text(
                        text = note.summary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}
