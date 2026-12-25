// 独立开发声明：本文件为本项目原创，不含第三方源码的拷贝。
// 可参考的官方资料清单见仓库根目录 PROVENANCE.md。
//
// 第八百五十九批 · 内部 3D 真值／外部 2D 呈现（分层原则）· 第二层：2D 判据级投影。
//
// 这一层只出判据，不建渲染：不建 mesh、不算材质、不解光照（整包源码门禁禁渲染词）。
// 五个 2D 判据项：切面（814）· 轮廓/侧影（666）· 遮挡关系（861/860）· 投影显著度（830）·
// 视线方向（860）。每条都必须指到**两个** 3D 真值量（TracePair，两个量不相同、各有出处）；
// 前置维度未交付的（814/830）诚实标 NOT_READY，即使 3D 真值给齐也不出档。
//
// 缺项下传：任一 3D 量为 Absent ⇒ 本层原样 Absent 并点名缺的是哪一个量，判据函数一次不调。
package com.example.zhengdao.baopu.state.layering

/** 2D 判据项的交付状态：判据本体已交付＝READY；前置维度未实现＝NOT_READY。 */
internal enum class Readiness(val label: String) {
    READY("已交付"),
    NOT_READY("未交付"),
}

/**
 * 五个 2D 判据项（表驱动目录）。
 *
 * [first]/[second] 是这一项必须指到的两个 3D 真值量（不相同）；[providerRef] 指向已交付的
 * 判据本体（READY 必填、NOT_READY 必空）；[allowedWords] 是该判据自己的档位词闭表——
 * 词表外的词出不来（构造 Graded 当场拒）。
 */
internal enum class ProjectionKind(
    val label: String,
    val ticket: String,
    val first: TruthQuantity,
    val second: TruthQuantity,
    val readiness: Readiness,
    val providerRef: String?,
    val allowedWords: Set<String>,
) {
    CROSS_SECTION(
        label = "切面",
        ticket = "814",
        first = TruthQuantity.GEOMETRY,
        second = TruthQuantity.ORIENTATION,
        readiness = Readiness.NOT_READY,
        providerRef = null,
        allowedWords = emptySet(),
    ),
    SILHOUETTE(
        label = "轮廓/侧影",
        ticket = "666",
        first = TruthQuantity.GEOMETRY,
        second = TruthQuantity.ORIENTATION,
        readiness = Readiness.READY,
        providerRef = "baopu.body.Silhouette.grade",
        allowedWords = setOf("隐藏", "隐约", "可见", "明显"),
    ),
    OCCLUSION_RELATION(
        label = "遮挡关系",
        ticket = "861",
        first = TruthQuantity.OCCLUSION,
        second = TruthQuantity.POSITION,
        readiness = Readiness.READY,
        providerRef = "baopu.state.view.ViewChecks.report(occludedBy)",
        allowedWords = setOf("无遮挡", "有遮挡"),
    ),
    PROJECTION_PROMINENCE(
        label = "投影显著度",
        ticket = "830",
        first = TruthQuantity.GEOMETRY,
        second = TruthQuantity.ORIENTATION,
        readiness = Readiness.NOT_READY,
        providerRef = null,
        allowedWords = emptySet(),
    ),
    SIGHT_DIRECTION(
        label = "视线方向",
        ticket = "860",
        first = TruthQuantity.POSITION,
        second = TruthQuantity.ORIENTATION,
        readiness = Readiness.READY,
        providerRef = "baopu.state.view.Projection.projected",
        allowedWords = setOf("视野内", "边缘", "视野外"),
    ),
}

/**
 * 追溯对：一条 2D 判据读数必须指到两个 3D 量。
 *
 * 两件都必须是 Present（[TruthRef] 类型上只能是已落地真值），量序与 [ProjectionKind]
 * 声明的 first/second 一致，且两个量不相同；任一条不成立构造期直接抛。
 */
internal data class TracePair(
    val kind: ProjectionKind,
    val first: TruthRef,
    val second: TruthRef,
) {
    init {
        require(first.quantity == kind.first) {
            "${kind.label} 的第一个 3D 量应为 ${kind.first.label}，实为 ${first.quantity.label}"
        }
        require(second.quantity == kind.second) {
            "${kind.label} 的第二个 3D 量应为 ${kind.second.label}，实为 ${second.quantity.label}"
        }
        require(first.quantity != second.quantity) { "追溯对必须是两个不同的 3D 量" }
    }

    fun line(): String = "${first.line()} × ${second.line()}"
}

/** 判据函数的返回：出词，或 fail-closed 拒绝（如 666 未测面料/缺阈值表）。 */
internal sealed interface CriterionOutcome {
    data class Word(val word: String) : CriterionOutcome {
        init {
            require(word.isNotBlank()) { "判据词不许空" }
        }
    }

    data class Refused(val reason: String) : CriterionOutcome {
        init {
            require(reason.isNotBlank()) { "拒绝判读必须写明理由" }
        }
    }
}

/** 一条 2D 判据读数：出档／缺项／拒绝／未交付。四种互斥，缺项与未交付都没有档位词。 */
internal sealed interface ProjectionReading {
    val kind: ProjectionKind

    /** 出档：档位词必须在 [ProjectionKind.allowedWords] 内，且必须带追溯对。 */
    data class Graded(
        override val kind: ProjectionKind,
        val word: String,
        val trace: TracePair,
    ) : ProjectionReading {
        init {
            require(kind.readiness == Readiness.READY) {
                "未交付项（${kind.ticket}）不许出档：${kind.label}"
            }
            require(word in kind.allowedWords) {
                "${kind.label} 词表外的判读词：$word"
            }
            require(trace.kind == kind) { "追溯对不是这一项的：${trace.kind.label}" }
        }
    }

    /** 缺项：点名缺的是哪几个 3D 量（只能来自本项的两个量，不许编一个缺席档位）。 */
    data class Absent(
        override val kind: ProjectionKind,
        val missing: List<TruthQuantity>,
        val why: String,
    ) : ProjectionReading {
        init {
            require(missing.isNotEmpty()) { "缺项必须点名缺的是哪些 3D 量" }
            require(missing.distinct() == missing) { "缺项名单不许重复" }
            require(missing.all { it == kind.first || it == kind.second }) {
                "缺项只能来自 ${kind.label} 的两个 3D 量，实为 ${missing.map { it.label }}"
            }
            require(why.isNotBlank()) { "缺项必须写明原因" }
        }
    }

    /** 拒绝判读（2D 判据 fail-closed）：没有档位词。 */
    data class Refused(override val kind: ProjectionKind, val reason: String) : ProjectionReading {
        init {
            require(reason.isNotBlank()) { "拒绝判读必须写明理由" }
        }
    }

    /** 未交付（前置维度未实现）：没有档位词，也不许冒充有据。 */
    data class NotReady(override val kind: ProjectionKind, val reason: String) : ProjectionReading {
        init {
            require(kind.readiness == Readiness.NOT_READY) { "已交付项不许标 NOT_READY：${kind.ticket}" }
            require(reason.isNotBlank()) { "未交付必须写明原因" }
        }
    }

    fun line(): String = when (this) {
        is Graded -> "${kind.label}｜$word｜${trace.line()}"
        is Absent -> "${kind.label}｜缺项(${missing.joinToString("、") { it.label }})｜$why"
        is Refused -> "${kind.label}｜拒绝｜$reason"
        is NotReady -> "${kind.label}｜NOT_READY｜$reason"
    }
}

/**
 * 2D 判据层的唯一求值入口：先看交付状态，再看 3D 真值缺不缺，最后才允许调判据函数。
 *
 * 顺序写死（三道短路缺一不可）：
 *   ① NOT_READY 项直接 NotReady——即使 3D 真值给齐、判据函数给了一个会出词的 lambda，也不调；
 *   ② 任一 3D 量为 Absent ⇒ Absent（点名缺项），判据函数一次不调（缺项不许被编成档位）；
 *   ③ 两量都有据 ⇒ 才调判据函数；出词必须在项的词表内，否则当场抛（词表外＝编词）。
 */
internal object ProjectionChecks {

    fun project(
        kind: ProjectionKind,
        truth: TruthBundle,
        criterion: ((TruthRef, TruthRef) -> CriterionOutcome)? = null,
    ): ProjectionReading {
        if (kind.readiness == Readiness.NOT_READY) {
            return ProjectionReading.NotReady(
                kind,
                "前置维度未交付（${kind.ticket} 未入仓/仍待派），不出档、不假称接线",
            )
        }
        val missing = listOf(kind.first, kind.second).filter { truth.readingOf(it) is TruthReading.Absent }
        if (missing.isNotEmpty()) {
            return ProjectionReading.Absent(
                kind,
                missing,
                "3D 真值缺项原样下传：" + missing.joinToString("、") { it.label },
            )
        }
        val firstRef = truth.refOf(kind.first)
        val secondRef = truth.refOf(kind.second)
        if (firstRef == null || secondRef == null) {
            return ProjectionReading.Absent(
                kind,
                listOf(kind.first, kind.second),
                "3D 真值引用缺位（有读数但取不出可追溯引用）",
            )
        }
        val judge = requireNotNull(criterion) {
            "已交付项 ${kind.ticket} 必须由判据函数出词（空判据不许猜档）"
        }
        return when (val outcome = judge(firstRef, secondRef)) {
            is CriterionOutcome.Word -> ProjectionReading.Graded(
                kind,
                outcome.word,
                TracePair(kind, firstRef, secondRef),
            )
            is CriterionOutcome.Refused -> ProjectionReading.Refused(kind, outcome.reason)
        }
    }
}
