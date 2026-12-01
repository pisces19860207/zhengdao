// 独立开发声明：本文件为本项目原创，不含对第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百零七批 · 对外档位块：七部位 × 左右，每侧一个档，档下挂姿态可见度表。
//
// 「左右分开」在结构上落死：一个 [B2SideRead] 只带一侧，[B2Block] 要求七部位
// 各自 LEFT+RIGHT 都到齐（S2）；「姿态相关」落在 [visBy] 上，站/坐/卧三态
// 各记一条可见度（S3）。本块不产体脂/肌量——它们由装配层经只读端口传入。
//
// 对外只有 [B2Block.line]：一行七部位 × 两档；不写数值、不写单位、不写判词。
package com.example.zhengdao.baopu.state.bodyparts

/**
 * 一侧的档位读数。[part] 与 [side] 都是必填，构造时即锁死「一个值代表两侧」。
 * [visBy] 是这一侧在站/坐/卧下的可见度；缺姿态的项不填，不拿默认补。
 */
internal data class B2SideRead(
    val part: B2Part,
    val side: B2Side,
    val level: B2Level,
    val visBy: Map<B2Posture, B2Visibility> = emptyMap(),
) {
    init {
        require(visBy.keys.all { it in B2Posture.entries }) { "姿态名不在闭集内" }
    }

    /** 这一侧在给定姿态的可见度；未记该姿态即 null，不猜。 */
    fun visibilityAt(posture: B2Posture): B2Visibility? = visBy[posture]

    /** 这一侧用到了几种姿态。 */
    val postureCount: Int get() = visBy.size

    /** 这一侧可见度是否随姿态变化（S3 的单侧判据）。 */
    val visibilityVaried: Boolean get() = visBy.values.toSet().size >= 2

    /** 档名，取自唯一真相表。 */
    val label: String get() = B2Catalog.labelOf(part, level)

    /** 档依据，取自唯一真相表。 */
    val basis: String get() = B2Catalog.basisOf(part, level)
}

/** 一条判定：三态＋代码＋理由＋来源。理由过全部文字闸。 */
internal data class B2Finding(
    val verdict: B2Verdict,
    val code: String,
    val why: String,
    val source: String = B2_SOURCE,
    val asOf: String = B2_AS_OF,
) {
    init {
        require(code.isNotBlank()) { "结论缺代码" }
        require(why.isNotBlank()) { "结论缺理由：$code" }
        B2Guard.rejectGradeOnly(why)
        B2Guard.rejectDiagnosis(why)
        B2Guard.rejectStageGender(why)
    }

    /** 唯一出口：判定＋代码＋理由（来源 日期）。 */
    fun line(): String = "[" + verdict.label + "] " + code + "：" + why + "（" + source + " " + asOf + "）"
}

/** 一块体型二批读数。七部位各自左右齐全才算一块。 */
internal data class B2Block(
    val reads: List<B2SideRead>,
    val source: String = B2_SOURCE,
    val asOf: String = B2_AS_OF,
) {
    /** 某部位某侧的读数；缺即 null，不填默认。 */
    fun read(part: B2Part, side: B2Side): B2SideRead? =
        reads.firstOrNull { it.part == part && it.side == side }

    /** 某部位已记的侧别集合（S2 直接读它）。 */
    fun sidesOf(part: B2Part): Set<B2Side> =
        reads.filter { it.part == part }.map { it.side }.toSet()

    /** 对外唯一出口：一行七部位 × 左右档名，过文字闸。 */
    fun line(): String {
        val body = B2Part.entries.joinToString("；") { part ->
            val left = read(part, B2Side.LEFT)?.label ?: "未定"
            val right = read(part, B2Side.RIGHT)?.label ?: "未定"
            part.label + " 左=" + left + "／右=" + right
        }
        val text = LINE_HEAD + body + TAIL
        B2Guard.rejectAll(text)
        return text
    }

    companion object {
        const val LINE_HEAD: String = "[体型二批]"
        const val TAIL: String = "（○本项目约定）"

        /** 空块：七部位全未定。装配层拿不到读数时给的就是它。 */
        val EMPTY: B2Block = B2Block(emptyList())
    }
}
