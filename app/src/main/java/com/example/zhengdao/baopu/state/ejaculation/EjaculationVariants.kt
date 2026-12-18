// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
//
// 第一千四百一十九批 · 射精链 v1 变体表（从桌面「男性」素材转成档位约束）：
//   · 早泄：阈值极低；射出弱、持续渗出拉丝；不写成节律喷射（03_男性-状态氛围.txt:207-208）
//   · 无手射：全程不碰阴茎；心理＋腹肌/核心/会阴绷紧→渗出；不一定全勃（03:221-222）
//   · 流精／软着射：疲软或半勃连续流；不是早泄、不判硬度功能；不是节律喷射（03:235-236）
//   · 梦遗：睡眠中自发射精（00-00-男性-生理总纲.txt:67-68）
// 各变体彼此独立，不合并；与 810 硬度 EHS 互不推导（软态也能射）。
package com.example.zhengdao.baopu.state.ejaculation

/** 单变体的档位约束：全部是闭集与档位上限，没有时间或容量数值。 */
internal data class VariantTraits(
    val variant: EjaculationVariant,
    val threshold: ThresholdTier,
    val expulsionCeiling: ExpulsionGrade,
    val allowedScopes: Set<ErectionScope>,
    val noTouchRequired: Boolean,
    val allowedContexts: Set<ContextMode>,
    val weakOozing: Boolean,
    val note: String,
) {
    val sourceRef: String get() = variant.sourceRef
}

/** 五种变体的规则表（单一真相；测试逐项核对来源与上限）。 */
internal object VariantRules {

    private val ANY_SCOPE: Set<ErectionScope> = ErectionScope.entries.toSet()
    private val ANY_CONTEXT: Set<ContextMode> = ContextMode.entries.toSet()
    private val SOFT_SCOPES: Set<ErectionScope> =
        setOf(ErectionScope.FLACCID, ErectionScope.SEMI, ErectionScope.UNSPECIFIED)
    private val SLEEP_CONTEXTS: Set<ContextMode> =
        setOf(ContextMode.SLEEP, ContextMode.UNSPECIFIED)

    val ALL: List<VariantTraits> = listOf(
        VariantTraits(
            EjaculationVariant.TYPICAL, ThresholdTier.NORMAL, ExpulsionGrade.JET,
            ANY_SCOPE, false, ANY_CONTEXT, false,
            "常态链：默认耦合，按四段链逐段给档",
        ),
        VariantTraits(
            EjaculationVariant.PREMATURE, ThresholdTier.LOWEST, ExpulsionGrade.FLOW,
            ANY_SCOPE, false, ANY_CONTEXT, true,
            "阈值极低；射出弱、持续渗出拉丝；不写成节律喷射",
        ),
        VariantTraits(
            EjaculationVariant.HANDS_FREE, ThresholdTier.UNSTATED, ExpulsionGrade.SEEP,
            ANY_SCOPE, true, ANY_CONTEXT, true,
            "全程不碰阴茎：心理＋腹肌/核心/会阴绷紧→渗出拉丝滴落；不一定全勃",
        ),
        VariantTraits(
            EjaculationVariant.SOFT_FLOW, ThresholdTier.UNSTATED, ExpulsionGrade.FLOW,
            SOFT_SCOPES, false, ANY_CONTEXT, true,
            "疲软或半勃连续流；不是早泄、不判硬度功能；不是节律喷射",
        ),
        VariantTraits(
            EjaculationVariant.NOCTURNAL, ThresholdTier.UNSTATED, ExpulsionGrade.JET,
            ANY_SCOPE, false, SLEEP_CONTEXTS, false,
            "睡眠中自发射精；醒来才发现；三征可全无",
        ),
    )

    init {
        require(ALL.map { it.variant } == EjaculationVariant.entries) {
            "变体规则表必须与变体闭集一一对应且同序"
        }
        require(ALL.all { it.note.isNotBlank() }) { "每个变体必须有非空说明" }
    }

    fun of(variant: EjaculationVariant): VariantTraits =
        ALL.first { it.variant == variant }
}