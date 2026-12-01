// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百零七批 · 体型部位第二批（臀/背/肩/颈/手/足/体毛）：档位闭集。
//
// 为什么这一批：`805` 已给胸/乳/喉/腹/二头/大腿/小腿八部位，第二批七部位补上
// 上半身轮廓与四肢末端。七部位一律**左右分开**（每部位 LEFT+RIGHT 各一笔），
// 一律**姿态相关**（站/坐/卧下可见度不同，姿态名引 `830` 但一字不改 830），
// 一律**与体脂肌肉一致**（体脂高却线条极明显 ⇒ 红，档对档对齐 `815` 五维）。
//
// 边界（写死，机器可判）：
// · 不改 815/830/848/866 任何一行——本包只给自己的档，不 import 它们的类型；
// · 不与阶段/性别刻板印象挂钩——本包没有年龄档、没有性别档，只有体脂/肌量只读端口；
// · 体毛默认中性，不推能力/性格（`935` 同款禁令）。
//
// 顶层声明全部 `internal` ⇒ 公开面零变化（硬规七 W7 无需登记）。
package com.example.zhengdao.baopu.state.bodyparts

/** 本单唯一来源口径。对外每条结论都引用它。 */
internal const val B2_SOURCE: String =
    "派工单-2026-12-01-第八百零七批（体型部位第二批）＋本项目工程假设"

/** 口径成形日。 */
internal const val B2_AS_OF: String = "2026-12-01"

/** 第二批七部位。声明序即交付报告的七部位表序。 */
internal enum class B2Part(val label: String) {
    GLUTE("臀"),
    BACK("背"),
    SHOULDER("肩"),
    NECK("颈"),
    HAND("手"),
    FOOT("足"),
    HAIR("体毛"),
    ;

    companion object {
        /** 规模锁：七部位，多一少一都得改表与测试计数。 */
        const val COUNT: Int = 7
    }
}

/**
 * 侧别。第二批七部位**没有中轴部位**：每一个都左右各记一笔。
 * 不复用 805 的 [Side]（那里有 MIDLINE），这里只有 LEFT/RIGHT——
 * 「一个值代表两侧」在类型上就造不出来（S2）。
 */
internal enum class B2Side(val label: String) {
    LEFT("左"),
    RIGHT("右"),
    ;

    companion object {
        const val COUNT: Int = 2
        val ALL: List<B2Side> = entries.toList()
    }
}

/** 四档档序（0..3）。档名由 [B2Catalog] 按部位给，本枚举只管序，不写死任何一个词。 */
internal enum class B2Level(val level: Int) {
    L0(0),
    L1(1),
    L2(2),
    L3(3),
    ;

    companion object {
        const val COUNT: Int = 4

        fun of(level: Int): B2Level = entries[level.coerceIn(0, COUNT - 1)]
    }
}

/**
 * 姿态。站/坐/卧三名引 `830` 的姿态投影口径，本包**只记姿态名**，
 * 不投影、不光照、不碰 830 任何文件。
 */
internal enum class B2Posture(val label: String) {
    STAND("站"),
    SIT("坐"),
    LIE("卧"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 可见度四档。JUDGE 只看「有没有随姿态变」，不把档换成百分比。 */
internal enum class B2Visibility(val level: Int, val label: String) {
    HIDDEN(0, "不可见"),
    FAINT(1, "隐约"),
    CLEAR(2, "可见"),
    PROMINENT(3, "显著"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 体脂四档。**不是本包产出的读数**：由装配层从 `815` 的 bodyFatTier 档对档传入
 * （低/中/高/很高 与 815 同名同序）。本包不 import 815、不读 815 源码。
 */
internal enum class B2FatTier(val level: Int, val label: String) {
    LOW(0, "低"),
    MID(1, "中"),
    HIGH(2, "高"),
    VERY_HIGH(3, "很高"),
    ;

    /** 体脂高＝高/很高两档（S4 的红前提）。 */
    val high: Boolean get() = level >= HIGH.level

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 肌量三档。由装配层从 `815` 的 muscleTier 档对档传入（少/中/多）。
 * 只看现状，与「是否练过」无关——这是 815 的原口径，本包不改。
 */
internal enum class B2MuscleTier(val level: Int, val label: String) {
    SCANT(0, "少"),
    MID(1, "中"),
    AMPLE(2, "多"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 三态判定。全包只有这三个词，与 805/815 同一套。 */
internal enum class B2Verdict(val label: String) {
    PASS("过"),
    WARN("须核"),
    RED("红"),
}
