// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百六十八批 · 角色卡八步向导 UI。挂在设置页「当前作品」节下方（复用 1249 选作品）。
//
// 三条硬口径在 UI 这一侧的落点：
//   ① AI 不直接写卡 —— 第 5 步 [ConfirmStep] 只有一个「确认写入」按钮，点了才把 Grant 置 CONFIRMED；
//      第 6 步的保存只在这个态下发生，未确认走不到（逻辑层 CardSetupFlow.save 有第二道闸）。
//   ② UI 不自己算 —— 档位清单、生效性、身子状态全从逻辑层（世界模型）取，本文件不写死档名、
//      不算 660 状态；seed 预览逐字显示生成器给的那一行。
//   ③ 无读者字段显式 —— 第 4 步 [EditStep] 对 effective=false 的格显示「暂不生效」标签。
//
// 追加（承 1260）：state=null 时第 8 步显示 [NullStateBlock]——点名缺失区中文名、说两道门、给下一步。
//
// 追加（承 1305，病根见 1290 §2 / 1298 复现矩阵）：
//   ① 第 4 步被拒不再静默——拒因（CardSheetEdit 的 why）当场红字落在那一行下面；
//   ② 按钮只写动作（「保存这版卡」／「重开校验」），结论只出现在结果行；
//   ③ 第 6 步点保存当场给回执：先「保存中…」，落盘完把路径/版次/来源或拒因写在按钮下方。
//   判定一个字没改：仍是 1250 的 CardSheetEdit／CardSheetSave，1267 的三道闸不动。
//
// 复杂度纪律：每一步一个独立 @Composable 小函数，主函数只做状态路由（detektWall 圈复杂度 ≤15）。
//
// 追加（承 1324，病根见 1290 §2／1298 复现矩阵）：
//   ① 组合期间零 IO —— 第 3 步的身子状态、第 4 步的 13 区清单不再在组合里读盘：
//      produceState 挂键取一次，界面只收结果；读盘口全在 [CardSetupIo]（全 suspend，
//      组合函数调不到它，靠类型兑现这条纪律）。
//   ② 一次取数拿齐 —— 身子状态的「有没有」与「为什么没有」来自同一次 feed，
//      不再出现「状态取一遍、降级原因再取一遍」。
//   ③ 第 8 步的重开校验（两次读卡＋缺区说明）也搬进 IO；点了先把按钮锁住，跑完才放开。
//   判定一个字没改：660 的装配、1250 的读卡、1267 的保存闸都不动，改的只是线程与次数。
package com.example.zhengdao.ui.baopu

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.zhengdao.R
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.WorkScopeSelection
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.EditResult
import com.example.zhengdao.baopu.state.cardsetup.BodyStatus
import com.example.zhengdao.baopu.state.cardsetup.CardSetupFlow
import com.example.zhengdao.baopu.state.cardsetup.EditItem
import com.example.zhengdao.baopu.state.cardsetup.Grant
import com.example.zhengdao.baopu.state.cardsetup.IndexRefreshView
import com.example.zhengdao.baopu.state.cardsetup.RolePickFlow
import com.example.zhengdao.baopu.state.cardsetup.RolePickView
import com.example.zhengdao.baopu.state.cardsetup.NullStateExplain
import com.example.zhengdao.baopu.state.cardsetup.ProposalView
import com.example.zhengdao.baopu.state.cardsetup.ReloadOutcome
import com.example.zhengdao.baopu.state.cardsetup.SaveOutcome
import com.example.zhengdao.baopu.state.cardsetup.SETUP_AS_OF
import com.example.zhengdao.baopu.state.cardsetup.SetupStep
import com.example.zhengdao.baopu.state.cardsetup.ZoneDeficiency
import com.example.zhengdao.keepalive.CoroutineCrashHandler
import com.example.zhengdao.ui.SectionCard
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置页那一节：一行说明 ＋ 入口按钮；点开进八步向导。1352 起同节带「旧卡迁移预览」入口。 */
@Composable
internal fun CardSetupSection() {
    var open by remember { mutableStateOf(false) }
    var migrationOpen by remember { mutableStateOf(false) }
    SectionCard(stringResource(R.string.baopu_cardui_card)) {
        Text(
            text = stringResource(R.string.baopu_cardui_desc),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.baopu_cardui_open))
        }
        // 1352：旧卡格式迁移预览入口——只读预览五要素，拒绝不写盘，确认才保存。
        TextButton(onClick = { migrationOpen = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.baopu_cardui_migration_open))
        }
    }
    if (open) CardSetupDialog(onClose = { open = false })
    if (migrationOpen) CardMigrationDialog(onClose = { migrationOpen = false })
}

/**
 * 八步向导。状态全部在 remember 里：向导里改的东西不落盘，只有第 5 步确认后第 6 步才写。
 * 每一步的 Composable 见同名函数（Step*）——R1 的「八步各有页面/对话框」落点。
 */
@Composable
private fun CardSetupDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val root: File = remember { BaopuRuntime.workspaceRoot(ctx) }
    val work = remember { WorkScopeSelection.current() }
    val rolePick: RolePickView = remember {
        RolePickFlow.of(WorkScopeSelection.currentRole(), WorkScopeSelection.availableRoles(root, work))
    }
    var step by remember { mutableStateOf(SetupStep.PICK_WORK) }
    // 1323：先读当前角色当默认值；没选过就从索引里的现有角色点一个，绝不空串开走。
    var roleId by remember { mutableStateOf(rolePick.roleId) }
    var seedText by remember { mutableStateOf("20261208") }
    // 1322③⑤：职业／形容词来自 1202 词表（默认取表首档）；seed 可重抽，原 seed 记入账。
    var occupationId by remember { mutableStateOf(CardSetupFlow.occupationChoices().first().first) }
    var adjectiveIds by remember { mutableStateOf(listOf(CardSetupFlow.adjectiveChoices().first().first)) }
    var rerollNote by remember { mutableStateOf("") }
    var proposal by remember { mutableStateOf<ProposalView?>(null) }
    var draft by remember { mutableStateOf<CardDraft?>(null) }
    var grant by remember { mutableStateOf(Grant.NONE) }
    var saveMsg by remember { mutableStateOf("") }
    // 1305①：第 4 步的拒因按字段挂在这里，当场显示；不再借 saveMsg（那只在第 7 步出现）。
    var editNote by remember { mutableStateOf<FieldNote?>(null) }
    // 1322②：13 区色值那一块的拒因，与普通字段注记分开挂，不串味。
    var zoneNote by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf<ReloadOutcome?>(null) }
    // 1326①：三态（Ready／Unavailable／Missing）——「还没供给完」不能显示成「缺区」。
    var explain by remember { mutableStateOf<ZoneDeficiency.Explain?>(null) }

    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(text = step.cn, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))

                when (step) {
                    SetupStep.PICK_WORK -> PickWorkStep(work)
                    SetupStep.PICK_ROLE -> PickRoleStep(roleId, rolePick) { roleId = it }
                    SetupStep.GENERATE -> GenerateStep(
                        seedText, proposal, work, roleId, root, occupationId, adjectiveIds, rerollNote,
                        onOccupation = { occupationId = it },
                        onAdjective = { id ->
                            // 多选 toggle：点已选的去掉、点未选的加上；至少保留一个（空集回退表首档）。
                            val picked = if (id in adjectiveIds) adjectiveIds - id else adjectiveIds + id
                            adjectiveIds = picked.ifEmpty { listOf(CardSetupFlow.adjectiveChoices().first().first) }
                        },
                        onReroll = {
                            val seed = seedText.toLongOrNull() ?: 0L
                            val r = CardSetupFlow.rerollSeed(
                                seed, work.orEmpty(), roleId, SETUP_AS_OF, occupationId, adjectiveIds,
                            )
                            seedText = r.newSeed.toString()
                            rerollNote = r.ledgerLine
                            proposal = r.view
                            if (r.view is ProposalView.Ready) draft = r.view.draft
                        },
                    ) { seed, view ->
                        seedText = seed
                        proposal = view
                        if (view is ProposalView.Ready) draft = view.draft
                    }
                    SetupStep.EDIT -> EditStep(
                        draft, editNote, root, seedText.toLongOrNull() ?: 0L, zoneNote,
                        onEdit = { fieldId, value ->
                            applyEdit(draft, fieldId, value, onDraft = { draft = it }, onNote = { editNote = it })
                        },
                        onZoneColors = { colors ->
                            applyZoneColors(draft, colors, onDraft = { draft = it }, onNote = { zoneNote = it })
                        },
                    )
                    SetupStep.CONFIRM -> ConfirmStep(grant) { grant = it }
                    SetupStep.SAVE -> SaveStep(draft, grant, root, work, roleId, proposal, onSaved = { saveMsg = it })
                    SetupStep.FREEZE -> FreezeStep(saveMsg)
                    SetupStep.RELOAD -> ReloadStep(root, work, roleId, draft, reload, explain) { r, e ->
                        reload = r
                        explain = e
                    }
                }

                Spacer(Modifier.height(12.dp))
                StepNav(
                    step = step,
                    canAdvance = canAdvance(step, work, roleId, draft, grant),
                    onBack = { step = step.prev() },
                    onNext = { step = step.next() },
                    onClose = onClose,
                )
            }
        }
    }
}

/** ① 选作品（显示 1249 已选的作品；改作品去上一节，这里不重复做作品管理）。 */
@Composable
private fun PickWorkStep(work: String?) {
    Text(stringResource(R.string.baopu_cardui_s1), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(
        text = if (work.isNullOrBlank()) stringResource(R.string.baopu_cardui_work_none)
        else stringResource(R.string.baopu_cardui_work_hint, work),
        style = MaterialTheme.typography.bodyMedium,
    )
}

/**
 * ② 新建/选中男主：roleId 默认取 1255 的当前角色；没选过就把 `_index.json` 里现有角色列出来点。
 * 空串不是「选好了」——导航闸照旧不放行，界面另有明确提示。
 */
@Composable
private fun PickRoleStep(roleId: String, pick: RolePickView, onRole: (String) -> Unit) {
    Text(stringResource(R.string.baopu_cardui_s2), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = roleId,
        onValueChange = onRole,
        label = { Text(stringResource(R.string.baopu_cardui_role_label)) },
        placeholder = { Text(stringResource(R.string.baopu_cardui_role_placeholder)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (pick.roleId.isNotBlank()) {
        Text(
            text = stringResource(R.string.baopu_cardui_role_current, pick.roleId),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    pick.hint?.let {
        Text(text = it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
    }
    if (pick.choices.isNotEmpty()) {
        Text(stringResource(R.string.baopu_cardui_role_choices), style = MaterialTheme.typography.labelSmall)
        pick.choices.forEach { rid ->
            TextButton(onClick = { onRole(rid) }) { Text(rid) }
        }
    }
}

/** ③ 生成提案预览：seed 逐字来自生成器那一行；UI 只显示，不另算 seed。 */
@Composable
private fun GenerateStep(
    seedText: String,
    proposal: ProposalView?,
    work: String?,
    roleId: String,
    root: File,
    occupationId: String,
    adjectiveIds: List<String>,
    rerollNote: String,
    onOccupation: (String) -> Unit,
    onAdjective: (String) -> Unit,
    onReroll: () -> Unit,
    onGenerated: (String, ProposalView) -> Unit,
) {
    Text(stringResource(R.string.baopu_cardui_s3), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    OutlinedTextField(
        value = seedText,
        onValueChange = {},
        label = { Text(stringResource(R.string.baopu_cardui_seed_label)) },
        singleLine = true,
        readOnly = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(4.dp))
    // 1322③／④ 职业与形容词选项：逐字来自 1202 词表（逻辑层给，UI 不写死）。
    ChoicePicker(
        labelRes = R.string.baopu_cardui_occupation_label,
        choices = CardSetupFlow.occupationChoices(),
        selected = { id -> id == occupationId },
        onPick = onOccupation,
    )
    ChoicePicker(
        labelRes = R.string.baopu_cardui_adjective_label,
        choices = CardSetupFlow.adjectiveChoices(),
        selected = { id -> id in adjectiveIds },
        onPick = onAdjective,
    )
    Spacer(Modifier.height(4.dp))
    // 1322⑤ 重抽 seed：原 seed 记入账，新提议当场出。
    TextButton(onClick = onReroll, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.baopu_cardui_reroll))
    }
    if (rerollNote.isNotBlank()) {
        Text(rerollNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = {
            if (work.isNullOrBlank()) return@Button
            val seed = seedText.toLongOrNull() ?: 0L
            val view = CardSetupFlow.propose(seed, work, roleId, SETUP_AS_OF, occupationId, adjectiveIds)
            onGenerated(seedText, view)
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.baopu_cardui_generate)) }
    // 预览：显示生成器给的整行（含 seed）；失败显示原因。
    when (proposal) {
        is ProposalView.Ready -> Text(
            text = stringResource(R.string.baopu_cardui_preview, proposal.previewLine),
            style = MaterialTheme.typography.bodySmall,
        )
        is ProposalView.Refused -> Text(
            text = stringResource(R.string.baopu_cardui_error, proposal.code, proposal.why),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        null -> Unit
    }
    // 1324①：身子状态不在组合里现读。挂到 root/work/roleId 上，IO 里取一次，界面只收结果；
    // 取数中（null）不冒充「未设定」——旧路径本来也要读完才有话可说，此后每帧与旧路径逐字相同。
    val statusState = produceState<BodyStatus?>(initialValue = null, root, work, roleId) {
        value = CardSetupIo.bodyStatus(root, work.orEmpty(), roleId)
    }
    val status = statusState.value
    if (status != null && !status.hasState) {
        Text(
            text = stringResource(R.string.baopu_cardui_state_null, status.degrade),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * 1322③／④ · 一组 1202 档选项。档名（id 与中文）由逻辑层逐字给出，本函数只渲染：
 * 选中的打勾，点一个回调一个——不在这里写死任何档名，也不编「其他／默认」。
 */
@Composable
private fun ChoicePicker(
    labelRes: Int,
    choices: List<Pair<String, String>>,
    selected: (String) -> Boolean,
    onPick: (String) -> Unit,
) {
    Text(stringResource(labelRes), style = MaterialTheme.typography.labelSmall)
    choices.forEach { (id, cn) ->
        TextButton(onClick = { onPick(id) }) {
            Text(if (selected(id)) stringResource(R.string.baopu_cardui_selected, cn) else cn)
        }
    }
}

/** ④ 逐字段编辑：effective=false 的格标「暂不生效」——硬口径③的 UI 落点；1322① 起含体重，② 追加 13 区色值。 */
@Composable
private fun EditStep(
    draft: CardDraft?,
    note: FieldNote?,
    root: File,
    seed: Long,
    zoneNote: String?,
    onEdit: (String, String) -> Unit,
    onZoneColors: (Map<String, com.example.zhengdao.baopu.state.form.ZoneColor>) -> Unit,
) {
    Text(stringResource(R.string.baopu_cardui_s4), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    val items: List<EditItem> = draft?.let { CardSetupFlow.editItems(it) }.orEmpty()
    items.forEach { item ->
        // 拒因只挂在被拒的那一格下面，不串到别的格。
        EditRow(item, note = note?.takeIf { it.fieldId == item.fieldId }?.why, onEdit = onEdit)
    }
    ZoneColorsBlock(draft, root, seed, zoneNote, onZoneColors)
}

/**
 * 1324 收尾（detekt：`ZoneColorsBlock` 圈复杂度 15，阈值内 14）：把生成器三态映射抽成**纯函数**。
 *
 * 行为逐字照搬原来写在 onClick 里的那条 `when`：
 *   - `Ready`   ⇒ 返回 13 区 hex（key＝区 id）＋ 空提示（成功不显示原因）；
 *   - `Absent`  ⇒ 不填色、提示原样透出 `why`（「没有基础肤色不编色」那条合法缺省）；
 *   - `Refused` ⇒ 不填色、提示拼「code：why」。
 *
 * 抽出来只为让组合函数少三条分支；映射本身没有新逻辑，也不碰 IO/线程。
 */
private fun zoneGenOutcome(
    s: com.example.zhengdao.baopu.state.cardsetup.ZoneGenState,
): Pair<Map<String, com.example.zhengdao.baopu.state.form.ZoneColor>?, String> = when (s) {
    is com.example.zhengdao.baopu.state.cardsetup.ZoneGenState.Ready ->
        // 1342：把生成批**连 source 一起**带上来，不再压成 hex——压了就分不清「生成器给的」与
        // 「用户改过的」，而那正是本单要留的两个事实。
        s.palette.colors to ""
    is com.example.zhengdao.baopu.state.cardsetup.ZoneGenState.Absent ->
        null to s.why
    is com.example.zhengdao.baopu.state.cardsetup.ZoneGenState.Refused ->
        null to "${s.code}：${s.why}"
}

/**
 * 1322② · 13 区色值录入块：区 id／中文名从 669 真源现取（逻辑层 [CardSetupFlow.zoneColorRows]），逐行一个
 * hex 输入框；「用生成器给一套」**真调** 1271 的生成器（[CardSetupFlow.zoneGeneratorState]）——成功则把 13 个 hex
 * 填进输入框（用户仍可改，写不写由「写入色值」决定），卡没基础肤色则显式说 absent、不编默认色。
 * 每行只在用户点「写入色值」后整组交逻辑层：来源由 [CardSetupFlow.zoneColorsForWrite] 逐区按事实
 * 标好（生成器给的／用户改过的／用户手填），[CardSetupFlow.editZoneColors] 只透传，不再整组盖一个 source。
 *
 * 1324①：区清单与生成器都要读 669 口径表——两处都改走 [CardSetupIo]（suspend、IO 线程），
 * 本函数只在拿到结果后排版；清单未到时既不冒充「读不到」，也不在组合里补读。
 */
@Composable
private fun ZoneColorsBlock(
    draft: CardDraft?,
    root: File,
    seed: Long,
    zoneNote: String?,
    onZoneColors: (Map<String, com.example.zhengdao.baopu.state.form.ZoneColor>) -> Unit,
) {
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.baopu_cardui_zone_title), style = MaterialTheme.typography.titleSmall)
    val rowsState = produceState<List<Pair<String, String>>?>(initialValue = null, root) {
        value = CardSetupIo.zoneRows(root)
    }
    val rows = rowsState.value ?: return
    if (rows.isEmpty()) {
        Text(stringResource(R.string.baopu_cardui_zone_no_source), style = MaterialTheme.typography.labelSmall)
        return
    }
    val texts = remember { mutableStateMapOf<String, String>() }
    var genNote by remember { mutableStateOf("") }
    // 1342：生成批原样留着（每区连 source／批次标签一起），它和输入框文本一比就知道哪几区被改过。
    var suggestion by remember {
        mutableStateOf<Map<String, com.example.zhengdao.baopu.state.form.ZoneColor>>(emptyMap())
    }
    var tone by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    // 基础肤色：逐字取 1207 词表，是生成器的色阶锚点（不落卡——那格 ABSENT）；选一个才能「给一套」。
    Text(stringResource(R.string.baopu_cardui_zone_tone_label), style = MaterialTheme.typography.labelSmall)
    CardSetupFlow.baseSkinToneChoices().forEach { t ->
        TextButton(onClick = { tone = t }) {
            Text(if (t == tone) stringResource(R.string.baopu_cardui_selected, t) else t)
        }
    }
    // 一键「用生成器给一套」：真调 1271；成功即填入 13 个 hex（用户可改），失败/absent 显式说原因。
    TextButton(
        onClick = {
            val d = draft ?: return@TextButton
            val tone0 = tone.ifBlank { null }
            scope.launch {
                // 1324 收尾（detekt：ZoneColorsBlock 圈复杂度 15>14）：三态映射抽成纯函数，
                // 组合函数里不再留 when 的三条分支。行为逐字不变（Ready 填 13 个 hex 且清提示；
                // Absent 只留 why；Refused 拼「code：why」）。
                val (colors, note) = zoneGenOutcome(CardSetupIo.zoneGen(root, d, seed, tone0))
                // 成功才替换生成批：失败（absent／refused）时保留上一批，输入框里已有的值不会被清掉。
                colors?.let { picked ->
                    suggestion = picked
                    picked.forEach { (zone, color) -> texts[zone] = color.hex }
                }
                genNote = note
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.baopu_cardui_zone_gen)) }
    if (genNote.isNotBlank()) {
        Text(genNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    rows.forEach { (zoneId, cn) ->
        ZoneColorRow(zoneId, cn, texts[zoneId].orEmpty(), suggestion) { texts[zoneId] = it }
    }
    TextButton(onClick = {
        // 1342：逐区按事实标来源——生成批仍是 generated(seed,ver)、改过的区 user(edited)、
        // 手填的 card:user；三种都带 acceptedByUser。整组盖一个 source 正是 1322 的病根。
        onZoneColors(CardSetupFlow.zoneColorsForWrite(suggestion, texts.toMap()))
    }, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.baopu_cardui_zone_write))
    }
    zoneNote?.let {
        Text(stringResource(R.string.baopu_cardui_edit_refused, it), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error)
    }
}

/**
 * 1342 · 一行色值：输入框 ＋ 来源提示。
 *
 * 提示不是 UI 自己猜的：`zoneWriteFacts` 按「生成批 vs 当前文本」给出事实，这里只把三档事实
 * 翻成文案（生成器建议／你改过的／你手填）。抽成独立函数是为了 `ZoneColorsBlock` 的圈复杂度不涨。
 */
@Composable
private fun ZoneColorRow(
    zoneId: String,
    cn: String,
    text: String,
    suggestion: Map<String, com.example.zhengdao.baopu.state.form.ZoneColor>,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        label = { Text(stringResource(R.string.baopu_cardui_zone_hex, cn)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val facts = CardSetupFlow.zoneWriteFacts(zoneId, suggestion, text)
    if (facts != null) {
        Text(
            text = stringResource(zoneFactsLabel(facts)),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 1342：三档来源事实 → 文案资源（UI 走资源，中英两套各一份）。 */
private fun zoneFactsLabel(
    facts: com.example.zhengdao.baopu.state.cardsetup.ZoneColorProvenance.Facts,
): Int = when {
    facts.editedByUser -> R.string.baopu_cardui_zone_edited
    facts.original == com.example.zhengdao.baopu.state.cardsetup.ZoneColorProvenance.Origin.GENERATED ->
        R.string.baopu_cardui_zone_from_gen
    facts.original == com.example.zhengdao.baopu.state.cardsetup.ZoneColorProvenance.Origin.USER ->
        R.string.baopu_cardui_zone_typed
    else -> R.string.baopu_cardui_zone_unknown
}

/** 1322②：色值写入拒因（绑到这一块，不与普通格注记串味）。 */
private fun applyZoneColors(
    draft: CardDraft?,
    colors: Map<String, com.example.zhengdao.baopu.state.form.ZoneColor>,
    onDraft: (CardDraft) -> Unit,
    onNote: (String?) -> Unit,
) {
    val d = draft ?: return
    when (val r = CardSetupFlow.editZoneColors(d, colors)) {
        is EditResult.Applied -> { onDraft(r.draft); onNote(null) }
        is EditResult.Refused -> onNote(r.why)
    }
}

/**
 * 一行编辑项：左侧「中文名：当前值」，右侧生效标记（生效／暂不生效）。
 * 可编辑的三项点开有档位/输入；只读的提案三轴只显示，不收编辑（但它「暂不生效」必须可见）。
 * 1305①：这一格被拒时，红字就落在这行下面——理由来自 CardSheetEdit 的 why，不许静默。
 */
@Composable
private fun EditRow(item: EditItem, note: String?, onEdit: (String, String) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.baopu_cardui_field_value, item.cn, item.current ?: "—"),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(
                if (item.effective) R.string.baopu_cardui_effective else R.string.baopu_cardui_not_effective,
            ),
            style = MaterialTheme.typography.labelSmall,
            color = if (item.effective) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (item.editable && item.options.isNotEmpty()) {
        // 闭集格：把世界模型给的档名逐个列出，点一个即改（档名不在这里写死）。
        item.options.forEach { opt ->
            TextButton(onClick = { onEdit(item.fieldId, opt) }) { Text(opt) }
        }
    }
    if (item.editable && item.options.isEmpty()) {
        // 数值格：给一个输入框，回车即改；不预填默认值（UI 不自己算）。
        var text by remember { mutableStateOf(item.current ?: "") }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(item.cn) },
            singleLine = true,
            isError = note != null,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                // 空串也交给判定层：它会给「要么给值，要么 absent」的理由，UI 不吞点击。
                TextButton(onClick = { onEdit(item.fieldId, text) }) { Text(stringResource(R.string.baopu_cardui_change)) }
            },
        )
    }
    // 1305①：拒因一行，红字，紧贴被拒的那一格。
    note?.let {
        Text(
            text = stringResource(R.string.baopu_cardui_edit_refused, it),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** ⑤ 用户确认：唯一的授权开关。不勾＝Grant.NONE，保存走不到。 */
@Composable
private fun ConfirmStep(grant: Grant, onGrant: (Grant) -> Unit) {
    Text(stringResource(R.string.baopu_cardui_s5), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.baopu_cardui_confirm_body), style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = grant == Grant.CONFIRMED,
            onCheckedChange = { onGrant(if (it) Grant.CONFIRMED else Grant.NONE) },
        )
        Text(stringResource(R.string.baopu_cardui_confirm_yes), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * ⑥ 保存：只在确认态落盘；**点完当场回执**（1305③）。
 *
 * 按钮只写动作（「保存这版卡」），不写结论；落盘在 IO 线程上跑，先把「保存中…」交给界面，
 * 再把结局（路径/版次/来源，或拒因）写在按钮下方——结果态才有结论，按钮上没有。
 * 换了一版草稿就清掉旧回执：旧回执留着，等于替这一版先宣布结果。
 */
@Composable
private fun SaveStep(
    draft: CardDraft?,
    grant: Grant,
    root: File,
    work: String?,
    roleId: String,
    proposal: ProposalView?,
    onSaved: (String) -> Unit,
    ) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    var phase by remember(draft) { mutableStateOf<SavePhase>(SavePhase.Idle) }
    // 1323：保存回执把索引补录结果也带回来，成功行与「切为当前角色」都留在这一步。
    var index by remember(draft) { mutableStateOf<IndexRefreshView?>(null) }

    Text(stringResource(R.string.baopu_cardui_s6), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = {
            val d = draft ?: return@Button
            if (work.isNullOrBlank() || phase is SavePhase.Saving) return@Button
            phase = SavePhase.Saving
            val seed = (proposal as? ProposalView.Ready)?.proposal?.seed
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    CardSetupFlow.save(root, d, grant, SETUP_AS_OF, seed)
                }
                val line = receiptLine(ctx, outcome)
                index = (outcome as? SaveOutcome.Written)?.index
                phase = if (outcome is SaveOutcome.Written) SavePhase.Done(line) else SavePhase.Failed(line)
                onSaved(line)
            }
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = draft != null && grant == Grant.CONFIRMED && phase !is SavePhase.Saving,
    ) { Text(stringResource(R.string.baopu_cardui_save_action)) }
    SaveFeedback(phase)
    IndexBlock(index, roleId)
}

/**
 * 1323 · 保存后的索引回执与「切为当前角色」：两件都当场可见。
 * 索引没补进新角色就红字说明，不假装成功；切当前角色走 1255 的唯一写入壳。
 */
@Composable
private fun IndexBlock(index: IndexRefreshView?, roleId: String) {
    // ctx 只给 1255 的写入壳用；文案一律走 stringResource（LocalContext 取文案不是配置感知的）。
    val ctx = LocalContext.current
    var switched by remember(index) { mutableStateOf<String?>(null) }
    when {
        index == null -> Unit
        index.ok -> {
            Text(index.line(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { switched = WorkScopeSelection.selectRole(ctx, roleId) }) {
                Text(stringResource(R.string.baopu_cardui_switch_action))
            }
            switched?.let { picked ->
                Text(
                    text = stringResource(
                        if (picked == roleId) R.string.baopu_cardui_switch_done else R.string.baopu_cardui_switch_fail,
                        picked ?: "空",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (picked == roleId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        }
        else -> Text(index.line(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
}

/** 保存那一步的结果态：保存中…／成功行／拒因行。三种都当场可见。 */
@Composable
private fun SaveFeedback(phase: SavePhase) {
    when (phase) {
        SavePhase.Idle -> Unit
        SavePhase.Saving -> Text(
            text = stringResource(R.string.baopu_cardui_saving),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is SavePhase.Done -> Text(
            text = phase.line,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        is SavePhase.Failed -> Text(
            text = phase.line,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** 保存结局 → 一行回执。成功与失败都带成因，不吞。 */
private fun receiptLine(ctx: Context, outcome: SaveOutcome): String = when (outcome) {
    is SaveOutcome.Written ->
        ctx.getString(R.string.baopu_cardui_saved, outcome.rel, outcome.revision, outcome.source)
    is SaveOutcome.Refused ->
        ctx.getString(R.string.baopu_cardui_error, outcome.code, outcome.why)
}

/** ⑦ 冻结回执（显示保存那一步的地脚）。 */
@Composable
private fun FreezeStep(saveMsg: String) {
    Text(stringResource(R.string.baopu_cardui_s7), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(saveMsg, style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.baopu_cardui_frozen), style = MaterialTheme.typography.labelSmall)
}

/** ⑧ 重开校验：两次读回逐字比；1320 起把**读回的卡值摘要**上屏；state=null 时点名缺失区＋两道门＋下一步。 */
@Composable
private fun ReloadStep(
    root: File,
    work: String?,
    roleId: String,
    draft: CardDraft?,
    reload: ReloadOutcome?,
    explain: ZoneDeficiency.Explain?,
    onChecked: (ReloadOutcome, ZoneDeficiency.Explain?) -> Unit,
) {
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    // 1324③：校验在 IO 上跑；跑着的时候按钮不可再点（第二次点击不会变成第二次读盘）。
    var checking by remember { mutableStateOf(false) }
    Text(stringResource(R.string.baopu_cardui_s8), style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = {
            if (work.isNullOrBlank() || checking) return@Button
            // 要不要多读一次 669 区表，由草稿在内存里决定（纯判断，不读盘）。
            val needExplain = draft?.sheet?.skinSurface?.zoneColors.isNullOrEmpty()
            checking = true
            scope.launch {
                try {
                    // 1324：读盘走 CardSetupIo（suspend + IO），组合期零 IO。
                    // 1326①：三态（Ready／Unavailable／Missing）由 reloadCheck 内部用
                    //        ZoneDeficiency.explainOrUnavailable 算 —— 「还没供给完」不再显示成「缺区」。
                    val r = CardSetupIo.reloadCheck(root, work, roleId, needExplain)
                    onChecked(r.outcome, r.explain)
                } finally {
                    // 读盘出错也要解锁，别把按钮永久卡在 disabled（异常照旧交 CoroutineCrashHandler）。
                    checking = false
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
        enabled = !checking,
    ) { Text(stringResource(R.string.baopu_cardui_reload_action)) }
    when (reload) {
        is ReloadOutcome.Same -> {
            Text(stringResource(R.string.baopu_cardui_reload_same), style = MaterialTheme.typography.bodySmall)
            CardValueBlock(reload.summary)
        }
        is ReloadOutcome.Refused -> Text(
            text = stringResource(R.string.baopu_cardui_reload_diff, reload.why),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        null -> Unit
    }
    explain?.let { NullStateBlock(it) }
}

/**
 * 1320 · 卡值摘要块：标题＋来源＋每行「中文名：值〔生效／暂不生效〕」＋冻结四件。
 * 值全部来自 [com.example.zhengdao.baopu.state.cardsetup.CardValueSummary]（读盘），
 * 本块只排版，不算值、不补「正常／默认」。
 */
@Composable
private fun CardValueBlock(summary: com.example.zhengdao.baopu.state.cardsetup.CardValueSummary) {
    Spacer(Modifier.height(8.dp))
    Text(stringResource(R.string.baopu_cardui_summary_title), style = MaterialTheme.typography.titleSmall)
    Text(
        text = stringResource(R.string.baopu_cardui_summary_source, summary.rel, summary.source),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    summary.rows.forEach { ValueRow(it) }
    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.baopu_cardui_summary_frozen), style = MaterialTheme.typography.labelSmall)
    summary.frozen.forEach { ValueRow(it) }
}

/** 一行卡值：值原样显示；[CardValueRow.effective] 非空才带生效标记（卡头项不带）。 */
@Composable
private fun ValueRow(row: com.example.zhengdao.baopu.state.cardsetup.CardValueRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.baopu_cardui_field_value, row.cn, row.value),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        row.effective?.let { on ->
            Text(
                text = stringResource(if (on) R.string.baopu_cardui_effective else R.string.baopu_cardui_not_effective),
                style = MaterialTheme.typography.labelSmall,
                color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** state=null 的三态说明块：读到才点名缺区；没供给完／真缺各说各的（1326①）。 */
@Composable
private fun NullStateBlock(state: ZoneDeficiency.Explain) {
    when (state) {
        is ZoneDeficiency.Explain.Ready -> MissingZonesBlock(state.explain)
        is ZoneDeficiency.Explain.Unavailable -> Text(
            text = stringResource(R.string.baopu_cardui_zones_unavailable, state.reason),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        is ZoneDeficiency.Explain.Missing -> Text(
            text = stringResource(R.string.baopu_cardui_zones_missing, state.detail),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

/** 读到了（且卡上确实没填色值）：缺区中文名 + 两道门 + 下一步，三件都显示。 */
@Composable
private fun MissingZonesBlock(explain: NullStateExplain) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.baopu_cardui_missing_zones, explain.missingCn.joinToString("/")),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
    Text(explain.twoGates, style = MaterialTheme.typography.labelSmall)
    Text(explain.nextStep, style = MaterialTheme.typography.labelSmall)
}

/** ④ 改一格：判定全交给 CardSetupFlow（1250 的 CardSheetEdit），这里只把结局分到两条路。 */
private fun applyEdit(
    draft: CardDraft?,
    fieldId: String,
    value: String,
    onDraft: (CardDraft) -> Unit,
    onNote: (FieldNote?) -> Unit,
) {
    val d = draft ?: return
    when (val r = CardSetupFlow.edit(d, fieldId, value)) {
        is EditResult.Applied -> {
            onDraft(r.draft)
            onNote(null)
        }
        is EditResult.Refused -> onNote(FieldNote(fieldId, r.why))
    }
}

/** 第 4 步那一行的拒因：绑到具体字段，换了格就不串味。 */
private data class FieldNote(val fieldId: String, val why: String)

/** 第 6 步的三个态：点了就有字，不靠下一步给回执。 */
private sealed interface SavePhase {
    object Idle : SavePhase
    object Saving : SavePhase
    data class Done(val line: String) : SavePhase
    data class Failed(val line: String) : SavePhase
}

/** 步骤导航：上一步 / 下一步 / 关闭。最后一步只留关闭。 */
@Composable
private fun StepNav(
    step: SetupStep,
    canAdvance: Boolean,
    onBack: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (step != SetupStep.entries.first()) {
            TextButton(onClick = onBack) { Text(stringResource(R.string.baopu_cardui_back)) }
        }
        Spacer(Modifier.weight(1f))
        if (step != SetupStep.entries.last()) {
            Button(onClick = onNext, enabled = canAdvance) { Text(stringResource(R.string.baopu_cardui_next)) }
        } else {
            Button(onClick = onClose) { Text(stringResource(R.string.baopu_cardui_close)) }
        }
    }
}

/** 前进一步的条件：第二步要填 roleId，第三步要生成成功，第五步要已确认。 */
private fun canAdvance(step: SetupStep, work: String?, roleId: String, draft: CardDraft?, grant: Grant): Boolean =
    when (step) {
        SetupStep.PICK_WORK -> !work.isNullOrBlank()
        SetupStep.PICK_ROLE -> roleId.isNotBlank()
        SetupStep.GENERATE, SetupStep.EDIT -> draft != null
        SetupStep.CONFIRM -> grant == Grant.CONFIRMED
        else -> true
    }

private fun SetupStep.next(): SetupStep =
    SetupStep.ALL.getOrElse(SetupStep.ALL.indexOf(this) + 1) { this }

private fun SetupStep.prev(): SetupStep =
    SetupStep.ALL.getOrElse(SetupStep.ALL.indexOf(this) - 1) { this }
