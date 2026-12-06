// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第一千二百零二批 · 角色卡生成器：纯函数。零 IO、零时钟、零随机源。
// 可复现由「seed＋version＋fieldKey 的确定性哈希」保证——同 seed 同版本逐字同卡，
// 重启后仍同卡（冻结语义：落卡后只认已产出的 CardProposal，不再重算）。
//
// 六条硬要求落点：
//   ① 显式授权：generate 第一道闸，NONE 直接 Refused（静默补全禁）；
//   ② 可复现：seed+version 进 mix()，同输入同输出；
//   ③ 落卡即冻结：CardGenerator.freeze() 把提议封成不可变快照，之后读卡不再随机；
//   ④ 来源标注：每张卡 source=generated(seed,version)；
//   ⑤ 约束式：MutexRules 命中即 Mutex（互斥组合不产出）；
//   ⑥ 职业偏向形容修正：职业定基准档，形容词只做 delta 修正；偏离不判红（见 R9 出口）。
// 冲突：形容修正把任一轴推出 ≥CONFLICT_GAP 档 ⇒ 出两案（职业案／形容案），不折中。
package com.example.zhengdao.baopu.state.cardgen

import kotlin.math.abs

/** 本生成器版本。写进来源标注；改算法须升版本，否则同 seed 的旧卡无法区分。 */
internal const val GENERATOR_VERSION = "1.0.0"

/** 冲突阈值：任一轴相对职业倾向偏离 ≥2 档视为不可自洽，出两案不折中。 */
internal const val CONFLICT_GAP = 2

/** 冻结后的卡：不可变快照＋来源，落卡后只读它，不再跑生成器。 */
internal data class FrozenCard(val seed: Long, val version: String, val proposal: CardProposal) {
    init {
        require(proposal.seed == seed && proposal.version == version) { "冻结卡 seed/version 与提议不符" }
    }

    /** 冻结快照逐字等于产出时的 line()——重启不变。 */
    fun line(): String = proposal.line()
}

/** 纯函数哈希：seed＋version＋salt → 稳定 Long。不用 Random、不用时钟、不依赖遍历序。 */
internal fun mix(seed: Long, version: String, salt: String): Long {
    var h = seed xor 0x9E3779B97F4A7C15uL.toLong()
    val text = "$version|$salt"
    for (ch in text) {
        h = h xor ch.code.toLong()
        h *= 0x100000001B3L
    }
    h = h xor (h ushr 33)
    h *= 0xFF51AFD7ED558CCDuL.toLong()
    h = h xor (h ushr 29)
    return h
}

internal object CardGenerator {

    /**
     * 生成入口。四态互斥：[GenOutcome.Refused] / [GenOutcome.Mutex] /
     * [GenOutcome.TwoOptions] / [GenOutcome.Single]。
     */
    fun generate(
        seed: Long,
        version: String,
        occupationId: String,
        adjectiveIds: List<String>,
        authorization: GenAuthorization,
    ): GenOutcome {
        // 第一道闸：无授权直接拒，绝不静默生成。
        if (authorization != GenAuthorization.GRANTED) {
            return GenOutcome.Refused("未获显式授权——生成器不会静默补全角色卡")
        }
        val occupation = OccupationTable.of(occupationId)
        val adjectives = adjectiveIds.map { AdjectiveTable.of(it) }
        val base = occupation.tendency
        val adjusted = applyEdits(base, adjectives)

        // 互斥组合不产出（约束式生成的核心）。
        val mutex = MutexRules.hit(adjusted, occupation.habit)
        if (mutex != null) return GenOutcome.Mutex(mutex)

        // 冲突出两案：任一轴偏离职业倾向 ≥2 档，职业案与形容案各自独立，不折中。
        if (maxGap(base, adjusted) >= CONFLICT_GAP) {
            val occupationLed = proposalOf(seed, version, base, occupation, cause = null, caseTag = "occupation-led")
            val adjectiveLed = proposalOf(seed, version, adjusted, occupation, cause = null, caseTag = "adjective-led")
            return GenOutcome.TwoOptions(
                occupationLed, adjectiveLed,
                "形容修正使体型偏离职业倾向 ≥$CONFLICT_GAP 档；按职业为主与形容为主各出一案，请人裁决，不折中",
            )
        }

        // 职业偏离不判红：给出一句可选成因（偏离时），但卡照常产出。
        // 成因句由 seed+version 确定性选取——seed 真正参与产出（同 seed 逐字同卡）。
        val gap = maxGap(base, adjusted)
        val cause = if (gap >= 1) causeOf(seed, version, occupation.cn) else null
        return GenOutcome.Single(proposalOf(seed, version, adjusted, occupation, cause, caseTag = "main"))
    }

    /** 落卡即冻结：把提议封成冻结卡；此后读卡只读快照，不再重算。 */
    fun freeze(proposal: CardProposal): FrozenCard = FrozenCard(proposal.seed, proposal.version, proposal)

    /** 编辑应用：逐轴累加 delta，clamp 到既有档区间（不新造档）。 */
    private fun applyEdits(base: BodyLevels, adjectives: List<AdjectiveSpec>): BodyLevels {
        var frame = base.frame
        var muscle = base.muscle
        var fat = base.fat
        adjectives.forEach { adj ->
            adj.edits.forEach { edit ->
                val bound = AXIS_WORDS.getValue(edit.axis).lastIndex
                val cur = when (edit.axis) {
                    Axis.FRAME -> frame
                    Axis.MUSCLE -> muscle
                    Axis.FAT -> fat
                }
                val next = (cur + edit.delta).coerceIn(0, bound)
                when (edit.axis) {
                    Axis.FRAME -> frame = next
                    Axis.MUSCLE -> muscle = next
                    Axis.FAT -> fat = next
                }
            }
        }
        return BodyLevels(frame, muscle, fat)
    }

    private fun maxGap(a: BodyLevels, b: BodyLevels): Int =
        maxOf(abs(a.frame - b.frame), abs(a.muscle - b.muscle), abs(a.fat - b.fat))

    /** 成因句池——措辞逐字固定，按 seed+version 取模选取，确定性。 */
    private val CAUSES = listOf(
        "该体型与典型职业倾向有出入，可由个体经历解释，不判红",
        "偏离职业常见倾向，不属矛盾，仅记一句成因，不判红",
        "职业只给倾向，此处落在倾向之外，可由经历解释，不判红",
    )

    private fun causeOf(seed: Long, version: String, occupationCn: String): String {
        val idx = Math.floorMod(mix(seed, version, "cause"), CAUSES.size)
        return occupationCn + "：" + CAUSES[idx]
    }

    /** 造一张提议卡。值逐字取自 AXIS_WORDS（既有封闭档），来源逐字 generated(seed,version)。 */
    private fun proposalOf(
        seed: Long,
        version: String,
        levels: BodyLevels,
        occupation: OccupationSpec,
        cause: String?,
        caseTag: String,
    ): CardProposal {
        val values = linkedMapOf<String, List<String>>(
            Axis.FRAME.fieldId to listOf(AXIS_WORDS.getValue(Axis.FRAME)[levels.frame]),
            Axis.MUSCLE.fieldId to listOf(AXIS_WORDS.getValue(Axis.MUSCLE)[levels.muscle]),
            Axis.FAT.fieldId to listOf(AXIS_WORDS.getValue(Axis.FAT)[levels.fat]),
        )
        return CardProposal(
            seed = seed, version = version,
            source = GenSource.Generated(seed, version),
            values = values,
            mustAppear = occupation.mustAppear,
            mustNot = occupation.mustNot,
            cause = cause,
            habit = occupation.habit,
            caseTag = caseTag,
        )
    }
}
