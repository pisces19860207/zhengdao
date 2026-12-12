// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百六十八批 · 追加（承 1260）：state=null 时 UI 要能说出**哪几个区**缺色值，
// 而不是一句「数据不完整」就打发人（F4 红的就是这种）。
//
// 三条硬口径在这里的落点：
//   · UI 不自己算 —— 13 区中文名从 669 真源 docs/facts/anatomy-zones.json 现读
//     （AnatomyZones.load，唯一加载口），本文件**不复制第二份区表、不写死区名**；
//   · 缺失集合 = 真源 13 区 − 卡上已填 zoneId，按真源声明序输出，两次读逐字同；
//   · 两道门的话术固定：「卡＝设定，身子＝660」，卡填齐色值只是第一道门，660 的
//     SpecGuard 收货才是第二道门——缺色值时 660 拒收，不补默认色。
//
// 本文件不读卡、不写卡：调用方把「卡上已填的 zoneId 集合」传进来，读卡走 1250 的门面。
//
// 1326：产品路径改走 [ZoneDeficiency.explainOrUnavailable]——先问 facts 供给相位，
// 冷启抢跑时给 UNAVAILABLE（不是「缺文件」，也不抛）；直读版 explain 只留给已就绪的调用方。
package com.example.zhengdao.baopu.state.cardsetup

import com.example.zhengdao.baopu.body.AnatomyZone
import com.example.zhengdao.baopu.body.AnatomyZones
import java.io.File

internal object ZoneDeficiency {

    /** 两道门固定话术——R6 逐字核；不许缩成「数据不完整」。 */
    const val TWO_GATES: String = "卡＝设定，身子＝660；两道门：卡填齐 13 区色值，660 SpecGuard 收货才算有身子"

    /** 下一步固定两臂——补齐，或明确不填走无肤色数据。 */
    const val NEXT_STEP: String = "下一步：补齐所缺区的色值（hex/来源/日期），或明确不填——不填就按「无肤色数据」走，不出身子状态"

    /** 「数据不完整」这句禁止单独出现（F4）：它没点名任何 zoneId。 */
    const val VAGUE: String = "数据不完整"

    /**
     * 算 state=null 的降级说明。
     *
     * [presentIds] 是卡上已经填了色值的 zoneId（从 draft 的 skinSurface.zoneColors 取）；
     * 真源 13 区从 [root] 下的 anatomy-zones.json 现读——区名和区数都不在这里写死，
     * 真源增删区时这里自动跟着变（代价：读盘失败要显式报错，不许降级成空表）。
     *
     * **直读版**：调用方已确认该工作根供给就绪（用例夹具就是这样）；产品路径走 [explainOrUnavailable]。
     */
    fun explain(root: File, presentIds: Set<String>): NullStateExplain =
        explainOf(AnatomyZones.load(root), presentIds)

    /** 产品路径的三态：UNAVAILABLE（没供给完）与 MISSING（真缺/真坏）分开说，且都不抛。 */
    sealed class Explain {
        data class Ready(val explain: NullStateExplain) : Explain()
        data class Unavailable(val reason: String) : Explain()
        data class Missing(val detail: String) : Explain()
    }

    /**
     * 第一千三百二十六批 · 界面唯一入口：**先问就绪相位，再谈文件**。
     * 冷启抢跑时 install 还在后台 ⇒ 这里给 Unavailable（「还没准备好」），不许崩、不许说「缺文件」。
     */
    fun explainOrUnavailable(root: File, presentIds: Set<String>): Explain =
        when (val read = com.example.zhengdao.baopu.facts.FactsGate.zones(root)) {
            is com.example.zhengdao.baopu.facts.FactsGate.ZonesRead.Ready ->
                Explain.Ready(explainOf(read.zones, presentIds))
            is com.example.zhengdao.baopu.facts.FactsGate.ZonesRead.Unavailable -> Explain.Unavailable(read.reason)
            is com.example.zhengdao.baopu.facts.FactsGate.ZonesRead.Missing -> Explain.Missing(read.detail)
        }

    /** 纯函数：给一组已解析的区算说明（供直读版与三态版共用一份口径）。 */
    private fun explainOf(zones: List<AnatomyZone>, presentIds: Set<String>): NullStateExplain {
        val allIds = zones.map { it.zoneId }
        val cnById = zones.associate { it.zoneId to it.name }
        // 卡上填了真源之外的键（悬空键）也算「缺区」的对面：它到 660 会被判键悬空，
        // 但本说明只负责点名「缺哪几区」，悬空键由 SpecGuard 自己说，这里不越权。
        val missing = allIds.filter { it !in presentIds }
        return NullStateExplain(
            presentZones = allIds.filter { it in presentIds },
            missingZoneIds = missing,
            missingCn = missing.map { cnById.getValue(it) },
            twoGates = TWO_GATES,
            nextStep = NEXT_STEP,
        )
    }

    /**
     * 纯函数版：吃真源解析出的 (zoneId → 中文名) 与卡上已填 id，便于测试喂负例
     * （如「只说数据不完整」的坏说明）而不碰磁盘。
     */
    fun fromNames(names: LinkedHashMap<String, String>, presentIds: Set<String>): NullStateExplain {
        val missing = names.keys.filter { it !in presentIds }
        return NullStateExplain(
            presentZones = names.keys.filter { it in presentIds }.toList(),
            missingZoneIds = missing.toList(),
            missingCn = missing.map { names.getValue(it) },
            twoGates = TWO_GATES,
            nextStep = NEXT_STEP,
        )
    }
}
