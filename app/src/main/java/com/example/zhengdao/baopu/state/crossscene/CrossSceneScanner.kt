// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百四十六批 · 本场读数扫描：把「本场状态/正文」读成逐项信号。
//
// 只认写明的词与显式标记，不做语义推断：
//   · 伤/痕：正文写明「伤痕全无／伤口不见了」等才算出 Gone；写明「还在／渗血」等算 Seen；
//   · 体力/汗/清洁：按负担档 0（基线）到 3（最重）的固定词表读档；读不出档就不猜；
//   · 未完成动作：写明「像没发生过／忘了那半句」算 Dropped；写明「把话说完／已放弃」算 Closed。
// 显式标记优先于正文扫描（同一项有标记就以标记为准）。
package com.example.zhengdao.baopu.state.crossscene

import com.example.zhengdao.baopu.state.carryover.ResidueItem

/** 一项的本场信号。level 只对体力/汗/清洁有意义：0＝基线，3＝最重。 */
internal sealed interface SceneSignal {
    val item: ResidueItem
    val text: String

    data class Seen(override val item: ResidueItem, override val text: String, val level: Int? = null) : SceneSignal

    data class Gone(override val item: ResidueItem, override val text: String) : SceneSignal

    data class Dropped(override val item: ResidueItem, override val text: String) : SceneSignal

    data class Closed(override val item: ResidueItem, override val text: String) : SceneSignal
}

internal object CrossSceneScanner {

    /** 痕迹消失/仍在的正文词表。 */
    private val injuryGone = listOf(
        "伤痕全无", "伤痕没了", "伤口不见了", "毫无痕迹", "没有伤痕", "一道痕也没有",
        "抓痕消失", "光洁如初", "完好如初", "皮肤光洁", "痕迹全无",
    )
    private val injurySeen = listOf(
        "还在渗血", "渗着血", "抓痕还在", "伤口还在", "淤青还在", "血痕还在", "伤痕还在",
        "结着痂", "结了痂", "红痕还在", "抓痕",
    )

    /** 未完成动作的正文词表。顺序：明写了结 → 当没发生 → 仍挂着。 */
    private val unfinishedClosed = listOf("把话说完", "补说完了", "已经做完", "已经放弃", "明写已放弃", "了结了")
    private val unfinishedDropped = listOf(
        "像没发生过", "当作没发生过", "当没发生过", "像什么都没发生", "仿佛没发生过",
        "忘在脑后", "忘了那半句", "忘了那句话", "像从未发生", "直接翻篇",
    )
    private val unfinishedSeen = listOf("话还没说完", "没说完的话", "仍挂着", "仍未了结")

    /** 体力/汗/清洁的负担档词表：0 基线 → 3 最重。同一项内先命中先算。 */
    private val burdenWords: Map<ResidueItem, List<Pair<String, Int>>> = mapOf(
        ResidueItem.STAMINA to listOf(
            "神清气爽" to 0, "精神抖擞" to 0, "精力充沛" to 0, "体力充沛" to 0, "气息平稳" to 0,
            "毫不疲惫" to 0, "一点都不累" to 0, "不累" to 0, "面色如常" to 0,
            "略累" to 1, "有些累" to 1, "微喘" to 1, "气息稍乱" to 1,
            "很累" to 2, "疲惫" to 2, "腿发沉" to 2, "腿发软" to 2, "气喘吁吁" to 2, "汗还没落" to 2,
            "虚脱" to 3, "透支" to 3, "瘫软" to 3, "站不起来" to 3,
        ),
        ResidueItem.SWEAT to listOf(
            "干爽" to 0, "无汗" to 0, "没有汗" to 0, "没汗" to 0, "一点汗也没有" to 0,
            "汗已干" to 0, "汗干了" to 0, "不出汗" to 0,
            "微汗" to 1, "薄汗" to 1, "额头见汗" to 1,
            "湿了一片" to 2, "汗湿" to 2, "有汗" to 2, "冒汗" to 2, "出汗了" to 2, "汗迹" to 2,
            "大汗淋漓" to 3, "湿透" to 3, "满身汗" to 3, "汗如雨下" to 3, "浑身是汗" to 3,
        ),
        ResidueItem.CLEANLINESS to listOf(
            "一尘不染" to 0, "洗得干干净净" to 0, "洗过澡" to 0, "刚洗过" to 0, "洁净" to 0, "清爽干净" to 0,
            "整洁" to 1, "干净" to 1, "清爽" to 1,
            "一整天没洗" to 2, "没洗" to 2, "脏" to 2, "邋遢" to 2, "污渍" to 2, "狼狈" to 2,
            "满身泥污" to 3, "污秽不堪" to 3, "一身泥" to 3, "泥浆" to 3,
        ),
    )

    private val levelItems: Set<ResidueItem> = setOf(
        ResidueItem.STAMINA, ResidueItem.SWEAT, ResidueItem.CLEANLINESS,
    )

    /**
     * 把本场输入读成「项 → 信号」。同一项显式标记优先；没有标记才扫正文。
     * 正文和标记都空 ⇒ 返回空表（没有数据就不猜）。
     */
    fun scan(scene: SceneInput): Map<ResidueItem, SceneSignal> {
        if (scene.text.isBlank() && scene.marks.isEmpty()) return emptyMap()
        val out = LinkedHashMap<ResidueItem, SceneSignal>()
        scene.marks.forEach { out[it.item] = fromMark(it) }
        for (item in listOf(
            ResidueItem.INJURY, ResidueItem.STAMINA, ResidueItem.SWEAT,
            ResidueItem.CLEANLINESS, ResidueItem.UNFINISHED,
        )) {
            if (item in out) continue
            scanText(item, scene.text)?.let { out[item] = it }
        }
        return out
    }

    /** 从原话里读负担档；读不出返回 null（不猜）。 */
    fun levelOf(item: ResidueItem, text: String): Int? {
        val words = burdenWords[item] ?: return null
        return words.firstOrNull { it.first in text }?.second
    }

    private fun fromMark(mark: SceneMark): SceneSignal = when (mark.kind) {
        MarkKind.SEEN -> SceneSignal.Seen(mark.item, mark.text, levelIfKnown(mark.item, mark.text))
        MarkKind.GONE -> SceneSignal.Gone(mark.item, mark.text)
        MarkKind.DROPPED -> SceneSignal.Dropped(mark.item, mark.text)
        MarkKind.CLOSED -> SceneSignal.Closed(mark.item, mark.text)
    }

    private fun levelIfKnown(item: ResidueItem, text: String): Int? =
        if (item in levelItems) levelOf(item, text) else null

    private fun scanText(item: ResidueItem, text: String): SceneSignal? {
        if (text.isBlank()) return null
        return when (item) {
            ResidueItem.INJURY -> scanInjury(text)
            ResidueItem.UNFINISHED -> scanUnfinished(text)
            in levelItems -> levelOf(item, text)?.let { SceneSignal.Seen(item, phraseOf(item, text), it) }
            else -> null
        }
    }

    private fun scanInjury(text: String): SceneSignal? {
        injuryGone.firstOrNull { it in text }?.let { return SceneSignal.Gone(ResidueItem.INJURY, it) }
        injurySeen.firstOrNull { it in text }?.let { return SceneSignal.Seen(ResidueItem.INJURY, it) }
        return null
    }

    private fun scanUnfinished(text: String): SceneSignal? {
        unfinishedClosed.firstOrNull { it in text }?.let { return SceneSignal.Closed(ResidueItem.UNFINISHED, it) }
        unfinishedDropped.firstOrNull { it in text }?.let { return SceneSignal.Dropped(ResidueItem.UNFINISHED, it) }
        unfinishedSeen.firstOrNull { it in text }?.let { return SceneSignal.Seen(ResidueItem.UNFINISHED, it) }
        return null
    }

    private fun phraseOf(item: ResidueItem, text: String): String =
        burdenWords[item]?.firstOrNull { it.first in text }?.first ?: text
}