// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百二十四批 · 卡向导的**唯一读盘通道**：组合期间零 IO 的那一半。
//
// 病根（1290 §2／1298 复现矩阵同一族）：
//   · GenerateStep 在**组合过程里**直调 CardSetupFlow.bodyStatus ⇒ 读卡、读 docs/facts、装配 660 全在帧回调上；
//   · ReloadStep 在按钮回调里同步 reloadTwice ⇒ 两次读卡＋两张摘要压在主线程；
//   · ZoneColorsBlock 在 remember{ } 里读 669 口径表 ⇒ 同样是组合期读盘。
//
// 修法只有一件事：**把「读盘 → 结果」收进 suspend 函数**。Compose 的组合函数不能调 suspend
// （非挂起上下文），所以「组合期间零 IO」不靠人盯、不靠注释提醒，靠类型：想从界面里读盘，
// 编译就过不去。界面拿到的是取值结果（produceState／rememberCoroutineScope），不是磁盘。
//
// 三条硬口径（与派工单一一对应）：
//   ① 线程只换、判定不动 —— 每个口调的都是原来那个函数、原来那组参数、原来那份返回值；
//      bodyStatus 仍是 bodyStatus、reloadTwice 仍是 reloadTwice，660 的装配与 1250 的读卡一个字不改。
//   ② 一次取数拿齐 —— 身子状态的 hasState 与 degrade 来自**同一次** feed（见 CardSetupFlow.bodyStatus），
//      不再出现「状态取一遍、原因再取一遍」。
//   ③ 不新增读者、不新增写者 —— 本文件只读；写卡仍只走 CardSetupFlow.save（1305 已在 IO 上）。
package com.example.zhengdao.ui.baopu

import com.example.zhengdao.baopu.calibration.CalibrationBodySource
import com.example.zhengdao.baopu.state.cardloop.CardDraft
import com.example.zhengdao.baopu.state.cardloop.SaveResult
import com.example.zhengdao.baopu.state.cardsetup.BodyStatus
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationFlow
import com.example.zhengdao.baopu.state.cardsetup.CardMigrationState
import com.example.zhengdao.baopu.state.cardsetup.CardSetupFlow
import com.example.zhengdao.baopu.state.cardsetup.ReloadOutcome
import com.example.zhengdao.baopu.state.cardsetup.ZoneDeficiency
import com.example.zhengdao.baopu.state.cardsetup.ZoneGenState
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * UI 与磁盘之间的唯一通道：四个口，全 suspend，全在 [Dispatchers.IO] 上。
 * 界面侧只允许通过 produceState／rememberCoroutineScope 调它们，拿回结果后再渲染。
 */
internal object CardSetupIo {

    /**
     * ③ 身子状态：一次取数（状态＋降级原因同源），整段在 IO 上。
     *
     * [read] 与 [CardSetupFlow.bodyStatus] 同名同形：生产不传（默认 [CalibrationBodySource.feed]），
     * 判据传一个会计数／记线程的探针——「一次读取」与「真的在 IO 线程上」两件事都从这道缝实测，
     * 不是靠读源码看出来。
     */
    suspend fun bodyStatus(
        root: File,
        work: String,
        roleId: String,
        read: (File?, String?, String?) -> CalibrationBodySource.BodyFeed = CalibrationBodySource::feed,
    ): BodyStatus = withContext(Dispatchers.IO) {
        CardSetupFlow.bodyStatus(root, work, roleId, read)
    }

    /**
     * ⑧ 重开校验：两次读回逐字比＋（卡缺色值时）13 区缺区说明，两件都在同一段 IO 里做完。
     * [needExplain] 由界面按草稿现算（纯内存判断），传进来只为决定要不要多读一次 669 区表。
     */
    suspend fun reloadCheck(
        root: File,
        work: String,
        roleId: String,
        needExplain: Boolean,
    ): ReloadCheck = withContext(Dispatchers.IO) {
        val outcome = CardSetupFlow.reloadTwice(root.absolutePath, work, roleId)
        // 1326①：改成三态入口 —— 「还没供给完」不再显示成「缺区」（原来 explain() 只认文件在不在）。
        val explain = if (needExplain) ZoneDeficiency.explainOrUnavailable(root, emptySet()) else null
        ReloadCheck(outcome, explain)
    }

    /** ④ 13 区清单：区 id 与中文名从 669 真源现读（不复制第二份区表）。 */
    suspend fun zoneRows(root: File): List<Pair<String, String>> =
        withContext(Dispatchers.IO) { CardSetupFlow.zoneColorRows(root) }

    /** ④ 「用生成器给一套」：1271 的生成器要读 669 区表，同样不压主线程。 */
    suspend fun zoneGen(root: File, draft: CardDraft, seed: Long, baseSkinTone: String?): ZoneGenState =
        withContext(Dispatchers.IO) {
            CardSetupFlow.zoneGeneratorState(root, draft, seed, baseSkinTone = baseSkinTone)
        }

    /** 1352 · 旧卡迁移预览：只读（经 CardSheetPort.load），组合期间不碰磁盘。 */
    suspend fun migrationPreview(root: File, work: String, roleId: String): CardMigrationState =
        withContext(Dispatchers.IO) { CardMigrationFlow.preview(root, work, roleId) }

    /** 1352 · 用户确认迁移：落盘走 1250 唯一写路 CardSheetSave.save，整段在 IO 上。 */
    suspend fun confirmMigration(root: File, work: String, roleId: String): SaveResult =
        withContext(Dispatchers.IO) { CardMigrationFlow.confirm(root, work, roleId) }
}

/** ⑧ 一次重开校验的两件结果：两次读回的结论 ＋（卡缺色值时）三态缺区说明（1326①）。 */
internal data class ReloadCheck(val outcome: ReloadOutcome, val explain: ZoneDeficiency.Explain?)
