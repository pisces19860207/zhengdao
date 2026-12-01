// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第七百四十二批 · 孔位约束：三参数档位与站位可达表。
// 三参数（孔心高度／内径／壁厚）各三档，只出档不出量：本包不出现厘米、坐标、浮点。
// 站位集合直接复用 741 的 Stance，宽度需求直接读 741 的 StanceTable——不新造姿态。
package com.example.zhengdao.baopu.state.geometry.applied

import com.example.zhengdao.baopu.state.containment.Grade
import com.example.zhengdao.baopu.state.containment.Stance
import com.example.zhengdao.baopu.state.containment.StanceTable

/** 孔心高度档：低／中／高。ordinal 是「第几档」，不是长度。 */
internal enum class CenterHeightTier(val label: String) {
    LOW("低"),
    MID("中"),
    HIGH("高"),
}

/** 孔内径档：小／中／大。 */
internal enum class ApertureTier(val label: String) {
    SMALL("小"),
    MEDIUM("中"),
    LARGE("大"),
}

/**
 * 壁厚档：薄／中／厚。
 *
 * [erosion] 是厚墙对**有效通道**的侵蚀档数：薄壁不侵蚀，中壁吃掉一档，厚壁吃掉两档。
 * 这一列不是注释、不是前提文案——它直接进通过判定（见 [effectiveDiameter]）。
 * 989 的坑就是「参数收了不用」，本档位把「用」写进字段本身。
 */
internal enum class WallTier(val label: String, val erosion: Int) {
    THIN("薄", 0),
    MEDIUM("中", 1),
    THICK("厚", 2),
}

/**
 * 站位 → 可达孔心高度：复用 741 的四档站位，只加「这一档够多高」一列。
 *
 * 与 741 StanceTable 的分工：那边记「站位需要多大空间」（需求），这边记「站位够到多高的孔」
 * （能力）。两列互不替代——跪姿需求小（741 判 SMALL），能力也只够低孔；站姿需求中，
 * 能力够高孔。集合与次序取自 StanceTable.stances()，不在这里另写一份。
 */
internal val STANCE_REACH_HEIGHT: Map<Stance, CenterHeightTier> = linkedMapOf(
    Stance.STAND_FRONT to CenterHeightTier.HIGH,
    Stance.SIDLE to CenterHeightTier.MID,
    Stance.KNEEL to CenterHeightTier.LOW,
    Stance.PRONE to CenterHeightTier.LOW,
).also { table ->
    require(table.keys == StanceTable.stances().toSet()) {
        "四档站位必须各有可达孔心高度，缺：${StanceTable.stances() - table.keys}"
    }
}

/** 741 的空间档序：只借 ordinal 做比较，不把两套档位类型混为一谈。 */
internal fun containmentOrdinal(grade: Grade): Int = grade.ordinal
