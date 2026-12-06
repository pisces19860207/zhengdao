// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十二批 · 物候锚：四季各挂一条看得见的农事锚，只给档不给日期。
// 第一千一百九十五批 · 口径修正（复审 1142）：四条锚降级为「示例锚」，不是全国统一物候。
//
// 为什么要锚：光有「春／夏／秋／冬」四个字仍然空——写到场景里没人知道春是什么样。
// 每条锚给一件四时都认得出来的事（春耕／双抢／秋收／冬闲），把抽象季节钉到现象上。
// 1195 修正：「双抢」是南方稻区双季稻的农事制度，北方旱作／牧区另有节奏；
// 地区（南稻/北旱/牧区/其他）·作物两列与地区替换表见 docs/物候与地形口径-1195.md。
// 本枚举只保留四季各一条的档位标签，不把某地区物候当成全国事实。
// 硬口径：只给档——锚只有「季＋农事名」，不写节气日期、不写几月几号、不写温度；
// 一条锚对应一季，四季恰好各一条，构造期锁死。
package com.example.zhengdao.baopu.state.season

/**
 * 物候示例锚四条：春耕／双抢／秋收／冬闲。一季一条，四档闭集。
 * 四条都是示例，不是全国统一的物候事实；地区（南稻/北旱/牧区/其他）·作物两列
 * 与同季换锚例子见 docs/物候与地形口径-1195.md，此处不新增枚举字段。
 * [season] 指向共享的 [Season]（同一概念一处定义，此处只引用，不复制）。
 */
internal enum class PhenologyAnchor(val label: String, val season: Season) {
    SPRING_PLOW("春耕", Season.SPRING), // 示例：南稻早稻整田育秧
    SUMMER_DOUBLE("双抢", Season.SUMMER), // 示例：南稻早稻＋晚稻抢收抢种；北旱无此制度
    AUTUMN_HARVEST("秋收", Season.AUTUMN), // 示例：北旱玉米／大豆秋收
    WINTER_IDLE("冬闲", Season.WINTER), // 示例：牧区牲畜越冬
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 物候目录表。唯一真相：季→锚，构造期校验四季各一条、不重不漏。 */
internal object PhenologyCatalog {

    /** 季→锚映射（表驱动，顺序＝季声明序）。 */
    val BY_SEASON: Map<Season, PhenologyAnchor> =
        Season.entries.associateWith { season ->
            PhenologyAnchor.entries.first { it.season == season }
        }

    init {
        require(BY_SEASON.size == Season.COUNT) { "物候锚须四季各一条，不重不漏" }
        require(PhenologyAnchor.entries.size == PhenologyAnchor.COUNT) { "物候锚恰好四条" }
        require(PhenologyAnchor.entries.map { it.season }.toSet() == Season.entries.toSet()) {
            "物候锚引用了重复的季，或漏了一季"
        }
    }

    /** 某季的物候锚（唯一出口）。 */
    fun anchorOf(season: Season): PhenologyAnchor = BY_SEASON.getValue(season)

    /** 一季一锚的档位行：季名＋锚名，机器可比对、无日期。 */
    fun line(season: Season): String = season.label + "→" + anchorOf(season).label

    /** 四季全部档位行，顺序固定、逐字可回放。 */
    fun allLines(): List<String> = Season.entries.map(::line)
}
