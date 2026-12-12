// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百五十批 · 角色卡闭环（类型层）：字段映射路由、六个消费者、草稿与保存回执。
//
// 病根（开工前已核，见 docs/批次报告/1250-角色卡闭环-交付-2026-12-08.md §1）：
//   生成（1202 CardProposal）· 字段表（1207 SheetFields）· 读（1207 CardSheetLoad）三件都在，
//   中间四段（生成结果映射 → 用户编辑 → 授权保存 → 冻结 → 重载验证）一段都没有；
//   且 settingFromCard 只取 heightCm/weightKg/bodyFatPct/shoulderRatio/下体七轴 ⇒
//   其余字段「谁读」从来没有一张表。
//
// 本包只补中间四段，不动 1207 的 cardsheet 包（那包的 R4「零写 API」与「恰好 5 个源文件」
// 是既有硬门禁，写路放在这里才不把它推红）。
//
// 三条结构纪律：
//   ① 顶层声明全 internal ⇒ 公开面零变化（硬规七）；本包不做任何 UI／工具入口；
//   ② 每个字段必须落在三条路由之一（READ／UNWIRED／ABSENT），没有第四条「没人管」；
//   ③ 写路只有一处（CardSheetSave.kt），且写权仍是 1201 §0.2 的两条白名单（user／generator-1202）。
package com.example.zhengdao.baopu.state.cardloop

import com.example.zhengdao.baopu.state.cardsheet.CharacterSheet

/** 本单唯一来源口径（与邻单同格式）。 */
internal const val LOOP_SOURCE: String = "派工单-第一千二百五十批-角色卡闭环"

/** 口径成形日。 */
internal const val LOOP_AS_OF: String = "2026-12-08"

/**
 * 六个消费者（派工单点名的六列）。[anchor] 是这一列**当前真正碰卡**的那个文件：
 * 判据拿它当证据锚点——表里说「有人读」，就必须在这个文件里找到读的那一行；
 * 找不到就是表在编，红。
 *
 * 路由若为 UNWIRED，[anchor] 写的是**将来该接**的那个文件，判据反过来核它现在还没读。
 */
internal enum class LoopConsumer(val cn: String, val anchor: String) {
    BODY_STATE(
        "BodyState（660 身体）",
        "app/src/main/java/com/example/zhengdao/baopu/calibration/CalibrationBodySource.kt",
    ),
    APPEARANCE(
        "外观读数",
        "app/src/main/java/com/example/zhengdao/baopu/state/appearance/AppearanceAdapters.kt",
    ),
    GENITAL_BLOCK(
        "下体块（[下体形状]）",
        "app/src/main/java/com/example/zhengdao/baopu/state/bodyparts/GenitalShapeFeed.kt",
    ),
    BODY_HAIR(
        "体毛（[体毛]）",
        "app/src/main/java/com/example/zhengdao/baopu/state/pubichair/HairSheet.kt",
    ),
    VOICE(
        "声音（声线／口吻）",
        "app/src/main/java/com/example/zhengdao/baopu/state/acoustic/AcousticModel.kt",
    ),
    HABIT(
        "习惯（活动习惯）",
        "app/src/main/java/com/example/zhengdao/baopu/habit/HabitWiring.kt",
    ),
    COLOR_GEN(
        "分区色值生成（1271）",
        "app/src/main/java/com/example/zhengdao/baopu/state/cardgen/CardZoneColorFlow.kt",
    ),
    ;
}

/**
 * 一个字段的三条路由。三态互斥，没有第四条：
 *   READ    —— 有人读，且读的那一行在 [LoopConsumer.anchor] 里找得到（判据核）；
 *   UNWIRED —— 有明确该读它的消费者，但这一跳没接线（值可存卡，读了也拿不到）；
 *   ABSENT  —— 仓内根本没有消费方：只许缺席，谁填谁被 [CardSheetEdit] 拒。
 */
internal enum class FieldRoute(val cn: String) {
    READ("有人读"),
    UNWIRED("有消费方未接线"),
    ABSENT("显式 absent"),
    ;
}

/**
 * 字段映射表的一格。
 *
 * [how] 是「怎么用」：读的链路要写到「哪个类哪个字段」；不读的也要写「为什么没人读」。
 * [absentWhy] 在 READ 时为空串，其余路由不许空——「没查过」与「查了没人读」在类型上分开。
 * [anchorFile]／[anchorToken] 是判据的证据对：READ 必须有，UNWIRED 也有（用来证明它**还没**读）。
 */
internal data class FieldCell(
    val fieldId: String,
    val route: FieldRoute,
    val consumers: List<LoopConsumer>,
    val how: String,
    val absentWhy: String,
    val anchorFile: String = "",
    val anchorToken: String = "",
) {
    init {
        require(fieldId.isNotBlank()) { "字段 id 不许空" }
        // 只锁「路由与点名的消费者是否自洽」这类结构；「怎么用／缺席理由／证据锚」有没有写
        // 交给 [CardLoopChecks.r1Table] 判——写进 require 会让判据那一臂永远走不到（假绿）。
        when (route) {
            FieldRoute.READ -> require(consumers.isNotEmpty()) { "READ 字段 $fieldId 必须点名消费者" }
            FieldRoute.UNWIRED -> require(consumers.size == 1) { "UNWIRED 字段 $fieldId 须恰好点名一个消费者" }
            FieldRoute.ABSENT -> require(consumers.isEmpty()) { "ABSENT 字段 $fieldId 不该点名消费者" }
        }
    }

    /** 三态里这一格算不算「有人读」。 */
    val read: Boolean get() = route == FieldRoute.READ

    /** 这一格允不允许落值：有人读、或明确登记为「有消费方未接线」。 */
    val fillable: Boolean get() = route != FieldRoute.ABSENT
}

/**
 * 一张草稿：卡本体 ＋ 这一版**填了哪些格**（mapped）＋ **显式标 absent 的格**（absent）。
 *
 * 两份集合不是给判据看的装饰：它们是 R4 的落点——mapped ∪ absent 必须正好盖住全部字段，
 * 少一格就是「没人读也没标 absent」，由 [CardLoopChecks.r4Partition] 咬出来。
 */
internal data class CardDraft(
    val sheet: CharacterSheet,
    val mapped: Set<String>,
    val absent: Set<String>,
    /** 这一版草稿的来源：生成器 seed（手填卡可为 null）。 */
    val seed: Long? = null,
    /** 生成器版本，手填卡为空串。 */
    val version: String = "",
    /**
     * 1302 · 这一版草稿**显式删掉**的格（R4「删除须有显式操作」的机器落点）。
     *
     * 只有 [CardSheetEdit.clear] 会往这里记：它是一次**显式删格动作**，意图必须与
     * 「草稿里没这张键」区分开——后者的意思是「本次没碰这格」，保存合并时须保留旧卡值（F2）。
     * 因为两者在 values 里长得一模一样（都没有这张键），删除意图只能靠这个集合带出去。
     *
     * 空值／缺席**永远**不是删除；[CardSheetEdit.set] 又把某个 id 塞回值时，会顺手从这里抹掉
     * （改回值＝撤销删除意图）。保存时 [CardSheetSave.mergeDraftInto] 按它真删，其余一律保留。
     */
    val deleted: Set<String> = emptySet(),
) {
    init {
        require(sheet.schema.isNotBlank() && sheet.roleId.isNotBlank()) { "草稿缺卡头" }
    }
}

/** 保存授权。只有 [USER_CONFIRMED] 能落盘——AI 零写权（1201 §0.2 的机器落点）。 */
internal enum class SaveGrant { NONE, USER_CONFIRMED }

/**
 * 保存回执：谁写的、什么模式、哪个 seed、哪一天、第几版。
 * writer／mode 的取值域逐字取自 1201 §2.3（两条写路＋三种 mode），本包不自造第三种。
 */
internal data class SaveReceipt(
    val writer: String,
    val mode: String,
    val asOf: String,
    val seed: Long? = null,
) {
    init {
        require(writer.isNotBlank() && mode.isNotBlank() && asOf.isNotBlank()) { "回执三项不许空" }
    }

    /** 卡里的 source 口径：与 [com.example.zhengdao.baopu.calibration.BodySetting.source] 同形。 */
    fun source(): String = "card:$writer"
}

/** 保存结果：写成／被拒（被拒必须带 code，不许无声失败）。 */
internal sealed interface SaveResult {
    val code: String

    data class Written(
        val rel: String,
        val revision: Int,
        val source: String,
        /** 重读回来的卡：写出去的东西必须自己读得回来。 */
        val reloaded: CharacterSheet,
    ) : SaveResult {
        override val code: String get() = CardSheetSave.CODE_WRITTEN
    }

    data class Refused(override val code: String, val why: String) : SaveResult
}

/** 编辑结果：改成了／被拒。 */
internal sealed interface EditResult {
    data class Applied(val draft: CardDraft) : EditResult

    data class Refused(val code: String, val why: String) : EditResult
}
