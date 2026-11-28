// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第九百二十五批 · 唯一真相表：三档怎么由驱动档落出来，全在这张表里。
//
// 表驱动而不是散在 if 里：① 身高浮动取「站立档、负重档两者较高」；
// ② 体重浮动取「进食/饮水上抬、出汗/排尿下拉」的净增量封顶到 0–2；
// ③ 浮肿取站立档与部位的交集，部位只有小腿/踝/手指。
// 表的规模写在常量里，构造时 require 全覆盖——加一维不改表就起不来。
package com.example.zhengdao.baopu.state.bodyparts

/** 三张表的规模锁。改档必须同时改表与这里的数，否则 init 抛。 */
private const val STATURE_CELLS: Int = 3 * 3
private const val WEIGHT_EVENTS: Int = DiurnalEvent.COUNT
private const val SWELLING_CELLS: Int = 3 * SwellingSite.COUNT

object DiurnalCatalog {

    /**
     * 身高浮动表 3×3：行=站立档，列=负重档。
     * 规则是「两者取较高」：久站或负重任一明显，当天身高档就抬一档；都到顶才明显低。
     * 这不是物理量测，只是档位合成。
     */
    private val STATURE_TABLE: List<List<StatureShift>> = listOf(
        listOf(StatureShift.NONE, StatureShift.NONE, StatureShift.SLIGHT),
        listOf(StatureShift.NONE, StatureShift.SLIGHT, StatureShift.MARKED),
        listOf(StatureShift.SLIGHT, StatureShift.MARKED, StatureShift.MARKED),
    )

    /**
     * 体重事件增量表：进食/饮水 +1，出汗/排尿 -1，休息/睡眠 0（它们不改体重，只改回落）。
     * 用档位增量，不写任何重量单位。
     */
    private val WEIGHT_DELTA: Map<DiurnalEvent, Int> = mapOf(
        DiurnalEvent.MEAL to 1,
        DiurnalEvent.DRINK to 1,
        DiurnalEvent.SWEAT to -1,
        DiurnalEvent.URINATE to -1,
        DiurnalEvent.REST to 0,
        DiurnalEvent.SLEEP to 0,
    )

    /**
     * 浮肿表 3 部位 × 3 站立档。
     * 手指最轻（站立很久才略肿），踝居中，小腿最显著。零档一律「无」。
     */
    private val SWELLING_TABLE: Map<SwellingSite, List<SwellingTier>> = mapOf(
        SwellingSite.CALF to listOf(
            SwellingTier.NONE, SwellingTier.SLIGHT, SwellingTier.MARKED,
        ),
        SwellingSite.ANKLE to listOf(
            SwellingTier.NONE, SwellingTier.SLIGHT, SwellingTier.MARKED,
        ),
        SwellingSite.FINGER to listOf(
            SwellingTier.NONE, SwellingTier.NONE, SwellingTier.SLIGHT,
        ),
    )

    init {
        require(STATURE_TABLE.size == 3 && STATURE_TABLE.all { it.size == 3 }) { STATURE_TABLE_REJECT }
        require(STATURE_TABLE.sumOf { it.size } == STATURE_CELLS) { STATURE_TABLE_REJECT }
        require(WEIGHT_DELTA.size == WEIGHT_EVENTS && DiurnalEvent.entries.all { it in WEIGHT_DELTA }) {
            WEIGHT_TABLE_REJECT
        }
        require(SWELLING_TABLE.size == SwellingSite.COUNT &&
            SwellingSite.entries.all { site -> SWELLING_TABLE[site]?.size == 3 }) {
            SWELLING_TABLE_REJECT
        }
        require(SWELLING_TABLE.values.sumOf { it.size } == SWELLING_CELLS) { SWELLING_TABLE_REJECT }
    }

    const val STATURE_TABLE_REJECT: String = "身高浮动表必须 3×3 全覆盖，缺格就起不来"
    const val WEIGHT_TABLE_REJECT: String = "体重事件表必须覆盖六类事件，缺一类就起不来"
    const val SWELLING_TABLE_REJECT: String = "浮肿表必须覆盖三部位×三站立档，缺格就起不来"

    /** 身高档：站立档与负重档合成。输入超界按最近档夹取。 */
    fun statureOf(standing: StandingBand, load: LoadBand): StatureShift {
        val row = STATURE_TABLE[standing.level.coerceIn(0, StandingBand.LAST)]
        return row[load.level.coerceIn(0, LoadBand.LAST)]
    }

    /**
     * 体重档：把事件流折成净增量，再封到 0–2。
     * 起点是晨起基线「无」；净增量为负也停在「无」，不另造「减轻」档（本单只记增）。
     */
    fun weightOf(events: List<DiurnalEvent>): WeightShift {
        val net = events.sumOf { WEIGHT_DELTA[it] ?: 0 }
        return WeightShift.of(net)
    }

    /** 浮肿档：部位闭集与站立档交集。部位超界在构造期就被类型挡住。 */
    fun swellingOf(site: SwellingSite, standing: StandingBand): SwellingTier {
        val row = SWELLING_TABLE.getValue(site)
        return row[standing.level.coerceIn(0, StandingBand.LAST)]
    }
}
