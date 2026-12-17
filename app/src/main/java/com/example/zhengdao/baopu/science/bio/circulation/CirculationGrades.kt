// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千三百七十八批 · 血流动力学 v0（勃起：流入 / 回流 / 内压）· 档位闭集。
//
// 全档位、零数值：label 只有中文档名，level 只表先后，不是物理量，也不出门。
// 这里只定义机制链上的四格档：
//   动脉流入档（输入）→ 白膜下静脉回流受阻档 → 海绵体内压档 → 机制硬度档（输出）。
// 机制硬度档的档名与 810 的 EHS 0..3 对齐（疲软／稍硬／可插入／坚挺），
// 但类型是机制层自己的枚举，**不 import 810、不写 810 的账、不替代 810 的判定**。
// EHS4「极硬」属刚性勃起期（球海绵体肌压迫，内压可达数百 mmHg），v0 单条链不含，故不给该档。
package com.example.zhengdao.baopu.science.bio.circulation

/** 输入档：海绵体动脉流入驱动（0 静息 … 3 显著增）。给档不给流速。 */
internal enum class ArterialInflowTier(val label: String, val level: Int) {
    BASAL("静息", 0),
    SLIGHT("略增", 1),
    CLEAR("明显增", 2),
    STRONG("显著增", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "动脉流入档必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) {
                "动脉流入档序必须 0..$LAST 连续"
            }
        }

        /** 越界即抛，不静默夹取。 */
        fun of(level: Int): ArterialInflowTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("动脉流入档序越界：$level（只有 0..$LAST）")
    }
}

/** 中间档：白膜下静脉回流受阻（0 无受阻 … 3 重度受阻）。由机制内部算出，不是外部直接给。 */
internal enum class VenousObstructionTier(val label: String, val level: Int) {
    NONE("无受阻", 0),
    MILD("轻度受阻", 1),
    MODERATE("中度受阻", 2),
    SEVERE("重度受阻", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "静脉回流受阻档必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) {
                "静脉回流受阻档序必须 0..$LAST 连续"
            }
        }

        fun of(level: Int): VenousObstructionTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("静脉回流受阻档序越界：$level（只有 0..$LAST）")
    }
}

/** 中间档：海绵体内压（0 低 … 3 充盈）。只给档；具体血压数值留机制内部，不出门。 */
internal enum class IntracavernosalPressureTier(val label: String, val level: Int) {
    LOW("低", 0),
    MID("中", 1),
    HIGH("高", 2),
    FULL("充盈", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "海绵体内压档必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) {
                "海绵体内压档序必须 0..$LAST 连续"
            }
        }

        fun of(level: Int): IntracavernosalPressureTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("海绵体内压档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * 输出档：机制算出的硬度档（0 疲软 … 3 坚挺）。
 *
 * 只作机制输入／读数，不是 810 的 `HardnessTier` 判定：
 * 810 判 EHS 照旧走它自己的五行表，本档不写 PENILE_EHS、不改 810 的任何档。
 */
internal enum class MechanismHardnessTier(val label: String, val level: Int) {
    FLACCID("疲软", 0),
    SLIGHT("稍硬", 1),
    INSERTABLE("可插入", 2),
    FIRM("坚挺", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "机制硬度档必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) {
                "机制硬度档序必须 0..$LAST 连续"
            }
        }

        fun of(level: Int): MechanismHardnessTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("机制硬度档序越界：$level（只有 0..$LAST）")
    }
}