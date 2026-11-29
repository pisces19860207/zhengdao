package com.example.zhengdao.baopu.state.detail

/**
 * 机制层叙事底稿：只登记可观察的触发、表现与代价。
 *
 * 与人格层分工：人格层管稳定特质、价值序与动态状态；本文件只管事件里浮现的机制。
 * 这里不诊断、不贴人格标签、不推断稳定特质，也不接进任何判定链路。
 */

internal enum class MechanismFamily {
    DEFENSE,
    BIAS,
    COPING,
    RELATIONAL_PATTERN,
}

internal data class MechanismBeat(
    val trigger: String,
    val expression: String,
    val cost: String,
) {
    init {
        require(trigger.isNotBlank()) { "触发不可为空" }
        require(expression.isNotBlank()) { "表现不可为空" }
        require(cost.isNotBlank()) { "代价不可为空" }
    }
}

internal data class MechanismEntry(
    val family: MechanismFamily,
    val name: String,
    val beat: MechanismBeat,
)

internal object MechanismCatalog {
    val entries: List<MechanismEntry> = listOf(
        MechanismEntry(
            MechanismFamily.DEFENSE, "否认",
            MechanismBeat(
                trigger = "反馈与既有自我叙述冲突",
                expression = "把反馈说成偶发或误会，语气照常",
                cost = "错过修正机会，误会继续累积",
            ),
        ),
        MechanismEntry(
            MechanismFamily.DEFENSE, "合理化",
            MechanismBeat(
                trigger = "行为与自己认可的理由不一致",
                expression = "事后补出一条讲得通的解释",
                cost = "解释越来越圆，真实动机更难看清",
            ),
        ),
        MechanismEntry(
            MechanismFamily.DEFENSE, "投射",
            MechanismBeat(
                trigger = "自己不愿承认的念头在别人身上被看见",
                expression = "先说对方有这个念头",
                cost = "对话变成互相指控，原本的议题丢失",
            ),
        ),
        MechanismEntry(
            MechanismFamily.DEFENSE, "回避",
            MechanismBeat(
                trigger = "话题逼近敏感处",
                expression = "换话题、说忙、把话头交回对方",
                cost = "悬而未决的事继续占用注意力",
            ),
        ),
        MechanismEntry(
            MechanismFamily.DEFENSE, "幽默化解",
            MechanismBeat(
                trigger = "场面绷紧，众人都看着他",
                expression = "用玩笑把话岔开，自己也跟着笑",
                cost = "玩笑过后问题仍在，旁人以为已经翻篇",
            ),
        ),
        MechanismEntry(
            MechanismFamily.DEFENSE, "攻击性转移",
            MechanismBeat(
                trigger = "压力无处出口，眼前有更近的对象",
                expression = "把火气发给在场的人或物",
                cost = "无辜方受损，事后要额外收拾",
            ),
        ),
        MechanismEntry(
            MechanismFamily.BIAS, "首因",
            MechanismBeat(
                trigger = "初次印象与后来信息不一致",
                expression = "后来的证据被拿来解释第一印象",
                cost = "后来者难以被重新认识",
            ),
        ),
        MechanismEntry(
            MechanismFamily.BIAS, "近因",
            MechanismBeat(
                trigger = "刚发生的事压过更早的积累",
                expression = "只按最近一次表现评价整段往来",
                cost = "长期模式被短期波动盖住",
            ),
        ),
        MechanismEntry(
            MechanismFamily.BIAS, "确认",
            MechanismBeat(
                trigger = "出现顺着既有看法的线索",
                expression = "记住顺眼的证据，反例轻轻放过",
                cost = "判断越来越顺，准确度没有跟着涨",
            ),
        ),
        MechanismEntry(
            MechanismFamily.BIAS, "沉没成本",
            MechanismBeat(
                trigger = "已经投入时间或情感",
                expression = "因为舍不得之前的投入而继续",
                cost = "投入越多，转向越难",
            ),
        ),
        MechanismEntry(
            MechanismFamily.BIAS, "可得性",
            MechanismBeat(
                trigger = "某个例子近期被反复提起",
                expression = "拿最容易想起的例子代表全部",
                cost = "少见但关键的情况被漏掉",
            ),
        ),
        MechanismEntry(
            MechanismFamily.COPING, "直面",
            MechanismBeat(
                trigger = "问题可以谈，对方愿意听",
                expression = "把事情说清，同时说出自己的边界",
                cost = "当下紧张，但事情有了落点",
            ),
        ),
        MechanismEntry(
            MechanismFamily.COPING, "回避",
            MechanismBeat(
                trigger = "话题逼近敏感处",
                expression = "换话题、沉默、答应以后再说",
                cost = "事情悬着，占用后续注意力",
            ),
        ),
        MechanismEntry(
            MechanismFamily.COPING, "求助",
            MechanismBeat(
                trigger = "自己扛不住，身边有人可用",
                expression = "说出具体处境和想要的那种帮助",
                cost = "要承受开口的别扭",
            ),
        ),
        MechanismEntry(
            MechanismFamily.COPING, "转移",
            MechanismBeat(
                trigger = "情绪太满，眼前有能投入的事",
                expression = "去做别的把劲儿用完",
                cost = "原问题没有被处理，只是延后",
            ),
        ),
        MechanismEntry(
            MechanismFamily.COPING, "自我伤害",
            MechanismBeat(
                trigger = "情绪压到说不出来，身边没有可用的出口",
                expression = "出现伤害自己的念头或动作，独处时间变长",
                cost = "风险上升，周围人常到事后才发现",
            ),
        ),
        MechanismEntry(
            MechanismFamily.RELATIONAL_PATTERN, "追—逃",
            MechanismBeat(
                trigger = "一方想要靠近，另一方想要空间",
                expression = "越追问越退，越退越追问",
                cost = "两个人都在用力，距离反而更大",
            ),
        ),
        MechanismEntry(
            MechanismFamily.RELATIONAL_PATTERN, "控制—顺从",
            MechanismBeat(
                trigger = "一方把决定权收拢，另一方让出决定权",
                expression = "安排与被安排反复出现，商量变少",
                cost = "被安排的一方越来越难说出自己的偏好",
            ),
        ),
        MechanismEntry(
            MechanismFamily.RELATIONAL_PATTERN, "理想化—贬低",
            MechanismBeat(
                trigger = "对方的表现与期待不符",
                expression = "先抬得很高，随后又挑得很细",
                cost = "关系随评价起伏，稳定感变薄",
            ),
        ),
    )

    init {
        require(MechanismFamily.entries.all { family -> entries.any { it.family == family } })
        require(entries.distinctBy { it.family to it.name }.size == entries.size)
    }

    fun of(family: MechanismFamily): List<MechanismEntry> = entries.filter { it.family == family }
}
