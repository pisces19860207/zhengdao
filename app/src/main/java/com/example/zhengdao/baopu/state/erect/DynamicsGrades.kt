// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百六十八批 · 八套枚举互不通兑：起速／维持／消退／半硬态／分段凭据／性刺激／时相／回落站。
//
// 每一档都带 label（档名，出门只出它）与 basis（依据：这一档凭什么算这一档）。
// level 只表先后，**不是物理量**，也不出门（912：对外只给档）。
//
// 起速只有快／中／慢三格，**没有「即时」那一格**——台账 §868 原文「不许瞬间切换」就落在这里：
// 想写"一步到位"的人在类型上就找不到格子，只能选三档之一，于是必须先经过半硬态。
package com.example.zhengdao.baopu.state.erect

/** ① 起速三档：起多快。只给档不给秒，也不给"从几到几"。 */
internal enum class RiseRate(val label: String, val basis: String, val level: Int) {
    FAST("快", "驱动一到位档位就往上走，几档连着升；仍要经过半硬态，不是一步到顶", 0),
    MEDIUM("中", "档位一档一档往上走，到半硬态能停一下再往上", 1),
    SLOW("慢", "档位起得磨，半硬态停留最长，到顶要铺一段过程", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "起速必须恰好三档：快／中／慢" }
            require(entries.map { it.level } == (0..LAST).toList()) { "起速档序必须 0..$LAST 连续" }
            require(entries.none { it.label.contains(INSTANT_TOKEN) }) {
                "起速档名不得含即时说法：台账 §868 原文要求不许一步切换"
            }
        }

        fun of(level: Int): RiseRate =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("起速档序越界：$level（只有 0..$LAST）")
    }
}

/** ② 维持三档：在顶上待着的时候是什么样。 */
internal enum class HoldMode(val label: String, val basis: String, val level: Int) {
    STEADY("维持", "整段档位基本不动，没有能感觉到的来回", 0),
    FLUCTUATING("波动", "档位有能感觉到的来回：升一点、退一点，再回到原档，不越过去", 1),
    WANING("渐弱", "还没到消退段，维持期里档位已经在往下掉", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "维持必须恰好三档：维持／波动／渐弱" }
            require(entries.map { it.level } == (0..LAST).toList()) { "维持档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): HoldMode =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("维持档序越界：$level（只有 0..$LAST）")
    }
}

/** ③ 消退三型：怎么落。两段落必须另给分段判据（见 [StageEndEvidence]）。 */
internal enum class FallType(val label: String, val basis: String, val level: Int) {
    FAST_FALL("快落", "驱动一撤档位很快掉到半硬以下，中间不停", 0),
    SLOW_FALL("缓落", "驱动撤掉后一档一档往下退，半硬态有停留", 1),
    TWO_STAGE("两段落", "先落一段、停住、再落第二段；第一段何时算结束必须另给判据", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "消退必须恰好三型：快落／缓落／两段落" }
            require(entries.map { it.level } == (0..LAST).toList()) { "消退档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): FallType =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("消退档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ④ 半硬态三档：这一次走到半硬态的哪一格。
 *
 * 810 的 FullnessTier 只收「疲软」一格，并把半勃明写为「属 868」——本枚举就是那一格的正主：
 * 只补位置，不新增硬度分级（硬度仍是 810 的 EHS 1..4）。
 */
internal enum class MidState(val label: String, val basis: String, val level: Int) {
    BEFORE("未到半硬", "档位在疲软到半硬之间，形状按接近疲软一侧取", 0),
    AT("正处半硬", "档位停在半硬：硬度未到可插入那档，形状介于两态之间", 1),
    PAST("已过半硬", "档位已过半硬往勃起去，还没到顶；半硬那一段已经走过", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "半硬态必须恰好三档：未到／正处／已过" }
            require(entries.map { it.level } == (0..LAST).toList()) { "半硬态档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): MidState =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("半硬态档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ⑤ 分段凭据三档：**两段落里，第一段何时算结束**。这就是派工单要的那条分段判据。
 *
 * 三档都是「看得见的事件」，不是时长：退一档、停住、撤掉驱动后不回升。
 * 没有第四个「凭感觉」——凭感觉不叫判据。
 */
internal enum class StageEndEvidence(val label: String, val basis: String, val level: Int) {
    HARDNESS_DROP("退一档", "档位从最高处往下退一档，即判第一段结束：退档是档位事件，不记时间", 0),
    PLATEAU("停住", "下降停住、档位待着不动，且这个停住能被当事人感觉到，即判第一段结束", 1),
    CONTACT_BREAK("驱动撤除不回升", "驱动撤掉后档位不再回升，即判第一段结束", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "分段凭据必须恰好三档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "分段凭据档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): StageEndEvidence =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("分段凭据档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑥ 性刺激四档：驱动源之一。只记刺激本身到哪一档，不折算成任何"兴奋度"。 */
internal enum class StimulusTier(val label: String, val basis: String, val level: Int) {
    NONE("无直接刺激", "没有针对性刺激，只有环境接触", 0),
    LIGHT("轻度", "一般接触、视觉或言语层面的唤起，不直接作用在部位上", 1),
    CLEAR("明确", "针对性刺激在场，档位在稳步往上走", 2),
    SUSTAINED("持续强化", "刺激一直不断，档位顶住不下", 3),
    ;

    companion object {
        const val COUNT = 4
        const val LAST = 3

        init {
            require(entries.size == COUNT) { "性刺激必须恰好四档" }
            require(entries.map { it.level } == (0..LAST).toList()) { "性刺激档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): StimulusTier =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("性刺激档序越界：$level（只有 0..$LAST）")
    }
}

/** ⑦ 时相三档：驱动源之三。只记时辰位置给的推力，不记钟点、不记时长。 */
internal enum class TimePhase(val label: String, val basis: String, val level: Int) {
    NIGHT("夜内时相", "睡眠周期内的时相；档位不由本人驱动，醒来才知（察觉归 926 的夜勃）", 0),
    MORNING("晨间时相", "醒来前后那段时相；档位随起身与活动自己退（归 926 的晨勃）", 1),
    DAY("日间低谷", "日间没有时相推力，档位要靠性刺激或反射才起", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        init {
            require(entries.size == COUNT) { "时相必须恰好三档：夜内／晨间／日间" }
            require(entries.map { it.level } == (0..LAST).toList()) { "时相档序必须 0..$LAST 连续" }
        }

        fun of(level: Int): TimePhase =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("时相档序越界：$level（只有 0..$LAST）")
    }
}

/**
 * ⑧ 回落站三档：消退路径上的站。终点站只能是 [BACK_TO_FLACCID]。
 * 这张表存在的意义就是让"没有终点"写不出来——路径必须收在疲软上，否则判据 D3 出红。
 */
internal enum class FallStop(val label: String, val basis: String, val level: Int) {
    STAGE_ONE_END("第一段回落", "消退的第一段走完，档位退到半硬以下", 0),
    PLATEAU("中途停驻", "两段落中间那一停：档位待着不动，等第二段", 1),
    BACK_TO_FLACCID("回到疲软", "档位回到疲软，这一轮结束；这是唯一允许的终点", 2),
    ;

    companion object {
        const val COUNT = 3
        const val LAST = 2

        /** 唯一终点。 */
        val TERMINAL: FallStop = BACK_TO_FLACCID

        init {
            require(entries.size == COUNT) { "回落站必须恰好三站" }
            require(entries.map { it.level } == (0..LAST).toList()) { "回落站档序必须 0..$LAST 连续" }
            require(TERMINAL.level == LAST) { "终点站必须是档序最后一格" }
        }

        fun of(level: Int): FallStop =
            entries.firstOrNull { it.level == level }
                ?: throw IllegalArgumentException("回落站档序越界：$level（只有 0..$LAST）")
    }
}

/** 起速档名里禁止出现的即时说法。拼着写，免得本文件被自己的源码门禁咬住。 */
private const val INSTANT_TOKEN: String = "瞬" + "间"
