// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百五十二批 · 旧卡迁移预览（读路径唯一产物 → UI 五要素）与确认入口。
//
// 病根：1336 的 SheetMigrationPreview 已经产生，但只有测试在读——旧卡能在内存里迁移并继续
// 被解析，用户却看不到「旧卡将要怎么升级」。本文件把预览翻成界面要的五要素（纯映射），
// 并给 UI 一条只读入口；只有用户点确认才走 1250 的唯一写路 CardSheetSave.save 落盘。
//
// 三条硬口径：
//   · 读路径零写盘：preview() 只调只读门面 CardSheetPort.load，不引用任何写 API；
//   · 不自己算：原卡版本／步骤／改哪些字段／是否补默认值／目标版本全部来自 1336 的
//     SheetMigrationPreview 与逐步读数，UI 不写死版本号或步骤名；
//   · 不改 1336 迁移链，也不另开写路：本文件不碰 CardSheetTypes／CardSheetLoad 的纯函数链，
//     确认落盘复用 CardSheetSave.save（带 USER_CONFIRMED，写后保留 meta.migratedFrom）。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.calibration.CardSheetPort
import com.example.zhengdao.baopu.state.cardloop.CardSheetBridge
import com.example.zhengdao.baopu.state.cardloop.CardSheetSave
import com.example.zhengdao.baopu.state.cardloop.SaveGrant
import com.example.zhengdao.baopu.state.cardloop.SaveReceipt
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardsheet.SHEET_FORMAT_VERSION
import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import com.example.zhengdao.baopu.state.cardsheet.SheetMigrationPreview
import com.example.zhengdao.baopu.state.cardsheet.SheetStepReading
import java.io.File
import java.time.LocalDate

/** 读旧卡后的四态：待预览（旧卡）／已最新／缺卡／读不了或明确拒绝。 */
internal sealed interface CardMigrationState {
    data class Preview(val rel: String, val preview: SheetMigrationPreview) : CardMigrationState
    data class Current(val rel: String) : CardMigrationState
    data class Missing(val rel: String) : CardMigrationState
    data class Invalid(val rel: String, val code: String, val why: String) : CardMigrationState
}

/** 预览页五要素：原卡版本／将跑的步骤／会被改的字段／是否补默认值／保存后版本。 */
internal data class CardMigrationView(
    val rel: String,
    val fromVersion: Int,
    val toVersion: Int,
    val steps: List<String>,
    val changedFields: List<String>,
    val fillsDefaults: Boolean,
    val defaultFillNote: String,
    val lineage: List<String>,
)

internal object CardMigrationFlow {

    const val CODE_NO_PREVIEW = "MIG-CONFIRM-NO-PREVIEW"

    /**
     * 只读预览入口：读当前卡（经装配层唯一只读门面），旧卡就带出 1336 的迁移预览。
     * 这里不写盘、不确认、不迁移落盘——用户拒绝就什么都不发生。
     */
    fun preview(root: File, work: String, roleId: String): CardMigrationState {
        val result = CardSheetPort.load(root, work, roleId)
        return when (result) {
            is SheetLoadResult.Loaded -> {
                val preview = result.migration
                if (preview != null) CardMigrationState.Preview(result.rel, preview)
                else CardMigrationState.Current(result.rel)
            }
            is SheetLoadResult.Missing -> CardMigrationState.Missing(result.rel)
            is SheetLoadResult.Invalid -> {
                val red = result.reds.firstOrNull()
                CardMigrationState.Invalid(
                    result.rel,
                    red?.code ?: "LOAD-INVALID",
                    red?.why ?: "卡不合格",
                )
            }
        }
    }

    /** SheetMigrationPreview → 界面五要素（纯映射；UI 只渲染，不另算）。 */
    fun viewOf(rel: String, preview: SheetMigrationPreview): CardMigrationView {
        val (fills, note) = defaultFillOf(preview.steps)
        return CardMigrationView(
            rel = rel,
            fromVersion = preview.fromVersion,
            toVersion = preview.toVersion,
            steps = preview.lines(),
            changedFields = preview.steps.map { it.field }.distinct(),
            fillsDefaults = fills,
            defaultFillNote = note,
            lineage = preview.lineage,
        )
    }

    /**
     * 是否补默认值：逐条看迁移读数说真话。
     * 当前链里 v1→v2 最多只补一个空表（零默认色），其余步骤只改版本／迁移线——都不补默认值；
     * 读数里出现「补空表」时把「补的是空表、不写默认色」一并说清，不含糊成「变好了」。
     */
    private fun defaultFillOf(steps: List<SheetStepReading>): Pair<Boolean, String> {
        val fillsEmptyTable = steps.any { it.field == "skinSurface.zoneColors" && it.after.contains("补空表") }
        val skipsTable = steps.any { it.after.contains("不补空表") || it.after.contains("不补类") }
        val note = when {
            steps.isEmpty() -> "无需补默认值（已是最新格式）"
            fillsEmptyTable ->
                "不补默认值：只补空表 skinSurface.zoneColors={}（零默认色，不写 hex/source/asOf）"
            skipsTable -> "不补默认值：skinSurface 非 SET 或缺席，连空表也不补"
            else -> "不补默认值：只改结构/版本字段，不写任何设定值"
        }
        return false to note
    }

    /**
     * 用户确认后落盘：重读并核「确实是一张带迁移预览的旧卡」，再经 1250 的唯一写路
     * CardSheetSave.save 保存成当前版本（USER_CONFIRMED；迁移线 meta.migratedFrom 由保存层保留）。
     * 不确认（拒绝）时 UI 不调用本函数，原卡一个字节都不动。
     */
    fun confirm(root: File, work: String, roleId: String, asOf: String = LocalDate.now().toString()): SaveResult {
        val loaded = runCatching { CardSheetPort.load(root, work, roleId) }.getOrElse {
            return SaveResult.Refused(CODE_NO_PREVIEW, "卡读不出来，不能确认迁移：${it.message}")
        }
        if (loaded !is SheetLoadResult.Loaded) {
            return SaveResult.Refused(CODE_NO_PREVIEW, "卡没读成 Loaded，不能确认迁移")
        }
        if (loaded.migration == null) {
            return SaveResult.Refused(CODE_NO_PREVIEW, "这张卡已是 v$SHEET_FORMAT_VERSION，无需迁移")
        }
        val draft = CardSheetBridge.draftOf(loaded.sheet)
        val receipt = SaveReceipt(writer = "user", mode = "manual", asOf = asOf, seed = null)
        return CardSheetSave.save(root, draft, SaveGrant.USER_CONFIRMED, receipt)
    }
}