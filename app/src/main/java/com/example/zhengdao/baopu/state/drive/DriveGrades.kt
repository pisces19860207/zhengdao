// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百二十六批 · 档位闭集：
//   · 性欲档 DriveTier 0–4（很低/偏低/中/高/极高）——只表倾向，不是次数；
//   · 波动 DriveVar（稳定/周期性/突发）；
//   · 驱动 DriveFactor（年龄档/激素档/情绪/关系态/疲劳/酒药/季节）；
//   · 失控反复 CompulsivityTier 0–3（只给档，不作诊断；≥2 须给代价）；
//   · 梦遗频率 NocturnalFreq 0–3＋触发 NocturnalTrigger（可多选）；
//   · 非自愿排出四型 InvoluntaryKind（梦遗／无意识渗漏／射精后尿中带精／逆行射精）
//     ＋渗漏量档 SeepageAmount 只 0–1（点状/微量）＋渗漏触发 SeepageTrigger；
//   · 证据强度 EvidenceLevel（渗漏＝○）；想做/能做 DesireAbilityBand（两侧合法态）。
//
// 本包不重立不应期档与排量档：直接只读 957 的 RefractoryTier、825 口径的 VolumeGrade。
package com.example.zhengdao.baopu.state.drive

/**
 * 性欲档 libidoTier 0–4：只表欲望倾向档，**不是** ejaculation 次数、不是能力。
 * [hint] 是档说明（次数/周只能作档说明，不给每小时这类量）；实际次数另记 [DriveCase.actualCount]。
 */
internal enum class DriveTier(val level: Int, val label: String, val hint: String) {
    VERY_LOW(0, "很低", "一月几次或更少"),
    LOW(1, "偏低", "周 2–3 次"),
    MEDIUM(2, "中", "约日 1 次"),
    HIGH(3, "高", "日多次"),
    VERY_HIGH(4, "极高", "持续/难以自控"),
    ;

    companion object {
        const val COUNT = 5
        const val LAST = 4

        init {
            require(entries.size == COUNT) { "libidoTier 必须恰好五档（0–4）" }
            require(entries.map { it.level } == (0..LAST).toList()) { "libidoTier 档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): DriveTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("libidoTier 档序越界：$level（只收 0..$LAST）")
    }
}

/** 性欲波动 libidoVar：稳定／周期性／突发（三档，闭集）。 */
internal enum class DriveVar(val id: String, val label: String, val desc: String) {
    STABLE("stable", "稳定", "一段时间内相对稳定"),
    CYCLIC("cyclic", "周期性", "呈周期起伏，可预期"),
    SUDDEN("sudden", "突发", "无明显前兆地突然升高或回落"),
    ;

    companion object {
        const val COUNT = 3

        init {
            require(entries.size == COUNT) { "libidoVar 必须恰好三档" }
        }
    }
}

/** 性欲驱动闭集（七项）：年龄档·激素档·情绪·关系态·疲劳·酒药·季节。 */
internal enum class DriveFactor(val id: String, val label: String) {
    AGE("age", "年龄档"),
    HORMONE("hormone", "激素档"),
    MOOD("mood", "情绪"),
    RELATION("relation", "关系态"),
    FATIGUE("fatigue", "疲劳"),
    SUBSTANCE("substance", "酒药"),
    SEASON("season", "季节"),
    ;

    companion object {
        const val COUNT = 7

        init {
            require(entries.size == COUNT) { "驱动因素必须恰好七项" }
        }
    }
}

/**
 * 失控反复档 compulsivity 0–3：无／偶有失控感／明显反复且影响其它事／严重失控。
 * 只给档、不做诊断；[requiresCost] 为真（≥2）时必须给代价，否则提示。
 */
internal enum class CompulsivityTier(val level: Int, val label: String) {
    NONE(0, "无"),
    OCCASIONAL(1, "偶有失控感"),
    REPEATED(2, "明显反复且影响其它事"),
    SEVERE(3, "严重失控"),
    ;

    val requiresCost: Boolean get() = level >= 2

    companion object {
        const val COUNT = 4
        const val LAST = 3
        const val COST_FROM_LEVEL = 2

        init {
            require(entries.size == COUNT) { "compulsivity 必须恰好四档（0–3）" }
            require(entries.map { it.level } == (0..LAST).toList()) { "compulsivity 档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): CompulsivityTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("compulsivity 档序越界：$level（只收 0..$LAST）")
    }
}

/** compulsivity ≥2 必须给的代价（三选，可多选）。 */
internal enum class CompulsivityCost(val label: String) {
    SLEEP("睡眠被占"),
    WORK("工作受影响"),
    RELATION("关系紧张"),
    ;

    companion object {
        const val COUNT = 3

        init {
            require(entries.size == COUNT) { "代价必须恰好三项" }
        }
    }
}

/** 梦遗频率档 nocturnalFreq 0–3：无／月 1–2 次／周 1–2 次／更频繁（少见）。 */
internal enum class NocturnalFreq(val level: Int, val label: String) {
    NONE(0, "无"),
    MONTHLY(1, "月 1–2 次"),
    WEEKLY(2, "周 1–2 次"),
    MORE(3, "更频繁（少见）"),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "nocturnalFreq 必须恰好四档（0–3）" }
            require(entries.map { it.level } == (0..LAST).toList()) { "nocturnalFreq 档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): NocturnalFreq =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("nocturnalFreq 档序越界：$level（只收 0..$LAST）")
    }
}

/** 梦遗触发档（可多选）：蓄积·睡眠质量·梦境内容·睡姿（趴睡）·环境温·酒精·疲劳。 */
internal enum class NocturnalTrigger(val id: String, val label: String) {
    ACCUMULATION("accumulation", "蓄积"),
    SLEEP_QUALITY("sleepQuality", "睡眠质量"),
    DREAM_CONTENT("dreamContent", "梦境内容"),
    PRONE("prone", "睡姿（趴睡）"),
    AMBIENT_TEMP("ambientTemp", "环境温"),
    ALCOHOL("alcohol", "酒精"),
    FATIGUE("fatigue", "疲劳"),
    ;

    companion object {
        const val COUNT = 7

        init {
            require(entries.size == COUNT) { "梦遗触发必须恰好七项" }
        }
    }
}

/**
 * 非自愿排出四型（必须分开记，不许混成一个说法）：
 * ① 梦遗（睡眠中、有射精动作）
 * ② 无意识渗漏（清醒、无性刺激的少量渗出）
 * ③ 射精后尿中带精（正常生理）
 * ④ 逆行射精（射精时精液进入膀胱；仅术语层对应，不诊断）
 */
internal enum class InvoluntaryKind(val id: String, val label: String) {
    NOCTURNAL("nocturnal", "梦遗"),
    UNCONSCIOUS_SEEP("unconsciousSeep", "无意识渗漏"),
    POST_EJAC_URINE("postEjacUrine", "射精后尿中带精"),
    RETROGRADE("retrograde", "逆行射精"),
    ;

    companion object {
        const val COUNT = 4

        init {
            require(entries.size == COUNT) { "非自愿排出必须恰好四型" }
        }
    }
}

/** 无意识渗漏量档：只 0–1（点状/微量），不设更大量档。 */
internal enum class SeepageAmount(val level: Int, val label: String) {
    DOT(0, "点状"),
    TRACE(1, "微量"),
    ;

    companion object {
        const val COUNT = 2
        const val MAX_LEVEL = 1

        init {
            require(entries.size == COUNT) { "渗漏量档只许两档（点状/微量）" }
            require(entries.map { it.level } == (0..MAX_LEVEL).toList()) { "渗漏量档序必须 0..$MAX_LEVEL" }
        }

        fun of(level: Int): SeepageAmount =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("渗漏量档越界：$level（只收 0..$MAX_LEVEL）")
    }
}

/** 无意识渗漏触发（并列记录，不写因果）：长时间无排出·性刺激累积（未射）·排便用力·尿末。 */
internal enum class SeepageTrigger(val id: String, val label: String) {
    LONG_NO_EMISSION("longNoEmission", "长时间无排出"),
    AROUSAL_ACCUMULATION("arousalAccumulation", "性刺激累积（未射）"),
    DEFECATION_STRAIN("defecationStrain", "排便用力"),
    URINE_END("urineEnd", "尿末"),
    ;

    companion object {
        const val COUNT = 4

        init {
            require(entries.size == COUNT) { "渗漏触发必须恰好四项" }
        }
    }
}

/** 证据强度：与男性素材同标度（✅／◐／○）。无意识渗漏固定 ○。 */
internal enum class EvidenceLevel(val symbol: String, val label: String) {
    STRONG("✅", "较确定"),
    PARTIAL("◐", "部分证据"),
    WEAK("○", "弱证据·个体差异"),
    ;

    companion object {
        const val COUNT = 3
    }
}

/**
 * 想做/能做 派生态（由 libidoTier × 825 不应期档组成，不是能力评分）：
 * 「想做但做不了（焦躁）」与「能做但不想」都是合法态，两侧都不许被判矛盾。
 */
internal enum class DesireAbilityBand(val label: String) {
    WANT_BUT_CANT("想做但做不了（焦躁）"),
    CAN_BUT_NOT_WANT("能做但不想"),
    ALIGNED("想且能做"),
    NEITHER("既不想也不能"),
    NEUTRAL("中性/不定"),
    ;

    companion object {
        const val COUNT = 5
    }
}

/** 判据三档：通过／提示／红（本包自带，不改 727）。 */
internal enum class DriveFindingLevel(val label: String) {
    PASS("通过"),
    NOTE("提示"),
    RED("红"),
    ;
}

/** 单条判据结论。 */
internal data class DriveFinding(val level: DriveFindingLevel, val code: String, val why: String) {
    init {
        require(code.isNotBlank()) { "判据缺代码" }
        require(why.isNotBlank()) { "判据缺理由" }
    }

    fun line(): String = level.label + "|" + code + "|" + why
}