// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千三百三十批 · `[角色卡]` 摘要接进 738（1215 辨识四组的**唯一生产消费者**）。
//
// 病根：1215 的 `CharacterSheet.recognizableLines()` 只有定义（CardSheetTypes.kt）与测试调用，
// 生产零消费者——四组（脸／痕迹／声音／小动作）进了数据结构，没进生成流程。本文件补那一刀。
//
// 唯一入口（CONSUMER = b，738 注入行）：1215 在 CardSheetTypes.kt:328 就把 `REC_LINE_HEAD`
// 钉成「与 738 尾部同族，不另开缝」。所以这里不另开提示词段、不改卡展示、不新造字段，
// 只把 1215 的摘要经 738 现成的多贡献者出口 `CalibrationWiring.addBodyLine` 带进本轮上下文。
//
// 三条硬纪律：
//   ① 透传不重拼：`recognizableLines()` 是唯一真相源（≤2 行／每组≤2 格／常态档不出／
//      未落码 absent 全在 1215 派生层）。本层一个字不改、不补值、不换档名——1197 M1。
//   ② 三态原样：只认 Loaded；Missing／Invalid／读卡抛错 ⇒ 空表 ⇒ 与没有本单逐字节一致。
//      820/1015 的音高音色语速、940 的习惯动作仓内未落码，派生层已逐格 ABSENT，接线不编值。
//   ③ 全仓唯一消费者：生产代码里对 `recognizableLines()` 的调用恰好这一处（R2／R6），
//      测试里的调用是判据用例、不算消费者。
//
// 读卡走同包门面 `CardSheetPort.load`（1207 R5 的唯一读口），不自己调 `loadSheet`。
// 顶层全 internal ⇒ 公开面零变化（硬规七）。
package com.example.zhengdao.baopu.calibration

import com.example.zhengdao.baopu.state.cardsheet.SheetLoadResult
import java.io.File

/** 1330 · `[角色卡]` 摘要进 738 的唯一出口。房型照 1125 AppearanceReadingRuntime：纯函数、无 IO 之外的读。 */
internal object RecognizableNotes {

    /** 消费者所在文件（R2／R6 的 file:行 判据读它）。 */
    const val CONSUMER_FILE = "RecognizableNotes.kt"

    /**
     * 738 尾部的一条贡献者：从卡读摘要，原样透传 1215 的 `recognizableLines()`。
     *
     * 无作品／角色上下文、缺卡、坏卡、读卡抛错 ⇒ 空表（与没有本单逐字节一致）；
     * 只 Loaded 才取摘要。这里**不**过滤、`不`补值、`不`另拼行——摘要的 ≤2 行／常态不出／
     * 未落码 absent 三条已在 1215 派生层，重复一遍就是第二处真相（1197 M1）。
     */
    fun lines(root: File?, work: String?, roleId: String?): List<String> {
        if (root == null || work.isNullOrBlank() || roleId.isNullOrBlank()) return emptyList()
        val loaded = runCatching { CardSheetPort.load(root, work, roleId) }.getOrNull() ?: return emptyList()
        return when (loaded) {
            is SheetLoadResult.Loaded -> loaded.sheet.recognizableLines()
            else -> emptyList()
        }
    }
}
