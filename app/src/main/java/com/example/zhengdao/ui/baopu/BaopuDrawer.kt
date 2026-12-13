// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 依据：用户 2026-10-17 口述「不常用的设置什么的归到抱朴的设置抽屉里……满屏幕都是按钮和按键，
// 手机本来屏幕就小」＋ 选定方案「全收进去，顶条只留 ☰／状态／🔊／＋」；
// 第二十九批改派（2026-10-18）：用户「左侧栏就应该显示默认工作区、工作区了吧？」
// 「我看这几个 harness 都是工作区旁边加一个文件夹符号，而不是显示完整的路径啊，
// 工作区下面一个文件夹符号加当前项目文件夹的名字」⇒ 抽屉顶部从「三组七项菜单」改成
// **按工作区归组的会话树**（DSH／workbuddy 那个形状）。
//
// 为什么要抽屉而不是再加一行按钮：
//   抱朴页顶原本挂着「章节抽取」「备份原件」「换通道」三个文字按钮，下面还有一行状态＋新会话，
//   手机窄屏上两行入口占掉首屏一大块，真正的对话内容被挤下去。抽屉把低频入口收成一层，
//   首屏只留每次都用的四件。
//
// 口径：
//   1. 抽屉只做**入口搬运＋工作区可见**，不减任何功能（原来能点的，抽屉里都还能点）；
//   2. ☰ 是唯一必须入口（窄屏）；宽屏把抽屉钉住常驻时不出 ☰；
//   3. 关闭路径三条都要有：点遮罩、点返回键、点抽屉里的项（项点了先关再跳）；
//   4. 树怎么分组、时间怎么写、文件夹行显示什么——**全在 BaopuSessionTree.kt 的纯函数里算**，
//      本文件只负责把算好的结构画出来（判据能 JVM 直测，画出来的东西归真机）。
//   5. 图标只有文字符号 📁／🔒／⚠️（A7：不许引图标库、不许新自绘 glyph）。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import com.example.zhengdao.R
import com.example.zhengdao.ui.theme.zhengdaoErrorText
import com.example.zhengdao.schedule.ScheduleRules
import com.example.zhengdao.schedule.ScheduleStore
import com.example.zhengdao.schedule.ScheduleTask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 抽屉里的一行：标题＋说明＋点击。说明写给"不常用的人"看，省得点进去才知道是什么。
 *
 * 第一百零五批（v1.4 §3.8）只改视觉，**条目一个字没增减**：
 * · 行高 ≥48dp（[BAO_ROW_MIN_HEIGHT_DP]）——条目是低频入口，但手指不会因为"低频"变细；
 * · 整行圆角高亮块（[BaoChipShape]）：点下去/置灰时是一块"可点的面"，不再是一行裸文字；
 * · 标题 16sp·500 走 onSurface，说明 11sp 走 onSurfaceVariant——两级对比靠字号与颜色，
 *   不靠加粗堆叠（旧版标题与说明同色同重，一屏十条读下来没有节奏）；
 * · 置灰（引擎在跑的新会话/换通道、N=0 的回收站）＝两级文字一起降到 38%，
 *   行**仍然占位**（判据 T1：N=0 只置灰不消失）。
 */
@Composable
private fun DrawerItem(
    title: String,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val ink1 = MaterialTheme.colorScheme.onSurface
    val ink2 = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BAO_ROW_MIN_HEIGHT_DP.dp)
            .clip(BaoChipShape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = BAO_LIST_INSET_DP.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (enabled) ink1 else ink1.copy(alpha = 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) ink2 else ink2.copy(alpha = 0.38f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「定时任务」抽屉行（第二百一十批）：标题＋说明在左，**状态在右**一栏。
 *
 * 与 [DrawerItem] 的两点不同：① 行尾多一个状态位（未启用 / 下次 HH:mm / 已启用 N 条）——
 * 用户拉开抽屉就知道有没有任务在跑，不必点进去看；② 说明文字第二行在有用例时让位给
 * 「已启用 N 条」，静态desc只做零态兜底。
 *
 * 行高、圆角块、两级文字颜色与 [DrawerItem] 完全一致（v1.4 §3.8 口径，D4 门禁盯着）；
 * 状态位不占热区——整行本来就是可点的。
 */
@Composable
private fun ScheduleDrawerRow(
    status: ScheduleDrawerStatus?,
    onClick: () -> Unit,
) {
    val ink1 = MaterialTheme.colorScheme.onSurface
    val ink2 = MaterialTheme.colorScheme.onSurfaceVariant
    val rightText = when {
        status == null -> "" // 第一次读盘还没回来：右栏先空着，不摆假的「未启用」
        status.enabledCount == 0 -> stringResource(R.string.baopu_drawer_sched_off)
        status.nextClock != null -> stringResource(R.string.baopu_drawer_sched_next, status.nextClock)
        else -> stringResource(R.string.baopu_drawer_sched_on, status.enabledCount)
    }
    val descText = if (status != null && status.enabledCount > 0 && status.nextClock != null) {
        stringResource(R.string.baopu_drawer_sched_on, status.enabledCount)
    } else {
        stringResource(R.string.baopu_drawer_sched_desc)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BAO_ROW_MIN_HEIGHT_DP.dp)
            .clip(BaoChipShape)
            .clickable(onClick = onClick)
            .padding(horizontal = BAO_LIST_INSET_DP.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.baopu_drawer_sched),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = ink1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = descText,
                style = MaterialTheme.typography.labelSmall,
                color = ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (rightText.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = rightText,
                style = MaterialTheme.typography.labelSmall,
                color = ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 「定时任务」抽屉行的状态（纯函数，JVM 可直测——判据不碰 Android）。
 *
 * @param enabledCount 启用中的任务条数（0 ⇒ 右栏显示「未启用」）。
 * @param nextClock 最近一次待办的本地时刻「HH:mm」（按**那条任务自己的时区**算，
 *   跨时区任务不跟手机当前时区漂移——与 ScheduleTasksActivity 的 ZONE_HOUR_FMT 同一口径）；
 *   null = 没有未来的待办（全是一次性且已跑完，或锚点都停在过去）。
 */
internal data class ScheduleDrawerStatus(
    val enabledCount: Int,
    val nextClock: String?,
)

/** 抽屉行时刻格式：与任务页 ZONE_HOUR_FMT 一致（HH:mm，Locale.US）。 */
private val DRAWER_CLOCK_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

/**
 * 由任务表算抽屉行状态（纯函数）。
 *
 * 为什么「下次」要过滤 `nextRunAtMs > nowMs`：设备关掉几天后，存量的锚点会停在过去，
 * 那时它已经不是「下次」——任务页打开时的补跑（catchUpOnOpen）才会把锚点推正。
 * 抽屉只是个 hint，不修数据，只把说不准的那一格让位给「已启用 N 条」。
 */
internal fun scheduleDrawerStatus(tasks: List<ScheduleTask>, nowMs: Long): ScheduleDrawerStatus {
    val enabled = tasks.filter { it.enabled }
    val next = enabled
        .filter { it.nextRunAtMs != ScheduleRules.NO_RUN && it.nextRunAtMs > nowMs }
        .minByOrNull { it.nextRunAtMs }
    val clock = next?.let { t ->
        ScheduleRules.localOf(t.nextRunAtMs, t.zone)?.format(DRAWER_CLOCK_FMT)
    }
    return ScheduleDrawerStatus(enabled.size, clock)
}

/**
 * 分组标题（会话／工作区／资料与书／预览／设置）。右侧可带一个入口（工作区组用它放「＋」）。
 *
 * 第一百零五批：标题从**主色**改成**次文本色**（onSurfaceVariant）。
 * 七段并排时，五个蓝色组标签会跟主操作抢注意力——组标签是"目录"，不该比条目更亮；
 * 层级改由"上留白 18dp＋小字号"表达（v1.4 §1：分组靠间距不靠颜色）。
 */
@Composable
private fun DrawerGroup(title: String, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = BAO_LIST_INSET_DP.dp,
                end = BAO_LIST_INSET_DP.dp,
                top = 18.dp,
                bottom = 2.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** ⊕ 的**视觉**圆点边长（24dp——UI 第二批一个字没改）。 */
internal const val RUN_HERE_GLYPH_DP = 24

/** ⊕ 的**命中盒**边长（48dp＝派工单 §1 的目标；上一行那个圆仍然画在正中）。 */
internal const val RUN_HERE_TOUCH_DP = 48

/** 工作区行原来的行尾留白（16dp）；命中盒放大后要靠它做算术补偿。 */
internal const val OLD_WORKSPACE_ROW_END_DP = 16

/**
 * 命中盒从 24dp 扩到 48dp 以后，行尾 padding 该留多少，圆点才**还画在原来的位置上**。
 *
 * 盒子比圆每边多出 (48−24)/2 ＝ 12dp 的空，所以行尾要让出这 12dp：16 − 12 ＝ 4dp。
 * 不补偿 ⇒ 整颗 ⊕ 往左挪 12dp（那就是"改了视觉"，纪律不允许）。
 * 归门禁测（H2）：三个 dp 常量任一改动，这条算术就得跟着变。
 */
internal fun runHereRowEndPaddingDp(oldEndDp: Int, touchDp: Int, glyphDp: Int): Int =
    oldEndDp - (touchDp - glyphDp) / 2

/**
 * 「显示名／实路径」两行（第六百一十五批）。
 *
 * 画在工作区小节标题下面、树行**外面**：W1 那条口径（行里只到末级名、完整路径不上表）管的是
 * 分组行，这一句是排障读数——两者不是一回事，别把它塞进 [WorkspaceRow] 的 label 里。
 * 屏幕上这一行和日志里 `grep '\[ws\]'` 那一行必须是同一条路；各说一条就是 569 现场的重演。
 *
 * 颜色走 `zhengdaoErrorText()`：`colorScheme.error` 直接做正文对比度只有 3.55:1（P2-11 门禁钉着）。
 */
@Composable
private fun WorkspaceTruthRow(wsTruth: WorkspaceTruthNotice) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = BAO_LIST_INSET_DP.dp,
                end = BAO_LIST_INSET_DP.dp,
                top = 2.dp,
                bottom = 4.dp,
            ),
    ) {
        Text(
            text = stringResource(R.string.baopu_drawer_ws_shown, wsTruth.shownName),
            style = MaterialTheme.typography.labelSmall,
            color = zhengdaoErrorText(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = stringResource(R.string.baopu_drawer_ws_real, wsTruth.realPath),
            style = MaterialTheme.typography.labelSmall,
            color = zhengdaoErrorText(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 「切回 <上一个工作区>」那一行（1339）。
 *
 * 三件事写在这里，别在别处再判一遍：
 * 1. 能切 ⇒ 整行可点，走 [onPreviousWorkspace]（页面交给 434 批那个唯一入口）；
 * 2. 目录没了 ⇒ **不挂 clickable**，右侧明写「已不可用」＋一行「这个文件夹已经不在了」——
 *    判据 R3 要的是"不给假按钮"，而不是"点了弹一句没切成功"；
 * 3. 没记录 ⇒ 本函数根本不会被调用（[previous] 为 null，整行不画）。
 *
 * 行高与圆角沿用 [DrawerItem] 的那套（v1.4 §3.8），但只有一行字，所以压缩到 48dp 下限。
 */
@Composable
private fun PreviousWorkspaceRow(row: PrevWorkspaceRow, onBack: (PrevWorkspaceRow) -> Unit) {
    val available = row.state == PrevWorkspaceState.AVAILABLE
    val ink = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BAO_ROW_MIN_HEIGHT_DP.dp)
            .clip(BaoChipShape)
            // 目录没了就**真的不挂点击**：留一个"能按但没用"的入口，就是 1307 走查里那条形状。
            .then(if (available) Modifier.clickable { onBack(row) } else Modifier)
            .padding(horizontal = BAO_LIST_INSET_DP.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (available) FontWeight.Medium else FontWeight.Normal,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!available) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.baopu_prev_ws_unavailable),
                    style = MaterialTheme.typography.labelSmall,
                    color = ink,
                    maxLines = 1,
                )
            }
        }
        if (!available) {
            Text(
                text = stringResource(R.string.baopu_prev_ws_gone),
                style = MaterialTheme.typography.labelSmall,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 工作区一行（文件夹行）。
 *
 * 显示什么由纯函数算好了交进来（W1：只有末级名，完整路径不进这一行）：
 * - 点一下 ⇒ [onTap]（那句完整路径的临时提示＋落点设置页「工作区」卡，都在抱朴页里做）；
 * - 长按 ⇒ [onHold]（**只**看路径，不跳页——派工单 §7「长按提示」那条口径）。
 *
 * 当前工作区整行**铺底色**（secondaryContainer）＝W6 里强度最高的那一档。
 * 不许做展开／收起动画（A6）：这里就是一个静态行，组的内容永远全展开。
 *
 * ## UI 第二批（2026-10-19 §1）：⊕ 的命中盒从 24dp 扩到 48dp
 *
 * 为什么这一处**必须**动布局，而抽屉「＋」/顶栏跑马灯/「朗读」三处不用动：
 * Compose 自己会把太小的可点目标在**触摸判定**上扩到 `ViewConfiguration.minimumTouchTargetSize`
 * ＝ 48×48dp（`NodeCoordinator.hitTest` 的 `hitNear` 分支；见交付报告 §2 的源码引用）。
 * 但同一份源码的优先级条款写着：**别人的直接命中赢过我的最小触摸扩展命中**。
 * 这一行的 `Row` 自己 `combinedClickable`（点行＝切到这个工作区），所以 ⊕ 那圈 12dp 扩展
 * 被行抢走 ⇒ 实际能点的就是画出来的 24dp。⇒ 只能把命中盒真做进布局。
 *
 * 视觉一个字没换：圆还是 24dp、边框还是 1dp outline、字形还是「＋」，
 * 只是外面那一层可点的方盒子从 24dp 变成 48dp。
 */
@Composable
private fun WorkspaceRow(
    node: DrawerWorkspaceNode,
    onTap: (String) -> Unit,
    onHold: (String) -> Unit,
    onRunHere: (DrawerWorkspaceNode) -> Unit,
) {
    val current = highlightOf(node) == Highlight.WORKSPACE_CURRENT
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 当前工作区＝**整行铺 tint 底**（v1.4 §3.8 里强度最高的那一档）。
            // 105 批：底从 secondaryContainer（灰）换成 primaryContainer（主色浅底）——
            // 灰底在深色主题下几乎看不出"我在这个文件夹里"，而 tint 底与"当前会话只染字"
            // 正好构成两级强度（一个是块、一个是字）。
            .then(if (current) Modifier.clip(BaoChipShape).background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
            .combinedClickable(
                onClick = { onTap(node.fullPath) },
                onLongClick = { onHold(node.fullPath) },
            )
            // 行尾按算术让位（见 runHereRowEndPaddingDp），上下留白交给 48dp 命中盒自己带
            // （旧 9/9 是给 24dp 内容用的；命中盒 48dp 时圆点居中 ⇒ 上下各 12dp，比原来松 3dp）。
            .padding(
                start = BAO_LIST_INSET_DP.dp,
                end = runHereRowEndPaddingDp(OLD_WORKSPACE_ROW_END_DP, RUN_HERE_TOUCH_DP, RUN_HERE_GLYPH_DP).dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = folderIcon(node.state),
            style = MaterialTheme.typography.labelMedium,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = node.label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
            color = if (current) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // 「圆里一个加号」＝**在这个工作区里干活**（在这里开新会话）。
        // 照 DSH 左侧栏：文件夹行右侧的 ⊕。只有文字符号，不自绘 glyph、不引图标库（A7）。
        // 默认工作区（Download/证道）**也给**这个＋：它是真文件夹，用户 2026-10-18 明说了。
        run {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(RUN_HERE_TOUCH_DP.dp)
                    .clickable { onRunHere(node) },
                contentAlignment = Alignment.Center,
            ) {
                // 画出来的还是原来那颗 24dp 的圆（边框、字形、颜色一个字没动），
                // 只是它现在住在一个 48dp 的可点盒子里。
                Box(
                    modifier = Modifier
                        .size(RUN_HERE_GLYPH_DP.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "＋",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 会话一行：标题（超长省略，只一行）＋ 右侧相对时间。
 *
 * A2 段口径：**只有这两样**——不许把 preview 摘要塞进来，也不许塞轮数／徽标
 * （那些归历史会话浮层，那一页是平铺列表）。
 *
 * 当前会话行的高亮是**另一种强度**（W6）：文字走主色＋加粗，不铺底色——
 * 与工作区行的整行填充刻意不同，一眼分得清"你在哪个文件夹"和"你开着哪一条"。
 *
 * 1315（2026-12-11 · 走查三期③）：长按**不再直接弹「删除这个会话？」**，
 * 而是出这一行的菜单（重命名在第一、删除在最后）；右滑也出同一个菜单。
 * 三条原因写在 [SessionRowMenuDialog] 上；这里只负责把两个手势接到同一个回调。
 */
@Composable
private fun SessionRow(
    row: DrawerSessionRow,
    onOpen: (Long) -> Unit,
    /** 长按／右滑 ⇒ 出这一行的菜单（1315 起不再直接删除；破坏性动作不许放第一位）。 */
    onMenu: (DrawerSessionRow, String) -> Unit,
    /** 这一行所属工作区名（2026-10-19：确认框要写清，防"分不清删哪一行"）。 */
    workspaceLabel: String = "",
) {
    val current = highlightOf(row) == Highlight.SESSION_CURRENT
    val openMenu = { onMenu(row, workspaceLabel) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 右滑出菜单（1315）：只认向右的横移，向左的交还给抽屉自己（左滑关抽屉仍可用）。
            .rightSwipeToMenu("session-${row.id}") { openMenu() }
            .combinedClickable(
                onClick = { onOpen(row.id) },
                onLongClick = { openMenu() },
            )
            // 缩进＝文件夹行下面一层（BAO_SESSION_INDENT_DP）：从属关系靠缩进，不靠颜色。
            // 上下 7dp 让行高 ≈34dp：会话行是**扫读列表**，不是触控主目标（点开会话另有整行热区）；
            // 这里刻意不套 48dp——一个工作区挂十来条会话时，48dp 会把抽屉撑成三屏（v1.4 §3.8 的取舍）。
            .padding(start = BAO_SESSION_INDENT_DP.dp, end = BAO_LIST_INSET_DP.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (current) FontWeight.Medium else FontWeight.Normal,
            color = if (current) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = row.timeText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/**
 * 抱朴的设置抽屉（顶部＝工作区树）。
 *
 * @param busy 引擎在跑：新会话与「预览这条回复」置灰。这是引擎层约束，不是 UI 洁癖——
 *             [com.example.zhengdao.baopu.BaopuChatController] 构造期就持引擎。
 *             会话行**不**跟着置灰：撞上单活跃门由 B 段的确认卡去问人（不许自动停）。
 *             （第二百五十一批：「换通道」那一行搬去律令了，它原来也吃这个 busy ——
 *             限制本身没变，只是"跑到一半"这件事现在只发生在抱朴页里。）
 * @param nodes [buildWorkspaceTree] 算好的工作区树（顺序、名字、高亮都在纯函数里定了）。
 * @param onWorkspaceTap 点文件夹行：交出这一行的完整路径（1315 起＝打开「切换工作区」那一页，
 *             页上写清「当前工作区 X → 切到 Y」；不再是"关抽屉＋一条 toast＋落到设置"）。
 * @param onWorkspaceHold 长按文件夹行：只给那句临时提示。
 * @param onScheduleTasks 第二百一十批：「定时任务」行——点开进 ScheduleTasksActivity
 *             （状态文字由纯函数算，读盘在 IO 上做）。第二百五十一批起律令里那一行已删，
 *             抱朴成了唯一去处 —— 抽屉里这两处（第一组的状态行 ＋ 设置组的跳转行）都指着它。
 */
@Composable
internal fun BaopuDrawer(
    busy: Boolean,
    /** 抽屉当前是不是打开着（E-163：打开时要重数回收站，不然 N 永远是旧的）。 */
    drawerOpen: Boolean,
    nodes: List<DrawerWorkspaceNode>,
    onNewSession: () -> Unit,
    onOpenSession: (Long) -> Unit,
    /** 长按／右滑会话行：出这一行的菜单（1315 起不再直接删除；删除在菜单最后一位）。 */
    onSessionMenu: (DrawerSessionRow, String) -> Unit,
    onWorkspaceTap: (String) -> Unit,
    onWorkspaceHold: (String) -> Unit,
    /** 文件夹行右侧的「圆里加号」：在这个工作区里开新会话（不是当前工作区时由页面先问人）。 */
    onWorkspaceRunHere: (DrawerWorkspaceNode) -> Unit,
    /** 「工作区」小节标题右侧的 ＋：选一个文件夹加进工作区。 */
    onAddWorkspace: () -> Unit,
    /** 第二百一十批：「定时任务」行（点开进 ScheduleTasksActivity）。 */
    onScheduleTasks: () -> Unit,
    /**
     * 第三百二十二批：**治理中心**（只读一屏：读数／执行体／模型小黑板）。
     *
     * 位置由用户两次口述定死（2026-11-07/08）：「排在**定时任务**的下面」——
     * 它是「看状态」的屏，不是办事的屏：办事在顶栏盾牌那套决策中心（104 批五页签）；
     * 536 起抽屉里不再有「决策中心」行（528 主屏已整体回退），本行是会话组之后唯一的只读屏。
     */
    onGovernanceCenter: () -> Unit,
    // 第二百八十六批（2026-10-30 用户裁定）：`onLibrary`（资料库）随入口搬去律令，参数删除；
    // 同时把清单回调接回来 —— 排在「技能」下面。
    // 第六百七十四单（2026-11-16 用户裁定）：清单入口并入律令设置里那张同名卡，
    // 该回调连同入口一起删（先例：251/286 批「参数还在＝有人还能从别处接回来」）。
    /** 第二百零五批：技能列表页（三组＋反思器候选卡；184 技能卡的生产渲染点）。 */
    onSkillLibrary: () -> Unit,
    /** 第一百五十五批：小说工程总览（抽屉入口；之前只有模型工具，没有 UI 落点）。 */
    onNovel: () -> Unit,
    onExtract: () -> Unit,
    onBackup: () -> Unit,
    /** 预览这条回复（刀 4-B 的 `previewLastReply`；本页只负责转交，渲染在 BaopuScreen）。 */
    onPreviewLastReply: () -> Unit,
    /** 清空预览缓存（返回清掉的张数，由调用方说话）。 */
    onPreviewClear: () -> Unit,
    // 第二百五十一批：清单、「选模型」「抱朴设置」三个回调随入口一起删 ——
    // 它们现在挂在律令的「抱朴」组里（SettingsScreen），抽屉不再渲染这三项。
    // 第二百八十六批：`onTaste`（口味档案）同样随入口搬去律令「抱朴」组，回调一并删。
    /** 回收站里「彻底删除」一个会话（两击确认后）：走控制器口子，面板不自己开库。 */
    onPurgeSession: (Long) -> Boolean,
    // 134 批 lint(ModifierParameter)：modifier 必须排在**第一个可选参数**的位置；
    // 原来它跟在 onSessionLibraryChanged（有默认值）之后，故与 onPurgeSession 之后的位置对调。
    modifier: Modifier = Modifier,
    /**
     * 1339（1315·补）：**上一个工作区**那一行（`切回 X`）。
     *
     * null ＝ 没记录过／就是当前这一个 ⇒ 整行不画（R5：三种状态都要有可见结果，
     * "没有上一个"的可见结果就是**不出现**一颗空按钮）。
     */
    previous: PrevWorkspaceRow? = null,
    /** 点「切回 X」：交回页面走 434 批那个唯一入口（抽屉不自己切工作区）。 */
    onPreviousWorkspace: (PrevWorkspaceRow) -> Unit = {},
    /**
     * 工作区树还在 IO 上算（第二百六十四批）：只在树区画一行「读取中…」，
     * 不让「还没读到」跟「一个工作区都没有」长成同一个空态。
     * 有旧树时不置 true（重读保留旧值，不闪）。
     */
    workspaceLoading: Boolean = false,
    /** 回收站里恢复/彻底删除会话后，通知页面重读会话库。 */
    onSessionLibraryChanged: () -> Unit = {},
    /**
     * 第二百一十二批：查询面板的一次结果是「铺成卡」还是「留三行答案」。
     *
     * 返回 true ＝ 上游把这次结果铺成卡浮起来了 ⇒ 面板自己收起（卡长在聊天页上，Dialog 得让位
     * 才看得见卡、也才点得到输入框）。默认 `{ false }`：没接这一口时行为与 195 批逐字一致。
     *
     * ⚠ 位置必须在 `modifier` **之后**：134 批 lint(ModifierParameter) 要求 modifier 是第一个可选参数，
     * 本参数有默认值，放在它前面会把那条警告带回来（本批实跑过一次，预算闸 0→1 红）。
     */
    onLogisticsQueryOutcome: (com.example.zhengdao.baopu.logistics.QueryOutcome) -> Boolean = { false },
) {
    // 根 Column 左右各 8dp：条目自己再内缩 16dp ⇒ 文字左缘仍是 24dp（老落点），
    // 但圆角高亮块左右各留 8dp 呼吸位，不再像旧版那样从边贴到边。
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
    ) {
        // 三十六批 A 段：回收站那一行要**现读盘**数个数，所以这里需要一个 Context
        // （取根仍走全仓同一口径 BaopuRuntime.workspaceRoot，不在抽屉里自己拼 Download/证道）。
        val ctx = LocalContext.current
        // 抽屉头部（v1.4 W8）：标题 22sp·600 + 一句"这里是低频入口"的副题。
        // 左右 8+16＝24 与旧版落点一致（根 Column 另有 8dp 边距），下面所有条目左缘与副题对齐。
        Text(
            text = stringResource(R.string.baopu_drawer_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(
                start = BAO_LIST_INSET_DP.dp,
                end = BAO_LIST_INSET_DP.dp,
                top = 20.dp,
                bottom = 2.dp,
            ),
        )
        Text(
            text = stringResource(R.string.baopu_drawer_subtitle),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = BAO_LIST_INSET_DP.dp, end = BAO_LIST_INSET_DP.dp),
        )

        DrawerGroup(stringResource(R.string.baopu_drawer_group_session))
        DrawerItem(
            title = stringResource(R.string.baopu_new_session),
            // A2 段：文案要说实话——新会话落在**当前工作区**，记忆（那套跨会话的东西）不动。
            description = stringResource(R.string.baopu_drawer_new_session_desc),
            enabled = !busy,
            onClick = onNewSession,
        )
        // ── 定时任务（第二百二十九批：入口归位到第一组「新会话」紧跟其后）──────────
        // **为什么在这里**：它是抱朴自己的工作安排（用户原话「可以用对话让抱朴自己弄一个
        // 定时任务」），不是设置项——放在设置组里是 210 批的位置，229 用户裁定挪到第一组。
        // 设置组里那行**保留**为跳转（老用户找得到），两处进的是同一个 ScheduleTasksActivity。
        //
        // 状态怎么来：`schedule_tasks.json` 是**文件**（App 私有目录），所以
        // ① 读盘必须离开主线程（withContext(IO)，派工单负例 4 盯这条）；
        // ② 每次拉开抽屉重读一次（E-163 同款：抽屉内容常驻组合，不重读就永远是旧值）。
        // 文字怎么排：纯函数 scheduleDrawerStatus 算（JVM 可直测），本文件只画。
        var schedTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(drawerOpen) { if (drawerOpen) schedTick++ }
        var schedStatus by remember { mutableStateOf<ScheduleDrawerStatus?>(null) }
        LaunchedEffect(schedTick) {
            val tasks = withContext(Dispatchers.IO) {
                runCatching { ScheduleStore.of(ctx).load().tasks }.getOrDefault(emptyList())
            }
            schedStatus = scheduleDrawerStatus(tasks, System.currentTimeMillis())
        }
        ScheduleDrawerRow(status = schedStatus, onClick = onScheduleTasks)
        // ── 第三百二十二批：治理中心（用户定：排在「定时任务」的**下面**）────────────
        // 为什么在这个位置而不是设置组：它与定时任务同属「抱朴自己的运转状态」，
        // 用户两次口述都点名"定时任务的下面"；且它**只看**——办事在顶栏盾牌的决策中心，不在这里。
        // 本行只转发开屏：三块内容的取数与格式全在 `GovernanceCenterScreen` ＋
        // `GovernanceCenterRules`（读数只走 527 出口），抽屉不判、不算、不读账。
        DrawerItem(
            title = stringResource(R.string.baopu_drawer_governance_center),
            description = stringResource(R.string.baopu_drawer_governance_center_desc),
            onClick = onGovernanceCenter,
        )
        // ⛔ 「历史会话」这一行**已删掉**（2026-10-18 用户口径：会话都归在各自工作区下面了，
        // 再留一个「全部会话（平铺看）」就是同一批东西两个入口，抽屉还比 DSH 多一截）。
        // 那一页没消失，只是挪成低频入口：抱朴设置 → 会话记录（删除仍在那儿做）。

        HorizontalDivider(
            Modifier.padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        // ── 工作区树（A 段本体）──
        DrawerGroup(
            title = stringResource(R.string.baopu_drawer_group_workspace),
            trailing = {
                // 标题右侧的 ＋：选一个文件夹加进工作区（落点是设置页那张卡用的同一个选择器）。
                Text(
                    text = "＋",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(28.dp)
                        .clickable { onAddWorkspace() }
                        .padding(4.dp),
                )
            },
        )
        // 615：声明的那条路跟实走的那条不是同一条时，两行都写出来（判据②）。
        // 569 那一幕就是这么没的：抽屉画「男性」、IO 在 App 私有目录，人照屏幕放素材 ⇒ App 看不见。
        // 一致时一行都不占 —— 「没出事」不需要占一行字。
        val wsCurrent = nodes.firstOrNull { it.isCurrent }
        val wsTruth = realPathNotice(
            declaredPath = wsCurrent?.declaredPath,
            realPath = wsCurrent?.fullPath,
            undeclaredLabel = stringResource(R.string.baopu_drawer_ws_undeclared),
        )
        if (wsTruth != null) {
            WorkspaceTruthRow(wsTruth = wsTruth)
        }
        // 树还在 IO 上算（本批新形状）：首帧这一行是「读取中…」，不是空 ——
        // 空树本身是合法状态（工作区树至少有一行当前工作区），不能拿它当加载态。
        if (workspaceLoading && nodes.isEmpty()) {
            Text(
                text = stringResource(R.string.common_loading),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    start = BAO_LIST_INSET_DP.dp,
                    end = BAO_LIST_INSET_DP.dp,
                    top = 6.dp,
                    bottom = 6.dp,
                ),
            )
        }
        // 1339：「切回 <上一个工作区>」——只在刚切过一次之后出现，**只记一层**（再切一次就指向最近那个）。
        // 位置：工作区小节标题下、树行上面——它是"回刚才那儿"的动作，不该混进树里假装是一个工作区。
        previous?.let { row -> PreviousWorkspaceRow(row = row, onBack = onPreviousWorkspace) }
        nodes.forEach { node ->
            WorkspaceRow(
                node = node,
                onTap = onWorkspaceTap,
                onHold = onWorkspaceHold,
                onRunHere = onWorkspaceRunHere,
            )
            node.rows.forEach { row ->
                SessionRow(
                    row = row,
                    onOpen = onOpenSession,
                    onMenu = onSessionMenu,
                    workspaceLabel = node.label,
                )
            }
        }

        // ── 产物（第三十八批 §9）──────────────────────────────────────────────
        // 派工单 §9.2：入口放在「回收站」**上面**一行。与回收站那一行的两点不同都是它写死的：
        //   1. **永远可点**——N=0 也得进得去。空态那两句（「还没有产物」＋「让它写点东西就有了」）
        //      是 §9.2 点名要的，照着回收站那样置灰就永远看不见；
        //   2. N 数的是**台账**（库里的 artifact 表），不是数目录：这一行要回答的是
        //      「抱朴这一阵子写出来过什么」，回收站那一行回答的是「被扔出去过什么」。
        // E-163 那条教训照抄（判据 C3）：ModalNavigationDrawer 的 drawerContent 一直处于组合中，
        // 只 remember 一次 ⇒ N 永远停在刚进页面那一个值 ⇒ 每次拉开抽屉都重数一遍。
        //
        // 第二百六十四批（A-P2-3）：**取根本身也是读盘**——`BaopuWorkspace.hostDir` 里要
        // `mkdirs()` 再 `isDirectory`（两个 syscall）。真机 StrictMode 在抽屉首帧抓到 4 次、
        // 每次 ~84ms，栈顶正是这两行原来的位置。所以根**只解析一次、在 IO 上**：
        // 读到之前是 null（计数行画「读取中…」、面板先不画）；重读时保留旧值，
        // 不制造派工单点名的「先空白再闪」。取根仍走全仓同一处（BaopuRuntime.workspaceRoot）。
        var workspaceRootState by remember { mutableStateOf<File?>(null) }
        LaunchedEffect(Unit, drawerOpen) {
            workspaceRootState = withContext(Dispatchers.IO) {
                com.example.zhengdao.baopu.BaopuRuntime.workspaceRoot(ctx)
            }
        }
        val artifactRoot = workspaceRootState
        val artifactDb = com.example.zhengdao.baopu.BaopuRuntime.db(ctx)
        var artifactTick by remember { mutableIntStateOf(0) }
        LaunchedEffect(drawerOpen) { if (drawerOpen) artifactTick++ }
        // 第二百六十四批（A-P2-3 的同族）：`remember { artifactShelfCount(...) }` 是一条
        // SQLite COUNT，也在组合期占主线程。与回收站那行一起挪到 IO（见下面 `trashCount`）。
        // 读到之前是 null（画「读取中…」）；重数时**不清空旧值**，新值到了再替换——
        // 不然每次拉开抽屉都会先闪一下「读取中」并把整行禁用掉。
        var artifactCountState by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(artifactTick, artifactRoot) {
            // 根还没读到 ⇒ 这个 effect 等 `workspaceRootState` 到位后由 key 变化重新拉起；
            // 首帧只画「读取中…」，不把 null 当成 0（空态与加载态分开）。
            if (artifactRoot != null) {
                artifactCountState = withContext(Dispatchers.IO) { artifactShelfCount(artifactDb, artifactRoot) }
            }
        }
        val artifactCount = artifactCountState ?: 0
        var artifactShelfOpen by remember { mutableStateOf(false) }
        DrawerItem(
            title = if (artifactCountState == null) {
                stringResource(R.string.baopu_artifact_shelf_title_loading)
            } else {
                stringResource(R.string.baopu_artifact_shelf_title, artifactCount)
            },
            description = stringResource(R.string.baopu_artifact_shelf_desc),
            onClick = { artifactShelfOpen = true },
        )

        // ── 查询（第一百九十五批 §3 的 C 档：本地查询面板）─────────────────────
        // 紧跟「产物」那一行：它读的就是 产物/物流/inbox 里那份人工导出的表，
        // 跟着「你在哪个文件夹干活」走，不是全局设置 ⇒ 不放进设置页。
        // **永远可点**（与产物那一行同一理由）：一张表都没导过时，这一页恰恰是「读 inbox」的入口，
        // 置灰就成了「要先有数据才能拿数据」。
        var logisticsOpen by remember { mutableStateOf(false) }
        DrawerItem(
            title = stringResource(R.string.baopu_logistics_drawer_title),
            description = stringResource(R.string.baopu_logistics_drawer_desc),
            onClick = { logisticsOpen = true },
        )

        // ── 回收站（第三十六批 A 段）────────────────────────────────────────
        // 常驻一行：N=0 时**只把 enabled 关掉，不许整条消失**（判据 T1）。
        // 为什么放在工作区树后面：回收站是**这个工作区里**的一个目录（Download/证道/回收站），
        // 不是全局设置——它跟着「你在哪个文件夹干活」这件事，不跟着「设置」。
        // N 现读盘：目录列表一次而已，且只在抽屉真的重组时读（remember 的键是 tick 与根）。
        // 面板自己管状态（[TrashDialog]）。E-163 之后多了一个形参 `drawerOpen`——抽屉内容常驻组合，
        // 没有「打开」这个信号，N 就永远是刚进页面那一次的值。
        val trashRoot = workspaceRootState
        var trashTick by remember { mutableIntStateOf(0) }
        // E-163（真机 2026-10-19 抓到的）：ModalNavigationDrawer 的 drawerContent 一直处于组合中，
        // remember 不会因为「把抽屉拉开」而重算 ⇒ 抱朴刚删完文件，抽屉里仍显示旧 N；
        // 更糟的是旧 N=0 时整行 enabled=false，连面板都打不开（只能重启 App）。所以每次打开都重数一次。
        LaunchedEffect(drawerOpen) { if (drawerOpen) trashTick++ }
        var trashOpen by remember { mutableStateOf(false) }
        // 2026-10-19 用户「移入回收站后以为没移进去」：会话是软删（47 批），
        // 不数它的话删完会话抽屉里的 N 一点不动 ⇒ 看上去像没生效。文件 + 会话一起数。
        val trashDb = com.example.zhengdao.baopu.BaopuRuntime.db(ctx)
        // 第二百六十四批（A-P2-3）：原来 `remember(trashTick, trashRoot) { 列目录＋SQLite COUNT }`
        // 在组合期同步跑——抽屉一拉开（drawerTick++）就重数一遍，回收站里有 2,000 条时整个抽屉卡住。
        // 现在首帧画「读取中…」，读盘在 IO；读到后替换成真实 N（0 与"还没读到"不再混成一个样）。
        // 重数时保留旧值，避免每拉一次抽屉都闪一下「读取中」/短暂禁用。
        var trashCountState by remember { mutableStateOf<Int?>(null) }
        LaunchedEffect(trashTick, trashRoot) {
            if (trashRoot != null) {
                trashCountState = withContext(Dispatchers.IO) {
                    val files = trashRows(BaopuTrashBin.dirOf(trashRoot)).size
                    val sessions = runCatching {
                        trashDb.read { d ->
                            d.rawQuery(
                                com.example.zhengdao.baopu.BaopuSql.countDeletedSessions().sql,
                                emptyArray(),
                            ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
                        }
                    }.getOrDefault(0)
                    files + sessions
                }
            }
        }
        val trashCount = trashCountState ?: 0
        DrawerItem(
            title = if (trashCountState == null) {
                stringResource(R.string.trash_drawer_entry_loading)
            } else {
                stringResource(R.string.trash_drawer_entry, trashCount)
            },
            description = stringResource(R.string.trash_drawer_desc),
            enabled = trashCount > 0,
            onClick = { trashOpen = true },
        )
        // 根还在 IO 上解析时（首帧）先不画面板：面板的 `workspaceRoot` 不能是猜的。
        // 实际点得开这一刻 root 必然已到（那一行要 N>0 才 enabled，而 N 是 root 到位后才数的）。
        if (trashOpen && trashRoot != null) {
            TrashDialog(
                workspaceRoot = trashRoot,
                onDismiss = {
                    trashOpen = false
                    trashTick++ // 关掉面板就重数一次：恢复／清空都改了 N
                },
                // 第一百二十一批：47 批起就声明了 onSessionLibraryChanged（页面也一直传着），
                // 却没接到本面板 ⇒ 恢复/彻底删除后抽屉里那份会话库不重读。这条线今天接上。
                onSessionsChanged = onSessionLibraryChanged,
                // 彻底删除走控制器口子（controller.purgeSession），SQL 形状只许一处定。
                onPurgeSession = onPurgeSession,
            )
        }

        // 产物区面板（38 批 §9.2）。调用位置**故意**在回收站那一段之后：
        // onChanged 要把两笔账一起重数（搬一条进回收站 ⇒ 产物 N 减一、回收站 N 加一），
        // 而 `trashTick` 是 36 批那一段里声明的局部量，本批不改它一个字——
        // Kotlin 不许可先读后声明，所以只能把调用放后面。Dialog 是独立窗口，
        // 声明顺序不改变「产物」那一行排在回收站上面这件事（上面那段才是行的顺序）。
        if (artifactShelfOpen && artifactRoot != null) {
            ArtifactShelfDialog(
                workspaceRoot = artifactRoot,
                onChanged = {
                    artifactTick++
                    trashTick++
                },
                onDismiss = {
                    artifactShelfOpen = false
                    artifactTick++ // 关掉面板再数一次：面板里可能已经搬走了几条
                },
            )
        }

        // 查询面板（195 批 §3 C 档）。放这儿而不是紧贴上面那一行：Dialog 是独立窗口，
        // 行的顺序由上面 DrawerItem 的书写顺序决定，与这里无关（与 38 批同一处置）。
        if (logisticsOpen) {
            LogisticsSheet(
                onDismiss = { logisticsOpen = false },
                onQueryOutcome = onLogisticsQueryOutcome,
            )
        }

        HorizontalDivider(
            Modifier.padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        DrawerGroup(stringResource(R.string.baopu_drawer_group_library))
        // 第二百八十六批（2026-10-30 用户裁定）：这一组的第一行「资料库」搬去律令了
        // （「左侧栏的资料库入口也挪到律令」），本组从「技能」开始。
        // 第二百零五批：技能列表页（三组＋反思器候选卡的壳）。
        DrawerItem(
            title = stringResource(R.string.baopu_drawer_skills),
            description = stringResource(R.string.baopu_drawer_skills_desc),
            onClick = onSkillLibrary,
        )
        // 第二百八十六批曾把清单行接回「技能」下面；第六百七十四单（2026-11-16 用户裁定）
        // 又把它并入律令设置里那张同名卡——同一件事只留一个入口，本组从「技能」开始不变。
        // 页面与路由都保留（冷启动恢复要用），只是入口不再挂在这里。
        DrawerItem(
            title = stringResource(R.string.baopu_drawer_novel),
            description = stringResource(R.string.baopu_drawer_novel_desc),
            onClick = onNovel,
        )
        DrawerItem(
            title = stringResource(R.string.baopu_extract_title),
            description = stringResource(R.string.baopu_drawer_extract_desc),
            onClick = onExtract,
        )
        DrawerItem(
            title = stringResource(R.string.baopu_backup_title),
            description = stringResource(R.string.baopu_drawer_backup_desc),
            onClick = onBackup,
        )

        HorizontalDivider(
            Modifier.padding(vertical = 6.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        // 预览两行（刀 4-B 的两个零件函数在这里终于有调用方；第二十九批追加）。
        // 排序刻意放在「设置」之前：它读的是**当前这条回复**，属于会话动作，不属于配置。
        DrawerGroup(stringResource(R.string.baopu_drawer_group_preview))
        DrawerItem(
            title = stringResource(R.string.baopu_drawer_preview_last),
            description = stringResource(R.string.baopu_drawer_preview_last_desc),
            enabled = !busy,
            onClick = onPreviewLastReply,
        )
        DrawerItem(
            title = stringResource(R.string.baopu_drawer_preview_clear),
            description = stringResource(R.string.baopu_drawer_preview_clear_desc),
            onClick = onPreviewClear,
        )

        // ── 第二百八十六批（2026-10-30 用户裁定）：抽屉不再有「设置」组 ──────────
        // 组里原本两行：①「定时任务」跳转行 —— 与第一组「新会话」下面那行
        // `ScheduleDrawerRow` 进的是同一个 ScheduleTasksActivity，抽屉里出现两个同名条目；
        // ②「口味档案」—— 用户原话「口味档案还在抱朴的设置里」，一并搬去律令的「抱朴」组
        // （与清单／选模型／抱朴设置 同处，那三项 251 批就搬了）。
        // 两行都走后这一组空了，整组连同分隔线一起删 —— 抽屉只留「每天要拉的东西」。
        // 定时任务的**主入口**仍在第一组（带「未启用／下次 HH:mm」状态位），页面一个没删。
        Spacer(Modifier.height(24.dp))
    }
}
