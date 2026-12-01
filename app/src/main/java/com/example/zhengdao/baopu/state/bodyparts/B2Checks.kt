// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百零七批 · 五条判据的纯函数落点。不读时钟、不读盘、不调模型、不碰像素；
// 同一份输入跑两遍结论逐字一致。缺项不判、矛盾判红，不拿默认值凑。
//
// 五条判据与机读码（逐字固定，测试与变异都按码断言）：
// · S1 七部位齐且每档有依据  → B2-PART-MISSING / B2-BASIS-EMPTY
// · S2 左右分开              → B2-SIDE-SINGLE
// · S3 姿态影响可见度        → B2-POSTURE-SAME
// · S4 与 815 五维一致        → B2-FAT-HIGH-LINES
// · S5 体毛不推能力/性格      → B2-HAIR-ABILITY
//
// 与 815 五维的对齐走**只读档端口**：调用方把 fat/muscle 两个档传进来，
// 本包不 import 815 的类型、不读 815 源码、不复制五维表——这正是 815 报告给
// 下游定的接口（装配层映射体脂档，本包一字不改）。
package com.example.zhengdao.baopu.state.bodyparts

/** 与 815 对齐的只读体脂/肌量档端口。两个都缺时 S4 跳过，不猜。 */
internal data class B2BuildPort(
    val fat: B2FatTier? = null,
    val muscle: B2MuscleTier? = null,
)

internal object B2Checks {

    // ---- S1 ----
    const val CODE_PART_MISSING: String = "B2-PART-MISSING"
    const val CODE_BASIS_EMPTY: String = "B2-BASIS-EMPTY"
    // ---- S2 ----
    const val CODE_SIDE_SINGLE: String = "B2-SIDE-SINGLE"
    // ---- S3 ----
    const val CODE_POSTURE_SAME: String = "B2-POSTURE-SAME"
    // ---- S4 ----
    const val CODE_FAT_HIGH_LINES: String = "B2-FAT-HIGH-LINES"
    // ---- S5 ----
    const val CODE_HAIR_ABILITY: String = "B2-HAIR-ABILITY"

    const val WHY_PART_MISSING: String = "七部位未齐：缺的部位当场判红，不拿默认值补齐"
    const val WHY_BASIS_EMPTY: String = "档位依据为空：每档都必须给一句形态依据"
    const val WHY_SIDE_SINGLE: String = "左右没有分开：一个值不能代表两侧，左右各记一笔才立得住"
    const val WHY_POSTURE_SAME: String = "姿态没有改变可见度：站坐卧全同即红，至少两态要不同"
    const val WHY_FAT_HIGH_LINES: String = "体脂高却线条极明显：与 815 体脂档矛盾，判红"
    const val WHY_HAIR_ABILITY: String = "体毛被写成能力或性格推断：本包只记分布，不推评价"

    /**
     * S1：七部位逐一核对。一处缺部位即一条 finding；档依据取自唯一真相表，
     * 表里依据空则构造期就起不来（见 [B2Catalog.init]），这里再兜一层读回。
     */
    fun checkParts(block: B2Block): List<B2Finding> {
        val out = ArrayList<B2Finding>(2)
        B2Part.entries.forEach { part ->
            val present = block.reads.any { it.part == part }
            if (!present) {
                out += B2Finding(B2Verdict.RED, CODE_PART_MISSING, WHY_PART_MISSING + "（缺" + part.label + "）")
            }
        }
        block.reads.forEach { read ->
            if (read.basis.isBlank()) {
                out += B2Finding(
                    B2Verdict.RED,
                    CODE_BASIS_EMPTY,
                    WHY_BASIS_EMPTY + "（" + read.part.label + read.side.label + "）",
                )
            }
        }
        return out
    }

    /**
     * S2：每部位必须 LEFT+RIGHT 都到齐。只给一侧（哪怕值再准）也判红——
     * 「单值代表两侧」在类型上造不出来，在判定上同样不放行。
     */
    fun checkSides(block: B2Block): List<B2Finding> {
        val out = ArrayList<B2Finding>(2)
        B2Part.entries.forEach { part ->
            val sides = block.sidesOf(part)
            if (sides != B2Side.ALL.toSet()) {
                val missing = B2Side.ALL.filter { it !in sides }.joinToString("、") { it.label }
                out += B2Finding(
                    B2Verdict.RED,
                    CODE_SIDE_SINGLE,
                    WHY_SIDE_SINGLE + "（" + part.label + "缺" + missing + "）",
                )
            }
        }
        return out
    }

    /**
     * S3：逐侧看姿态可见度。每侧至少要站、坐两种姿态（"不少于 2 种姿态"），
     * 且两态可见度必须不同——站/坐相同即红（F2）。只记姿态名，不改 830 一行。
     */
    fun checkPosture(block: B2Block): List<B2Finding> {
        val out = ArrayList<B2Finding>(2)
        block.reads.forEach { read ->
            val stand = read.visibilityAt(B2Posture.STAND)
            val sit = read.visibilityAt(B2Posture.SIT)
            if (stand == null || sit == null || stand == sit) {
                out += B2Finding(
                    B2Verdict.RED,
                    CODE_POSTURE_SAME,
                    WHY_POSTURE_SAME + "（" + read.part.label + read.side.label +
                        " 站=" + (stand?.label ?: "未记") + "／坐=" + (sit?.label ?: "未记") + "）",
                )
            }
        }
        return out
    }

    /**
     * S4：与 815 五维一致。体脂 HIGH/VERY_HIGH 却出现 L3 档且可见度为「显著」
     * （＝线条极明显）即红；肌量 SCANT 却出现 L3 高档同样判红。两个端口都缺则跳过。
     * 只用档、不读任何数值、不复制 815 的表。
     */
    fun checkConsistency(block: B2Block, build: B2BuildPort = B2BuildPort()): List<B2Finding> {
        val out = ArrayList<B2Finding>(2)
        val fatHigh = build.fat?.high == true
        val muscleScant = build.muscle == B2MuscleTier.SCANT
        if (!fatHigh && !muscleScant) return out
        block.reads.forEach { read ->
            val extreme = read.level == B2Level.L3
            val prominent = read.visibilityAt(B2Posture.STAND) == B2Visibility.PROMINENT ||
                read.visibilityAt(B2Posture.SIT) == B2Visibility.PROMINENT ||
                read.visibilityAt(B2Posture.LIE) == B2Visibility.PROMINENT
            if (fatHigh && extreme && prominent) {
                out += B2Finding(
                    B2Verdict.RED,
                    CODE_FAT_HIGH_LINES,
                    WHY_FAT_HIGH_LINES + "（" + read.part.label + read.side.label + "）",
                )
            }
        }
        return out
    }

    /**
     * S5：体毛默认中性、不推评价。调用方可传入一段对体毛的叙述文本；
     * 一旦命中能力/性格词即红（935 同款禁令）。体毛档本身只记分布，
     * 默认 L1「适中」在 [B2Catalog.HAIR_DEFAULT]，本函数不把默认记作结论。
     */
    fun checkHair(block: B2Block, hairStatement: String? = null): List<B2Finding> {
        val out = ArrayList<B2Finding>(1)
        val text = hairStatement ?: return out
        val hits = B2Guard.abilityHits(text)
        if (hits.isNotEmpty()) {
            out += B2Finding(
                B2Verdict.RED,
                CODE_HAIR_ABILITY,
                WHY_HAIR_ABILITY + "（命中「" + hits.joinToString("、") + "」）",
            )
        }
        return out
    }

    /** 五条判据全跑，按 S1→S5 次序返回；无红即绿。 */
    fun checkAll(
        block: B2Block,
        build: B2BuildPort = B2BuildPort(),
        hairStatement: String? = null,
    ): List<B2Finding> {
        val out = ArrayList<B2Finding>(8)
        out += checkParts(block)
        out += checkSides(block)
        out += checkPosture(block)
        out += checkConsistency(block, build)
        out += checkHair(block, hairStatement)
        return out
    }

    /** 汇总一行：过/须核/红 三态计数，供出口与测试核对。 */
    fun summary(findings: List<B2Finding>): String =
        "过=" + findings.count { it.verdict == B2Verdict.PASS } +
            " 须核=" + findings.count { it.verdict == B2Verdict.WARN } +
            " 红=" + findings.count { it.verdict == B2Verdict.RED }
}
