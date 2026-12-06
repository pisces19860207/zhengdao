// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十二批 · 地形目录表：七档齐、每档两影响齐，构造期锁死。
// 目录只读枚举（唯一真相），不另抄档名；漏一档、少一影响、档名重复即起不来。
// 1195 口径：这里只给基础倾向，不是通行／传声结论；需由天气/植被/建筑/路面/空间结构修正，
// 展开说明见 docs/物候与地形口径-1195.md。七档与两影响原样保留，不新增物理声学模型。
package com.example.zhengdao.baopu.state.terrain

/** 地形目录表。 */
internal object TerrainCatalog {

    /** 七档，顺序＝声明序。 */
    val ALL: List<Terrain> = Terrain.entries

    init {
        require(ALL.size == Terrain.COUNT) { "场景地形恰好七档" }
        require(ALL.map { it.label }.toSet().size == ALL.size) { "地形档名不许重复" }
        require(ALL.all { it.passage.label.isNotBlank() }) { "每档必须给通行档" }
        require(ALL.all { it.sound.label.isNotBlank() }) { "每档必须给传声档" }
        // 三档通行、三档传声都要在表里用上，免得 Suffering 档成了摆设。
        require(PassageGrade.entries.all { g -> ALL.any { it.passage == g } }) {
            "通行三档每档都要有地形用到"
        }
        require(SoundGrade.entries.all { g -> ALL.any { it.sound == g } }) {
            "传声三档每档都要有地形用到"
        }
    }

    /** 一档的档位行：地形→通行／传声。唯一出口，机器可比对。 */
    fun line(t: Terrain): String = t.label + "：" + t.passage.label + "／" + t.sound.label

    /** 七档全部档位行，顺序固定、逐字可回放。 */
    fun allLines(): List<String> = ALL.map(::line)
}
