// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百二十六批 · 设置页「校验内置资料并修复」入口（判据 R4）。
//
// 为什么要有：facts 是「文件存在就保留」——这保护了用户改动，但也意味着**损坏的旧文件不会自愈**。
// 这一行给用户一个显式动作：只补缺失、只换损坏，能解析的一律保留（用户改过的算）。
// 全部读盘在 IO 线程（264 主线程零读盘）；失败只显示一句，不抛、不挡设置页。
package com.example.zhengdao.ui.baopu

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.example.zhengdao.R
import com.example.zhengdao.baopu.facts.FactsBundle
import com.example.zhengdao.keepalive.CoroutineCrashHandler
import com.example.zhengdao.ui.SectionCard
import com.example.zhengdao.ui.SettingRow
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 设置页那一块：一行入口 + 一行回执（回执三档：完成／有拒件／有写失败）。 */
@Composable
internal fun FactsRepairSection() {
    val ctx = LocalContext.current
    // 1326：文案在组合期取**模板**（stringResource 是组合期 API），IO 里只填 %d；
    // 不许拿 LocalContext 变量去 getString（check-localcontext-res.py 钉着，压制零容忍）。
    val texts = RepairTexts(
        done = stringResource(R.string.baopu_facts_repair_done),
        bad = stringResource(R.string.baopu_facts_repair_bad),
        ioFail = stringResource(R.string.baopu_facts_repair_io_fail),
        failed = stringResource(R.string.baopu_facts_repair_failed),
    )
    // 1326：UI 作用域统一装崩溃处理器（CoroutineCrashHandlerTest 钉着全仓不许裸 remember scope——
    // 注意那条闸扫的是原文，注释里也别写出裸调用的字面量）。
    val scope = rememberCoroutineScope { CoroutineCrashHandler }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    SectionCard(stringResource(R.string.baopu_facts_repair_card)) {
        SettingRow(
            label = stringResource(R.string.baopu_facts_repair_action),
            value = when {
                busy -> stringResource(R.string.baopu_facts_repair_busy)
                note != null -> note.orEmpty()
                else -> stringResource(R.string.baopu_facts_repair_desc)
            },
            valueMaxLines = 2,
            onClick = {
                if (busy) return@SettingRow
                busy = true
                note = null
                scope.launch {
                    note = repairNote(ctx, texts)
                    busy = false
                }
            },
        )
    }
}

/** 回执文案模板：组合期取好，IO 里只填数（Composable 里不碰 LocalContext 取资源）。 */
private data class RepairTexts(val done: String, val bad: String, val ioFail: String, val failed: String)

/** 真跑一遍校验修复并翻成人话（IO 线程；异常只变成一句回执，不冒泡到界面）。 */
private suspend fun repairNote(ctx: Context, texts: RepairTexts): String = withContext(Dispatchers.IO) {
    fun fill(tpl: String, vararg args: Any): String = String.format(Locale.getDefault(), tpl, *args)
    runCatching { FactsBundle.verifyAndRepairInWorkspace(ctx) }.map { r ->
        val done = fill(texts.done, r.filled.size, r.repaired.size, r.kept.size)
        when {
            r.rejected.isNotEmpty() -> done + "｜" + fill(texts.bad, r.rejected.size)
            r.failed.isNotEmpty() -> done + "｜" + fill(texts.ioFail, r.failed.size)
            else -> done
        }
    }.getOrElse { fill(texts.failed, it.javaClass.simpleName) }
}
