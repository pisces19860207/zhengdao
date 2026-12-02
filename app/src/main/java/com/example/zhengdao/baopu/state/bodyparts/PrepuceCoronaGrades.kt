// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零八批 · 包皮七维 ＋ 冠／冠沟三维（763 拆分 A，结构组）：档位闭集。
//
// 为什么要有这一批：804／831 已经有「包皮位六档」与「完全露出四型」，810／868 有勃起两态，
// 806 有包皮长度与组织档，867 有形状七轴——但**没有一层把包皮当一个多轴结构整体来读**：
// 覆盖多少、长短、口松紧、能不能退、系带什么形态、内板露多少、环切与否，各说各的。
// 本单只做「结构组」：七维 ＋ 冠／冠沟三维，不给青筋（1009）、不给阴毛与刺激轴（1010）。
//
// ★ 包皮位的唯一真相在 804／831（[AreaLevel] 六档），**本文件不自造第二张包皮表**：
//   · 覆盖四档是 [AreaLevel] 六档的**粗视图**（多对一投影），映射表在 [PrepuceCoronaCatalog]，
//     构造即校验「六档档档恰好有归处」；
//   · 长度直接复用 806 的 [PrepuceLength]（短／中／长，逐字相同，不另立视图）；
//   · 口松紧与 806 的 [PrepuceTissue] **一一对应**；回缩与 804 的 [RetractState] **一一对应**
//     （763 说的「只到冠」就是 804 的「部分回缩」，同一个档的两种说法，构造校验双射）；
//   · 环切后必「不可回缩」这条不是本单发明的，是 804 判据③（见 [PrepuceCoronaJudge]）。
//   · 868 的注释原文：「④ 包皮位取 804/831 的档，不自造」（`ErectChecks.kt:11/127`）；
//     867 是**形状单**（`GenitalShape*` 七轴），不含包皮位 —— 两单都不提供本单的档源。
//
// 冠与沟是两个子区，永不合并（804 口径）；顺序先钉死：apex → 龟头体 → corona → sulcus → 颈 → shaft，
// 表在 [StructStation]，判据在 [PrepuceCoronaJudge.checkOrder]。
//
// 全档位、零数值：label 只有中文档名，order 只表先后，不是任何物理量。
// 顶层声明一律 internal：本单是纯口径层，公开面零变化（硬规七）。
package com.example.zhengdao.baopu.state.bodyparts

import com.example.zhengdao.baopu.state.prepuce.AreaLevel
import com.example.zhengdao.baopu.state.prepuce.RetractState
import com.example.zhengdao.baopu.state.surfaceflow.PrepuceLength
import com.example.zhengdao.baopu.state.surfaceflow.PrepuceTissue

/** 本单唯一来源口径（与邻单同格式）。每条结论都引用它，不许出处不明。 */
internal const val PREPUCE_CORONA_SOURCE: String =
    "派工单-第一千零八批（包皮七维＋冠沟三维，763 拆 A）＋804／831 六档＋806 长度与组织档＋920 既有档"

/** 口径成形日：档位定义、默认三件与夹具都以这一天为准。 */
internal const val PREPUCE_CORONA_AS_OF: String = "2026-12-02"

/**
 * 包皮七维（763 §一）。
 *
 * [tierCount] 是该维的档数：只有覆盖四档、环切两档，其余五维各三档。
 * 档数写在这里而不是散在各枚举里，S1 的「每维档名齐」才能一维一维遍历——
 * 判据不数 [entries]，它按这张表数 [PrepuceCoronaCatalog.TIERS]。
 */
internal enum class PrepuceAxis(
    val order: Int,
    val label: String,
    val tierCount: Int,
) {
    COVERAGE(0, "覆盖", 4),
    LENGTH(1, "长度", 3),
    ORIFICE(2, "包皮口", 3),
    RETRACTABILITY(3, "回缩", 3),
    FRENULUM(4, "系带", 3),
    INNER_SKIN(5, "内板", 3),
    CIRC_STATE(6, "环切", 2),
    ;

    companion object {
        const val COUNT: Int = 7

        init {
            require(entries.size == COUNT) { "包皮七维一个不多一个不少" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "维序须从零连续" }
        }
    }
}

/**
 * 冠／冠沟三维（763 §三）。
 *
 * 三维都属于「冠与沟」这一组，不与包皮七维混算：S1 的「七维齐＋三维齐」是两句话，
 * 合成一张十维表就分不清哪一维缺了。
 */
internal enum class CoronaAxis(
    val order: Int,
    val label: String,
    val tierCount: Int,
) {
    CORONA_SHAPE(0, "冠形", 3),
    SULCUS_DEPTH(1, "沟深", 3),
    SULCUS_COVERAGE(2, "疲软沟露", 3),
    ;

    companion object {
        const val COUNT: Int = 3

        init {
            require(entries.size == COUNT) { "冠与冠沟三维一个不多一个不少" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "维序须从零连续" }
        }
    }
}

/**
 * 覆盖四档（763 原文的四个档名）。**不是第二张包皮表**：
 * 每一档是 804／831 [AreaLevel] 六档的一个子集，映射见 [PrepuceCoronaCatalog.COVERAGE_VIEW]，
 * 构造时校验六档档档恰好落进一档（多对一投影，不许漏也不许重）。
 */
internal enum class CoverageTier(val order: Int, val label: String) {
    FULL_COVER(0, "完全覆盖"),
    HALF_COVER(1, "半覆盖"),
    PARTIAL_ROLL(2, "部分回卷"),
    BEHIND_CORONA(3, "退至冠后"),
    ;

    companion object {
        const val COUNT = 4

        init {
            require(entries.size == COUNT) { "覆盖只有四档：完全覆盖／半覆盖／部分回卷／退至冠后" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "覆盖档序须从零连续" }
        }
    }
}

/**
 * 口松紧三档。与 806 的 [PrepuceTissue] 一一对应：
 * 紧↔TIGHT、适中↔MIDDLE、宽松↔LOOSE。763 与 806 用词不同、档是同一档，
 * 双射在 [PrepuceCoronaCatalog] 的 init 里逐档校验——改单边就起不来。
 */
internal enum class OrificeTier(val order: Int, val label: String, val tissue: PrepuceTissue) {
    TIGHT(0, "紧", PrepuceTissue.TIGHT),
    MODERATE(1, "适中", PrepuceTissue.MIDDLE),
    LOOSE(2, "宽松", PrepuceTissue.LOOSE),
    ;

    companion object {
        const val COUNT = 3

        init {
            require(entries.size == COUNT) { "包皮口只有三档：紧／适中／宽松" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "口档序须从零连续" }
        }
    }
}

/**
 * 能否回缩三档。与 804 的 [RetractState] 一一对应：763 的「只到冠」＝804 的「部分回缩」。
 *
 * 这不是把两个档硬凑成一个：804 判的是「退到哪儿」，763 判的是同一条事实的另一种说法，
 * 双射在 [PrepuceCoronaCatalog] 的 init 里校验。谁要在这里加第四档，必须同时改 804。
 */
internal enum class RetractTier(val order: Int, val label: String, val state: RetractState) {
    FULL(0, "可完全回缩", RetractState.FULL),
    TO_CORONA(1, "只到冠", RetractState.PARTIAL),
    NONE(2, "不可回缩", RetractState.NONE),
    ;

    companion object {
        const val COUNT = 3

        init {
            require(entries.size == COUNT) { "回缩只有三档：可完全回缩／只到冠／不可回缩" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "回缩档序须从零连续" }
        }
    }
}

/**
 * 系带形态三档（763 §一）。本仓此前没有系带形态档：804 只把系带列成一个**子区**
 * （[com.example.zhengdao.baopu.state.prepuce.SubRegion.FRENULUM]），669 只给它的相邻与方位，
 * 都没说「短到什么程度算什么」。三档在这里立，档名取 763 原词，不借 804 的子区状态。
 */
internal enum class FrenulumTier(val order: Int, val label: String) {
    NORMAL(0, "正常"),
    SHORT(1, "偏短"),
    PROMINENT(2, "明显"),
    ;

    companion object {
        const val COUNT = 3

        init {
            require(entries.size == COUNT) { "系带只有三档：正常／偏短／明显" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "系带档序须从零连续" }
        }
    }
}

/**
 * 内板露出度三档（763 §一「少露／半露／全露＋色」）。
 *
 * 「露」说的是**内板露在外的比例档**，不是 804 的覆盖位：覆盖位记的是龟头被盖多少，
 * 内板记的是自己露多少。两件事分开记，环切后内板常全露而龟头也全露，那时两档不互相顶替。
 */
internal enum class InnerSkinTier(val order: Int, val label: String) {
    LITTLE(0, "少露"),
    HALF(1, "半露"),
    ALL(2, "全露"),
    ;

    companion object {
        const val COUNT = 3

        init {
            require(entries.size == COUNT) { "内板只有三档：少露／半露／全露" }
            require(entries.map { it.order } == (0 until COUNT).toList()) { "内板档序须从零连续" }
        }
    }
}

/** 环切瘢痕位置三档。三档都用本单 §二的站点名（沟／冠后／系带），不自造解剖名。 */
internal enum class ScarSite(val order: Int, val label: String) {
    IN_SULCUS(0, "沟内"),
    BEHIND_CORONA(1, "冠后"),
    AT_FRENULUM(2, "系带处"),
    ;

    companion object {
        const val COUNT = 3
        fun of(order: Int): ScarSite = entries[order.coerceIn(0, COUNT - 1)]
    }
}

/**
 * 环切状态（763 §一「未环切／环切后：瘢痕位置／系带保留／余量少」）。
 *
 * 用 sealed 而不是「一个布尔＋三个可空字段」：未环切的身子**在类型上就没有瘢痕字段**，
 * 写不出「没环切但瘢痕在沟内」这种自相矛盾；环切后则三项齐备才构造得出来。
 */
internal sealed interface CircState {
    val label: String

    /** 未环切。 */
    data object Intact : CircState {
        override val label: String get() = "未环切"
    }

    /** 环切后：瘢痕位置、系带是否保留、余量是否少，三项都必须给（缺一项不是「少写」，是没记完）。 */
    data class Circumcised(
        val scar: ScarSite,
        val frenulumKept: Boolean,
        val tightMargin: Boolean,
    ) : CircState {
        override val label: String get() = "环切后"
    }
}

/** 冠形三档：台阶明显／中等／平缓。冠是龟头近端的一圈隆起，不是另一层龟头（误写见 S4）。 */
internal enum class CoronaShapeTier(val order: Int, val label: String) {
    RIDGE(0, "台阶明显"),
    MEDIUM(1, "中等"),
    FLAT(2, "平缓"),
    ;

    companion object {
        const val COUNT = 3
        fun of(order: Int): CoronaShapeTier = entries[order.coerceIn(0, COUNT - 1)]
    }
}

/** 沟深三档：深／中／浅。只看凹陷程度，不看宽窄（宽窄归 866 的半径档，不在这里重记）。 */
internal enum class SulcusDepthTier(val order: Int, val label: String) {
    DEEP(0, "深"),
    MID(1, "中"),
    SHALLOW(2, "浅"),
    ;

    companion object {
        const val COUNT = 3
        fun of(order: Int): SulcusDepthTier = entries[order.coerceIn(0, COUNT - 1)]
    }
}

/**
 * 疲软时沟的露出三档：被覆盖／半露／全露。
 *
 * **只记疲软态**：勃起时包皮退下，沟露多少由 810 的两态表去说；把两态塞进一个字段
 * 就会互相顶替（810「五套枚举互不通兑」同一条纪律）。
 */
internal enum class SulcusCoverageTier(val order: Int, val label: String) {
    COVERED(0, "被覆盖"),
    HALF(1, "半露"),
    EXPOSED(2, "全露"),
    ;

    companion object {
        const val COUNT = 3
        fun of(order: Int): SulcusCoverageTier = entries[order.coerceIn(0, COUNT - 1)]
    }
}

/**
 * 结构站序（763 §三「顺序先钉死」）：apex → 龟头体 → corona → sulcus → 颈 → shaft。
 *
 * [zoneRef] 是引用而不是新表：apex／龟头体／柱身指 669 的 `glans`／`shaft`，
 * 冠与沟各指自己的区（669 的 `corona`／`sulcus`，两区永不合并），
 * 颈指 804 的 `GLANS_NECK` 子区——669 十三区里没有单列「颈」，所以这里如实引 804。
 */
internal enum class StructStation(
    val order: Int,
    val label: String,
    val zoneRef: String,
    val refSource: String,
) {
    APEX(0, "尖端", "glans", "669（尖端归龟头，十三区未单列尖端）"),
    GLANS_BODY(1, "龟头体", "glans", "669"),
    CORONA(2, "冠", "corona", "669"),
    SULCUS(3, "沟", "sulcus", "669（冠状沟）"),
    NECK(4, "颈", "glans.neck", "804 子区 GLANS_NECK（669 未单列）"),
    SHAFT(5, "柱身", "shaft", "669"),
    ;

    companion object {
        const val COUNT: Int = 6

        /** 钉死的顺序：判断只认这一份，不认调用方传进来的次序。 */
        val PINNED: List<StructStation> = listOf(APEX, GLANS_BODY, CORONA, SULCUS, NECK, SHAFT)

        init {
            require(PINNED.size == COUNT && PINNED.map { it.order } == (0 until COUNT).toList()) {
                "站序须从零连续，且就是钉死的那六个"
            }
            require(entries.toList() == PINNED) { "声明序必须与钉死序一致" }
        }
    }
}

/**
 * 触发或个体设定（763 两条红判据里的「除非」）。
 *
 * 763 只说了两件事：**触发** 与 **个体设定**。「手法」与「勃起」是 804／810 已经落地的两条
 * 退下机制（804 明说退下是逐步完成、810 有勃起两态），所以并列进来；
 * 不再多分——触发类别越多，红判据的例外口就越大，那正是 S3 要收的口。
 */
internal enum class PrepuceTrigger(val label: String, val basis: String) {
    MANUAL("手法", "804：退下是逐步完成，可手动推"),
    ERECTION("勃起", "810：勃起时包皮退下是状态变化"),
    INDIVIDUAL("个体设定", "763 原文：个体设定"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/**
 * 763 给的默认三件。**只有三件**：覆盖／长度／回缩。
 *
 * 其余七维没有默认值——763 没给，本单就不补：「口多松算默认」「内板露多少算默认」都是
 * 替人认领一具身子（939 的口径：默认不许替人预设）。S2 校验的就是这三件与 763 原文逐字一致。
 */
internal object PrepuceDefaults {

    /** 763 §一判据原文：默认 = 可退至冠后 ＋ 中等长度 ＋ 可完全回缩。 */
    val SEVEN_SIXTY_THREE: List<String> = listOf("退至冠后", "中", "可完全回缩")

    /** 默认覆盖档。 */
    val COVERAGE: CoverageTier = CoverageTier.BEHIND_CORONA

    /** 默认长度档（806 唯一真相）。 */
    val LENGTH: PrepuceLength = PrepuceLength.MIDDLE

    /** 默认回缩档。 */
    val RETRACT: RetractTier = RetractTier.FULL

    /** 三件的档名，按「覆盖／长度／回缩」固定次序。 */
    val TRIPLE: List<String> get() = listOf(COVERAGE.label, LENGTH.label, RETRACT.label)
}
