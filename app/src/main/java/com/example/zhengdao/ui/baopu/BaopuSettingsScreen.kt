// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：派工单第十八批 §2.1（A 段：抱朴设置归位）。
// 三块（工具开关 / 模型参数 / 思考深度）从 ui/SettingsDataActivity.kt **原样搬入**
// （含状态读取、保存、提示文案——派工单明令「不要只搬 UI」），另加两处本批新增：
// 1. 工具卡尾部两行**只读**说明（read / bash 免费通道兼容别名，§2.1-4 选「只读展示
//    『由通道决定』」——理由：别名归引擎管（BaopuRuntime，本批禁改），read 跟随
//    read_file 的开关（独立开关＝给「绕开开关」开洞，引擎注释明令禁止）、bash 恒拒
//    （本 App 不提供 shell），给它们做开关都是假开关；
// 2. 思考深度卡加一句提示：只有 DeepSeek 通道会带上这个参数（§2.1-5，此前「选了不
//    生效」这件事模型知道、用户不知道）。
//
// 承载方式：BaopuScreen 抽屉「抱朴设置」**直达本页**——页内全屏浮层，与章节抽取 /
// 备份原件 / 换通道同一模式（BaopuScreen 的 showExtract/showBackup/showChannel）。
// 不新建 Activity：AndroidManifest.xml 本批禁改，新增 Activity 必须动清单。
//
// 第八十一批（§B 80 延伸）：五条纯判据（折叠摘要 ①、取组序 ②、组标题 ③、默认可见提示 ④、
// 作用域→人设层 ⑤）等值搬进 ui/baopu/BaopuSettingsRules.kt，本页只留调用；布局、文案、
// prefs 读写点、写盘口一个没动（清单与方法盘点写在那个文件的文件头）。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import android.widget.Toast
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import android.content.res.Resources
import android.content.Context
import java.io.File
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.zhengdao.R
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.BaopuWorkspace
import com.example.zhengdao.baopu.ImpactPrefs
import com.example.zhengdao.baopu.subconscious.InspirationSwitch
import com.example.zhengdao.baopu.subconscious.SilentRecallSwitch
import com.example.zhengdao.baopu.MemoryScope
import com.example.zhengdao.baopu.ModelParams
import com.example.zhengdao.baopu.PersonaApplyResult
import com.example.zhengdao.baopu.PersonaBackup
import com.example.zhengdao.baopu.PersonaBackupResult
import com.example.zhengdao.baopu.PersonaCapacity
import com.example.zhengdao.baopu.PersonaChangeLedger
import com.example.zhengdao.baopu.PersonaConsent
import com.example.zhengdao.baopu.PersonaFiles
import com.example.zhengdao.baopu.PersonaLayer
import com.example.zhengdao.baopu.PersonaPackError
import com.example.zhengdao.baopu.PersonaPackPayload
import com.example.zhengdao.baopu.PersonaPackPrefs
import com.example.zhengdao.baopu.PersonaPackResult
import com.example.zhengdao.baopu.PersonaPackRules
import com.example.zhengdao.baopu.PersonaPackStore
import com.example.zhengdao.baopu.PersonaPackSummary
import com.example.zhengdao.baopu.PersonaPatch
import com.example.zhengdao.baopu.PersonaPatchApply
import com.example.zhengdao.baopu.PersonaPatchScope
import com.example.zhengdao.baopu.PersonaSection
import com.example.zhengdao.baopu.PersonaSectionKind
import com.example.zhengdao.baopu.PersonaRules
import com.example.zhengdao.baopu.SkillRules
import com.example.zhengdao.baopu.SkillScope
import com.example.zhengdao.baopu.SkillStore
import com.example.zhengdao.baopu.agent.AskHabitSwitch
import com.example.zhengdao.baopu.pack.ContentPackGate
import com.example.zhengdao.baopu.promptexport.PromptExport
import com.example.zhengdao.baopu.state.fiction.FictionModeGate
import com.example.zhengdao.baopu.agent.PersonaApprovalCard
import com.example.zhengdao.baopu.agent.ToolGroup
import com.example.zhengdao.baopu.agent.ToolGroupAudit
import com.example.zhengdao.baopu.agent.ToolGroupTable
import com.example.zhengdao.baopu.eval.ProdEvalSettings
import com.example.zhengdao.trigger.TriggerRunner
import com.example.zhengdao.trigger.TriggerSource
import com.example.zhengdao.trigger.TriggerSwitch
import com.example.zhengdao.baopu.kernel.KernelAudit
import com.example.zhengdao.core.RunLog
import com.example.zhengdao.core.TimeFormats
import com.example.zhengdao.ui.FilterChip2
import com.example.zhengdao.ui.InfoRow
import com.example.zhengdao.ui.SectionCard
import com.example.zhengdao.ui.SettingsSubPage
import com.example.zhengdao.ui.WorkspaceFolderPicker
import com.example.zhengdao.ui.theme.zhengdaoErrorText
import com.example.zhengdao.ui.theme.zhengdaoSwitchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 抱朴设置页（第十八批 A 段）：三块归位 ＋ read/bash 只读说明 ＋ 思考深度提示。 */
@Composable
internal fun BaopuSettingsScreen(
    onDismiss: () -> Unit,
    onOpenSessionLibrary: () -> Unit = {},
    /** 第一百九十八批 §1⑤ 回跳路径①：全手机搜索那张卡用它跳回产生文件的会话（默认不给＝按钮不出现）。 */
    onOpenSession: (Long) -> Unit = {},
) {
    val ctx = LocalContext.current
    val res = LocalResources.current
    // 承载方式（2026-10-18 真机修正）：必须用 **Dialog 全屏**，不能直接摆在 BaopuScreen 的
    // Column 里——实测那样只在对话与输入框之间挤出一条，聊天还露在外面上下两端。
    // 与 BaopuExtractSheet 同一条路子（Dialog 是真窗口），宽度默认受限故关掉 usePlatformDefaultWidth。
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = true),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            SettingsSubPage(title = stringResource(R.string.baopu_drawer_settings), onBack = onDismiss) {

            // ── 抱朴工具（第一百四十一批 §8：长列表 → 一张摘要卡）──
            // 定位：抱朴页里那个 agent 能用哪些工具，由用户在这里决定。
            // 三条口径（派工单原话级）：
            // 1. 关掉的工具**不进发给模型的 tools 数组**——模型根本看不见；
            // 2. 模型若仍幻觉调用被关的工具，回一条工具结果「该工具已被用户关闭」，
            //    **不许自动打开**；
            // 3. 默认五个全启用（read_file / list_dir / search_in_files / file_info / write_file）。
            //
            // 141 批把「每组一行开关 ＋ 行内展开成员 ＋ 三段落说明」整段换成 §8 的摘要卡：
            // 收起只有一行三个数字，点开只列**要你处理**的组。**成员名单不进 UI**
            // （用户原话「谁关心你具体是哪些工具啊」）⇒ 单工具开关一并退役，组级开关是唯一入口。
            var toolTick by remember { mutableIntStateOf(0) }
            var toolRowsOpen by rememberSaveable { mutableStateOf(false) }
            // 开关存储（热读热写：改完下一轮请求的 tools 数组就变）。第五十九批两条仍生效：
            // 1. **这里不造注册表**（`BaopuRuntime.registry` 会把全局 CapabilitiesTool.sink
            //    指到自己身上，设置页那张临时注册表 `currentSessionId` 是 NO_SESSION ⇒
            //    用户开过一次设置页后，模型 `capabilities(enable=…)` 就写进 -1 那一格）。
            //    开关语义 `isEnabled(n) == !prefs.isDisabled(n)` 完全等价 ⇒ 直接读 prefs。
            // 2. **分组只从那张唯一的分组表读**（[ToolGroupTable]），不新造第二张组表。
            //
            // 九个组 × 每个成员一次 isDisabled 全在一次快照里读齐（`toolTick` 订阅），
            // 不给每个组各留一个 remember —— 那是九个刷新源，迟早有一个不跟手。
            val prefs = remember { BaopuRuntime.toolPrefs(ctx) }
            val toolGroups = remember { baopuSwitchableGroups(ToolGroup.values()) }
            val approvedGroups = remember(toolTick) { prefs.approvedGroups() }
            val disabledGroupSet = remember(toolTick) { prefs.disabledGroups() }
            val disabledNameSet = remember(toolTick) { prefs.disabledNames() }
            val toolStateOf: (ToolGroup) -> BaopuGroupState = { group ->
                baopuGroupState(
                    defaultVisible = group in ToolGroup.DEFAULT_VISIBLE,
                    approved = group in approvedGroups,
                    disabled = group in disabledGroupSet,
                )
            }
            // 542：这里改读 displayNamesOf（＝那张表去掉免解锁那几件）——
            // 用户口径「设置页工具组里移掉 board_read/board_write 两行」。仍是**同一次**从
            // 唯一那张分组表读、仍是页面里唯一那处读取点，只是念名字时少念两件
            // （注册、分组、RiskMatrix 行全都在，`ToolGroupTable.namesOf` 的真值没动）。
            val toolMembersOf: (ToolGroup) -> List<String> = { ToolGroupTable.displayNamesOf(it) }
            val toolIsDisabled: (String) -> Boolean = { it in disabledNameSet }
            val toolSummary = BaopuToolArea.summarize(toolGroups, toolStateOf, toolMembersOf, toolIsDisabled)
            val toolRows = BaopuToolArea.rowsOf(toolGroups, toolStateOf, toolMembersOf, toolIsDisabled)

            Column(modifier = Modifier.fillMaxWidth()) {
                // 卡外组标签：与 [SectionCard] 的标题同款（本区换的是卡片本体，标签位置不换）
                Text(
                    text = stringResource(R.string.baopu_tools_card),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
                )
                // 档位＝信息卡（《纸墨黛青》§6.1）：纸深底 ＋ 只左边 4dp 黛青竖条，**不描四边**
                // （描四边＝行动卡语义，会与「等你动手」混淆）。这里刻意用 [BaopuInfoContainer]
                // 而不是 [SectionCard]：后者是白底 0.5dp 发丝边，两层叠起来就是两种边界位置。
                BaopuInfoContainer {
                    // 摘要行：整行可点＝展开／收起（热区 ≥48dp）。**不设 maxLines**——
                    // 200% 字号下宁可折两行也不许裁字（派工单设计约束第 4 条）。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { toolRowsOpen = !toolRowsOpen },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.baopu_tools_summary,
                                toolSummary.groupOnCount,
                                toolSummary.toolCount,
                                toolSummary.groupOnCount,
                                toolSummary.pendingGroupCount,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(
                                if (toolRowsOpen) R.string.common_collapse_arrow else R.string.common_expand_arrow,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (toolRowsOpen) {
                        if (toolRows.isEmpty()) {
                            Text(
                                text = stringResource(R.string.baopu_tools_rows_empty),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        toolRows.forEach { row ->
                            val tone = baopuToolRowTone(row.state)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // 组行命中 ≥48dp（派工单设计约束第 3 条）
                                    .heightIn(min = 64.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(baopuGroupTitle(row.group)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = when (tone) {
                                            BaopuToolRowTone.Pending ->
                                                stringResource(R.string.baopu_tools_row_pending)
                                            BaopuToolRowTone.Closed ->
                                                stringResource(R.string.baopu_tools_row_closed)
                                            BaopuToolRowTone.Partial ->
                                                pluralStringResource(R.plurals.baopu_tools_row_partial, row.offCount, row.offCount)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = when (tone) {
                                            // 琥珀 #856018（纸深底 4.66:1，§2.1 第 2 条）只给「等你点头」
                                            BaopuToolRowTone.Pending -> MaterialTheme.colorScheme.tertiary
                                            BaopuToolRowTone.Closed, BaopuToolRowTone.Partial ->
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                                Switch(
                                    checked = baopuGroupSwitchOn(row.state),
                                    onCheckedChange = { want ->
                                        prefs.setGroupApproved(row.group, want && row.group !in ToolGroup.DEFAULT_VISIBLE)
                                        prefs.setGroupDisabled(row.group, !want)
                                        if (want) {
                                            // 141：单工具开关随成员名单一起退役（§8）⇒ 组开关打开时把
                                            // 组内「被单独关掉」的成员一并清掉。否则用户以前关过的那几个
                                            // 工具**再也开不回来**（界面里已经没有它们的开关了）。
                                            toolMembersOf(row.group).forEach { prefs.setDisabled(it, false) }
                                        }
                                        if (!want) BaopuRuntime.toolUnlocks(ctx).relockAll(listOf(row.group))
                                        // 审计自带落盘（ToolGroupAudit.manual 的 `.also { emit }` 走
                                        // sink=RunLog）；这里再 RunLog.log 一次就是双写
                                        // （2026-10-21 真机：一次点击两条一模一样的 [group] 行）。
                                        ToolGroupAudit.manual(row.group, want)
                                        toolTick++
                                    },
                                    colors = zhengdaoSwitchColors(),
                                )
                            }
                        }
                    }
                }
                // ── read / bash（第十八批 §2.1-4：只读展示「由通道决定」）──
                // 这两个名字不在 [BaopuToolCatalog.ENTRIES] 里（引擎侧的免费通道兼容别名：
                // read 跟随 read_file 的开关，bash 恒拒），所以没有开关可给——在此明说，
                // 不再「模型看得见、用户管不着」。它们**在摘要卡外**：不是组，塞进卡里会让
                // 「卡里全是组」这条读数失真。
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.baopu_tools_alias_read),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.baopu_tools_alias_read_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.baopu_tools_alias_bash),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(R.string.baopu_tools_alias_bash_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // ── 文件操作记录（第二百八十七批）──
            // 287 把工作区降级成"默认落点"：干活全盘可读写，产物默认落工作区。
            // 安全不靠开关（**律令页不再有任何权限开关**），靠三条默认行为：
            // ① 删/移必确认 ② 覆盖前备份（>5MB 说明） ③ 系统与凭据目录一律拒。
            // 这张卡是第 ④ 条：可审计——每笔文件操作一行（路径＋用途），30 天可回放。
            FileOpCard()

            Spacer(Modifier.height(12.dp))

            // ── 历史会话（第二百八十六批：把这条入口接回来）──────────────────────
            // 背景：c87d9dce 删过这里那张「会话记录」卡（一条条删太累，删除改到抽屉长按），
            // 但 `onOpenSessionLibrary` 形参留着、页面 `BaopuSessionLibraryScreen` 也留着 ⇒
            // 结果是**那个页面全仓没有任何入口**（唯一置 true 的地方就是这个从不触发的回调）。
            // 本批按用户 2026-10-29 的裁定接回，但**不复活旧卡**（`baopu_session_manage_card`
            // 的缺席由 BaopuSessionTreeTest 钉着）：这里只做一行「打开历史会话」的跳转，
            // 删除仍在抽屉里长按会话行 —— 与那条裁定不冲突。
            SectionCard(stringResource(R.string.baopu_settings_session_card)) {
                Text(
                    text = stringResource(R.string.baopu_settings_session_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onOpenSessionLibrary) {
                    Text(stringResource(R.string.baopu_settings_session_open))
                }
            }

            // ── 提示词诊断件（第一千三百二十七批）：隐私开关＋状态＋清除 ──────────────
            // 病根（1300 之后）：user 段捕获有价值，但写入口只有调试手段（adb 改 SP），
            // 日常用 Debug 包时用户的原话会被复制进本机诊断缓存，用户既看不见也关不掉。
            // 这张卡只做三件：① 可见开关（写 SP 的唯一 UI 入口）② 当前状态（开/关＋上次捕获）
            // ③ 清除上一轮五份诊断件（连内存缓存一起清，防止「导出上一次」把原话复活）。
            // 边界：不改捕获内容结构（五份文件、每轮覆盖、user 段九个行头原样）。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_prompt_export_card)) {
                // 现读现写：开关一拨，下一轮请求就按新值走（引擎每轮现读 SP）。
                var exportOn by remember { mutableStateOf(PromptExport.enabledNow(ctx)) }
                var statusTick by remember { mutableIntStateOf(0) }
                var clearNote by remember { mutableStateOf<String?>(null) }
                val status = remember(statusTick, exportOn) { PromptExport.statusNow(ctx) }
                Text(
                    text = stringResource(R.string.baopu_prompt_export_desc),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_prompt_export_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_prompt_export_policy),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = status.enabled,
                        onCheckedChange = { want ->
                            if (PromptExport.setEnabled(ctx, want)) {
                                exportOn = want
                                statusTick++
                                clearNote = null
                            }
                            RunLog.log("抱朴设置：提示词诊断件捕获 = $want（SP ${PromptExport.SWITCH_FILE}/${PromptExport.SWITCH_KEY}）")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
                InfoRow(
                    stringResource(R.string.baopu_prompt_export_state),
                    stringResource(
                        if (status.enabled) R.string.baopu_prompt_export_on else R.string.baopu_prompt_export_off,
                    ),
                )
                InfoRow(
                    stringResource(R.string.baopu_prompt_export_last),
                    status.lastCaptureMs?.let { TimeFormats.minuteStamp(it) }
                        ?: stringResource(R.string.baopu_prompt_export_never),
                )
                TextButton(
                    onClick = {
                        val removed = PromptExport.clear(ctx)
                        statusTick++
                        clearNote = res.getString(
                            if (removed > 0) R.string.baopu_prompt_export_cleared else R.string.baopu_prompt_export_none,
                            removed,
                        )
                        RunLog.log("抱朴设置：清除提示词诊断件 = $removed 份")
                    },
                ) {
                    Text(stringResource(R.string.baopu_prompt_export_clear))
                }
                clearNote?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // ── 模型参数（刀 3 B 段 · 第十四批 J12：只读展示，不许编数）──（原样搬入）
            // 定位：当前通道向服务端声明的两个硬参数。没声明 ⇒ 「未声明」——
            // **不许显示 0 或 128000**：0 是「确实是 0」、128000 是已作废的旧回退值，
            // 两种都是编数（派工单 J12 原话级）。
            SectionCard(stringResource(R.string.baopu_params_card)) {
                val summary = remember {
                    ModelParams.summaryOf(
                        BaopuRuntime.provider(ctx),
                    )
                }
                InfoRow(
                    stringResource(R.string.baopu_params_window),
                    summary.window ?: stringResource(R.string.baopu_params_undeclared),
                )
                InfoRow(
                    stringResource(R.string.baopu_params_max_output),
                    summary.maxOutput ?: stringResource(R.string.baopu_params_undeclared),
                )
            }

            // ── 思考深度（刀 3 B 段 · 第十四批 C 段：关/低/高/最高 四档）──（原样搬入 ＋ 提示）
            // 两条口径（派工单原话级）：
            // 1. 改完**下一轮**生效——LlmClient 每轮现读档位，不用重建任何东西；
            // 2. 只对「声明了 effort」的通道有实效（DeepSeek 预设声明了；其余通道
            //    不瞎发这个字段，选了也不发——见 ModelParams KDoc 的分界）。
            // 第十八批 §2.1-5：第 2 条此前只写在代码注释里，界面上补一句（J7）。
            SectionCard(stringResource(R.string.baopu_effort_card)) {
                val provider = BaopuRuntime.provider(ctx)
                var effortId by remember {
                    mutableStateOf(
                        ModelParams.uiEffort(
                            ModelParams.storedEffort(ctx),
                            provider.reasoningEffort,
                        ),
                    )
                }
                Text(
                    text = stringResource(R.string.baopu_effort_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.baopu_effort_deepseek_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ModelParams.EFFORT_LEVELS.forEach { level ->
                        FilterChip2(
                            label = stringResource(effortLabel(level)),
                            selected = level == effortId,
                        ) {
                            effortId = level
                            ModelParams.saveEffort(ctx, level)
                        }
                    }
                }
            }

            // ── 生产评测（第一百六十八批：eval_prod_on 写入口；派工单 §2）──
            // 定位：周期性用当前通道跑一轮迷你评测，给进化建议供「个人生产证据」。
            // 默认关；关掉时零读用例、零请求、零写文件（ProdEvalGate＋execute 的计数器假件钉着）。
            // 写口只有这一个（[ProdEvalSettings.set]）——没有 devMode/adb/环境变量旁路；
            // 跑到只记录：不阻塞聊天、不回滚、不改人设/技能。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_eval_prod_card)) {
                var prodEvalOn by rememberSaveable { mutableStateOf(ProdEvalSettings.get(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 命中 ≥48dp（派工单设计约束第 3 条）
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_eval_prod_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_eval_prod_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = prodEvalOn,
                        onCheckedChange = { want ->
                            ProdEvalSettings.set(ctx, want)
                            prodEvalOn = want
                            RunLog.log("抱朴设置：周期性生产评测 = $want（会话收尾触发，24h 至多一次，烧额度）")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 记忆修剪（第七百五十八批：757 图纸 §2.1 施工；三控件＋已退役入口）──
            // 判据层零改动：三键写口全在 PruneSettings，门槛在 PruneGates；本页只拨开关。
            BaopuPruneSettingsSection()

            // ── 影响提示（第二百二十批；派工单 §2.5）──
            // 定位：**只管显不显示那一行小字**。开关关掉 ⇒ 控制器连算都不算
            // （`queueImpactPreview` 第一行就是它），行为与本批之前逐字节一致。
            // 它不改任何确认/权限判据：该问的照问，该拦的照拦。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_impact_card)) {
                var impactOn by rememberSaveable { mutableStateOf(ImpactPrefs.get(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_impact_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_impact_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = impactOn,
                        onCheckedChange = { want ->
                            ImpactPrefs.set(ctx, want)
                            impactOn = want
                            RunLog.log("抱朴设置：显示影响提示 = $want")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 灵感闪回（534·第六百七十七批）：默认开（可关）──
            // 定位：关掉 ⇒ 唤醒口连算都不算（refreshInspirationRows 第一行就是它），
            // 行为与本批之前逐字节一致。它不管「记灵感」——那是用户主动的行为，
            // 关的是「浮出」这一半（三重命中＋每天 ≤1 次的自动唤回）。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_inspiration_card)) {
                var inspOn by rememberSaveable { mutableStateOf(InspirationSwitch.get(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_inspiration_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_inspiration_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = inspOn,
                        onCheckedChange = { want ->
                            InspirationSwitch.set(ctx, want)
                            inspOn = want
                            RunLog.log("抱朴设置：灵感闪回 = $want")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 静默回想（625）：默认开（可关）──
            // 关掉 ⇒ refreshSilentRecall 第一行就返回：零行、零落账、零上下文增量。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_silent_recall_card)) {
                var silentOn by rememberSaveable { mutableStateOf(SilentRecallSwitch.get(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_silent_recall_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_silent_recall_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = silentOn,
                        onCheckedChange = { want ->
                            SilentRecallSwitch.set(ctx, want)
                            silentOn = want
                            RunLog.log("抱朴设置：静默回想 = $want")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 语音输入（第六百三十三批）：两模式＋两来源，本地模型未装则灰掉 ──
            Spacer(Modifier.height(12.dp))
            VoiceSettingsCard()

            // ── 按习惯免问（第五百二十九批：画像装配接线的开关，默认开）──
            // 定位：关掉 ⇒ 弹卡前不查习惯记录，行为与接线前逐字一致。它不改任何
            // 确认/权限判据：授权类本来就永远问真人，这张开关管不到那一类。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_intake_card)) {
                var habitOn by rememberSaveable { mutableStateOf(AskHabitSwitch.on(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_intake_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_intake_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = habitOn,
                        onCheckedChange = { want ->
                            AskHabitSwitch.set(ctx, want)
                            habitOn = want
                            RunLog.log("抱朴设置：按习惯免问 = $want")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 内容创作资料包（649 批一：隐藏能力·按需挂载，默认关）──
            // 定位：关着 ⇒ 不挂 pack_search、不读资料包任何一个文件；打开后也只有
            // 这轮话题命中主题标签时才挂上来（引擎每轮重算，不跨轮）。写口只有
            // ContentPackGate.set 一处，屏上显示与闸门读的是同一个键。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_pack_card)) {
                var packOn by rememberSaveable { mutableStateOf(ContentPackGate.on(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_pack_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_pack_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = packOn,
                        onCheckedChange = { want ->
                            ContentPackGate.set(ctx, want)
                            packOn = want
                            RunLog.log("抱朴设置：内容创作资料包 = $want")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 虚构题材模式（759 批：双性/模拟锁结，默认关、显式开启）──
            // 定位：开关只决定"设定谱（canon）行注不注入"；关掉 ⇒ 零注入、零行为变化，
            // 与"没有本单"逐字节一致。事实层（665/669/660）不因本开关改一个值——
            // 物理隔离：fiction 包对事实层零 import（源码闸钉）。写口只有
            // FictionModeGate.set 一处，屏上显示与闸门读的是同一个键（照 649 房型）。
            Spacer(Modifier.height(12.dp))
            SectionCard(stringResource(R.string.baopu_fiction_card)) {
                var fictionOn by rememberSaveable { mutableStateOf(FictionModeGate.on(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.baopu_fiction_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.baopu_fiction_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = fictionOn,
                        onCheckedChange = { want ->
                            FictionModeGate.set(ctx, want)
                            fictionOn = want
                            RunLog.log("抱朴设置：虚构题材模式 = $want")
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 1249 · 当前作品（作品作用域的唯一用户入口）──
            // 定位：选定后，身体／外观／需要读数只从这个作品取；未指定时读未归作品的旧路径。
            // 决定权在人（显式点选、可清空），不按会话猜、不让模型裁决；重启后由 install 恢复。
            Spacer(Modifier.height(12.dp))
            BaopuWorkScopeSection()

            // ── 1268 · 角色卡八步链（生成→编辑→你确认→保存→冻结→重开一致）──
            // 入口挂在「当前作品」下方：选好作品才谈得上这个作品的角色卡。
            // 八步向导在 CardSetupScreen，写卡仍只走 1250 的 CardSheetSave，AI 零写权。
            Spacer(Modifier.height(12.dp))
            CardSetupSection()

            // ── 1326③ · 内置资料（docs/facts 14 件）校验并修复 ──
            // 定位：facts 是「存在就保留」（保护用户改动）⇒ 坏文件不会自愈；这里给一个**显式**动作：
            // 只补缺失、只换损坏，能解析的一律保留。与「切工作区自动供给」是两条路，同一份判据。
            Spacer(Modifier.height(12.dp))
            FactsRepairSection()

            // ── 事件触发（第三百九十九批：手机侧"自己接活"）──
            // 定位：**源级开关**（派工单 §二①「每个触发源必须显式开启（默认全关），且可随时关」）。
            // 写口只有 TriggerSwitch.set 一处；关掉的源在 TriggerPass 里整个不存在——
            // 不是"不触发"，是连事件都不看。规则的建/停走 event_trigger 工具（必过确认卡）。
            Spacer(Modifier.height(12.dp))
            // 第五百零四单（安全三件）：安全台入口——叫停/解除/回滚/起居注都在那一页；
            // 这里只给状态一行与开门按钮（页面纪律：卡片不做判定，避免两处说了不一样的话）。
            SectionCard(stringResource(R.string.safety_settings_card)) {
                val haltTick = com.example.zhengdao.baopu.safety.HaltGate.changeTick.intValue
                val haltLevel = remember(haltTick) { com.example.zhengdao.baopu.safety.HaltGate.level() }
                Text(
                    text = if (haltLevel == com.example.zhengdao.baopu.safety.HaltLevel.NONE) {
                        stringResource(R.string.safety_settings_running)
                    } else {
                        stringResource(R.string.safety_settings_halted, haltLevel.cn)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Button(onClick = {
                    ctx.startActivity(android.content.Intent(ctx, com.example.zhengdao.baopu.safety.SafetyActivity::class.java))
                }) { Text(stringResource(R.string.safety_settings_open)) }
            }
            SectionCard(stringResource(R.string.trigger_settings_card)) {
                Text(
                    text = stringResource(R.string.trigger_settings_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                var schedOn by rememberSaveable { mutableStateOf(TriggerSwitch.schedOn(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.trigger_sched_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.trigger_sched_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = schedOn,
                        onCheckedChange = { want ->
                            TriggerSwitch.set(ctx, TriggerSource.SCHED, want)
                            schedOn = want
                            runCatching { TriggerRunner.rescheduleAll(ctx) }
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
                var calOn by rememberSaveable { mutableStateOf(TriggerSwitch.calendarOn(ctx)) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.trigger_cal_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.trigger_cal_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = calOn,
                        onCheckedChange = { want ->
                            TriggerSwitch.set(ctx, TriggerSource.CALENDAR, want)
                            calOn = want
                            runCatching { TriggerRunner.rescheduleAll(ctx) }
                        },
                        colors = zhengdaoSwitchColors(),
                    )
                }
            }

            // ── 搜索范围卡（第二百二十九批整卡删除）──
            // 用户 2026-10-26 口径：「给了存储权限就默认可全盘找，那个开关有点多余……不用加了」。
            // 197 批那张「把手机文件纳入搜索范围」开关卡（标题/说明/开关三元组）连同
            // 设置页那处读侧写入口、搜索范围的决策记录调用一起删除，不留半张空卡。
            // 范围现在只跟系统授权走（SearchScopeRules.phoneAccessOf），
            // 读写边界在写侧判据里另钉（workspaceWriteVerdict：写只限工作区＋Download/证道）。
            // 下面的「全手机搜索」卡保留：它管「搜不搜、搜什么」，与范围是两回事。

            // ── 全手机搜索（第一百九十八批 · S3；派工单 §1①③④⑤）──
            // 定位：范围跟着系统授权走（229：开关已删）；这张卡决定「搜不搜、搜什么」。
            // 扫描只在用户按下按钮时跑（没有常驻扫描：§2 点名的负例），
            // 全部盘 IO 与库 IO 都在 IO 线程（见 BaopuPhoneSearchCard 文件头那三条纪律）。
            // 229：扫描前把账本对齐现状这件事仍在这里（syncLedgerLine）——它现在是
            // 读侧账本**唯一**的手动入口（设置页那个入口随开关一起删了）。
            Spacer(Modifier.height(12.dp))
            BaopuPhoneSearchCard(onOpenSession = onOpenSession)

            // ── 第一百四十七批 · 日记（情景记忆）卡 ──
            // 定位：看近期流水、按条真删。删除语义全在 DiaryDeletionRules（纯函数）＋
            // DiaryStore.realDelete（执行）；本卡只展示与确认——确认卡把
            // 「删日记，不删文件」说到字面上，并把产物路径逐条列出来给人核对（§5 边界②⑤）。
            // 这是本页除技能归档删除外第二处「用户本人按确认才写盘」的口径。
            SectionCard(stringResource(R.string.baopu_diary_card)) {
                var diaryReload by remember { mutableIntStateOf(0) }
                val (diaryEntries, diaryOnDelete) = rememberDiarySection(ctx, diaryReload)
                Text(
                    text = stringResource(R.string.baopu_diary_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                BaopuDiaryCard(
                    entries = diaryEntries,
                    onDelete = { plan ->
                        diaryOnDelete(plan)
                        diaryReload++
                    },
                )
            }

            // ── 第二百八十五批 · 人设：你自己加一条（默认 C 层）＋ 出厂层一键恢复 ──
            PersonaAddSection(ctx, res)

            // ── 第三十七批 D 段 · 人设回滚（B 全局 / C 本项目各一行）──
            // 写入前的备份已经在唯一写盘口做完（PersonaFiles.applyProposal），
            // 这里只负责「滚回去」：点了先备份当前版，再覆盖 —— 可反悔。
            // 没有备份时**按钮灰掉但这一行不消失**（判据 L6 最后一句：灰掉≠假装没这功能）。
            SectionCard(stringResource(R.string.persona_rollback_card)) {
                var rollbackTick by remember { mutableIntStateOf(0) }
                val pfr = remember { BaopuRuntime.personaFiles(ctx) }
                Text(
                    text = stringResource(R.string.persona_rollback_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                listOf(
                    PersonaLayer.C_PROJECT to R.string.persona_rollback_project,
                    PersonaLayer.B_GLOBAL to R.string.persona_rollback_global,
                ).forEach { (layer, labelRes) ->
                    val pfile = pfr.fileOf(layer)
                    val latest = remember(rollbackTick) { PersonaBackup.latestOf(pfile) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val stamp = latest?.let { PersonaBackup.stampOf(it.name, pfile.name) }
                            Text(
                                text = if (stamp != null) {
                                    stringResource(
                                        R.string.persona_rollback_last,
                                        PersonaBackup.displayStamp(stamp),
                                    )
                                } else {
                                    stringResource(R.string.persona_rollback_none)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            enabled = latest != null,
                            onClick = {
                                val msg = when (
                                    val r = PersonaBackup.restore(pfile, PersonaBackup.nowStamp())
                                ) {
                                    is PersonaBackupResult.Done -> res.getString(
                                        R.string.persona_rollback_done,
                                        r.backup.name,
                                    )
                                    is PersonaBackupResult.Rejected -> r.reason
                                }
                                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                                rollbackTick++
                            },
                        ) {
                            Text(stringResource(R.string.persona_rollback_action))
                        }
                    }
                }
            }

            // ── 第一百六十五批 · 人设包（Persona Pack v1）──
            // 定位：用户选「谁在帮忙」的模板——只改语气/风格/工作偏好。包在
            // <工作区>/抱朴记忆/人设/<名字>/persona.md（文件是真相，卸载不丢）；
            // 启用项按工作区记在设置里。红线：包不能改 A 内核、确认制、工具权限。
            SectionCard(stringResource(R.string.persona_pack_card)) {
                var packTick by remember { mutableIntStateOf(0) }
                val packWorkspace = remember(packTick) { BaopuRuntime.workspaceRoot(ctx) }
                val packStore = remember(packWorkspace) { PersonaPackStore(packWorkspace) }
                val packs = remember(packTick, packStore) { packStore.list() }
                val activeDir = remember(packTick, packStore) {
                    PersonaPackPrefs.activeDir(ctx, packWorkspace)
                }
                val canRollback = remember(packTick, packStore) {
                    PersonaPackPrefs.hasPrevious(ctx, packWorkspace)
                }
                var previewing by remember { mutableStateOf<PersonaPackPayload?>(null) }
                var editorOpen by remember { mutableStateOf(false) }
                var editingPack by remember { mutableStateOf<PersonaPackSummary?>(null) }
                var editingText by remember { mutableStateOf("") }
                var deletingPack by remember { mutableStateOf<PersonaPackSummary?>(null) }

                fun say(msg: String) {
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }

                fun activate(dir: String?, name: String) {
                    PersonaPackPrefs.setActive(ctx, packWorkspace, dir)
                    packTick++
                    say(
                        if (dir == null) res.getString(R.string.persona_pack_default_switched)
                        else res.getString(R.string.persona_pack_switched, name),
                    )
                }

                fun openEditor(pack: PersonaPackSummary?) {
                    if (pack == null) {
                        editingPack = null
                        editingText = res.getString(R.string.persona_pack_new_template)
                        editorOpen = true
                        return
                    }
                    when (val r = packStore.load(pack.dirName)) {
                        is PersonaPackResult.Ok -> {
                            editingPack = pack
                            editingText = r.pack.text
                            editorOpen = true
                        }
                        is PersonaPackResult.Rejected -> say(personaPackErrorText(res, r))
                    }
                }

                val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
                ) { uri ->
                    if (uri != null) {
                        val fallback = res.getString(R.string.persona_pack_import_fallback)
                        val display = queryOpenDisplayName(ctx, uri) ?: fallback
                        val result = runCatching {
                            ctx.contentResolver.openInputStream(uri)?.use {
                                packStore.importStream(display, fallback, it)
                            }
                        }.getOrNull()
                        when (result) {
                            null -> say(res.getString(R.string.persona_pack_err_io, "open"))
                            is PersonaPackResult.Ok -> {
                                say(res.getString(R.string.persona_pack_imported, result.pack.name))
                                packTick++
                            }
                            is PersonaPackResult.Rejected -> say(personaPackErrorText(res, result))
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.persona_pack_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))

                // 默认行：不套包＝按内核里的抱朴本人工作（与今天的行为逐字节相同）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.persona_pack_default_name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.persona_pack_default_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (activeDir == null) {
                        Text(
                            text = stringResource(R.string.persona_pack_active),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        TextButton(onClick = { activate(null, "") }) {
                            Text(stringResource(R.string.persona_pack_use))
                        }
                    }
                }

                packs.forEach { p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = p.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (p.manifestProblem != null) {
                                    res.getString(R.string.persona_pack_manifest_bad)
                                } else if (p.description.isNotBlank()) {
                                    p.description
                                } else {
                                    res.getString(
                                        R.string.persona_pack_size,
                                        (p.bytes / 1024).coerceAtLeast(1).toInt(),
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (activeDir == p.dirName) {
                            Text(
                                text = stringResource(R.string.persona_pack_active),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        } else {
                            TextButton(onClick = { activate(p.dirName, p.name) }) {
                                Text(stringResource(R.string.persona_pack_use))
                            }
                        }
                    }
                    Row {
                        TextButton(onClick = {
                            when (val r = packStore.load(p.dirName)) {
                                is PersonaPackResult.Ok -> previewing = r.pack
                                is PersonaPackResult.Rejected -> say(personaPackErrorText(res, r))
                            }
                        }) {
                            Text(stringResource(R.string.persona_pack_preview))
                        }
                        TextButton(onClick = { openEditor(p) }) {
                            Text(stringResource(R.string.persona_pack_edit))
                        }
                        TextButton(onClick = { deletingPack = p }) {
                            Text(stringResource(R.string.persona_pack_delete))
                        }
                    }
                }

                if (packs.isEmpty()) {
                    Text(
                        text = stringResource(R.string.persona_pack_none),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { openEditor(null) }) {
                        Text(stringResource(R.string.persona_pack_new))
                    }
                    TextButton(onClick = { importLauncher.launch(arrayOf(PersonaPackRules.MIME_ANY)) }) {
                        Text(stringResource(R.string.persona_pack_import))
                    }
                    TextButton(
                        enabled = canRollback,
                        onClick = {
                            val rolled = PersonaPackPrefs.rollback(ctx, packWorkspace)
                            packTick++
                            if (rolled == null) {
                                say(res.getString(R.string.persona_pack_rollback_default))
                            } else {
                                val name = packs.firstOrNull { it.dirName == rolled }?.name ?: rolled
                                say(res.getString(R.string.persona_pack_rollback_done, name))
                            }
                        },
                    ) {
                        Text(stringResource(R.string.persona_pack_rollback))
                    }
                }
                Text(
                    text = stringResource(R.string.persona_pack_file_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                previewing?.let { p ->
                    PersonaPackPreviewDialog(p) { previewing = null }
                }
                deletingPack?.let { p ->
                    PersonaPackDeleteDialog(
                        pack = p,
                        onDismiss = { deletingPack = null },
                        onConfirm = {
                            val removed = packStore.delete(p.dirName)
                            if (activeDir == p.dirName) {
                                PersonaPackPrefs.clear(ctx, packWorkspace)
                            }
                            deletingPack = null
                            packTick++
                            say(
                                if (removed) res.getString(R.string.persona_pack_delete_done, p.name)
                                else res.getString(R.string.persona_pack_err_io, "delete"),
                            )
                        },
                    )
                }
                if (editorOpen) {
                    val locked = editingPack
                    PersonaPackEditorDialog(
                        initialName = locked?.name ?: "",
                        initialText = editingText,
                        nameLocked = locked != null,
                        onDismiss = { editorOpen = false },
                        onSave = { newName, body ->
                            if (locked == null) packStore.create(newName, body)
                            else packStore.update(locked.dirName, body)
                        },
                        onSaved = { saved ->
                            editorOpen = false
                            packTick++
                            say(res.getString(R.string.persona_pack_saved, saved.name))
                        },
                    )
                }
            }

            // ── 技能与索引审阅（第十九批 §2.5：第一版只做看和删）──
            // 删索引＝用户本人操作即确认（确认制最高一级），但**仍走唯一合法写盘口**
            // PersonaFiles.applyProposal（PENDING 提案），不另开写文件的路。
            // 只删索引行，不删技能文件（§2.5：文件由用户在文件管理器自己删）。
            SectionCard(stringResource(R.string.skill_review_card)) {
                var skillReload by remember { mutableIntStateOf(0) }
                val pf = remember { BaopuRuntime.personaFiles(ctx) }
                // 第三十四批：两层根目录上移到卡片开头。A 段的详情、B 段的归档列表都要按这两个根
                // **现读盘**，而入口在下面的索引行上（原来这两行到草稿段才声明，够不着）。
                // 落点口径一个字没改：全局＝App 私有的「抱朴记忆」，项目＝BaopuRuntime.workspaceRoot。
                val globalRoot = File(ctx.filesDir, "抱朴记忆")
                val projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(ctx)
                var detail by remember { mutableStateOf<SkillDetailRow?>(null) }
                var editing by remember { mutableStateOf<SkillDetailRow?>(null) }
                var archivedOpen by remember { mutableStateOf(false) }
                // B 段：点过一次「彻底删除」的那一条（第二击才带 confirmed=true；闸在 deleteArchived 里）
                var confirmingDelete by remember { mutableStateOf<File?>(null) }
                // ── 第二百六十四批（A-P2-4）：技能卡不再在组合期读盘 ──────────────────
                // 原来这一屏的十来处 `remember {...}` 都跑在首帧的组合线程上：两层人设原文、
                // 两份索引、`_重验.json` 的算表＋幂等写、草稿扫盘、免批名单、失败态 SQLite、
                // 两份 `_分类.json`、归档扫盘，外加每个索引行一次 `SkillStore.backupsOf(...)`
                // （listFiles）。技能一多，进设置页第一帧就卡在读盘上（StrictMode 同一帧一串）。
                // 现在整份快照一次在 Dispatchers.IO 算完：
                // · 首帧 `review == null` ⇒ 只画「读取中…」，不画「还没有技能／还没有草稿」——
                //   那是读完之后才敢说的话（加载态与空态不混）；
                // · 写盘后的重读（skillReload／catTick）**不清空旧快照**，读到新的再整体替换，
                //   所以不会「先空白再闪」（这也是不用 produceState 换 key 的原因：
                //   换 key 会把值重置成初始值，正好制造那次闪）。
                // 排序、空态文案、数据格式一个字节没改——改的只是读盘在哪执行。
                var catTick by remember { mutableIntStateOf(0) }
                var failureDetail by remember { mutableStateOf<SkillFailureGroup?>(null) }
                var picking by remember { mutableStateOf<Pair<SkillScope, String>?>(null) }
                var review by remember { mutableStateOf<SkillReviewData?>(null) }
                LaunchedEffect(skillReload, catTick) {
                    review = withContext(Dispatchers.IO) {
                        loadSkillReview(
                            context = ctx,
                            personaFiles = pf,
                            globalRoot = globalRoot,
                            projectRoot = projectRoot,
                        )
                    }
                }
                val read = review
                if (read == null) {
                    Text(
                        text = stringResource(R.string.common_loading),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    return@SectionCard
                }
                val bText = read.bText
                val cText = read.cText
                val globalLines = read.globalLines
                val projectLines = read.projectLines
                // 两层「这一条有备份可回滚」的名单（原来每个索引行各查一次 listFiles）
                val globalBackupNames = read.globalBackupNames
                val projectBackupNames = read.projectBackupNames
                // 下面这些读数全部来自上面那份 IO 快照（`loadSkillReview` 在 IO 线程算完才交付）。
                val failureRows = read.failureRows
                val failureGroups = read.failureGroups
                // 行内短状态查这个表（键带层：两层同名各算各的，与列表同一口径）
                val failureByKey = read.failureByKey
                val draftRows = read.draftRows
                val draftGlobalNames = read.draftGlobalNames
                val draftProjectNames = read.draftProjectNames
                // 第一百九十二批：免批技能名单（`_变更.jsonl` 最后一行 action=auto 的项目技能）——
                // 技能页标「免批」标签与「撤销」按钮都认这份名单；被确认制改过或撤过的自动掉出。
                val autoNames = read.autoNames
                // ── 第三十六批 B 段 · 技能分类（旁挂 `_分类.json`，SKILL.md 一个字不动）──
                // 分类**只影响显示**：它不改索引行文本、不改正文、不改人设（判据 T5）。
                // 两层各一份表（全局那份在 App 私有、项目那份在工作区），互不串。
                // 坏 JSON 由纯函数当空表（corrupt=true），这里只补一句红字，页面不许崩。
                val globalCats = read.globalCats
                val projectCats = read.projectCats
                Text(
                    text = stringResource(
                        R.string.skill_review_desc,
                        globalLines.size + projectLines.size,
                        SkillRules.INDEX_CAP,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                // 第一百八十批：顶部读数一行（技能 N · 失败 M · 待转正 K）——摘要优先。
                // 全成功态也只是这行中性读数，不出红字；红字只出现在失败组行与行内短状态上。
                Text(
                    text = stringResource(
                        R.string.skill_fail_summary,
                        globalLines.size + projectLines.size,
                        failureRows.size,
                        draftRows.size,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // 同因聚合组行：每组一条「同类失败 ×N ＋ 判语摘要」，点开详情才看完整信息
                // （判语原文＋逐条证据，可复制）。不新造容器：组行是决策中心同款信息卡。
                failureGroups.forEach { g ->
                    SkillFailureGroupRow(group = g, onClick = { failureDetail = g })
                }
                // 第二十三批 A 段：技能现在能自己写了（写前备份、必过确认卡、草稿 3 次转正）
                var newSkillOpen by remember { mutableStateOf(false) }
                TextButton(onClick = { newSkillOpen = true }) {
                    Text(stringResource(R.string.skill_new_button))
                }
                if (newSkillOpen) {
                    SkillEditorDialog(
                        onDismiss = { newSkillOpen = false },
                        onSaved = { result ->
                            val msg = when (result) {
                                is com.example.zhengdao.baopu.SkillWriteResult.Written ->
                                    res.getString(R.string.skill_new_saved, result.file.parentFile?.name ?: "")
                                is com.example.zhengdao.baopu.SkillWriteResult.Rejected -> result.reason
                            }
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                            skillReload++
                        },
                        projectRoot = com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(ctx),
                        globalRoot = File(ctx.filesDir, "抱朴记忆"),
                        personaFiles = pf,
                        backupStamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
                    )
                }
                if (globalLines.isEmpty() && projectLines.isEmpty()) {
                    Text(
                        text = stringResource(R.string.skill_none),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                /** 索引行 → 技能正文文件（回滚按钮要按文件找 `.bak-*`）。落点与 SkillRules 同一口径。 */
                fun skillFileOf(layer: PersonaLayer, name: String): File =
                    skillFileOf(layer, name, globalRoot, projectRoot)

                /** 恢复到上一版（第二十三批 A 段）。没有备份就不出这个按钮，点了也没有意义。 */
                fun restoreLast(layer: PersonaLayer, name: String) {
                    val file = skillFileOf(layer, name)
                    val msg = when (val r = SkillStore.restore(file, com.example.zhengdao.core.TimeFormats.fileStamp())) {
                        is com.example.zhengdao.baopu.SkillWriteResult.Written ->
                            res.getString(R.string.skill_restore_done)
                        is com.example.zhengdao.baopu.SkillWriteResult.Rejected -> r.reason
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    skillReload++
                }

                fun removeIndex(layer: PersonaLayer, name: String) {
                    // 第二十三批 A 段追加：删索引行时把技能正文也**归档**（改名 .deleted-*，不硬删）
                    val archived = SkillStore.archive(skillFileOf(layer, name), com.example.zhengdao.core.TimeFormats.fileStamp())
                    if (archived is com.example.zhengdao.baopu.SkillWriteResult.Rejected) {
                        Toast.makeText(ctx, archived.reason, Toast.LENGTH_SHORT).show()
                        return
                    }
                    val current = pf.read(layer).orEmpty()
                    val newText = (SkillRules.removeIndexLine(current, name) as? SkillRules.EditResult.Ok)
                        ?.newText ?: return
                    val p = PersonaRules.propose(
                        layer, current, newText,
                        res.getString(R.string.skill_reason_manual),
                    ) ?: return
                    pf.applyProposal(p)
                    skillReload++
                }

                /**
                 * B 段：归档的每一种结果都要**说话**（判据 U3＋U5 的第二、三处）。
                 *
                 * `ArchivedOutcome` 只带盘上路径，句子全在这里查 strings.xml 的键——
                 * 撞名（Occupied）要指名占位者、没二次确认（NeedsConfirm）不许装作删了、
                 * 盘上没做成（IoFailed）要带上是哪个文件与原因，一条都不许静默。
                 */
                fun sayArchived(o: ArchivedOutcome) {
                    val msg = when (o) {
                        is ArchivedOutcome.Restored -> when (o.index) {
                            RestoredIndex.Added -> res.getString(R.string.skill_archived_restored, o.name)
                            RestoredIndex.OverCap -> res.getString(R.string.skill_archived_index_full, SkillRules.INDEX_CAP)
                            RestoredIndex.BadName -> res.getString(R.string.skill_archived_index_skipped, o.name)
                        }
                        is ArchivedOutcome.Occupied -> res.getString(R.string.skill_archived_occupied, o.target)
                        is ArchivedOutcome.IoFailed -> res.getString(R.string.skill_archived_io_failed, o.target, o.why)
                        is ArchivedOutcome.NeedsConfirm -> res.getString(R.string.skill_archived_confirm, o.target)
                        is ArchivedOutcome.Deleted -> res.getString(R.string.skill_archived_deleted, o.target)
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                }

                Text(
                    text = stringResource(R.string.skill_group_global),
                    style = MaterialTheme.typography.labelLarge,
                )
                // 三十六批 B 段：这一段**按分类分组**（组标题只在换档时补一行，行本身一个字不改）。
                // `sortByCategory` 是稳定排序 ⇒ 同一档里仍是人设里那个顺序。
                var globalLastCat: SkillCategory? = null
                sortByCategory(globalLines, { it.name }, globalCats).forEach { line ->
                    val lineCat = globalCats.of(line.name)
                    if (lineCat != globalLastCat) {
                        Text(
                            text = stringResource(lineCat.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        globalLastCat = lineCat
                    }
                    Row(
                        // A 段（判据 U1/U5）：**整行可点** ⇒ 详情对话框，正文按盘上原文逐字显示。
                        // 行上的「恢复到上一版／删索引」两个按钮照旧（点击不冲突：子按钮先吃掉这一击）。
                        modifier = Modifier.fillMaxWidth()
                            .clickable {
                                detail = skillDetailRow(line.name, SkillScope.GLOBAL, projectRoot, globalRoot)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                            withoutBoldMarkers(line.name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        )
                            Text(
                                line.scenario,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // 第一百八十批：行内只留一枚**短状态**（失败＝红字一行带最近失败时刻，
                            // 无失败记录的「久未用」类只说失败两字；判语原句聚到上面的同类失败组，
                            // 不再每行铺一遍）。草稿行给一枚灰「草稿」（顶部待转正 K 就来自这些行）。
                            when {
                                failureByKey.containsKey(true to line.name) -> {
                                    val fr = failureByKey.getValue(true to line.name)
                                    Text(
                                        text = if (fr.lastFailedAt != null) {
                                            stringResource(
                                                R.string.skill_row_failed_at,
                                                skillFailureTimeText(fr.lastFailedAt),
                                            )
                                        } else {
                                            stringResource(R.string.skill_row_failed)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = zhengdaoErrorText(),
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                line.name in draftGlobalNames -> Text(
                                    text = stringResource(R.string.skill_detail_status_draft),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        // 右侧当前分类（点一下弹六档小选单改）。不用 TextButton：那玩意儿最小宽度
                        // 会把这一行挤到 360dp 窄屏上换行。
                        Text(
                            text = stringResource(lineCat.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { picking = SkillScope.GLOBAL to line.name }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                        // 有没有备份也来自那份 IO 快照（原来是每行一次 listFiles，重组一次扫一遍）
                        if (line.name in globalBackupNames) {
                            TextButton(onClick = { restoreLast(PersonaLayer.B_GLOBAL, line.name) }) {
                                Text(stringResource(R.string.skill_restore_last))
                            }
                        }
                        TextButton(onClick = { removeIndex(PersonaLayer.B_GLOBAL, line.name) }) {
                            Text(stringResource(R.string.skill_delete))
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.skill_group_project),
                    style = MaterialTheme.typography.labelLarge,
                )
                var projectLastCat: SkillCategory? = null
                sortByCategory(projectLines, { it.name }, projectCats).forEach { line ->
                    val lineCat = projectCats.of(line.name)
                    if (lineCat != projectLastCat) {
                        Text(
                            text = stringResource(lineCat.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        projectLastCat = lineCat
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable {
                                detail = skillDetailRow(line.name, SkillScope.PROJECT, projectRoot, globalRoot)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(line.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                line.scenario,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            // 第一百八十批：同上——行内短状态，判语原句进同类失败组（不铺长串）
                            when {
                                failureByKey.containsKey(false to line.name) -> {
                                    val fr = failureByKey.getValue(false to line.name)
                                    Text(
                                        text = if (fr.lastFailedAt != null) {
                                            stringResource(
                                                R.string.skill_row_failed_at,
                                                skillFailureTimeText(fr.lastFailedAt),
                                            )
                                        } else {
                                            stringResource(R.string.skill_row_failed)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = zhengdaoErrorText(),
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                                line.name in draftProjectNames -> Text(
                                    text = stringResource(R.string.skill_detail_status_draft),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(lineCat.labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { picking = SkillScope.PROJECT to line.name }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                        // 有没有备份也来自那份 IO 快照（原来是每行一次 listFiles，重组一次扫一遍）
                        if (line.name in projectBackupNames) {
                            TextButton(onClick = { restoreLast(PersonaLayer.C_PROJECT, line.name) }) {
                                Text(stringResource(R.string.skill_restore_last))
                            }
                        }
                        TextButton(onClick = { removeIndex(PersonaLayer.C_PROJECT, line.name) }) {
                            Text(stringResource(R.string.skill_delete))
                        }
                    }
                }
                // 三十六批 B 段：分类表读不通 ⇒ 当「没有分类」用（判据 T4：不许抛、不许崩页面），
                // 但得**说一句**——悄悄当空表是第二种骗人（红字，沿用 34 批那套 zhengdaoErrorText）。
                if (globalCats.corrupt || projectCats.corrupt) {
                    Text(
                        text = stringResource(R.string.skill_cat_corrupt),
                        style = MaterialTheme.typography.labelSmall,
                        color = zhengdaoErrorText(),
                    )
                }
                // 六档小选单（点行右侧那枚分类标签进来）。写盘只有 [setCategory] 一条口，
                // 它只写 `_分类.json`——正文、索引行、人设一概不碰（判据 T5）。
                picking?.let { (pickScope, pickName) ->
                    val pickDir = skillDirOf(globalRoot, projectRoot, pickScope == SkillScope.GLOBAL)
                    val pickTable = if (pickScope == SkillScope.GLOBAL) globalCats else projectCats
                    SkillCategoryDialog(
                        name = pickName,
                        current = pickTable.of(pickName),
                        onDismiss = { picking = null },
                        onPick = { cat ->
                            val msg = when (val o = setCategory(pickDir, pickName, cat)) {
                                is CategoryOutcome.Saved ->
                                    res.getString(R.string.skill_cat_saved, o.name, res.getString(o.category.labelRes))
                                is CategoryOutcome.Rejected -> res.getString(R.string.skill_cat_rejected, o.name)
                                is CategoryOutcome.IoFailed ->
                                    res.getString(R.string.skill_cat_io_failed, o.name, o.why)
                            }
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                            picking = null
                            catTick++
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))
                // ── 第三十二批 A 段 · 草稿（试用中）──────────────────────────────
                // 23A 把 status／uses／canPromote 全算完了，界面上一个都没露（派工单 §0）。
                // 这一段只**读**数据层算好的数；写盘只有 commitSkillDraft → SkillStore.apply 一条路（T4）。
                // （两层根目录 globalRoot／projectRoot 已在卡片开头声明，34 批上移——详情与归档共用。
                //   draftRows 本批上移到失败态块：顶部读数行的「待转正 K」要用同一份，不扫两遍盘。）

                /**
                 * 「用一次」：uses+1 写回，仍是草稿（能不能转正继续由数据层判）。
                 *
                 * 第九十九批 §1.5.3：写成功之后**顺手记两行账**——`use` 行＋
                 * `source=MANUAL` 的效果信号（85 §2 点名的手动使用入口）。这是「用了之后
                 * 有没有用」这条效果链上唯一的人肉样本来源：不接它，新技能永远零样本，
                 * 进化判定只会永远 DEFER。记账失败只 log，不拦这一次试用（65/89 口径）。
                 */
                fun useOnce(row: SkillDraftRow) {
                    // 第一百八十四批：数次数与转正出自同一份纯函数——用满 PROMOTE_USES 次时
                    // 这一次写盘就把头改成 active，不留「次数记上了、状态没转」的半条。
                    val after = com.example.zhengdao.baopu.SkillStore.afterUse(row.body)
                    val msg = when (
                        val r = commitSkillDraft(
                            row = row,
                            newBody = after.body,
                            stillDraft = !after.promoted,
                            projectRoot = projectRoot,
                            globalRoot = globalRoot,
                            personaFiles = pf,
                            backupStamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
                        )
                    ) {
                        is com.example.zhengdao.baopu.SkillWriteResult.Written -> {
                            com.example.zhengdao.baopu.BaopuRuntime.recordSkillUseManual(ctx, row.name, row.file)
                            if (after.promoted) {
                                res.getString(
                                    R.string.skill_draft_auto_promoted,
                                    row.name,
                                    com.example.zhengdao.baopu.SkillStore.PROMOTE_USES,
                                )
                            } else {
                                res.getString(R.string.skill_draft_used, row.name)
                            }
                        }
                        is com.example.zhengdao.baopu.SkillWriteResult.Rejected -> r.reason
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    skillReload++
                }

                /** 「转正」：正文头改 status=active ＋ 索引多一行（走 addIndexLine／applyProposal）。 */
                fun promote(row: SkillDraftRow) {
                    val msg = when (
                        val r = commitSkillDraft(
                            row = row,
                            newBody = promoteBody(row.body),
                            stillDraft = false,
                            projectRoot = projectRoot,
                            globalRoot = globalRoot,
                            personaFiles = pf,
                            backupStamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
                        )
                    ) {
                        // 索引没加上（上限挡着）时必须明说——正文已转正但模型还看不见它。
                        is com.example.zhengdao.baopu.SkillWriteResult.Written ->
                            if (r.indexUpdated) res.getString(R.string.skill_draft_promoted, row.name)
                            else res.getString(R.string.skill_draft_index_full, SkillRules.INDEX_CAP)
                        is com.example.zhengdao.baopu.SkillWriteResult.Rejected -> r.reason
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    skillReload++
                }

                /** 「撤销」：免批技能的一键撤销（改名 `.deleted-*`＋去索引＋审计；不真删）。 */
                fun undoAuto(row: SkillDraftRow) {
                    val msg = when (
                        val r = com.example.zhengdao.baopu.SkillAutoWrite.undoAutoWrite(
                            name = row.name,
                            projectRoot = projectRoot,
                            personaFiles = pf,
                            stamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
                        )
                    ) {
                        is com.example.zhengdao.baopu.SkillWriteResult.Written ->
                            res.getString(R.string.skill_auto_undone, row.name, r.file.name)
                        is com.example.zhengdao.baopu.SkillWriteResult.Rejected ->
                            res.getString(R.string.skill_auto_undo_fail, r.reason)
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    skillReload++
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.skill_draft_group),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = stringResource(
                        R.string.skill_draft_auto_hint,
                        com.example.zhengdao.baopu.SkillStore.PROMOTE_USES,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (draftRows.isEmpty()) {
                    Text(
                        text = stringResource(R.string.skill_draft_none),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                draftRows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(row.name, style = MaterialTheme.typography.bodyMedium)
                                // 第一百九十二批：免批技能标「免批」标签（写它没弹确认卡，可一键撤销）。
                                if (row.scope == SkillScope.PROJECT && row.name in autoNames) {
                                    Text(
                                        text = stringResource(R.string.skill_auto_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                            }
                            Text(
                                // T2：N 就是 SkillStore.usesOf 的读数，分母是 PROMOTE_USES——这里不自己数
                                text = stringResource(R.string.skill_draft_uses, row.uses, SkillStore.PROMOTE_USES),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { useOnce(row) }) {
                            Text(stringResource(R.string.skill_draft_use_once))
                        }
                        // 第一百九十二批：「撤销」只对免批技能出现（名单以审计最后一行为准）
                        if (row.scope == SkillScope.PROJECT && row.name in autoNames) {
                            TextButton(onClick = { undoAuto(row) }) {
                                Text(stringResource(R.string.skill_auto_undo))
                            }
                        }
                        // T3：「转正」只在 canPromote 为真时出现（够不够次数不由 UI 判）
                        if (row.canPromote) {
                            TextButton(onClick = { promote(row) }) {
                                Text(stringResource(R.string.skill_draft_promote))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                // ── 第三十四批 B 段 · 已归档入口 ────────────────────────────────
                // 删过的技能都躺在 `<名>/SKILL.md.deleted-<时间戳>`（23A 的归档口径：改名不硬删），
                // 但界面上**从来没有入口** ⇒ 用户以为删了就真没了，抱朴自己也找不回来。
                // 派工单原话：这一行「N=0 时灰掉但不许消失」——所以它是常驻的 TextButton，只把 enabled 关掉。
                val archivedRows = read.archivedRows
                TextButton(enabled = archivedRows.isNotEmpty(), onClick = { archivedOpen = true }) {
                    Text(stringResource(R.string.skill_archived_group, archivedRows.size))
                }
                if (archivedOpen) {
                    SkillArchivedDialog(
                        rows = archivedRows,
                        confirming = confirmingDelete,
                        onDismiss = {
                            archivedOpen = false
                            confirmingDelete = null // 关掉面板就把「等第二击」的状态清掉，下次进来重新确认
                        },
                        onRestore = { row ->
                            sayArchived(restoreArchived(row, projectRoot, globalRoot, pf))
                            skillReload++
                        },
                        onDelete = { row ->
                            val o = deleteArchived(row, confirmingDelete?.absolutePath == row.file.absolutePath)
                            when (o) {
                                is ArchivedOutcome.NeedsConfirm -> confirmingDelete = row.file
                                is ArchivedOutcome.Deleted -> confirmingDelete = null
                                else -> Unit
                            }
                            sayArchived(o)
                            skillReload++
                        },
                    )
                }

                // ── 第三十四批 A 段 · 详情对话框（整行可点的落点）────────────────
                detail?.let { d ->
                    SkillDetailDialog(
                        detail = d,
                        onDismiss = { detail = null },
                        onRestoreBackup = {
                            // 写盘仍然只有 SkillStore.restore 那一条（它自己先备份当前正文再覆盖）
                            restoreLast(baopuPersonaLayerOf(d.scope), d.name)
                            detail = skillDetailRow(d.name, d.scope, projectRoot, globalRoot)
                        },
                        onEdit = {
                            // 进编辑前**现读一次**：详情那屏可能是几分钟前打开的，中间「用一次」动过正文
                            editing = skillDetailRow(d.name, d.scope, projectRoot, globalRoot)
                            detail = null
                        },
                    )
                }

                // ── 第三十四批 C 段 · 编辑（复用 SkillEditorDialog，名字锁定）──────
                editing?.let { d ->
                    SkillEditorDialog(
                        onDismiss = { editing = null },
                        onSaved = { result ->
                            val msg = when (result) {
                                is com.example.zhengdao.baopu.SkillWriteResult.Written ->
                                    res.getString(R.string.skill_edit_saved)
                                is com.example.zhengdao.baopu.SkillWriteResult.Rejected -> result.reason
                            }
                            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                            skillReload++
                        },
                        projectRoot = projectRoot,
                        globalRoot = globalRoot,
                        personaFiles = pf,
                        backupStamp = com.example.zhengdao.core.TimeFormats.fileStamp(),
                        lockedName = d.name,
                        initialBody = stripStatusHeader(d.body),
                        initialScope = d.scope,
                        initialDraft = d.isDraft,
                        originalBody = d.body,
                    )
                }

                // ── 第一百八十批 · 失败详情（同类失败组行的落点；判据与文案在 BaopuSkillFailure）──
                failureDetail?.let { g ->
                    SkillFailureDetailDialog(group = g, onDismiss = { failureDetail = null })
                }

                Spacer(Modifier.height(6.dp))
                // B/C 人设只读展示（§2.5：能看见；编辑留给后续批次）
                Text(
                    text = stringResource(R.string.skill_persona_b),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (!bText.isNullOrBlank()) {
                    Text(
                        text = bText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(R.string.skill_persona_c),
                    style = MaterialTheme.typography.labelLarge,
                )
                if (!cText.isNullOrBlank()) {
                    Text(
                        text = cText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            }
        }
    }
}

/**
 * 第二百六十四批（A-P2-4）：技能审阅卡的**整份读盘快照**。
 *
 * 为什么要一次算完再交给界面：这一屏原来有十来处 `remember {...}` 在组合线程上现读盘——
 * 两层人设原文、两份索引、`_重验.json` 的算表＋幂等写、草稿扫盘、免批名单、失败态 SQLite、
 * 两份 `_分类.json`、归档扫盘，再加每个索引行一次 `SkillStore.backupsOf(...)`（listFiles）。
 * 技能一多，进设置页第一帧就卡在读盘上（StrictMode `detectDiskReads` 同一帧报一串）。
 *
 * 快照在 [loadSkillReview] 里由 `Dispatchers.IO` 算完才赋值；界面拿到的是不可变数据。
 * **口径没动**：索引行解析、分类重排、失败聚合、归档顺序、空态文案都还是原来那些函数。
 */
private data class SkillReviewData(
    val bText: String?,
    val cText: String?,
    val globalLines: List<SkillRules.IndexLine>,
    val projectLines: List<SkillRules.IndexLine>,
    val failureRows: List<SkillFailureRow>,
    val failureGroups: List<SkillFailureGroup>,
    val failureByKey: Map<Pair<Boolean, String>, SkillFailureRow>,
    val draftRows: List<SkillDraftRow>,
    val draftGlobalNames: Set<String>,
    val draftProjectNames: Set<String>,
    val autoNames: Set<String>,
    val globalCats: SkillCategoryTable,
    val projectCats: SkillCategoryTable,
    val archivedRows: List<ArchivedSkillRow>,
    val globalBackupNames: Set<String>,
    val projectBackupNames: Set<String>,
)

/** 索引行 → 技能正文文件。落点与 SkillRules 同一口径（页面内那层同名函数只是补两个根目录）。 */
private fun skillFileOf(
    layer: PersonaLayer,
    name: String,
    globalRoot: File,
    projectRoot: File,
): File {
    val root = when (layer) {
        PersonaLayer.B_GLOBAL -> globalRoot
        else -> projectRoot
    }
    val dir = when (layer) {
        PersonaLayer.B_GLOBAL -> SkillRules.globalSkillDir(root)
        else -> SkillRules.projectSkillDir(root)
    }
    return File(File(dir, name), SkillRules.SKILL_FILE)
}

/**
 * 一层里「有备份可回滚」的名字。
 *
 * 原来这是每个索引行在组合期各查一次 `SkillStore.backupsOf(...)`（listFiles）——
 * 一屏几十行就是几十次目录读。挪进 IO 后一次算完，界面只做集合查名。
 */
private fun backupNames(
    lines: List<SkillRules.IndexLine>,
    layer: PersonaLayer,
    globalRoot: File,
    projectRoot: File,
): Set<String> = lines.mapNotNull { line ->
    if (SkillStore.backupsOf(skillFileOf(layer, line.name, globalRoot, projectRoot)).isNotEmpty()) {
        line.name
    } else {
        null
    }
}.toSet()

/**
 * 技能审阅卡的全部读盘（第二百六十四批）：**只许在 IO 线程调用**。
 *
 * 顺序与原来逐句一致：先读人设原文→解析索引→算待重验表（旁挂 `_重验.json` 幂等写仍在
 * 数据层 `refreshRecheck`，本函数不新开写口）→草稿/免批/失败态→两份分类表→归档。
 * 判据一个字没改，改的只是这些语句在哪条线程跑。
 */
private fun loadSkillReview(
    context: Context,
    personaFiles: PersonaFiles,
    globalRoot: File,
    projectRoot: File,
): SkillReviewData {
    val bText = personaFiles.read(PersonaLayer.B_GLOBAL)
    val cText = personaFiles.read(PersonaLayer.C_PROJECT)
    val globalLines = SkillRules.parseIndexLines(bText, MemoryScope.GLOBAL)
    val projectLines = SkillRules.parseIndexLines(cText, MemoryScope.PROJECT)
    // ── 第五十七批 §1.2 · 待重验（旁挂 `_重验.json`，SKILL.md 一个字节不动）──
    // 判据是纯函数（SkillRefine.expiryVerdict），证据来自 skill_event 表；
    // 算表＋幂等写旁挂 JSON 全在数据层函数 refreshRecheck（T5：设置页零写盘）。
    // 记录上线前没有 use 数据 ⇒ 判不了 ⇒ 不标（宁可漏标不冤枉）。只提示不处置。
    val d = com.example.zhengdao.baopu.BaopuRuntime.db(context)
    val now = System.currentTimeMillis()
    fun oksOf(name: String): List<Boolean> = d.read { x ->
        val s2 = com.example.zhengdao.baopu.BaopuSql.recentUseOks(
            name, com.example.zhengdao.baopu.SkillRefine.SkillExpiry.FAIL_WINDOW,
        )
        x.rawQuery(s2.sql, s2.args).use { c ->
            (0 until c.count).map { c.moveToPosition(it); c.getInt(0) == 1 }
        }
    }
    fun lastOf(name: String): Long? = d.read { x ->
        val s2 = com.example.zhengdao.baopu.BaopuSql.lastUseAt(name)
        x.rawQuery(s2.sql, s2.args).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    }
    val recheckTables = mapOf(
        "global" to refreshRecheck(
            SkillRules.globalSkillDir(globalRoot), globalLines, ::oksOf, ::lastOf, now,
        ),
        "project" to refreshRecheck(
            SkillRules.projectSkillDir(projectRoot), projectLines, ::oksOf, ::lastOf, now,
        ),
    )
    val globalRecheck: Map<String, String> = recheckTables["global"].orEmpty()
    val projectRecheck: Map<String, String> = recheckTables["project"].orEmpty()
    // ── 第一百八十批 · 失败态摘要优先 ─────────────────────────────────
    // 失败（待重验）技能聚成「同类失败 ×N」，判语原句只进详情——原来每个技能行下
    // 铺一句红判语，失败一多就是一长串扫不动。聚合判据在 BaopuSkillFailure（纯函数，
    // JVM 可测）；最近失败时刻来自 skill_event **只读**查询，判据/存储一个字不改。
    // 草稿数（待转正）也在这里先算好：顶部读数行要用，下面草稿段共用同一份。
    val draftRows = draftSkillRows(projectRoot, globalRoot)
    // 第一百九十二批：免批技能名单（`_变更.jsonl` 最后一行 action=auto 的项目技能）——
    // 技能页标「免批」标签与「撤销」按钮都认这份名单；被确认制改过或撤过的自动掉出。
    val autoNames = com.example.zhengdao.baopu.SkillAutoWrite.autoWrittenNames(
        com.example.zhengdao.baopu.SkillRules.projectSkillDir(projectRoot),
    )
    fun lastFailedAtOf(name: String): Long? = d.read { x ->
        // 只读查询（BaopuDb 同族 helper，180 批新增）；查不到/判不了 ⇒ null 不拦截
        val s2 = com.example.zhengdao.baopu.BaopuSql.lastFailedUseAt(name)
        x.rawQuery(s2.sql, s2.args).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    }
    val failureRows = buildSkillFailureRows(globalRecheck, projectRecheck, ::lastFailedAtOf)
    return SkillReviewData(
        bText = bText,
        cText = cText,
        globalLines = globalLines,
        projectLines = projectLines,
        failureRows = failureRows,
        failureGroups = aggregateSkillFailures(failureRows),
        // 行内短状态查这个表（键带层：两层同名各算各的，与列表同一口径）
        failureByKey = failureRows.associateBy { it.global to it.name },
        draftRows = draftRows,
        draftGlobalNames = draftRows.filter { it.scope == SkillScope.GLOBAL }.map { it.name }.toSet(),
        draftProjectNames = draftRows.filter { it.scope == SkillScope.PROJECT }.map { it.name }.toSet(),
        autoNames = autoNames,
        // 第三十六批 B 段：两层各一份分类表（全局那份在 App 私有、项目那份在工作区，互不串）
        globalCats = readCategories(SkillRules.globalSkillDir(globalRoot)),
        projectCats = readCategories(SkillRules.projectSkillDir(projectRoot)),
        archivedRows = archivedSkillRows(projectRoot, globalRoot),
        globalBackupNames = backupNames(globalLines, PersonaLayer.B_GLOBAL, globalRoot, projectRoot),
        projectBackupNames = backupNames(projectLines, PersonaLayer.C_PROJECT, globalRoot, projectRoot),
    )
}

/**
 * 抱朴工具的开关标签（第四百一十三批：手写 `when` → [BaopuToolLabels] 数据表）。
 *
 * 为什么不再是一张 75 行的 `when`：那张表与 `BaopuToolCatalog.ENTRIES` 之间没有机械约束，
 * 加工具忘了补一行只能靠人记得去改测试；而 141 批把逐工具开关换成组摘要卡之后，这两个
 * 函数在界面上已经没有调用点，只剩测试在钉它们存在（两份死代码）。现在键值仍在
 * [BaopuToolLabels]，但**覆盖性由 `ToolGroupTable.switchableNames()` 派生核对**：
 * 目录里多一个、少一个都会让 `BaopuToolLabelCoverageTest` 红并点名。
 *
 * 为什么这里还留一个同名 `private fun`：`BaopuSettingsSliceGateTest` 把「本页必须有
 * `private fun baopuToolLabel`」钉成了门禁（81 批的抽取契约），保留它作为本页的唯一入口，
 * 页面里仍然**不调用**它（成员名单不进 UI，141 批）。
 */
private fun baopuToolLabel(name: String): Int = BaopuToolLabels.label(name)

/**
 * 思考深度四档的标签（自 SettingsDataActivity 原样搬入；与 ModelParams.EFFORT_LEVELS 一一对应）。
 * 同 baopuToolLabel 的理由：ModelParams 在 baopu 包（零 Android 依赖），R 引用不能进那里。
 */
private fun effortLabel(level: String): Int = when (level) {
    ModelParams.EFFORT_NONE -> R.string.baopu_effort_none
    ModelParams.EFFORT_LOW -> R.string.baopu_effort_low
    ModelParams.EFFORT_HIGH -> R.string.baopu_effort_high
    ModelParams.EFFORT_MAX -> R.string.baopu_effort_max
    else -> throw IllegalArgumentException("未知思考档位「$level」：四档映射漏了，请补 effortLabel")
}

/** 抱朴工具的开关副标题（413 起同 [baopuToolLabel]：值在 [BaopuToolLabels].DESC，覆盖性由目录派生核对）。 */
private fun baopuToolDesc(name: String): Int = BaopuToolLabels.desc(name)

/** 第一百六十五批：人设包预览——正文逐字显示，外加一句「会改变什么」。 */
@Composable
private fun PersonaPackPreviewDialog(pack: PersonaPackPayload, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.persona_pack_preview_title, pack.name),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.persona_pack_preview_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = pack.text,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.persona_pack_close))
                    }
                }
            }
        }
    }
}

/** 第一百六十五批：新建/编辑人设包（名字在编辑时锁死——改名＝另建一份）。 */
@Composable
private fun PersonaPackEditorDialog(
    initialName: String,
    initialText: String,
    nameLocked: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> PersonaPackResult,
    onSaved: (PersonaPackPayload) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var body by remember { mutableStateOf(initialText) }
    var error by remember { mutableStateOf<String?>(null) }
    val res = LocalResources.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = if (nameLocked) {
                        stringResource(R.string.persona_pack_editor_edit, initialName)
                    } else {
                        stringResource(R.string.persona_pack_editor_new)
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.persona_pack_name)) },
                    singleLine = true,
                    enabled = !nameLocked,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text(stringResource(R.string.persona_pack_text)) },
                    minLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = zhengdaoErrorText(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.persona_pack_cancel))
                    }
                    TextButton(onClick = {
                        when (val r = onSave(name, body)) {
                            is PersonaPackResult.Ok -> onSaved(r.pack)
                            is PersonaPackResult.Rejected -> error = personaPackErrorText(res, r)
                        }
                    }) {
                        Text(stringResource(R.string.persona_pack_save))
                    }
                }
            }
        }
    }
}

/** 第一百六十五批：删除确认——只删这套包的两个自有文件，日记/产物/记忆不动。 */
@Composable
private fun PersonaPackDeleteDialog(
    pack: PersonaPackSummary,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = stringResource(R.string.persona_pack_delete_title, pack.name),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.persona_pack_delete_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.persona_pack_cancel))
                    }
                    TextButton(onClick = onConfirm) {
                        Text(stringResource(R.string.persona_pack_delete))
                    }
                }
            }
        }
    }
}

/** 可读错误 → 一句人话（数据层只给分类，文案全在这边）。 */
private fun personaPackErrorText(
    res: android.content.res.Resources,
    r: PersonaPackResult.Rejected,
): String = when (r.error) {
    PersonaPackError.NAME_INVALID -> res.getString(R.string.persona_pack_err_name)
    PersonaPackError.EMPTY -> res.getString(R.string.persona_pack_err_empty)
    PersonaPackError.TOO_LARGE -> res.getString(R.string.persona_pack_err_too_large)
    PersonaPackError.BAD_UTF8 -> res.getString(R.string.persona_pack_err_utf8)
    PersonaPackError.NOT_FOUND -> res.getString(R.string.persona_pack_err_not_found)
    PersonaPackError.IO -> res.getString(R.string.persona_pack_err_io, r.detail.ifBlank { "io" })
}

/** SAF 打开的文件名（导入时只借它起目录名；读不到就用界面给的后备名）。 */
private fun queryOpenDisplayName(ctx: android.content.Context, uri: android.net.Uri): String? =
    runCatching {
        ctx.contentResolver
            .query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

// ─────────────────────────────────────────────────────────────────────────────
// 第二百八十五批 · 人设「加一条」＋「恢复出厂」
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 你自己往人设里加一条（默认 **C 层**，只对当前工作区生效）。
 *
 * 三条口径（用户 2026-10-29 定）：
 * 1. **用户加的一律 C 层**——「记进本项目」是主按钮，不需要任何确认；
 * 2. **要升全局必须显式点「全局」并二次确认**——复用 96 批 `PersonaApprovalCard`
 *    的作用域口径（那里只有 B 层补丁才给「全局（仅 B）」按钮，文案与 detail 都从它取，
 *    本页不另写一套作用域解释）；
 * 3. **入账**：每次（成功或被拒）都进 `人设账.jsonl`，记 谁／何时／原文。
 *
 * 为什么不用 ask_user 卡片而用 AlertDialog：设置页不在对话流里，弹对话卡会把用户
 * 从设置页拽走；二次确认要的是"同一页里再点一次"，不是换一个界面。
 */
@Composable
private fun PersonaAddSection(ctx: Context, res: Resources) {
    val pfr = remember { BaopuRuntime.personaFiles(ctx) }
    var draft by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var askGlobal by remember { mutableStateOf(false) }
    val usingFactory = remember(tick) { pfr.usingFactory() }
    val lastChange = remember(tick) { PersonaChangeLedger.replay(1).firstOrNull() }

    fun submit(consent: PersonaConsent, scope: PersonaPatchScope) {
        val text = draft.trim()
        if (text.isEmpty()) {
            Toast.makeText(ctx, res.getString(R.string.persona_add_blank), Toast.LENGTH_SHORT).show()
            return
        }
        val wsId = PersonaPatchApply.workspaceIdOf(pfr)
        val patch = PersonaPatch(
            scope = scope,
            workspaceId = if (scope == PersonaPatchScope.C_PROJECT) wsId else null,
            sections = listOf(PersonaSection(PersonaSectionKind.RULES, text)),
            reason = res.getString(R.string.persona_add_reason),
        )
        // 第四百六十四批 ①：输入框不再按单条上限砍字（砍掉就是**静默丢字**），
        // 放行到「一条条款最多能有多长」；真超长交给 [PersonaPatchApply.applySegmented]
        // 分段落盘，回执里写清段数（464 前要在这里被 `validate` 拒成「条款太长」）。
        val seg = PersonaPatchApply.applySegmented(patch, consent, wsId, pfr, source = "设置页手写")
        val r = seg.outcome
        val msg = when (r) {
            is PersonaApplyResult.Applied ->
                res.getString(R.string.persona_add_done) +
                    if (seg.segments.size > 1) "，${seg.receipt()}" else ""
            is PersonaApplyResult.Rejected -> r.reason
        }
        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        if (r is PersonaApplyResult.Applied) draft = ""
        tick += 1
    }

    SectionCard(res.getString(R.string.persona_add_card)) {
        Text(
            text = res.getString(R.string.persona_add_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it.take(PersonaCapacity.maxClauseChars()) },
            singleLine = true,
            label = { Text(res.getString(R.string.persona_add_hint)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))
        PersonaAddActions(
            ctx = ctx,
            res = res,
            pfr = pfr,
            draft = draft,
            onAskGlobal = { askGlobal = true },
            onSubmitLocal = { submit(PersonaConsent.WORKSPACE, PersonaPatchScope.C_PROJECT) },
            onRestored = { tick += 1 },
        )
        Text(
            text = res.getString(
                if (usingFactory) R.string.persona_add_factory_on else R.string.persona_add_factory_off,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        lastChange?.let {
            // 恢复出厂时账上记的是出厂全文，取前 20 字只会显示成 "# 出厂项目人设 ## 风格"——
            // 那种行用户看不出发生了什么，所以这种情况直接说"恢复出厂"。
            val what = if (it.reason.contains("恢复出厂")) {
                it.reason.take(20)
            } else {
                it.text.replace("\n", " ").take(20)
            }
            Text(
                text = res.getString(R.string.persona_add_last, it.who.cn, what),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    PersonaGlobalConfirmDialog(askGlobal, res, draft, onDismiss = { askGlobal = false }) {
        askGlobal = false
        submit(PersonaConsent.GLOBAL, PersonaPatchScope.B_GLOBAL)
    }
}

/**
 * 人设区那排按钮（恢复出厂／升全局／记进本项目）。
 *
 * 抽出来只为压 [PersonaAddSection] 的长度（detekt LongMethod 60），行为逐行照搬。
 */
@Composable
private fun PersonaAddActions(
    ctx: Context,
    res: Resources,
    pfr: PersonaFiles,
    draft: String,
    onAskGlobal: () -> Unit,
    onSubmitLocal: () -> Unit,
    onRestored: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = {
                val msg = when (val x = PersonaPatchApply.restoreFactory(pfr)) {
                    is PersonaApplyResult.Applied -> res.getString(R.string.persona_add_restored)
                    is PersonaApplyResult.Rejected -> x.reason
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                onRestored()
            },
        ) { Text(res.getString(R.string.persona_add_restore)) }
        Spacer(Modifier.weight(1f))
        TextButton(enabled = draft.isNotBlank(), onClick = onAskGlobal) {
            Text(res.getString(R.string.persona_add_global))
        }
        Spacer(Modifier.width(8.dp))
        Button(enabled = draft.isNotBlank(), onClick = onSubmitLocal) {
            Text(res.getString(R.string.persona_add_local))
        }
    }
}

/**
 * 「升全局」二次确认（只给人设区用）。
 *
 * 复用 96 批的作用域裁剪：问题与 detail 都从 [PersonaApprovalCard] 取，
 * 本页不自己解释"全局意味着什么"——两套解释迟早会说法不一。
 */
@Composable
private fun PersonaGlobalConfirmDialog(
    visible: Boolean,
    res: Resources,
    draft: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (!visible) return
    val globalPatch = PersonaPatch(
        scope = PersonaPatchScope.B_GLOBAL,
        workspaceId = null,
        sections = listOf(PersonaSection(PersonaSectionKind.RULES, draft.trim())),
        reason = res.getString(R.string.persona_add_reason),
    )
    val req = PersonaApprovalCard.request(globalPatch)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(req.question) },
        text = {
            Text(req.options.firstOrNull { it.id == PersonaApprovalCard.ID_GLOBAL }?.detail.orEmpty())
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(res.getString(R.string.persona_add_global_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(res.getString(R.string.persona_add_cancel))
            }
        },
    )
}
