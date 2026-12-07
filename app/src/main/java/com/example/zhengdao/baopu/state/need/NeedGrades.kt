// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十五批 · 饥／歇回／寒反应三维：**只给档＋现象**。
//
// 三条硬口径（写死，机器可判）：
// ① 同名不同物必须分名：
//    · 730 的 ThermalBand 是**局部温湿**四档（偏凉／适中／偏暖／偏热）；
//      本单的 ThermalResponse 是**全身反应现象**五档 —— 不同物，故不同名。
//    · impact 已有的 RecoveryTier 是**受击后的消退预算**（带轮次刻度）；
//      本单要的是「歇多久回到哪一档」—— 同为「恢复」但不同物，故落成 RecoverySpanTier。
//    本包不 import、不引用、不改 730 / 658 / impact 任何一行；外来名册见 NeedCatalog。
// ② 零数值：档名与现象里没有度数、没有小时数、没有「几分」这类读数，
//    只有「一刻钟／半天／一天／几天」这种中文相对说法（R3 夹具判）。
// ③ 饿与累必须可区分：累＝想躺，饿＝手抖＋想吃；把累写成饿即红（R5 夹具 F2）。
//
// 顶层声明全部 internal ⇒ 公开面零变化（硬规七 W7 免登记，978 先例）。
package com.example.zhengdao.baopu.state.need

/** 本单唯一来源口径。对外每条结论都引用它（批号用中文数字，免得读数口径混进来）。 */
internal const val NEED_SOURCE: String =
    "派工单-第一千一百四十五批（饥·歇回·寒反应三维）＋本项目工程假设"

/** 口径成形日。只做出处元数据，不进档位行。 */
internal const val NEED_AS_OF: String = "2026-12-05"

/** 本包只产档位与现象、不下结论的统一附言。 */
internal const val NEED_DISCLAIMER: String = "非医疗判断·仅档位与现象"

/** 三态判定：过／须核／红。与 807 同口径，但本包自持，不跨包引（跨包引＝第二套耦合）。 */
internal enum class NeedVerdict(val label: String) {
    PASS("过"),
    WARN("须核"),
    RED("红"),
}

/** 机读红码：每条判据一个码，测试逐码断言消息前缀，绝不按「有红」笼统断言。 */
internal object NeedCodes {
    /** R1 三维齐。 */
    const val DIM_MISSING: String = "NEED-DIM-MISSING"
    /** R2 每档带现象。 */
    const val TIER_NO_SIGN: String = "NEED-TIER-NO-SIGN"
    /** R2 每档带恢复语义。 */
    const val RECOVERY_NO_SEMANTIC: String = "NEED-RECOVERY-NO-SEMANTIC"
    /** R3 零数值。 */
    const val NUMERIC_LEAK: String = "NEED-NUMERIC-LEAK"
    /** R4 与 730／658 撞名。 */
    const val DUP_NAME: String = "NEED-DUP-NAME"
    /** R5 把累写成饿。 */
    const val HUNGER_AS_TIRED: String = "NEED-HUNGER-AS-TIRED"
    /** 危险信号档未标注。 */
    const val DANGER_UNMARKED: String = "NEED-DANGER-UNMARKED"
    /** 1187：缺读数却出了「看起来正常」的档名（饱／一刻钟／打寒战）。 */
    const val ABSENT_FILLED: String = "NEED-ABSENT-FILLED"
    /** 1187：生产源码里出现默认组合（CALM 标识符，或饱＋一刻钟＋打寒战同处构造）。 */
    const val FIXTURE_IN_PROD: String = "NEED-FIXTURE-IN-PROD"
    /** 1218：档位映射里出现夹取或整数化（越界被拉回端点档、NaN 被洗成档序）。 */
    const val CLAMP_IN_GRADE: String = "NEED-CLAMP-IN-GRADE"

    /** 五条判据各自的「过」码：与红码一一对应，测试按码断言，不按「有红」笼统断言。 */
    const val OK_DIMS: String = "NEED-OK-DIMS"
    const val OK_SIGNS: String = "NEED-OK-SIGNS"
    const val OK_RECOVERY: String = "NEED-OK-RECOVERY"
    const val OK_NUMERIC: String = "NEED-OK-NUMERIC"
    const val OK_NAMES: String = "NEED-OK-NAMES"
    const val OK_HUNGER: String = "NEED-OK-HUNGER"
    const val OK_DANGER: String = "NEED-OK-DANGER"
    const val OK_ABSENT: String = "NEED-OK-ABSENT"
    const val OK_NO_FIXTURE: String = "NEED-OK-NO-FIXTURE"
    const val OK_NO_CLAMP: String = "NEED-OK-NO-CLAMP"

    val ALL: List<String> = listOf(
        DIM_MISSING, TIER_NO_SIGN, RECOVERY_NO_SEMANTIC,
        NUMERIC_LEAK, DUP_NAME, HUNGER_AS_TIRED, DANGER_UNMARKED,
        ABSENT_FILLED, FIXTURE_IN_PROD, CLAMP_IN_GRADE,
        OK_DIMS, OK_SIGNS, OK_RECOVERY, OK_NUMERIC, OK_NAMES, OK_HUNGER, OK_DANGER,
        OK_ABSENT, OK_NO_FIXTURE, OK_NO_CLAMP,
    )
}

/**
 * 这句话在说饿、还是在说累。三值闭集：**都不命中就是不明，绝不默认成饿**
 * （缺就 absent，不许拿默认值凑——这是本仓判据的一贯口径）。
 */
internal enum class NeedLean(val label: String) {
    HUNGER("饿"),
    TIRED("累"),
    UNCLEAR("不明"),
}

/**
 * 饥饿四档：饱／饿／很饿／极饿。档序只表先后，不是热量、不是时长。
 * 每档现象在 [NeedCatalog.HUNGER_SIGNS]（唯一真相表；表缺一档则构造期起不来）。
 * **累不在这张表里**：累＝想躺，饿＝手抖＋想吃（见 [NeedCatalog.HUNGER_MARK]）。
 */
internal enum class HungerTier(val level: Int, val label: String) {
    FULL(0, "饱"),
    HUNGRY(1, "饿"),
    VERY_HUNGRY(2, "很饿"),
    STARVING(3, "极饿"),
    ;

    companion object {
        /** 规模锁：四档，多一少一都得改表与测试计数。 */
        const val COUNT: Int = 4

        /**
         * 档序 → 档（1218）。**只有精确落在 0..COUNT-1 上的整数才给档**，其余一律 null。
         *
         * 1145 的老写法是「先把入参拉回 0..COUNT-1，再按档序取档」。1218 把那道夹取铲掉：
         * 夹取会把「读数坏了」装成「读数正常」——越界值被拉回端点档（负数 ⇒ 0 ⇒「饱」），
         * NaN 被上游整数化后也是 0 ⇒「饱」。读者看到「他吃饱了」，而这一轮其实没测到。
         *
         * 入参写 [Number] 而不是 Int：NaN 在 Int 上根本不可表达；写成 Int，就等于把
         * 「NaN 会不会被整数化洗成 0」留给调用方。这里只认箱内真是 Int 的值，
         * 3.0 这种浮点也不认——要的是档序，不是「差不多等于 3」。
         * null 就是 1187 两态里 absent 的那一侧：调用方要么不出档位，要么写显式 absent。
         */
        fun of(level: Number): HungerTier? {
            val exact = level as? Int ?: return null
            return entries.firstOrNull { it.level == exact }
        }
    }
}

/**
 * 歇回档：语义是「**歇多久回到哪一档**」，一行一答落在 [NeedCatalog.REST_STEPS]。
 * 与 `impact.RecoveryTier` 同名不同物：那是受击后的消退预算（带轮次刻度），
 * 这是饥饿的恢复跨度（零数值）⇒ 按硬口径①分名。
 */
internal enum class RecoverySpanTier(val level: Int, val label: String) {
    QUARTER(0, "一刻钟"),
    HALF_DAY(1, "半天"),
    FULL_DAY(2, "一天"),
    SEVERAL_DAYS(3, "几天"),
    ;

    companion object {
        const val COUNT: Int = 4

        /** 档序 → 档（1218）：越界／浮点／NaN 一律 null，不夹。语义同 [HungerTier.of]。 */
        fun of(level: Number): RecoverySpanTier? {
            val exact = level as? Int ?: return null
            return entries.firstOrNull { it.level == exact }
        }
    }
}

/**
 * 全身寒冷反应五档。档序＝派工单给定序，本单只承认它是「档序」，不宣称生理分级。
 *
 * 末档 [NO_SHIVER]「不抖了」是**危险信号**：不再发抖不等于好转，故单列并置 [danger]。
 * 与 730 ThermalBand（局部温湿）、658 BodyTempShift（体温偏移档）都是不同物。
 */
internal enum class ThermalResponse(val level: Int, val label: String, val danger: Boolean) {
    SHIVER(0, "打寒战", false),
    TREMBLE(1, "发抖", false),
    LIPS_PALE(2, "嘴唇发白", false),
    FINGERS_CLUMSY(3, "手指不灵", false),
    NO_SHIVER(4, "不抖了", true),
    ;

    companion object {
        const val COUNT: Int = 5

        /** 档序 → 档（1218）：越界／浮点／NaN 一律 null，不夹。语义同 [HungerTier.of]。 */
        fun of(level: Number): ThermalResponse? {
            val exact = level as? Int ?: return null
            return entries.firstOrNull { it.level == exact }
        }

        /** 危险信号档：恰好一档，改表即红（[NeedCatalog] 的 init 与 R2 判据都盯它）。 */
        val DANGER_TIERS: List<ThermalResponse> get() = entries.filter { it.danger }
    }
}
