// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零九十五批 · 形轨.外观三源装配注入：1042 的三个缝在这里接上。
//
// 这一层只做「角色 → 三源」的索引与供稿，**不改 1042 的任何判定**：
//   · 三源各自仍由原持有者给（BodyState／CastingCard／PortraitRead），本层不重算、不拷贝字段；
//   · 每个源单独一次查询：缺谁就只给谁的 Miss(reason)，其余两源照常 Hit；
//   · 全缺才由 1042 的入口出 Absent(reason)，一源到就出 Present（带 gaps）；
//   · 冲突、跨口径、粗细序仍归 1042 的 judge，本层一个字都不放宽。
//
// 归属纪律：工作区只有一份 815 BodyState、597 只出单图读数——本层**不猜**「这份身材属于谁」，
// 归属由持有者显式给索引（见 CalibrationAssembly.appearanceBodyRoles / PortraitAppearanceTool.readIndex）。
// 索引取不到就是明确的缺源理由，不是空表、不是默认值。
package com.example.zhengdao.baopu.state.appearance

import com.example.zhengdao.baopu.portrait.PortraitRead
import com.example.zhengdao.baopu.state.casting.CastingCard
import com.example.zhengdao.baopu.state.form.BodyState

/** 三段索引各自的出处（谁持有／哪条 provider 缝）；行号由测试逐条回查磁盘。 */
internal data class IndexAnchor(
    val source: AppearanceSource,
    val file: String,
    val line: Int,
    val anchor: String,
)

/** 装配层：把三源索引接进 1042 的三个供稿口；install 之前与「没有本单」逐字节一致。 */
internal object AppearanceAssembly {

    const val BODY_HOLDER = "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationAssembly.kt"
    const val CARD_PORT = "app/src/main/java/com/example/zhengdao/baopu/state/casting/CastingRuntime.kt"
    const val PORTRAIT_HOLDER = "app/src/main/java/com/example/zhengdao/baopu/portrait/PortraitLedger.kt"

    /**
     * R1 的三条注入点：形态持有者、卡 provider 缝、立绘按角色归并的账本。
     *
     * 形态那一条的行号会随 `CalibrationAssembly` 长高而漂：1103 变基到 main 之后它已从 221 走到
     * 230（那单 Gradle 未跑，没人发现），1121 在同一个文件里又加了一行 import ⇒ 231。判据本身
     * 一个字没改（仍是「第 N 行确实含这段锚文」），只把钉子钉回真位置——不钉回来，全套单测会红
     * 在一条与 1121 无关的断言上，比行号漂着更难查。
     */
    val INDEX_ANCHORS: List<IndexAnchor> = listOf(
        // 1103 在本文件前面加了 9 行（GenitalShapeRuntime 的装配与那段注释）⇒ 这枚锚点
    // 从 221 推到 230。锚点文本不变，判据仍是「第 230 行必须是这句」。
    // 1121 又在同一文件前面加了 17 行（GenitalShapeFeed 装配与那段注释）⇒ 这枚锚点
    // 从 230 再推到 231。1200 换取数口又加了 31 行 ⇒ 现落在 262；锚文未变，
    // 判据是「这段锚文在文件里恰一次」（行号只作人读的定位，漂移不再算红）。
    IndexAnchor(AppearanceSource.FORM, BODY_HOLDER, 252, "CalibrationBodySource.feed(root, null, null)"),
        IndexAnchor(AppearanceSource.CASTING, CARD_PORT, 39, "var cardSource:"),
        IndexAnchor(AppearanceSource.PORTRAIT, PORTRAIT_HOLDER, 124, "fun drafts(workspace: File)"),
    )

    @Volatile
    private var formsProvider: () -> Map<String, BodyState> = { emptyMap() }

    @Volatile
    private var cardsProvider: () -> Map<String, CastingCard> = { emptyMap() }

    @Volatile
    private var portraitsProvider: () -> Map<String, PortraitRead> = { emptyMap() }

    /**
     * 一次装配：每个索引一个只读闭包（房型照 852 的 cardSource——现取，不缓存快照）。
     * 三个口彼此独立：只给其中一个，另外两个仍按缺源走，不会把整份读数拖成 Absent。
     */
    fun install(
        forms: () -> Map<String, BodyState>,
        cards: () -> Map<String, CastingCard>,
        portraits: () -> Map<String, PortraitRead>,
    ) {
        formsProvider = forms
        cardsProvider = cards
        portraitsProvider = portraits
    }

    /** 测试收尾：回到「三源未装配」，与 1042 的缺省口同一口径。 */
    fun resetForTest() {
        formsProvider = { emptyMap() }
        cardsProvider = { emptyMap() }
        portraitsProvider = { emptyMap() }
    }

    /** 接线后的供稿口集合（不改 1042 的缺省实现；只有这里显式注入）。 */
    fun supplies(): AppearanceSupplies = AppearanceSupplies(
        form = FormSupply { formOf(it) },
        casting = CastingSupply { cardOf(it) },
        portrait = PortraitSupply { portraitOf(it) },
    )

    /** 接线后的唯一读数口。 */
    fun reading(roleId: String): AppearanceReading = appearanceReadingOf(roleId, supplies())

    /**
     * 一千一百二十五批：**一次快照、逐角色**出读数——生产消费的唯一批量口。
     *
     * 为什么不是「取角色表再逐个调 [reading]」：三个 provider 都是**现取不缓存**的闭包，
     * 而 597 那条 `readIndex(root)` 会逐张草图真解码（`readOne`），852 的卡源也可能重读。
     * 逐角色调一次 ⇒ 角色数 × 全量重解码，写作主链每轮都跑不起。这里三个 provider **各只调一次**，
     * 同一轮里所有角色对**同一份源状态**判（比逐角色取更一致，不是更快而已）。
     *
     * 角色集合＝三段索引的并集（谁有外观查谁，不猜归属、不补默认角色）；空表 ⇒ 消费端一声不出。
     * 每个角色的缺源理由仍走 [formMiss]／[cardMiss]／[portraitMiss] 那三句原话，一个字未改。
     */
    fun readings(): List<AppearanceReading> {
        val forms = formsProvider()
        val cards = cardsProvider()
        val portraits = portraitsProvider()
        val snapshot = AppearanceSupplies(
            form = FormSupply { roleId -> supply({ forms[roleId] }, formMiss(roleId)) },
            casting = CastingSupply { roleId -> supply({ cards[roleId] }, cardMiss(roleId)) },
            portrait = PortraitSupply { roleId -> supply({ portraits[roleId] }, portraitMiss(roleId)) },
        )
        return (forms.keys + cards.keys + portraits.keys).sorted().map { appearanceReadingOf(it, snapshot) }
    }

    private fun formOf(roleId: String): SourceSupply<BodyState> =
        supply({ formsProvider()[roleId] }, formMiss(roleId))

    private fun cardOf(roleId: String): SourceSupply<CastingCard> =
        supply({ cardsProvider()[roleId] }, cardMiss(roleId))

    private fun portraitOf(roleId: String): SourceSupply<PortraitRead> =
        supply({ portraitsProvider()[roleId] }, portraitMiss(roleId))

    /** 三句缺源原话（1095 写的，本单只是提到函数里，措辞一个字未改）。 */
    private fun formMiss(roleId: String): String =
        "形态源缺角色 $roleId：815 的 BodyState 未被装配到这个角色（持有者没给归属，不猜、不补默认身材）"

    private fun cardMiss(roleId: String): String =
        "外观卡源缺角色 $roleId：852 的 provider 缝没给这张封闭档卡（不拿别人的卡补）"

    private fun portraitMiss(roleId: String): String =
        "立绘源缺角色 $roleId：597 的账本没有这个角色的单图读数（不拿别人的图补）"

    /** 读源失败也只算这一源缺席，并写明失败类型——绝不把异常变成空默认或整条 Absent。 */
    private fun <T> supply(read: () -> T?, reason: String): SourceSupply<T> = try {
        val value = read()
        if (value == null) SourceSupply.Miss(reason) else SourceSupply.Hit(value)
    } catch (t: Throwable) {
        SourceSupply.Miss("$reason（读源失败：${t.javaClass.simpleName}）")
    }
}
