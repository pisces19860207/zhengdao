// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百五十二批 · 旧卡格式迁移预览页（UI 消费 SheetMigrationPreview 的唯一落点）。
//
// 病根：1336 的 SheetMigrationPreview 只在内存与测试里存在，用户看不到「旧卡将要怎么升级」，
// 只看到结果「变好了」。本页把五要素先摆出来：原卡版本／将跑的步骤／会被改的字段／
// 是否补默认值／保存后变成什么版本。
//
// 三条硬口径：
//   ① 读路径零写盘：进页面只走 CardSetupIo.migrationPreview（CardMigrationFlow.preview →
//      CardSheetPort.load，只读）；组合期间零 IO 由 suspend 口保证。
//   ② 可拒绝：拒绝按钮只调 onClose，不调 confirmMigration、不写盘；只有点「确认迁移并保存」
//      才在按钮回调里走 CardSetupIo.confirmMigration（复用 1250 的 CardSheetSave.save）。
//   ③ UI 不自己算：版本、步骤、字段、默认值说明、目标版本全部来自 CardMigrationFlow.viewOf
//      对 1336 SheetMigrationPreview 的纯映射；本页不写死任一版本号或步骤名。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.zhengdao.R
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.WorkScopeSelection
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationFlow
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationState
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationView
import com.example.zhengdao.baopu.state.cardsheet.SHEET_FORMAT_VERSION
import com.example.zhengdao.keepalive.CoroutineCrashHandler
import java.io.File
import kotlinx.coroutines.launch

/** 1352 · 旧卡迁移预览对话框：进入只读预览，拒绝不写盘，确认才保存。 */
@Composable
internal fun CardMigrationDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val root: File = remember { BaopuRuntime.workspaceRoot(ctx) }
    val work = remember { WorkScopeSelection.current() }
    val roleId = remember { WorkScopeSelection.currentRole() }
    val hasContext = !work.isNullOrBlank() && !roleId.isNullOrBlank()
    var refresh by remember { mutableIntStateOf(0) }
    var saveResult by remember { mutableStateOf<SaveResult?>(null) }
    val state by produceState<CardMigrationState?>(null, root, work, roleId, refresh) {
        value = if (hasContext) {
            CardSetupIo.migrationPreview(root, work.orEmpty(), roleId.orEmpty())
        } else {
            null
        }
    }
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
                Text(
                    text = stringResource(R.string.baopu_cardui_migration_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(8.dp))
                when (val s = state) {
                    null -> MigrationPlaceholder(hasContext)
                    is CardMigrationState.Preview -> MigrationPreviewBody(
                        view = CardMigrationFlow.viewOf(s.rel, s.preview),
                        root = root,
                        work = work.orEmpty(),
                        roleId = roleId.orEmpty(),
                        saveResult = saveResult,
                        onResult = { r -> saveResult = r; refresh += 1 },
                        onReject = onClose,
                    )
                    is CardMigrationState.Current -> MigrationCurrent(s.rel)
                    is CardMigrationState.Missing -> MigrationMissing(s.rel)
                    is CardMigrationState.Invalid -> MigrationInvalid(s)
                }
                if (state !is CardMigrationState.Preview) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.baopu_cardui_close))
                    }
                }
            }
        }
    }
}

@Composable
private fun MigrationPlaceholder(hasContext: Boolean) {
    Text(
        text = stringResource(
            if (hasContext) R.string.baopu_cardui_migration_loading else R.string.baopu_cardui_migration_no_context,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** 旧卡预览正文：五要素 ＋ 拒绝/确认两个动作。 */
@Composable
private fun MigrationPreviewBody(
    view: CardMigrationView,
    root: File,
    work: String,
    roleId: String,
    saveResult: SaveResult?,
    onResult: (SaveResult) -> Unit,
    onReject: () -> Unit,
) {
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    var saving by remember { mutableStateOf(false) }
    MigrationFacts(view)
    Spacer(Modifier.height(12.dp))
    Button(
        onClick = {
            if (saving) return@Button
            saving = true
            scope.launch {
                try {
                    onResult(CardSetupIo.confirmMigration(root, work, roleId))
                } finally {
                    saving = false
                }
            }
        },
        enabled = !saving,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(if (saving) R.string.baopu_cardui_migration_saving else R.string.baopu_cardui_migration_confirm)) }
    TextButton(onClick = onReject, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.baopu_cardui_migration_reject))
    }
    MigrationSaveResult(saveResult)
}

/** 五要素：原卡版本／将跑的步骤／会被改的字段／是否补默认值／保存后变成的版本。 */
@Composable
private fun MigrationFacts(view: CardMigrationView) {
    Text(
        text = stringResource(R.string.baopu_cardui_migration_from, view.fromVersion),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(R.string.baopu_cardui_migration_steps, view.steps.size),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (view.steps.isEmpty()) {
        Text(
            text = stringResource(R.string.baopu_cardui_migration_step_none),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    } else {
        view.steps.forEach { line ->
            Text(text = "· $line", style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(
        text = stringResource(R.string.baopu_cardui_migration_fields, view.changedFields.joinToString("、")),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(
            R.string.baopu_cardui_migration_defaults,
            stringResource(if (view.fillsDefaults) R.string.baopu_cardui_migration_defaults_yes else R.string.baopu_cardui_migration_defaults_no),
            view.defaultFillNote,
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(R.string.baopu_cardui_migration_to, view.toVersion),
        style = MaterialTheme.typography.bodyMedium,
    )
    Text(
        text = stringResource(R.string.baopu_cardui_migration_lineage, view.lineage.joinToString("、")),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = stringResource(R.string.baopu_cardui_migration_source, view.rel),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MigrationSaveResult(saveResult: SaveResult?) {
    when (saveResult) {
        is SaveResult.Written -> Text(
            text = stringResource(
                R.string.baopu_cardui_migration_saved,
                saveResult.rel,
                saveResult.revision,
                SHEET_FORMAT_VERSION,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
        is SaveResult.Refused -> Text(
            text = stringResource(
                R.string.baopu_cardui_migration_refused,
                "${saveResult.code}：${saveResult.why}",
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        null -> Unit
    }
}

@Composable
private fun MigrationCurrent(rel: String) {
    Text(
        text = stringResource(R.string.baopu_cardui_migration_current, SHEET_FORMAT_VERSION),
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        text = stringResource(R.string.baopu_cardui_migration_source, rel),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MigrationMissing(rel: String) {
    Text(
        text = stringResource(R.string.baopu_cardui_migration_missing, rel),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MigrationInvalid(state: CardMigrationState.Invalid) {
    Text(
        text = stringResource(R.string.baopu_cardui_migration_invalid, "${state.code}：${state.why}"),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
    Text(
        text = stringResource(R.string.baopu_cardui_migration_source, state.rel),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}