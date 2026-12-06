// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十二批 · 场景地形：脚踩在什么样的地上，走起来难不难、声音传不传得开。
//
// ⚠ 分名声明（R1）：本包叫 terrain，**不是** topography。
// · state/topography（866 批）是**体表地形**——肩胛骨凸起、锁骨上窝凹陷、胸厚这类
//   人体表面的起伏，量的是「身体表面摸上去什么样」，属于人；
// · 本包 state/terrain 是**场景地形**——平原、丘陵、山地这类脚下的地表，量的是
//   「走在上面什么感觉、声音怎么传」，属于环境。
// 两者是同名不同物的两套东西：一个描人、一个描地。故意用不同名，杜绝 import 串味、
// 杜绝把「肩胛骨」写进地形、把「平原」写进体表。源码门禁扫全仓钉死不混用。
//
// 硬口径：只给档——七档地形不含坡度、海拔、高度、角度任何数值；两影响也只给档名。
// 1195 修正 · 地形只给基础倾向（倾向 ≠ 结论）：通行／传声两档是「通常」倾向，
// 不单独决定传声或通行，需由天气/植被/建筑/路面/空间结构修正。
// 理由：山地未必阻隔（山谷回声）· 街巷取决于建筑排列/宽度/墙面 ·
// 水田取决于水深/泥质/田埂/季节 · 室内取决于房间/家具。
// 七档与两个影响字段原样保留，不新增物理声学模型；展开说明见 docs/物候与地形口径-1195.md。
// 顶层声明全 internal ⇒ 公开面零变化（硬规七免登记）。
package com.example.zhengdao.baopu.state.terrain

/** 本单唯一来源口径。 */
internal const val TERRAIN_SOURCE: String =
    "派工单-2026-12-06-第一千一百四十二批（通用季节维＋场景地形）＋本项目工程假设"

/** 口径成形日。 */
internal const val TERRAIN_AS_OF: String = "2026-12-06"

/** 通行档三档：这一带地表走起来是什么感觉。只给档，不给距离／时间／坡度。 */
internal enum class PassageGrade(val label: String) {
    EASY("好走"),
    HARD("难走"),
    DETOUR("需绕行"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 传声档三档：声音在这一带地表怎么传。只给档，不给分贝／距离衰减数值。 */
internal enum class SoundGrade(val label: String) {
    OPEN("开阔"),
    BLOCKED("阻隔"),
    ECHO("回声"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/**
 * 场景地形七档。每档自带两个影响：[passage] 通行档 ＋ [sound] 传声档，
 * 两影响直接挂在枚举上＝唯一真相， nowhere else 抄第二份。
 *
 * 1195 口径：两档只给**基础倾向**，倾向 ≠ 结论；地形不单独决定通行或传声，
 * 需由天气/植被/建筑/路面/空间结构修正（山谷回声、街巷排列、水田水深、室内家具等）。
 * 修正因素只写在注释与 docs/物候与地形口径-1195.md，不改变七档取值与两影响字段。
 *
 * 档位映射是本项目工程假设的基础倾向（非地理测量、非结论）：
 * · 平原——好走＋开阔；丘陵——难走＋开阔；山地——难走＋阻隔；
 * · 河谷——需绕行＋回声；水田——难走＋开阔；
 * · 城镇街巷——好走＋回声；室内——好走＋阻隔。
 */
internal enum class Terrain(
    val label: String,
    val passage: PassageGrade,
    val sound: SoundGrade,
) {
    PLAIN("平原", PassageGrade.EASY, SoundGrade.OPEN),
    HILL("丘陵", PassageGrade.HARD, SoundGrade.OPEN),
    MOUNTAIN("山地", PassageGrade.HARD, SoundGrade.BLOCKED),
    RIVER_VALLEY("河谷", PassageGrade.DETOUR, SoundGrade.ECHO),
    PADDY("水田", PassageGrade.HARD, SoundGrade.OPEN),
    TOWN_ALLEY("城镇街巷", PassageGrade.EASY, SoundGrade.ECHO),
    INDOOR("室内", PassageGrade.EASY, SoundGrade.BLOCKED),
    ;

    companion object {
        const val COUNT: Int = 7
    }
}
