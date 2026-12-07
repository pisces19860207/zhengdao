// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千一百四十五批 · 对外出口：一条判定（[NeedFinding]）与一行档位（[NeedSnapshot]）。
// 第一千一百八十七批 · 补上「没测到」：读数缺席走 [NeedReading.Absent]，**不许拿默认值顶上**。
//
// 两条出口都过闸：805 的 [BodyPartGuard]（长度／面积／百分比／色号／判定词）＋ 本包的
// 零数值闸（[NeedGuard.rejectNumeric]）。档位行里**不含来源与日期**——那两项是出处元数据，
// 若混进档位行，「零数值」就会被批号与日期顶掉，R3 也就没法整行扫了。
//
// ⚠ 1187 病根（已修）：原来这里有个 `CALM`（饱／一刻钟／打寒战），注释自认「装配层拿不到
//   读数时给这个」——那不是读数，是把「未知」伪装成「已测」。现在默认组合**只在
//   src/test 里叫 FIXTURE_CALM**，src/main 零引用（源码断言），缺读数只能 absent。
package com.example.zhengdao.baopu.state.need

/** 一条判定：三态＋代码＋理由＋出处。理由过文字闸（805 那把尺子）。 */
internal data class NeedFinding(
    val verdict: NeedVerdict,
    val code: String,
    val why: String,
    val source: String = NEED_SOURCE,
    val asOf: String = NEED_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        NeedGuard.rejectShape(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String =
        "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/**
 * 一行三维读数。三个字段都是闭集枚举，构造即合法；对外只有 [line]。
 * 语义读法：饿到哪一档 → 歇多久回到哪一档 → 身上是什么反应。
 */
internal data class NeedSnapshot(
    val hunger: HungerTier,
    val rest: RecoverySpanTier,
    val thermal: ThermalResponse,
    val source: String = NEED_SOURCE,
    val asOf: String = NEED_AS_OF,
) {
    /** 当前饿档的现象（取自唯一真相表）。 */
    fun signs(): List<String> = NeedCatalog.signsOf(hunger)

    /** 当前歇回档的那一行：从哪一档、歇多久、回到哪一档。 */
    fun restStep(): NeedCatalog.RestStep = NeedCatalog.stepOf(rest)

    /** 对外唯一出口：一行三维档名＋现象。过 805 与零数值两道闸。 */
    fun line(): String {
        val step = restStep()
        val thermalPart = if (thermal.danger) {
            thermal.label + "（" + NeedCatalog.DANGER_NOTE + "）"
        } else {
            thermal.label
        }
        val text = LINE_HEAD +
            "饿档=" + hunger.label + "（" + signs().joinToString("、") + "）" +
            "；歇回=" + step.from.label + "→" + step.to.label + " 要" + rest.label +
            "；寒反应=" + thermalPart +
            TAIL
        NeedGuard.rejectShape(text)
        NeedGuard.rejectNumeric(text)
        return text
    }

    companion object {
        const val LINE_HEAD: String = "[饥·歇回·寒]"
        const val TAIL: String = "（○本项目约定）"

        /** 缺读数时那一行只写这一句：说清「没有读数、不出档位」，一个档名都不带。 */
        const val ABSENT_NOTE: String = "absent：本轮无读数，不出档位"

        /**
         * 唯一允许的「读数 → 档位」转换（1187 R2）。
         *
         * 没测到 ⇒ **null**，绝不返回「饱／一刻钟／打寒战」那组默认值——
         * 那组值是拿「未知」冒充「已测」，正是本批要铲掉的病根。
         * 拿到 null 的调用方只有两条路：不出行（[NeedInject.lines] 给空表），
         * 或写显式 absent（[NeedInject.absentLine]）。**不许自己拿档名顶上。**
         */
        fun of(reading: NeedReading): NeedSnapshot? = when (reading) {
            is NeedReading.Absent -> null
            is NeedReading.Measured -> NeedSnapshot(reading.hunger, reading.rest, reading.thermal)
        }
    }
}

/**
 * 一条读数的两种状态，**没有第三种**（1187）。
 *
 * 「大致测到」「只测到一维」都不成立：缺任何一维，整行档位就是编的。
 * 所以 [Measured] 在类型上就要求三维齐——补齐靠类型，不靠自觉。
 */
internal sealed interface NeedReading {

    /** 没测到。必须写清为什么（装配层拿不到读数／读源抛错／这一轮还没测……）。 */
    data class Absent(val why: String) : NeedReading {
        init {
            require(why.isNotBlank()) { "absent 必须写清为什么没有读数" }
        }
    }

    /** 测到了：三维齐，才谈得上一行档位。 */
    data class Measured(
        val hunger: HungerTier,
        val rest: RecoverySpanTier,
        val thermal: ThermalResponse,
    ) : NeedReading

    /**
     * 三维档序 → 两态（1218）：**越界／浮点／NaN／缺测一律 [Absent]**，一个都不夹。
     *
     * 这是「读数 → 档位」的唯一转换口。三个枚举的 `of()` 越界时给 null，null 在这里变成
     * **显式 absent**（点名是哪一维），而不是被上游拿默认组合顶上（1187 规则③）。
     * why 只写维度与「越界／缺测」，**不写读数本身**——absent 行还要过零数值闸。
     */
    companion object {
        fun fromLevels(hunger: Number?, rest: Number?, thermal: Number?): NeedReading {
            val h = hunger?.let { HungerTier.of(it) }
            val r = rest?.let { RecoverySpanTier.of(it) }
            val t = thermal?.let { ThermalResponse.of(it) }
            if (h != null && r != null && t != null) return Measured(h, r, t)
            val fault = ArrayList<String>(3)
            if (h == null) fault += faultOf("饿档", hunger)
            if (r == null) fault += faultOf("歇回档", rest)
            if (t == null) fault += faultOf("寒反应档", thermal)
            return Absent("档位对不上档序：" + fault.joinToString("、"))
        }

        /** 缺测（null）与越界（给了值却不在档序上）分开说；理由里不带读数。 */
        private fun faultOf(dim: String, raw: Number?): String =
            if (raw == null) dim + "缺测" else dim + "越界"
    }
}

/**
 * 注入行的唯一出口（1187 规则③）：**有读数才出行**。
 *
 * · 有读数 ⇒ [lines] 恰好一行档位，[absentLine] 为 null；
 * · 没读数 ⇒ [lines] 空表（不出行），[absentLine] 一行显式 absent。
 *
 * 装配层只许走这两个函数与 [receipt]，不许自己拼默认值。
 */
internal object NeedInject {

    /** 要注入的行：有读数 ⇒ 一行；没读数 ⇒ 空表。 */
    fun lines(reading: NeedReading): List<String> =
        NeedSnapshot.of(reading)?.let { listOf(it.line()) }.orEmpty()

    /** 缺读数时的显式标记（不是档位行）：只说「没有读数」，档名一个都不许带。 */
    fun absentLine(reading: NeedReading): String? = when (reading) {
        is NeedReading.Measured -> null
        is NeedReading.Absent -> {
            val text = NeedSnapshot.LINE_HEAD + " " + NeedSnapshot.ABSENT_NOTE +
                "（" + reading.why + "）" + NeedSnapshot.TAIL
            NeedGuard.rejectShape(text)
            NeedGuard.rejectNumeric(text)
            text
        }
    }

    /**
     * 回执：**永远恰好一行**——有读数就是档位行，没读数就是 absent 行。
     * 留给「必须留痕」的调用方，免得它自己在 null 上写个 `?:` 兜底值。
     */
    fun receipt(reading: NeedReading): String =
        lines(reading).firstOrNull() ?: absentLine(reading).orEmpty()
}
