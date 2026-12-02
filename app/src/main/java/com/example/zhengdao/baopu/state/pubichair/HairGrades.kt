// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千零一十批 · 形轨.体毛分布＋季节时段＋刺激部位轴（763 拆 C）。
//
// 本单的重心不是再数一遍形态，而是两件事：
// ① 反惯性清单 A1–A4 —— 堵「修剪整齐／光滑／无异味／干净」「只写下面」「只写规整」「体味默认无味」；
// ② 矛盾组合表 —— 五条组合逐条配夹具，红在具体哪条代码上。
//
// 形态档只留 4＋4，不许再细分：
// · 分布形态：无／稀／中／密（说的是毛本身）；
// · 边界形状：自然／整齐／剃过／留茬（说的是人对毛做了什么）。
// 两条轴**分开**：合成一轴就写不出「剃过」——密而剃过、无毛而留茬都是可判的矛盾。
//
// 季节与时段只写「相对常态 ±1 档」，不写度数；档名用汉字，一行里没有阿拉伯数字。
// triggerSite 与 1009 的 sens 表**交叉断言但不等同**：高敏区不等于高刺激区。
package com.example.zhengdao.baopu.state.pubichair

import com.example.zhengdao.baopu.state.vein.SensZone

/** 本单唯一来源口径。对外每条结论都引用它，不许出处不明。 */
internal const val HAIR_SOURCE: String =
    "派工单-2026-12-02-第一千零一十批（763 拆 C：体毛分布＋季节时段＋刺激部位轴）＋" +
        "1009 sens 表（只引用不改）＋807 B2 体毛中性默认口径＋本项目工程假设"

/** 口径成形日。 */
internal const val HAIR_AS_OF: String = "2026-12-02"

/** 性质说明：档位与相对偏移模型，不是测量。 */
internal const val HAIR_NOTE: String = "档位与相对偏移模型，非测量值；不宣称医学标准"

/**
 * 分布形态四档：无／稀／中／密。这是**毛本身**的档，不夹带修剪方式。
 * 四档闭集，加一档（「半密」「绒状」之类）要改表、改计数锁、改报告——本单不开放。
 */
internal enum class DensityGrade(val level: Int, val label: String) {
    NONE(0, "无"),
    SPARSE(1, "稀"),
    MEDIUM(2, "中"),
    DENSE(3, "密"),
    ;

    companion object {
        const val MAX: Int = 3
        const val COUNT: Int = 4
    }
}

/**
 * 边界形状四档：自然／整齐／剃过／留茬。这是**人做了什么**的档，不描述毛的多少。
 * 「自然」与「整齐」互斥（同一处不能既自然生长又修成齐边），矛盾表 C3 咬的就是它。
 */
internal enum class EdgeGrade(val label: String) {
    NATURAL("自然"),
    TIDY("整齐"),
    SHAVED("剃过"),
    STUBBLE("留茬"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

/**
 * 分布位点八处。派工单点名的六个非典型位点（阴茎腹侧／阴囊／会阴／肛周／腿根／下腹）
 * 全在表内；只写「下面」不落到这些位点上，A2 红。
 */
internal enum class HairSite(val label: String) {
    MONS("耻骨阴阜"),
    DORSAL("阴茎背侧"),
    VENTRAL("阴茎腹侧"),
    SCROTUM("阴囊"),
    PERINEUM("会阴"),
    PERIANAL("肛周"),
    GROIN("腿根"),
    LOWER_ABDOMEN("下腹"),
    ;

    companion object {
        const val COUNT: Int = 8
    }
}

/**
 * 体味档三档：淡／中／重。**不设「无味」档**——「无异味」是宣称，不是档（A1/A4）。
 * 缺省一律 absent(未声明)，不许拿最轻档顶上。
 */
internal enum class OdorGrade(val label: String) {
    LIGHT("淡"),
    MEDIUM("中"),
    STRONG("重"),
    ;

    companion object {
        const val COUNT: Int = 3
    }
}

/** 季节时段要记的四项。体毛本身也跟着季节时段偏移，不是只有汗和性致。 */
internal enum class PhysioItem(val label: String) {
    HAIR("体毛"),
    SWEAT("汗"),
    TEMP("体温"),
    LIBIDO("性致"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

internal enum class Season(val label: String) {
    SPRING("春"),
    SUMMER("夏"),
    AUTUMN("秋"),
    WINTER("冬"),
    ;

    companion object {
        const val COUNT: Int = 4
    }
}

internal enum class DayPart(val label: String) {
    DAY("昼"),
    NIGHT("夜"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}

/**
 * 相对常态的档位偏移，只有三档：下移一档／常态／上移一档。
 * 档名用汉字写「一档」，不是阿拉伯数字；[delta] 只供机器算偏移，不出口。
 * 具体度数（℃／度／毫米）不是本表的域，写进描写句就是矛盾表 C4。
 */
internal enum class Offset(val delta: Int, val label: String) {
    DOWN(-1, "下移一档"),
    KEEP(0, "常态"),
    UP(1, "上移一档"),
    ;

    companion object {
        const val COUNT: Int = 3

        /** 数字 → 档；越界钳到两端，不抛（越界由夹具构造器拦）。 */
        fun of(delta: Int): Offset = entries.first { it.delta == delta.coerceIn(-1, 1) }
    }
}

/**
 * 刺激部位十处，与 1009 的八区 sens 表**交叉但不等同**。
 * [sensZone] 为 null 的三处（内板／前列腺通道／非局部）在 sens 表里没有对应区；
 * sens 表里有的「耻骨」在本表没有对应刺激位点。两表的排序也刻意不同：
 * 「系带」sens 上限最高之一却不是最强刺激区，「冠沟」反过来——高敏区 ≠ 高刺激区（S4）。
 *
 * [stim] 是刺激强弱档 0–3，只用于排序检查，不是测量值。
 */
internal enum class TriggerSite(val label: String, val stim: Int, val sensZone: SensZone?) {
    PREPUCE_ORIFICE("包皮口", 2, SensZone.PREPUCE_ORIFICE),
    INNER_PREPUCE("内板", 3, null),
    FRENULUM("系带", 2, SensZone.FRENULUM),
    SULCUS("冠沟", 3, SensZone.SULCUS),
    GLANS("龟头", 3, SensZone.GLANS),
    SHAFT("干", 1, SensZone.SHAFT),
    RADIX("根部", 1, SensZone.RADIX),
    SCROTUM("阴囊", 0, SensZone.SCROTUM),
    PROSTATE_CHANNEL("前列腺通道", 2, null),
    NON_LOCAL("非局部", 0, null),
    ;

    init {
        require(stim in 0..3) { "$label 刺激档越界：$stim" }
    }

    companion object {
        const val MAX_STIM: Int = 3
        const val COUNT: Int = 10
    }
}

/**
 * 缺席原因二值。未写＝未声明；写了闭集之外的说法＝表外。
 * 两者都不许 AI 补一个「看起来合理」的档——缺口就报缺（S10/S11）。
 */
internal enum class Absence(val label: String) {
    UNDECLARED("未声明"),
    OFF_TABLE("表外"),
    ;

    companion object {
        const val COUNT: Int = 2
    }
}
