// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十五批 · 余量层档位闭集（维度名即接口，档数冻结，源码门禁逐条钉住）。
//
// 病根：时间与速率都有了，但缺「上一场结束时的余量」这一层。于是三种穿帮反复出现——
//   上一场刚结束、下一场立刻神清气爽；睡了一夜仍满身汗；跨章伤口没了。
// 本包只补这一层，不做跨场矛盾自动检测（那是另一单）。
//
// 三条铁律：
//   ① 余量是「落下来的事实」，不是拿速率重算出来的推定值；
//   ② 缺就 absent（写清理由），不许拿基线顶上；
//   ③ 不覆盖已定值：下游已经定死的值，跳跃只能绕开它，不能改它。
package com.example.zhengdao.baopu.state.carryover

/** 耐久类型。四档跳跃「变不变」的差别，全部由它派生，不再逐档手写特例。 */
internal enum class Durability(val label: String, val basisRequired: Boolean) {
    CONSUMABLE("消耗型（用掉就减，歇了就回）", false),
    TRACE("痕迹型（按愈合时长留存）", true),
    PROPERTY("物品型（可更换，换过就不是同一件）", false),
    VITAL("体征型（回基线，不归零）", false),
    SOFT("情绪型（渐冷，不会一次归零）", false),
    SPATIAL("空间型（随人移动）", false),
    MARKER("刻度型（只前进，不消失）", false),
    PENDING("挂起型（不许自动了结）", false),
    ;

    companion object {
        const val COUNT: Int = 8
    }
}

/**
 * 十项余量。顺序即清单顺序，冻结；`linked` 只记「这一项该去问哪一批的档表」，
 * 本包不抄它们的档名，也不引用它们的类型（只指向、不改写，见 CarryoverSourceAssertTest）。
 *
 * `linked` 写「—」的三项（体力、清洁度、位置姿态）本源档表不在本单边界内：
 * 派工单没点名，本包只把这几项当「落下来的事实」原样记，接线时由主控指定挂靠。
 */
internal enum class ResidueItem(
    val label: String,
    val durability: Durability,
    val linked: String,
) {
    STAMINA("体力/疲劳", Durability.CONSUMABLE, "—"),
    SWEAT("汗水（已擦/已干）", Durability.CONSUMABLE, "897"),
    CLOTHING("衣物（齐整/皱/湿/半脱）", Durability.PROPERTY, "881"),
    CLEANLINESS("清洁度", Durability.CONSUMABLE, "—"),
    INJURY("损伤与痕迹", Durability.TRACE, "748"),
    TURGOR("turgor 与敏感现值", Durability.VITAL, "731"),
    WARMTH("情绪与关系余温", Durability.SOFT, "670/747"),
    POSTURE("位置与姿态", Durability.SPATIAL, "—"),
    STAMP("时间戳", Durability.MARKER, "657/730/783"),
    UNFINISHED("未完成动作", Durability.PENDING, "—"),
    ;

    companion object {
        const val COUNT: Int = 10

        /** 清单顺序的十项，供出口逐行打印与计数锁使用。 */
        fun ordered(): List<ResidueItem> = entries
    }
}

/** 四档跳跃。档名只描述「隔了多久」，本包不定义秒数——时间口径归 657/730/783。 */
internal enum class JumpTier(val label: String) {
    SAME_SCENE("同一场内"),
    HOURS("数小时"),
    OVERNIGHT("一夜睡眠"),
    MULTI_DAY("多日"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 恢复列：值往基线走多少。只给档，不出倍数、不出百分比。 */
internal enum class Recovery(val label: String, val level: Int) {
    NONE("不恢复", 0),
    PARTIAL("部分恢复", 1),
    FULL("恢复", 2),
    ;

    companion object {
        const val COUNT: Int = 3
        const val NONE_LEVEL: Int = 0
    }
}

/** 留存列：这段余量往后还能不能「清掉」。 */
internal enum class Retention(val label: String) {
    KEEP("留存（不许清）"),
    FADE("可渐退（要依据）"),
    DROP("可归零"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 余量被清掉的原因。痕迹型只认 HEALED，其余三档一律算「没交代」。 */
internal enum class ClearCause(val label: String) {
    SETTLED("结清（消耗型用掉/回基线）"),
    REPLACED("换过（物品型）"),
    HEALED("愈合（痕迹型，须给时长依据）"),
    CLOSED("了结（挂起动作已做完或已放弃）"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/** 值的来路。没有 DEFAULT 这一档——结构上就不给「顶一个默认值」留位置。 */
internal enum class SlotOrigin(val label: String) {
    OBSERVED("本场实录"),
    CARRIED("承上一场"),
    ESTABLISHED("下游已定"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 判定三态。severity 只用来取最严，不依赖枚举声明次序。 */
internal enum class CarryVerdict(val label: String, val severity: Int) {
    PASS("通过", 0),
    HINT("提示", 1),
    DENY("红", 2),
    ;

    companion object {
        const val COUNT: Int = 3

        fun worst(a: CarryVerdict, b: CarryVerdict): CarryVerdict =
            if (a.severity >= b.severity) a else b
    }
}

/** 结论类型：缺项、表缺、凭空、覆盖，分开便于断言「咬的是哪一条」。 */
internal enum class FindingKind(val label: String) {
    MISSING("缺项"),
    TABLE("表缺"),
    VANISH("凭空消失"),
    OVERWRITE("覆盖已定值"),
    INFO("通过"),
    ;

    companion object {
        const val COUNT: Int = 5
    }
}
