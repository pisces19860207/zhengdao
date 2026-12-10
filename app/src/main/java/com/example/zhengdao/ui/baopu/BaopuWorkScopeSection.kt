// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千二百四十九批 · 设置页「当前作品」一节：作品作用域的唯一用户入口。
//
// 为什么放在设置页、而不是「打开作品时」或「会话上下文」：
//   ① 打开作品时：本项目没有「打开作品」这个动作（作品管理 UI 不在本单边界内），
//      而 1167 的作品树 `抱朴记忆/作品/` 与小说正文树是两棵树，把「打开小说」当选择会串语义；
//   ② 会话上下文：同一部作品在不同会话里必须读到同一具身子，靠会话推断会让读数随会话漂，
//      也等于让模型裁决「你是谁」（违背零模型裁决）；
//   ③ 设置页点选：显式、可清空、可持久化，重启后仍是同一个作品 —— 人的决定，人负责。
//
// 本节的边界：只做「列出现有作品 → 点选 → 写作用域缝」，不建目录、不建卡、不删任何文件。
//
// 第一千二百五十五批 · 同一节里再列「当前角色」：与作品共用一份偏好、一个选择壳、一次恢复。
// 角色只决定「需要读数读谁」；不建角色、不改角色卡（那是 1173/1235 的角色管理 UI，不在本单边界）。
// 没选角色时一行都不替他读——不是拿索引第一个顶上。
package com.example.zhengdao.ui.baopu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.zhengdao.R
import com.example.zhengdao.baopu.BaopuRuntime
import com.example.zhengdao.baopu.calibration.WorkScopeSelection
import com.example.zhengdao.ui.SectionCard

/** 当前作品（1249）：一行现状 ＋ 逐个作品的单选 ＋ 一个「未指定」。 */
@Composable
internal fun BaopuWorkScopeSection() {
    val ctx = LocalContext.current
    // 选完刷新：作品列表与「当前」都从磁盘/运行时缝现读，不在组合期缓存判断结果。
    var tick by remember { mutableIntStateOf(0) }
    val root = remember { BaopuRuntime.workspaceRoot(ctx) }
    val works = remember(tick) { WorkScopeSelection.available(root) }
    val current = remember(tick) { WorkScopeSelection.current() }
    // 1255：角色名单只从当前作品的 `_index.json` 来（1249 选作品时已对账生成），不扫目录猜。
    val roles = remember(tick, current) { WorkScopeSelection.availableRoles(root, current) }
    val currentRole = remember(tick) { WorkScopeSelection.currentRole() }
    val headline = if (current == null) {
        stringResource(R.string.baopu_workscope_none)
    } else {
        stringResource(R.string.baopu_workscope_current, current)
    }

    SectionCard(stringResource(R.string.baopu_workscope_card)) {
        Text(
            text = headline,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = stringResource(R.string.baopu_workscope_desc),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
        Spacer(Modifier.height(8.dp))
        if (works.isEmpty()) {
            Text(
                text = stringResource(R.string.baopu_workscope_empty),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // 未指定永远可选：清空作用域＝回到未归作品旧路径（读数里标 source=legacy）。
        WorkScopeRow(
            label = stringResource(R.string.baopu_workscope_none),
            selected = current == null,
            onPick = {
                WorkScopeSelection.select(ctx, null)
                tick++
            },
        )
        works.forEach { slug ->
            WorkScopeRow(
                label = slug,
                selected = slug == current,
                onPick = {
                    WorkScopeSelection.select(ctx, slug)
                    tick++
                },
            )
        }
        // 1255：角色与作品同节、同一份偏好；切换只影响 need 取数，不动作品/身体归属。
        WorkScopeRoleRows(roles = roles, currentRole = currentRole) { rid ->
            WorkScopeSelection.selectRole(ctx, rid)
            tick++
        }
    }
}

/** 1255 · 当前角色单选（与作品同一节）：无作品 ⇒ 无可选角色，界面也不猜。 */
@Composable
private fun WorkScopeRoleRows(roles: List<String>, currentRole: String?, onPick: (String?) -> Unit) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.baopu_workscope_role_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (roles.isEmpty()) {
        Text(
            text = stringResource(R.string.baopu_workscope_role_empty),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    WorkScopeRow(
        label = stringResource(R.string.baopu_workscope_role_none),
        selected = currentRole == null,
        onPick = { onPick(null) },
    )
    roles.forEach { rid ->
        WorkScopeRow(
            label = stringResource(R.string.baopu_workscope_role_label, rid),
            selected = rid == currentRole,
            onPick = { onPick(rid) },
        )
    }
}

/** 一行可点单选（热区 ≥48dp；RadioButton 自己不收点击，整行才是热区）。 */
@Composable
private fun WorkScopeRow(label: String, selected: Boolean, onPick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onPick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
